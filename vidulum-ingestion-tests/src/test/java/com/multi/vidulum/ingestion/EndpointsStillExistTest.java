package com.multi.vidulum.ingestion;

import org.junit.jupiter.api.DisplayName;
import com.multi.vidulum.common.Money;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.math.BigDecimal;
import java.util.List;

import static com.multi.vidulum.ingestion.actor.CashFlowHttpActor.FIXTURE_IBAN;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The URLs in {@link Endpoints} are a copy of somebody else's {@code @RequestMapping}s. This is what
 * fails when the copy goes stale.
 *
 * <p>It is the same rule the family already follows for {@code TransactionClassification}:
 * <b>duplication across a text boundary needs a test, not a module</b>, because the tolerance that
 * makes drift safe is also what makes it silent. A renamed endpoint would otherwise show up as every
 * scenario failing on an unrelated assertion, with the real cause three layers down.
 *
 * <h2>Why 404 is the only thing asserted</h2>
 *
 * <p>Asking whether the route <i>exists</i> is a different question from whether it behaves, and only
 * the first one belongs here. So each path is called the way an actor calls it and the answer must be
 * anything but {@code 404} - a 400 for a missing body, a 403, a 409, all of them prove the route is
 * mapped. Asserting a status per endpoint would duplicate the scenarios that own those statuses, and
 * would have to be rewritten every time one of them legitimately changed.
 *
 * <p><b>Every path is built from a cash flow that exists</b>, and the first version of this test is why.
 * It used a made-up id on the theory that a mapped route answers about the missing resource rather than
 * about the missing route - and promptly failed on {@code GET /cash-flow/cf=CF99999999} and the
 * forecast, because for those two the missing-resource answer <i>is</i> a 404. The theory was wrong for
 * exactly the endpoints it needed to be right for. With a real cash flow there is no ambiguity left: a
 * 404 can only mean the path is not mapped.
 *
 * <p>Deliberately not reflection over {@code RequestMappingHandlerMapping}: that reads the same
 * metadata the server was built from, so it would agree with a path this module can no longer reach -
 * for instance after a context-path or a filter changed. A request is the only check that includes
 * everything between the test and the controller.
 */
@DisplayName("Every URL the actors use is still mapped by the server")
class EndpointsStillExistTest extends IngestionIntegrationTest {

    @Test
    void shouldAnswerSomethingOtherThan404ForEveryPathAnActorBuilds() {
        registerAndAuthenticate();
        String cashFlowId = aCashFlowThatExists();
        awaitTheForecastProjection(cashFlowId);

        List<Call> calls = List.of(
                new Call(HttpMethod.GET, Endpoints.Ingestion.ofCashFlow(cashFlowId)),
                new Call(HttpMethod.POST, Endpoints.CashFlow.WITH_HISTORY),
                new Call(HttpMethod.GET, Endpoints.CashFlow.one(cashFlowId)),
                new Call(HttpMethod.POST, Endpoints.CashFlow.attestHistoricalImport(cashFlowId)),
                new Call(HttpMethod.GET, Endpoints.Forecast.of(cashFlowId)),
                new Call(HttpMethod.GET, Endpoints.Forecast.monthStatuses(cashFlowId)));

        assertThat(calls).allSatisfy(call -> {
            ResponseEntity<String> answer = restTemplate.exchange(call.path(), call.method(),
                    new HttpEntity<>(authorisedHeaders()), String.class);

            assertThat(answer.getStatusCode())
                    .withFailMessage("%s %s answered 404 on a cash flow that exists - the path in "
                                    + "Endpoints no longer matches a @RequestMapping, so every actor "
                                    + "using it is calling nothing",
                            call.method(), call.path())
                    .isNotEqualTo(HttpStatus.NOT_FOUND);
        });
    }

    /**
     * The forecast is a projection, so "the cash flow exists" is not yet "its forecast exists".
     *
     * <p>Learnt the hard way: this test asserted a non-404 for every path on a cash flow created a
     * moment earlier, and the forecast answered 404 - correctly. It is a separate read model fed over
     * Kafka by the {@code cash_flow} topic, so there is a window in which the cash flow is there and its
     * forecast is not. Waiting for it is what a UI does too; asserting without waiting made this test
     * flaky rather than wrong-headed, which is worse.
     */
    private void awaitTheForecastProjection(String cashFlowId) {
        org.awaitility.Awaitility.await("the forecast projection of " + cashFlowId)
                .atMost(java.time.Duration.ofSeconds(30))
                .pollInterval(java.time.Duration.ofMillis(200))
                .until(() -> forecast.get(cashFlowId).getStatusCode() != HttpStatus.NOT_FOUND);
    }

    /** A cash flow with historical months, because that is the only kind an import can go into. */
    private String aCashFlowThatExists() {
        ResponseEntity<String> created = cashFlow.createWithHistory(userId, "Endpoint check",
                "2023-01", Money.of(new BigDecimal("863.94"), "PLN"), FIXTURE_IBAN);

        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.OK);
        return created.getBody().replace("\"", "");
    }

    private record Call(HttpMethod method, String path) {
    }

    /** Registration is the one path every other test depends on before it can do anything. */
    @Test
    void shouldStillRegisterUsersWhereTheConstantSays() {
        registerAndAuthenticate();

        assertThat(accessToken).isNotBlank();
    }

    /**
     * Starting an ingestion is a multipart POST, so it is exercised where the body can be built.
     *
     * <p>Left to {@code IngestionTestBaseWorksTest} rather than faked here: a multipart request with no
     * file answers 400 whether or not the path is right, which would make this a test that cannot fail.
     */
    @Test
    void shouldLeaveTheMultipartStartToTheTestThatCanBuildOne() {
        assertThat(Endpoints.Ingestion.start("CF10000001", "AUTOPILOT"))
                .isEqualTo("/api/v2/ingestion?cashFlowId=CF10000001&autonomyLevel=AUTOPILOT");
        assertThat(Endpoints.Ingestion.start("CF10000001", null))
                .as("no policy means the recommended one, and no query parameter at all")
                .isEqualTo("/api/v2/ingestion?cashFlowId=CF10000001");
    }
}
