package org.fogofwarlabs.sc4j.engine.game;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.collision.CollisionSystem;
import org.fogofwarlabs.sc4j.engine.collision.NoCollision;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.content.definition.PlayerProperties;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.economy.UnlimitedEconomy;
import org.fogofwarlabs.sc4j.engine.entity.*;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.entity.pool.SlotPolicy;
import org.fogofwarlabs.sc4j.engine.entity.pool.StandardSlotPolicy;
import org.fogofwarlabs.sc4j.engine.event.EventListenerFactory;
import org.fogofwarlabs.sc4j.engine.game.system.*;
import org.fogofwarlabs.sc4j.engine.game.tick.GameClock;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhaseList;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhaseSelector;
import org.fogofwarlabs.sc4j.engine.map.*;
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
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.LocalStateRebuilder;
import org.fogofwarlabs.sc4j.engine.terrain.GameTerrain;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainLayerKey;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainStorage;
import org.fogofwarlabs.sc4j.engine.visibility.OmniscientVisibility;
import org.fogofwarlabs.sc4j.engine.visibility.VisibilitySystem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * Holds what a mod registered for its games: the tick rate, the random generator, the pool capacities, the entity kinds with their factories,
 * slot policies, columns, pool scopes and whether their pools have a scratch slot, the maps and how a map is put into a game, the unit bounds,
 * the systems, the tick phases, the event listener factories, the initializers and the content. Every game of the mod is created from the same
 * definition; the definition is immutable.
 */
public final class GameDefinition {
    /**
     * Builds {@link GameDefinition} instances during the registration of a mod. Without registrations, a definition has
     * {@link TickRate#DEFAULT}, the {@link PcgRandom} generator, the entity kinds {@link Unit#KIND} and {@link Projectile#KIND} with their own
     * factories, {@link StandardSlotPolicy#REUSE_RECENT}, no column, shared pools without scratch slot, every pool capacity {@code 0}, no maps,
     * the {@link StandardMapPopulator}, the {@link TableUnitBounds}, unit counts kept by the unit lifecycle, no system, phase, event listener factory
     * or initializer and an empty content.
     * <p>
     * {@link #build()} closes the builder and builds the content ({@link ContentRegistry#build()}); later registrations fail and later builds
     * return the same definition. It registers, after the mod's systems, the default of every engine system the mod left out, in this order:
     * {@link DeclarativeRequirementSystem} without declared requirements, {@link UnlimitedEconomy}, {@link ScanningSpatialIndex},
     * {@link OmniscientVisibility}, {@link StraightLinePathfinding}, {@link NoCollision}, {@link NoOrders}, {@link InstantHitProjectiles},
     * {@link NoProduction}, {@link NoResearch}, {@link NoConstruction} and {@link NoRallyPoints}. A tick phase may name these keys whether the
     * mod registers them or not.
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
        private final @NotNull List<@NotNull StateScope> poolScopes;
        private final @NotNull List<@NotNull Boolean> scratchSlots;

        private @Nullable MapSource maps;
        private @NotNull MapPopulator mapPopulator;

        private @NotNull UnitBoundsFactory unitBounds;
        private boolean countingUnits;

        private final @NotNull List<@NotNull TerrainLayerKey> terrainLayers;
        private final @NotNull Map<@NotNull TerrainLayerKey, TerrainStorage.@NotNull Factory> terrainStorages;

        private final @NotNull SystemRegistry systems;
        private final TickPhaseList.@NotNull Builder phases;
        private final @NotNull List<@NotNull EventListenerFactory> eventListeners;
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

            this.kinds        = new ArrayList<>();
            this.factories    = new ArrayList<>();
            this.slotPolicies = new ArrayList<>();
            this.layouts      = new ArrayList<>();
            this.columns      = new ArrayList<>();
            this.poolScopes   = new ArrayList<>();
            this.scratchSlots = new ArrayList<>();

            this.maps         = null;
            this.mapPopulator = new StandardMapPopulator();

            this.unitBounds    = game -> new TableUnitBounds(game.getContent());
            this.countingUnits = true;

            this.terrainLayers   = new ArrayList<>();
            this.terrainStorages = new LinkedHashMap<>();

            this.systems        = new SystemRegistry();
            this.phases         = new TickPhaseList.Builder();
            this.eventListeners = new ArrayList<>();
            this.initializers   = new ArrayList<>();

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
         * Sets the maps the games are played on. Every game resolves the map of its setup once, before its systems ({@link MapSource#require}).
         * A game that builds its own map sets no maps and attaches it while it is created ({@link Game#attachMap}).
         *
         * @param maps the source of the maps, such as a {@link MapCatalog}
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
         * ({@link PlayerProperties#UNIT_COUNT},
         * {@link PlayerProperties#COMPLETED_UNIT_COUNT}). A game that turns it off writes the two
         * columns itself.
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
         * Registers an entity kind: every game creates a pool of it with the kind's own factory, {@link StandardSlotPolicy#REUSE_RECENT}, the
         * kind's pool capacity, no column, the {@link StateScope#SHARED} scope and no scratch slot until those are set.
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
            this.poolScopes.add(StateScope.SHARED);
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
         * Sets the scope of the pool of an entity kind ({@link StateScope}): which state hashes and which part of the state snapshot hold it
         * ({@link GameDefinition#getPoolScope}).
         * <p>
         * A {@link StateScope#MACHINE} pool is left out of the shared state hash ({@link Game#computeSharedStateHash()}) and kept in the full
         * state hash and the snapshot. A {@link StateScope#LOCAL} pool is left out of both state hashes and the snapshot; a restore leaves it as
         * it is. A column must not refer to a pool of a later scope than its own; {@link Game#create} rejects such a definition
         * ({@link ColumnKey#withScope}).
         * <p>
         * After a restore, a local reference to a shared entity may name another entity in the same slot. The system that owns the local
         * entities clears or rebuilds them ({@link LocalStateRebuilder}).
         *
         * @param kind  the registered entity kind
         * @param scope the scope of the pool
         * @return this instance for chaining
         * @throws IllegalArgumentException if the kind is not registered
         * @throws IllegalStateException    if the builder is closed
         */
        public @NotNull Builder setPoolScope(@NotNull EntityKind<?> kind, @NotNull StateScope scope) {
            this.requireOpen();
            this.poolScopes.set(this.requireKindIndex(kind), scope);

            return this;
        }

