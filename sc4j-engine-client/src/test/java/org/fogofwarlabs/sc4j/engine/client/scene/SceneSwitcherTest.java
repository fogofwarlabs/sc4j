package org.fogofwarlabs.sc4j.engine.client.scene;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.client.input.PointerCapture;
import org.fogofwarlabs.sc4j.engine.client.input.PointerDrag;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests that {@link SceneSwitcher} switches, retains, covers and closes scenes, runs transitions and cancels the running pointer drag.
 */
final class SceneSwitcherTest {
    private static final long FIRST_TIME = 100;
    private static final long SECOND_TIME = 200;
    private static final long THIRD_TIME = 300;
    private static final long TRANSITION_LENGTH = 150;

    private static final float POINTER_X = 10;
    private static final float POINTER_Y = 20;

    /**
     * The events of the scenes, the transitions and the listener of the running test.
     */
    private static final @NotNull List<String> EVENTS = new ArrayList<>();

    /**
     * Records what the switcher does to a scene in the shared event list; a covering scene can pass its input to the covered scene.
     */
    private static final class RecordingScene implements Scene<List<String>, List<String>> {
        private final @NotNull String name;
        private final boolean failing;

        private @Nullable SceneSwitcher<List<String>, List<String>, RecordingScene> inputSwitcher;

        private RecordingScene(@NotNull String name, boolean failing) {
            this.name    = name;
            this.failing = failing;

            this.inputSwitcher = null;
        }

        /**
         * Sets the switcher whose covered scene receives the input of the scene.
         *
         * @param switcher the switcher whose covered scene receives the input
         */
        private void setInputSwitcher(@NotNull SceneSwitcher<List<String>, List<String>, RecordingScene> switcher) {
            this.inputSwitcher = switcher;
        }

        /**
         * Opens the scene and loads what it shows. A switcher calls it before the next {@link #update} each time it switches to the scene or
         * covers a scene with it, also when the scene is already open.
         *
         * @param context the client's shared services
         * @throws IOException if a resource of the scene cannot be read
         */
        @Override
        public void open(@NotNull List<String> context) throws IOException {
            context.add("open " + this.name);

            if (this.failing) {
                throw Exceptions.newIOException("missing {0}", this.name);
            }
        }

        /**
         * Updates the scene at the supplied time.
         *
         * @param time the client time in milliseconds
         */
        @Override
        public void update(long time) {
            EVENTS.add("update " + this.name + " " + time);
        }

        /**
         * Draws the scene.
         *
         * @param surface the surface
         */
        @Override
        public void draw(@NotNull List<String> surface) {
            surface.add("draw " + this.name);
        }

        /**
         * Handles an input event while the scene is current and no layer over it took the event ({@link SceneSwitcher#handleInput}). A covered
         * scene receives only the events the covering scene passes.
         *
         * @param event the event
         * @return {@code true} if the scene passes no input, otherwise the result of the covered scene
         */
        @Override
        public boolean handleInput(@NotNull InputEvent event) {
            EVENTS.add("input " + this.name + " " + event.getType());

            SceneSwitcher<List<String>, List<String>, RecordingScene> switcher = this.inputSwitcher;

            if (switcher == null) {
                return true;
            }

            RecordingScene covered = switcher.findCoveredScene();

            return covered != null && covered.handleInput(event);
        }

        /**
         * Closes the scene and releases what it holds. A switcher closes a scene it opened when the scene is left or the switcher closes, and the
         * retained scene only when the switcher closes, also if it never opened it. It closes no other scene it never opened.
         */
        @Override
        public void close() {
            EVENTS.add("close " + this.name);
        }
    }

    /**
     * Completes a fixed time after its start and draws a marker while it runs.
     */
    private static final class TimedTransition implements SceneTransition<List<String>> {
        private long end;

        private TimedTransition() {
            this.end = 0;
        }

        /**
         * Starts the transition at the supplied time; called once, on the first frame the switcher applies it.
         *
         * @param time the client time in milliseconds
         */
        @Override
        public void start(long time) {
            this.end = time + TRANSITION_LENGTH;

            EVENTS.add("transition start " + time);
        }

        /**
         * Advances the transition.
         *
         * @param time the client time in milliseconds
         * @return {@code true} if the transition is complete and the switcher switches scenes, {@code false} otherwise
         */
        @Override
        public boolean update(long time) {
            return time >= this.end;
        }

        /**
         * Draws the transition over the scenes.
         *
         * @param surface the surface
         */
        @Override
        public void draw(@NotNull List<String> surface) {
            surface.add("draw transition");
        }
    }

