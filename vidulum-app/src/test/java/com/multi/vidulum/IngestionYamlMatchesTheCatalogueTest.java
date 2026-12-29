package com.multi.vidulum;

import com.multi.vidulum.ingestion_conductor.infrastructure.IngestionProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Task K13: the third place a default can be written, and the one nobody was checking.
 *
 * <p>These numbers now live in three places - {@code @DefaultValue} in {@link IngestionProperties},
 * inline in the {@code @Value} placeholders that read them, and in {@code application.yml}. Two tests
 * already pin the first against the second and against the code's constants; this one pins the yml.
 *
 * <p><b>Why the yml holds them at all, having argued it should not.</b> The first version of K13 left
 * the yml empty on the theory that it should list only what a deployment <i>changes</i>. That theory was
 * mine, and this repository disagrees with it in the lines directly above the block:
 * {@code valuation.currency: USD} carries a comment saying it is "stated here rather than defaulted deep
 * in a client". <b>A setting an operator cannot see is a setting nobody tunes</b>, and a record inside a
 * jar is not where anybody looks.
 *
 * <p>So the yml is the visible catalogue and {@code @DefaultValue} is the safety net - a deployment that
 * deletes the block still starts. What must not happen is the two disagreeing, which is silent: the
 * application would do what the yml says while every test asserted what the record says.
 */
@DisplayName("K13: application.yml and the catalogue say the same thing")
class IngestionYamlMatchesTheCatalogueTest {

    @Test
    @DisplayName("Every ingestion key written in the yml carries the catalogue's own default")
    void shouldNotLetTheYamlDriftFromTheCatalogue() throws IOException {
        IngestionProperties fromYaml = boundFromApplicationYaml();
        IngestionProperties fromCatalogue = Binder.get(new StandardEnvironment())
                .bindOrCreate("vidulum.ingestion", IngestionProperties.class);

        // Whole-object comparison on purpose: a key added to the yml and not to this assertion would
        // otherwise go unchecked, which is the failure this file exists to prevent. A deliberate
        // deployment override belongs in a profile, not in the default yml, so equality is the rule.
        assertThat(fromYaml)
                .withFailMessage("application.yml and IngestionProperties disagree.%n  yml:       %s%n"
                        + "  catalogue: %s%nOne of the two is what the application does and the other is "
                        + "what every test asserts.", fromYaml, fromCatalogue)
                .isEqualTo(fromCatalogue);
    }

    /**
     * The yml the application actually ships, read the way Boot reads it.
     *
     * <p>Not a {@code @SpringBootTest}: raising a context to read a file would make this test depend on
     * Mongo and Kafka being up, and the question here has nothing to do with either.
     */
    private static IngestionProperties boundFromApplicationYaml() throws IOException {
        List<PropertySource<?>> loaded = new YamlPropertySourceLoader()
                .load("application.yml", new ClassPathResource("application.yml"));

        assertThat(loaded)
                .as("application.yml must be on the test classpath for this to mean anything")
                .isNotEmpty();

        StandardEnvironment environment = new StandardEnvironment();
        loaded.forEach(source -> environment.getPropertySources().addFirst(source));
        return Binder.get(environment).bindOrCreate("vidulum.ingestion", IngestionProperties.class);
    }
}
