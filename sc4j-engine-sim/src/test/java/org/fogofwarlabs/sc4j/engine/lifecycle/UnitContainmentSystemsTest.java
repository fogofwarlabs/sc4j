package org.fogofwarlabs.sc4j.engine.lifecycle;

import org.fogofwarlabs.sc4j.engine.collision.CollisionSystem;
import org.fogofwarlabs.sc4j.engine.collision.StandardCollisionSystem;
import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.map.RectangleRegion;
import org.fogofwarlabs.sc4j.engine.map.WorldRegion;
import org.fogofwarlabs.sc4j.engine.math.FixedPointUtils;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.fogofwarlabs.sc4j.engine.movement.MotionState;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.spatial.SpatialIndex;
import org.fogofwarlabs.sc4j.engine.spatial.UnitBounds;
import org.fogofwarlabs.sc4j.engine.spatial.UnitFilter;
import org.fogofwarlabs.sc4j.engine.spatial.UnitList;
import org.fogofwarlabs.sc4j.engine.trigger.*;
import org.fogofwarlabs.sc4j.engine.trigger.action.RemoveUnitsAction;
import org.fogofwarlabs.sc4j.engine.visibility.VisibilitySystem;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests that the engine default systems leave out the units off the map: the spatial index does not hold them, the movement system does not
 * move them, the collision system does not push them and finds exit positions around the container, they give and get no sight, they neither
 * attack nor are attacked, trigger filters find them at their container's position, and removing a container by trigger removes its contents.
 */
final class UnitContainmentSystemsTest {
    private static final int MAP_TILES = 32;
    private static final int CONTAINER_X = 320;
    private static final int CONTAINER_Y = 320;
    private static final int CARGO_X = 640;
    private static final int CARGO_Y = 640;
    private static final int NEARBY = 40;
    private static final int REGION_EXTENT = 8;
    private static final int UNIT_CAPACITY = 16;
    private static final int FAR = 200;
    private static final int MOVEMENT_STEPS = 8;
    private static final int REMOVAL_LIMIT = 2;

    private static @NotNull Unit spawn(@NotNull Game game, @NotNull Player owner, @NotNull UnitType type, int x, int y) {
        Unit unit = SkirmishScenario.spawnUnit(game, owner, type, x, y);

        Assertions.assertNotNull(unit);

        return unit;
    }

    private static boolean findsInIndex(@NotNull Game game, @NotNull Unit unit) {
        UnitList found = new UnitList(UNIT_CAPACITY);
        int x = unit.getPositionX();
        int y = unit.getPositionY();

        game.getSystem(SpatialIndex.KEY).findInRectangle(x - 1, y - 1, x + 1, y + 1, UnitFilter.ANY, found);

        for (int position = 0; position < found.size(); position++) {
            if (found.get(position) == unit) {
                return true;
            }
        }

        return false;
    }

    private static void runMovement(@NotNull Game game) {
        for (int step = 0; step < MOVEMENT_STEPS; step++) {
            ((TickPhase) game.getSystem(MovementSystem.KEY)).run(game);
        }
    }

    private final @NotNull SkirmishScenario scenario;

    UnitContainmentSystemsTest() {
        this.scenario = new SkirmishScenario();
    }

    @Test
    void spatial_index_should_leave_out_a_unit_off_the_map() {
        Game game = this.createGame();
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        Unit container = spawn(game, game.getPlayer(0), this.scenario.getKeep(), CONTAINER_X, CONTAINER_Y);
        Unit cargo = spawn(game, game.getPlayer(0), this.scenario.getSpearman(), CARGO_X, CARGO_Y);

        Assertions.assertTrue(findsInIndex(game, cargo));

        lifecycle.enterContainer(cargo, container);

        Assertions.assertFalse(findsInIndex(game, cargo));
        Assertions.assertFalse(game.getUnitBounds().isPlaced(cargo));
        Assertions.assertTrue(game.getUnitBounds().isPlaced(container));

        lifecycle.exitContainer(cargo, CARGO_X, CARGO_Y);

        Assertions.assertTrue(findsInIndex(game, cargo));

        lifecycle.enterContainer(cargo, container);
        lifecycle.remove(container, RemovalCause.DEATH);

        Assertions.assertFalse(container.isInGame());
        Assertions.assertFalse(cargo.isInGame());
    }

