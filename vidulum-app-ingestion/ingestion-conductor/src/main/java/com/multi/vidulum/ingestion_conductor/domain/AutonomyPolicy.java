package com.multi.vidulum.ingestion_conductor.domain;

import java.time.Duration;

/**
 * How much the saga is allowed to decide on its own.
 *
 * <p>Stored <b>on the session</b>, as a copy rather than a reference to configuration, so an audit a
 * month later can say what the rules were when this import ran - not what they are now.
 *
 * @param autoAcceptConfidence at or above this, a suggestion is taken without asking
 * @param askConfidenceFloor below this, do not ask either - apply the fallback. A question whose best
 *                           option is a 40% guess costs the owner attention and buys nothing
 * @param askOnlyTopShareOfValue ask about the groups covering this much of the statement's value
 * @param maxQuestions the hard cap, and <b>the one that wins when the two conflict</b>. On the card
 *                     statement measured, 90% of value needs 35 questions; raising the cap would turn
 *                     one screen into thirty-five decisions and defeat the purpose. The session
 *                     reports what share the questions actually covered instead (S16)
 * @param importDespiteRejectedRows one bad row must not hold back 401 good ones
 */
public record AutonomyPolicy(
        AutonomyLevel level,
        int autoAcceptConfidence,
        int askConfidenceFloor,
        double askOnlyTopShareOfValue,
        int maxQuestions,
        Duration decisionTtl,
        Fallback fallback,
        boolean importDespiteRejectedRows) {

    /**
     * The recommendation until the cash flow contract gains {@code recategorize} (task X1).
     *
     * <p>AUTOPILOT is only honest when the owner can correct a category <i>after</i> the import. The
     * domain can already do it - {@code CashChangeEditedEvent} carries a category name - but the
     * contract has no method for it, so today the only tool is a full rollback.
     */
    public static AutonomyPolicy recommended() {
        return new AutonomyPolicy(AutonomyLevel.REVIEW_MATERIAL, 90, 50, 0.90, 7,
                Duration.ofHours(24), Fallback.UNCATEGORIZED, true);
    }

    public static AutonomyPolicy autopilot() {
        return new AutonomyPolicy(AutonomyLevel.AUTOPILOT, 90, 50, 0.90, 0,
                Duration.ofHours(24), Fallback.UNCATEGORIZED, true);
    }

    public AutonomyPolicy {
        if (maxQuestions < 0) {
            throw new IllegalArgumentException("maxQuestions must not be negative, got " + maxQuestions);
        }
        if (askOnlyTopShareOfValue < 0 || askOnlyTopShareOfValue > 1) {
            throw new IllegalArgumentException(
                    "askOnlyTopShareOfValue is a share of 1, got " + askOnlyTopShareOfValue);
        }
        if (askConfidenceFloor > autoAcceptConfidence) {
            throw new IllegalArgumentException(
                    "the floor to ask below (" + askConfidenceFloor + ") cannot exceed the "
                            + "confidence to accept above (" + autoAcceptConfidence + ")");
        }
    }

    /** Whether this policy ever stops to ask. */
    public boolean asksAnything() {
        return level != AutonomyLevel.AUTOPILOT && maxQuestions > 0;
    }

    public enum AutonomyLevel {
        /** Never stops. Everything unsettled enters as the fallback, reviewed after the import. */
        AUTOPILOT,
        /** At most {@code maxQuestions}, one screen, one request. The recommended default. */
        REVIEW_MATERIAL,
        /** Ask about everything - the module this replaces, for whoever wants it. */
        REVIEW_ALL
    }

    public enum Fallback {
        UNCATEGORIZED,
        /** The model's best guess, still flagged provisional. */
        AI_BEST_GUESS
    }
}