    /**
     * Records the events of the pointer capture in the shared event list.
     */
    private static final class RecordingDrag implements PointerDrag {
        /**
         * Follows a pointer move while the drag runs.
         *
         * @param x the pointer column
         * @param y the pointer row
         */
        @Override
        public void move(float x, float y) {
            EVENTS.add("drag move");
        }

        /**
         * Takes a button release while the drag runs and runs the drag's release action if the release ends the drag.
         *
         * @param event the button release
         * @return {@code true} if the release ended the drag, {@code false} if the drag goes on
         */
        @Override
        public boolean release(@NotNull InputEvent event) {
            EVENTS.add("drag release");

            return true;
        }

        /**
         * Drops the drag without its release action.
         */
        @Override
        public void cancel() {
            EVENTS.add("drag cancel");
        }
    }

    private static @NotNull SceneSwitcher<List<String>, List<String>, RecordingScene> createSwitcher() {
        return createSwitcher(new PointerCapture());
    }

    private static @NotNull SceneSwitcher<List<String>, List<String>, RecordingScene> createSwitcher(@NotNull PointerCapture capture) {
        EVENTS.clear();

        return new SceneSwitcher<>(EVENTS, new SceneSwitcher.Listener<>() {
            /**
             * Called after a scene became current. A covering scene ({@link SceneSwitcher#cover}) becomes current with the covered scene as the
             * left scene; when it is taken off ({@link SceneSwitcher#uncover}), the covered scene becomes current again.
             *
             * @param previous the left scene, or {@code null} for the first scene
             * @param next     the new current scene
             */
            @Override
            public void onSwitched(@Nullable RecordingScene previous, @NotNull RecordingScene next) {
                EVENTS.add("switched " + (previous == null ? "-" : previous.name) + " " + next.name);
            }

            /**
             * Called after a switch of the covered scene while a scene covers it. The covering scene stays current.
             *
             * @param previous the left covered scene
             * @param next     the new covered scene
             */
            @Override
            public void onCoveredSwitched(@NotNull RecordingScene previous, @NotNull RecordingScene next) {
                EVENTS.add("covered switched " + previous.name + " " + next.name);
            }

            /**
             * Called when a scene the switcher switches to fails to open; the current scene stays.
             *
             * @param scene     the scene that failed
             * @param exception what its open threw
             */
            @Override
            public void onOpenFailed(@NotNull RecordingScene scene, @NotNull Exception exception) {
                EVENTS.add("failed " + scene.name + " " + exception.getMessage());
            }
        }, capture);
    }

    @Test
    void the_listener_is_called_before_every_scene_opens() throws IOException {
        List<String> events = new ArrayList<>();
        SceneSwitcher<List<String>, List<String>, RecordingScene> switcher = new SceneSwitcher<>(events, new SceneSwitcher.Listener<>() {
            @Override
            public void onOpening(@NotNull RecordingScene scene) {
                events.add("opening " + scene.name);
            }

            @Override
            public void onSwitched(@Nullable RecordingScene previous, @NotNull RecordingScene next) {
                events.add("switched " + next.name);
            }

            @Override
            public void onOpenFailed(@NotNull RecordingScene scene, @NotNull Exception exception) {
                events.add("failed " + scene.name);
            }
        }, new PointerCapture());

        switcher.start(new RecordingScene("title", false));
        switcher.switchTo(new RecordingScene("broken", true));
        switcher.cover(new RecordingScene("menu", false));

        Assertions.assertEquals(List.of("opening title", "open title", "switched title", "opening broken", "open broken", "failed broken",
                                        "opening menu", "open menu", "switched menu"), events);
    }

    @Test
    void replace_should_switch_when_the_pending_scene_is_applied() throws IOException {
        SceneSwitcher<List<String>, List<String>, RecordingScene> switcher = createSwitcher();
        RecordingScene title = new RecordingScene("title", false);
        RecordingScene menu = new RecordingScene("menu", false);

        switcher.start(title);
        switcher.replace(menu);
        switcher.update(FIRST_TIME);
        switcher.applyPendingScene(SECOND_TIME);
        switcher.update(SECOND_TIME);

        Assertions.assertEquals(List.of("open title", "switched - title", "update title 100", "open menu", "close title", "switched title menu",
                                        "update menu 200"), EVENTS);
        Assertions.assertSame(menu, switcher.requireScene());
        Assertions.assertNull(switcher.findPendingScene());
    }

