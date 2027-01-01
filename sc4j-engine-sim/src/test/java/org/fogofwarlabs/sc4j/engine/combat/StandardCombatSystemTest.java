package org.fogofwarlabs.sc4j.engine.combat;

import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.definition.*;
import org.fogofwarlabs.sc4j.engine.content.economy.TypeAmounts;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.economy.StandardEconomySystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.event.EventBus;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemContext;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.lifecycle.DamageCredit;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitRemovedEvent;
import org.fogofwarlabs.sc4j.engine.math.FixedPointUtils;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.movement.StandardMovementSystem;
import org.fogofwarlabs.sc4j.engine.order.*;
import org.fogofwarlabs.sc4j.engine.rules.combat.DamageHit;
import org.fogofwarlabs.sc4j.engine.rules.combat.DamageLayer;
import org.fogofwarlabs.sc4j.engine.rules.combat.TargetFilter;
import org.fogofwarlabs.sc4j.engine.rules.combat.WeaponMount;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.visibility.VisibilitySystem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

/**
 * Tests the damage, death, target and weapon mount rules of the {@link StandardCombatSystem} and the attack order.
 */
final class StandardCombatSystemTest {
    private static final int UNIT_LIMIT = 8;
    private static final int ORDER_LIMIT = 8;
    private static final int FRAME_LIMIT = 400;

    private static final int POINT = 1 << FixedPointUtils.FRACTION_BITS;
    private static final int HALF_POINT = POINT / 2;

    private static final int TOP_SPEED = 512;
    private static final int ACCELERATION = 64;
    private static final int STOPPING_DISTANCE = 2048;
    private static final int TURN_RATE = 40;

    private static final int SOLDIER_HIT_POINTS = 20;
    private static final int SOLDIER_BARRIER = 5;
    private static final int SOLDIER_ARMOR = 2;
    private static final int SOLDIER_SUPPLY = 2;
    private static final int RIFLE_DAMAGE = 10;
    private static final int RIFLE_COOLDOWN = 15;
    private static final int RIFLE_RANGE = 32;
    private static final int MORTAR_MINIMUM_RANGE = 40;
    private static final int MORTAR_RANGE = 200;

    private static final int FOG_MAP_TILES = 32;
    private static final int FOG_NEAR = 96;
    private static final int FOG_FAR = 800;
    private static final int FOG_GAP = 100;

    /**
     * The unit column holding the barrier points of a unit.
     */
    private static final @NotNull ColumnKey<IntColumn> BARRIER_POINTS = ColumnKey.ofInt("test.barrier-points", 0, ColumnReset.ON_ALLOCATE);

    private static final @NotNull TargetFilter AIR_TARGETS = new TargetFilter.Builder().addLayer(MovementLayer.AIR).build();

    /**
     * Absorbs damage while it holds at least one whole point; a hit without damage counts as half a point.
     */
    private static final class BarrierLayer implements DamageLayer {
        private final @NotNull UnitType type;

        private BarrierLayer(@NotNull UnitType type) {
            this.type = type;
        }

        @Override
        public @NotNull String getName() {
            return "Barrier";
        }

        @Override
        public int getPoints(@NotNull Game game, @NotNull Unit unit) {
            return game.getPool(Unit.KIND).getColumn(BARRIER_POINTS).get(unit.getIndex());
        }

        @Override
        public int getMaximumPoints(@NotNull Game game, @NotNull Unit unit) {
            return unit.findType() == this.type ? SOLDIER_BARRIER * POINT : 0;
        }

        @Override
        public void setPoints(@NotNull Game game, @NotNull Unit unit, int points) {
            game.getPool(Unit.KIND).getColumn(BARRIER_POINTS).set(unit.getIndex(), points);
        }

        @Override
        public int absorbDamage(@NotNull Game game, @NotNull DamageHit hit) {
            int points = this.getPoints(game, hit.getTargetUnit());

            if (points < POINT) {
                return 0;
            }

            int damage = hit.getDamage() > 0 ? hit.getDamage() : HALF_POINT;
            int absorbed = Math.min(damage, points);

            hit.setDamage(damage - absorbed);

            return absorbed;
        }
    }

