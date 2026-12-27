package org.fogofwarlabs.sc4j.engine.net.game;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSource;
import org.fogofwarlabs.sc4j.engine.lockstep.*;
import org.fogofwarlabs.sc4j.engine.net.lobby.GameLobby;
import org.fogofwarlabs.sc4j.engine.net.lobby.GameStartSource;
import org.fogofwarlabs.sc4j.engine.net.lobby.LobbyHost;
import org.fogofwarlabs.sc4j.engine.net.lobby.NetworkGameStart;
import org.fogofwarlabs.sc4j.engine.net.transport.NetworkTransport;
import org.fogofwarlabs.sc4j.engine.net.transport.PeerRoute;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.session.*;
import org.fogofwarlabs.sc4j.engine.simulation.TickRecorder;
import org.fogofwarlabs.sc4j.net.DatagramLink;
import org.fogofwarlabs.sc4j.net.GameNetwork;
import org.fogofwarlabs.sc4j.net.NetworkClock;
import org.fogofwarlabs.sc4j.net.PeerReachability;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.Closeable;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;

/**
 * Runs this machine's part of a network game without presentation: the network, the source of the start, the start, the game's transport and
 * its network session.
 * <p>
 * The source of the start is the room's lobby ({@link GameLobby}) or a game's own {@link GameStartSource}. Before the start, a poll
 * ({@link #poll()}) carries out the work of the network and the source. At the start the network game creates, through the mod's
 * {@link NetworkGameFactory}, the game's transport (by default the engine's lockstep transport on the network's game port), the game's
 * messages on the network's message port ({@link PeerMessages}) and the stages before the first tick ({@link StartBarrier}).
 * <p>
 * The factory then gives this machine's game ({@link NetworkGameFactory#createGame}), by default at once from the start's setup through the
 * {@link GameSource}. The poll that gets the game creates its simulation, its network session and its recorder. The network session is by
 * default the one the room's rules name ({@link NetworkGameStart#createNetworkSession}). A game that loads later runs its stages over the
 * messages and the start barrier in the polls before.
 * <p>
 * A tick ({@link #runTick()}) first carries out the work of the network, the source, the transport and the messages. A client runs the ticks
 * at the game's pace through the game's pacer ({@link #runDueTicks}, {@link NetworkGameFactory#createPacer}): the pacer follows the game's tick
 * rate and runs only new ticks, and a tick the session holds back uses its time. A headless task may run the ticks unpaced by
 * {@link #runTick()}.
 * <p>
 * The network game's listeners hear the desyncs the session detects ({@link #addDesyncListener}) and the departures it takes
 * ({@link #addDepartureListener}), in the order they were added; listeners may be added at any time, also before the game is created.
 * <p>
 * A participant the session dropped is removed from the messages. A participant that left departs from the messages by its own leave, after
 * its last messages, or is removed {@value #DEPARTURE_MILLIS} ms after the session took its departure.
 * <p>
 * Leaving ({@link #leave(DepartureReason)}) hands this machine's departure and its reason to the session, or to the transport before the game
 * exists, and to the messages. The network game keeps answering the others until they acknowledged the departure, dropped this machine or the
 * departure time passed ({@link #isFinished()}, or {@link #finish()} to wait for it). A network that fails at the leave or after it, such as a
 * closed one, ends the departure at once: the leave and the polls do not throw, the game is finished and its polls do nothing more.
 * <p>
 * A client scene or a headless task polls the network game from its loop. The network game owns the network and the source and closes them.
 * From the start it also owns the connections to the other participants and disconnects them when it closes. It is not thread-safe.
 *
 * @param <A> the type of the network's addresses
 */
public final class NetworkGame<A> implements Closeable {
    /**
     * The longest time a machine that left answers the other machines until they acknowledged its departure.
     */
    public static final long DEPARTURE_MILLIS = 2000L;

    private static final long POLL_WAIT_NANOS = TimeUnit.MICROSECONDS.toNanos(200L);

    private static final @NotNull Logger LOGGER = Logger.of(NetworkGame.class);

    private final @NotNull WorkScope work;
    private final @NotNull GameStartSource<A> source;
    private final @NotNull NetworkClock clock;
    private final @NotNull GameSource games;
    private final @NotNull NetworkGameFactory<A> factory;

