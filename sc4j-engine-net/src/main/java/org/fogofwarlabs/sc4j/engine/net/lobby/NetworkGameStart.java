package org.fogofwarlabs.sc4j.engine.net.lobby;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.file.GameFileSummary;
import org.fogofwarlabs.sc4j.engine.file.RecordingStart;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.lockstep.*;
import org.fogofwarlabs.sc4j.engine.net.transport.*;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rollback.*;
import org.fogofwarlabs.sc4j.engine.session.*;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.net.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Holds a network game as its lobby started it, the same on every machine: the session id, the room key of a network that does not
 * authenticate its datagrams itself, the session rules, the game setup with its seed, the room with its members and slots, every
 * participant's address on the network in peer number order and the time the game started, which every machine records. It creates this machine's transport ({@link #createTransport}) and the network
 * session the rules name ({@link #createNetworkSession}); the mod creates the game from the setup.
 * <p>
 * The engine's lobbies ({@link LobbyHost}, {@link LobbyGuest}) create the start; a game's own lobby ({@link GameStartSource}) creates it with
 * the public constructor, or changes the room of a lobby's start ({@link #withRoom}), for example to seat the members by its own rules. The
 * room ({@link RoomState}) gives the participants' players and names.
 *
 * @param <A> the type of the network's addresses
 */
public final class NetworkGameStart<A> {
    private final int sessionId;
    private final byte @Nullable [] roomKey;

    private final @NotNull SessionRules rules;
    private final @NotNull GameSetup setup;
    private final @NotNull RoomState room;

    private final @NotNull List<@NotNull PeerRoute<A>> routes;
    private final @NotNull LockstepPeer localPeer;

    private final long startMillis;

    /**
     * Creates a {@link NetworkGameStart} instance without a start time ({@link #withStartMillis}).
     *
     * @param sessionId the session id of the game's transport
     * @param roomKey   the key that authenticates the game's datagrams, or {@code null} on a network that authenticates them itself
     * @param rules     the rules of the game's session
     * @param setup     the game setup
     * @param room      the room as it started
     * @param routes    the participants' addresses on the network in the members' order; copied
     * @param localPeer the local participant, one of the routes' participants
     * @throws IllegalArgumentException if the local participant has no route
     */
    public NetworkGameStart(int sessionId, byte @Nullable [] roomKey,
                            @NotNull SessionRules rules, @NotNull GameSetup setup, @NotNull RoomState room,
                            @NotNull List<@NotNull PeerRoute<A>> routes, @NotNull LockstepPeer localPeer) {
        this(sessionId, roomKey, rules, setup, room, routes, localPeer, GameFileSummary.NO_RECORDING_TIME);
    }

    private NetworkGameStart(int sessionId, byte @Nullable [] roomKey,
                             @NotNull SessionRules rules, @NotNull GameSetup setup, @NotNull RoomState room,
                             @NotNull List<@NotNull PeerRoute<A>> routes, @NotNull LockstepPeer localPeer, long startMillis) {
        if (routes.stream().noneMatch(route -> route.getPeer() == localPeer)) {
            throw Exceptions.newIllegalArgumentException("The local participant {0} has no route among {1}.", localPeer, routes);
        }

        this.sessionId = sessionId;
        this.roomKey   = roomKey;

        this.rules = rules;
        this.setup = setup;
        this.room  = room;

        this.routes    = List.copyOf(routes);
        this.localPeer = localPeer;

        this.startMillis = startMillis;
    }

    /**
     * @return the session id of the game's transport
     */
    public int getSessionId() {
        return this.sessionId;
    }

    /**
     * @return {@code true} if the game's datagrams carry a tag of the room key, {@code false} otherwise
     */
    public boolean isAuthenticatedByRoomKey() {
        return this.roomKey != null;
    }

    /**
     * @return the rules of the game's session, the same on every machine
     */
    public @NotNull SessionRules getRules() {
        return this.rules;
    }

    /**
     * @return the game setup, the seed included
     */
    public @NotNull GameSetup getSetup() {
        return this.setup;
    }

    /**
     * @return the room as it started: its members, slots, options and rules
     */
    public @NotNull RoomState getRoom() {
        return this.room;
    }

    /**
     * @return the participants' addresses on the network in execution order
     */
    public @NotNull List<@NotNull PeerRoute<A>> getRoutes() {
        return this.routes;
    }

    /**
     * @return the local participant
     */
    public @NotNull LockstepPeer getLocalPeer() {
        return this.localPeer;
    }

    /**
     * @return the wall-clock time the host started the game in milliseconds since the epoch, or {@link GameFileSummary#NO_RECORDING_TIME} for none
     */
    public long getStartMillis() {
        return this.startMillis;
    }

    /**
     * Returns this start with another room, for example the room a game's own rules resolved at the start. The session id, the room key, the
     * rules, the setup, the routes, the local participant and the start time stay as they are.
     *
     * @param changed the room, with a member of every participant
     * @return a copy of this start with the room
     */
    public @NotNull NetworkGameStart<A> withRoom(@NotNull RoomState changed) {
        return new NetworkGameStart<>(this.sessionId, this.roomKey, this.rules, this.setup, changed, this.routes, this.localPeer,
                                      this.startMillis);
    }

    /**
     * Returns this start with another start time; everything else stays as it is.
     *
     * @param epochMillis the wall-clock time the game started in milliseconds since the epoch, or {@link GameFileSummary#NO_RECORDING_TIME}
     * @return a copy of this start with the start time
     */
    public @NotNull NetworkGameStart<A> withStartMillis(long epochMillis) {
        return new NetworkGameStart<>(this.sessionId, this.roomKey, this.rules, this.setup, this.room, this.routes, this.localPeer, epochMillis);
    }

    /**
     * Creates the delivery of the game's transport: a {@link RedundantDelivery} for a tick-stamped game, a {@link ResendDelivery} otherwise.
     *
     * @return the created delivery
     */
    public @NotNull TurnDelivery createDelivery() {
        return this.rules.getKind() == SessionKind.TICK_STAMPED ? new RedundantDelivery() : new ResendDelivery();
    }

    /**
     * Creates this machine's transport of the game on the network's game port ({@link GameNetwork#GAME_PORT}), which the network closes.
     *
     * @param network  the network of the lobby
     * @param clock    the clock of the resends and timeouts
     * @param timeouts the timing
     * @return the created {@link DatagramLockstepTransport} instance
     * @throws IllegalStateException if the game port is open already or the network cannot keep a participant reachable
     */
    public @NotNull DatagramLockstepTransport<A> createTransport(@NotNull GameNetwork<A> network, @NotNull NetworkClock clock,
                                                                 @NotNull TransportTimeouts timeouts) {
        return this.createTransport(network.openPort(GameNetwork.GAME_PORT), network.getReachability(), clock, timeouts);
    }

    /**
     * Creates this machine's transport of the game over a link of the network's addresses, for example the game port wrapped by a
     * {@link DelayedDatagramLink}. With a room key the transport's datagrams carry the game port's tag ({@link #createAuthenticatedLink}).
     *
     * @param link         the link of the game, which the caller closes after the game
     * @param reachability the reachability of the network's peers
     * @param clock        the clock of the resends and timeouts
     * @param timeouts     the timing
     * @return the created {@link DatagramLockstepTransport} instance
     * @throws IllegalStateException if the network cannot keep a participant reachable
     */
    public @NotNull DatagramLockstepTransport<A> createTransport(@NotNull DatagramLink<A> link, @NotNull PeerReachability<A> reachability,
                                                                 @NotNull NetworkClock clock, @NotNull TransportTimeouts timeouts) {
        return new DatagramLockstepTransport<>(this.createAuthenticatedLink(link, GameNetwork.GAME_PORT), reachability, clock, timeouts,
                                               this.createDelivery(), this.sessionId, this.routes, this.localPeer);
    }

    /**
     * Creates the link of a protocol of the game on one port of the network over a link of the network's addresses: with a room key its
     * datagrams carry the port's tag of the key ({@link AuthenticatedDatagramLink}), otherwise it is the link itself.
     *
     * @param link the link, which the returned link closes
     * @param port the network's port of the protocol, such as {@link GameNetwork#MESSAGE_PORT}
     * @return the created link, or the link itself on a network that authenticates its datagrams itself
     * @throws IllegalArgumentException if the port is out of range
     */
    public @NotNull DatagramLink<A> createAuthenticatedLink(@NotNull DatagramLink<A> link, int port) {
        return this.roomKey == null ? link : new AuthenticatedDatagramLink<>(link, this.roomKey, port);
    }

    /**
     * Finds the player a participant plays in the game: the game's player of the member's slot.
     *
     * @param game this machine's game, created from the setup
     * @param peer the participant
     * @return the player, or {@code null} for an observer
     */
    public @Nullable Player findPlayer(@NotNull Game game, @NotNull LockstepPeer peer) {
        RoomMember member = this.room.findMember(peer);
        RoomSlot slot = member == null ? null : this.room.findSlot(member);

        return slot == null ? null : game.getPlayer(slot.getIndex());
    }

    /**
     * Finds the local player: the game's player of this machine's member's slot.
     *
     * @param game this machine's game, created from the setup
     * @return the player, or {@code null} for an observer
     */
    public @Nullable Player findLocalPlayer(@NotNull Game game) {
        return this.findPlayer(game, this.localPeer);
    }

    /**
     * Creates the participants of the game on this machine: every member in peer number order, each playing the game's player of its slot,
     * an observer none.
     *
     * @param game this machine's game, created from the setup
     * @return the created {@link SessionRoster} instance
     */
    public @NotNull SessionRoster createRoster(@NotNull Game game) {
        List<Participant> participants = new ArrayList<>(this.routes.size());

        for (PeerRoute<A> route : this.routes) {
            participants.add(new Participant(route.getPeer(), this.findPlayer(game, route.getPeer())));
        }

        return new SessionRoster(participants, this.localPeer);
    }

    /**
     * Creates the start a replay format records of the game on this machine: every member in peer number order with its name in the room and
     * the game's player of its slot, an observer none, the session's rules and the start time as the recording time.
     *
     * @param game this machine's game, created from the setup, before its first tick
     * @return the created {@link RecordingStart} instance
     * @throws IllegalStateException if a participant is no member of the room
     */
    public @NotNull RecordingStart createRecordingStart(@NotNull Game game) {
        RecordingStart.Builder builder = new RecordingStart.Builder(game).setRules(this.rules).setRecordingMillis(this.startMillis);

        for (PeerRoute<A> route : this.routes) {
            LockstepPeer peer = route.getPeer();
            RoomMember member = this.room.findMember(peer);

            if (member == null) {
                throw Exceptions.newIllegalStateException("The participant {0} is no member of the room.", peer);
            }

            builder.addMember(member.getName(), this.findPlayer(game, peer));
        }

        return builder.build();
    }

    /**
     * Creates this machine's turn-based session of the game over this machine's simulation, bound to the game ({@link #createRoster}).
     *
     * @param simulation        the simulation of this machine's game, created from the setup without inputs ({@link Simulation#Simulation(Game)})
     * @param wrapper           the wrapper of the session's inputs for the simulation, {@link SessionInputsWrapper#NONE} to run them as they are
     * @param transport         this machine's transport ({@link #createTransport})
     * @param commands          the command types of the game by id
     * @param desyncListener    the receiver of detected desyncs, or {@code null} to only count them
     * @param departureListener the receiver of the transport's departures, or {@code null} to only keep them
     * @return the created {@link LockstepSession} instance
     * @throws IllegalStateException if the game is tick-stamped, or the simulation is bound to its inputs already or ran a regular tick
     */
    public @NotNull LockstepSession createSession(@NotNull Simulation simulation, @NotNull SessionInputsWrapper wrapper,
                                                  @NotNull LockstepTransport transport,
                                                  @NotNull CommandRegistry<? extends CommandType<?>> commands,
                                                  @Nullable DesyncListener desyncListener, @Nullable PeerDepartureListener departureListener) {
        TurnSchedule schedule = this.rules.getTurnSchedule();

        if (schedule == null) {
            throw Exceptions.newIllegalStateException("The game is tick-stamped, not turn-based.");
        }

        return new LockstepSession(simulation, wrapper, transport, commands, this.createRoster(simulation.getGame()), schedule, desyncListener,
                                   departureListener);
    }

    /**
     * Creates this machine's tick-stamped session of the game under the start's rules over this machine's simulation, bound to the game
     * ({@link #createRoster}).
     *
     * @param simulation              the simulation of this machine's game, created from the setup without inputs ({@link Simulation#Simulation(Game)})
     * @param wrapper                 the wrapper of the session's inputs for the simulation, {@link SessionInputsWrapper#NONE} to run them as they are
     * @param transport               this machine's transport ({@link #createTransport}), with a {@link RedundantDelivery}
     * @param commands                the command types of the game by id
     * @param policy                  the choice of the local delay and mode
     * @param prediction              the prediction of the missing remote inputs
     * @param snapshotIntervalSetting how this machine's timeline takes the ticks between two snapshots ({@link RollbackSession#setSnapshotIntervalSetting})
     * @param desyncListener          the receiver of detected desyncs, or {@code null} to only count them
     * @param departureListener       the receiver of the transport's departures, or {@code null} to only keep them
     * @return the created {@link RollbackSession} instance
     * @throws IllegalStateException if the game is turn-based, or the simulation is bound to its inputs already or ran a regular tick
     */
    public @NotNull RollbackSession createRollbackSession(@NotNull Simulation simulation, @NotNull SessionInputsWrapper wrapper,
                                                          @NotNull TickInputTransport transport,
                                                          @NotNull CommandRegistry<? extends CommandType<?>> commands,
                                                          @NotNull DelayPolicy policy, @NotNull InputPrediction prediction,
                                                          @NotNull SnapshotIntervalSetting snapshotIntervalSetting,
                                                          @Nullable DesyncListener desyncListener, @Nullable PeerDepartureListener departureListener) {
        if (this.rules.getKind() != SessionKind.TICK_STAMPED) {
            throw Exceptions.newIllegalStateException("The game is turn-based, not tick-stamped.");
        }

        RollbackSession session = new RollbackSession(simulation, wrapper, transport, commands, this.createRoster(simulation.getGame()), this.rules,
                                                      policy, prediction, desyncListener, departureListener);

        session.setSnapshotIntervalSetting(snapshotIntervalSetting);

        return session;
    }

    /**
     * Creates this machine's session of the game over this machine's simulation as the rules name it: a tick-stamped {@link RollbackSession}
     * with the given policy, prediction and snapshot interval, or a turn-based {@link LockstepSession}, which takes none of them.
     *
     * @param simulation              the simulation of this machine's game, created from the setup without inputs ({@link Simulation#Simulation(Game)})
     * @param wrapper                 the wrapper of the session's inputs for the simulation, {@link SessionInputsWrapper#NONE} to run them as they are
     * @param transport               this machine's transport ({@link #createTransport})
     * @param commands                the command types of the game by id
     * @param policy                  the choice of the local delay and mode of a tick-stamped session, such as an {@link AdaptiveDelayPolicy}
     * @param prediction              the prediction of the missing remote inputs of a tick-stamped session, such as {@link InputPrediction#NO_COMMANDS}
     * @param snapshotIntervalSetting how a tick-stamped session takes the ticks between two snapshots, such as {@link SnapshotIntervalSetting#adaptive()}
     * @param desyncListener          the receiver of detected desyncs, or {@code null} to only count them
     * @param departureListener       the receiver of the transport's departures, or {@code null} to only keep them
     * @return the created session
     * @throws IllegalStateException if the simulation is bound to its inputs already or ran a regular tick
     */
    public @NotNull NetworkSession createNetworkSession(@NotNull Simulation simulation, @NotNull SessionInputsWrapper wrapper,
                                                        @NotNull TickInputTransport transport,
                                                        @NotNull CommandRegistry<? extends CommandType<?>> commands,
                                                        @NotNull DelayPolicy policy, @NotNull InputPrediction prediction,
                                                        @NotNull SnapshotIntervalSetting snapshotIntervalSetting,
                                                        @Nullable DesyncListener desyncListener, @Nullable PeerDepartureListener departureListener) {
        return switch (this.rules.getKind()) {
            case TURN_BASED -> this.createSession(simulation, wrapper, transport, commands, desyncListener, departureListener);
            case TICK_STAMPED -> this.createRollbackSession(simulation, wrapper, transport, commands, policy, prediction, snapshotIntervalSetting,
                                                            desyncListener, departureListener);
        };
    }
}
