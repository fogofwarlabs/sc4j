package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.engine.lockstep.DesyncListener;
import org.fogofwarlabs.sc4j.engine.lockstep.PeerDeparture;
import org.fogofwarlabs.sc4j.engine.lockstep.PeerDepartureListener;
import org.fogofwarlabs.sc4j.engine.lockstep.SyncMismatch;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Reports the desyncs and the departures of one network game to its listeners. The part that runs the network, such as a {@link NetworkSession},
 * calls {@link #onDesynced} and {@link #onDeparted}; every other part adds a listener. The network session ({@link NetworkSession#getEvents()}) and
 * the {@link GameSession} of the game ({@link GameSession#findNetworkEvents()}) return the object.
 * <p>
 * Listeners are called in the order they were added. They can be added and removed at any time, also before the game is created and during a call; a
 * change during a call applies from the next call on.
 * <p>
 * All methods are called on the thread that runs the game's ticks.
 */
public final class NetworkEvents implements DesyncListener, PeerDepartureListener {
    private final @NotNull List<@NotNull DesyncListener> desyncListeners;
    private final @NotNull List<@NotNull PeerDepartureListener> departureListeners;

    private int desyncCount;

    /**
     * Creates a {@link NetworkEvents} instance without listeners and without a desync.
     */
    public NetworkEvents() {
        this.desyncListeners    = new CopyOnWriteArrayList<>();
        this.departureListeners = new CopyOnWriteArrayList<>();

        this.desyncCount = 0;
    }

    /**
     * @return the number of desyncs that were detected so far, {@code 0} if there was none
     */
    public int getDesyncCount() {
        return this.desyncCount;
    }

    /**
     * Adds a listener of the desyncs after the others.
     *
     * @param listener the listener
     */
    public void addDesyncListener(@NotNull DesyncListener listener) {
        this.desyncListeners.add(listener);
    }

    /**
     * Removes a listener of the desyncs.
     *
     * @param listener the listener; a listener that was not added changes nothing
     */
    public void removeDesyncListener(@NotNull DesyncListener listener) {
        this.desyncListeners.remove(listener);
    }

    /**
     * Adds a listener of the departures after the others.
     *
     * @param listener the listener
     */
    public void addDepartureListener(@NotNull PeerDepartureListener listener) {
        this.departureListeners.add(listener);
    }

    /**
     * Removes a listener of the departures.
     *
     * @param listener the listener; a listener that was not added changes nothing
     */
    public void removeDepartureListener(@NotNull PeerDepartureListener listener) {
        this.departureListeners.remove(listener);
    }


    /**
     * Called when a participant's sync value does not match the simulation of this machine.
     * <p>
     * Stores the number of desyncs and calls the listeners.
     *
     * @param mismatch    what was checked and did not match
     * @param tick        the tick about to run when the sync value was checked
     * @param desyncCount the number of desyncs detected so far, this one included
     */
    @Override
    public void onDesynced(@NotNull SyncMismatch mismatch, int tick, int desyncCount) {
        this.desyncCount = desyncCount;

        for (DesyncListener listener : this.desyncListeners) {
            listener.onDesynced(mismatch, tick, desyncCount);
        }
    }

    /**
     * Called when the session's transport reports a departure.
     * <p>
     * Calls the listeners.
     *
     * @param departure the departure
     * @param tick      the tick about to run, the same on every machine for another participant's departure
     */
    @Override
    public void onDeparted(@NotNull PeerDeparture departure, int tick) {
        for (PeerDepartureListener listener : this.departureListeners) {
            listener.onDeparted(departure, tick);
        }
    }
}
