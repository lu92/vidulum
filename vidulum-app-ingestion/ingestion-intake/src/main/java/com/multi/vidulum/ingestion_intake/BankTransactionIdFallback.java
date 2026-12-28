package com.multi.vidulum.ingestion_intake;

import com.multi.vidulum.common.BankTransactionId;
import com.multi.vidulum.ingestion_canonical.CanonicalRow;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.Objects;

/**
 * Gives an id to a row whose bank gave it none - deterministically, because import idempotency
 * stands on that id.
 *
 * <p>{@code CashFlow.findImported} makes re-uploading a statement a no-op by comparing
 * {@code bankTransactionId}. A random UUID here would therefore mean the same file imported twice
 * enters twice, which is why this is a named function with a test rather than a line in the parser.
 *
 * <h2>Why every column, and not the documented four</h2>
 *
 * <p>The recipe carried in the old code's comment was {@code hash(operationDate + amount + name)}.
 * <b>Measured on the two canonical fixtures, it collapses rows that are different transactions:</b>
 *
 * <pre>
 * recipe                              Nest (402 rows)      Pekao (791 rows)
 * operationDate|amount|currency|name  385 unique, 17 lost  772 unique, 19 lost
 * all seventeen columns               402 unique,  0 lost  791 unique,  0 lost
 * </pre>
 *
 * <p>Two other candidates were considered and rejected on the same evidence:
 *
 * <ul>
 *   <li><b>The line number</b> is available today but is not a property of the transaction. The
 *       ongoing-import case requires a statement whose range overlaps an earlier one to recognise
 *       its 61 repeats as duplicates; the same transaction sits at a different line in the two
 *       files, so a line-number id would make every one of them look new and import it again.
 *   <li><b>The balance after the operation</b> discriminates well and is stable, but it is the
 *       planned eighteenth column (task S19) and Pekao does not publish it at all - so it cannot be
 *       what idempotency rests on.
 * </ul>
 *
 * <p>Hashing the whole row has neither problem: it is a property of the transaction, so it survives
 * re-export and overlapping ranges, and it needs no column the banks do not already give.
 *
 * <h2>What remains undecidable, and what is done about it</h2>
 *
 * <p>Two rows identical in all seventeen columns are indistinguishable from the data alone - two
 * identical coffees, same shop, same day, same amount, no bank id. It did not occur in 1193 real
 * rows, but it is possible, so {@link #of(CanonicalRow, int)} appends the occurrence. That keeps
 * them apart as long as the file carries the whole set of repeats; a statement overlapping only part
 * of such a set will still number them differently, and at that point there is genuinely no
 * information left to tell them apart.
 */
public final class BankTransactionIdFallback {

    private static final int ID_LENGTH = 16;

    /**
     * ASCII unit separator. It cannot occur inside a CSV field, so no two different rows can hash
     * alike merely because their fields concatenate to the same text.
     */
    private static final String FIELD_SEPARATOR = String.valueOf((char) 31);

    /** The id for the first - usually only - row with this content. */
    public static BankTransactionId of(CanonicalRow row) {
        return of(row, 1);
    }

    /**
     * @param occurrence 1-based position among rows identical in every column; only the second and
     *                   further ones are suffixed, so the common case stays a bare hash
     */
    public static BankTransactionId of(CanonicalRow row, int occurrence) {
        Objects.requireNonNull(row, "row is required");
        if (occurrence < 1) {
            throw new IllegalArgumentException("occurrence is 1-based, got " + occurrence);
        }
        String digest = sha256(fingerprintOf(row));
        return BankTransactionId.of(occurrence == 1 ? digest : digest + "-" + occurrence);
    }

    /**
     * Every column except the id itself, in the canonical order.
     *
     * <p>Excluding {@code bankTransactionId} is not an oversight: this function only runs when that
     * column is empty, and including it would make the fingerprint depend on a field that is by
     * definition blank.
     */
    private static String fingerprintOf(CanonicalRow row) {
        return String.join(FIELD_SEPARATOR,
                text(row.name()),
                text(row.description()),
                text(row.bankCategory()),
                row.amount() == null ? "" : row.amount().toPlainString(),
                text(row.currency()),
                row.type() == null ? "" : row.type().name(),
                date(row.operationDate()),
                date(row.bookingDate()),
                text(row.sourceAccountNumber()),
                text(row.targetAccountNumber()),
                text(row.merchant()),
                row.merchantConfidence() == null ? "" : row.merchantConfidence().toString(),
                row.paymentMethod() == null ? "" : row.paymentMethod().name(),
                row.classification() == null ? "" : row.classification().name(),
                text(row.classificationReason()),
                text(row.location()));
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }

    private static String date(LocalDate value) {
        return value == null ? "" : value.toString();
    }

    private static String sha256(String fingerprint) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(fingerprint.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash).substring(0, ID_LENGTH);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required by every JVM", e);
        }
    }

    private BankTransactionIdFallback() {
    }
}
