package com.multi.vidulum;

import com.multi.vidulum.shared.cqrs.CqrsGatewayConfiguration;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

/**
 * Test-only Spring Boot application for the ingestion family. Not in any production JAR.
 *
 * <p>In {@code com.multi.vidulum} because {@code @SpringBootTest} finds its application by scanning
 * <b>upwards</b> from the test's own package - so this has to sit above
 * {@code com.multi.vidulum.ingestion_conductor} and the rest, not beside them.
 *
 * <p>The CQRS gateways come from the same configuration the production application imports, so these
 * tests cannot drift from how the gateways are assembled at runtime - including the part that matters
 * here: a gateway is built with no dependencies and handlers register afterwards, which is what lets
 * {@code IngestionRestController} and the saga coexist without a single {@code @Lazy}.
 */
@SpringBootApplication
@Import(CqrsGatewayConfiguration.class)
public class IngestionTestApplication {
}
