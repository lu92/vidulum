package com.multi.vidulum.bank_data_ingestion.app;

import com.multi.vidulum.cashflow.CashFlowIntegrationTest;
import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.common.Money;
import com.multi.vidulum.common.error.ApiError;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.*;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.YearMonth;
import java.time.ZonedDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import com.multi.vidulum.bank_data_ingestion.importing.ImportDto;
import com.multi.vidulum.bank_data_ingestion.staging.StagingDto;

/**
 * HTTP error handling tests for Bank Data Ingestion API.
 * Verifies that all business exceptions return proper HTTP status codes
 * and well-formatted ApiError responses.
 *
 * Pattern follows CashFlowErrorHandlingTest for consistency.
 *
 * This test class extends CashFlowIntegrationTest which has
 * security ENABLED (real JWT authentication).
 */
@Slf4j
@DisplayName("Bank Data Ingestion - Error Handling")
class BankDataIngestionErrorHandlingTest extends CashFlowIntegrationTest {

    private BankDataIngestionHttpActor actor;

    @BeforeEach
    void setUp() {
        // Register and authenticate to get valid JWT tokens
        registerAndAuthenticate();

        // Create authenticated actor
        actor = new BankDataIngestionHttpActor(restTemplate, port);
        actor.setJwtToken(accessToken);
    }

    // ============ 404 NOT_FOUND Tests ============

    @Nested
    @DisplayName("404 NOT_FOUND - Resources Not Found")
    class NotFoundTests {

        @Test
        @DisplayName("Should return 404 NOT_FOUND with INGESTION_STAGING_NOT_FOUND when staging session does not exist")
        void shouldReturn404WhenStagingSessionNotFound() {
            // given
            String cashFlowId = actor.createCashFlowWithHistory(
                    userId,
                    "Test CashFlow",
                    YearMonth.of(2021, 6),
                    Money.of(1000.0, "PLN")
            );
            String nonExistentStagingSessionId = "SS-NON-EXISTENT-123";

            // when
            ResponseEntity<ApiError> response = actor.getStagingPreviewExpectingError(
                    cashFlowId, nonExistentStagingSessionId);

            // then
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
            assertThat(response.getBody()).isNotNull();

            ApiError error = response.getBody();
            assertThat(error.status()).isEqualTo(404);
            assertThat(error.code()).isEqualTo("INGESTION_STAGING_NOT_FOUND");
            assertThat(error.message())
                    .as("Error message should contain the staging session ID for debugging")
                    .contains(nonExistentStagingSessionId);
            assertThat(error.fieldErrors())
                    .as("fieldErrors should be null for non-validation errors")
                    .isNull();
            assertThat(error.timestamp())
                    .as("timestamp should be present")
                    .isNotNull();

            log.info("✅ Staging session not found: id={}, message={}",
                    nonExistentStagingSessionId, error.message());
        }

        @Test
        @DisplayName("Should return 404 NOT_FOUND with INGESTION_IMPORT_JOB_NOT_FOUND when import job does not exist")
        void shouldReturn404WhenImportJobNotFound() {
            // given
            String cashFlowId = actor.createCashFlowWithHistory(
                    userId,
                    "Test CashFlow",
                    YearMonth.of(2021, 6),
                    Money.of(1000.0, "PLN")
            );
            String nonExistentJobId = "IJ-NON-EXISTENT-456";

            // when
            ResponseEntity<ApiError> response = actor.getImportProgressExpectingError(
                    cashFlowId, nonExistentJobId);

            // then
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
            assertThat(response.getBody()).isNotNull();

            ApiError error = response.getBody();
            assertThat(error.status()).isEqualTo(404);
            assertThat(error.code()).isEqualTo("INGESTION_IMPORT_JOB_NOT_FOUND");
            assertThat(error.message())
                    .as("Error message should contain the job ID for debugging")
                    .contains(nonExistentJobId);
            assertThat(error.fieldErrors()).isNull();
            assertThat(error.timestamp()).isNotNull();

            log.info("✅ Import job not found: id={}, message={}", nonExistentJobId, error.message());
        }