    @Test
    void exit_should_put_the_unit_around_the_outline_of_its_container() {
        Game game = this.createGame();
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        UnitBounds bounds = game.getUnitBounds();
        Unit container = spawn(game, game.getPlayer(0), this.scenario.getKeep(), CONTAINER_X, CONTAINER_Y);
        Unit cargo = spawn(game, game.getPlayer(0), this.scenario.getSpearman(), CARGO_X, CARGO_Y);
        CollisionSystem collision = game.getSystem(CollisionSystem.KEY);

        lifecycle.enterContainer(cargo, container);

        Assertions.assertTrue(lifecycle.exitContainer(cargo, CONTAINER_X, CONTAINER_Y,
                                                      (unit, x, y, position) -> collision.findFreePosition(unit, x, y, container, position)));
        Assertions.assertTrue(cargo.isInWorld());
        Assertions.assertTrue(findsInIndex(game, cargo));
        Assertions.assertTrue(bounds.getRight(cargo) < bounds.getLeft(container) || bounds.getLeft(cargo) > bounds.getRight(container) ||
                              bounds.getBottom(cargo) < bounds.getTop(container) || bounds.getTop(cargo) > bounds.getBottom(container));
    }

    @Test
    void findFreePosition_should_find_a_position_outside_the_source() {
        Game game = this.createGame();
        UnitBounds bounds = game.getUnitBounds();
        CollisionSystem collision = game.getSystem(CollisionSystem.KEY);
        Unit source = spawn(game, game.getPlayer(0), this.scenario.getKeep(), CONTAINER_X, CONTAINER_Y);
        Unit cargo = spawn(game, game.getPlayer(0), this.scenario.getScout(), CARGO_X, CARGO_Y);
        MutablePoint position = new MutablePoint();

        game.getUnitLifecycle().enterContainer(cargo, null);

        Assertions.assertTrue(collision.findFreePosition(cargo, CONTAINER_X, CONTAINER_Y, source, position));

        int horizontalChange = position.getX() - bounds.getCenterX(cargo);
        int verticalChange = position.getY() - bounds.getCenterY(cargo);

        Assertions.assertTrue(bounds.getRight(cargo) + horizontalChange < bounds.getLeft(source) ||
                              bounds.getLeft(cargo) + horizontalChange > bounds.getRight(source) ||
                              bounds.getBottom(cargo) + verticalChange < bounds.getTop(source) ||
                              bounds.getTop(cargo) + verticalChange > bounds.getBottom(source));
    }

    @Test
    void movement_should_not_move_a_unit_off_the_map() {
        Game game = this.createGame();
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        MovementSystem movement = game.getSystem(MovementSystem.KEY);
        MotionState motion = movement.requireMotionState();
        Unit unit = spawn(game, game.getPlayer(0), this.scenario.getSpearman(), CARGO_X, CARGO_Y);

        movement.setDestination(unit, CARGO_X + FAR, CARGO_Y);
        lifecycle.enterContainer(unit, null);
        movement.setDestination(unit, CARGO_X + FAR, CARGO_Y);
        runMovement(game);

        Assertions.assertEquals(CARGO_X, unit.getPositionX());
        Assertions.assertEquals(CARGO_Y, unit.getPositionY());

        lifecycle.exitContainer(unit, CONTAINER_X, CONTAINER_Y);

        Assertions.assertEquals(CONTAINER_X << FixedPointUtils.FRACTION_BITS, motion.getFixedPositionX(unit));
        Assertions.assertEquals(CONTAINER_Y << FixedPointUtils.FRACTION_BITS, motion.getFixedPositionY(unit));
        Assertions.assertTrue(movement.isAtDestination(unit));
    }

