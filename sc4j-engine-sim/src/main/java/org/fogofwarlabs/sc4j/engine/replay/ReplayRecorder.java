package org.fogofwarlabs.sc4j.engine.replay;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.engine.command.CommandOutput;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.file.GameFileSummary;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.simulation.HashSchedule;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.StatePart;
import org.fogofwarlabs.sc4j.engine.simulation.TickRecorder;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.LongSupplier;

/**
 * Records a running game for the engine replay format as the {@link TickRecorder} of the game's simulation
 * ({@link Simulation#setRecorder}): every tick once and every command at the tick it runs. Every
 * {@link #getCheckpointInterval() checkpoint interval} ticks it keeps the tick's shared state hash. {@link #createReplay()} returns the replay
 * recorded so far.
 * <p>
 * A recording starts at the game's tick when the recorder is created, from the setup or from a start snapshot. The recorder encodes each
 * command's payload when the command runs. It is used on the game's thread; only {@link #createReplay()} may be called from any thread, also while a
 * tick runs.
 */
public final class ReplayRecorder implements TickRecorder, StatePart {
    /**
     * Guards the commands, the checkpoints and the end tick, which the game's thread writes and any thread reads for a replay.
     */
    private final @NotNull Object lock;

    private final @NotNull SessionIdentity identity;
    private final @NotNull GameSetup setup;

    private final @NotNull List<GameFileSummary.@NotNull Member> members;
    private final long recordingMillis;

    private final @Nullable StateSnapshot startSnapshot;
    private final int startTick;

    private final @NotNull HashSchedule checkpointSchedule;

    private final @NotNull CommandOutput payload;

    private final @NotNull List<@NotNull RecordedCommand> commands;
    private final @NotNull List<@NotNull StateCheckpoint> checkpoints;
    private int endTick;

    /**
     * Creates a {@link ReplayRecorder} instance at a game's tick.
     *
     * @param identity           the identity of the mod that records the game
     * @param setup              the setup the game was created from
     * @param members            the members of the game's session in session order, empty for a game without session
     * @param recordingMillis    the time the game is recorded in milliseconds since the epoch, or {@link GameFileSummary#NO_RECORDING_TIME}
     * @param startSnapshot      the state of the game at its tick, or {@code null} for a game before its first tick
     * @param checkpointInterval the ticks between two state hash checkpoints, {@code 0} for none
     * @throws IllegalArgumentException if the interval is negative
     */
    ReplayRecorder(@NotNull SessionIdentity identity, @NotNull GameSetup setup,
                   @NotNull List<GameFileSummary.@NotNull Member> members, long recordingMillis,
                   @Nullable StateSnapshot startSnapshot, int checkpointInterval) {
        if (checkpointInterval < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid replay checkpoint interval: {0}", checkpointInterval);
        }

        this.lock = new Object();

        this.identity = identity;
        this.setup    = setup;

        this.members         = List.copyOf(members);
        this.recordingMillis = recordingMillis;

        this.startSnapshot = startSnapshot;
        this.startTick     = startSnapshot != null ? startSnapshot.getTick() : 0;

        this.checkpointSchedule = checkpointInterval == 0 ? HashSchedule.NONE : HashSchedule.every(checkpointInterval);

        this.payload = new CommandOutput();

        this.commands    = new ArrayList<>();
        this.checkpoints = new ArrayList<>();
        this.endTick     = this.startTick;
    }

    /**
     * @return the ticks between two state hash checkpoints, {@code 0} for none
     */
    public int getCheckpointInterval() {
        return this.checkpointSchedule.getInterval();
    }

    /**
     * @return the first recorded tick: {@code 0}, or the tick of the start snapshot
     */
    public int getStartTick() {
        return this.startTick;
    }

    /**
     * @return the next tick the recorder records
     */
    public int getEndTick() {
        return this.endTick;
    }


