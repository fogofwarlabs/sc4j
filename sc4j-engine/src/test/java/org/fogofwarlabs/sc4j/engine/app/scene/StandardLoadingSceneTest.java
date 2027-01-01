package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.engine.app.AppText;
import org.fogofwarlabs.sc4j.engine.app.ClientScene;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.scene.LoadingService;
import org.fogofwarlabs.sc4j.engine.client.scene.LoadingTask;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Tests the engine default loading scene: it draws the look's picture of the local player's faction, prepares the game scene after a frame of it
 * is drawn and runs its tasks with their progress before it hands over, it closes a scene it never handed over to and cancels its tasks, also
 * when the client closes while the switch to it still waits, and it closes a game scene that fails to open and shows the main menu again.
 */
final class StandardLoadingSceneTest {
    private static final int FAILED_FRAMES = 5;
    private static final float QUARTER = 0.25f;

    /**
     * Finishes after a number of advances, or when it is cancelled.
     */
    private static final class StepTask implements LoadingTask {
        private final int steps;

        private int advances;
        private boolean cancelled;

        private StepTask(int steps) {
            this.steps = steps;
        }

        @Override
        public @NotNull String getTitle() {
            return "step";
        }

        @Override
        public boolean isFinished() {
            return this.advances >= this.steps || this.cancelled;
        }

        @Override
        public float advance(long budgetNanos) {
            this.advances++;

            return (float) this.advances / this.steps;
        }

        @Override
        public void cancel() {
            this.cancelled = true;
        }
    }

    /**
     * Counts how often it is closed, fails to open if asked to, queues its tasks when it is prepared and shows nothing.
     */
    private static final class ClosedScene implements ClientScene {
        private final boolean failing;
        private final @NotNull List<@NotNull LoadingTask> tasks;

        private int closeCount;

        private ClosedScene(boolean failing, @NotNull LoadingTask @NotNull ... tasks) {
            this.failing = failing;
            this.tasks   = List.of(tasks);
        }

        @Override
        public void prepare(@NotNull LoadingService loading) {
            for (LoadingTask task : this.tasks) {
                loading.enqueue(task);
            }
        }

        @Override
        public void open(@NotNull SceneClient context) throws IOException {
            if (this.failing) {
                throw new IOException("The scene fails to open.");
            }
        }

        @Override
        public void update(long time) {
        }

        @Override
        public void draw(@NotNull Canvas surface) {
        }

        @Override
        public boolean handleInput(@NotNull InputEvent event) {
            return false;
        }

        @Override
        public void close() {
            this.closeCount++;
        }
    }


    @Test
    void loading_scene_creates_the_game_while_it_shows_and_then_hands_over(@TempDir @NotNull Path storage) throws IOException, ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            StandardClient standard = scenario.getStandard();
            GameSetup setup = scenario.createPersonSetup(GameSceneScenario.PERSON_SLOT);
            StandardGameScene game = new StandardGameScene(standard, setup);
            StandardLoadingScene loading = new StandardLoadingScene(standard, setup, game);
            LoadingService service = loading.getLoading();

            scenario.getClient().start(started -> loading);
            scenario.runFrame(0);

            Assertions.assertSame(loading, scenario.getScene());
            Assertions.assertFalse(service.isLoading(), "the game scene is not prepared before a loading frame is drawn");
            Assertions.assertEquals(List.of(scenario.getContent().getWardens()), scenario.getLook().getLoadingPictures(),
                                    "the loading scene draws the picture of the person's faction");

            scenario.runFrame(GameSceneScenario.TICK_MILLIS);

            Assertions.assertEquals(standard.getTexts().get(AppText.LOADING_GAME), service.findTitle(), "the prepared scene queued its game");
            Assertions.assertEquals(0, service.getQueueProgress());

            scenario.runFrame(2 * GameSceneScenario.TICK_MILLIS);

            Assertions.assertFalse(service.isLoading(), "the game is created while the loading scene shows");
            Assertions.assertSame(game, scenario.getClient().getScenes().findPendingScene(), "the switch to the game follows");

            scenario.runFrame(3 * GameSceneScenario.TICK_MILLIS);

