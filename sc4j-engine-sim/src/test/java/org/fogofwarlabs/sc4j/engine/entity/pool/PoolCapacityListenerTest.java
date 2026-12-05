package org.fogofwarlabs.sc4j.engine.entity.pool;

import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.combat.StandardCombatSystem;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.WeaponProperties;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.content.value.CollisionShape;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.fogofwarlabs.sc4j.engine.entity.EntityFactory;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.game.system.SystemContext;
import org.fogofwarlabs.sc4j.engine.math.FixedPointUtils;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.fogofwarlabs.sc4j.engine.path.PathfindingSystem;
import org.fogofwarlabs.sc4j.engine.path.StandardPathfindingSystem;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.engine.production.StandardProductionSystem;
import org.fogofwarlabs.sc4j.engine.rules.combat.SplashProfile;
import org.fogofwarlabs.sc4j.engine.rules.combat.TargetFilter;
import org.fogofwarlabs.sc4j.engine.rules.combat.WeaponMount;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.spatial.SpatialIndex;
import org.fogofwarlabs.sc4j.engine.spatial.StandardSpatialIndex;
import org.fogofwarlabs.sc4j.engine.spatial.UnitFilter;
import org.fogofwarlabs.sc4j.engine.spatial.UnitList;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot;
import org.fogofwarlabs.sc4j.engine.visibility.StandardVisibilitySystem;
import org.fogofwarlabs.sc4j.engine.visibility.VisibilitySystem;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests that a pool notifies its capacity listeners in registration order after a growth and after a restore that changed its capacity, and that
 * the standard spatial index, path finding, visibility and combat splash follow a unit pool that grows in the middle of a game and shrinks and
 * grows again through snapshot restores.
 */
final class PoolCapacityListenerTest {
    private static final int UNIT_CAPACITY = 4;
    private static final int GROWTH_STEP = 4;
    private static final int GROWN_CAPACITY = 12;
    private static final int REQUESTED_CAPACITY = 20;
    private static final int LARGEST_CAPACITY = 64;

    private static final int MAP_TILES = 16;
    private static final int TILE_SIZE = SkirmishScenario.TILE_SIZE;
    private static final int ROW_Y = 4 * TILE_SIZE;
    private static final int WALKER_X = 2 * TILE_SIZE;
    private static final int TOWER_X = 6 * TILE_SIZE;
    private static final int TARGET_X = 10 * TILE_SIZE;
    private static final int CLUSTER_X = 12 * TILE_SIZE;
    private static final int CLUSTER_Y = 12 * TILE_SIZE;
    private static final int ADDED_DUMMIES = 6;
    private static final int CLUSTER_REACH = 2 * TILE_SIZE;

    private static final int HIT_POINTS = 100;
    private static final int DAMAGE = 40;
    private static final int SPLASH_RADIUS = 30;
    private static final int WHOLE_SHARE = 100;
    private static final int WEAPON_RANGE = 1000;
    private static final int UNIT_EXTENT = 6;
    private static final int TOWER_EXTENT = 23;

    /**
     * Lays out a pool of one-based slots that grows by {@value #GROWTH_STEP} slots whenever an allocation finds no free slot.
     *
     * @param <E> the entity type of the kind
     */
    private static final class SteppedGrowth<E extends Entity> implements PoolLayout<E> {
        private final @NotNull EntityFactory<? extends E> factory;

        private SteppedGrowth(@NotNull EntityFactory<? extends E> factory) {
            this.factory = factory;
        }

        @Override
        public @NotNull EntityFactory<? extends E> createFactory(@NotNull SystemContext context) {
            return this.factory;
        }

        @Override
        public @NotNull SlotPolicy createPolicy(@NotNull SystemContext context) {
            return StandardSlotPolicy.REUSE_RECENT;
        }

        @Override
        public @NotNull PoolGrowth createGrowth(@NotNull SystemContext context) {
            return PoolGrowth.ofStep(GROWTH_STEP, LARGEST_CAPACITY);
        }
    }

    private final @NotNull WeaponType bomb;
    private final @NotNull UnitType catapult;
    private final @NotNull UnitType dummy;
    private final @NotNull UnitType soldier;
    private final @NotNull UnitType tower;

    PoolCapacityListenerTest() {
        this.bomb     = new WeaponType(ContentId.of("test", "bomb"));
        this.catapult = new UnitType(ContentId.of("test", "catapult"));
        this.dummy    = new UnitType(ContentId.of("test", "dummy"));
        this.soldier  = new UnitType(ContentId.of("test", "soldier"));
        this.tower    = new UnitType(ContentId.of("test", "tower"));
    }

