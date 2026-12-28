package com.multi.vidulum.bank_data_ingestion.importing.commands.start_import;

import com.multi.vidulum.common.BankTransactionId;
import com.multi.vidulum.bank_data_ingestion.BankDataIngestionConfig;
import com.multi.vidulum.bank_data_ingestion.mappings.domain.*;
import com.multi.vidulum.bank_data_ingestion.staging.domain.*;
import com.multi.vidulum.bank_data_ingestion.importing.domain.BankDataIngestionEvent.*;
import com.multi.vidulum.bank_data_ingestion.staging.infrastructure.StagingSessionMongoRepository;
import com.multi.vidulum.bank_data_ingestion.staging.infrastructure.entity.StagingSessionEntity;
import com.multi.vidulum.cashflow.api.CashFlowModuleApi;
import com.multi.vidulum.cashflow.api.HistoricalCashChange;
import com.multi.vidulum.cashflow.api.view.CashFlowSkeletonView;
import com.multi.vidulum.cashflow.api.view.TypedCategoryName;
import com.multi.vidulum.cashflow.api.error.CashFlowNotFoundException;
import com.multi.vidulum.cashflow.api.error.CategoryAlreadyExistsException;
import com.multi.vidulum.common.CashChangeId;
import com.multi.vidulum.common.CategoryName;
import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.common.Money;
import com.multi.vidulum.shared.cqrs.commands.CommandHandler;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.YearMonth;
import java.time.ZonedDateTime;
import java.util.*;
import com.multi.vidulum.bank_data_ingestion.importing.domain.*;

/**
 * Handler for starting an import job.
 * This processes staged transactions and imports them into the CashFlow.
 * <p>
 * The import happens synchronously in two phases:
 * 1. CREATING_CATEGORIES - creates any new categories needed
 * 2. IMPORTING_TRANSACTIONS - imports each valid transaction
 */
@Slf4j
@Component
@AllArgsConstructor
public class StartImportJobCommandHandler implements CommandHandler<StartImportJobCommand, StartImportJobResult> {

    private final ImportJobRepository importJobRepository;
    private final StagedTransactionRepository stagedTransactionRepository;
    private final StagingSessionMongoRepository stagingSessionRepository;
    private final CategoryMappingRepository categoryMappingRepository;
    private final CashFlowModuleApi cashFlowApi;
    private final BankDataIngestionEventEmitter eventEmitter;
    private final BankDataIngestionConfig config;
    private final Clock clock;

