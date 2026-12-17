package org.fogofwarlabs.sc4j.demo.net;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.beaconlink.api.BeaconLinkSession;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkNetwork;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkParticipant;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkRoomDirectory;
import org.fogofwarlabs.sc4j.demo.game.DemoGames;
import org.fogofwarlabs.sc4j.engine.file.GameFileFormat;
import org.fogofwarlabs.sc4j.engine.file.GameRecording;
import org.fogofwarlabs.sc4j.engine.file.RecordingStart;
import org.fogofwarlabs.sc4j.engine.game.ControllerKind;
import org.fogofwarlabs.sc4j.engine.game.GameOptions;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.lockstep.ConnectionState;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.mod.identity.ModIdentity;
import org.fogofwarlabs.sc4j.engine.net.game.NetworkGame;
import org.fogofwarlabs.sc4j.engine.net.game.NetworkGameFactory;
import org.fogofwarlabs.sc4j.engine.net.game.PeerMessages;
import org.fogofwarlabs.sc4j.engine.net.game.StartBarrier;
import org.fogofwarlabs.sc4j.engine.net.lobby.*;
import org.fogofwarlabs.sc4j.engine.net.transport.TransportTimeouts;
import org.fogofwarlabs.sc4j.engine.rollback.RollbackSession;
import org.fogofwarlabs.sc4j.engine.rollback.SnapshotIntervalSetting;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.net.DatagramLink;
import org.fogofwarlabs.sc4j.net.GameNetwork;
import org.fogofwarlabs.sc4j.net.NetworkClock;
import org.fogofwarlabs.sc4j.net.discovery.FoundRoom;
import org.fogofwarlabs.sc4j.net.discovery.JoinRefusal;
import org.fogofwarlabs.sc4j.net.discovery.LanRoomDirectory;
import org.fogofwarlabs.sc4j.net.discovery.RoomJoin;
import org.fogofwarlabs.sc4j.net.udp.LanNetwork;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.Closeable;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.util.List;

/**
 * Holds one machine's room of a demo network game: the engine's {@link NetworkGame} over the room's lobby ({@link LobbyHost} with the demo's
 * {@link DemoRoomRules}, or {@link LobbyGuest}) on the room's {@link GameNetwork}. On this computer that is the machine's {@link LanNetwork}
 * on the loopback address, whose host publishes the room in its {@link LanRoomDirectory}; over Beacon.Link it is the {@link LinkNetwork} of
 * the machine's Beacon.Link session, whose host publishes the room in its {@link LinkRoomDirectory}. A room has the two player slots and the
 * turn-based rules of its turn rate ({@link #createRoom}); the host chooses its name, its turn rate and over Beacon.Link a password, and the
 * room's published description carries the turn rate, which a room list shows. The host starts the game, and every machine's network game
 * creates its game, transport and session from the start, with the recording of the confirmed ticks in the room's replay format on the game's
 * simulation ({@link #getRecording()}, {@link GameFileFormat#createRecording} through the network game's recorder). Every machine records the
 * same commands at the same ticks; the replays of one game are equal on every machine. The first tick waits until every machine reported it
 * is ready ({@link #reportReady()}, the stage {@value #READY_STAGE} of the game's {@link StartBarrier}); a machine that leaves does not hold
 * it, and a machine that has not reported within the transport's drop time of a disconnected participant after this machine did is removed
 * from the game's messages ({@link PeerMessages#removePeer}). The game's chat runs over the game's messages ({@link #createChat()}).
 * <p>
 * The room is polled on the thread that drives it and never blocks.
 *
 * @param <A> the type of the network's addresses
 */
public final class DemoLobby<A> implements Closeable {
    /**
     * The ticks between two state hash checkpoints of a network game's replay.
     */
    public static final int CHECKPOINT_INTERVAL = 100;
    /**
     * The stage of the game's start barrier every machine reports once it is ready to play.
     */
    public static final @NotNull String READY_STAGE = "ready";