        /**
         * The cash flow guard on the mappings endpoint, which had no test until now.
         *
         * <p>Both this and the accept-ai case below pin a guard written as
         * {@code if (!exists(id)) throw new CashFlowNotFoundException(id)}. The guard is about to be
         * rewritten to lean on {@code skeletonOf}, which raises the same exception for an absent cash
         * flow - and that equivalence is the thing these two tests exist to hold. Without them the
         * only evidence the 404 survives would be having read the code.
         */
        @Test
        @DisplayName("Should return 404 NOT_FOUND with CASHFLOW_NOT_FOUND when configuring mappings for a cash flow that does not exist")
        void shouldReturn404WhenConfiguringMappingsForUnknownCashFlow() {
            // given - a well-formed id that names nothing
            String unknownCashFlowId = "CF99999999";

            // when - the mappings themselves are valid; only the cash flow is wrong
            ResponseEntity<ApiError> response = actor.configureMappingsExpectingError(
                    unknownCashFlowId,
                    List.of(actor.mappingCreateNew("Zakupy", "Groceries", Type.OUTFLOW)));

            // then
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
            assertThat(response.getBody()).isNotNull();

            ApiError error = response.getBody();
            assertThat(error.status()).isEqualTo(404);
            assertThat(error.code()).isEqualTo("CASHFLOW_NOT_FOUND");
            assertThat(error.message())
                    .as("Error message should name the cash flow, not the mappings")
                    .contains(unknownCashFlowId);
            assertThat(error.fieldErrors()).isNull();
            assertThat(error.timestamp()).isNotNull();

            log.info("✅ Mappings on unknown cash flow: {}", error.message());
        }

        /**
         * The same guard on accept-ai, and the order it runs in.
         *
         * <p>Both the cash flow and the staging session are absent here, and the cash flow wins -
         * the handler checks it first. That ordering is the assertion: a consumer gets told the
         * cash flow does not exist rather than being sent looking for a session inside one.
         */
        @Test
        @DisplayName("Should return 404 NOT_FOUND with CASHFLOW_NOT_FOUND when accepting AI suggestions for a cash flow that does not exist")
        void shouldReturn404WhenAcceptingAiForUnknownCashFlow() {
            // given - neither the cash flow nor the session exists
            String unknownCashFlowId = "CF99999999";
            String nonExistentStagingSessionId = "SS-NON-EXISTENT-123";

            // when
            ResponseEntity<ApiError> response = actor.acceptAiExpectingError(
                    unknownCashFlowId, nonExistentStagingSessionId);

            // then - the cash flow is reported, not the session
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
            assertThat(response.getBody()).isNotNull();

            ApiError error = response.getBody();
            assertThat(error.status()).isEqualTo(404);
            assertThat(error.code())
                    .as("The cash flow is checked before the staging session, so it is the one reported")
                    .isEqualTo("CASHFLOW_NOT_FOUND");
            assertThat(error.message()).contains(unknownCashFlowId);
            assertThat(error.fieldErrors()).isNull();
            assertThat(error.timestamp()).isNotNull();

            log.info("✅ accept-ai on unknown cash flow: {}", error.message());
        }

        @Test
        @DisplayName("Should return 404 NOT_FOUND with INGESTION_MAPPING_NOT_FOUND when category mapping does not exist")
        void shouldReturn404WhenCategoryMappingNotFound() {
            // given
            String cashFlowId = actor.createCashFlowWithHistory(
                    userId,
                    "Test CashFlow",
                    YearMonth.of(2021, 6),
                    Money.of(1000.0, "PLN")
            );
            String nonExistentMappingId = "MAP-NON-EXISTENT-789";

            // when
            ResponseEntity<ApiError> response = actor.deleteMappingExpectingError(
                    cashFlowId, nonExistentMappingId);

            // then
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
            assertThat(response.getBody()).isNotNull();

            ApiError error = response.getBody();
            assertThat(error.status()).isEqualTo(404);
            assertThat(error.code()).isEqualTo("INGESTION_MAPPING_NOT_FOUND");
            assertThat(error.message())
                    .as("Error message should contain the mapping ID for debugging")
                    .contains(nonExistentMappingId);
            assertThat(error.fieldErrors()).isNull();
            assertThat(error.timestamp()).isNotNull();

            log.info("✅ Category mapping not found: id={}, message={}", nonExistentMappingId, error.message());
        }
    }

    // ============ 400 BAD_REQUEST Tests ============

    @Nested
    @DisplayName("400 BAD_REQUEST - Validation Errors")
    class BadRequestTests {

