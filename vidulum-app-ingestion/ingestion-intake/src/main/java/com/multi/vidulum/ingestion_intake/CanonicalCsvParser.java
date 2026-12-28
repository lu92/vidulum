package com.multi.vidulum.ingestion_intake;

import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.common.error.ErrorCode;
import com.multi.vidulum.ingestion_canonical.CanonicalColumns;
import com.multi.vidulum.common.BankTransactionId;
import com.multi.vidulum.ingestion_canonical.CanonicalRow;
import com.multi.vidulum.ingestion_canonical.PaymentMethod;
import com.multi.vidulum.ingestion_canonical.TransactionClassification;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Bytes become canonical rows. A leaf: it knows nothing of sessions, cash flows, or what happens to a
 * row next.
 *
 * <p><b>Not a Spring bean, and it takes bytes rather than a {@code MultipartFile}.</b> The parser it
 * replaces is a {@code @Service} holding a web type, so testing it means raising a context and the
 * module drags {@code spring-web} along. Here the conductor creates it with {@code new}, and the web
 * layer stays where the web layer belongs.
 *
 * <p><b>A bad row is never an exception.</b> It is a position in {@link ParseResult#errors()}, so one
 * broken line out of 402 does not take the other 401 with it - the same decision as "a row does not
 * block the statement" in the design. The only thing thrown is
 * {@link InvalidCanonicalCsvException}, and only about the file as a whole.
 *
 * <p>Stateless and therefore thread-safe.
 */
public final class CanonicalCsvParser {

    /**
     * Accepted date spellings.
     *
     * <p>Deliberately without {@code MM/dd/yyyy}, which the parser this replaces also accepted: with
     * {@code dd/MM/yyyy} already in the list, any date whose day is 12 or less parses under both and
     * the first one silently wins. Two readings of {@code 03/04/2023} is not leniency, it is a
     * coin toss over which month a transaction lands in.
     */
    private static final List<DateTimeFormatter> DATE_FORMATS = List.of(
            DateTimeFormatter.ISO_LOCAL_DATE,
            DateTimeFormatter.ofPattern("dd.MM.yyyy"),
            DateTimeFormatter.ofPattern("dd/MM/yyyy"),
            DateTimeFormatter.ofPattern("yyyy/MM/dd"));

    private static final char BOM = '﻿';

    /** UTF-8, because that is what the adapter writes. */
    public ParseResult parse(byte[] content) {
        return parse(content, StandardCharsets.UTF_8);
    }

    public ParseResult parse(byte[] content, Charset charset) {
        if (content == null || content.length == 0) {
            throw new InvalidCanonicalCsvException("The file is empty");
        }
        List<CanonicalRow> rows = new ArrayList<>();
        List<ParseError> errors = new ArrayList<>();
        Map<String, Integer> mintedIdOccurrences = new HashMap<>();

        CSVFormat format = CSVFormat.DEFAULT.builder()
                .setHeader()
                .setSkipHeaderRecord(true)
                .setIgnoreEmptyLines(true)
                .setIgnoreSurroundingSpaces(true)
                .setTrim(true)
                .build();

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new ByteArrayInputStream(content), charset))) {

            skipByteOrderMark(reader);
            try (CSVParser parser = format.parse(reader)) {
                verifyHeader(parser.getHeaderNames());

                for (CSVRecord record : parser) {
                    int lineNo = (int) parser.getCurrentLineNumber();
                    try {
                        rows.add(readRow(record, mintedIdOccurrences));
                    } catch (RowRejected rejected) {
                        errors.add(new ParseError(lineNo, rejected.column, rejected.getMessage(),
                                ErrorCode.INGESTION_INVALID_CSV));
                    }
                }
            }
        } catch (IOException | IllegalArgumentException e) {
            if (e instanceof InvalidCanonicalCsvException invalid) {
                throw invalid;
            }
            throw new InvalidCanonicalCsvException("The file is not a readable CSV: " + e.getMessage(), e);
        }
        return new ParseResult(rows, errors);
    }

    /**
     * Refuses a file whose header disagrees with {@link CanonicalColumns#HEADERS}.
     *
     * <p><b>Checked, not assumed.</b> The parser this replaces <i>sets</i> the header instead of
     * reading it, so a file with the right number of columns in the wrong order is mapped by
     * position without a word - amounts land in dates and nobody finds out until the import.
     */
    private void verifyHeader(List<String> headerNames) {
        if (headerNames == null || headerNames.isEmpty()) {
            throw new InvalidCanonicalCsvException("The file has no header row");
        }
        List<String> actual = List.copyOf(headerNames);
        List<String> missing = CanonicalColumns.HEADERS.stream().filter(c -> !actual.contains(c)).toList();
        if (!missing.isEmpty()) {
            throw new InvalidCanonicalCsvException(
                    "The header is missing the column(s): " + String.join(", ", missing));
        }
        if (!actual.equals(CanonicalColumns.HEADERS)) {
            throw new InvalidCanonicalCsvException(
                    "The header is not the canonical one. Expected " + CanonicalColumns.HEADERS
                            + " but got " + actual);
        }
    }

    private CanonicalRow readRow(CSVRecord record, Map<String, Integer> mintedIdOccurrences) {
        String currency = required(record, CanonicalColumns.CURRENCY);
        CanonicalRow row = new CanonicalRow(
                // The column is text and may be empty; orNull keeps the absence visible so
                // withMintedId below can answer it, and nothing downstream holds a maybe.
                BankTransactionId.orNull(optional(record, CanonicalColumns.BANK_TRANSACTION_ID)),
                required(record, CanonicalColumns.NAME),
                optional(record, CanonicalColumns.DESCRIPTION),
                optional(record, CanonicalColumns.BANK_CATEGORY),
                positiveAmount(record),
                currency,
                type(record),
                requiredDate(record, CanonicalColumns.OPERATION_DATE),
                optionalDate(record, CanonicalColumns.BOOKING_DATE),
                optional(record, CanonicalColumns.SOURCE_ACCOUNT_NUMBER),
                optional(record, CanonicalColumns.TARGET_ACCOUNT_NUMBER),
                optional(record, CanonicalColumns.MERCHANT),
                optionalConfidence(record),
                // An unknown word is not an error: the producer may know words this side does not.
                PaymentMethod.OTHER,
                TransactionClassification.fromString(optional(record, CanonicalColumns.CLASSIFICATION)),
                optional(record, CanonicalColumns.CLASSIFICATION_REASON),
                optional(record, CanonicalColumns.LOCATION));

        row = withPaymentMethod(row, optional(record, CanonicalColumns.PAYMENT_METHOD));
        return row.bankTransactionId() == null
                ? withMintedId(row, mintedIdOccurrences)
                : row;
    }

    /**
     * Reads the payment method as a word, and falls back to the Polish operation-type heuristic.
     *
     * <p>The column is normally one of {@link PaymentMethod}'s own names. When it holds something
     * else, the text is still worth one guess - some producers write the bank's operation type
     * there - and anything unrecognised ends at {@link PaymentMethod#OTHER} without an error.
     */
    private CanonicalRow withPaymentMethod(CanonicalRow row, String raw) {
        PaymentMethod method = PaymentMethod.OTHER;
        if (raw != null && !raw.isBlank()) {
            method = PolishBankPaymentMethods.fromOperationType(raw);
            for (PaymentMethod candidate : PaymentMethod.values()) {
                if (candidate.name().equalsIgnoreCase(raw.trim())) {
                    method = candidate;
                    break;
                }
            }
        }
        return new CanonicalRow(row.bankTransactionId(), row.name(), row.description(),
                row.bankCategory(), row.amount(), row.currency(), row.type(), row.operationDate(),
                row.bookingDate(), row.sourceAccountNumber(), row.targetAccountNumber(),
                row.merchant(), row.merchantConfidence(), method, row.classification(),
                row.classificationReason(), row.location());
    }

    private CanonicalRow withMintedId(CanonicalRow row, Map<String, Integer> occurrences) {
        BankTransactionId first = BankTransactionIdFallback.of(row);
        int occurrence = occurrences.merge(first.value(), 1, Integer::sum);
        BankTransactionId id = BankTransactionIdFallback.of(row, occurrence);
        return new CanonicalRow(id, row.name(), row.description(), row.bankCategory(), row.amount(),
                row.currency(), row.type(), row.operationDate(), row.bookingDate(),
                row.sourceAccountNumber(), row.targetAccountNumber(), row.merchant(),
                row.merchantConfidence(), row.paymentMethod(), row.classification(),
                row.classificationReason(), row.location());
    }

    private String optional(CSVRecord record, String column) {
        if (!record.isMapped(column)) {
            return null;
        }
        String value = record.get(column);
        return value == null || value.isBlank() ? null : value.trim();
    }

    private String required(CSVRecord record, String column) {
        String value = optional(record, column);
        if (value == null) {
            throw new RowRejected(column, column + " is required");
        }
        return value;
    }

    /**
     * The amount, which is always positive - {@code type} carries the direction.
     *
     * <p>Accepts a comma decimal separator and thousands separators, including the non-breaking space
     * real bank exports use. The scale of what was written is preserved: {@code 1234,50} becomes
     * {@code 1234.50} and not {@code 1234.5}, because the two are equal under {@code compareTo} and
     * not under {@code equals}, and only the latter survives a round trip through storage.
     */
    private BigDecimal positiveAmount(CSVRecord record) {
        String raw = required(record, CanonicalColumns.AMOUNT);
        String normalized = raw.replace(" ", "")
                .replace(" ", "")
                .replace(",", ".");
        BigDecimal amount;
        try {
            amount = new BigDecimal(normalized);
        } catch (NumberFormatException e) {
            throw new RowRejected(CanonicalColumns.AMOUNT, "'" + raw + "' is not an amount");
        }
        if (amount.signum() <= 0) {
            throw new RowRejected(CanonicalColumns.AMOUNT,
                    "amount must be positive - the direction is said by '" + CanonicalColumns.TYPE
                            + "', not by a sign; got " + raw);
        }
        return amount;
    }

    private Type type(CSVRecord record) {
        String raw = required(record, CanonicalColumns.TYPE);
        for (Type candidate : Type.values()) {
            if (candidate.name().equalsIgnoreCase(raw)) {
                return candidate;
            }
        }
        throw new RowRejected(CanonicalColumns.TYPE,
                "'" + raw + "' is not a direction; expected INFLOW or OUTFLOW");
    }

    private LocalDate requiredDate(CSVRecord record, String column) {
        String raw = required(record, column);
        return parseDate(raw, column);
    }

    private LocalDate optionalDate(CSVRecord record, String column) {
        String raw = optional(record, column);
        return raw == null ? null : parseDate(raw, column);
    }

    private LocalDate parseDate(String raw, String column) {
        for (DateTimeFormatter formatter : DATE_FORMATS) {
            try {
                return LocalDate.parse(raw, formatter);
            } catch (RuntimeException ignored) {
                // try the next spelling
            }
        }
        throw new RowRejected(column, "'" + raw + "' is not a date");
    }

    private Double optionalConfidence(CSVRecord record) {
        String raw = optional(record, CanonicalColumns.MERCHANT_CONFIDENCE);
        if (raw == null) {
            return null;
        }
        try {
            return Double.valueOf(raw.replace(",", "."));
        } catch (NumberFormatException e) {
            throw new RowRejected(CanonicalColumns.MERCHANT_CONFIDENCE,
                    "'" + raw + "' is not a confidence between 0 and 1");
        }
    }

    /**
     * Drops a leading byte order mark, once, before anything reads the header.
     *
     * <p>Here rather than when comparing the header, which is where the fix first went: leaving the
     * mark in place makes the first column's name {@code \uFEFFbankTransactionId}, so the header
     * comparison can be patched into passing while every row still reads that column as absent - and
     * the first column of the canonical file is the transaction id, so the symptom is an id minted
     * over one the bank actually gave. One mark, one place.
     */
    private static void skipByteOrderMark(BufferedReader reader) throws IOException {
        reader.mark(1);
        if (reader.read() != BOM) {
            reader.reset();
        }
    }

    /** Internal control flow only: becomes a {@link ParseError}, never leaves this class. */
    private static final class RowRejected extends RuntimeException {
        private final String column;

        private RowRejected(String column, String message) {
            super(message);
            this.column = column;
        }
    }
}