    @Test
    void switch_to_should_keep_the_current_scene_when_the_next_fails_to_open() throws IOException {
        SceneSwitcher<List<String>, List<String>, RecordingScene> switcher = createSwitcher();
        RecordingScene title = new RecordingScene("title", false);

        switcher.start(title);

        Assertions.assertFalse(switcher.switchTo(new RecordingScene("broken", true)));
        Assertions.assertSame(title, switcher.requireScene());
        Assertions.assertEquals(List.of("open title", "switched - title", "open broken", "failed broken missing broken"), EVENTS);
    }

    @Test
    void switch_to_should_keep_the_retained_scene_open_until_the_switcher_closes() throws IOException {
        SceneSwitcher<List<String>, List<String>, RecordingScene> switcher = createSwitcher();
        RecordingScene title = new RecordingScene("title", false);
        RecordingScene menu = new RecordingScene("menu", false);

        switcher.setRetainedScene(title);
        switcher.start(title);
        switcher.switchTo(menu);
        switcher.close();

        Assertions.assertEquals(List.of("open title", "switched - title", "open menu", "switched title menu", "close menu", "close title"), EVENTS);
        Assertions.assertNull(switcher.findScene());
    }

    @Test
    void switch_to_should_open_the_retained_scene_again_when_it_comes_back() throws IOException {
        SceneSwitcher<List<String>, List<String>, RecordingScene> switcher = createSwitcher();
        RecordingScene title = new RecordingScene("title", false);
        RecordingScene menu = new RecordingScene("menu", false);

        switcher.setRetainedScene(title);
        switcher.start(title);
        switcher.switchTo(menu);

        Assertions.assertTrue(switcher.switchTo(title));
        Assertions.assertSame(title, switcher.requireScene());
        Assertions.assertEquals(List.of("open title", "switched - title", "open menu", "switched title menu", "open title", "close menu",
                                        "switched menu title"), EVENTS);
    }

    @Test
    void close_should_close_the_retained_scene_the_switcher_never_opened() throws IOException {
        SceneSwitcher<List<String>, List<String>, RecordingScene> switcher = createSwitcher();
        RecordingScene title = new RecordingScene("title", false);
        RecordingScene game = new RecordingScene("game", false);

        switcher.setRetainedScene(title);
        switcher.start(game);
        switcher.replace(new RecordingScene("menu", false));
        switcher.close();

        Assertions.assertEquals(List.of("open game", "switched - game", "close game", "close title"), EVENTS);
        Assertions.assertNull(switcher.findPendingScene(), "the closed switcher drops the requested scene");
    }

    @Test
    void transition_defers_the_switch_until_it_completes_and_draws_over_the_scene() throws IOException {
        SceneSwitcher<List<String>, List<String>, RecordingScene> switcher = createSwitcher();
        RecordingScene title = new RecordingScene("title", false);
        RecordingScene menu = new RecordingScene("menu", false);
        List<String> surface = new ArrayList<>();

        switcher.start(title);
        switcher.replace(menu, new TimedTransition());
        switcher.applyPendingScene(FIRST_TIME);
        switcher.draw(surface);
        switcher.applyPendingScene(SECOND_TIME);

        Assertions.assertSame(title, switcher.requireScene());

        switcher.applyPendingScene(THIRD_TIME);
        switcher.draw(surface);

        Assertions.assertSame(menu, switcher.requireScene());
        Assertions.assertEquals(List.of("draw title", "draw transition", "draw menu"), surface);
        Assertions.assertEquals(List.of("open title", "switched - title", "transition start 100", "open menu", "close title", "switched title menu"),
                                EVENTS);
    }

    @Test
    void switch_to_should_cancel_the_running_pointer_drag_of_the_left_scene() throws IOException {
        PointerCapture capture = new PointerCapture();
        SceneSwitcher<List<String>, List<String>, RecordingScene> switcher = createSwitcher(capture);
        RecordingScene game = new RecordingScene("game", false);
        RecordingScene outcome = new RecordingScene("outcome", false);

        switcher.start(game);
        capture.begin(new RecordingDrag());

        Assertions.assertFalse(switcher.switchTo(new RecordingScene("broken", true)));
        Assertions.assertTrue(capture.isCaptured(), "a scene that fails to open leaves the drag");

        switcher.switchTo(outcome);

        Assertions.assertFalse(capture.isCaptured());
        Assertions.assertEquals(List.of("open game", "switched - game", "open broken", "failed broken missing broken", "open outcome", "drag cancel",
                                        "close game", "switched game outcome"), EVENTS);
    }

