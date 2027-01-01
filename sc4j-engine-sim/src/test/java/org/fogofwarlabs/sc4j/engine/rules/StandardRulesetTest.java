package org.fogofwarlabs.sc4j.engine.rules;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.animation.system.AnimationSystem;
import org.fogofwarlabs.sc4j.engine.command.CommandInput;
import org.fogofwarlabs.sc4j.engine.command.CommandOutput;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.computer.ComputerPlayerSystem;
import org.fogofwarlabs.sc4j.engine.computer.StandardComputerPlayerSystem;
import org.fogofwarlabs.sc4j.engine.content.definition.OrderProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.value.OrderTargetKind;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.economy.UnlimitedEconomy;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.map.RectangleRegion;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.fogofwarlabs.sc4j.engine.order.StandardOrderSystem;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.ResearchSystem;
import org.fogofwarlabs.sc4j.engine.production.StandardResearchSystem;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.trigger.StandardTriggerSystem;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerRegions;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerSystem;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerVariables;
import org.fogofwarlabs.sc4j.engine.visibility.VisibilitySystem;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests the game definition of the {@link StandardRuleset}.
 */
final class StandardRulesetTest {
    private static final int MAP_TILES = 20;
    private static final int UNIT_X = 200;
    private static final int UNIT_Y = 200;
    private static final int TICKS = 3;
    private static final int MOD_COMMAND_ID = StandardCommands.FIRST_MOD_ID;

    private final @NotNull SkirmishScenario scenario;

    StandardRulesetTest() {
        this.scenario = new SkirmishScenario();
    }

    @Test
    void define_should_register_the_standard_systems_and_phases() {
        GameDefinition definition = this.scenario.createDefinition(SkirmishScenario.createOpenMap(MAP_TILES, MAP_TILES)).build();
        Game game = Game.create(definition, this.createSetup());

        Assertions.assertInstanceOf(StandardOrderSystem.class, game.getSystem(OrderSystem.KEY));
        Assertions.assertInstanceOf(StandardResearchSystem.class, game.getSystem(ResearchSystem.KEY));
        Assertions.assertInstanceOf(StandardTriggerSystem.class, game.getSystem(TriggerSystem.KEY));
        Assertions.assertInstanceOf(StandardComputerPlayerSystem.class, game.getSystem(ComputerPlayerSystem.KEY));
        Assertions.assertNotNull(game.findSystem(AnimationSystem.KEY));
        Assertions.assertEquals(StandardRuleset.getTickPhases().size(), definition.getTickPhaseCount());
        Assertions.assertEquals(SkirmishScenario.START_GOLD, game.getSystem(EconomySystem.KEY).getAmount(game.getPlayer(0), this.scenario.getGold()));
    }

    @Test
    void the_standard_systems_register_their_state_hash_parts_in_system_order() {
        GameDefinition definition = this.scenario.createDefinition(SkirmishScenario.createOpenMap(MAP_TILES, MAP_TILES)).build();
        List<SystemKey<?>> hashed = List.of(VisibilitySystem.KEY, EconomySystem.KEY, OrderSystem.KEY, TriggerVariables.KEY, TriggerSystem.KEY,
                                            ComputerPlayerSystem.KEY);
        List<String> expected = new ArrayList<>();

        for (int index = 0; index < definition.getSystemCount(); index++) {
            if (hashed.contains(definition.getSystemKey(index))) {
                expected.add(definition.getSystemKey(index).getName());
            }
        }

        List<String> names = Game.create(definition, this.createSetup()).computeSharedStateHashBreakdown().getNames();

        Assertions.assertEquals(hashed.size(), expected.size());
        Assertions.assertEquals(expected, names.subList(names.size() - expected.size(), names.size()));
    }

