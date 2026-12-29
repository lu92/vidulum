package com.multi.vidulum.ingestion_tests;

import com.multi.vidulum.ingestion_conductor.infrastructure.IngestionProperties;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.StandardEnvironment;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Task K13: one setting, one default - including the ones written twice.
 *
 * <p><b>The gap this closes.</b> Four keys of this family carry their default in <b>two</b> places: the
 * catalogue declares it with {@code @DefaultValue}, and the class that actually reads the key writes it
 * again inline - {@code ${vidulum.ingestion.step.partitions:1}}. {@code IngestionPropertiesDefaultsTest}
 * cannot see that: it compares the catalogue against <i>constants in code</i>, not against literals
 * inside annotations. So the catalogue could say {@code PT24H} while the reader defaulted to
 * {@code PT1H}, and every test would pass while the documentation lied.
 *
 * <p><b>Solved by a test rather than by moving the readers.</b> {@code ValidateRowsService} lives in
 * {@code ingestion-staging}, which depends on the conductor's <i>contract</i> and not on the conductor -
 * and that is the boundary this family is built on, not an accident to be fixed. A property name is
 * therefore a <b>text contract</b>, exactly like the classification vocabulary shared between the
 * adapter and ingestion: duplication across a boundary needs a test, not a module.
 *
 * <p>It lives here because only this artifact sees the whole family at once - the same reason the
 * boundary rules do.
 */
@DisplayName("K13: a default written twice is written identically")
class ConfigurationDefaultsAgreeTest {

    /** {@code ${some.key:the default}} - the default is everything after the first colon. */
    private static final Pattern PLACEHOLDER =
            Pattern.compile("\\$\\{(vidulum\\.ingestion\\.[^:}]+):([^}]*)}");

    private static JavaClasses familyClasses;

    @BeforeAll
    static void importProductionClasses() {
        familyClasses = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("com.multi.vidulum.ingestion_conductor",
                        "com.multi.vidulum.ingestion_staging",
                        "com.multi.vidulum.ingestion_cashflow_writer",
                        "com.multi.vidulum.ingestion_category_resolution",
                        "com.multi.vidulum.ingestion_intake");
    }

    @Test
    @DisplayName("Every inline default in the family equals the one the catalogue declares")
    void shouldAgreeWithTheCatalogueOnEveryInlineDefault() {
        Map<String, String> inlineDefaults = inlineDefaultsAcrossTheFamily();

        // Not just "not empty": the number is asserted because a scan that silently stopped finding
        // things would otherwise read as a family that stopped writing them. Four today - transport,
        // partitions, replicas and the rows TTL; raise this deliberately when a fifth is written.
        assertThat(inlineDefaults)
                .as("every vidulum.ingestion placeholder the family writes with a default of its own")
                .hasSize(4)
                .containsKeys("vidulum.ingestion.step.transport",
                        "vidulum.ingestion.step.partitions",
                        "vidulum.ingestion.step.replicas",
                        "vidulum.ingestion.rows.ttl");

        Map<String, String> fromCatalogue = catalogueDefaults();

        inlineDefaults.forEach((key, inline) -> {
            assertThat(fromCatalogue)
                    .withFailMessage("%s is read with an inline default of '%s' but the catalogue does "
                            + "not declare it at all - a key nobody documented is a key nobody can find",
                            key, inline)
                    .containsKey(key);

            assertThat(inline)
                    .withFailMessage("%s defaults to '%s' where it is read and to '%s' in the "
                            + "catalogue - one setting, two answers", key, inline, fromCatalogue.get(key))
                    .isEqualTo(fromCatalogue.get(key));
        });
    }

    /**
     * Every {@code vidulum.ingestion} placeholder the family writes, with the default it carries.
     *
     * <p>Two shapes, because the family uses two: a {@code @Value} on a field, and a {@code String}
     * constant holding a SpEL expression - {@code SagaInstructionHandler.ACTIVE_ON_KAFKA} switches a
     * listener on by comparing the transport property inside one. Reading only annotations would have
     * missed the second, and it is the one carrying the transport default, which is the key whose wrong
     * value this repository has already paid for.
     */
    private static Map<String, String> inlineDefaultsAcrossTheFamily() {
        Map<String, String> found = new LinkedHashMap<>();

        for (var javaClass : familyClasses) {
            Class<?> reflected;
            try {
                reflected = javaClass.reflect();
            } catch (NoClassDefFoundError | RuntimeException notLoadable) {
                continue;
            }
            for (Field field : reflected.getDeclaredFields()) {
                Value annotation = field.getAnnotation(Value.class);
                if (annotation != null) {
                    collectFrom(annotation.value(), found);
                }
                if (Modifier.isStatic(field.getModifiers()) && field.getType() == String.class) {
                    collectFrom(constantValueOf(field), found);
                }
            }
        }
        return found;
    }

    private static void collectFrom(String expression, Map<String, String> found) {
        if (expression == null) {
            return;
        }
        Matcher matcher = PLACEHOLDER.matcher(expression);
        while (matcher.find()) {
            found.put(matcher.group(1), matcher.group(2));
        }
    }

    private static String constantValueOf(Field field) {
        try {
            field.setAccessible(true);
            return (String) field.get(null);
        } catch (ReflectiveOperationException | RuntimeException cannotRead) {
            return null;
        }
    }

    /**
     * The catalogue's own defaults, as a deployment that sets nothing would get them.
     *
     * <p>Rendered back to text so the two sides are compared the way a reader compares them: the
     * catalogue says {@code PT24H} and the placeholder says {@code PT24H}, and a {@code Duration} that
     * prints as {@code PT24H} is the same answer however it was spelled on the way in.
     */
    private static Map<String, String> catalogueDefaults() {
        IngestionProperties defaults = Binder.get(new StandardEnvironment())
                .bindOrCreate("vidulum.ingestion", IngestionProperties.class);

        Map<String, String> catalogue = new LinkedHashMap<>();
        catalogue.put("vidulum.ingestion.step.transport", defaults.step().transport());
        catalogue.put("vidulum.ingestion.step.partitions", String.valueOf(defaults.step().partitions()));
        catalogue.put("vidulum.ingestion.step.replicas", String.valueOf(defaults.step().replicas()));
        catalogue.put("vidulum.ingestion.step.max-attempts", String.valueOf(defaults.step().maxAttempts()));
        catalogue.put("vidulum.ingestion.step.timeout", defaults.step().timeout().toString());
        catalogue.put("vidulum.ingestion.rows.ttl", defaults.rows().ttl().toString());
        catalogue.put("vidulum.ingestion.session.rollback-window",
                defaults.session().rollbackWindow().toString());
        return catalogue;
    }
}
