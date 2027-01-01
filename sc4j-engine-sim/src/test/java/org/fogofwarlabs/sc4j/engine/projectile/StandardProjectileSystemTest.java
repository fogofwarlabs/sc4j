package org.fogofwarlabs.sc4j.engine.projectile;

import org.fogofwarlabs.sc4j.engine.combat.AttackBehavior;
import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.combat.StandardCombatSystem;
import org.fogofwarlabs.sc4j.engine.combat.WeaponFiredEvent;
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
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rules.combat.TargetFilter;
import org.fogofwarlabs.sc4j.engine.rules.combat.WeaponMount;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Tests that the {@link StandardProjectileSystem} flies projectiles, hits on arrival, ends projectiles without a hit and calls the end hooks.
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
        public @Nullable MotionState findMotionState() {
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

    private static void updateOrders(@NotNull Game game) {
        EntityPool<Unit> units = game.getPool(Unit.KIND);

        for (Unit unit = units.findFirstUsed(); unit != null; unit = units.findNextUsed(unit)) {
            game.getSystem(OrderSystem.KEY).update(unit);
        }
    }


    private final @NotNull OrderType attack;
    private final @NotNull OrderType guard;

    private final @NotNull MotionProfile arrowFlight;
    private final @NotNull MotionProfile dartThrow;
    private final @NotNull WeaponType bow;
    private final @NotNull WeaponType dart;

    private final @NotNull UnitType archer;

    private final @NotNull List<@NotNull String> launches;
    private final @NotNull List<@NotNull String> ends;
    private final @NotNull List<@Nullable Projectile> firedProjectiles;

    private @Nullable Consumer<@NotNull ProjectileLaunchedEvent> launchAction;
    private @Nullable Consumer<@NotNull ProjectileEndedEvent> endAction;

    StandardProjectileSystemTest() {
        this.attack = new OrderType(ContentId.of("test", "attack"));
        this.guard  = new OrderType(ContentId.of("test", "guard"));

        this.arrowFlight = new MotionProfile(ContentId.of("test", "arrow"));
        this.dartThrow   = new MotionProfile(ContentId.of("test", "dart-throw"));
        this.bow         = new WeaponType(ContentId.of("test", "bow"));
        this.dart        = new WeaponType(ContentId.of("test", "dart"));

        this.archer = new UnitType(ContentId.of("test", "archer"));

        this.launches         = new ArrayList<>();
        this.ends             = new ArrayList<>();
        this.firedProjectiles = new ArrayList<>();

        this.launchAction = null;
        this.endAction    = null;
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

        Assertions.assertEquals(List.of(projectile), this.firedProjectiles);

        Assertions.assertSame(this.bow, projectiles.findWeapon(projectile));

        while (projectiles.getActiveCount() != 0 && ticks < FRAME_LIMIT) {
            int previousX = projectile.getPositionX();

            simulation.tick();
            ticks++;

            Assertions.assertTrue(projectiles.getActiveCount() == 0 || projectile.getPositionX() > previousX);
        }

        Assertions.assertTrue(ticks > 2);
        Assertions.assertNull(projectiles.findWeapon(projectile));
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

        Assertions.assertNotNull(projectiles.launch(this.bow, attacker, target));

        combat.dealDamage(target, combat.getHitPoints(target), null);

        Unit bystander = this.createUnit(game, 1, 300, 40);

        for (int tick = 0; tick < FRAME_LIMIT && projectiles.getActiveCount() != 0; tick++) {
            simulation.tick();
        }

        Assertions.assertEquals(0, projectiles.getActiveCount());
        Assertions.assertEquals(ARCHER_HIT_POINTS * POINT, combat.getHitPoints(bystander));
        Assertions.assertSame(this.guard, orders.findOrderType(attacker));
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

        Assertions.assertNotNull(projectiles.launch(this.bow, attacker, target));

        for (int tick = 0; tick < flightTime; tick++) {
            Assertions.assertEquals(1, projectiles.getActiveCount());

            simulation.tick();
        }

        Assertions.assertEquals(0, projectiles.getActiveCount());
        Assertions.assertEquals(ARCHER_HIT_POINTS * POINT, combat.getHitPoints(target));
        Assertions.assertEquals(List.of("test:bow vanished"), this.ends);
    }

    @Test
    void launched_projectiles_are_announced_and_name_their_weapon_source_and_target() {
        Game game = this.createGame(FRAME_LIMIT);
        ProjectileSystem projectiles = game.getSystem(ProjectileSystem.KEY);
        Unit attacker = this.createUnit(game, 0, 10, 40);
        Unit target = this.createUnit(game, 1, 130, 40);
        Projectile projectile = projectiles.launch(this.bow, attacker, target);

        Assertions.assertNotNull(projectile);
        Assertions.assertEquals(List.of("test:bow of 0 at 130,40 on a unit"), this.launches);
        Assertions.assertSame(this.bow, projectiles.findWeapon(projectile));
        Assertions.assertSame(attacker, projectiles.findSourceUnit(projectile));
        Assertions.assertSame(game.getPlayer(0), projectiles.findSourcePlayer(projectile));
        Assertions.assertSame(target, projectiles.findTargetUnit(projectile));

        game.getSystem(CombatSystem.KEY).dealDamage(attacker, game.getSystem(CombatSystem.KEY).getHitPoints(attacker), null);

        Assertions.assertNull(projectiles.findSourceUnit(projectile));
        Assertions.assertSame(game.getPlayer(0), projectiles.findSourcePlayer(projectile));
    }

    @Test
    void projectiles_launched_at_a_point_land_there_and_removed_projectiles_end_without_a_hit() {
        Game game = this.createGame(FRAME_LIMIT);
        Simulation simulation = new Simulation(game);
        ProjectileSystem projectiles = game.getSystem(ProjectileSystem.KEY);
        Unit attacker = this.createUnit(game, 0, 10, 40);
        List<String> endPositions = new ArrayList<>();

        this.endAction = event -> endPositions.add(event.getX() + "," + event.getY());

        Projectile landing = projectiles.launch(this.bow, attacker, 130, 40);

        Assertions.assertNotNull(landing);
        Assertions.assertNull(projectiles.findTargetUnit(landing));

        for (int tick = 0; tick < FRAME_LIMIT && projectiles.getActiveCount() != 0; tick++) {
            simulation.tick();
        }

        Assertions.assertEquals(130, landing.getPositionX());

        Projectile removed = projectiles.launch(this.bow, attacker, 130, 40);

        Assertions.assertNotNull(removed);

        projectiles.remove(removed);
        projectiles.remove(removed);

        Assertions.assertEquals(0, projectiles.getActiveCount());
        Assertions.assertNull(projectiles.findWeapon(removed));
        Assertions.assertEquals(List.of("test:bow of 0 at 130,40", "test:bow of 0 at 130,40"), this.launches);
        Assertions.assertEquals(List.of("test:bow hit", "test:bow vanished"), this.ends);
        Assertions.assertEquals(List.of("130,40", "10,40"), endPositions);
    }

    @Test
    void an_ended_listener_that_removes_the_ending_projectile_ends_it_once() {
        Game game = this.createGame(FRAME_LIMIT);
        Simulation simulation = new Simulation(game);
        ProjectileSystem projectiles = game.getSystem(ProjectileSystem.KEY);
        Unit attacker = this.createUnit(game, 0, 10, 40);
        Unit target = this.createUnit(game, 1, 130, 40);
        int fullHitPoints = game.getSystem(CombatSystem.KEY).getHitPoints(target);

        this.endAction = event -> projectiles.remove(event.getProjectile());

        Projectile removed = projectiles.launch(this.bow, attacker, target);

        Assertions.assertNotNull(removed);

        projectiles.remove(removed);

        Assertions.assertNotNull(projectiles.launch(this.bow, attacker, target));

        for (int tick = 0; tick < FRAME_LIMIT && projectiles.getActiveCount() != 0; tick++) {
            simulation.tick();
        }

        Assertions.assertEquals(0, projectiles.getActiveCount());
        Assertions.assertEquals(List.of("test:bow vanished", "test:bow hit"), this.ends);
        Assertions.assertEquals(fullHitPoints - ARROW_DAMAGE * POINT, game.getSystem(CombatSystem.KEY).getHitPoints(target));
    }

    @Test
    void a_projectile_a_listener_removes_during_the_run_is_skipped_and_the_later_ones_still_fly() {
        int flightTime = 3;
        Game game = this.createGame(flightTime);
        Simulation simulation = new Simulation(game);
        ProjectileSystem projectiles = game.getSystem(ProjectileSystem.KEY);
        Unit attacker = this.createUnit(game, 0, 10, 40);
        Unit target = this.createUnit(game, 1, 130, 40);
        Projectile first = projectiles.launch(this.bow, attacker, target);
        Projectile second = projectiles.launch(this.bow, attacker, target);
        Projectile third = projectiles.launch(this.bow, attacker, target);

        Assertions.assertNotNull(first);
        Assertions.assertNotNull(second);
        Assertions.assertNotNull(third);

        this.endAction = event -> {
            if (event.getProjectile() == first) {
                projectiles.remove(second);
            }
        };

        for (int tick = 0; tick < flightTime; tick++) {
            Assertions.assertEquals(3, projectiles.getActiveCount());

            simulation.tick();
        }

        Assertions.assertEquals(0, projectiles.getActiveCount());
        Assertions.assertEquals(List.of("test:bow vanished", "test:bow vanished", "test:bow vanished"), this.ends);
    }

    @Test
    void a_projectile_that_cannot_move_hits_at_once_unless_a_launch_listener_removed_it() {
        Game game = this.createGame(FRAME_LIMIT);
        CombatSystem combat = game.getSystem(CombatSystem.KEY);
        ProjectileSystem projectiles = game.getSystem(ProjectileSystem.KEY);
        Unit attacker = this.createUnit(game, 0, 10, 40);
        Unit target = this.createUnit(game, 1, 130, 40);
        int fullHitPoints = combat.getHitPoints(target);
        Projectile thrown = projectiles.launch(this.dart, attacker, target);

        Assertions.assertNotNull(thrown);
        Assertions.assertNull(projectiles.findWeapon(thrown));
        Assertions.assertEquals(fullHitPoints - ARROW_DAMAGE * POINT, combat.getHitPoints(target));

        this.launchAction = event -> projectiles.remove(event.getProjectile());

        Projectile removed = projectiles.launch(this.dart, attacker, target);

        Assertions.assertNotNull(removed);
        Assertions.assertNull(projectiles.findWeapon(removed));
        Assertions.assertEquals(0, projectiles.getActiveCount());
        Assertions.assertEquals(fullHitPoints - ARROW_DAMAGE * POINT, combat.getHitPoints(target));
        Assertions.assertEquals(List.of("test:dart hit", "test:dart vanished"), this.ends);
    }

    @Test
    void units_off_the_map_neither_launch_nor_are_targets() {
        Game game = this.createGame(FRAME_LIMIT);
        ProjectileSystem projectiles = game.getSystem(ProjectileSystem.KEY);
        Unit attacker = this.createUnit(game, 0, 10, 40);
        Unit target = this.createUnit(game, 1, 130, 40);

        game.getUnitLifecycle().enterContainer(target, null);

        Assertions.assertNull(projectiles.launch(this.bow, attacker, target));

        game.getUnitLifecycle().exitContainer(target, 130, 40);
        game.getUnitLifecycle().enterContainer(attacker, null);

        Assertions.assertNull(projectiles.launch(this.bow, attacker, target));
        Assertions.assertNull(projectiles.launch(this.bow, attacker, 130, 40));
        Assertions.assertEquals(List.of(), this.launches);
    }

    @Test
    void launch_should_start_a_projectile_on_its_target_facing_up_when_the_source_has_no_engine_heading() {
        Game game = this.createGame(FRAME_LIMIT, context -> new OwnMotionMovement());
        ProjectileSystem projectiles = game.getSystem(ProjectileSystem.KEY);
        Unit attacker = this.createUnit(game, 0, 10, 40);
        Unit target = this.createUnit(game, 1, 10, 40);

        Assertions.assertNull(game.getSystem(MovementSystem.KEY).findMotionState());
        Assertions.assertNotNull(projectiles.launch(this.bow, attacker, target));

        MotionState motion = projectiles.findMotionState();
        Projectile projectile = this.findProjectile(game);

        Assertions.assertNotNull(motion);
        Assertions.assertSame(motion.getDirectionResolution().get(UP_HEADING_STEP), motion.getHeading(projectile));
        Assertions.assertSame(motion.getDirectionResolution().get(UP_HEADING_STEP), motion.getTargetHeading(projectile));
    }

    private void recordLaunch(@NotNull ProjectileLaunchedEvent event) {
        WeaponType weapon = event.getCredit().findWeapon();
        Player player = event.getCredit().findAttackerPlayer();

        this.launches.add((weapon != null ? weapon.getId().toString() : "none") + " of " + (player != null ? player.getIndex() : "nobody") + " at " +
                          event.getTargetX() + "," + event.getTargetY() + (event.findTargetUnit() != null ? " on a unit" : ""));

        if (this.launchAction != null) {
            this.launchAction.accept(event);
        }
    }

    private void recordFire(@NotNull WeaponFiredEvent event) {
        this.firedProjectiles.add(event.findProjectile());
    }

    private void recordEnd(@NotNull ProjectileEndedEvent event) {
        WeaponType weapon = event.getCredit().findWeapon();

        this.ends.add((weapon != null ? weapon.getId().toString() : "none") + (event.isHit() ? " hit" : " vanished"));

        if (this.endAction != null) {
            this.endAction.accept(event);
        }
    }

    private @NotNull Projectile findProjectile(@NotNull Game game) {
        Projectile projectile = game.getPool(Projectile.KIND).findFirstUsed();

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
                .addEventListeners((context, events) -> events.addListener(ProjectileLaunchedEvent.TYPE, this::recordLaunch))
                .addEventListeners((context, events) -> events.addListener(ProjectileEndedEvent.TYPE, this::recordEnd))
                .addEventListeners((context, events) -> events.addListener(WeaponFiredEvent.TYPE, this::recordFire))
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
        builder.getContent().register(this.dartThrow, new TypeDefinition.Builder<>(MotionProfile.KIND).set(MotionProperties.TOP_SPEED, 0).build());
        builder.getContent().register(this.bow,
                                      new TypeDefinition.Builder<>(WeaponType.KIND).set(WeaponProperties.DAMAGE, ARROW_DAMAGE)
                                                                                   .set(WeaponProperties.DAMAGE_FACTOR, 1)
                                                                                   .set(WeaponProperties.COOLDOWN, ARROW_COOLDOWN)
                                                                                   .set(WeaponProperties.MAXIMUM_RANGE, ARROW_RANGE)
                                                                                   .set(WeaponProperties.PROJECTILE, this.arrowFlight)
                                                                                   .set(WeaponProperties.TARGETS, GROUND_TARGETS)
                                                                                   .build());
        builder.getContent().register(this.dart,
                                      new TypeDefinition.Builder<>(WeaponType.KIND).set(WeaponProperties.DAMAGE, ARROW_DAMAGE)
                                                                                   .set(WeaponProperties.DAMAGE_FACTOR, 1)
                                                                                   .set(WeaponProperties.COOLDOWN, ARROW_COOLDOWN)
                                                                                   .set(WeaponProperties.MAXIMUM_RANGE, ARROW_RANGE)
                                                                                   .set(WeaponProperties.PROJECTILE, this.dartThrow)
                                                                                   .set(WeaponProperties.HOMING, true)
                                                                                   .set(WeaponProperties.TARGETS, GROUND_TARGETS)
                                                                                   .build());
        builder.getContent().register(this.archer,
                                      new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.HIT_POINTS, ARCHER_HIT_POINTS)
                                                                                 .set(UnitProperties.WEAPONS, List.of(WeaponMount.of(this.bow)))
                                                                                 .set(UnitProperties.IDLE_ORDER, this.guard)
                                                                                 .build());

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, Team.NONE, 1, null))
                .build();

        return Game.create(builder.build(), setup);
    }

    private void registerBehaviors(@NotNull Game game, @NotNull OrderRegistry<OrderBehavior<OrderContext>> behaviors) {
        behaviors.register(this.attack, new AttackBehavior((StandardCombatSystem) game.getSystem(CombatSystem.KEY)));
    }
}
