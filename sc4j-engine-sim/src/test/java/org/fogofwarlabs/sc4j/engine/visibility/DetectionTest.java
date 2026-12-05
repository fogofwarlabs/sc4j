package org.fogofwarlabs.sc4j.engine.visibility;

import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.engine.production.StandardProductionSystem;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the detection rules of the engine default visibility system: a cloaked unit is detected by its owner and the owner's allies, and by the
 * players of a detector whose sight range reaches it, until it leaves that range.
 */
final class DetectionTest {
    private static final int MAP_TILES = 8;
    private static final int TILE_SIZE = SkirmishScenario.TILE_SIZE;
    private static final int SIGHT_RANGE = 3 * TILE_SIZE;
    private static final int ROGUE_SIGHT_RANGE = 2 * TILE_SIZE;

    private final @NotNull UnitType watchtower;
    private final @NotNull UnitType rogue;

    DetectionTest() {
        this.watchtower = new UnitType(ContentId.of("test", "watchtower"));
        this.rogue      = new UnitType(ContentId.of("test", "rogue"));
    }

    @Test
    void detectors_reveal_cloaked_units_in_their_sight_range_to_their_team() {
        Game game = this.createGame();
        Simulation simulation = new Simulation(game);
        VisibilitySystem visibility = game.getSystem(VisibilitySystem.KEY);
        Unit tower = SkirmishScenario.spawnUnit(game, game.getPlayer(0), this.watchtower, 40, 40);
        Unit hidden = SkirmishScenario.spawnUnit(game, game.getPlayer(1), this.rogue, 100, 40);

        Assertions.assertNotNull(tower);
        Assertions.assertNotNull(hidden);

        visibility.setCloaked(hidden, true);

        Assertions.assertFalse(visibility.isDetected(game.getPlayer(0), hidden));
        Assertions.assertTrue(visibility.isDetected(game.getPlayer(1), hidden));
        Assertions.assertTrue(visibility.isDetected(game.getPlayer(2), hidden));

        simulation.tick();

        Assertions.assertTrue(visibility.isDetected(game.getPlayer(0), hidden));
        Assertions.assertTrue(visibility.isDetected(game.getPlayer(3), hidden));
        Assertions.assertFalse(visibility.isDetected(game.getPlayer(4), hidden));

        hidden.setPosition(40 + SIGHT_RANGE + 10, 40);
        simulation.tick();

        Assertions.assertFalse(visibility.isDetected(game.getPlayer(0), hidden));
    }

    private @NotNull Game createGame() {
        GameDefinition.Builder builder = new GameDefinition.Builder()
                .setPoolCapacity(Unit.KIND, 4)
                .setMaps(setup -> SkirmishScenario.createOpenMap(MAP_TILES, MAP_TILES))
                .useSystem(ProductionSystem.KEY, context -> new StandardProductionSystem.Builder(SkirmishScenario.QUEUE_CAPACITY).build())
                .useSystem(VisibilitySystem.KEY, context -> new StandardVisibilitySystem())
                .addTickPhase(VisibilitySystem.KEY);

        builder.getContent().register(this.watchtower, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.HIT_POINTS, 100)
                                                                                                  .set(UnitProperties.SIGHT_RANGE, SIGHT_RANGE)
                                                                                                  .add(UnitProperties.TAGS, UnitTag.DETECTOR)
                                                                                                  .build());
        builder.getContent().register(this.rogue, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.HIT_POINTS, 10)
                                                                                             .set(UnitProperties.SIGHT_RANGE, ROGUE_SIGHT_RANGE)
                                                                                             .build());

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", new byte[0])).addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, 0, 0, null))
                                                                                       .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, 1, 1, null))
                                                                                       .addPlayer(new PlayerSlot(2, ControllerKind.HUMAN, 1, 2, null))
                                                                                       .addPlayer(new PlayerSlot(3, ControllerKind.HUMAN, 0, 3, null))
                                                                                       .addPlayer(new PlayerSlot(4, ControllerKind.HUMAN, 2, 4, null))
                                                                                       .build();

        return Game.create(builder.build(), setup);
    }
}
