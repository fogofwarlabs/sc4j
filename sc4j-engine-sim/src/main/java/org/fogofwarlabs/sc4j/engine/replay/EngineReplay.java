package org.fogofwarlabs.sc4j.engine.replay;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.engine.file.GameFileSummary;
import org.fogofwarlabs.sc4j.engine.file.GamePlayback;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;

/**
 * Holds one recorded game of the engine replay format ({@link EngineReplayFormat}): the recording mod's identity, the setup, the members of
 * the game's session, the recording time, the optional start snapshot, the end tick, every command with its tick and player, and the state
 * hash checkpoints. A {@link ReplayRecorder} creates it
 * from a running game, {@link EngineReplayFormat#read} from a file.
 * <p>
 * A replay is immutable. It names players by their slot index ({@link Game#getPlayer}).
 */
public final class EngineReplay implements GamePlayback {
    private final @NotNull SessionIdentity identity;
    private final @NotNull GameSetup setup;

    private final @NotNull List<GameFileSummary.@NotNull Member> members;
    private final long recordingMillis;

    private final @Nullable StateSnapshot startSnapshot;
    private final int endTick;

    private final @NotNull List<@NotNull RecordedCommand> commands;
    private final @NotNull List<@NotNull StateCheckpoint> checkpoints;

    /**
     * Creates an {@link EngineReplay} instance.
     *
     * @param identity        the identity of the mod that recorded the game
     * @param setup           the setup of the game
     * @param members         the members of the game's session in session order, empty for a game without session; copied
     * @param recordingMillis the time the game was recorded in milliseconds since the epoch, or {@link GameFileSummary#NO_RECORDING_TIME}
     * @param startSnapshot   the state the recording started from, or {@code null} for a recording from the first tick
     * @param endTick         the tick the recording ended at, the first tick it did not record
     * @param commands        the commands in the order they ran; copied
     * @param checkpoints     the state hash checkpoints in tick order; copied
     */
    EngineReplay(@NotNull SessionIdentity identity, @NotNull GameSetup setup,
                 @NotNull List<GameFileSummary.@NotNull Member> members, long recordingMillis,
                 @Nullable StateSnapshot startSnapshot, int endTick,
                 @NotNull List<@NotNull RecordedCommand> commands, @NotNull List<@NotNull StateCheckpoint> checkpoints) {
        this.identity = identity;
        this.setup    = setup;

        this.members         = List.copyOf(members);
        this.recordingMillis = recordingMillis;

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
     * @return the setup of the recorded game
     */
    @Override
    public @NotNull GameSetup getSetup() {
        return this.setup;
    }

    /**
     * @return the members of the game's session in session order, empty for a game without session
     */
    public @NotNull List<GameFileSummary.@NotNull Member> getMembers() {
        return this.members;
    }

    /**
     * @return the time the game was recorded in milliseconds since the epoch, or {@link GameFileSummary#NO_RECORDING_TIME} if the replay holds
     *         none
     */
    public long getRecordingMillis() {
        return this.recordingMillis;
    }

    /**
     * @return the state the recording started from without the local section, or {@code null} for a recording from the first tick
     */
    public @Nullable StateSnapshot findStartSnapshot() {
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
     * @return the first tick the recording did not record, paused ticks included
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
     * Brings a game created from {@link #createSetup()}, before its first tick, to the replay's start, such as the state of a resumed game.
     * <p>
     * Restores the shared state of the start snapshot, if any ({@link StateSnapshot#restoreShared}); the game keeps its own local state.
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
     * Creates the tick inputs that play the replay back on a game at the replay's start, counting mismatched state hash checkpoints.
     *
     * @return the created inputs
     */
    @Override
    public @NotNull ReplayInputs createInputs() {
        return this.createInputs(null);
    }

    /**
     * Creates the tick inputs that play the replay back on a game at the replay's start ({@link #restoreStart}).
     *
     * @param listener the receiver of the checkpoint mismatches, or {@code null} to only count them
     * @return the created {@link ReplayInputs} instance
     */
    public @NotNull ReplayInputs createInputs(@Nullable CheckpointMismatchListener listener) {
        return new ReplayInputs(this, listener);
    }
}
