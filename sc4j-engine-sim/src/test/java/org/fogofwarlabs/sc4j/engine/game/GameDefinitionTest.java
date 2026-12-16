package org.fogofwarlabs.sc4j.engine.game;

import org.fogofwarlabs.sc4j.engine.collision.CollisionSystem;
import org.fogofwarlabs.sc4j.engine.collision.NoCollision;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.economy.UnlimitedEconomy;
import org.fogofwarlabs.sc4j.engine.entity.ColumnMarker;
import org.fogofwarlabs.sc4j.engine.entity.EntityKind;
import org.fogofwarlabs.sc4j.engine.entity.Projectile;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.entity.pool.StandardSlotPolicy;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.order.NoOrders;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.order.StandardOrderSystem;
import org.fogofwarlabs.sc4j.engine.path.PathfindingSystem;
import org.fogofwarlabs.sc4j.engine.path.StraightLinePathfinding;
import org.fogofwarlabs.sc4j.engine.pool.PoolCapacities;
import org.fogofwarlabs.sc4j.engine.production.*;
import org.fogofwarlabs.sc4j.engine.projectile.InstantHitProjectiles;
import org.fogofwarlabs.sc4j.engine.projectile.ProjectileSystem;
import org.fogofwarlabs.sc4j.engine.random.PcgRandom;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementSystem;
import org.fogofwarlabs.sc4j.engine.rules.requirement.declarative.DeclarativeRequirementSystem;
import org.fogofwarlabs.sc4j.engine.spatial.ScanningSpatialIndex;
import org.fogofwarlabs.sc4j.engine.spatial.SpatialIndex;
import org.fogofwarlabs.sc4j.engine.spatial.TableUnitBounds;
import org.fogofwarlabs.sc4j.engine.visibility.OmniscientVisibility;
import org.fogofwarlabs.sc4j.engine.visibility.VisibilitySystem;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

/**
 * Tests the game definition and setup: engine defaults, closing on build, validation, entity kinds and what a game takes from each.
 */
final class GameDefinitionTest {
    private static final @NotNull ColumnKey<IntColumn> LEVEL = ColumnKey.ofInt("level", 1, ColumnReset.ON_ALLOCATE);
    private static final @NotNull SystemKey<IdlePhaseSystem> IDLE = SystemKey.of("idle", IdlePhaseSystem.class);
    private static final @NotNull SystemKey<PassiveSystem> PASSIVE = SystemKey.of("passive", PassiveSystem.class);
    private static final @NotNull GameOption<Integer> START_RESOURCES = GameOption.of("startResources", Integer.class, 50);
    private static final @NotNull EntityKind<ColumnMarker> MARKER_KIND = new EntityKind<>("markers", ColumnMarker::new);

    private static final int UNIT_CAPACITY = 12;
    private static final int MARKER_CAPACITY = 5;

    private static final long SEED = 77L;

    /**
     * A system that is a tick phase and does nothing.
     */
    private static final class IdlePhaseSystem implements GameSystem, TickPhase {
        @Override
        public void attach(@NotNull Game game) {
        }

        @Override
        public void run(@NotNull Game game) {
        }
    }

    /**
     * A system that is no tick phase: a game runs it inside its own sequence.
     */
    private static final class PassiveSystem implements GameSystem {
        @Override
        public void attach(@NotNull Game game) {
        }
    }

    /**
     * A mod subclass of the engine unit.
     */
    private static final class ModUnit extends Unit {
        private ModUnit(int index) {
            super(index);
        }
    }

    @Test
    void a_game_rejects_a_listed_phase_system_that_is_no_phase() {
        GameDefinition definition = new GameDefinition.Builder().useSystem(PASSIVE, context -> new PassiveSystem())
                                                                .addTickPhase(PASSIVE)
                                                                .build();
        GameSetup setup = createSetup().build();

        Assertions.assertThrows(IllegalStateException.class, () -> Game.create(definition, setup));
    }

    @Test
    void unit_bounds_factory_receives_the_game_with_its_created_systems() {
        List<Object> seen = new ArrayList<>();
        GameDefinition definition = new GameDefinition.Builder().useSystem(PASSIVE, context -> new PassiveSystem())
                                                                .setUnitBounds(game -> {
                                                                    seen.add(game.getSystem(PASSIVE));

                                                                    return new TableUnitBounds(game.getContent());
                                                                })
                                                                .build();
        Game game = Game.create(definition, createSetup().build());

        Assertions.assertEquals(List.of(game.getSystem(PASSIVE)), seen);
    }

