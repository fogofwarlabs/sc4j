package org.fogofwarlabs.sc4j.engine.trigger.action;

import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.trigger.PlayerSelector;
import org.fogofwarlabs.sc4j.engine.trigger.Trigger;
import org.fogofwarlabs.sc4j.engine.trigger.condition.ConstantCondition;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests that a trigger changes how one player treats another through the player relations of the game, in one direction.
 */
final class SetRelationActionTest {
    private static final int MAP_TILES = 20;

    private final @NotNull SkirmishScenario scenario;

    SetRelationActionTest() {
        this.scenario = new SkirmishScenario();
    }

    @Test
    void a_trigger_makes_its_player_an_ally_of_another_player() {
        Trigger alliance = new Trigger.Builder()
                .addPlayer(0)
                .addCondition(ConstantCondition.ALWAYS)
                .addAction(new SetRelationAction(PlayerSelector.CURRENT, PlayerSelector.ofSlot(1), PlayerRelation.ALLY))
                .build();
        GameSetup setup = new GameSetup.Builder(new MapReference("open", new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, 0, 0, this.scenario.getWardens()))
                .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, 1, 1, this.scenario.getRaiders()))
                .build();
        Game game = Game.create(this.scenario.createDefinition(SkirmishScenario.createOpenMap(MAP_TILES, MAP_TILES), List.of(alliance)).build(),
                                setup);
        PlayerRelations relations = game.getRelations();

        Assertions.assertTrue(relations.isEnemy(game.getPlayer(0), game.getPlayer(1)));

        new Simulation(game).tick();

        Assertions.assertTrue(relations.isAlly(game.getPlayer(0), game.getPlayer(1)));
        Assertions.assertTrue(relations.isEnemy(game.getPlayer(1), game.getPlayer(0)), "the other direction stays");
    }
}
