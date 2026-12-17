package org.fogofwarlabs.sc4j.engine.collision;

/**
 * Names the answers of a collision hook at a {@link org.fogofwarlabs.sc4j.engine.hook.HookComposition#FIRST_ANSWER} point.
 */
public enum CollisionAnswer {
    /**
     * The other unit blocks the unit.
     */
    BLOCKS,
    /**
     * The other unit does not block the unit.
     */
    PASSES,
    /**
     * No answer: the next hook, or the rule's default when no hook answers, decides.
     */
    NONE
}