    /**
     * Records the units that leave the game and the credit of each removal.
     */
    private static final class RemovalRecorder implements GameSystem {
        private static final @NotNull SystemKey<RemovalRecorder> KEY = SystemKey.of("removal-recorder", RemovalRecorder.class);

        private final @NotNull List<@NotNull Unit> removedUnits;
        private final @NotNull List<@NotNull List<@Nullable Object>> credits;

        private RemovalRecorder(@NotNull List<@NotNull Unit> removedUnits, @NotNull List<@NotNull List<@Nullable Object>> credits) {
            this.removedUnits = removedUnits;
            this.credits      = credits;
        }

        @Override
        public void attach(@NotNull Game game) {
            game.getEvents().addListener(UnitRemovedEvent.TYPE, this::onUnitRemoved);
        }

        private void onUnitRemoved(@NotNull UnitRemovedEvent event) {
            DamageCredit credit = event.getCredit();

            this.removedUnits.add(event.getUnit());
            this.credits.add(Arrays.asList(credit.findAttackerUnit(), credit.findAttackerPlayer(), credit.findWeapon()));
        }
    }

    private static void updateOrders(@NotNull Game game) {
        EntityPool<Unit> units = game.getPool(Unit.KIND);

        for (Unit unit = units.findFirstUsed(); unit != null; unit = units.findNextUsed(unit)) {
            game.getSystem(OrderSystem.KEY).update(unit);
        }
    }


    private final @NotNull Faction humans;
    private final @NotNull CapacityKind supply;
    private final @NotNull DamageKind explosive;
    private final @NotNull OrderType attack;
    private final @NotNull OrderType guard;
    private final @NotNull MotionProfile walker;
    private final @NotNull WeaponType rifle;
    private final @NotNull WeaponType needle;
    private final @NotNull WeaponType rocket;
    private final @NotNull WeaponType mortar;
    private final @NotNull UnitType soldier;
    private final @NotNull UnitType flyer;
    private final @NotNull UnitType launcher;
    private final @NotNull UnitType guardian;
    private final @NotNull UnitType picker;
    private final @NotNull UnitType mortarman;
    private final @NotNull BarrierLayer barrier;

    private final @NotNull List<@NotNull Unit> removedUnits;
    private final @NotNull List<@NotNull List<@Nullable Object>> credits;
    private final @NotNull List<@NotNull String> weaponEvents;

    private boolean firingCancelled;
    private int rangeBonus;
    private @Nullable Consumer<@NotNull UnitDamagedEvent> damagedAction;

    StandardCombatSystemTest() {
        this.humans    = new Faction(ContentId.of("test", "humans"));
        this.supply    = new CapacityKind(ContentId.of("test", "supply"));
        this.explosive = new DamageKind(ContentId.of("test", "explosive"));
        this.attack    = new OrderType(ContentId.of("test", "attack"));
        this.guard     = new OrderType(ContentId.of("test", "guard"));
        this.walker    = new MotionProfile(ContentId.of("test", "walker"));
        this.rifle     = new WeaponType(ContentId.of("test", "rifle"));
        this.needle    = new WeaponType(ContentId.of("test", "needle"));
        this.rocket    = new WeaponType(ContentId.of("test", "rocket"));
        this.mortar    = new WeaponType(ContentId.of("test", "mortar"));
        this.soldier   = new UnitType(ContentId.of("test", "soldier"));
        this.flyer     = new UnitType(ContentId.of("test", "flyer"));
        this.launcher  = new UnitType(ContentId.of("test", "launcher"));
        this.guardian  = new UnitType(ContentId.of("test", "guardian"));
        this.picker    = new UnitType(ContentId.of("test", "picker"));
        this.mortarman = new UnitType(ContentId.of("test", "mortarman"));
        this.barrier   = new BarrierLayer(this.soldier);

        this.removedUnits = new ArrayList<>();
        this.credits      = new ArrayList<>();
        this.weaponEvents = new ArrayList<>();

        this.firingCancelled = false;
        this.rangeBonus      = 0;
        this.damagedAction   = null;
    }

