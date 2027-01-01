package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.lockstep.PeerDeparture;
import org.fogofwarlabs.sc4j.engine.lockstep.PeerDepartureListener;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Keeps the departures a network session took from its transport, in their order, which participants departed and the tick each departure
 * takes effect at. The {@link PeerDepartureListener} is called for each departure before the tick it takes effect at ({@link #take},
 * {@link #notifyDue}), or at once ({@link #report}).
 * <p>
 * A departure taken with its tick goes into the departed player's input of that tick ({@link #isDepartureTick}, {@link DepartureCommandType}).
 * The departure of an observer, which plays no player, is recorded as a session command instead, before the listener is called
 * ({@link Simulation#recordSessionCommand}).
 */
public final class DepartureLog {
    /**
     * The tick of a participant without a departure that takes effect at a tick.
     */
    private static final int NO_TICK = -1;

    private final @NotNull SessionRoster roster;
    private final @Nullable Simulation simulation;
    private final @Nullable PeerDepartureListener listener;

    private final @NotNull List<@NotNull PeerDeparture> departures;
    private final boolean @NotNull [] departed;
    private final int @NotNull [] departureTicks;

    private final @NotNull List<@NotNull PeerDeparture> dueDepartures;
    private int @NotNull [] dueTicks;

    /**
     * Creates a {@link DepartureLog} instance without departure.
     *
     * @param roster     the participants of the session
     * @param simulation the simulation that records the departures, or {@code null} to record none
     * @param listener   the receiver of the departures, or {@code null} to only keep them
     */
    public DepartureLog(@NotNull SessionRoster roster, @Nullable Simulation simulation, @Nullable PeerDepartureListener listener) {
        this.roster     = roster;
        this.simulation = simulation;
        this.listener   = listener;

        this.departures     = new ArrayList<>();
        this.departed       = new boolean[roster.getCount()];
        this.departureTicks = new int[roster.getCount()];

        this.dueDepartures = new ArrayList<>();
        this.dueTicks      = new int[roster.getCount()];

        Arrays.fill(this.departureTicks, NO_TICK);
    }

    /**
     * @return the departures taken so far, in their order
     */
    public @NotNull List<@NotNull PeerDeparture> getDepartures() {
        return Collections.unmodifiableList(this.departures);
    }

    /**
     * Tests whether a participant departed.
     *
     * @param index the participant's index in execution order
     * @return {@code true} if a departure of the participant was taken, {@code false} otherwise
     */
    public boolean hasDeparted(int index) {
        return this.departed[index];
    }

    /**
     * Tests whether a participant departed.
     *
     * @param peer the participant's peer
     * @return {@code true} if a departure of the participant was taken, {@code false} otherwise
     */
    public boolean hasDeparted(@NotNull LockstepPeer peer) {
        int index = this.roster.indexOf(peer);

        return index >= 0 && this.departed[index];
    }

    /**
     * Tests whether the departure of a participant takes effect at a tick, so the tick's input of the participant's player holds the departure.
     *
     * @param index the participant's index in execution order
     * @param tick  the tick
     * @return {@code true} if a departure of the participant was taken with the tick ({@link #take}), {@code false} otherwise
     */
    public boolean isDepartureTick(int index, int tick) {
        return this.departureTicks[index] == tick;
    }


    /**
     * Takes a departure that takes effect at a tick; the listener is called at the {@link #notifyDue} of that tick. The first departure taken of
     * a participant marks the tick as its departure tick ({@link #isDepartureTick}).
     *
     * @param departure the departure
     * @param tick      the tick it takes effect at, the same on every machine for another participant's departure
     */
    public void take(@NotNull PeerDeparture departure, int tick) {
        int index = this.roster.indexOf(departure.getPeer());

        if (index >= 0 && this.departureTicks[index] == NO_TICK) {
            this.departureTicks[index] = tick;
        }

        this.add(departure);

        if (this.dueDepartures.size() == this.dueTicks.length) {
            int[] grown = new int[this.dueTicks.length * 2 + 1];

            System.arraycopy(this.dueTicks, 0, grown, 0, this.dueTicks.length);
            this.dueTicks = grown;
        }

        this.dueTicks[this.dueDepartures.size()] = tick;
        this.dueDepartures.add(departure);
    }

    /**
     * Takes a departure and calls the listener for it at once, such as for this machine's own.
     *
     * @param departure the departure
     * @param tick      the tick about to run, with the game in its state before it
     */
    public void report(@NotNull PeerDeparture departure, int tick) {
        this.add(departure);
        this.callListener(departure, tick);
    }

    /**
     * Calls the listener for the departures that take effect at a tick, in the order taken. Called before the tick runs.
     *
     * @param tick the tick about to run, with the game in its state before it
     */
    public void notifyDue(int tick) {
        int kept = 0;

        for (int index = 0; index < this.dueDepartures.size(); index++) {
            PeerDeparture departure = this.dueDepartures.get(index);

            if (this.dueTicks[index] == tick) {
                this.callListener(departure, tick);
            } else {
                this.dueDepartures.set(kept, departure);
                this.dueTicks[kept] = this.dueTicks[index];
                kept++;
            }
        }

        while (this.dueDepartures.size() > kept) {
            this.dueDepartures.removeLast();
        }
    }

    /**
     * Records the departure of an observer as a session command, then calls the listener.
     */
    private void callListener(@NotNull PeerDeparture departure, int tick) {
        Simulation recorded = this.simulation;
        PeerDepartureListener receiver = this.listener;

        if (recorded != null && this.roster.findPlayer(departure.getPeer()) == null) {
            recorded.recordSessionCommand(null, DepartureCommandType.INSTANCE, DepartureCommand.INSTANCE);
        }

        if (receiver != null) {
            receiver.onDeparted(departure, tick);
        }
    }

    private void add(@NotNull PeerDeparture departure) {
        int index = this.roster.indexOf(departure.getPeer());

        this.departures.add(departure);

        if (index >= 0) {
            this.departed[index] = true;
        }
    }
}