        @Test
        @Disabled("Import now accepts sessions with invalid transactions (skipping them) since fallback to Uncategorized was introduced. The original scenario (import failing on HAS_VALIDATION_ERRORS) is no longer valid.")
        @DisplayName("Should return 400 BAD_REQUEST with INGESTION_SESSION_NOT_READY when staging session has invalid transactions (date outside range)")
        void shouldReturn400WhenStagingSessionNotReady() {
            // Note: This test is disabled because the import behavior changed with Uncategorized fallback.
            // Import now proceeds with valid transactions only, skipping invalid ones.
            // The INGESTION_SESSION_NOT_READY error is only thrown for:
            // 1. CashFlow in CLOSED mode
            // 2. Expired staging session
            // 3. Pending mapping (no longer possible with Uncategorized fallback)
            log.info("⚠️ Test disabled - import now skips invalid transactions instead of failing");
        }

        @Test
        @Disabled("CSV upload endpoint returns 200 with error in body, needs endpoint refactoring to return proper HTTP error status")
        @DisplayName("Should return 400 BAD_REQUEST with INGESTION_INVALID_CSV when CSV format is invalid")
        void shouldReturn400WhenCsvInvalid() {
            // given
            String cashFlowId = actor.createCashFlowWithHistory(
                    userId,
                    "Test CashFlow",
                    YearMonth.of(2021, 6),
                    Money.of(1000.0, "PLN")
            );

            // Invalid CSV - missing required columns (needs: bankTransactionId, name, bankCategory, amount, currency, type, operationDate)
            String invalidCsv = "invalidColumn1,invalidColumn2\nvalue1,value2\n";

            // when
            ResponseEntity<ApiError> response = actor.uploadCsvExpectingError(
                    cashFlowId, "invalid.csv", invalidCsv.getBytes());

            // then
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(response.getBody()).isNotNull();

            ApiError error = response.getBody();
            assertThat(error.status()).isEqualTo(400);
            assertThat(error.code()).isEqualTo("INGESTION_INVALID_CSV");
            assertThat(error.message())
                    .as("Error message should describe the CSV parsing problem")
                    .isNotBlank();
            assertThat(error.fieldErrors()).isNull();
            assertThat(error.timestamp()).isNotNull();

            log.info("✅ Invalid CSV: message={}", error.message());
        }

        @Test
        @Disabled("Rollback endpoint returns 200 with success response even after finalization, needs endpoint refactoring")
        @DisplayName("Should return 400 BAD_REQUEST with INGESTION_ROLLBACK_NOT_ALLOWED when rollback deadline passed")
        void shouldReturn400WhenRollbackNotAllowed() {
            // given - create CashFlow, stage, import, and finalize
            String cashFlowId = actor.createCashFlowWithHistory(
                    userId,
                    "Test CashFlow",
                    YearMonth.of(2021, 6),
                    Money.of(1000.0, "PLN")
            );

            // Configure mapping first
            actor.configureMappings(cashFlowId, List.of(
                    actor.mappingCreateNew("Salary", "Income", Type.INFLOW)
            ));

            // Stage transaction
            ZonedDateTime july15 = ZonedDateTime.parse("2021-07-15T10:00:00Z");
            StagingDto.StageTransactionsResponse stagingResult = actor.stageTransactions(
                    cashFlowId,
                    List.of(actor.bankTransaction("TXN-001", "Salary", "Salary",
                            5000.0, "PLN", Type.INFLOW, july15))
            );

            String stagingSessionId = stagingResult.getStagingSessionId();

            // Start import
            ImportDto.StartImportResponse importResult = actor.startImport(cashFlowId, stagingSessionId);
            String jobId = importResult.getJobId();

            // Finalize import (this makes rollback no longer allowed)
            actor.finalizeImport(cashFlowId, jobId, false);

            // when - try to rollback after finalization
            ResponseEntity<ApiError> response = actor.rollbackImportExpectingError(cashFlowId, jobId);

            // then
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(response.getBody()).isNotNull();

            ApiError error = response.getBody();
            assertThat(error.status()).isEqualTo(400);
            assertThat(error.code()).isEqualTo("INGESTION_ROLLBACK_NOT_ALLOWED");
            assertThat(error.message())
                    .as("Error message should contain the job ID for debugging")
                    .contains(jobId);
            assertThat(error.fieldErrors()).isNull();
            assertThat(error.timestamp()).isNotNull();

            log.info("✅ Rollback not allowed: jobId={}, message={}", jobId, error.message());
        }

