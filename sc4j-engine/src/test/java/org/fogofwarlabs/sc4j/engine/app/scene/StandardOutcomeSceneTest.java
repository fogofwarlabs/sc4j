package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.ui.TextWidget;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.file.GameFileSummary;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * Tests the engine default outcome scene: a local game started in the main menu, decided for the person, shows the outcome with the game's
 * description, game time and stored replay over the look's outcome picture, and continue returns to the main menu; each outcome has its title.
 */
final class StandardOutcomeSceneTest {
    private static final int GAME_TIME = 1200;

    private static @NotNull List<@NotNull String> listTexts(@NotNull UiLayer layer) {
        List<String> texts = new ArrayList<>();

        for (Widget widget : layer.getAllWidgets()) {
            if (widget instanceof TextWidget shown) {
                texts.add(shown.getText());
            }
        }

        return texts;
    }

    private static @NotNull List<@NotNull Path> listFiles(@NotNull Path folder) throws IOException {
        try (Stream<Path> files = Files.list(folder)) {
            return files.toList();
        }
    }

    /**
     * Decides a game: the person's outcome for the player of the setup's human slot, the other outcome for the other playing slots.
     *
     * @param game         the game
     * @param personResult the person's outcome
     * @param otherResult  the outcome of the other players
     */
    private static void decide(@NotNull Game game, @NotNull PlayerOutcome personResult, @NotNull PlayerOutcome otherResult) {
        for (PlayerSlot slot : GameFileSummary.findPlayingSlots(game.getSetup().getPlayers())) {
            PlayerOutcome result = slot.getControllerKind() == ControllerKind.HUMAN ? personResult : otherResult;

            game.getOutcome().decide(game.getPlayer(slot.getSlotIndex()), result);
        }
    }

    @Test
    void a_decided_local_game_shows_its_outcome_and_continue_returns_to_the_main_menu(@TempDir @NotNull Path storage) throws IOException,
                                                                                                                             ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            StandardMenuScene menu = scenario.addMenu();
            GameSceneScenario.RecordingLook look = scenario.getLook();
            long time = 0;

            scenario.getClient().start(started -> menu);
            scenario.runFrame(time);
            scenario.click(menu.getLayer(), StandardMenuScene.START_ID);
            time += GameSceneScenario.TICK_MILLISECONDS;
            scenario.runFrame(time);

            SkirmishSetupScene setup = Assertions.assertInstanceOf(SkirmishSetupScene.class, scenario.getScene());

            scenario.click(setup.getLayer(), SkirmishSetupScene.START_ID);
            time += GameSceneScenario.TICK_MILLISECONDS;
            scenario.runFrame(time);

            StandardLoadingScene loading = Assertions.assertInstanceOf(StandardLoadingScene.class, scenario.getScene());

            for (int frame = 0; frame < GameSceneScenario.LOADING_FRAMES; frame++) {
                time += GameSceneScenario.TICK_MILLISECONDS;
                scenario.runFrame(time);
            }

            StandardGameScene scene = Assertions.assertInstanceOf(StandardGameScene.class, scenario.getScene());
            Game game = scene.getGame();

            Assertions.assertSame(loading.getNext(), scene);
            Assertions.assertNotNull(game);
            Assertions.assertEquals(scenario.getContent().getWardens(), look.getLoadingPictures().getFirst(),
                                    "the loading scene draws the picture of the person's faction");

            decide(game, PlayerOutcome.VICTORY, PlayerOutcome.DEFEAT);
            time += GameSceneScenario.TICK_MILLISECONDS;
            scenario.runFrame(time);

            Assertions.assertTrue(scene.isDecided());
            Assertions.assertTrue(scene.isLeft(), "the decided game ends its session");

            time += GameSceneScenario.TICK_MILLISECONDS;
            scenario.runFrame(time);

            StandardOutcomeScene outcome = Assertions.assertInstanceOf(StandardOutcomeScene.class, scenario.getScene());
            List<Path> replays = listFiles(scenario.getReplaysDirectory());
            List<String> texts = listTexts(outcome.getLayer());
            String gameTime = GameTimeUtils.format(game.getClock().getGameTime(), game.getDefinition().getTickRate());

            Assertions.assertEquals(PlayerOutcome.VICTORY, outcome.getOutcome());
            Assertions.assertEquals(1, replays.size(), "the decided game stores its replay once");
            Assertions.assertEquals(List.of("Victory", scenario.getStandard().describe(game.getSetup()), "Game time " + gameTime,
                                            "Replay: " + replays.getFirst().getFileName(), "Continue"), texts);
            Assertions.assertEquals(List.of(PlayerOutcome.VICTORY), look.getOutcomePictures(), "the outcome scene draws the look's picture");

            scenario.press(Key.ENTER);
            time += GameSceneScenario.TICK_MILLISECONDS;
            scenario.runFrame(time);

            Assertions.assertSame(menu, scenario.getScene(), "continue returns to the main menu");
            Assertions.assertEquals(1, listFiles(scenario.getReplaysDirectory()).size(), "leaving the outcome stores no other replay");
        }
    }

    @ParameterizedTest
    @CsvSource({"VICTORY, Victory, VICTORY", "DEFEAT, Defeat, DEFEAT", "DRAW, Draw, DRAW", "PLAYING, Defeat, DEFEAT"})
    void outcome_scene_shows_the_title_and_picture_of_the_outcome_and_a_game_without_replay(@NotNull PlayerOutcome outcome, @NotNull String title,
                                                                                            @NotNull PlayerOutcome shown,
                                                                                            @TempDir @NotNull Path storage) throws IOException,
                                                                                                                                   ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            StandardClient standard = scenario.getStandard();
            GameSetup setup = scenario.createPersonSetup(GameSceneScenario.PERSON_SLOT);
            TickRate tickRate = standard.getClient().getRun().getGameDefinition().getTickRate();
            StandardOutcomeScene scene = new StandardOutcomeScene(standard, setup, setup.getPlayers().getFirst(), outcome, GAME_TIME, tickRate, "");

            Assertions.assertEquals(List.of(title, standard.describe(setup), "Game time " + GameTimeUtils.format(GAME_TIME, tickRate),
                                            "No replay stored.", "Continue"), listTexts(scene.getLayer()));

            scenario.getClient().start(started -> scene);
            scenario.runFrame(0);

            Assertions.assertEquals(shown, scene.getOutcome());
            Assertions.assertEquals(List.of(shown), scenario.getLook().getOutcomePictures(), "the look draws the shown outcome");
        }
    }
}
