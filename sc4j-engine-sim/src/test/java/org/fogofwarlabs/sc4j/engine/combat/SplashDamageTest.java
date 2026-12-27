package org.fogofwarlabs.sc4j.engine.combat;

import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.WeaponProperties;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.MovementLayer;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.math.FixedPointUtils;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.engine.production.StandardProductionSystem;
import org.fogofwarlabs.sc4j.engine.rules.combat.SplashProfile;
import org.fogofwarlabs.sc4j.engine.rules.combat.SplashTargets;
import org.fogofwarlabs.sc4j.engine.rules.combat.TargetFilter;
import org.fogofwarlabs.sc4j.engine.rules.combat.WeaponMount;
import org.fogofwarlabs.sc4j.engine.visibility.StandardVisibilitySystem;
import org.fogofwarlabs.sc4j.engine.visibility.VisibilitySystem;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests the splash damage, the miss hook and the target rules of the {@link StandardCombatSystem}.
 */
final class SplashDamageTest {
    private static final int HIT_POINTS = 100;
    private static final int DAMAGE = 40;

    private static final int INNER_RADIUS = 10;
    private static final int MIDDLE_RADIUS = 20;
    private static final int OUTER_RADIUS = 30;

    private static final int INNER_SHARE = 100;
    private static final int MIDDLE_SHARE = 50;
    private static final int OUTER_SHARE = 25;
    private static final int WHOLE_SHARE = 100;

    private final @NotNull WeaponType bomb;
    private final @NotNull WeaponType fireBomb;
    private final @NotNull UnitType catapult;
    private final @NotNull UnitType dummy;

    private boolean missing;

    SplashDamageTest() {
        this.bomb     = new WeaponType(ContentId.of("test", "bomb"));
        this.fireBomb = new WeaponType(ContentId.of("test", "fire-bomb"));
        this.catapult = new UnitType(ContentId.of("test", "catapult"));
        this.dummy    = new UnitType(ContentId.of("test", "dummy"));

        this.missing = false;
    }

    @Test
    void units_around_a_hit_take_the_share_of_their_ring() {
        SplashProfile splash = new SplashProfile.Builder().addRing(INNER_RADIUS, INNER_SHARE)
                                                          .addRing(MIDDLE_RADIUS, MIDDLE_SHARE)
                                                          .addRing(OUTER_RADIUS, OUTER_SHARE)
                                                          .build();
        Game game = this.createGame(splash);
        CombatSystem combat = game.getSystem(CombatSystem.KEY);
        Unit attacker = this.createUnit(game, 0, this.catapult, 0, 0);
        Unit target = this.createUnit(game, 1, this.dummy, 200, 200);
        Unit middle = this.createUnit(game, 1, this.dummy, 200 + MIDDLE_RADIUS - 2, 200);
        Unit outer = this.createUnit(game, 1, this.dummy, 200, 200 + OUTER_RADIUS - 2);
        Unit far = this.createUnit(game, 1, this.dummy, 200 + OUTER_RADIUS + 2, 200);
        Unit ally = this.createUnit(game, 0, this.dummy, 205, 200);

        combat.dealWeaponDamage(this.bomb, attacker, target);

        Assertions.assertEquals(HIT_POINTS - DAMAGE << FixedPointUtils.FRACTION_BITS, combat.getHitPoints(target));
        Assertions.assertEquals(HIT_POINTS - DAMAGE / 2 << FixedPointUtils.FRACTION_BITS, combat.getHitPoints(middle));
        Assertions.assertEquals(HIT_POINTS - DAMAGE / 4 << FixedPointUtils.FRACTION_BITS, combat.getHitPoints(outer));
        Assertions.assertEquals(HIT_POINTS << FixedPointUtils.FRACTION_BITS, combat.getHitPoints(far));
        Assertions.assertEquals(HIT_POINTS << FixedPointUtils.FRACTION_BITS, combat.getHitPoints(ally));
    }

    @Test
    void units_inside_a_whole_ring_take_the_whole_damage() {
        Game game = this.createGame(this.createWholeSplash());
        CombatSystem combat = game.getSystem(CombatSystem.KEY);
        Unit attacker = this.createUnit(game, 0, this.catapult, 0, 0);
        Unit target = this.createUnit(game, 1, this.dummy, 200, 200);
        Unit outer = this.createUnit(game, 1, this.dummy, 200, 200 + OUTER_RADIUS - 2);

        combat.dealWeaponDamage(this.bomb, attacker, target);

        Assertions.assertEquals(HIT_POINTS - DAMAGE << FixedPointUtils.FRACTION_BITS, combat.getHitPoints(target));
        Assertions.assertEquals(HIT_POINTS - DAMAGE << FixedPointUtils.FRACTION_BITS, combat.getHitPoints(outer));
    }

