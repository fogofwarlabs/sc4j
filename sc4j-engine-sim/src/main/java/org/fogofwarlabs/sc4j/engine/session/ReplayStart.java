package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.TickInputs;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Holds where the playback of a replay starts: the simulation of a game brought to the replay's start, after the game's setup ticks and without
 * inputs, the replay's inputs and the replay's end. A replay's playback creates one for its player
 * ({@link org.fogofwarlabs.sc4j.engine.file.GamePlayback#createStart}), and the player creates another one through its {@link Factory} for every
 * seek back of a game that cannot snapshot ({@link ReplayPlayer#ReplayPlayer(Factory, ReplayPlayer.PauseMode, int)}).
 * <p>
 * A start may hold resources of its game outside the simulation, such as an open stream of the replay's inputs or native state the game's
 * systems keep; its close action releases them. The player closes the start it replaces by a restart, and its last start when the player is
 * closed ({@link ReplayPlayer#close()}); the start closes them once.
 */
public final class ReplayStart implements AutoCloseable {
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

    private @Nullable Runnable closeAction;

    /**
     * Creates a {@link ReplayStart} instance whose game holds nothing to release.
     *
     * @param simulation the simulation of the game, brought to the replay's start, without inputs and before its first regular tick
     * @param inputs     the inputs of the replay
     * @param end        where the replay ends
     */
    public ReplayStart(@NotNull Simulation simulation, @NotNull TickInputs inputs, @NotNull ReplayEnd end) {
        this(simulation, inputs, end, null);
    }

    /**
     * Creates a {@link ReplayStart} instance with the action that releases the resources its game holds outside the simulation.
     *
     * @param simulation  the simulation of the game, brought to the replay's start, without inputs and before its first regular tick
     * @param inputs      the inputs of the replay
     * @param end         where the replay ends
     * @param closeAction releases the resources of the start's game when the start is closed, or {@code null} for a game that holds none
     */
    public ReplayStart(@NotNull Simulation simulation, @NotNull TickInputs inputs, @NotNull ReplayEnd end, @Nullable Runnable closeAction) {
        this.simulation = simulation;
        this.inputs     = inputs;
        this.end        = end;

        this.closeAction = closeAction;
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

    /**
     * Releases the resources the start's game holds outside the simulation: runs the close action once. The game is not run afterwards; a
     * second close does nothing.
     */
    @Override
    public void close() {
        Runnable action = this.closeAction;

        this.closeAction = null;

        if (action != null) {
            action.run();
        }
    }
}
