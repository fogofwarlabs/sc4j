package org.fogofwarlabs.sc4j.engine.game;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.collision.CollisionSystem;
import org.fogofwarlabs.sc4j.engine.collision.NoCollision;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.economy.UnlimitedEconomy;
import org.fogofwarlabs.sc4j.engine.entity.*;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.entity.pool.SlotPolicy;
import org.fogofwarlabs.sc4j.engine.entity.pool.StandardSlotPolicy;
import org.fogofwarlabs.sc4j.engine.game.system.*;
import org.fogofwarlabs.sc4j.engine.game.tick.GameClock;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhaseList;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhaseSelector;
import org.fogofwarlabs.sc4j.engine.hook.HookFactory;
import org.fogofwarlabs.sc4j.engine.hook.HookPoint;
import org.fogofwarlabs.sc4j.engine.hook.HookRegistry;
import org.fogofwarlabs.sc4j.engine.hook.HookTable;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.MapPopulator;
import org.fogofwarlabs.sc4j.engine.map.MapSource;
import org.fogofwarlabs.sc4j.engine.map.StandardMapPopulator;
import org.fogofwarlabs.sc4j.engine.order.NoOrders;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.path.PathfindingSystem;
import org.fogofwarlabs.sc4j.engine.path.StraightLinePathfinding;
import org.fogofwarlabs.sc4j.engine.pool.PoolCapacities;
import org.fogofwarlabs.sc4j.engine.pool.PoolCapacityKey;
import org.fogofwarlabs.sc4j.engine.production.*;
import org.fogofwarlabs.sc4j.engine.projectile.InstantHitProjectiles;
import org.fogofwarlabs.sc4j.engine.projectile.ProjectileSystem;
import org.fogofwarlabs.sc4j.engine.random.PcgRandom;
import org.fogofwarlabs.sc4j.engine.random.RandomFactory;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementSystem;
import org.fogofwarlabs.sc4j.engine.rules.requirement.declarative.DeclarativeRequirementSystem;
import org.fogofwarlabs.sc4j.engine.rules.requirement.declarative.DeclarativeRequirements;
import org.fogofwarlabs.sc4j.engine.spatial.ScanningSpatialIndex;
import org.fogofwarlabs.sc4j.engine.spatial.SpatialIndex;
import org.fogofwarlabs.sc4j.engine.spatial.TableUnitBounds;
import org.fogofwarlabs.sc4j.engine.spatial.UnitBoundsFactory;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainLayerKey;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainStorage;
import org.fogofwarlabs.sc4j.engine.visibility.OmniscientVisibility;
import org.fogofwarlabs.sc4j.engine.visibility.VisibilitySystem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * Holds what a mod registered for its games: the tick rate, the random generator, the pool capacities, the entity kinds with their factories,
 * slot policies, columns and whether their pools are local or have a scratch slot, the maps and how a map is put into a game, the unit bounds,
 * the systems, the hooks, the tick phases, the initializers and the content. Every game of a session is created from the same definition; the
 * definition is immutable.
 */
public final class GameDefinition {
    /**
     * Builds the {@link GameDefinition} of a mod during its registration. Without registrations, a definition has {@link TickRate#DEFAULT},
     * the engine default generator ({@link PcgRandom}), the engine entity kinds {@link Unit#KIND} and {@link Projectile#KIND} with their own
     * factories, {@link StandardSlotPolicy#REUSE_RECENT}, no column, shared pools without scratch slot, every pool capacity {@code 0}, no maps
     * (a game has no map), the engine default map populator ({@link StandardMapPopulator}) and unit bounds ({@link TableUnitBounds}), unit counts
     * kept by the unit lifecycle, no system, hook, phase or initializer and an empty content.
     * <p>
     * {@link #build()} closes the builder and builds the content ({@link ContentRegistry#build()}): later registrations fail, and later calls
     * of {@link #build()} return the same definition. It also registers, after the mod's systems, the default of every engine system the mod
     * left out, so that every other system finds it: in this order, the {@link DeclarativeRequirementSystem} without declared requirements
     * (only the actions' own conditions), {@link UnlimitedEconomy}, {@link ScanningSpatialIndex}, {@link OmniscientVisibility},
     * {@link StraightLinePathfinding}, {@link NoCollision}, {@link NoOrders}, {@link InstantHitProjectiles}, {@link NoProduction},
     * {@link NoResearch}, {@link NoConstruction} and {@link NoRallyPoints}. A tick phase may name these keys whether the mod registers them or
     * not.
     */
    public static final class Builder {
        private @NotNull TickRate tickRate;
        private @NotNull RandomFactory randomFactory;
        private final PoolCapacities.@NotNull Builder poolCapacities;

        private final @NotNull List<@NotNull EntityKind<?>> kinds;
        private final @NotNull List<@NotNull EntityFactory<?>> factories;
        private final @NotNull List<@NotNull SlotPolicy> slotPolicies;
        private final @NotNull List<@Nullable PoolLayout<?>> layouts;
        private final @NotNull List<@NotNull List<@NotNull ColumnKey<?>>> columns;
        private final @NotNull List<@NotNull Boolean> localPools;
        private final @NotNull List<@NotNull Boolean> localHashPools;
        private final @NotNull List<@NotNull Boolean> scratchSlots;