    private final @NotNull List<@NotNull DesyncListener> desyncListeners;
    private final @NotNull List<@NotNull PeerDepartureListener> departureListeners;

    private @Nullable NetworkGameStart<A> start;
    private @Nullable Game game;
    private @Nullable NetworkTransport transport;
    private @Nullable NetworkSession networkSession;
    private @Nullable GameSession session;
    private @Nullable TickRecorder recorder;
    private @Nullable SimulationPacer pacer;

    private @Nullable PeerMessages<A> messages;
    private @Nullable StartBarrier startBarrier;
    private int takenDepartures;
    private final @NotNull Map<@NotNull LockstepPeer, @NotNull Long> leavingPeers;

    private long leftMillis;
    private boolean left;
    private boolean networkLost;

    private boolean closed;

    /**
     * Creates a {@link NetworkGame} instance from the source of its start with the engine defaults ({@link NetworkGameFactory#defaults()}).
     *
     * @param work   the parent of the game session's work scope, such as the client's scope
     * @param source the source of the start, such as the room's lobby of a host or a guest, whose network and source the game owns and closes
     * @param clock  the clock of the transport's resends and timeouts and of the departure time
     * @param games  the source of the game of the start's setup and its command types, such as the mod's games
     */
    public NetworkGame(@NotNull WorkScope work, @NotNull GameStartSource<A> source, @NotNull NetworkClock clock, @NotNull GameSource games) {
        this(work, source, clock, games, NetworkGameFactory.defaults());
    }

    /**
     * Creates a {@link NetworkGame} instance from the source of its start.
     *
     * @param work    the parent of the game session's work scope, such as the client's scope
     * @param source  the source of the start, such as the room's lobby of a host or a guest, whose network and source the game owns and closes
     * @param clock   the clock of the transport's resends and timeouts and of the departure time
     * @param games   the source of the game of the start's setup and its command types, such as the mod's games
     * @param factory the factory of the game's links, transport timing, transport, simulation, network session, pacer and recorder
     */
    public NetworkGame(@NotNull WorkScope work, @NotNull GameStartSource<A> source, @NotNull NetworkClock clock, @NotNull GameSource games,
                       @NotNull NetworkGameFactory<A> factory) {
        this.work    = work;
        this.source  = source;
        this.clock   = clock;
        this.games   = games;
        this.factory = factory;

        this.desyncListeners    = new ArrayList<>();
        this.departureListeners = new ArrayList<>();

        this.start          = null;
        this.game           = null;
        this.transport      = null;
        this.networkSession = null;
        this.session        = null;
        this.recorder       = null;
        this.pacer          = null;

        this.messages        = null;
        this.startBarrier    = null;
        this.takenDepartures = 0;
        this.leavingPeers    = new LinkedHashMap<>();

        this.leftMillis  = 0L;
        this.left        = false;
        this.networkLost = false;

        this.closed = false;
    }

    /**
     * @return the source of the start, such as the room's lobby
     */
    public @NotNull GameStartSource<A> getStartSource() {
        return this.source;
    }

    /**
     * @return the network of the game
     */
    public @NotNull GameNetwork<A> getNetwork() {
        return this.source.getNetwork();
    }

    /**
     * @return the start of the game, or {@code null} before the start
     */
    public @Nullable NetworkGameStart<A> getStart() {
        return this.start;
    }

    /**
     * @return {@code true} if the room started and this machine created its game and its session, {@code false} otherwise
     */
    public boolean isStarted() {
        return this.session != null;
    }

    /**
     * @return this machine's game, or {@code null} before it is created
     */
    public @Nullable Game getGame() {
        return this.game;
    }

    /**
     * @return this machine's game session, or {@code null} before the game is created
     */
    public @Nullable GameSession getSession() {
        return this.session;
    }

    /**
     * @return this machine's network session, or {@code null} before the game is created
     */
    public @Nullable NetworkSession getNetworkSession() {
        return this.networkSession;
    }

    /**
     * @return the game's transport, or {@code null} before the start
     */
    public @Nullable NetworkTransport getTransport() {
        return this.transport;
    }

