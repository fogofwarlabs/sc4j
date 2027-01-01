package org.fogofwarlabs.sc4j.engine.ability;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.content.definition.MotionProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.OrderProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.MotionProfile;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.value.CollisionShape;
import org.fogofwarlabs.sc4j.engine.content.value.OrderTargetKind;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.math.FixedPointUtils;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.movement.StandardMovementSystem;
import org.fogofwarlabs.sc4j.engine.order.*;
import org.fogofwarlabs.sc4j.engine.rules.combat.TargetFilter;
import org.fogofwarlabs.sc4j.engine.rules.combat.TargetRelation;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests the checks, uses, cooldowns, ranges, effects and cast behavior of the {@link StandardAbilitySystem}.
 */
final class StandardAbilitySystemTest {
    private static final int UNIT_LIMIT = 8;
    private static final int ORDER_LIMIT = 8;
    private static final int MAXIMUM_ENERGY = 200;
    private static final int START_ENERGY = 100;
    private static final int HEAL_COST = 75;
    private static final int HEAL_COOLDOWN = 10;
    private static final int HEAL_RANGE = 32;
    private static final int BLAST_RANGE = 40;
    private static final int BLAST_COOLDOWN = 5;
    private static final int SHOUT_COOLDOWN = 7;
    private static final int FRAME_LIMIT = 1000;

    private static void updateOrders(@NotNull Game game) {
        Unit unit = game.getPool(Unit.KIND).findFirstUsed();

        while (unit != null) {
            Unit next = game.getPool(Unit.KIND).findNextUsed(unit);

            game.getSystem(OrderSystem.KEY).update(unit);

            unit = next;
        }
    }

    private final @NotNull MotionProfile walker;
    private final @NotNull OrderType idle;
    private final @NotNull OrderType heal;
    private final @NotNull OrderType blast;
    private final @NotNull OrderType shout;
    private final @NotNull UnitType medic;
    private final @NotNull UnitType healer;
    private final @NotNull UnitType soldier;

    private final @NotNull List<String> heard;

    StandardAbilitySystemTest() {
        this.walker  = new MotionProfile(ContentId.of("test", "walker"));
        this.idle    = new OrderType(ContentId.of("test", "idle"));
        this.heal    = new OrderType(ContentId.of("test", "heal"));
        this.blast   = new OrderType(ContentId.of("test", "blast"));
        this.shout   = new OrderType(ContentId.of("test", "shout"));
        this.medic   = new UnitType(ContentId.of("test", "medic"));
        this.healer  = new UnitType(ContentId.of("test", "healer"));
        this.soldier = new UnitType(ContentId.of("test", "soldier"));

        this.heard = new ArrayList<>();
    }

    @Test
    void a_use_spends_energy_and_starts_the_cooldown() {
        Game game = this.createGame();
        Simulation simulation = new Simulation(game);
        AbilitySystem abilities = game.getSystem(AbilitySystem.KEY);
        EnergySystem energy = game.getSystem(EnergySystem.KEY);
        Unit caster = this.spawn(game, 0, this.medic, 100, 100);
        Unit friend = this.spawn(game, 0, this.soldier, 110, 100);

        Assertions.assertSame(ActionVerdict.ALLOWED, abilities.cast(caster, this.heal, OrderTarget.ofUnit(friend)));
        Assertions.assertEquals((START_ENERGY - HEAL_COST) * FixedPointUtils.ONE, energy.getEnergy(caster));
        Assertions.assertEquals(HEAL_COOLDOWN, abilities.getCooldown(caster, this.heal));
        Assertions.assertSame(ActionVerdict.NOT_ENOUGH_ENERGY, abilities.check(caster, this.heal, OrderTarget.ofUnit(friend)));

        energy.setEnergy(caster, START_ENERGY * FixedPointUtils.ONE);

        Assertions.assertSame(ActionVerdict.COOLING_DOWN, abilities.check(caster, this.heal, OrderTarget.ofUnit(friend)));

        energy.setEnergy(caster, 0);

        for (int tick = 0; tick < HEAL_COOLDOWN; tick++) {
            simulation.tick();
        }

        Assertions.assertEquals(0, abilities.getCooldown(caster, this.heal));
        Assertions.assertSame(ActionVerdict.NOT_ENOUGH_ENERGY, abilities.check(caster, this.heal, OrderTarget.ofUnit(friend)));

        energy.setEnergy(caster, HEAL_COST * FixedPointUtils.ONE);
        abilities.setCooldown(caster, this.heal, 3);

        Assertions.assertEquals(3, abilities.getCooldown(caster, this.heal));
        Assertions.assertSame(ActionVerdict.COOLING_DOWN, abilities.cast(caster, this.heal, OrderTarget.ofUnit(friend)));
        Assertions.assertEquals(HEAL_COST * FixedPointUtils.ONE, energy.getEnergy(caster), "a refused use spends nothing");
        Assertions.assertEquals(List.of("heal " + friend.getIndex()), this.heard);
    }

