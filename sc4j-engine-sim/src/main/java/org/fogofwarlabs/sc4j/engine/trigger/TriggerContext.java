package org.fogofwarlabs.sc4j.engine.trigger;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.map.WorldRegion;
import org.fogofwarlabs.sc4j.engine.order.MutableOrderTarget;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Carries what a {@link TriggerCondition} or {@link TriggerAction} reads besides its own fields: the game, the player whose triggers run and the
 * wait countdown of the update ({@link #getWaitCountdown()}).
 * <p>
 * The timers ({@link TriggerTimers}), the messages ({@link TriggerMessages}) and the regions ({@link TriggerRegions}) are optional services;
 * the find methods return {@code null} by default and the require methods fail without the service. {@link #resolveRegion} needs no regions
 * service.
 * <p>
 * A trigger system keeps one context per game and updates it while it walks the triggers; a condition or action reads it only during the
 * call.
 */
public interface TriggerContext {
    /**
     * @return the game whose triggers run
     */
    @NotNull Game getGame();

    /**
     * @return the player whose triggers run, or {@code null} outside the triggers of a player
     */
    @Nullable Player findCurrentPlayer();

    /**
     * Returns the time by which the trigger system counts every {@link TriggerWait} down in the running update, in the wait unit of the
     * triggers ({@link org.fogofwarlabs.sc4j.engine.trigger.action.WaitAction}). The value may change from one update to the next.
     * <p>
     * The default returns {@code 1}: waits in ticks, counted down every tick.
     *
     * @return the time of the update, in the wait unit
     */
    default int getWaitCountdown() {
        return 1;
    }

    /**
     * Returns a target the actions fill for an order.
     * <p>
     * The default returns a new target.
     *
     * @return a reusable target; the order system copies it
     */
    default @NotNull MutableOrderTarget getScratchTarget() {
        return new MutableOrderTarget();
    }

    /**
     * Finds the timers of the trigger system.
     * <p>
     * The default returns {@code null}: a trigger system without timers.
     *
     * @return the timers, or {@code null} if the trigger system has none
     */
    default @Nullable TriggerTimers findTimers() {
        return null;
    }

    /**
     * Returns the timers of the trigger system.
     *
     * @return the timers
     * @throws IllegalStateException if the trigger system has no timers
     */
    default @NotNull TriggerTimers requireTimers() {
        TriggerTimers timers = this.findTimers();

        if (timers == null) {
            throw Exceptions.newIllegalStateException("The trigger context {0} has no timers.", this.getClass().getName());
        }

        return timers;
    }

    /**
     * Finds the messages service of the trigger system.
     * <p>
     * The default returns {@code null}: a trigger system without messages.
     *
     * @return the messages, or {@code null} if the trigger system has none
     */
    default @Nullable TriggerMessages findMessages() {
        return null;
    }

    /**
     * Returns the messages service of the trigger system.
     *
     * @return the messages
     * @throws IllegalStateException if the trigger system has no messages
     */
    default @NotNull TriggerMessages requireMessages() {
        TriggerMessages messages = this.findMessages();

        if (messages == null) {
            throw Exceptions.newIllegalStateException("The trigger context {0} has no messages.", this.getClass().getName());
        }

        return messages;
    }

    /**
     * Finds the regions service of the trigger system.
     * <p>
     * The default returns {@code null}: a trigger system whose regions never move.
     *
     * @return the regions, or {@code null} if the trigger system moves none
     */
    default @Nullable TriggerRegions findRegions() {
        return null;
    }

    /**
     * Returns the regions service of the trigger system.
     *
     * @return the regions
     * @throws IllegalStateException if the trigger system moves no regions
     */
    default @NotNull TriggerRegions requireRegions() {
        TriggerRegions regions = this.findRegions();

        if (regions == null) {
            throw Exceptions.newIllegalStateException("The trigger context {0} has no regions.", this.getClass().getName());
        }

        return regions;
    }

    /**
     * Returns a region with its current bounds ({@link TriggerRegions#resolve}), or the region itself in a context without regions.
     *
     * @param region the region as the map names it
     * @return the region with its current bounds
     */
    default @NotNull WorldRegion resolveRegion(@NotNull WorldRegion region) {
        TriggerRegions regions = this.findRegions();

        return regions != null ? regions.resolve(region) : region;
    }
}
