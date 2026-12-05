package org.fogofwarlabs.sc4j.engine.combat;

import org.fogofwarlabs.sc4j.engine.content.definition.MotionProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.WeaponProperties;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.movement.StandardMovementSystem;
import org.fogofwarlabs.sc4j.engine.order.*;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.engine.production.StandardProductionSystem;
import org.fogofwarlabs.sc4j.engine.rules.combat.TargetFilter;
import org.fogofwarlabs.sc4j.engine.rules.combat.WeaponMount;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests the engine default attack-move, patrol and hold position behaviors in an engine-only game: an attack-moving soldier kills the enemy on
 * its way and then arrives, a patrolling soldier turns back at both ends, and a holding soldier fires only at enemies in range and never moves.
 */
final class AttackMoveBehaviorTest {
    private static final int UNIT_LIMIT = 8;
    private static final int ORDER_LIMIT = 8;
    private static final int ARRIVAL_DISTANCE = 8;
    private static final int WEAPON_RANGE = 32;
    private static final int ACQUISITION_RANGE = 96;
    private static final int FRAME_LIMIT = 1000;
    private static final @NotNull TargetFilter GROUND_TARGETS = new TargetFilter.Builder().addLayer(MovementLayer.GROUND).build();

    private static void updateOrders(@NotNull Game game) {
        for (Unit unit = game.getPool(Unit.KIND).getFirstUsed(); unit != null; unit = game.getPool(Unit.KIND).getNextUsed(unit)) {
            game.getSystem(OrderSystem.KEY).update(unit);
        }
    }


    private final @NotNull MotionProfile walker;
    private final @NotNull WeaponType rifle;
    private final @NotNull OrderType idle;
    private final @NotNull OrderType attackMove;
    private final @NotNull OrderType patrol;
    private final @NotNull OrderType holdPosition;
    private final @NotNull UnitType soldier;
    private final @NotNull UnitType peasant;

    AttackMoveBehaviorTest() {
        this.walker       = new MotionProfile(ContentId.of("test", "walker"));
        this.rifle        = new WeaponType(ContentId.of("test", "rifle"));
        this.idle         = new OrderType(ContentId.of("test", "idle"));
        this.attackMove   = new OrderType(ContentId.of("test", "attack-move"));
        this.patrol       = new OrderType(ContentId.of("test", "patrol"));
        this.holdPosition = new OrderType(ContentId.of("test", "hold-position"));
        this.soldier      = new UnitType(ContentId.of("test", "soldier"));
        this.peasant      = new UnitType(ContentId.of("test", "peasant"));
    }

    @Test
    void attack_moving_soldiers_kill_the_enemy_on_their_way_and_arrive() {
        Game game = this.createGame();
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        Simulation simulation = new Simulation(game);
        Unit unit = this.createUnit(game, 0, this.soldier, 20, 100);
        Unit enemy = this.createUnit(game, 1, this.peasant, 200, 150);

        orders.assignOrder(unit, this.attackMove, OrderTarget.ofPoint(400, 100));

        for (int tick = 0; tick < FRAME_LIMIT && orders.getOrderType(unit) != this.idle; tick++) {
            simulation.tick();
        }

        Assertions.assertFalse(game.getPool(Unit.KIND).isAllocated(enemy.getIndex()));
        Assertions.assertSame(this.idle, orders.getOrderType(unit));
        Assertions.assertTrue(Math.abs(unit.getPositionX() - 400) <= ARRIVAL_DISTANCE);
        Assertions.assertTrue(Math.abs(unit.getPositionY() - 100) <= ARRIVAL_DISTANCE);
    }

    @Test
    void patrolling_soldiers_turn_back_at_both_ends() {
        Game game = this.createGame();
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        Simulation simulation = new Simulation(game);
        Unit unit = this.createUnit(game, 0, this.soldier, 20, 100);
        boolean reachedFarEnd = false;
        boolean returned = false;

        orders.assignOrder(unit, this.patrol, OrderTarget.ofPoint(200, 100));

        for (int tick = 0; tick < FRAME_LIMIT && !returned; tick++) {
            simulation.tick();

            reachedFarEnd |= unit.getPositionX() >= 200 - ARRIVAL_DISTANCE;
            returned = reachedFarEnd && unit.getPositionX() <= 20 + ARRIVAL_DISTANCE;
        }

        Assertions.assertTrue(returned);
        Assertions.assertSame(this.patrol, orders.getOrderType(unit));
    }