    /**
     * @return the recorder of this machine's game ({@link NetworkGameFactory#createRecorder}), or {@code null} if it records nothing or before the game is created
     */
    public @Nullable TickRecorder getRecorder() {
        return this.recorder;
    }

    /**
     * @return the pacer of this machine's game's new ticks ({@link NetworkGameFactory#createPacer}), or {@code null} before the game is created
     */
    public @Nullable SimulationPacer getPacer() {
        return this.pacer;
    }

    /**
     * @return the game's messages between the participants, or {@code null} before the start
     */
    public @Nullable PeerMessages<A> getMessages() {
        return this.messages;
    }

    /**
     * @return the game's stages before its first tick, or {@code null} before the start
     */
    public @Nullable StartBarrier getStartBarrier() {
        return this.startBarrier;
    }

    /**
     * @return the local player, or {@code null} for an observer and before the game is created
     */
    public @Nullable Player getLocalPlayer() {
        GameSession current = this.session;

        return current == null ? null : current.getLocalPlayer();
    }

    /**
     * @return {@code true} if this machine left the game, {@code false} otherwise
     */
    public boolean isLeft() {
        return this.left;
    }

    /**
     * Adds a listener of the desyncs the game's session detects. Listeners are called in the order they were added.
     *
     * @param listener the listener
     */
    public void addDesyncListener(@NotNull DesyncListener listener) {
        this.desyncListeners.add(listener);
    }

    /**
     * Removes a listener that {@link #addDesyncListener} added.
     *
     * @param listener the listener
     */
    public void removeDesyncListener(@NotNull DesyncListener listener) {
        this.desyncListeners.remove(listener);
    }

    /**
     * Adds a listener of the departures the game's session takes from its transport, this machine's included. Listeners are called in the order
     * they were added.
     *
     * @param listener the listener
     */
    public void addDepartureListener(@NotNull PeerDepartureListener listener) {
        this.departureListeners.add(listener);
    }

    /**
     * Removes a listener that {@link #addDepartureListener} added.
     *
     * @param listener the listener
     */
    public void removeDepartureListener(@NotNull PeerDepartureListener listener) {
        this.departureListeners.remove(listener);
    }


    /**
     * Carries out the work of the network, the source, the transport and the messages. At the start it creates the transport, the messages and
     * the start barrier. Until this machine leaves, it creates the game, its simulation and its network session once the factory gives the
     * game. It removes from the messages a participant the session dropped, and a participant that left {@value #DEPARTURE_MILLIS} ms after the
     * session took its departure unless the participant departed from the messages before. After this machine left, a network failure ends the
     * departure and the poll does not throw; later polls do nothing.
     *
     * @throws IOException           if the network or the source fails before this machine left
     * @throws IllegalStateException if the game is closed
     */
    public void poll() throws IOException {
        if (this.closed) {
            throw Exceptions.newIllegalStateException("The network game is closed.");
        }

        if (this.networkLost) {
            return;
        }

        try {
            this.pollParts();
        } catch (IOException | UncheckedIOException exception) {
            if (!this.left) {
                throw exception;
            }

            this.loseNetwork(exception);
        }
    }

    /**
     * Carries out the work of the network, the source, the transport and the messages, takes the start and creates the game ({@link #poll()}).
     */
    private void pollParts() throws IOException {
        NetworkTransport current = this.transport;
        PeerMessages<A> currentMessages = this.messages;
        StartBarrier currentBarrier = this.startBarrier;

        this.source.getNetwork().poll();
        this.source.poll();

        NetworkGameStart<A> started = this.source.getStart();

        if (started != null && this.start == null) {
            this.takeStart(started);
        }

        if (current != null) {
            current.poll();
        }

        if (currentMessages != null && currentBarrier != null) {
            currentMessages.poll();
            this.takeDepartures(currentMessages);
            currentBarrier.poll();
        }

        this.createGame();
    }

    /**
     * Ends this machine's departure on a network that failed at the leave or after it: the departure counts as complete.
     */
    private void loseNetwork(@NotNull Exception exception) {
        this.networkLost = true;

        LOGGER.warning("NETWORK GAME: the network failed at or after the leave; the departure ends: {0}", exception.getMessage());
    }

