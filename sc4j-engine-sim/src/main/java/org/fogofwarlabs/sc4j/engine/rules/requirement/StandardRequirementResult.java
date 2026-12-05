package org.fogofwarlabs.sc4j.engine.rules.requirement;

/**
 * Names the outcomes of the engine's declarative requirement checks; a missing completed unit is a {@link MissingUnitResult}.
 */
public enum StandardRequirementResult implements RequirementResult {
    /**
     * The requirement is met.
     */
    MET,
    /**
     * The type is not available to the player.
     */
    UNAVAILABLE,
    /**
     * The acting unit is not of a type that may do it.
     */
    WRONG_ACTOR,
    /**
     * The player lacks a required upgrade level.
     */
    MISSING_UPGRADE_LEVEL,
    /**
     * The player has not researched a required tech.
     */
    MISSING_TECH,
    /**
     * The upgrade is at its maximum level for the player.
     */
    MAXIMUM_LEVEL_REACHED,
    /**
     * The tech is already researched.
     */
    ALREADY_RESEARCHED;

    /**
     * @return {@code true} if the requirement is met, {@code false} otherwise
     */
    @Override
    public boolean isMet() {
        return this == MET;
    }

    /**
     * Returns whether the player may still meet the requirement with the same actor: the requirement is met, or it misses something the player
     * can still get (a completed unit, a tech, an upgrade level). A client offers the action of an attainable requirement, refused until it is
     * met, and hides the others.
     * <p>
     * A type unavailable to the player, an actor of another type, a researched tech and an upgrade at its maximum level are never attainable.
     *
     * @return {@code true} if the requirement is met or may be met later, {@code false} if it never is for this actor and player
     */
    @Override
    public boolean isAttainable() {
        return this != UNAVAILABLE && this != WRONG_ACTOR && this != ALREADY_RESEARCHED && this != MAXIMUM_LEVEL_REACHED;
    }
}