    @Test
    void empty_definition_should_have_the_engine_defaults() {
        GameDefinition definition = new GameDefinition.Builder().build();
        Game game = Game.create(definition, createSetup().build());

        Assertions.assertInstanceOf(PcgRandom.class, game.getRandom());
        Assertions.assertEquals(PoolCapacities.EMPTY, game.getPoolCapacities());
        Assertions.assertEquals(List.of(Unit.KIND, Projectile.KIND), definition.getEntityKinds());
        Assertions.assertSame(StandardSlotPolicy.REUSE_RECENT, definition.getSlotPolicy(Unit.KIND));
        Assertions.assertEquals(0, game.getPool(Unit.KIND).getCapacity());
        Assertions.assertFalse(game.hasPool(MARKER_KIND));
        Assertions.assertEquals(List.of(RequirementSystem.KEY, EconomySystem.KEY, SpatialIndex.KEY, VisibilitySystem.KEY, PathfindingSystem.KEY,
                                        CollisionSystem.KEY, OrderSystem.KEY, ProjectileSystem.KEY, ProductionSystem.KEY, ResearchSystem.KEY,
                                        ConstructionSystem.KEY, RallyPoints.KEY),
                                IntStream.range(0, definition.getSystemCount()).mapToObj(definition::getSystemKey).toList());
        Assertions.assertInstanceOf(DeclarativeRequirementSystem.class, game.getSystem(RequirementSystem.KEY));
        Assertions.assertInstanceOf(UnlimitedEconomy.class, game.getSystem(EconomySystem.KEY));
        Assertions.assertInstanceOf(ScanningSpatialIndex.class, game.getSystem(SpatialIndex.KEY));
        Assertions.assertInstanceOf(OmniscientVisibility.class, game.getSystem(VisibilitySystem.KEY));
        Assertions.assertInstanceOf(StraightLinePathfinding.class, game.getSystem(PathfindingSystem.KEY));
        Assertions.assertInstanceOf(NoCollision.class, game.getSystem(CollisionSystem.KEY));
        Assertions.assertInstanceOf(NoOrders.class, game.getSystem(OrderSystem.KEY));
        Assertions.assertInstanceOf(InstantHitProjectiles.class, game.getSystem(ProjectileSystem.KEY));
        Assertions.assertInstanceOf(NoProduction.class, game.getSystem(ProductionSystem.KEY));
        Assertions.assertInstanceOf(NoResearch.class, game.getSystem(ResearchSystem.KEY));
        Assertions.assertInstanceOf(NoConstruction.class, game.getSystem(ConstructionSystem.KEY));
        Assertions.assertInstanceOf(NoRallyPoints.class, game.getSystem(RallyPoints.KEY));
        Assertions.assertEquals(0, definition.getHookCount());
        Assertions.assertEquals(0, definition.getTickPhaseCount());
    }

    @Test
    void build_should_close_the_builder() {
        GameDefinition.Builder builder = new GameDefinition.Builder();
        GameDefinition definition = builder.build();

        Assertions.assertSame(definition, builder.build());
        Assertions.assertThrows(IllegalStateException.class, () -> builder.setPoolCapacity(Unit.KIND, 1));
        Assertions.assertThrows(IllegalStateException.class, () -> builder.addEntityKind(MARKER_KIND));
        Assertions.assertThrows(IllegalStateException.class, () -> builder.addColumn(Unit.KIND, LEVEL));
        Assertions.assertThrows(IllegalStateException.class, () -> builder.useSystem(IDLE, context -> new IdlePhaseSystem()));
        Assertions.assertThrows(IllegalStateException.class, () -> builder.addInitializer(game -> {
        }));
    }

    @Test
    void build_should_reject_a_phase_of_an_unregistered_system_and_a_column_added_twice() {
        GameDefinition.Builder builder = new GameDefinition.Builder().addTickPhase(IDLE);

        Assertions.assertThrows(IllegalStateException.class, builder::build);

        GameDefinition.Builder columns = new GameDefinition.Builder().addColumn(Unit.KIND, LEVEL);

        Assertions.assertThrows(IllegalArgumentException.class, () -> columns.addColumn(Unit.KIND, LEVEL));
        Assertions.assertDoesNotThrow(() -> columns.addColumn(Projectile.KIND, LEVEL));
    }

