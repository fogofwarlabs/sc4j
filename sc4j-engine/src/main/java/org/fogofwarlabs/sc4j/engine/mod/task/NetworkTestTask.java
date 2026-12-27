package org.fogofwarlabs.sc4j.engine.mod.task;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.game.ControllerKind;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.lockstep.TurnSchedule;
import org.fogofwarlabs.sc4j.engine.mod.*;
import org.fogofwarlabs.sc4j.engine.mod.room.ModRoomRules;
import org.fogofwarlabs.sc4j.engine.net.game.NetworkGame;
import org.fogofwarlabs.sc4j.engine.net.lobby.LobbyGuest;
import org.fogofwarlabs.sc4j.engine.net.lobby.LobbyHost;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomState;
import org.fogofwarlabs.sc4j.engine.net.room.NetworkGameSettings;
import org.fogofwarlabs.sc4j.engine.net.room.RoomSession;
import org.fogofwarlabs.sc4j.engine.net.room.RoomSessionFactory;
import org.fogofwarlabs.sc4j.engine.profile.Profile;
import org.fogofwarlabs.sc4j.engine.profile.SessionProfile;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.NetworkSession;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.net.GameNetwork;
import org.fogofwarlabs.sc4j.net.NetworkClock;
import org.fogofwarlabs.sc4j.net.discovery.RoomJoin;
import org.fogofwarlabs.sc4j.net.udp.LanNetwork;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.Set;
import java.util.concurrent.locks.LockSupport;

/**
 * Plays a network game of two machines in one process headless ({@value #NAME}) and checks that both run the same game: a host machine opens a
 * room of the mod's map on its network ({@link LobbyHost}), a guest machine joins it over its own network ({@link LobbyGuest}), both start the
 * mod's game of computer players in every playing slot (the mod's room rules, {@link ModGames#createRoomRules}) as the engine's
 * {@link NetworkGame} of a {@link RoomSession}, report they are ready and run the same ticks, and the shared state hashes of every tick must be
 * equal on both. The game runs over the engine's lobby, network game and lockstep transport. Each machine measures its session in a profile of
 * its own ({@link SessionProfile}), which logs a report of each report interval ({@link Profile#DEFAULT_REPORT_INTERVAL}) and one of the whole
 * session after the leave. By default the machines are two {@link LanNetwork}s on the loopback address; {@link #play} runs the same test on any
 * {@link GameNetwork}. Its arguments:
 * {@snippet lang = "text":
 * --map <name>           the map (default: the mod's first map), with at least two playing slots
 * --seed <number>        the seed of the game's random generator (default 1)
 * --ticks <number>       the ticks to run (default 1000)
 * --rollback             plays the tick-stamped session that allows rollback instead of the turn-based one
 * --tick-hashes <file>   writes the host's shared state hash after every tick, one hexadecimal number per line
 *}
 */
public final class NetworkTestTask implements HeadlessTask {
    /**
     * The name of the task.
     */
    public static final @NotNull String NAME = "network-test";

    /**
     * The option that names the map.
     */
    public static final @NotNull String MAP_OPTION = "--map";
    /**
     * The option that gives the seed.
     */
    public static final @NotNull String SEED_OPTION = "--seed";
    /**
     * The option that gives the ticks to run.
     */
    public static final @NotNull String TICKS_OPTION = "--ticks";
    /**
     * The flag that plays the tick-stamped session that allows rollback.
     */
    public static final @NotNull String ROLLBACK_FLAG = "--rollback";
    /**
     * The option that names the file of the host's per-tick shared state hashes.
     */
    public static final @NotNull String TICK_HASHES_OPTION = "--tick-hashes";

    /**
     * The seed of a game without {@value #SEED_OPTION}.
     */
    public static final long DEFAULT_SEED = 1L;
    /**
     * The ticks a game without {@value #TICKS_OPTION} runs.
     */
    public static final int DEFAULT_TICKS = 1000;

    /**
     * The ticks of a turn of the turn-based session.
     */
    public static final int TICKS_PER_TURN = 2;
    /**
     * The local turns the turn-based session keeps in transit, its latency in turn steps.
     */
    public static final int LATENCY_TURNS = 2;

