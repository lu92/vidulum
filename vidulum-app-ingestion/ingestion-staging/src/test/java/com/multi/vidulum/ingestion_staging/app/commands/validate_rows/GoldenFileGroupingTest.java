package com.multi.vidulum.ingestion_staging.app.commands.validate_rows;

import com.multi.vidulum.common.BankTransactionId;
import com.multi.vidulum.cashflow.api.CashFlowImportQueryModuleApi;
import com.multi.vidulum.cashflow.api.CashFlowSkeletonModuleApi;
import com.multi.vidulum.cashflow.api.forecast.CashFlowForecastApi;
import com.multi.vidulum.cashflow.api.forecast.MonthStatus;
import com.multi.vidulum.cashflow.api.forecast.MonthStatuses;
import com.multi.vidulum.cashflow.api.view.CashFlowSkeletonView;
import com.multi.vidulum.cashflow.api.view.ImportedTransactions;
import com.multi.vidulum.common.BankAccountId;
import com.multi.vidulum.common.CashChangeId;
import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.common.Currency;
import com.multi.vidulum.common.UserId;
import com.multi.vidulum.ingestion_canonical.CanonicalRow;
import com.multi.vidulum.ingestion_conductor.api.RowsValidated;
import com.multi.vidulum.ingestion_conductor.api.SessionId;
import com.multi.vidulum.ingestion_conductor.api.StepReply;
import com.multi.vidulum.ingestion_conductor.api.saga.validate_rows.ValidateRows;
import com.multi.vidulum.ingestion_conductor.api.value.GroupSummary;
import com.multi.vidulum.ingestion_conductor.api.value.OwnedAccounts;
import com.multi.vidulum.ingestion_staging.app.commands.InMemoryIngestionRows;
import com.multi.vidulum.ingestion_staging.api.ValidationStatus;
import com.multi.vidulum.ingestion_intake.CanonicalCsvParser;
import com.multi.vidulum.ingestion_intake.ParseResult;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * The grouping, measured on a real statement instead of on ten synthetic rows.
 *
 * <p>{@code ValidateRowsComponentTest} proves the rules; this proves the <b>numbers</b>, and the
 * numbers are the reason task M4 exists. A group is the unit of work of the whole pipeline - every
 * question put to the owner is about a group, never a row - so "402 rows become how many groups" is the
 * single measurement the design's central claim rests on. Until a real file had been through it, the
 * grouping code carried a javadoc saying the count "is a fact only after a run against a real file".
 * This is that run.
 *
 * <p>Reads the fixture where K12 generates it rather than keeping a copy, the same way
 * {@code GoldenCanonicalFileTest} in {@code ingestion-intake} does. 300 KB of CSV in two places is
 * 300 KB that can drift.
 */
@DisplayName("402 real rows become groups whose shares of the money add up to one")
class GoldenFileGroupingTest {

    /** The clock has to be after the newest row, or ImportWindow rejects the whole statement. */
    private static final Instant NOW = Instant.parse("2026-01-15T10:00:00Z");
    private static final CashFlowId CASH_FLOW = CashFlowId.of("CF10000001");
    private static final SessionId SESSION = SessionId.of("ING-7f3a9c21");
    /**
     * The account the Nest fixture is actually about, and since M8 it has to be.
     *
     * <p>It used to be an unrelated IBAN, which worked only because nothing compared the statement's
     * account with the cash flow's. Now {@code ValidateRowsService} refuses a statement from another
     * account before judging a single row, so a fixture and the cash flow it is imported into must
     * name the same one - as they would in life.
     */
    private static final String OWNERS_IBAN = "PL93187010452083105656550001";

    /** The account the card-heavy Pekao fixture is about - 784 of its 791 rows name it. */
    private static final String PEKAO_IBAN = "PL98124014441111001078171074";

    /** The oldest row in the Nest fixture is 2023-01-13, so the cash flow starts that month. */
    private static final YearMonth START_PERIOD = YearMonth.of(2023, 1);

