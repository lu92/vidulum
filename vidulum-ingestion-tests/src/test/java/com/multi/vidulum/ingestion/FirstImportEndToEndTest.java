package com.multi.vidulum.ingestion;

import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.common.Money;
import com.multi.vidulum.ingestion_canonical.CanonicalRow;
import com.multi.vidulum.ingestion_intake.CanonicalCsvParser;
import com.multi.vidulum.ingestion_conductor.api.IngestionStep;
import com.multi.vidulum.ingestion_conductor.app.IngestionDto;
import com.multi.vidulum.ingestion_conductor.domain.IngestionPhase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.TestPropertySource;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.multi.vidulum.ingestion.actor.CashFlowHttpActor.FIXTURE_IBAN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * Task Z4: a whole statement goes in on one request, with nobody asked anything.
 *
 * <p>This is the first time the skeleton is exercised end to end - start, validate, group, resolve by
 * fallback, provision the categories, import - over a real broker, into a real cash flow, from a real
 * 402-row statement. Nothing here is a double except the classifier, which is never called on this path
 * because the fallback settles every group.
 *
 * <p><b>It proves the skeleton, not the intelligence.</b> Every category comes from the fallback and is
 * marked provisional: the bank's own word where the statement had one, the classification word where it
 * did not. The six-priority ladder is {@code R2}, the model is {@code L1}, the owner's decisions are
 * {@code S9}. What Z4 answers is the question those three cannot be built on top of until it is true -
 * does the pipeline carry a statement from a file to a cash flow at all.
 *
 * <p>On Kafka, because the endpoint promises {@code 202 Accepted} and that promise is only truthful
 * here: in process a dispatch is a method call, so the whole saga would run inside the POST.
 */
@DisplayName("Z4: 402 rows go into a cash flow on one request, with no question asked")
@TestPropertySource(properties = "vidulum.ingestion.step.transport=kafka")
class FirstImportEndToEndTest extends IngestionIntegrationTest {

    /** The whole import travels over a broker, step by step, so it is not instant. */
    private static final Duration PATIENCE = Duration.ofMinutes(2);

    @Test
    void shouldImportTheWholeStatementWithoutAskingAnything() {
        registerAndAuthenticate();
        waitForKafkaListeners();

        String cashFlowId = aCashFlowStartingWhereTheStatementDoes();

        ResponseEntity<IngestionDto.StartedIngestionJson> started = ingestion.start(
                cashFlowId, goldenCanonicalCsv(), "nestbank-canonical.csv", "AUTOPILOT");

        assertThat(started.getStatusCode())
                .as("the work has not happened yet - the owner may close the tab")
                .isEqualTo(HttpStatus.ACCEPTED);
        String sessionId = started.getBody().sessionId();

        IngestionDto.IngestionSessionJson finished =
                ingestion.awaitPhase(sessionId, IngestionPhase.IMPORTED, PATIENCE);

        assertThat(finished.decisions())
                .withFailMessage("AUTOPILOT must ask nothing - %s decisions were recorded",
                        finished.decisions().size())
                .isEmpty();

        assertThat(finished.counters().total()).isEqualTo(402);
        assertThat(finished.counters().valid() + finished.counters().duplicate()
                + finished.counters().rejected())
                .as("total must be valid + duplicate + rejected")
                .isEqualTo(finished.counters().total());
        assertThat(finished.counters().imported())
                .withFailMessage("%s of %s valid rows reached the cash flow",
                        finished.counters().imported(), finished.counters().valid())
                .isEqualTo(finished.counters().valid());

        assertThat(stepsOf(finished))
                .as("the whole chain ran, in order, and nothing was skipped")
                .containsSubsequence(IngestionStep.VALIDATE, IngestionStep.RESOLVE,
                        IngestionStep.APPLY_RESOLUTION, IngestionStep.PROVISION_CATEGORIES,
                        IngestionStep.IMPORT, IngestionStep.MARK_IMPORTED)
                .withFailMessage("the model must not be asked when the fallback settled everything")
                .doesNotContain(IngestionStep.CLASSIFY);

        assertThat(finished.failure()).isNull();

        // The assertion this test was missing on its first run, which is how APPLY_RESOLUTION came back
        // saying "0 of 402 rows resolved, 402 still open" while the import succeeded anyway. Counting
        // imported rows proves the money moved; only this proves it moved into a category.
        assertThat(finished.groups())
                .withFailMessage("every group must carry its decision - the rows are categorised from it")
                .isNotEmpty()
                .allSatisfy(group -> assertThat(group.resolved())
                        .withFailMessage("group %s went in without a category", group.groupKey())
                        .isTrue());
        // counters.resolved() counts GROUPS after RESOLVE and ROWS after APPLY_RESOLUTION - two
        // meanings in one field, written by two different arms of absorb(). Asserted here as what it is
        // at the end of a finished import, and flagged on the board (M12) rather than quietly tolerated.
        assertThat(finished.counters().resolved())
                .withFailMessage("after the import, resolved counts rows: %s of %s valid",
                        finished.counters().resolved(), finished.counters().valid())
                .isEqualTo(finished.counters().valid());

        assertThat(finished.groups())
                .as("and the statement really did come down to this many groups")
                .hasSize(22);

        // The third assertion this test was missing. PROVISION_CATEGORIES was handed a hard-coded null
        // plan, so it created nothing and the import went in anyway - categories the owner never saw.
        assertThat(categoriesOf(cashFlowId))
                .withFailMessage("the cash flow has no categories - the plan never reached the writer")
                .isNotEmpty();

        // And the fourth. These four are the bank's own words, which is what the fallback is for - the
        // statement arrived categorised and borrowing that beats inventing a bucket. While GroupRecord
        // dropped merchant, bankCategory and classificationWord on the way to the resolver, all 22
        // groups fell to Uncategorized and this import looked successful with nothing categorised.
        assertThat(categoryNamesOf(cashFlowId))
                .as("the bank's own words, borrowed - not one bucket called Uncategorized")
                .contains("Opłaty i prowizje", "Przelewy wychodzące", "Przelewy przychodzące",
                        "Płatności kartą");

        assertThat(cashChangesOf(cashFlowId))
                .withFailMessage("%s rows were imported but the cash flow holds %s cash changes",
                        finished.counters().imported(), cashChangesOf(cashFlowId).size())
                .hasSize(finished.counters().imported());
    }

