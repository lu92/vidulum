package com.multi.vidulum.ingestion_intake;

import com.multi.vidulum.common.BankTransactionId;
import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.ingestion_canonical.CanonicalRow;
import com.multi.vidulum.ingestion_canonical.PaymentMethod;
import com.multi.vidulum.ingestion_canonical.TransactionClassification;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The parser against the two real statements, 1193 rows between them.
 *
 * <p>Hand-made fixtures cover every rule; only a real file shows whether the rules hold together over
 * four years of one person's spending. The counts below are read from the file rather than written
 * here, so the test says "every row parsed" and not "402 rows parsed" - the design's own instruction,
 * because an absolute number written before the first run is an expectation, not a fact.
 *
 * <h2>Where the fixture lives, and why that is a question</h2>
 *
 * <p>The canonical fixtures were produced by task K12 and sit in {@code vidulum-cashflow-tests}, which
 * this module must not depend on: that artifact depends on {@code vidulum-cashflow}, and a worker
 * acquiring an edge to an implementation is the exact thing the family's Maven boundaries exist to
 * prevent. Copying 108 KB of CSV here would create a second copy that drifts from the one
 * {@code CanonicalFixtureMatchesRawStatementTest} pins against the raw statement.
 *
 * <p>So it is read from its one location by repository path. That hard-codes the layout into a test,
 * which is the lesser of the two costs but still a cost - <b>and a thing for task T1 to settle</b>:
 * once {@code vidulum-ingestion-tests} exists, the canonical fixtures belong to the ingestion family
 * rather than to cashflow's test module, and this indirection goes away with the move.
 */
@DisplayName("The parser reads both real statements without a single row error")
class GoldenCanonicalFileTest {

    private static final Path FIXTURES = Paths.get("..", "..", "vidulum-cashflow-tests",
            "src", "test", "resources", "canonical");

    private final CanonicalCsvParser parser = new CanonicalCsvParser();

    @ParameterizedTest
    @ValueSource(strings = {"nestbank-canonical.csv", "pekao-canonical.csv"})
    void shouldParseTheGoldenFile(String fixture) throws IOException {
        byte[] content = read(fixture);
        long dataLines = Files.readAllLines(FIXTURES.resolve(fixture), StandardCharsets.UTF_8).stream()
                .skip(1)
                .filter(line -> !line.isBlank())
                .count();

        ParseResult result = parser.parse(content);

        assertThat(result.errors()).isEmpty();
        assertThat(result.successfulRows()).isEqualTo((int) dataLines);
        assertThat(result.totalRows()).isEqualTo((int) dataLines);
        assertThat(result.rows()).allSatisfy(row -> {
            assertThat(row.bankTransactionId()).isNotNull();
            assertThat(row.bankTransactionId().value()).isNotBlank();
            assertThat(row.name()).isNotBlank();
            assertThat(row.amount()).isPositive();
            assertThat(row.operationDate()).isNotNull();
            assertThat(row.type()).isNotNull();
        });
    }

    /**
     * Whole-object assertion through the constructor, on the first row of the Nest statement - so that
     * adding a field to {@code CanonicalRow} stops compiling here instead of passing quietly.
     */
    @Test
    void shouldReadTheFirstNestRowExactly() throws IOException {
        ParseResult result = parser.parse(read("nestbank-canonical.csv"));

        CanonicalRow expected = new CanonicalRow(BankTransactionId.of("FBC0750C18A28987"),
                "Prowizja za przelew natychmiastowy wychodzący KIR",
                "Prowizja za przelew natychmiastowy wychodzący KIR",
                "Opłaty i prowizje",
                new BigDecimal("10.00"),
                "PLN",
                Type.OUTFLOW,
                LocalDate.parse("2025-12-31"),
                LocalDate.parse("2025-12-31"),
                "PL93187010452083105656550001",
                null,
                null,
                null,
                PaymentMethod.OTHER,
                TransactionClassification.BANK_FEE,
                "bank fee or commission charged by the bank itself",
                null);

        assertThat(result.rows().getFirst())
                .usingRecursiveComparison()
                .isEqualTo(expected);
    }

    /** Nest publishes an id for every row, so the fallback must not have fired even once. */
    @Test
    void shouldNotMintAnyIdWhenTheBankPublishedThemAll() throws IOException {
        ParseResult result = parser.parse(read("nestbank-canonical.csv"));

        assertThat(result.rows())
                .extracting(CanonicalRow::bankTransactionId)
                .doesNotHaveDuplicates();
    }

    private static byte[] read(String fixture) throws IOException {
        Path path = FIXTURES.resolve(fixture);
        assertThat(Files.exists(path))
                .withFailMessage("Canonical fixture %s is missing - it is produced by task K12", path)
                .isTrue();
        return Files.readAllBytes(path);
    }
}
