package org.fogofwarlabs.sc4j.engine.mod.room;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.base.work.DirectWorkService;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkParticipant;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkRoomSearch;
import org.fogofwarlabs.sc4j.beaconlink.api.ParticipantIdentity;
import org.fogofwarlabs.sc4j.beaconlink.client.BeaconLinkClient;
import org.fogofwarlabs.sc4j.beaconlink.peer.PeerSocket;
import org.fogofwarlabs.sc4j.beaconlink.test.client.ClientScenario;
import org.fogofwarlabs.sc4j.beaconlink.test.nat.NatType;
import org.fogofwarlabs.sc4j.engine.command.CommandInput;
import org.fogofwarlabs.sc4j.engine.command.CommandOutput;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.content.definition.FactionProperties;
import org.fogofwarlabs.sc4j.engine.content.property.ReferenceProperty;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.file.GamePlayback;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.game.tick.GameClock;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.MapTestResources;
import org.fogofwarlabs.sc4j.engine.map.StartLocation;
import org.fogofwarlabs.sc4j.engine.map.format.json.JsonMapLoader;
import org.fogofwarlabs.sc4j.engine.mod.ModGames;
import org.fogofwarlabs.sc4j.engine.net.lobby.*;
import org.fogofwarlabs.sc4j.engine.net.room.NetworkGameSettings;
import org.fogofwarlabs.sc4j.engine.net.room.RoomSession;
import org.fogofwarlabs.sc4j.engine.net.room.RoomSessionFactory;
import org.fogofwarlabs.sc4j.engine.order.IssueOrderCommand;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.replay.EngineReplayFormat;
import org.fogofwarlabs.sc4j.engine.rollback.DelayChoice;
import org.fogofwarlabs.sc4j.engine.rollback.DelayContext;
import org.fogofwarlabs.sc4j.engine.rollback.DelayPolicy;
import org.fogofwarlabs.sc4j.engine.rules.StandardCommands;
import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.engine.simulation.CompositeTickInputs;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.TickInputs;
import org.fogofwarlabs.sc4j.engine.simulation.TickRecorder;
import org.fogofwarlabs.sc4j.net.GameNetwork;
import org.fogofwarlabs.sc4j.net.NetworkClock;
import org.fogofwarlabs.sc4j.net.discovery.FoundRoom;
import org.fogofwarlabs.sc4j.net.discovery.RoomDirectory;
import org.fogofwarlabs.sc4j.net.discovery.RoomJoin;
import org.fogofwarlabs.sc4j.net.transfer.ByteArrayTransferSource;
import org.fogofwarlabs.sc4j.net.transfer.TransferSource;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/**
 * Plays the engine's skirmish games ({@link SkirmishScenario}) on Twin Rocks as a mod's games ({@link ModGames}) for the room and network task
 * tests: the wardens in the first player slot, the raiders in the second and the map's neutral slot, the engine default commands with a tick
 * rate command, the maps of a lobby in memory and the engine replay format. It plays games headless until the annihilation victory decides them
 * and plays replays back.
 */
public final class RoomGameScenario implements ModGames {
    /**
     * The slot index of the first player, at the first start location.
     */
    static final int FIRST_SLOT = 0;
    /**
     * The slot index of the second player, at the second start location.
     */
    static final int SECOND_SLOT = 1;
    /**
     * The ticks after which a game counts as undecided.
     */
    static final int TICK_LIMIT = 60000;

    /**
     * The longest wait of the machines for a step of a test in real time, in seconds.
     */
    static final long WAIT_SECONDS = 120L;
    /**
     * The longest wait of a Beacon.Link step on the protocol clock, in milliseconds.
     */
    static final long LINK_MILLIS = 60_000L;
    /**
     * The step of the protocol clock while a Beacon.Link step waits, in milliseconds.
     */
    static final long LINK_STEP_MILLIS = 100L;

    /**
     * The players of a room on Twin Rocks.
     */
    static final int PLAYER_COUNT = 2;
    /**
     * The password of the rooms.
     */
    static final @NotNull String NO_PASSWORD = "";

    private static final @NotNull String MOD_VERSION = "1.0.0";
    private static final int MAXIMUM_MAP_LENGTH = 1 << 24;

    /**
     * Sets the duration of the game's ticks for every player ({@link GameClock#setTickRate}); the payload is the tick duration in whole
     * milliseconds as two bytes.
     */
    static final class TickRateCommandType implements CommandType<TickRate> {
        private final int id;

        private TickRateCommandType(int id) {
            this.id = id;
        }