        private @Nullable MapSource maps;
        private @NotNull MapPopulator mapPopulator;

        private @NotNull UnitBoundsFactory unitBounds;
        private boolean countingUnits;

        private final @NotNull List<@NotNull TerrainLayerKey> terrainLayers;
        private final @NotNull Map<@NotNull TerrainLayerKey, TerrainStorage.@NotNull Factory> terrainStorages;

        private final @NotNull SystemRegistry systems;
        private final @NotNull List<@NotNull SystemKey<?>> localHashSystems;
        private final @NotNull HookRegistry hooks;
        private final TickPhaseList.@NotNull Builder phases;
        private final @NotNull List<@NotNull GameInitializer> initializers;

        private final @NotNull ContentRegistry content;

        private @Nullable GameDefinition definition;

        /**
         * Creates a {@link Builder} instance, open for registrations, with the engine defaults.
         */
        public Builder() {
            this.tickRate       = TickRate.DEFAULT;
            this.randomFactory  = PcgRandom.factory();
            this.poolCapacities = new PoolCapacities.Builder();

            this.kinds          = new ArrayList<>();
            this.factories      = new ArrayList<>();
            this.slotPolicies   = new ArrayList<>();
            this.layouts        = new ArrayList<>();
            this.columns        = new ArrayList<>();
            this.localPools     = new ArrayList<>();
            this.localHashPools = new ArrayList<>();
            this.scratchSlots   = new ArrayList<>();

            this.maps         = null;
            this.mapPopulator = new StandardMapPopulator();

            this.unitBounds    = game -> new TableUnitBounds(game.getContent());
            this.countingUnits = true;

            this.terrainLayers   = new ArrayList<>();
            this.terrainStorages = new LinkedHashMap<>();

            this.systems          = new SystemRegistry();
            this.localHashSystems = new ArrayList<>();
            this.hooks            = new HookRegistry();
            this.phases           = new TickPhaseList.Builder();
            this.initializers     = new ArrayList<>();

            this.content = new ContentRegistry();

            this.definition = null;

            this.addEntityKind(Unit.KIND);
            this.addEntityKind(Projectile.KIND);
        }

        /**
         * Sets the nominal duration of one tick of every game, the tick rate a game starts at ({@link GameClock#getTickRate()}).
         *
         * @param tickRate the tick rate
         * @return this instance for chaining
         * @throws IllegalStateException if the builder is closed
         */
        public @NotNull Builder setTickRate(@NotNull TickRate tickRate) {
            this.requireOpen();
            this.tickRate = tickRate;

            return this;
        }

        /**
         * Sets the factory of the random generator, for a mod that must reproduce a generator of its own.
         *
         * @param randomFactory the factory
         * @return this instance for chaining
         * @throws IllegalStateException if the builder is closed
         */
        public @NotNull Builder setRandomFactory(@NotNull RandomFactory randomFactory) {
            this.requireOpen();
            this.randomFactory = randomFactory;

            return this;
        }

        /**
         * Sets the maps the games are played on: every game resolves the map of its setup once, before its systems ({@link MapSource#require}),
         * and reads it through {@link Game#getMap()}. A game whose map is built from its own systems sets no maps and attaches its map while it is
         * created ({@link Game#attachMap}).
         *
         * @param maps the source of the maps, such as a {@link org.fogofwarlabs.sc4j.engine.map.MapCatalog}
         * @return this instance for chaining
         * @throws IllegalStateException if the builder is closed
         */
        public @NotNull Builder setMaps(@NotNull MapSource maps) {
            this.requireOpen();
            this.maps = maps;

            return this;
        }

        /**
         * Sets how a map is put into a new game: a game with a map runs the populator after its initializers.
         *
         * @param mapPopulator the populator, {@link MapPopulator#NONE} for none
         * @return this instance for chaining
         * @throws IllegalStateException if the builder is closed
         */
        public @NotNull Builder setMapPopulator(@NotNull MapPopulator mapPopulator) {
            this.requireOpen();
            this.mapPopulator = mapPopulator;

            return this;
        }

        /**
         * Sets the unit bounds every game creates over its content tables ({@link Game#getUnitBounds()}).
         *
         * @param unitBounds the factory of the unit bounds
         * @return this instance for chaining
         * @throws IllegalStateException if the builder is closed
         */
        public @NotNull Builder setUnitBounds(@NotNull UnitBoundsFactory unitBounds) {
            this.requireOpen();
            this.unitBounds = unitBounds;

            return this;
        }

        /**
         * Sets whether the unit lifecycle of every game keeps the unit counts of the players in the player table of the unit types
         * ({@link org.fogofwarlabs.sc4j.engine.content.definition.PlayerProperties#UNIT_COUNT},
         * {@link org.fogofwarlabs.sc4j.engine.content.definition.PlayerProperties#COMPLETED_UNIT_COUNT}). A game that keeps the counts under its
         * own rules turns it off and writes the two columns itself; every reader of the counts (requirements, player actions, triggers) then reads
         * the game's counts.
         *
         * @param countingUnits {@code true} to let the unit lifecycle keep the counts, the default; {@code false} to keep them in the game
         * @return this instance for chaining
         * @throws IllegalStateException if the builder is closed
         */
        public @NotNull Builder setCountingUnits(boolean countingUnits) {
            this.requireOpen();
            this.countingUnits = countingUnits;

            return this;
        }

