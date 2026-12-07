package org.fogofwarlabs.sc4j.engine.replay;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.command.CommandInput;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.file.PlaybackInputs;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.simulation.TickInputs;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;

/**
 * Hands the recorded commands of an {@link EngineReplay} to the simulation of a game brought to the replay's start
 * ({@link EngineReplay#restoreStart}): the {@link TickInputs} of a replay player
 * ({@link org.fogofwarlabs.sc4j.engine.session.ReplayPlayer}). At each tick it compares the game's shared state hash
 * ({@link Game#computeSharedStateHash()}) with the tick's checkpoint, if the recording took one, then hands over the recorded commands of the
 * tick, every player's, in their recorded order. A mismatch is counted and reported to its {@link CheckpointMismatchListener}. A tick outside
 * the recording has no command.
 * <p>
 * The checkpoints are compared where the recorder took them, at the command point before any command of the tick, once each, at the first run
 * of its tick. The inputs hand over the commands of any tick of the replay in any order, so a player that rewinds runs the ticks again with
 * them. {@link EngineReplay#createInputs} creates one per playback.
 * <p>
 * Determinism contract: what the inputs hand over at a tick depends only on the replay.
 */
public final class ReplayInputs implements PlaybackInputs {
    private static <C> void submit(@NotNull CommandType<C> type, @NotNull CommandInput input, @NotNull Player player, @NotNull CommandSink sink) throws IOException {
        sink.submit(player, type, type.read(input));
    }


    private final @NotNull List<@NotNull RecordedCommand> commands;
    private final @NotNull List<@NotNull StateCheckpoint> checkpoints;

    private final @Nullable CheckpointMismatchListener listener;

    private final @NotNull CommandInput input;

    private int tick;
    private int nextCommand;
    private int nextCheckpoint;

    private int comparedTicks;
    private int mismatchCount;

    /**
     * Creates a {@link ReplayInputs} instance at the replay's start tick.
     *
     * @param replay   the replay
     * @param listener the receiver of the checkpoint mismatches, or {@code null} to only count them
     */
    ReplayInputs(@NotNull EngineReplay replay, @Nullable CheckpointMismatchListener listener) {
        this.commands    = replay.getCommands();
        this.checkpoints = replay.getCheckpoints();

        this.listener = listener;

        this.input = new CommandInput();

        this.tick           = 0;
        this.nextCommand    = 0;
        this.nextCheckpoint = 0;

        this.comparedTicks = replay.getStartTick();
        this.mismatchCount = 0;

        this.moveTo(replay.getStartTick());
    }

    /**
     * @return the checkpoints the replayed game did not reach so far: it runs differently from the recorded game, {@code 0} for a format without checkpoints
     */
    @Override
    public int getMismatchCount() {
        return this.mismatchCount;
    }


    /**
     * Hands over the commands of a tick of the replay at its command point, in their recorded order, after the tick's checkpoint, if any,
     * was compared with the game's shared state hash at the first run of the tick.
     *
     * @param game the game in its state before the tick's commands
     * @param tick the tick; a tick outside the recording has no command
     * @param sink the sink of the commands, which executes them
     * @throws IndexOutOfBoundsException if a recorded player is not a player of the game
     */
    @Override
    public void submitInputs(@NotNull Game game, int tick, @NotNull CommandSink sink) {
        if (tick != this.tick) {
            this.moveTo(tick);
        }

        while (this.nextCheckpoint < this.checkpoints.size() && this.checkpoints.get(this.nextCheckpoint).getTick() == tick) {
            StateCheckpoint checkpoint = this.checkpoints.get(this.nextCheckpoint++);

            if (tick >= this.comparedTicks) {
                this.checkCheckpoint(game, checkpoint);
            }
        }

        this.comparedTicks = Math.max(this.comparedTicks, tick + 1);

        while (this.nextCommand < this.commands.size() && this.commands.get(this.nextCommand).getTick() == tick) {
            RecordedCommand command = this.commands.get(this.nextCommand++);
            byte[] payload = command.getPayload();

            try {
                submit(command.getType(), this.input.reset(payload, 0, payload.length), game.getPlayer(command.getPlayerIndex()), sink);
            } catch (IOException exception) {
                // The format read every payload with its type when it read the replay.
                throw Exceptions.newUncheckedIOException(exception);
            }
        }

        this.tick = tick + 1;
    }

    /**
     * Moves the read position to a tick: the next command and checkpoint are the first ones of that tick or later.
     */
    private void moveTo(int tick) {
        if (tick < this.tick) {
            this.nextCommand    = 0;
            this.nextCheckpoint = 0;
        }

        while (this.nextCommand < this.commands.size() && this.commands.get(this.nextCommand).getTick() < tick) {
            this.nextCommand++;
        }

        while (this.nextCheckpoint < this.checkpoints.size() && this.checkpoints.get(this.nextCheckpoint).getTick() < tick) {
            this.nextCheckpoint++;
        }

        this.tick = tick;
    }

    private void checkCheckpoint(@NotNull Game game, @NotNull StateCheckpoint checkpoint) {
        long replayedHash = game.computeSharedStateHash();

        if (replayedHash == checkpoint.getStateHash()) {
            return;
        }

        this.mismatchCount++;

        CheckpointMismatchListener mismatchListener = this.listener;

        if (mismatchListener != null) {
            mismatchListener.onCheckpointMismatch(checkpoint.getTick(), checkpoint.getStateHash(), replayedHash, this.mismatchCount);
        }
    }
}
