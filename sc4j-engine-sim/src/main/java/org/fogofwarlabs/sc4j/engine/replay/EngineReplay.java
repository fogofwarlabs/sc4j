package org.fogofwarlabs.sc4j.engine.replay;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.engine.file.GamePlayback;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;

/**
 * Holds one recorded game of the engine replay format ({@link EngineReplayFormat}): the identity of the mod that recorded it, the setup the game
 * was created from, the state snapshot the recording started from when it did not start at the first tick (a game resumed from a saved
 * game), the tick it ended at, every command it ran with its tick and player, and the state hash checkpoints taken on the way. A
 * {@link ReplayRecorder} creates it from a running game, {@link EngineReplayFormat#read} from a file. A player creates a game from
 * {@link #getSetup()}, brings it to the start ({@link #restoreStart}) and runs it with the replay's inputs ({@link #createInputs}), for
 * example in the {@link org.fogofwarlabs.sc4j.engine.session.ReplayPlayer} the replay creates ({@link #createPlayer}), which plays any number
 * of games of the one setup.
 * <p>
 * A replay is immutable. It names players by their slot index, which {@link Game#getPlayer} decodes, so it is not bound to the game that
 * recorded it.
 */
public final class EngineReplay implements GamePlayback {
    private final @NotNull SessionIdentity identity;
    private final @NotNull GameSetup setup;

    private final @Nullable StateSnapshot startSnapshot;
    private final int endTick;

    private final @NotNull List<@NotNull RecordedCommand> commands;
    private final @NotNull List<@NotNull StateCheckpoint> checkpoints;

    /**
     * Creates an {@link EngineReplay} instance.
     *
     * @param identity      the identity of the mod that recorded the game
     * @param setup         the setup of the game
     * @param startSnapshot the state the recording started from, or {@code null} for a recording from the first tick
     * @param endTick       the tick the recording ended at, the first tick it did not record
     * @param commands      the commands in the order they ran; copied
     * @param checkpoints   the state hash checkpoints in tick order; copied
     */
    EngineReplay(@NotNull SessionIdentity identity, @NotNull GameSetup setup, @Nullable StateSnapshot startSnapshot, int endTick,
                 @NotNull List<@NotNull RecordedCommand> commands, @NotNull List<@NotNull StateCheckpoint> checkpoints) {
        this.identity = identity;
        this.setup    = setup;

        this.startSnapshot = startSnapshot;
        this.endTick       = endTick;

        this.commands    = List.copyOf(commands);
        this.checkpoints = List.copyOf(checkpoints);
    }

    /**
     * @return the identity of the mod that recorded the game
     */
    public @NotNull SessionIdentity getIdentity() {
        return this.identity;
    }

    /**
     * @return the setup of the recorded game, which a file list or a viewer shows: its map and players
     */
    @Override
    public @NotNull GameSetup getSetup() {
        return this.setup;
    }

    /**
     * @return the state the recording started from without the local section, or {@code null} for a recording from the first tick
     */
    public @Nullable StateSnapshot getStartSnapshot() {
        return this.startSnapshot;
    }

    /**
     * @return the first recorded tick: {@code 0}, or the tick of the start snapshot
     */
    public int getStartTick() {
        StateSnapshot start = this.startSnapshot;

        return start != null ? start.getTick() : 0;
    }

    /**
     * @return the tick the recording ended at, the first tick it did not record, paused ticks included
     */
    @Override
    public int getEndTick() {
        return this.endTick;
    }

    /**
     * @return the number of recorded commands
     */
    public int getCommandCount() {
        return this.commands.size();
    }

    /**
     * @return the number of state hash checkpoints
     */
    public int getCheckpointCount() {
        return this.checkpoints.size();
    }

    /**
     * @return the commands in the order they ran
     */
    @NotNull List<@NotNull RecordedCommand> getCommands() {
        return this.commands;
    }

    /**
     * @return the state hash checkpoints in tick order
     */
    @NotNull List<@NotNull StateCheckpoint> getCheckpoints() {
        return this.checkpoints;
    }


    /**
     * Brings a game created from {@link #createSetup()}, before its first tick, to the replay's start, such as the state a recording of a resumed
     * game started from.
     * <p>
     * Restores the shared state of the start snapshot into the game if the replay has one ({@link StateSnapshot#restoreShared}), the game
     * keeping its own local state; a replay from the first tick leaves the game as it is.
     *
     * @param game the game
     * @throws IllegalStateException if the game ran a tick already
     * @throws IOException           if the start snapshot does not fit the game or does not reach its state hash
     */
    @Override
    public void restoreStart(@NotNull Game game) throws IOException {
        int tick = game.getClock().getTick();

        if (tick != 0) {
            throw Exceptions.newIllegalStateException("The replay starts a game before its first tick, not at tick {0}.", tick);
        }

        StateSnapshot start = this.startSnapshot;

        if (start != null) {
            start.restoreShared(game);
        }
    }

    /**
     * Creates the tick inputs that play the replay back in the simulation of a game brought to the replay's start, counting the state hash
     * checkpoints the replayed game does not reach.
     *
     * @return the created inputs
     */
    @Override
    public @NotNull ReplayInputs createInputs() {
        return this.createInputs(null);
    }

    /**
     * Creates the tick inputs that play the replay back in the simulation of a game brought to the replay's start ({@link #restoreStart}).
     *
     * @param listener the receiver of the checkpoints the replayed game does not reach, or {@code null} to only count them
     * @return the created {@link ReplayInputs} instance
     */
    public @NotNull ReplayInputs createInputs(@Nullable CheckpointMismatchListener listener) {
        return new ReplayInputs(this, listener);
    }
}