    /**
     * Task T3: the money landed in the right months, not merely in the cash flow.
     *
     * <p>Everything the other test asserts is about the <b>import</b> - the phase reached, the counters
     * adding up, the cash changes existing. This one is about the <b>consequence</b>: every row travels
     * through Kafka into a projection the owner actually reads, and a statement can be imported
     * perfectly while landing a month out. That is not hypothetical - the whole reason the contract
     * carries {@code ZonedDateTime} rather than {@code LocalDate} is that rebuilding the instant from a
     * date moved transactions across a month boundary depending on the server's timezone.
     *
     * <p><b>The expectation is computed from the fixture, not written down.</b> A literal table of 36
     * months would be a second copy of the statement, and the copy is what goes stale - the task's own
     * estimate of eleven categories against the four the bank actually used is this file's standing
     * example.
     */
    @Test
    void shouldPutEveryMonthsMoneyIntoTheForecast() {
        registerAndAuthenticate();
        waitForKafkaListeners();

        String cashFlowId = aCashFlowStartingWhereTheStatementDoes();
        String sessionId = ingestion.start(cashFlowId, goldenCanonicalCsv(),
                "nestbank-canonical.csv", "AUTOPILOT").getBody().sessionId();
        IngestionDto.IngestionSessionJson finished =
                ingestion.awaitPhase(sessionId, IngestionPhase.IMPORTED, PATIENCE);

        Map<String, MonthTotals> expected = totalsFromTheStatement();

        assertThat(expected)
                .as("the fixture spans three whole years, which is what makes this worth asserting")
                .hasSize(36);
        assertThat(expected.values().stream().mapToInt(MonthTotals::rows).sum())
                .as("and every row is accounted for in exactly one month")
                .isEqualTo(402);

        // The projection is fed by events, so it trails the import. Awaiting the phase is not enough.
        await().atMost(PATIENCE).untilAsserted(() ->
                assertThat(forecastTotals(cashFlowId))
                        .as("every month the statement touches, with the sums the statement implies")
                        .containsAllEntriesOf(expected));

        assertThat(finished.counters().imported())
                .as("and the projection was fed by every row that went in")
                .isEqualTo(expected.values().stream().mapToInt(MonthTotals::rows).sum());
    }

