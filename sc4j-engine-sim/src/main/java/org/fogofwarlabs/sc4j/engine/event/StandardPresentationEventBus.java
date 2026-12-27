package org.fogofwarlabs.sc4j.engine.event;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.TickEffect;
import org.fogofwarlabs.sc4j.engine.simulation.TickEffects;
import org.fogofwarlabs.sc4j.engine.simulation.TickListener;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * Delivers the post-events of the simulation it is attached to ({@link #attach}) through the simulation's effect journal ({@link TickEffects}),
 * the engine default {@link PresentationEventBus}.
 * <p>
 * While a type has a subscription, its channel copies each published event before the simulation listeners are called ({@link EventType}'s
 * copier). After each tick and setup tick, the bus submits the copies of the tick in publish order:
 * <ul>
 *     <li>a predicted copy ({@link Delivery#PREDICTED}) is an effect keyed by its tick, its type, its values ({@link Object#equals}) and the
 *     number of equal copies of its type before it in the tick; a rollback that publishes an equal event keeps the delivered copy, one that does
 *     not retracts it ({@link TickEffect#cancel}), and a changed event is a new copy;</li>
 *     <li>a confirmed copy ({@link Delivery#CONFIRMED}) is a confirmed-only effect ({@link TickEffects#submitConfirmed}), delivered once its tick
 *     is confirmed ({@link Simulation#confirm}, {@link Simulation#confirmEffects}) with the content of the tick's last run.</li>
 * </ul>
 * The effect journal delivers the copies at its play step ({@link TickEffects#play()}); ticks that run while the journal does not present
 * ({@link TickEffects#setPresenting}) deliver nothing. The bus reuses its copies once the journal releases them ({@link TickEffect#release()}),
 * so a steady game allocates nothing to present.
 * <p>
 * Every subscriber hears {@link PresentationListener#onResync()} at the next play step after a tick ran without presentation, after a restore
 * to a tick the journal confirmed, and after the bus moved to another simulation.
 * <p>
 * The thread that attaches the bus owns it until it is detached ({@link #detach}); a delivery at a play step on another thread fails.
 */
public class StandardPresentationEventBus implements PresentationEventBus {
    /**
     * The odd multiplier that combines the hash codes of a copy's values and its occurrence.
     */
    private static final int HASH_MULTIPLIER = 31;
    /**
     * The initial number of slots of the index that counts the equal copies of a tick, a power of two.
     */
    private static final int INITIAL_OCCURRENCE_SLOTS = 64;

    /**
     * Holds one presentation listener of a type.
     */
    private final class Subscriber implements Subscription {
        private final @NotNull TypeJournal journal;
        private final @NotNull PresentationListener<?> listener;
        private final @NotNull Delivery delivery;

        private int tick;
        private boolean closed;

        private Subscriber(@NotNull TypeJournal journal, @NotNull PresentationListener<?> listener, @NotNull Delivery delivery, int tick) {
            this.journal  = journal;
            this.listener = listener;
            this.delivery = delivery;

            this.tick   = tick;
            this.closed = false;
        }

        /**
         * @return {@code true} if the listener is called, {@code false} if it is closed
         */
        @Override
        public boolean isEnabled() {
            return !this.closed;
        }

        /**
         * Sets whether the listener is called.
         * <p>
         * A presentation subscription is only closed ({@link #close()}); this always fails.
         *
         * @param enabled whether the listener is called
         * @throws IllegalStateException always
         */
        @Override
        public void setEnabled(boolean enabled) {
            throw Exceptions.newIllegalStateException("A presentation subscription is closed, not disabled.");
        }

        /**
         * Removes the listener for good. Closing a closed subscription changes nothing.
         */
        @Override
        public void close() {
            StandardPresentationEventBus.this.checkOwner();
            StandardPresentationEventBus.this.removeSubscriber(this);
        }
    }

    /**
     * Holds the subscribers of one post-event type, its match window and the reused copies of its events, and copies its published events.
     */
    private final class TypeJournal implements EventChannel.Recorder {
        private final @NotNull EventType<?> type;

        private final @NotNull List<@NotNull Subscriber> subscribers;
        private int predictedCount;
        private int confirmedCount;
        private int matchWindow;

        private final @NotNull ArrayDeque<@NotNull Copy> freeCopies;
        private @Nullable EventChannel<?> channel;

        private TypeJournal(@NotNull EventType<?> type) {
            this.type = type;

            this.subscribers    = new ArrayList<>();
            this.predictedCount = 0;
            this.confirmedCount = 0;
            this.matchWindow    = 0;

            this.freeCopies = new ArrayDeque<>();
            this.channel    = null;
        }

        /**
         * Copies a published event.
         *
         * @param event the event, closed for filling
         */
        @Override
        public void record(@NotNull GameEvent event) {
            if (this.predictedCount > 0) {
                StandardPresentationEventBus.this.pending.add(this.copy(event, Delivery.PREDICTED));
            }

            if (this.confirmedCount > 0) {
                StandardPresentationEventBus.this.pending.add(this.copy(event, Delivery.CONFIRMED));
            }
        }

        @SuppressWarnings("unchecked")
        private @NotNull Copy copy(@NotNull GameEvent event, @NotNull Delivery delivery) {
            Copy copy = this.freeCopies.pollFirst();

            if (copy == null) {
                copy = new Copy(this, (PostEvent) this.type.createEvent());
            }

            PostEvent target = copy.event;

            target.startFilling();
            ((EventType<PostEvent>) this.type).copy((PostEvent) event, target);
            target.endFilling();

            copy.delivery = delivery;

            return copy;
        }

        /**
         * Lets the channel of the type in a game copy its events while the type has a subscription, or stops it.
         */
        private void updateChannel(@Nullable Game game) {
            boolean subscribed = this.predictedCount > 0 || this.confirmedCount > 0;
            EventChannel<?> previous = this.channel;

            if (previous != null && (game == null || !subscribed)) {
                previous.setRecorder(null);

                this.channel = null;
            }

            if (game != null && subscribed && this.channel == null) {
                EventChannel<?> found = game.getEvents().getChannel(this.type);

                found.setRecorder(this);

                this.channel = found;
            }
        }
    }

    /**
     * Holds the copy of one published event as an effect of its tick. Two copies are equal when they have the same type, delivery, values and
     * occurrence: the key of the effect journal.
     */
    private final class Copy implements TickEffect {
        private final @NotNull TypeJournal journal;
        private final @NotNull PostEvent event;

        private @NotNull Delivery delivery;
        private int tick;
        private int occurrence;
        private int hash;
        private int attachment;

        private Copy(@NotNull TypeJournal journal, @NotNull PostEvent event) {
            this.journal = journal;
            this.event   = event;

            this.delivery   = Delivery.PREDICTED;
            this.tick       = 0;
            this.occurrence = 0;
            this.hash       = 0;
            this.attachment = 0;
        }

        /**
         * Tests whether the copy holds an event equal to another copy's, of the same type and delivery.
         */
        private boolean hasSameEvent(@NotNull Copy other) {
            return other.journal == this.journal && other.delivery == this.delivery && other.hash == this.hash && other.event.equals(this.event);
        }

        /**
         * Plays the effect.
         * <p>
         * Delivers the event to the subscribers of its type and delivery whose subscription tick is not after the event's tick.
         */
        @Override
        public void play() {
            StandardPresentationEventBus.this.deliver(this, false);
        }

        /**
         * Cancels the effect after a rollback removed it from its tick, such as a sound that still plays.
         * <p>
         * Retracts the event from the subscribers it was delivered to that are still subscribed.
         */
        @Override
        public void cancel() {
            StandardPresentationEventBus.this.deliver(this, true);
        }

        /**
         * Called once when the journal no longer holds the effect: at its submit for an effect the journal does not keep (a skipped duplicate,
         * a taken over effect, or one of a tick that is neither kept nor presented), otherwise once its tick is confirmed and it played, was
         * cancelled or was dropped. The journal neither plays nor cancels the effect afterwards, so its owner may reuse it.
         * <p>
         * Keeps the copy for the next published event of its type.
         */
        @Override
        public void release() {
            this.journal.freeCopies.addLast(this);
        }

        /**
         * @param other the object to compare with
         * @return {@code true} if the other object is a copy of an equal event of the same type and delivery with the same occurrence,
         *         {@code false} otherwise
         */
        @Override
        public boolean equals(@Nullable Object other) {
            return other instanceof Copy copy && copy.occurrence == this.occurrence && this.hasSameEvent(copy);
        }

        /**
         * @return the hash of the event's values and the occurrence
         */
        @Override
        public int hashCode() {
            return HASH_MULTIPLIER * this.hash + this.occurrence;
        }
    }

    /**
     * Tells every subscriber that the shown course jumped.
     */
    private final class Resync implements TickEffect {
        private final int attachment;

        private Resync(int attachment) {
            this.attachment = attachment;
        }

        /**
         * Plays the effect.
         * <p>
         * Calls {@link PresentationListener#onResync()} of every subscriber, unless the bus moved to another simulation since.
         */
        @Override
        public void play() {
            StandardPresentationEventBus.this.deliverResync(this.attachment);
        }
    }

    /**
     * Submits the copies of each tick to the effect journal and notes the jumps of the shown course.
     */
    private final class Bridge implements TickListener {
        /**
         * Called after a setup tick ran, before the first tick ({@link Simulation#setupTick}). A setup tick never runs again; its effects are
         * submitted with the tick {@link TickEffects#SETUP_TICK}.
         * <p>
         * Submits the copies of the setup tick.
         *
         * @param game the game in its state after the setup tick
         */
        @Override
        public void onSetupTick(@NotNull Game game) {
            StandardPresentationEventBus.this.submitPending(TickEffects.SETUP_TICK);
        }

        /**
         * Called after a tick ran, for the first time or again after a restore.
         * <p>
         * Submits the copies of the tick.
         *
         * @param game the game in its state after the tick
         * @param tick the tick, {@code 0} for the first
         */
        @Override
        public void onTick(@NotNull Game game, int tick) {
            StandardPresentationEventBus.this.submitPending(tick);
        }

        /**
         * Called after the game is restored to its state before a tick, which runs next. The systems have rebuilt their local state.
         * <p>
         * Drops the copies of a tick that did not end. A restore to a tick the journal confirmed is a jump: the subscribers receive the events
         * from the restored tick on and hear {@link PresentationListener#onResync()}.
         *
         * @param game the game in its restored state
         * @param tick the tick that runs next
         */
        @Override
        public void onRestore(@NotNull Game game, int tick) {
            StandardPresentationEventBus bus = StandardPresentationEventBus.this;
            Simulation attached = bus.simulation;

            bus.releasePending();

            if (attached == null || tick >= attached.getEffects().getConfirmedTicks()) {
                return;
            }

            for (TypeJournal journal : bus.journals.values()) {
                for (int index = 0; index < journal.subscribers.size(); index++) {
                    Subscriber subscriber = journal.subscribers.get(index);

                    subscriber.tick = Math.min(subscriber.tick, tick);
                }
            }

            bus.queueResync();
        }
    }


    /**
     * Returns the subscription tick of a simulation: the setup tick before its first tick, the game's tick while it runs again ticks the
     * journal confirmed, otherwise the frontier.
     */
    private static int findSubscriptionTick(@Nullable Simulation simulation) {
        if (simulation == null || !simulation.isStarted()) {
            return TickEffects.SETUP_TICK;
        }

        int tick = simulation.getTick();

        return tick < simulation.getEffects().getConfirmedTicks() ? tick : simulation.getFrontierTick();
    }


    private final @NotNull Map<@NotNull EventType<?>, @NotNull TypeJournal> journals;
    private final @NotNull List<@NotNull Copy> pending;
    private int @NotNull [] occurrenceSlots;
    private final @NotNull Bridge bridge;

    private @Nullable Simulation simulation;
    private @Nullable Thread owner;
    private int attachment;
    private boolean resyncQueued;

    private int deliveryDepth;
    private boolean compactPending;

    /**
     * Creates a {@link StandardPresentationEventBus} instance without subscriptions that is not attached.
     */
    public StandardPresentationEventBus() {
        this.journals        = new LinkedHashMap<>();
        this.pending         = new ArrayList<>();
        this.occurrenceSlots = new int[INITIAL_OCCURRENCE_SLOTS];
        this.bridge          = new Bridge();

        this.simulation   = null;
        this.owner        = null;
        this.attachment   = 0;
        this.resyncQueued = false;

        this.deliveryDepth  = 0;
        this.compactPending = false;
    }

    /**
     * @return the simulation the bus is attached to, or {@code null} if it is not attached
     */
    public @Nullable Simulation findSimulation() {
        return this.simulation;
    }


    /**
     * Attaches the bus to a simulation, the shown one, after it leaves the simulation it was attached to. The subscriptions stay and receive
     * the events of the simulation's ticks from its frontier on. Every subscriber hears {@link PresentationListener#onResync()} at the
     * simulation's next play step, unless this is the first attachment of the bus. Attaching the attached simulation changes nothing. The
     * calling thread owns the bus until it is detached.
     *
     * @param simulation the simulation
     * @throws IllegalStateException if a thread other than the owner of the bus calls it
     */
    public void attach(@NotNull Simulation simulation) {
        this.checkOwner();

        if (this.simulation == simulation) {
            return;
        }

        boolean attachedBefore = this.attachment > 0;
        Game game = simulation.getGame();
        int tick = findSubscriptionTick(simulation);

        this.detach();

        this.simulation = simulation;
        this.owner      = Thread.currentThread();
        this.attachment++;

        simulation.addTickListener(this.bridge);

        for (TypeJournal journal : this.journals.values()) {
            journal.updateChannel(game);

            for (int index = 0; index < journal.subscribers.size(); index++) {
                journal.subscribers.get(index).tick = tick;
            }
        }

        if (attachedBefore) {
            this.queueResync();
        }
    }

    /**
     * Detaches the bus from its simulation: the simulation's events are no longer copied and its effect journal delivers none of the copies
     * it still holds. The subscriptions stay. Detaching a bus that is not attached changes nothing.
     *
     * @throws IllegalStateException if a thread other than the owner of the bus calls it
     */
    public void detach() {
        this.checkOwner();

        Simulation attached = this.simulation;

        if (attached == null) {
            return;
        }

        attached.removeTickListener(this.bridge);

        for (TypeJournal journal : this.journals.values()) {
            journal.updateChannel(null);
        }

        this.releasePending();

        this.simulation   = null;
        this.owner        = null;
        this.resyncQueued = false;
    }

    /**
     * Adds a presentation listener of a post-event type.
     *
     * @param <E>      the event class
     * @param type     the post-event type
     * @param listener the listener
     * @param delivery when the listener receives the events
     * @return the subscription, which only closes ({@link Subscription#close()})
     * @throws IllegalArgumentException if the type is a pre-event type or has no copier
     * @throws IllegalStateException    if a thread other than the owner of the bus calls it
     */
    @Override
    public <E extends PostEvent> @NotNull Subscription addListener(@NotNull EventType<E> type, @NotNull PresentationListener<? super E> listener,
                                                                   @NotNull Delivery delivery) {
        this.checkOwner();

        TypeJournal journal = this.requireJournal(type);
        Subscriber subscriber = new Subscriber(journal, listener, delivery, findSubscriptionTick(this.simulation));

        journal.subscribers.add(subscriber);

        if (delivery == Delivery.PREDICTED) {
            journal.predictedCount++;
        } else {
            journal.confirmedCount++;
        }

        Simulation attached = this.simulation;

        if (attached != null) {
            journal.updateChannel(attached.getGame());
        }

        return subscriber;
    }

    /**
     * Removes every subscription of a listener object to a post-event type, compared by identity, as closing them does.
     *
     * @param <E>      the event class
     * @param type     the post-event type
     * @param listener the listener; a listener that was not added changes nothing
     * @throws IllegalStateException if a thread other than the owner of the bus calls it
     */
    @Override
    public <E extends PostEvent> void removeListener(@NotNull EventType<E> type, @NotNull PresentationListener<? super E> listener) {
        this.checkOwner();

        TypeJournal journal = this.journals.get(type);

        if (journal == null) {
            return;
        }

        for (int index = journal.subscribers.size() - 1; index >= 0; index--) {
            Subscriber subscriber = journal.subscribers.get(index);

            if (subscriber.listener == listener) {
                this.removeSubscriber(subscriber);
            }
        }
    }

    /**
     * Sets the ticks within which a predicted event of a type that a rollback took back matches the same event a later tick publishes: the
     * matched event goes on as delivered, neither retracted nor delivered again, as a sound that keeps playing does.
     *
     * @param type  the post-event type
     * @param ticks the ticks after its own within which a later equal event takes a vanished one over, {@code 0} for none, the default
     * @throws IllegalArgumentException if the type is a pre-event type or has no copier, or the ticks are negative
     * @throws IllegalStateException    if a thread other than the owner of the bus calls it
     */
    @Override
    public void setMatchWindow(@NotNull EventType<? extends PostEvent> type, int ticks) {
        this.checkOwner();

        if (ticks < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid match window: {0}", ticks);
        }

        this.requireJournal(type).matchWindow = ticks;
    }

    /**
     * Returns the journal of a presentable type, created at its first use.
     */
    private @NotNull TypeJournal requireJournal(@NotNull EventType<?> type) {
        TypeJournal journal = this.journals.get(type);

        if (journal != null) {
            return journal;
        }

        if (type.isPre() || !type.hasCopier()) {
            throw Exceptions.newIllegalArgumentException("The event type {0} is no post-event type with a copier.", type);
        }

        TypeJournal created = new TypeJournal(type);

        this.journals.put(type, created);

        return created;
    }

    /**
     * Closes a subscriber: it receives nothing more at once. A type without subscribers stops copying its events.
     */
    private void removeSubscriber(@NotNull Subscriber subscriber) {
        if (subscriber.closed) {
            return;
        }

        TypeJournal journal = subscriber.journal;
        Simulation attached = this.simulation;

        subscriber.closed = true;

        if (subscriber.delivery == Delivery.PREDICTED) {
            journal.predictedCount--;
        } else {
            journal.confirmedCount--;
        }

        if (this.deliveryDepth > 0) {
            this.compactPending = true;
        } else {
            journal.subscribers.remove(subscriber);
        }

        journal.updateChannel(attached != null ? attached.getGame() : null);
    }

    /**
     * Submits the copies of a tick that ended to the effect journal, in publish order. A tick that runs without presentation is a jump.
     */
    private void submitPending(int tick) {
        Simulation attached = this.simulation;

        if (attached == null) {
            return;
        }

        TickEffects effects = attached.getEffects();
        List<Copy> copies = this.pending;

        if (!effects.isPresenting()) {
            this.queueResync();
        }

        int[] slots = this.clearOccurrenceSlots(copies.size());
        int mask = slots.length - 1;

        for (int index = 0; index < copies.size(); index++) {
            Copy copy = copies.get(index);
            int hash = copy.event.hashCode();
            int slot = (hash ^ (hash >>> Short.SIZE)) & mask;

            copy.tick       = tick;
            copy.hash       = hash;
            copy.attachment = this.attachment;
            copy.occurrence = 0;

            while (slots[slot] != 0) {
                Copy earlier = copies.get(slots[slot] - 1);

                if (earlier.hasSameEvent(copy)) {
                    copy.occurrence = earlier.occurrence + 1;

                    break;
                }

                slot = (slot + 1) & mask;
            }

            slots[slot] = index + 1;
        }

        for (int index = 0; index < copies.size(); index++) {
            Copy copy = copies.get(index);

            if (copy.delivery == Delivery.PREDICTED) {
                effects.submit(tick, copy, Delivery.PREDICTED, copy, copy.journal.matchWindow);
            } else {
                effects.submitConfirmed(tick, copy, Delivery.CONFIRMED, copy);
            }
        }

        copies.clear();
    }

    /**
     * Returns the index that counts the equal copies of a tick, empty and with at least twice as many slots as copies. Each slot holds the
     * position after the latest copy of one event, {@code 0} for none.
     */
    private int @NotNull [] clearOccurrenceSlots(int count) {
        int[] slots = this.occurrenceSlots;
        int length = slots.length;

        while (length < count * 2) {
            length *= 2;
        }

        if (length != slots.length) {
            slots = new int[length];

            this.occurrenceSlots = slots;
        } else if (count > 0) {
            Arrays.fill(slots, 0);
        }

        return slots;
    }

    /**
     * Returns the copies of a tick that did not end to their journals.
     */
    private void releasePending() {
        List<Copy> copies = this.pending;

        for (int index = 0; index < copies.size(); index++) {
            copies.get(index).release();
        }

        copies.clear();
    }

    /**
     * Queues the resync of every subscriber for the next play step of the attached simulation, once until it plays.
     */
    private void queueResync() {
        Simulation attached = this.simulation;

        if (attached == null || this.resyncQueued) {
            return;
        }

        this.resyncQueued = true;

        attached.getEffects().queue(new Resync(this.attachment));
    }

    /**
     * Delivers or retracts a copy to the subscribers of its type and delivery whose subscription tick is not after its tick.
     */
    @SuppressWarnings("unchecked")
    private void deliver(@NotNull Copy copy, boolean retracted) {
        this.checkOwner();

        if (copy.attachment != this.attachment || this.simulation == null) {
            return;
        }

        List<Subscriber> subscribers = copy.journal.subscribers;
        int count = subscribers.size();

        this.deliveryDepth++;

        try {
            for (int index = 0; index < count; index++) {
                Subscriber subscriber = subscribers.get(index);

                if (subscriber.closed || subscriber.delivery != copy.delivery || subscriber.tick > copy.tick) {
                    continue;
                }

                PresentationListener<PostEvent> listener = (PresentationListener<PostEvent>) subscriber.listener;

                if (retracted) {
                    listener.onRetracted(copy.event);
                } else {
                    listener.onEvent(copy.event);
                }
            }
        } finally {
            this.endDelivery();
        }
    }

    /**
     * Calls {@link PresentationListener#onResync()} of every subscriber in subscription order, unless the bus moved to another simulation since
     * the resync was queued.
     */
    private void deliverResync(int resyncAttachment) {
        this.checkOwner();

        if (resyncAttachment != this.attachment || this.simulation == null) {
            return;
        }

        this.resyncQueued = false;
        this.deliveryDepth++;

        try {
            for (TypeJournal journal : this.journals.values()) {
                int count = journal.subscribers.size();

                for (int index = 0; index < count; index++) {
                    Subscriber subscriber = journal.subscribers.get(index);

                    if (!subscriber.closed) {
                        subscriber.listener.onResync();
                    }
                }
            }
        } finally {
            this.endDelivery();
        }
    }

    /**
     * Ends a delivery and takes the subscribers closed during the outermost one out of their lists.
     */
    private void endDelivery() {
        this.deliveryDepth--;

        if (this.deliveryDepth > 0 || !this.compactPending) {
            return;
        }

        this.compactPending = false;

        for (TypeJournal journal : this.journals.values()) {
            journal.subscribers.removeIf(subscriber -> subscriber.closed);
        }
    }

    /**
     * Checks that the calling thread owns the bus.
     *
     * @throws IllegalStateException if the bus is attached and the calling thread is not the one that attached it
     */
    private void checkOwner() {
        Thread found = this.owner;

        if (found != null && found != Thread.currentThread()) {
            throw Exceptions.newIllegalStateException("The presentation event bus is owned by the thread {0}.", found.getName());
        }
    }
}
