package com.multi.vidulum.ingestion_intake;

import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.common.error.ErrorCode;
import com.multi.vidulum.ingestion_canonical.CanonicalColumns;
import com.multi.vidulum.ingestion_canonical.CanonicalRow;
import com.multi.vidulum.ingestion_canonical.PaymentMethod;
import com.multi.vidulum.ingestion_canonical.TransactionClassification;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Bytes become canonical rows, and a bad row stays one bad row")
class CanonicalCsvParserTest {

    private static final String HEADER = String.join(",", CanonicalColumns.HEADERS);
    private final CanonicalCsvParser parser = new CanonicalCsvParser();

    @Nested
    @DisplayName("the file as a whole")
    class TheFile {

        @Test
        void shouldRefuseFileWithoutHeader() {
            byte[] content = utf8("FBC075,Zakup,,Zakupy,21.99,PLN,OUTFLOW,2025-12-31,,,,,,,,,\n");

            assertThatThrownBy(() -> parser.parse(content))
                    .isInstanceOf(InvalidCanonicalCsvException.class);
        }

        @Test
        void shouldRefuseHeaderWithMissingColumn() {
            byte[] content = utf8(HEADER.replace(",type,", ",") + "\n");

            assertThatThrownBy(() -> parser.parse(content))
                    .isInstanceOf(InvalidCanonicalCsvException.class)
                    .hasMessageContaining("type");
        }

        @Test
        void shouldRefuseEmptyFile() {
            assertThatThrownBy(() -> parser.parse(new byte[0]))
                    .isInstanceOf(InvalidCanonicalCsvException.class);
            assertThatThrownBy(() -> parser.parse(null))
                    .isInstanceOf(InvalidCanonicalCsvException.class);
        }

        /**
         * Not an error. An owner who exported a range with no transactions has an empty statement,
         * not a broken one - and task S20 depends on telling those two apart.
         */
        @Test
        void shouldAcceptHeaderOnlyFile() {
            ParseResult result = parser.parse(utf8(HEADER + "\n"));

            assertThat(result.rows()).isEmpty();
            assertThat(result.errors()).isEmpty();
            assertThat(result.totalRows()).isZero();
            assertThat(result.isEmpty()).isTrue();
        }

        @Test
        void shouldSkipBlankLines() {
            ParseResult result = parser.parse(utf8(HEADER + "\n" + row("A") + "\n\n\n" + row("B") + "\n"));

            assertThat(result.successfulRows()).isEqualTo(2);
            assertThat(result.errors()).isEmpty();
        }

        @Test
        void shouldReadBomWithoutBreakingFirstColumn() {
            ParseResult result = parser.parse(utf8("﻿" + HEADER + "\n" + row("A") + "\n"));

            assertThat(result.errors()).isEmpty();
            assertThat(result.rows()).singleElement()
                    .extracting(row -> row.bankTransactionId().value()).isEqualTo("A");
        }

        @Test
        void shouldReadCp1250() {
            Charset cp1250 = Charset.forName("windows-1250");
            String csv = HEADER + "\n" + row("A").replace("Zakup", "Żabka") + "\n";

            ParseResult result = parser.parse(csv.getBytes(cp1250), cp1250);

            assertThat(result.rows()).singleElement()
                    .extracting(CanonicalRow::name).isEqualTo("Żabka");
        }

        @Test
        void shouldHandleCrlf() {
            ParseResult result = parser.parse(utf8(HEADER + "\r\n" + row("A") + "\r\n"));

            assertThat(result.errors()).isEmpty();
            assertThat(result.rows()).singleElement()
                    .extracting(CanonicalRow::location).isNull();
        }
    }

    @Nested
    @DisplayName("one row at a time")
    class OneRow {

