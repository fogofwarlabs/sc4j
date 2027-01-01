package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.engine.game.GameOutcome;
import org.fogofwarlabs.sc4j.engine.lockstep.DepartureKind;
import org.fogofwarlabs.sc4j.engine.lockstep.DesyncListener;
import org.fogofwarlabs.sc4j.engine.lockstep.PeerDeparture;
import org.fogofwarlabs.sc4j.engine.lockstep.PeerDepartureListener;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Stores the session and the pacer of the game shown on a {@link GameStage} and passes the ticks, desyncs and departures of the game to the
 * {@link GameReporter}.
 */
final class ShownGame {
    private static final @NotNull String DROPPED_MESSAGE = "The other participants dropped this client from the game.";

    /**
     * Tests whether the other participants dropped the local one.
     */
    private static boolean isLocalDropped(@Nullable SessionStatus status) {
        if (status == null) {
            return false;
        }

        for (PeerDeparture departure : status.getDepartures()) {
            if (departure.getKind() == DepartureKind.DROPPED && departure.getPeer() == status.getRoster().getLocal().getPeer()) {
                return true;
            }
        }

        return false;
    }


    private final @NotNull GameReporter reporter;
    private final @NotNull DesyncListener desyncListener;
    private final @NotNull PeerDepartureListener departureListener;

    private @NotNull GameSession session;
    private @NotNull SimulationPacer pacer;
    private @NotNull Simulation simulation;

    /**
     * Creates a {@link ShownGame} instance and adds its listeners to the simulation and the network events of the session.
     *
     * @param reporter the reporter that receives the ticks, desyncs and departures of the game
     * @param session  the session of the game
     * @param pacer    the pacer of the game's ticks
     */
    ShownGame(@NotNull GameReporter reporter, @NotNull GameSession session, @NotNull SimulationPacer pacer) {
        this.reporter          = reporter;
        this.desyncListener    = reporter::reportDesync;
        this.departureListener = this::reportDeparture;

        this.session    = session;
        this.pacer      = pacer;
        this.simulation = session.getSimulation();

        this.simulation.addTickListener(reporter);
        this.addNetworkListeners(session.findNetworkEvents());
    }

    /**
     * @return the session of the game
     */
    @NotNull GameSession getSession() {
        return this.session;
    }

    /**
     * @return the pacer of the game's ticks
     */
    @NotNull SimulationPacer getPacer() {
        return this.pacer;
    }


    /**
     * Sets the current session of the same game ({@link GameSession#isSameGame}) and its pacer, and moves the listeners to the simulation and the
     * network events of the session if they are other ones.
     *
     * @param session the session
     * @param pacer   the pacer
     * @return {@code true} if the session, the pacer or the simulation changed, {@code false} otherwise
     */
    boolean follow(@NotNull GameSession session, @NotNull SimulationPacer pacer) {
        Simulation previous = this.simulation;
        Simulation current = session.getSimulation();
        NetworkEvents previousEvents = this.session.findNetworkEvents();
        NetworkEvents currentEvents = session.findNetworkEvents();
        boolean changed = session != this.session || pacer != this.pacer || current != previous;

        this.session    = session;
        this.pacer      = pacer;
        this.simulation = current;

        if (current != previous) {
            previous.removeTickListener(this.reporter);
            current.addTickListener(this.reporter);
        }

        if (currentEvents != previousEvents) {
            this.removeNetworkListeners(previousEvents);
            this.addNetworkListeners(currentEvents);
        }

        return changed;
    }

    /**
     * Finds the end of the game: its simulation failed, its replay finished, its outcome is decided or the other participants dropped the local one.
     * The outcome of a network game is evaluated only while the game is being left and after a drop of the local participant.
     *
     * @param leaving {@code true} if the game is being left, {@code false} otherwise
     * @return the end, or {@code null} if the game did not end
     */
    @Nullable SimulationEnd findEnd(boolean leaving) {
        GameSession current = this.session;
        GameSession.Kind kind = current.getKind();

        Throwable failure = this.simulation.getGame().getTickRunner().findFailure();

        if (failure != null) {
            return SimulationEnd.ofFailure(failure);
        }

        if (kind == GameSession.Kind.REPLAY) {
            ReplayPlayer player = current.findReplayPlayer();
            boolean finished = player != null && player.isFinished();

            return finished ? new SimulationEnd.Builder(SimulationEnd.FINISHED_REASON).setMessage("The replay is finished.").build() : null;
        }

        GameOutcome outcome = this.simulation.getGame().getOutcome();
        Player localPlayer = current.findLocalPlayer();
        boolean dropped = kind == GameSession.Kind.NETWORK && isLocalDropped(current.findNetworkStatus());

        if (kind == GameSession.Kind.NETWORK && !leaving && !dropped) {
            return null;
        }

        if (!outcome.getParticipants().isEmpty() && outcome.isGameOver()) {
            return SimulationEnd.ofOutcome(localPlayer != null ? outcome.getOutcome(localPlayer) : null);
        }

        return dropped ? new SimulationEnd.Builder(SimulationEnd.DROPPED_REASON).setMessage(DROPPED_MESSAGE).build() : null;
    }

    /**
     * Checks whether the game is a replay that went back before its end, for example by a seek.
     *
     * @param end the end that was found before
     * @return {@code true} if the end is that of a finished replay and the replay is not finished now, {@code false} otherwise
     */
    boolean isBeforeEnd(@NotNull SimulationEnd end) {
        ReplayPlayer player = this.session.findReplayPlayer();

        return player != null && end.getReason().equals(SimulationEnd.FINISHED_REASON) && !player.isFinished();
    }

    /**
     * Removes the listeners from the simulation and the network events.
     */
    void release() {
        this.simulation.removeTickListener(this.reporter);
        this.removeNetworkListeners(this.session.findNetworkEvents());
    }

    private void addNetworkListeners(@Nullable NetworkEvents events) {
        if (events != null) {
            events.addDesyncListener(this.desyncListener);
            events.addDepartureListener(this.departureListener);
        }
    }

    private void removeNetworkListeners(@Nullable NetworkEvents events) {
        if (events != null) {
            events.removeDesyncListener(this.desyncListener);
            events.removeDepartureListener(this.departureListener);
        }
    }

    /**
     * Passes a departure to the reporter unless it is that of the local participant.
     */
    private void reportDeparture(@NotNull PeerDeparture departure, int tick) {
        SessionStatus status = this.session.findNetworkStatus();

        if (status == null || status.getRoster().getLocal().getPeer() != departure.getPeer()) {
            this.reporter.reportDeparture(departure, tick);
        }
    }
}
