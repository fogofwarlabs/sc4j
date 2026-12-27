package org.fogofwarlabs.sc4j.engine.visibility;

import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventListenerFactory;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.player.PlayerSet;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.engine.production.StandardProductionSystem;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests that a cloaked unit is detected by its owner, the owner's allies and the players of a detector whose detection range reaches it, and that
 * listeners decide whether a unit is concealed and who detects it.
 */
final class DetectionTest {
    private static final int MAP_TILES = 8;
    private static final int TILE_SIZE = SkirmishScenario.TILE_SIZE;
    private static final int SIGHT_RANGE = 3 * TILE_SIZE;
    private static final int ROGUE_SIGHT_RANGE = 2 * TILE_SIZE;
    private static final int SENTRY_DETECTION_RANGE = TILE_SIZE;

    private final @NotNull UnitType watchtower;
    private final @NotNull UnitType sentry;
    private final @NotNull UnitType rogue;

    private final @NotNull List<@NotNull String> asked;
    private final @NotNull List<@NotNull PlayerSet> detectingSets;

    DetectionTest() {
        this.watchtower = new UnitType(ContentId.of("test", "watchtower"));
        this.sentry     = new UnitType(ContentId.of("test", "sentry"));
        this.rogue      = new UnitType(ContentId.of("test", "rogue"));

        this.asked         = new ArrayList<>();
        this.detectingSets = new ArrayList<>();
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

    @Test
    void a_detector_of_a_type_with_a_detection_range_detects_within_it_instead_of_its_sight() {
        Game game = this.createGame();
        Simulation simulation = new Simulation(game);
        StandardVisibilitySystem visibility = (StandardVisibilitySystem) game.getSystem(VisibilitySystem.KEY);
        Unit tower = SkirmishScenario.spawnUnit(game, game.getPlayer(0), this.watchtower, 40, 40);
        Unit post = SkirmishScenario.spawnUnit(game, game.getPlayer(4), this.sentry, 40, 160);
        Unit hidden = SkirmishScenario.spawnUnit(game, game.getPlayer(1), this.rogue, 40 + SENTRY_DETECTION_RANGE + 10, 160);

        Assertions.assertNotNull(tower);
        Assertions.assertNotNull(post);
        Assertions.assertNotNull(hidden);
        Assertions.assertEquals(SIGHT_RANGE, visibility.getDetectionRange(tower), "a type without a detection range detects within its sight");
        Assertions.assertEquals(SENTRY_DETECTION_RANGE, visibility.getDetectionRange(post));

        visibility.setCloaked(hidden, true);
        simulation.tick();

        Assertions.assertFalse(visibility.isDetected(game.getPlayer(4), hidden), "the sentry sees the unit but does not reach it");

        hidden.setPosition(40 + SENTRY_DETECTION_RANGE - 10, 160);
        simulation.tick();

        Assertions.assertTrue(visibility.isDetected(game.getPlayer(4), hidden));
    }

    @Test
    void listeners_decide_whether_a_unit_is_concealed_and_who_detects_it() {
        Game game = this.createGame((context, events) -> events.addListener(UnitConcealingEvent.TYPE, this::answerConcealing));
        Simulation simulation = new Simulation(game);
        VisibilitySystem visibility = game.getSystem(VisibilitySystem.KEY);
        Unit tower = SkirmishScenario.spawnUnit(game, game.getPlayer(0), this.watchtower, 40, 40);
        Unit hidden = SkirmishScenario.spawnUnit(game, game.getPlayer(1), this.rogue, 100, 40);

        Assertions.assertNotNull(tower);
        Assertions.assertNotNull(hidden);

        visibility.setCloaked(hidden, true);
        simulation.tick();

        Assertions.assertEquals(List.of("Player 0 false PlayerSet[]", "Player 1 true PlayerSet[0, 3]"), this.asked);
        Assertions.assertTrue(visibility.isDetected(game.getPlayer(4), hidden), "the listener reveals the rogue to every player");
        Assertions.assertFalse(visibility.isDetected(game.getPlayer(1), tower), "the listener conceals the watchtower");
        Assertions.assertTrue(visibility.isDetected(game.getPlayer(3), tower), "a concealed unit stays seen by its owner's vision recipients");
    }

    @Test
    void the_detecting_players_of_detectors_of_several_owners_are_one_kept_set() {
        Game game = this.createGame((context, events) -> events.addListener(UnitConcealingEvent.TYPE, this::keepDetectingSet));
        Simulation simulation = new Simulation(game);
        VisibilitySystem visibility = game.getSystem(VisibilitySystem.KEY);
        Unit tower = SkirmishScenario.spawnUnit(game, game.getPlayer(0), this.watchtower, 40, 40);
        Unit post = SkirmishScenario.spawnUnit(game, game.getPlayer(4), this.sentry, 40, 100);
        Unit hidden = SkirmishScenario.spawnUnit(game, game.getPlayer(1), this.rogue, 40, 70);
        PlayerRelations relations = game.getRelations();

        Assertions.assertNotNull(tower);
        Assertions.assertNotNull(post);
        Assertions.assertNotNull(hidden);

        visibility.setCloaked(hidden, true);
        simulation.tick();
        simulation.tick();

        PlayerSet union = relations.getVisionRecipients(game.getPlayer(0)).union(relations.getVisionRecipients(game.getPlayer(4)));

        Assertions.assertEquals(2, this.detectingSets.size());
        Assertions.assertEquals(union, this.detectingSets.getFirst());
        Assertions.assertSame(this.detectingSets.getFirst(), this.detectingSets.getLast(), "the second phase reuses the set of the first");
        Assertions.assertTrue(visibility.isDetected(game.getPlayer(4), hidden));
    }

    private void keepDetectingSet(@NotNull UnitConcealingEvent event) {
        if (event.isConcealed()) {
            this.detectingSets.add(event.getDetectingPlayers());
        }
    }

    private void answerConcealing(@NotNull UnitConcealingEvent event) {
        Unit unit = event.getUnit();

        this.asked.add(unit.getOwner() + " " + event.isConcealed() + " " + event.getDetectingPlayers());

        if (unit.getType() == this.watchtower) {
            event.setConcealed(true);
        } else {
            event.setDetectingPlayers(PlayerSet.all(event.getDetectingPlayers().getPlayerCount()));
        }
    }

    private @NotNull Game createGame() {
        return this.createGame((context, events) -> {
        });
    }

    private @NotNull Game createGame(@NotNull EventListenerFactory listeners) {
        GameDefinition.Builder builder = new GameDefinition.Builder()
                .setPoolCapacity(Unit.KIND, 4)
                .setMaps(setup -> SkirmishScenario.createOpenMap(MAP_TILES, MAP_TILES))
                .useSystem(ProductionSystem.KEY, context -> new StandardProductionSystem.Builder(SkirmishScenario.QUEUE_CAPACITY).build())
                .useSystem(VisibilitySystem.KEY, context -> new StandardVisibilitySystem())
                .addTickPhase(VisibilitySystem.KEY)
                .addEventListeners(listeners);

        builder.getContent().register(this.watchtower, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.HIT_POINTS, 100)
                                                                                                  .set(UnitProperties.SIGHT_RANGE, SIGHT_RANGE)
                                                                                                  .add(UnitProperties.TAGS, UnitTag.DETECTOR)
                                                                                                  .build());
        builder.getContent().register(this.sentry, new TypeDefinition.Builder<>(UnitType.KIND)
                .set(UnitProperties.HIT_POINTS, 100)
                .set(UnitProperties.SIGHT_RANGE, SIGHT_RANGE)
                .set(UnitProperties.DETECTION_RANGE, SENTRY_DETECTION_RANGE)
                .add(UnitProperties.TAGS, UnitTag.DETECTOR)
                .build());
        builder.getContent().register(this.rogue, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.HIT_POINTS, 10)
                                                                                             .set(UnitProperties.SIGHT_RANGE, ROGUE_SIGHT_RANGE)
                                                                                             .build());

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.of(0), 0, null))
                .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, Team.of(1), 1, null))
                .addPlayer(new PlayerSlot(2, ControllerKind.HUMAN, Team.of(1), 2, null))
                .addPlayer(new PlayerSlot(3, ControllerKind.HUMAN, Team.of(0), 3, null))
                .addPlayer(new PlayerSlot(4, ControllerKind.HUMAN, Team.of(2), 4, null))
                .build();

        return Game.create(builder.build(), setup);
    }
}