    @Test
    void checks_refuse_unlisted_abilities_and_unselected_targets() {
        Game game = this.createGame();
        AbilitySystem abilities = game.getSystem(AbilitySystem.KEY);
        Unit caster = this.spawn(game, 0, this.medic, 100, 100);
        Unit friend = this.spawn(game, 0, this.soldier, 110, 100);
        Unit enemy = this.spawn(game, 1, this.soldier, 140, 100);

        Assertions.assertSame(ActionVerdict.UNSUPPORTED, abilities.check(friend, this.heal, OrderTarget.ofUnit(caster)));
        Assertions.assertSame(ActionVerdict.INVALID_TARGET, abilities.check(caster, this.heal, OrderTarget.ofUnit(enemy)));
        Assertions.assertSame(ActionVerdict.INVALID_TARGET, abilities.check(caster, this.heal, OrderTarget.ofPoint(140, 100)));
        Assertions.assertSame(ActionVerdict.INVALID_TARGET, abilities.check(caster, this.blast, OrderTarget.NONE));
        Assertions.assertSame(ActionVerdict.ALLOWED, abilities.check(caster, this.blast, OrderTarget.ofPoint(140, 100)));
        Assertions.assertSame(ActionVerdict.ALLOWED, abilities.check(caster, this.shout, OrderTarget.ofPoint(140, 100)));
        Assertions.assertSame(ActionVerdict.BUSY, abilities.check(caster, this.blast, OrderTarget.ofPoint(0, 0)), "the effect refuses");
        Assertions.assertEquals(0, abilities.getCooldown(friend, this.heal));

        abilities.setCooldown(friend, this.heal, HEAL_COOLDOWN);

        Assertions.assertEquals(0, abilities.getCooldown(friend, this.heal), "an unlisted ability has no cooldown");
    }

    @Test
    void a_type_change_keeps_the_cooldowns_of_the_abilities_both_types_list() {
        Game game = this.createGame();
        AbilitySystem abilities = game.getSystem(AbilitySystem.KEY);
        Unit caster = this.spawn(game, 0, this.medic, 100, 100);
        Unit friend = this.spawn(game, 0, this.soldier, 110, 100);

        Assertions.assertSame(ActionVerdict.ALLOWED, abilities.cast(caster, this.heal, OrderTarget.ofUnit(friend)));

        abilities.setCooldown(caster, this.blast, BLAST_COOLDOWN);
        abilities.setCooldown(caster, this.shout, SHOUT_COOLDOWN);
        game.getUnitLifecycle().setType(caster, this.healer);

        Assertions.assertEquals(HEAL_COOLDOWN, abilities.getCooldown(caster, this.heal));
        Assertions.assertEquals(SHOUT_COOLDOWN, abilities.getCooldown(caster, this.shout));
        Assertions.assertEquals(0, abilities.getCooldown(caster, this.blast));

        game.getUnitLifecycle().setType(caster, this.medic);

        Assertions.assertEquals(HEAL_COOLDOWN, abilities.getCooldown(caster, this.heal));
        Assertions.assertEquals(SHOUT_COOLDOWN, abilities.getCooldown(caster, this.shout));
        Assertions.assertEquals(0, abilities.getCooldown(caster, this.blast), "the healer does not list the blast, so its cooldown is cleared");
    }