    /**
     * <b>Measured, and it agrees with a measurement taken another way.</b>
     *
     * <p>The design estimated ~38 and said so explicitly as an illustration. {@code K12} counted 22
     * unique keys while generating the fixture, back in October. This test gets 22 by running the
     * production grouping over the parsed statement - two independent paths to the same number, which
     * is worth more than either on its own.
     *
     * <p>It matters beyond bookkeeping: the estimate was the basis for "seven questions cover 90% of
     * value", and on the card-heavy Pekao statement 90% needs 35 questions against a limit of seven.
     * That contradiction is {@code S8}'s to resolve; this is the number it resolves against.
     */
    private static final int GROUPS_IN_THE_GOLDEN_FILE = 22;

    private static List<CanonicalRow> goldenRows;

    private InMemoryIngestionRows repository;
    private ValidateRowsService service;

    @BeforeAll
    static void parseTheStatementOnce() {
        ParseResult parsed = new CanonicalCsvParser().parse(fixture("nestbank-canonical.csv"));

        assertThat(parsed.errors())
                .withFailMessage("the golden file must parse without a single row error - if this "
                        + "fails, K12's fixture and the parser have drifted apart")
                .isEmpty();
        goldenRows = parsed.rows();
    }

    @BeforeEach
    void setUp() {
        repository = new InMemoryIngestionRows();
        // One double answers both read contracts, so it is handed over twice - the narrow interfaces
        // are about what a module may ask, not about how many objects answer.
        OpenCashFlow cashFlow = new OpenCashFlow();
        service = new ValidateRowsService(cashFlow, cashFlow, new EveryMonthOpen(), repository,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    /**
     * The measurement itself.
     *
     * <p>The absolute numbers are written down because they are what the next person compares against
     * after changing a grouping rule. A rule that quietly doubles the number of groups doubles the
     * questions the owner is asked, and nothing else in the pipeline would notice.
     */
    @Test
    void shouldTurnTheWholeStatementIntoGroups() {
        RowsValidated outcome = validate();

        assertThat(outcome.total()).isEqualTo(402);
        assertThat(outcome.countersAgree())
                .withFailMessage("total must be valid + duplicate + rejected, and was %s = %s + %s + %s",
                        outcome.total(), outcome.valid(), outcome.duplicate(), outcome.rejected())
                .isTrue();

        assertThat(outcome.groups())
                .withFailMessage("%s valid rows became %s groups - if this number moved, a grouping "
                                + "rule changed and every owner now gets a different number of questions",
                        outcome.valid(), outcome.groups().size())
                .hasSize(GROUPS_IN_THE_GOLDEN_FILE);
    }

    /**
     * The shares add up to one, which is what makes the materiality filter's "90% of value" meaningful.
     *
     * <p>This is the invariant rather than the count: it holds for any statement, and the filter reads
     * nothing else to decide which groups are worth a question.
     */
    @Test
    void shouldSplitTheWholeValueBetweenTheGroups() {
        List<GroupSummary> groups = validate().groups();

        double shares = groups.stream().mapToDouble(GroupSummary::valueShare).sum();

        assertThat(shares).isCloseTo(1.0, within(0.000_001));
        assertThat(groups).allSatisfy(group ->
                assertThat(group.valueShare())
                        .withFailMessage("%s has a share of %s - a share outside (0,1] means the "
                                + "denominator is not the batch", group.key().value(), group.valueShare())
                        .isGreaterThan(0.0)
                        .isLessThanOrEqualTo(1.0));
    }

    /** Three names a person can read, which is what makes a group decidable without opening the rows. */
    @Test
    void shouldCarryAtMostThreeSamplesPerGroup() {
        assertThat(validate().groups()).allSatisfy(group -> {
            assertThat(group.samples()).isNotEmpty().hasSizeLessThanOrEqualTo(3);
            assertThat(group.samples()).allSatisfy(sample -> assertThat(sample).isNotBlank());
        });
    }

    /** Row counts over all groups equal the valid rows - no row in two groups, none in none. */
    @Test
    void shouldPutEveryValidRowInExactlyOneGroup() {
        RowsValidated outcome = validate();

        int counted = outcome.groups().stream().mapToInt(GroupSummary::rowCount).sum();

        assertThat(counted).isEqualTo(outcome.valid());
    }

    /**
     * A duplicate is already in the cash flow and a rejected row is never going in, so neither may
     * weigh on a group.
     *
     * <p>Re-validating the same statement against a cash flow that already holds it turns every row
     * into a duplicate - and then there is no money at stake and no group to ask about.
     */
    @Test
    void shouldLeaveDuplicatesAndRejectsOutOfTheGroups() {
        EverythingAlreadyImported cashFlow = new EverythingAlreadyImported();
        service = new ValidateRowsService(cashFlow, cashFlow, new EveryMonthOpen(),
                repository, Clock.fixed(NOW, ZoneOffset.UTC));

        RowsValidated outcome = validate();

        assertThat(outcome.duplicate()).isEqualTo(402);
        assertThat(outcome.valid()).isZero();
        assertThat(outcome.groups())
                .withFailMessage("nothing is at stake, so there is nothing to group")
                .isEmpty();
    }

    /**
     * Auto-categorizable rows group by their classification word, not by who they were with.
     *
     * <p>All bank fees are one question rather than forty, which is the single biggest reduction in the
     * pipeline after grouping itself.
     */
    @Test
    void shouldGroupAutoCategorizableRowsByTheirWord() {
        List<String> keys = validate().groups().stream()
                .map(group -> group.key().value())
                .filter(key -> key.startsWith("CLASS|"))
                .toList();

        assertThat(keys)
                .as("one group per auto-categorizable word, never per merchant")
                .doesNotHaveDuplicates()
                .allSatisfy(key -> assertThat(key.split("\\|")).hasSize(2));
    }

    /** One word on both sides of a cash flow is two questions, not one answered by the other's answer. */
    @Test
    void shouldKeepTheTwoDirectionsApart() {
        List<GroupSummary> merchantGroups = validate().groups().stream()
                .filter(group -> group.key().value().startsWith("MERCHANT|"))
                .toList();

        assertThat(merchantGroups).allSatisfy(group -> {
            String[] components = group.key().value().split("\\|");
            assertThat(components).hasSize(4);
            assertThat(components[3])
                    .as("the direction is the last component of a merchant key")
                    .isIn("INFLOW", "OUTFLOW");
            assertThat(group.type().name()).isEqualTo(components[3]);
        });
    }

    private RowsValidated validate() {
        StepReply reply = service.validate(new ValidateRows(SESSION.value(),
                SESSION.value() + ":VALIDATE:1", 1, CASH_FLOW, UserId.of("U10000001"), null, null,
                OwnedAccounts.of(List.of(OWNERS_IBAN)), 0, 1, goldenRows));
        return (RowsValidated) reply.outcome();
    }

    private static byte[] fixture(String name) {
        Path path = Paths.get("..", "..", "vidulum-cashflow-tests", "src", "test", "resources",
                "canonical").resolve(name);
        try {
            return Files.readAllBytes(path);
        } catch (IOException cannotRead) {
            throw new IllegalStateException("cannot read " + path.toAbsolutePath()
                    + " - K12 generates the canonical fixtures into vidulum-cashflow-tests",
                    cannotRead);
        }
    }

    /**
     * Task M7 on the statement that has the problem: 789 PLN rows and two in EUR.
     *
     * <p><b>The two are real transactions, not informational copies.</b> Measured: {@code CLAUDE.AI
     * SUBSCRIPTION} for 22.14 and {@code ETSY.COM} for 12.18, neither with a PLN counterpart anywhere
     * in the file - the bank did not convert them. Refusing them is therefore the honest answer, not
     * merely the safe one; absorbing them is what {@code Money.plus} did, turning 22.14 EUR into 22.14
     * PLN and surfacing it as a balance mismatch at attestation with nothing naming the cause.
     *
     * <p>The window is opened wide on purpose. This statement runs to 2026-01-09 and the test clock sits
     * at 2026-01-15, so nothing here is out of window - which means every rejection the validator
     * produces has exactly one possible cause, and the count is the assertion.
     */
    @Test
    void shouldRejectExactlyTheTwoForeignCurrencyRowsOfTheCardHeavyStatement() {
        List<CanonicalRow> pekao = new CanonicalCsvParser().parse(fixture("pekao-canonical.csv")).rows();

        assertThat(pekao)
                .as("the fixture this assertion is about")
                .hasSize(791);

        RowValidator validator = new RowValidator(
                skeletonFor(PEKAO_IBAN, "PLN"),
                MonthStatuses.none(CASH_FLOW),
                ImportedTransactions.none(),
                OwnedAccounts.none());

        List<CanonicalRow> refused = pekao.stream()
                .filter(row -> validator.judge(row, NOW.atZone(ZoneOffset.UTC)).status()
                        == ValidationStatus.REJECTED)
                .toList();

        assertThat(refused)
                .withFailMessage("exactly the two EUR rows should be refused, and nothing else - "
                        + "refused instead: %s",
                        refused.stream().map(r -> r.bankTransactionId().value() + " "
                                + r.money().getCurrency()).toList())
                .hasSize(2);
        assertThat(refused).allSatisfy(row ->
                assertThat(row.money().getCurrency()).isEqualTo("EUR"));
    }

    /** A cash flow in SETUP for one account and one currency - the two things M7 and M8 compare against. */
    private static CashFlowSkeletonView skeletonFor(String iban, String currency) {
        return new CashFlowSkeletonView(CASH_FLOW, UserId.of("U10000001"),
                // activePeriod is 2026-02, not 2026-01: in SETUP the window takes only HISTORICAL
                // months, and this statement's last twelve rows are dated 2026-01. With the active
                // period sitting on them they are refused for being the current month - which is
                // correct behaviour and would have made this test's count mean two things at once.
                CashFlowSkeletonView.LifecyclePhase.SETUP, YearMonth.of(2026, 2),
                YearMonth.of(2020, 1), new BankAccountId(iban), Currency.of(currency),
                List.of(), List.of());
    }

    // ——————————————————————————————————————————————————— doubles

    /** A cash flow in SETUP that accepts the whole statement and holds nothing yet. */
    private static class OpenCashFlow implements CashFlowSkeletonModuleApi, CashFlowImportQueryModuleApi {

        @Override
        public CashFlowSkeletonView skeletonOf(CashFlowId cashFlowId) {
            return new CashFlowSkeletonView(cashFlowId, UserId.of("U10000001"),
                    CashFlowSkeletonView.LifecyclePhase.SETUP, YearMonth.of(2026, 1), START_PERIOD,
                    new BankAccountId(OWNERS_IBAN), Currency.of("PLN"), List.of(), List.of());
        }

        @Override
        public ImportedTransactions alreadyImported(CashFlowId cashFlowId) {
            return ImportedTransactions.none();
        }
    }

    /** The same statement, already imported - every row a duplicate. */
    private static final class EverythingAlreadyImported extends OpenCashFlow {

        @Override
        public ImportedTransactions alreadyImported(CashFlowId cashFlowId) {
            Map<BankTransactionId, CashChangeId> all = new LinkedHashMap<>();
            int next = 1_000_000_001;
            for (CanonicalRow row : goldenRows) {
                // CashChangeId is format-checked - CC plus ten digits - so a hash will not do.
                all.put(row.bankTransactionId(), CashChangeId.of("CC" + next++));
            }
            return new ImportedTransactions(all);
        }
    }

    /**
     * Every month of the statement open for import.
     *
     * <p>Listed month by month rather than answered with a default: {@code acceptsImportAt} refuses a
     * month the forecast does not know, deliberately - the alternative lets a row land in a month no
     * statement accounts for.
     */
    private static final class EveryMonthOpen implements CashFlowForecastApi {

        @Override
        public MonthStatuses monthStatusesOf(CashFlowId cashFlowId) {
            Map<YearMonth, MonthStatus> open = new LinkedHashMap<>();
            for (YearMonth month = START_PERIOD; !month.isAfter(YearMonth.of(2026, 1));
                 month = month.plusMonths(1)) {
                open.put(month, MonthStatus.IMPORT_PENDING);
            }
            return new MonthStatuses(cashFlowId, open);
        }
    }
}
