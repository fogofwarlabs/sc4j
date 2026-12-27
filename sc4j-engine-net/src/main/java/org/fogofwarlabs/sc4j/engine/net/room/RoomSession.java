package org.fogofwarlabs.sc4j.engine.net.room;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.engine.file.GameRecording;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSource;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.net.game.NetworkGame;
import org.fogofwarlabs.sc4j.engine.net.game.NetworkGameFactory;
import org.fogofwarlabs.sc4j.engine.net.game.PeerMessages;
import org.fogofwarlabs.sc4j.engine.net.game.StartBarrier;
import org.fogofwarlabs.sc4j.engine.net.lobby.GameLobby;
import org.fogofwarlabs.sc4j.engine.net.lobby.LobbyGuest;
import org.fogofwarlabs.sc4j.engine.net.lobby.LobbyHost;
import org.fogofwarlabs.sc4j.engine.net.lobby.NetworkGameStart;
import org.fogofwarlabs.sc4j.net.GameNetwork;
import org.fogofwarlabs.sc4j.net.NetworkClock;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.Closeable;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.function.BooleanSupplier;

/**
 * Holds one machine's room of a network game: the engine's {@link NetworkGame} over the room's lobby, a {@link LobbyHost} or a
 * {@link LobbyGuest} on any {@link GameNetwork}, such as a local network or a Beacon.Link session's network. The network game's parts come
 * from its {@link NetworkGameFactory}, by default a {@link StandardNetworkGameFactory} with the links, transport timing and snapshot interval
 * of the {@link NetworkGameSettings}; a factory that records the game in a replay format gives the recording of the confirmed ticks of the
 * started game ({@link #getRecording()}), the same on every machine.
 * <p>
 * The first tick waits until every machine reported it is ready ({@link #reportReady()}, the stage {@value #READY_STAGE} of the game's
 * {@link StartBarrier}). A machine that leaves does not hold it, and a machine that has not reported within the settings' ready drop time
 * ({@link NetworkGameSettings#getReadyDropMillis()}) after this machine did is removed from the game's messages
 * ({@link PeerMessages#removePeer}). The game's chat runs over the game's messages ({@link #createChat()}).
 * <p>
 * The room is polled on the thread that drives it and never blocks. It owns the lobby and its network and closes them.
 *
 * @param <A> the type of the network's addresses
 */
public final class RoomSession<A> implements Closeable {
    /**
     * The ticks between two state hash checkpoints of the started game's recording.
     */
    public static final int CHECKPOINT_INTERVAL = 100;
    /**
     * The stage of the game's start barrier every machine reports once it is ready to play.
     */
    public static final @NotNull String READY_STAGE = "ready";

    private final @NotNull GameLobby<A> lobby;
    private final @NotNull NetworkGameSettings settings;
    private final @NotNull NetworkGame<A> game;

    private boolean closed;

    /**
     * Creates a {@link RoomSession} instance over a room's lobby. A {@link RoomSessionFactory} opens the lobby and creates the room.
     *
     * @param work     the parent of the game session's work scope, such as the client's scope
     * @param lobby    the room's lobby of a host or a guest, whose network and lobby the room owns and closes
     * @param clock    the clock of the transport's resends and timeouts and the ready stage
     * @param games    the source of the game of the start's setup and its command types, such as the mod's games
     * @param settings the settings of the room, such as its ready drop time
     * @param factory  the factory of the network game's parts, such as a {@link StandardNetworkGameFactory} of the settings
     */
    public RoomSession(@NotNull WorkScope work, @NotNull GameLobby<A> lobby, @NotNull NetworkClock clock, @NotNull GameSource games,
                       @NotNull NetworkGameSettings settings, @NotNull NetworkGameFactory<A> factory) {
        this.lobby    = lobby;
        this.settings = settings;
        this.game     = new NetworkGame<>(work, lobby, clock, games, factory);

        this.closed = false;
    }

    /**
     * @return the room's lobby
     */
    public @NotNull GameLobby<A> getLobby() {
        return this.lobby;
    }

    /**
     * @return the room's network game
     */
    public @NotNull NetworkGame<A> getNetworkGame() {
        return this.game;
    }

    /**
     * @return the room's network
     */
    public @NotNull GameNetwork<A> getNetwork() {
        return this.lobby.getNetwork();
    }

    /**
     * @return the settings of the room
     */
    public @NotNull NetworkGameSettings getSettings() {
        return this.settings;
    }

    /**
     * @return the recording of the started game, or {@code null} before the game is created or if the network game's recorder is no recording
     */
    public @Nullable GameRecording getRecording() {
        return this.game.getRecorder() instanceof GameRecording recording ? recording : null;
    }

    /**
     * @return {@code true} if this machine hosts the room and its game can start ({@link LobbyHost#isReadyToStart()}), {@code false} otherwise
     */
    public boolean isReadyToStart() {
        return this.lobby instanceof LobbyHost<A> host && host.isReadyToStart();
    }