    /**
     * What the statement says each month holds, read with the parser the pipeline itself uses.
     *
     * <p><b>Not a hand-rolled split, and that was measured the hard way.</b> The first version of this
     * helper split each line on commas with a comment claiming the fixture quotes nothing containing
     * one. It does: <b>25 of the 402 rows</b> carry a quoted field with a comma inside - a payee like
     * {@code "Silva Silva, Warszawa"} - so those rows parsed 18 columns instead of 17 and the amount
     * came out of the wrong cell. The same mistake, with an {@code awk} one-liner, once had this
     * statement looking like it used six bank categories instead of four.
     *
     * <p><b>Sharing the parser is deliberate, not laziness.</b> A second CSV implementation in a test
     * is a second mapping path, and the duplicate is the one that goes stale. The parser answers for
     * itself in {@code GoldenFileGroupingTest}; what this test is about is whether the projection
     * carries what the pipeline read - so both sides reading the file the same way is the point.
     *
     * <p>Keyed by the <b>operation</b> date, which is the one this fixture can be keyed by: Nest books
     * on the day it operates, so both dates agree on all 402 rows. The Pekao fixture does not have that
     * property - 24 of its rows operate in one month and book in another - and which date rules a month
     * is still open as {@code M9}. Asserting it here would pin a rule nobody has decided.
     */
    private Map<String, MonthTotals> totalsFromTheStatement() {
        Map<String, MonthTotals> byMonth = new LinkedHashMap<>();

        for (CanonicalRow row : new CanonicalCsvParser().parse(goldenCanonicalCsv()).rows()) {
            String month = row.operationDate().toString().substring(0, 7);
            MonthTotals running = byMonth.getOrDefault(month, MonthTotals.nothing());
            byMonth.put(month, row.type() == Type.INFLOW
                    ? running.plusInflow(row.money().getAmount())
                    : running.plusOutflow(row.money().getAmount()));
        }
        return byMonth;
    }

    /**
     * The same question asked of the forecast the owner reads.
     *
     * <p>Only {@code actual} is read. The import records history as confirmed, so a month it touched has an
     * actual sum and nothing expected; reading the two together would hide a row that arrived as a
     * prediction instead of a fact.
     */
    @SuppressWarnings("unchecked")
    private Map<String, MonthTotals> forecastTotals(String cashFlowId) {
        Map<String, Object> body = restTemplate.exchange(Endpoints.Forecast.of(cashFlowId),
                org.springframework.http.HttpMethod.GET,
                new org.springframework.http.HttpEntity<>(authorisedHeaders()),
                Map.class).getBody();

        Map<String, Object> forecasts = body == null ? Map.of()
                : (Map<String, Object>) body.getOrDefault("forecasts", Map.of());

        Map<String, MonthTotals> byMonth = new LinkedHashMap<>();
        forecasts.forEach((period, monthly) -> {
            Map<String, Object> stats =
                    (Map<String, Object>) ((Map<String, Object>) monthly).get("cashFlowStats");
            byMonth.put(period, new MonthTotals(
                    actualOf(stats, "inflowStats"),
                    actualOf(stats, "outflowStats"),
                    0));
        });
        return byMonth;
    }

    @SuppressWarnings("unchecked")
    private static BigDecimal actualOf(Map<String, Object> stats, String side) {
        Map<String, Object> summary = (Map<String, Object>) stats.get(side);
        Map<String, Object> actual = (Map<String, Object>) summary.get("actual");
        return new BigDecimal(String.valueOf(actual.get("amount")));
    }

    /**
     * One month's money, from either side of the comparison.
     *
     * <p>{@code rows} is only known on the statement's side and is deliberately excluded from equality -
     * the forecast carries sums, not a row count, and a type that claimed otherwise would make the two
     * halves incomparable. It is kept because the count is worth asserting separately.
     */
    private record MonthTotals(BigDecimal inflow, BigDecimal outflow, int rows) {

        static MonthTotals nothing() {
            return new MonthTotals(BigDecimal.ZERO, BigDecimal.ZERO, 0);
        }

        MonthTotals plusInflow(BigDecimal value) {
            return new MonthTotals(inflow.add(value), outflow, rows + 1);
        }

        MonthTotals plusOutflow(BigDecimal value) {
            return new MonthTotals(inflow, outflow.add(value), rows + 1);
        }

