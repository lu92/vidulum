package com.multi.vidulum.ingestion;

import com.multi.vidulum.bank_data_ai_categorization.api.TransactionCategorizationApi;
import com.multi.vidulum.config.DeterministicCategorizationApi;
import com.multi.vidulum.config.FixedClockConfig;
import com.multi.vidulum.ingestion.actor.CashFlowHttpActor;
import com.multi.vidulum.ingestion.actor.ForecastHttpActor;
import com.multi.vidulum.ingestion.actor.IngestionHttpActor;
import com.multi.vidulum.ingestion_conductor.domain.DomainIngestionSessionRepository;
import com.multi.vidulum.security.auth.AuthenticationResponse;
import com.multi.vidulum.security.auth.RegisterRequest;
import com.multi.vidulum.shared.DataCleaner;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.test.utils.ContainerTestUtils;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.KafkaContainer;
import org.testcontainers.containers.MongoDBContainer;
import org.testcontainers.utility.DockerImageName;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The base every ingestion test that needs a running system sits on.
 *
 * <p>What only a running server shows: HTTP status codes, serialisation across a broker, Mongo indexes
 * and TTL, Kafka, recovery. Everything a component test can say is said in the module that owns it -
 * the conductor runs 868 tests in seconds with no Docker, and that only stays true if nothing migrates
 * here for convenience.
 *
 * <h2>Containers are started once, for the whole module</h2>
 *
 * <p>Static initialiser, not {@code @Container}: twelve test classes each raising their own Mongo and
 * Kafka would spend minutes on nothing, and the DoD for this module is a full run under five minutes.
 * The cost is that the data survives between classes, which is what {@link #clearIngestionData()}
 * handles - see below.
 *
 * <h2>The transport is in-process, and that is the honest default</h2>
 *
 * <p>Kafka is running - the cash flow's own events need it - but the saga's steps travel in process
 * unless a test says otherwise. Parity between the two transports is {@code T9}'s subject.
 *
 * <p><b>In process means synchronous, and that is not a detail.</b> The chain is
 * {@code dispatch → the worker's method → publish the reply → the booking handler → the saga →
 * dispatch}, all on the request thread - so the entire saga runs <i>inside</i> the POST that started
 * it, and a step that fails takes the HTTP response with it. The {@code 202 Accepted} the endpoint
 * promises is therefore only truthful on the Kafka transport, where a dispatch is a publish and
 * nothing more. A scenario asserting that the owner may close the tab has to say
 * {@code vidulum.ingestion.step.transport=kafka}.
 *
 * <h2>Before you add a scenario</h2>
 *
 * <p><b>Nine of the twelve sockets still have no worker.</b> Staging answers VALIDATE,
 * cashflow-writer answers PROVISION_CATEGORIES and IMPORT; RESOLVE, CLASSIFY, LEARN,
 * APPLY_RESOLUTION, MARK_IMPORTED, CONFIRM_BALANCE and the three compensating steps are sockets with
 * nothing plugged in. A flow started today therefore stops after VALIDATE, waiting for a reply that
 * nobody will send. That is not a defect in this module and not something to work around with a
 * double: it is why {@code T3} depends on {@code Z4} and the R-tasks, and why this task delivers the
 * base and no scenarios.
 */
@Slf4j
@SpringBootTest(
        classes = {FixedClockConfig.class, IngestionIntegrationTest.StubbedClassifier.class},
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT
)
@ActiveProfiles("test")
@AutoConfigureTestRestTemplate
public abstract class IngestionIntegrationTest {

    protected static final MongoDBContainer mongo;
    protected static final KafkaContainer kafka;

    static {
        mongo = new MongoDBContainer("mongo:8.0.4");
        mongo.start();

        kafka = new KafkaContainer(DockerImageName.parse("confluentinc/cp-kafka:7.8.1"));
        kafka.start();

        log.info("IngestionIntegrationTest - containers up - MongoDB: {}, Kafka: {}",
                mongo.getReplicaSetUrl(), kafka.getBootstrapServers());
    }

    @DynamicPropertySource
    static void containerProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.mongodb.uri", mongo::getReplicaSetUrl);
        registry.add("mongodb.port", mongo::getFirstMappedPort);
        registry.add("spring.kafka.bootstrap-servers", kafka::getBootstrapServers);
        // Indexes and TTL are part of what this module exists to assert, and annotations create
        // nothing without this - it has defaulted to false since Boot 3.0.
        registry.add("spring.data.mongodb.auto-index-creation", () -> "true");
    }

    // ——————————————————————————————————————————————————— the server

    @LocalServerPort
    protected int port;

    @Autowired
    protected TestRestTemplate restTemplate;

    @Autowired
    private KafkaListenerEndpointRegistry kafkaListeners;

    @Autowired
    protected DomainIngestionSessionRepository sessionRepository;

    @Autowired
    protected DeterministicCategorizationApi classifier;

    /**
     * Every cleaner in the context.
     *
     * <p>Collected as a list for the same reason {@code VidulumApplication} does: a new
     * {@code @Document} that forgets its cleaner leaves data behind, and with containers shared across
     * classes that data becomes somebody else's failing assertion two classes later.
     */
    @Autowired
    private List<DataCleaner> cleaners;

    @Autowired
    private org.springframework.data.mongodb.core.MongoTemplate mongoTemplate;

    // ——————————————————————————————————————————————————— actors

    protected IngestionHttpActor ingestion;
    protected CashFlowHttpActor cashFlow;
    protected ForecastHttpActor forecast;

    @BeforeEach
    void prepareActorsAndClearState() {
        ingestion = new IngestionHttpActor(restTemplate, this::authorisedHeaders);
        cashFlow = new CashFlowHttpActor(restTemplate, this::authorisedHeaders);
        forecast = new ForecastHttpActor(restTemplate, this::authorisedHeaders);
        clearIngestionData();
        classifier.reset();
    }

    /**
     * Empty every collection before each test.
     *
     * <p>Empty, never drop: {@code dropCollection} takes the indexes with it, and these tests assert
     * on indexes. That rule is on the {@code DataCleaner} interface for a reason - the uniqueness task
     * it was learnt on survived the tests and not the container.
     */
    protected void clearIngestionData() {
        cleaners.forEach(cleaner -> cleaner.clean(mongoTemplate));
    }

    // ——————————————————————————————————————————————————— who the caller is

    protected String accessToken;
    protected String userId;

    /** The user id comes from the JWT everywhere in this family, never from a request body. */
    protected void registerAndAuthenticate() {
        String username = "ingestion_" + UUID.randomUUID().toString().substring(0, 8);

        ResponseEntity<AuthenticationResponse> response = restTemplate.postForEntity(
                Endpoints.REGISTER,
                RegisterRequest.builder()
                        .username(username)
                        .email(username + "@test.com")
                        .password("SecurePassword123!")
                        .build(),
                AuthenticationResponse.class);

        assertThat(response.getStatusCode())
                .as("registering %s should succeed", username)
                .isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();

        this.accessToken = response.getBody().getAccessToken();
        this.userId = response.getBody().getUserId();
    }

    protected HttpHeaders authorisedHeaders() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (accessToken != null) {
            headers.setBearerAuth(accessToken);
        }
        return headers;
    }

    protected HttpHeaders headersOfSomebodyElse() {
        String mine = accessToken;
        String myId = userId;
        registerAndAuthenticate();
        HttpHeaders theirs = authorisedHeaders();
        this.accessToken = mine;
        this.userId = myId;
        return theirs;
    }

    // ——————————————————————————————————————————————————— the fixtures

    /**
     * The 17-column canonical fixtures from K12, read where they already are.
     *
     * <p>Not copied here: {@code GoldenCanonicalFileTest} in {@code ingestion-intake} already reads
     * them by relative path, and 300 KB of CSV in two places is 300 KB that can drift. One statement
     * regenerated and the other not would make two modules disagree about what "the fixture" is, and
     * nothing would say so.
     *
     * <p><b>Not</b> the raw {@code nestbank_lista_operacji_*.csv} that also sits in the repository -
     * that one is a bank's own export and goes through the AI adapter first.
     */
    private static final Path FIXTURES = Paths.get("..", "vidulum-cashflow-tests",
            "src", "test", "resources", "canonical");

    /** Nest Bank: 402 rows, PLN, 2023-01-13 … 2025-12-31, and it carries a running balance. */
    protected byte[] goldenCanonicalCsv() {
        return fixture("nestbank-canonical.csv");
    }

    /**
     * Pekao: 791 rows, card-heavy, and the one that sets the test clock.
     *
     * <p>It runs to <b>2026-01-09</b>, which is why {@link FixedClockConfig} freezes time in 2026 and
     * not in 2022 like the cashflow module does.
     */
    protected byte[] cardHeavyCanonicalCsv() {
        return fixture("pekao-canonical.csv");
    }

    protected byte[] fixture(String name) {
        Path path = FIXTURES.resolve(name);
        try {
            return Files.readAllBytes(path);
        } catch (IOException cannotRead) {
            throw new IllegalStateException("cannot read the canonical fixture at "
                    + path.toAbsolutePath() + " - K12 generates these into vidulum-cashflow-tests",
                    cannotRead);
        }
    }

    // ——————————————————————————————————————————————————— waiting

    /**
     * Wait until every running listener has partitions, so a produced message is not lost to a
     * consumer that has not joined yet.
     *
     * <p>Containers that are not running are skipped, which is the normal state of the saga's twelve
     * sockets: they are gated by {@code autoStartup} and stay stopped while the transport is
     * in-process.
     */
    protected void waitForKafkaListeners() {
        kafkaListeners.getListenerContainers().forEach(container -> {
            if (container.isRunning()) {
                try {
                    ContainerTestUtils.waitForAssignment(container, 1);
                } catch (IllegalStateException noAssignment) {
                    log.debug("no partition wait for {}: {}", container.getListenerId(),
                            noAssignment.getMessage());
                }
            }
        });
    }

    /**
     * The classifier, substituted for the whole module.
     *
     * <p>{@code @Primary} over nothing, in fact - the real implementation is not on the classpath at
     * all, which is deliberate: it is the only module in the repository with spring-ai, and leaving it
     * out keeps both the API keys and a page of auto-configuration exclusions out of this context.
     */
    @TestConfiguration
    public static class StubbedClassifier {

        @Bean
        @Primary
        public DeterministicCategorizationApi deterministicCategorizationApi() {
            return new DeterministicCategorizationApi();
        }

        @Bean
        public TransactionCategorizationApi transactionCategorizationApi(
                DeterministicCategorizationApi stub) {
            return stub;
        }
    }
}
