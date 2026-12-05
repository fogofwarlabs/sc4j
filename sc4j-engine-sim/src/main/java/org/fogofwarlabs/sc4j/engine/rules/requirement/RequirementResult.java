package org.fogofwarlabs.sc4j.engine.rules.requirement;

/**
 * Represents the outcome of a requirement check: met, or the reason it failed. The engine reasons are
 * {@link StandardRequirementResult}; a mod with its own {@link RequirementSystem} implements its own reasons, for
 * example the message a failure shows. Results are shared constants, so a check allocates nothing.
 */
public interface RequirementResult {
    /**
     * @return {@code true} if the requirement is met, {@code false} otherwise
     */
    boolean isMet();

    /**
     * Returns whether the player may still meet the requirement with the same actor: the requirement is met, or it misses something the player
     * can still get (a completed unit, a tech, an upgrade level). A client offers the action of an attainable requirement, refused until it is
     * met, and hides the others. The default is attainable.
     *
     * @return {@code true} if the requirement is met or may be met later, {@code false} if it never is for this actor and player
     */
    default boolean isAttainable() {
        return true;
    }
}
