package com.multi.vidulum.ingestion_conductor.api.value;

/**
 * How confident a machine has to be before its answer is taken, and below what it is not worth offering.
 *
 * <p><b>A parameter of the ladder, never a constant inside it.</b> The ladder answers <i>what category
 * this is</i>; whether a given confidence is good enough is the owner's policy, and the policy lives in
 * the conductor ({@code AutonomyPolicy}). A threshold hard-coded in the resolution module would be the
 * module deciding something it was handed - and would make AUTOPILOT and REVIEW_MATERIAL differ in two
 * places instead of one.
 *
 * @param autoAccept at or above this, a suggestion is taken without asking anybody
 * @param askFloor   below this, a suggestion is not even offered as an option - the group falls back
 *                   rather than presenting the owner with a guess dressed as a candidate
 */
public record Thresholds(int autoAccept, int askFloor) {

    public Thresholds {
        if (askFloor > autoAccept) {
            throw new IllegalArgumentException("askFloor " + askFloor + " above autoAccept " + autoAccept
                    + " would leave a band where a suggestion is too weak to offer and strong enough to take");
        }
    }

    /** The numbers {@code AutonomyPolicy.recommended()} carries; see the catalogue in specification 04. */
    public static Thresholds recommended() {
        return new Thresholds(90, 50);
    }
}
