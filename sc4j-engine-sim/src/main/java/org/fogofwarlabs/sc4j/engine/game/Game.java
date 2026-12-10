package org.fogofwarlabs.sc4j.engine.game;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnScope;
import org.fogofwarlabs.sc4j.engine.column.ColumnTable;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.table.GameContent;
import org.fogofwarlabs.sc4j.engine.content.type.TypeResolver;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.entity.EntityFactory;
import org.fogofwarlabs.sc4j.engine.entity.EntityKind;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.*;
import org.fogofwarlabs.sc4j.engine.game.system.*;
import org.fogofwarlabs.sc4j.engine.game.tick.GameClock;
import org.fogofwarlabs.sc4j.engine.game.tick.TickRunner;
import org.fogofwarlabs.sc4j.engine.hook.HookList;
import org.fogofwarlabs.sc4j.engine.hook.HookPoint;
import org.fogofwarlabs.sc4j.engine.hook.HookTable;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycleListener;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.player.PlayerSet;
import org.fogofwarlabs.sc4j.engine.pool.PoolCapacities;
import org.fogofwarlabs.sc4j.engine.random.DeterministicRandom;
import org.fogofwarlabs.sc4j.engine.spatial.UnitBounds;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.*;
import org.fogofwarlabs.sc4j.engine.terrain.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.*;

/**
 * Holds one running game: the composition root of the simulation. It owns the parts and exposes them; the rules are in the systems and tick
 * phases the mod registered.
 * <p>
 * {@link #create} builds the parts in this order: pool capacities (the definition's, replaced by the setup's), random generator, game clock,
 * content tables, players, player relations, map ({@link #findMap}), systems, terrain ({@link #getTerrain}), unit bounds, column declarations
 * ({@link GameSystem#declareColumns}), pools, reference column bindings, hooks, game outcome, unit lifecycle, player actions, tick phases and
 * tick runner. It then attaches the systems and the hooks that are systems, runs the definition's initializers and, for a game with a map, the
 * map populator ({@link org.fogofwarlabs.sc4j.engine.map.MapPopulator}). Each step over systems, hooks or entity kinds follows registration
 * order. A game that builds its own map attaches it during creation ({@link #attachMap}).
 * <p>
 * The player relations start from the setup: the players of non-neutral slots are allies with shared vision within a team and enemies across
 * teams; every other pair is neutral. The players of non-neutral slots are the participants of the game outcome.
 * <p>
 * A system is reached by its key ({@link #getSystem}, {@link #findSystem}) in {@link GameSystem#attach}, not per tick. The definition registers
 * a default for every required engine system the mod leaves out ({@link GameDefinition.Builder#build()}).
 * <p>
 * {@link #computeStateHash()} mixes the game clock, the random generator state, the content tables, the player relations, the game outcome, the
 * terrain, the pools in kind registration order and the {@link StateHashContributor} systems in registration order. Taken between ticks with the
 * clock at tick {@code n}, it is the state hash of tick {@code n}. {@link #computeSharedStateHash()} leaves out the {@link PoolScope#MACHINE}
 * pools and the {@link SystemScope#MACHINE} systems ({@link #hasMachineState()}).
 * <p>
 * {@link #writeSnapshot} writes the same parts in the same order, each as one part ({@link StateSnapshotWriter#writePart}), with the
 * {@link SnapshotContributor} systems last. A system that contributes to the state hash but not to the snapshot, or cannot snapshot in this
 * game ({@link SnapshotContributor#canSnapshot()}), makes the game unable to snapshot.
 * <p>
 * Both state hashes and the shared snapshot leave out the {@link PoolScope#LOCAL} pools and the {@link ColumnScope#LOCAL} columns; a restore
 * keeps them. {@link #create} rejects a shared column that refers to a pool of a later scope. The local section of the snapshot
 * ({@link #writeLocalSnapshot}) holds the {@link ColumnScope#RESTORED_LOCAL} columns, the {@link LocalSnapshotContributor} systems and the
 * position of the local action journal ({@link #getLocalActions()}). After a restore, every {@link LocalStateRebuilder} brings its local state in
 * line ({@link #rebuildLocalState()}).
 * <p>
 * The game also keeps the per-tick machine inputs ({@link #getMachineInputs()}) and the local action journal, which its
 * {@link org.fogofwarlabs.sc4j.engine.simulation.Simulation} drives across restores.
 */