    /**
     * @return {@code true} once every machine that did not leave the started game reported it is ready, this machine included, {@code false}
     *         otherwise
     */
    public boolean isEveryoneReady() {
        StartBarrier barrier = this.game.getStartBarrier();

        return barrier != null && barrier.isPassed(READY_STAGE);
    }


    /**
     * Handles the network, the lobby and, after the start, the game's transport and messages.
     *
     * @throws IOException if the network fails
     */
    public void poll() throws IOException {
        this.game.poll();
    }

    /**
     * Starts the game at the host: the setup the room's rules create, under the room's session rules.
     *
     * @param seed the seed of the game's random generator
     * @return the started game
     * @throws IOException           if a message cannot be written
     * @throws IllegalStateException if this machine joined, or the room is not ready to start
     */
    public @NotNull NetworkGameStart<A> start(long seed) throws IOException {
        return this.game.start(seed);
    }

    /**
     * Reports to every machine of the started game that this machine is ready to play. Reporting again does nothing.
     *
     * @throws IllegalStateException if the game has not started or this machine left it
     */
    public void reportReady() {
        StartBarrier barrier = this.game.getStartBarrier();

        if (barrier == null) {
            throw Exceptions.newIllegalStateException("The room's game has not started.");
        }

        barrier.report(READY_STAGE);
    }

    /**
     * Creates the chat of the started game over its messages.
     *
     * @return the created {@link GameChat} instance
     * @throws IllegalStateException if the game has not started
     */
    public @NotNull GameChat createChat() {
        PeerMessages<A> messages = this.game.getMessages();
        NetworkGameStart<A> start = this.game.getStart();

        if (messages == null || start == null) {
            throw Exceptions.newIllegalStateException("The room's game has not started.");
        }

        return new GameChat(messages, start.getRoom());
    }

    /**
     * Runs the game's next tick once every machine is ready ({@link #isEveryoneReady()}) and the other machines' turns for it arrived
     * ({@link NetworkGame#runTick()}). Before every machine is ready it only carries out the network's work and removes the machines that have
     * not reported they are ready the settings' ready drop time after this machine did.
     *
     * @return {@code true} if the tick ran, {@code false} otherwise
     * @throws UncheckedIOException if the network fails
     */
    public boolean runTick() {
        if (this.awaitReady()) {
            return false;
        }

        return this.game.runTick();
    }

    /**
     * Runs the new ticks due after an elapsed time through the game's pacer ({@link NetworkGame#runDueTicks(long, BooleanSupplier)}) once every
     * machine is ready, until the game is over. Before every machine is ready it only carries out the network's work and removes the machines
     * that have not reported they are ready the settings' ready drop time after this machine did.
     *
     * @param elapsedMilliseconds the time since the last call in milliseconds, a negative time counts as none
     * @return the new ticks that ran
     * @throws UncheckedIOException if the network fails
     */
    public int runDueTicks(long elapsedMilliseconds) {
        if (this.awaitReady()) {
            return 0;
        }

        return this.game.runDueTicks(elapsedMilliseconds, this::runUndecidedTick);
    }

    /**
     * Brings the started game up to date once it is over ({@link NetworkGame#update()}) and tells whether its outcome is final. The game is
     * decided only if it is still over once every tick that ran is final, since a rollback can take the outcome back.
     *
     * @return {@code true} if the game is over and every tick that ran is final, {@code false} otherwise, also before the game is created
     * @throws UncheckedIOException if the network fails
     */
    public boolean isDecided() {
        Game current = this.game.getGame();

        return current != null && current.getOutcome().isGameOver() && this.game.update() && current.getOutcome().isGameOver();
    }

    private boolean runUndecidedTick() {
        Game current = this.game.getGame();

        return current != null && !current.getOutcome().isGameOver() && this.game.runTick();
    }

    /**
     * Carries out the network's work and removes the machines that hold the ready stage too long, while not every machine is ready.
     *
     * @return {@code true} while not every machine is ready, {@code false} once every machine is ready
     */
    private boolean awaitReady() {
        if (this.isEveryoneReady()) {
            return false;
        }

        try {
            this.game.poll();
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }

        this.removeUnreadyPeers();

        return true;
    }

    private void removeUnreadyPeers() {
        StartBarrier barrier = this.game.getStartBarrier();
        PeerMessages<A> messages = this.game.getMessages();

        if (barrier == null || messages == null || messages.isLeft() || barrier.getWaitingMillis(READY_STAGE) < this.settings.getReadyDropMillis()) {
            return;
        }

        for (LockstepPeer peer : barrier.getAwaitedPeers(READY_STAGE)) {
            if (peer != messages.getLocalPeer()) {
                messages.removePeer(peer);
            }
        }
    }

    /**
     * Closes the room: the network game with the lobby (a guest leaves the room) and the network with its ports. A socket that cannot be closed is
     * logged and ignored; closing a closed room does nothing.
     */
    @Override
    public void close() {
        if (this.closed) {
            return;
        }

        this.closed = true;

        IgnoreException.execute(
                this.game::close
        );
    }
}
