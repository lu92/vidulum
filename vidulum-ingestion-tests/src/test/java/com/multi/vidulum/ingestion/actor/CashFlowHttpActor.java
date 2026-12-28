package com.multi.vidulum.ingestion.actor;

import com.multi.vidulum.cashflow.app.CashFlowDto;
import com.multi.vidulum.common.Money;
import com.multi.vidulum.ingestion.Endpoints;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import java.math.BigDecimal;
import java.util.function.Supplier;

/**
 * The cash flow an ingestion imports into, driven over HTTP like the browser does.
 *
 * <p>Over HTTP rather than through {@code CashFlowModuleApi}, even though this context wires the real
 * implementation: the point of this module is the tests that need a running server, and a cash flow
 * created in process would not prove that the two sides agree on a payload. The ingestion flow's own
 * calls still go through the contract - that is production's path, and it stays untouched.
 *
 * <p>Only the four endpoints an ingestion scenario needs. The rest of {@code /cash-flow} is covered
 * where it belongs, in {@code vidulum-cashflow-tests}.
 */
public class CashFlowHttpActor {

    /**
     * The account the Nest fixture is actually about - named by all 402 of its rows.
     *
     * <p><b>This constant used to be an unrelated IBAN</b> whose javadoc claimed the fixtures belonged
     * to it. They do not, and nothing checked: until M8 nobody compared a statement's account with the
     * cash flow's, so a test could import Nest's statement into a cash flow for a different account and
     * pass. Since M8 that is refused, and a fixture now has to be paired with the cash flow it belongs
     * to - as it would be in life.
     *
     * <p>Validation is strict - {@code PL} plus two check digits plus twenty-two digits - so an
     * invented number answers {@code INVALID_BANK_ACCOUNT} rather than failing later and vaguely.
     */
    public static final String NEST_IBAN = "PL93187010452083105656550001";

    /**
     * The account the Pekao fixture is about - named by 784 of its 791 rows.
     *
     * <p>The other seven name two further accounts, which is why {@code StatementAccount} decides by
     * majority rather than by agreement.
     */
    public static final String PEKAO_IBAN = "PL98124014441111001078171074";

    private final TestRestTemplate http;
    private final Supplier<HttpHeaders> authorised;

    public CashFlowHttpActor(TestRestTemplate http, Supplier<HttpHeaders> authorised) {
        this.http = http;
        this.authorised = authorised;
    }

    /**
     * A cash flow with historical months, which is the only kind an import can go into.
     *
     * @param startPeriod <b>the month of the oldest row in the file</b>. A cash flow creates its
     *                    historical months from here to now, and a transaction dated before it is
     *                    rejected - so getting this wrong turns an import into 402 rejections and a
     *                    test that proves nothing
     */
    public ResponseEntity<String> createWithHistory(String userId, String name, String startPeriod,
                                                    Money initialBalance, String iban) {
        CashFlowDto.CreateCashFlowWithHistoryJson request =
                CashFlowDto.CreateCashFlowWithHistoryJson.builder()
                        .userId(userId)
                        .name(name)
                        .description("created by an ingestion test")
                        .bankAccount(CashFlowDto.BankAccountJson.builder()
                                .bankName("Nest Bank")
                                .bankAccountNumber(CashFlowDto.BankAccountNumberJson.builder()
                                        .account(iban)
                                        .denomination(CashFlowDto.CurrencyJson.builder()
                                                .id(initialBalance.getCurrency())
                                                .build())
                                        .build())
                                .balance(money(initialBalance))
                                .build())
                        .startPeriod(startPeriod)
                        .initialBalance(money(initialBalance))
                        .build();

        return http.exchange(Endpoints.CashFlow.WITH_HISTORY, HttpMethod.POST,
                new HttpEntity<>(request, authorised.get()), String.class);
    }

    public ResponseEntity<CashFlowDto.CashFlowSummaryJson> get(String cashFlowId) {
        return http.exchange(Endpoints.CashFlow.one(cashFlowId), HttpMethod.GET,
                new HttpEntity<>(authorised.get()), CashFlowDto.CashFlowSummaryJson.class);
    }

    /**
     * Attest the historical import, which is what takes a cash flow out of SETUP.
     *
     * @param confirmedBalance the last row's running balance from the statement - 76 047,25 PLN for
     *                         the Nest fixture. A different number answers
     *                         {@code CASHFLOW_BALANCE_MISMATCH}, which is the check working
     */
    public ResponseEntity<String> attest(String cashFlowId, Money confirmedBalance,
                                         boolean force, boolean createAdjustment) {
        CashFlowDto.AttestHistoricalImportJson request =
                CashFlowDto.AttestHistoricalImportJson.builder()
                        .confirmedBalance(confirmedBalance)
                        .forceAttestation(force)
                        .createAdjustment(createAdjustment)
                        .build();

        return http.exchange(Endpoints.CashFlow.attestHistoricalImport(cashFlowId),
                HttpMethod.POST, new HttpEntity<>(request, authorised.get()), String.class);
    }

    private static CashFlowDto.MoneyJson money(Money amount) {
        return CashFlowDto.MoneyJson.builder()
                .amount(new BigDecimal(amount.getAmount().toPlainString()))
                .currency(amount.getCurrency())
                .build();
    }
}
