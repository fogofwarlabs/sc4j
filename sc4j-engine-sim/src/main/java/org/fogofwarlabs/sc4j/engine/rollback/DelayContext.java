package org.fogofwarlabs.sc4j.engine.rollback;

import org.fogofwarlabs.sc4j.engine.game.TickRate;
import org.fogofwarlabs.sc4j.engine.session.PeerTiming;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.engine.timeline.TimelineCosts;
import org.jetbrains.annotations.NotNull;

/**
 * Holds what a {@link DelayPolicy} chooses from: the tick whose local input the session stamps next, the session's rules, the client's tick
 * duration, the worst round trip time to the other participants, the measured costs of the session's timeline and the current choice. The
 * session keeps one context and updates it before each choice; a policy reads it only during the call.
 */
public final class DelayContext {
    private final @NotNull SessionRules rules;
    private final @NotNull TickRate tickRate;
    private final @NotNull TimelineCosts costs;

    private int tick;
    private long roundTripMillis;
    private @NotNull DelayChoice current;

    /**
     * Creates a {@link DelayContext} instance before the first tick, without a measured round trip time.
     *
     * @param rules    the session's rules
     * @param tickRate the client's tick duration
     * @param costs    the measured costs of the session's timeline
     * @param current  the initial choice
     */
    DelayContext(@NotNull SessionRules rules, @NotNull TickRate tickRate, @NotNull TimelineCosts costs, @NotNull DelayChoice current) {
        this.rules    = rules;
        this.tickRate = tickRate;
        this.costs    = costs;

        this.tick            = 0;
        this.roundTripMillis = PeerTiming.UNKNOWN_ROUND_TRIP;
        this.current         = current;
    }

    /**
     * @return the session's rules, the same on every machine
     */
    public @NotNull SessionRules getRules() {
        return this.rules;
    }

    /**
     * @return the duration of a tick at the client's game speed
     */
    public @NotNull TickRate getTickRate() {
        return this.tickRate;
    }

    /**
     * @return the measured costs of the session's timeline on this machine
     */
    public @NotNull TimelineCosts getCosts() {
        return this.costs;
    }

    /**
     * @return the tick whose local input the session stamps next
     */
    public int getTick() {
        return this.tick;
    }

    /**
     * @return the worst round trip time to the other participants in milliseconds, or {@link PeerTiming#UNKNOWN_ROUND_TRIP}
     */
    public long getRoundTripMillis() {
        return this.roundTripMillis;
    }

    /**
     * @return the current choice
     */
    public @NotNull DelayChoice getCurrent() {
        return this.current;
    }


    /**
     * Updates the context before a choice.
     *
     * @param tick            the tick whose local input the session stamps next
     * @param roundTripMillis the worst round trip time, or {@link PeerTiming#UNKNOWN_ROUND_TRIP}
     * @param current         the current choice
     */
    void update(int tick, long roundTripMillis, @NotNull DelayChoice current) {
        this.tick            = tick;
        this.roundTripMillis = roundTripMillis;
        this.current         = current;
    }
}
