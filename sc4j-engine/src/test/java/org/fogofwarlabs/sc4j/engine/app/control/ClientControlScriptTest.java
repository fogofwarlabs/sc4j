package org.fogofwarlabs.sc4j.engine.app.control;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.KeyModifier;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.tick.StalledTickException;
import org.fogofwarlabs.sc4j.engine.game.tick.TickRunner;
import org.fogofwarlabs.sc4j.engine.lockstep.*;
import org.fogofwarlabs.sc4j.engine.rules.StandardCommands;
import org.fogofwarlabs.sc4j.engine.script.RequiresWasmtime;
import org.fogofwarlabs.sc4j.engine.script.inspector.DevToolsClientScenario;
import org.fogofwarlabs.sc4j.engine.session.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.*;

/**
 * Tests the object {@code control} of the script code of a controlled client on the script runtime.
 */
@RequiresWasmtime
final class ClientControlScriptTest {
    private static final int STOP_TICK = 7;
    private static final int EVENT_TICK = 3;

    /**
     * Shows a network game with one participant and reports a desync and a departure in the update of its tick {@value #EVENT_TICK}.
     */
    private static final class NetworkScene extends ControlledClientScenario.RecordingScene {
        private final @NotNull Game game;
        private final @NotNull SimulationPacer pacer;
        private final @NotNull NetworkEvents events;

        private @Nullable GameSession session;

        private NetworkScene(@NotNull Game game) {
            this.game   = game;
            this.pacer  = new SimulationPacer(game.getDefinition().getTickRate());
            this.events = new NetworkEvents();

            this.session = null;
        }

        @Override
        public void open(@NotNull SceneClient context) {
            LockstepPeer local = new LockstepPeer(0);
            CommandRegistry<CommandType<?>> commands = new StandardCommands.Builder().build().getRegistry();
            SessionRoster roster = SessionRoster.of(List.of(local), List.of(this.game.getPlayer(0)), local);
            LockstepSession lockstep = new LockstepSession(this.game, new InMemoryLockstepNetwork(List.of(local)).getTransport(local), commands,
                                                           roster, new TurnSchedule(1, 1), this.events);
            GameSession opened = SessionFactory.createNetwork(context.getWork(), lockstep, commands, null);

            this.session = opened;

            context.getStage().show(opened, this.pacer);
        }

        @Override
        public void update(long time) {
            LockstepPeer other = new LockstepPeer(1);

            this.pacer.update(0, Objects.requireNonNull(this.session)::runTick);

            if (this.game.getClock().getTick() == EVENT_TICK && this.events.getDesyncCount() == 0) {
                this.events.onDesynced(SyncMismatch.ofUnreadableValue(other, "no value"), EVENT_TICK, 1);
                this.events.onDeparted(new PeerDeparture(other, DepartureKind.LEFT, DepartureReason.LEAVE), EVENT_TICK);
            }
        }

        @Override
        public void close() {
            GameSession opened = this.session;

            if (opened != null) {
                opened.close();
            }

            this.game.close();
        }
    }

    /**
     * Evaluates an async function and returns the awaited result.
     */
    private static @NotNull Map<String, Object> run(@NotNull ControlledClientScenario scenario, @NotNull String body) {
        Map<String, Object> parameters = new LinkedHashMap<>();

        parameters.put("expression", "(async () => {" + body + "\n})()");
        parameters.put("awaitPromise", true);
        parameters.put("returnByValue", true);

        return scenario.getProgram().call("Runtime.evaluate", parameters);
    }

    /**
     * Evaluates an async function and returns its resolved value. Fails if the evaluation has an exception.
     */
    private static @Nullable Object runValue(@NotNull ControlledClientScenario scenario, @NotNull String body) {
        Map<String, Object> result = run(scenario, body);

        Assertions.assertNull(result.get("exceptionDetails"), result::toString);

        return DevToolsClientScenario.asObject(result.get("result")).get("value");
    }

