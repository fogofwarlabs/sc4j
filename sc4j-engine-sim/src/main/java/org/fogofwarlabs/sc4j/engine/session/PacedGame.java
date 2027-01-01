package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.SimulationDriver;
import org.jetbrains.annotations.NotNull;

/**
 * Stores the session and the pacer of the game that a {@link SimulationControl} holds and advances.
 */
final class PacedGame {
    private @NotNull GameSession session;
    private @NotNull SimulationPacer pacer;

    private boolean pacerUpdated;

    /**
     * Creates a {@link PacedGame} instance whose pacer was not updated.
     *
     * @param session the session of the game
     * @param pacer   the pacer of the game's ticks
     */
    PacedGame(@NotNull GameSession session, @NotNull SimulationPacer pacer) {
        this.session = session;
        this.pacer   = pacer;

        this.pacerUpdated = false;
    }

    /**
     * @return the session of the game
     */
    @NotNull GameSession getSession() {
        return this.session;
    }

    /**
     * Sets another session of the same game ({@link GameSession#isSameGame}).
     *
     * @param session the session
     */
    void setSession(@NotNull GameSession session) {
        this.session = session;
    }

    /**
     * @return the pacer of the game's ticks
     */
    @NotNull SimulationPacer getPacer() {
        return this.pacer;
    }

    /**
     * Sets another pacer of the game's ticks.
     *
     * @param pacer the pacer
     */
    void setPacer(@NotNull SimulationPacer pacer) {
        this.pacer = pacer;
    }

    /**
     * @return {@code true} if an update of a pacer of the game was called ({@link #checkPacerUpdate}), {@code false} otherwise
     */
    boolean isPacerUpdated() {
        return this.pacerUpdated;
    }

    /**
     * Returns the number of ticks the game ran in a simulation: {@link SimulationDriver#getPresentTick()} for the current simulation of the driver
     * and {@link Simulation#getTick()} for one that a restart of a replay replaced.
     *
     * @param simulation the simulation
     * @return the number of ticks
     */
    int getPresentTick(@NotNull Simulation simulation) {
        SimulationDriver driver = this.session.getDriver();

        return driver.getSimulation() == simulation ? driver.getPresentTick() : simulation.getTick();
    }

    /**
     * @return {@code true} if the game is a network game, whose next tick can require turns of other participants, {@code false} otherwise
     */
    boolean isNetwork() {
        return this.session.getKind() == GameSession.Kind.NETWORK;
    }

    /**
     * @return {@code true} if the game is a replay that seeks and runs ticks without the pacer, {@code false} otherwise
     */
    boolean isSeeking() {
        ReplayPlayer player = this.session.findReplayPlayer();

        return player != null && player.isSeeking();
    }


    /**
     * Checks after an update of the scene whether the pacer was updated. An update of a pacer that is not held cannot be observed and counts as
     * called.
     */
    void checkPacerUpdate() {
        if (!this.pacer.isHeld() || this.pacer.isTickRequested()) {
            this.pacerUpdated = true;
        }
    }
}