        /**
         * Sets a pool capacity of every game, such as the size of a system's own pool; a game setup may replace it.
         *
         * @param key      the pool capacity key
         * @param capacity the pool capacity, {@code 0} up to the key's maximum
         * @return this instance for chaining
         * @throws IllegalArgumentException if the pool capacity is out of the key's range
         * @throws IllegalStateException    if the builder is closed
         */
        public @NotNull Builder setPoolCapacity(@NotNull PoolCapacityKey key, int capacity) {
            this.requireOpen();
            this.poolCapacities.set(key, capacity);

            return this;
        }

        /**
         * Sets the pool capacity of an entity kind ({@link EntityKind#getPoolCapacityKey()}) of every game; a game setup may replace it.
         *
         * @param kind     the entity kind
         * @param capacity the pool capacity, {@code 0} up to {@link EntityPool#MAXIMUM_CAPACITY}
         * @return this instance for chaining
         * @throws IllegalArgumentException if the pool capacity is out of range
         * @throws IllegalStateException    if the builder is closed
         */
        public @NotNull Builder setPoolCapacity(@NotNull EntityKind<?> kind, int capacity) {
            return this.setPoolCapacity(kind.getPoolCapacityKey(), capacity);
        }

        /**
         * Registers an entity kind: every game creates a pool of it, with the kind's own factory, {@link StandardSlotPolicy#REUSE_RECENT}, the
         * kind's pool capacity and no column until they are set, shared with every machine unless it is set local, and without scratch slot
         * unless one is set.
         *
         * @param kind the entity kind
         * @return this instance for chaining
         * @throws IllegalArgumentException if the kind or another kind of its name is already registered
         * @throws IllegalStateException    if the builder is closed
         */
        public @NotNull Builder addEntityKind(@NotNull EntityKind<?> kind) {
            this.requireOpen();

            for (EntityKind<?> registered : this.kinds) {
                if (registered == kind || registered.getName().equals(kind.getName())) {
                    throw Exceptions.newIllegalArgumentException("The entity kind {0} is already registered.", kind);
                }
            }

            this.kinds.add(kind);
            this.factories.add(kind.getFactory());
            this.slotPolicies.add(StandardSlotPolicy.REUSE_RECENT);
            this.layouts.add(null);
            this.columns.add(new ArrayList<>());
            this.localPools.add(false);
            this.localHashPools.add(false);
            this.scratchSlots.add(false);

            return this;
        }

        /**
         * Sets the factory of the entities of a kind, for a mod whose entities of an engine kind are a subclass of its own.
         *
         * @param <E>     the entity type of the kind
         * @param kind    the registered entity kind
         * @param factory creates the entity of each slot
         * @return this instance for chaining
         * @throws IllegalArgumentException if the kind is not registered
         * @throws IllegalStateException    if the builder is closed
         */
        public <E extends Entity> @NotNull Builder setEntityFactory(@NotNull EntityKind<E> kind, @NotNull EntityFactory<? extends E> factory) {
            this.requireOpen();
            this.factories.set(this.requireKindIndex(kind), factory);

            return this;
        }

        /**
         * Sets the slot policy of the pool of an entity kind.
         *
         * @param kind   the registered entity kind
         * @param policy the policy
         * @return this instance for chaining
         * @throws IllegalArgumentException if the kind is not registered
         * @throws IllegalStateException    if the builder is closed
         */
        public @NotNull Builder setSlotPolicy(@NotNull EntityKind<?> kind, @NotNull SlotPolicy policy) {
            this.requireOpen();
            this.slotPolicies.set(this.requireKindIndex(kind), policy);

            return this;
        }

        /**
         * Sets the per-game layout of the pool of an entity kind: every game creates the factory and the slot policy of its pool through the
         * layout, in place of the factory and the policy of the definition.
         *
         * @param <E>    the entity type of the kind
         * @param kind   the registered entity kind
         * @param layout creates the factory and the slot policy of each game's pool
         * @return this instance for chaining
         * @throws IllegalArgumentException if the kind is not registered
         * @throws IllegalStateException    if the builder is closed
         */
        public <E extends Entity> @NotNull Builder setPoolLayout(@NotNull EntityKind<E> kind, @NotNull PoolLayout<E> layout) {
            this.requireOpen();
            this.layouts.set(this.requireKindIndex(kind), layout);

            return this;
        }

        /**
         * Sets whether the pool of an entity kind is local: its entities are this machine's own, such as the effects of the local person's
         * presentation, so the game's state hash and its state snapshot leave the pool out ({@link GameDefinition#isLocalPool}), a restore
         * leaves it as it is, and machines whose local pools differ stay in sync. The state the machines share must not depend on a local
         * pool: no shared column of a shared pool may refer to its entities, and {@link Game#create} rejects a definition in which one does;
         * a local column of a shared pool may ({@link ColumnKey#toLocal()}).
         * <p>
         * A local entity may refer to a shared one, but a restore brings the shared pools back with their generations: once the ticks run
         * again, such a reference may name another entity that the new run put in the same slot. The system that owns the local entities
         * clears or rebuilds them after every restore of a snapshot ({@link org.fogofwarlabs.sc4j.engine.state.snapshot.LocalStateRebuilder}).
         *
         * @param kind  the registered entity kind
         * @param local {@code true} if the pool is local, {@code false} if it is shared with every machine
         * @return this instance for chaining
         * @throws IllegalArgumentException if the kind is not registered
         * @throws IllegalStateException    if the builder is closed
         */
        public @NotNull Builder setLocalPool(@NotNull EntityKind<?> kind, boolean local) {
            this.requireOpen();
            this.localPools.set(this.requireKindIndex(kind), local);

            return this;
        }

