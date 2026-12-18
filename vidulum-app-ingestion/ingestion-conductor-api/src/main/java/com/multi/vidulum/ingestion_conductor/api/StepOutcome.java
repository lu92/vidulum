package com.multi.vidulum.ingestion_conductor.api;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;


/**
 * What a step produced.
 *
 * <p>Sealed so that the saga's handling can be an exhaustive {@code switch} the compiler checks -
 * which matters here more than usual: the module this replaces keeps three parallel state machines
 * and they diverge precisely in the combinations nobody wrote down.
 *
 * <p><b>The type names are part of the wire contract.</b> {@link StepReply} carries one of these
 * across a topic, and without the discriminator below a reply serialises perfectly and then cannot be
 * read back at all - measured, not foreseen: the round-trip test failed with "cannot construct
 * instance of StepOutcome (no Creators)". Names are written out rather than deduced from the fields so
 * that renaming a Java class does not silently stop every worker's replies from parsing; a name here
 * may be added, never changed.
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.PROPERTY, property = "@type")
@JsonSubTypes({
        @JsonSubTypes.Type(value = RowsValidated.class, name = "RowsValidated"),
        @JsonSubTypes.Type(value = CategoriesResolved.class, name = "CategoriesResolved"),
        @JsonSubTypes.Type(value = GroupsClassified.class, name = "GroupsClassified"),
        @JsonSubTypes.Type(value = DecisionsLearned.class, name = "DecisionsLearned"),
        @JsonSubTypes.Type(value = ResolutionApplied.class, name = "ResolutionApplied"),
        @JsonSubTypes.Type(value = CategoriesProvisioned.class, name = "CategoriesProvisioned"),
        @JsonSubTypes.Type(value = ImportProgress.class, name = "ImportProgress"),
        @JsonSubTypes.Type(value = RowsImported.class, name = "RowsImported"),
        @JsonSubTypes.Type(value = ImportMarked.class, name = "ImportMarked"),
        @JsonSubTypes.Type(value = BalanceConfirmed.class, name = "BalanceConfirmed"),
        @JsonSubTypes.Type(value = ImportCompensated.class, name = "ImportCompensated"),
        @JsonSubTypes.Type(value = LearnedForgotten.class, name = "LearnedForgotten"),
        @JsonSubTypes.Type(value = RowsDiscarded.class, name = "RowsDiscarded")
})
public sealed interface StepOutcome
        permits RowsValidated, CategoriesResolved, GroupsClassified, DecisionsLearned,
        ResolutionApplied, CategoriesProvisioned, ImportProgress, RowsImported,
        ImportMarked, BalanceConfirmed, ImportCompensated, LearnedForgotten, RowsDiscarded {
}