    @Test
    void a_pool_notifies_its_listeners_in_order_after_a_growth_and_a_restore_that_changed_its_capacity() throws IOException {
        GameDefinition definition = new GameDefinition.Builder().setPoolCapacity(Unit.KIND, UNIT_CAPACITY)
                                                                .setPoolLayout(Unit.KIND, new SteppedGrowth<>(Unit::new))
                                                                .build();
        Game game = Game.create(definition, new GameSetup.Builder(new MapReference("empty", new byte[0])).build());
        EntityPool<Unit> units = game.getPool(Unit.KIND);
        List<String> heard = new ArrayList<>();
        PoolCapacityListener first = (pool, previousCapacity) -> heard.add("first " + previousCapacity + " " + pool.getCapacity());
        PoolCapacityListener second = (pool, previousCapacity) -> heard.add("second " + previousCapacity + " " + pool.getCapacity());

        units.addCapacityListener(first);
        units.addCapacityListener(second);

        StateSnapshot small = StateSnapshot.capture(game);

        for (int count = 0; count <= UNIT_CAPACITY; count++) {
            Assertions.assertNotNull(units.allocate());
        }

        units.grow(REQUESTED_CAPACITY);
        small.restore(game);
        small.restore(game);

        Assertions.assertTrue(units.removeCapacityListener(first));
        Assertions.assertFalse(units.removeCapacityListener(first));

        units.grow(REQUESTED_CAPACITY);

        Assertions.assertEquals(List.of("first 4 8", "second 4 8", "first 8 20", "second 8 20", "first 20 4", "second 20 4", "second 4 20"), heard);
    }

    @Test
    void the_standard_systems_follow_a_unit_pool_that_grows_in_the_middle_of_a_game() throws IOException {
        Game game = this.createGame();
        Simulation simulation = new Simulation(game);
        EntityPool<Unit> units = game.getPool(Unit.KIND);
        Unit walker = this.spawn(game, 0, this.soldier, WALKER_X, ROW_Y);
        Unit attacker = this.spawn(game, 0, this.catapult, WALKER_X, CLUSTER_Y);
        List<Integer> cluster = new ArrayList<>();

        cluster.add(this.spawn(game, 1, this.dummy, CLUSTER_X, CLUSTER_Y).getIndex());
        cluster.add(this.spawn(game, 1, this.dummy, CLUSTER_X + 1, CLUSTER_Y).getIndex());

        simulation.tick();

        long smallHash = game.computeStateHash();
        StateSnapshot small = StateSnapshot.capture(game);

        for (int count = 0; count < ADDED_DUMMIES; count++) {
            cluster.add(this.spawn(game, 1, this.dummy, CLUSTER_X + count, CLUSTER_Y + 1).getIndex());
        }

        int towerIndex = this.spawn(game, 0, this.tower, TOWER_X, ROW_Y).getIndex();

        Assertions.assertEquals(GROWN_CAPACITY, units.getCapacity());
        Assertions.assertTrue(towerIndex > UNIT_CAPACITY);

        game.getSystem(VisibilitySystem.KEY).setCloaked(units.get(towerIndex), true);
        simulation.tick();

        this.assertSystemsHoldGrownSlots(game, walker.getIndex(), towerIndex, cluster);

        long grownHash = game.computeStateHash();
        StateSnapshot grown = StateSnapshot.capture(game);

        small.restore(game);

        Assertions.assertEquals(UNIT_CAPACITY, units.getCapacity());
        Assertions.assertEquals(smallHash, game.computeStateHash());

        simulation.tick();
        grown.restore(game);

        Assertions.assertEquals(GROWN_CAPACITY, units.getCapacity());
        Assertions.assertEquals(grownHash, game.computeStateHash());

        this.assertSystemsHoldGrownSlots(game, walker.getIndex(), towerIndex, cluster);

        CombatSystem combat = game.getSystem(CombatSystem.KEY);

        combat.dealWeaponDamage(this.bomb, units.get(attacker.getIndex()), units.get(cluster.getFirst()));

        for (int index : cluster) {
            Assertions.assertEquals(HIT_POINTS - DAMAGE << FixedPointUtils.FRACTION_BITS, combat.getHitPoints(units.get(index)),
                                    "the splash reaches the unit " + index);
        }
    }

