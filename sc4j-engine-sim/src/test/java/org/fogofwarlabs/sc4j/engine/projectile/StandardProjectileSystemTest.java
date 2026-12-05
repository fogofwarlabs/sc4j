package org.fogofwarlabs.sc4j.engine.projectile;

import org.fogofwarlabs.sc4j.engine.combat.AttackBehavior;
import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.combat.StandardCombatSystem;
import org.fogofwarlabs.sc4j.engine.content.definition.MotionProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.WeaponProperties;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.entity.Projectile;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.game.system.SystemFactory;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle;
import org.fogofwarlabs.sc4j.engine.math.FixedPointUtils;
import org.fogofwarlabs.sc4j.engine.movement.Direction;
import org.fogofwarlabs.sc4j.engine.movement.MotionState;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.movement.StandardMovementSystem;
import org.fogofwarlabs.sc4j.engine.order.*;
import org.fogofwarlabs.sc4j.engine.rules.combat.TargetFilter;
import org.fogofwarlabs.sc4j.engine.rules.combat.WeaponMount;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests the engine default projectile system in an engine-only game: an attack with a projectile weapon launches a projectile that flies by the
 * motion algorithm and hits on arrival, a projectile whose target died vanishes without a hit, a projectile vanishes after its flight time, the
 * end hooks hear both ends with the projectile's weapon, and a projectile launched on its target from a source of a movement system with its own
 * motion model faces up.
 */
final class StandardProjectileSystemTest {
    private static final int UNIT_LIMIT = 4;
    private static final int ORDER_LIMIT = 4;
    private static final int PROJECTILE_LIMIT = 4;
    private static final int FRAME_LIMIT = 400;

    private static final int POINT = 1 << FixedPointUtils.FRACTION_BITS;
    private static final int UP_HEADING_STEP = 0;

    private static final @NotNull TargetFilter GROUND_TARGETS = new TargetFilter.Builder().addLayer(MovementLayer.GROUND).build();

    private static final int ARCHER_HIT_POINTS = 30;
    private static final int ARROW_DAMAGE = 10;
    private static final int ARROW_COOLDOWN = 60;
    private static final int ARROW_RANGE = 160;
    private static final int ARROW_SPEED = 1024;

    /**
     * Moves the units by a motion model of its own: it gives no engine motion state, puts a placed unit where it is placed and moves none.
     */
    private static final class OwnMotionMovement implements MovementSystem, TickPhase {
        @Override
        public @Nullable MotionState getMotionState() {
            return null;
        }

        @Override
        public void attach(@NotNull Game game) {
        }

        @Override
        public void place(@NotNull Unit unit, int x, int y) {
            unit.setPosition(x, y);
        }

        @Override
        public void setDestination(@NotNull Unit unit, int x, int y) {
        }

        @Override
        public void setTargetUnit(@NotNull Unit unit, @NotNull Unit targetUnit) {
        }

        @Override
        public void stop(@NotNull Unit unit) {
        }

        @Override
        public void turnTo(@NotNull Unit unit, @NotNull Direction direction) {
        }

        @Override
        public boolean isAtDestination(@NotNull Unit unit) {
            return true;
        }

        @Override
        public void recalculateSpeed(@NotNull Unit unit) {
        }

        @Override
        public void run(@NotNull Game game) {
        }
    }

    private final @NotNull OrderType attack;
    private final @NotNull OrderType guard;

    private final @NotNull MotionProfile arrowFlight;
    private final @NotNull WeaponType bow;

    private final @NotNull UnitType archer;

    private final @NotNull List<@NotNull String> ends;

    StandardProjectileSystemTest() {
        this.attack = new OrderType(ContentId.of("test", "attack"));
        this.guard  = new OrderType(ContentId.of("test", "guard"));

        this.arrowFlight = new MotionProfile(ContentId.of("test", "arrow"));
        this.bow         = new WeaponType(ContentId.of("test", "bow"));

        this.archer = new UnitType(ContentId.of("test", "archer"));

        this.ends = new ArrayList<>();
    }

