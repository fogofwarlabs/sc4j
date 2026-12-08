package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.lockstep.TurnSchedule;
import org.fogofwarlabs.sc4j.engine.simulation.HashSchedule;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * Holds the rules of a network game that are fixed at its start, the same on every machine: the {@link SessionKind}, the longest input delay
 * a machine may choose, the input modes a machine may use, the most ticks a machine runs ahead of its confirmed ticks, and the ticks between
 * two state hashes of the desync check.
 * <ul>
 *     <li>A turn-based game ({@link #turnBased}) runs on its {@link TurnSchedule}: the delay is the latency of its turns, the mode is
 *     {@link InputMode#DELAY}, nothing runs ahead, and the hash interval is one turn.</li>
 *     <li>In a tick-stamped game ({@link #tickStamped}) every machine chooses its own delay and mode within the rules; nothing is agreed
 *     during the game.</li>
 * </ul>
 * The rules name the engine's sessions. A game whose network game creates a session of its own
 * ({@code org.fogofwarlabs.sc4j.engine.net.game.NetworkGameFactory}) runs it under rules of the kind closest to it and reads its own
 * parameters from the room's game options.
 * <p>
 * Rules are immutable.
 */
public final class SessionRules {
    /**
     * The longest input delay of tick-stamped rules that chose none, in ticks.
     */
    public static final int DEFAULT_MAXIMUM_DELAY = 8;
    /**
     * The most ticks a machine runs ahead of its confirmed ticks under tick-stamped rules that chose none.
     */
    public static final int DEFAULT_MAXIMUM_ROLLBACK_TICKS = 8;
    /**
     * The ticks between two state hashes of tick-stamped rules that chose none.
     */
    public static final int DEFAULT_HASH_INTERVAL = 8;
    /**
     * The tick-stamped rules of a game that chose none: both modes allowed, with the default delay, depth and hash interval.
     */
    public static final @NotNull SessionRules TICK_STAMPED_DEFAULTS = tickStamped(DEFAULT_MAXIMUM_DELAY, EnumSet.allOf(InputMode.class),
                                                                                  DEFAULT_MAXIMUM_ROLLBACK_TICKS, DEFAULT_HASH_INTERVAL);

    /**
     * Creates a {@link SessionRules} instance of a turn-based game.
     *
     * @param schedule the turn timing
     * @return the created {@link SessionRules} instance
     */
    public static @NotNull SessionRules turnBased(@NotNull TurnSchedule schedule) {
        return new SessionRules(SessionKind.TURN_BASED, schedule, schedule.getLatencyTurns() * schedule.getTicksPerTurn(),
                                EnumSet.of(InputMode.DELAY), 0, schedule.getTicksPerTurn());
    }

    /**
     * Creates a {@link SessionRules} instance of a tick-stamped game.
     *
     * @param maximumDelay         the longest input delay a machine may choose, in ticks, {@code 0} or more
     * @param allowedModes         the input modes a machine may use, at least one; copied
     * @param maximumRollbackTicks the most ticks a machine runs ahead of its confirmed ticks, at least {@code 1}
     * @param hashInterval         the ticks between two state hashes of the desync check, at least {@code 1}
     * @return the created {@link SessionRules} instance
     * @throws IllegalArgumentException if a value is out of its range or no mode is allowed
     */
    public static @NotNull SessionRules tickStamped(int maximumDelay, @NotNull Set<@NotNull InputMode> allowedModes, int maximumRollbackTicks,
                                                    int hashInterval) {
        if (maximumDelay < 0 || allowedModes.isEmpty() || maximumRollbackTicks < 1 || hashInterval < 1) {
            throw Exceptions.newIllegalArgumentException(
                    "Invalid session rules: delay up to {0}, modes {1}, {2} ticks ahead, a hash every {3} ticks.",
                    maximumDelay, allowedModes, maximumRollbackTicks, hashInterval
            );
        }

        return new SessionRules(SessionKind.TICK_STAMPED, null, maximumDelay, EnumSet.copyOf(allowedModes), maximumRollbackTicks, hashInterval);
    }


    private final @NotNull SessionKind kind;
    private final @Nullable TurnSchedule turnSchedule;

    private final int maximumDelay;
    private final @NotNull Set<@NotNull InputMode> allowedModes;
    private final int maximumRollbackTicks;

    private final @NotNull HashSchedule hashSchedule;

    private SessionRules(@NotNull SessionKind kind, @Nullable TurnSchedule turnSchedule, int maximumDelay, @NotNull EnumSet<InputMode> allowedModes,
                         int maximumRollbackTicks, int hashInterval) {
        this.kind         = kind;
        this.turnSchedule = turnSchedule;

        this.maximumDelay         = maximumDelay;
        this.allowedModes         = Collections.unmodifiableSet(allowedModes);
        this.maximumRollbackTicks = maximumRollbackTicks;

        this.hashSchedule = HashSchedule.every(hashInterval);
    }

    /**
     * @return how the participants exchange their inputs
     */
    public @NotNull SessionKind getKind() {
        return this.kind;
    }

    /**
     * @return the turn timing of a turn-based game, or {@code null} for a tick-stamped game
     */
    public @Nullable TurnSchedule getTurnSchedule() {
        return this.turnSchedule;
    }

    /**
     * @return the longest input delay a machine may choose, in ticks
     */
    public int getMaximumDelay() {
        return this.maximumDelay;
    }

    /**
     * @return the input modes a machine may use
     */
    public @NotNull Set<@NotNull InputMode> getAllowedModes() {
        return this.allowedModes;
    }

    /**
     * Tests whether a machine may use an input mode.
     *
     * @param mode the mode
     * @return {@code true} if the mode is allowed, {@code false} otherwise
     */
    public boolean isAllowed(@NotNull InputMode mode) {
        return this.allowedModes.contains(mode);
    }

    /**
     * @return the most ticks a machine runs ahead of its confirmed ticks, the deepest rollback; {@code 0} for a turn-based game
     */
    public int getMaximumRollbackTicks() {
        return this.maximumRollbackTicks;
    }

    /**
     * @return the ticks between two state hashes of the desync check
     */
    public int getHashInterval() {
        return this.hashSchedule.getInterval();
    }

    /**
     * @return the ticks whose state hashes the participants exchange
     */
    public @NotNull HashSchedule getHashSchedule() {
        return this.hashSchedule;
    }


    /**
     * @return the rules, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return "SessionRules[" + this.kind + ", delay up to " + this.maximumDelay + ", modes " + this.allowedModes + ", " +
               this.maximumRollbackTicks + " ticks ahead, " + this.hashSchedule + "]";
    }
}