    @Test
    void ranges_measure_the_gap_to_a_unit_and_the_distance_to_a_point() {
        Game game = this.createGame();
        AbilitySystem abilities = game.getSystem(AbilitySystem.KEY);
        Unit caster = this.spawn(game, 0, this.medic, 100, 100);
        Unit near = this.spawn(game, 0, this.soldier, 100 + 8 + HEAL_RANGE, 100);
        Unit far = this.spawn(game, 0, this.soldier, 100 + 8 + HEAL_RANGE + 1, 200);

        Assertions.assertTrue(abilities.isInRange(caster, this.heal, OrderTarget.ofUnit(near)));
        Assertions.assertFalse(abilities.isInRange(caster, this.heal, OrderTarget.ofUnit(far)));
        Assertions.assertTrue(abilities.isInRange(caster, this.blast, OrderTarget.ofPoint(124, 132)));
        Assertions.assertFalse(abilities.isInRange(caster, this.blast, OrderTarget.ofPoint(125, 132)));
        Assertions.assertTrue(abilities.isInRange(caster, this.shout, OrderTarget.ofPoint(1000, 1000)));
    }

    @Test
    void cast_behavior_approaches_the_target_and_uses_the_ability() {
        Game game = this.createGame();
        Simulation simulation = new Simulation(game);
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        AbilitySystem abilities = game.getSystem(AbilitySystem.KEY);
        Unit caster = this.spawn(game, 0, this.medic, 100, 100);
        Unit friend = this.spawn(game, 0, this.soldier, 300, 100);

        orders.assignOrder(caster, this.heal, OrderTarget.ofUnit(friend));

        for (int tick = 0; tick < FRAME_LIMIT && orders.findOrderType(caster) != this.idle; tick++) {
            simulation.tick();
        }

        Assertions.assertSame(this.idle, orders.findOrderType(caster));
        Assertions.assertTrue(abilities.isInRange(caster, this.heal, OrderTarget.ofUnit(friend)));
        Assertions.assertEquals(List.of("heal " + friend.getIndex()), this.heard);

        orders.assignOrder(caster, this.shout, OrderTarget.NONE);
        simulation.tick();

        Assertions.assertSame(this.idle, orders.findOrderType(caster));
        Assertions.assertEquals(List.of("heal " + friend.getIndex(), "shout"), this.heard);
    }

    @Test
    void cast_behavior_ends_a_refused_order() {
        Game game = this.createGame();
        Simulation simulation = new Simulation(game);
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        Unit caster = this.spawn(game, 0, this.medic, 100, 100);
        Unit enemy = this.spawn(game, 1, this.soldier, 300, 100);

        orders.assignOrder(caster, this.heal, OrderTarget.ofUnit(enemy));
        simulation.tick();

        Assertions.assertSame(this.idle, orders.findOrderType(caster));
        Assertions.assertTrue(this.heard.isEmpty());
    }

    private @NotNull Unit spawn(@NotNull Game game, int slot, @NotNull UnitType type, int x, int y) {
        Unit unit = game.getUnitLifecycle().spawn(game.getPlayer(slot), type, x, y);

        Assertions.assertNotNull(unit);

        game.getUnitLifecycle().complete(unit);

        return unit;
    }

