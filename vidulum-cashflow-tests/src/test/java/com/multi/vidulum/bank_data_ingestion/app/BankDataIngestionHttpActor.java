package com.multi.vidulum.bank_data_ingestion.app;

import com.multi.vidulum.bank_data_ingestion.classification.ClassificationDto;
import com.multi.vidulum.bank_data_ingestion.importing.ImportDto;
import com.multi.vidulum.bank_data_ingestion.mappings.MappingsDto;
import com.multi.vidulum.bank_data_ingestion.mappings.domain.MappingAction;
import com.multi.vidulum.bank_data_ingestion.staging.StagingDto;
import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.cashflow.app.CashFlowDto;
import com.multi.vidulum.cashflow.domain.BankAccount;
import com.multi.vidulum.common.Currency;
import com.multi.vidulum.common.Money;
import com.multi.vidulum.common.error.ApiError;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.*;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import java.io.IOException;
import java.io.InputStream;
import java.time.YearMonth;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Actor for HTTP-based integration tests of bank-data-ingestion module.
 * Encapsulates REST API calls to both cashflow-service and bank-data-ingestion endpoints.
 *
 * This follows the same pattern as DualBudgetActor for consistency across tests.
 */
@Slf4j
public class BankDataIngestionHttpActor {

    private final TestRestTemplate restTemplate;
    private final String baseUrl;
    private String jwtToken;

    public BankDataIngestionHttpActor(TestRestTemplate restTemplate, int port) {
        this.restTemplate = restTemplate;
        this.baseUrl = "http://localhost:" + port;
    }

    /**
     * Sets the JWT token for authenticated requests.
     * All subsequent requests will include Authorization: Bearer header.
     *
     * @param token the JWT access token
     */
    public void setJwtToken(String token) {
        this.jwtToken = token;
        log.debug("JWT token set for BankDataIngestionHttpActor");
    }

    // ============ CashFlow Operations ============

