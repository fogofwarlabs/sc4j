package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.TickInputs;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Holds where the playback of a replay starts: the simulation of a game brought to the replay's start, after the game's setup ticks and without
 * inputs, the replay's inputs and the replay's end. A replay's playback creates one for its player
 * ({@link org.fogofwarlabs.sc4j.engine.file.GamePlayback#createStart}), and the player creates another one through its {@link Factory} for every
 * seek back of a game that cannot snapshot ({@link ReplayPlayer#ReplayPlayer(Factory, ReplayPlayer.PauseMode, int)}).
 */
public final class ReplayStart {
    /**
     * Creates the starts of a replay's playback, each over a new game.
     */
    @FunctionalInterface
    public interface Factory {
        /**
         * Creates a {@link ReplayStart} instance of the playback over a new game.
         *
         * @return the created {@link ReplayStart} instance
         * @throws IOException if the replay's start does not fit the new game
         */
        @NotNull ReplayStart create() throws IOException;
    }

    private final @NotNull Simulation simulation;
    private final @NotNull TickInputs inputs;
    private final @NotNull ReplayEnd end;

    /**
     * Creates a {@link ReplayStart} instance.
     *
     * @param simulation the simulation of the game, brought to the replay's start, without inputs and before its first regular tick
     * @param inputs     the inputs of the replay
     * @param end        where the replay ends
     */
    public ReplayStart(@NotNull Simulation simulation, @NotNull TickInputs inputs, @NotNull ReplayEnd end) {
        this.simulation = simulation;
        this.inputs     = inputs;
        this.end        = end;
    }

    /**
     * @return the simulation of the game, brought to the replay's start, without inputs and before its first regular tick
     */
    public @NotNull Simulation getSimulation() {
        return this.simulation;
    }

    /**
     * @return the inputs of the replay
     */
    public @NotNull TickInputs getInputs() {
        return this.inputs;
    }

    /**
     * @return where the replay ends
     */
    public @NotNull ReplayEnd getEnd() {
        return this.end;
    }
}
