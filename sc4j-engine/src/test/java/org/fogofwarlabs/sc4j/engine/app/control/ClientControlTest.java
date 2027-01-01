package org.fogofwarlabs.sc4j.engine.app.control;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.app.ClientLaunchScenario;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.game.tick.StalledTickException;
import org.fogofwarlabs.sc4j.engine.game.tick.TickRunner;
import org.fogofwarlabs.sc4j.engine.mod.LaunchRequest;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PictureCodecs;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PixelStorage;
import org.fogofwarlabs.sc4j.engine.script.inspector.DevToolsClientScenario;
import org.fogofwarlabs.sc4j.engine.session.SimulationControl;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Tests the control of a client over its port: holding, advancing and resuming a game, its saved states, the time limit of a tick, the state hash, the event of its
 * end, the client time and the pictures.
 */
final class ClientControlTest {
    private static final int TICKS = 5;
    private static final int MANY_TICKS = 100_000;
    private static final int IDLE_FRAMES = 20;
    private static final int LOADING_FRAMES = 7;

    private static final int FIRST_SELECTION = 1;
    private static final int SECOND_SELECTION = 2;

    private static final int STALLED_TICK = 3;
    private static final long TICK_TIME_LIMIT = 40L;

    private static final int SERVER_ERROR = -32000;
    private static final int METHOD_NOT_FOUND = -32601;
    private static final int INVALID_PARAMETERS = -32602;

    /**
     * Opens a game scene and then fails to open. It closes the game scene before the failure if {@code closing} is set.
     */
    private static final class BrokenScene extends ControlledClientScenario.RecordingScene {
        private final @NotNull ControlledClientScenario.GameScene game;
        private final boolean closing;

        private BrokenScene(@NotNull ControlledClientScenario.GameScene game, boolean closing) {
            this.game    = game;
            this.closing = closing;
        }

        @Override
        public void open(@NotNull SceneClient context) throws IOException {
            this.game.open(context);

            if (this.closing) {
                this.game.close();
            }

            throw Exceptions.newIOException("no picture");
        }
    }