    @Test
    void builder_should_reject_an_unregistered_or_twice_registered_entity_kind() {
        GameDefinition.Builder builder = new GameDefinition.Builder();

        Assertions.assertThrows(IllegalArgumentException.class, () -> builder.addColumn(MARKER_KIND, LEVEL));
        Assertions.assertThrows(IllegalArgumentException.class, () -> builder.setSlotPolicy(MARKER_KIND, StandardSlotPolicy.REUSE_OLDEST));
        Assertions.assertThrows(IllegalArgumentException.class, () -> builder.setEntityFactory(MARKER_KIND, ColumnMarker::new));
        Assertions.assertThrows(IllegalArgumentException.class, () -> builder.addEntityKind(Unit.KIND));
        Assertions.assertThrows(IllegalArgumentException.class, () -> builder.addEntityKind(new EntityKind<>("units", ColumnMarker::new)));
    }

    @Test
    void game_should_take_the_setup_pool_capacities_and_options() {
        PoolCapacities setupPoolCapacities = new PoolCapacities.Builder().set(Unit.KIND.getPoolCapacityKey(), 9)
                                                                         .set(Projectile.KIND.getPoolCapacityKey(), 2)
                                                                         .set(StandardOrderSystem.QUEUED_ORDERS, 30)
                                                                         .build();
        GameDefinition definition = new GameDefinition.Builder().setPoolCapacity(Unit.KIND, 4)
                                                                .setPoolCapacity(StandardOrderSystem.QUEUED_ORDERS, 10)
                                                                .setSlotPolicy(Projectile.KIND, StandardSlotPolicy.REUSE_OLDEST)
                                                                .addColumn(Unit.KIND, LEVEL)
                                                                .useSystem(IDLE, context -> new IdlePhaseSystem())
                                                                .addTickPhase(IDLE)
                                                                .build();
        GameSetup setup = createSetup().setPoolCapacities(setupPoolCapacities)
                                       .setOptions(new GameOptions.Builder().set(START_RESOURCES, 75).build())
                                       .build();
        Game game = Game.create(definition, setup);

        Assertions.assertEquals(4, Game.create(definition, createSetup().build()).getPool(Unit.KIND).getCapacity());
        Assertions.assertEquals(9, game.getPool(Unit.KIND).getCapacity());
        Assertions.assertEquals(2, game.getPool(Projectile.KIND).getCapacity());
        Assertions.assertSame(StandardSlotPolicy.REUSE_OLDEST, game.getPool(Projectile.KIND).getPolicy());
        Assertions.assertSame(IDLE, definition.getSystemKey(0));
        Assertions.assertEquals(30, game.getPoolCapacities().get(StandardOrderSystem.QUEUED_ORDERS));
        Assertions.assertEquals(1, game.getPool(Unit.KIND).getColumn(LEVEL).get(9));
        Assertions.assertEquals(75, game.getSetup().getOptions().get(START_RESOURCES));
        Assertions.assertEquals(50, GameOptions.DEFAULTS.get(START_RESOURCES));
        Assertions.assertSame(game.getSystem(IDLE), game.getTickRunner().getPhases().get(0));
        Assertions.assertEquals(2, game.getPlayers().size());
    }

    @Test
    void game_should_run_the_initializers_in_order() {
        List<String> log = new ArrayList<>();
        GameDefinition definition = new GameDefinition.Builder().addInitializer(game -> log.add("draw " + game.getRandom().next()))
                                                                .addInitializer(game -> log.add("second " + game.getClock().getTick()))
                                                                .build();
        Game game = Game.create(definition, createSetup().setSeed(SEED).build());
        PcgRandom expected = new PcgRandom(SEED, PcgRandom.DEFAULT_STREAM);

        expected.setActive(true);

        Assertions.assertEquals(List.of("draw " + expected.next(), "second 0"), log, "the initializers run in order inside a random range");
        Assertions.assertFalse(game.getRandom().isActive(), "the random range closes after the initializers");
        Assertions.assertEquals(expected.saveState(), game.getRandom().saveState());
        Assertions.assertEquals(List.of(), new GameDefinition.Builder().build().getInitializers());
    }

