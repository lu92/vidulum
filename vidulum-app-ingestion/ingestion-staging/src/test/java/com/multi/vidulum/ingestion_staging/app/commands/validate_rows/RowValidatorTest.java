package com.multi.vidulum.ingestion_staging.app.commands.validate_rows;

import com.multi.vidulum.common.BankTransactionId;
import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.cashflow.api.forecast.MonthStatus;
import com.multi.vidulum.cashflow.api.forecast.MonthStatuses;
import com.multi.vidulum.cashflow.api.view.CashFlowSkeletonView;
import com.multi.vidulum.cashflow.api.view.ImportWindow;
import com.multi.vidulum.cashflow.api.view.ImportedTransactions;
import com.multi.vidulum.common.BankAccountId;
import com.multi.vidulum.common.Currency;
import com.multi.vidulum.common.UserId;
import com.multi.vidulum.common.CashChangeId;
import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.ingestion_canonical.CanonicalRow;
import com.multi.vidulum.ingestion_canonical.PaymentMethod;
import com.multi.vidulum.ingestion_canonical.TransactionClassification;
import com.multi.vidulum.ingestion_conductor.api.value.OwnedAccounts;
import com.multi.vidulum.ingestion_staging.api.ValidationStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * One row, judged - and the order of the judging, which is the part that matters.
 *
 * <p>A date can break two rules at once, and which one is reported decides the {@code ErrorCode} an
 * endpoint answers with. These tests freeze that order.
 */
@DisplayName("A row is judged in one order, and one bad date gives one message")
class RowValidatorTest {

    private static final CashFlowId CASH_FLOW = CashFlowId.of("CF10000001");
    private static final ZonedDateTime NOW = ZonedDateTime.parse("2026-01-15T10:00:00Z");

    /** The id carried is the EXISTING cash change - the module being replaced records the incoming one. */
    @Test
    void shouldMarkRowAsDuplicateOfTheExistingCashChange() {
        RowValidator validator = validator(openWindow(), allMonthsOpen(),
                imported("TXN1", "CC1000000001"), List.of(), false);

        RowValidator.Verdict verdict = validator.judge(row("TXN1", "2025-06-15"), NOW);

        assertThat(verdict.status()).isEqualTo(ValidationStatus.DUPLICATE);
        assertThat(verdict.duplicateOfCashChangeId())
                .withFailMessage("the existing cash change, so the owner can click it")
                .isEqualTo("CC1000000001");
    }

    @Test
    void shouldRejectDateBeforeStartPeriod() {
        RowValidator validator = validator(windowFrom(YearMonth.of(2023, 1)), allMonthsOpen(),
                ImportedTransactions.none(), List.of(), false);

        RowValidator.Verdict verdict = validator.judge(row("TXN1", "2022-12-28"), NOW);

        assertThat(verdict.status()).isEqualTo(ValidationStatus.REJECTED);
        assertThat(verdict.errors()).hasSize(1);
    }

    @Test
    void shouldRejectFutureDate() {
        RowValidator validator = validator(openWindow(), allMonthsOpen(),
                ImportedTransactions.none(), List.of(), false);

        RowValidator.Verdict verdict = validator.judge(row("TXN1", "2026-06-01"), NOW);

        assertThat(verdict.status()).isEqualTo(ValidationStatus.REJECTED);
    }

    /**
     * Both rules broken, one message - and it is the window's.
     *
     * <p>The window is the necessary condition and the month statuses are the stricter one; telling the
     * owner about the stricter rule for a date the window already refused gives them nothing to act on.
     */
    @Test
    void shouldReportOnlyTheFirstRefusalWhenDateBreaksTwoRules() {
        RowValidator validator = validator(windowFrom(YearMonth.of(2023, 1)), noMonthsOpen(),
                ImportedTransactions.none(), List.of(), true);

        RowValidator.Verdict verdict = validator.judge(row("TXN1", "2022-12-28"), NOW);

        assertThat(verdict.errors())
                .withFailMessage("one date, one message - and the window's, because it is checked first")
                .hasSize(1);
        assertThat(verdict.errors().getFirst())
                .doesNotContain("does not accept imports");
    }

    @Test
    void shouldRejectAttestedMonth() {
        RowValidator validator = validator(openWindow(),
                new MonthStatuses(CASH_FLOW, Map.of(YearMonth.of(2025, 6), MonthStatus.ATTESTED)),
                ImportedTransactions.none(), List.of(), true);

        RowValidator.Verdict verdict = validator.judge(row("TXN1", "2025-06-15"), NOW);

        assertThat(verdict.status()).isEqualTo(ValidationStatus.REJECTED);
        assertThat(verdict.errors().getFirst())
                .withFailMessage("the message names the month, so the owner knows which one")
                .contains("2025-06");
    }