    @Test
    void projectiles_fly_to_their_target_and_hit_on_arrival() {
        Game game = this.createGame(FRAME_LIMIT);
        CombatSystem combat = game.getSystem(CombatSystem.KEY);
        Simulation simulation = new Simulation(game);
        ProjectileSystem projectiles = game.getSystem(ProjectileSystem.KEY);
        Unit attacker = this.createUnit(game, 0, 10, 40);
        Unit target = this.createUnit(game, 1, 130, 40);
        int fullHitPoints = combat.getHitPoints(target);

        game.getSystem(OrderSystem.KEY).assignOrder(attacker, this.attack, OrderTarget.ofUnit(target));
        simulation.tick();

        Assertions.assertEquals(1, projectiles.getActiveCount());
        Assertions.assertEquals(fullHitPoints, combat.getHitPoints(target));

        Projectile projectile = this.findProjectile(game);
        int ticks = 1;

        Assertions.assertSame(this.bow, projectiles.getWeapon(projectile));

        while (projectiles.getActiveCount() != 0 && ticks < FRAME_LIMIT) {
            int previousX = projectile.getPositionX();

            simulation.tick();
            ticks++;

            Assertions.assertTrue(projectiles.getActiveCount() == 0 || projectile.getPositionX() > previousX);
        }

        Assertions.assertTrue(ticks > 2);
        Assertions.assertNull(projectiles.getWeapon(projectile));
        Assertions.assertEquals(List.of("test:bow hit"), this.ends);
        Assertions.assertEquals(target.getPositionX(), projectile.getPositionX());
        Assertions.assertEquals(fullHitPoints - ARROW_DAMAGE * POINT, combat.getHitPoints(target));

        for (int tick = 0; tick < FRAME_LIMIT && game.getPool(Unit.KIND).isAllocated(target.getIndex()); tick++) {
            simulation.tick();
        }

        Assertions.assertFalse(game.getPool(Unit.KIND).isAllocated(target.getIndex()));
    }

    @Test
    void projectiles_of_a_dead_target_vanish_without_a_hit() {
        Game game = this.createGame(FRAME_LIMIT);
        CombatSystem combat = game.getSystem(CombatSystem.KEY);
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        Simulation simulation = new Simulation(game);
        ProjectileSystem projectiles = game.getSystem(ProjectileSystem.KEY);
        Unit attacker = this.createUnit(game, 0, 10, 40);
        Unit target = this.createUnit(game, 1, 130, 40);

        Assertions.assertTrue(projectiles.launch(this.bow, attacker, target));

        combat.dealDamage(target, combat.getHitPoints(target), null);

        Unit bystander = this.createUnit(game, 1, 300, 40);

        for (int tick = 0; tick < FRAME_LIMIT && projectiles.getActiveCount() != 0; tick++) {
            simulation.tick();
        }

        Assertions.assertEquals(0, projectiles.getActiveCount());
        Assertions.assertEquals(ARCHER_HIT_POINTS * POINT, combat.getHitPoints(bystander));
        Assertions.assertSame(this.guard, orders.getOrderType(attacker));
    }

    @Test
    void projectiles_vanish_after_their_flight_time() {
        int flightTime = 3;
        Game game = this.createGame(flightTime);
        CombatSystem combat = game.getSystem(CombatSystem.KEY);
        Simulation simulation = new Simulation(game);
        ProjectileSystem projectiles = game.getSystem(ProjectileSystem.KEY);
        Unit attacker = this.createUnit(game, 0, 10, 40);
        Unit target = this.createUnit(game, 1, 130, 40);

        Assertions.assertTrue(projectiles.launch(this.bow, attacker, target));

        for (int tick = 0; tick < flightTime; tick++) {
            Assertions.assertEquals(1, projectiles.getActiveCount());

            simulation.tick();
        }

        Assertions.assertEquals(0, projectiles.getActiveCount());
        Assertions.assertEquals(ARCHER_HIT_POINTS * POINT, combat.getHitPoints(target));
        Assertions.assertEquals(List.of("test:bow vanished"), this.ends);
    }

    @Test
    void launch_should_start_a_projectile_on_its_target_facing_up_when_the_source_has_no_engine_heading() {
        Game game = this.createGame(FRAME_LIMIT, context -> new OwnMotionMovement());
        ProjectileSystem projectiles = game.getSystem(ProjectileSystem.KEY);
        Unit attacker = this.createUnit(game, 0, 10, 40);
        Unit target = this.createUnit(game, 1, 10, 40);

        Assertions.assertNull(game.getSystem(MovementSystem.KEY).getMotionState());
        Assertions.assertTrue(projectiles.launch(this.bow, attacker, target));

        MotionState motion = projectiles.getMotionState();
        Projectile projectile = this.findProjectile(game);

        Assertions.assertNotNull(motion);
        Assertions.assertSame(motion.getDirectionResolution().get(UP_HEADING_STEP), motion.getHeading(projectile));
        Assertions.assertSame(motion.getDirectionResolution().get(UP_HEADING_STEP), motion.getTargetHeading(projectile));
    }