    @Test
    void movement_should_lead_a_follower_to_the_container_of_its_target() {
        Game game = this.createGame();
        MovementSystem movement = game.getSystem(MovementSystem.KEY);
        MotionState motion = movement.requireMotionState();
        Unit container = spawn(game, game.getPlayer(0), this.scenario.getKeep(), CONTAINER_X, CONTAINER_Y);
        Unit cargo = spawn(game, game.getPlayer(0), this.scenario.getSpearman(), CARGO_X, CARGO_Y);
        Unit follower = spawn(game, game.getPlayer(0), this.scenario.getScout(), CARGO_X + FAR, CARGO_Y + FAR);

        movement.setTargetUnit(follower, cargo);
        game.getUnitLifecycle().enterContainer(cargo, container);
        runMovement(game);

        Assertions.assertEquals(CONTAINER_X, motion.getMovementDestinationX(follower));
        Assertions.assertEquals(CONTAINER_Y, motion.getMovementDestinationY(follower));
    }

    @Test
    void collision_should_not_push_a_unit_off_the_map_but_a_dying_one() {
        Game game = this.createGame();
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        StandardCollisionSystem collision = (StandardCollisionSystem) game.getSystem(CollisionSystem.KEY);
        Unit contained = spawn(game, game.getPlayer(0), this.scenario.getSpearman(), CARGO_X, CARGO_Y);
        Unit dying = spawn(game, game.getPlayer(0), this.scenario.getSpearman(), CONTAINER_X, CONTAINER_Y);

        Assertions.assertTrue(collision.isPushable(contained));

        lifecycle.enterContainer(contained, null);
        lifecycle.removeUntilReleased(dying, RemovalCause.DEATH);

        Assertions.assertFalse(collision.isPushable(contained));
        Assertions.assertTrue(collision.isPushable(dying));
    }

    @Test
    void remove_units_action_should_remove_the_contents_with_the_container_without_counting_them() {
        Game game = this.createGame();
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        Player owner = game.getPlayer(0);
        Unit container = spawn(game, owner, this.scenario.getKeep(), CONTAINER_X, CONTAINER_Y);
        Unit inner = spawn(game, owner, this.scenario.getKeep(), CARGO_X, CARGO_Y);
        Unit cargo = spawn(game, owner, this.scenario.getSpearman(), CARGO_X, CARGO_Y);
        Unit first = spawn(game, owner, this.scenario.getSpearman(), CARGO_X + FAR, CARGO_Y);
        Unit second = spawn(game, owner, this.scenario.getSpearman(), CARGO_X, CARGO_Y + FAR);
        RemoveUnitsAction action = new RemoveUnitsAction(new TriggerUnitFilter(PlayerSelector.CURRENT, null, null, null),
                                                         RemovalCause.REMOVED, REMOVAL_LIMIT);
        TriggerContext context = new TriggerTestContext(game, owner);

        lifecycle.enterContainer(cargo, inner);
        lifecycle.enterContainer(inner, container);

        Assertions.assertTrue(action.execute(context, new StandardRunningTrigger(new Trigger.Builder().addPlayer(0).build(), owner)));
        Assertions.assertFalse(container.isInGame());
        Assertions.assertFalse(inner.isInGame());
        Assertions.assertFalse(cargo.isInGame());
        Assertions.assertFalse(first.isInGame());
        Assertions.assertTrue(second.isInGame());
    }

