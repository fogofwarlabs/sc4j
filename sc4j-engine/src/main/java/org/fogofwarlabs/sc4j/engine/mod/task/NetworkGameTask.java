package org.fogofwarlabs.sc4j.engine.mod.task;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.beaconlink.api.*;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.file.GameRecording;
import org.fogofwarlabs.sc4j.engine.game.ControllerKind;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSource;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.StartLocation;
import org.fogofwarlabs.sc4j.engine.math.IntegerMathUtils;
import org.fogofwarlabs.sc4j.engine.mod.*;
import org.fogofwarlabs.sc4j.engine.mod.room.ModRoomRules;
import org.fogofwarlabs.sc4j.engine.net.game.NetworkGame;
import org.fogofwarlabs.sc4j.engine.net.lobby.GameLobby;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomState;
import org.fogofwarlabs.sc4j.engine.net.room.NetworkGameSettings;
import org.fogofwarlabs.sc4j.engine.net.room.RoomSession;
import org.fogofwarlabs.sc4j.engine.net.room.RoomSessionFactory;
import org.fogofwarlabs.sc4j.engine.order.IssueOrderCommand;
import org.fogofwarlabs.sc4j.engine.order.IssueOrderCommandType;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rules.StandardCommands;
import org.fogofwarlabs.sc4j.engine.rules.StandardOrders;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.NetworkSession;
import org.fogofwarlabs.sc4j.engine.session.SessionKind;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.net.LinkConditions;
import org.fogofwarlabs.sc4j.net.NetworkClock;
import org.fogofwarlabs.sc4j.net.discovery.FoundRoom;
import org.fogofwarlabs.sc4j.net.discovery.RoomJoin;
import org.fogofwarlabs.sc4j.net.udp.LanNetwork;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Plays one machine of a network game of two machines headless ({@value #NAME}), one runtime per machine: the host opens a room of the mod's map
 * (the mod's room rules, {@link ModGames#createRoomRules}), the guest joins it, and both play the mod's game of computer players in every playing
 * slot as the engine's {@link NetworkGame} of a {@link RoomSession} until the game is decided or reaches the tick count. The local player of
 * each machine orders its first unit that moves to the start location farthest from it at tick {@value #ORDER_TICK}, a command that travels
 * with the turns and runs on both machines at the same tick. Each machine writes the replay in the mod's first replay format to
 * {@value #REPLAY_BASE_NAME} with the format's file name extension in the mod's replay folder ({@link ModRun#writeReplay}).
 * <p>
 * The machines meet in one of two ways:
 * <ul>
 *     <li>{@value #HOST_OPTION} or the runtime's {@code --join}: the host opens the room on the loopback address at any free port and writes the
 *     port to the given file; the guest joins the room at the address {@code --join} names.</li>
 *     <li>{@value #BEACON_LINK_HOST_FLAG} or {@value #BEACON_LINK_JOIN_FLAG}: both machines open a session of the run's Beacon.Link at the nodes of
 *     the runtime's command line ({@code --seed host:port}), the host publishes the room, and the guest joins the first public room of the task's
 *     name it can join that a search finds.</li>
 * </ul>
 * Its arguments:
 * {@snippet lang = "text":
 * --map <name>           the map (default: the mod's first map), with at least two playing slots
 * --seed <number>        the seed of the game's random generator (default 1)
 * --ticks <number>       the most ticks to run (default or 0: 100000 for a turn-based game, 2000 for a tick-stamped one)
 * --host <file>          hosts the game on the loopback address and writes the lobby port to the file
 * --beaconlink-host      hosts the game over Beacon.Link
 * --beaconlink-join      joins a game over Beacon.Link
 * --rollback             the host starts the tick-stamped session that allows rollback instead of the turn-based one
 * --jitter <ms>          adds that much jitter, half of it as latency, and some loss to this machine's game and message links
 * --tick-hashes <file>   writes the shared state hash after every tick, one hexadecimal number per line
 * --outcome <file>       writes the ticks and every player's outcome
 *}
 * The host's map, seed and session rules make the game. A tick-stamped game runs to the tick count whatever its outcome, and its per-tick hashes
 * are those of its final ticks. Both machines of a game write the same files and replays.
 */
public final class NetworkGameTask implements HeadlessTask {
    /**
     * The name of the task.
     */
    public static final @NotNull String NAME = "network-game";
    /**
     * The file name of the replay of the last network game in the mod's replay folder, without the file name extension of the format.
     */
    public static final @NotNull String REPLAY_BASE_NAME = "last-network-game";

    /**
     * The option that names the map.
     */
    public static final @NotNull String MAP_OPTION = "--map";
    /**
     * The option that gives the seed.
     */
    public static final @NotNull String SEED_OPTION = "--seed";
    /**
     * The option that gives the most ticks to run.
     */
    public static final @NotNull String TICKS_OPTION = "--ticks";
    /**
     * The option that hosts the game on the loopback address and names the file the lobby port is written to.
     */
    public static final @NotNull String HOST_OPTION = "--host";
    /**
     * The option that adds jitter, latency and loss to this machine's game and message links, in milliseconds of jitter.
     */
    public static final @NotNull String JITTER_OPTION = "--jitter";
    /**
     * The option that names the file of the per-tick state hashes.
     */
    public static final @NotNull String TICK_HASHES_OPTION = "--tick-hashes";
    /**
     * The option that names the file of the game's outcome.
     */
    public static final @NotNull String OUTCOME_OPTION = "--outcome";
    /**
     * The flag that hosts the game over Beacon.Link.
     */
    public static final @NotNull String BEACON_LINK_HOST_FLAG = "--beaconlink-host";
    /**
     * The flag that joins a game over Beacon.Link.
     */
    public static final @NotNull String BEACON_LINK_JOIN_FLAG = "--beaconlink-join";
    /**
     * The flag that makes the host start the tick-stamped session that allows rollback.
     */
    public static final @NotNull String ROLLBACK_FLAG = "--rollback";

    /**
     * The seed of a game without {@value #SEED_OPTION}.
     */
    public static final long DEFAULT_SEED = 1L;
    /**
     * The most ticks a turn-based game runs without {@value #TICKS_OPTION}.
     */
    public static final int DEFAULT_TICK_LIMIT = 100000;
    /**
     * The ticks a tick-stamped game runs without {@value #TICKS_OPTION}.
     */
    public static final int DEFAULT_ROLLBACK_TICKS = 2000;
    /**
     * The value of {@value #TICKS_OPTION} that runs the default ticks of the game's session.
     */
    public static final int DEFAULT_TICKS = 0;
    /**
     * The tick at which the local player of each machine orders its unit.
     */
    public static final int ORDER_TICK = 240;
    /**
     * The share of datagrams the links of {@value #JITTER_OPTION} lose, in percent.
     */
    public static final int JITTER_LOSS_PERCENT = 5;
    /**
     * The time in milliseconds a machine waits for Beacon.Link, its room, its turns or its final ticks before the task fails.
     */
    public static final long TIMEOUT_MILLIS = 60000L;

    private static final @NotNull Set<@NotNull String> VALUE_OPTIONS = Set.of(MAP_OPTION, SEED_OPTION, TICKS_OPTION, HOST_OPTION, JITTER_OPTION,
                                                                              TICK_HASHES_OPTION, OUTCOME_OPTION);
    private static final @NotNull Set<@NotNull String> FLAGS = Set.of(BEACON_LINK_HOST_FLAG, BEACON_LINK_JOIN_FLAG, ROLLBACK_FLAG);

    private static final @NotNull String HOST_NAME = "host";
    private static final @NotNull String GUEST_NAME = "guest";
    private static final @NotNull String ROOM_NAME = "network-game";
    private static final @NotNull String NO_PASSWORD = "";
    private static final @NotNull String PORT_FILE_SUFFIX = ".part";
    private static final int ANY_PORT = 0;
    private static final int NO_JITTER = 0;
    private static final long JITTER_LATENCY_DIVISOR = 2L;
    private static final long SEARCH_PAUSE_NANOS = TimeUnit.MILLISECONDS.toNanos(200L);

    /**
     * Creates the order of a player to move its first unit that moves, in pool order, to the start location farthest from the unit.
     *
     * @param game    the game
     * @param player  the player
     * @param command the order command of the game's command stream
     * @return the order, or {@code null} if the game has no standard move order, no map with start locations or the player no unit that moves
     */
    private static @Nullable IssueOrderCommand createMoveOrder(@NotNull Game game, @NotNull Player player, @NotNull IssueOrderCommandType command) {
        StandardOrders orders = StandardOrders.find(game.getContentDefinition());
        MapModel map = game.findMap();

        if (orders == null || map == null) {
            return null;
        }

        TypeTable<UnitType> unitTypes = game.getContent().getTable(UnitType.KIND);
        EntityPool<Unit> units = game.getPool(Unit.KIND);

        for (Unit unit = units.getFirstUsed(); unit != null; unit = units.getNextUsed(unit)) {
            UnitType type = unit.getType();

            if (unit.getOwner() != player || type == null || unitTypes.get(UnitProperties.MOTION_PROFILE, type) == null) {
                continue;
            }

            StartLocation target = findFarthestStartLocation(map, unit);

            return target == null ? null : command.create(game, unit, orders.getMove(), OrderTarget.ofPoint(target.getX(), target.getY()), false);
        }

        return null;
    }

    private static @Nullable StartLocation findFarthestStartLocation(@NotNull MapModel map, @NotNull Unit unit) {
        StartLocation farthest = null;
        long farthestDistance = -1L;

        for (StartLocation location : map.getStartLocations()) {
            long distance = IntegerMathUtils.getSquaredDistance(location.getX(), location.getY(), unit.getPositionX(), unit.getPositionY());

            if (distance > farthestDistance) {
                farthest         = location;
                farthestDistance = distance;
            }
        }

        return farthest;
    }

    private static void writePort(@NotNull Path file, int port) throws IOException {
        Path partFile = Path.of(file + PORT_FILE_SUFFIX);

        Files.writeString(partFile, Integer.toString(port), StandardCharsets.UTF_8);
        Files.move(partFile, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    private static void waitForRegistration(@NotNull BeaconLinkSession session, @NotNull TaskDeadline deadline) throws ModException, IOException {
        while (session.getObservedAddress() == null) {
            session.poll();

            LinkFailure failure = session.getFailure();

            if (failure != null) {
                throw ModException.create("The task {0} finds no Beacon.Link: {1}", NAME, failure.get(Locale.ROOT));
            }

            deadline.waitBriefly("a Beacon.Link node");
        }
    }

    /**
     * Searches the rooms of the run's mod, pausing {@link #SEARCH_PAUSE_NANOS} between searches, until a search finds a public room of the task's
     * name that this machine can join.
     */
    private static @NotNull FoundRoom<LinkParticipant> findRoom(@NotNull BeaconLinkSession session,
                                                                @NotNull TaskDeadline deadline) throws ModException, IOException {
        while (true) {
            LinkRoomSearch search = session.searchRooms();

            while (!search.isComplete()) {
                session.poll();
                deadline.waitBriefly("a Beacon.Link room search");
            }

            for (FoundRoom<LinkParticipant> room : search.getRooms()) {
                if (room.isJoinable() && !room.isPrivate() && room.getDescription().getRoomName().equals(ROOM_NAME)) {
                    return room;
                }
            }

            deadline.waitBriefly("a Beacon.Link room", SEARCH_PAUSE_NANOS);
        }
    }


    /**
     * Creates a {@link NetworkGameTask} instance.
     */
    public NetworkGameTask() {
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
     * Hosts or joins the network game its arguments and the launch request name, plays it and writes the files its arguments name.
     *
     * @param run     the mod's run: context, identity, game definition, games, resources, formats and services
     * @param request what the run is asked to start: the game to join
     * @throws ModException if the task refuses its arguments or the launch request, the run has no Beacon.Link it needs, or the game fails
     */
    @Override
    public void run(@NotNull ModRun run, @NotNull LaunchRequest request) throws ModException {
        TaskArguments arguments = TaskArguments.parse(NAME, run.getContext().getArguments(), VALUE_OPTIONS, FLAGS);
        ModGames games = run.requireGames();
        MapReference map = TaskOutputUtils.requireMap(NAME, games, arguments.find(MAP_OPTION));
        long seed = arguments.readLong(SEED_OPTION, DEFAULT_SEED);
        boolean rollback = arguments.has(ROLLBACK_FLAG);
        int ticks = arguments.readInt(TICKS_OPTION, DEFAULT_TICKS, DEFAULT_TICKS, Integer.MAX_VALUE);
        int jitterMillis = arguments.readInt(JITTER_OPTION, NO_JITTER, NO_JITTER, Integer.MAX_VALUE);

        Path hostFile = arguments.findPath(HOST_OPTION);
        boolean linkHost = arguments.has(BEACON_LINK_HOST_FLAG);
        boolean linkJoin = arguments.has(BEACON_LINK_JOIN_FLAG);
        JoinTarget join = request.getJoin();
        int ways = (hostFile != null ? 1 : 0) + (linkHost ? 1 : 0) + (linkJoin ? 1 : 0) + (join != null ? 1 : 0);

        if (ways != 1) {
            throw ModException.create("The task {0} hosts ({1}, {2}) or joins (--join, {3}) one network game.", NAME,
                                      HOST_OPTION, BEACON_LINK_HOST_FLAG, BEACON_LINK_JOIN_FLAG);
        }

        NetworkGameSettings settings = new NetworkGameSettings(run.getGameDefinition().getTickRate());

        if (jitterMillis > NO_JITTER) {
            settings = settings.withLinkConditions(new LinkConditions(jitterMillis / JITTER_LATENCY_DIVISOR, jitterMillis, JITTER_LOSS_PERCENT));
        }

        ModRoomRules roomRules = games.createRoomRules(settings);
        SessionRules sessionRules = rollback ? SessionRules.TICK_STAMPED_DEFAULTS : settings.createTurnBasedRules(settings.getDefaultTurnRate());
        RoomSessionFactory factory = new RoomSessionFactory(run.getContext().getWork(), NetworkClock.SYSTEM, run.getIdentity(), games, settings,
                                                            run.findRecordingFormat());
        TaskDeadline deadline = new TaskDeadline(NAME, TIMEOUT_MILLIS);
        TickHashLog tickHashes = new TickHashLog();

        roomRules.setMemberKind(ControllerKind.COMPUTER);

        try {
            RoomState room = hostFile != null || linkHost ? NetworkTaskUtils.createRoom(NAME, roomRules, map, sessionRules) : null;
            RoomSession<?> session;

            if (hostFile != null && room != null) {
                session = this.hostLan(factory, roomRules, room, hostFile);
            } else if (join != null) {
                session = this.joinLan(factory, join);
            } else {
                session = this.openLinkRoom(run, factory, roomRules, room, deadline);
            }

            Game game = this.play(run, games, session, seed, ticks, tickHashes, deadline);

            TaskOutputUtils.writeTickHashes(arguments.findPath(TICK_HASHES_OPTION), tickHashes.getHashes());
            TaskOutputUtils.writeOutcome(arguments.findPath(OUTCOME_OPTION), game);

            run.getContext().getLogger().info("TASK {0}: {1} with seed {2} ended after {3} ticks: {4}", NAME, map.getName(), seed,
                                              game.getClock().getTick(), TaskOutputUtils.describeOutcome(game));
        } catch (IOException | UncheckedIOException | IllegalArgumentException | IllegalStateException exception) {
            throw ModException.create(exception, "The task {0} failed: {1}", NAME, exception.getMessage());
        }
    }

    /**
     * Hosts the room on a network on the loopback address at any free port and writes the port to a file.
     */
    private @NotNull RoomSession<InetSocketAddress> hostLan(@NotNull RoomSessionFactory factory, @NotNull ModRoomRules rules,
                                                            @NotNull RoomState room, @NotNull Path portFile) throws IOException {
        LanNetwork network = LanNetwork.open(new InetSocketAddress(InetAddress.getLoopbackAddress(), ANY_PORT));
        RoomSession<InetSocketAddress> session = factory.host(network, rules, room, HOST_NAME, NO_PASSWORD, null, ROOM_NAME);

        try {
            writePort(portFile, network.getLocalAddress().getPort());
        } catch (IOException | RuntimeException exception) {
            session.close();

            throw exception;
        }

        return session;
    }

    /**
     * Joins the room at the address of the join target from a network on the loopback address.
     */
    private @NotNull RoomSession<InetSocketAddress> joinLan(@NotNull RoomSessionFactory factory, @NotNull JoinTarget join) throws ModException,
                                                                                                                                  IOException {
        InetSocketAddress address = join.findAddress();

        if (address == null) {
            throw ModException.create("The task {0} joins a network game at an address, not {1}.", NAME, join);
        }

        LanNetwork network = LanNetwork.open(new InetSocketAddress(InetAddress.getLoopbackAddress(), ANY_PORT));

        return factory.join(network, RoomJoin.direct(address, NO_PASSWORD), GUEST_NAME);
    }

    /**
     * Opens a session of the run's Beacon.Link, waits until a node registers it, and hosts the given room there or, without one, joins the room
     * {@link #findRoom} finds.
     */
    private @NotNull RoomSession<LinkParticipant> openLinkRoom(@NotNull ModRun run, @NotNull RoomSessionFactory factory,
                                                               @NotNull ModRoomRules rules, @Nullable RoomState room,
                                                               @NotNull TaskDeadline deadline) throws ModException, IOException {
        BeaconLink beaconLink = run.getServices().findBeaconLink();

        if (beaconLink == null) {
            throw ModException.create("The task {0} has no Beacon.Link in this run: start it with a node (--seed host:port).", NAME);
        }

        LinkNetwork network = new LinkNetwork(beaconLink.open());
        LinkRoomDirectory directory = new LinkRoomDirectory(network);
        RoomJoin<LinkParticipant> join;

        try {
            waitForRegistration(network.getSession(), deadline);

            if (room != null) {
                return factory.host(network, rules, room, HOST_NAME, NO_PASSWORD, directory, ROOM_NAME);
            }

            join = directory.join(findRoom(network.getSession(), deadline), NO_PASSWORD);
        } catch (ModException | IOException | RuntimeException exception) {
            network.close();

            throw exception;
        }

        return factory.join(network, join, GUEST_NAME);
    }

    /**
     * Plays the room's game on this machine: waits until it started, reports this machine ready, runs its ticks with the local player's order,
     * waits until every tick that ran is final, leaves it, writes the replay and closes the room.
     *
     * @return the played game
     */
    private <A> @NotNull Game play(@NotNull ModRun run, @NotNull GameSource games, @NotNull RoomSession<A> room, long seed, int ticks,
                                   @NotNull TickHashLog tickHashes, @NotNull TaskDeadline deadline) throws ModException, IOException {
        try (room) {
            NetworkGame<A> network = room.getNetworkGame();

            this.waitForStart(room, seed, deadline);

            Game game = network.getGame();
            GameSession session = network.getSession();
            NetworkSession networkSession = network.getNetworkSession();

            if (game == null || session == null || networkSession == null) {
                throw Exceptions.newIllegalStateException("The room's game has not started.");
            }

            Simulation simulation = networkSession.getSimulation();
            boolean tickStamped = networkSession.getRules().getKind() == SessionKind.TICK_STAMPED;
            int tickLimit = ticks != DEFAULT_TICKS ? ticks : tickStamped ? DEFAULT_ROLLBACK_TICKS : DEFAULT_TICK_LIMIT;
            boolean ordered = false;

            simulation.addTickListener(tickHashes);
            room.reportReady();
            deadline.restart();

            while (simulation.getTick() < tickLimit && (tickStamped || !game.getOutcome().isGameOver())) {
                if (!ordered && simulation.getTick() >= ORDER_TICK) {
                    this.submitMoveOrder(game, session, games);

                    ordered = true;
                }

                if (room.runTick()) {
                    deadline.restart();
                } else {
                    deadline.waitBriefly("the inputs of tick " + simulation.getTick());
                }
            }

            deadline.restart();

            while (!network.update()) {
                deadline.waitBriefly("every tick to be final");
            }

            network.finish();

            GameRecording recording = room.getRecording();

            if (recording != null) {
                run.writeReplay(recording, REPLAY_BASE_NAME);
            }

            run.getContext().getLogger().info("TASK {0}: {1}", NAME, networkSession.getStatistics());

            return game;
        }
    }

    /**
     * Polls the room until its game started: every member requests it is ready once it has the map and the room is full, and the host starts
     * the game once the room is ready.
     */
    private <A> void waitForStart(@NotNull RoomSession<A> room, long seed, @NotNull TaskDeadline deadline) throws ModException, IOException {
        GameLobby<A> lobby = room.getLobby();

        while (!room.getNetworkGame().isStarted()) {
            room.poll();
            NetworkTaskUtils.checkLobby(NAME, lobby);
            NetworkTaskUtils.requestReady(lobby);

            RoomState state = lobby.getRoom();

            if (state != null && state.getMembers().size() == NetworkTaskUtils.MEMBER_COUNT && room.isReadyToStart()) {
                room.start(seed);
            } else {
                deadline.waitBriefly("the start of the room's game");
            }
        }
    }

    /**
     * Submits the local player's order to move its first unit that moves to the start location farthest from it, a command of the next turn.
     */
    private void submitMoveOrder(@NotNull Game game, @NotNull GameSession session, @NotNull GameSource games) {
        Player player = session.getLocalPlayer();
        CommandSink sink = session.getCommandSink();

        if (player == null || sink == null || !(games.getCommands().find(StandardCommands.ORDER_ID) instanceof IssueOrderCommandType command)) {
            return;
        }

        IssueOrderCommand order = createMoveOrder(game, player, command);

        if (order != null) {
            sink.submit(player, command, order);
        }
    }
}