    /**
     * Called once per recorded tick, before the tick's commands.
     * <p>
     * Keeps the state hash of a checkpoint tick.
     *
     * @param tick     the tick, the next unrecorded one
     * @param tickHash supplies the shared state hash before the tick's commands ({@link Simulation#computeSharedTickHash()})
     * @throws IllegalStateException if the tick is not the next unrecorded one
     */
    @Override
    public void recordTick(int tick, @NotNull LongSupplier tickHash) {
        if (tick != this.endTick) {
            throw Exceptions.newIllegalStateException("The replay recorder records tick {0}, its next tick is {1}.", tick, this.endTick);
        }

        // Computes the hash outside the lock, so that a tick that stalls in it does not hold up a replay.
        StateCheckpoint checkpoint = this.checkpointSchedule.isHashTick(tick) ? new StateCheckpoint(tick, tickHash.getAsLong()) : null;

        synchronized (this.lock) {
            if (checkpoint != null) {
                this.checkpoints.add(checkpoint);
            }

            this.endTick++;
        }
    }

    /**
     * Tests whether the recorder reads the state hash of a tick when the tick is recorded ({@link #recordTick}).
     *
     * @param tick the tick
     * @return {@code true} if the tick is a checkpoint tick, {@code false} otherwise
     */
    @Override
    public boolean isHashTick(int tick) {
        return this.checkpointSchedule.isHashTick(tick);
    }

    /**
     * Submits one command of a player.
     * <p>
     * Records the command with the current tick and its encoded payload.
     *
     * @param <C>     the command class
     * @param player  the issuing player
     * @param type    the command type
     * @param command the command
     * @throws IllegalStateException    if no recorded tick started yet
     * @throws IllegalArgumentException if the player, the type id or the payload does not fit the replay format
     */
    @Override
    public <C> void submit(@NotNull Player player, @NotNull CommandType<C> type, @NotNull C command) {
        if (this.endTick == this.startTick) {
            throw Exceptions.newIllegalStateException("A command of {0} is recorded before the first recorded tick.", player);
        }

        if (player.getIndex() > EngineReplayFormat.MAXIMUM_PLAYER_INDEX || type.getId() > EngineReplayFormat.MAXIMUM_FIELD_VALUE) {
            throw Exceptions.newIllegalArgumentException("The command id {0} of {1} does not fit the replay format.", type.getId(), player);
        }

        this.payload.clear();
        type.write(command, this.payload);

        if (this.payload.getLength() > EngineReplayFormat.MAXIMUM_FIELD_VALUE) {
            throw Exceptions.newIllegalArgumentException("The payload of {0} bytes of command id {1} does not fit the replay format.",
                                                         this.payload.getLength(), type.getId());
        }

        RecordedCommand recorded = new RecordedCommand(this.endTick - 1, player.getIndex(), type, this.payload.toByteArray());

        synchronized (this.lock) {
            this.commands.add(recorded);
        }
    }

    /**
     * Saves the current values, between two ticks.
     * <p>
     * Saves the recorded ticks with their commands and checkpoints. The restore drops those recorded since.
     *
     * @return the saved values
     */
    @Override
    public StatePart.@NotNull SavedValues saveValues() {
        List<RecordedCommand> savedCommands = List.copyOf(this.commands);
        List<StateCheckpoint> savedCheckpoints = List.copyOf(this.checkpoints);
        int savedEnd = this.endTick;

        return () -> {
            synchronized (this.lock) {
                this.commands.clear();
                this.commands.addAll(savedCommands);
                this.checkpoints.clear();
                this.checkpoints.addAll(savedCheckpoints);

                this.endTick = savedEnd;
            }
        };
    }

    /**
     * Creates the replay of the ticks recorded so far.
     *
     * @return the created {@link EngineReplay} instance
     */
    public @NotNull EngineReplay createReplay() {
        synchronized (this.lock) {
            return new EngineReplay(this.identity, this.setup, this.members, this.recordingMillis, this.startSnapshot, this.endTick,
                                    this.commands, this.checkpoints);
        }
    }
}
