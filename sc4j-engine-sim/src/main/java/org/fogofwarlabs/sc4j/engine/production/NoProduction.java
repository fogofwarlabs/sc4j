package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.economy.TypeAmounts;
import org.fogofwarlabs.sc4j.engine.content.type.CapacityKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.jetbrains.annotations.NotNull;

/**
 * Trains nothing: the {@link ProductionSystem} of a game without training, which the game definition registers when the mod registers none. Every
 * queue is empty and holds nothing, and every training is {@link ActionVerdict#UNSUPPORTED}. It keeps no state, and its phase does nothing.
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
     * Returns the unit type of one queue entry.
     *
     * @param producer the producing unit
     * @param slot     the queue slot, below the queue length
     * @return never: every queue is empty
     * @throws IndexOutOfBoundsException always, as the slot is not below the queue length
     */
    @Override
    public @NotNull UnitType getQueuedType(@NotNull Unit producer, int slot) {
        throw Exceptions.newIndexOutOfBoundsException("No queue entry {0}; the queue holds {1}.", slot, 0);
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
     * Returns the ticks the front entry of a producer's queue takes in all, so that its progress is the share of this time that has passed.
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
     * The system without training uses nothing.
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
    }

    /**
     * Checks whether a producer may queue a unit type now, by the rules {@link #enqueueUnit} applies. The owner of the producer is the player
     * the check is for.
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
     * Checks whether an accepted entry of a unit type would wait for its owner's capacity when it comes to the front, for a warning before the
     * player queues it.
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
     * Adds a unit to train, build or morph at the end of a producer's queue after checking it ({@link #checkTraining}); the cost is spent now.
     *
     * @param producer the producing unit
     * @param type     the unit type to make
     * @return {@link ActionVerdict#UNSUPPORTED}: no unit trains anything
     */
    @Override
    public @NotNull ActionVerdict enqueueUnit(@NotNull Unit producer, @NotNull UnitType type) {
        return ActionVerdict.UNSUPPORTED;
    }

    /**
     * Cancels one entry of a producer's queue; the later entries move up.
     *
     * @param producer the producing unit
     * @param slot     the queue slot
     * @return {@code false}: every queue is empty
     */
    @Override
    public boolean cancel(@NotNull Unit producer, int slot) {
        return false;
    }

    /**
     * Runs this phase of the current tick.
     * <p>
     * No queue advances.
     *
     * @param game the game
     */
    @Override
    public void run(@NotNull Game game) {
    }
}
