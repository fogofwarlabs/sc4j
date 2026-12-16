package org.fogofwarlabs.sc4j.demo;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.beaconlink.api.*;
import org.fogofwarlabs.sc4j.demo.content.DemoContent;
import org.fogofwarlabs.sc4j.demo.game.DemoGames;
import org.fogofwarlabs.sc4j.demo.map.DemoMaps;
import org.fogofwarlabs.sc4j.demo.net.DemoLobby;
import org.fogofwarlabs.sc4j.demo.net.DemoNetworkSettings;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.file.GameFileFormat;
import org.fogofwarlabs.sc4j.engine.file.GameRecording;
import org.fogofwarlabs.sc4j.engine.game.ControllerKind;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.mod.*;
import org.fogofwarlabs.sc4j.engine.mod.task.TaskArguments;
import org.fogofwarlabs.sc4j.engine.mod.task.TaskOutputUtils;
import org.fogofwarlabs.sc4j.engine.mod.task.TickHashLog;
import org.fogofwarlabs.sc4j.engine.net.game.NetworkGame;
import org.fogofwarlabs.sc4j.engine.net.lobby.*;
import org.fogofwarlabs.sc4j.engine.order.IssueOrderCommand;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.NetworkSession;
import org.fogofwarlabs.sc4j.engine.session.SessionKind;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.install.ModFiles;
import org.fogofwarlabs.sc4j.net.LinkConditions;
import org.fogofwarlabs.sc4j.net.NetworkClock;
import org.fogofwarlabs.sc4j.net.discovery.FoundRoom;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;

/**
 * Plays a network game of the demo headless, one machine per runtime ({@code --task} {@value #NAME}), without window, audio and input. The
 * engine's default tasks play the demo's local games and replays ({@link org.fogofwarlabs.sc4j.engine.mod.task.SimulateTask},
 * {@link org.fogofwarlabs.sc4j.engine.mod.task.PlayReplayTask}); this task is the demo's own scenario of two runtimes:
 * <ul>
 *     <li>with {@value #HOST_ARGUMENT} or the runtime's {@code --join}, it plays a network game of two machines on the loopback address: the
 *     host opens a room on any free port and writes its lobby port to the given file, the joiner joins the room at the address
 *     {@code --join} names; each machine's slot is a computer player every machine runs, and the person at each machine sends its first worker
 *     to scout the other start location at tick {@value #NETWORK_ORDER_TICK}, a command that travels with the turns and runs on both
 *     machines at the same tick. Each machine writes the replay in the run's first replay format to {@value #NETWORK_REPLAY_BASE_NAME} with the
 *     format's file name extension in the mod's replay folder ({@link ModRun#writeReplay}, {@link ModFiles#getReplaysDirectory()});</li>
 *     <li>with {@value #BEACON_LINK_HOST_ARGUMENT} or {@value #BEACON_LINK_JOIN_ARGUMENT}, it plays the same network game over Beacon.Link:
 *     both machines open a Beacon.Link session with the nodes of the runtime's command line ({@code --seed host:port}; a node on the loopback
 *     address keeps every socket on it), the host publishes a room, the joiner searches the rooms of the demo until it finds one and joins it;
 *     the lobby and the game go over the overlay's channels.</li>
 * </ul>
 * <p>
 * Its arguments (after {@code --}, read by the engine's {@link TaskArguments}): {@code --map <name>} (default {@value DemoMaps#ASHEN_FORD}),
 * {@code --seed <number>}, {@value #HOST_ARGUMENT} {@code <file>}, {@code --tick-hashes <file>}, which writes the state hash after every tick
 * as one hexadecimal number per line, and {@value #OUTCOME_ARGUMENT} {@code <file>}, which writes the ticks and every player's outcome
 * ({@link TaskOutputUtils}). {@value #ROLLBACK_ARGUMENT} makes a host start a tick-stamped game that allows rollback
 * ({@link SessionRules#TICK_STAMPED_DEFAULTS}), which every machine plays for {@value #ROLLBACK_TICK_COUNT} ticks (the per-tick hashes are
 * those of the confirmed ticks). {@value #JITTER_ARGUMENT} {@code <milliseconds>} adds that much jitter, half of it as latency, and
 * {@value #JITTER_LOSS_PERCENT}% loss to the game link of a network game on the loopback address.
 */
