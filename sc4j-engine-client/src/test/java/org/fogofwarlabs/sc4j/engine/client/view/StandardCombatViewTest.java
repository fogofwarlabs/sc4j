package org.fogofwarlabs.sc4j.engine.client.view;

import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.type.Stat;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.MapTestResources;
import org.fogofwarlabs.sc4j.engine.map.format.json.JsonMapLoader;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests that the engine combat view shows the armour of a unit after the stat modifiers of its owner.
 */
final class StandardCombatViewTest {
    private static final int ARMOR_BONUS = 2;
    private static final int TICKS = 8;

    @Test
    void get_armor_should_apply_the_armor_modifiers_of_the_owner() throws IOException {
        byte[] contents = MapTestResources.read(MapTestResources.TWIN_ROCKS);
        SkirmishScenario scenario = new SkirmishScenario();
        MapModel map = new JsonMapLoader(scenario.createSchema()).read(contents, MapTestResources.TWIN_ROCKS);
        GameDefinition.Builder definition = scenario.createDefinition(map);

        definition.getContent().addModifier(Stat.ARMOR, (query, value) -> value + ARMOR_BONUS);

        GameSetup setup = new GameSetup.Builder(new MapReference(map.getName(), contents.length, contents))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.of(0), 0, scenario.getWardens()))
                .build();
        Game game = Game.create(definition.build(), setup);
        Simulation simulation = new Simulation(game);
        Player player = game.getPlayer(0);

        for (int tick = 0; tick < TICKS; tick++) {
            simulation.tick();
        }

        GameView view = new StandardGameView.Builder(game).setLocalPlayer(player).build();
        Unit unit = view.getUnits().stream()
                        .filter(candidate -> candidate.findOwner() == player && candidate.findType() != null)
                        .findFirst()
                        .orElseThrow();
        UnitType type = unit.findType();
        CombatView combat = StandardCombatView.create(game, unit);

        Assertions.assertNotNull(type);
        Assertions.assertNotNull(combat);
        Assertions.assertEquals(game.getContent().getTable(UnitType.KIND).get(UnitProperties.ARMOR, type) + ARMOR_BONUS, combat.getArmor());
    }
}
