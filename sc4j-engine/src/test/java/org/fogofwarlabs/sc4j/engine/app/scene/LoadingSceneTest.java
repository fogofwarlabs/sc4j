package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.engine.app.ClientScene;
import org.fogofwarlabs.sc4j.engine.app.FrameContext;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.scene.LoadingService;
import org.fogofwarlabs.sc4j.engine.client.scene.LoadingTask;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Tests a loading scene over an open scene: it prepares the covered scene, advances the tasks once a frame and takes itself off once the scene
 * queues no more, so that the covered scene goes on in the same frame; it cancels the tasks of a covered scene that is replaced and prepares the
 * scene in its place, leaves a running game as it is, and cancels its tasks when it closes.
 */
final class LoadingSceneTest {
    private static final int TASK_STEPS = 2;

    /**
     * Finishes after {@value #TASK_STEPS} advances, or when it is cancelled.
     */
    private static final class StepTask implements LoadingTask {
        private int advances;
        private boolean cancelled;

        @Override
        public @NotNull String getTitle() {
            return "step";
        }

        @Override
        public boolean isFinished() {
            return this.advances >= TASK_STEPS || this.cancelled;
        }

        @Override
        public float advance(long budgetNanoseconds) {
            this.advances++;

            return (float) this.advances / TASK_STEPS;
        }

        @Override
        public void cancel() {
            this.cancelled = true;
        }
    }

    /**
     * Queues its task when it is prepared until the task finished, if it has one, and counts its updates.
     */
    private static final class PreparedScene implements ClientScene {
        private final @Nullable LoadingTask task;

        private int preparations;
        private int updates;

        private PreparedScene(@Nullable LoadingTask task) {
            this.task = task;
        }

        @Override
        public @NotNull FrameContext getFrameContext() {
            return FrameContext.GAME;
        }

        @Override
        public void prepare(@NotNull LoadingService loading) {
            this.preparations++;

            if (this.task != null && !this.task.isFinished()) {
                loading.enqueue(this.task);
            }
        }

        @Override
        public void open(@NotNull SceneClient context) {
        }

        @Override
        public void update(long time) {
            this.updates++;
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
        }
    }

    /**
     * Shows nothing over the covered scene.
     */
    private static final class CoveringScene extends LoadingScene {
        private CoveringScene() {
            super(new LoadingService());
        }

        @Override
        public void draw(@NotNull Canvas surface) {
        }

        @Override
        public boolean handleInput(@NotNull InputEvent event) {
            return false;
        }
    }


    @Test
    void loading_scene_prepares_the_covered_scene_and_uncovers_it_once_it_loaded(@TempDir @NotNull Path storage) throws IOException, ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            StepTask task = new StepTask();
            PreparedScene covered = new PreparedScene(task);
            CoveringScene loading = new CoveringScene();

            scenario.getClient().start(started -> covered);
            scenario.runFrame(0);
            scenario.getClient().getScenes().cover(loading);

            Assertions.assertEquals(FrameContext.GAME, loading.getFrameContext(), "the loading scene has the frame context of the covered scene");

            int updates = covered.updates;

            scenario.runFrame(GameSceneScenario.TICK_MILLISECONDS);

            Assertions.assertEquals(1, covered.preparations, "the first frame prepares the covered scene");
            Assertions.assertEquals(1, task.advances, "the loading scene advances the task once a frame");
            Assertions.assertSame(loading, scenario.getScene());

            scenario.runFrame(2 * GameSceneScenario.TICK_MILLISECONDS);

            Assertions.assertTrue(task.isFinished());
            Assertions.assertEquals(1, covered.preparations, "the covered scene is not prepared while its task runs");
            Assertions.assertSame(loading, scenario.getScene(), "the frame of the last step shows the loading scene");
            Assertions.assertEquals(updates, covered.updates, "the covered scene waits while its task runs");

            scenario.runFrame(3 * GameSceneScenario.TICK_MILLISECONDS);

            Assertions.assertEquals(2, covered.preparations, "the covered scene is prepared again once its task finished");
            Assertions.assertSame(covered, scenario.getScene(), "the loading scene takes itself off once the scene queues no more");
            Assertions.assertEquals(updates + 1, covered.updates, "the covered scene goes on in the same frame");
        }
    }

    @Test
    void loading_scene_prepares_a_scene_that_replaces_the_covered_one(@TempDir @NotNull Path storage) throws IOException, ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            StepTask task = new StepTask();
            StepTask replacementTask = new StepTask();
            PreparedScene covered = new PreparedScene(task);
            PreparedScene replacement = new PreparedScene(replacementTask);
            CoveringScene loading = new CoveringScene();

            scenario.getClient().start(started -> covered);
            scenario.runFrame(0);
            scenario.getClient().getScenes().cover(loading);
            scenario.runFrame(GameSceneScenario.TICK_MILLISECONDS);
            scenario.getClient().getScenes().switchTo(replacement);
            scenario.runFrame(2 * GameSceneScenario.TICK_MILLISECONDS);

            Assertions.assertTrue(task.cancelled, "the task of the replaced scene is cancelled");
            Assertions.assertEquals(1, task.advances, "the task of the replaced scene runs no more");
            Assertions.assertEquals(1, replacementTask.advances, "the scene in its place is prepared and loads");

            for (int step = 0; step < TASK_STEPS; step++) {
                scenario.runFrame((3 + step) * GameSceneScenario.TICK_MILLISECONDS);
            }

            Assertions.assertSame(replacement, scenario.getScene(), "the loading scene uncovers the scene that replaced the covered one");
        }
    }

    @Test
    void loading_scene_over_a_running_game_loads_no_other_game(@TempDir @NotNull Path storage) throws IOException, ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            StandardGameScene scene = scenario.startGame();
            Game game = scene.getGame();
            CoveringScene loading = new CoveringScene();

            scene.prepare(loading.getLoading());

            Assertions.assertFalse(loading.getLoading().isLoading(), "a scene that has its game queues none");

            scenario.getClient().getScenes().cover(loading);
            scenario.runFrame(GameSceneScenario.LOADING_FRAMES * GameSceneScenario.TICK_MILLISECONDS);

            Assertions.assertSame(scene, scenario.getScene(), "the loading scene uncovers a game that has nothing to load in its first frame");
            Assertions.assertSame(game, scene.getGame(), "the running game goes on");
        }
    }

    @Test
    void loading_scene_cancels_its_tasks_when_the_client_closes(@TempDir @NotNull Path storage) throws IOException, ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            StepTask task = new StepTask();
            CoveringScene loading = new CoveringScene();

            scenario.getClient().start(started -> new PreparedScene(task));
            scenario.runFrame(0);
            scenario.getClient().getScenes().cover(loading);
            scenario.runFrame(GameSceneScenario.TICK_MILLISECONDS);
            scenario.getClient().getScenes().close();

            Assertions.assertTrue(task.cancelled, "the loading scene cancels the task that still runs");
            Assertions.assertFalse(loading.getLoading().isLoading());
        }
    }
}