        /**
         * Sets whether the state of the pool of an entity kind follows this machine, such as the entities a machine shows for its local player:
         * the shared state hash ({@link Game#computeSharedStateHash()}), which network sessions exchange and replays record, leaves the pool out,
         * so machines with another local player stay in sync. The full state hash ({@link Game#computeStateHash()}) and the state snapshot keep
         * the pool, and a restore brings it back. A local pool ({@link #setLocalPool}) is out of both state hashes anyway.
         *
         * @param kind      the registered entity kind
         * @param localHash {@code true} if the shared state hash leaves the pool out, {@code false} if it keeps it
         * @return this instance for chaining
         * @throws IllegalArgumentException if the kind is not registered
         * @throws IllegalStateException    if the builder is closed
         */
        public @NotNull Builder setLocalHash(@NotNull EntityKind<?> kind, boolean localHash) {
            this.requireOpen();
            this.localHashPools.set(this.requireKindIndex(kind), localHash);

            return this;
        }

        /**
         * Sets whether the state hash part of a registered system follows this machine: the shared state hash
         * ({@link Game#computeSharedStateHash()}), which network sessions exchange and replays record, leaves the system's part
         * ({@link org.fogofwarlabs.sc4j.engine.state.StateHashContributor}) out, so machines with another local player stay in sync. The full
         * state hash ({@link Game#computeStateHash()}) and the state snapshot keep it. The mark stays when the system's factory is replaced.
         *
         * @param key       the key of the registered system
         * @param localHash {@code true} if the shared state hash leaves the system's part out, {@code false} if it keeps it
         * @return this instance for chaining
         * @throws IllegalArgumentException if the system is not registered
         * @throws IllegalStateException    if the builder is closed
         */
        public @NotNull Builder setLocalHash(@NotNull SystemKey<?> key, boolean localHash) {
            this.requireOpen();

            if (!this.systems.contains(key)) {
                throw Exceptions.newIllegalArgumentException("The system {0} is not registered.", key);
            }

            this.localHashSystems.remove(key);

            if (localHash) {
                this.localHashSystems.add(key);
            }

            return this;
        }

        /**
         * Sets whether the pool of an entity kind has a scratch slot ({@link EntityPool#acquireScratch()}): a stand-in entity whose columns a
         * game fills to ask a type or placement question about an entity that does not exist yet, which the pool never allocates, lists,
         * references or counts and the state hash and the state snapshot leave out. A pool with a scratch slot is one-based; {@link Game#create}
         * rejects a definition whose pool layout makes such a pool zero-based ({@link PoolLayout#getIndexBase()}).
         *
         * @param kind        the registered entity kind
         * @param scratchSlot {@code true} if the pool has a scratch slot, {@code false} otherwise
         * @return this instance for chaining
         * @throws IllegalArgumentException if the kind is not registered
         * @throws IllegalStateException    if the builder is closed
         */
        public @NotNull Builder setScratchSlot(@NotNull EntityKind<?> kind, boolean scratchSlot) {
            this.requireOpen();
            this.scratchSlots.set(this.requireKindIndex(kind), scratchSlot);

            return this;
        }

        /**
         * Adds a column of the mod to the pool of an entity kind, for state no system declares (such as the points of a damage layer); the
         * pool creates these columns in the order they are added, before the columns the systems declare.
         *
         * @param kind the registered entity kind
         * @param key  the column key
         * @return this instance for chaining
         * @throws IllegalArgumentException if the kind is not registered or the key is already added for the kind
         * @throws IllegalStateException    if the builder is closed
         */
        public @NotNull Builder addColumn(@NotNull EntityKind<?> kind, @NotNull ColumnKey<?> key) {
            this.requireOpen();

            List<ColumnKey<?>> kindColumns = this.columns.get(this.requireKindIndex(kind));

            for (ColumnKey<?> added : kindColumns) {
                if (added == key) {
                    throw Exceptions.newIllegalArgumentException("The column {0} is already added for {1}.", key, kind);
                }
            }

            kindColumns.add(key);

            return this;
        }

        /**
         * Registers the factory of a system: appends the key, or replaces the factory of a registered key at its position.
         *
         * @param <S>     the system type
         * @param key     the key
         * @param factory creates the system of each game; it may pass the systems registered before it to the new system
         * @return this instance for chaining
         * @throws IllegalStateException if the builder is closed
         */
        public <S extends GameSystem> @NotNull Builder useSystem(@NotNull SystemKey<S> key, @NotNull SystemFactory<? extends S> factory) {
            this.requireOpen();
            this.systems.use(key, factory);

            return this;
        }

