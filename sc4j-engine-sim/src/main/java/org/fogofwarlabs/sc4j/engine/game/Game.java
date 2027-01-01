package org.fogofwarlabs.sc4j.engine.game;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnTable;
import org.fogofwarlabs.sc4j.engine.content.property.TypeProperty;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.table.GameContent;
import org.fogofwarlabs.sc4j.engine.content.table.PlayerTable;
import org.fogofwarlabs.sc4j.engine.content.table.PropertyTable;
import org.fogofwarlabs.sc4j.engine.content.type.ContentKind;
import org.fogofwarlabs.sc4j.engine.content.type.TypeResolver;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.entity.EntityFactory;
import org.fogofwarlabs.sc4j.engine.entity.EntityKind;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.*;
import org.fogofwarlabs.sc4j.engine.event.EventBus;
import org.fogofwarlabs.sc4j.engine.event.EventListenerFactory;
import org.fogofwarlabs.sc4j.engine.game.system.*;
import org.fogofwarlabs.sc4j.engine.game.tick.GameClock;
import org.fogofwarlabs.sc4j.engine.game.tick.TickRunner;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.MapPopulator;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.player.PlayerSet;
import org.fogofwarlabs.sc4j.engine.pool.PoolCapacities;
import org.fogofwarlabs.sc4j.engine.random.DeterministicRandom;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.spatial.UnitBounds;
import org.fogofwarlabs.sc4j.engine.state.*;
import org.fogofwarlabs.sc4j.engine.state.snapshot.*;
import org.fogofwarlabs.sc4j.engine.terrain.*;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Holds one running game: the composition root of the simulation. It owns the parts and exposes them; the rules are in the systems and tick
 * phases the mod registered.
 * <p>
 * {@link #create} builds the parts in this order: pool capacities (the definition's, replaced by the setup's), random generator, game clock,
 * content tables, players, player relations, map ({@link #findMap}), systems, terrain ({@link #getTerrain}), unit bounds, column declarations
 * ({@link GameSystem#declareColumns}), pools, reference column bindings, event bus, game outcome, unit lifecycle, player actions, tick phases
 * and tick runner. It then attaches the systems, which register the parts of the state they hold and their event listeners
 * ({@link #addStateContributor}), calls the definition's event listener factories ({@link EventListenerFactory}), runs the definition's
 * initializers and, for a game with a map, the map populator ({@link MapPopulator}), and closes the registration of event listeners
 * ({@link EventBus#closeRegistration()}). Each step over systems, event listener factories or entity kinds follows registration order.
 * A game that builds its own map attaches it during creation ({@link #attachMap}).
 * <p>
 * Whoever creates a game closes it after its last tick ({@link #close()}), which closes the systems that hold resources outside the game.
 * <p>
 * The player relations start from the setup: the players of the slots a person or a computer plays ({@link ControllerKind#isPlaying()})
 * are allies with shared vision within a team and enemies across teams and for a slot without team ({@link Team#NONE}); every other pair is
 * neutral. The same players are the participants of the game outcome.
 * <p>
 * A system is reached by its key ({@link #getSystem}, {@link #findSystem}) in {@link GameSystem#attach}, not per tick. The definition registers
 * a default for every required engine system the mod leaves out ({@link GameDefinition.Builder#build()}).
 * <p>
 * {@link #computeStateHash()} mixes the game clock, the random generator state, the content tables, the player relations, the game outcome, the
 * event bus, the terrain, the pools in kind registration order, the unit lifecycle and the registered parts in registration order
 * ({@link #addStateContributor}), each in a {@link StateScope#MACHINE} pass ({@link StateHashContributor#contributeStateHash}). Taken between
 * ticks with the clock at tick {@code n}, it is the state hash of tick {@code n}. {@link #computeSharedStateHash()} mixes the same parts in a
 * {@link StateScope#SHARED} pass without the {@link StateScope#MACHINE} pools and registered parts; in that pass the other parts leave out what
 * they hold as machine state, such as their machine columns ({@link #hasMachineState()}). {@link #computeSharedStateHashBreakdown()} also
 * hashes each of its parts alone, and {@link #computeDetailedStateHashBreakdown()} each part of the full state hash.
 * <p>
 * {@link #writeSnapshot} writes the game's own parts and pools in the same order, each as one part ({@link StateSnapshotWriter#writePart}),
 * then the unit lifecycle and the registered {@link SnapshotContributor} parts in registration order. A registered part of the state hashes
 * that is no snapshot contributor, or a part that cannot snapshot in this game ({@link SnapshotContributor#canSnapshot()}), makes the game
 * unable to snapshot.
 * <p>
 * Both state hashes and the snapshot leave out the {@link StateScope#LOCAL} pools and columns; a restore keeps them. {@link #create} rejects a
 * link column ({@link EntityLinkColumn}) that refers to a pool of a later scope than its own. The local section of the snapshot
 * ({@link #writeLocalSnapshot}) holds the registered {@link LocalSnapshotContributor} parts, the position of the local action journal
 * ({@link #getLocalActions()}) and the local parts added while the game runs ({@link #getLocalParts()}). After a restore, every registered
 * {@link LocalStateRebuilder} brings its local state in line ({@link #rebuildLocalState()}).
 * <p>
 * The game also keeps the per-tick machine inputs ({@link #getMachineInputs()}) and the local action journal, which its
 * {@link Simulation} drives across restores.
 */
public final class Game implements SnapshotSubject, AutoCloseable {
    /**
     * The number of state hash parts before the pools, the terrain included: clock, random, content, relations, outcome, events and terrain
     * ({@link #computeSharedStateHashBreakdown()}).
     */
    private static final int FIXED_HASH_PART_COUNT = 7;

    private static final @NotNull String CLOCK_HASH_PART = "clock";
    private static final @NotNull String RANDOM_HASH_PART = "random";
    private static final @NotNull String CONTENT_HASH_PART = "content";
    private static final @NotNull String RELATIONS_HASH_PART = "relations";
    private static final @NotNull String OUTCOME_HASH_PART = "outcome";
    private static final @NotNull String EVENTS_HASH_PART = "events";
    private static final @NotNull String TERRAIN_HASH_PART = "terrain";
    private static final @NotNull String LIFECYCLE_HASH_PART = "lifecycle";
    private static final @NotNull String CONTENT_HASH_PART_PREFIX = "content ";
    private static final @NotNull String CONTENT_PLAYER_HASH_PART_PREFIX = "content player ";
    private static final @NotNull String PLAYER_HASH_PART_INFIX = " player ";
    private static final @NotNull String POOL_HASH_PART_PREFIX = "pool ";

    /**
     * How far a state hash breakdown names the parts below the parts of the state hash.
     */
    private enum HashPartDetail {
        /**
         * Names the parts of the state hash and the columns of the content tables only.
         */
        PARTS {
            @Override
            void addPlayerParts(@NotNull StateHashParts parts, @NotNull String columnName, @NotNull PlayerTable<?> table,
                                @NotNull TypeProperty<?> property, @NotNull List<@NotNull Player> players) {
            }

            @Override
            void addNamedParts(@NotNull StateHashParts parts, @NotNull String name, @NotNull StateHashContributor contributor) {
            }
        },
        /**
         * Also names the values of each player in each column of a player table, and the parts each registered part names of its own hash
         * ({@link StateHashPartContributor}).
         */
        DETAILED {
            @Override
            void addPlayerParts(@NotNull StateHashParts parts, @NotNull String columnName, @NotNull PlayerTable<?> table,
                                @NotNull TypeProperty<?> property, @NotNull List<@NotNull Player> players) {
                for (Player player : players) {
                    parts.add(columnName + PLAYER_HASH_PART_INFIX + player.getIndex(),
                              (hash, scope) -> table.contributePlayerColumnStateHash(hash, property, player));
                }
            }

            @Override
            void addNamedParts(@NotNull StateHashParts parts, @NotNull String name, @NotNull StateHashContributor contributor) {
                if (contributor instanceof StateHashPartContributor partContributor) {
                    parts.addParts(name, partContributor);
                }
            }
        };

        /**
         * Appends the values of each player in one column of a player table to a breakdown under construction, each named after the column,
         * {@code player} and the player's slot index.
         *
         * @param parts      the breakdown under construction
         * @param columnName the name of the column's part
         * @param table      the player table
         * @param property   the property of the column
         * @param players    the players of the game
         */
        abstract void addPlayerParts(@NotNull StateHashParts parts, @NotNull String columnName, @NotNull PlayerTable<?> table,
                                     @NotNull TypeProperty<?> property, @NotNull List<@NotNull Player> players);

        /**
         * Appends the parts a registered part names of its own hash to a breakdown under construction, each named after the registered part.
         *
         * @param parts       the breakdown under construction
         * @param name        the name of the registered part
         * @param contributor the registered part
         */
        abstract void addNamedParts(@NotNull StateHashParts parts, @NotNull String name, @NotNull StateHashContributor contributor);
    }

    /**
     * Collects the columns of the pools of a new game: the columns of the definition, then those the systems declare.
     */
    private static final class PoolColumns implements ColumnRegistrar {
        private final @NotNull ContentDefinition content;
        private final int playerCount;

        private final @NotNull List<@NotNull EntityKind<?>> kinds;
        private final @NotNull List<@NotNull List<@NotNull ColumnKey<?>>> columns;

        /**
         * Creates a {@link PoolColumns} instance with the columns of the definition.
         *
         * @param definition  the definition of the new game
         * @param playerCount the number of players of the new game
         */
        PoolColumns(@NotNull GameDefinition definition, int playerCount) {
            this.content     = definition.getContentDefinition();
            this.playerCount = playerCount;

            this.kinds   = definition.getEntityKinds();
            this.columns = new ArrayList<>(this.kinds.size());

            for (EntityKind<?> kind : this.kinds) {
                this.columns.add(new ArrayList<>(definition.getColumns(kind)));
            }
        }

        /**
         * @return the content of the new game, for a system whose columns depend on it (such as one column per weapon mount)
         */
        @Override
        public @NotNull ContentDefinition getContentDefinition() {
            return this.content;
        }

        /**
         * @return the number of players of the game
         */
        @Override
        public int getPlayerCount() {
            return this.playerCount;
        }

        /**
         * Checks whether the game definition registers an entity kind.
         *
         * @param kind the entity kind
         * @return {@code true} if the game has a pool of the kind, {@code false} otherwise
         */
        @Override
        public boolean hasKind(@NotNull EntityKind<?> kind) {
            return this.kinds.contains(kind);
        }

        /**
         * Declares a column of an entity kind; the pool creates its columns in declaration order.
         *
         * @param kind the entity kind
         * @param key  the column key
         * @throws IllegalArgumentException if the kind is not registered or the key is already declared for the kind
         */
        @Override
        public void addColumn(@NotNull EntityKind<?> kind, @NotNull ColumnKey<?> key) {
            int index = this.kinds.indexOf(kind);

            if (index < 0) {
                throw Exceptions.newIllegalArgumentException("The entity kind {0} of the column {1} is not registered.", kind, key);
            }

            List<ColumnKey<?>> kindColumns = this.columns.get(index);

            for (ColumnKey<?> declared : kindColumns) {
                if (declared == key) {
                    throw Exceptions.newIllegalArgumentException("The column {0} is already declared for {1}.", key, kind);
                }
            }

            kindColumns.add(key);
        }

        /**
         * Returns the columns of one kind.
         *
         * @param kindIndex the position of the kind in registration order
         * @return the column keys in declaration order
         */
        @NotNull List<@NotNull ColumnKey<?>> getColumns(int kindIndex) {
            return this.columns.get(kindIndex);
        }
    }

    /**
     * Holds a registered part of the state hashes ({@link #addStateContributor}) with its name and its scope: a {@link StateScope#SHARED}
     * part takes part in both passes, a {@link StateScope#MACHINE} one in the full pass only.
     */
    private static final class HashedPart {
        /**
         * Counts the parts that take part in the shared pass.
         */
        static int countShared(@NotNull List<@NotNull HashedPart> parts) {
            int count = 0;

            for (int index = 0; index < parts.size(); index++) {
                if (parts.get(index).getScope() == StateScope.SHARED) {
                    count++;
                }
            }

            return count;
        }

        /**
         * Checks whether a part is {@link StateScope#MACHINE} or holds machine state ({@link StateHashContributor#hasMachineState()}).
         */
        static boolean hasMachineState(@NotNull List<@NotNull HashedPart> parts) {
            for (int index = 0; index < parts.size(); index++) {
                HashedPart part = parts.get(index);

                if (part.getScope() != StateScope.SHARED || part.getContributor().hasMachineState()) {
                    return true;
                }
            }

            return false;
        }

        private final @NotNull String name;
        private final @NotNull StateHashContributor contributor;
        private final @NotNull StateScope scope;

        /**
         * Creates a {@link HashedPart} instance.
         *
         * @param name        the name of the part in a state hash breakdown
         * @param contributor the contributor of the part's values
         * @param scope       the scope of the part
         */
        HashedPart(@NotNull String name, @NotNull StateHashContributor contributor, @NotNull StateScope scope) {
            this.name        = name;
            this.contributor = contributor;
            this.scope       = scope;
        }

        /**
         * @return the name of the part in a state hash breakdown
         */
        @NotNull String getName() {
            return this.name;
        }

        /**
         * @return the contributor of the part's values
         */
        @NotNull StateHashContributor getContributor() {
            return this.contributor;
        }

        /**
         * @return the scope of the part
         */
        @NotNull StateScope getScope() {
            return this.scope;
        }
    }

    /**
     * Creates a {@link Game} instance from a definition and a setup in the order of the class description, attaches its systems and
     * runs the definition's initializers ({@link GameInitializer}) in registration order inside an active random range.
     * <p>
     * The definition or setup is rejected if a phase system, a column's entity kind or a referenced content type is not registered, a link
     * column refers to a pool of a later scope than its own ({@link StateScope}) or a zero-based pool has a scratch slot. It is also rejected if
     * a system registers a part of the state that fulfils no state contract, a part or a part name twice or a reserved part name
     * ({@link #addStateContributor}).
     * <p>
     * A failure after the attach began closes every attached system that implements {@link AutoCloseable}, the failing one
     * included, in reverse attach order; close failures are added as suppressed. The caller closes a created game ({@link #close()}).
     *
     * @param definition the definition the mod registered
     * @param setup      the inputs of this game
     * @return the created {@link Game} instance
     * @throws IllegalArgumentException if the setup or the definition is rejected
     * @throws IllegalStateException    if a system factory creates a system of another type
     */
    public static @NotNull Game create(@NotNull GameDefinition definition, @NotNull GameSetup setup) {
        Game game = new Game(definition, setup);

        try {
            game.addEventListeners();
            game.runInitializers();
            game.events.closeRegistration();
        } catch (RuntimeException | Error failure) {
            game.closeAttachedSystems(failure);

            throw failure;
        }

        return game;
    }

    private static @NotNull List<@NotNull Player> createPlayers(int count) {
        Player[] players = new Player[count];

        for (int index = 0; index < count; index++) {
            players[index] = new Player(index);
        }

        return List.of(players);
    }

    /**
     * Closes an attached system once if it implements {@link AutoCloseable}.
     *
     * @return the failure of the closes so far: {@code failure} with a close failure added as suppressed, or the close failure if there was none
     */
    private static @Nullable Throwable closeAttachedSystem(@NotNull GameSystem attached, @NotNull List<@NotNull GameSystem> closed,
                                                           @Nullable Throwable failure) {
        if (!(attached instanceof AutoCloseable closeable) || closed.stream().anyMatch(other -> other == attached)) {
            return failure;
        }

        closed.add(attached);

        try {
            closeable.close();
        } catch (Exception | Error closeFailure) {
            if (closeFailure instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }

            if (failure == null) {
                return closeFailure;
            }

            failure.addSuppressed(closeFailure);
        }

        return failure;
    }

    /**
     * Checks whether a name is the name or the start of the name of a part of the game's own state in a state hash breakdown.
     */
    private static boolean isReservedPartName(@NotNull String name) {
        return name.equals(CLOCK_HASH_PART) || name.equals(RANDOM_HASH_PART) || name.equals(CONTENT_HASH_PART) ||
               name.equals(RELATIONS_HASH_PART) || name.equals(OUTCOME_HASH_PART) || name.equals(EVENTS_HASH_PART) ||
               name.equals(TERRAIN_HASH_PART) || name.equals(LIFECYCLE_HASH_PART) || name.startsWith(CONTENT_HASH_PART_PREFIX) ||
               name.startsWith(POOL_HASH_PART_PREFIX);
    }

    /**
     * Collects the systems of a type, such as the machine input sources, in registration order.
     */
    private static <T> @NotNull List<@NotNull T> collectSystems(@NotNull SystemSet systems, @NotNull Class<T> type) {
        List<T> collected = new ArrayList<>();

        for (int index = 0; index < systems.getCount(); index++) {
            GameSystem system = systems.get(index);

            if (type.isInstance(system)) {
                collected.add(type.cast(system));
            }
        }

        return collected;
    }

    private final @NotNull GameDefinition definition;
    private final @NotNull GameSetup setup;
    private final @NotNull PoolCapacities poolCapacities;

    private final @NotNull DeterministicRandom random;
    private final @NotNull GameClock clock;

    private final @NotNull GameContent content;

    private final @NotNull List<@NotNull Player> players;
    private final @Nullable PlayerSlot @NotNull [] playerSlots;
    private final @NotNull PlayerRelations relations;

    private @Nullable MapModel map;
    private @Nullable GameTerrain terrain;
    private final @NotNull UnitBounds unitBounds;

    private final @NotNull EntityKind<?> @NotNull [] kinds;
    private final @NotNull EntityAllocator<?> @NotNull [] allocators;
    private final boolean @NotNull [] claimed;
    private final @NotNull StateScope @NotNull [] poolScopes;
    private final @NotNull String @NotNull [] poolHashPartNames;

    private final @NotNull SystemSet systems;

    private final @NotNull List<@NotNull Object> namedParts;
    private final @NotNull List<@NotNull String> partNames;
    private final @NotNull List<@NotNull HashedPart> hashedParts;
    private final @NotNull List<@NotNull SnapshotContributor> snapshotContributors;
    private final @NotNull List<@NotNull LocalSnapshotContributor> localContributors;
    private final @NotNull List<@NotNull LocalStateRebuilder> localStateRebuilders;
    private final int sharedPartCount;

    private final @NotNull EventBus events;
    private final @NotNull GameOutcome outcome;
    private final @NotNull UnitLifecycle unitLifecycle;
    private final @NotNull PlayerActions playerActions;
    private final @NotNull TickRunner tickRunner;

    private final @NotNull StateHash stateHash;
    private final @NotNull StateHashPartsRecorder hashParts;

    private final @NotNull MachineInputRecord machineInputs;
    private final @NotNull LocalActionJournal localActions;
    private final @NotNull LocalSnapshotParts localParts;

    private boolean creating;
    private boolean attaching;
    private boolean closed;

    private Game(@NotNull GameDefinition definition, @NotNull GameSetup setup) {
        this.definition     = definition;
        this.setup          = setup;
        this.poolCapacities = definition.getPoolCapacities().with(setup.getPoolCapacities());

        this.random = definition.getRandomFactory().create(setup.getSeed());
        this.clock  = new GameClock(definition.getTickRate());

        this.content = GameContent.create(definition.getContentDefinition(), setup.getPlayerCount());

        this.players     = createPlayers(setup.getPlayerCount());
        this.playerSlots = new PlayerSlot[this.players.size()];

        for (PlayerSlot slot : setup.getPlayers()) {
            if (slot.getSlotIndex() < this.playerSlots.length) {
                this.playerSlots[slot.getSlotIndex()] = slot;
            }
        }

        this.events    = new EventBus();
        this.relations = new PlayerRelations(this.players, this.events.getChannel(PlayerRelationChangedEvent.TYPE));

        this.setRelations(setup.getPlayers());

        this.map = definition.findMap(setup);

        this.systems = definition.createSystems(setup, this.map);

        this.namedParts           = new ArrayList<>();
        this.partNames            = new ArrayList<>();
        this.hashedParts          = new ArrayList<>();
        this.snapshotContributors = new ArrayList<>();
        this.localContributors    = new ArrayList<>();
        this.localStateRebuilders = new ArrayList<>();

        this.terrain    = this.map != null ? this.createTerrain(this.map) : null;
        this.unitBounds = definition.getUnitBounds().create(this);

        PoolColumns columns = new PoolColumns(definition, setup.getPlayerCount());

        for (int index = 0; index < this.systems.getCount(); index++) {
            this.systems.get(index).declareColumns(columns);
        }

        this.kinds             = definition.getEntityKinds().toArray(new EntityKind<?>[0]);
        this.allocators        = new EntityAllocator<?>[this.kinds.length];
        this.claimed           = new boolean[this.kinds.length];
        this.poolScopes        = new StateScope[this.kinds.length];
        this.poolHashPartNames = new String[this.kinds.length];

        SystemContext layoutContext = this.systems.createContext(setup, this.map);

        for (int index = 0; index < this.kinds.length; index++) {
            this.allocators[index]        = this.createAllocator(this.kinds[index], columns.getColumns(index), layoutContext);
            this.poolScopes[index]        = definition.getPoolScope(this.kinds[index]);
            this.poolHashPartNames[index] = POOL_HASH_PART_PREFIX + this.kinds[index].getName();
        }

        this.bindReferences();

        this.outcome       = new GameOutcome(this.findParticipants(setup.getPlayers()), this.events.getChannel(PlayerOutcomeDecidedEvent.TYPE));
        this.unitLifecycle = new UnitLifecycle(this.claimAllocator(Unit.KIND), this.content, this.clock, definition.isCountingUnits(),
                                               this.events);
        this.playerActions = new PlayerActions(this);
        this.tickRunner    = new TickRunner(this, definition.createTickPhases(this.systems));

        this.stateHash = new StateHash();

        List<MachineInputSource> inputSources = collectSystems(this.systems, MachineInputSource.class);

        this.machineInputs = new MachineInputRecord(definition.getContentDefinition(), this.players, inputSources);
        this.localActions  = new LocalActionJournal(this);
        this.localParts    = new LocalSnapshotParts(this);

        this.creating  = true;
        this.attaching = true;
        this.closed    = false;

        this.namedParts.add(this.unitLifecycle);
        this.partNames.add(LIFECYCLE_HASH_PART);
        this.hashedParts.add(new HashedPart(LIFECYCLE_HASH_PART, this.unitLifecycle, StateScope.SHARED));
        this.snapshotContributors.add(this.unitLifecycle);

        try {
            this.systems.attach(this);
        } catch (RuntimeException | Error failure) {
            this.closeAttachedSystems(failure);

            throw failure;
        }

        this.attaching = false;

        boolean machineState = this.hasMachinePoolState() || this.content.hasMachineState() || HashedPart.hasMachineState(this.hashedParts);

        this.sharedPartCount = HashedPart.countShared(this.hashedParts);
        this.hashParts       = new StateHashPartsRecorder(FIXED_HASH_PART_COUNT + this.allocators.length + this.sharedPartCount,
                                                          machineState ? StateScope.SHARED : StateScope.MACHINE);
    }

    /**
     * Sets the relations of the players that take part in the game: allies sharing their vision within a team, enemies across
     * teams and for a slot without team ({@link Team#isAlliedWith}).
     */
    private void setRelations(@NotNull List<@NotNull PlayerSlot> slots) {
        for (PlayerSlot slot : slots) {
            for (PlayerSlot otherSlot : slots) {
                if (slot == otherSlot || !this.isParticipant(slot) || !this.isParticipant(otherSlot)) {
                    continue;
                }

                Player player = this.players.get(slot.getSlotIndex());
                Player otherPlayer = this.players.get(otherSlot.getSlotIndex());
                boolean allied = slot.getTeam().isAlliedWith(otherSlot.getTeam());

                this.relations.setRelation(player, otherPlayer, allied ? PlayerRelation.ALLY : PlayerRelation.ENEMY);
                this.relations.setSharedVision(player, otherPlayer, allied);
            }
        }
    }

    /**
     * Creates the game's copy of the terrain of a map with the definition's terrain layers and subscribes every {@link TerrainChangeListener}
     * system in registration order.
     */
    private @NotNull GameTerrain createTerrain(@NotNull MapModel gameMap) {
        TerrainGrid mapTerrain = gameMap.getTerrain();
        SystemContext context = this.systems.createContext(this.setup, gameMap);
        Map<TerrainLayerKey, TerrainStorage> storages = new LinkedHashMap<>();

        for (TerrainLayerKey key : this.definition.getTerrainLayers()) {
            TerrainStorage.Factory factory = this.definition.findTerrainStorage(key);

            if (factory == null) {
                continue;
            }

            GridTopology grid = key.getGrid() == TerrainLayerKey.Grid.TILES ? mapTerrain.getTileGrid() : mapTerrain.getWalkGrid();

            storages.put(key, factory.create(context, grid));
        }

        GameTerrain gameTerrain = new GameTerrain(mapTerrain, this.definition.getTerrainLayers(), storages);

        for (int index = 0; index < this.systems.getCount(); index++) {
            if (this.systems.get(index) instanceof TerrainChangeListener listener) {
                gameTerrain.addListener(listener);
            }
        }

        return gameTerrain;
    }

    private @NotNull PlayerSet findParticipants(@NotNull List<@NotNull PlayerSlot> slots) {
        PlayerSet participants = PlayerSet.none(this.players.size());

        for (PlayerSlot slot : slots) {
            if (this.isParticipant(slot)) {
                participants = participants.with(this.players.get(slot.getSlotIndex()));
            }
        }

        return participants;
    }

    /**
     * Checks whether a setup slot takes part in the game: a person or a computer plays it and it names a player of the game.
     */
    private boolean isParticipant(@NotNull PlayerSlot slot) {
        return slot.getControllerKind().isPlaying() && slot.getSlotIndex() < this.players.size();
    }

    /**
     * Creates the allocator of the pool of one kind, with a scratch slot when the definition sets one, from the definition's factory and slot
     * policy, or from the kind's pool layout, which then receives the created pool.
     */
    private <E extends Entity> @NotNull EntityAllocator<E> createAllocator(@NotNull EntityKind<E> kind, @NotNull List<@NotNull ColumnKey<?>> columns,
                                                                           @NotNull SystemContext layoutContext) {
        int capacity = this.poolCapacities.get(kind.getPoolCapacityKey());
        boolean scratchSlot = this.definition.hasScratchSlot(kind);
        PoolLayout<E> layout = this.definition.findPoolLayout(kind);

        if (layout == null) {
            return new EntityAllocator<>(capacity, 1, scratchSlot,
                                         this.definition.getEntityFactory(kind), this.definition.getSlotPolicy(kind), PoolGrowth.FIXED,
                                         columns);
        }

        EntityFactory<? extends E> factory = layout.createFactory(layoutContext);
        SlotPolicy policy = layout.createPolicy(layoutContext);
        PoolGrowth growth = layout.createGrowth(layoutContext);
        EntityAllocator<E> allocator = new EntityAllocator<>(capacity, layout.getIndexBase(), scratchSlot, factory, policy, growth, columns);

        layout.onPoolCreated(layoutContext, allocator);

        return allocator;
    }

    /**
     * Checks whether a pool has the {@link StateScope#MACHINE} scope or a shared pool holds machine state: a {@link StateScope#MACHINE} column
     * or an entity that holds it ({@link EntityPool#hasMachineState()}).
     */
    private boolean hasMachinePoolState() {
        for (int kindIndex = 0; kindIndex < this.allocators.length; kindIndex++) {
            if (this.poolScopes[kindIndex] == StateScope.MACHINE) {
                return true;
            }

            if (this.poolScopes[kindIndex] == StateScope.SHARED && this.allocators[kindIndex].getPool().hasMachineState()) {
                return true;
            }
        }

        return false;
    }

    /**
     * Checks the scope of every link column of every pool ({@link EntityLinkColumn}) and binds every reference column to the pool of its target
     * kind. The scope of a column is the later of its pool's scope and its key's.
     *
     * @throws IllegalArgumentException if a link column refers to a pool whose scope comes later than the column's, or to an unregistered kind
     */
    private void bindReferences() {
        for (int kindIndex = 0; kindIndex < this.allocators.length; kindIndex++) {
            ColumnTable table = this.allocators[kindIndex].getPool().getColumns();

            for (int index = 0; index < table.getCount(); index++) {
                if (!(table.getColumn(index) instanceof EntityLinkColumn column)) {
                    continue;
                }

                StateScope poolScope = this.poolScopes[kindIndex];
                StateScope keyScope = table.getKey(index).getScope();
                StateScope scope = keyScope.compareTo(poolScope) > 0 ? keyScope : poolScope;
                StateScope targetScope = this.poolScopes[this.indexOfKind(column.getTarget())];

                if (targetScope.compareTo(scope) > 0) {
                    throw Exceptions.newIllegalArgumentException("The {0} column {1} of the {2} pool of {3} refers to the {4} pool of {5}.",
                                                                 scope, table.getKey(index), poolScope, this.kinds[kindIndex],
                                                                 targetScope, column.getTarget());
                }

                if (column instanceof EntityRefColumn<?> reference) {
                    this.bindReference(reference);
                }
            }
        }
    }

    private <E extends Entity> void bindReference(@NotNull EntityRefColumn<E> column) {
        column.bind(this.getPool(column.getTarget()));
    }

    /**
     * Closes every attached system that implements {@link AutoCloseable}, in reverse attach order and each object once.
     *
     * @return {@code failure} with the close failures added as suppressed, or the first close failure if there was none, else {@code null}
     */
    private @Nullable Throwable closeAttachedSystems(@Nullable Throwable failure) {
        List<GameSystem> closedSystems = new ArrayList<>();
        Throwable result = failure;

        for (int index = this.systems.getAttachedCount() - 1; index >= 0; index--) {
            result = closeAttachedSystem(this.systems.get(index), closedSystems, result);
        }

        return result;
    }

    /**
     * Calls the definition's event listener factories in registration order with the context of the attached systems.
     */
    private void addEventListeners() {
        List<EventListenerFactory> factories = this.definition.getEventListenerFactories();

        if (factories.isEmpty()) {
            return;
        }

        SystemContext context = this.systems.createContext(this.setup, this.map);

        for (EventListenerFactory factory : factories) {
            factory.addListeners(context, this.events);
        }
    }

    /**
     * Runs the definition's initializers in registration order, then the map populator for a game with a map, inside an active random range.
     * Once the initializers ran, {@link #attachMap} is refused.
     */
    private void runInitializers() {
        List<GameInitializer> initializers = this.definition.getInitializers();

        if (initializers.isEmpty() && this.map == null) {
            this.creating = false;

            return;
        }

        boolean active = this.random.setActive(true);

        try {
            for (GameInitializer initializer : initializers) {
                initializer.initialize(this);
            }

            this.creating = false;

            MapModel attachedMap = this.map;

            if (attachedMap != null) {
                this.definition.getMapPopulator().populate(this, attachedMap);
            }
        } finally {
            this.creating = false;
            this.random.setActive(active);
        }
    }

    /**
     * @return the definition the game was created from
     */
    public @NotNull GameDefinition getDefinition() {
        return this.definition;
    }

    /**
     * @return the inputs the game was created from
     */
    public @NotNull GameSetup getSetup() {
        return this.setup;
    }

    /**
     * @return the pool capacities of this game: the definition's, with those of the setup replacing them
     */
    public @NotNull PoolCapacities getPoolCapacities() {
        return this.poolCapacities;
    }

    /**
     * @return the setups of the player slots, in ascending slot index order
     */
    public @NotNull List<@NotNull PlayerSlot> getPlayerSlots() {
        return this.setup.getPlayers();
    }

    /**
     * @return the players of the game in slot index order, unmodifiable
     */
    public @NotNull List<@NotNull Player> getPlayers() {
        return this.players;
    }

    /**
     * @return the number of players the player references of the state name: the player count of the setup
     */
    @Override
    public int getPlayerCount() {
        return this.players.size();
    }

    /**
     * Returns the player of a slot index.
     *
     * @param index the player slot index, {@code 0} up to {@link #getPlayerCount()} minus one
     * @return the player
     * @throws IndexOutOfBoundsException if no player has the index
     */
    @Override
    public @NotNull Player getPlayer(int index) {
        if (index < 0 || index >= this.players.size()) {
            throw Exceptions.newIndexOutOfBoundsException("No player {0}; the game has {1}.", index, this.players.size());
        }

        return this.players.get(index);
    }

    /**
     * Finds the setup slot of a player: its controller, team, colour and faction.
     *
     * @param player the player of this game
     * @return the slot of the setup whose index is the player's, or {@code null} if the setup has no slot of the player
     */
    public @Nullable PlayerSlot findSlot(@NotNull Player player) {
        return this.playerSlots[player.getIndex()];
    }

    /**
     * @return the random generator, the only source of random values of the simulation
     */
    public @NotNull DeterministicRandom getRandom() {
        return this.random;
    }

    /**
     * @return the game clock: the tick number, the game time, the paused flag and the tick rate
     */
    public @NotNull GameClock getClock() {
        return this.clock;
    }

    /**
     * @return the content of this game: the per-game type tables and the player tables
     */
    public @NotNull GameContent getContent() {
        return this.content;
    }

    /**
     * @return the tick the state is at, between two ticks: the tick of the game clock
     */
    @Override
    public int getTick() {
        return this.clock.getTick();
    }

    /**
     * @return the frozen content definition of the game
     */
    public @NotNull ContentDefinition getContentDefinition() {
        return this.definition.getContentDefinition();
    }

    /**
     * @return the content whose registries the type references of the state name: the content definition of the game
     */
    @Override
    public @NotNull TypeResolver getTypes() {
        return this.definition.getContentDefinition();
    }

    /**
     * @return the runner of the ticks
     */
    public @NotNull TickRunner getTickRunner() {
        return this.tickRunner;
    }

    /**
     * Returns the pool of an entity kind, the read view of its entities, for use in {@link GameSystem#attach}.
     *
     * @param <E>  the entity type of the kind
     * @param kind the entity kind
     * @return the pool, with the pool capacity of the kind
     * @throws IllegalArgumentException if the definition does not register the kind
     */
    public <E extends Entity> @NotNull EntityPool<E> getPool(@NotNull EntityKind<E> kind) {
        return this.getAllocator(kind).getPool();
    }

    /**
     * Returns the allocator of the pool of an entity kind to the owner of the kind, which claims it once. The unit lifecycle owns the units
     * ({@link Unit#KIND}).
     *
     * @param <E>  the entity type of the kind
     * @param kind the entity kind
     * @return the allocator of the kind's pool
     * @throws IllegalArgumentException if the definition does not register the kind
     * @throws IllegalStateException    if the allocator of the kind is already claimed
     */
    public <E extends Entity> @NotNull EntityAllocator<E> claimAllocator(@NotNull EntityKind<E> kind) {
        int index = this.indexOfKind(kind);

        if (this.claimed[index]) {
            throw Exceptions.newIllegalStateException("The allocator of the entity kind {0} is already claimed.", kind);
        }

        this.claimed[index] = true;

        return this.getAllocator(kind);
    }

    @SuppressWarnings("unchecked")
    private <E extends Entity> @NotNull EntityAllocator<E> getAllocator(@NotNull EntityKind<E> kind) {
        // The allocator at the kind's position holds entities of the kind's factory.
        return (EntityAllocator<E>) this.allocators[this.indexOfKind(kind)];
    }

    private int indexOfKind(@NotNull EntityKind<?> kind) {
        for (int index = 0; index < this.kinds.length; index++) {
            if (this.kinds[index] == kind) {
                return index;
            }
        }

        throw Exceptions.newIllegalArgumentException("The entity kind {0} is not registered.", kind);
    }

    /**
     * Checks whether the definition registers an entity kind.
     *
     * @param kind the entity kind
     * @return {@code true} if the game has a pool of the kind, {@code false} otherwise
     */
    public boolean hasPool(@NotNull EntityKind<?> kind) {
        for (EntityKind<?> registered : this.kinds) {
            if (registered == kind) {
                return true;
            }
        }

        return false;
    }

    /**
     * Returns the scope of the pool of an entity kind ({@link GameDefinition#getPoolScope}), which decides the state hashes and the snapshot part
     * that hold the pool.
     *
     * @param kind the entity kind
     * @return the scope of the pool
     * @throws IllegalArgumentException if the definition does not register the kind
     */
    public @NotNull StateScope getPoolScope(@NotNull EntityKind<?> kind) {
        return this.poolScopes[this.indexOfKind(kind)];
    }

    /**
     * @return the systems: the registered ones in registration order, and the defaults looked up so far
     */
    public @NotNull SystemSet getSystems() {
        return this.systems;
    }

    /**
     * Returns the system of a key, for use in {@link GameSystem#attach} rather than per tick: the one the mod registered, else the key's default
     * ({@link SystemKey#hasDefault()}).
     *
     * @param <S> the system type
     * @param key the key of the system
     * @return the system
     * @throws IllegalStateException if the mod registered no system under the key and the key has no default
     */
    public <S extends GameSystem> @NotNull S getSystem(@NotNull SystemKey<S> key) {
        S system = this.systems.find(key);

        if (system == null) {
            throw Exceptions.newIllegalStateException("The system {0} is not registered.", key);
        }

        return system;
    }

    /**
     * Finds the system of a key: the one the mod registered, else the key's default.
     *
     * @param <S> the system type
     * @param key the key of the system
     * @return the system, or {@code null} if the mod registered no system under the key and the key has no default
     */
    public <S extends GameSystem> @Nullable S findSystem(@NotNull SystemKey<S> key) {
        return this.systems.find(key);
    }

    /**
     * Checks whether the game has a system for a key.
     *
     * @param key the key of the system
     * @return {@code true} if the mod registered a system under the key or the key has a default, {@code false} otherwise
     */
    public boolean hasSystem(@NotNull SystemKey<?> key) {
        return this.systems.contains(key);
    }

    /**
     * @return the map of the game, or {@code null} if the game definition has no maps and the game attached none
     */
    public @Nullable MapModel findMap() {
        return this.map;
    }

    /**
     * Returns the map of the game.
     *
     * @return the map of the setup, or the map the game attached
     * @throws IllegalStateException if the game definition has no maps and the game attached none
     */
    public @NotNull MapModel getMap() {
        MapModel attachedMap = this.map;

        if (attachedMap == null) {
            throw Exceptions.newIllegalStateException("The game has no map; its definition sets no maps and it attached none.");
        }

        return attachedMap;
    }

    /**
     * @return the game's own copy of the map's terrain, or {@code null} if the game has no map
     */
    public @Nullable GameTerrain findTerrain() {
        return this.terrain;
    }

    /**
     * Returns the terrain of the game: its own copy of the map's terrain, which changes while the game runs.
     *
     * @return the terrain of the game
     * @throws IllegalStateException if the game has no map
     */
    public @NotNull GameTerrain getTerrain() {
        GameTerrain attachedTerrain = this.terrain;

        if (attachedTerrain == null) {
            throw Exceptions.newIllegalStateException("The game has no terrain; it has no map.");
        }

        return attachedTerrain;
    }

    /**
     * Attaches the map of a game that builds its map from its own setup or systems. Creates the game's terrain with the definition's terrain
     * layers ({@link #getTerrain}), subscribes every {@link TerrainChangeListener} system in registration order and runs the map populator after
     * the initializers. Called from the attach of a system or from an initializer; the systems attached before the call see no map.
     *
     * @param map the map of the game
     * @throws IllegalStateException if the game has a map already or its initializers ran
     */
    public void attachMap(@NotNull MapModel map) {
        if (!this.creating) {
            throw Exceptions.newIllegalStateException("The map of a game is attached while the game is created, up to its last initializer.");
        }

        if (this.map != null) {
            throw Exceptions.newIllegalStateException("The game has a map already.");
        }

        this.map     = map;
        this.terrain = this.createTerrain(map);
    }

    /**
     * Registers a part of the simulation state with a scope. The game holds the part in each place its state contracts and its scope name, in
     * registration order and after its own parts and pools: the state hashes for a {@link StateHashContributor} ({@link #computeStateHash()},
     * and {@link #computeSharedStateHash()} for a {@link StateScope#SHARED} part), the snapshot for a {@link SnapshotContributor}
     * ({@link #writeSnapshot}), the local section of the snapshot for a {@link LocalSnapshotContributor} ({@link #writeLocalSnapshot}) and the
     * rebuild after a restore for a {@link LocalStateRebuilder} ({@link #rebuildLocalState()}). A {@link StateScope#LOCAL} part is left out of
     * both state hashes and the shared values of the snapshot. The state hash breakdowns and the snapshot diagnostics name the part by its name
     * ({@link StateHashBreakdown}, {@link #getSnapshotPartName}).
     * <p>
     * Called from the attach of a system ({@link GameSystem#attach}). A system that registers its own state there
     * keeps its place in the system registration order, also when it replaces another system under the same key.
     *
     * @param name  the name of the part, unique in the game; not a name of the game's own parts and not starting with {@code "content "} or {@code "pool "}
     * @param part  the part, such as a system, a listener or a script machine
     * @param scope the scope of the part
     * @throws IllegalArgumentException if the part fulfils no state contract, or the part or its name is registered already or reserved
     * @throws IllegalStateException    if the systems of the game are attached
     */
    public void addStateContributor(@NotNull String name, @NotNull Object part, @NotNull StateScope scope) {
        this.requireAttaching();

        boolean stateful = part instanceof StateHashContributor || part instanceof SnapshotContributor ||
                           part instanceof LocalSnapshotContributor || part instanceof LocalStateRebuilder;

        if (!stateful) {
            throw Exceptions.newIllegalArgumentException("The state part {0} fulfils no state contract.", name);
        }

        String registeredName = this.findPartName(part);

        if (registeredName != null) {
            throw Exceptions.newIllegalArgumentException("The state part {0} is already registered as {1}.", name, registeredName);
        }

        if (this.partNames.contains(name) || isReservedPartName(name)) {
            throw Exceptions.newIllegalArgumentException("The state part name {0} is registered already or reserved.", name);
        }

        this.namedParts.add(part);
        this.partNames.add(name);

        if (scope != StateScope.LOCAL && part instanceof StateHashContributor contributor) {
            this.hashedParts.add(new HashedPart(name, contributor, scope));
        }

        if (scope != StateScope.LOCAL && part instanceof SnapshotContributor contributor) {
            this.snapshotContributors.add(contributor);
        }

        if (part instanceof LocalSnapshotContributor contributor) {
            this.localContributors.add(contributor);
        }

        if (part instanceof LocalStateRebuilder rebuilder) {
            this.localStateRebuilders.add(rebuilder);
        }
    }

    /**
     * Finds the name a part is registered under, comparing parts by identity.
     */
    private @Nullable String findPartName(@NotNull Object part) {
        for (int index = 0; index < this.namedParts.size(); index++) {
            if (this.namedParts.get(index) == part) {
                return this.partNames.get(index);
            }
        }

        return null;
    }

    private void requireAttaching() {
        if (!this.attaching) {
            throw Exceptions.newIllegalStateException("The state parts of a game are registered while its systems attach.");
        }
    }

    private void requireAttached() {
        if (this.attaching) {
            throw Exceptions.newIllegalStateException("The state hashes of a game are computed once its systems are attached.");
        }
    }

    /**
     * @return the unit bounds every system of the game shares
     */
    public @NotNull UnitBounds getUnitBounds() {
        return this.unitBounds;
    }

    /**
     * @return the player relations and shared vision, changeable during the game
     */
    public @NotNull PlayerRelations getRelations() {
        return this.relations;
    }

    /**
     * @return the game outcome: each player's standing and whether the game is over
     */
    public @NotNull GameOutcome getOutcome() {
        return this.outcome;
    }

    /**
     * @return the unit lifecycle: spawning, completing, removing and transferring units
     */
    public @NotNull UnitLifecycle getUnitLifecycle() {
        return this.unitLifecycle;
    }

    /**
     * @return the player actions that commands and computer players take
     */
    public @NotNull PlayerActions getPlayerActions() {
        return this.playerActions;
    }

    /**
     * @return the event bus of the game, where systems add their listeners in their attach and initializers while the game is created
     */
    public @NotNull EventBus getEvents() {
        return this.events;
    }

    /**
     * @return the per-tick machine inputs, which a tick that runs again reads as its first run read them
     */
    public @NotNull MachineInputRecord getMachineInputs() {
        return this.machineInputs;
    }

    /**
     * @return the journal of the client's local state writes between ticks, applied again after a restore that undid them
     */
    public @NotNull LocalActionJournal getLocalActions() {
        return this.localActions;
    }

    /**
     * @return the local snapshot parts added while the game runs, written into the local section of its snapshots after the local action journal
     */
    public @NotNull LocalSnapshotParts getLocalParts() {
        return this.localParts;
    }

    /**
     * Tests whether this part can write and read its state in its game.
     * <p>
     * The game can snapshot if every registered part of the state hashes is a snapshot contributor and every registered snapshot contributor
     * can snapshot in this game ({@link SnapshotContributor#canSnapshot()}). A game that cannot snapshot runs forward only.
     *
     * @return {@code true} if this part can write and read its state, {@code false} otherwise
     */
    @Override
    public boolean canSnapshot() {
        if (this.findUnsnapshottedPart() != null) {
            return false;
        }

        for (int index = 0; index < this.snapshotContributors.size(); index++) {
            if (!this.snapshotContributors.get(index).canSnapshot()) {
                return false;
            }
        }

        return true;
    }

    /**
     * Returns the name of a part of the game's snapshot ({@link #writeSnapshot}), for diagnostics: the kind name of a pool's allocator followed
     * by {@code " pool"}, the name of a registered part ({@link #addStateContributor}), the key name of a system, and the simple class name of
     * any other part.
     *
     * @param part the part
     * @return the name
     */
    public @NotNull String getSnapshotPartName(@NotNull SnapshotContributor part) {
        for (int index = 0; index < this.allocators.length; index++) {
            if (this.allocators[index] == part) {
                return this.kinds[index].getName() + " pool";
            }
        }

        String registeredName = this.findPartName(part);

        if (registeredName != null) {
            return registeredName;
        }

        for (int index = 0; index < this.systems.getCount(); index++) {
            if (this.systems.get(index) == part) {
                return this.systems.getKey(index).getName();
            }
        }

        return part.getClass().getSimpleName();
    }

    /**
     * Checks whether the game has a {@link StateScope#MACHINE} pool, a {@link StateScope#MACHINE} column or an entity that holds machine state
     * in a shared pool ({@link EntityPool#hasMachineState()}), a {@link StateScope#MACHINE} column of a content table
     * ({@link GameContent#hasMachineState()}), a registered {@link StateScope#MACHINE} part or a registered shared part that holds machine state
     * ({@link #addStateContributor}, {@link StateHashContributor#hasMachineState()}). The game checks once, after its systems are attached.
     *
     * @return {@code true} if the shared state hash leaves a part of the full one out, {@code false} otherwise
     * @throws IllegalStateException if the systems of the game are attaching
     */
    public boolean hasMachineState() {
        this.requireAttached();

        return this.hashParts.hasMachineState();
    }

    /**
     * Computes the shared state hash: the full state hash without the {@link StateScope#MACHINE} pools and parts and without the machine
     * state of the other parts, such as their {@link StateScope#MACHINE} columns ({@link #hasMachineState()}), the same on every machine that
     * runs the game with the same inputs. Allocates nothing.
     *
     * @return the shared state hash
     * @throws IllegalStateException if the systems of the game are attaching
     */
    public long computeSharedStateHash() {
        return this.computeStateHash(StateScope.SHARED);
    }

    /**
     * Computes the state hash of the state.
     * <p>
     * Mixes the parts in the order of the class description and allocates nothing.
     *
     * @return the state hash
     * @throws IllegalStateException if the systems of the game are attaching
     */
    @Override
    public long computeStateHash() {
        return this.computeStateHash(StateScope.MACHINE);
    }

    /**
     * Computes a state hash in a pass of a scope: {@link StateScope#SHARED} for the shared state hash, {@link StateScope#MACHINE} for the full
     * one. The pass mixes the pools and registered parts of the scope or an earlier one, each part as the pass holds it. The shared state hash,
     * and the full one of a game without machine state, keeps the hash of each part alone, taken in the same pass, for the breakdown
     * ({@link #computeSharedStateHashBreakdown(long)}, {@link StateHashPartsRecorder}).
     */
    private long computeStateHash(@NotNull StateScope scope) {
        this.requireAttached();

        StateHash hash = this.stateHash.reset();
        StateHashPartsRecorder recorder = this.hashParts;
        GameTerrain gameTerrain = this.terrain;

        recorder.startPass(scope);

        this.clock.contributeStateHash(hash, scope);
        recorder.endPart(hash, CLOCK_HASH_PART, this.clock);
        this.random.contributeStateHash(hash, scope);
        recorder.endPart(hash, RANDOM_HASH_PART, this.random);
        this.content.contributeStateHash(hash, scope);
        recorder.endPart(hash, CONTENT_HASH_PART, this.content);
        this.relations.contributeStateHash(hash, scope);
        recorder.endPart(hash, RELATIONS_HASH_PART, this.relations);
        this.outcome.contributeStateHash(hash, scope);
        recorder.endPart(hash, OUTCOME_HASH_PART, this.outcome);
        this.events.contributeStateHash(hash, scope);
        recorder.endPart(hash, EVENTS_HASH_PART, this.events);

        if (gameTerrain != null) {
            gameTerrain.contributeStateHash(hash, scope);
            recorder.endPart(hash, TERRAIN_HASH_PART, gameTerrain);
        }

        for (int index = 0; index < this.allocators.length; index++) {
            if (this.poolScopes[index].compareTo(scope) <= 0) {
                EntityPool<?> pool = this.allocators[index].getPool();

                pool.contributeStateHash(hash, scope);
                recorder.endPart(hash, this.poolHashPartNames[index], pool);
            }
        }

        for (int index = 0; index < this.hashedParts.size(); index++) {
            HashedPart part = this.hashedParts.get(index);

            if (part.getScope().compareTo(scope) <= 0) {
                StateHashContributor contributor = part.getContributor();

                contributor.contributeStateHash(hash, scope);
                recorder.endPart(hash, part.getName(), contributor);
            }
        }

        recorder.endPass(hash);

        return hash.getValue();
    }

    /**
     * Computes the shared state hash with the hash of each of its parts, in the order of the shared state hash: {@code clock}, {@code random},
     * {@code content}, {@code relations}, {@code outcome}, {@code events} and {@code terrain} (for a game with terrain), then {@code pool <kind name>} for each
     * {@link StateScope#SHARED} pool, {@code lifecycle} and the registered name of each shared registered part. After {@code content} come its
     * tables and their shared columns, each hashed alone as the shared state hash holds it: {@code content <kind name>} for the type table of
     * each content kind, then {@code content player <kind name>} for each player table, each table followed by
     * {@code <table name> <property name>} for each of its {@link StateScope#SHARED} columns. The parts a registered part names of its own hash
     * are left out ({@link #computeDetailedSharedStateHashBreakdown()}). Changes no state.
     *
     * @return the created breakdown of the current state
     * @throws IllegalStateException if the systems of the game are attaching
     */
    public @NotNull StateHashBreakdown computeSharedStateHashBreakdown() {
        return this.computeSharedStateHashBreakdown(this.computeSharedStateHash());
    }

    /**
     * Computes the hash of each part of the shared state hash as {@link #computeSharedStateHashBreakdown()} does, with the shared state hash of
     * the current state taken already, such as the hash a prepared tick keeps
     * ({@link Simulation#computeSharedTickHash()}). Changes no state.
     * <p>
     * The parts other than the content tables and their columns come from the last state hash pass that hashed each of them alone, the shared
     * one or the full one of a game without machine state ({@link #hasMachineState()}), if it gave the same hash; otherwise the shared state
     * hash is computed again.
     *
     * @param sharedStateHash the shared state hash of the current state ({@link #computeSharedStateHash()})
     * @return the created breakdown of the current state
     * @throws IllegalStateException if the systems of the game are attaching
     */
    @ApiStatus.Internal
    public @NotNull StateHashBreakdown computeSharedStateHashBreakdown(long sharedStateHash) {
        return this.createSharedStateHashBreakdown(sharedStateHash, HashPartDetail.PARTS);
    }

    /**
     * Computes the shared state hash with the hash of each of its parts as {@link #computeSharedStateHashBreakdown()} does, each shared column
     * of a player table followed by the values of each player, named {@code <column part name> player <slot index>}, and each shared
     * registered part that names the parts of its hash ({@link StateHashPartContributor}) followed by those parts, each named
     * {@code <registered name> <part name>}. Hashes every named part alone, so it costs more than the breakdown without them. Changes no state.
     *
     * @return the created breakdown of the current state
     * @throws IllegalStateException if the systems of the game are attaching
     */
    public @NotNull StateHashBreakdown computeDetailedSharedStateHashBreakdown() {
        return this.createSharedStateHashBreakdown(this.computeSharedStateHash(), HashPartDetail.DETAILED);
    }

    /**
     * Computes the full state hash with the hash of each of its parts, in the order of the full state hash, each hashed alone as the full state
     * hash holds it ({@link StateScope#MACHINE}): the parts of {@link #computeDetailedSharedStateHashBreakdown()} under the same names, with the
     * {@link StateScope#MACHINE} pools, columns and registered parts among them, and each registered part that names the parts of its hash
     * ({@link StateHashPartContributor}) followed by those parts. Hashes every part alone and keeps nothing, so it costs more than the full state
     * hash. Changes no state.
     *
     * @return the created breakdown of the current state
     * @throws IllegalStateException if the systems of the game are attaching
     */
    public @NotNull StateHashBreakdown computeDetailedStateHashBreakdown() {
        long stateHash = this.computeStateHash();
        List<ContentKind<?>> contentKinds = this.content.getDefinition().getKinds();
        int capacity = FIXED_HASH_PART_COUNT + this.countContentHashParts(contentKinds) + this.allocators.length + this.hashedParts.size();
        StateHashParts parts = new StateHashParts(capacity, StateScope.MACHINE);

        parts.add(CLOCK_HASH_PART, this.clock);
        parts.add(RANDOM_HASH_PART, this.random);
        parts.add(CONTENT_HASH_PART, this.content);

        this.addContentHashParts(parts, HashPartDetail.DETAILED);

        parts.add(RELATIONS_HASH_PART, this.relations);
        parts.add(OUTCOME_HASH_PART, this.outcome);
        parts.add(EVENTS_HASH_PART, this.events);

        GameTerrain gameTerrain = this.terrain;

        if (gameTerrain != null) {
            parts.add(TERRAIN_HASH_PART, gameTerrain);
        }

        for (int index = 0; index < this.allocators.length; index++) {
            if (this.poolScopes[index].compareTo(StateScope.MACHINE) <= 0) {
                parts.add(POOL_HASH_PART_PREFIX + this.kinds[index].getName(), this.allocators[index].getPool());
            }
        }

        for (int index = 0; index < this.hashedParts.size(); index++) {
            HashedPart part = this.hashedParts.get(index);

            parts.add(part.getName(), part.getContributor());

            HashPartDetail.DETAILED.addNamedParts(parts, part.getName(), part.getContributor());
        }

        return parts.createBreakdown(stateHash);
    }

    /**
     * Creates the breakdown of the current state with its shared state hash, from the parts the last shared pass kept, each followed by the
     * parts of the detail below it.
     */
    private @NotNull StateHashBreakdown createSharedStateHashBreakdown(long sharedStateHash, @NotNull HashPartDetail detail) {
        this.requireAttached();

        if (!this.hashParts.holds(sharedStateHash)) {
            this.computeSharedStateHash();
        }

        List<ContentKind<?>> contentKinds = this.content.getDefinition().getKinds();
        int capacity = FIXED_HASH_PART_COUNT + this.countContentHashParts(contentKinds) + this.allocators.length + this.sharedPartCount;
        StateHashParts parts = new StateHashParts(capacity, StateScope.SHARED);

        for (StateHashPartsRecorder.KeptPart kept : this.hashParts.getKeptParts()) {
            parts.add(kept.getName(), kept.getHash());

            if (kept.getContributor() == this.content) {
                this.addContentHashParts(parts, detail);
            } else {
                detail.addNamedParts(parts, kept.getName(), kept.getContributor());
            }
        }

        return parts.createBreakdown(sharedStateHash);
    }

    /**
     * Counts the largest number of content parts of a state hash breakdown without the parts of each player: each type and player table of
     * the kinds, and each column of those tables.
     */
    private int countContentHashParts(@NotNull List<@NotNull ContentKind<?>> kinds) {
        int count = 0;

        for (ContentKind<?> kind : kinds) {
            count += 2 + this.content.getTable(kind).getColumnCount() + this.content.getPlayerTable(kind).getColumnCount();
        }

        return count;
    }

    /**
     * Appends the content tables to a breakdown under construction: the type table of each content kind, then the player table of each.
     */
    private void addContentHashParts(@NotNull StateHashParts parts, @NotNull HashPartDetail detail) {
        List<ContentKind<?>> contentKinds = this.content.getDefinition().getKinds();

        for (ContentKind<?> kind : contentKinds) {
            this.addTableHashParts(parts, CONTENT_HASH_PART_PREFIX + kind.getName(), this.content.getTable(kind));
        }

        for (ContentKind<?> kind : contentKinds) {
            PlayerTable<?> table = this.content.getPlayerTable(kind);
            String name = CONTENT_PLAYER_HASH_PART_PREFIX + kind.getName();

            parts.add(name, table);

            for (TypeProperty<?> property : table.getColumnProperties()) {
                if (property.getScope().compareTo(parts.getScope()) <= 0) {
                    String columnName = name + " " + property.getName();

                    parts.add(columnName, table.computeColumnStateHash(property));
                    detail.addPlayerParts(parts, columnName, table, property, this.players);
                }
            }
        }
    }

    /**
     * Appends one content table to a breakdown under construction: the table as the pass of the breakdown holds it, then each column the pass
     * holds, named after the table and the property of the column.
     */
    private void addTableHashParts(@NotNull StateHashParts parts, @NotNull String name, @NotNull PropertyTable<?> table) {
        parts.add(name, table);

        for (TypeProperty<?> property : table.getColumnProperties()) {
            if (property.getScope().compareTo(parts.getScope()) <= 0) {
                parts.add(name + " " + property.getName(), table.computeColumnStateHash(property));
            }
        }
    }

    /**
     * Writes this part of the simulation state.
     * <p>
     * Writes the parts of the game in the order of the class description.
     *
     * @param writer the writer of the snapshot
     * @throws IllegalStateException if the game cannot snapshot ({@link #canSnapshot()}) or a pool's scratch slot is held ({@link EntityPool#acquireScratch()})
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        this.checkSnapshot();

        writer.writePart(this.clock);
        writer.writePart(this.random);
        writer.writePart(this.content);
        writer.writePart(this.relations);
        writer.writePart(this.outcome);
        writer.writePart(this.events);

        GameTerrain gameTerrain = this.terrain;

        if (writer.writePresence(gameTerrain)) {
            writer.writePart(gameTerrain);
        }

        for (int index = 0; index < this.allocators.length; index++) {
            if (this.poolScopes[index] != StateScope.LOCAL) {
                writer.writePart(this.allocators[index]);
            }
        }

        for (int index = 0; index < this.snapshotContributors.size(); index++) {
            writer.writePart(this.snapshotContributors.get(index));
        }
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     * <p>
     * Reads the parts of the game in the order of {@link #writeSnapshot}, each as one part ({@link StateSnapshotReader#readPart}). The local
     * state stays as it is until {@link #rebuildLocalState()}.
     *
     * @param reader the reader of the snapshot
     * @throws IOException           if the snapshot ends early or its values do not fit this game
     * @throws IllegalStateException if the game cannot snapshot ({@link #canSnapshot()})
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        this.checkSnapshot();

        reader.readPart(this.clock);
        reader.readPart(this.random);
        reader.readPart(this.content);
        reader.readPart(this.relations);
        reader.readPart(this.outcome);
        reader.readPart(this.events);

        GameTerrain gameTerrain = this.terrain;

        if (reader.readPresence(gameTerrain, "terrain")) {
            reader.readPart(gameTerrain);
        }

        for (int index = 0; index < this.allocators.length; index++) {
            if (this.poolScopes[index] != StateScope.LOCAL) {
                reader.readPart(this.allocators[index]);
            }
        }

        for (int index = 0; index < this.snapshotContributors.size(); index++) {
            reader.readPart(this.snapshotContributors.get(index));
        }
    }

    /**
     * Writes the local values of this part into the local section of a state snapshot.
     * <p>
     * Writes the registered {@link LocalSnapshotContributor} parts ({@link #addStateContributor}), then the position of the local action journal,
     * then the parts added while the game runs ({@link #getLocalParts()}).
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeLocalSnapshot(@NotNull StateSnapshotWriter writer) {
        for (int index = 0; index < this.localContributors.size(); index++) {
            this.localContributors.get(index).writeLocalSnapshot(writer);
        }

        this.localActions.writeLocalSnapshot(writer);
        this.localParts.writeLocalSnapshot(writer);
    }

    /**
     * Reads the local values of this part back from the local section of a state snapshot, replacing the current values.
     * <p>
     * Reads in the order of {@link #writeLocalSnapshot}. The rest of the local state stays as it is until {@link #rebuildLocalState()}.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the local section ends early or its values do not fit this game
     */
    @Override
    public void readLocalSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        for (int index = 0; index < this.localContributors.size(); index++) {
            this.localContributors.get(index).readLocalSnapshot(reader);
        }

        this.localActions.readLocalSnapshot(reader);
        this.localParts.readLocalSnapshot(reader);
    }

    /**
     * Checks that the game can write and read a state snapshot ({@link #canSnapshot()}), naming the first part that keeps it from one.
     *
     * @throws IllegalStateException if a part contributes to the state hash but not to the snapshot, or cannot write and read its state in this game
     */
    private void checkSnapshot() {
        StateHashContributor unsnapshotted = this.findUnsnapshottedPart();

        if (unsnapshotted != null) {
            throw Exceptions.newIllegalStateException("The part {0} contributes to the state hash but not to the state snapshot.", unsnapshotted);
        }

        for (int index = 0; index < this.snapshotContributors.size(); index++) {
            SnapshotContributor contributor = this.snapshotContributors.get(index);

            if (!contributor.canSnapshot()) {
                throw Exceptions.newIllegalStateException("The part {0} cannot write or read its state in this game.", contributor);
            }
        }
    }

    /**
     * Finds the first registered part of the state hashes that is no snapshot contributor.
     */
    private @Nullable StateHashContributor findUnsnapshottedPart() {
        for (int index = 0; index < this.hashedParts.size(); index++) {
            StateHashContributor contributor = this.hashedParts.get(index).getContributor();

            if (!(contributor instanceof SnapshotContributor)) {
                return contributor;
            }
        }

        return null;
    }

    /**
     * Rebuilds the local state outside the snapshot from the shared state just read by an unchecked restore
     * ({@link StateSnapshotBuffer#restore(SnapshotSubject, boolean)}).
     * <p>
     * Calls every registered {@link LocalStateRebuilder} in registration order ({@link #addStateContributor}), then clears a tick runner
     * failure at the restored tick or a later one ({@link TickRunner#onRestore}).
     */
    @Override
    public void rebuildLocalState() {
        for (int index = 0; index < this.localStateRebuilders.size(); index++) {
            this.localStateRebuilders.get(index).rebuildLocalState();
        }

        this.tickRunner.onRestore(this.clock.getTick());
    }

    /**
     * Rebuilds the local state as {@link #rebuildLocalState()} does after a checked restore, then checks that the state hash is still the
     * captured one.
     * <p>
     * Checks the state hash after each registered {@link LocalStateRebuilder}. A game without one computes no hash.
     *
     * @param capturedHash the state hash of the captured game
     * @throws IllegalStateException if the rebuild changed the state hash
     */
    @Override
    public void rebuildLocalState(long capturedHash) {
        for (int index = 0; index < this.localStateRebuilders.size(); index++) {
            LocalStateRebuilder rebuilder = this.localStateRebuilders.get(index);

            rebuilder.rebuildLocalState();

            long rebuiltHash = this.computeStateHash();

            if (rebuiltHash != capturedHash) {
                throw Exceptions.newIllegalStateException("The part {0} changed the state hash from {1} to {2} when it rebuilt its local state.",
                                                          rebuilder, Long.toHexString(capturedHash), Long.toHexString(rebuiltHash));
            }
        }

        this.tickRunner.onRestore(this.clock.getTick());
    }

    /**
     * Closes every system that implements {@link AutoCloseable}, in reverse attach order and each object once. The caller runs no tick
     * afterwards; the state stays readable as far as the systems keep it. A second close does nothing.
     * <p>
     * A system that fails to close does not keep the others open: the first failure is thrown after all of them, the later ones added as
     * suppressed.
     *
     * @throws IllegalStateException if the first failure is a checked exception; a runtime exception or an error is thrown as it is
     */
    @Override
    public void close() {
        if (this.closed) {
            return;
        }

        this.closed = true;

        Throwable failure = this.closeAttachedSystems(null);

        if (failure instanceof RuntimeException exception) {
            throw exception;
        }

        if (failure instanceof Error error) {
            throw error;
        }

        if (failure != null) {
            throw Exceptions.newIllegalStateException(failure, "A system of the game failed to close.");
        }
    }
}