        /**
         * Sets whether the pool of an entity kind has a scratch slot ({@link EntityPool#acquireScratch()}): a stand-in entity for type or
         * placement questions about an entity that does not exist yet, which the pool never allocates, lists, references or counts and which the
         * state hash and the state snapshot leave out. A pool with a scratch slot is one-based; {@link Game#create} rejects a pool layout that
         * makes it zero-based ({@link PoolLayout#getIndexBase()}).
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
         * Adds a column of the mod to the pool of an entity kind, for state no system declares. The pool creates these columns in the order they
         * are added, before the columns the systems declare.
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
         * <p>
         * A system that holds resources outside the game implements {@link AutoCloseable}; {@link Game#create} closes it only if the creation
         * fails after the attach began. A created game closes none of its systems.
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
         * Appends a registered system that is also a {@link TickPhase} to the tick phases; the game checks the type when it is created.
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
         * Inserts a phase object directly before the first listed phase of a registered system.
         *
         * @param anchor the key of the system the phase runs before
         * @param phase  the phase, shared by every game of the definition
         * @return this instance for chaining
         * @throws IllegalArgumentException if no phase of the anchor system is listed
         * @throws IllegalStateException    if the builder is closed
         */
        public @NotNull Builder addTickPhaseBefore(@NotNull SystemKey<?> anchor, @NotNull TickPhase phase) {
            this.requireOpen();
            this.phases.addBefore(anchor, phase);

            return this;
        }

        /**
         * Inserts a registered system that is also a {@link TickPhase} directly before the first listed phase of another registered system; the
         * game checks the type when it is created.
         *
         * @param <S>    the system type
         * @param anchor the key of the system the phase runs before
         * @param key    the key of the system
         * @return this instance for chaining
         * @throws IllegalArgumentException if no phase of the anchor system is listed
         * @throws IllegalStateException    if the builder is closed
         */
        public <S extends GameSystem> @NotNull Builder addTickPhaseBefore(@NotNull SystemKey<?> anchor, @NotNull SystemKey<S> key) {
            this.requireOpen();
            this.phases.addBefore(anchor, key);

            return this;
        }