        @Override
        public int getId() {
            return this.id;
        }

        @Override
        public @NotNull TickRate read(@NotNull CommandInput input) throws IOException {
            return TickRate.ofMilliseconds(input.readUnsignedShort());
        }

        @Override
        public void write(@NotNull TickRate command, @NotNull CommandOutput output) {
            output.writeShort(command.getMilliseconds());
        }

        @Override
        public void execute(@NotNull Game game, @NotNull Player player, @NotNull TickRate command) {
            game.getClock().setTickRate(command);
        }
    }

    /**
     * Holds the maps of the scenario's machines in memory: Twin Rocks, and the maps a host sends.
     */
    private static final class MemoryMaps implements LobbyMaps {
        private final @NotNull List<@NotNull MapReference> references;
        private final @NotNull List<byte @NotNull []> contents;

        private MemoryMaps() {
            this.references = new ArrayList<>();
            this.contents   = new ArrayList<>();
        }

        @Override
        public boolean hasMap(@NotNull MapReference map) {
            return this.findContents(map) != null;
        }

        @Override
        public @Nullable TransferSource openMap(@NotNull MapReference map) {
            byte[] found = this.findContents(map);

            return found == null ? null : new ByteArrayTransferSource(found);
        }

        @Override
        public @NotNull MapReceiver createReceiver(@NotNull MapReference map) {
            return new MemoryMapReceiver(MAXIMUM_MAP_LENGTH, received -> this.addMap(map, received));
        }

        private byte @Nullable [] findContents(@NotNull MapReference map) {
            for (int index = 0; index < this.references.size(); index++) {
                if (this.references.get(index).isSameMap(map)) {
                    return this.contents.get(index);
                }
            }

            return null;
        }

        private void addMap(@NotNull MapReference map, byte @NotNull [] mapContents) {
            this.references.add(map);
            this.contents.add(mapContents);
        }
    }

    /**
     * Finds the first unit of a player of a type, in pool order.
     *
     * @param game  the game
     * @param owner the player
     * @param type  the unit type
     * @return the unit, or {@code null} if the player has none
     */
    static @Nullable Unit findUnit(@NotNull Game game, @NotNull Player owner, @NotNull UnitType type) {
        EntityPool<Unit> units = game.getPool(Unit.KIND);

        for (Unit unit = units.getFirstUsed(); unit != null; unit = units.getNextUsed(unit)) {
            if (unit.getOwner() == owner && unit.getType() == type) {
                return unit;
            }
        }

        return null;
    }

    /**
     * Returns a unit type of a player's faction, such as its worker ({@link FactionProperties#WORKER}).
     *
     * @param game     the game
     * @param player   the player
     * @param property the property of the faction that names the type
     * @return the unit type
     */
    static @NotNull UnitType requireFactionType(@NotNull Game game, @NotNull Player player, @NotNull ReferenceProperty<UnitType> property) {
        PlayerSlot slot = game.findSlot(player);
        Faction faction = slot == null ? null : slot.getFaction();
        UnitType type = faction == null ? null : game.getContent().getDefinition().getDefinition(faction).get(property);

        Assertions.assertNotNull(type, "the player's faction names the type");

        return type;
    }

