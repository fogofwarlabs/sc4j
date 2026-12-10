package org.fogofwarlabs.sc4j.engine.combat;

/**
 * Names the answers of a miss hook at the {@link org.fogofwarlabs.sc4j.engine.hook.HookComposition#FIRST_ANSWER} point
 * {@link StandardCombatSystem#MISS}. Without an answer, the hit hits.
 */
public enum MissAnswer {
    /**
     * The hit misses: neither the target nor any unit around it takes damage.
     */
    MISS,
    /**
     * The hit hits.
     */
    HIT,
    /**
     * No answer: the next hook, or the default when no hook answers, decides.
     */
    NONE
}