    /**
     * Removes from the messages every participant the session dropped since the previous poll, and every participant that left and did not
     * depart from the messages by its own leave within {@value #DEPARTURE_MILLIS} ms after the session took its departure.
     */
    private void takeDepartures(@NotNull PeerMessages<A> current) {
        NetworkSession session = this.networkSession;
        List<PeerDeparture> departures = session == null ? List.of() : session.getDepartures();
        long now = this.clock.getMillis();

        while (this.takenDepartures < departures.size()) {
            PeerDeparture departure = departures.get(this.takenDepartures);
            LockstepPeer peer = departure.getPeer();

            this.takenDepartures++;

            if (peer == current.getLocalPeer()) {
                continue;
            }

            if (departure.getKind() == DepartureKind.DROPPED) {
                current.removePeer(peer);
            } else {
                this.leavingPeers.put(peer, now);
            }
        }

        Iterator<Map.Entry<LockstepPeer, Long>> leaving = this.leavingPeers.entrySet().iterator();

        while (leaving.hasNext()) {
            Map.Entry<LockstepPeer, Long> entry = leaving.next();

            if (now - entry.getValue() >= DEPARTURE_MILLIS) {
                current.removePeer(entry.getKey());
            }

            if (current.isDeparted(entry.getKey())) {
                leaving.remove();
            }
        }
    }

    /**
     * Starts the game at the host ({@link LobbyHost#start}) and creates this machine's transport, messages and start barrier, and its game,
     * simulation and session if the factory gives the game at once.
     *
     * @param seed the seed of the game's random generator
     * @return the started game
     * @throws IOException              if a message cannot be written
     * @throws IllegalStateException    if this machine joined the room, the game started, or the room is not ready to start
     * @throws IllegalArgumentException if the rules' setup is not of the room's map
     */
    public @NotNull NetworkGameStart<A> start(long seed) throws IOException {
        if (!(this.source instanceof LobbyHost<A> host)) {
            throw Exceptions.newIllegalStateException("Only the host starts the game.");
        }

        NetworkGameStart<A> started = host.start(seed);

        this.takeStart(started);
        this.createGame();

        return started;
    }

    /**
     * Takes a start: creates the factory's transport and the messages on the network's message port with the stages before the first tick.
     */
    private void takeStart(@NotNull NetworkGameStart<A> started) {
        GameNetwork<A> network = this.source.getNetwork();
        NetworkTransport createdTransport = this.factory.createTransport(started, network, this.clock);
        DatagramLink<A> messageLink = this.factory.createMessageLink(network.openPort(GameNetwork.MESSAGE_PORT), started);
        PeerMessages<A> createdMessages = new PeerMessages<>(started.createAuthenticatedLink(messageLink, GameNetwork.MESSAGE_PORT), this.clock,
                                                             started.getRoutes(), started.getLocalPeer());

        this.start     = started;
        this.transport = createdTransport;

        this.messages     = createdMessages;
        this.startBarrier = new StartBarrier(createdMessages, this.clock);
    }

    /**
     * Creates this machine's game once the start was taken and the factory gives the game, until this machine leaves: the factory's simulation
     * and session over the transport, the factory's recorder on the session's simulation and the factory's pacer of the game.
     */
    private void createGame() {
        NetworkGameStart<A> started = this.start;
        NetworkTransport current = this.transport;

        if (started == null || current == null || this.session != null || this.left) {
            return;
        }

        Game created = this.factory.createGame(started, this.games);

        if (created == null) {
            return;
        }

        NetworkSession createdSession = this.factory.createSession(this.factory.createSimulation(created), started, current, this.games.getCommands(),
                                                                   this::notifyDesync, this::notifyDeparture);
        TickRecorder createdRecorder = this.factory.createRecorder(started.createRecordingStart(created));

        createdSession.getSimulation().setRecorder(createdRecorder);

        this.game           = created;
        this.networkSession = createdSession;
        this.session        = SessionFactory.createNetwork(this.work, createdSession, this.games.getCommands(), started.findLocalPlayer(created));
        this.recorder       = createdRecorder;
        this.pacer          = this.factory.createPacer(created);
    }