    @Test
    void cover_should_keep_the_covered_scene_and_its_pointer_drag_until_the_drag_ends_after_uncover() throws IOException {
        PointerCapture capture = new PointerCapture();
        SceneSwitcher<List<String>, List<String>, RecordingScene> switcher = createSwitcher(capture);
        RecordingScene game = new RecordingScene("game", false);
        RecordingScene loading = new RecordingScene("loading", false);
        List<String> surface = new ArrayList<>();

        switcher.start(game);
        capture.begin(new RecordingDrag());

        Assertions.assertTrue(switcher.cover(loading));
        Assertions.assertSame(loading, switcher.requireScene());
        Assertions.assertSame(game, switcher.findCoveredScene());

        switcher.update(FIRST_TIME);
        switcher.draw(surface);
        switcher.uncover();

        Assertions.assertSame(game, switcher.requireScene());
        Assertions.assertNull(switcher.findCoveredScene());
        Assertions.assertTrue(capture.handleInput(InputEvent.createButtonReleased(PointerButton.LEFT, 0, POINTER_X, POINTER_Y)));
        Assertions.assertFalse(capture.isCaptured());
        Assertions.assertEquals(List.of("draw loading"), surface);
        Assertions.assertEquals(List.of("open game", "switched - game", "open loading", "switched game loading", "update loading 100",
                                        "close loading", "switched loading game", "drag release"), EVENTS);
    }

    @Test
    void cover_should_leave_the_current_scene_uncovered_when_the_covering_scene_fails_to_open() throws IOException {
        PointerCapture capture = new PointerCapture();
        SceneSwitcher<List<String>, List<String>, RecordingScene> switcher = createSwitcher(capture);
        RecordingScene game = new RecordingScene("game", false);

        switcher.start(game);
        capture.begin(new RecordingDrag());

        Assertions.assertFalse(switcher.cover(new RecordingScene("broken", true)));
        Assertions.assertSame(game, switcher.requireScene());
        Assertions.assertNull(switcher.findCoveredScene());
        Assertions.assertTrue(capture.isCaptured());
        Assertions.assertEquals(List.of("open game", "switched - game", "open broken", "failed broken missing broken"), EVENTS);
    }

    @Test
    void cover_should_refuse_a_switcher_without_scene_or_with_a_covering_scene() throws IOException {
        SceneSwitcher<List<String>, List<String>, RecordingScene> switcher = createSwitcher();
        RecordingScene game = new RecordingScene("game", false);
        RecordingScene loading = new RecordingScene("loading", false);

        Assertions.assertThrows(IllegalStateException.class, () -> switcher.cover(loading));

        switcher.start(game);
        switcher.cover(loading);

        Assertions.assertThrows(IllegalStateException.class, () -> switcher.cover(new RecordingScene("other", false)));
        Assertions.assertSame(loading, switcher.requireScene());
        Assertions.assertSame(game, switcher.findCoveredScene());
    }

    @Test
    void uncover_should_refuse_a_switcher_without_covering_scene() throws IOException {
        SceneSwitcher<List<String>, List<String>, RecordingScene> switcher = createSwitcher();

        Assertions.assertThrows(IllegalStateException.class, switcher::uncover);

        switcher.start(new RecordingScene("game", false));

        Assertions.assertThrows(IllegalStateException.class, switcher::uncover);
    }

    @Test
    void uncover_should_keep_a_retained_covering_scene_open() throws IOException {
        SceneSwitcher<List<String>, List<String>, RecordingScene> switcher = createSwitcher();
        RecordingScene game = new RecordingScene("game", false);
        RecordingScene menu = new RecordingScene("menu", false);

        switcher.start(game);
        switcher.setRetainedScene(menu);
        switcher.cover(menu);
        switcher.uncover();

        Assertions.assertSame(game, switcher.requireScene());

        switcher.close();

        Assertions.assertEquals(List.of("open game", "switched - game", "open menu", "switched game menu", "switched menu game", "close game",
                                        "close menu"), EVENTS);
    }

    @Test
    void switch_to_should_replace_the_covered_scene_while_a_scene_covers_it() throws IOException {
        PointerCapture capture = new PointerCapture();
        SceneSwitcher<List<String>, List<String>, RecordingScene> switcher = createSwitcher(capture);
        RecordingScene title = new RecordingScene("title", false);
        RecordingScene loading = new RecordingScene("loading", false);
        RecordingScene menu = new RecordingScene("menu", false);

        switcher.start(title);
        switcher.cover(loading);
        capture.begin(new RecordingDrag());

        Assertions.assertFalse(switcher.switchTo(new RecordingScene("broken", true)));
        Assertions.assertTrue(switcher.switchTo(menu));
        Assertions.assertSame(loading, switcher.requireScene());
        Assertions.assertSame(menu, switcher.findCoveredScene());

        switcher.uncover();

        Assertions.assertSame(menu, switcher.requireScene());
        Assertions.assertEquals(List.of("open title", "switched - title", "open loading", "switched title loading", "open broken",
                                        "failed broken missing broken", "open menu", "drag cancel", "close title", "covered switched title menu",
                                        "close loading", "switched loading menu"), EVENTS);
    }