        @Test
        void shouldReportBadDateAndKeepOtherRows() {
            String csv = HEADER + "\n" + row("A") + "\n" + row("B") + "\n" + row("C") + "\n"
                    + row("D").replace("2025-12-31", "2023-13-45") + "\n" + row("E") + "\n";

            ParseResult result = parser.parse(utf8(csv));

            assertThat(result.successfulRows()).isEqualTo(4);
            assertThat(result.totalRows()).isEqualTo(5);
            assertThat(result.errors()).singleElement().satisfies(error -> {
                assertThat(error.lineNo()).isEqualTo(5);
                assertThat(error.column()).isEqualTo("operationDate");
                assertThat(error.code()).isEqualTo(ErrorCode.INGESTION_INVALID_CSV);
            });
        }

        @ParameterizedTest
        @ValueSource(strings = {"2023-01-13", "13.01.2023", "13/01/2023", "2023/01/13"})
        void shouldAcceptEverySupportedDateFormat(String spelling) {
            ParseResult result = parser.parse(
                    utf8(HEADER + "\n" + row("A").replace("2025-12-31", spelling) + "\n"));

            assertThat(result.errors()).isEmpty();
            assertThat(result.rows()).singleElement()
                    .extracting(CanonicalRow::operationDate).isEqualTo(LocalDate.parse("2023-01-13"));
        }

        @Test
        void shouldParseAmountWithCommaDecimalSeparator() {
            ParseResult result = parser.parse(
                    utf8(HEADER + "\n" + row("A").replace("21.99", "\"1234,50\"") + "\n"));

            assertThat(result.rows()).singleElement()
                    .extracting(CanonicalRow::amount).isEqualTo(new BigDecimal("1234.50"));
        }

        @Test
        void shouldParseAmountWithThousandsSeparator() {
            ParseResult spaced = parser.parse(
                    utf8(HEADER + "\n" + row("A").replace("21.99", "\"1 234,50\"") + "\n"));
            ParseResult plain = parser.parse(
                    utf8(HEADER + "\n" + row("B").replace("21.99", "1234.50") + "\n"));

            assertThat(spaced.rows().getFirst().amount()).isEqualTo(new BigDecimal("1234.50"));
            assertThat(plain.rows().getFirst().amount()).isEqualTo(new BigDecimal("1234.50"));
        }

        @Test
        void shouldReportNegativeAmount() {
            ParseResult result = parser.parse(
                    utf8(HEADER + "\n" + row("A").replace("21.99", "-23.45") + "\n"));

            assertThat(result.rows()).isEmpty();
            assertThat(result.errors()).singleElement()
                    .extracting(ParseError::column).isEqualTo("amount");
        }

        @Test
        void shouldReportUnknownType() {
            ParseResult result = parser.parse(
                    utf8(HEADER + "\n" + row("A").replace("OUTFLOW", "WYDATEK") + "\n"));

            assertThat(result.errors()).singleElement()
                    .extracting(ParseError::column).isEqualTo("type");
        }

        /** The producer is allowed to know words this side does not - that is the text contract. */
        @Test
        void shouldDefaultUnknownClassificationToUnknown() {
            ParseResult result = parser.parse(
                    utf8(HEADER + "\n" + rowWith("A", "CRYPTO_SWAP", "CARD") + "\n"));

            assertThat(result.errors()).isEmpty();
            assertThat(result.rows()).singleElement()
                    .extracting(CanonicalRow::classification).isEqualTo(TransactionClassification.UNKNOWN);
        }

        @Test
        void shouldDefaultUnknownPaymentMethodToOther() {
            ParseResult result = parser.parse(
                    utf8(HEADER + "\n" + rowWith("A", "MERCHANT", "BITCOIN") + "\n"));

            assertThat(result.errors()).isEmpty();
            assertThat(result.rows()).singleElement()
                    .extracting(CanonicalRow::paymentMethod).isEqualTo(PaymentMethod.OTHER);
        }

