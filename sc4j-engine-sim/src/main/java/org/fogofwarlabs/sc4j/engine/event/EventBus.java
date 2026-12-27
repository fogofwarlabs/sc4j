package org.fogofwarlabs.sc4j.engine.event;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Holds the simulation listeners of one game and the channel of each event type ({@link #getChannel}).
 * <p>
 * The listeners are registered while the game is created, in a deterministic order, and that list stays fixed: a system registers in its attach,
 * in system registration order, and a definition's initializer once the systems are attached. Listeners of a type are called in registration
 * order, every listener of a pre-event included once one cancelled it ({@link PreEvent}). After the creation ({@link #closeRegistration()}) a
 * listener is only disabled, enabled or removed through its {@link Subscription}; a listener meant to start later is registered disabled.
 * <p>
 * Whether each listener is enabled or removed is game state. While every registration is as the creation left it, the bus mixes nothing into the
 * state hash and writes only that fact into the snapshot, so a game that never changes a subscription keeps the state hash it had without the
 * bus. A restore brings the registrations back to the read state, or to the creation state when the snapshot holds none.
 */
public final class EventBus implements StateHashContributor, SnapshotContributor {
    private static final byte DISABLED = 0;
    private static final byte ENABLED = 1;
    private static final byte REMOVED = 2;

    /**
     * Controls the registrations that one {@link #addListener} call made, all in the same state. A registration removed alone
     * ({@link #removeListener}) stays removed; the subscription still controls the others.
     */
    private final class BusSubscription implements Subscription {
        private final int @NotNull [] registrations;

        /**
         * Creates a {@link BusSubscription} instance.
         *
         * @param registrations the indexes of the registrations
         */
        BusSubscription(int @NotNull [] registrations) {
            this.registrations = registrations;
        }

        /**
         * @return {@code true} if the listener is called, {@code false} if it is disabled or removed
         */
        @Override
        public boolean isEnabled() {
            boolean open = false;

            for (int registration : this.registrations) {
                byte state = EventBus.this.states[registration];

                if (state == DISABLED) {
                    return false;
                }

                if (state == ENABLED) {
                    open = true;
                }
            }

            return open;
        }

        /**
         * Sets whether the listener is called. A dispatch that runs keeps the listeners it started with; the change applies from the next
         * publish.
         *
         * @param enabled whether the listener is called
         * @throws IllegalStateException if the subscription is closed
         */
        @Override
        public void setEnabled(boolean enabled) {
            if (this.isClosed()) {
                throw Exceptions.newIllegalStateException("A closed subscription is neither enabled nor disabled.");
            }

            byte state = enabled ? ENABLED : DISABLED;

            for (int registration : this.registrations) {
                if (EventBus.this.states[registration] != REMOVED) {
                    EventBus.this.setState(registration, state);
                }
            }
        }

        /**
         * Removes the listener for good. Closing a closed subscription changes nothing.
         */
        @Override
        public void close() {
            for (int registration : this.registrations) {
                EventBus.this.setState(registration, REMOVED);
            }
        }

        /**
         * Checks whether every registration is removed.
         */
        private boolean isClosed() {
            for (int registration : this.registrations) {
                if (EventBus.this.states[registration] != REMOVED) {
                    return false;
                }
            }

            return true;
        }
    }

    private final @NotNull Map<@NotNull EventType<?>, @NotNull EventChannel<?>> channels;

    private @NotNull EventChannel<?> @NotNull [] registrationChannels;
    private int @NotNull [] registrationPositions;
    private byte @NotNull [] states;
    private byte @NotNull [] createdStates;
    private byte @NotNull [] readStates;
    private int registrationCount;
    private int changedCount;

    private boolean registering;

    /**
     * Creates an {@link EventBus} instance without listeners, open for registration.
     */
    public EventBus() {
        this.channels = new LinkedHashMap<>();

        this.registrationChannels  = new EventChannel<?>[0];
        this.registrationPositions = new int[0];
        this.states                = new byte[0];
        this.createdStates         = new byte[0];
        this.readStates            = new byte[0];
        this.registrationCount     = 0;
        this.changedCount          = 0;

        this.registering = true;
    }

    /**
     * Returns the channel of an event type, which a publishing system gets once, in its attach. A type without listeners gets a channel that is
     * not listened.
     *
     * @param <E>  the event class
     * @param type the event type
     * @return the channel of the type
     */
    @SuppressWarnings("unchecked")
    public <E extends GameEvent> @NotNull EventChannel<E> getChannel(@NotNull EventType<E> type) {
        return (EventChannel<E>) this.channels.computeIfAbsent(type, EventChannel::new);
    }

    /**
     * @return {@code true} if listeners can be added, while the game is created, {@code false} otherwise
     */
    public boolean isRegistering() {
        return this.registering;
    }

    /**
     * Ends the registration of listeners; the state of every registration at this point is its creation state. The game calls it once it is
     * created.
     */
    public void closeRegistration() {
        this.registering = false;
    }


    /**
     * Registers an enabled listener of an event type after the listeners already registered.
     *
     * @param <E>      the event class
     * @param type     the event type
     * @param listener the listener
     * @return the subscription of the listener
     * @throws IllegalStateException if the registration is closed
     */
    public <E extends GameEvent> @NotNull Subscription addListener(@NotNull EventType<E> type, @NotNull GameEventListener<? super E> listener) {
        return this.addListener(type, listener, true);
    }

    /**
     * Registers a listener of an event type after the listeners already registered.
     *
     * @param <E>      the event class
     * @param type     the event type
     * @param listener the listener
     * @param enabled  whether the listener starts enabled
     * @return the subscription of the listener
     * @throws IllegalStateException if the registration is closed
     */
    public <E extends GameEvent> @NotNull Subscription addListener(@NotNull EventType<E> type, @NotNull GameEventListener<? super E> listener,
                                                                   boolean enabled) {
        this.checkRegistering();

        return new BusSubscription(new int[]{this.register(type, listener, enabled)});
    }

    /**
     * Registers one enabled listener of several post-event types after the listeners already registered, such as a bridge that hears every type
     * it names. One subscription controls the registrations of every type.
     *
     * @param types    the post-event types, in registration order
     * @param listener the listener
     * @return the subscription of the listener
     * @throws IllegalStateException if the registration is closed
     */
    public @NotNull Subscription addListener(@NotNull List<@NotNull EventType<? extends PostEvent>> types,
                                             @NotNull GameEventListener<? super PostEvent> listener) {
        this.checkRegistering();

        int[] registrations = new int[types.size()];

        for (int index = 0; index < registrations.length; index++) {
            registrations[index] = this.register(types.get(index), listener, true);
        }

        return new BusSubscription(registrations);
    }

    /**
     * Removes for good every registration of a listener object for an event type, compared by identity, as closing its subscription does
     * ({@link Subscription#close()}). A subscription of several types still controls the registrations of its other types.
     *
     * @param <E>      the event class
     * @param type     the event type
     * @param listener the listener; a listener that was not added changes nothing
     */
    public <E extends GameEvent> void removeListener(@NotNull EventType<E> type, @NotNull GameEventListener<? super E> listener) {
        EventChannel<?> channel = this.channels.get(type);

        if (channel == null) {
            return;
        }

        for (int registration = 0; registration < this.registrationCount; registration++) {
            if (this.registrationChannels[registration] == channel && channel.getListener(this.registrationPositions[registration]) == listener) {
                this.setState(registration, REMOVED);
            }
        }
    }

    /**
     * Appends one registration of a listener to the channel of its type.
     *
     * @return the index of the registration
     */
    private <E extends GameEvent> int register(@NotNull EventType<E> type, @NotNull GameEventListener<? super E> listener, boolean enabled) {
        EventChannel<E> channel = this.getChannel(type);
        int registration = this.registrationCount;

        if (registration == this.states.length) {
            int capacity = Math.max(1, registration * 2);

            this.registrationChannels  = Arrays.copyOf(this.registrationChannels, capacity);
            this.registrationPositions = Arrays.copyOf(this.registrationPositions, capacity);
            this.states                = Arrays.copyOf(this.states, capacity);
            this.createdStates         = Arrays.copyOf(this.createdStates, capacity);
        }

        byte state = enabled ? ENABLED : DISABLED;

        this.registrationChannels[registration]  = channel;
        this.registrationPositions[registration] = channel.addListener(listener, enabled);
        this.states[registration]                = state;
        this.createdStates[registration]         = state;
        this.registrationCount++;

        return registration;
    }

    /**
     * Sets the state of one registration and of its listener in the channel. While the game is created, the creation state follows.
     */
    private void setState(int registration, byte state) {
        byte previous = this.states[registration];

        if (previous == state) {
            return;
        }

        if (this.registering) {
            this.createdStates[registration] = state;
        } else if (previous == this.createdStates[registration]) {
            this.changedCount++;
        } else if (state == this.createdStates[registration]) {
            this.changedCount--;
        }

        this.states[registration] = state;

        this.registrationChannels[registration].setEnabled(this.registrationPositions[registration], state == ENABLED);
    }

    /**
     * Checks that listeners are still registered.
     *
     * @throws IllegalStateException if the registration is closed
     */
    private void checkRegistering() {
        if (!this.registering) {
            throw Exceptions.newIllegalStateException("The listeners of a game are registered while the game is created.");
        }
    }

    /**
     * Mixes this part of the simulation state into the hash: nothing while every registration is in its creation state, otherwise the number of
     * registrations and whether each is disabled, enabled or removed.
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        if (this.changedCount == 0) {
            return;
        }

        hash.mix(this.registrationCount);
        hash.mixBytes(this.states, 0, this.registrationCount);
    }

    /**
     * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}
     * ({@link org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer#capture}). Such a part's {@link #writeSnapshot} only reads, or changes
     * only state that no other part's {@link #writeSnapshot}, {@link StateHashContributor#contributeStateHash} or getter reads, and writes the same
     * values on any thread. It never runs while the game runs a tick or while the same part writes its state for another capture. A part made of
     * other contributors answers for them too ({@link SnapshotContributor#isConcurrentCaptureReady}). A part that answers {@code false} is written
     * alone, after every part before it and before every part after it, as a single writer writes it.
     * <p>
     * Writing reads only this part's own state.
     *
     * @return {@code true}
     */
    @Override
    public boolean canCaptureConcurrently() {
        return true;
    }

    /**
     * Writes this part of the simulation state: whether a registration left its creation state and, if one did, the number of registrations and
     * the state of each.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        boolean changed = this.changedCount != 0;

        writer.writeBoolean(changed);

        if (changed) {
            writer.writeInt(this.registrationCount);
            writer.writeByteRange(this.states, 0, this.registrationCount);
        }
    }

    /**
     * Reads this part of the simulation state back, replacing the current values: the written state of each registration, or the creation state
     * when the snapshot holds none.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early, holds another number of registrations or an unknown state
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        byte[] read = this.createdStates;

        if (reader.readBoolean()) {
            reader.readLength(this.registrationCount);

            if (this.readStates.length < this.registrationCount) {
                this.readStates = new byte[this.states.length];
            }

            read = this.readStates;

            reader.readByteRange(read, 0, this.registrationCount);
        }

        for (int registration = 0; registration < this.registrationCount; registration++) {
            if (read[registration] < DISABLED || read[registration] > REMOVED) {
                throw Exceptions.newIOException("The state snapshot holds the unknown listener state {0}.", read[registration]);
            }
        }

        for (int registration = 0; registration < this.registrationCount; registration++) {
            this.setState(registration, read[registration]);
        }
    }
}