    @Test
    void replace_should_switch_the_covered_scene_when_the_pending_scene_is_applied() throws IOException {
        SceneSwitcher<List<String>, List<String>, RecordingScene> switcher = createSwitcher();
        RecordingScene title = new RecordingScene("title", false);
        RecordingScene loading = new RecordingScene("loading", false);
        RecordingScene menu = new RecordingScene("menu", false);

        switcher.start(title);
        switcher.cover(loading);
        switcher.replace(menu);

        Assertions.assertSame(menu, switcher.findPendingScene());

        switcher.applyPendingScene(FIRST_TIME);
        switcher.replace(new RecordingScene("credits", false));
        switcher.clearPendingScene();
        switcher.applyPendingScene(SECOND_TIME);

        Assertions.assertSame(loading, switcher.requireScene());
        Assertions.assertSame(menu, switcher.findCoveredScene());
        Assertions.assertNull(switcher.findPendingScene());
        Assertions.assertEquals(List.of("open title", "switched - title", "open loading", "switched title loading", "open menu", "close title",
                                        "covered switched title menu"), EVENTS);
    }

    @Test
    void transition_runs_undrawn_under_a_cover_and_its_switch_replaces_the_covered_scene() throws IOException {
        SceneSwitcher<List<String>, List<String>, RecordingScene> switcher = createSwitcher();
        RecordingScene title = new RecordingScene("title", false);
        RecordingScene loading = new RecordingScene("loading", false);
        RecordingScene menu = new RecordingScene("menu", false);
        List<String> surface = new ArrayList<>();

        switcher.start(title);
        switcher.replace(menu, new TimedTransition());
        switcher.applyPendingScene(FIRST_TIME);
        switcher.cover(loading);
        switcher.draw(surface);
        switcher.applyPendingScene(THIRD_TIME);
        switcher.draw(surface);

        Assertions.assertSame(loading, switcher.requireScene());
        Assertions.assertSame(menu, switcher.findCoveredScene());
        Assertions.assertEquals(List.of("draw loading", "draw loading"), surface);
        Assertions.assertEquals(List.of("open title", "switched - title", "transition start 100", "open loading", "switched title loading",
                                        "open menu", "close title", "covered switched title menu"), EVENTS);
    }

    @Test
    void handle_input_should_reach_the_covered_scene_only_through_the_covering_scene() throws IOException {
        SceneSwitcher<List<String>, List<String>, RecordingScene> switcher = createSwitcher();
        RecordingScene game = new RecordingScene("game", false);
        RecordingScene loading = new RecordingScene("loading", false);
        InputEvent press = InputEvent.createButtonPressed(PointerButton.LEFT, 0, POINTER_X, POINTER_Y, false);

        switcher.start(game);
        loading.setInputSwitcher(switcher);
        switcher.cover(loading);

        Assertions.assertTrue(switcher.handleInput(press));

        switcher.uncover();

        Assertions.assertTrue(switcher.handleInput(press));
        Assertions.assertEquals(List.of("open game", "switched - game", "open loading", "switched game loading", "input loading BUTTON_PRESSED",
                                        "input game BUTTON_PRESSED", "close loading", "switched loading game", "input game BUTTON_PRESSED"), EVENTS);
    }

    @Test
    void close_should_close_the_covering_the_covered_and_the_retained_scene() throws IOException {
        PointerCapture capture = new PointerCapture();
        SceneSwitcher<List<String>, List<String>, RecordingScene> switcher = createSwitcher(capture);
        RecordingScene title = new RecordingScene("title", false);
        RecordingScene game = new RecordingScene("game", false);

        switcher.setRetainedScene(title);
        switcher.start(title);
        switcher.switchTo(game);
        switcher.cover(new RecordingScene("loading", false));
        capture.begin(new RecordingDrag());
        switcher.close();

        Assertions.assertNull(switcher.findScene());
        Assertions.assertNull(switcher.findCoveredScene());
        Assertions.assertEquals(List.of("open title", "switched - title", "open game", "switched title game", "open loading", "switched game loading",
                                        "drag cancel", "close loading", "close game", "close title"), EVENTS);
    }
}