    @Override
    public StartImportJobResult handle(StartImportJobCommand command) {
        ZonedDateTime now = ZonedDateTime.now(clock);

        // The skeleton, not getCashFlowInfo: this handler wants the lifecycle phase and the
        // category tree, both of which it carries - and no month statuses, which is the only thing
        // getCashFlowInfo adds and the reason that method costs two requests.
        // No try/catch: the contract throws CashFlowNotFoundException, which answers 404 on its own.
        CashFlowSkeletonView skeleton = cashFlowApi.skeletonOf(command.cashFlowId());

        // Allow import in both SETUP mode (historical backfill) and OPEN mode (ongoing sync/gap filling)
        if (skeleton.isClosed()) {
            throw new StagingSessionNotReadyException(
                    command.stagingSessionId(),
                    "CashFlow is CLOSED. No imports are allowed."
            );
        }

        // Validate: No active import job for this staging session
        if (importJobRepository.existsActiveByStagingSessionId(command.stagingSessionId())) {
            throw new ImportJobAlreadyExistsException(command.stagingSessionId());
        }

        // Load staged transactions
        List<StagedTransaction> stagedTransactions = stagedTransactionRepository
                .findByStagingSessionId(command.stagingSessionId());

        if (stagedTransactions.isEmpty()) {
            throw new StagingSessionNotFoundException(command.stagingSessionId());
        }

        // Check if any transactions are expired
        StagedTransaction firstTransaction = stagedTransactions.get(0);
        if (firstTransaction.expiresAt().isBefore(now)) {
            throw new StagingSessionNotReadyException(
                    command.stagingSessionId(),
                    "Staging session has expired"
            );
        }

        // Check if any transactions are pending mapping - cannot start import with unmapped categories
        long pendingMappingCount = stagedTransactions.stream()
                .filter(StagedTransaction::isPendingMapping)
                .count();
        if (pendingMappingCount > 0) {
            throw new StagingSessionNotReadyException(
                    command.stagingSessionId(),
                    String.format("Staging session has %d transactions with unmapped categories. Configure mappings before starting import.", pendingMappingCount)
            );
        }

        // Calculate input statistics
        List<StagedTransaction> validTransactions = stagedTransactions.stream()
                .filter(StagedTransaction::isValid)
                .toList();

        int totalTransactions = stagedTransactions.size();
        int validCount = validTransactions.size();
        int duplicateCount = (int) stagedTransactions.stream().filter(StagedTransaction::isDuplicate).count();

        // Determine categories to create (based on staged transactions, not mapping actions)
        List<CategoryToCreate> categoriesToCreate = determineCategoriesToCreate(
                validTransactions, skeleton);

        // Create the import job
        ImportJob importJob = ImportJob.create(
                command.cashFlowId(),
                command.stagingSessionId(),
                totalTransactions,
                validCount,
                duplicateCount,
                categoriesToCreate.size(),
                now
        );

        // Save initial job state
        importJob = importJobRepository.save(importJob);
        log.info("Created import job [{}] for CashFlow [{}] with {} valid transactions and {} categories to create",
                importJob.jobId().id(), command.cashFlowId().id(), validCount, categoriesToCreate.size());

        // Emit ImportJobStartedEvent
        eventEmitter.emit(new ImportJobStartedEvent(
                importJob.jobId().id(),
                command.cashFlowId().id(),
                command.stagingSessionId().id(),
                totalTransactions,
                validCount,
                categoriesToCreate.size(),
                now
        ));

        // Start processing
        importJob = importJob.startProcessing(now);
        importJob = importJobRepository.save(importJob);

        // Mark session as IMPORTING
        StagingSessionEntity sessionEntity = stagingSessionRepository
                .findBySessionId(command.stagingSessionId().id())
                .orElse(null);
        if (sessionEntity != null) {
            sessionEntity.startImport(importJob.jobId().id());
            stagingSessionRepository.save(sessionEntity);
            log.debug("Marked session [{}] as IMPORTING with job [{}]",
                    command.stagingSessionId().id(), importJob.jobId().id());
        }

        try {
            // Phase 1: Create categories
            importJob = processCreateCategoriesPhase(importJob, categoriesToCreate, now);

            // Phase 2: Import transactions
            importJob = processImportTransactionsPhase(importJob, validTransactions, now);

            // Build summary
            ImportJob.ImportSummary summary = buildImportSummary(importJob, validTransactions, now);

            // Complete the job
            ZonedDateTime completedAt = ZonedDateTime.now(clock);
            importJob = importJob.complete(summary, completedAt, config.getRollbackWindowHours());
            importJob = importJobRepository.save(importJob);

            log.info("Import job [{}] completed successfully. Imported {} transactions, created {} categories",
                    importJob.jobId().id(),
                    importJob.result().transactionsImported(),
                    importJob.result().categoriesCreated().size());

            // Mark session as COMPLETED
            if (sessionEntity != null) {
                sessionEntity.completeImport(importJob.result().transactionsImported());
                stagingSessionRepository.save(sessionEntity);
                log.debug("Marked session [{}] as COMPLETED with {} transactions imported",
                        command.stagingSessionId().id(), importJob.result().transactionsImported());
            }

            // Emit ImportJobCompletedEvent
            eventEmitter.emit(new ImportJobCompletedEvent(
                    importJob.jobId().id(),
                    command.cashFlowId().id(),
                    importJob.result().categoriesCreated().size(),
                    importJob.result().transactionsImported(),
                    importJob.result().transactionsFailed(),
                    summary.totalDurationMs(),
                    completedAt
            ));

        } catch (Exception e) {
            log.error("Import job [{}] failed: {}", importJob.jobId().id(), e.getMessage(), e);
            ZonedDateTime failedAt = ZonedDateTime.now(clock);
            importJob = importJob.fail(e.getMessage(), failedAt);
            importJob = importJobRepository.save(importJob);

            // Mark session as failed (back to previous state for retry)
            if (sessionEntity != null) {
                sessionEntity.failImport();
                stagingSessionRepository.save(sessionEntity);
                log.debug("Marked session [{}] import as failed", command.stagingSessionId().id());
            }

            // Emit ImportJobFailedEvent
            eventEmitter.emit(new ImportJobFailedEvent(
                    importJob.jobId().id(),
                    command.cashFlowId().id(),
                    importJob.progress().currentPhase(),
                    e.getMessage(),
                    failedAt
            ));
        }

        String baseUrl = "/api/v1/bank-data-ingestion/" + command.cashFlowId().id();
        return StartImportJobResult.from(importJob, baseUrl);
    }