    @Test
    void a_mod_replaces_a_system_and_adds_an_order_type_by_key() {
        OrderType dance = new OrderType(ContentId.of("test", "dance"));
        List<Unit> dancers = new ArrayList<>();
        StandardRulesetSettings settings = this.scenario.createSettings()
                                                        .addBehaviors((game, behaviors) -> behaviors.register(dance,
                                                                                                              (context, unit) -> dancers.add(unit)))
                                                        .build();
        GameDefinition.Builder builder = this.scenario.createDefinition(SkirmishScenario.createOpenMap(MAP_TILES, MAP_TILES), settings);
        int economyIndex = this.findSystemIndex(builder.build(), EconomySystem.KEY);

        builder = this.scenario.createDefinition(SkirmishScenario.createOpenMap(MAP_TILES, MAP_TILES), settings);
        builder.getContent().register(dance,
                                      new TypeDefinition.Builder<>(OrderType.KIND).set(OrderProperties.TARGET_KIND, OrderTargetKind.NONE).build());
        builder.useSystem(EconomySystem.KEY, context -> new UnlimitedEconomy());

        GameDefinition definition = builder.build();
        Game game = Game.create(definition, this.createSetup());
        Simulation simulation = new Simulation(game);
        Player player = game.getPlayer(0);
        Unit scout = SkirmishScenario.spawnUnit(game, player, this.scenario.getScout(), UNIT_X, UNIT_Y);
        PlayerActions actions = game.getPlayerActions();

        Assertions.assertNotNull(scout);
        Assertions.assertInstanceOf(UnlimitedEconomy.class, game.getSystem(EconomySystem.KEY));
        Assertions.assertEquals(economyIndex, this.findSystemIndex(definition, EconomySystem.KEY), "the replacement keeps the position");
        Assertions.assertSame(ActionVerdict.ALLOWED, actions.issueOrder(actions.getRequest(player), scout, dance, OrderTarget.NONE, false));

        for (int tick = 0; tick < TICKS; tick++) {
            simulation.tick();
        }

        Assertions.assertEquals(List.of(scout, scout, scout), dancers);
    }

    @Test
    void the_triggers_of_a_game_move_the_regions_the_settings_find_on_its_map() {
        RectangleRegion gate = new RectangleRegion("gate", 0, 0, UNIT_X, UNIT_Y);
        StandardRulesetSettings settings = this.scenario.createSettings().setMapRegions(map -> List.of(gate)).build();
        GameDefinition definition = this.scenario.createDefinition(SkirmishScenario.createOpenMap(MAP_TILES, MAP_TILES), settings).build();
        Game game = Game.create(definition, this.createSetup());
        TriggerRegions regions = ((StandardTriggerSystem) game.getSystem(TriggerSystem.KEY)).getRegions();

        regions.move(gate, UNIT_X, UNIT_Y);

        Assertions.assertTrue(regions.isMovable(gate));
        Assertions.assertFalse(regions.isMovable(new RectangleRegion("gate", 0, 0, UNIT_X, UNIT_Y)), "regions are told apart by identity");
        Assertions.assertTrue(regions.resolve(gate).contains(UNIT_X, UNIT_Y));
    }

    @Test
    void standard_commands_keep_the_engine_ids_and_take_mod_commands_after_them() {
        CommandType<Integer> own = new CommandType<>() {
            @Override
            public int getId() {
                return MOD_COMMAND_ID;
            }

            @Override
            public @NotNull Integer read(@NotNull CommandInput input) {
                return 0;
            }

            @Override
            public void write(@NotNull Integer command, @NotNull CommandOutput output) {
            }

            @Override
            public void execute(@NotNull Game game, @NotNull Player player, @NotNull Integer command) {
            }
        };
        StandardCommands commands = new StandardCommands.Builder().addCommand(own).build();

        Assertions.assertSame(commands.getOrderCommand(), commands.getRegistry().get(StandardCommands.ORDER_ID));
        Assertions.assertSame(commands.getSurrenderCommand(), commands.getRegistry().get(StandardCommands.SURRENDER_ID));
        Assertions.assertSame(commands.getResearchTechCommand(), commands.getRegistry().get(StandardCommands.RESEARCH_TECH_ID));
        Assertions.assertSame(commands.getTransformCommand(), commands.getRegistry().get(StandardCommands.TRANSFORM_ID));
        Assertions.assertSame(commands.getCancelTransformationCommand(), commands.getRegistry().get(StandardCommands.CANCEL_TRANSFORMATION_ID));
        Assertions.assertSame(own, commands.getRegistry().get(MOD_COMMAND_ID));
        Assertions.assertNull(commands.getRegistry().find(StandardCommands.FIRST_MOD_ID - 1), "the ids after the engine commands stay free");
        Assertions.assertTrue(commands.getRegistry().isFrozen());
        Assertions.assertThrows(IllegalArgumentException.class, () -> new StandardCommands.Builder().addCommand(commands.getTrainCommand()));
    }

    private int findSystemIndex(@NotNull GameDefinition definition, @NotNull SystemKey<?> key) {
        for (int index = 0; index < definition.getSystemCount(); index++) {
            if (definition.getSystemKey(index) == key) {
                return index;
            }
        }

        return Assertions.fail("No system " + key);
    }

    private @NotNull GameSetup createSetup() {
        return new GameSetup.Builder(new MapReference("open", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, this.scenario.getWardens()))
                .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, Team.NONE, 1, this.scenario.getRaiders()))
                .build();
    }
}
