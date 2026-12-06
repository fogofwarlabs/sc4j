package org.fogofwarlabs.sc4j.engine.script;

/**
 * Represents the clock of a machine's scripts: the time of {@code Date.now()} and {@code new Date()}, always in UTC. A deterministic owner
 * derives it from its own state (such as the tick of a game), never from the computer's clock.
 */
@FunctionalInterface
public interface ScriptClock {
    /**
     * Returns the current time.
     *
     * @return the time in milliseconds since 1970-01-01T00:00:00Z
     */
    long getTimeMillis();
}
