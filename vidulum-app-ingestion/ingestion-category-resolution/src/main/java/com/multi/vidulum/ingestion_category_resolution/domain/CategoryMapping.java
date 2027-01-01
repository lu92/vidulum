package com.multi.vidulum.ingestion_category_resolution.domain;

import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.common.CategoryName;
import com.multi.vidulum.ingestion_conductor.api.value.MappingAction;
import com.multi.vidulum.ingestion_conductor.api.value.MappingId;
import com.multi.vidulum.ingestion_conductor.api.value.ResolutionSource;

import java.time.ZonedDateTime;
import java.util.Objects;

/**
 * What this cash flow has been taught about one word a bank uses.
 *
 * <p><b>Knowledge about a bank, not about a statement.</b> That is the distinction the whole module
 * rests on and the reason compensation leaves mappings alone while it removes learned patterns: a
 * pattern came from the same decision as the import being undone, but "this bank writes
 * {@code Przelewy wychodzące} and the owner files it under Transfers" stays true after the import is
 * gone. Rolling it back would make the owner answer the same question on the next upload.
 *
 * <p><b>Per cash flow, not per owner.</b> Two cash flows of one person can file the same bank word
 * differently - a business account's {@code Opłaty i prowizje} is a cost, a private one's may sit under
 * something else - and a mapping that spanned both would quietly decide for the second.
 *
 * <h2>Why it remembers where it came from</h2>
 *
 * <p>{@code learnedFrom} separates a mapping the owner stated from one a model proposed and one derived
 * from a pattern. Those are not equally trustworthy and the ladder does not treat them so; keeping the
 * provenance is also what makes {@code forget} (task R7) able to drop only what a machine decided.
 * {@code confidence} is filled in only where provenance is {@code AI}, which is why it is an
 * {@code Integer} rather than an {@code int} - zero would be a claim, and absent is the truth.
 *
 * <h2>Why it carries a version</h2>
 *
 * <p>Each mapping is <b>one document</b>, so a {@code @Version} here is a real conditional write rather
 * than the decoration it would be on an embedded array. Two uploads of the same cash flow can be
 * answering questions about the same bank word at once - two browser tabs is enough - and without it the
 * second save silently overwrites the first. The cash flow aggregate carries one for the same reason and
 * for the same measured defect (F35); most other aggregates here still do not (F57).
 *
 * @param parentCategoryName {@code null} means a top-level category - the same encoding
 *                           {@code CategoryNodeView.isRoot()} uses, so both halves agree on what a root is
 * @param confidence         present only when {@code learnedFrom} is {@code AI}
 * @param version            {@code null} until the document has been written once
 * @see <a href="file:../../../../../../../../../docs/features-backlog/ingestion-conductor-design/07-ingestion-category-resolution.md">specification 07</a>
 */
public record CategoryMapping(MappingId mappingId,
                              CashFlowId cashFlowId,
                              String bankCategoryName,
                              CategoryName targetCategoryName,
                              CategoryName parentCategoryName,
                              Type categoryType,
                              MappingAction action,
                              Integer confidence,
                              ResolutionSource learnedFrom,
                              ZonedDateTime createdAt,
                              ZonedDateTime updatedAt,
                              Long version) {

    public CategoryMapping {
        Objects.requireNonNull(mappingId, "mappingId is required");
        Objects.requireNonNull(cashFlowId, "cashFlowId is required - a mapping belongs to one cash flow");
        Objects.requireNonNull(targetCategoryName, "a mapping with no target decides nothing");
        Objects.requireNonNull(categoryType, "INFLOW or OUTFLOW: a category means different things either side");
        Objects.requireNonNull(learnedFrom, "a mapping that cannot say where it came from cannot be forgotten selectively");

        if (bankCategoryName == null || bankCategoryName.isBlank()) {
            // The bank's own word is the key this is looked up by. A blank one would match the rows
            // whose bank category is empty - which is 265 of 791 on the Pekao fixture (R9) - and decide
            // all of them from one answer the owner never gave about them.
            throw new IllegalArgumentException("a mapping keyed on a blank bank category matches everything");
        }
        if (confidence != null && learnedFrom != ResolutionSource.AI) {
            throw new IllegalArgumentException("confidence belongs to a model's answer, and this one came from "
                    + learnedFrom);
        }
    }

    /** Whether this mapping answers for the word the bank wrote, ignoring how it was capitalised. */
    public boolean answersFor(String bankCategory, Type type) {
        return categoryType == type
                && bankCategory != null
                && bankCategoryName.equalsIgnoreCase(bankCategory.trim());
    }
}