        /**
         * Registers the factory of one hook: appends it after the hooks already registered. The game creates the hooks
         * after its systems and attaches the hooks that are systems after the systems, in registration order.
         *
         * @param <H>     the hook interface
         * @param point   the hook point
         * @param factory creates the hook of each game; it may pass the game's systems to the hook or return one of them
         * @return this instance for chaining
         * @throws IllegalStateException if the builder is closed, or the point allows at most one hook and has one
         */
        public <H> @NotNull Builder addHook(@NotNull HookPoint<H> point, @NotNull HookFactory<? extends H> factory) {
            this.requireOpen();
            this.hooks.add(point, factory);

            return this;
        }

        /**
         * Registers a system of each game as one hook: appends it after the hooks already registered. The system of the key must implement the
         * point's interface; the game checks it when it is created and attaches the system as a system only.
         *
         * @param <H>   the hook interface
         * @param point the hook point
         * @param key   the key of the system that is the hook
         * @return this instance for chaining
         * @throws IllegalStateException if the builder is closed, or the point allows at most one hook and has one
         */
        public <H> @NotNull Builder addHook(@NotNull HookPoint<H> point, @NotNull SystemKey<?> key) {
            this.requireOpen();
            this.hooks.addSystem(point, key);

            return this;
        }

        /**
         * Appends a phase object to the tick phases.
         *
         * @param phase the phase, shared by every game of the definition
         * @return this instance for chaining
         * @throws IllegalStateException if the builder is closed
         */
        public @NotNull Builder addTickPhase(@NotNull TickPhase phase) {
            this.requireOpen();
            this.phases.add(phase);

            return this;
        }

        /**
         * Appends a registered system that is also a tick phase to the tick phases. The system interfaces do not force a phase, so the game checks
         * when it is created that the system of the key is a {@link TickPhase}; a game that runs a system inside its own sequence does not list it.
         *
         * @param <S> the system type
         * @param key the key of the system
         * @return this instance for chaining
         * @throws IllegalStateException if the builder is closed
         */
        public <S extends GameSystem> @NotNull Builder addTickPhase(@NotNull SystemKey<S> key) {
            this.requireOpen();
            this.phases.add(key);

            return this;
        }

        /**
         * Appends a phase of a registered system to the tick phases: the selector picks the phase of each game's instance of the system once,
         * when the game is created.
         *
         * @param <S>      the system type
         * @param key      the key of the system
         * @param selector selects the phase of the system
         * @return this instance for chaining
         * @throws IllegalStateException if the builder is closed
         */
        public <S extends GameSystem> @NotNull Builder addTickPhase(@NotNull SystemKey<S> key, @NotNull TickPhaseSelector<? super S> selector) {
            this.requireOpen();
            this.phases.add(key, selector);

            return this;
        }

        /**
         * Adds a terrain layer of the mod's own, such as creep or the amount left in a resource field: every game with a map has the layer in its
         * terrain ({@link org.fogofwarlabs.sc4j.engine.terrain.GameTerrain}), with the map's values when the map's terrain has the layer and
         * {@code 0} in every cell otherwise. Adding a layer again has no effect.
         *
         * @param key the layer key
         * @return this instance for chaining
         * @throws IllegalStateException if the builder is closed
         */
        public @NotNull Builder addTerrainLayer(@NotNull TerrainLayerKey key) {
            this.requireOpen();

            if (!this.terrainLayers.contains(key)) {
                this.terrainLayers.add(key);
            }

            return this;
        }

        /**
         * Puts a terrain layer of every game into storage the game supplies, such as game memory its own code writes as well
         * ({@link TerrainStorage}): the game's layer reads and writes its cells through the storage the factory creates for the game, so it never
         * goes stale. The layer is one of the map's terrain, such as the elevations ({@link TerrainLayerKey#ELEVATION}) or the passability of a
         * movement layer ({@link TerrainLayerKey#ofPassability}), or one of the mod's own, which this adds ({@link #addTerrainLayer}). Setting
         * the storage of a layer again replaces its factory.
         *
         * @param key     the layer key
         * @param factory creates the storage of the layer for each game
         * @return this instance for chaining
         * @throws IllegalStateException if the builder is closed
         */
        public @NotNull Builder setTerrainStorage(@NotNull TerrainLayerKey key, TerrainStorage.@NotNull Factory factory) {
            this.addTerrainLayer(key);
            this.terrainStorages.put(key, factory);

            return this;
        }

        /**
         * Appends an initializer that every game runs once it is created, before its first tick ({@link GameInitializer}).
         *
         * @param initializer the initializer, shared by every game of the definition
         * @return this instance for chaining
         * @throws IllegalStateException if the builder is closed
         */
        public @NotNull Builder addInitializer(@NotNull GameInitializer initializer) {
            this.requireOpen();
            this.initializers.add(initializer);

            return this;
        }

        /**
         * Returns the content registry: the content kinds, properties, types, definitions and modifiers of the mod's games.
         *
         * @return the open content registry
         * @throws IllegalStateException if the builder is closed
         */
        public @NotNull ContentRegistry getContent() {
            this.requireOpen();

            return this.content;
        }