public final class Game implements SnapshotSubject {
    /**
     * Collects the columns of the pools of a new game: the columns of the definition, then those the systems declare.
     */
    private static final class PoolColumns implements ColumnRegistrar {
        private final @NotNull ContentDefinition content;

        private final @NotNull List<@NotNull EntityKind<?>> kinds;
        private final @NotNull List<@NotNull List<@NotNull ColumnKey<?>>> columns;

        /**
         * Creates a {@link PoolColumns} instance with the columns of the definition.
         *
         * @param definition the definition of the new game
         */
        PoolColumns(@NotNull GameDefinition definition) {
            this.content = definition.getContentDefinition();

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
     * Creates a {@link Game} instance from a definition and a setup in the order of the class description, attaches its systems and hooks and
     * runs the definition's initializers ({@link GameInitializer}) in registration order inside an active random range.
     * <p>
     * The definition or setup is rejected if a phase system, a column's entity kind or a referenced content type is not registered, a shared
     * column refers to a pool of a later scope ({@link PoolScope}), a {@link SystemScope#MACHINE} system contributes to no state hash, or a
     * zero-based pool has a scratch slot.
     * <p>
     * A failure after the attach began closes every attached system and hook system that implements {@link AutoCloseable}, the failing one
     * included, in reverse attach order; close failures are added as suppressed. A created game closes none of its systems.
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
            game.systems.attach(game);
            game.hooks.attach(game);
            game.runInitializers();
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
     * Closes an attached system or hook once if it is a system that implements {@link AutoCloseable}. A close failure is added to
     * {@code failure} as suppressed.
     */
    private static void closeAttachedSystem(@NotNull Object attached, @NotNull List<@NotNull Object> closed, @NotNull Throwable failure) {
        if (!(attached instanceof GameSystem) || !(attached instanceof AutoCloseable closeable) ||
            closed.stream().anyMatch(other -> other == attached)) {
            return;
        }

        closed.add(attached);

        try {
            closeable.close();
        } catch (Exception | Error closeFailure) {
            if (closeFailure instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }

            failure.addSuppressed(closeFailure);
        }
    }

    /**
     * Collects the systems of a type, such as the state hash contributors, in registration order.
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

    /**
     * Collects the systems that contribute to the shared state hash in registration order: every {@link StateHashContributor} of the
     * {@link SystemScope#SHARED} scope ({@link GameDefinition#getSystemScope}).
     *
     * @throws IllegalArgumentException if the definition sets the {@link SystemScope#MACHINE} scope for a system that contributes to no state hash
     */
    private static @NotNull List<@NotNull StateHashContributor> collectSharedContributors(@NotNull GameDefinition definition,
                                                                                          @NotNull SystemSet systems) {
        List<StateHashContributor> collected = new ArrayList<>();

        for (int index = 0; index < systems.getCount(); index++) {
            GameSystem system = systems.get(index);
            SystemScope scope = definition.getSystemScope(systems.getKey(index));

            if (!(system instanceof StateHashContributor contributor)) {
                if (scope != SystemScope.SHARED) {
                    throw Exceptions.newIllegalArgumentException("The system {0} has the {1} scope but contributes to no state hash.", system, scope);
                }

                continue;
            }

            if (scope == SystemScope.SHARED) {
                collected.add(contributor);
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
    private final @NotNull PoolScope @NotNull [] poolScopes;
    private final boolean @NotNull [] localPools;
    private final boolean @NotNull [] nonSharedPools;
    private final boolean machineState;

    private final @NotNull SystemSet systems;
    private final @NotNull StateHashContributor @NotNull [] systemContributors;
    private final @NotNull StateHashContributor @NotNull [] sharedContributors;
    private final @NotNull LocalSnapshotContributor @NotNull [] localContributors;
    private final @NotNull LocalStateRebuilder @NotNull [] localStateRebuilders;

    private final @NotNull HookTable hooks;
    private final @NotNull GameOutcome outcome;
    private final @NotNull UnitLifecycle unitLifecycle;
    private final @NotNull PlayerActions playerActions;
    private final @NotNull TickRunner tickRunner;

    private final @NotNull StateHash stateHash;

    private final @NotNull MachineInputRecord machineInputs;
    private final @NotNull LocalActionJournal localActions;

    private boolean creating;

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

        this.relations = new PlayerRelations(this.players);

        this.setRelations(setup.getPlayers());

        this.map = definition.findMap(setup);

        this.systems              = definition.createSystems(setup, this.map);
        this.systemContributors   = collectSystems(this.systems, StateHashContributor.class).toArray(new StateHashContributor[0]);
        this.sharedContributors   = collectSharedContributors(definition, this.systems).toArray(new StateHashContributor[0]);
        this.localContributors    = collectSystems(this.systems, LocalSnapshotContributor.class).toArray(new LocalSnapshotContributor[0]);
        this.localStateRebuilders = collectSystems(this.systems, LocalStateRebuilder.class).toArray(new LocalStateRebuilder[0]);

        this.terrain    = this.map != null ? this.createTerrain(this.map) : null;
        this.unitBounds = definition.getUnitBounds().create(this);

        PoolColumns columns = new PoolColumns(definition);

        for (int index = 0; index < this.systems.getCount(); index++) {
            this.systems.get(index).declareColumns(columns);
        }

        this.kinds          = definition.getEntityKinds().toArray(new EntityKind<?>[0]);
        this.allocators     = new EntityAllocator<?>[this.kinds.length];
        this.claimed        = new boolean[this.kinds.length];
        this.poolScopes     = new PoolScope[this.kinds.length];
        this.localPools     = new boolean[this.kinds.length];
        this.nonSharedPools = new boolean[this.kinds.length];

        SystemContext layoutContext = this.systems.createContext(setup, this.map);

        for (int index = 0; index < this.kinds.length; index++) {
            this.allocators[index]     = this.createAllocator(this.kinds[index], columns.getColumns(index), layoutContext);
            this.poolScopes[index]     = definition.getPoolScope(this.kinds[index]);
            this.localPools[index]     = this.poolScopes[index] == PoolScope.LOCAL;
            this.nonSharedPools[index] = this.poolScopes[index] != PoolScope.SHARED;
        }

        this.machineState = Arrays.asList(this.poolScopes).contains(PoolScope.MACHINE) ||
                            this.sharedContributors.length < this.systemContributors.length;

        this.bindReferences();

        this.hooks         = definition.createHooks(setup, this.map, this.systems);
        this.outcome       = new GameOutcome(this.findParticipants(setup.getPlayers()), this.hooks.get(GameOutcome.PLAYER_DECIDED));
        this.unitLifecycle = new UnitLifecycle(this.claimAllocator(Unit.KIND), this.content, this.clock, definition.isCountingUnits(),
                                               collectSystems(this.systems, UnitLifecycleListener.class));
        this.playerActions = new PlayerActions(this);
        this.tickRunner    = new TickRunner(this, definition.createTickPhases(this.systems));

        this.stateHash = new StateHash();

        List<MachineInputSource> inputSources = collectSystems(this.systems, MachineInputSource.class);

        this.machineInputs = new MachineInputRecord(definition.getContentDefinition(), this.players, inputSources);
        this.localActions  = new LocalActionJournal(this);

        this.creating = true;
    }

    /**
     * Sets the relations of the players of the setup slots that are not neutral: allies sharing their vision within a team, enemies across
     * teams.
     */
    private void setRelations(@NotNull List<@NotNull PlayerSlot> slots) {
        for (PlayerSlot slot : slots) {
            for (PlayerSlot otherSlot : slots) {
                if (slot == otherSlot || !this.isParticipant(slot) || !this.isParticipant(otherSlot)) {
                    continue;
                }

                Player player = this.players.get(slot.getSlotIndex());
                Player otherPlayer = this.players.get(otherSlot.getSlotIndex());
                boolean allied = slot.getTeam() == otherSlot.getTeam();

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
     * Checks whether a setup slot takes part in the game: it is not neutral and names a player of the game.
     */
    private boolean isParticipant(@NotNull PlayerSlot slot) {
        return slot.getControllerKind() != ControllerKind.NEUTRAL && slot.getSlotIndex() < this.players.size();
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
     * Binds every reference column of every pool to the pool of its target kind.
     *
     * @throws IllegalArgumentException if a shared column refers to a pool whose scope comes later than its own pool's ({@link PoolScope})
     */
    private void bindReferences() {
        for (int kindIndex = 0; kindIndex < this.allocators.length; kindIndex++) {
            ColumnTable table = this.allocators[kindIndex].getPool().getColumns();

            for (int index = 0; index < table.getCount(); index++) {
                if (!(table.getColumn(index) instanceof EntityRefColumn<?> column)) {
                    continue;
                }

                PoolScope scope = this.poolScopes[kindIndex];
                PoolScope targetScope = this.poolScopes[this.indexOfKind(column.getTarget())];

                if (!column.getKey().isLocal() && targetScope.compareTo(scope) > 0) {
                    throw Exceptions.newIllegalArgumentException("The shared column {0} of the {1} pool of {2} refers to the {3} pool of {4}.",
                                                                 column.getKey(), scope, this.kinds[kindIndex], targetScope, column.getTarget());
                }

                this.bindReference(column);
            }
        }
    }

    private <E extends Entity> void bindReference(@NotNull EntityRefColumn<E> column) {
        column.bind(this.getPool(column.getTarget()));
    }

    /**
     * Closes every attached system and every attached hook that is a system and implements {@link AutoCloseable}, in reverse attach order and
     * each object once. Close failures are added to {@code failure} as suppressed.
     */
    private void closeAttachedSystems(@NotNull Throwable failure) {
        List<Object> closed = new ArrayList<>();

        for (int index = this.hooks.getAttachedCount() - 1; index >= 0; index--) {
            closeAttachedSystem(this.hooks.get(index), closed, failure);
        }

        for (int index = this.systems.getAttachedCount() - 1; index >= 0; index--) {
            closeAttachedSystem(this.systems.get(index), closed, failure);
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
     * Finds the setup slot of a player: its controller, team, color and faction.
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
    public @NotNull PoolScope getPoolScope(@NotNull EntityKind<?> kind) {
        return this.poolScopes[this.indexOfKind(kind)];
    }

    /**
     * @return the systems in registration order
     */
    public @NotNull SystemSet getSystems() {
        return this.systems;
    }

    /**
     * Returns a system the mod registered, for use in {@link GameSystem#attach} rather than per tick.
     *
     * @param <S> the system type
     * @param key the key of the system
     * @return the system
     * @throws IllegalStateException if the mod registered no system under the key
     */
    public <S extends GameSystem> @NotNull S getSystem(@NotNull SystemKey<S> key) {
        S system = this.systems.find(key);

        if (system == null) {
            throw Exceptions.newIllegalStateException("The system {0} is not registered.", key);
        }

        return system;
    }

    /**
     * Finds a system the mod may have registered.
     *
     * @param <S> the system type
     * @param key the key of the system
     * @return the system, or {@code null} if the mod registered no system under the key
     */
    public <S extends GameSystem> @Nullable S findSystem(@NotNull SystemKey<S> key) {
        return this.systems.find(key);
    }

    /**
     * Checks whether the mod registered a system.
     *
     * @param key the key of the system
     * @return {@code true} if the key is registered, {@code false} otherwise
     */
    public boolean hasSystem(@NotNull SystemKey<?> key) {
        return this.systems.find(key) != null;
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
     * the initializers. Called from the attach of a system or hook or from an initializer; the systems attached before the call see no map.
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
     * Returns the hooks of a point, for use in {@link GameSystem#attach} rather than per tick.
     *
     * @param <H>   the hook interface
     * @param point the hook point
     * @return the hooks of the point in registration order, empty if the mod registered none
     */
    public <H> @NotNull HookList<H> getHooks(@NotNull HookPoint<H> point) {
        return this.hooks.get(point);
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
     * Tests whether this part can write and read its state in its game.
     * <p>
     * The game can snapshot if every system that contributes to the state hash contributes to the snapshot and can snapshot in this game
     * ({@link SnapshotContributor#canSnapshot()}). A game that cannot snapshot runs forward only.
     *
     * @return {@code true} if this part can write and read its state, {@code false} otherwise
     */
    @Override
    public boolean canSnapshot() {
        for (int index = 0; index < this.systems.getCount(); index++) {
            if (!SnapshotContributor.isSnapshotReady(this.systems.get(index))) {
                return false;
            }
        }

        return true;
    }

    /**
     * Computes the state hash of the state.
     * <p>
     * Mixes the parts in the order of the class description and allocates nothing.
     *
     * @return the state hash
     */
    @Override
    public long computeStateHash() {
        return this.computeStateHash(this.localPools, this.systemContributors);
    }

    /**
     * Computes the shared state hash: the full state hash without the {@link PoolScope#MACHINE} pools and the {@link SystemScope#MACHINE}
     * systems, the same on every machine that runs the game with the same inputs. Allocates nothing.
     *
     * @return the shared state hash
     */
    public long computeSharedStateHash() {
        return this.computeStateHash(this.nonSharedPools, this.sharedContributors);
    }

    /**
     * Checks whether the game has a {@link PoolScope#MACHINE} pool or a {@link SystemScope#MACHINE} system.
     *
     * @return {@code true} if the shared state hash leaves a part of the full one out, {@code false} otherwise
     */
    public boolean hasMachineState() {
        return this.machineState;
    }

    /**
     * Computes a state hash without the left out pools and with the given systems.
     */
    private long computeStateHash(boolean @NotNull [] leftOutPools, @NotNull StateHashContributor @NotNull [] contributors) {
        StateHash hash = this.stateHash.reset();

        this.clock.contributeStateHash(hash);
        this.random.contributeStateHash(hash);
        this.content.contributeStateHash(hash);
        this.relations.contributeStateHash(hash);
        this.outcome.contributeStateHash(hash);

        if (this.terrain != null) {
            this.terrain.contributeStateHash(hash);
        }

        for (int index = 0; index < this.allocators.length; index++) {
            if (!leftOutPools[index]) {
                this.allocators[index].getPool().contributeStateHash(hash);
            }
        }

        for (StateHashContributor contributor : contributors) {
            contributor.contributeStateHash(hash);
        }

        return hash.getValue();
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

        GameTerrain gameTerrain = this.terrain;

        if (writer.writePresence(gameTerrain)) {
            writer.writePart(gameTerrain);
        }

        for (int index = 0; index < this.allocators.length; index++) {
            if (!this.localPools[index]) {
                writer.writePart(this.allocators[index]);
            }
        }

        for (int index = 0; index < this.systems.getCount(); index++) {
            if (this.systems.get(index) instanceof SnapshotContributor contributor) {
                writer.writePart(contributor);
            }
        }
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     * <p>
     * Reads the parts of the game in the order of {@link #writeSnapshot}. The local state stays as it is until {@link #rebuildLocalState()}.
     *
     * @param reader the reader of the snapshot
     * @throws IOException           if the snapshot ends early or its values do not fit this game
     * @throws IllegalStateException if the game cannot snapshot ({@link #canSnapshot()})
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        this.checkSnapshot();

        this.clock.readSnapshot(reader);
        this.random.readSnapshot(reader);
        this.content.readSnapshot(reader);
        this.relations.readSnapshot(reader);
        this.outcome.readSnapshot(reader);

        GameTerrain gameTerrain = this.terrain;

        if (reader.readPresence(gameTerrain, "terrain")) {
            gameTerrain.readSnapshot(reader);
        }

        for (int index = 0; index < this.allocators.length; index++) {
            if (!this.localPools[index]) {
                this.allocators[index].readSnapshot(reader);
            }
        }

        for (int index = 0; index < this.systems.getCount(); index++) {
            if (this.systems.get(index) instanceof SnapshotContributor contributor) {
                contributor.readSnapshot(reader);
            }
        }
    }

    /**
     * Writes the local values of this part into the local section of a state snapshot.
     * <p>
     * Writes the restored local columns of the pools that are not local, the {@link LocalSnapshotContributor} systems, then the position of the
     * local action journal.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeLocalSnapshot(@NotNull StateSnapshotWriter writer) {
        for (int index = 0; index < this.allocators.length; index++) {
            if (!this.localPools[index]) {
                this.allocators[index].getPool().getColumns().writeLocalSnapshot(writer);
            }
        }

        for (LocalSnapshotContributor contributor : this.localContributors) {
            contributor.writeLocalSnapshot(writer);
        }

        this.localActions.writeLocalSnapshot(writer);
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
        for (int index = 0; index < this.allocators.length; index++) {
            if (!this.localPools[index]) {
                this.allocators[index].getPool().getColumns().readLocalSnapshot(reader);
            }
        }

        for (LocalSnapshotContributor contributor : this.localContributors) {
            contributor.readLocalSnapshot(reader);
        }

        this.localActions.readLocalSnapshot(reader);
    }

    /**
     * Checks that the game can write and read a state snapshot ({@link #canSnapshot()}), naming the first system that keeps it from one.
     *
     * @throws IllegalStateException if a system contributes to the state hash but not to the snapshot, or cannot write and read its state in this game
     */
    private void checkSnapshot() {
        for (int index = 0; index < this.systems.getCount(); index++) {
            GameSystem system = this.systems.get(index);

            if (system instanceof SnapshotContributor contributor) {
                if (!contributor.canSnapshot()) {
                    throw Exceptions.newIllegalStateException("The system {0} cannot write or read its state in this game.", system);
                }
            } else if (system instanceof StateHashContributor) {
                throw Exceptions.newIllegalStateException("The system {0} contributes to the state hash but not to the state snapshot.", system);
            }
        }
    }

    /**
     * Rebuilds the local state outside the snapshot from the shared state just read by an unchecked restore
     * ({@link StateSnapshotBuffer#restore(SnapshotSubject, boolean)}).
     * <p>
     * Calls every {@link LocalStateRebuilder} in registration order, then clears a tick runner failure at the restored tick or a later one
     * ({@link TickRunner#onRestore}).
     */
    @Override
    public void rebuildLocalState() {
        for (LocalStateRebuilder rebuilder : this.localStateRebuilders) {
            rebuilder.rebuildLocalState();
        }

        this.tickRunner.onRestore(this.clock.getTick());
    }

    /**
     * Rebuilds the local state as {@link #rebuildLocalState()} does after a checked restore, then checks that the state hash is still the
     * captured one.
     * <p>
     * Checks the state hash after each {@link LocalStateRebuilder}. A game without such a system computes no hash.
     *
     * @param capturedHash the state hash of the captured game
     * @throws IllegalStateException if the rebuild changed the state hash
     */
    @Override
    public void rebuildLocalState(long capturedHash) {
        for (LocalStateRebuilder rebuilder : this.localStateRebuilders) {
            rebuilder.rebuildLocalState();

            long rebuiltHash = this.computeStateHash();

            if (rebuiltHash != capturedHash) {
                throw Exceptions.newIllegalStateException("The system {0} changed the state hash from {1} to {2} when it rebuilt its local state.",
                                                          rebuilder, Long.toHexString(capturedHash), Long.toHexString(rebuiltHash));
            }
        }

        this.tickRunner.onRestore(this.clock.getTick());
    }
}
