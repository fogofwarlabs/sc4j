package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.economy.TypeAmounts;
import org.fogofwarlabs.sc4j.engine.content.type.CapacityKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Trains units in the queue of each producing unit: the entries to make, one after the other. Each entry ({@link QueueEntry}) makes a unit type
 * and carries what it is aimed at ({@link OrderTarget}). Commands and computer players add and cancel entries through the player actions
 * ({@link PlayerActions}), which pass the request of the action ({@link #enqueue}, {@link #cancelTraining}). The system's tick phase advances
 * the queues and spawns the units they make. Research is the {@link ResearchSystem}, construction by workers the {@link ConstructionSystem}
 * and rally points the {@link RallyPoints}.
 * <p>
 * Queue slots count from {@code 0}, the entry in progress first. {@link #checkTraining} holds the rules that {@link #enqueue} applies. Moving an
 * entry to another slot ({@link #moveQueueEntry}) is optional; an implementation that keeps the order of its entries throws
 * {@link UnsupportedOperationException}. A game without a production system gets {@link NoProduction}.
 * <p>
 * Determinism contract: an enqueue checks the entry, then spends its cost, and changes nothing when the check fails; {@link #cancelTraining}
 * refunds the implementation's documented share; an operation with a preview request changes nothing; the operations draw no random value and
 * allocate nothing. The queries and checks change nothing.
 * <p>
 * The engine default ({@link StandardProductionSystem}) is also a {@link TickPhase} that the mod lists by the system's key. A game that runs
 * this step inside the sequence of another system implements the interface alone and calls its implementation from there.
 * <p>
 * Events: an implementation announces each added entry ({@link QueueEntryAddedEvent}), each emptied slot with its cause
 * ({@link QueueEntryClearedEvent}: the unit was made and placed, the entry was cancelled), each entry that changes its slot
 * ({@link QueueEntryMovedEvent}), each made unit after its entry left the queue ({@link UnitProducedEvent}) and each front entry that starts to
 * wait before it starts, once per wait ({@link ProductionWaitStartedEvent}). An implementation that advances queues by ticks asks before each
 * advance, also before the front entry starts ({@link ProductionAdvancingEvent}).
 * <p>
 * Units off the map ({@link Unit#isInWorld()}) do not advance their queue.
 */
public interface ProductionSystem extends GameSystem {
    /**
     * The key of the production system.
     */
    @NotNull SystemKey<ProductionSystem> KEY = SystemKey.of("production", ProductionSystem.class, NoProduction::new);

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
     * Returns the entries of a producer's queue, front to back. The list is a new read-only list; its entries are valid until the producer's
     * queue changes.
     *
     * @param producer the producing unit
     * @return the entries, empty if the queue is
     */
    @NotNull List<@NotNull QueueEntry> getQueueEntries(@NotNull Unit producer);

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
     * Sets the ticks the started front entry of a producer's queue still needs. Changes nothing for a producer whose front entry has not started.
     * An implementation that keeps no remaining time throws {@link UnsupportedOperationException}.
     *
     * @param producer the producing unit
     * @param time     the remaining ticks, {@code 0} or more
     * @throws IllegalArgumentException      if the ticks are negative
     * @throws UnsupportedOperationException if the implementation keeps no remaining time
     */
    void setQueueRemainingTime(@NotNull Unit producer, int time);

    /**
     * Returns the total ticks of the front entry of a producer's queue.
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
     * Checks whether a producer offers the training of a unit type, now or once its requirement is met: it has an owner and a queue, its type
     * lists the type ({@link UnitProperties#TRAINS}) and the requirement can be met. The command card shows the offered types.
     *
     * @param producer the producing unit
     * @param type     the unit type to make
     * @return {@code true} if the producer offers the type, {@code false} otherwise
     */
    boolean isOffered(@NotNull Unit producer, @NotNull UnitType type);

    /**
     * Checks whether a producer may queue a unit type for its owner, by the rules {@link #enqueue} applies.
     *
     * @param producer the producing unit
     * @param type     the unit type to make
     * @return {@link ActionVerdict#ALLOWED} if the entry would be accepted, else why not
     */
    @NotNull ActionVerdict checkTraining(@NotNull Unit producer, @NotNull UnitType type);

    /**
     * Checks whether an accepted entry of a unit type would wait for its owner's capacity when it comes to the front.
     *
     * @param producer the producing unit
     * @param type     the unit type to make
     * @return {@link ActionVerdict#ALLOWED} if the entry would not wait, else the verdict of the capacity it would wait for
     */
    @NotNull ActionVerdict checkWaiting(@NotNull Unit producer, @NotNull UnitType type);

    /**
     * Adds an entry that makes a unit type at the end of a producer's queue for the request of an action after checking it
     * ({@link #checkTraining}); its cost is spent at once. The player actions ({@link PlayerActions#train}) have checked that the request's
     * player owns the producer; the game's own rules pass the player's request without command ({@link PlayerActions#getRequest}). A preview
     * request ({@link ActionRequest#isPreview()}) is only checked and changes nothing. A game whose production rules depend on the command that
     * carries the request reads it from the request.
     *
     * @param request  the request of the action: the issuing player, the command that carries it and whether it is a preview
     * @param producer the producing unit
     * @param type     the unit type to make
     * @param target   what the entry is aimed at, {@link OrderTarget#NONE} for nothing; the system copies it
     * @return {@link ActionVerdict#ALLOWED} if the entry was added (or would be, for a preview), else why not, and nothing changed
     */
    @NotNull ActionVerdict enqueue(@NotNull ActionRequest request, @NotNull Unit producer, @NotNull UnitType type, @NotNull OrderTarget target);

    /**
     * Cancels an entry of a producer's queue for the request of an action; the slot is announced ({@link QueueEntryClearedEvent}) and the later
     * entries move up, each announced ({@link QueueEntryMovedEvent}). The player actions ({@link PlayerActions#cancelTraining}) have checked
     * that the request's player owns the producer. A preview request ({@link ActionRequest#isPreview()}) is only checked and changes nothing.
     *
     * @param request the request of the action: the issuing player, the command that carries it and whether it is a preview
     * @param entry   the entry, read from this system
     * @return {@link ActionVerdict#ALLOWED} if the entry was cancelled (or would be), {@link ActionVerdict#INVALID_TARGET} for an entry that is not in the queue, else why not
     */
    @NotNull ActionVerdict cancelTraining(@NotNull ActionRequest request, @NotNull QueueEntry entry);

    /**
     * Moves an entry of a producer's queue to another slot; the entries between move by one slot toward the old slot. Each entry that changes its
     * slot is announced ({@link QueueEntryMovedEvent}).
     * <p>
     * The default throws {@link UnsupportedOperationException}: the system keeps the order of its entries.
     *
     * @param entry the entry, read from this system
     * @param slot  the new slot, below the queue length
     * @throws IllegalArgumentException      if the entry is not in the queue
     * @throws IndexOutOfBoundsException     if the slot is not below the queue length
     * @throws UnsupportedOperationException if the system keeps the order of its entries
     */
    default void moveQueueEntry(@NotNull QueueEntry entry, int slot) {
        throw Exceptions.newUnsupportedOperationException("The production system {0} keeps the order of its queue entries.",
                                                          this.getClass().getName());
    }
}