    /**
     * During SETUP the historical months are being filled in, so their forecast status has nothing to
     * say about whether a row may enter. That is the rule the old module writes as skeleton.isOpen().
     */
    @Test
    void shouldNotConsultMonthStatusesInSetup() {
        RowValidator validator = validator(openWindow(), noMonthsOpen(),
                ImportedTransactions.none(), List.of(), false);

        assertThat(validator.judge(row("TXN1", "2025-06-15"), NOW).status())
                .isEqualTo(ValidationStatus.VALID);
    }

    @Test
    void shouldAcceptRowInsideTheWindow() {
        RowValidator validator = validator(openWindow(), allMonthsOpen(),
                ImportedTransactions.none(), List.of(), true);

        RowValidator.Verdict verdict = validator.judge(row("TXN1", "2025-06-15"), NOW);

        assertThat(verdict.status()).isEqualTo(ValidationStatus.VALID);
        assertThat(verdict.errors()).isEmpty();
        assertThat(verdict.duplicateOfCashChangeId()).isNull();
    }

    /**
     * Task M7: a row in a currency the cash flow does not hold is refused, not absorbed.
     *
     * <p>The guard existed from X7 and had no caller until now - {@code refusalFor(Money)} on the
     * skeleton, sibling of the {@code isSameAccount} M8 wired up. Until then {@code Money.plus} kept the
     * cash flow's currency and took the row's amount, so 22.14 EUR entered a PLN cash flow as 22.14 PLN
     * and surfaced as a balance mismatch at attestation with nothing pointing at the cause.
     */
    @Test
    void shouldRejectARowInAnotherCurrency() {
        RowValidator validator = validator(openWindow(), allMonthsOpen(), ImportedTransactions.none(),
                List.of(), false, "PLN");

        RowValidator.Verdict verdict = validator.judge(inCurrency("EUR"), NOW);

        assertThat(verdict.status()).isEqualTo(ValidationStatus.REJECTED);
        assertThat(verdict.errors())
                .as("the message names both currencies - the owner decides which is the mistake")
                .anySatisfy(reason -> assertThat(reason).contains("EUR").contains("PLN"));
    }

    @Test
    void shouldAcceptARowInTheCashFlowsOwnCurrency() {
        RowValidator validator = validator(openWindow(), allMonthsOpen(), ImportedTransactions.none(),
                List.of(), false, "PLN");

        assertThat(validator.judge(inCurrency("PLN"), NOW).status())
                .isEqualTo(ValidationStatus.VALID);
    }

    /**
     * The currency is judged before the duplicate check, and this pins that order.
     *
     * <p>A row the cash flow cannot hold is not a candidate for being anything here, not even for being
     * something it has already seen - and reporting "already imported" for a row in the wrong currency
     * would tell the owner to do nothing about a row that should never have gone in.
     */
    @Test
    void shouldJudgeCurrencyBeforeAskingWhetherTheRowIsADuplicate() {
        CanonicalRow foreign = inCurrency("EUR");
        RowValidator validator = validator(openWindow(), allMonthsOpen(),
                new ImportedTransactions(Map.of(foreign.bankTransactionId(),
                        CashChangeId.of("CC1000000001"))),
                List.of(), false, "PLN");

        assertThat(validator.judge(foreign, NOW).status())
                .withFailMessage("the duplicate check answered first, so a foreign-currency row reads "
                        + "as business as usual")
                .isEqualTo(ValidationStatus.REJECTED);
    }

    private static CanonicalRow inCurrency(String currency) {
        return new CanonicalRow(BankTransactionId.of("TXN-CUR-" + currency), "HOTEL BERLIN", null,
                "Płatności kartą", new BigDecimal("22.14"), currency, Type.OUTFLOW,
                LocalDate.parse("2025-06-01"), null, THIS_CASH_FLOWS_ACCOUNT, null, "HOTEL", 0.9,
                PaymentMethod.CARD, TransactionClassification.MERCHANT, null, null);
    }

    // ————————————————————————————————————————————————————— self-transfer