    @Test
    void holding_soldiers_fire_only_in_range_and_never_move() {
        Game game = this.createGame();
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        Unit unit = this.createUnit(game, 0, this.soldier, 100, 100);
        Unit far = this.createUnit(game, 1, this.peasant, 100 + ACQUISITION_RANGE - 10, 100);

        orders.assignOrder(unit, this.holdPosition, OrderTarget.ofPoint(0, 0));

        this.runTicks(game, 100);

        Assertions.assertEquals(100, unit.getPositionX());
        Assertions.assertTrue(game.getPool(Unit.KIND).isAllocated(far.getIndex()));

        Unit near = this.createUnit(game, 1, this.peasant, 100, 100 + WEAPON_RANGE - 4);

        this.runTicks(game, 200);

        Assertions.assertFalse(game.getPool(Unit.KIND).isAllocated(near.getIndex()));
        Assertions.assertTrue(game.getPool(Unit.KIND).isAllocated(far.getIndex()));
        Assertions.assertEquals(100, unit.getPositionX());
        Assertions.assertEquals(100, unit.getPositionY());
        Assertions.assertSame(this.holdPosition, orders.getOrderType(unit));
    }

    private void runTicks(@NotNull Game game, int count) {
        Simulation simulation = new Simulation(game);

        for (int tick = 0; tick < count; tick++) {
            simulation.tick();
        }
    }

    private @NotNull Unit createUnit(@NotNull Game game, int player, @NotNull UnitType type, int x, int y) {
        Unit unit = SkirmishScenario.spawnUnit(game, game.getPlayer(player), type, x, y);

        Assertions.assertNotNull(unit);

        return unit;
    }

    private @NotNull Game createGame() {
        GameDefinition.Builder builder = new GameDefinition.Builder()
                .setPoolCapacity(Unit.KIND, UNIT_LIMIT)
                .setPoolCapacity(StandardOrderSystem.QUEUED_ORDERS, ORDER_LIMIT)
                .useSystem(MovementSystem.KEY, context -> new StandardMovementSystem(SkirmishScenario.MOTION_MODEL))
                .useSystem(CombatSystem.KEY, context -> new StandardCombatSystem())
                .useSystem(ProductionSystem.KEY, context -> new StandardProductionSystem.Builder(SkirmishScenario.QUEUE_CAPACITY).build())
                .useSystem(OrderSystem.KEY, context -> new StandardOrderSystem(this::registerBehaviors))
                .addTickPhase(AttackMoveBehaviorTest::updateOrders)
                .addTickPhase(MovementSystem.KEY);

        builder.getContent().register(this.idle);
        builder.getContent().register(this.attackMove);
        builder.getContent().register(this.patrol);
        builder.getContent().register(this.holdPosition);
        builder.getContent().register(this.walker, new TypeDefinition.Builder<>(MotionProfile.KIND).set(MotionProperties.TOP_SPEED, 512)
                                                                                                   .set(MotionProperties.ACCELERATION, 64)
                                                                                                   .set(MotionProperties.STOPPING_DISTANCE, 2048)
                                                                                                   .set(MotionProperties.TURN_RATE, 40)
                                                                                                   .build());
        builder.getContent().register(this.rifle, new TypeDefinition.Builder<>(WeaponType.KIND).set(WeaponProperties.DAMAGE, 6)
                                                                                               .set(WeaponProperties.DAMAGE_FACTOR, 1)
                                                                                               .set(WeaponProperties.COOLDOWN, 15)
                                                                                               .set(WeaponProperties.MAXIMUM_RANGE, WEAPON_RANGE)
                                                                                               .set(WeaponProperties.TARGETS, GROUND_TARGETS)
                                                                                               .build());
        builder.getContent().register(this.soldier, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.MOTION_PROFILE, this.walker)
                                                                                               .set(UnitProperties.HIT_POINTS, 40)
                                                                                               .set(UnitProperties.WEAPONS, List.of(WeaponMount.of(this.rifle)))
                                                                                               .set(UnitProperties.TARGET_ACQUISITION_RANGE, ACQUISITION_RANGE)
                                                                                               .set(UnitProperties.IDLE_ORDER, this.idle)
                                                                                               .build());
        builder.getContent().register(this.peasant, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.MOTION_PROFILE, this.walker)
                                                                                               .set(UnitProperties.HIT_POINTS, 10)
                                                                                               .set(UnitProperties.IDLE_ORDER, this.idle)
                                                                                               .build());

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", new byte[0])).addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, 0, 0, null))
                                                                                       .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, 1, 1, null))
                                                                                       .build();

        return Game.create(builder.build(), setup);
    }

    private void registerBehaviors(@NotNull Game game, @NotNull OrderRegistry<OrderBehavior<OrderContext>> behaviors) {
        CombatSystem combat = game.getSystem(CombatSystem.KEY);

        behaviors.register(this.attackMove, new AttackMoveBehavior(combat, ARRIVAL_DISTANCE));
        behaviors.register(this.patrol, new PatrolBehavior(game, combat, ARRIVAL_DISTANCE));
        behaviors.register(this.holdPosition, new HoldPositionBehavior(combat));
    }
}
