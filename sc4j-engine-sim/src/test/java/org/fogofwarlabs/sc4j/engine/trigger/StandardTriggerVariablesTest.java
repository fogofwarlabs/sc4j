package org.fogofwarlabs.sc4j.engine.trigger;

import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.format.json.StandardMapData;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.fogofwarlabs.sc4j.engine.trigger.action.SetVariableAction;
import org.fogofwarlabs.sc4j.engine.trigger.condition.VariableCondition;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

/**
 * Tests that {@link StandardTriggerVariables} keeps a value per game or per player that conditions and actions use, that is hashed and
 * snapshotted, and that the engine ruleset takes the variables of its settings and of the map.
 */
final class StandardTriggerVariablesTest {
    private static final int MAP_TILES = 8;

    private static @NotNull GameSetup createSetup() {
        return new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .addPlayer(new PlayerSlot(1, ControllerKind.COMPUTER, Team.NONE, 1, null))
                .build();
    }


    private final @NotNull TriggerVariable wave;
    private final @NotNull TriggerVariable kills;

    StandardTriggerVariablesTest() {
        this.wave  = new TriggerVariable("wave", TriggerVariableScope.GAME, 1);
        this.kills = new TriggerVariable("kills", TriggerVariableScope.PLAYER, 5);
    }

    @Test
    void values_should_start_at_the_start_value_and_be_kept_per_game_or_per_player() {
        Game game = this.createGame();
        TriggerVariables variables = game.getSystem(TriggerVariables.KEY);

        Assertions.assertEquals(List.of(this.wave, this.kills), variables.getVariables());
        Assertions.assertEquals(1, variables.get(this.wave));
        Assertions.assertEquals(5, variables.get(game.getPlayer(0), this.kills));

        variables.set(this.wave, 2);
        variables.set(game.getPlayer(1), this.kills, 9);

        Assertions.assertEquals(2, variables.get(this.wave));
        Assertions.assertEquals(5, variables.get(game.getPlayer(0), this.kills));
        Assertions.assertEquals(9, variables.get(game.getPlayer(1), this.kills));
        Assertions.assertEquals(1, this.createGame().getSystem(TriggerVariables.KEY).get(this.wave), "another game of the same variables");
    }

    @Test
    void a_variable_of_another_game_or_scope_should_be_refused() {
        Game game = this.createGame();
        TriggerVariables variables = game.getSystem(TriggerVariables.KEY);
        TriggerVariable foreign = new TriggerVariable("wave", TriggerVariableScope.GAME, 0);

        Assertions.assertThrows(IllegalArgumentException.class, () -> variables.get(foreign));
        Assertions.assertThrows(IllegalArgumentException.class, () -> variables.get(this.kills));
        Assertions.assertThrows(IllegalArgumentException.class, () -> variables.set(game.getPlayer(0), this.wave, 1));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new StandardTriggerVariables(List.of(this.wave, foreign)));
    }

    @Test
    void a_player_the_game_does_not_have_should_be_refused() {
        List<TriggerVariable> listed = List.of(this.kills, this.wave);
        Game game = Game.create(new GameDefinition.Builder().useSystem(TriggerVariables.KEY, context -> new StandardTriggerVariables(listed)).build(),
                                createSetup());
        Player stranger = Game.create(new GameDefinition.Builder().build(), new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(2, ControllerKind.HUMAN, Team.NONE, 0, null))
                .build()).getPlayer(2);
        TriggerVariables variables = game.getSystem(TriggerVariables.KEY);

        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> variables.set(stranger, this.kills, 9));
        Assertions.assertEquals(1, variables.get(this.wave));
    }

    @Test
    void values_should_be_part_of_the_state_hash_and_the_snapshot() throws IOException {
        Game game = this.createGame();
        TriggerVariables variables = game.getSystem(TriggerVariables.KEY);
        StateSnapshotBuffer snapshot = new StateSnapshotBuffer();
        long hash = game.computeStateHash();

        variables.set(game.getPlayer(1), this.kills, 9);

        Assertions.assertNotEquals(hash, game.computeStateHash());

        snapshot.capture(game, true);
        variables.set(this.wave, 7);
        variables.set(game.getPlayer(1), this.kills, 0);
        snapshot.restore(game, false);

        Assertions.assertEquals(1, variables.get(this.wave));
        Assertions.assertEquals(9, variables.get(game.getPlayer(1), this.kills));
        Assertions.assertEquals(snapshot.getStateHash(), game.computeStateHash());
    }

    @Test
    void conditions_and_actions_should_work_on_the_game_value_or_the_values_of_the_selected_players() {
        Game game = this.createGame();
        TriggerVariables variables = game.getSystem(TriggerVariables.KEY);
        TriggerTestContext context = new TriggerTestContext(game, game.getPlayer(0));
        PlayerSelector nobody = PlayerSelector.ofSlot(6);

        Assertions.assertTrue(context.execute(new SetVariableAction(PlayerSelector.CURRENT, this.wave, ValueOperation.ADD, 2)));
        Assertions.assertTrue(context.execute(new SetVariableAction(PlayerSelector.ALL, this.kills, ValueOperation.SUBTRACT, 1)));
        Assertions.assertTrue(context.execute(new SetVariableAction(PlayerSelector.CURRENT, this.kills, ValueOperation.SET, 10)));
        Assertions.assertTrue(context.execute(new SetVariableAction(nobody, this.kills, ValueOperation.SET, 99)));

        Assertions.assertEquals(3, variables.get(this.wave));
        Assertions.assertEquals(10, variables.get(game.getPlayer(0), this.kills));
        Assertions.assertEquals(4, variables.get(game.getPlayer(1), this.kills));
        Assertions.assertTrue(new VariableCondition(nobody, this.wave, Comparison.EXACTLY, 3).test(context), "the value of the game has no player");
        Assertions.assertTrue(new VariableCondition(PlayerSelector.ALL, this.kills, Comparison.EXACTLY, 14).test(context), "the sum of the players");
        Assertions.assertFalse(new VariableCondition(nobody, this.kills, Comparison.AT_MOST, 100).test(context), "nobody is selected");
    }

    @Test
    void the_engine_ruleset_should_keep_the_variables_of_its_settings_and_of_the_map() {
        SkirmishScenario scenario = new SkirmishScenario();
        MapModel map = new MapModel.Builder("open", SkirmishScenario.createOpenTerrain(MAP_TILES, MAP_TILES))
                .set(StandardMapData.KEY, new StandardMapData("meadow", List.of(), List.of(this.kills), List.of()))
                .build();
        Game game = Game.create(scenario.createDefinition(map, scenario.createSettings().addVariables(List.of(this.wave)).build()).build(),
                                createSetup());

        Assertions.assertEquals(List.of(this.wave, this.kills), game.getSystem(TriggerVariables.KEY).getVariables());
    }

    private @NotNull Game createGame() {
        List<TriggerVariable> variables = List.of(this.wave, this.kills);

        return Game.create(new GameDefinition.Builder().useSystem(TriggerVariables.KEY, context -> new StandardTriggerVariables(variables)).build(),
                           createSetup());
    }
}