        // Scale, not value: 1234.50 and 1234.5 are the same money and BigDecimal.equals disagrees.
        @Override
        public boolean equals(Object other) {
            return other instanceof MonthTotals that
                    && inflow.compareTo(that.inflow) == 0
                    && outflow.compareTo(that.outflow) == 0;
        }

        @Override
        public int hashCode() {
            return inflow.stripTrailingZeros().hashCode() * 31
                    + outflow.stripTrailingZeros().hashCode();
        }

        @Override
        public String toString() {
            return "in=" + inflow.stripTrailingZeros().toPlainString()
                    + " out=" + outflow.stripTrailingZeros().toPlainString();
        }
    }

    /** Exactly two state-changing requests, and on this path only one of them is used. */
    @Test
    void shouldNeedOneRequestFromTheOwner() {
        registerAndAuthenticate();
        waitForKafkaListeners();
        ingestion.forgetRequestCount();

        String cashFlowId = aCashFlowStartingWhereTheStatementDoes();
        String sessionId = ingestion.start(cashFlowId, goldenCanonicalCsv(),
                "nestbank-canonical.csv", "AUTOPILOT").getBody().sessionId();
        ingestion.awaitPhase(sessionId, IngestionPhase.IMPORTED, PATIENCE);

        assertThat(ingestion.stateChangingRequests())
                .withFailMessage("the flow this replaces needs seven calls in a fixed order")
                .isEqualTo(1);
    }

    private String aCashFlowStartingWhereTheStatementDoes() {
        ResponseEntity<String> created = cashFlow.createWithHistory(userId, "Z4 end to end",
                "2023-01", Money.of(new BigDecimal("863.94"), "PLN"), FIXTURE_IBAN);

        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.OK);
        return created.getBody().replace("\"", "");
    }

    /** What the cash flow actually holds, read the way a browser would. */
    private List<?> categoriesOf(String cashFlowId) {
        java.util.Map<?, ?> body = restTemplate.exchange(Endpoints.CashFlow.one(cashFlowId),
                org.springframework.http.HttpMethod.GET,
                new org.springframework.http.HttpEntity<>(authorisedHeaders()),
                java.util.Map.class).getBody();
        // Two lists, because a cash flow keeps income and spending categories apart - one word can be
        // a category on both sides and they are not the same category.
        List<Object> both = new java.util.ArrayList<>();
        for (String side : List.of("inflowCategories", "outflowCategories")) {
            Object listed = body == null ? null : body.get(side);
            if (listed instanceof List<?> list) {
                both.addAll(list);
            }
        }
        return both;
    }

    /**
     * The names, so a failure says which categories are there rather than how many.
     *
     * <p>Four on the Nest fixture, not the eleven the task estimated - and measured rather than argued,
     * the same way 402 rows turned out to be 22 groups and not 38. A bank-category fallback can only
     * produce as many categories as the bank used, and this statement uses four.
     */
    private List<String> categoryNamesOf(String cashFlowId) {
        // "Uncategorized" is in this list whatever happens - a cash flow in SETUP is given it as a
        // system category - so its presence proves nothing and only the bank's words are asserted.
        return categoriesOf(cashFlowId).stream()
                .map(FirstImportEndToEndTest::nameOf)
                .toList();
    }

    @SuppressWarnings("unchecked")
    private static String nameOf(Object category) {
        if (!(category instanceof java.util.Map<?, ?> map)) {
            return String.valueOf(category);
        }
        Object name = map.get("categoryName");
        return name instanceof java.util.Map<?, ?> nested
                ? String.valueOf(nested.get("name")) : String.valueOf(name);
    }

    /** The cash changes the import created, counted from the cash flow's own view. */
    private List<?> cashChangesOf(String cashFlowId) {
        java.util.Map<?, ?> body = restTemplate.exchange(Endpoints.CashFlow.one(cashFlowId),
                org.springframework.http.HttpMethod.GET,
                new org.springframework.http.HttpEntity<>(authorisedHeaders()),
                java.util.Map.class).getBody();
        Object changes = body == null ? null : body.get("cashChanges");
        return changes instanceof java.util.Map<?, ?> map ? List.copyOf(map.keySet()) : List.of();
    }

    private static List<IngestionStep> stepsOf(IngestionDto.IngestionSessionJson session) {
        return session.steps().stream().map(IngestionDto.StepJson::step).toList();
    }
}
