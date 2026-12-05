package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.economy.TypeAmounts;
import org.fogofwarlabs.sc4j.engine.content.type.CapacityKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.hook.HookComposition;
import org.fogofwarlabs.sc4j.engine.hook.HookPoint;
import org.jetbrains.annotations.NotNull;

/**
 * Trains units in the queue of each producing unit: the units to train, build or morph, one entry after the other. Commands and computer players
 * add and cancel entries through the player actions ({@link org.fogofwarlabs.sc4j.engine.action.PlayerActions}), which hand the system the
 * request of the action ({@link #enqueueUnit(ActionRequest, Unit, UnitType)}, {@link #cancel(ActionRequest, Unit, int)}), so a game whose
 * production rules depend on the command that carries it applies them there; the system's tick phase advances the queues and spawns the units
 * they make. Research is the {@link ResearchSystem}, construction by workers the {@link ConstructionSystem}, and where a producer sends its units
 * the {@link RallyPoints}.
 * <p>
 * Queue slots count from {@code 0}, the entry in progress first. Whether an entry is allowed is one check ({@link #checkTraining}), which
 * {@link #enqueueUnit(Unit, UnitType)} applies; the client and the computer players read it through the player actions, as the preview of
 * {@link #enqueueUnit(ActionRequest, Unit, UnitType)}, which a game whose production rules depend on the command overrides. The queries tell the
 * queue's content and progress. A game without production system gets {@link NoProduction}, under which no unit trains anything.
 * <p>
 * Determinism contract: an enqueue checks the entry and spends its cost in that order and changes nothing when the check fails;
 * {@link #cancel(Unit, int)} refunds in the implementation's documented share; an operation with a preview request changes nothing; the
 * operations draw no random value and allocate nothing. The queries and checks change nothing.
 * <p>
 * The interface does not force a tick phase: the standard implementation is also a {@link TickPhase} that the mod lists by the system's key
 * (the default), and a game that runs this step inside its own sequence of another system implements the interface alone and calls its own
 * implementation where its sequence needs it.
 */
public interface ProductionSystem extends GameSystem {
    /**
     * The key of the production system.
     */
    @NotNull SystemKey<ProductionSystem> KEY = SystemKey.of("production", ProductionSystem.class);
    /**
     * The point a queue entry moves from one slot to another at, when an entry before it is cancelled ({@link HookComposition#EVERY_IN_ORDER}).
     */
    @NotNull HookPoint<QueueSlotMovedHook> QUEUE_SLOT_MOVED = HookPoint.of("production.queue-slot-moved", QueueSlotMovedHook.class,
                                                                           HookComposition.EVERY_IN_ORDER);
    /**
     * The point a queue slot becomes empty at, when its entry is made or cannot be placed ({@link HookComposition#EVERY_IN_ORDER}).
     */
    @NotNull HookPoint<QueueSlotClearedHook> QUEUE_SLOT_CLEARED = HookPoint.of("production.queue-slot-cleared", QueueSlotClearedHook.class,
                                                                               HookComposition.EVERY_IN_ORDER);

    /**
     * Returns how many entries a producer's queue holds at most.
     *
     * @param producer the producing unit
     * @return the queue capacity, {@code 0} for a unit that trains nothing
     */
    int getQueueCapacity(@NotNull Unit producer);

    /**
     * Returns the length of a producer's queue.
     *
     * @param producer the producing unit
     * @return the number of entries in the producer's queue
     */
    int getQueueLength(@NotNull Unit producer);

    /**
     * Returns the unit type of one queue entry.
     *
     * @param producer the producing unit
     * @param slot     the queue slot, below the queue length
     * @return the unit type
     * @throws IndexOutOfBoundsException if the slot is not below the queue length
     */
    @NotNull UnitType getQueuedType(@NotNull Unit producer, int slot);

    /**
     * Checks whether the front entry of a producer's queue has started.
     *
     * @param producer the producing unit
     * @return {@code true} if the front entry has started, {@code false} otherwise or for an empty queue
     */
    boolean isQueueStarted(@NotNull Unit producer);

    /**
     * Returns the ticks the front entry of a producer's queue still needs.
     *
     * @param producer the producing unit
     * @return the remaining ticks, {@code 0} if the front entry has not started or the queue is empty
     */
    int getQueueRemainingTime(@NotNull Unit producer);

    /**
     * Returns the ticks the front entry of a producer's queue takes in all, so that its progress is the share of this time that has passed.
     *
     * @param producer the producing unit
     * @return the ticks of the front entry, {@code 0} for an empty queue
     */
    int getQueueTotalTime(@NotNull Unit producer);

    /**
     * Checks whether the front entry of a producer's queue waits for its owner's capacity before it starts.
     *
     * @param producer the producing unit
     * @return {@code true} if the front entry waits for capacity, {@code false} otherwise
     */
    boolean isWaitingForCapacity(@NotNull Unit producer);