public final class DemoNetworkTask implements HeadlessTask {
    /**
     * The name of the task.
     */
    public static final @NotNull String NAME = "network-game";
    /**
     * The file name of the replay of the last played network game in the mod's replay folder, without the file name extension of the format.
     */
    public static final @NotNull String NETWORK_REPLAY_BASE_NAME = "last-network-game";

    /**
     * The argument that names the map.
     */
    public static final @NotNull String MAP_ARGUMENT = "--map";
    /**
     * The argument that gives the seed.
     */
    public static final @NotNull String SEED_ARGUMENT = "--seed";
    /**
     * The argument that names the file of the per-tick state hashes.
     */
    public static final @NotNull String TICK_HASHES_ARGUMENT = "--tick-hashes";
    /**
     * The argument that names the file of the game's outcome.
     */
    public static final @NotNull String OUTCOME_ARGUMENT = "--outcome";
    /**
     * The argument that hosts a network game and names the file the lobby port is written to.
     */
    public static final @NotNull String HOST_ARGUMENT = "--host";
    /**
     * The argument that hosts a network game over Beacon.Link at the nodes of the runtime's command line.
     */
    public static final @NotNull String BEACON_LINK_HOST_ARGUMENT = "--beaconlink-host";
    /**
     * The argument that joins a network game over Beacon.Link that the nodes of the runtime's command line list.
     */
    public static final @NotNull String BEACON_LINK_JOIN_ARGUMENT = "--beaconlink-join";
    /**
     * The argument that makes a host start a tick-stamped game that allows rollback.
     */
    public static final @NotNull String ROLLBACK_ARGUMENT = "--rollback";
    /**
     * The argument that adds jitter, latency and loss to the game link of a network game on the loopback address.
     */
    public static final @NotNull String JITTER_ARGUMENT = "--jitter";

    /**
     * The share of game datagrams the link of {@value #JITTER_ARGUMENT} loses, in percent.
     */
    public static final int JITTER_LOSS_PERCENT = 5;
    /**
     * The ticks every machine of a tick-stamped network game plays.
     */
    public static final int ROLLBACK_TICK_COUNT = 2000;
    /**
     * The seed of a game without {@value #SEED_ARGUMENT}.
     */
    public static final long DEFAULT_SEED = 1L;
    /**
     * The ticks after which a game without outcome ends.
     */
    public static final int TICK_LIMIT = 100000;
    /**
     * The tick at which the person at each machine of a network game sends a worker to scout.
     */
    public static final int NETWORK_ORDER_TICK = 240;
    /**
     * The time a network game waits for its room, its turns or its departure before it fails.
     */
    public static final long NETWORK_TIMEOUT_MILLIS = 60000L;

    private static final @NotNull Set<@NotNull String> VALUE_OPTIONS = Set.of(MAP_ARGUMENT, SEED_ARGUMENT, TICK_HASHES_ARGUMENT, OUTCOME_ARGUMENT,
                                                                              HOST_ARGUMENT, JITTER_ARGUMENT);
    private static final @NotNull Set<@NotNull String> FLAGS = Set.of(BEACON_LINK_HOST_ARGUMENT, BEACON_LINK_JOIN_ARGUMENT, ROLLBACK_ARGUMENT);

    private static final @NotNull String HOST_NAME = "host";
    private static final @NotNull String JOINER_NAME = "joiner";
    private static final @NotNull String PORT_FILE_SUFFIX = ".part";

    private static final long WAIT_NANOS = TimeUnit.MICROSECONDS.toNanos(200L);
    private static final long SEARCH_PAUSE_NANOS = TimeUnit.MILLISECONDS.toNanos(200L);

