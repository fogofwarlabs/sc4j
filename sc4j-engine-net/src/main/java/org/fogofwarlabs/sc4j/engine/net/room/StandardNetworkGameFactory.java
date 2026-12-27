package org.fogofwarlabs.sc4j.engine.net.room;

import org.fogofwarlabs.sc4j.engine.file.GameFileFormat;
import org.fogofwarlabs.sc4j.engine.file.GameRecording;
import org.fogofwarlabs.sc4j.engine.file.RecordingStart;
import org.fogofwarlabs.sc4j.engine.net.game.NetworkGameFactory;
import org.fogofwarlabs.sc4j.engine.net.game.PeerMessages;
import org.fogofwarlabs.sc4j.engine.net.lobby.NetworkGameStart;
import org.fogofwarlabs.sc4j.engine.net.transport.TransportTimeouts;
import org.fogofwarlabs.sc4j.engine.rollback.RollbackSession;
import org.fogofwarlabs.sc4j.engine.rollback.SnapshotIntervalSetting;
import org.fogofwarlabs.sc4j.net.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Creates the parts of a room's network game from the machine's {@link NetworkGameSettings}: the game and message links with the settings'
 * latency, jitter and loss ({@link DelayedDatagramLink}), the settings' transport timing and snapshot interval, and the recording of the game
 * in a replay format. It is the engine default of a {@link RoomSession}; a mod extends it and overrides the parts it changes
 * ({@link RoomGames#createNetworkGameFactory}). Every other part is the engine default of {@link NetworkGameFactory}.
 *
 * @param <A> the type of the network's addresses
 */
public class StandardNetworkGameFactory<A> implements NetworkGameFactory<A> {
    private final @NotNull NetworkGameSettings settings;
    private final @NotNull NetworkClock clock;
    private final @Nullable GameFileFormat<?> format;

    /**
     * Creates a {@link StandardNetworkGameFactory} instance.
     *
     * @param settings the settings of the games' links, transport timing and snapshot interval
     * @param clock    the clock of the link conditions
     * @param format   the replay format of the started games' recordings, or {@code null} to record none
     */
    public StandardNetworkGameFactory(@NotNull NetworkGameSettings settings, @NotNull NetworkClock clock, @Nullable GameFileFormat<?> format) {
        this.settings = settings;
        this.clock    = clock;
        this.format   = format;
    }

    /**
     * @return the settings of the games' links, transport timing and snapshot interval
     */
    public @NotNull NetworkGameSettings getSettings() {
        return this.settings;
    }

    /**
     * @return the replay format of the started games' recordings, or {@code null} if the games record none
     */
    public @Nullable GameFileFormat<?> findFormat() {
        return this.format;
    }

    /**
     * Creates the link of the game's transport over the network's game port.
     * <p>
     * Creates the game link with the latency, jitter and loss of the settings, if they add any.
     *
     * @param port  the network's game port
     * @param start the started game
     * @return the link
     */
    @Override
    public @NotNull DatagramLink<A> createGameLink(@NotNull DatagramLink<A> port, @NotNull NetworkGameStart<A> start) {
        return this.createLink(port, start.getSessionId() + start.getLocalPeer().getNumber());
    }

    /**
     * Creates the link of the game's messages ({@link PeerMessages}) over the network's message port.
     * <p>
     * Creates the message link with the latency, jitter and loss of the settings, if they add any.
     *
     * @param port  the network's message port
     * @param start the started game
     * @return the link
     */
    @Override
    public @NotNull DatagramLink<A> createMessageLink(@NotNull DatagramLink<A> port, @NotNull NetworkGameStart<A> start) {
        return this.createLink(port, start.getSessionId() + start.getLocalPeer().getNumber() + GameNetwork.MESSAGE_PORT);
    }

    /**
     * @return the resend time and the waiting times of the game's transport: the settings' transport timing
     */
    @Override
    public @NotNull TransportTimeouts getTimeouts() {
        return this.settings.getTimeouts();
    }

    /**
     * Returns how a tick-stamped session's timeline on this machine takes the ticks between two snapshots
     * ({@link RollbackSession#setSnapshotIntervalSetting}); each machine chooses its own, and a turn-based session takes none.
     * <p>
     * Returns the snapshot interval setting of the settings.
     *
     * @return the setting
     */
    @Override
    public @NotNull SnapshotIntervalSetting getSnapshotIntervalSetting() {
        return this.settings.getSnapshotIntervalSetting();
    }

    /**
     * Creates the recorder of this machine's game, which hears every tick and command from the first tick on, for example a replay recorder
     * ({@link GameFileFormat#createRecording}). The start holds the members of the room in peer number order with their names and players,
     * and the session's rules ({@link NetworkGameStart#createRecordingStart}).
     * <p>
     * Creates the recording of the game in the replay format with a state hash checkpoint every {@value RoomSession#CHECKPOINT_INTERVAL}
     * ticks. The recording time is the host's start time ({@link NetworkGameStart#getStartMillis}), so every machine records the same replay.
     *
     * @param start the start of this machine's game, created from the start's setup, before its first tick
     * @return the created recording, or {@code null} without a replay format or if the format records no games
     */
    @Override
    public @Nullable GameRecording createRecorder(@NotNull RecordingStart start) {
        return this.format == null ? null : this.format.createRecording(start, RoomSession.CHECKPOINT_INTERVAL);
    }

    /**
     * Wraps a link with the latency, jitter and loss of the settings, if they add any.
     */
    private @NotNull DatagramLink<A> createLink(@NotNull DatagramLink<A> port, long seed) {
        LinkConditions conditions = this.settings.getLinkConditions();

        if (!conditions.isDelayed() && conditions.getLossPercent() == 0) {
            return port;
        }

        return new DelayedDatagramLink<>(port, this.clock, seed, conditions);
    }
}
