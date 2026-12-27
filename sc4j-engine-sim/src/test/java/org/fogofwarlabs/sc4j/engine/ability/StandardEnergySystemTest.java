package org.fogofwarlabs.sc4j.engine.ability;

import org.fogofwarlabs.sc4j.engine.content.definition.PlayerProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.Stat;
import org.fogofwarlabs.sc4j.engine.content.type.TechType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.value.CollisionShape;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.math.FixedPointUtils;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rules.modifier.TechResearchedModifier;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the start energy, regeneration, maximum energy, changes and type changes of the {@link StandardEnergySystem}.
 */
final class StandardEnergySystemTest {
    private static final int UNIT_LIMIT = 8;
    private static final int MAXIMUM_ENERGY = 100;
    private static final int START_ENERGY = 50;
    private static final int REGENERATION = FixedPointUtils.ONE / 2;
    private static final int SMALL_MAXIMUM_ENERGY = 30;
    private static final int TECH_BONUS = 50;

    private final @NotNull TechType reactor;
    private final @NotNull UnitType caster;
    private final @NotNull UnitType smallCaster;
    private final @NotNull UnitType soldier;

    StandardEnergySystemTest() {
        this.reactor     = new TechType(ContentId.of("test", "reactor"));
        this.caster      = new UnitType(ContentId.of("test", "caster"));
        this.smallCaster = new UnitType(ContentId.of("test", "small-caster"));
        this.soldier     = new UnitType(ContentId.of("test", "soldier"));
    }

    @Test
    void complete_units_gain_energy_from_the_start_energy_up_to_the_maximum() {
        Game game = this.createGame();
        Simulation simulation = new Simulation(game);
        EnergySystem energy = game.getSystem(EnergySystem.KEY);
        Unit unit = SkirmishScenario.spawnUnit(game, game.getPlayer(0), this.caster, 100, 100);
        Unit plain = SkirmishScenario.spawnUnit(game, game.getPlayer(0), this.soldier, 200, 100);

        Assertions.assertNotNull(unit);
        Assertions.assertNotNull(plain);
        Assertions.assertEquals(START_ENERGY * FixedPointUtils.ONE, energy.getEnergy(unit));
        Assertions.assertEquals(MAXIMUM_ENERGY * FixedPointUtils.ONE, energy.getMaximumEnergy(unit));

        simulation.tick();
        simulation.tick();

        Assertions.assertEquals(START_ENERGY * FixedPointUtils.ONE + 2 * REGENERATION, energy.getEnergy(unit));

        for (int tick = 0; tick < 2 * MAXIMUM_ENERGY * 2; tick++) {
            simulation.tick();
        }

        Assertions.assertEquals(MAXIMUM_ENERGY * FixedPointUtils.ONE, energy.getEnergy(unit));
        Assertions.assertEquals(0, energy.getEnergy(plain));
        Assertions.assertEquals(0, energy.getMaximumEnergy(plain));
    }

    @Test
    void complete_units_inside_containers_gain_energy() {
        Game game = this.createGame();
        Simulation simulation = new Simulation(game);
        EnergySystem energy = game.getSystem(EnergySystem.KEY);
        Unit unit = SkirmishScenario.spawnUnit(game, game.getPlayer(0), this.caster, 100, 100);
        Unit container = SkirmishScenario.spawnUnit(game, game.getPlayer(0), this.soldier, 200, 100);

        Assertions.assertNotNull(unit);
        Assertions.assertNotNull(container);

        game.getUnitLifecycle().enterContainer(unit, container);
        simulation.tick();

        Assertions.assertFalse(unit.isInWorld());
        Assertions.assertEquals(START_ENERGY * FixedPointUtils.ONE + REGENERATION, energy.getEnergy(unit));
    }

    @Test
    void incomplete_units_keep_their_energy() {
        Game game = this.createGame();
        Simulation simulation = new Simulation(game);
        EnergySystem energy = game.getSystem(EnergySystem.KEY);
        Unit unit = game.getUnitLifecycle().spawn(game.getPlayer(0), this.caster, 100, 100);

        Assertions.assertNotNull(unit);

        game.getUnitLifecycle().beginConstruction(unit);
        simulation.tick();

        Assertions.assertEquals(START_ENERGY * FixedPointUtils.ONE, energy.getEnergy(unit));
    }

