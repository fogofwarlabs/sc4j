package org.fogofwarlabs.sc4j.exampleclient.client;

import org.fogofwarlabs.sc4j.engine.app.GameFileListScene;
import org.fogofwarlabs.sc4j.engine.app.scene.StandardLoadingScene;
import org.fogofwarlabs.sc4j.engine.app.scene.StandardReplayScene;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.PlayerOutcome;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.session.SimulationPacer;
import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * Tests the example's own client offscreen: the title watches a game of two computer players to its winner and returns, and its buttons open the
 * engine's options popup, replay list and, through the engine loading scene, replay scene, which return to the title.
 */
final class ExampleClientFactoryTest {
    private static final long UPDATE_MILLISECONDS = 1000;
    private static final int FRAME_INTERVAL = 50;
    private static final int TICK_LIMIT = 40000;
    private static final int LOADING_FRAME_LIMIT = 10;

    private static @NotNull WatchScene watchToOutcome(@NotNull ExampleClientScenario scenario) throws IOException {
        scenario.press(Key.ENTER);
        scenario.runFrame();

        WatchScene watch = Assertions.assertInstanceOf(WatchScene.class, scenario.getScene(), "Enter watches a game");
        Game game = watch.getGame();

        Assertions.assertNotNull(game);
        Assertions.assertNull(watch.getSession().getLocalPlayer(), "the watched game has no local player");
        Assertions.assertNull(watch.getScreen().getView().findViewedPlayer(), "the watch shows every unit without fog");

        watch.getPacer().setSpeed(SimulationPacer.DEFAULT_SPEED_STEPS.getLast());

        for (int update = 0; watch.getOutcomePopup() == null && game.getClock().getGameTime() < TICK_LIMIT; update++) {
            scenario.runUpdate(UPDATE_MILLISECONDS);

            if (update % FRAME_INTERVAL == 0) {
                scenario.runFrame();
            }
        }

        return watch;
    }


    @Test
    void title_scene_watches_a_computer_game_to_its_winner_and_returns_to_the_title(@TempDir @NotNull Path folder) throws IOException,
                                                                                                                          ManifestException,
                                                                                                                          ModException {
        try (ExampleClientScenario scenario = new ExampleClientScenario(folder)) {
            scenario.runFrame();

            TitleScene title = Assertions.assertInstanceOf(TitleScene.class, scenario.getScene(), "the title is the first scene");
            WatchScene watch = watchToOutcome(scenario);
            Game game = watch.getGame();

            Assertions.assertNotNull(game);

            List<String> outcomes = game.getSetup().getPlayers().stream()
                                        .map(slot -> String.valueOf(game.getOutcome().getOutcome(game.getPlayer(slot.getSlotIndex()))))
                                        .toList();

            Assertions.assertTrue(game.getOutcome().isGameOver(), "the game ends before tick " + TICK_LIMIT);
            Assertions.assertTrue(outcomes.contains(PlayerOutcome.VICTORY.name()), outcomes.toString());
            Assertions.assertEquals(List.of(watch.getOutcomePopup()), scenario.getClient().getLayers().getLayers(), "the outcome shows as a popup");

            scenario.press(Key.ENTER);
            scenario.runFrame();

            Assertions.assertSame(title, scenario.getScene(), "Continue returns to the title");
            Assertions.assertTrue(scenario.getClient().getLayers().getLayers().isEmpty());

            scenario.click(title.getLayer(), TitleScene.REPLAYS_ID);
            scenario.runFrame();

            GameFileListScene replays = Assertions.assertInstanceOf(GameFileListScene.class, scenario.getScene());

            Assertions.assertEquals(1, replays.getEntries().size(), "the watched game stored its replay");

            scenario.click(replays.getLayer(), GameFileListScene.OPEN_ID);
            scenario.runFrame();

            StandardLoadingScene loading = Assertions.assertInstanceOf(StandardLoadingScene.class, scenario.getScene(), "the replay loads first");

            for (int frame = 0; frame < LOADING_FRAME_LIMIT && scenario.getScene() == loading; frame++) {
                scenario.runFrame();
            }

            StandardReplayScene replay = Assertions.assertInstanceOf(StandardReplayScene.class, scenario.getScene());

            replay.leave();
            scenario.runFrame();

            Assertions.assertSame(title, scenario.getScene(), "the engine replay scene returns to the title");
        }
    }

    @Test
    void title_scene_opens_the_engine_options_and_replay_list_and_comes_back(@TempDir @NotNull Path folder) throws IOException,
                                                                                                                   ManifestException,
                                                                                                                   ModException {
        try (ExampleClientScenario scenario = new ExampleClientScenario(folder)) {
            scenario.runFrame();

            TitleScene title = Assertions.assertInstanceOf(TitleScene.class, scenario.getScene());

            scenario.click(title.getLayer(), TitleScene.OPTIONS_ID);
            scenario.runFrame();

            Assertions.assertEquals(1, scenario.getClient().getLayers().getLayers().size(), "the options open as a popup");

            scenario.press(Key.ESCAPE);
            scenario.runFrame();

            Assertions.assertTrue(scenario.getClient().getLayers().getLayers().isEmpty(), "Escape cancels the options");

            scenario.click(title.getLayer(), TitleScene.REPLAYS_ID);
            scenario.runFrame();

            GameFileListScene replays = Assertions.assertInstanceOf(GameFileListScene.class, scenario.getScene());

            Assertions.assertTrue(replays.getEntries().isEmpty());

            scenario.click(replays.getLayer(), GameFileListScene.BACK_ID);
            scenario.runFrame();

            Assertions.assertSame(title, scenario.getScene(), "Back returns to the title");
        }
    }
}
