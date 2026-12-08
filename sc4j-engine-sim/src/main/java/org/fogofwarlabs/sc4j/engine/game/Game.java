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
 * {@link #create} builds a game in this fixed order: the pool capacities (the definition's, with those of the setup replacing them), the random
 * generator from the setup seed, the game clock, the content tables, one {@link Player} per player slot of the setup, the player relations from the
 * teams of the setup ({@link #getRelations}), the map of the setup from the definition's maps ({@link #findMap},
 * {@link org.fogofwarlabs.sc4j.engine.map.MapSource}), the systems in registration order, the game's copy of the map's terrain with the definition's
 * terrain layers ({@link #getTerrain}) and every system that is a {@link TerrainChangeListener} subscribed to it in registration order, the unit
 * bounds ({@link #getUnitBounds}), the column declarations of the systems in registration order ({@link GameSystem#declareColumns}), one pool per
 * entity kind in kind registration order with the definition's columns of the kind and then the declared ones (through the kind's {@link PoolLayout}
 * when the definition sets one), the binding of every reference column to the pool of its target kind, the hooks in registration order, the game
 * outcome ({@link #getOutcome}), the unit lifecycle with every system that is a {@link UnitLifecycleListener} subscribed in registration order, the
 * player actions ({@link #getPlayerActions}), the tick phases, the tick runner, then the attach of every system in registration order, the attach of
 * every hook that is a system in registration order, the definition's initializers in registration order, and last, for a game with a map, the
 * definition's map populator ({@link org.fogofwarlabs.sc4j.engine.map.MapPopulator}).
 * <p>
 * A game that builds its map from its own setup or systems, after they are created, attaches it while it is created ({@link #attachMap}): a system
 * or hook does so in its attach, or an initializer does so for a game whose own world initialization builds the terrain and the map objects (with
 * its own order of random draws). The game then has its terrain, its terrain listeners and its map populator as if the definition's maps had
 * served the map; the populator runs after the last initializer. A system that reads the map in its attach sees only a map attached before it:
 * the definition's, or one an earlier system or hook attached.
 * <p>
 * The player relations start from the setup: two players whose setup slots are not neutral are allies sharing their vision when the slots'
 * teams are equal and enemies otherwise; every other pair is neutral. The participants of the game outcome are the players of the setup slots
 * that are not neutral.
 * <p>
 * Every system, engine default or the mod's own, is reached by its key ({@link #getSystem}, {@link #findSystem}); a system resolves what it
 * needs in {@link GameSystem#attach} and keeps it, so nothing looks a system up per tick. The engine systems a game cannot do without are
 * always there: the game definition registers the default of each one the mod leaves out ({@link GameDefinition.Builder#build()}), so a system
 * gets them with {@link #getSystem} and needs no check whether they exist.
 * <p>
 * {@link #computeStateHash()} mixes, in this order: the game clock, the random generator (its state, not its active flag), the content tables
 * (nothing for an empty content), the player relations, the game outcome, the game's terrain (nothing for a game without map), the pools in kind
 * registration order, then every system that is a {@link StateHashContributor}, in registration order. Taken between ticks with the clock at tick
 * {@code n}, it is the state hash of tick {@code n}, before the tick's commands: the hash that state snapshots and their checks use.
 * {@link #computeSharedStateHash()} mixes the same in the same order without the parts that the tick code writes by the machine it runs on: the
 * {@link PoolScope#MACHINE} pools and the {@link SystemScope#MACHINE} systems ({@link GameDefinition.Builder#setPoolScope},
 * {@link GameDefinition.Builder#setSystemScope}). It is the hash that network sessions exchange and replay checkpoints record, the same on
 * every machine that runs the game with the same inputs. A game without such a part has one hash for both ({@link #hasMachineState()}).
 * <p>
 * {@link #writeSnapshot} writes the state snapshot ({@link org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot}) in the same order: the game
 * clock, the random generator's saved state, the content tables, the player relations, the game outcome, whether the game has a terrain and the
 * terrain, the pools, then every system that is a {@link SnapshotContributor}, in registration order, each as one part of the capture
 * ({@link StateSnapshotWriter#writePart}). A system that contributes to the state hash but not to the snapshot makes the game unable to write
 * or read one, and so does a system that cannot write and read its state in this game ({@link SnapshotContributor#canSnapshot()}).
 * <p>
 * Both state hashes and the shared part of the snapshot leave this machine's own state out: the {@link PoolScope#LOCAL} pools and the local
 * columns of the other pools ({@link ColumnScope#LOCAL}). A restore leaves them as they are, so a local reference to a shared entity may name
 * another entity once the ticks run again after the restore. {@link #create} rejects a definition in which a shared column refers to the
 * entities of a pool that the hashes or the snapshot leave out while they hold the column's own pool: a shared column of a shared pool
 * that refers to a machine or local pool, or one of a machine pool that refers to a local pool. {@link #writeLocalSnapshot} writes the local section of the snapshot after the shared part,
 * which no state hash covers: the restored local columns ({@link ColumnScope#RESTORED_LOCAL}) of the pools that are not local, in kind
 * registration order, then every system that is a {@link LocalSnapshotContributor}, in registration order, then the position of the local
 * action journal ({@link #getLocalActions()}). Once a restore read the shared state and the local section from a snapshot, every system that
 * is a {@link LocalStateRebuilder} brings the rest of its local state in line with it, in registration order ({@link #rebuildLocalState()},
 * or {@link #rebuildLocalState(long)} with a check of each rebuild after a restore that checks the state hash), and a failure of the
 * restored tick or a later one ends ({@link TickRunner#isFailed()}).
 * <p>
 * The game owns the records of its per-machine state across restores, which its
 * {@link org.fogofwarlabs.sc4j.engine.simulation.Simulation} drives: the per-tick machine inputs of the systems that are
 * {@link MachineInputSource}s, in registration order ({@link #getMachineInputs()}), and the journal of the client's local actions
 * ({@link #getLocalActions()}).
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
     * Creates a {@link Game} instance from a definition and a setup, in the order of the class description, attaches its systems and
     * hooks and runs the definition's initializers ({@link GameInitializer}) in registration order inside an active random range. The setup or
     * definition is rejected if a phase system is not registered, a column names an entity kind that is not registered, a shared column refers
     * to a pool whose scope comes later than its own pool's ({@link PoolScope}), a machine scope is set for a system that contributes to no state hash
     * ({@link SystemScope#MACHINE}), a pool with a scratch slot is zero-based or a definition refers to a type that is not registered in the
     * content.
     * <p>
     * A failure once the attach of the systems began closes every system whose attach was called, a system whose attach failed included, that
     * implements {@link AutoCloseable}: the systems and the hooks that are systems in reverse attach order, each object once. A failure while
     * closing one is added to the thrown failure as suppressed, and the others are closed still. A created game closes none of its systems;
     * its owner releases what they hold.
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
     * Closes an attached system or hook once if it is a system that implements {@link AutoCloseable}; a failure while closing is added to the
     * failure of the creation as suppressed.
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

        this.machineState = Arrays.asList(this.poolScopes).contains(PoolScope.MACHINE)
                            || this.sharedContributors.length < this.systemContributors.length;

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
     * Creates the game's copy of the terrain of a map with the definition's terrain layers, its layers in the game's storage over the storages
     * their factories create, and subscribes every system that hears the terrain changes, in registration order.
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
     * Creates the allocator of the pool of one kind, with a scratch slot when the definition sets one: with the factory and the slot policy of the
     * definition, or those and the growth the kind's pool layout creates for this game, which then hears of the created pool.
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
     * Closes every attached system and every attached hook that is a system that implements {@link AutoCloseable}, in reverse attach order,
     * each object once; a failure while closing is added to the failure of the creation as suppressed.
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
     * Runs the definition's initializers in registration order, then the map populator for a game with a map, the definition's or one attached
     * up to the last initializer, inside an active random range. From the populator on the map can no longer be attached ({@link #attachMap}).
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
     * @return the number of players: the player count of the setup
     */
    @Override
    public int getPlayerCount() {
        return this.players.size();
    }

    /**
     * Returns the player of a slot index. This is the decoding point for an index read from a command, a replay or a saved game; every engine
     * API names players by the returned object.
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
     * @return the tick the game is at: the tick of the game clock ({@link GameClock#getTick()})
     */
    @Override
    public int getTick() {
        return this.clock.getTick();
    }

    /**
     * @return the frozen content definition of the game, whose registries the type references of its state name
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
     * Returns the pool of an entity kind, the read view of its entities. A system calls this in {@link GameSystem#attach} and keeps the result.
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
     * Hands the owner of an entity kind the allocator of its pool, which allocates and frees its entities. The owner claims it once, when it
     * is created or attached, and keeps it; the unit lifecycle owns the units ({@link Unit#KIND}).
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
     * Returns the scope of the pool of an entity kind ({@link GameDefinition#getPoolScope}): which machines it is the same on, and so which
     * state hashes and which part of the state snapshot hold it.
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
     * Returns a system the mod registered. A system calls this in {@link GameSystem#attach} and keeps the result; it is not meant for the tick.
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
     * @return the terrain of the game, its own copy of the map's terrain that changes while it runs, or {@code null} if the game has no map
     */
    public @Nullable GameTerrain findTerrain() {
        return this.terrain;
    }

    /**
     * Returns the terrain of the game: its own copy of the map's terrain, which every system reads and which changes while the game runs.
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
     * Attaches the map of a game that builds its map from its own setup or systems: the game takes the map, creates its own copy of the map's
     * terrain with the definition's terrain layers ({@link #getTerrain}), subscribes every system that is a {@link TerrainChangeListener} to it in
     * registration order and runs the definition's map populator after its initializers. A system or hook calls this in its attach, or an
     * initializer once the game's own world initialization built the terrain the map needs; the systems attached before the call see no map in
     * their attach, and the initializers before it see none either.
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
     * @return how the players treat each other: relations and shared vision, changeable during the game
     */
    public @NotNull PlayerRelations getRelations() {
        return this.relations;
    }

    /**
     * @return where each player stands and whether the game is over
     */
    public @NotNull GameOutcome getOutcome() {
        return this.outcome;
    }

    /**
     * @return the unit lifecycle of the game: spawning, completing, removing and transferring units, and the listeners of these places
     */
    public @NotNull UnitLifecycle getUnitLifecycle() {
        return this.unitLifecycle;
    }

    /**
     * @return what the players may do in the game: the actions the commands and the computer players take, each validated once
     */
    public @NotNull PlayerActions getPlayerActions() {
        return this.playerActions;
    }

    /**
     * Returns the hooks of a point. A system calls this in {@link GameSystem#attach} and keeps the result; it is not meant for the tick.
     *
     * @param <H>   the hook interface
     * @param point the hook point
     * @return the hooks of the point in registration order, empty if the mod registered none
     */
    public <H> @NotNull HookList<H> getHooks(@NotNull HookPoint<H> point) {
        return this.hooks.get(point);
    }

    /**
     * @return the per-tick machine inputs of the game, which every run again of a tick reads as its first run read them
     */
    public @NotNull MachineInputRecord getMachineInputs() {
        return this.machineInputs;
    }

    /**
     * @return the journal of the client's writes to the local state between ticks, which a restore that undid them applies again
     */
    public @NotNull LocalActionJournal getLocalActions() {
        return this.localActions;
    }

    /**
     * Tests whether the game can write and read a state snapshot: every system that contributes to the state hash also contributes to the
     * snapshot, and every system that contributes to the snapshot can write and read its state in this game
     * ({@link SnapshotContributor#canSnapshot()}). A game that cannot snapshot runs forward only: no timeline, rollback or restore.
     *
     * @return {@code true} if the game can snapshot, {@code false} otherwise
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
     * Computes the full state hash in the order of the class description, with the parts that the tick code writes by the machine it runs on.
     * The computation reuses one {@link StateHash} and allocates nothing.
     *
     * @return the state hash
     */
    @Override
    public long computeStateHash() {
        return this.computeStateHash(this.localPools, this.systemContributors);
    }

    /**
     * Computes the shared state hash in the order of the class description: the full state hash without the {@link PoolScope#MACHINE} pools
     * and the {@link SystemScope#MACHINE} systems, the same on every machine that runs the game with the same inputs. Without such a part it
     * equals {@link #computeStateHash()}. The computation reuses one {@link StateHash} and allocates nothing.
     *
     * @return the shared state hash
     */
    public long computeSharedStateHash() {
        return this.computeStateHash(this.nonSharedPools, this.sharedContributors);
    }

    /**
     * Tests whether the tick code writes a part of the game's state by the machine it runs on: a {@link PoolScope#MACHINE} pool or a
     * {@link SystemScope#MACHINE} system.
     *
     * @return {@code true} if the shared state hash leaves a part of the full one out, {@code false} if both are the same
     */
    public boolean hasMachineState() {
        return this.machineState;
    }

    /**
     * Computes a state hash in the order of the class description, without the left out pools and with the given systems.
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
     * Writes the state of the game in the order of the class description. A game that cannot snapshot ({@link #canSnapshot()}) is refused before
     * anything is written.
     *
     * @param writer the writer of the snapshot
     * @throws IllegalStateException if a system contributes to the state hash but writes no snapshot, a system cannot write its state in this game ({@link SnapshotContributor#canSnapshot()}), or a pool's scratch slot is held ({@link EntityPool#acquireScratch()})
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
     * Reads the state of the game back in the order of the class description, replacing the current state. A game that cannot snapshot
     * ({@link #canSnapshot()}) is refused before anything is read. The local state stays as it is until the restore brings it in line
     * ({@link #rebuildLocalState()}).
     *
     * @param reader the reader of the snapshot
     * @throws IOException           if the snapshot ends early or its values do not fit this game
     * @throws IllegalStateException if a system contributes to the state hash but reads no snapshot, or a system cannot read its state in this game ({@link SnapshotContributor#canSnapshot()})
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
     * Writes the local section of the state snapshot after the shared state, in the order of the class description: the restored local columns
     * of the shared pools, the systems that are {@link LocalSnapshotContributor}s, then the position of the local action journal.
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
     * Reads the local section of the state snapshot back in the order of the class description, replacing the local values it holds; the
     * rest of the local state stays as it is until the restore brings it in line ({@link #rebuildLocalState()}).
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
     * Brings the local state outside the local section, which the state hash and the state snapshot leave out and a read of a snapshot leaves
     * as it is, in line with the shared state that a restore just read from a snapshot without checking it
     * ({@link org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer#restore(SnapshotSubject, boolean)}).
     * <p>
     * Lets every system that is a {@link LocalStateRebuilder} rebuild its local state, in registration order, without computing the state hash.
     * Then ends a failure of the tick runner at the restored tick or a later one ({@link TickRunner#onRestore}), so that the restored game runs
     * its ticks again from there.
     */
    @Override
    public void rebuildLocalState() {
        for (LocalStateRebuilder rebuilder : this.localStateRebuilders) {
            rebuilder.rebuildLocalState();
        }

        this.tickRunner.onRestore(this.clock.getTick());
    }

    /**
     * Brings the local state in line with the shared state as {@link #rebuildLocalState()} does, for a restore that checked the read state against
     * the captured state hash ({@link org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot#restore},
     * {@link org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer#restore(SnapshotSubject, boolean)}), and checks that the state hash
     * is still the captured one afterwards.
     * <p>
     * Lets every system that is a {@link LocalStateRebuilder} rebuild its local state, in registration order, and checks after each rebuild that
     * the state hash is still the captured one. A game without such a system computes no hash. Then ends a failure of the tick runner at the
     * restored tick or a later one ({@link TickRunner#onRestore}), so that the restored game runs its ticks again from there.
     *
     * @param capturedHash the state hash of the captured game, which the read state has
     * @throws IllegalStateException if a rebuild changed the state hash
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