    /**
     * Determine which categories need to be created based on mappings and existing categories.
     * <p>
     * Uses {@link TypedCategoryName} to check existence per (name, direction) pair.
     * A category "Inne" existing as OUTFLOW does NOT satisfy an INFLOW transaction that
     * needs "Inne" — both must be created independently.
     * <p>
     * Parents are inserted BEFORE their children in the result list to satisfy
     * {@code CashFlow.apply(CategoryCreatedEvent)} which throws when a parent is missing.
     */
    private List<CategoryToCreate> determineCategoriesToCreate(
            List<StagedTransaction> validTransactions,
            CashFlowSkeletonView skeleton) {

        // TypedCategoryName from the contract, carrying CategoryName rather than String: the old
        // TypedCategoryKey compared a name read out of a bank statement against a category by
        // string equality.
        Set<TypedCategoryName> existingCategories = skeleton.typedCategoryNames();
        Set<TypedCategoryName> categoriesToCreateSet = new HashSet<>();
        List<CategoryToCreate> result = new ArrayList<>();

        for (StagedTransaction st : validTransactions) {
            CategoryName childName = st.mappedData().categoryName();
            CategoryName parentName = st.mappedData().parentCategoryName();
            Type type = st.mappedData().type();

            // Ensure parent exists first (for self-transfer "Przelewy własne" the parent
            // is "Zarządzanie kontem"; for other categories parent may be null/root)
            if (parentName != null) {
                TypedCategoryName parentKey = new TypedCategoryName(parentName, type);
                if (!existingCategories.contains(parentKey) && !categoriesToCreateSet.contains(parentKey)) {
                    result.add(new CategoryToCreate(parentName, null, type));
                    categoriesToCreateSet.add(parentKey);
                }
            }

            TypedCategoryName childKey = new TypedCategoryName(childName, type);
            if (!existingCategories.contains(childKey) && !categoriesToCreateSet.contains(childKey)) {
                result.add(new CategoryToCreate(childName, parentName, type));
                categoriesToCreateSet.add(childKey);
            }
        }

        return result;
    }

    private record CategoryToCreate(CategoryName name, CategoryName parent, Type type) {
    }

