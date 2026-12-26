package com.multi.vidulum.config;

import com.multi.vidulum.bank_data_ai_categorization.api.CategorizationRequest;
import com.multi.vidulum.bank_data_ai_categorization.api.CategorizationSuggestions;
import com.multi.vidulum.bank_data_ai_categorization.api.PatternMatches;
import com.multi.vidulum.bank_data_ai_categorization.api.PatternToLearn;
import com.multi.vidulum.bank_data_ai_categorization.api.TransactionCategorizationApi;
import com.multi.vidulum.bank_data_ai_categorization.api.TransactionToMatch;
import com.multi.vidulum.common.CashFlowId;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * The classifier, as every test in this module sees it.
 *
 * <h2>Why a stub, always</h2>
 *
 * <p>Three reasons and any one of them is enough: a real model <b>costs money</b>, it is <b>not
 * deterministic</b>, and CI has <b>no API key</b>. A single test against the real model may exist, but
 * it belongs behind {@code @Disabled} and says so in its name.
 *
 * <p>This is not the usual "a test double standing in for a contract is a signal" case. That rule is
 * about doubles doing what a real implementation should have done; here the real implementation is
 * available and deliberately not wired - the module is not even on the classpath, which is what keeps
 * spring-ai out of this context and the twenty-odd AI auto-configuration exclusions out of its yml.
 *
 * <h2>What it answers</h2>
 *
 * <p>Nothing, until a test says otherwise. A scenario that cares programs the answer and gets back
 * exactly what it asked for; a scenario that does not care gets {@code NO_PATTERNS_TO_CATEGORIZE},
 * which is the honest shape of "the model had nothing to add".
 *
 * <p>A whole {@link CategorizationSuggestions} is handed over rather than built from parts on purpose:
 * that record has twelve components and ten nested types, and a stub that modelled them would be a
 * second engine to keep in step with the first. The shape belongs in the test that depends on it.
 */
public class DeterministicCategorizationApi implements TransactionCategorizationApi {

    private final List<CategorizationRequest> suggestCalls = new ArrayList<>();
    private final List<CashFlowId> matchCalls = new ArrayList<>();
    private final List<PatternToLearn> learned = new ArrayList<>();
    private final List<CashFlowId> forgotten = new ArrayList<>();

    private Function<CategorizationRequest, CategorizationSuggestions> answer =
            DeterministicCategorizationApi::nothingToCategorize;
    private PatternMatches matches = PatternMatches.none();

    @Override
    public CategorizationSuggestions suggestFor(CategorizationRequest request) {
        suggestCalls.add(request);
        return answer.apply(request);
    }

    @Override
    public PatternMatches matchLearned(CashFlowId cashFlowId, List<TransactionToMatch> transactions) {
        matchCalls.add(cashFlowId);
        return matches;
    }

    @Override
    public int learn(CashFlowId cashFlowId, List<PatternToLearn> patterns) {
        learned.addAll(patterns);
        return patterns.size();
    }

    @Override
    public long forget(CashFlowId cashFlowId) {
        forgotten.add(cashFlowId);
        long count = learned.size();
        learned.clear();
        return count;
    }

    // ——————————————————————————————————————————————————— what a test sets up

    /** Answer every request with this, whatever it asks about. */
    public DeterministicCategorizationApi willAnswer(CategorizationSuggestions suggestions) {
        this.answer = request -> suggestions;
        return this;
    }

    /** Answer per request, for a scenario where the second call must differ from the first. */
    public DeterministicCategorizationApi willAnswer(
            Function<CategorizationRequest, CategorizationSuggestions> answer) {
        this.answer = answer;
        return this;
    }

    /** What {@code matchLearned} reports - the free ladder's memory of earlier statements. */
    public DeterministicCategorizationApi remembers(PatternMatches matches) {
        this.matches = matches;
        return this;
    }

    /**
     * Back to answering nothing and remembering nothing.
     *
     * <p>Called between tests, because this bean is a singleton in a shared context and a leftover
     * answer would make the order of the tests part of their meaning.
     */
    public void reset() {
        answer = DeterministicCategorizationApi::nothingToCategorize;
        matches = PatternMatches.none();
        suggestCalls.clear();
        matchCalls.clear();
        learned.clear();
        forgotten.clear();
    }

    // ——————————————————————————————————————————————————— what a test asserts

    /** Every request the family made, so "the model is asked once per batch" can be asserted. */
    public List<CategorizationRequest> suggestCalls() {
        return List.copyOf(suggestCalls);
    }

    /** Zero of these is the point of the free ladder: a settled statement never reaches the model. */
    public int timesAsked() {
        return suggestCalls.size();
    }

    public List<CashFlowId> matchCalls() {
        return List.copyOf(matchCalls);
    }

    public List<PatternToLearn> learnedPatterns() {
        return List.copyOf(learned);
    }

    public List<CashFlowId> forgottenCashFlows() {
        return List.copyOf(forgotten);
    }

    private static CategorizationSuggestions nothingToCategorize(CategorizationRequest request) {
        return new CategorizationSuggestions(
                request.sessionId(),
                CategorizationSuggestions.STATUS_NO_PATTERNS_TO_CATEGORIZE,
                CategorizationSuggestions.SuggestedStructure.empty(),
                List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
                CategorizationSuggestions.CategorizationStats.empty(),
                CategorizationSuggestions.Cost.free());
    }
}