        /**
         * Inserts a phase of a registered system directly before the first listed phase of another registered system: the selector picks the
         * phase of each game's instance of the system once, when the game is created.
         *
         * @param <S>      the system type
         * @param anchor   the key of the system the phase runs before
         * @param key      the key of the system
         * @param selector selects the phase of the system
         * @return this instance for chaining
         * @throws IllegalArgumentException if no phase of the anchor system is listed
         * @throws IllegalStateException    if the builder is closed
         */
        public <S extends GameSystem> @NotNull Builder addTickPhaseBefore(@NotNull SystemKey<?> anchor,
                                                                          @NotNull SystemKey<S> key, @NotNull TickPhaseSelector<? super S> selector) {
            this.requireOpen();
            this.phases.addBefore(anchor, key, selector);

            return this;
        }

        /**
         * Inserts a phase object after the last listed phase of a registered system and the phases inserted after that system before.
         *
         * @param anchor the key of the system the phase runs after
         * @param phase  the phase, shared by every game of the definition
         * @return this instance for chaining
         * @throws IllegalArgumentException if no phase of the anchor system is listed
         * @throws IllegalStateException    if the builder is closed
         */
        public @NotNull Builder addTickPhaseAfter(@NotNull SystemKey<?> anchor, @NotNull TickPhase phase) {
            this.requireOpen();
            this.phases.addAfter(anchor, phase);

            return this;
        }

        /**
         * Inserts a registered system that is also a {@link TickPhase} after the last listed phase of another registered system and the phases
         * inserted after that system before; the game checks the type when it is created.
         *
         * @param <S>    the system type
         * @param anchor the key of the system the phase runs after
         * @param key    the key of the system
         * @return this instance for chaining
         * @throws IllegalArgumentException if no phase of the anchor system is listed
         * @throws IllegalStateException    if the builder is closed
         */
        public <S extends GameSystem> @NotNull Builder addTickPhaseAfter(@NotNull SystemKey<?> anchor, @NotNull SystemKey<S> key) {
            this.requireOpen();
            this.phases.addAfter(anchor, key);

            return this;
        }

        /**
         * Inserts a phase of a registered system after the last listed phase of another registered system and the phases inserted after that
         * system before: the selector picks the phase of each game's instance of the system once, when the game is created.
         *
         * @param <S>      the system type
         * @param anchor   the key of the system the phase runs after
         * @param key      the key of the system
         * @param selector selects the phase of the system
         * @return this instance for chaining
         * @throws IllegalArgumentException if no phase of the anchor system is listed
         * @throws IllegalStateException    if the builder is closed
         */
        public <S extends GameSystem> @NotNull Builder addTickPhaseAfter(@NotNull SystemKey<?> anchor,
                                                                         @NotNull SystemKey<S> key, @NotNull TickPhaseSelector<? super S> selector) {
            this.requireOpen();
            this.phases.addAfter(anchor, key, selector);

            return this;
        }

        /**
         * Adds a terrain layer of the mod's own, such as a ground cover layer: every game with a map has the layer in its terrain
         * ({@link GameTerrain}), with the map's values if the map's terrain has the layer and {@code 0}
         * otherwise. Adding a layer again has no effect.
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
         * Puts a terrain layer of every game into storage the game supplies ({@link TerrainStorage}): the game's layer reads and writes its cells
         * through the storage the factory creates for the game. The layer is one of the map's terrain, such as {@link TerrainLayerKey#ELEVATION}
         * or a passability layer ({@link TerrainLayerKey#ofPassability}), or one of the mod's own, which this adds ({@link #addTerrainLayer}).
         * Setting the storage of a layer again replaces its factory.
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
         * Appends a factory of event listeners that every game calls while it is created, after its systems are attached and before its initializers
         * ({@link EventListenerFactory}). The listeners of the factories follow those the systems add in their attach, in
         * registration order.
         *
         * @param factory the factory, shared by every game of the definition
         * @return this instance for chaining
         * @throws IllegalStateException if the builder is closed
         */
        public @NotNull Builder addEventListeners(@NotNull EventListenerFactory factory) {
            this.requireOpen();
            this.eventListeners.add(factory);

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
                                       List.copyOf(this.poolScopes), List.copyOf(this.scratchSlots),
                                       this.maps, this.mapPopulator, this.unitBounds, this.countingUnits,
                                       List.copyOf(this.terrainLayers),
                                       Map.copyOf(this.terrainStorages),
                                       new SystemRegistry(this.systems),
                                       new TickPhaseList.Builder(this.phases),
                                       List.copyOf(this.eventListeners), List.copyOf(this.initializers), this.content.build());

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
    private final @NotNull List<@NotNull StateScope> poolScopes;
    private final @NotNull List<@NotNull Boolean> scratchSlots;

