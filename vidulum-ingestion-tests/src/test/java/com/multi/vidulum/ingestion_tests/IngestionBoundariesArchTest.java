package com.multi.vidulum.ingestion_tests;

import com.multi.vidulum.cashflow.api.CashFlowImportModuleApi;
import com.multi.vidulum.cashflow.api.CashFlowImportQueryModuleApi;
import com.multi.vidulum.cashflow.api.CashFlowSkeletonModuleApi;
import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstruction;
import com.multi.vidulum.ingestion_conductor.api.saga.SagaInstructionHandler;
import com.multi.vidulum.ingestion_conductor.api.saga.StepReplyHandler;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.lang.EvaluationResult;
import org.springframework.kafka.annotation.KafkaListener;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.base.DescribedPredicate.describe;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.assignableTo;
import static com.tngtech.archunit.core.domain.properties.HasName.Predicates.name;
import static com.tngtech.archunit.core.domain.properties.HasOwner.Predicates.With.owner;
import static com.tngtech.archunit.core.domain.JavaCall.Predicates.target;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;
import static org.assertj.core.api.Assertions.assertThat;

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
    // ———————————————————————————————————————————————— the conductor orchestrates and knows nothing else

    /**
     * The conductor talks to workers through contracts, never to their implementations.
     *
     * <p>This is the edge the whole family hangs from: the conductor decides <b>what happens next</b>
     * and a worker decides <b>how</b>, so a conductor that can name {@code ValidateRowsService} is one
     * step from calling it and the saga stops being a saga. Its pom lists only {@code *-api} artifacts
     * today - this rule is what keeps a convenient import from quietly adding one.
     */
    @Test
    void theConductorDoesNotDependOnAWorkersImplementation() {
        ArchRule rule = noClasses()
                .that().resideInAPackage("..ingestion_conductor..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "com.multi.vidulum.ingestion_staging.app..",
                        "com.multi.vidulum.ingestion_staging.domain..",
                        "com.multi.vidulum.ingestion_staging.infrastructure..",
                        "com.multi.vidulum.ingestion_cashflow_writer..",
                        "com.multi.vidulum.ingestion_category_resolution..",
                        "com.multi.vidulum.ingestion_classification..")
                .because("the conductor decides what happens next; a worker decides how, and naming "
                        + "the worker's implementation is one step from calling it");

        rule.check(classesUnderTest);
    }

    /**
     * The conductor does not know a model exists.
     *
     * <p>Classification is a step like any other: the conductor dispatches {@code ClassifyGroups} and
     * reads a reply. Whether anything behind it is a language model, a lookup table or nobody at all is
     * the worker's business - which is also why a dead classifier costs the import nothing (the saga's
     * one worked-around failure, not a fatal one).
     */
    @Test
    void theConductorKnowsNothingAboutAi() {
        ArchRule rule = noClasses()
                .that().resideInAPackage("..ingestion_conductor..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "org.springframework.ai..",
                        "com.multi.vidulum.bank_data_ai_categorization..")
                .because("the conductor dispatches a classification step and reads a reply; what "
                        + "answers it is not its business");

        rule.check(classesUnderTest);
    }

    // ———————————————————————————————————————————————— one owner per kind of data

    /**
     * Rows belong to staging, and only staging writes them.
     *
     * <p>Every other module sees rows through {@code IngestionRowsApi}: the writer reads the valid ones
     * to import, the classifier reads a group's samples. The entity and its repository are staging's
     * alone, because a row's lifecycle - validated, resolved, imported, expired - is one state machine
     * and two writers would be two.
     */
    @Test
    void onlyStagingWritesRows() {
        ArchRule rule = noClasses()
                .that().resideOutsideOfPackage("..ingestion_staging..")
                .should().dependOnClassesThat().haveSimpleName("IngestionRowEntity")
                .orShould().dependOnClassesThat().haveSimpleName("DomainIngestionRowRepository")
                .because("a row's lifecycle is one state machine, and two writers would make it two");

        rule.check(classesUnderTest);
    }

    /**
     * Classification is a leaf: everything may depend on it, it depends on nobody, and nobody on it.
     *
     * <p>It answers one instruction and publishes one reply. Nothing in the family should ever need to
     * name a class of its, which is what makes it replaceable - the whole point of a step whose worker
     * might be a model today and a lookup tomorrow.
     *
     * <p><b>It has no classes yet</b>, so today this rule reports nothing. That is exactly the case a
     * rule can pass for the wrong reason, which is why {@link #shouldProveTheLeafRuleCanActuallyFail}
     * sits next to it.
     */
    @Test
    void nothingDependsOnClassification() {
        ArchRule rule = noClasses()
                .that().resideOutsideOfPackage("..ingestion_classification..")
                .should().dependOnClassesThat().resideInAPackage("..ingestion_classification..")
                .because("the classification worker is replaceable only while nobody names its classes");

        rule.check(classesUnderTest);
    }

    /**
     * The negative proof the leaf rule needs, because it passes today by having nothing to find.
     *
     * <p>The same rule shape is pointed at {@code ingestion_canonical} - a package every module does
     * depend on - and asserted to <b>report violations</b>. If it does not, the mechanism is blind and
     * the green rule above means nothing. This is the test that tells those two apart.
     */
    @Test
    void shouldProveTheLeafRuleCanActuallyFail() {
        ArchRule sameShapeOnAPackageEverybodyUses = noClasses()
                .that().resideOutsideOfPackage("..ingestion_canonical..")
                .should().dependOnClassesThat().resideInAPackage("..ingestion_canonical..");

        EvaluationResult result = sameShapeOnAPackageEverybodyUses.evaluate(classesUnderTest);

        assertThat(result.hasViolation())
                .withFailMessage("the leaf rule's shape found no dependency on canonical, which every "
                        + "module has - so it would not find one on classification either")
                .isTrue();
    }

    // ———————————————————————————————————————————————— the saga's own shapes

    /**
     * Every {@code @KafkaListener} in this family is a socket somebody plugged into, not a loose method.
     *
     * <p>Two kinds count, and the rule must accept both: {@code SagaInstructionHandler} for a worker
     * taking an instruction, and {@code StepReplyHandler} for the conductor taking a reply. Requiring
     * only the first would refuse the one listener that is not a worker.
     */
    @Test
    void everyKafkaListenerImplementsASagaSocket() {
        ArchRule rule = classes()
                .that(describe("have a @KafkaListener method", (JavaClass candidate) ->
                        candidate.getMethods().stream()
                                .anyMatch(method -> method.isAnnotatedWith(KafkaListener.class))))
                .should().implement(SagaInstructionHandler.class)
                .orShould().implement(StepReplyHandler.class)
                .because("a listener without a socket is a method nobody declared, and the interface is "
                        + "what makes the wiring findable with Ctrl+H");

        rule.check(classesUnderTest);
    }

    /**
     * Every saga instruction is a record.
     *
     * <p>They cross Kafka, so they are payloads: immutable, with equality by value and a constructor
     * that can normalise what arrives. A class here would be one with a settable field, and a settable
     * field on something that travelled a topic is a defect waiting for a retry to find it.
     */
    @Test
    void everySagaInstructionIsARecord() {
        ArchRule rule = classes()
                .that().implement(SagaInstruction.class)
                .and().areNotInterfaces()
                .should().beRecords()
                .because("an instruction crosses a topic, so it is a payload - immutable and equal by "
                        + "value");

        rule.check(classesUnderTest);
    }

    /**
     * No cycles between the family's modules.
     *
     * <p>The ingestion family is new, so unlike the rest of the repository it carries no measured debt
     * here - which makes this the cheapest moment to pin it. A cycle is also the one defect that cannot
     * be fixed locally later: it is paid for by splitting something.
     */
    @Test
    void theFamilyHasNoCyclesBetweenItsModules() {
        ArchRule rule = slices()
                .matching("com.multi.vidulum.(ingestion_*)..")
                .should().beFreeOfCycles()
                .because("a cycle is the one defect that cannot be fixed locally - it is paid for by "
                        + "splitting something");

        rule.check(classesUnderTest);

        // Negative control, for the same reason the leaf rule has one: a slice pattern that matched
        // nothing would also be free of cycles. ArchUnit has no notBeFreeOfCycles to invert, so the
        // proof is a rule over the same pattern that MUST report violations - these modules certainly
        // depend on one another, so a silent answer here would mean the pattern produced no slices.
        EvaluationResult slicesExist = slices()
                .matching("com.multi.vidulum.(ingestion_*)..")
                .should().notDependOnEachOther()
                .evaluate(classesUnderTest);

        assertThat(slicesExist.hasViolation())
                .withFailMessage("the slice pattern produced no slices that depend on each other, so "
                        + "\"free of cycles\" above was an answer about nothing")
                .isTrue();
    }


    // ——————————————————————————————— the same three boundaries, asked of method calls rather than types

    /**
     * The three rules above ask which <b>types</b> a module names. These three ask which <b>methods</b>
     * it calls, and the difference is not cosmetic.
     *
     * <p>A module holding a reference to the composite {@code CashFlowModuleApi} - as v1 does, and as any
     * future consumer might - satisfies every type-level rule while calling whatever it likes through it.
     * The type-level rules say "do not name the import contract"; these say "do not call its methods,
     * however you got hold of them". Both are needed: the first keeps the dependency graph honest, the
     * second keeps the behaviour honest.
     */
    @Test
    void nobodyButTheWriterCallsAWriteOnACashFlow() {
        ArchRule rule = noClasses()
                .that().resideOutsideOfPackage("..ingestion_cashflow_writer..")
                .should().callMethodWhere(target(name("createCategory"))
                        .and(target(owner(assignableTo(CashFlowImportModuleApi.class)))))
                .orShould().callMethodWhere(target(name("importHistorical"))
                        .and(target(owner(assignableTo(CashFlowImportModuleApi.class)))))
                .because("writing a statement into a cash flow is the writer's, whatever reference the "
                        + "caller happens to be holding");

        rule.check(classesUnderTest);
    }

    @Test
    void nobodyButStagingCallsAlreadyImported() {
        ArchRule rule = noClasses()
                .that().resideOutsideOfPackage("..ingestion_staging..")
                .should().callMethodWhere(target(name("alreadyImported"))
                        .and(target(owner(assignableTo(CashFlowImportQueryModuleApi.class)))))
                .because("the duplicate check belongs to row validation, and the answer grows with the "
                        + "cash flow's whole history");

        rule.check(classesUnderTest);
    }

    /**
     * The conductor reads a cash flow's shape and nothing else of it.
     *
     * <p>Stated as "calls nothing but {@code skeletonOf}" rather than as a list of forbidden methods, so
     * a method added to the contract tomorrow is refused by default instead of being allowed until
     * somebody remembers this test.
     */
    @Test
    void theConductorCallsNothingOfACashFlowButSkeletonOf() {
        ArchRule rule = noClasses()
                .that().resideInAPackage("..ingestion_conductor..")
                .should().callMethodWhere(
                        target(owner(assignableTo(CashFlowSkeletonModuleApi.class)))
                                .and(DescribedPredicate.not(target(name("skeletonOf")))))
                .because("the conductor orchestrates; the only thing it needs of a cash flow is its "
                        + "shape, and a method added tomorrow should be refused by default");

        rule.check(classesUnderTest);
    }

}
