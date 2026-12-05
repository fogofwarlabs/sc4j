package org.fogofwarlabs.sc4j.engine.animation.effect;

import org.fogofwarlabs.sc4j.engine.animation.AnimationLibrary;
import org.fogofwarlabs.sc4j.engine.animation.AnimationProgram;
import org.fogofwarlabs.sc4j.engine.animation.AnimationServices;
import org.fogofwarlabs.sc4j.engine.animation.AnimationSet;
import org.fogofwarlabs.sc4j.engine.animation.instruction.End;
import org.fogofwarlabs.sc4j.engine.animation.instruction.FireWeapon;
import org.fogofwarlabs.sc4j.engine.animation.instruction.Wait;
import org.fogofwarlabs.sc4j.engine.animation.system.*;
import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.content.type.AnimationKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.entity.Projectile;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests the standard weapon effects in an engine-only skirmish game: the weapon instruction of a unit's animation fires the weapon of a mount at the
 * unit's order target through the combat system, dealing its damage or launching its projectile once per cooldown, and does nothing without a
 * target or mount.
 */
final class StandardWeaponEffectsTest {
    private static final int MAP_TILES = 40;
    private static final int INSTRUCTION_LIMIT = 100;
    private static final int TARGET_DISTANCE = 30;
    private static final @NotNull AnimationKind FIRE_FIRST_MOUNT = new AnimationKind(ContentId.of("test", "fire-first-mount"));
    private static final @NotNull AnimationKind FIRE_SECOND_MOUNT = new AnimationKind(ContentId.of("test", "fire-second-mount"));

    private final @NotNull SkirmishScenario scenario;
    private final @NotNull AnimationProgram fireProgram;
    private final @NotNull AnimationSet fireSet;

    StandardWeaponEffectsTest() {
        this.scenario    = new SkirmishScenario();
        this.fireProgram = new AnimationProgram(ContentId.of("test", "fire"),
                                                List.of(new FireWeapon(0), new Wait(1), End.INSTANCE, new FireWeapon(1), new Wait(1), End.INSTANCE),
                                                List.of());
        this.fireSet     = new AnimationSet.Builder(ContentId.of("test", "fire")).setAnimation(FIRE_FIRST_MOUNT, this.fireProgram, 0)
                                                                                 .setAnimation(FIRE_SECOND_MOUNT, this.fireProgram, 3)
                                                                                 .build();
    }

    @Test
    void fire_weapon_of_mount_zero_deals_the_weapon_damage_to_the_order_target() {
        Game game = this.createGame();
        CombatSystem combat = game.getSystem(CombatSystem.KEY);
        Unit spearman = this.spawnUnit(game, 0, this.scenario.getSpearman(), 300);
        Unit target = this.spawnUnit(game, 1, this.scenario.getBrute(), 300 + TARGET_DISTANCE);
        Unit reference = this.spawnUnit(game, 1, this.scenario.getBrute(), 600);
        WeaponType spear = combat.getWeapon(spearman, 0);
        int hitPoints = combat.getHitPoints(target);

        Assertions.assertNotNull(spear);

        game.getSystem(OrderSystem.KEY).setOrderTargetUnit(spearman, target);
        this.fire(game, spearman, FIRE_FIRST_MOUNT);
        combat.dealWeaponDamage(spear, spearman, reference);

        Assertions.assertTrue(combat.getHitPoints(target) < hitPoints);
        Assertions.assertEquals(combat.getHitPoints(reference), combat.getHitPoints(target));
        Assertions.assertEquals(0, game.getPool(Projectile.KIND).getAllocatedCount());
    }

    @Test
    void fire_weapon_of_a_projectile_weapon_launches_a_projectile_at_the_order_target() {
        Game game = this.createGame();
        CombatSystem combat = game.getSystem(CombatSystem.KEY);
        Unit archer = this.spawnUnit(game, 0, this.scenario.getArcher(), 300);
        Unit target = this.spawnUnit(game, 1, this.scenario.getBrute(), 300 + TARGET_DISTANCE);
        int hitPoints = combat.getHitPoints(target);

        game.getSystem(OrderSystem.KEY).setOrderTargetUnit(archer, target);
        this.fire(game, archer, FIRE_FIRST_MOUNT);

        Assertions.assertEquals(1, game.getPool(Projectile.KIND).getAllocatedCount());
        Assertions.assertEquals(hitPoints, combat.getHitPoints(target));
    }