    /**
     * Runs a game and returns its state hash after two advances.
     */
    private static long runGame(@NotNull Path storage, int idleFrames, int loadingFrames) throws IOException, ModException, InterruptedException {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            ControlledClientScenario.GameScene game = scenario.createGameScene();

            scenario.start(new ControlledClientScenario.RecordingScene());
            scenario.runFrames(loadingFrames);
            scenario.getClient().getScenes().switchTo(game);

            scenario.advance(TICKS);
            scenario.runFrames(idleFrames);
            scenario.advance(TICKS);

            return game.getGame().computeStateHash();
        }
    }

    /**
     * Runs the first tick after a number of loading frames and returns its client time.
     */
    private static long findFirstTickTime(@NotNull Path storage, int loadingFrames) throws IOException, ModException, InterruptedException {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            ControlledClientScenario.GameScene game = scenario.createGameScene();

            scenario.start(new ControlledClientScenario.RecordingScene());
            scenario.runFrames(loadingFrames);
            scenario.getClient().getScenes().switchTo(game);
            scenario.advance(1);

            return game.getTickTimes().getFirst();
        }
    }

    @Test
    void the_game_goes_back_to_a_saved_state_any_number_of_times(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            ControlledClientScenario.GameScene scene = scenario.startGame();

            scene.select(FIRST_SELECTION);
            scenario.advance(TICKS);

            Map<String, Object> saved = scenario.call("Game.saveState");
            Map<String, Object> savedHashes = scenario.call("Game.getStateHash");
            Map<String, Object> parameters = Map.of("id", saved.get("id"));

            Assertions.assertEquals((long) TICKS, saved.get("tick"));

            scenario.advance(TICKS);

            Map<String, Object> laterHashes = scenario.call("Game.getStateHash");

            for (int count = 0; count < 2; count++) {
                scene.select(SECOND_SELECTION);

                Assertions.assertEquals(Map.of("tick", (long) TICKS), scenario.getProgram().call("Game.loadState", parameters));
                Assertions.assertEquals(savedHashes, scenario.call("Game.getStateHash"));

                scenario.advance(TICKS);

                Assertions.assertEquals(laterHashes, scenario.call("Game.getStateHash"));
            }

            scenario.getProgram().call("Game.freeState", parameters);

            for (String method : List.of("Game.loadState", "Game.freeState")) {
                Assertions.assertEquals("The saved state 1 was freed or its game was left.", scenario.callFailing(method, parameters).get("message"));
                Assertions.assertEquals("There is no saved state 9.", scenario.callFailing(method, Map.of("id", 9)).get("message"));
                Assertions.assertTrue(String.valueOf(scenario.callFailing(method, Map.of()).get("message")).contains("id"));
            }
        }
    }

    @Test
    void a_state_is_saved_and_loaded_only_in_its_held_game(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            scenario.start(new ControlledClientScenario.RecordingScene());

            Assertions.assertEquals("No game is shown.", scenario.callFailing("Game.saveState", Map.of()).get("message"));

            scenario.getClient().getScenes().switchTo(scenario.createGameScene());
            scenario.runFrame();

            Map<String, Object> parameters = Map.of("id", scenario.call("Game.saveState").get("id"));

            scenario.call("Game.resume");

            Assertions.assertEquals("The game is not held.", scenario.callFailing("Game.saveState", Map.of()).get("message"));
            Assertions.assertEquals("The game is not held.", scenario.callFailing("Game.loadState", parameters).get("message"));

            ControlledClientScenario.GameScene next = scenario.createGameScene();

            scenario.call("Game.hold");
            scenario.getClient().getScenes().switchTo(next);
            scenario.runFrame();

            Assertions.assertEquals("The saved state 1 was freed or its game was left.",
                                    scenario.callFailing("Game.loadState", parameters).get("message"));
            Assertions.assertEquals(2L, scenario.call("Game.saveState").get("id"));

            next.decide();
            scenario.runFrame();

            Assertions.assertEquals("The game ended.", scenario.callFailing("Game.loadState", Map.of("id", 2)).get("message"));
        }
    }

    @Test
    void a_controlled_game_starts_held_and_runs_the_requested_ticks(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            ControlledClientScenario.GameScene scene = scenario.startGame();

            scenario.runFrames(IDLE_FRAMES);

            Map<String, Object> state = scenario.call("Game.getState");

            Assertions.assertEquals("held", state.get("state"));
            Assertions.assertEquals("local", state.get("kind"));
            Assertions.assertEquals("scenes", state.get("modId"));
            Assertions.assertEquals(0L, state.get("tick"));
            Assertions.assertEquals(Map.of("ticksRun", (long) TICKS, "tick", (long) TICKS, "stoppedBy", "ticks"), scenario.advance(TICKS));

            scenario.runFrames(IDLE_FRAMES);

            Assertions.assertEquals(TICKS, scene.getTickTimes().size());
            Assertions.assertEquals("held", scenario.call("Game.getState").get("state"));
        }
    }

    @Test
    void an_advance_during_the_load_starts_with_the_game(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            scenario.start(new ControlledClientScenario.RecordingScene());

            long advance = scenario.getProgram().post("Game.advance", Map.of("ticks", TICKS));

            for (int frame = 0; frame < LOADING_FRAMES; frame++) {
                Assertions.assertFalse(scenario.getProgram().isAnswered(advance));
            }

            Assertions.assertEquals("loading", scenario.call("Game.getState").get("state"));

            scenario.getClient().getScenes().switchTo(scenario.createGameScene());

            Map<String, Object> result = DevToolsClientScenario.asObject(scenario.getProgram().awaitAnswer(advance).get("result"));

            Assertions.assertEquals((long) TICKS, result.get("tick"));
            Assertions.assertEquals("ticks", result.get("stoppedBy"));
        }
    }

    @Test
    void hold_cancels_an_advance_and_resume_runs_the_game_in_host_time(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            ControlledClientScenario.GameScene scene = scenario.startGame();
            long advance = scenario.getProgram().post("Game.advance", Map.of("ticks", MANY_TICKS));

            scenario.runUntil(() -> scene.getTickTimes().size() >= TICKS);

            Assertions.assertEquals("Another advance is not done yet.", scenario.callFailing("Game.advance", Map.of("ticks", 1)).get("message"));
            Assertions.assertEquals("running", scenario.call("Game.getState").get("state"));

            long heldTick = (Long) scenario.call("Game.hold").get("tick");
            Map<String, Object> result = DevToolsClientScenario.asObject(scenario.getProgram().awaitAnswer(advance).get("result"));

            Assertions.assertEquals("cancelled", result.get("stoppedBy"));
            Assertions.assertEquals(heldTick, result.get("tick"));

            scenario.call("Game.resume");

            long started = scenario.getHostTime();
            int ticksBefore = scene.getTickTimes().size();

            scenario.runFrames(IDLE_FRAMES);

            long expected = (scenario.getHostTime() - started) / ControlledClientScenario.TICK_MILLIS;

            Assertions.assertEquals(expected, scene.getTickTimes().size() - ticksBefore, 1, "the ticks follow the host time");
            Assertions.assertEquals("The game is not held.", scenario.callFailing("Game.advance", Map.of("ticks", 1)).get("message"));
        }
    }

    @Test
    void the_end_of_the_game_sends_an_event_before_the_answer_of_the_advance(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            ControlledClientScenario.GameScene scene = scenario.startGame();

            scenario.advance(TICKS);
            scene.decide();

            Map<String, Object> result = scenario.advance(MANY_TICKS);
            int framesAtAnswer = scene.getTimes().size();
            Map<String, Object> end = scenario.getProgram().awaitEvent("Game.ended");

            Assertions.assertEquals(framesAtAnswer, scene.getTimes().size(), "the event came before the answer");
            Assertions.assertEquals("ended", result.get("stoppedBy"));
            Assertions.assertEquals("outcome", end.get("reason"));
            Assertions.assertEquals(result.get("tick"), end.get("tick"));
            Assertions.assertEquals(end, result.get("end"));

            Map<String, Object> state = scenario.call("Game.getState");

            Assertions.assertEquals("ended", state.get("state"));
            Assertions.assertEquals(end, state.get("end"));

            Map<String, Object> resultAfterEnd = scenario.advance(1);

            Assertions.assertEquals(0L, resultAfterEnd.get("ticksRun"));
            Assertions.assertEquals(end, resultAfterEnd.get("end"));
        }
    }

    @Test
    void a_tick_that_exceeds_its_time_limit_ends_the_game_as_stalled(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            ControlledClientScenario.GameScene scene = scenario.createGameScene(game -> {
                TickRunner runner = game.getTickRunner();

                while (runner.getRunningTick() == STALLED_TICK) {
                    if (runner.isStopRequested()) {
                        throw StalledTickException.create(runner);
                    }

                    Thread.onSpinWait();
                }
            });

            scenario.start(scene);
            scenario.getProgram().call("Game.advance", Map.of("ticks", STALLED_TICK));

            Map<String, Object> result = scenario.getProgram().call("Game.advance", Map.of("ticks", MANY_TICKS, "tickTimeLimit", TICK_TIME_LIMIT));
            Map<String, Object> end = scenario.getProgram().awaitEvent("Game.ended");

            Assertions.assertEquals("ended", result.get("stoppedBy"));
            Assertions.assertEquals(end, result.get("end"));
            Assertions.assertEquals("stalled", end.get("reason"));
            Assertions.assertEquals((long) STALLED_TICK, end.get("tick"));
            Assertions.assertEquals(Map.of("millis", TICK_TIME_LIMIT), end.get("details"));
            Assertions.assertEquals("ended", scenario.call("Game.getState").get("state"));
            Assertions.assertEquals(0, scenario.getProgram().countEvents("Game.stopIgnored"));
        }
    }

    @Test
    void a_tick_without_a_check_is_reported_once_and_continues(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            AtomicReference<DevToolsClientScenario> observer = new AtomicReference<>();
            List<Map<String, Object>> ignored = new ArrayList<>();
            ControlledClientScenario.GameScene scene = scenario.createGameScene(game -> {
                if (game.getTickRunner().getRunningTick() == STALLED_TICK) {
                    ignored.add(observer.get().awaitEvent("Game.stopIgnored"));
                }
            });

            scenario.start(scene);

            // The pump runs no frame within the tick that waits for the event.
            try (DevToolsClientScenario connected = DevToolsClientScenario.connect(URI.create(scenario.getControl().getSocketUrl()).getPort(), () -> {
                if (scene.getGame().getTickRunner().getRunningTick() == TickRunner.NO_RUNNING_TICK) {
                    scenario.runFrame();
                }
            })) {
                connected.call("Game.enable", Map.of());
                observer.set(connected);

                scenario.getProgram().call("Game.advance", Map.of("ticks", STALLED_TICK));
                scenario.getProgram().call("Game.advance", Map.of("ticks", 1, "tickTimeLimit", TICK_TIME_LIMIT));

                Map<String, Object> result = scenario.getProgram().call("Game.advance", Map.of("ticks", 1));

                Assertions.assertEquals("ticks", result.get("stoppedBy"));
                Assertions.assertEquals(STALLED_TICK + 2L, result.get("tick"));
                Assertions.assertEquals(1, ignored.size());
                Assertions.assertEquals(1, scenario.getProgram().countEvents("Game.stopIgnored"));
                Assertions.assertEquals((long) STALLED_TICK, ignored.getFirst().get("tick"));
                Assertions.assertTrue((Long) ignored.getFirst().get("millis") >= 2 * TICK_TIME_LIMIT, ignored::toString);
            }
        }
    }

    @Test
    void the_time_limit_of_a_tick_does_not_change_the_game(@TempDir @NotNull Path storage) throws Exception {
        Map<String, Object> unlimited = new HashMap<>(Map.of("ticks", TICKS));

        unlimited.put("tickTimeLimit", null);

        Set<Object> hashes = new HashSet<>();

        for (Map<String, Object> parameters : List.of(Map.<String, Object>of("ticks", TICKS), unlimited,
                                                      Map.<String, Object>of("ticks", TICKS, "tickTimeLimit", 60_000.5))) {
            try (ControlledClientScenario scenario = new ControlledClientScenario(storage.resolve(String.valueOf(hashes.size())))) {
                scenario.startGame();

                Assertions.assertEquals("ticks", scenario.getProgram().call("Game.advance", parameters).get("stoppedBy"));

                hashes.add(scenario.call("Game.getStateHash").get("stateHash"));

                Assertions.assertEquals(1, hashes.size());
            }
        }
    }

    @Test
    void an_invalid_time_limit_of_a_tick_is_an_error(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            scenario.startGame();

            for (Object invalid : List.of(0, -1, "10")) {
                Map<String, Object> error = scenario.callFailing("Game.advance", Map.of("ticks", 1, "tickTimeLimit", invalid));

                Assertions.assertEquals((long) INVALID_PARAMETERS, error.get("code"));
            }

            Assertions.assertEquals(0L, scenario.call("Game.getState").get("tick"));
        }
    }

    @Test
    void a_scene_that_fails_to_open_ends_with_an_error(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            scenario.start(new ControlledClientScenario.RecordingScene());

            long advance = scenario.getProgram().post("Game.advance", Map.of("ticks", TICKS));

            Assertions.assertFalse(scenario.getProgram().isAnswered(advance));

            scenario.getClient().getScenes().switchTo(new ControlledClientScenario.RecordingScene() {
                @Override
                public void open(@NotNull SceneClient context) throws IOException {
                    throw Exceptions.newIOException("no map");
                }
            });

            Map<String, Object> result = DevToolsClientScenario.asObject(scenario.getProgram().awaitAnswer(advance).get("result"));
            Map<String, Object> end = scenario.getProgram().awaitEvent("Game.ended");

            Assertions.assertEquals("ended", result.get("stoppedBy"));
            Assertions.assertEquals("error", end.get("reason"));
            Assertions.assertEquals("no map", end.get("message"));
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void a_scene_that_fails_after_it_showed_its_game_ends_once_with_an_error(boolean closing, @TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            ControlledClientScenario.RecordingScene menu = new ControlledClientScenario.RecordingScene();
            ControlledClientScenario.GameScene game = scenario.createGameScene();

            scenario.start(menu);

            long advance = scenario.getProgram().post("Game.advance", Map.of("ticks", TICKS));

            // The program's requests are handled in order, so the advance is pending after the answer.
            scenario.call("Game.getState");
            scenario.getClient().getScenes().switchTo(new BrokenScene(game, closing));

            Map<String, Object> result = DevToolsClientScenario.asObject(scenario.getProgram().awaitAnswer(advance).get("result"));

            Assertions.assertEquals("ended", result.get("stoppedBy"));
            Assertions.assertEquals("ended", scenario.call("Game.getState").get("state"));
            Assertions.assertEquals(1, scenario.getProgram().countEvents("Game.ended"));

            Map<String, Object> end = scenario.getProgram().awaitEvent("Game.ended");

            Assertions.assertEquals("error", end.get("reason"));
            Assertions.assertEquals("no picture", end.get("message"));
            Assertions.assertSame(menu, scenario.getClient().getScenes().findScene());
            Assertions.assertFalse(scenario.getClient().isTimeHeld(), "the client time follows the host time after the scene failed");

            if (!closing) {
                game.close();
            }
        }
    }

    @Test
    void a_scene_that_fails_to_open_does_not_change_the_shown_game(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            scenario.startGame();
            scenario.advance(TICKS);
            scenario.getClient().getScenes().switchTo(new ControlledClientScenario.RecordingScene() {
                @Override
                public void open(@NotNull SceneClient context) throws IOException {
                    throw Exceptions.newIOException("no map");
                }
            });

            Assertions.assertEquals("held", scenario.call("Game.getState").get("state"));
            Assertions.assertEquals(2L * TICKS, scenario.advance(TICKS).get("tick"));
            Assertions.assertEquals(0, scenario.getProgram().countEvents("Game.ended"));
        }
    }

    @Test
    void a_key_pressed_by_a_request_of_a_closed_connection_is_released(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            ControlledClientScenario.GameScene scene = scenario.startGame();

            scenario.getProgram().post("Input.dispatchKeyEvent", Map.of("type", "keyDown", "code", "KeyQ"));
            scenario.getProgram().close();

            // No frame runs until the connection is closed, so the request is handled after the connection closed.
            scenario.awaitDisconnected();
            scenario.runUntil(() -> scene.getEvents().size() >= 2);

            Assertions.assertEquals(List.of(InputEvent.Type.KEY_PRESSED, InputEvent.Type.KEY_RELEASED),
                                    scene.getEvents().stream().map(InputEvent::getType).toList());
            Assertions.assertFalse(scenario.getClient().isKeyDown(Key.Q));
        }
    }

    @Test
    void a_closed_connection_stops_its_advance_and_the_game_stays_held(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            scenario.startGame();
            scenario.getProgram().post("Game.advance", Map.of("ticks", MANY_TICKS));
            scenario.getProgram().call("Input.dispatchKeyEvent", Map.of("type", "keyDown", "code", "KeyQ"));

            Assertions.assertTrue(scenario.getClient().isKeyDown(Key.Q));

            scenario.getProgram().close();

            SimulationControl control = scenario.getControl().getSimulationControl();

            scenario.runUntil(() -> control.getState() != SimulationControl.State.ADVANCING && !scenario.getClient().isKeyDown(Key.Q));

            Assertions.assertEquals(SimulationControl.State.HELD, control.getState());
            Assertions.assertFalse(scenario.getClient().isQuitRequested(), "a closed connection does not quit the client");

            try (DevToolsClientScenario second = scenario.connect()) {
                Assertions.assertEquals("held", second.call("Game.getState", Map.of()).get("state"));
            }
        }
    }

    @Test
    void a_time_limit_stops_between_ticks(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            scenario.startGame();

            Map<String, Object> result = scenario.getProgram().call("Game.advance", Map.of("ticks", MANY_TICKS, "timeLimit", 200));

            Assertions.assertEquals("timeLimit", result.get("stoppedBy"));
            Assertions.assertTrue((Long) result.get("ticksRun") > 0);
            Assertions.assertEquals(result.get("tick"), scenario.call("Game.getState").get("tick"));
        }
    }

    @Test
    void a_picture_during_an_advance_shows_the_frame_after_the_last_tick(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            scenario.startGame();

            long advance = scenario.getProgram().post("Game.advance", Map.of("ticks", TICKS));
            Map<String, Object> picture = scenario.call("Page.captureScreenshot");
            byte[] data = Base64.getDecoder().decode((String) picture.get("data"));
            PixelStorage pixels = PictureCodecs.STANDARD.read(data);

            scenario.getProgram().awaitAnswer(advance);

            Assertions.assertEquals((long) TICKS, picture.get("tick"));
            Assertions.assertEquals((long) ClientLaunchScenario.WIDTH, picture.get("width"));
            Assertions.assertEquals((long) ClientLaunchScenario.HEIGHT, picture.get("height"));
            Assertions.assertEquals(ClientLaunchScenario.WIDTH, pixels.getWidth());
            Assertions.assertEquals(ClientLaunchScenario.HEIGHT, pixels.getHeight());

            scenario.setMinimized(true);

            Assertions.assertEquals("The window is minimized.", scenario.callFailing("Page.captureScreenshot", Map.of()).get("message"));
            Assertions.assertEquals((long) INVALID_PARAMETERS, scenario.callFailing("Page.captureScreenshot", Map.of("format", "jpeg")).get("code"));
        }
    }

    @Test
    void wrong_requests_are_errors_before_a_tick_runs(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            ControlledClientScenario.GameScene scene = scenario.startGame();

            Assertions.assertEquals((long) INVALID_PARAMETERS, scenario.callFailing("Game.advance", Map.of()).get("code"));
            Assertions.assertEquals((long) INVALID_PARAMETERS, scenario.callFailing("Game.advance", Map.of("ticks", 1, "timeLimit", 0)).get("code"));
            Assertions.assertEquals((long) METHOD_NOT_FOUND, scenario.callFailing("Game.restart", Map.of()).get("code"));
            Assertions.assertTrue(scene.getTickTimes().isEmpty());
        }
    }

    @Test
    void a_client_without_the_script_runtime_keeps_its_domains(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            scenario.startGame();

            Map<String, Object> error = scenario.callFailing("Game.advance", Map.of("ticks", TICKS, "until", "true"));

            Assertions.assertEquals((long) SERVER_ERROR, error.get("code"));
            Assertions.assertEquals("No script machine is attached.", error.get("message"));
            Assertions.assertEquals((long) TICKS, scenario.advance(TICKS).get("tick"));

            scenario.getControl().sendScriptEvent("event", 1);

            Assertions.assertThrows(IllegalStateException.class, () -> scenario.getControl().addConsoleApi(definition -> {
            }));
        }
    }

    @Test
    void quit_is_answered(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            scenario.startGame();

            long advance = scenario.getProgram().post("Game.advance", Map.of("ticks", MANY_TICKS));

            Assertions.assertEquals(Map.of(), scenario.call("Game.quit"));
            Assertions.assertTrue(scenario.getClient().isQuitRequested());

            Map<String, Object> result = DevToolsClientScenario.asObject(scenario.getProgram().awaitAnswer(advance).get("result"));

            Assertions.assertEquals("cancelled", result.get("stoppedBy"));
        }
    }

    @Test
    void a_client_without_a_control_port_has_no_control(@TempDir @NotNull Path storage) throws IOException, ModException {
        ImageCanvas canvas = new ImageCanvas(ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);

        try (ModHost host = ClientLaunchScenario.openHost(storage, List.of());
             SceneClient client = ClientLaunchScenario.createClient(host, canvas)) {
            Assertions.assertNull(client.findControl());
            Assertions.assertFalse(client.isTimeHeld());
        }
    }

    @Test
    void a_port_in_use_fails_the_start_with_its_number(@TempDir @NotNull Path storage) throws IOException, ModException {
        ImageCanvas canvas = new ImageCanvas(ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);

        try (ServerSocket taken = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
             ModHost host = ClientLaunchScenario.openHost(storage, List.of());
             SceneClient client = ClientLaunchScenario.createClient(host, new LaunchRequest.Builder().setControlPort(taken.getLocalPort()).build(),
                                                                    canvas)) {
            IOException failure = Assertions.assertThrows(IOException.class, () -> client.start(started -> {
                throw Exceptions.newIllegalStateException("the factory is called although the port is in use");
            }));

            Assertions.assertTrue(failure.getMessage().contains("control port " + taken.getLocalPort()), failure::getMessage);
        }
    }

    @Test
    void a_first_scene_with_a_game_is_held_before_the_first_tick(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            ControlledClientScenario.GameScene scene = scenario.createGameScene();

            scenario.start(scene);
            scenario.runFrames(IDLE_FRAMES);

            Assertions.assertTrue(scene.getTickTimes().isEmpty());
            Assertions.assertEquals(1, scene.getTimes().stream().distinct().count(), "the client time does not change");
        }
    }

    @Test
    void an_advance_draws_only_its_last_frame(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            ControlledClientScenario.GameScene scene = scenario.startGame();

            scenario.runFrame();

            long advance = scenario.getProgram().post("Game.advance", Map.of("ticks", TICKS));
            SimulationControl control = scenario.getControl().getSimulationControl();

            scenario.runUntil(() -> control.getState() == SimulationControl.State.ADVANCING);

            int before = scene.getDrawnFrames();

            scenario.runUntil(() -> control.getState() == SimulationControl.State.HELD);

            Assertions.assertEquals(1, scene.getDrawnFrames() - before);
            Assertions.assertNull(scenario.getProgram().awaitAnswer(advance).get("error"));
        }
    }

    @Test
    void an_advance_ends_without_a_drawn_frame_in_a_minimized_window(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            ControlledClientScenario.GameScene scene = scenario.startGame();

            scenario.setMinimized(true);

            int before = scene.getDrawnFrames();

            Assertions.assertEquals((long) TICKS, scenario.advance(TICKS).get("tick"));
            Assertions.assertEquals(before, scene.getDrawnFrames());
        }
    }

    @Test
    void the_client_time_follows_the_host_time_while_no_game_is_shown(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            ControlledClientScenario.RecordingScene menu = new ControlledClientScenario.RecordingScene();
            ControlledClientScenario.RecordingScene next = new ControlledClientScenario.RecordingScene();

            scenario.start(menu);
            scenario.runFrames(IDLE_FRAMES);

            Assertions.assertEquals(scenario.getHostTime(), menu.getTimes().getLast());

            scenario.getClient().getScenes().switchTo(scenario.createGameScene());
            scenario.advance(TICKS);
            scenario.getClient().getScenes().switchTo(next);
            scenario.runFrames(IDLE_FRAMES);

            long elapsed = next.getTimes().getLast() - next.getTimes().getFirst();

            Assertions.assertEquals((IDLE_FRAMES - 1) * ControlledClientScenario.FRAME_MILLIS, elapsed,
                                    "the client time follows the host time after the game is left");
            Assertions.assertEquals("loading", scenario.call("Game.getState").get("state"));
        }
    }

    @Test
    void the_updates_of_a_held_game_scene_have_no_elapsed_time(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            ControlledClientScenario.GameScene scene = scenario.createGameScene();

            scenario.start(new ControlledClientScenario.RecordingScene());
            scenario.runFrames(LOADING_FRAMES);
            scenario.getClient().getScenes().switchTo(scene);
            scenario.runFrames(IDLE_FRAMES);

            Assertions.assertTrue(scene.getElapsedTimes().stream().allMatch(elapsed -> elapsed == 0), () -> scene.getElapsedTimes().toString());
        }
    }

    @Test
    void the_first_tick_has_the_same_time_after_any_number_of_loading_frames(@TempDir @NotNull Path storage) throws Exception {
        Assertions.assertEquals(findFirstTickTime(storage.resolve("short"), 0), findFirstTickTime(storage.resolve("long"), LOADING_FRAMES));
    }

    @Test
    void the_same_advances_give_the_same_state_hash(@TempDir @NotNull Path storage) throws Exception {
        Assertions.assertEquals(runGame(storage.resolve("first"), 0, 0), runGame(storage.resolve("second"), IDLE_FRAMES, LOADING_FRAMES));
    }

    @Test
    void get_state_hash_returns_the_hashes_of_the_shown_game(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            ControlledClientScenario.GameScene scene = scenario.createGameScene();

            scenario.start(new ControlledClientScenario.RecordingScene());

            Assertions.assertEquals("No game is shown.", scenario.callFailing("Game.getStateHash", Map.of()).get("message"));

            scenario.getClient().getScenes().switchTo(scene);
            scenario.advance(TICKS);

            String hash = HexFormat.of().toHexDigits(scene.getGame().computeStateHash());
            String sharedHash = HexFormat.of().toHexDigits(scene.getGame().computeSharedStateHash());

            Assertions.assertEquals(Map.of("tick", (long) TICKS, "stateHash", hash, "sharedStateHash", sharedHash),
                                    scenario.call("Game.getStateHash"));
        }
    }

    @Test
    void two_clients_with_different_selections_return_the_same_shared_state_hash(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario first = new ControlledClientScenario(storage.resolve("first"));
             ControlledClientScenario second = new ControlledClientScenario(storage.resolve("second"))) {
            first.startGame().select(FIRST_SELECTION);
            second.startGame().select(SECOND_SELECTION);
            first.advance(TICKS);
            second.advance(TICKS);

            Map<String, Object> firstHashes = first.call("Game.getStateHash");
            Map<String, Object> secondHashes = second.call("Game.getStateHash");

            Assertions.assertNotEquals(firstHashes.get("stateHash"), secondHashes.get("stateHash"));
            Assertions.assertEquals(firstHashes.get("sharedStateHash"), secondHashes.get("sharedStateHash"));
        }
    }

    @Test
    void the_client_time_is_current_after_a_game_is_shown_within_an_update(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            ControlledClientScenario.GameScene game = scenario.createGameScene();
            List<Long> times = new ArrayList<>();

            scenario.start(new ControlledClientScenario.RecordingScene() {
                @Override
                public void update(long time) {
                    SceneClient client = scenario.getClient();

                    if (times.isEmpty()) {
                        game.open(client);
                        times.addAll(List.of(time, client.getTime()));
                    }
                }
            });
            scenario.runFrame();

            Assertions.assertTrue(times.getLast() > times.getFirst(), times::toString);
            Assertions.assertEquals(times.getLast(), scenario.getClient().getTime());

            game.close();
        }
    }
}