    /**
     * Gives the network game the game and message links of the settings, the transport's timing, the snapshot interval and the recording of the
     * game in the replay format.
     *
     * @param <A> the type of the network's addresses
     */
    private static final class DemoGameFactory<A> implements NetworkGameFactory<A> {
        private final @NotNull DemoNetworkSettings settings;
        private final @NotNull NetworkClock clock;
        private final @NotNull GameFileFormat<?> format;

        private @Nullable GameRecording recording;

        private DemoGameFactory(@NotNull DemoNetworkSettings settings, @NotNull NetworkClock clock, @NotNull GameFileFormat<?> format) {
            this.settings = settings;
            this.clock    = clock;
            this.format   = format;

            this.recording = null;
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
            return this.settings.createGameLink(port, this.clock, start.getSessionId() + start.getLocalPeer().getNumber());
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
            return this.settings.createGameLink(port, this.clock, start.getSessionId() + start.getLocalPeer().getNumber() + GameNetwork.MESSAGE_PORT);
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
         * Returns the snapshot interval setting of the settings ({@link DemoNetworkSettings#getSnapshotIntervalSetting()}).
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
         * Creates the recording of the game in the replay format, which records the confirmed ticks.
         *
         * @param start the start of this machine's game, created from the start's setup, before its first tick
         * @return the created recording, or {@code null} if the format records no games
         */
        @Override
        public @Nullable GameRecording createRecorder(@NotNull RecordingStart start) {
            GameRecording created = this.format.createRecording(start, CHECKPOINT_INTERVAL);

            this.recording = created;

            return created;
        }
    }

    /**
     * Creates the default name of a host's room.
     *
     * @param name the host's name without tag
     * @return the room name, for example {@code Morgan's game}
     */
    public static @NotNull String createRoomName(@NotNull String name) {
        return name + "'s game";
    }

    /**
     * Creates a demo room without members: the first and the second room slot open (each its own team and colour), the turn-based rules of a
     * turn rate.
     *
     * @param map      the room's map
     * @param capacity the members the room takes: the two players, and observers above them
     * @param turnRate the room's turn rate, one of {@link DemoNetworkSettings#TURN_RATES}
     * @return the created {@link RoomState} instance
     * @throws IllegalArgumentException if the turn rate is not one of the demo's or the capacity is out of range
     */
    public static @NotNull RoomState createRoom(@NotNull MapReference map, int capacity, int turnRate) {
        return RoomState.create(map, List.of(RoomSlot.open(DemoGames.FIRST_SLOT, DemoGames.FIRST_SLOT, DemoGames.FIRST_SLOT),
                                             RoomSlot.open(DemoGames.SECOND_SLOT, DemoGames.SECOND_SLOT, DemoGames.SECOND_SLOT)),
                                capacity, GameOptions.DEFAULTS, SessionRules.turnBased(DemoNetworkSettings.createSchedule(turnRate)));
    }

    /**
     * Hosts a room on the loopback address: opens the network at the settings' host port, the lobby and the room directory that answers the
     * guests' room queries.
     *
     * @param settings the network settings
     * @param identity the host's mod identity
     * @param games    the demo's games, with its content and maps
     * @param name     the host's name in the room, with its tag
     * @param roomName the room's name
     * @param map      the room's map, one of the demo's maps
     * @param format   the replay format of the game's recording
     * @param clock    the clock of the lobby, the room directory and the game
     * @param work     the parent of the game session's work scope
     * @return the created {@link DemoLobby} instance
     * @throws IOException if the network cannot be bound, for example because its fixed port is taken
     */
    public static @NotNull DemoLobby<InetSocketAddress> host(@NotNull DemoNetworkSettings settings, @NotNull ModIdentity identity,
                                                             @NotNull DemoGames games, @NotNull String name, @NotNull String roomName,
                                                             @NotNull MapReference map, @NotNull GameFileFormat<?> format,
                                                             @NotNull NetworkClock clock, @NotNull WorkScope work) throws IOException {
        LanNetwork network = LanNetwork.open(settings.getHostAddress());

        try {
            DemoRoomRules rules = new DemoRoomRules(games);
            RoomState room = createRoom(map, DemoNetworkSettings.ROOM_CAPACITY, DemoNetworkSettings.DEFAULT_TURN_RATE);
            LobbyHost<InetSocketAddress> lobby = new LobbyHost<>(network, clock, identity, games.getContent().createSetupCodec(), games.getMaps(),
                                                                 rules, room, name, "");

            lobby.publish(new LanRoomDirectory(network, clock, identity, List.of(settings.getHostAddress())), roomName);

            return new DemoLobby<>(lobby, clock, work, games, new DemoGameFactory<>(settings, clock, format), rules);
        } catch (IOException | RuntimeException exception) {
            network.close();

            throw exception;
        }
    }

    /**
     * Hosts a room over Beacon.Link: opens the lobby on the session's network and publishes the room at the session's nodes, private with a
     * password. The room takes the session; closing the room closes it.
     *
     * @param session  the Beacon.Link session, registered at its nodes or registering
     * @param identity the host's mod identity
     * @param games    the demo's games, with its content and maps
     * @param name     the host's name in the room, with its tag
     * @param roomName the room's name
     * @param map      the room's map, one of the demo's maps
     * @param capacity the members the room takes: the two players, and observers above them
     * @param turnRate the room's turn rate, one of {@link DemoNetworkSettings#TURN_RATES}
     * @param password the password a guest must give, empty for a public room
     * @param format   the replay format of the game's recording
     * @param clock    the clock of the lobby and the game
     * @param work     the parent of the game session's work scope
     * @return the created {@link DemoLobby} instance
     * @throws IOException              if the map cannot be read
     * @throws IllegalArgumentException if a name is longer than a room advertisement allows, the capacity is out of range or the turn rate is not one of the demo's
     */
    public static @NotNull DemoLobby<LinkParticipant> host(@NotNull BeaconLinkSession session, @NotNull ModIdentity identity,
                                                           @NotNull DemoGames games, @NotNull String name, @NotNull String roomName,
                                                           @NotNull MapReference map, int capacity, int turnRate, @NotNull String password,
                                                           @NotNull GameFileFormat<?> format, @NotNull NetworkClock clock, @NotNull WorkScope work) throws IOException {
        LinkNetwork network = new LinkNetwork(session);
        DemoRoomRules rules = new DemoRoomRules(games);
        LobbyHost<LinkParticipant> lobby = new LobbyHost<>(network, clock, identity, games.getContent().createSetupCodec(), games.getMaps(), rules,
                                                           createRoom(map, capacity, turnRate), name, password);

        try {
            lobby.publish(new LinkRoomDirectory(network), roomName);
        } catch (RuntimeException exception) {
            lobby.close();

            throw exception;
        }

        return new DemoLobby<>(lobby, clock, work, games, new DemoGameFactory<>(DemoNetworkSettings.ANY_PORTS, clock, format), rules);
    }

    /**
     * Joins a room on the loopback address: opens the network at any free port and joins the host's lobby there.
     *
     * @param settings    the network settings
     * @param identity    this machine's mod identity
     * @param games       the demo's games, with its content and maps, which keep a map the host sends
     * @param name        this member's name
     * @param hostAddress the address of the host's network
     * @param format      the replay format of the game's recording
     * @param clock       the clock of the lobby and the game
     * @param work        the parent of the game session's work scope
     * @return the created {@link DemoLobby} instance
     * @throws IOException if the network cannot be bound
     */
    public static @NotNull DemoLobby<InetSocketAddress> join(@NotNull DemoNetworkSettings settings, @NotNull ModIdentity identity,
                                                             @NotNull DemoGames games, @NotNull String name, @NotNull InetSocketAddress hostAddress,
                                                             @NotNull GameFileFormat<?> format, @NotNull NetworkClock clock, @NotNull WorkScope work) throws IOException {
        LanNetwork network = LanNetwork.open(settings.getJoinAddress());

        try {
            LobbyGuest<InetSocketAddress> lobby = new LobbyGuest<>(network, RoomJoin.direct(hostAddress, ""), clock, identity,
                                                                   games.getContent().createSetupCodec(), games.getMaps(), name);

            return new DemoLobby<>(lobby, clock, work, games, new DemoGameFactory<>(settings, clock, format), null);
        } catch (RuntimeException exception) {
            network.close();

            throw exception;
        }
    }

    /**
     * Joins a room over Beacon.Link: asks the room's host to let this machine join, with the password of a private room, and opens the lobby
     * on the session's network. The room takes the session; closing the room closes it. A wrong password ends the lobby refused
     * ({@link JoinRefusal#WRONG_PASSWORD}).
     *
     * @param session  the Beacon.Link session that found the room
     * @param room     the room, found by a search of the session
     * @param identity this machine's mod identity
     * @param games    the demo's games, with its content and maps, which keep a map the host sends
     * @param name     this member's name, with its tag
     * @param password the password of a private room, ignored for a public room
     * @param format   the replay format of the game's recording
     * @param clock    the clock of the lobby and the game
     * @param work     the parent of the game session's work scope
     * @return the created {@link DemoLobby} instance
     * @throws IllegalArgumentException if the room is the session's own
     * @throws IllegalStateException    if the session has a channel to the host already
     */
    public static @NotNull DemoLobby<LinkParticipant> join(@NotNull BeaconLinkSession session, @NotNull FoundRoom<LinkParticipant> room,
                                                           @NotNull ModIdentity identity, @NotNull DemoGames games, @NotNull String name,
                                                           @NotNull String password, @NotNull GameFileFormat<?> format, @NotNull NetworkClock clock,
                                                           @NotNull WorkScope work) {
        LinkNetwork network = new LinkNetwork(session);
        RoomJoin<LinkParticipant> join = new LinkRoomDirectory(network).join(room, password);
        LobbyGuest<LinkParticipant> lobby = new LobbyGuest<>(network, join, clock, identity,
                                                             games.getContent().createSetupCodec(), games.getMaps(), name);

        return new DemoLobby<>(lobby, clock, work, games, new DemoGameFactory<>(DemoNetworkSettings.ANY_PORTS, clock, format), null);
    }


    private final @NotNull GameLobby<A> lobby;
    private final @NotNull NetworkGame<A> game;
    private final @NotNull DemoGameFactory<A> factory;
    private final @Nullable DemoRoomRules rules;

    private boolean closed;

    private DemoLobby(@NotNull GameLobby<A> lobby, @NotNull NetworkClock clock, @NotNull WorkScope work, @NotNull DemoGames games,
                      @NotNull DemoGameFactory<A> factory, @Nullable DemoRoomRules rules) {
        this.lobby   = lobby;
        this.game    = new NetworkGame<>(work, lobby, clock, games, factory);
        this.factory = factory;
        this.rules   = rules;

        this.closed = false;
    }

    /**
     * @return the engine lobby of the room
     */
    public @NotNull GameLobby<A> getLobby() {
        return this.lobby;
    }

    /**
     * @return the engine network game of the room
     */
    public @NotNull NetworkGame<A> getNetworkGame() {
        return this.game;
    }

    /**
     * @return the room's network
     */
    public @NotNull GameNetwork<A> getNetwork() {
        return this.game.getNetwork();
    }

    /**
     * @return the recording of the started game in the replay format, or {@code null} before the start or if the format records no games
     */
    public @Nullable GameRecording getRecording() {
        return this.factory.recording;
    }

    /**
     * @return the room's turn rate in turns per second, from its rules ({@link DemoNetworkSettings#DEFAULT_TURN_RATE} before a guest heard the room)
     */
    public int getTurnRate() {
        RoomState room = this.lobby.getRoom();

        return room == null ? DemoNetworkSettings.DEFAULT_TURN_RATE : DemoRoomRules.getTurnRate(room.getRules());
    }

    /**
     * @return {@code true} if this machine hosts the room and its game can start ({@link LobbyHost#isReadyToStart()}), {@code false} otherwise
     */
    public boolean isReadyToStart() {
        return this.lobby instanceof LobbyHost<A> host && host.isReadyToStart();
    }

    /**
     * @return {@code true} if the room runs over Beacon.Link, {@code false} if it runs on this computer
     */
    public boolean isOverBeaconLink() {
        return this.getNetwork() instanceof LinkNetwork;
    }

    /**
     * @return {@code true} once every machine that did not leave the started game reported it is ready, this machine included, {@code false} otherwise
     */
    public boolean isEveryoneReady() {
        StartBarrier barrier = this.game.getStartBarrier();

        return barrier != null && barrier.isPassed(READY_STAGE);
    }


    /**
     * Handles the network, the room directory and the lobby's messages.
     *
     * @throws IOException if the network fails
     */
    public void poll() throws IOException {
        this.game.poll();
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
     * @return the created {@link DemoChat} instance
     * @throws IllegalStateException if the game has not started
     */
    public @NotNull DemoChat createChat() {
        PeerMessages<A> messages = this.game.getMessages();
        NetworkGameStart<A> start = this.game.getStart();

        if (messages == null || start == null) {
            throw Exceptions.newIllegalStateException("The room's game has not started.");
        }

        return new DemoChat(messages, start.getRoom());
    }

    /**
     * Runs the game's next tick once every machine is ready ({@link #isEveryoneReady()}) and the other machines' turns for it arrived; before
     * every machine is ready it only carries out the network's work, and removes from the game's messages the machines that have not reported
     * they are ready the transport's drop time of a disconnected participant after this machine did.
     *
     * @return {@code true} if the tick ran, {@code false} otherwise
     * @throws UncheckedIOException if the network fails
     */
    public boolean runTick() {
        if (this.isEveryoneReady()) {
            return this.game.runTick();
        }

        try {
            this.game.poll();
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }

        this.removeUnreadyPeers();

        return false;
    }

    private void removeUnreadyPeers() {
        StartBarrier barrier = this.game.getStartBarrier();
        PeerMessages<A> messages = this.game.getMessages();

        if (barrier == null || messages == null || messages.isLeft() ||
            barrier.getWaitingMillis(READY_STAGE) < this.factory.getTimeouts().getWaitingTimes().getDropMillis(ConnectionState.DISCONNECTED)) {
            return;
        }

        for (LockstepPeer peer : barrier.getAwaitedPeers(READY_STAGE)) {
            if (peer != messages.getLocalPeer()) {
                messages.removePeer(peer);
            }
        }
    }

    /**
     * Sets the session rules the host starts the game with, for example tick-stamped rules; every member sees them in the room.
     *
     * @param sessionRules the rules
     * @throws IOException           if a message cannot be written
     * @throws IllegalStateException if this machine joined the room or the game started
     */
    public void setSessionRules(@NotNull SessionRules sessionRules) throws IOException {
        if (this.rules == null) {
            throw Exceptions.newIllegalStateException("Only the host sets the session rules.");
        }

        this.lobby.request(RoomChange.rules(sessionRules));
    }

    /**
     * Starts the game at the host: the setup of the room's map with the members' room slots and factions, under the room's rules.
     *
     * @param kind the controller kind of the members' player slots
     * @param seed the seed of the game
     * @return the started game
     * @throws IOException           if a message cannot be written
     * @throws IllegalStateException if this machine joined, or the room is not ready to start
     */
    public @NotNull NetworkGameStart<A> start(@NotNull ControllerKind kind, long seed) throws IOException {
        DemoRoomRules hostRules = this.rules;

        if (hostRules == null) {
            throw Exceptions.newIllegalStateException("Only the host starts the game.");
        }

        hostRules.setMemberKind(kind);

        return this.game.start(seed);
    }

    /**
     * Closes the room: the lobby (a guest leaves the room) and the network with its ports, over Beacon.Link the session (which withdraws a
     * published room). A socket that cannot be closed is logged and ignored; closing a closed room does nothing.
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