    /**
     * Checks that the spatial index finds the units of the grown slots, that the cloaked structure of the highest slot is hidden from the other
     * player, and that a path past it bends around it.
     */
    private void assertSystemsHoldGrownSlots(@NotNull Game game, int walkerIndex, int towerIndex, @NotNull List<Integer> cluster) {
        EntityPool<Unit> units = game.getPool(Unit.KIND);
        SpatialIndex index = game.getSystem(SpatialIndex.KEY);
        VisibilitySystem visibility = game.getSystem(VisibilitySystem.KEY);
        PathfindingSystem paths = game.getSystem(PathfindingSystem.KEY);
        UnitList found = new UnitList(GROWN_CAPACITY);
        MutablePoint waypoint = new MutablePoint();
        List<Integer> expectedIndices = new ArrayList<>(cluster);
        List<Integer> foundIndices = new ArrayList<>();
        Unit structure = units.get(towerIndex);

        expectedIndices.sort(null);

        index.findInRectangle(CLUSTER_X - CLUSTER_REACH, CLUSTER_Y - CLUSTER_REACH, CLUSTER_X + CLUSTER_REACH, CLUSTER_Y + CLUSTER_REACH,
                              UnitFilter.ANY, found);

        for (int position = 0; position < found.size(); position++) {
            foundIndices.add(found.get(position).getIndex());
        }

        Assertions.assertEquals(expectedIndices, foundIndices, "the units of one bucket in slot order");
        Assertions.assertSame(structure, index.findNearest(TOWER_X, ROW_Y, 0, UnitFilter.ANY));
        Assertions.assertTrue(visibility.isDetected(game.getPlayer(0), structure));
        Assertions.assertFalse(visibility.isDetected(game.getPlayer(1), structure));
        Assertions.assertTrue(paths.updatePath(units.get(walkerIndex), TARGET_X, ROW_Y));
        Assertions.assertTrue(paths.getWaypoint(units.get(walkerIndex), waypoint));
        Assertions.assertNotEquals(ROW_Y, waypoint.getY(), "the path bends around the structure of the highest slot");
    }

    private @NotNull Unit spawn(@NotNull Game game, int player, @NotNull UnitType type, int x, int y) {
        Unit unit = SkirmishScenario.spawnUnit(game, game.getPlayer(player), type, x, y);

        Assertions.assertNotNull(unit);

        return unit;
    }

    private @NotNull Game createGame() {
        SplashProfile splash = new SplashProfile.Builder().addRing(SPLASH_RADIUS, WHOLE_SHARE).build();
        TargetFilter groundTargets = new TargetFilter.Builder().addLayer(MovementLayer.GROUND).build();
        List<WeaponMount> bombMounts = List.of(WeaponMount.of(this.bomb));
        CollisionShape soldierShape = CollisionShape.box(UNIT_EXTENT);
        CollisionShape towerShape = CollisionShape.box(TOWER_EXTENT);
        GameDefinition.Builder builder = new GameDefinition.Builder()
                .setPoolCapacity(Unit.KIND, UNIT_CAPACITY)
                .setPoolLayout(Unit.KIND, new SteppedGrowth<>(Unit::new))
                .setMaps(setup -> SkirmishScenario.createOpenMap(MAP_TILES, MAP_TILES))
                .useSystem(SpatialIndex.KEY, context -> new StandardSpatialIndex())
                .useSystem(PathfindingSystem.KEY, context -> new StandardPathfindingSystem())
                .useSystem(CombatSystem.KEY, context -> new StandardCombatSystem())
                .useSystem(ProductionSystem.KEY, context -> new StandardProductionSystem.Builder(SkirmishScenario.QUEUE_CAPACITY).build())
                .useSystem(VisibilitySystem.KEY, context -> new StandardVisibilitySystem())
                .addTickPhase(VisibilitySystem.KEY);

        builder.getContent().register(this.bomb, new TypeDefinition.Builder<>(WeaponType.KIND).set(WeaponProperties.DAMAGE, DAMAGE)
                                                                                              .set(WeaponProperties.DAMAGE_FACTOR, 1)
                                                                                              .set(WeaponProperties.MAXIMUM_RANGE, WEAPON_RANGE)
                                                                                              .set(WeaponProperties.SPLASH, splash)
                                                                                              .set(WeaponProperties.TARGETS, groundTargets)
                                                                                              .build());
        builder.getContent().register(this.catapult, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.HIT_POINTS, HIT_POINTS)
                                                                                                .set(UnitProperties.WEAPONS, bombMounts)
                                                                                                .build());
        builder.getContent().register(this.dummy, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.HIT_POINTS, HIT_POINTS).build());
        builder.getContent().register(this.soldier, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.HIT_POINTS, HIT_POINTS)
                                                                                               .set(UnitProperties.COLLISION, soldierShape)
                                                                                               .build());
        builder.getContent().register(this.tower, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.HIT_POINTS, HIT_POINTS)
                                                                                             .add(UnitProperties.TAGS, UnitTag.STRUCTURE)
                                                                                             .set(UnitProperties.COLLISION, towerShape)
                                                                                             .build());

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", new byte[0])).addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, 0, 0, null))
                                                                                       .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, 1, 1, null))
                                                                                       .build();

        return Game.create(builder.build(), setup);
    }
}
