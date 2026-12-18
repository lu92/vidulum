package com.multi.vidulum.ingestion_conductor.api.value;

import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.common.CategoryName;

/**
 * A category and the side it is on.
 *
 * <p>The pair rather than the name alone, because a cash flow may hold one word on both sides -
 * "Transfer" as income and as expense - and answering about one with the other is a whole category of
 * quiet mistake.
 */
public record TypedCategory(CategoryName name, Type type) {
}