    /**
     * Creates a CashFlow with history support via HTTP.
     * The CashFlow will be in SETUP mode, ready for historical data import.
     */
    public String createCashFlowWithHistory(String userId, String name, YearMonth startPeriod, Money initialBalance) {
        CashFlowDto.CreateCashFlowWithHistoryJson request = CashFlowDto.CreateCashFlowWithHistoryJson.builder()
                .userId(userId)
                .name(name)
                .description("CashFlow for HTTP integration testing")
                .bankAccount(CashFlowDto.BankAccountJson.from(BankAccount.fromIban(
                        "Test Bank",
                        "PL61109010140000071219812874",
                        Currency.of(initialBalance.getCurrency()),
                        Money.zero(initialBalance.getCurrency()),
                        null
                )))
                .startPeriod(startPeriod.toString())
                .initialBalance(CashFlowDto.MoneyJson.from(initialBalance))
                .build();

        ResponseEntity<String> response = restTemplate.exchange(
                baseUrl + "/cash-flow/with-history",
                HttpMethod.POST,
                new HttpEntity<>(request, jsonHeaders()),
                String.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        String cashFlowId = response.getBody();
        assertThat(cashFlowId).isNotNull().isNotEmpty();

        log.info("Created CashFlow with history via HTTP: id={}, name={}, startPeriod={}",
                cashFlowId, name, startPeriod);
        return cashFlowId;
    }

    /**
     * Gets CashFlow info via HTTP.
     */
    public CashFlowDto.CashFlowSummaryJson getCashFlow(String cashFlowId) {
        ResponseEntity<CashFlowDto.CashFlowSummaryJson> response = restTemplate.exchange(
                baseUrl + "/cash-flow/cf=" + cashFlowId,
                HttpMethod.GET,
                new HttpEntity<>(jsonHeaders()),
                CashFlowDto.CashFlowSummaryJson.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return response.getBody();
    }

    /**
     * Gets CashFlow info as a raw Map (useful when avoiding serialization issues).
     */
    public Map<String, Object> getCashFlowAsMap(String cashFlowId) {
        ResponseEntity<Map> response = restTemplate.exchange(
                baseUrl + "/cash-flow/cf=" + cashFlowId,
                HttpMethod.GET,
                new HttpEntity<>(jsonHeaders()),
                Map.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return response.getBody();
    }

    /**
     * Creates a category in a CashFlow via HTTP.
     */
    public void createCategory(String cashFlowId, String categoryName, Type type) {
        createCategory(cashFlowId, categoryName, null, type);
    }

    /**
     * Creates a subcategory in a CashFlow via HTTP.
     * Uses isImport=true to allow category creation in SETUP mode (for import testing).
     */
    public void createCategory(String cashFlowId, String categoryName, String parentCategoryName, Type type) {
        CashFlowDto.CreateCategoryJson request = CashFlowDto.CreateCategoryJson.builder()
                .category(categoryName)
                .parentCategoryName(parentCategoryName)
                .type(type)
                .build();

        // Use isImport=true to allow category creation in SETUP mode
        ResponseEntity<Void> response = restTemplate.exchange(
                baseUrl + "/cash-flow/cf=" + cashFlowId + "/category?isImport=true",
                HttpMethod.POST,
                new HttpEntity<>(request, jsonHeaders()),
                Void.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        log.debug("Created category via HTTP (import mode): cashFlowId={}, category={}, parent={}, type={}",
                cashFlowId, categoryName, parentCategoryName, type);
    }

    /**
     * Attests historical import - transitions CashFlow from SETUP to OPEN mode.
     * This is required before imports can be performed on ACTIVE/ROLLED_OVER months.
     */
    public CashFlowDto.AttestHistoricalImportResponseJson attestHistoricalImport(
            String cashFlowId, Money confirmedBalance, boolean forceAttestation, boolean createAdjustment) {
        CashFlowDto.AttestHistoricalImportJson request = CashFlowDto.AttestHistoricalImportJson.builder()
                .confirmedBalance(confirmedBalance)
                .forceAttestation(forceAttestation)
                .createAdjustment(createAdjustment)
                .build();

        ResponseEntity<CashFlowDto.AttestHistoricalImportResponseJson> response = restTemplate.exchange(
                baseUrl + "/cash-flow/cf=" + cashFlowId + "/attest-historical-import",
                HttpMethod.POST,
                new HttpEntity<>(request, jsonHeaders()),
                CashFlowDto.AttestHistoricalImportResponseJson.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        CashFlowDto.AttestHistoricalImportResponseJson body = response.getBody();
        log.info("Attested historical import for CashFlow {}: status={}, calculatedBalance={}, confirmedBalance={}",
                cashFlowId, body.getStatus(), body.getCalculatedBalance(), body.getConfirmedBalance());
        return body;
    }

    /**
     * Imports a historical transaction via HTTP.
     * Returns the created CashChangeId.
     */
    public String importHistoricalTransaction(String cashFlowId, String categoryName, String name,
                                              String description, Money money, Type type,
                                              ZonedDateTime dueDate, ZonedDateTime paidDate) {
        return importHistoricalTransaction(cashFlowId, categoryName, name, description, money, type, dueDate, paidDate, false);
    }

    public String importHistoricalTransaction(String cashFlowId, String categoryName, String name,
                                              String description, Money money, Type type,
                                              ZonedDateTime dueDate, ZonedDateTime paidDate,
                                              boolean selfTransfer) {
        CashFlowDto.ImportHistoricalCashChangeJson request = CashFlowDto.ImportHistoricalCashChangeJson.builder()
                .category(categoryName)
                .name(name)
                .description(description)
                .money(money)
                .type(type)
                .dueDate(dueDate)
                .paidDate(paidDate)
                .selfTransfer(selfTransfer)
                .build();

        ResponseEntity<String> response = restTemplate.exchange(
                baseUrl + "/cash-flow/cf=" + cashFlowId + "/import-historical",
                HttpMethod.POST,
                new HttpEntity<>(request, jsonHeaders()),
                String.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        String cashChangeId = response.getBody();
        assertThat(cashChangeId).isNotNull().isNotEmpty();

        log.debug("Imported historical transaction via HTTP: cashFlowId={}, cashChangeId={}, category={}",
                cashFlowId, cashChangeId, categoryName);
        return cashChangeId;
    }

    // ============ Bank Data Ingestion Operations ============

    /**
     * Configures category mappings for a CashFlow.
     */
    public void configureMappings(String cashFlowId, List<MappingsDto.MappingConfigJson> mappings) {
        MappingsDto.ConfigureMappingsRequest request = MappingsDto.ConfigureMappingsRequest.builder()
                .mappings(mappings)
                .build();

        ResponseEntity<MappingsDto.ConfigureMappingsResponse> response = restTemplate.exchange(
                baseUrl + "/api/v1/bank-data-ingestion/cf=" + cashFlowId + "/mappings",
                HttpMethod.POST,
                new HttpEntity<>(request, jsonHeaders()),
                MappingsDto.ConfigureMappingsResponse.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        log.info("Configured {} mappings for CashFlow {}", mappings.size(), cashFlowId);
    }

    /**
     * Creates a mapping that will create a new category during import.
     * Note: MAP_TO_EXISTING was removed - each CashFlow can only have one file import.
     */
    public MappingsDto.MappingConfigJson mappingCreateNewCategory(String bankCategory, String targetCategory, Type type) {
        return MappingsDto.MappingConfigJson.builder()
                .bankCategoryName(bankCategory)
                .action(MappingAction.CREATE_NEW)
                .targetCategoryName(targetCategory)
                .categoryType(type)
                .build();
    }

    /**
     * Creates a mapping that will create a new category during import.
     */
    public MappingsDto.MappingConfigJson mappingCreateNew(String bankCategory, String newCategoryName, Type type) {
        return MappingsDto.MappingConfigJson.builder()
                .bankCategoryName(bankCategory)
                .action(MappingAction.CREATE_NEW)
                .targetCategoryName(newCategoryName)
                .categoryType(type)
                .build();
    }

    /**
     * Creates a mapping that will create a subcategory during import.
     */
    public MappingsDto.MappingConfigJson mappingCreateSubcategory(String bankCategory, String subcategoryName,
                                                                           String parentCategory, Type type) {
        return MappingsDto.MappingConfigJson.builder()
                .bankCategoryName(bankCategory)
                .action(MappingAction.CREATE_SUBCATEGORY)
                .targetCategoryName(subcategoryName)
                .parentCategoryName(parentCategory)
                .categoryType(type)
                .build();
    }

    /**
     * Creates a mapping that will map bank category to "Uncategorized" during import.
     */
    public MappingsDto.MappingConfigJson mappingToUncategorized(String bankCategory, Type type) {
        return MappingsDto.MappingConfigJson.builder()
                .bankCategoryName(bankCategory)
                .action(MappingAction.MAP_TO_UNCATEGORIZED)
                .targetCategoryName("Uncategorized")
                .categoryType(type)
                .build();
    }

    /**
     * Gets category mappings for a CashFlow.
     */
    public MappingsDto.GetMappingsResponse getMappings(String cashFlowId) {
        ResponseEntity<MappingsDto.GetMappingsResponse> response = restTemplate.exchange(
                baseUrl + "/api/v1/bank-data-ingestion/cf=" + cashFlowId + "/mappings",
                HttpMethod.GET,
                new HttpEntity<>(jsonHeaders()),
                MappingsDto.GetMappingsResponse.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return response.getBody();
    }

    /**
     * Lists active staging sessions for a CashFlow.
     * Allows users to return to unfinished imports.
     */
    public StagingDto.ListStagingSessionsResponse listStagingSessions(String cashFlowId) {
        ResponseEntity<StagingDto.ListStagingSessionsResponse> response = restTemplate.exchange(
                baseUrl + "/api/v1/bank-data-ingestion/cf=" + cashFlowId + "/staging",
                HttpMethod.GET,
                new HttpEntity<>(jsonHeaders()),
                StagingDto.ListStagingSessionsResponse.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        StagingDto.ListStagingSessionsResponse body = response.getBody();
        log.info("Listed staging sessions for CashFlow {}: {} sessions, hasPendingImport={}",
                cashFlowId, body.getStagingSessions().size(), body.isHasPendingImport());
        return body;
    }

    /**
     * Stages transactions for import.
     */
    public StagingDto.StageTransactionsResponse stageTransactions(
            String cashFlowId,
            List<StagingDto.BankTransactionJson> transactions) {

        StagingDto.StageTransactionsRequest request = StagingDto.StageTransactionsRequest.builder()
                .transactions(transactions)
                .build();

        ResponseEntity<StagingDto.StageTransactionsResponse> response = restTemplate.exchange(
                baseUrl + "/api/v1/bank-data-ingestion/cf=" + cashFlowId + "/staging",
                HttpMethod.POST,
                new HttpEntity<>(request, jsonHeaders()),
                StagingDto.StageTransactionsResponse.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        StagingDto.StageTransactionsResponse body = response.getBody();
        log.info("Staged {} transactions for CashFlow {}, status: {}",
                transactions.size(), cashFlowId, body.getStatus());
        return body;
    }

    /**
     * Creates a bank transaction for staging.
     */
    public StagingDto.BankTransactionJson bankTransaction(String bankTransactionId, String name,
                                                                     String bankCategory, double amount,
                                                                     String currency, Type type,
                                                                     ZonedDateTime paidDate) {
        return StagingDto.BankTransactionJson.builder()
                .bankTransactionId(bankTransactionId)
                .name(name)
                .description("Auto-generated transaction")
                .bankCategory(bankCategory)
                .amount(amount)
                .currency(currency)
                .type(type)
                .paidDate(paidDate)
                .build();
    }

    /**
     * Starts an import job for staged transactions.
     */
    public ImportDto.StartImportResponse startImport(String cashFlowId, String stagingSessionId) {
        ImportDto.StartImportRequest request = ImportDto.StartImportRequest.builder()
                .stagingSessionId(stagingSessionId)
                .build();

        ResponseEntity<ImportDto.StartImportResponse> response = restTemplate.exchange(
                baseUrl + "/api/v1/bank-data-ingestion/cf=" + cashFlowId + "/import",
                HttpMethod.POST,
                new HttpEntity<>(request, jsonHeaders()),
                ImportDto.StartImportResponse.class
        );

        // Accepts both 200 OK and 202 ACCEPTED (async processing)
        assertThat(response.getStatusCode()).isIn(HttpStatus.OK, HttpStatus.ACCEPTED);
        ImportDto.StartImportResponse body = response.getBody();
        log.info("Started import for CashFlow {}, status: {}", cashFlowId, body.getStatus());
        return body;
    }

    /**
     * Gets import job progress.
     */
    public ImportDto.GetImportProgressResponse getImportProgress(String cashFlowId, String jobId) {
        ResponseEntity<ImportDto.GetImportProgressResponse> response = restTemplate.exchange(
                baseUrl + "/api/v1/bank-data-ingestion/cf=" + cashFlowId + "/import/" + jobId,
                HttpMethod.GET,
                new HttpEntity<>(jsonHeaders()),
                ImportDto.GetImportProgressResponse.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return response.getBody();
    }

    /**
     * Finalizes an import job.
     */
    public ImportDto.FinalizeImportResponse finalizeImport(String cashFlowId, String jobId,
                                                                       boolean deleteMappings) {
        ImportDto.FinalizeImportRequest request = ImportDto.FinalizeImportRequest.builder()
                .deleteMappings(deleteMappings)
                .build();

        ResponseEntity<ImportDto.FinalizeImportResponse> response = restTemplate.exchange(
                baseUrl + "/api/v1/bank-data-ingestion/cf=" + cashFlowId + "/import/" + jobId + "/finalize",
                HttpMethod.POST,
                new HttpEntity<>(request, jsonHeaders()),
                ImportDto.FinalizeImportResponse.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        log.info("Finalized import job {} for CashFlow {}", jobId, cashFlowId);
        return response.getBody();
    }

    /**
     * Gets staging preview.
     */
    public StagingDto.GetStagingPreviewResponse getStagingPreview(String cashFlowId, String stagingSessionId) {
        ResponseEntity<StagingDto.GetStagingPreviewResponse> response = restTemplate.exchange(
                baseUrl + "/api/v1/bank-data-ingestion/cf=" + cashFlowId + "/staging/" + stagingSessionId,
                HttpMethod.GET,
                new HttpEntity<>(jsonHeaders()),
                StagingDto.GetStagingPreviewResponse.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return response.getBody();
    }

    /**
     * Deletes a staging session.
     */
    public void deleteStagingSession(String cashFlowId, String stagingSessionId) {
        ResponseEntity<Void> response = restTemplate.exchange(
                baseUrl + "/api/v1/bank-data-ingestion/cf=" + cashFlowId + "/staging/" + stagingSessionId,
                HttpMethod.DELETE,
                new HttpEntity<>(jsonHeaders()),
                Void.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        log.info("Deleted staging session {} for CashFlow {}", stagingSessionId, cashFlowId);
    }

    /**
     * Revalidates a staging session after mappings have been configured.
     * Updates transactions that were PENDING_MAPPING to have proper mapped data.
     */
    public StagingDto.RevalidateStagingResponse revalidateStaging(String cashFlowId, String stagingSessionId) {
        ResponseEntity<StagingDto.RevalidateStagingResponse> response = restTemplate.exchange(
                baseUrl + "/api/v1/bank-data-ingestion/cf=" + cashFlowId + "/staging/" + stagingSessionId + "/revalidate",
                HttpMethod.POST,
                new HttpEntity<>(jsonHeaders()),
                StagingDto.RevalidateStagingResponse.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        StagingDto.RevalidateStagingResponse body = response.getBody();
        log.info("Revalidated staging session {} for CashFlow {}: status={}, revalidated={}, stillPending={}",
                stagingSessionId, cashFlowId, body.getStatus(),
                body.getSummary().getRevalidatedCount(),
                body.getSummary().getStillPendingCount());
        return body;
    }

    /**
     * Forces all unmapped transactions to be mapped to "Uncategorized" category.
     * This skips AI categorization and makes the session ready for import.
     */
    public StagingDto.ForceUncategorizedResponse forceUncategorized(String cashFlowId, String stagingSessionId) {
        ResponseEntity<StagingDto.ForceUncategorizedResponse> response = restTemplate.exchange(
                baseUrl + "/api/v1/bank-data-ingestion/cf=" + cashFlowId + "/staging/" + stagingSessionId + "/force-uncategorized",
                HttpMethod.POST,
                new HttpEntity<>(jsonHeaders()),
                StagingDto.ForceUncategorizedResponse.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        StagingDto.ForceUncategorizedResponse body = response.getBody();
        log.info("Forced uncategorized for session {} in CashFlow {}: transactionsUpdated={}",
                stagingSessionId, cashFlowId, body.getTransactionsUpdated());
        return body;
    }

    /**
     * Uploads a CSV file from classpath resources and stages transactions.
     * The CSV file must be in BankCsvRow format.
     *
     * @param cashFlowId the CashFlow to stage transactions for
     * @param resourcePath path to CSV file in classpath (e.g., "bank-data-ingestion/historical-transactions.csv")
     * @return upload result containing parse summary and staging result
     */
    public StagingDto.UploadCsvResponse uploadCsv(String cashFlowId, String resourcePath) {
        Resource csvResource = new ClassPathResource(resourcePath);

        // Read file content
        byte[] fileContent;
        try (InputStream is = csvResource.getInputStream()) {
            fileContent = is.readAllBytes();
        } catch (IOException e) {
            throw new RuntimeException("Failed to read CSV file from classpath: " + resourcePath, e);
        }

        // Extract filename from path
        String fileName = resourcePath.contains("/")
                ? resourcePath.substring(resourcePath.lastIndexOf('/') + 1)
                : resourcePath;

        // Build multipart request
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        if (jwtToken != null) {
            headers.setBearerAuth(jwtToken);
        }

        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("file", new org.springframework.http.HttpEntity<>(
                fileContent,
                createFileHeaders(resourcePath)
        ));
        // Pass originalFileName explicitly to ensure metadata is created in session entity
        body.add("originalFileName", fileName);

        HttpEntity<MultiValueMap<String, Object>> requestEntity = new HttpEntity<>(body, headers);

        ResponseEntity<StagingDto.UploadCsvResponse> response = restTemplate.exchange(
                baseUrl + "/api/v1/bank-data-ingestion/cf=" + cashFlowId + "/upload",
                HttpMethod.POST,
                requestEntity,
                StagingDto.UploadCsvResponse.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        StagingDto.UploadCsvResponse result = response.getBody();
        log.info("Uploaded CSV file '{}' for CashFlow {}: parsed {}/{} rows, staging status: {}",
                resourcePath, cashFlowId,
                result.getParseSummary().getSuccessfulRows(),
                result.getParseSummary().getTotalRows(),
                result.getStagingResult() != null ? result.getStagingResult().getStatus() : "null");
        return result;
    }

    /**
     * Uploads a CSV file from byte content and stages transactions.
     *
     * @param cashFlowId the CashFlow to stage transactions for
     * @param fileName filename for the uploaded file
     * @param csvContent CSV content as bytes
     * @return upload result containing parse summary and staging result
     */
    public StagingDto.UploadCsvResponse uploadCsvContent(String cashFlowId, String fileName, byte[] csvContent) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        if (jwtToken != null) {
            headers.setBearerAuth(jwtToken);
        }

        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("file", new org.springframework.http.HttpEntity<>(
                csvContent,
                createFileHeaders(fileName)
        ));

        HttpEntity<MultiValueMap<String, Object>> requestEntity = new HttpEntity<>(body, headers);

        ResponseEntity<StagingDto.UploadCsvResponse> response = restTemplate.exchange(
                baseUrl + "/api/v1/bank-data-ingestion/cf=" + cashFlowId + "/upload",
                HttpMethod.POST,
                requestEntity,
                StagingDto.UploadCsvResponse.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        StagingDto.UploadCsvResponse result = response.getBody();
        log.info("Uploaded CSV content '{}' for CashFlow {}: parsed {}/{} rows",
                fileName, cashFlowId,
                result.getParseSummary().getSuccessfulRows(),
                result.getParseSummary().getTotalRows());
        return result;
    }

    private HttpHeaders createFileHeaders(String fileName) {
        HttpHeaders fileHeaders = new HttpHeaders();
        fileHeaders.setContentType(MediaType.parseMediaType("text/csv"));
        fileHeaders.setContentDispositionFormData("file", fileName.contains("/")
                ? fileName.substring(fileName.lastIndexOf('/') + 1)
                : fileName);
        return fileHeaders;
    }

    // ============ Error-Expecting Operations ============

    /**
     * Gets staging preview expecting an error response.
     */
    public ResponseEntity<ApiError> getStagingPreviewExpectingError(String cashFlowId, String stagingSessionId) {
        return executeExpectingError(
                baseUrl + "/api/v1/bank-data-ingestion/cf=" + cashFlowId + "/staging/" + stagingSessionId,
                HttpMethod.GET,
                null
        );
    }

    /**
     * Gets import progress expecting an error response.
     */
    public ResponseEntity<ApiError> getImportProgressExpectingError(String cashFlowId, String jobId) {
        return executeExpectingError(
                baseUrl + "/api/v1/bank-data-ingestion/cf=" + cashFlowId + "/import/" + jobId,
                HttpMethod.GET,
                null
        );
    }

    /**
     * Deletes mapping expecting an error response.
     */
    /**
     * Configures mappings expecting an error response - used to pin the cash flow guard.
     *
     * <p>The mappings themselves are valid; what is wrong is the cash flow in the path, which is the
     * only thing these two helpers exist to exercise.
     */
    public ResponseEntity<ApiError> configureMappingsExpectingError(
            String cashFlowId, List<MappingsDto.MappingConfigJson> mappings) {

        return executeExpectingError(
                baseUrl + "/api/v1/bank-data-ingestion/cf=" + cashFlowId + "/mappings",
                HttpMethod.POST,
                MappingsDto.ConfigureMappingsRequest.builder().mappings(mappings).build()
        );
    }

    /** Accepts AI suggestions expecting an error response. */
    public ResponseEntity<ApiError> acceptAiExpectingError(String cashFlowId, String stagingSessionId) {
        return executeExpectingError(
                baseUrl + "/api/v1/bank-data-ingestion/cf=" + cashFlowId
                        + "/staging/" + stagingSessionId + "/accept-ai",
                HttpMethod.POST,
                ClassificationDto.AcceptClassificationRequest.builder()
                        .acceptedCategories(List.of())
                        .acceptedMappings(List.of())
                        .acceptedBankCategoryMappings(List.of())
                        .saveToCache(false)
                        .build()
        );
    }

    public ResponseEntity<ApiError> deleteMappingExpectingError(String cashFlowId, String mappingId) {
        return executeExpectingError(
                baseUrl + "/api/v1/bank-data-ingestion/cf=" + cashFlowId + "/mappings/" + mappingId,
                HttpMethod.DELETE,
                null
        );
    }

    /**
     * Starts import expecting an error response.
     */
    public ResponseEntity<ApiError> startImportExpectingError(String cashFlowId, String stagingSessionId) {
        ImportDto.StartImportRequest request = ImportDto.StartImportRequest.builder()
                .stagingSessionId(stagingSessionId)
                .build();

        return executeExpectingError(
                baseUrl + "/api/v1/bank-data-ingestion/cf=" + cashFlowId + "/import",
                HttpMethod.POST,
                request
        );
    }

    /**
     * Finalizes import expecting an error response.
     */
    public ResponseEntity<ApiError> finalizeImportExpectingError(String cashFlowId, String jobId, boolean deleteMappings) {
        ImportDto.FinalizeImportRequest request = ImportDto.FinalizeImportRequest.builder()
                .deleteMappings(deleteMappings)
                .build();

        return executeExpectingError(
                baseUrl + "/api/v1/bank-data-ingestion/cf=" + cashFlowId + "/import/" + jobId + "/finalize",
                HttpMethod.POST,
                request
        );
    }

    /**
     * Rollback import expecting an error response.
     */
    public ResponseEntity<ApiError> rollbackImportExpectingError(String cashFlowId, String jobId) {
        return executeExpectingError(
                baseUrl + "/api/v1/bank-data-ingestion/cf=" + cashFlowId + "/import/" + jobId + "/rollback",
                HttpMethod.POST,
                null
        );
    }

    /**
     * Uploads CSV expecting an error response.
     */
    public ResponseEntity<ApiError> uploadCsvExpectingError(String cashFlowId, String fileName, byte[] csvContent) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        if (jwtToken != null) {
            headers.setBearerAuth(jwtToken);
        }

        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("file", new org.springframework.http.HttpEntity<>(
                csvContent,
                createFileHeaders(fileName)
        ));

        HttpEntity<MultiValueMap<String, Object>> requestEntity = new HttpEntity<>(body, headers);

        // Use TestRestTemplate which has proper Jackson configuration for Spring Boot 4
        return restTemplate.exchange(
                baseUrl + "/api/v1/bank-data-ingestion/cf=" + cashFlowId + "/upload",
                HttpMethod.POST,
                requestEntity,
                ApiError.class
        );
    }

    private <T> ResponseEntity<ApiError> executeExpectingError(String url, HttpMethod method, T body) {
        HttpEntity<T> entity = body != null ? new HttpEntity<>(body, jsonHeaders()) : new HttpEntity<>(jsonHeaders());

        // Use TestRestTemplate which has proper Jackson configuration for Spring Boot 4
        ResponseEntity<ApiError> response = restTemplate.exchange(
                url,
                method,
                entity,
                ApiError.class
        );
        return response;
    }

    // ============ Helper Methods ============

    private HttpHeaders jsonHeaders() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (jwtToken != null) {
            headers.setBearerAuth(jwtToken);
        }
        return headers;
    }
}
