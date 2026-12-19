package com.multi.vidulum.ingestion_staging.app.commands.validate_rows;

import com.multi.vidulum.cashflow.api.forecast.MonthStatuses;
import com.multi.vidulum.cashflow.api.view.ImportWindow;
import com.multi.vidulum.cashflow.api.view.ImportedTransaction;
import com.multi.vidulum.cashflow.api.view.ImportedTransactions;
import com.multi.vidulum.common.error.BusinessException;
import com.multi.vidulum.ingestion_canonical.CanonicalRow;
import com.multi.vidulum.ingestion_canonical.GroupKey;
import com.multi.vidulum.ingestion_staging.api.ValidationStatus;

import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * What one row is, judged against everything the cash flow already knows.
 *
 * <p><b>The order of the checks is the contract, and it is frozen here.</b> A date can break two rules
 * at once, and which one is reported decides the {@code ErrorCode} an endpoint answers with - the
 * module being replaced has a test that depends on this to the point of explaining in a comment why it
 * cannot test {@code IMPORT_DATE_IN_FUTURE} in SETUP mode.
 *
 * <pre>
 * 1. duplicate        alreadyImported.find(bankTransactionId)       → DUPLICATE + the EXISTING id
 * 2. import window    skeleton.importWindow().refusalFor(date, now) → REJECTED, cashflow's own code
 * 3. month status     monthStatuses.acceptsImportAt(period)         → REJECTED  [ONLY if 2 passed]
 * 4. self-transfer    ownedAccounts.contains(counterparty)          → selfTransfer = true
 * 5. group            GroupKey.of(row, selfTransfer)
 * </pre>
 *
 * <p><b>Step 3 only when step 2 passed</b>, so one bad date produces one message rather than two. The
 * window is the necessary condition and the month statuses are the stricter one; asking the stricter
 * question about a date the window already refused tells the owner nothing they can act on.
 *
 * <p>Steps 0a and 0b of specification 05 - the statement belonging to another account, and a row in a
 * currency the cash flow does not hold - are tasks M8 and M7. They slot in ahead of step 1 and this
 * class is shaped so that they can: nothing here assumes the row has got this far for only one reason.
 *
 * <p>A pure function over four values the caller fetched once for the whole batch. That is what turns
 * 402 rows into three external questions rather than 1 206.
 */
public final class RowValidator {

    private final ImportWindow importWindow;
    private final MonthStatuses monthStatuses;
    private final ImportedTransactions alreadyImported;
    private final Set<String> ownedAccounts;
    private final boolean cashFlowIsOpen;

    public RowValidator(ImportWindow importWindow, MonthStatuses monthStatuses,
                        ImportedTransactions alreadyImported, List<String> ownedAccounts,
                        boolean cashFlowIsOpen) {
        this.importWindow = importWindow;
        this.monthStatuses = monthStatuses;
        this.alreadyImported = alreadyImported == null ? ImportedTransactions.none() : alreadyImported;
        this.ownedAccounts = ownedAccounts == null ? Set.of()
                : ownedAccounts.stream().map(RowValidator::comparable).collect(java.util.stream.Collectors
                .toUnmodifiableSet());
        this.cashFlowIsOpen = cashFlowIsOpen;
    }

    /** What this row is, and which group it belongs to. */
    public Verdict judge(CanonicalRow row, ZonedDateTime now) {
        boolean selfTransfer = isSelfTransfer(row);
        GroupKey groupKey = GroupKey.of(row, selfTransfer);
        ZonedDateTime paidDate = paidDateOf(row);

        // 1. Already in the cash flow. Not an error - "15 rows were already there" is information, and
        //    the id carried is the EXISTING cash change, so the owner can click it and see for
        //    themselves. The module being replaced records the incoming id here, which tells nobody
        //    anything.
        Optional<ImportedTransaction> existing =
                alreadyImported.find(row.bankTransactionId());
        if (existing.isPresent()) {
            return new Verdict(ValidationStatus.DUPLICATE, List.of("already imported"),
                    existing.get().cashChangeId().id(), selfTransfer, groupKey);
        }

        // 2. Cashflow's own rule, in cashflow's own words - one copy, evaluated locally against the
        //    window the skeleton carried in. It used to be two copies of five conditions that had
        //    already diverged.
        Optional<BusinessException> outsideWindow = importWindow.refusalFor(paidDate, now);
        if (outsideWindow.isPresent()) {
            return new Verdict(ValidationStatus.REJECTED,
                    List.of(outsideWindow.get().getMessage()), null, selfTransfer, groupKey);
        }

        // 3. Only now, and only when the cash flow is in service: during SETUP the historical months
        //    are being filled in, so their forecast status has nothing to say about whether a row may
        //    enter. That is the rule the module being replaced expresses as skeleton.isOpen().
        if (cashFlowIsOpen) {
            YearMonth period = YearMonth.from(paidDate);
            if (!monthStatuses.acceptsImportAt(period)) {
                return new Verdict(ValidationStatus.REJECTED,
                        List.of("month " + period + " does not accept imports"), null, selfTransfer,
                        groupKey);
            }
        }

        return new Verdict(ValidationStatus.VALID, List.of(), null, selfTransfer, groupKey);
    }

    /**
     * Whether the counterparty is one of the owner's own accounts.
     *
     * <p>Compared on letters and digits only, because one account is written three ways across the two
     * measured statements - a 26-digit national number, the same quoted by a spreadsheet export, and a
     * 28-character IBAN. The country prefix is dropped when only one side carries it, which is the same
     * normalisation {@code CashFlowSkeletonView.isSameAccount} performs for the statement's own account.
     */
    private boolean isSelfTransfer(CanonicalRow row) {
        String counterparty = row.counterpartyAccount();
        if (counterparty == null || counterparty.isBlank() || ownedAccounts.isEmpty()) {
            return false;
        }
        String candidate = comparable(counterparty);
        return ownedAccounts.contains(candidate)
                || ownedAccounts.stream().anyMatch(owned -> withoutCountry(owned).equals(withoutCountry(candidate)));
    }

    /**
     * The row's date as cashflow understands it.
     *
     * <p>Midnight UTC rather than the system default zone, deliberately: the canonical row carries a
     * {@code LocalDate} and nothing more, so any zone chosen here is an invention - and inventing the
     * <i>server's</i> zone is how one CSV produced different data per deployment, moving a transaction
     * into another month near a boundary. UTC is the one choice that does not vary with where the
     * application happens to run. Which of the two dates governs the month is task M9.
     */
    private static ZonedDateTime paidDateOf(CanonicalRow row) {
        return row.operationDate().atStartOfDay(ZoneOffset.UTC);
    }

    private static String comparable(String account) {
        return account == null ? "" : account.replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.ROOT);
    }

    private static String withoutCountry(String account) {
        return account.length() > 2 && Character.isLetter(account.charAt(0))
                && Character.isLetter(account.charAt(1))
                ? account.substring(2)
                : account;
    }

    /**
     * What became of one row.
     *
     * @param duplicateOfCashChangeId the <b>existing</b> cash change, not this row's own id
     */
    public record Verdict(ValidationStatus status, List<String> errors,
                          String duplicateOfCashChangeId, boolean selfTransfer, GroupKey groupKey) {

        public Verdict {
            errors = errors == null ? List.of() : List.copyOf(errors);
        }
    }
}
