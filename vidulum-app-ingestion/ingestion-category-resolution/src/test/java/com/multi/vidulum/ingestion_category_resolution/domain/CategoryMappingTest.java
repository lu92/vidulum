package com.multi.vidulum.ingestion_category_resolution.domain;

import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.common.CashFlowId;
import com.multi.vidulum.common.CategoryName;
import com.multi.vidulum.ingestion_conductor.api.value.MappingAction;
import com.multi.vidulum.ingestion_conductor.api.value.MappingId;
import com.multi.vidulum.ingestion_conductor.api.value.ResolutionSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.ZonedDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("A mapping is knowledge about a bank, and it refuses to be knowledge about nothing")
class CategoryMappingTest {

    private static final ZonedDateTime NOW = ZonedDateTime.parse("2026-01-15T10:00:00Z");
    private static final CashFlowId CASH_FLOW = CashFlowId.of("CF10000001");

    /**
     * The invariant with a number behind it.
     *
     * <p>A mapping keyed on a blank bank category would answer for every row the bank left
     * uncategorised - <b>265 of 791</b> on the Pekao fixture (R9) - and decide all of them from one
     * answer the owner never gave about any of them.
     */
    @Test
    @DisplayName("A blank bank category is refused, because it would match everything")
    void shouldRefuseAMappingKeyedOnNothing() {
        assertThatThrownBy(() -> mapping("", ResolutionSource.USER, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("matches everything");
        assertThatThrownBy(() -> mapping("   ", ResolutionSource.USER, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> mapping(null, ResolutionSource.USER, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    /**
     * Confidence is a model's word, so it may not be attached to an owner's.
     *
     * <p>Without this, a mapping the owner stated outright could be stored with a confidence of 60 and
     * read later as a guess - and the ladder treats guesses differently from statements.
     */
    @Test
    @DisplayName("Confidence belongs to an AI mapping and to no other kind")
    void shouldRefuseConfidenceOnAMappingNobodyGuessed() {
        assertThatThrownBy(() -> mapping("Zakupy kartą", ResolutionSource.USER, 60))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("came from");

        assertThatCode(() -> mapping("Zakupy kartą", ResolutionSource.AI, 60))
                .doesNotThrowAnyException();
        assertThatCode(() -> mapping("Zakupy kartą", ResolutionSource.AI, null))
                .as("a model that did not report a confidence is absent, not zero")
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("It answers for the bank's word however the bank capitalised it")
    void shouldAnswerForTheSameWordInAnyCase() {
        CategoryMapping mapping = mapping("Zakupy kartą", ResolutionSource.USER, null);

        assertThat(mapping.answersFor("Zakupy kartą", Type.OUTFLOW)).isTrue();
        assertThat(mapping.answersFor("zakupy kartą", Type.OUTFLOW)).isTrue();
        assertThat(mapping.answersFor("  ZAKUPY KARTĄ  ", Type.OUTFLOW)).isTrue();
    }

    /**
     * One word means different things either side of zero.
     *
     * <p>"Transfer" as income and "Transfer" as spending are two categories in a cash flow, so a mapping
     * that ignored direction would file a refund under the same heading as a payment.
     */
    @Test
    @DisplayName("It does not answer across directions")
    void shouldNotAnswerForTheOtherDirection() {
        CategoryMapping mapping = mapping("Przelewy", ResolutionSource.USER, null);

        assertThat(mapping.answersFor("Przelewy", Type.OUTFLOW)).isTrue();
        assertThat(mapping.answersFor("Przelewy", Type.INFLOW)).isFalse();
    }

    @Test
    @DisplayName("A null parent means a top-level category, which is the contract's own encoding")
    void shouldAllowATopLevelTarget() {
        assertThat(mapping("Opłaty i prowizje", ResolutionSource.USER, null).parentCategoryName())
                .isNull();
    }

    private static CategoryMapping mapping(String bankCategory, ResolutionSource learnedFrom,
                                           Integer confidence) {
        return new CategoryMapping(MappingId.of("MAP-1"), CASH_FLOW, bankCategory,
                new CategoryName("Groceries"), null, Type.OUTFLOW, MappingAction.CREATE_NEW,
                confidence, learnedFrom, NOW, NOW, null);
    }
}
