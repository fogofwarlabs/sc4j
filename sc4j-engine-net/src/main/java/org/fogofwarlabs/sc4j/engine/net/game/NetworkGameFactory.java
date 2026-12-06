package org.fogofwarlabs.sc4j.engine.net.game;

import org.fogofwarlabs.sc4j.engine.file.GameFileFormat;
import org.fogofwarlabs.sc4j.engine.file.RecordingStart;
import org.fogofwarlabs.sc4j.engine.game.GameSource;
import org.fogofwarlabs.sc4j.engine.lockstep.DesyncListener;
import org.fogofwarlabs.sc4j.engine.lockstep.PeerDepartureListener;
import org.fogofwarlabs.sc4j.engine.net.lobby.NetworkGameStart;
import org.fogofwarlabs.sc4j.engine.net.transport.TransportTimeouts;
import org.fogofwarlabs.sc4j.engine.rollback.AdaptiveDelayPolicy;
import org.fogofwarlabs.sc4j.engine.rollback.DelayPolicy;
import org.fogofwarlabs.sc4j.engine.rollback.InputPrediction;
import org.fogofwarlabs.sc4j.engine.rollback.RollbackSession;
import org.fogofwarlabs.sc4j.engine.simulation.TickRecorder;
import org.fogofwarlabs.sc4j.engine.timeline.Timeline;
import org.fogofwarlabs.sc4j.net.DatagramLink;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Creates what a {@link NetworkGame} needs beside the game of the start's setup ({@link GameSource}): the game and message links (for example
 * with added latency to try a game under bad network conditions), the transport's timing, the delay policy, the prediction and the snapshot
 * interval of a tick-stamped session, the receivers of desyncs and departures, and the recorder of the game's ticks. Every method has the engine
 * default, so a mod overrides only where it differs ({@link #defaults()} for none).
 *
 * @param <A> the type of the network's addresses
 */
public interface NetworkGameFactory<A> {
    /**
     * Creates a {@link NetworkGameFactory} instance with the engine defaults only.
     *
     * @param <A> the type of the network's addresses
     * @return the created {@link NetworkGameFactory} instance
     */
    static <A> @NotNull NetworkGameFactory<A> defaults() {
        return new NetworkGameFactory<>() {
        };
    }


    /**
     * Creates the link of the game's transport over the network's game port.
     *
     * @param port  the network's game port
     * @param start the started game
     * @return the link, by default the port itself
     */
    default @NotNull DatagramLink<A> createGameLink(@NotNull DatagramLink<A> port, @NotNull NetworkGameStart<A> start) {
        return port;
    }

    /**
     * Creates the link of the game's messages ({@link PeerMessages}) over the network's message port.
     *
     * @param port  the network's message port
     * @param start the started game
     * @return the link, by default the port itself
     */
    default @NotNull DatagramLink<A> createMessageLink(@NotNull DatagramLink<A> port, @NotNull NetworkGameStart<A> start) {
        return port;
    }

    /**
     * @return the resend, overdue and drop times of the game's transport, by default {@link TransportTimeouts#DEFAULTS}
     */
    default @NotNull TransportTimeouts getTimeouts() {
        return TransportTimeouts.DEFAULTS;
    }

    /**
     * Creates the choice of the local delay and mode of a tick-stamped session; a turn-based session takes none.
     *
     * @return the created policy, by default an {@link AdaptiveDelayPolicy}
     */
    default @NotNull DelayPolicy createDelayPolicy() {
        return new AdaptiveDelayPolicy();
    }

    /**
     * @return the prediction of the missing remote inputs of a tick-stamped session, by default {@link InputPrediction#NO_COMMANDS}
     */
    default @NotNull InputPrediction getPrediction() {
        return InputPrediction.NO_COMMANDS;
    }

    /**
     * Returns the ticks between two snapshots of a tick-stamped session's timeline on this machine ({@link RollbackSession#setSnapshotInterval});
     * each machine chooses its own, and a turn-based session takes none.
     *
     * @return the snapshot interval, at least {@code 1}, by default {@link Timeline#DEFAULT_SNAPSHOT_INTERVAL}
     */
    default int getSnapshotInterval() {
        return Timeline.DEFAULT_SNAPSHOT_INTERVAL;
    }

    /**
     * @return the receiver of detected desyncs, or {@code null} (the default) to only count them
     */
    default @Nullable DesyncListener getDesyncListener() {
        return null;
    }

    /**
     * @return the receiver of the transport's departures, or {@code null} (the default) to only keep them
     */
    default @Nullable PeerDepartureListener getDepartureListener() {
        return null;
    }

    /**
     * Creates the recorder of this machine's game, which hears every tick and command from the first tick on, for example a replay recorder
     * ({@link GameFileFormat#createRecording}). The start holds the members of the room in peer number order with their names and players, and
     * the session's rules ({@link NetworkGameStart#createRecordingStart}).
     *
     * @param start the start of this machine's game, created from the start's setup, before its first tick
     * @return the created recorder, or {@code null} (the default) to record nothing
     */
    default @Nullable TickRecorder createRecorder(@NotNull RecordingStart start) {
        return null;
    }
}