        @Test
        void shouldKeepQuotedCommasInDescription() {
            String csv = HEADER + "\n"
                    + "A,Zakup,\"ŻABKA, WARSZAWA, UL. X\",Zakupy,21.99,PLN,OUTFLOW,2025-12-31,,,,,,,,,\n";

            ParseResult result = parser.parse(utf8(csv));

            assertThat(result.rows()).singleElement()
                    .extracting(CanonicalRow::description).isEqualTo("ŻABKA, WARSZAWA, UL. X");
        }
    }

    @Nested
    @DisplayName("minting an id the bank did not give")
    class MintingIds {

        @Test
        void shouldMintDeterministicIdWhenMissing() {
            String csv = HEADER + "\n" + row("") + "\n";

            String first = parser.parse(utf8(csv)).rows().getFirst().bankTransactionId().value();
            String second = parser.parse(utf8(csv)).rows().getFirst().bankTransactionId().value();

            assertThat(first).isNotBlank().hasSize(16).isEqualTo(second);
        }

        @Test
        void shouldMintDifferentIdsForDifferentRows() {
            String csv = HEADER + "\n" + row("") + "\n" + row("").replace("Zakup", "Inny zakup") + "\n";

            ParseResult result = parser.parse(utf8(csv));

            assertThat(result.rows()).hasSize(2);
            assertThat(result.rows().getFirst().bankTransactionId())
                    .isNotEqualTo(result.rows().getLast().bankTransactionId());
        }

        @Test
        void shouldNotMintIdWhenBankGaveOne() {
            ParseResult result = parser.parse(utf8(HEADER + "\n" + row("2023011301") + "\n"));

            assertThat(result.rows()).singleElement()
                    .extracting(row -> row.bankTransactionId().value()).isEqualTo("2023011301");
        }

        /** Deduplication is staging's business; the parser must not quietly drop the second one. */
        @Test
        void shouldPassThroughDuplicateIdsWithinFile() {
            ParseResult result = parser.parse(
                    utf8(HEADER + "\n" + row("SAME") + "\n" + row("SAME") + "\n"));

            assertThat(result.rows()).hasSize(2)
                    .allMatch(r -> "SAME".equals(r.bankTransactionId().value()));
        }

        /**
         * Beyond the specification's table, and the reason the id is more than a hash: two rows
         * identical in every column still have to be two rows.
         */
        @Test
        void shouldSeparateRowsIdenticalInEveryColumn() {
            ParseResult result = parser.parse(
                    utf8(HEADER + "\n" + row("") + "\n" + row("") + "\n"));

            assertThat(result.rows()).hasSize(2);
            assertThat(result.rows().getFirst().bankTransactionId())
                    .isNotEqualTo(result.rows().getLast().bankTransactionId());
        }

        /**
         * The property a line-number-based id would not have, and the one the ongoing-import case
         * needs: the same transaction keeps its id when the statement around it changes.
         */
        @Test
        void shouldMintTheSameIdRegardlessOfPositionInTheFile() {
            ParseResult early = parser.parse(utf8(HEADER + "\n" + row("") + "\n" + row("X") + "\n"));
            ParseResult late = parser.parse(
                    utf8(HEADER + "\n" + row("Y") + "\n" + row("Z") + "\n" + row("") + "\n"));

            assertThat(early.rows().getFirst().bankTransactionId())
                    .isEqualTo(late.rows().getLast().bankTransactionId());
        }
    }

    private static String row(String id) {
        return rowWith(id, "MERCHANT", "CARD");
    }

    private static String rowWith(String id, String classification, String paymentMethod) {
        return id + ",Zakup,,Zakupy kartą,21.99,PLN,OUTFLOW,2025-12-31,,,,,," + paymentMethod + ","
                + classification + ",,";
    }

    private static byte[] utf8(String csv) {
        return csv.getBytes(StandardCharsets.UTF_8);
    }

    static {
        assertThat(Type.values()).hasSize(2);
    }
}
