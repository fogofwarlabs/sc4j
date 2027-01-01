package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.app.control.ClientControl;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.PlayerOutcome;
import org.fogofwarlabs.sc4j.engine.mod.LaunchRequest;
import org.fogofwarlabs.sc4j.engine.script.inspector.DevToolsClientScenario;
import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.fogofwarlabs.sc4j.engine.session.SimulationControl;
import org.fogofwarlabs.sc4j.engine.session.SimulationEnd;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * Tests the engine default game and replay scenes in a client with a control.
 */
final class ControlledSceneTest {
    private static final int TICKS = 40;
    private static final int FRAME_LIMIT = 1000;

    private static final @NotNull String BACK_TIME = "0:01";

    private static final @NotNull LaunchRequest CONTROLLED = new LaunchRequest.Builder().setControlPort(0).build();

    private static @NotNull ClientControl getControl(@NotNull GameSceneScenario scenario) {
        return Objects.requireNonNull(scenario.getClient().findControl());
    }

    private static @NotNull DevToolsClientScenario connect(@NotNull GameSceneScenario scenario) throws IOException, InterruptedException {
        int port = URI.create(getControl(scenario).getSocketUrl()).getPort();

        return DevToolsClientScenario.connect(port, () -> {
            try {
                scenario.runFrame(0);
            } catch (IOException exception) {
                throw Exceptions.newUncheckedIOException(exception);
            }
        });
    }

    private static @NotNull Map<String, Object> advance(@NotNull DevToolsClientScenario program, int ticks) {
        return program.call("Game.advance", Map.of("ticks", ticks));
    }

    @Test
    void a_decided_local_game_ends_as_outcome(@TempDir @NotNull Path storage) throws Exception {
        try (GameSceneScenario scenario = new GameSceneScenario(storage, CONTROLLED)) {
            StandardGameScene scene = scenario.startGame();
            Game game = Objects.requireNonNull(scene.findGame());

            try (DevToolsClientScenario program = connect(scenario)) {
                Assertions.assertEquals("ticks", advance(program, 1).get("stoppedBy"));

                game.getOutcome().decide(game.getPlayer(GameSceneScenario.PERSON_SLOT), PlayerOutcome.VICTORY);
                game.getOutcome().decide(game.getPlayer(GameSceneScenario.RAIDER_SLOT), PlayerOutcome.DEFEAT);

                Assertions.assertEquals("ended", advance(program, TICKS).get("stoppedBy"));
                Assertions.assertEquals(SimulationEnd.OUTCOME_REASON, Objects.requireNonNull(scenario.getClient().getStage().findEnd()).getReason());
            }
        }
    }

    @Test
    void a_game_scene_that_fails_to_open_after_the_loading_scene_ends_with_an_error(@TempDir @NotNull Path storage) throws Exception {
        try (GameSceneScenario scenario = new GameSceneScenario(storage, CONTROLLED)) {
            StandardClient standard = scenario.getStandard();
            StandardMenuScene menu = scenario.addMenu();
            GameSetup setup = scenario.createPersonSetup(GameSceneScenario.PERSON_SLOT);
            SimulationControl control = getControl(scenario).getSimulationControl();

            scenario.getLook().setCommandCardFailing(true);
            scenario.getClient().start(started -> new StandardLoadingScene(standard, setup, new StandardGameScene(standard, setup)));

            try (DevToolsClientScenario program = connect(scenario)) {
                Assertions.assertEquals("ended", advance(program, 1).get("stoppedBy"));
            }

            for (int frame = 0; frame < FRAME_LIMIT && scenario.getScene() != menu; frame++) {
                scenario.runFrame(0);
            }

            Assertions.assertSame(menu, scenario.getScene());
            Assertions.assertEquals(SimulationControl.State.ENDED, control.getState());
            Assertions.assertEquals(SimulationEnd.ERROR_REASON, Objects.requireNonNull(scenario.getClient().getStage().findEnd()).getReason());
            Assertions.assertFalse(scenario.getClient().isTimeHeld());
        }
    }

    @Test
    void a_seek_back_keeps_the_replay_without_an_end(@TempDir @NotNull Path storage) throws Exception {
        Path replay;

        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            StandardGameScene scene = scenario.startGame();

            for (int tick = 2; tick <= TICKS * 2; tick++) {
                scenario.runFrame(tick * GameSceneScenario.TICK_MILLIS);
            }

            scene.leave();

            try (Stream<Path> files = Files.list(scenario.getReplaysDirectory())) {
                List<Path> replays = files.toList();

                replay = replays.getFirst();
            }
        }

        try (GameSceneScenario scenario = new GameSceneScenario(storage, CONTROLLED)) {
            StandardReplayScene scene = scenario.startReplay(replay);
            ReplayPlayer player = scene.getPlayer();
            SimulationControl control = getControl(scenario).getSimulationControl();

            try (DevToolsClientScenario program = connect(scenario)) {
                Assertions.assertEquals((long) TICKS, advance(program, TICKS).get("ticksRun"));

                scenario.typeLine("/seek " + BACK_TIME);

                for (int frame = 0; frame < FRAME_LIMIT && player.isSeeking(); frame++) {
                    scenario.runFrame(0);
                }

                Assertions.assertTrue(player.getTick() < TICKS);
                Assertions.assertNull(scenario.getClient().getStage().findEnd());
                Assertions.assertEquals(SimulationControl.State.HELD, control.getState());

                int before = player.getTick();

                Assertions.assertEquals(1L, advance(program, 1).get("ticksRun"));
                Assertions.assertEquals(before + 1, player.getTick());
            }
        }
    }
}
