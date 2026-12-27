package com.multi.vidulum.ingestion_conductor.policy;

import com.multi.vidulum.cashflow.api.Type;
import com.multi.vidulum.common.CategoryName;
import com.multi.vidulum.ingestion_conductor.api.value.MappingAction;
import com.multi.vidulum.ingestion_conductor.api.value.Option;
import com.multi.vidulum.ingestion_conductor.api.value.ResolutionSource;
import com.multi.vidulum.ingestion_conductor.api.value.Suggestion;
import com.multi.vidulum.ingestion_conductor.domain.AutonomyPolicy;
import com.multi.vidulum.ingestion_conductor.domain.AutoResolveReason;
import com.multi.vidulum.ingestion_conductor.domain.GroupRecord;
import com.multi.vidulum.ingestion_conductor.saga.AutoResolved;
import com.multi.vidulum.ingestion_conductor.saga.DecisionRequest;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Which unsettled groups are worth a question - <b>the single largest lever in this whole design</b>.
 *
 * <p>Not the saga, and not Kafka: asking per group instead of per row takes 402 rows down to 22
 * questions on the Nest fixture and 165 on the card-heavy Pekao one, and this filter takes either
 * down to at most seven. <b>On Pekao that is a real conflict, not a comfortable margin:</b> 90% of
 * value there needs 35 questions, so the limit wins and the session has to report how much value the
 * seven actually covered (S8). The tail - groups of one or two rows for
 * twelve złoty - is not a question. It gets the best option available, or the policy's fallback, and
 * the owner reviews it after the import with the money already in the cash flow.
 *
 * <p><b>When the two limits conflict, the question limit wins.</b> Measured on a real card statement:
 * 90% of the value needs 35 groups, and the cap is 7. Raising the cap would turn one screen into
 * thirty-five decisions and defeat the purpose; the honest answer is to ask seven and <i>report</i>
 * what share they covered, which is what {@link DecisionRequest#valueCovered()} carries.
 *
 * <p>A pure function. The exhaustive table of its boundaries - 89 against 90, 49 against 50, the
 * reason recorded for every unasked group - is task S8.
 */
public final class MaterialityFilter {

    /** What to ask and what to settle quietly, for one session's open groups. */
    public Outcome apply(List<GroupRecord> openGroups, AutonomyPolicy policy, Instant now) {
        if (openGroups == null || openGroups.isEmpty()) {
            return new Outcome(List.of(), List.of());
        }
        if (!policy.asksAnything()) {
            return new Outcome(List.of(), openGroups.stream()
                    .map(group -> settled(group, AutoResolveReason.IMMATERIAL, policy))
                    .toList());
        }

        // Biggest share first; ties broken by row count and then by key, so the screen does not
        // reshuffle between two runs over the same data.
        List<GroupRecord> byMateriality = openGroups.stream()
                .sorted(Comparator.comparingDouble(GroupRecord::valueShare).reversed()
                        .thenComparing(Comparator.comparingInt(GroupRecord::rowCount).reversed())
                        .thenComparing(GroupRecord::groupKey))
                .toList();

        // The threshold is a share of what is STILL OPEN, not of the whole statement - measured on
        // the specification's own example, which is the only one with real numbers: eight groups with
        // shares .36/.17/.12/.09/.08/.04/.02/.01 must yield five questions, and they only do when 90%
        // is taken of their sum (0.89) rather than of 1.0. It is also the more useful reading: when the
        // free ladder already settled 80% of a statement, "90% of the statement" is unreachable and
        // every remaining group would be asked about. The owner is still told the ABSOLUTE share each
        // question covers, so "these seven cover 61% of the statement" stays true (task S16).
        double openValue = byMateriality.stream().mapToDouble(GroupRecord::valueShare).sum();
        double target = policy.askOnlyTopShareOfValue() * openValue;

        List<DecisionRequest> questions = new ArrayList<>();
        List<AutoResolved> quiet = new ArrayList<>();
        double covered = 0;
        boolean askEverything = policy.level() == AutonomyPolicy.AutonomyLevel.REVIEW_ALL;

        for (GroupRecord group : byMateriality) {
            boolean roomLeft = questions.size() < policy.maxQuestions();
            boolean valueStillMissing = covered < target;
            boolean worthAsking = confidenceOf(group) >= policy.askConfidenceFloor();

            if (askEverything || (roomLeft && valueStillMissing && worthAsking)) {
                questions.add(questionFor(group, now.plus(policy.decisionTtl())));
                covered += group.valueShare();
            } else if (!worthAsking) {
                quiet.add(settled(group, AutoResolveReason.LOW_CONFIDENCE, policy));
            } else {
                quiet.add(settled(group, AutoResolveReason.IMMATERIAL, policy));
            }
        }
        return new Outcome(questions, quiet);
    }

    /**
     * A group with no suggestion at all is still worth asking about.
     *
     * <p>{@link AutonomyPolicy#askConfidenceFloor()} is about <i>not</i> asking when the best option is
     * a poor guess - a 40% suggestion costs attention and buys nothing. No suggestion is a different
     * case: nothing has guessed, so the owner is the only one who can say, and a material group of
     * theirs must not be silently filed under the fallback.
     */
    private static int confidenceOf(GroupRecord group) {
        Suggestion suggestion = group.suggestion();
        return suggestion == null ? Integer.MAX_VALUE : suggestion.confidence();
    }

    private static DecisionRequest questionFor(GroupRecord group, Instant autoResolveAt) {
        return new DecisionRequest(
                "DEC-" + group.groupKey(),
                group.groupKey(),
                group.rowCount(),
                group.total(),
                group.samples(),
                optionsFor(group),
                recommendationFor(group),
                group.valueShare(),
                autoResolveAt);
    }

    private static List<Option> optionsFor(GroupRecord group) {
        List<Option> options = new ArrayList<>();
        Option suggested = suggestedOption(group);
        if (suggested != null) {
            options.add(suggested);
        }
        options.add(uncategorized(group.type()));
        return options;
    }

    private static Option recommendationFor(GroupRecord group) {
        Option suggested = suggestedOption(group);
        return suggested != null ? suggested : uncategorized(group.type());
    }

    private static Option suggestedOption(GroupRecord group) {
        Suggestion suggestion = group.suggestion();
        if (suggestion == null) {
            return null;
        }
        return new Option(
                suggestion.parent() == null ? MappingAction.CREATE_NEW : MappingAction.CREATE_SUBCATEGORY,
                suggestion.category(), suggestion.parent(), suggestion.type(),
                suggestion.confidence(), ResolutionSource.AI, suggestion.reason());
    }

    private static Option uncategorized(Type type) {
        return new Option(MappingAction.MAP_TO_UNCATEGORIZED, CategoryName.NOT_DEFINED, null, type,
                0, ResolutionSource.FALLBACK, "nothing settled it");
    }

    private static AutoResolved settled(GroupRecord group, AutoResolveReason reason, AutonomyPolicy policy) {
        Option applied = policy.fallback() == AutonomyPolicy.Fallback.AI_BEST_GUESS
                ? recommendationFor(group)
                : uncategorized(group.type());
        return new AutoResolved(group.groupKey(), applied, reason, group.valueShare());
    }

    /**
     * @param autoResolved every group that was not asked about, each with its reason - so the count of
     *                     questions plus the count of these always equals the groups that were open
     */
    public record Outcome(List<DecisionRequest> questions, List<AutoResolved> autoResolved) {

        public Outcome {
            questions = questions == null ? List.of() : List.copyOf(questions);
            autoResolved = autoResolved == null ? List.of() : List.copyOf(autoResolved);
        }

        public boolean asksNothing() {
            return questions.isEmpty();
        }

        /** What share of the statement's value the questions actually cover. */
        public double valueCovered() {
            return questions.stream().mapToDouble(DecisionRequest::valueCovered).sum();
        }
    }
}