        /**
         * Builds the {@link GameDefinition} instance and closes the builder; a closed builder returns the same instance.
         *
         * @return the built {@link GameDefinition} instance
         * @throws IllegalStateException if a tick phase names a system that is not registered
         */
        public @NotNull GameDefinition build() {
            GameDefinition built = this.definition;

            if (built != null) {
                return built;
            }

            this.useDefaultSystems();
            this.phases.checkSystems(this.systems);

            List<List<ColumnKey<?>>> frozenColumns = new ArrayList<>(this.columns.size());

            for (List<ColumnKey<?>> kindColumns : this.columns) {
                frozenColumns.add(List.copyOf(kindColumns));
            }

            built = new GameDefinition(this.tickRate, this.randomFactory, this.poolCapacities.build(),
                                       List.copyOf(this.kinds), List.copyOf(this.factories),
                                       List.copyOf(this.slotPolicies), Collections.unmodifiableList(new ArrayList<>(this.layouts)),
                                       List.copyOf(frozenColumns),
                                       List.copyOf(this.localPools), List.copyOf(this.localHashPools), List.copyOf(this.scratchSlots),
                                       this.maps, this.mapPopulator, this.unitBounds, this.countingUnits,
                                       List.copyOf(this.terrainLayers),
                                       Map.copyOf(this.terrainStorages),
                                       new SystemRegistry(this.systems), List.copyOf(this.localHashSystems), new HookRegistry(this.hooks),
                                       new TickPhaseList.Builder(this.phases),
                                       List.copyOf(this.initializers), this.content.build());

            this.definition = built;

            return built;
        }

        /**
         * Registers the default of every engine system the mod left out, in the order of the class description.
         */
        private void useDefaultSystems() {
            this.systems.useDefault(RequirementSystem.KEY, context -> new DeclarativeRequirementSystem(new DeclarativeRequirements.Builder().build()));
            this.systems.useDefault(EconomySystem.KEY, context -> new UnlimitedEconomy());
            this.systems.useDefault(SpatialIndex.KEY, context -> new ScanningSpatialIndex());
            this.systems.useDefault(VisibilitySystem.KEY, context -> new OmniscientVisibility());
            this.systems.useDefault(PathfindingSystem.KEY, context -> new StraightLinePathfinding());
            this.systems.useDefault(CollisionSystem.KEY, context -> new NoCollision());
            this.systems.useDefault(OrderSystem.KEY, context -> new NoOrders());
            this.systems.useDefault(ProjectileSystem.KEY, context -> new InstantHitProjectiles());
            this.systems.useDefault(ProductionSystem.KEY, context -> new NoProduction());
            this.systems.useDefault(ResearchSystem.KEY, context -> new NoResearch());
            this.systems.useDefault(ConstructionSystem.KEY, context -> new NoConstruction());
            this.systems.useDefault(RallyPoints.KEY, context -> new NoRallyPoints());
        }

        private void requireOpen() {
            if (this.definition != null) {
                throw Exceptions.newIllegalStateException("The game definition is built; the registration is closed.");
            }
        }

        private int requireKindIndex(@NotNull EntityKind<?> kind) {
            int index = this.kinds.indexOf(kind);

            if (index < 0) {
                throw Exceptions.newIllegalArgumentException("The entity kind {0} is not registered.", kind);
            }

            return index;
        }
    }

    private final @NotNull TickRate tickRate;
    private final @NotNull RandomFactory randomFactory;
    private final @NotNull PoolCapacities poolCapacities;

    private final @NotNull List<@NotNull EntityKind<?>> kinds;
    private final @NotNull List<@NotNull EntityFactory<?>> factories;
    private final @NotNull List<@NotNull SlotPolicy> slotPolicies;
    private final @NotNull List<@Nullable PoolLayout<?>> layouts;
    private final @NotNull List<@NotNull List<@NotNull ColumnKey<?>>> columns;
    private final @NotNull List<@NotNull Boolean> localPools;
    private final @NotNull List<@NotNull Boolean> localHashPools;
    private final @NotNull List<@NotNull Boolean> scratchSlots;

    private final @Nullable MapSource maps;
    private final @NotNull MapPopulator mapPopulator;

    private final @NotNull UnitBoundsFactory unitBounds;
    private final boolean countingUnits;

    private final @NotNull List<@NotNull TerrainLayerKey> terrainLayers;
    private final @NotNull Map<@NotNull TerrainLayerKey, TerrainStorage.@NotNull Factory> terrainStorages;

    private final @NotNull SystemRegistry systems;
    private final @NotNull List<@NotNull SystemKey<?>> localHashSystems;
    private final @NotNull HookRegistry hooks;
    private final TickPhaseList.@NotNull Builder phases;
    private final @NotNull List<@NotNull GameInitializer> initializers;

    private final @NotNull ContentDefinition content;