    private static final long JITTER_LATENCY_DIVISOR = 2L;
    private static final int NO_JITTER = 0;


    private final @NotNull DemoContent content;
    private final @NotNull DemoMaps maps;
    private final @NotNull Logger logger;

    /**
     * Creates a {@link DemoNetworkTask} instance.
     *
     * @param content the demo's content
     * @param maps    the demo's maps
     * @param logger  the logger of the mod
     */
    public DemoNetworkTask(@NotNull DemoContent content, @NotNull DemoMaps maps, @NotNull Logger logger) {
        this.content = content;
        this.maps    = maps;
        this.logger  = logger;
    }

    /**
     * @return the name of the task on the command line, {@value #NAME}
     */
    @Override
    public @NotNull String getName() {
        return NAME;
    }

    /**
     * Runs the task until it is done.
     * <p>
     * Hosts or joins the network game its arguments and the launch request name, over the loopback address or Beacon.Link.
     *
     * @param run     the mod's run: context, identity, game definition, games, resources, formats and services
     * @param request what the run is asked to start: the game to join
     * @throws ModException if the task refuses its arguments or the launch request, or the game fails
     */
    @Override
    public void run(@NotNull ModRun run, @NotNull LaunchRequest request) throws ModException {
        TaskArguments arguments = TaskArguments.parse(NAME, run.getContext().getArguments(), VALUE_OPTIONS, FLAGS);
        DemoGames games = new DemoGames(run.getGameDefinition(), this.content, this.maps);

        GameFileFormat<?> format = run.findRecordingFormat();

        if (format == null) {
            throw ModException.create("The demo run has no replay format.");
        }

        Path hostFile = arguments.findPath(HOST_ARGUMENT);
        boolean linkHost = arguments.has(BEACON_LINK_HOST_ARGUMENT);
        boolean linkJoin = arguments.has(BEACON_LINK_JOIN_ARGUMENT);
        TickHashLog tickHashes = new TickHashLog();
        Game game;

        if (!linkHost && !linkJoin && hostFile == null && request.getJoin() == null) {
            throw ModException.create("The task {0} hosts ({1}, {2}) or joins (--join, {3}) a network game; none is asked.",
                                      NAME, HOST_ARGUMENT, BEACON_LINK_HOST_ARGUMENT, BEACON_LINK_JOIN_ARGUMENT);
        }

        MapReference map = this.requireMap(arguments.find(MAP_ARGUMENT));
        long seed = arguments.readLong(SEED_ARGUMENT, DEFAULT_SEED);
        boolean rollback = arguments.has(ROLLBACK_ARGUMENT);

        try {
            if (linkHost || linkJoin) {
                game = this.playLinkGame(games, format, run, map, seed, linkHost, rollback, tickHashes);
            } else {
                int jitterMillis = arguments.readInt(JITTER_ARGUMENT, NO_JITTER, NO_JITTER, Integer.MAX_VALUE);

                game = this.playNetworkGame(games, format, run, request.getJoin(), map, seed, hostFile, rollback, jitterMillis, tickHashes);
            }

            TaskOutputUtils.writeTickHashes(arguments.findPath(TICK_HASHES_ARGUMENT), tickHashes.getHashes());
            TaskOutputUtils.writeOutcome(arguments.findPath(OUTCOME_ARGUMENT), game);
        } catch (IOException exception) {
            throw ModException.create(exception, "The demo game failed: {0}", exception.getMessage());
        }
    }

    private @NotNull MapReference requireMap(@Nullable String mapName) throws ModException {
        String name = mapName != null ? mapName : DemoMaps.ASHEN_FORD;

        try {
            return this.maps.requireReference(name);
        } catch (IllegalArgumentException exception) {
            throw ModException.create(exception, "Unknown map {0}.", name);
        }
    }