    /**
     * Runs the game's next tick if the session lets it run. First carries out the work of the network, the source, the transport and the
     * messages ({@link #poll()}).
     *
     * @return {@code true} if a new tick ran, {@code false} before the game is created, after this machine left or while the session holds the tick, such as for a missing turn
     * @throws UncheckedIOException if the network fails
     */
    public boolean runTick() {
        GameSession current = this.session;

        if (current == null || this.left) {
            return false;
        }

        this.pollUnchecked();

        return current.runTick();
    }

    /**
     * Runs the new ticks due after an elapsed time through the pacer ({@link #getPacer()}), each by {@link #runTick()}, as
     * {@link #runDueTicks(long, BooleanSupplier)} does.
     *
     * @param elapsedMilliseconds the time since the last call in milliseconds, a negative time counts as none
     * @return the new ticks that ran
     * @throws UncheckedIOException if the network fails
     */
    public int runDueTicks(long elapsedMilliseconds) {
        return this.runDueTicks(elapsedMilliseconds, this::runTick);
    }

    /**
     * Runs the new ticks due after an elapsed time through the pacer ({@link #getPacer()}). First carries out the work of the network, the
     * source, the transport and the messages; then the pacer runs the ticks its tick rate allows, each through the caller's tick.
     * <p>
     * A tick that cannot run, such as one whose turns are missing, stops the update and keeps its time as the pacer's {@link OwedTimePolicy}
     * says. A tick the session held because this machine runs ahead of the others ({@link SessionStatistics#getHeldTicks()}) also stops the
     * update but uses its time ({@link SimulationPacer#skipTick()}), so the later ticks run one tick duration later and the machines come back
     * in step. The ticks a rollback runs again run within a new tick or {@link #update()} and are not paced. Before the game is created and
     * after this machine left, the call runs no tick.
     *
     * @param elapsedMilliseconds the time since the last call in milliseconds, a negative time counts as none
     * @param tick                runs one new tick of this game by {@link #runTick()} with the caller's work around it: {@code true} if it ran, {@code false} if it could not run and the update stops
     * @return the new ticks that ran
     * @throws UncheckedIOException if the network fails
     */
    public int runDueTicks(long elapsedMilliseconds, @NotNull BooleanSupplier tick) {
        SimulationPacer current = this.pacer;
        NetworkSession currentSession = this.networkSession;

        this.pollUnchecked();

        if (current == null || currentSession == null || this.left) {
            return 0;
        }

        int heldTicks = currentSession.getStatistics().getHeldTicks();
        int ran = current.update(elapsedMilliseconds, tick);

        for (int held = currentSession.getStatistics().getHeldTicks() - heldTicks; held > 0; held--) {
            current.skipTick();
        }

        return ran;
    }

    /**
     * Brings the game up to date without running a new tick ({@link NetworkSession#update}). First carries out the work of the network, the
     * source, the transport and the messages ({@link #poll()}).
     *
     * @return {@code true} if every tick that ran is final ({@link NetworkSession#isSettled()}), {@code false} otherwise, before the game is created or after this machine left
     * @throws UncheckedIOException if the network fails
     */
    public boolean update() {
        NetworkSession current = this.networkSession;

        if (current == null || this.left) {
            return false;
        }

        this.pollUnchecked();

        return current.update() && current.isSettled();
    }

    /**
     * Leaves the game with {@link DepartureReason#LEAVE} ({@link #leave(DepartureReason)}).
     */
    public void leave() {
        this.leave(DepartureReason.LEAVE);
    }

    /**
     * Leaves the game. The other machines take this machine's departure with its reason after its last turns; its messages tell them at once.
     * The polls keep answering them until they acknowledged it ({@link #isFinished()}). Before its game is created the machine leaves through
     * its transport and creates no game. On a network that cannot send the departure, such as a closed one, the machine counts as left at
     * once and its departure as complete. Leaving again or before the start does nothing.
     *
     * @param reason the departure reason, which the other machines take with the departure
     */
    public void leave(@NotNull DepartureReason reason) {
        NetworkTransport current = this.transport;
        NetworkSession currentSession = this.networkSession;
        PeerMessages<A> currentMessages = this.messages;

        if (current == null || currentMessages == null || this.left) {
            return;
        }

        this.left       = true;
        this.leftMillis = this.clock.getMillis();

        try {
            if (currentSession != null) {
                currentSession.leave(reason);
            } else {
                current.leave(reason);
            }
        } catch (UncheckedIOException exception) {
            this.loseNetwork(exception);
        }

        currentMessages.leave();
    }