    /**
     * The time in milliseconds the machines wait for the room, the start, the inputs of a tick or the final ticks before the test fails.
     */
    public static final long TIMEOUT_MILLIS = 60000L;

    private static final @NotNull Set<@NotNull String> VALUE_OPTIONS = Set.of(MAP_OPTION, SEED_OPTION, TICKS_OPTION, TICK_HASHES_OPTION);

    private static final @NotNull String HOST_NAME = "host";
    private static final @NotNull String GUEST_NAME = "guest";
    private static final @NotNull String NO_PASSWORD = "";
    private static final int ANY_PORT = 0;

    /**
     * Runs one machine of the game: its started room, reported ready on creation, with the shared state hash after each tick's latest run,
     * measured in a profile of its own ({@link SessionProfile}) whose frame is one run or poll of the machine.
     *
     * @param <A> the type of the network's addresses
     */
    private static final class Machine<A> {
        private final @NotNull RoomSession<A> room;
        private final @NotNull NetworkSession session;

        private final @NotNull TickHashLog tickHashes;
        private final @NotNull SessionProfile profile;

        private Machine(@NotNull RoomSession<A> room, @NotNull String name) {
            NetworkSession started = room.getNetworkGame().getNetworkSession();
            GameSession playing = room.getNetworkGame().getSession();

            if (started == null || playing == null) {
                throw Exceptions.newIllegalStateException("The network game has not started.");
            }

            this.room    = room;
            this.session = started;

            this.tickHashes = new TickHashLog();
            this.profile    = new SessionProfile(new Profile(NAME + " " + name, Profile.DEFAULT_REPORT_INTERVAL), null);

            this.session.getSimulation().addTickListener(this.tickHashes);
            this.profile.start(playing, null);
            this.room.reportReady();
        }

        private int getTick() {
            return this.session.getSimulation().getTick();
        }

        /**
         * Runs the next tick while the machine is below the ticks to run, else only answers the other machine.
         *
         * @param ticks the ticks to run
         * @return {@code true} if the machine ran a tick, {@code false} otherwise
         * @throws IOException if the network fails
         */
        private boolean runTick(int ticks) throws IOException {
            Profile measured = this.profile.getProfile();

            measured.beginFrame();

            try {
                if (this.getTick() < ticks) {
                    return this.profile.getPacerProfile().runTick(this.room::runTick);
                }

                this.room.poll();

                return false;
            } finally {
                measured.endFrame();
            }
        }
    }

    /**
     * Plays the test on two networks of any kind: the host's room opens on its network, the guest joins it at the host's address.
     *
     * @param <A>          the type of the networks' addresses
     * @param run          the mod's run, with its games
     * @param hostNetwork  the network of the host machine, which the test closes
     * @param guestNetwork the network of the guest machine, which the test closes
     * @param hostAddress  the address of the host's network as the guest reaches it
     * @param map          the map, one of the mod's, with at least two playing slots
     * @param seed         the seed of the game's random generator
     * @param ticks        the ticks to run
     * @param rules        the rules of the network session
     * @param clock        the clock of the lobbies, the transports' resends and timeouts and the departures
     * @return the host's shared state hash after every tick, equal to the guest's
     * @throws ModException if the mod registered no games, the map has fewer than two playing slots, a wait times out, the network fails, or the state hashes differ
     */
    public static <A> @NotNull List<@NotNull Long> play(@NotNull ModRun run,
                                                        @NotNull GameNetwork<A> hostNetwork, @NotNull GameNetwork<A> guestNetwork,
                                                        @NotNull A hostAddress, @NotNull MapReference map, long seed, int ticks,
                                                        @NotNull SessionRules rules, @NotNull NetworkClock clock) throws ModException {
        ModGames games = run.requireGames();
        NetworkGameSettings settings = new NetworkGameSettings(run.getGameDefinition().getTickRate());
        ModRoomRules roomRules = games.createRoomRules(settings);
        RoomSessionFactory factory = new RoomSessionFactory(run.getContext().getWork(), clock, run.getIdentity(), games, settings, null);

        RoomSession<A> host = null;
        RoomSession<A> guest = null;

        try {
            RoomState room = NetworkTaskUtils.createRoom(NAME, roomRules, map, rules);

            roomRules.setMemberKind(ControllerKind.COMPUTER);

            host  = factory.host(hostNetwork, roomRules, room, HOST_NAME, NO_PASSWORD, null, HOST_NAME);
            guest = factory.join(guestNetwork, RoomJoin.direct(hostAddress, NO_PASSWORD), GUEST_NAME);

            startGame(host, guest, seed);

            Machine<A> hostMachine = new Machine<>(host, HOST_NAME);
            Machine<A> guestMachine = new Machine<>(guest, GUEST_NAME);

            runTicks(hostMachine, guestMachine, ticks);
            leave(hostMachine, guestMachine);

            hostMachine.profile.end();
            guestMachine.profile.end();

            compareHashes(hostMachine, guestMachine);

            return List.copyOf(hostMachine.tickHashes.getHashes());
        } catch (IOException exception) {
            throw ModException.create(exception, "The network of the task {0} failed: {1}", NAME, exception.getMessage());
        } finally {
            RoomSession<A> joined = guest;
            RoomSession<A> hosted = host;

            IgnoreException.execute(
                    () -> closeRoom(joined),
                    () -> closeRoom(hosted),
                    guestNetwork::close,
                    hostNetwork::close
            );
        }
    }

