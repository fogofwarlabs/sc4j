package org.fogofwarlabs.sc4j.engine.visibility;

import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventListenerFactory;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.player.PlayerSet;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.engine.production.StandardProductionSystem;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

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

    private static final int UNIT_LIMIT = 4;
    private static final int PLAYER_COUNT = 5;
    private static final int RELEASE_TICKS = 3;

    private static final int CROWD_SIZE = 80;
    private static final int CROWD_TICKS = 20;
    private static final int PLAYERS_PER_TEAM = 3;
    private static final int STEP_X = 53;
    private static final int STEP_Y = 97;
    private static final int CLOAK_CYCLE = 5;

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

        Assertions.assertFalse(visibility.isCloaked(hidden));

        visibility.setCloaked(hidden, true);

        Assertions.assertTrue(visibility.isCloaked(hidden));
        Assertions.assertFalse(visibility.isDetected(game.getPlayer(0), hidden));
        Assertions.assertTrue(visibility.isDetected(game.getPlayer(1), hidden));
        Assertions.assertTrue(visibility.isDetected(game.getPlayer(2), hidden));

        simulation.tick();

        Assertions.assertTrue(visibility.isCloaked(hidden), "a detected unit stays cloaked");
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
    void a_unit_in_the_slot_of_a_detected_unit_is_undetected_until_the_next_phase() {
        Game game = this.createGame();
        Simulation simulation = new Simulation(game);
        VisibilitySystem visibility = game.getSystem(VisibilitySystem.KEY);
        Unit tower = SkirmishScenario.spawnUnit(game, game.getPlayer(0), this.watchtower, 40, 40);
        Unit detected = SkirmishScenario.spawnUnit(game, game.getPlayer(1), this.rogue, 100, 40);

        Assertions.assertNotNull(tower);
        Assertions.assertNotNull(detected);

        visibility.setCloaked(detected, true);
        simulation.tick();

        Assertions.assertTrue(visibility.isDetected(game.getPlayer(0), detected));

        game.getUnitLifecycle().remove(detected, RemovalCause.REMOVED);

        for (int tick = 0; tick < RELEASE_TICKS; tick++) {
            simulation.tick();
        }

        Unit successor = null;

        while (successor != detected) {
            successor = SkirmishScenario.spawnUnit(game, game.getPlayer(1), this.rogue, 40 + 2 * SIGHT_RANGE, 200);

            Assertions.assertNotNull(successor, "the slot of the removed unit is used again");
        }

        visibility.setCloaked(successor, true);

        Assertions.assertFalse(visibility.isDetected(game.getPlayer(0), successor));

        simulation.tick();

        Assertions.assertFalse(visibility.isDetected(game.getPlayer(0), successor));
    }

    @ParameterizedTest
    @ValueSource(ints = {4, 40, 70})
    void detection_should_be_the_same_with_and_without_a_listener(int playerCount) {
        Game unheard = this.createCrowd(playerCount, (context, events) -> {
        });
        Game heard = this.createCrowd(playerCount, (context, events) -> events.addListener(UnitConcealingEvent.TYPE, event -> {
        }));
        Simulation unheardSimulation = new Simulation(unheard);
        Simulation heardSimulation = new Simulation(heard);
        int detectedCount = 0;

        for (int tick = 0; tick < CROWD_TICKS; tick++) {
            moveCrowd(unheard, tick);
            moveCrowd(heard, tick);
            unheardSimulation.tick();
            heardSimulation.tick();

            for (int index = 1; index <= CROWD_SIZE; index++) {
                for (int player = 0; player < playerCount; player++) {
                    boolean detected = isEnemyDetected(unheard, player, index);

                    Assertions.assertEquals(detected, isEnemyDetected(heard, player, index),
                                            "tick " + tick + ", player " + player + ", unit " + index);

                    detectedCount += detected ? 1 : 0;
                }
            }

            Assertions.assertEquals(unheard.computeStateHash(), heard.computeStateHash());
        }

        Assertions.assertTrue(detectedCount > 0, "detectors reach cloaked units of other teams");
    }

    @Test
    void a_detection_range_a_listener_changes_counts_from_the_next_phase() {
        List<Game> games = new ArrayList<>();
        Game game = this.createGame((context, events) -> events.addListener(UnitConcealingEvent.TYPE, event -> {
            games.getFirst().getContent().getTable(UnitType.KIND).set(UnitProperties.SIGHT_RANGE, this.watchtower, 0);
        }));
        Simulation simulation = new Simulation(game);
        VisibilitySystem visibility = game.getSystem(VisibilitySystem.KEY);
        Unit tower = SkirmishScenario.spawnUnit(game, game.getPlayer(0), this.watchtower, 40, 40);
        Unit hidden = SkirmishScenario.spawnUnit(game, game.getPlayer(1), this.rogue, 100, 40);

        Assertions.assertNotNull(tower);
        Assertions.assertNotNull(hidden);

        games.add(game);
        visibility.setCloaked(hidden, true);
        simulation.tick();

        Assertions.assertTrue(visibility.isDetected(game.getPlayer(0), hidden));

        simulation.tick();

        Assertions.assertFalse(visibility.isDetected(game.getPlayer(0), hidden));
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

    /**
     * Moves every unit of a crowd and changes which of them are cloaked, the same way in every game at the same tick.
     */
    private static void moveCrowd(@NotNull Game game, int tick) {
        VisibilitySystem visibility = game.getSystem(VisibilitySystem.KEY);

        for (int index = 1; index <= CROWD_SIZE; index++) {
            Unit unit = game.getPool(Unit.KIND).get(index);

            unit.setPosition((index + tick) * STEP_X % (MAP_TILES * TILE_SIZE), (index + 2 * tick) * STEP_Y % (MAP_TILES * TILE_SIZE));
            visibility.setCloaked(unit, (index + tick) % CLOAK_CYCLE != 0);
        }
    }

    private static boolean isEnemyDetected(@NotNull Game game, int playerIndex, int unitIndex) {
        Player player = game.getPlayer(playerIndex);
        Unit unit = game.getPool(Unit.KIND).get(unitIndex);
        VisibilitySystem visibility = game.getSystem(VisibilitySystem.KEY);
        Player owner = unit.findOwner();

        return owner != null && visibility.isCloaked(unit) && !game.getRelations().sharesVision(owner, player) && visibility.isDetected(player, unit);
    }

    private void keepDetectingSet(@NotNull UnitConcealingEvent event) {
        if (event.isConcealed()) {
            this.detectingSets.add(event.getDetectingPlayers());
        }
    }

    private void answerConcealing(@NotNull UnitConcealingEvent event) {
        Unit unit = event.getUnit();

        this.asked.add(unit.findOwner() + " " + event.isConcealed() + " " + event.getDetectingPlayers());

        if (unit.findType() == this.watchtower) {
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
        return this.createGame(listeners, UNIT_LIMIT, new Team[]{Team.of(0), Team.of(1), Team.of(1), Team.of(0), Team.of(2)});
    }

    /**
     * Creates a game of teams of {@link #PLAYERS_PER_TEAM} players whose {@link #CROWD_SIZE} units belong to the players in turn.
     */
    private @NotNull Game createCrowd(int playerCount, @NotNull EventListenerFactory listeners) {
        Team[] teams = new Team[playerCount];
        List<UnitType> types = List.of(this.watchtower, this.sentry, this.rogue);

        for (int player = 0; player < playerCount; player++) {
            teams[player] = Team.of(player / PLAYERS_PER_TEAM);
        }

        Game game = this.createGame(listeners, CROWD_SIZE, teams);

        for (int index = 0; index < CROWD_SIZE; index++) {
            Unit unit = SkirmishScenario.spawnUnit(game, game.getPlayer(index % playerCount), types.get(index % types.size()), 0, 0);

            Assertions.assertNotNull(unit);
        }

        return game;
    }

    private @NotNull Game createGame(@NotNull EventListenerFactory listeners, int unitLimit, @NotNull Team @NotNull [] teams) {
        GameDefinition.Builder builder = new GameDefinition.Builder()
                .setPoolCapacity(Unit.KIND, unitLimit)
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

        GameSetup.Builder setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]));

        for (int player = 0; player < teams.length; player++) {
            setup.addPlayer(new PlayerSlot(player, ControllerKind.HUMAN, teams[player], player, null));
        }

        return Game.create(builder.build(), setup.build());
    }
}