    /**
     * Process Phase 1: Create categories.
     */
    private ImportJob processCreateCategoriesPhase(
            ImportJob importJob,
            List<CategoryToCreate> categoriesToCreate,
            ZonedDateTime startTime) {

        int processed = 0;
        int updateInterval = config.getProgressUpdateInterval();

        for (CategoryToCreate cat : categoriesToCreate) {
            try {
                cashFlowApi.createCategory(
                        importJob.cashFlowId(), cat.name(), cat.parent(), cat.type(), true);

                importJob = importJob.recordCreatedCategory(cat.name().name());
                processed++;

                if (processed % updateInterval == 0 || processed == categoriesToCreate.size()) {
                    importJob = importJob.updateProgress(ImportPhase.CREATING_CATEGORIES, processed);
                    importJob = importJobRepository.save(importJob);

                    // Emit progress event
                    int total = categoriesToCreate.size();
                    int percent = total > 0 ? (processed * 100) / total : 100;
                    eventEmitter.emit(new ImportProgressEvent(
                            importJob.jobId().id(),
                            importJob.cashFlowId().id(),
                            ImportPhase.CREATING_CATEGORIES,
                            processed,
                            total,
                            percent,
                            ZonedDateTime.now(clock)
                    ));
                }

                log.debug("Created category [{}] ({}/{})", cat.name().name(), processed, categoriesToCreate.size());

            } catch (CategoryAlreadyExistsException e) {
                // Category already exists - not an error, just skip
                log.debug("Category [{}] already exists, skipping", cat.name().name());
                processed++;
            } catch (Exception e) {
                log.warn("Failed to create category [{}]: {}", cat.name(), e.getMessage());
                // Continue with other categories
                processed++;
            }
        }

        // Complete the phase
        importJob = importJob.completePhase(ImportPhase.CREATING_CATEGORIES, ZonedDateTime.now(clock));
        importJob = importJobRepository.save(importJob);

        return importJob;
    }

    /**
     * Process Phase 2: Import transactions.
     */
    private ImportJob processImportTransactionsPhase(
            ImportJob importJob,
            List<StagedTransaction> validTransactions,
            ZonedDateTime startTime) {

        int processed = 0;
        int updateInterval = config.getProgressUpdateInterval();

        for (StagedTransaction st : validTransactions) {
            try {
                // The bank's own id travels with the transaction now, so a second run of this
                // import answers with the ids it issued the first time instead of posting
                // everything twice. It was available here all along - used in the log line below
                // and in recordFailedTransaction - and simply never crossed the boundary.
                // Nothing is converted on the way out any more: Money keeps its BigDecimal and
                // paidDate keeps its time and zone, because the contract takes the types staging
                // already holds. dueDate is paidDate because a bank statement has no payment term
                // - a known duplicate, left alone deliberately.
                CashChangeId cashChangeId = cashFlowApi.importHistorical(
                        importJob.cashFlowId(),
                        new HistoricalCashChange(
                                st.mappedData().categoryName(),
                                st.mappedData().name(),
                                st.mappedData().description(),
                                st.mappedData().money(),
                                st.mappedData().type(),
                                st.mappedData().paidDate(),
                                st.mappedData().paidDate(),
                                st.mappedData().selfTransfer(),
                                BankTransactionId.orNull(st.originalData().bankTransactionId())));

                importJob = importJob.recordCreatedCashChange(cashChangeId.id());
                processed++;

                if (processed % updateInterval == 0 || processed == validTransactions.size()) {
                    importJob = importJob.updateProgress(ImportPhase.IMPORTING_TRANSACTIONS, processed);
                    importJob = importJobRepository.save(importJob);

                    // Emit progress event
                    int total = validTransactions.size();
                    int percent = total > 0 ? (processed * 100) / total : 100;
                    eventEmitter.emit(new ImportProgressEvent(
                            importJob.jobId().id(),
                            importJob.cashFlowId().id(),
                            ImportPhase.IMPORTING_TRANSACTIONS,
                            processed,
                            total,
                            percent,
                            ZonedDateTime.now(clock)
                    ));
                }

                log.debug("Imported transaction [{}] ({}/{})",
                        st.originalData().bankTransactionId(), processed, validTransactions.size());

            } catch (Exception e) {
                log.warn("Failed to import transaction [{}]: {}",
                        st.originalData().bankTransactionId(), e.getMessage());

                importJob = importJob.recordFailedTransaction(
                        st.originalData().bankTransactionId(),
                        e.getMessage()
                );
                processed++;
            }
        }

        return importJob;
    }

