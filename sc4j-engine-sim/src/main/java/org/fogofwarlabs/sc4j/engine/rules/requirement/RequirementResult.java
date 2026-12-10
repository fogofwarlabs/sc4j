package org.fogofwarlabs.sc4j.engine.rules.requirement;

/**
 * Represents the outcome of a requirement check: met, or the reason it failed. The engine results are {@link StandardRequirementResult} and
 * {@link MissingUnitResult}. Results are shared instances, so a check allocates nothing.
 */
public interface RequirementResult {
    /**
     * @return {@code true} if the requirement is met, {@code false} otherwise
     */
    boolean isMet();

    /**
     * Returns whether the player may still meet the requirement with the same actor: it is met, or it misses something the player can still get,
     * such as a completed unit, a tech or an upgrade level.
     * <p>
     * The default returns {@code true}.
     *
     * @return {@code true} if the requirement is met or may be met later, {@code false} if it never is for this actor and player
     */
    default boolean isAttainable() {
        return true;
    }
}