    @Test
    void game_should_fill_the_unit_pool_with_the_entities_of_the_mod_factory() {
        GameDefinition definition = new GameDefinition.Builder().setPoolCapacity(Unit.KIND, UNIT_CAPACITY)
                                                                .setEntityFactory(Unit.KIND, ModUnit::new)
                                                                .build();
        EntityPool<Unit> units = Game.create(definition, createSetup().build()).getPool(Unit.KIND);

        Assertions.assertEquals(UNIT_CAPACITY, units.getCapacity());

        for (int index = 1; index <= UNIT_CAPACITY; index++) {
            Assertions.assertInstanceOf(ModUnit.class, units.get(index));
            Assertions.assertEquals(index, units.get(index).getIndex());
        }
    }

    @Test
    void game_should_create_a_pool_of_a_mod_entity_kind() {
        GameDefinition definition = new GameDefinition.Builder().addEntityKind(MARKER_KIND)
                                                                .setPoolCapacity(MARKER_KIND, MARKER_CAPACITY)
                                                                .setSlotPolicy(MARKER_KIND, StandardSlotPolicy.REUSE_OLDEST)
                                                                .addColumn(MARKER_KIND, LEVEL)
                                                                .build();
        Game game = Game.create(definition, createSetup().build());
        EntityPool<ColumnMarker> markers = game.getPool(MARKER_KIND);
        ColumnMarker marker = game.claimAllocator(MARKER_KIND).allocate();

        Assertions.assertTrue(game.hasPool(MARKER_KIND));
        Assertions.assertEquals(List.of(Unit.KIND, Projectile.KIND, MARKER_KIND), definition.getEntityKinds());
        Assertions.assertEquals(MARKER_CAPACITY, markers.getCapacity());
        Assertions.assertEquals(MARKER_CAPACITY, game.getPoolCapacities().get(MARKER_KIND.getPoolCapacityKey()));
        Assertions.assertSame(StandardSlotPolicy.REUSE_OLDEST, markers.getPolicy());
        Assertions.assertNotNull(marker);
        Assertions.assertEquals(1, markers.getColumn(LEVEL).get(marker.getIndex()));
        Assertions.assertEquals(0, game.getPool(Unit.KIND).getCapacity());
    }

    @Test
    void get_system_should_throw_for_an_unregistered_key() {
        Game game = Game.create(new GameDefinition.Builder().build(), createSetup().build());

        Assertions.assertThrows(IllegalStateException.class, () -> game.getSystem(IDLE));
        Assertions.assertNull(game.findSystem(IDLE));
        Assertions.assertFalse(game.hasSystem(IDLE));
    }

    @Test
    void required_option_should_have_no_default_and_fail_when_not_set() {
        GameOption<String> required = GameOption.required("scenario", String.class);

        Assertions.assertTrue(required.isRequired());
        Assertions.assertNull(required.getDefaultValue());
        Assertions.assertThrows(IllegalStateException.class, () -> GameOptions.DEFAULTS.get(required));
        Assertions.assertEquals("set", new GameOptions.Builder().set(required, "set").build().get(required));
        Assertions.assertFalse(START_RESOURCES.isRequired());
        Assertions.assertThrows(IllegalArgumentException.class, () -> GameOption.required("count", int.class));
    }

    @Test
    void setup_and_pool_capacities_should_reject_invalid_values() {
        GameSetup.Builder setup = createSetup();
        GameDefinition.Builder definition = new GameDefinition.Builder();
        PlayerSlot first = new PlayerSlot(0, ControllerKind.HUMAN, 0, 0, null);

        Assertions.assertThrows(IllegalArgumentException.class, () -> setup.addPlayer(first));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new PlayerSlot(-1, ControllerKind.HUMAN, 0, 0, null));
        Assertions.assertThrows(IllegalArgumentException.class, () -> definition.setPoolCapacity(Unit.KIND, -1));
        Assertions.assertThrows(IllegalArgumentException.class, () -> definition.setPoolCapacity(Unit.KIND, EntityPool.MAXIMUM_CAPACITY + 1));
        Assertions.assertThrows(IllegalArgumentException.class, () -> definition.setPoolCapacity(StandardOrderSystem.QUEUED_ORDERS, -1));
        Assertions.assertThrows(IllegalArgumentException.class, () -> GameOption.of("count", int.class, 1));
    }

    private static GameSetup.@NotNull Builder createSetup() {
        return new GameSetup.Builder(new MapReference("empty", 0L, new byte[0])).addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, 0, 0, null))
                                                                                .addPlayer(new PlayerSlot(1, ControllerKind.COMPUTER, 1, 1, null));
    }
}