    @Test
    void a_weapon_whose_splash_reaches_all_units_hits_allies_and_misses_deal_nothing() {
        Game game = this.createGame(this.createWholeSplash());
        CombatSystem combat = game.getSystem(CombatSystem.KEY);
        Unit attacker = this.createUnit(game, 0, this.catapult, 0, 0);
        Unit target = this.createUnit(game, 1, this.dummy, 200, 200);
        Unit ally = this.createUnit(game, 0, this.dummy, 205, 200);

        combat.dealWeaponDamageAt(this.bomb, attacker, null, 200, 200);

        Assertions.assertEquals(HIT_POINTS << FixedPointUtils.FRACTION_BITS, combat.getHitPoints(ally));
        Assertions.assertEquals(HIT_POINTS - DAMAGE << FixedPointUtils.FRACTION_BITS, combat.getHitPoints(target));

        combat.dealWeaponDamageAt(this.fireBomb, attacker, null, 200, 200);

        Assertions.assertEquals(HIT_POINTS - DAMAGE << FixedPointUtils.FRACTION_BITS, combat.getHitPoints(ally));
        Assertions.assertEquals(HIT_POINTS - 2 * DAMAGE << FixedPointUtils.FRACTION_BITS, combat.getHitPoints(target));

        this.missing = true;

        combat.dealWeaponDamage(this.bomb, attacker, target);

        Assertions.assertEquals(HIT_POINTS - 2 * DAMAGE << FixedPointUtils.FRACTION_BITS, combat.getHitPoints(target));
    }

    @Test
    void neutral_units_can_be_attacked_and_undetected_units_cannot() {
        Game game = this.createGame(this.createWholeSplash());
        CombatSystem combat = game.getSystem(CombatSystem.KEY);
        Unit attacker = this.createUnit(game, 0, this.catapult, 0, 0);
        Unit neutral = this.createUnit(game, 2, this.dummy, 20, 0);
        Unit enemy = this.createUnit(game, 1, this.dummy, 0, 20);

        Assertions.assertFalse(game.getRelations().isEnemy(game.getPlayer(0), game.getPlayer(2)));
        Assertions.assertTrue(combat.canAttack(attacker, neutral));
        Assertions.assertTrue(combat.canAttack(attacker, enemy));

        game.getSystem(VisibilitySystem.KEY).setCloaked(enemy, true);

        Assertions.assertFalse(combat.canAttack(attacker, enemy));
    }

    private @NotNull Unit createUnit(@NotNull Game game, int player, @NotNull UnitType type, int x, int y) {
        Unit unit = SkirmishScenario.spawnUnit(game, game.getPlayer(player), type, x, y);

        Assertions.assertNotNull(unit);

        return unit;
    }

    private @NotNull SplashProfile createWholeSplash() {
        return new SplashProfile.Builder().addRing(OUTER_RADIUS, WHOLE_SHARE).build();
    }

    private TypeDefinition.@NotNull Builder<WeaponType> createBombDefinition(@NotNull SplashProfile splash) {
        TargetFilter groundTargets = new TargetFilter.Builder().addLayer(MovementLayer.GROUND).build();

        return new TypeDefinition.Builder<>(WeaponType.KIND).set(WeaponProperties.DAMAGE, DAMAGE)
                                                            .set(WeaponProperties.DAMAGE_FACTOR, 1)
                                                            .set(WeaponProperties.MAXIMUM_RANGE, 400)
                                                            .set(WeaponProperties.SPLASH, splash)
                                                            .set(WeaponProperties.TARGETS, groundTargets);
    }

    private void answerHitting(@NotNull WeaponHittingEvent event) {
        if (this.missing) {
            event.setCancelled(true);
        }
    }

    private @NotNull Game createGame(@NotNull SplashProfile splash) {
        GameDefinition.Builder builder = new GameDefinition.Builder()
                .setPoolCapacity(Unit.KIND, 8)
                .setMaps(setup -> SkirmishScenario.createOpenMap(8, 8))
                .useSystem(CombatSystem.KEY, context -> new StandardCombatSystem())
                .useSystem(ProductionSystem.KEY, context -> new StandardProductionSystem.Builder(SkirmishScenario.QUEUE_CAPACITY).build())
                .useSystem(VisibilitySystem.KEY, context -> new StandardVisibilitySystem())
                .addEventListeners((context, events) -> events.addListener(WeaponHittingEvent.TYPE, this::answerHitting));

        List<WeaponMount> catapultMounts = List.of(WeaponMount.of(this.bomb));

        builder.getContent().register(this.bomb, this.createBombDefinition(splash).build());
        builder.getContent().register(this.fireBomb, this.createBombDefinition(splash).set(WeaponProperties.SPLASH_TARGETS, SplashTargets.ALL)
                                                         .build());
        builder.getContent().register(this.catapult, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.HIT_POINTS, HIT_POINTS)
                                                                                                .set(UnitProperties.WEAPONS, catapultMounts)
                                                                                                .build());
        builder.getContent().register(this.dummy, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.HIT_POINTS, HIT_POINTS).build());

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, Team.NONE, 1, null))
                .addPlayer(new PlayerSlot(2, ControllerKind.NEUTRAL, Team.NONE, 2, null))
                .build();

        return Game.create(builder.build(), setup);
    }
}