    /**
     * Build the import summary with category and monthly breakdowns.
     */
    private ImportJob.ImportSummary buildImportSummary(
            ImportJob importJob,
            List<StagedTransaction> validTransactions,
            ZonedDateTime startTime) {

        // Category breakdown
        Map<String, CategoryBreakdownBuilder> categoryBuilders = new HashMap<>();
        Set<String> createdCategories = new HashSet<>(importJob.result().categoriesCreated());

        for (StagedTransaction st : validTransactions) {
            String categoryKey = st.mappedData().categoryName().name() + ":" + st.mappedData().type();
            CategoryBreakdownBuilder builder = categoryBuilders.computeIfAbsent(categoryKey,
                    k -> new CategoryBreakdownBuilder(
                            st.mappedData().categoryName().name(),
                            st.mappedData().parentCategoryName() != null
                                    ? st.mappedData().parentCategoryName().name() : null,
                            st.mappedData().type(),
                            st.mappedData().money().getCurrency(),
                            createdCategories.contains(st.mappedData().categoryName().name())
                    ));
            builder.addTransaction(st.mappedData().money());
        }

        List<ImportJob.CategoryBreakdown> categoryBreakdown = categoryBuilders.values().stream()
                .map(CategoryBreakdownBuilder::build)
                .toList();

        // Monthly breakdown
        Map<YearMonth, MonthlyBreakdownBuilder> monthlyBuilders = new TreeMap<>();

        for (StagedTransaction st : validTransactions) {
            YearMonth month = YearMonth.from(st.mappedData().paidDate());
            String currency = st.mappedData().money().getCurrency();

            MonthlyBreakdownBuilder builder = monthlyBuilders.computeIfAbsent(month,
                    k -> new MonthlyBreakdownBuilder(month, currency));
            builder.addTransaction(st.mappedData().money(), st.mappedData().type());
        }

        List<ImportJob.MonthlyBreakdown> monthlyBreakdown = monthlyBuilders.values().stream()
                .map(MonthlyBreakdownBuilder::build)
                .toList();

        long totalDurationMs = java.time.Duration.between(startTime, ZonedDateTime.now(clock)).toMillis();

        return ImportJob.ImportSummary.create(categoryBreakdown, monthlyBreakdown, totalDurationMs);
    }

    // ============ Builder Classes ============

    private static class CategoryBreakdownBuilder {
        private final String categoryName;
        private final String parentCategory;
        private final Type type;
        private final String currency;
        private final boolean isNewCategory;
        private int count = 0;
        private BigDecimal totalAmount = BigDecimal.ZERO;

        CategoryBreakdownBuilder(String categoryName, String parentCategory, Type type,
                                 String currency, boolean isNewCategory) {
            this.categoryName = categoryName;
            this.parentCategory = parentCategory;
            this.type = type;
            this.currency = currency;
            this.isNewCategory = isNewCategory;
        }

        void addTransaction(Money money) {
            count++;
            totalAmount = totalAmount.add(money.getAmount());
        }

        ImportJob.CategoryBreakdown build() {
            return new ImportJob.CategoryBreakdown(
                    categoryName,
                    parentCategory,
                    count,
                    Money.of(totalAmount.doubleValue(), currency),
                    type,
                    isNewCategory
            );
        }
    }

    private static class MonthlyBreakdownBuilder {
        private final YearMonth month;
        private final String currency;
        private BigDecimal inflowTotal = BigDecimal.ZERO;
        private BigDecimal outflowTotal = BigDecimal.ZERO;
        private int count = 0;

        MonthlyBreakdownBuilder(YearMonth month, String currency) {
            this.month = month;
            this.currency = currency;
        }

        void addTransaction(Money money, Type type) {
            count++;
            if (type == Type.INFLOW) {
                inflowTotal = inflowTotal.add(money.getAmount());
            } else {
                outflowTotal = outflowTotal.add(money.getAmount());
            }
        }

        ImportJob.MonthlyBreakdown build() {
            return new ImportJob.MonthlyBreakdown(
                    month.toString(),
                    Money.of(inflowTotal.doubleValue(), currency),
                    Money.of(outflowTotal.doubleValue(), currency),
                    count
            );
        }
    }
}