    @Test
    void weapon_hits_take_damage_layers_then_armor_and_deal_the_minimum_damage() {
        Game game = this.createGame();
        CombatSystem combat = game.getSystem(CombatSystem.KEY);
        Unit attacker = this.createUnit(game, this.soldier, 0, 10, 10);
        Unit target = this.createUnit(game, this.soldier, 1, 20, 10);

        Assertions.assertEquals(List.of(this.barrier), game.getContent().getDefinition().getRules().getDamageLayers(this.soldier));
        Assertions.assertEquals(SOLDIER_BARRIER * POINT, this.barrier.getPoints(game, target));

        combat.dealWeaponDamage(this.rifle, attacker, target);

        Assertions.assertEquals(0, this.barrier.getPoints(game, target));
        Assertions.assertEquals(SOLDIER_HIT_POINTS * POINT - ((RIFLE_DAMAGE - SOLDIER_BARRIER - SOLDIER_ARMOR) * POINT), combat.getHitPoints(target));

        int hitPoints = combat.getHitPoints(target);

        combat.dealWeaponDamage(this.rifle, attacker, target);

        Assertions.assertEquals(hitPoints - (RIFLE_DAMAGE - SOLDIER_ARMOR) * POINT, combat.getHitPoints(target));

        hitPoints = combat.getHitPoints(target);

        combat.dealWeaponDamage(this.needle, attacker, target);

        Assertions.assertEquals(hitPoints - HALF_POINT, combat.getHitPoints(target));
    }

    @Test
    void damaging_listeners_change_the_damage_of_their_kind() {
        Game game = this.createGame();
        CombatSystem combat = game.getSystem(CombatSystem.KEY);
        Unit attacker = this.createUnit(game, this.launcher, 0, 10, 10);
        Unit target = this.createUnit(game, this.soldier, 1, 20, 10);

        this.barrier.setPoints(game, target, 0);

        combat.dealWeaponDamage(this.rocket, attacker, target);

        Assertions.assertEquals(SOLDIER_HIT_POINTS * POINT - (RIFLE_DAMAGE - SOLDIER_ARMOR) * POINT / 2, combat.getHitPoints(target));
    }