    private static <A> void closeRoom(@Nullable RoomSession<A> room) {
        if (room != null) {
            room.close();
        }
    }

    /**
     * Polls both machines until both members have the map and are ready, starts the game at the host, then polls both until the start reached
     * the guest.
     *
     * @param host  the host's room
     * @param guest the guest's room
     * @param seed  the seed of the game's random generator
     * @throws ModException if the room ends before the start or a wait times out
     * @throws IOException  if the network fails
     */
    private static <A> void startGame(@NotNull RoomSession<A> host, @NotNull RoomSession<A> guest, long seed) throws ModException, IOException {
        TaskDeadline deadline = new TaskDeadline(NAME, TIMEOUT_MILLIS);

        while (!host.getNetworkGame().isStarted()) {
            pollRooms(host, guest);
            NetworkTaskUtils.requestReady(host.getLobby());
            NetworkTaskUtils.requestReady(guest.getLobby());

            if (isRoomFull(host) && host.isReadyToStart()) {
                host.start(seed);
            } else {
                deadline.waitBriefly("the room to be ready");
            }
        }

        deadline.restart();

        while (!guest.getNetworkGame().isStarted()) {
            pollRooms(host, guest);
            deadline.waitBriefly("the start to reach the guest");
        }
    }

    private static <A> boolean isRoomFull(@NotNull RoomSession<A> room) {
        RoomState state = room.getLobby().getRoom();

        return state != null && state.getMembers().size() == NetworkTaskUtils.MEMBER_COUNT;
    }

    private static <A> void pollRooms(@NotNull RoomSession<A> host, @NotNull RoomSession<A> guest) throws ModException, IOException {
        host.poll();
        guest.poll();

        NetworkTaskUtils.checkLobby(NAME, host.getLobby());
        NetworkTaskUtils.checkLobby(NAME, guest.getLobby());
    }

    /**
     * Runs the ticks on both machines, each as soon as every machine is ready and the other's inputs for it arrived, then brings both up to date
     * until every tick is final.
     *
     * @param host  the host machine
     * @param guest the guest machine
     * @param ticks the ticks to run
     * @throws ModException if a wait times out
     * @throws IOException  if the network fails
     */
    private static <A> void runTicks(@NotNull Machine<A> host, @NotNull Machine<A> guest, int ticks) throws ModException, IOException {
        TaskDeadline deadline = new TaskDeadline(NAME, TIMEOUT_MILLIS);

        while (host.getTick() < ticks || guest.getTick() < ticks) {
            boolean ran = false;

            for (Machine<A> machine : List.of(host, guest)) {
                ran |= machine.runTick(ticks);
            }

            if (ran) {
                deadline.restart();
            } else {
                deadline.waitBriefly("the inputs of tick " + Math.min(host.getTick(), guest.getTick()));
            }
        }

        deadline.restart();

        while (!host.room.getNetworkGame().update() | !guest.room.getNetworkGame().update()) {
            deadline.waitBriefly("every tick to be final");
        }
    }