    @Test
    void visibility_should_give_and_show_nothing_of_a_unit_off_the_map() {
        Game game = this.createGame();
        Player owner = game.getPlayer(0);
        VisibilitySystem visibility = game.getSystem(VisibilitySystem.KEY);
        Unit unit = spawn(game, owner, this.scenario.getSpearman(), CARGO_X, CARGO_Y);

        ((TickPhase) visibility).run(game);

        Assertions.assertTrue(visibility.isVisible(owner, CARGO_X, CARGO_Y));
        Assertions.assertTrue(visibility.isUnitVisible(owner, unit));

        game.getUnitLifecycle().enterContainer(unit, null);
        ((TickPhase) visibility).run(game);

        Assertions.assertFalse(visibility.isVisible(owner, CARGO_X, CARGO_Y));
        Assertions.assertTrue(visibility.isExplored(owner, CARGO_X, CARGO_Y));
        Assertions.assertFalse(visibility.isUnitVisible(owner, unit));
    }

    @Test
    void combat_should_neither_target_nor_let_attack_a_unit_off_the_map() {
        Game game = this.createGame();
        CombatSystem combat = game.getSystem(CombatSystem.KEY);
        Unit archer = spawn(game, game.getPlayer(0), this.scenario.getArcher(), CARGO_X, CARGO_Y);
        Unit enemy = spawn(game, game.getPlayer(1), this.scenario.getSpearman(), CARGO_X + NEARBY, CARGO_Y);

        ((TickPhase) game.getSystem(VisibilitySystem.KEY)).run(game);

        Assertions.assertTrue(combat.canAttack(archer, enemy));
        Assertions.assertSame(enemy, combat.findTarget(archer));

        game.getUnitLifecycle().enterContainer(enemy, null);

        Assertions.assertFalse(combat.canAttack(archer, enemy));
        Assertions.assertNull(combat.findTarget(archer));

        game.getUnitLifecycle().exitContainer(enemy, CARGO_X + NEARBY, CARGO_Y);
        game.getUnitLifecycle().enterContainer(archer, null);

        Assertions.assertFalse(combat.canAttack(archer, enemy));
        Assertions.assertNull(combat.findTarget(archer));
    }

    @Test
    void trigger_filter_should_find_a_contained_unit_at_its_container_position() {
        Game game = this.createGame();
        Player owner = game.getPlayer(0);
        Unit container = spawn(game, owner, this.scenario.getKeep(), CONTAINER_X, CONTAINER_Y);
        Unit cargo = spawn(game, owner, this.scenario.getSpearman(), CARGO_X, CARGO_Y);
        WorldRegion atContainer = new RectangleRegion("container", CONTAINER_X - REGION_EXTENT, CONTAINER_Y - REGION_EXTENT,
                                                      CONTAINER_X + REGION_EXTENT, CONTAINER_Y + REGION_EXTENT);
        WorldRegion atCargo = new RectangleRegion("cargo", CARGO_X - REGION_EXTENT, CARGO_Y - REGION_EXTENT, CARGO_X + REGION_EXTENT,
                                                  CARGO_Y + REGION_EXTENT);
        TriggerUnitFilter spearmen = new TriggerUnitFilter(PlayerSelector.CURRENT, this.scenario.getSpearman(), null, null);
        TriggerContext context = new TriggerTestContext(game, owner);

        Assertions.assertTrue(spearmen.matches(context, game.getContent().getTable(UnitType.KIND), atCargo, cargo));
        Assertions.assertFalse(spearmen.matches(context, game.getContent().getTable(UnitType.KIND), atContainer, cargo));

        game.getUnitLifecycle().enterContainer(cargo, container);

        Assertions.assertFalse(spearmen.matches(context, game.getContent().getTable(UnitType.KIND), atCargo, cargo));
        Assertions.assertTrue(spearmen.matches(context, game.getContent().getTable(UnitType.KIND), atContainer, cargo));
    }

    private @NotNull Game createGame() {
        GameSetup setup = new GameSetup.Builder(new MapReference("open", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, Team.NONE, 1, null))
                .build();

        return Game.create(this.scenario.createDefinition(SkirmishScenario.createOpenMap(MAP_TILES, MAP_TILES)).build(), setup);
    }
}
