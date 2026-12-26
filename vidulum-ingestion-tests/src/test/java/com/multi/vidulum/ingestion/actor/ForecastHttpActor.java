package com.multi.vidulum.ingestion.actor;

import com.multi.vidulum.ingestion.Endpoints;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import java.util.Map;
import java.util.function.Supplier;

/**
 * The forecast, which is where an import has to show up for it to have worked.
 *
 * <p>It is a separate read model fed by Kafka, so a scenario asserting on it is asserting that the
 * events actually travelled - the one thing a component test cannot say. That is also why the
 * assertions on it need {@code Awaitility}: the projection is eventually consistent by design.
 *
 * <p>Typed as {@code Map} on purpose for now. The forecast's own JSON lives in
 * {@code cashflow_forecast_processor} and its shape is asserted in {@code vidulum-cashflow-tests};
 * repeating those records here would give this module an opinion about somebody else's payload. A
 * scenario that needs one field reads one field - and when several of them need the same ones, that
 * is the moment to give it a type rather than before.
 */
public class ForecastHttpActor {

    private final TestRestTemplate http;
    private final Supplier<HttpHeaders> authorised;

    public ForecastHttpActor(TestRestTemplate http, Supplier<HttpHeaders> authorised) {
        this.http = http;
        this.authorised = authorised;
    }

    public ResponseEntity<Map<String, Object>> get(String cashFlowId) {
        return http.exchange(Endpoints.Forecast.of(cashFlowId), HttpMethod.GET,
                new HttpEntity<>(authorised.get()), new ParameterizedTypeReference<>() {
                });
    }

    public ResponseEntity<Map<String, Object>> monthStatuses(String cashFlowId) {
        return http.exchange(Endpoints.Forecast.monthStatuses(cashFlowId),
                HttpMethod.GET, new HttpEntity<>(authorised.get()),
                new ParameterizedTypeReference<>() {
                });
    }
}
