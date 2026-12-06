package org.fogofwarlabs.sc4j.engine.script;

/**
 * Represents the random generator of {@code Math.random()} in a machine's scripts. Each draw takes 64 bits, of which {@code Math.random()}
 * uses the high 52 as the fraction of a number in [0, 1). The state of the generator is its owner's: a deterministic owner keeps it in its own
 * snapshots.
 */
@FunctionalInterface
public interface ScriptRandom {
    /**
     * Generates the next 64 random bits.
     *
     * @return the bits
     */
    long nextBits();
}