            Assertions.assertSame(game, scenario.getScene(), "the loading scene hands over to the game");
            Assertions.assertNotNull(game.findGame(), "the game scene opens with the created game");
        }
    }

    @Test
    void loading_scene_loads_the_game_while_no_frame_is_drawn(@TempDir @NotNull Path storage) throws IOException, ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            StandardClient standard = scenario.getStandard();
            GameSetup setup = scenario.createPersonSetup(GameSceneScenario.PERSON_SLOT);
            StandardGameScene game = new StandardGameScene(standard, setup);

            scenario.getClient().start(started -> new StandardLoadingScene(standard, setup, game));

            for (int frame = 0; frame < FAILED_FRAMES; frame++) {
                scenario.getClient().runFrame(frame * GameSceneScenario.TICK_MILLIS, 0, 0);
            }

            Assertions.assertSame(game, scenario.getScene(), "the game scene opens without a drawn frame");
        }
    }

    @Test
    void loading_scene_advances_the_prepared_tasks_once_a_frame_until_they_finished(@TempDir @NotNull Path storage) throws IOException, ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            GameSetup setup = scenario.createPersonSetup(GameSceneScenario.PERSON_SLOT);
            StepTask first = new StepTask(2);
            StepTask second = new StepTask(1);
            ClosedScene next = new ClosedScene(false, first, second);
            StandardLoadingScene loading = new StandardLoadingScene(scenario.getStandard(), setup, next);
            LoadingService service = loading.getLoading();

            scenario.getClient().start(started -> loading);
            scenario.runFrame(0);
            scenario.runFrame(GameSceneScenario.TICK_MILLIS);

            Assertions.assertEquals(0, first.advances, "a frame shows the queued tasks before they run");
            Assertions.assertEquals(0, service.getQueueProgress());

            scenario.runFrame(2 * GameSceneScenario.TICK_MILLIS);

            Assertions.assertEquals(1, first.advances, "the loading scene advances the running task once a frame");
            Assertions.assertEquals(QUARTER, service.getQueueProgress(), "half of the first of two tasks is a quarter of the queue");
            Assertions.assertNull(scenario.getClient().getScenes().findPendingScene(), "the loading scene waits for the tasks");

            scenario.runFrame(3 * GameSceneScenario.TICK_MILLIS);

            Assertions.assertTrue(second.isFinished(), "a finished task hands the rest of the frame's budget to the next one");
            Assertions.assertEquals(1, service.getQueueProgress());
            Assertions.assertSame(next, scenario.getClient().getScenes().findPendingScene(), "the loading scene hands over once the tasks finished");
        }
    }

    @Test
    void loading_scene_closes_the_scene_it_never_handed_over_to(@TempDir @NotNull Path storage) throws IOException, ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            GameSetup setup = scenario.createPersonSetup(GameSceneScenario.PERSON_SLOT);
            StepTask task = new StepTask(1);
            ClosedScene next = new ClosedScene(false, task);
            StandardLoadingScene loading = new StandardLoadingScene(scenario.getStandard(), setup, next);

            scenario.getClient().start(started -> loading);
            scenario.runFrame(0);
            scenario.runFrame(GameSceneScenario.TICK_MILLIS);
            loading.close();
            scenario.runFrame(2 * GameSceneScenario.TICK_MILLIS);

            Assertions.assertTrue(task.cancelled, "the loading scene cancels the tasks of the next scene");
            Assertions.assertEquals(1, next.closeCount, "the loading scene closes the next scene once");
            Assertions.assertNull(scenario.getClient().getScenes().findPendingScene(), "a closed loading scene hands over to nothing");
        }
    }

    @Test
    void loading_scene_closes_the_scene_whose_switch_still_waits_when_the_client_closes(@TempDir @NotNull Path storage) throws IOException,
                                                                                                                               ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            GameSetup setup = scenario.createPersonSetup(GameSceneScenario.PERSON_SLOT);
            ClosedScene next = new ClosedScene(false);
            StandardLoadingScene loading = new StandardLoadingScene(scenario.getStandard(), setup, next);

            scenario.getClient().start(started -> loading);
            scenario.runFrame(0);
            scenario.runFrame(GameSceneScenario.TICK_MILLIS);

            Assertions.assertSame(next, scenario.getClient().getScenes().findPendingScene(), "the switch to the next scene waits");

            scenario.getClient().getScenes().close();

            Assertions.assertEquals(1, next.closeCount, "the loading scene closes the waiting scene once");
        }
    }

    @Test
    void loading_scene_leaves_the_scene_it_handed_over_to_open(@TempDir @NotNull Path storage) throws IOException, ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            GameSetup setup = scenario.createPersonSetup(GameSceneScenario.PERSON_SLOT);
            ClosedScene next = new ClosedScene(false);
            StandardLoadingScene loading = new StandardLoadingScene(scenario.getStandard(), setup, next);

            scenario.getClient().start(started -> loading);

            for (int frame = 0; frame < FAILED_FRAMES; frame++) {
                scenario.runFrame(frame * GameSceneScenario.TICK_MILLIS);
            }

            Assertions.assertSame(next, scenario.getScene(), "the loading scene hands over to the next scene");
            Assertions.assertEquals(0, next.closeCount, "the loading scene leaves the scene it handed over to open");

            scenario.getClient().getScenes().close();

            Assertions.assertEquals(1, next.closeCount, "the switcher closes the current scene once");
        }
    }

    @Test
    void loading_scene_closes_a_scene_that_fails_to_open_and_shows_the_main_menu(@TempDir @NotNull Path storage) throws IOException,
                                                                                                                        ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            StandardMenuScene menu = scenario.addMenu();
            GameSetup setup = scenario.createPersonSetup(GameSceneScenario.PERSON_SLOT);
            ClosedScene next = new ClosedScene(true);
            StandardLoadingScene loading = new StandardLoadingScene(scenario.getStandard(), setup, next);

            scenario.getClient().start(started -> loading);

            for (int frame = 0; frame < FAILED_FRAMES; frame++) {
                scenario.runFrame(frame * GameSceneScenario.TICK_MILLIS);
            }

            Assertions.assertSame(menu, scenario.getScene(), "a scene that fails to open returns to the main menu");
            Assertions.assertEquals(1, next.closeCount, "the loading scene closes the scene that failed to open once");
        }
    }

    @Test
    void loading_an_unreadable_saved_game_shows_the_main_menu_again(@TempDir @NotNull Path storage) throws IOException, ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            StandardClient standard = scenario.getStandard();
            StandardMenuScene menu = scenario.addMenu();
            Path save = Files.writeString(storage.resolve("unreadable.save"), "not a saved game");
            StandardGameScene game = new StandardGameScene(standard, LocalFile.of(save));
            StandardLoadingScene loading = new StandardLoadingScene(standard, "Unreadable", List.of(), game);

            scenario.getClient().start(started -> loading);

            for (int frame = 0; frame < FAILED_FRAMES; frame++) {
                scenario.runFrame(frame * GameSceneScenario.TICK_MILLIS);
            }

            Assertions.assertSame(menu, scenario.getScene(), "a saved game that cannot be loaded returns to the main menu");
            Assertions.assertNull(game.findGame(), "the unreadable saved game creates no game");
        }
    }
}