    @Test
    void lethal_damage_kills_the_unit_and_frees_its_slot() {
        Game game = this.createGame();
        Unit target = this.createUnit(game, this.soldier, 1, 20, 10);
        CombatSystem combat = game.getSystem(CombatSystem.KEY);
        EconomySystem economy = game.getSystem(EconomySystem.KEY);

        combat.dealDamage(target, combat.getHitPoints(target) - 1, null);

        Assertions.assertEquals(1, combat.getHitPoints(target));
        Assertions.assertTrue(game.getPool(Unit.KIND).isAllocated(target.getIndex()));

        combat.dealDamage(target, 1, null);

        Assertions.assertEquals(0, combat.getHitPoints(target));
        Assertions.assertFalse(game.getPool(Unit.KIND).isAllocated(target.getIndex()));
        Assertions.assertNull(target.findOwner());
        Assertions.assertEquals(List.of(target), this.removedUnits);
        Assertions.assertEquals(List.of(Arrays.asList(null, null, null)), this.credits);
        Assertions.assertEquals(0, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.UNIT_COUNT, game.getPlayer(1), this.soldier));
        Assertions.assertEquals(0, economy.getCapacityUsed(game.getPlayer(1), this.supply, this.humans));
    }

    @Test
    void a_damaged_listener_may_remove_the_lethally_hit_unit_before_its_death() {
        Game game = this.createGame();
        CombatSystem combat = game.getSystem(CombatSystem.KEY);
        Unit target = this.createUnit(game, this.soldier, 1, 20, 10);

        this.damagedAction = event -> {
            if (event.isLethal()) {
                game.getUnitLifecycle().remove(event.getTargetUnit(), RemovalCause.REMOVED);
            }
        };

        combat.dealDamage(target, combat.getHitPoints(target), null);

        Assertions.assertFalse(target.isInGame());
        Assertions.assertEquals(List.of(target), this.removedUnits);
    }

    @Test
    void a_lethal_weapon_hit_credits_the_attacker_its_owner_and_the_weapon() {
        Game game = this.createGame();
        CombatSystem combat = game.getSystem(CombatSystem.KEY);
        Unit attacker = this.createUnit(game, this.soldier, 0, 10, 10);
        Unit target = this.createUnit(game, this.soldier, 1, 20, 10);

        this.barrier.setPoints(game, target, 0);
        combat.dealDamage(target, combat.getHitPoints(target) - 1, null);
        combat.dealWeaponDamage(this.rifle, attacker, target);

        Assertions.assertEquals(List.of(target), this.removedUnits);
        Assertions.assertEquals(List.of(Arrays.asList(attacker, game.getPlayer(0), this.rifle)), this.credits);
        Assertions.assertEquals(1, combat.getKillCount(attacker));
    }

    @Test
    void relations_do_not_limit_an_attack_and_weapons_select_the_target_kind() {
        Game game = this.createGame();
        CombatSystem combat = game.getSystem(CombatSystem.KEY);
        Unit soldier = this.createUnit(game, this.soldier, 0, 10, 10);
        Unit ally = this.createUnit(game, this.soldier, 2, 30, 10);
        Unit enemy = this.createUnit(game, this.soldier, 1, 20, 10);
        Unit enemyFlyer = this.createUnit(game, this.flyer, 1, 20, 20);
        Unit launcher = this.createUnit(game, this.launcher, 0, 10, 20);

        Assertions.assertFalse(game.getRelations().isEnemy(game.getPlayer(0), game.getPlayer(2)));
        Assertions.assertTrue(game.getRelations().isEnemy(game.getPlayer(0), game.getPlayer(1)));
        Assertions.assertTrue(combat.canAttack(soldier, ally));
        Assertions.assertFalse(combat.canAttack(soldier, null));
        Assertions.assertTrue(combat.canAttack(soldier, enemy));
        Assertions.assertFalse(combat.canAttack(soldier, enemyFlyer));
        Assertions.assertTrue(combat.canAttack(launcher, enemyFlyer));
        Assertions.assertSame(this.rocket, combat.getMounts(launcher).get(0).getWeapon());
        Assertions.assertTrue(combat.isInRange(soldier, enemy));
        Assertions.assertFalse(combat.isInRange(soldier, enemyFlyer));
        Assertions.assertFalse(combat.canAttack(launcher, enemy));
    }

    @Test
    void units_attack_with_the_first_mount_for_the_target_and_keep_a_cooldown_per_mount() {
        Game game = this.createGame();
        CombatSystem combat = game.getSystem(CombatSystem.KEY);
        Unit guardian = this.createUnit(game, this.guardian, 0, 10, 10);
        Unit picker = this.createUnit(game, this.picker, 0, 30, 30);
        Unit enemy = this.createUnit(game, this.soldier, 1, 20, 10);
        Unit enemyFlyer = this.createUnit(game, this.flyer, 1, 10, 20);

        List<WeaponMount> mounts = combat.getMounts(guardian);
        WeaponMount rifleMount = mounts.get(0);
        WeaponMount rocketMount = mounts.get(1);

        Assertions.assertEquals(2, mounts.size());
        Assertions.assertSame(rifleMount, combat.findTargetMount(guardian, enemy));
        Assertions.assertSame(rocketMount, combat.findTargetMount(guardian, enemyFlyer));
        Assertions.assertSame(this.rocket, rocketMount.getWeapon());
        Assertions.assertFalse(combat.fireWeapon(guardian, rifleMount, enemyFlyer), "the rifle does not select a flyer");
        Assertions.assertFalse(combat.fireWeapon(guardian, WeaponMount.of(this.rifle), enemy), "not a mount of the guardian");
        Assertions.assertTrue(combat.fireWeapon(guardian, rifleMount, enemy));
        Assertions.assertEquals(RIFLE_COOLDOWN, combat.getRemainingCooldown(guardian, rifleMount));
        Assertions.assertEquals(0, combat.getRemainingCooldown(guardian, rocketMount));
        Assertions.assertFalse(combat.fireWeapon(guardian, rifleMount, enemy));
        Assertions.assertTrue(combat.fireWeapon(guardian, rocketMount, enemyFlyer));
        Assertions.assertEquals(RIFLE_COOLDOWN, combat.getRemainingCooldown(guardian, rocketMount));
        Assertions.assertNull(combat.findTargetMount(picker, enemy), "the mount filter takes the ground away from the rifle");
        Assertions.assertFalse(combat.canAttack(picker, enemyFlyer));
    }

    @Test
    void firing_listeners_hold_a_shot_back_and_the_fired_and_damaged_events_follow_it() {
        Game game = this.createGame();
        CombatSystem combat = game.getSystem(CombatSystem.KEY);
        Unit soldier = this.createUnit(game, this.soldier, 0, 10, 10);
        Unit enemy = this.createUnit(game, this.soldier, 1, 20, 10);
        WeaponMount mount = combat.getMounts(soldier).get(0);

        this.firingCancelled = true;

        Assertions.assertFalse(combat.fireWeapon(soldier, mount, enemy));
        Assertions.assertEquals(0, combat.getRemainingCooldown(soldier, mount));
        Assertions.assertEquals(SOLDIER_HIT_POINTS * POINT, combat.getHitPoints(enemy));

        this.firingCancelled = false;

        Assertions.assertTrue(combat.fireWeapon(soldier, mount, enemy));
        Assertions.assertEquals(RIFLE_COOLDOWN, combat.getRemainingCooldown(soldier, mount));
        Assertions.assertEquals(List.of("firing", "firing", "fired", "damaged 3 absorbed 5 of 20 credited"), this.weaponEvents);
    }

    @Test
    void damage_without_weapon_is_announced_with_its_credit_and_counts_the_kill() {
        Game game = this.createGame();
        CombatSystem combat = game.getSystem(CombatSystem.KEY);
        Unit attacker = this.createUnit(game, this.soldier, 0, 10, 10);
        Unit target = this.createUnit(game, this.soldier, 1, 20, 10);
        DamageCredit credit = new DamageCredit();

        credit.set(attacker, game.getPlayer(0), null);
        combat.dealDamage(target, POINT, null);
        combat.dealDamage(target, combat.getHitPoints(target), credit);

        Assertions.assertEquals(List.of("damaged 1 absorbed 0 of 20", "damaged 19 absorbed 0 of 19 lethal credited"), this.weaponEvents);
        Assertions.assertEquals(List.of(Arrays.asList(attacker, game.getPlayer(0), null)), this.credits);
        Assertions.assertEquals(1, combat.getKillCount(attacker));
    }

    @Test
    void ranging_listeners_change_the_maximum_range_of_a_weapon() {
        Game game = this.createGame();
        CombatSystem combat = game.getSystem(CombatSystem.KEY);
        Unit soldier = this.createUnit(game, this.soldier, 0, 10, 10);
        Unit enemy = this.createUnit(game, this.soldier, 1, 10 + RIFLE_RANGE * 2, 10);

        Assertions.assertFalse(combat.isInRange(soldier, enemy));

        this.rangeBonus = RIFLE_RANGE;

        Assertions.assertTrue(combat.isInRange(soldier, enemy));
    }

    @Test
    void a_set_remaining_cooldown_holds_the_mount_and_foreign_mounts_are_refused() {
        Game game = this.createGame();
        CombatSystem combat = game.getSystem(CombatSystem.KEY);
        Unit guardian = this.createUnit(game, this.guardian, 0, 10, 10);
        Unit enemyFlyer = this.createUnit(game, this.flyer, 1, 10, 20);
        WeaponMount rocketMount = combat.getMounts(guardian).get(1);

        combat.setRemainingCooldown(guardian, rocketMount, RIFLE_COOLDOWN * 2);

        Assertions.assertEquals(RIFLE_COOLDOWN * 2, combat.getRemainingCooldown(guardian, rocketMount));
        Assertions.assertFalse(combat.fireWeapon(guardian, rocketMount, enemyFlyer));
        Assertions.assertThrows(IllegalArgumentException.class, () -> combat.getRemainingCooldown(guardian, WeaponMount.of(this.rocket)));
        Assertions.assertThrows(IllegalArgumentException.class, () -> combat.setRemainingCooldown(guardian, rocketMount, -1));

        combat.setRemainingCooldown(guardian, rocketMount, 0);

        Assertions.assertTrue(combat.fireWeapon(guardian, rocketMount, enemyFlyer));
    }

    @Test
    void units_acquire_the_nearest_enemy_beyond_the_minimum_range_and_never_their_own_or_allied_units() {
        Game game = this.createGame();
        CombatSystem combat = game.getSystem(CombatSystem.KEY);
        Unit mortarman = this.createUnit(game, this.mortarman, 0, 100, 100);
        Unit own = this.createUnit(game, this.soldier, 0, 150, 100);
        Unit ally = this.createUnit(game, this.soldier, 2, 160, 100);
        Unit near = this.createUnit(game, this.soldier, 1, 100 + MORTAR_MINIMUM_RANGE / 2, 100);
        Unit far = this.createUnit(game, this.soldier, 1, 100 + MORTAR_RANGE - 10, 100);

        Assertions.assertTrue(combat.canAttack(mortarman, own));
        Assertions.assertTrue(combat.canAttack(mortarman, ally));
        Assertions.assertTrue(combat.canAttack(mortarman, near));
        Assertions.assertFalse(combat.isInRange(mortarman, near), "inside the minimum range");
        Assertions.assertSame(far, combat.findTarget(mortarman));

        far.setPosition(100 + MORTAR_RANGE + 10, 100);

        Assertions.assertNull(combat.findTarget(mortarman));
    }

    @Test
    void units_acquire_only_targets_their_owner_sees_and_attack_orders_still_follow_detection_only() {
        SkirmishScenario scenario = new SkirmishScenario();
        GameSetup setup = new GameSetup.Builder(new MapReference("open", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.of(0), 0, null))
                .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, Team.of(1), 1, null))
                .build();
        Game game = Game.create(scenario.createDefinition(SkirmishScenario.createOpenMap(FOG_MAP_TILES, FOG_MAP_TILES)).build(), setup);
        CombatSystem combat = game.getSystem(CombatSystem.KEY);
        VisibilitySystem visibility = game.getSystem(VisibilitySystem.KEY);
        Unit archer = SkirmishScenario.spawnUnit(game, game.getPlayer(0), scenario.getArcher(), FOG_NEAR, FOG_NEAR);
        Unit enemy = SkirmishScenario.spawnUnit(game, game.getPlayer(1), scenario.getSpearman(), FOG_FAR, FOG_FAR);

        Assertions.assertNotNull(archer);
        Assertions.assertNotNull(enemy);

        ((TickPhase) visibility).run(game);
        game.getSystem(MovementSystem.KEY).place(archer, FOG_FAR - FOG_GAP, FOG_FAR);

        Assertions.assertFalse(visibility.isUnitVisible(game.getPlayer(0), enemy));
        Assertions.assertNull(combat.findTarget(archer), "the enemy in acquisition range is in the fog");
        Assertions.assertTrue(combat.canAttack(archer, enemy));
        Assertions.assertNotNull(combat.findTargetMount(archer, enemy));

        ((TickPhase) visibility).run(game);

        Assertions.assertTrue(visibility.isUnitVisible(game.getPlayer(0), enemy));
        Assertions.assertSame(enemy, combat.findTarget(archer));
    }

    @Test
    void attack_orders_pursue_fire_on_cooldown_and_end_after_the_kill() {
        Game game = this.createGame();
        Simulation simulation = new Simulation(game);
        CombatSystem combat = game.getSystem(CombatSystem.KEY);
        Unit attacker = this.createUnit(game, this.soldier, 0, 10, 40);
        Unit target = this.createUnit(game, this.soldier, 1, 200, 40);
        int shots = 0;
        int previousHitPoints = combat.getHitPoints(target) + this.barrier.getPoints(game, target);

        game.getSystem(OrderSystem.KEY).assignOrder(attacker, this.attack, OrderTarget.ofUnit(target));

        for (int tick = 0; tick < FRAME_LIMIT && game.getPool(Unit.KIND).isAllocated(target.getIndex()); tick++) {
            simulation.tick();

            int hitPoints = combat.getHitPoints(target) + this.barrier.getPoints(game, target);

            if (hitPoints != previousHitPoints) {
                shots++;

                Assertions.assertEquals(RIFLE_COOLDOWN, combat.getRemainingCooldown(attacker, combat.getMounts(attacker).get(0)));
            }

            previousHitPoints = hitPoints;
        }

        Assertions.assertFalse(game.getPool(Unit.KIND).isAllocated(target.getIndex()));
        Assertions.assertEquals(4, shots);
        Assertions.assertTrue(attacker.getPositionX() > 10);
        Assertions.assertTrue(200 - attacker.getPositionX() <= RIFLE_RANGE);

        simulation.tick();

        Assertions.assertSame(this.guard, game.getSystem(OrderSystem.KEY).findOrderType(attacker));
    }

    private @NotNull Unit createUnit(@NotNull Game game, @NotNull UnitType type, int ownerIndex, int x, int y) {
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        Unit unit = lifecycle.spawn(game.getPlayer(ownerIndex), type, x, y);

        Assertions.assertNotNull(unit);

        lifecycle.complete(unit);

        game.getSystem(MovementSystem.KEY).findMotionState().setMotionProfile(unit, this.walker);
        game.getSystem(MovementSystem.KEY).recalculateSpeed(unit);

        return unit;
    }

    private @NotNull Game createGame() {
        GameDefinition.Builder builder = new GameDefinition.Builder()
                .setPoolCapacity(Unit.KIND, UNIT_LIMIT)
                .setPoolCapacity(StandardOrderSystem.QUEUED_ORDERS, ORDER_LIMIT)
                .useSystem(MovementSystem.KEY, context -> new StandardMovementSystem(SkirmishScenario.MOTION_MODEL))
                .useSystem(EconomySystem.KEY, context -> new StandardEconomySystem())
                .useSystem(CombatSystem.KEY, context -> new StandardCombatSystem.Builder().setMinimumDamage(HALF_POINT).build())
                .useSystem(OrderSystem.KEY, context -> new StandardOrderSystem(this::registerBehaviors))
                .addEventListeners((context, events) -> events.addListener(UnitDamagingEvent.TYPE, this::halveExplosiveDamage))
                .addEventListeners(this::addWeaponListeners)
                .useSystem(RemovalRecorder.KEY, context -> new RemovalRecorder(this.removedUnits, this.credits))
                .addTickPhase(StandardCombatSystemTest::updateOrders)
                .addTickPhase(MovementSystem.KEY);

        builder.addColumn(Unit.KIND, BARRIER_POINTS);

        builder.getContent().register(this.humans);
        builder.getContent().register(this.supply, new TypeDefinition.Builder<>(CapacityKind.KIND).set(CapacityKindProperties.PER_FACTION, true)
                                                                                                  .build());
        builder.getContent().register(this.explosive);
        builder.getContent().register(this.attack);
        builder.getContent().register(this.guard);
        builder.getContent().register(this.walker, new TypeDefinition.Builder<>(MotionProfile.KIND).set(MotionProperties.TOP_SPEED, TOP_SPEED)
                                                                                                   .set(MotionProperties.ACCELERATION, ACCELERATION)
                                                                                                   .set(MotionProperties.STOPPING_DISTANCE, STOPPING_DISTANCE)
                                                                                                   .set(MotionProperties.TURN_RATE, TURN_RATE)
                                                                                                   .build());
        builder.getContent().register(this.rifle, this.createWeapon(RIFLE_DAMAGE, null, MovementLayer.GROUND));
        builder.getContent().register(this.needle, this.createWeapon(1, null, MovementLayer.GROUND));
        builder.getContent().register(this.rocket, this.createWeapon(RIFLE_DAMAGE, this.explosive, MovementLayer.AIR));
        builder.getContent().register(this.soldier, this.createUnitType(List.of(WeaponMount.of(this.rifle))).build());
        builder.getContent().register(this.flyer, this.createUnitType(List.of()).set(UnitProperties.MOVEMENT_LAYER, MovementLayer.AIR).build());
        builder.getContent().register(this.launcher, this.createUnitType(List.of(WeaponMount.of(this.rocket))).build());
        builder.getContent().register(this.guardian, this.createUnitType(List.of(WeaponMount.of(this.rifle), WeaponMount.of(this.rocket))).build());
        builder.getContent().register(this.picker, this.createUnitType(List.of(WeaponMount.of(this.rifle, AIR_TARGETS))).build());
        builder.getContent().register(this.mortar, this.createMortar());
        builder.getContent().register(this.mortarman, this.createUnitType(List.of(WeaponMount.of(this.mortar)))
                                                          .set(UnitProperties.TARGET_ACQUISITION_RANGE, MORTAR_RANGE)
                                                          .build());
        builder.getContent().addDamageLayer(this.soldier, this.barrier);

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.of(0), 0, null))
                .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, Team.of(1), 1, null))
                .addPlayer(new PlayerSlot(2, ControllerKind.HUMAN, Team.of(0), 2, null))
                .build();

        return Game.create(builder.build(), setup);
    }

    private @NotNull TypeDefinition<WeaponType> createWeapon(int damage, @Nullable DamageKind kind, @NotNull MovementLayer target) {
        return new TypeDefinition.Builder<>(WeaponType.KIND).set(WeaponProperties.DAMAGE, damage)
                                                            .set(WeaponProperties.DAMAGE_FACTOR, 1)
                                                            .set(WeaponProperties.DAMAGE_KIND, kind)
                                                            .set(WeaponProperties.COOLDOWN, RIFLE_COOLDOWN)
                                                            .set(WeaponProperties.MAXIMUM_RANGE, RIFLE_RANGE)
                                                            .set(WeaponProperties.TARGETS, new TargetFilter.Builder().addLayer(target).build())
                                                            .build();
    }

    private @NotNull TypeDefinition<WeaponType> createMortar() {
        TargetFilter ground = new TargetFilter.Builder().addLayer(MovementLayer.GROUND).build();

        return new TypeDefinition.Builder<>(WeaponType.KIND).set(WeaponProperties.DAMAGE, RIFLE_DAMAGE)
                                                            .set(WeaponProperties.DAMAGE_FACTOR, 1)
                                                            .set(WeaponProperties.COOLDOWN, RIFLE_COOLDOWN)
                                                            .set(WeaponProperties.MINIMUM_RANGE, MORTAR_MINIMUM_RANGE)
                                                            .set(WeaponProperties.MAXIMUM_RANGE, MORTAR_RANGE)
                                                            .set(WeaponProperties.TARGETS, ground)
                                                            .build();
    }

    private @NotNull TypeDefinition.Builder<UnitType> createUnitType(@NotNull List<@NotNull WeaponMount> weapons) {
        return new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.FACTION, this.humans)
                                                          .set(UnitProperties.HIT_POINTS, SOLDIER_HIT_POINTS)
                                                          .set(UnitProperties.ARMOR, SOLDIER_ARMOR)
                                                          .set(UnitProperties.CAPACITY_USED, TypeAmounts.of(this.supply, SOLDIER_SUPPLY))
                                                          .set(UnitProperties.WEAPONS, weapons)
                                                          .set(UnitProperties.IDLE_ORDER, this.guard);
    }

    private void registerBehaviors(@NotNull Game game, @NotNull OrderRegistry<OrderBehavior<OrderContext>> behaviors) {
        behaviors.register(this.attack, new AttackBehavior((StandardCombatSystem) game.getSystem(CombatSystem.KEY)));
    }

    private void addWeaponListeners(@NotNull SystemContext context, @NotNull EventBus events) {
        events.addListener(WeaponRangingEvent.TYPE, event -> event.setRange(event.getRange() + this.rangeBonus));
        events.addListener(WeaponFiringEvent.TYPE, event -> {
            this.weaponEvents.add("firing");
            event.setCancelled(this.firingCancelled);
        });
        events.addListener(WeaponFiredEvent.TYPE, event -> this.weaponEvents.add("fired"));
        events.addListener(UnitDamagedEvent.TYPE, this::recordDamage);
    }

    private void recordDamage(@NotNull UnitDamagedEvent event) {
        Unit attacker = event.getCredit().findAttackerUnit();

        this.weaponEvents.add("damaged " + event.getDamage() / POINT + " absorbed " + event.getAbsorbedDamage() / POINT + " of " +
                              event.getPreviousHitPoints() / POINT + (event.isLethal() ? " lethal" : "") + (attacker != null ? " credited" : ""));

        if (this.damagedAction != null) {
            this.damagedAction.accept(event);
        }
    }

    private void halveExplosiveDamage(@NotNull UnitDamagingEvent event) {
        if (event.findDamageKind() == this.explosive) {
            event.setDamage(event.getDamage() / 2);
        }
    }
}