    /**
     * @return {@code true} if this machine left and every other machine acknowledged it in the transport and the messages, the others dropped this machine, or the network failed at the leave or after it, {@code false} otherwise
     */
    public boolean isDepartureComplete() {
        NetworkTransport current = this.transport;
        PeerMessages<A> currentMessages = this.messages;
        PeerDeparture departure = current == null ? null : current.getLocalDeparture();

        if (current == null || currentMessages == null || !this.left) {
            return false;
        }

        if (this.networkLost) {
            return true;
        }

        boolean acknowledged = current.isDepartureComplete() && currentMessages.isDepartureComplete();

        return acknowledged || departure != null && departure.getKind() == DepartureKind.DROPPED;
    }

    /**
     * @return {@code true} if this machine left and its departure is complete or the departure time ({@value #DEPARTURE_MILLIS} ms on the game's clock) passed, {@code false} otherwise
     */
    public boolean isFinished() {
        return this.left && (this.isDepartureComplete() || this.clock.getMillis() - this.leftMillis >= DEPARTURE_MILLIS);
    }

    /**
     * Leaves the game if this machine has not left yet, then answers the other machines until the departure is complete or
     * {@value #DEPARTURE_MILLIS} ms passed on the game's clock. A network that fails ends it at once. Blocks the calling thread for that time at
     * most.
     */
    public void finish() {
        long deadline = this.clock.getMillis() + DEPARTURE_MILLIS;

        this.leave();

        while (this.left && !this.isDepartureComplete() && this.clock.getMillis() < deadline) {
            this.pollUnchecked();
            LockSupport.parkNanos(POLL_WAIT_NANOS);
        }
    }

    private void notifyDesync(@NotNull SyncMismatch mismatch, int currentTick, int mismatchCount) {
        for (DesyncListener listener : List.copyOf(this.desyncListeners)) {
            listener.onDesync(mismatch, currentTick, mismatchCount);
        }
    }

    private void notifyDeparture(@NotNull PeerDeparture departure, int tick) {
        for (PeerDepartureListener listener : List.copyOf(this.departureListeners)) {
            listener.onDeparture(departure, tick);
        }
    }

    private void pollUnchecked() {
        try {
            this.poll();
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }
    }


    /**
     * Closes the game: the messages (the other machines are told), the source (a guest leaves the room before the start), the other
     * participants of a started game, which the network disconnects ({@link PeerReachability#disconnect}), the network with its ports, and the
     * game's session ({@link GameSession#close()}). A part that cannot be closed or disconnected is logged and ignored; calling it again does
     * nothing.
     */
    @Override
    public void close() {
        if (this.closed) {
            return;
        }

        this.closed = true;

        IgnoreException.execute(
                this::closeMessages,
                this.source::close,
                this::disconnectParticipants,
                this.source.getNetwork()::close,
                this::closeSession
        );
    }

    private void closeMessages() throws IOException {
        PeerMessages<A> current = this.messages;

        if (current != null) {
            current.close();
        }
    }

    /**
     * Disconnects every participant of a started game but the local one: the source leaves the connections to the participants to the game at
     * the start. The start is the game's, or the source's when the game did not take it yet.
     */
    private void disconnectParticipants() {
        NetworkGameStart<A> started = this.start != null ? this.start : this.source.getStart();

        if (started == null) {
            return;
        }

        PeerReachability<A> reachability = this.source.getNetwork().getReachability();

        for (PeerRoute<A> route : started.getRoutes()) {
            if (route.getPeer() != started.getLocalPeer()) {
                reachability.disconnect(route.getAddress());
            }
        }
    }

    private void closeSession() {
        GameSession current = this.session;

        if (current != null) {
            current.close();
        }
    }
}