    @Test
    void fire_weapon_waits_for_the_cooldown_of_the_mount() {
        Game game = this.createGame();
        CombatSystem combat = game.getSystem(CombatSystem.KEY);
        Unit spearman = this.spawnUnit(game, 0, this.scenario.getSpearman(), 300);
        Unit target = this.spawnUnit(game, 1, this.scenario.getBrute(), 300 + TARGET_DISTANCE);

        game.getSystem(OrderSystem.KEY).setOrderTargetUnit(spearman, target);
        this.fire(game, spearman, FIRE_FIRST_MOUNT);

        int hitPoints = combat.getHitPoints(target);

        Assertions.assertTrue(combat.getRemainingCooldown(spearman, 0) > 0);

        this.fire(game, spearman, FIRE_FIRST_MOUNT);

        Assertions.assertEquals(hitPoints, combat.getHitPoints(target));
    }

    @Test
    void fire_weapon_does_nothing_without_an_order_target_or_a_weapon_at_the_mount() {
        Game game = this.createGame();
        CombatSystem combat = game.getSystem(CombatSystem.KEY);
        Unit idle = this.spawnUnit(game, 0, this.scenario.getSpearman(), 300);
        Unit oneMount = this.spawnUnit(game, 0, this.scenario.getSpearman(), 900);
        Unit target = this.spawnUnit(game, 1, this.scenario.getBrute(), 900 + TARGET_DISTANCE);
        int hitPoints = combat.getHitPoints(target);

        Assertions.assertEquals(1, combat.getMountCount(oneMount));

        game.getSystem(OrderSystem.KEY).setOrderTargetUnit(oneMount, target);
        this.fire(game, idle, FIRE_FIRST_MOUNT);
        this.fire(game, oneMount, FIRE_SECOND_MOUNT);

        Assertions.assertEquals(hitPoints, combat.getHitPoints(target));
        Assertions.assertEquals(0, game.getPool(Projectile.KIND).getAllocatedCount());
    }

    /**
     * Runs one update of an animation of the fire set on a unit with the game's animation services.
     */
    private void fire(@NotNull Game game, @NotNull Unit unit, @NotNull AnimationKind kind) {
        AnimationSystem animations = game.getSystem(AnimationSystem.KEY);
        VisualState state = animations.findVisuals(Unit.KIND);
        WeaponEffects effects = animations.findService(WeaponEffects.class);

        Assertions.assertNotNull(state);
        Assertions.assertNotNull(effects);

        AnimationServices services = new AnimationServices.Builder().add(WeaponEffects.class, effects).build();
        AnimationRunner runner = new AnimationRunner(services, game.getRandom(), INSTRUCTION_LIMIT);

        Assertions.assertTrue(runner.start(state, unit, this.fireSet, kind));

        runner.update(state, unit);
    }

    private @NotNull Unit spawnUnit(@NotNull Game game, int playerIndex, @NotNull UnitType type, int x) {
        Player owner = game.getPlayer(playerIndex);
        Unit unit = SkirmishScenario.spawnUnit(game, owner, type, x, 300);

        Assertions.assertNotNull(unit);

        return unit;
    }

    /**
     * Creates a skirmish game on an open map whose content adds the fire set to the animation library, with the standard animation system and
     * the standard weapon effects. The animation system runs no tick phase: the test updates the animations.
     */
    private @NotNull Game createGame() {
        AnimationServices services = new AnimationServices.Builder().add(WeaponEffects.class, new StandardWeaponEffects()).build();
        GameDefinition.Builder builder = this.scenario.createDefinition(SkirmishScenario.createOpenMap(MAP_TILES, MAP_TILES))
                                                      .useSystem(AnimationSystem.KEY, context -> new StandardAnimationSystem.Builder().addBinding(new UnitVisualBinding())
                                                                                                                                      .setServices(services)
                                                                                                                                      .build());
        GameSetup setup = new GameSetup.Builder(new MapReference("open field", new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, 0, 0, this.scenario.getWardens()))
                .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, 1, 1, this.scenario.getRaiders()))
                .build();

        builder.getContent().setAnimations(new AnimationLibrary(List.of(FIRE_FIRST_MOUNT, FIRE_SECOND_MOUNT),
                                                                List.of(this.scenario.getFigureProgram(), this.fireProgram),
                                                                List.of(this.scenario.getFigureSet(), this.fireSet)));

        return Game.create(builder.build(), setup);
    }
}