    @Test
    void a_script_advances_presses_and_takes_a_picture_while_it_awaits(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            ControlledClientScenario.GameScene scene = scenario.startGame();
            Object value = runValue(scenario, """
                                              const first = await control.advance(5);
                                              await control.press("Q", {modifiers: ["shift"], ticks: 3});
                                              await control.click(30, 40, {button: "right"});
                                              await control.screenshot("after");
                                              return [first.ticksRun, first.stoppedBy, (await control.advance(1)).tick];
                                              """);
            Map<String, Object> picture = scenario.getProgram().awaitEvent("Page.screenshotTaken");
            List<InputEvent> events = scene.getEvents();

            Assertions.assertEquals(List.of(5L, "ticks", 11L), value);
            Assertions.assertEquals("after", picture.get("name"));
            Assertions.assertEquals(10L, picture.get("tick"));
            Assertions.assertEquals(List.of(InputEvent.Type.KEY_PRESSED, InputEvent.Type.CHARACTER_TYPED, InputEvent.Type.KEY_RELEASED,
                                            InputEvent.Type.POINTER_MOVED, InputEvent.Type.BUTTON_PRESSED, InputEvent.Type.BUTTON_RELEASED),
                                    events.stream().map(InputEvent::getType).toList());
            Assertions.assertEquals(Key.Q, events.getFirst().getKey());
            Assertions.assertEquals('Q', events.get(1).getCodePoint());
        }
    }

    @Test
    void a_condition_of_a_request_and_of_a_script_stop_at_the_same_tick(@TempDir @NotNull Path storage) throws Exception {
        String condition = "ticks >= " + STOP_TICK;

        try (ControlledClientScenario scenario = new ControlledClientScenario(storage.resolve("request"))) {
            scenario.startGame();
            scenario.getProgram().evaluateValue("var ticks = 0; control.on('tick', tick => { ticks = tick; }); 0");

            Map<String, Object> result = scenario.getProgram().call("Game.advance", Map.of("ticks", 100, "until", condition));

            Assertions.assertEquals("until", result.get("stoppedBy"));
            Assertions.assertEquals((long) STOP_TICK, result.get("tick"));
        }

        try (ControlledClientScenario scenario = new ControlledClientScenario(storage.resolve("script"))) {
            scenario.startGame();

            Assertions.assertEquals(List.of("until", (long) STOP_TICK), runValue(scenario, """
                                                                                           let ticks = 0;
                                                                                           control.on("tick", tick => { ticks = tick; });
                                                                                           const result = await control.advance(100, () => %s);
                                                                                           return [result.stoppedBy, result.tick];
                                                                                           """.formatted(condition)));
        }
    }

    @Test
    void a_condition_that_throws_fails_the_advance(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            scenario.startGame();

            Map<String, Object> result = scenario.getProgram().call("Game.advance", Map.of("ticks", 100, "until", "missing.name"));

            Assertions.assertEquals("error", result.get("stoppedBy"));
            Assertions.assertEquals(1L, result.get("ticksRun"));
            Assertions.assertNotNull(result.get("exceptionDetails"));
            Assertions.assertNotNull(run(scenario, "await control.advance(100, () => missing.name);").get("exceptionDetails"));
            Assertions.assertEquals(2L, scenario.call("Game.getState").get("tick"));
            Assertions.assertNotNull(scenario.callFailing("Game.advance", Map.of("ticks", 1, "until", "1 +")).get("message"));
            Assertions.assertEquals(2L, scenario.call("Game.getState").get("tick"), "a condition that does not compile runs no tick");
        }
    }

    @Test
    void a_refused_advance_keeps_no_condition(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            scenario.startGame();

            Object value = runValue(scenario, """
                                              const errors = [];
                                              for (const [ticks, options] of [[0, () => true], [1.5, () => true], [1, {until: () => true, timeLimit: 0}]]) {
                                                  await control.advance(ticks, options).catch(error => errors.push(error.name));
                                              }
                                              try {
                                                  globalThis["sc4j.testCondition"](1);
                                              } catch (error) {
                                                  errors.push(error.message);
                                              }
                                              return errors;
                                              """);

            Assertions.assertEquals(List.of("RangeError", "RangeError", "RangeError", "No condition has the id 1."), value);
        }
    }

    @Test
    void a_tick_listener_runs_after_every_tick(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            scenario.startGame();

            Assertions.assertEquals(List.of(1L, 2L, 3L), runValue(scenario, """
                                                                            const ticks = [];
                                                                            const stop = control.on("tick", tick => ticks.push(tick));
                                                                            await control.advance(3);
                                                                            stop();
                                                                            await control.advance(2);
                                                                            return ticks;
                                                                            """));
        }
    }

    @Test
    void the_listeners_of_desyncs_and_departures_run_before_the_condition_of_an_advance(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            scenario.start(new NetworkScene(scenario.createGameScene().getGame()));

            Object values = runValue(scenario, """
                                               const values = [];
                                               control.on("desynced", desync => values.push(desync));
                                               control.on("departed", departure => values.push(departure));
                                               const {ticksRun, stoppedBy} = await control.advance(100, () => values.length === 2);
                                               return [ticksRun, stoppedBy, control.getState().desyncCount, values[0].count, values[1].kind];
                                               """);

            Assertions.assertEquals(List.of((long) EVENT_TICK, "until", 1L, 1L, "left"), values);
        }
    }

    @Test
    void a_script_reads_the_state_and_the_state_hashes_of_the_shown_game(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            scenario.start(new ControlledClientScenario.RecordingScene());

            Assertions.assertEquals(List.of("loading", "No game is shown."), runValue(scenario, """
                                                                                                try {
                                                                                                    return control.getStateHash();
                                                                                                } catch (error) {
                                                                                                    return [control.getState().state, error.message];
                                                                                                }
                                                                                                """));

            scenario.getClient().getScenes().switchTo(scenario.createGameScene());
            scenario.advance(STOP_TICK);

            Map<String, Object> hashes = scenario.call("Game.getStateHash");
            Object value = runValue(scenario, """
                                              const state = control.getState();
                                              return [state.state, state.tick, control.getTick()];
                                              """);

            Assertions.assertEquals(List.of("held", (long) STOP_TICK, (long) STOP_TICK), value);
            Assertions.assertEquals(List.of(hashes.get("stateHash"), hashes.get("sharedStateHash")),
                                    runValue(scenario, "return [control.getStateHash(), control.getSharedStateHash()];"));
        }
    }

    @Test
    void a_script_tries_two_ways_from_a_saved_state(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            scenario.startGame();

            Object value = runValue(scenario, """
                                              await control.advance(5);
                                              const state = await control.saveState();
                                              const saved = control.getStateHash();
                                              await control.advance(5);
                                              const first = control.getStateHash();
                                              const {tick} = await control.loadState(state);
                                              const loaded = control.getStateHash();
                                              await control.advance(5);
                                              const second = control.getStateHash();
                                              await control.freeState(state);
                                              const freed = await control.loadState(state).catch(error => error.message);
                                              const invalid = await control.loadState({}).catch(error => error instanceof TypeError);
                                              return [state.tick, tick, saved === loaded, first === second, saved === first, freed, invalid];
                                              """);

            Assertions.assertEquals(List.of(5L, 5L, true, true, false, "The saved state 1 was freed or its game was left.", true), value);
        }
    }

    @Test
    void a_script_holds_and_resumes_the_game(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            scenario.startGame();

            Object value = runValue(scenario, """
                                              const values = [];
                                              await control.resume();
                                              values.push(control.getState().state);
                                              await control.advance(1).catch(error => values.push(error.message));
                                              await control.hold();
                                              values.push(control.getState().state);
                                              return values;
                                              """);

            Assertions.assertEquals(List.of("running", "The game is not held.", "held"), value);
        }
    }

    @Test
    void a_script_quits_the_client(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            scenario.startGame();
            runValue(scenario, "await control.quit();");

            Assertions.assertTrue(scenario.getClient().isQuitRequested());
        }
    }

    @Test
    void a_script_sends_single_input_events(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            ControlledClientScenario.RecordingScene scene = new ControlledClientScenario.RecordingScene();

            scenario.start(scene);
            runValue(scenario, """
                               await control.movePointer(10, 20);
                               await control.pressButton(30, 40, {modifiers: ["alt"]});
                               await control.releaseButton(50, 60);
                               await control.scroll(50, 60, 100, -200);
                               await control.pressKey("Shift");
                               await control.pressKey("KeyQ");
                               """);

            Assertions.assertTrue(scenario.getClient().isKeyDown(Key.Q));

            runValue(scenario, """
                               await control.releaseKey("KeyQ");
                               await control.releaseKey("ShiftLeft");
                               await control.typeText("a");
                               """);

            List<InputEvent> events = scene.getEvents();
            List<InputEvent.Type> types = events.stream().map(InputEvent::getType).filter(type -> type != InputEvent.Type.POINTER_MOVED).toList();
            InputEvent pressed = events.stream().filter(event -> event.getType() == InputEvent.Type.BUTTON_PRESSED).findFirst().orElseThrow();
            InputEvent scrolled = events.stream().filter(event -> event.getType() == InputEvent.Type.WHEEL_SCROLLED).findFirst().orElseThrow();

            Assertions.assertEquals(InputEvent.Type.POINTER_MOVED, events.getFirst().getType());
            Assertions.assertEquals(List.of(InputEvent.Type.BUTTON_PRESSED, InputEvent.Type.BUTTON_RELEASED, InputEvent.Type.WHEEL_SCROLLED,
                                            InputEvent.Type.KEY_PRESSED, InputEvent.Type.KEY_PRESSED, InputEvent.Type.CHARACTER_TYPED,
                                            InputEvent.Type.KEY_RELEASED, InputEvent.Type.KEY_RELEASED, InputEvent.Type.CHARACTER_TYPED), types);
            Assertions.assertEquals(PointerButton.LEFT, pressed.findButton());
            Assertions.assertEquals(KeyModifier.ALT.getMask(), pressed.getModifiers());
            Assertions.assertEquals(1, scrolled.getHorizontalOffset());
            Assertions.assertEquals(2, scrolled.getVerticalOffset());
        }
    }

    @Test
    void the_modifiers_of_a_key_event_have_the_names_of_the_declaration(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            ControlledClientScenario.RecordingScene scene = new ControlledClientScenario.RecordingScene();

            scenario.start(scene);
            runValue(scenario, """
                               for (const name of ["shift", "control", "alt", "meta", "capsLock", "numLock"]) {
                                   await control.pressKey("F1", {modifiers: [name]});
                                   await control.releaseKey("F1", {modifiers: [name]});
                               }
                               """);

            Assertions.assertEquals(Arrays.stream(KeyModifier.values()).map(KeyModifier::getMask).toList(),
                                    scene.getEvents().stream()
                                         .filter(event -> event.getType() == InputEvent.Type.KEY_PRESSED)
                                         .map(InputEvent::getModifiers)
                                         .toList());
        }
    }

    @Test
    void an_unknown_key_button_or_modifier_rejects_the_promise(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            ControlledClientScenario.GameScene scene = scenario.startGame();

            Assertions.assertEquals(4L, runValue(scenario, """
                                                           let errors = 0;
                                                           await control.press("KeyNone").catch(() => errors++);
                                                           await control.click(1, 1, {button: "none"}).catch(() => errors++);
                                                           await control.pressKey("Q", {modifiers: ["none"]}).catch(() => errors++);
                                                           await control.pressKey("Q", {modifiers: ["caps_lock"]}).catch(() => errors++);
                                                           return errors;
                                                           """));
            Assertions.assertTrue(scene.getEvents().isEmpty());
        }
    }

    @Test
    void a_press_returns_the_result_of_its_advance(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            ControlledClientScenario.GameScene scene = scenario.startGame();

            Assertions.assertEquals(List.of(3L, 3L, "ticks"), runValue(scenario, """
                                                                                 const result = await control.press("Q", {ticks: 3});
                                                                                 return [result.tick, result.ticksRun, result.stoppedBy];
                                                                                 """));

            Assertions.assertFalse(scenario.getClient().isKeyDown(Key.Q));

            SimulationControl control = scenario.getControl().getSimulationControl();

            scenario.getProgram().evaluateValue("var clicked; control.click(1, 1, {ticks: 1000000}).then(result => { clicked = result; }); 0");
            scenario.runUntil(() -> control.getState() == SimulationControl.State.ADVANCING);
            scene.decide();
            scenario.runUntil(() -> control.getState() == SimulationControl.State.ENDED);

            Assertions.assertEquals(List.of("ended", "outcome"), runValue(scenario, "return [clicked.stoppedBy, clicked.end.reason];"));
        }
    }

    @Test
    void a_press_whose_advance_is_cancelled_rejects_the_promise(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            scenario.startGame();

            Object value = runValue(scenario, """
                                              const press = control.press("Q", {ticks: 1000000}).catch(error => error.message);
                                              await control.hold();
                                              return await press;
                                              """);

            Assertions.assertEquals("The press was cancelled.", value);
            Assertions.assertFalse(scenario.getClient().isKeyDown(Key.Q));
        }
    }

    @Test
    void a_press_that_the_scene_fails_to_handle_releases_the_key(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            ControlledClientScenario.RecordingScene scene = new ControlledClientScenario.RecordingScene() {
                @Override
                public boolean handleInput(@NotNull InputEvent event) {
                    super.handleInput(event);

                    throw Exceptions.newIllegalStateException("The scene fails.");
                }
            };

            scenario.start(scene);

            Object message = runValue(scenario, "return await control.press(\"Q\").catch(error => error.message);");

            Assertions.assertTrue(String.valueOf(message).contains("The scene fails."), () -> "the promise is not rejected: " + message);
            Assertions.assertEquals(List.of(InputEvent.Type.KEY_PRESSED, InputEvent.Type.KEY_RELEASED),
                                    scene.getEvents().stream().map(InputEvent::getType).toList());
            Assertions.assertFalse(scenario.getClient().isKeyDown(Key.Q));
        }
    }

    @Test
    void a_script_sets_the_time_limit_of_a_tick(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            scenario.start(scenario.createGameScene(game -> {
                TickRunner runner = game.getTickRunner();

                while (runner.getRunningTick() == STOP_TICK) {
                    if (runner.isStopRequested()) {
                        throw StalledTickException.create(runner);
                    }

                    Thread.onSpinWait();
                }
            }));

            Object value = runValue(scenario, """
                                              const error = await control.advance(1, {tickTimeLimit: 0}).catch(thrown => thrown.name);
                                              const first = await control.advance(1, {tickTimeLimit: null});
                                              const {end} = await control.advance(100, {tickTimeLimit: 40});
                                              return [error, first.tick, end.reason, end.details.millis];
                                              """);

            Assertions.assertEquals(List.of("RangeError", 1L, "stalled", 40L), value);
        }
    }

    @Test
    void an_advance_of_a_script_stops_when_the_connection_closes(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            scenario.startGame();
            scenario.getProgram().evaluateValue("control.advance(1000000); 0");

            SimulationControl control = scenario.getControl().getSimulationControl();

            scenario.runUntil(() -> control.getState() == SimulationControl.State.ADVANCING);
            scenario.getProgram().close();
            scenario.runUntil(() -> control.getState() == SimulationControl.State.HELD);

            Assertions.assertFalse(scenario.getClient().isQuitRequested());
        }
    }

    @Test
    void functions_declared_before_a_game_remain_defined_after_its_end(@TempDir @NotNull Path storage) throws Exception {
        try (ControlledClientScenario scenario = new ControlledClientScenario(storage)) {
            scenario.start(new ControlledClientScenario.RecordingScene());
            scenario.getProgram().evaluateValue("""
                                                var ends = [];
                                                control.on("ended", end => ends.push(end.reason));
                                                async function play() { return (await control.advance(3)).tick; }
                                                0""");

            ControlledClientScenario.GameScene first = scenario.createGameScene();

            scenario.getClient().getScenes().switchTo(first);

            Assertions.assertEquals(3L, runValue(scenario, "return await play();"));

            first.decide();
            scenario.runFrame();
            scenario.getClient().getScenes().switchTo(scenario.createGameScene());
            scenario.runFrame();

            Assertions.assertEquals(3L, runValue(scenario, "return await play();"));
            Assertions.assertEquals(List.of("outcome"), runValue(scenario, "return ends;"));
        }
    }
}
