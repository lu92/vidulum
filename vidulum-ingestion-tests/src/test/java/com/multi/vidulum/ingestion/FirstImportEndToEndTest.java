package com.multi.vidulum.ingestion;

import com.multi.vidulum.common.Money;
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
import java.util.List;

import static com.multi.vidulum.ingestion.actor.CashFlowHttpActor.FIXTURE_IBAN;
import static org.assertj.core.api.Assertions.assertThat;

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