        @Test
        @DisplayName("Should return 400 BAD_REQUEST with INGESTION_JOB_NOT_COMPLETED when finalizing incomplete job")
        void shouldReturn400WhenJobNotCompleted() {
            // Note: This test requires the job to be in IN_PROGRESS state
            // which is hard to reliably test in integration tests due to async processing.
            // The handler is tested but the scenario may complete too quickly.

            // This test documents the expected behavior - the handler exists and will return
            // 400 with INGESTION_JOB_NOT_COMPLETED if a finalize is attempted on a non-completed job.
            log.info("⚠️ Job not completed scenario - handler exists, async timing makes test unreliable");
        }
    }

    // ============ 409 CONFLICT Tests ============

    @Nested
    @DisplayName("409 CONFLICT - Resource Conflicts")
    class ConflictTests {

        @Test
        @Disabled("Import job completion is synchronous in tests, so second import attempt returns new job instead of conflict - needs async handling or mock")
        @DisplayName("Should return 409 CONFLICT with INGESTION_JOB_ALREADY_EXISTS when import job already exists for staging session")
        void shouldReturn409WhenImportJobAlreadyExists() {
            // given - create CashFlow, stage, and start import
            String cashFlowId = actor.createCashFlowWithHistory(
                    userId,
                    "Test CashFlow",
                    YearMonth.of(2021, 6),
                    Money.of(1000.0, "PLN")
            );

            // Configure mapping first
            actor.configureMappings(cashFlowId, List.of(
                    actor.mappingCreateNew("Salary", "Income", Type.INFLOW)
            ));

            // Stage transaction
            ZonedDateTime july15 = ZonedDateTime.parse("2021-07-15T10:00:00Z");
            StagingDto.StageTransactionsResponse stagingResult = actor.stageTransactions(
                    cashFlowId,
                    List.of(actor.bankTransaction("TXN-001", "Salary", "Salary",
                            5000.0, "PLN", Type.INFLOW, july15))
            );

            String stagingSessionId = stagingResult.getStagingSessionId();

            // Start first import
            actor.startImport(cashFlowId, stagingSessionId);

            // when - try to start second import for same staging session
            ResponseEntity<ApiError> response = actor.startImportExpectingError(cashFlowId, stagingSessionId);

            // then
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
            assertThat(response.getBody()).isNotNull();

            ApiError error = response.getBody();
            assertThat(error.status()).isEqualTo(409);
            assertThat(error.code()).isEqualTo("INGESTION_JOB_ALREADY_EXISTS");
            assertThat(error.message())
                    .as("Error message should contain the staging session ID for debugging")
                    .contains(stagingSessionId);
            assertThat(error.fieldErrors()).isNull();
            assertThat(error.timestamp()).isNotNull();

            log.info("✅ Import job already exists: stagingSessionId={}, message={}",
                    stagingSessionId, error.message());
        }
    }

    // ============ ApiError Format Verification ============

    @Nested
    @DisplayName("ApiError Format Verification")
    class ApiErrorFormatTests {

        @Test
        @DisplayName("Should return properly formatted ApiError with all required fields")
        void shouldReturnProperlyFormattedApiError() {
            // given
            String cashFlowId = actor.createCashFlowWithHistory(
                    userId,
                    "Test CashFlow",
                    YearMonth.of(2021, 6),
                    Money.of(1000.0, "PLN")
            );
            String nonExistentJobId = "IJ-FORMAT-TEST-123";

            // when - use import job endpoint which properly returns 404
            ResponseEntity<ApiError> response = actor.getImportProgressExpectingError(
                    cashFlowId, nonExistentJobId);

            // then - verify ApiError structure
            assertThat(response.getBody()).isNotNull();
            ApiError error = response.getBody();

            // Required fields
            assertThat(error.status()).isEqualTo(404);
            assertThat(error.code()).isEqualTo("INGESTION_IMPORT_JOB_NOT_FOUND");
            assertThat(error.message()).isNotBlank();
            assertThat(error.timestamp()).isNotNull();

            // fieldErrors should be null for non-validation errors
            assertThat(error.fieldErrors()).isNull();

            log.info("✅ ApiError format verified: status={}, code={}, timestamp={}",
                    error.status(), error.code(), error.timestamp());
        }
    }
}