    /**
     * Runs rounds until a condition holds, at most {@value #WAIT_SECONDS} seconds, and fails if it does not.
     *
     * @param condition the condition
     * @param round     one round of the machines
     */
    static void waitUntil(@NotNull BooleanSupplier condition, @NotNull Runnable round) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS);

        while (!condition.getAsBoolean() && System.nanoTime() < deadline) {
            round.run();
        }

        Assertions.assertTrue(condition.getAsBoolean(), "the machines did not get there in time");
    }

    /**
     * Creates a delay policy that keeps one choice.
     *
     * @param choice the delay and the input mode
     * @return the created {@link DelayPolicy} instance
     */
    static @NotNull DelayPolicy createFixedPolicy(@NotNull DelayChoice choice) {
        return new DelayPolicy() {
            @Override
            public @NotNull DelayChoice chooseInitial(@NotNull SessionRules rules) {
                return choice;
            }

            @Override
            public @NotNull DelayChoice choose(@NotNull DelayContext context) {
                return choice;
            }
        };
    }

    /**
     * Opens a Beacon.Link client behind an emulated NAT of a link scenario and waits until it registers at the node.
     *
     * @param link     the link scenario
     * @param node     the node
     * @param type     the type of the client's NAT
     * @param identity the session identity of the client's machine
     * @return the client
     * @throws IOException if the client cannot be opened
     */
    static @NotNull BeaconLinkClient openLinkClient(@NotNull ClientScenario link, @NotNull PeerSocket node, @NotNull NatType type,
                                                    @NotNull SessionIdentity identity) throws IOException {
        BeaconLinkClient client = link.openClient(ParticipantIdentity.of(identity), List.of(ClientScenario.listed(node)),
                                                  link.openNat(type).openEndpoint());

        link.await(() -> client.getObservedAddress() != null, "the client registers");

        return client;
    }

    /**
     * Searches the rooms with a client until a search finds one.
     *
     * @param link   the link scenario
     * @param client the client
     * @return the first room found
     * @throws IOException if the link scenario fails
     */
    static @NotNull FoundRoom<LinkParticipant> findLinkRoom(@NotNull ClientScenario link, @NotNull BeaconLinkClient client) throws IOException {
        List<FoundRoom<LinkParticipant>> found = new ArrayList<>();
        LinkRoomSearch[] search = {client.searchRooms()};

        link.advanceUntil(() -> {
            if (search[0].isComplete() && !search[0].getRooms().isEmpty()) {
                found.add(search[0].getRooms().getFirst());
            } else if (search[0].isComplete()) {
                search[0] = client.searchRooms();
            }

            return !found.isEmpty();
        }, LINK_MILLIS, LINK_STEP_MILLIS, "a search finds the room");

        return found.getFirst();
    }

    /**
     * Polls every node and client of a link scenario and fails on an error.
     *
     * @param link the link scenario
     */
    static void pollLink(@NotNull ClientScenario link) {
        try {
            link.pollAll();
        } catch (IOException exception) {
            Assertions.fail(exception);
        }
    }

    /**
     * Polls a room and fails on an error.
     *
     * @param room the room
     */
    static void pollRoom(@NotNull RoomSession<?> room) {
        try {
            room.poll();
        } catch (IOException exception) {
            Assertions.fail(exception);
        }
    }


    private final @NotNull SkirmishScenario scenario;
    private final @NotNull MapModel mapModel;
    private final @NotNull MapReference map;
    private final @NotNull GameDefinition definition;

    private final @NotNull TickRateCommandType tickRateCommand;
    private final @NotNull StandardCommands commands;
    private final @NotNull GameSetupCodec setupCodec;
    private final @NotNull MemoryMaps lobbyMaps;
    private final @NotNull SessionIdentity identity;
    private final @NotNull EngineReplayFormat replayFormat;
    private final @NotNull ModRoomRules roomRules;
    private final @NotNull NetworkGameSettings settings;

    /**
     * Creates a {@link RoomGameScenario} instance with the skirmish content on Twin Rocks.
     *
     * @throws IOException if the map cannot be read
     */
    public RoomGameScenario() throws IOException {
        byte[] contents = MapTestResources.read(MapTestResources.TWIN_ROCKS);

        this.scenario   = new SkirmishScenario();
        this.mapModel   = new JsonMapLoader(this.scenario.createSchema()).read(contents, MapTestResources.TWIN_ROCKS);
        this.map        = MapReference.create(this.mapModel.getName(), contents);
        this.definition = this.scenario.createDefinition(this.mapModel).build();

        this.tickRateCommand = new TickRateCommandType(StandardCommands.FIRST_MOD_ID);
        this.commands        = new StandardCommands.Builder().addCommand(this.tickRateCommand).build();
        this.setupCodec      = new GameSetupCodec(List.of(this.scenario.getWardens(), this.scenario.getRaiders()), List.of());
        this.lobbyMaps       = new MemoryMaps();
        this.identity        = ClientScenario.createIdentity(MOD_VERSION);
        this.replayFormat    = new EngineReplayFormat(this.identity, this.commands.getRegistry(), this.setupCodec);
        this.roomRules       = new ModRoomRules(this);
        this.settings        = new NetworkGameSettings(this.definition.getTickRate());

        this.lobbyMaps.addMap(this.map, contents);
    }

    /**
     * @return the skirmish content
     */
    @NotNull SkirmishScenario getScenario() {
        return this.scenario;
    }

    /**
     * @return the reference of Twin Rocks
     */
    @NotNull MapReference getMap() {
        return this.map;
    }

    /**
     * @return the game definition of the games
     */
    @NotNull GameDefinition getDefinition() {
        return this.definition;
    }

    /**
     * @return the engine default commands of the games
     */
    @NotNull StandardCommands getStandardCommands() {
        return this.commands;
    }

    /**
     * @return the tick rate command of the games
     */
    @NotNull TickRateCommandType getTickRateCommand() {
        return this.tickRateCommand;
    }

    /**
     * @return the session identity of the games' machines
     */
    @NotNull SessionIdentity getIdentity() {
        return this.identity;
    }

    /**
     * @return the engine replay format of the games
     */
    @NotNull EngineReplayFormat getReplayFormat() {
        return this.replayFormat;
    }

    /**
     * @return the room rules of the games, whose members play as human players unless a test sets another kind
     */
    @NotNull ModRoomRules getRoomRules() {
        return this.roomRules;
    }

    /**
     * @return the network settings of the games' tick rate with plain links
     */
    @NotNull NetworkGameSettings getSettings() {
        return this.settings;
    }

    @Override
    public @NotNull List<@NotNull MapReference> getMaps() {
        return List.of(this.map);
    }

    @Override
    public @NotNull LobbyMaps getLobbyMaps() {
        return this.lobbyMaps;
    }

    @Override
    public @NotNull GameSetupCodec getSetupCodec() {
        return this.setupCodec;
    }

    @Override
    public @NotNull CommandRegistry<? extends CommandType<?>> getCommands() {
        return this.commands.getRegistry();
    }


    /**
     * Creates the open definition of the games, to which a test adds its own systems.
     *
     * @return the created {@link GameDefinition.Builder} instance
     */
    @NotNull GameDefinition.Builder createDefinition() {
        return this.scenario.createDefinition(this.mapModel);
    }

    /**
     * Creates the setup of a game of computer players on Twin Rocks: the wardens in the first slot, the raiders in the second and the map's
     * neutral slot.
     *
     * @param map  the map, Twin Rocks
     * @param seed the seed of the game's random generator
     * @return the created {@link GameSetup} instance
     * @throws IllegalArgumentException if the map is not Twin Rocks
     */
    @Override
    public @NotNull GameSetup createSetup(@NotNull MapReference map, long seed) {
        if (!map.isSameMap(this.map)) {
            throw Exceptions.newIllegalArgumentException("No such map: {0}", map.getName());
        }

        GameSetup.Builder builder = new GameSetup.Builder(map)
                .addPlayer(new PlayerSlot(FIRST_SLOT, ControllerKind.COMPUTER, Team.NONE, FIRST_SLOT, this.scenario.getWardens()))
                .addPlayer(new PlayerSlot(SECOND_SLOT, ControllerKind.COMPUTER, Team.NONE, SECOND_SLOT, this.scenario.getRaiders()));

        for (int slotIndex : this.mapModel.getNeutralSlots()) {
            builder.addPlayer(new PlayerSlot(slotIndex, ControllerKind.NEUTRAL, Team.NONE, slotIndex, null));
        }

        return builder.setSeed(seed).build();
    }

    @Override
    public @NotNull Game createGame(@NotNull GameSetup setup) {
        return Game.create(this.definition, setup);
    }

    /**
     * Creates a room of two players on Twin Rocks at the default turn rate ({@link ModRoomRules#createRoom}).
     *
     * @return the created {@link RoomState} instance
     */
    @NotNull RoomState createRoom() {
        return this.roomRules.createRoom(this.map, PLAYER_COUNT, this.settings.createTurnBasedRules(this.settings.getDefaultTurnRate()));
    }

    /**
     * Creates the setup of a network game of two members on Twin Rocks from its room ({@link ModRoomRules#createSetup}): the first participant
     * in the first slot, the second in the second, with the factions of the mod's setup, and the map's neutral slot.
     *
     * @param peers      the two participants
     * @param memberKind the controller kind of the members' slots
     * @param seed       the seed of the game's random generator
     * @return the created {@link GameSetup} instance
     */
    @NotNull GameSetup createNetworkSetup(@NotNull List<@NotNull LockstepPeer> peers, @NotNull ControllerKind memberKind, long seed) {
        RoomState room = this.createRoom().withJoined(new RoomMember(peers.get(0), "first")).withJoined(new RoomMember(peers.get(1), "second"));
        ModRoomRules rules = new ModRoomRules(this);

        rules.setMemberKind(memberKind);

        return rules.createSetup(room, seed);
    }

    /**
     * Hosts a room on Twin Rocks on a network, recorded in the engine replay format, published in a directory if one is given.
     *
     * @param <A>       the type of the network's addresses
     * @param network   the network, which the room closes
     * @param directory the directory to publish the room in, or {@code null} to publish none
     * @param capacity  the members the room takes
     * @param name      the host's name
     * @param settings  the network settings of the host
     * @param clock     the clock of the lobby and the game
     * @return the created {@link RoomSession} instance
     * @throws IOException if the map cannot be read
     */
    <A> @NotNull RoomSession<A> host(@NotNull GameNetwork<A> network, @Nullable RoomDirectory<A> directory, int capacity, @NotNull String name,
                                     @NotNull NetworkGameSettings settings, @NotNull NetworkClock clock) throws IOException {
        RoomState room = this.roomRules.createRoom(this.map, capacity, this.settings.createTurnBasedRules(this.settings.getDefaultTurnRate()));

        return this.createFactory(settings, clock).host(network, this.roomRules, room, name, NO_PASSWORD, directory, name);
    }

    /**
     * Joins a room on a network, recorded in the engine replay format.
     *
     * @param <A>      the type of the network's addresses
     * @param network  the network, which the room closes
     * @param join     the join of the room
     * @param name     this member's name
     * @param settings the network settings of this machine
     * @param clock    the clock of the lobby and the game
     * @return the created {@link RoomSession} instance
     */
    <A> @NotNull RoomSession<A> join(@NotNull GameNetwork<A> network, @NotNull RoomJoin<A> join, @NotNull String name,
                                     @NotNull NetworkGameSettings settings, @NotNull NetworkClock clock) {
        return this.createFactory(settings, clock).join(network, join, name);
    }

    /**
     * Creates the factory of a machine's rooms, recorded in the engine replay format.
     *
     * @param settings the network settings of the machine
     * @param clock    the clock of the lobby and the game
     * @return the created {@link RoomSessionFactory} instance
     */
    private @NotNull RoomSessionFactory createFactory(@NotNull NetworkGameSettings settings, @NotNull NetworkClock clock) {
        return new RoomSessionFactory(new DirectWorkService().getRoot(), clock, this.identity, this, settings, this.replayFormat);
    }

    /**
     * Creates the order of a player to send its first worker, in pool order, to the first start location that is not the player's. The move
     * order replaces the worker's orders.
     *
     * @param game   the game
     * @param player the player
     * @return the created {@link IssueOrderCommand} instance, or {@code null} if the player has no worker
     */
    @Nullable IssueOrderCommand createScoutOrder(@NotNull Game game, @NotNull Player player) {
        Unit unit = findUnit(game, player, requireFactionType(game, player, FactionProperties.WORKER));

        if (unit == null) {
            return null;
        }

        for (StartLocation location : this.mapModel.getStartLocations()) {
            if (location.getSlotIndex() != player.getIndex()) {
                return this.commands.getOrderCommand().create(game, unit, this.scenario.getMove(),
                                                              OrderTarget.ofPoint(location.getX(), location.getY()), false);
            }
        }

        return null;
    }

    /**
     * Plays a game of a setup until it is decided or reaches the {@link #TICK_LIMIT}.
     *
     * @param setup    the setup
     * @param inputs   the inputs of the game's simulation, beside the computer players
     * @param recorder the recorder of the simulation, or {@code null}
     * @return the state hash after every tick
     */
    @NotNull List<@NotNull Long> play(@NotNull GameSetup setup, @NotNull List<@NotNull TickInputs> inputs, @Nullable TickRecorder recorder) {
        Game game = this.createGame(setup);
        Simulation simulation = new Simulation(game, new CompositeTickInputs(inputs));
        List<Long> tickHashes = new ArrayList<>();

        simulation.setRecorder(recorder);

        while (!game.getOutcome().isGameOver() && game.getClock().getGameTime() < TICK_LIMIT) {
            simulation.tick();
            tickHashes.add(simulation.computeTickHash());
        }

        return tickHashes;
    }

    /**
     * Plays a replay back with the player of its playback ({@link GamePlayback#createPlayer}) until the replay's end, and fails if the playback
     * misses a state hash checkpoint of the replay.
     *
     * @param playback the playback of the replay, read through its format
     * @return the state hash after every tick of the replayed game
     * @throws IOException if the replay's start does not restore
     */
    @NotNull List<@NotNull Long> playBack(@NotNull GamePlayback playback) throws IOException {
        ReplayPlayer player = playback.createPlayer(this::createGame, ReplayPlayer.DEFAULT_SNAPSHOT_INTERVAL);
        Simulation simulation = player.getSimulation();
        List<Long> tickHashes = new ArrayList<>();

        while (player.runTick()) {
            tickHashes.add(simulation.computeTickHash());
        }

        Assertions.assertEquals(0, player.getMismatchCount(), "the playback reaches every checkpoint of the recording");

        return tickHashes;
    }
}