    /**
     * Leaves the game on both machines and lets them answer each other until both departures are acknowledged, at most
     * {@value NetworkGame#DEPARTURE_MILLIS} ms.
     *
     * @param host  the host machine
     * @param guest the guest machine
     * @throws IOException if the network fails
     */
    private static <A> void leave(@NotNull Machine<A> host, @NotNull Machine<A> guest) throws IOException {
        NetworkGame<A> hostGame = host.room.getNetworkGame();
        NetworkGame<A> guestGame = guest.room.getNetworkGame();

        hostGame.leave();
        guestGame.leave();

        while (!hostGame.isFinished() || !guestGame.isFinished()) {
            hostGame.poll();
            guestGame.poll();

            LockSupport.parkNanos(TaskDeadline.WAIT_NANOS);
        }
    }

    private static <A> void compareHashes(@NotNull Machine<A> host, @NotNull Machine<A> guest) throws ModException {
        List<Long> hostHashes = host.tickHashes.getHashes();
        List<Long> guestHashes = guest.tickHashes.getHashes();
        int count = Math.min(hostHashes.size(), guestHashes.size());

        for (int tick = 0; tick < count; tick++) {
            if (!hostHashes.get(tick).equals(guestHashes.get(tick))) {
                throw ModException.create("The machines of the task {0} differ at tick {1}: {2} and {3}.", NAME, tick,
                                          Long.toHexString(hostHashes.get(tick)), Long.toHexString(guestHashes.get(tick)));
            }
        }

        if (hostHashes.size() != guestHashes.size()) {
            throw ModException.create("The machines of the task {0} ran {1} and {2} ticks.", NAME, hostHashes.size(), guestHashes.size());
        }
    }


    /**
     * Creates a {@link NetworkTestTask} instance.
     */
    public NetworkTestTask() {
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
     * Plays the test on two networks on the loopback address and writes the host's state hashes when its arguments name a file.
     *
     * @param run     the mod's run: context, identity, game definition, games, resources, formats and services
     * @param request what the run is asked to start: a replay to play or a game to join
     * @throws ModException if the task refuses its arguments, the networks cannot be opened, or the test fails ({@link #play})
     */
    @Override
    public void run(@NotNull ModRun run, @NotNull LaunchRequest request) throws ModException {
        TaskArguments arguments = TaskArguments.parse(NAME, run.getContext().getArguments(), VALUE_OPTIONS, Set.of(ROLLBACK_FLAG));
        ModGames games = run.requireGames();
        MapReference map = TaskOutputUtils.requireMap(NAME, games, arguments.find(MAP_OPTION));
        long seed = arguments.readLong(SEED_OPTION, DEFAULT_SEED);
        int ticks = arguments.readInt(TICKS_OPTION, DEFAULT_TICKS, 1, Integer.MAX_VALUE);
        SessionRules rules = arguments.has(ROLLBACK_FLAG) ? SessionRules.TICK_STAMPED_DEFAULTS
                                                          : SessionRules.turnBased(new TurnSchedule(TICKS_PER_TURN, LATENCY_TURNS));

        InetSocketAddress loopback = new InetSocketAddress(InetAddress.getLoopbackAddress(), ANY_PORT);
        List<Long> tickHashes;

        try (LanNetwork host = LanNetwork.open(loopback);
             LanNetwork guest = LanNetwork.open(loopback)) {
            tickHashes = play(run, host, guest, host.getLocalAddress(), map, seed, ticks, rules, NetworkClock.SYSTEM);
            TaskOutputUtils.writeTickHashes(arguments.findPath(TICK_HASHES_OPTION), tickHashes);
        } catch (IOException exception) {
            throw ModException.create(exception, "The task {0} failed: {1}", NAME, exception.getMessage());
        }

        run.getContext().getLogger().info("TASK {0}: {1} with seed {2}, {3} ticks equal on both machines ({4})", NAME, map.getName(), seed,
                                          tickHashes.size(), rules.getKind());
    }
}
