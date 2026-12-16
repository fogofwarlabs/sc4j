package org.fogofwarlabs.sc4j.engine.rollback;

import org.fogofwarlabs.sc4j.engine.game.TickRate;
import org.fogofwarlabs.sc4j.engine.session.PeerTiming;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the values a {@link DelayPolicy} chooses from. The session updates one context before each choice; a policy reads it only during the
 * call.
 */
public final class DelayContext {
    private final @NotNull SessionRules rules;
    private final @NotNull RollbackCostModel costModel;

    private int tick;
    private @NotNull TickRate tickRate;
    private boolean tickRateChanged;

    private long roundTripMillis;

    private @NotNull DelayChoice current;

    /**
     * Creates a {@link DelayContext} instance before the first tick, without a measured round trip time.
     *
     * @param rules     the session's rules
     * @param costModel the costs of rollback mode from the measured costs of the session's timeline
     * @param tickRate  the game's tick duration before its first tick
     * @param current   the initial choice
     */
    DelayContext(@NotNull SessionRules rules, @NotNull RollbackCostModel costModel, @NotNull TickRate tickRate, @NotNull DelayChoice current) {
        this.rules     = rules;
        this.costModel = costModel;

        this.tick            = 0;
        this.tickRate        = tickRate;
        this.tickRateChanged = false;

        this.roundTripMillis = PeerTiming.UNKNOWN_ROUND_TRIP;

        this.current = current;
    }

    /**
     * @return the session's rules, the same on every machine
     */
    public @NotNull SessionRules getRules() {
        return this.rules;
    }

    /**
     * @return the costs of rollback mode from the measured costs of the session's timeline on this machine, with the session's frame limit
     */
    public @NotNull RollbackCostModel getCostModel() {
        return this.costModel;
    }

    /**
     * @return the tick whose local input the session stamps next
     */
    public int getTick() {
        return this.tick;
    }

    /**
     * @return the duration of a tick at the game's current speed
     */
    public @NotNull TickRate getTickRate() {
        return this.tickRate;
    }

    /**
     * @return {@code true} if the game's tick duration changed since the previous choice, {@code false} otherwise
     */
    public boolean isTickRateChanged() {
        return this.tickRateChanged;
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
     * @param tickRate        the game's tick duration before the tick
     * @param roundTripMillis the worst round trip time, or {@link PeerTiming#UNKNOWN_ROUND_TRIP}
     * @param current         the current choice
     */
    void update(int tick, @NotNull TickRate tickRate, long roundTripMillis, @NotNull DelayChoice current) {
        this.tickRateChanged = !tickRate.equals(this.tickRate);

        this.tick     = tick;
        this.tickRate = tickRate;

        this.roundTripMillis = roundTripMillis;

        this.current = current;
    }
}