    /**
     * Returns the producers whose front entry started to wait in the latest tick, for the presentation ({@link ProductionWaitListener}).
     * <p>
     * The default returns {@link ProductionWaits#NONE}, which holds no waits.
     *
     * @return the waits that started in the latest tick, which the caller drops once it took them
     */
    default @NotNull ProductionWaits getWaitStarts() {
        return ProductionWaits.NONE;
    }

    /**
     * Returns what training a unit type costs.
     *
     * @param type the unit type
     * @return the cost
     */
    @NotNull ResourceCost getCost(@NotNull UnitType type);

    /**
     * Returns the capacity of each kind a trained unit of a type uses.
     *
     * @param type the unit type
     * @return the capacity amounts, of the kinds the type uses any of
     */
    @NotNull TypeAmounts<CapacityKind> getCapacityCost(@NotNull UnitType type);


    /**
     * Checks whether a producer may queue a unit type now, by the rules {@link #enqueueUnit} applies. The owner of the producer is the player
     * the check is for.
     *
     * @param producer the producing unit
     * @param type     the unit type to make
     * @return {@link ActionVerdict#ALLOWED} if the entry would be accepted, else why not
     */
    @NotNull ActionVerdict checkTraining(@NotNull Unit producer, @NotNull UnitType type);

    /**
     * Checks whether an accepted entry of a unit type would wait for its owner's capacity when it comes to the front, for a warning before the
     * player queues it.
     *
     * @param producer the producing unit
     * @param type     the unit type to make
     * @return {@link ActionVerdict#ALLOWED} if the entry would not wait, else the verdict of the capacity it would wait for
     */
    @NotNull ActionVerdict checkWaiting(@NotNull Unit producer, @NotNull UnitType type);

    /**
     * Adds a unit to train, build or morph at the end of a producer's queue after checking it ({@link #checkTraining}); the cost is spent now.
     *
     * @param producer the producing unit
     * @param type     the unit type to make
     * @return {@link ActionVerdict#ALLOWED} if the entry was added at the end of the queue, else why not, and nothing changed
     */
    @NotNull ActionVerdict enqueueUnit(@NotNull Unit producer, @NotNull UnitType type);

    /**
     * Adds a unit to train, build or morph at the end of a producer's queue for the request of an action: the training of the player actions
     * ({@link org.fogofwarlabs.sc4j.engine.action.PlayerActions#train}), which checked before that the request's player owns the producer. A
     * preview request ({@link ActionRequest#isPreview()}) is only checked and changes nothing; the player actions check a training with it. A game
     * whose production rules depend on the command that carries the request, such as its own command checks, overrides this form.
     * <p>
     * The default checks a preview ({@link #checkTraining}) and adds the entry of an executing request ({@link #enqueueUnit(Unit, UnitType)}),
     * whatever command carries it.
     *
     * @param request  the request of the action: the issuing player, the command that carries it and whether it is a preview
     * @param producer the producing unit
     * @param type     the unit type to make
     * @return {@link ActionVerdict#ALLOWED} if the entry was added (or would be, for a preview), else why not, and nothing changed
     */
    default @NotNull ActionVerdict enqueueUnit(@NotNull ActionRequest request, @NotNull Unit producer, @NotNull UnitType type) {
        return request.isPreview() ? this.checkTraining(producer, type) : this.enqueueUnit(producer, type);
    }

    /**
     * Cancels one entry of a producer's queue; the later entries move up.
     *
     * @param producer the producing unit
     * @param slot     the queue slot
     * @return {@code true} if an entry was cancelled, {@code false} if the slot is empty
     */
    boolean cancel(@NotNull Unit producer, int slot);

    /**
     * Cancels one entry of a producer's queue for the request of an action: the cancel of the player actions
     * ({@link org.fogofwarlabs.sc4j.engine.action.PlayerActions#cancel}) for a producer that is not under construction, which checked before that
     * the request's player owns the producer; the later entries move up. A preview request ({@link ActionRequest#isPreview()}) is only checked and
     * changes nothing. A game whose production rules depend on the command that carries the request overrides this form.
     * <p>
     * The default answers a preview by whether the slot holds an entry ({@link #getQueueLength}) and cancels the entry of an executing request
     * ({@link #cancel(Unit, int)}), whatever command carries it.
     *
     * @param request  the request of the action: the issuing player, the command that carries it and whether it is a preview
     * @param producer the producing unit
     * @param slot     the queue slot
     * @return {@link ActionVerdict#ALLOWED} if the entry was cancelled (or would be), {@link ActionVerdict#INVALID_TARGET} for an empty slot, else why not
     */
    default @NotNull ActionVerdict cancel(@NotNull ActionRequest request, @NotNull Unit producer, int slot) {
        if (request.isPreview()) {
            return slot >= 0 && slot < this.getQueueLength(producer) ? ActionVerdict.ALLOWED : ActionVerdict.INVALID_TARGET;
        }

        return this.cancel(producer, slot) ? ActionVerdict.ALLOWED : ActionVerdict.INVALID_TARGET;
    }
}
