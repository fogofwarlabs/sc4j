package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.economy.TypeAmounts;
import org.fogofwarlabs.sc4j.engine.content.type.CapacityKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Implements {@link ProductionSystem} for a game without training: every queue is empty and every training is {@link ActionVerdict#UNSUPPORTED}.
 * Keeps no state; its phase does nothing.
 */
public final class NoProduction implements ProductionSystem, TickPhase {
    /**
     * Creates a {@link NoProduction} instance.
     */
    public NoProduction() {
    }

    /**
     * Returns how many entries a producer's queue holds at most.
     *
     * @param producer the producing unit
     * @return {@code 0}: no unit trains anything
     */
    @Override
    public int getQueueCapacity(@NotNull Unit producer) {
        return 0;
    }

    /**
     * Returns the length of a producer's queue.
     *
     * @param producer the producing unit
     * @return {@code 0}: every queue is empty
     */
    @Override
    public int getQueueLength(@NotNull Unit producer) {
        return 0;
    }

    /**
     * Returns the entries of a producer's queue, front to back.
     *
     * @param producer the producing unit
     * @return an empty list: every queue is empty
     */
    @Override
    public @NotNull List<@NotNull QueueEntry> getQueueEntries(@NotNull Unit producer) {
        return List.of();
    }

    /**
     * Checks whether the front entry of a producer's queue has started.
     *
     * @param producer the producing unit
     * @return {@code false}: every queue is empty
     */
    @Override
    public boolean isQueueStarted(@NotNull Unit producer) {
        return false;
    }

    /**
     * Returns the ticks the front entry of a producer's queue still needs.
     *
     * @param producer the producing unit
     * @return {@code 0}: every queue is empty
     */
    @Override
    public int getQueueRemainingTime(@NotNull Unit producer) {
        return 0;
    }

    /**
     * Sets the ticks the started front entry of a producer's queue still needs.
     * <p>
     * Does nothing: no front entry starts.
     *
     * @param producer the producing unit
     * @param time     the remaining ticks, {@code 0} or more
     */
    @Override
    public void setQueueRemainingTime(@NotNull Unit producer, int time) {
    }

    /**
     * Returns the total ticks of the front entry of a producer's queue.
     *
     * @param producer the producing unit
     * @return {@code 0}: every queue is empty
     */
    @Override
    public int getQueueTotalTime(@NotNull Unit producer) {
        return 0;
    }

    /**
     * Checks whether the front entry of a producer's queue waits for its owner's capacity before it starts.
     *
     * @param producer the producing unit
     * @return {@code false}: every queue is empty
     */
    @Override
    public boolean isWaitingForCapacity(@NotNull Unit producer) {
        return false;
    }

    /**
     * Returns what training a unit type costs.
     *
     * @param type the unit type
     * @return {@link ResourceCost#NONE}: nothing is trained
     */
    @Override
    public @NotNull ResourceCost getCost(@NotNull UnitType type) {
        return ResourceCost.NONE;
    }

    /**
     * Returns the capacity of each kind a trained unit of a type uses.
     *
     * @param type the unit type
     * @return no amounts: nothing is trained
     */
    @Override
    public @NotNull TypeAmounts<CapacityKind> getCapacityCost(@NotNull UnitType type) {
        return TypeAmounts.empty();
    }


    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Uses nothing.
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
    }

    /**
     * Checks whether a producer offers the training of a unit type.
     *
     * @param producer the producing unit
     * @param type     the unit type to make
     * @return {@code false}: no unit trains anything
     */
    @Override
    public boolean isOffered(@NotNull Unit producer, @NotNull UnitType type) {
        return false;
    }

    /**
     * Checks whether a producer may queue a unit type for its owner, by the rules {@link #enqueue} applies.
     *
     * @param producer the producing unit
     * @param type     the unit type to make
     * @return {@link ActionVerdict#UNSUPPORTED}: no unit trains anything
     */
    @Override
    public @NotNull ActionVerdict checkTraining(@NotNull Unit producer, @NotNull UnitType type) {
        return ActionVerdict.UNSUPPORTED;
    }

    /**
     * Checks whether an accepted entry of a unit type would wait for its owner's capacity when it comes to the front.
     *
     * @param producer the producing unit
     * @param type     the unit type to make
     * @return {@link ActionVerdict#ALLOWED}: no entry waits
     */
    @Override
    public @NotNull ActionVerdict checkWaiting(@NotNull Unit producer, @NotNull UnitType type) {
        return ActionVerdict.ALLOWED;
    }

    /**
     * Adds an entry that makes a unit type at the end of a producer's queue for the request of an action after checking it
     * ({@link #checkTraining}).
     *
     * @param request  the request of the action
     * @param producer the producing unit
     * @param type     the unit type to make
     * @param target   what the entry is aimed at
     * @return {@link ActionVerdict#UNSUPPORTED}: no unit trains anything
     */
    @Override
    public @NotNull ActionVerdict enqueue(@NotNull ActionRequest request, @NotNull Unit producer, @NotNull UnitType type,
                                          @NotNull OrderTarget target) {
        return ActionVerdict.UNSUPPORTED;
    }

    /**
     * Cancels an entry of a producer's queue for the request of an action.
     *
     * @param request the request of the action
     * @param entry   the entry
     * @return {@link ActionVerdict#INVALID_TARGET}: every queue is empty
     */
    @Override
    public @NotNull ActionVerdict cancelTraining(@NotNull ActionRequest request, @NotNull QueueEntry entry) {
        return ActionVerdict.INVALID_TARGET;
    }

    /**
     * Runs this phase of the current tick.
     * <p>
     * Does nothing.
     *
     * @param game the game
     */
    @Override
    public void run(@NotNull Game game) {
    }
}