    private GameDefinition(@NotNull TickRate tickRate, @NotNull RandomFactory randomFactory, @NotNull PoolCapacities poolCapacities,
                           @NotNull List<@NotNull EntityKind<?>> kinds, @NotNull List<@NotNull EntityFactory<?>> factories,
                           @NotNull List<@NotNull SlotPolicy> slotPolicies, @NotNull List<@Nullable PoolLayout<?>> layouts,
                           @NotNull List<@NotNull List<@NotNull ColumnKey<?>>> columns,
                           @NotNull List<@NotNull Boolean> localPools, @NotNull List<@NotNull Boolean> localHashPools,
                           @NotNull List<@NotNull Boolean> scratchSlots,
                           @Nullable MapSource maps, @NotNull MapPopulator mapPopulator, @NotNull UnitBoundsFactory unitBounds, boolean countingUnits,
                           @NotNull List<@NotNull TerrainLayerKey> terrainLayers,
                           @NotNull Map<@NotNull TerrainLayerKey, TerrainStorage.@NotNull Factory> terrainStorages,
                           @NotNull SystemRegistry systems, @NotNull List<@NotNull SystemKey<?>> localHashSystems, @NotNull HookRegistry hooks,
                           TickPhaseList.@NotNull Builder phases,
                           @NotNull List<@NotNull GameInitializer> initializers, @NotNull ContentDefinition content) {
        this.tickRate       = tickRate;
        this.randomFactory  = randomFactory;
        this.poolCapacities = poolCapacities;

        this.kinds          = kinds;
        this.factories      = factories;
        this.slotPolicies   = slotPolicies;
        this.layouts        = layouts;
        this.columns        = columns;
        this.localPools     = localPools;
        this.localHashPools = localHashPools;
        this.scratchSlots   = scratchSlots;

        this.maps         = maps;
        this.mapPopulator = mapPopulator;

        this.unitBounds    = unitBounds;
        this.countingUnits = countingUnits;

        this.terrainLayers   = terrainLayers;
        this.terrainStorages = terrainStorages;

        this.systems          = systems;
        this.localHashSystems = localHashSystems;
        this.hooks            = hooks;
        this.phases           = phases;
        this.initializers     = initializers;

        this.content = content;
    }

    /**
     * @return the nominal duration of one tick, the tick rate a game starts at ({@link GameClock#getTickRate()})
     */
    public @NotNull TickRate getTickRate() {
        return this.tickRate;
    }

    /**
     * @return the factory of the random generator
     */
    public @NotNull RandomFactory getRandomFactory() {
        return this.randomFactory;
    }

    /**
     * @return the pool capacities of a game whose setup replaces none
     */
    public @NotNull PoolCapacities getPoolCapacities() {
        return this.poolCapacities;
    }

    /**
     * @return the pool capacities a game setup may set: those of the entity kinds in registration order, then the others the definition sets, in the order they were first set
     */
    public @NotNull List<@NotNull PoolCapacityKey> getPoolCapacityKeys() {
        List<PoolCapacityKey> keys = new ArrayList<>();

        for (EntityKind<?> kind : this.kinds) {
            keys.add(kind.getPoolCapacityKey());
        }

        for (int index = 0; index < this.poolCapacities.getCount(); index++) {
            PoolCapacityKey key = this.poolCapacities.getKey(index);

            if (!keys.contains(key)) {
                keys.add(key);
            }
        }

        return List.copyOf(keys);
    }

    /**
     * @return the registered entity kinds, in registration order: the order of the pools of every game
     */
    public @NotNull List<@NotNull EntityKind<?>> getEntityKinds() {
        return this.kinds;
    }

    /**
     * Returns the factory of the entities of a kind.
     *
     * @param <E>  the entity type of the kind
     * @param kind the registered entity kind
     * @return the factory, the kind's own unless the mod set another one
     * @throws IllegalArgumentException if the kind is not registered
     */
    @SuppressWarnings("unchecked")
    public <E extends Entity> @NotNull EntityFactory<? extends E> getEntityFactory(@NotNull EntityKind<E> kind) {
        // The builder stores only factories of the kind at the kind's position.
        return (EntityFactory<? extends E>) this.factories.get(this.requireKindIndex(kind));
    }

    /**
     * Returns the slot policy of the pool of an entity kind.
     *
     * @param kind the registered entity kind
     * @return the policy
     * @throws IllegalArgumentException if the kind is not registered
     */
    public @NotNull SlotPolicy getSlotPolicy(@NotNull EntityKind<?> kind) {
        return this.slotPolicies.get(this.requireKindIndex(kind));
    }

    /**
     * Finds the per-game layout of the pool of an entity kind.
     *
     * @param <E>  the entity type of the kind
     * @param kind the registered entity kind
     * @return the layout, or {@code null} if every game uses the factory and the slot policy of the definition
     * @throws IllegalArgumentException if the kind is not registered
     */
    @SuppressWarnings("unchecked")
    public <E extends Entity> @Nullable PoolLayout<E> findPoolLayout(@NotNull EntityKind<E> kind) {
        // The builder stores only layouts of the kind at the kind's position.
        return (PoolLayout<E>) this.layouts.get(this.requireKindIndex(kind));
    }

    /**
     * Returns the columns the mod added to the pool of an entity kind ({@link Builder#addColumn}); the systems declare theirs when a game is
     * created.
     *
     * @param kind the registered entity kind
     * @return the column keys in the order they were added
     * @throws IllegalArgumentException if the kind is not registered
     */
    public @NotNull List<@NotNull ColumnKey<?>> getColumns(@NotNull EntityKind<?> kind) {
        return this.columns.get(this.requireKindIndex(kind));
    }

    /**
     * Tells whether the pool of an entity kind is local ({@link Builder#setLocalPool}): left out of the state hash and the state snapshot.
     *
     * @param kind the registered entity kind
     * @return {@code true} if the pool is local, {@code false} if it is shared with every machine
     * @throws IllegalArgumentException if the kind is not registered
     */
    public boolean isLocalPool(@NotNull EntityKind<?> kind) {
        return this.localPools.get(this.requireKindIndex(kind));
    }