    private void recordEnd(@NotNull Projectile projectile, @Nullable WeaponType weapon, boolean hit) {
        this.ends.add((weapon != null ? weapon.getId().toString() : "none") + (hit ? " hit" : " vanished"));
    }

    private @NotNull Projectile findProjectile(@NotNull Game game) {
        Projectile projectile = game.getPool(Projectile.KIND).getFirstUsed();

        Assertions.assertNotNull(projectile);

        return projectile;
    }

    private @NotNull Unit createUnit(@NotNull Game game, int ownerIndex, int x, int y) {
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        Unit unit = lifecycle.spawn(game.getPlayer(ownerIndex), this.archer, x, y);

        Assertions.assertNotNull(unit);

        lifecycle.complete(unit);

        return unit;
    }

    private @NotNull Game createGame(int maximumFlightTime) {
        return this.createGame(maximumFlightTime, context -> new StandardMovementSystem(SkirmishScenario.MOTION_MODEL));
    }

    private @NotNull Game createGame(int maximumFlightTime, @NotNull SystemFactory<? extends MovementSystem> movement) {
        GameDefinition.Builder builder = new GameDefinition.Builder()
                .setPoolCapacity(Unit.KIND, UNIT_LIMIT)
                .setPoolCapacity(StandardOrderSystem.QUEUED_ORDERS, ORDER_LIMIT)
                .setPoolCapacity(Projectile.KIND, PROJECTILE_LIMIT)
                .useSystem(MovementSystem.KEY, movement)
                .useSystem(CombatSystem.KEY, context -> new StandardCombatSystem())
                .useSystem(ProjectileSystem.KEY, context -> new StandardProjectileSystem(maximumFlightTime, SkirmishScenario.MOTION_MODEL))
                .useSystem(OrderSystem.KEY, context -> new StandardOrderSystem(this::registerBehaviors))
                .addHook(ProjectileSystem.PROJECTILE_ENDED, context -> this::recordEnd)
                .addTickPhase(StandardProjectileSystemTest::updateOrders)
                .addTickPhase(ProjectileSystem.KEY)
                .addTickPhase(MovementSystem.KEY);

        builder.getContent().register(this.attack);
        builder.getContent().register(this.guard);
        builder.getContent().register(this.arrowFlight,
                                      new TypeDefinition.Builder<>(MotionProfile.KIND).set(MotionProperties.TOP_SPEED, ARROW_SPEED)
                                                                                      .set(MotionProperties.ACCELERATION, ARROW_SPEED)
                                                                                      .set(MotionProperties.TURN_RATE, 127)
                                                                                      .build());
        builder.getContent().register(this.bow,
                                      new TypeDefinition.Builder<>(WeaponType.KIND).set(WeaponProperties.DAMAGE, ARROW_DAMAGE)
                                                                                   .set(WeaponProperties.DAMAGE_FACTOR, 1)
                                                                                   .set(WeaponProperties.COOLDOWN, ARROW_COOLDOWN)
                                                                                   .set(WeaponProperties.MAXIMUM_RANGE, ARROW_RANGE)
                                                                                   .set(WeaponProperties.PROJECTILE, this.arrowFlight)
                                                                                   .set(WeaponProperties.TARGETS, GROUND_TARGETS)
                                                                                   .build());
        builder.getContent().register(this.archer,
                                      new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.HIT_POINTS, ARCHER_HIT_POINTS)
                                                                                 .set(UnitProperties.WEAPONS, List.of(WeaponMount.of(this.bow)))
                                                                                 .set(UnitProperties.IDLE_ORDER, this.guard)
                                                                                 .build());

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", new byte[0])).addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, 0, 0, null))
                                                                                       .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, 1, 1, null))
                                                                                       .build();

        return Game.create(builder.build(), setup);
    }

    private void registerBehaviors(@NotNull Game game, @NotNull OrderRegistry<OrderBehavior<OrderContext>> behaviors) {
        behaviors.register(this.attack, new AttackBehavior((StandardCombatSystem) game.getSystem(CombatSystem.KEY)));
    }

    private static void updateOrders(@NotNull Game game) {
        EntityPool<Unit> units = game.getPool(Unit.KIND);

        for (Unit unit = units.getFirstUsed(); unit != null; unit = units.getNextUsed(unit)) {
            game.getSystem(OrderSystem.KEY).update(unit);
        }
    }
}
