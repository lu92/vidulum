package com.multi.vidulum.ingestion_tests;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * The boundaries inside the ingestion family, asserted instead of refused at runtime.
 *
 * <p><b>Why here and not in {@code ModuleBoundariesArchTest}.</b> That test lives in
 * {@code vidulum-app}, which does not depend on a single conductor-family module - so a rule about
 * {@code ingestion_conductor} placed there matches no classes and ArchUnit passes it as vacuous.
 * That was measured, not assumed: both rules below were written there first and reported
 * "failed to check any classes". This artifact is the only one with the whole family on its
 * classpath, which is the same reason the end-to-end tests live here.
 *
 * <p><b>What these rules replace.</b> Until the cash flow contract was split, every ingestion module
 * implemented all nine of its methods in its test doubles and refused the ones it had no business
 * calling - 47 lines of {@code UnsupportedOperationException} across six doubles in three modules.
 * The refusals were the boundary, executably. Splitting the contract deleted them, so the boundary
 * had to move somewhere a deleted double cannot guard it.
 *
 * @see <a href="file:../../../../../../../docs/features-backlog/ingestion-conductor-design/14-kontrakt-cashflow-kto-co-wola.md">who calls which method, measured</a>
 */
class IngestionBoundariesArchTest {

    /** Everything that orchestrates, judges or resolves - and therefore never writes. */
    private static final String[] READERS = {
            "..ingestion_conductor..", "..ingestion_staging..", "..ingestion_classification..",
            "..ingestion_category_resolution..", "..ingestion_intake.."
    };

    private static JavaClasses classesUnderTest;

    @BeforeAll
    static void importProductionClasses() {
        classesUnderTest = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("com.multi.vidulum.ingestion_conductor",
                        "com.multi.vidulum.ingestion_staging",
                        "com.multi.vidulum.ingestion_cashflow_writer",
                        "com.multi.vidulum.ingestion_classification",
                        "com.multi.vidulum.ingestion_category_resolution",
                        "com.multi.vidulum.ingestion_intake",
                        "com.multi.vidulum.ingestion_canonical");
    }

    @Test
    void onlyTheWriterMayWriteToACashFlow() {
        ArchRule rule = noClasses()
                .that().resideInAnyPackage(READERS)
                .should().dependOnClassesThat()
                .haveFullyQualifiedName("com.multi.vidulum.cashflow.api.CashFlowImportModuleApi")
                .because("ingestion-cashflow-writer is the only module that writes to a cash flow; "
                        + "the others orchestrate, judge and resolve");

        rule.check(classesUnderTest);
    }

    @Test
    void onlyStagingAsksWhatHasAlreadyBeenImported() {
        ArchRule rule = noClasses()
                .that().resideInAnyPackage("..ingestion_conductor..", "..ingestion_classification..",
                        "..ingestion_category_resolution..", "..ingestion_intake..")
                .should().dependOnClassesThat()
                .haveFullyQualifiedName("com.multi.vidulum.cashflow.api.CashFlowImportQueryModuleApi")
                .because("the duplicate check belongs to row validation, and the answer grows with "
                        + "the cash flow's whole history - unlike the skeleton, which is O(1)");

        rule.check(classesUnderTest);
    }

    @Test
    void theConductorFamilyDoesNotTakeTheWholeContract() {
        // CashFlowModuleApi is the composite, and it still carries exists and rollbackImport - whose
        // only consumer is bank-data-ingestion, the v1 module this family replaces. A v2 module naming
        // it would be taking nine methods to ask one or two questions.
        ArchRule rule = noClasses()
                .that().resideInAnyPackage("..ingestion_conductor..", "..ingestion_staging..",
                        "..ingestion_cashflow_writer..", "..ingestion_classification..",
                        "..ingestion_category_resolution..", "..ingestion_intake..")
                .should().dependOnClassesThat()
                .haveFullyQualifiedName("com.multi.vidulum.cashflow.api.CashFlowModuleApi")
                .because("this family depends on the narrow contracts; the composite is v1's");

        rule.check(classesUnderTest);
    }
}
