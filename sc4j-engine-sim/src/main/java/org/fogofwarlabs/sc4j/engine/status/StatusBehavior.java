package org.fogofwarlabs.sc4j.engine.status;

import org.fogofwarlabs.sc4j.engine.content.type.StatusType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.jetbrains.annotations.NotNull;

/**
 * Defines what a unit does while it holds a status of one kind, such as losing hit points at an interval. A mod registers one behavior per status
 * kind with {@link StandardStatusSystem.Builder#setBehavior}; one instance may serve several kinds. A kind without behavior only keeps its
 * strength and time.
 * <p>
 * A behavior is stateless and allocates nothing per call. It reads the status through the game's status system ({@link StatusSystem}).
 * <p>
 * Determinism contract: a behavior changes the game only through its unit, the game's systems and the game's random generator, in the order
 * its code states; it never depends on the identity hash or on iteration over hash-ordered collections.
 */
public interface StatusBehavior {
    /**
     * Starts a status of a unit when an apply makes it active.
     * <p>
     * {@link StandardStatusSystem} calls it right after {@link StatusSystem#apply} set the values of a status that was not active, before the
     * {@link StatusAppliedEvent}. The default does nothing.
     *
     * @param game   the game
     * @param unit   the unit that holds the status
     * @param status the status kind
     */
    default void start(@NotNull Game game, @NotNull Unit unit, @NotNull StatusType status) {
    }

    /**
     * Runs a status of a unit for one tick.
     * <p>
     * {@link StandardStatusSystem} calls it once per tick while the status is active, before the time counts down, so the remaining time is at
     * least {@code 1}. The default does nothing.
     *
     * @param game   the game
     * @param unit   the unit that holds the status
     * @param status the status kind
     */
    default void update(@NotNull Game game, @NotNull Unit unit, @NotNull StatusType status) {
    }

    /**
     * Ends a status of a unit.
     * <p>
     * {@link StandardStatusSystem} calls it right after the status ended, by its time, by {@link StatusSystem#remove} or by
     * {@link StatusSystem#setRemainingTime} with {@code 0}, before the {@link StatusEndedEvent}; the status is no longer active. The default does
     * nothing.
     *
     * @param game   the game
     * @param unit   the unit that held the status
     * @param status the status kind
     */
    default void end(@NotNull Game game, @NotNull Unit unit, @NotNull StatusType status) {
    }
}