    @Test
    void shouldDetectSelfTransferByOwnedIban() {
        RowValidator validator = validator(openWindow(), allMonthsOpen(), ImportedTransactions.none(),
                List.of("PL61109010140000071219812874", "PL11", "DE89370400440532013000"), false);

        RowValidator.Verdict verdict = validator.judge(
                transfer("PL93187010452083105656550001", "PL61109010140000071219812874"), NOW);

        assertThat(verdict.selfTransfer()).isTrue();
        assertThat(verdict.groupKey().value())
                .withFailMessage("one group for every movement between the owner's own accounts")
                .isEqualTo("SELF_TRANSFER");
    }

    @Test
    void shouldNotDetectSelfTransferForForeignIban() {
        RowValidator validator = validator(openWindow(), allMonthsOpen(), ImportedTransactions.none(),
                List.of("PL61109010140000071219812874"), false);

        assertThat(validator.judge(transfer("PL93187010452083105656550001", "PL99STRANGER"), NOW)
                .selfTransfer()).isFalse();
    }

    @Test
    void shouldIgnoreBlankCounterparty() {
        RowValidator validator = validator(openWindow(), allMonthsOpen(), ImportedTransactions.none(),
                List.of("PL61109010140000071219812874"), false);

        assertThat(validator.judge(transfer(null, null), NOW).selfTransfer()).isFalse();
        assertThat(validator.judge(transfer("  ", "  "), NOW).selfTransfer()).isFalse();
    }

    /** Documented behaviour of the AI that writes these files, not a hypothetical. */
    @Test
    void shouldDetectSelfTransferWhenAiSwappedColumns() {
        RowValidator validator = validator(openWindow(), allMonthsOpen(), ImportedTransactions.none(),
                List.of("PL61109010140000071219812874"), false);

        RowValidator.Verdict verdict = validator.judge(
                transfer("PL61109010140000071219812874", null), NOW);

        assertThat(verdict.selfTransfer())
                .withFailMessage("an OUTFLOW with the owned account in the source column is still a "
                        + "self-transfer - counterpartyAccount falls back")
                .isTrue();
    }

    /**
     * The spellings themselves are pinned where the rule now lives, in {@code OwnedAccountsTest}.
     *
     * <p>What this one keeps is that the validator asks the right question at all - with the real
     * normalisation behind it, not a copy.
     */
    @Test
    void shouldRecogniseTheSameAccountHoweverItIsSpelled() {
        RowValidator validator = validator(openWindow(), allMonthsOpen(), ImportedTransactions.none(),
                List.of("PL61109010140000071219812874"), false);

        assertThat(validator.judge(transfer("x", "61109010140000071219812874"), NOW).selfTransfer())
                .isTrue();
    }

    @Test
    void shouldFindNoSelfTransfersWhenTheOwnerHasNoKnownAccounts() {
        RowValidator validator = validator(openWindow(), allMonthsOpen(), ImportedTransactions.none(),
                List.of(), false);

        assertThat(validator.judge(transfer("x", "PL61109010140000071219812874"), NOW).selfTransfer())
                .withFailMessage("under-detecting is visible; mis-detecting is not")
                .isFalse();
    }

    // ————————————————————————————————————————————————————— grouping

    @Test
    void shouldGroupAutoCategorizableRowsByTheClassificationWord() {
        RowValidator validator = validator(openWindow(), allMonthsOpen(), ImportedTransactions.none(),
                List.of(), false);

        RowValidator.Verdict kirFee = validator.judge(
                fee("TXN1", "Prowizja KIR", TransactionClassification.BANK_FEE), NOW);
        RowValidator.Verdict cardFee = validator.judge(
                fee("TXN2", "Opłata za kartę", TransactionClassification.BANK_FEE), NOW);

        assertThat(kirFee.groupKey()).isEqualTo(cardFee.groupKey());
        assertThat(kirFee.groupKey().value()).isEqualTo("CLASS|BANK_FEE");
    }

    @Test
    void shouldGroupMerchantRowsByMerchantAndBankCategory() {
        RowValidator validator = validator(openWindow(), allMonthsOpen(), ImportedTransactions.none(),
                List.of(), false);

        assertThat(validator.judge(row("TXN1", "2025-06-15"), NOW).groupKey().value())
                .contains("MERCHANT").contains("ŻABKA").contains("OUTFLOW");
    }

    // ————————————————————————————————————————————————————— fixtures

    /** The cash flow under test is for an account none of these fixtures names as a counterparty. */
    private static final String THIS_CASH_FLOWS_ACCOUNT = "PL93187010452083105656550001";