    private final @Nullable MapSource maps;
    private final @NotNull MapPopulator mapPopulator;

    private final @NotNull UnitBoundsFactory unitBounds;
    private final boolean countingUnits;

    private final @NotNull List<@NotNull TerrainLayerKey> terrainLayers;
    private final @NotNull Map<@NotNull TerrainLayerKey, TerrainStorage.@NotNull Factory> terrainStorages;

    private final @NotNull SystemRegistry systems;
    private final TickPhaseList.@NotNull Builder phases;
    private final @NotNull List<@NotNull EventListenerFactory> eventListeners;
    private final @NotNull List<@NotNull GameInitializer> initializers;

    private final @NotNull ContentDefinition content;

    private GameDefinition(@NotNull TickRate tickRate, @NotNull RandomFactory randomFactory, @NotNull PoolCapacities poolCapacities,
                           @NotNull List<@NotNull EntityKind<?>> kinds, @NotNull List<@NotNull EntityFactory<?>> factories,
                           @NotNull List<@NotNull SlotPolicy> slotPolicies, @NotNull List<@Nullable PoolLayout<?>> layouts,
                           @NotNull List<@NotNull List<@NotNull ColumnKey<?>>> columns,
                           @NotNull List<@NotNull StateScope> poolScopes, @NotNull List<@NotNull Boolean> scratchSlots,
                           @Nullable MapSource maps, @NotNull MapPopulator mapPopulator, @NotNull UnitBoundsFactory unitBounds, boolean countingUnits,
                           @NotNull List<@NotNull TerrainLayerKey> terrainLayers,
                           @NotNull Map<@NotNull TerrainLayerKey, TerrainStorage.@NotNull Factory> terrainStorages,
                           @NotNull SystemRegistry systems,
                           TickPhaseList.@NotNull Builder phases, @NotNull List<@NotNull EventListenerFactory> eventListeners,
                           @NotNull List<@NotNull GameInitializer> initializers, @NotNull ContentDefinition content) {
        this.tickRate       = tickRate;
        this.randomFactory  = randomFactory;
        this.poolCapacities = poolCapacities;

        this.kinds        = kinds;
        this.factories    = factories;
        this.slotPolicies = slotPolicies;
        this.layouts      = layouts;
        this.columns      = columns;
        this.poolScopes   = poolScopes;
        this.scratchSlots = scratchSlots;

        this.maps         = maps;
        this.mapPopulator = mapPopulator;

        this.unitBounds    = unitBounds;
        this.countingUnits = countingUnits;

        this.terrainLayers   = terrainLayers;
        this.terrainStorages = terrainStorages;

        this.systems        = systems;
        this.phases         = phases;
        this.eventListeners = eventListeners;
        this.initializers   = initializers;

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
     * Returns the columns the mod added to the pool of an entity kind ({@link Builder#addColumn}), without the columns the systems declare.
     *
     * @param kind the registered entity kind
     * @return the column keys in the order they were added
     * @throws IllegalArgumentException if the kind is not registered
     */
    public @NotNull List<@NotNull ColumnKey<?>> getColumns(@NotNull EntityKind<?> kind) {
        return this.columns.get(this.requireKindIndex(kind));
    }

    /**
     * Returns the scope of the pool of an entity kind ({@link Builder#setPoolScope}).
     *
     * @param kind the registered entity kind
     * @return the scope of the pool, {@link StateScope#SHARED} unless another is set
     * @throws IllegalArgumentException if the kind is not registered
     */
    public @NotNull StateScope getPoolScope(@NotNull EntityKind<?> kind) {
        return this.poolScopes.get(this.requireKindIndex(kind));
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
     * @return the number of tick phases
     */
    public int getTickPhaseCount() {
        return this.phases.getCount();
    }

    /**
     * @return the factories of event listeners every game calls while it is created, in registration order
     */
    public @NotNull List<@NotNull EventListenerFactory> getEventListenerFactories() {
        return this.eventListeners;
    }

    /**
     * @return the initializers every game runs once it is created, in registration order
     */
    public @NotNull List<@NotNull GameInitializer> getInitializers() {
        return this.initializers;
    }

    /**
     * @return the terrain layers added with {@link Builder#addTerrainLayer} or {@link Builder#setTerrainStorage}, in the order they were added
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