    private @NotNull Game createGame() {
        AbilityEffect healEffect = cast -> this.heard.add("heal " + cast.getTarget().findUnit().getIndex());
        AbilityEffect blastEffect = new AbilityEffect() {
            @Override
            public @NotNull ActionVerdict check(@NotNull AbilityCast cast) {
                return cast.getTargetX() == 0 ? ActionVerdict.BUSY : ActionVerdict.ALLOWED;
            }

            @Override
            public void apply(@NotNull AbilityCast cast) {
                StandardAbilitySystemTest.this.heard.add("blast " + cast.getTargetX());
            }
        };
        TargetFilter friends = new TargetFilter.Builder().addRelation(TargetRelation.OWN).addRelation(TargetRelation.ALLY).build();
        GameDefinition.Builder builder = new GameDefinition.Builder()
                .setPoolCapacity(Unit.KIND, UNIT_LIMIT)
                .setPoolCapacity(StandardOrderSystem.QUEUED_ORDERS, ORDER_LIMIT)
                .useSystem(MovementSystem.KEY, context -> new StandardMovementSystem(SkirmishScenario.MOTION_MODEL))
                .useSystem(EnergySystem.KEY, context -> new StandardEnergySystem())
                .useSystem(AbilitySystem.KEY, context -> new StandardAbilitySystem.Builder().setEffect(this.heal, healEffect)
                                                                                            .setEffect(this.blast, blastEffect)
                                                                                            .build())
                .useSystem(OrderSystem.KEY, context -> new StandardOrderSystem(this::registerBehaviors))
                .addTickPhase(StandardAbilitySystemTest::updateOrders)
                .addTickPhase(MovementSystem.KEY)
                .addTickPhase(EnergySystem.KEY)
                .addEventListeners((context, events) -> events.addListener(AbilityCastEvent.TYPE, event -> {
                    if (event.getAbility() == this.shout) {
                        this.heard.add("shout");
                    }
                }));

        builder.getContent().register(this.idle);
        builder.getContent().register(this.heal, new TypeDefinition.Builder<>(OrderType.KIND).set(OrderProperties.TARGET_KIND, OrderTargetKind.UNIT)
                                                                                             .set(OrderProperties.ENERGY_COST, HEAL_COST)
                                                                                             .set(OrderProperties.COOLDOWN, HEAL_COOLDOWN)
                                                                                             .set(OrderProperties.CAST_RANGE, HEAL_RANGE)
                                                                                             .set(OrderProperties.TARGETS, friends)
                                                                                             .build());
        builder.getContent().register(this.blast, new TypeDefinition.Builder<>(OrderType.KIND).set(OrderProperties.TARGET_KIND, OrderTargetKind.POINT)
                                                                                              .set(OrderProperties.CAST_RANGE, BLAST_RANGE)
                                                                                              .build());
        builder.getContent().register(this.shout, new TypeDefinition.Builder<>(OrderType.KIND).set(OrderProperties.TARGET_KIND, OrderTargetKind.NONE)
                                                                                              .build());
        builder.getContent().register(this.walker, new TypeDefinition.Builder<>(MotionProfile.KIND).set(MotionProperties.TOP_SPEED, 512)
                                                                                                   .set(MotionProperties.ACCELERATION, 64)
                                                                                                   .set(MotionProperties.STOPPING_DISTANCE, 2048)
                                                                                                   .set(MotionProperties.TURN_RATE, 40)
                                                                                                   .build());
        builder.getContent().register(this.medic, this.createBox().set(UnitProperties.MAXIMUM_ENERGY, MAXIMUM_ENERGY)
                                                      .set(UnitProperties.START_ENERGY, START_ENERGY)
                                                      .add(UnitProperties.ABILITIES, this.heal)
                                                      .add(UnitProperties.ABILITIES, this.blast)
                                                      .add(UnitProperties.ABILITIES, this.shout)
                                                      .build());
        builder.getContent().register(this.healer, this.createBox().set(UnitProperties.MAXIMUM_ENERGY, MAXIMUM_ENERGY)
                                                       .add(UnitProperties.ABILITIES, this.shout)
                                                       .add(UnitProperties.ABILITIES, this.heal)
                                                       .build());
        builder.getContent().register(this.soldier, this.createBox().build());

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, Team.NONE, 1, null))
                .build();

        return Game.create(builder.build(), setup);
    }

    private void registerBehaviors(@NotNull Game game, @NotNull OrderRegistry<OrderBehavior<OrderContext>> behaviors) {
        CastBehavior cast = new CastBehavior(game.getSystem(AbilitySystem.KEY));

        behaviors.register(this.heal, cast);
        behaviors.register(this.blast, cast);
        behaviors.register(this.shout, cast);
    }

    private @NotNull TypeDefinition.Builder<UnitType> createBox() {
        return new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.COLLISION, CollisionShape.box(4))
                                                          .set(UnitProperties.HIT_POINTS, 10)
                                                          .set(UnitProperties.MOTION_PROFILE, this.walker)
                                                          .set(UnitProperties.IDLE_ORDER, this.idle);
    }
}