    private static RowValidator validator(ImportWindow window, MonthStatuses months,
                                          ImportedTransactions imported, List<String> owned,
                                          boolean cashFlowIsOpen) {
        return validator(window, months, imported, owned, cashFlowIsOpen, "PLN");
    }

    /**
     * The validator now takes the whole skeleton, so the window handed in here is rebuilt into one -
     * the phase comes from {@code cashFlowIsOpen} rather than from the window, which is what the real
     * view does too.
     */
    private static RowValidator validator(ImportWindow window, MonthStatuses months,
                                          ImportedTransactions imported, List<String> owned,
                                          boolean cashFlowIsOpen, String cashFlowCurrency) {
        CashFlowSkeletonView skeleton = new CashFlowSkeletonView(CASH_FLOW,
                UserId.of("U10000001"),
                cashFlowIsOpen ? CashFlowSkeletonView.LifecyclePhase.OPEN
                        : CashFlowSkeletonView.LifecyclePhase.SETUP,
                window.activePeriod(), window.startPeriod(),
                new BankAccountId(THIS_CASH_FLOWS_ACCOUNT), Currency.of(cashFlowCurrency),
                List.of(), List.of());

        return new RowValidator(skeleton, months, imported, OwnedAccounts.of(owned));
    }

    /**
     * A bank fee has no counterparty, so {@code counterpartyAccount()} falls back to the owner's own
     * column - and that must not read as a transfer between the owner's accounts.
     *
     * <p>Found when M8 forced a cash flow and its statement to name the same account: 30 of the Nest
     * fixture's 31 counterparty-less rows are bank fees, and every one of them became a self-transfer,
     * which takes a fee out of spending altogether.
     */
    @Test
    void shouldNotCallAFeeWithNoCounterpartyASelfTransfer() {
        RowValidator validator = validator(openWindow(), allMonthsOpen(), ImportedTransactions.none(),
                List.of(THIS_CASH_FLOWS_ACCOUNT), false);

        RowValidator.Verdict verdict =
                validator.judge(transfer(THIS_CASH_FLOWS_ACCOUNT, null), NOW);

        assertThat(verdict.selfTransfer())
                .withFailMessage("the fallback handed back this cash flow's own account, which is not "
                        + "another account of the owner's - a fee is spending")
                .isFalse();
    }

    private static ImportWindow openWindow() {
        return windowFrom(YearMonth.of(2020, 1));
    }

    private static ImportWindow windowFrom(YearMonth startPeriod) {
        return new ImportWindow(CASH_FLOW, CashFlowSkeletonView.LifecyclePhase.SETUP,
                YearMonth.of(2026, 1), startPeriod);
    }

    private static MonthStatuses allMonthsOpen() {
        return new MonthStatuses(CASH_FLOW, Map.of(YearMonth.of(2025, 6), MonthStatus.ACTIVE));
    }

    private static MonthStatuses noMonthsOpen() {
        return MonthStatuses.none(CASH_FLOW);
    }

    private static ImportedTransactions imported(String bankTransactionId, String cashChangeId) {
        return new ImportedTransactions(
                Map.of(BankTransactionId.of(bankTransactionId), CashChangeId.of(cashChangeId)));
    }

    private static CanonicalRow row(String id, String date) {
        return new CanonicalRow(BankTransactionId.of(id), "ŻABKA POLSKA 4521", null, "Zakupy kartą",
                new BigDecimal("21.99"), "PLN", Type.OUTFLOW, LocalDate.parse(date), null,
                null, null, "ŻABKA", 0.92, PaymentMethod.CARD, TransactionClassification.MERCHANT,
                null, null);
    }

    private static CanonicalRow fee(String id, String name, TransactionClassification classification) {
        return new CanonicalRow(BankTransactionId.of(id), name, null, "Opłaty i prowizje", new BigDecimal("10.00"), "PLN",
                Type.OUTFLOW, LocalDate.parse("2025-06-15"), null, null, null, null, null,
                PaymentMethod.OTHER, classification, null, null);
    }

    private static CanonicalRow transfer(String source, String target) {
        return new CanonicalRow(BankTransactionId.of("TXN-T"), "Przelew własny", null, "Przelewy",
                new BigDecimal("500.00"), "PLN", Type.OUTFLOW, LocalDate.parse("2025-06-15"), null,
                source, target, null, null, PaymentMethod.TRANSFER, TransactionClassification.MERCHANT,
                null, null);
    }

    static {
        assertThat(ZoneOffset.UTC).isNotNull();
    }
}