    @Test
    void set_energy_and_spend_keep_the_energy_between_zero_and_the_maximum() {
        Game game = this.createGame();
        EnergySystem energy = game.getSystem(EnergySystem.KEY);
        Unit unit = SkirmishScenario.spawnUnit(game, game.getPlayer(0), this.caster, 100, 100);

        Assertions.assertNotNull(unit);

        energy.setEnergy(unit, (MAXIMUM_ENERGY + 1) * FixedPointUtils.ONE);

        Assertions.assertEquals(MAXIMUM_ENERGY * FixedPointUtils.ONE, energy.getEnergy(unit));

        energy.setEnergy(unit, -1);

        Assertions.assertEquals(0, energy.getEnergy(unit));

        energy.setEnergy(unit, 10 * FixedPointUtils.ONE);

        Assertions.assertFalse(energy.spend(unit, 11 * FixedPointUtils.ONE));
        Assertions.assertEquals(10 * FixedPointUtils.ONE, energy.getEnergy(unit));
        Assertions.assertTrue(energy.spend(unit, 4 * FixedPointUtils.ONE));
        Assertions.assertEquals(6 * FixedPointUtils.ONE, energy.getEnergy(unit));
    }

    @Test
    void maximum_energy_follows_the_owner_modifiers_and_the_type() {
        Game game = this.createGame();
        Simulation simulation = new Simulation(game);
        EnergySystem energy = game.getSystem(EnergySystem.KEY);
        Player player = game.getPlayer(0);
        Unit unit = SkirmishScenario.spawnUnit(game, player, this.caster, 100, 100);

        Assertions.assertNotNull(unit);

        game.getContent().getPlayerTable(TechType.KIND).set(PlayerProperties.TECH_RESEARCHED, player, this.reactor, true);
        energy.setEnergy(unit, (MAXIMUM_ENERGY + TECH_BONUS) * FixedPointUtils.ONE);

        Assertions.assertEquals((MAXIMUM_ENERGY + TECH_BONUS) * FixedPointUtils.ONE, energy.getMaximumEnergy(unit));
        Assertions.assertEquals((MAXIMUM_ENERGY + TECH_BONUS) * FixedPointUtils.ONE, energy.getEnergy(unit));

        game.getContent().getPlayerTable(TechType.KIND).set(PlayerProperties.TECH_RESEARCHED, player, this.reactor, false);
        simulation.tick();

        Assertions.assertEquals(MAXIMUM_ENERGY * FixedPointUtils.ONE, energy.getEnergy(unit), "the tick lowers the energy to the maximum");

        game.getUnitLifecycle().setType(unit, this.smallCaster);

        Assertions.assertEquals(SMALL_MAXIMUM_ENERGY * FixedPointUtils.ONE, energy.getEnergy(unit), "a new type keeps the energy up to its maximum");
    }

    private @NotNull Game createGame() {
        GameDefinition.Builder builder = new GameDefinition.Builder().setPoolCapacity(Unit.KIND, UNIT_LIMIT)
                                                                     .useSystem(EnergySystem.KEY, context -> new StandardEnergySystem())
                                                                     .addTickPhase(EnergySystem.KEY);

        builder.getContent().register(this.reactor);
        builder.getContent().register(this.caster, this.createBox().set(UnitProperties.MAXIMUM_ENERGY, MAXIMUM_ENERGY)
                                                       .set(UnitProperties.START_ENERGY, START_ENERGY)
                                                       .set(UnitProperties.ENERGY_REGENERATION, REGENERATION)
                                                       .build());
        builder.getContent().register(this.smallCaster, this.createBox().set(UnitProperties.MAXIMUM_ENERGY, SMALL_MAXIMUM_ENERGY).build());
        builder.getContent().register(this.soldier, this.createBox().set(UnitProperties.START_ENERGY, START_ENERGY).build());
        builder.getContent().addModifier(Stat.MAXIMUM_ENERGY, new TechResearchedModifier<>(this.reactor, TECH_BONUS));

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .build();

        return Game.create(builder.build(), setup);
    }

    private @NotNull TypeDefinition.Builder<UnitType> createBox() {
        return new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.COLLISION, CollisionShape.box(4)).set(UnitProperties.HIT_POINTS, 10);
    }
}