    /**
     * Plays a network game of two machines on the loopback address: hosts or joins the room, waits until both members have the map and are
     * ready, plays the started game to its end, leaves it and writes the replay.
     */
    private @NotNull Game playNetworkGame(@NotNull DemoGames games, @NotNull GameFileFormat<?> format,
                                          @NotNull ModRun run, @Nullable JoinTarget join,
                                          @NotNull MapReference map, long seed,
                                          @Nullable Path hostFile, boolean rollback, int jitterMillis,
                                          @NotNull TickHashLog tickHashes) throws ModException, IOException {
        DemoNetworkSettings settings = DemoNetworkSettings.ANY_PORTS;
        InetSocketAddress address = join == null ? null : join.findAddress();

        if (jitterMillis > NO_JITTER) {
            settings = settings.withLink(new LinkConditions(jitterMillis / JITTER_LATENCY_DIVISOR, jitterMillis, JITTER_LOSS_PERCENT));
        }

        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(NETWORK_TIMEOUT_MILLIS);
        DemoLobby<InetSocketAddress> lobby;

        if (hostFile == null && address == null) {
            throw ModException.create("The demo joins a network game at an address, not {0}.", join);
        }

        try {
            lobby = hostFile != null ? DemoLobby.host(settings, run.getIdentity(), games, HOST_NAME, DemoLobby.createRoomName(HOST_NAME), map, format,
                                                      NetworkClock.SYSTEM, run.getContext().getWork())
                                     : DemoLobby.join(settings, run.getIdentity(), games, JOINER_NAME, address, format, NetworkClock.SYSTEM,
                                                      run.getContext().getWork());
        } catch (IllegalArgumentException exception) {
            throw ModException.create(exception, "The demo cannot join {0}.", join);
        }

        NetworkGameStart<InetSocketAddress> start;

        try {
            if (hostFile != null) {
                Path partFile = Path.of(hostFile + PORT_FILE_SUFFIX);

                Files.writeString(partFile, Integer.toString(lobby.getNetwork().getLocalAddress().getPort()), StandardCharsets.UTF_8);
                Files.move(partFile, hostFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            }

            start = this.waitForStart(lobby, seed, rollback, deadline);
        } catch (IOException | ModException | RuntimeException exception) {
            lobby.close();

            throw exception;
        }

        return this.playStartedGame(games, run, map, lobby, start, tickHashes);
    }

    /**
     * Plays a network game of two machines over Beacon.Link with the nodes of the runtime's command line: opens the session, hosts a room or
     * searches and joins the first room of the demo, waits until both members have the map, are ready and connected, plays the started game
     * to its end, leaves it and writes the replay.
     */
    private @NotNull Game playLinkGame(@NotNull DemoGames games, @NotNull GameFileFormat<?> format, @NotNull ModRun run,
                                       @NotNull MapReference map, long seed, boolean host, boolean rollback,
                                       @NotNull TickHashLog tickHashes) throws ModException, IOException {
        BeaconLink beaconLink = run.getServices().findBeaconLink();
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(NETWORK_TIMEOUT_MILLIS);

        if (beaconLink == null) {
            throw ModException.create("Beacon.Link is not available in this run: start it with a node (--seed host:port).");
        }

        BeaconLinkSession session;

        try {
            session = beaconLink.open();
        } catch (IllegalArgumentException exception) {
            throw ModException.create(exception, "The demo cannot open a Beacon.Link session: {0}", exception.getMessage());
        }

        DemoLobby<LinkParticipant> lobby;
        NetworkGameStart<LinkParticipant> start;

        try {
            this.waitForRegistration(session, deadline);

            lobby = host ? DemoLobby.host(session, run.getIdentity(), games, HOST_NAME, DemoLobby.createRoomName(HOST_NAME), map,
                                          DemoNetworkSettings.ROOM_CAPACITY, DemoNetworkSettings.DEFAULT_TURN_RATE, "", format, NetworkClock.SYSTEM,
                                          run.getContext().getWork())
                         : DemoLobby.join(session, this.findRoom(session, deadline), run.getIdentity(), games, JOINER_NAME, "", format,
                                          NetworkClock.SYSTEM, run.getContext().getWork());
        } catch (IOException | ModException | RuntimeException exception) {
            session.close();

            throw exception;
        }

        try {
            start = this.waitForStart(lobby, seed, rollback, deadline);
        } catch (IOException | ModException | RuntimeException exception) {
            lobby.close();

            throw exception;
        }

        return this.playStartedGame(games, run, map, lobby, start, tickHashes);
    }

    private void waitForRegistration(@NotNull BeaconLinkSession session, long deadline) throws ModException, IOException {
        while (session.getObservedAddress() == null) {
            session.poll();

            LinkFailure failure = session.getFailure();

            if (failure != null) {
                throw ModException.create("Beacon.Link is not available: {0}", failure.get(Locale.ROOT));
            }

            if (System.nanoTime() > deadline) {
                throw ModException.create("No Beacon.Link node answered in {0} ms.", NETWORK_TIMEOUT_MILLIS);
            }

            LockSupport.parkNanos(WAIT_NANOS);
        }
    }

    /**
     * Searches the rooms of the demo until a search finds one.
     */
    private @NotNull FoundRoom<LinkParticipant> findRoom(@NotNull BeaconLinkSession session, long deadline) throws ModException, IOException {
        while (true) {
            LinkRoomSearch search = session.searchRooms();

            while (!search.isComplete()) {
                session.poll();
                LockSupport.parkNanos(WAIT_NANOS);
            }

            if (!search.getRooms().isEmpty()) {
                return search.getRooms().getFirst();
            }

            if (System.nanoTime() > deadline) {
                throw ModException.create("No Beacon.Link room of the demo was found in {0} ms.", NETWORK_TIMEOUT_MILLIS);
            }

            LockSupport.parkNanos(SEARCH_PAUSE_NANOS);
        }
    }

    /**
     * Reports this machine ready, plays the room's started game to its end, leaves it, writes the replay and closes the room.
     */
    private <A> @NotNull Game playStartedGame(@NotNull DemoGames games, @NotNull ModRun run, @NotNull MapReference map,
                                              @NotNull DemoLobby<A> lobby, @NotNull NetworkGameStart<A> start,
                                              @NotNull TickHashLog tickHashes) throws ModException, IOException {
        try (lobby) {
            NetworkGame<A> network = lobby.getNetworkGame();
            Game game = network.getGame();
            GameSession session = network.getSession();
            NetworkSession networkSession = network.getNetworkSession();
            GameRecording recording = lobby.getRecording();

            if (game == null || session == null || networkSession == null) {
                throw Exceptions.newIllegalStateException("The room's game has not started.");
            }

            lobby.reportReady();
            this.playNetworkTicks(lobby, game, session, networkSession, games, tickHashes);
            network.finish();

            if (recording != null) {
                run.writeReplay(recording, NETWORK_REPLAY_BASE_NAME);
            }

            this.logger.info("DEMO: network game on {0} with seed {1} ended after {2} ticks: {3}", map.getName(), start.getSetup().getSeed(),
                             game.getClock().getTick(), TaskOutputUtils.describeOutcome(game));

            return game;
        }
    }

    /**
     * Polls the room until it started: every member says it is ready once it has the map (a joiner once the room is full), and the host starts
     * the game once the room is full and ready, tick-stamped with {@value #ROLLBACK_ARGUMENT}.
     */
    private <A> @NotNull NetworkGameStart<A> waitForStart(@NotNull DemoLobby<A> room, long seed, boolean rollback, long deadline) throws ModException, IOException {
        GameLobby<A> lobby = room.getLobby();
        boolean readySent = false;

        if (lobby.isHost() && rollback) {
            room.setSessionRules(SessionRules.TICK_STAMPED_DEFAULTS);
        }

        while (true) {
            room.poll();

            NetworkGameStart<A> start = room.getNetworkGame().getStart();
            RoomMember local = lobby.getLocalMember();
            RoomState current = lobby.getRoom();
            int members = current == null ? 0 : current.getMembers().size();

            if (start != null) {
                return start;
            }

            if (lobby.getLobbyState() == LobbyState.REFUSED || lobby.getLobbyState() == LobbyState.CLOSED) {
                LobbyFailure failure = lobby.getFailure();

                throw ModException.create("The network room ended before the start: {0} {1}", lobby.getLobbyState(),
                                          failure == null ? "" : failure.describe(Locale.ROOT));
            }

            if (!readySent && local != null && local.getMapState() == LobbyMapState.PRESENT &&
                (lobby.isHost() || members == DemoNetworkSettings.ROOM_CAPACITY)) {
                lobby.request(RoomChange.ready(true));
                readySent = true;
            }

            if (lobby.isHost() && members == DemoNetworkSettings.ROOM_CAPACITY && room.isReadyToStart()) {
                return room.start(ControllerKind.COMPUTER, seed);
            }

            if (System.nanoTime() > deadline) {
                throw ModException.create("The network room did not start in {0} ms.", NETWORK_TIMEOUT_MILLIS);
            }

            LockSupport.parkNanos(WAIT_NANOS);
        }
    }

    /**
     * Plays a network game once every machine is ready ({@link DemoLobby#runTick()}): a turn-based game until it is decided or reaches
     * {@value #TICK_LIMIT} ticks, a tick-stamped game for {@value #ROLLBACK_TICK_COUNT} ticks, then waits until every tick that ran is final.
     * The hashes are those after each tick's latest run, its final run once the session settled. The person's order goes out once the game
     * reached {@value #NETWORK_ORDER_TICK}.
     */
    private void playNetworkTicks(@NotNull DemoLobby<?> lobby, @NotNull Game game, @NotNull GameSession session,
                                  @NotNull NetworkSession networkSession, @NotNull DemoGames games,
                                  @NotNull TickHashLog tickHashes) throws ModException {
        Simulation simulation = networkSession.getSimulation();
        boolean tickStamped = networkSession.getRules().getKind() == SessionKind.TICK_STAMPED;
        int tickLimit = tickStamped ? ROLLBACK_TICK_COUNT : TICK_LIMIT;
        long waitStart = System.nanoTime();
        boolean ordered = false;

        simulation.addTickListener(tickHashes);

        while (simulation.getTick() < tickLimit && (tickStamped || !game.getOutcome().isGameOver())) {
            if (!ordered && simulation.getTick() >= NETWORK_ORDER_TICK) {
                this.sendScout(game, session, games);
                ordered = true;
            }

            if (lobby.runTick()) {
                waitStart = System.nanoTime();
            } else {
                this.waitForNetwork(waitStart, simulation.getTick());
            }
        }

        while (!lobby.getNetworkGame().update()) {
            this.waitForNetwork(waitStart, simulation.getTick());
        }

        this.logger.info("DEMO: network game: {0}.", networkSession.getStatistics());
    }

    private void waitForNetwork(long waitStart, int tick) throws ModException {
        if (System.nanoTime() - waitStart > TimeUnit.MILLISECONDS.toNanos(NETWORK_TIMEOUT_MILLIS)) {
            throw ModException.create("The network game waited too long for an input at tick {0}.", tick);
        }

        LockSupport.parkNanos(WAIT_NANOS);
    }

    /**
     * Submits the person's order to send its first worker to the other start location, a command of the next turn.
     */
    private void sendScout(@NotNull Game game, @NotNull GameSession session, @NotNull DemoGames games) {
        Player player = session.getLocalPlayer();
        CommandSink sink = session.getCommandSink();
        IssueOrderCommand command = player == null ? null : games.createScoutOrder(game, player);

        if (player != null && sink != null && command != null) {
            sink.submit(player, this.content.getOrders().getOrderCommand(), command);
        }
    }
}