    /**
     * Tells whether the state of the pool of an entity kind follows this machine ({@link Builder#setLocalHash(EntityKind, boolean)}): left out
     * of the shared state hash, kept in the full state hash and the state snapshot.
     *
     * @param kind the registered entity kind
     * @return {@code true} if the shared state hash leaves the pool out, {@code false} otherwise
     * @throws IllegalArgumentException if the kind is not registered
     */
    public boolean isLocalHash(@NotNull EntityKind<?> kind) {
        return this.localHashPools.get(this.requireKindIndex(kind));
    }

    /**
     * Tells whether the state hash part of a system follows this machine ({@link Builder#setLocalHash(SystemKey, boolean)}): left out of the
     * shared state hash, kept in the full state hash and the state snapshot.
     *
     * @param key the key of the system
     * @return {@code true} if the shared state hash leaves the system's part out, {@code false} otherwise, also for a system not registered
     */
    public boolean isLocalHash(@NotNull SystemKey<?> key) {
        return this.localHashSystems.contains(key);
    }

    /**
     * Tells whether the pool of an entity kind has a scratch slot ({@link Builder#setScratchSlot}).
     *
     * @param kind the registered entity kind
     * @return {@code true} if the pool has a scratch slot, {@code false} otherwise
     * @throws IllegalArgumentException if the kind is not registered
     */
    public boolean hasScratchSlot(@NotNull EntityKind<?> kind) {
        return this.scratchSlots.get(this.requireKindIndex(kind));
    }

    /**
     * @return the source of the maps the games are played on, or {@code null} if the games have no map
     */
    public @Nullable MapSource getMaps() {
        return this.maps;
    }

    /**
     * @return how a map is put into a new game
     */
    public @NotNull MapPopulator getMapPopulator() {
        return this.mapPopulator;
    }

    /**
     * @return the factory of the unit bounds of every game
     */
    public @NotNull UnitBoundsFactory getUnitBounds() {
        return this.unitBounds;
    }

    /**
     * @return {@code true} if the unit lifecycle of every game keeps the unit counts of the players ({@link Builder#setCountingUnits}), {@code false} if the game keeps them itself
     */
    public boolean isCountingUnits() {
        return this.countingUnits;
    }

    /**
     * @return the number of registered systems
     */
    public int getSystemCount() {
        return this.systems.getCount();
    }

    /**
     * Returns the key of one registered system.
     *
     * @param index the position in registration order
     * @return the key
     */
    public @NotNull SystemKey<?> getSystemKey(int index) {
        return this.systems.getKey(index);
    }

    /**
     * @return the number of registered hooks, of every point
     */
    public int getHookCount() {
        return this.hooks.getCount();
    }

    /**
     * @return the number of tick phases
     */
    public int getTickPhaseCount() {
        return this.phases.getCount();
    }

    /**
     * @return the initializers every game runs once it is created, in registration order
     */
    public @NotNull List<@NotNull GameInitializer> getInitializers() {
        return this.initializers;
    }

    /**
     * @return the terrain layers of the mod's own, in the order they were added
     */
    public @NotNull List<@NotNull TerrainLayerKey> getTerrainLayers() {
        return this.terrainLayers;
    }

    /**
     * Finds the factory of the storage a terrain layer of every game lives in.
     *
     * @param key the layer key
     * @return the factory, or {@code null} if each game's terrain holds the layer itself
     */
    public TerrainStorage.@Nullable Factory findTerrainStorage(@NotNull TerrainLayerKey key) {
        return this.terrainStorages.get(key);
    }

    /**
     * @return the frozen content every game creates its tables from
     */
    public @NotNull ContentDefinition getContentDefinition() {
        return this.content;
    }


    /**
     * Finds the map of a new game.
     *
     * @param setup the game setup
     * @return the map of the setup, or {@code null} if the games have no map
     * @throws IllegalArgumentException if the maps have no map of the setup
     */
    @Nullable MapModel findMap(@NotNull GameSetup setup) {
        MapSource source = this.maps;

        return source != null ? source.require(setup) : null;
    }

    /**
     * Creates the systems of a new game, in registration order; they are not attached yet.
     *
     * @param setup the game setup
     * @param map   the map of the game, or {@code null} for none
     * @return the created systems
     */
    @NotNull SystemSet createSystems(@NotNull GameSetup setup, @Nullable MapModel map) {
        return this.systems.createSystems(setup, map);
    }

    /**
     * Creates the hooks of a new game, in registration order; they are not attached yet.
     *
     * @param setup   the game setup
     * @param map     the map of the game, or {@code null} for none
     * @param systems the created systems of the game, which the hook factories may use
     * @return the created hooks
     */
    @NotNull HookTable createHooks(@NotNull GameSetup setup, @Nullable MapModel map, @NotNull SystemSet systems) {
        return this.hooks.createHooks(systems.createContext(setup, map));
    }

    /**
     * Creates the tick phase list of a new game.
     *
     * @param systems the systems of the game
     * @return the phase list
     */
    @NotNull TickPhaseList createTickPhases(@NotNull SystemSet systems) {
        return this.phases.build(systems);
    }

    private int requireKindIndex(@NotNull EntityKind<?> kind) {
        int index = this.kinds.indexOf(kind);

        if (index < 0) {
            throw Exceptions.newIllegalArgumentException("The entity kind {0} is not registered.", kind);
        }

        return index;
    }
}
