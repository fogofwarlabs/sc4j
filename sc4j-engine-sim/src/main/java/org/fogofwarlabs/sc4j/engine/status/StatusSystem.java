package org.fogofwarlabs.sc4j.engine.status;

import org.fogofwarlabs.sc4j.engine.content.type.StatusType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the statuses of units: for each status kind ({@link StatusType}) a unit holds, its strength, its remaining time in ticks and the player
 * that applied it. A status is active while its remaining time is above {@code 0}. Its time counts down once per tick, also while the unit is in
 * a container and after the unit's type changed, and the status ends when the time reaches {@code 0}. The strength is a value the status kind
 * gives meaning to, such as the percentage of a slow or the damage of one hit.
 * <p>
 * After every apply ({@link #apply}) the system publishes a {@link StatusAppliedEvent}. After a status ends, by its time, by {@link #remove} or by
 * {@link #setRemainingTime} with {@code 0}, it publishes a {@link StatusEndedEvent}; the status is no longer active then.
 * <p>
 * A unit that is not in the game ({@code Unit.isInGame()}) keeps its statuses as they are: their time stops, they do not end, and {@link #apply},
 * {@link #remove}, {@link #setStrength} and {@link #setRemainingTime} change nothing and publish nothing.
 * <p>
 * The game gives a status its effects. A stat modifier reads the status of the unit of its query ({@code StatQuery.findUnit()},
 * {@link #getStrength}); a listener of the status events calls {@code MovementSystem.recalculateSpeed} for a modified speed. An implementation may
 * also run per-kind behaviors, as {@link StandardStatusSystem} runs {@link StatusBehavior}s.
 * <p>
 * The system is optional: a game that does not register it holds no statuses, and other parts find it with {@code Game.findSystem(KEY)}.
 * <p>
 * Determinism contract: apart from the behaviors and listeners it calls, every operation changes only the named unit's status, draws no random
 * value and allocates nothing. An implementation
 * keeps its values in its unit columns or registers them for the state hash and the snapshot.
 */
public interface StatusSystem extends GameSystem {
    /**
     * The key of the status system.
     */
    @NotNull SystemKey<StatusSystem> KEY = SystemKey.of("statuses", StatusSystem.class);

    /**
     * Checks whether a unit holds a status.
     *
     * @param unit   the unit
     * @param status the status kind
     * @return {@code true} if the remaining time of the status is above {@code 0}, {@code false} otherwise
     * @throws IllegalArgumentException if the status kind is not registered in the game's content
     */
    boolean isActive(@NotNull Unit unit, @NotNull StatusType status);

    /**
     * Returns the strength of a status of a unit.
     *
     * @param unit   the unit
     * @param status the status kind
     * @return the strength, {@code 0} for a status that is not active
     * @throws IllegalArgumentException if the status kind is not registered in the game's content
     */
    int getStrength(@NotNull Unit unit, @NotNull StatusType status);

    /**
     * Sets the strength of an active status of a unit; a status that is not active or of a unit that is not in the game stays as it is.
     *
     * @param unit     the unit
     * @param status   the status kind
     * @param strength the strength
     * @throws IllegalArgumentException if the status kind is not registered in the game's content
     */
    void setStrength(@NotNull Unit unit, @NotNull StatusType status, int strength);

    /**
     * Returns the remaining time of a status of a unit.
     *
     * @param unit   the unit
     * @param status the status kind
     * @return the ticks until the status ends, {@code 0} for a status that is not active
     * @throws IllegalArgumentException if the status kind is not registered in the game's content
     */
    int getRemainingTime(@NotNull Unit unit, @NotNull StatusType status);

    /**
     * Sets the remaining time of an active status of a unit; a status that is not active or of a unit that is not in the game stays as it is. A
     * time of {@code 0} ends the status as {@link #remove} does.
     *
     * @param unit   the unit
     * @param status the status kind
     * @param time   the ticks until the status ends, at least {@code 0}
     * @throws IllegalArgumentException if the status kind is not registered in the game's content or the time is negative
     */
    void setRemainingTime(@NotNull Unit unit, @NotNull StatusType status, int time);

    /**
     * Finds the player that applied a status of a unit.
     *
     * @param unit   the unit
     * @param status the status kind
     * @return the player of the latest apply, or {@code null} for a status that is not active or that was applied without player
     * @throws IllegalArgumentException if the status kind is not registered in the game's content
     */
    @Nullable Player findSource(@NotNull Unit unit, @NotNull StatusType status);


    /**
     * Applies a status to a unit for a time, then publishes a {@link StatusAppliedEvent}. How an apply combines with a status the unit already
     * holds is the rule of the implementation; a listener of the event changes the result with {@link #setStrength} and {@link #setRemainingTime}.
     * An apply to a unit that is not in the game changes nothing and publishes nothing.
     *
     * @param unit     the unit
     * @param status   the status kind
     * @param strength the strength
     * @param time     the ticks the status lasts, at least {@code 1}
     * @param source   the player that applies the status, or {@code null} for none
     * @throws IllegalArgumentException if the status kind is not registered in the game's content or the time is below {@code 1}
     */
    void apply(@NotNull Unit unit, @NotNull StatusType status, int strength, int time, @Nullable Player source);

    /**
     * Ends an active status of a unit, then publishes a {@link StatusEndedEvent}; a status that is not active or of a unit that is not in the game
     * stays as it is.
     *
     * @param unit   the unit
     * @param status the status kind
     * @throws IllegalArgumentException if the status kind is not registered in the game's content
     */
    void remove(@NotNull Unit unit, @NotNull StatusType status);
}
