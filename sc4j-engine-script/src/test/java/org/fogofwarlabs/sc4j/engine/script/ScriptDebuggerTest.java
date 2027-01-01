package org.fogofwarlabs.sc4j.engine.script;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Tests the debugger of a debuggable machine: breakpoints, steps and other pauses, evaluations in a frame or a console scope, the steps and
 * fuel of paused calls, value descriptions and skipped files.
 */
@RequiresWasmtime
final class ScriptDebuggerTest {
    private static final long SEED = 0x5C4A_2026_1207_00D8L;
    private static final long WAIT_SECONDS = 30;

    private static final @NotNull String FILE_NAME = "debug.js";
    private static final @NotNull String SCRIPT = """
                                                  function add(a, b) {
                                                      var sum = a + b;
                                                      return sum;
                                                  }
                                                  function outer(n) {
                                                      var x = add(n, 1);
                                                      var y = x * 2;
                                                      return y;
                                                  }
                                                  function stop() { var v = 5; debugger; return v; }
                                                  function fail() { throw new Error('boom'); }
                                                  function caught() { try { fail(); } catch (e) { return 'caught'; } }
                                                  function spin() { started(); var i = 0; while (true) { i++; } }
                                                  function counter() { var c = 0; for (var i = 0; i < 100; i++) { c += i; } return c; }
                                                  """;

    /**
     * Represents what a test does at a pause.
     */
    @FunctionalInterface
    private interface PauseAction {
        void run(@NotNull ScriptDebugger debugger, @NotNull ScriptPause pause) throws ScriptException;
    }

    /**
     * Records the pauses as {@code reason function:line} and runs the action of the test at each, which resumes the code; without an action
     * the code resumes at once. A resume that names another pause than the last one, or one that has not ended, is a failure.
     */
    private static final class RecordingListener implements ScriptDebugListener {
        private final @NotNull ScriptDebugger debugger;

        private final @NotNull List<@NotNull String> pauses;
        private final @NotNull List<@NotNull Throwable> failures;
        private @Nullable PauseAction action;
        private @Nullable ScriptPause lastPause;

        private RecordingListener(@NotNull ScriptDebugger debugger) {
            this.debugger = debugger;

            this.pauses    = new ArrayList<>();
            this.failures  = new ArrayList<>();
            this.action    = null;
            this.lastPause = null;
        }

        /**
         * Called when the code pauses.
         *
         * @param pause the pause
         */
        @Override
        public void onPaused(@NotNull ScriptPause pause) {
            ScriptDebugFrame top = pause.getFrames().getFirst();

            this.lastPause = pause;
            this.pauses.add(pause.getReason() + " " + top.getFunctionName() + ":" + top.getLine());

            try {
                if (this.action != null) {
                    this.action.run(this.debugger, pause);
                } else {
                    this.debugger.resume();
                }
            } catch (ScriptException | RuntimeException | Error failure) {
                this.failures.add(failure);

                this.debugger.resume();
            }
        }

        /**
         * Called when the code resumes after a pause.
         *
         * @param pause the pause, which has ended
         */
        @Override
        public void onResumed(@NotNull ScriptPause pause) {
            if (pause != this.lastPause || !pause.isEnded()) {
                this.failures.add(Exceptions.newIllegalStateException("The code resumed from a pause that is not the last ended one"));
            }
        }


        private void checkNoFailure() {
            if (!this.failures.isEmpty()) {
                Assertions.fail("A pause action failed", this.failures.getFirst());
            }
        }
    }

    private static @NotNull ScriptMachine createMachine() throws IOException, ScriptException {
        ScriptRuntime runtime = WasmtimeTestResources.requireScriptRuntime();
        ScriptMachine machine = runtime.createMachine(new ScriptMachineSettings.Builder(SEED).setDebuggable(true).build());

        try {
            machine.evaluate(FILE_NAME, SCRIPT);
        } catch (ScriptException | RuntimeException exception) {
            machine.close();

            throw exception;
        }

        return machine;
    }

    private static @NotNull ScriptDebugger requireDebugger(@NotNull ScriptMachine machine) {
        ScriptDebugger debugger = machine.findDebugger();

        Assertions.assertNotNull(debugger);

        return debugger;
    }

    private static @Nullable ScriptDebugProperty findProperty(@NotNull List<@NotNull ScriptDebugProperty> properties, @NotNull String name) {
        for (ScriptDebugProperty property : properties) {
            if (property.getName().equals(name)) {
                return property;
            }
        }

        return null;
    }

    private static void awaitWaiting(@NotNull Thread thread) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS);

        while (thread.getState() != Thread.State.WAITING) {
            if (System.nanoTime() > deadline) {
                Assertions.fail("The thread does not wait");
            }

            Thread.onSpinWait();
        }
    }

    private static @Nullable Object readVariable(@NotNull ScriptDebugger debugger, @NotNull ScriptDebugFrame frame, @NotNull String name) throws ScriptException {
        ScriptDebugValue local = debugger.getScopes(frame).getFirst().getObject();
        ScriptDebugProperty property = findProperty(debugger.getProperties(local, true), name);

        Assertions.assertNotNull(property, name);

        return Objects.requireNonNull(property.findValue()).findPrimitive();
    }


    @Test
    void a_machine_without_the_debug_build_has_no_debugger() throws IOException {
        ScriptRuntime runtime = WasmtimeTestResources.requireScriptRuntime();

        try (ScriptMachine machine = runtime.createMachine(new ScriptMachineSettings.Builder(SEED).build())) {
            Assertions.assertNull(machine.findDebugger());
        }
    }

    @Test
    void breakpoint_pauses_with_the_frames_and_scopes_of_the_code() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            ScriptDebugger debugger = requireDebugger(machine);
            RecordingListener listener = new RecordingListener(debugger);
            ScriptBreakpoint breakpoint = debugger.addBreakpoint(FILE_NAME, 7);

            debugger.setListener(listener);
            debugger.setEnabled(true);

            listener.action = (current, pause) -> {
                ScriptDebugFrame frame = pause.getFrames().getFirst();
                List<ScriptDebugScope> scopes = current.getScopes(frame);

                Assertions.assertSame(breakpoint, pause.findBreakpoint());
                Assertions.assertEquals(FILE_NAME, frame.getFileName());
                Assertions.assertEquals(List.of(ScriptDebugScope.Type.LOCAL, ScriptDebugScope.Type.CLOSURE, ScriptDebugScope.Type.GLOBAL),
                                        scopes.stream().map(ScriptDebugScope::getType).toList());
                Assertions.assertEquals(3.0, readVariable(current, frame, "n"));
                Assertions.assertEquals(4.0, readVariable(current, frame, "x"));
                Assertions.assertNotNull(findProperty(current.getProperties(scopes.get(2).getObject(), true), "outer"));

                current.resume();
            };

            Assertions.assertEquals(8, machine.call("outer", 3));

            listener.checkNoFailure();

            Assertions.assertEquals(List.of("BREAKPOINT outer:7"), listener.pauses);

            debugger.removeBreakpoint(breakpoint);

            Assertions.assertEquals(8, machine.call("outer", 3));
            Assertions.assertEquals(1, listener.pauses.size());
        }
    }

    @Test
    void steps_follow_the_frames() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            ScriptDebugger debugger = requireDebugger(machine);
            RecordingListener listener = new RecordingListener(debugger);
            List<String> steps = new ArrayList<>(List.of("into", "over", "out", "over", "resume"));

            debugger.addBreakpoint(FILE_NAME, 6);
            debugger.setListener(listener);
            debugger.setEnabled(true);

            listener.action = (current, pause) -> {
                switch (steps.removeFirst()) {
                    case "into" -> current.stepInto();
                    case "over" -> current.stepOver();
                    case "out" -> current.stepOut();
                    default -> current.resume();
                }
            };

            Assertions.assertEquals(8, machine.call("outer", 3));

            listener.checkNoFailure();

            Assertions.assertEquals(List.of("BREAKPOINT outer:6", "STEP add:2", "STEP add:3", "STEP outer:7", "STEP outer:8"), listener.pauses);
        }
    }

    @Test
    void step_over_leaves_the_called_functions() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            ScriptDebugger debugger = requireDebugger(machine);
            RecordingListener listener = new RecordingListener(debugger);
            List<ScriptDebugFrame> frames = new ArrayList<>();

            debugger.addBreakpoint(FILE_NAME, 2);
            debugger.setListener(listener);
            debugger.setEnabled(true);

            listener.action = (current, pause) -> {
                frames.addAll(pause.getFrames());

                current.stepOver();
            };

            Assertions.assertEquals(8, machine.call("outer", 3));

            listener.checkNoFailure();

            Assertions.assertEquals(List.of("BREAKPOINT add:2", "STEP add:3", "STEP outer:7", "STEP outer:8"), listener.pauses);
            Assertions.assertEquals(List.of("add", "outer"), frames.subList(0, 2).stream().map(ScriptDebugFrame::getFunctionName).toList());
            Assertions.assertTrue(frames.getFirst().getPause().isEnded());
        }
    }

    @Test
    void debugger_statement_pauses_and_evaluation_changes_the_variables_of_the_frame() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            ScriptDebugger debugger = requireDebugger(machine);
            RecordingListener listener = new RecordingListener(debugger);

            debugger.setListener(listener);

            Assertions.assertEquals(5, machine.call("stop"));
            Assertions.assertEquals(List.of(), listener.pauses);

            debugger.setEnabled(true);

            listener.action = (current, pause) -> {
                ScriptDebugFrame frame = pause.getFrames().getFirst();
                ScriptDebugResult doubled = current.evaluate(frame, "v * 2");
                ScriptDebugResult thrown = current.evaluate(frame, "missing.name");

                Assertions.assertFalse(doubled.isThrown());
                Assertions.assertEquals(10.0, doubled.getValue().findPrimitive());
                Assertions.assertTrue(thrown.isThrown());
                Assertions.assertTrue(thrown.getValue().getDescription().startsWith("ReferenceError"), thrown.getValue().getDescription());
                Assertions.assertFalse(current.evaluate(frame, "v = 7").isThrown());
                Assertions.assertNull(current.getMachine().checkSyntax("check.js", "v + 1"));
                Assertions.assertNotNull(current.getMachine().checkSyntax("check.js", "var ("));

                current.resume();
            };

            Assertions.assertEquals(7, machine.call("stop"));

            listener.checkNoFailure();

            Assertions.assertEquals(List.of("DEBUGGER_STATEMENT stop:10"), listener.pauses);
        }
    }

    @Test
    void thrown_errors_pause_as_the_exception_pause_says() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            ScriptDebugger debugger = requireDebugger(machine);
            RecordingListener listener = new RecordingListener(debugger);
            List<String> exceptions = new ArrayList<>();

            debugger.setListener(listener);
            debugger.setEnabled(true);

            listener.action = (current, pause) -> {
                exceptions.add(Objects.requireNonNull(pause.findException()).getDescription());

                current.resume();
            };

            Assertions.assertEquals("caught", machine.call("caught"));
            Assertions.assertEquals(List.of(), listener.pauses);

            debugger.setExceptionPause(ScriptDebugger.ExceptionPause.ALL);

            Assertions.assertEquals("caught", machine.call("caught"));

            debugger.setExceptionPause(ScriptDebugger.ExceptionPause.UNCAUGHT);

            Assertions.assertEquals("caught", machine.call("caught"));
            Assertions.assertThrows(ScriptException.class, () -> machine.call("fail"));

            listener.checkNoFailure();

            Assertions.assertEquals(List.of("EXCEPTION fail:11", "EXCEPTION fail:11"), listener.pauses);
            Assertions.assertTrue(exceptions.getFirst().startsWith("Error: boom"), exceptions.getFirst());
        }
    }

    @Test
    void a_pause_leaves_the_steps_and_fuel_of_the_paused_call() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            ScriptDebugger debugger = requireDebugger(machine);
            RecordingListener listener = new RecordingListener(debugger);
            long[] steps = new long[2];
            long[] fuels = new long[2];
            int[] pauses = new int[2];

            debugger.addBreakpoint(FILE_NAME, 14);
            debugger.setListener(listener);
            debugger.setEnabled(true);

            // The first call reads the line table and the skip flag of the function.
            machine.call("counter");
            listener.pauses.clear();

            for (int index = 0; index < 2; index++) {
                if (index == 1) {
                    listener.action = (current, pause) -> {
                        ScriptDebugFrame frame = pause.getFrames().getFirst();

                        current.evaluate(frame, "var list = []; for (var k = 0; k < 1000; k++) list.push(k); list.length");
                        current.getProperties(current.getScopes(frame).getFirst().getObject(), false);

                        current.resume();
                    };
                }

                Assertions.assertEquals(4950, machine.call("counter"));

                steps[index]  = machine.getLastCallUsage().getSteps();
                fuels[index]  = machine.getLastCallUsage().getFuel();
                pauses[index] = listener.pauses.size();
            }

            listener.checkNoFailure();

            Assertions.assertTrue(pauses[0] > 100, () -> "Pauses: " + pauses[0]);
            Assertions.assertEquals(pauses[0] * 2, pauses[1]);
            Assertions.assertEquals(steps[0], steps[1]);
            Assertions.assertEquals(fuels[0], fuels[1]);
        }
    }

    @Test
    void a_paused_host_function_counts_as_running_within_the_pause() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            ScriptDebugger debugger = requireDebugger(machine);
            RecordingListener listener = new RecordingListener(debugger);
            List<Boolean> running = new ArrayList<>();

            machine.defineFunction("hostCheck", 0, call -> {
                running.add(machine.isRunningHostFunction());

                return null;
            });
            machine.defineFunction("hostStop", 0, call -> machine.call("stop"));

            listener.action = (current, pause) -> {
                running.add(machine.isRunningHostFunction());
                current.evaluate(pause.getFrames().getFirst(), "hostCheck()");
                running.add(machine.isRunningHostFunction());

                current.resume();
            };

            debugger.setListener(listener);
            debugger.setEnabled(true);

            machine.call("stop");

            Assertions.assertEquals(List.of(false, true, false), running);

            running.clear();
            machine.evaluate("<test>", "hostStop()");
            listener.checkNoFailure();

            Assertions.assertEquals(List.of(true, true, true), running);
            Assertions.assertFalse(machine.isRunningHostFunction());
        }
    }

    @Test
    void a_pause_request_stops_a_running_loop_and_the_machine_closes_during_the_pause() throws Exception {
        ScriptMachine machine = createMachine();
        ScriptDebugger debugger = requireDebugger(machine);
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch paused = new CountDownLatch(1);
        AtomicReference<ScriptPause> pauseReference = new AtomicReference<>();

        debugger.setEnabled(true);
        debugger.setListener(new ScriptDebugListener() {
            @Override
            public void onPaused(@NotNull ScriptPause pause) {
                pauseReference.set(pause);
                paused.countDown();
            }

            @Override
            public void onResumed(@NotNull ScriptPause pause) {
            }
        });

        machine.defineFunction("started", 0, call -> {
            started.countDown();

            return null;
        });

        CompletableFuture<Object> spin = CompletableFuture.supplyAsync(() -> {
            try {
                return machine.call("spin");
            } catch (ScriptException exception) {
                throw Exceptions.newIllegalStateException(exception, "The spin call failed.");
            }
        });

        Assertions.assertTrue(started.await(WAIT_SECONDS, TimeUnit.SECONDS));

        debugger.requestPause();

        Assertions.assertTrue(paused.await(WAIT_SECONDS, TimeUnit.SECONDS));

        ScriptPause pause = pauseReference.get();
        ScriptDebugFrame frame = pause.getFrames().getFirst();
        ScriptDebugResult count = debugger.evaluate(frame, "i");

        Assertions.assertSame(pause, debugger.findPause());
        Assertions.assertEquals(ScriptPause.Reason.PAUSE_REQUEST, pause.getReason());
        Assertions.assertEquals("spin", frame.getFunctionName());
        Assertions.assertTrue(((Double) Objects.requireNonNull(count.getValue().findPrimitive())) > 0);

        AtomicReference<ScriptPause> pauseInPause = new AtomicReference<>();

        Assertions.assertTrue(debugger.runInPause(() -> pauseInPause.set(debugger.findPause())));
        Assertions.assertSame(pause, pauseInPause.get());

        machine.close();

        Assertions.assertFalse(debugger.runInPause(() -> pauseInPause.set(null)));
        Assertions.assertThrows(ExecutionException.class, () -> spin.get(WAIT_SECONDS, TimeUnit.SECONDS));
        Assertions.assertTrue(pause.isEnded());
        Assertions.assertFalse(debugger.isPaused());
        Assertions.assertThrows(IllegalStateException.class, () -> debugger.evaluate("1"));
    }

    @Test
    void values_describe_their_objects() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            ScriptDebugger debugger = requireDebugger(machine);
            ScriptDebugValue object = debugger.evaluate("({ a: 1, b: 'x', get c() { return 3; }, d: [1, 2] })").getValue();
            List<ScriptDebugProperty> properties = debugger.getProperties(object, true);
            ScriptDebugProperty getter = Objects.requireNonNull(findProperty(properties, "c"));
            ScriptDebugValue array = Objects.requireNonNull(Objects.requireNonNull(findProperty(properties, "d")).findValue());
            ScriptDebugValue function = debugger.evaluate("(function named(a, b) {})").getValue();
            ScriptDebugResult thrown = debugger.evaluate("throw new TypeError('t')");

            Assertions.assertEquals(ScriptDebugValue.Type.OBJECT, object.getType());
            Assertions.assertEquals(List.of("a", "b", "c", "d"), properties.stream().map(ScriptDebugProperty::getName).toList());
            Assertions.assertTrue(getter.isAccessor());
            Assertions.assertEquals(ScriptDebugValue.Type.FUNCTION, Objects.requireNonNull(getter.findGetter()).getType());
            Assertions.assertEquals(ScriptDebugValue.Subtype.ARRAY, array.getSubtype());
            Assertions.assertEquals(2, array.getLength());
            Assertions.assertEquals(List.of(1, 2), debugger.findPlainValue(array));
            Assertions.assertEquals(ScriptDebugValue.Type.FUNCTION, function.getType());
            Assertions.assertEquals("named", function.getFunctionName());
            Assertions.assertEquals(2.0, debugger.evaluate("1 + 1").getValue().findPrimitive());
            Assertions.assertTrue(thrown.isThrown());
            Assertions.assertTrue(thrown.getValue().getDescription().startsWith("TypeError: t"), thrown.getValue().getDescription());
            Assertions.assertNotNull(debugger.findPrototype(object));
            Assertions.assertEquals(3.0, debugger.callFunction("function (n) { return this.a + n; }", object, 2).getValue().findPrimitive());

            debugger.release(object);

            Assertions.assertThrows(IllegalArgumentException.class, () -> debugger.getProperties(object, true));
        }
    }

    @Test
    void a_console_scope_keeps_its_declarations() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            ScriptDebugger debugger = requireDebugger(machine);
            ScriptDebugValue scope = debugger.evaluate("({ given: 2 })").getValue();

            Assertions.assertFalse(debugger.evaluate(scope, null, "var kept = 5; function twice(n) { return n * 2; }").isThrown());
            Assertions.assertEquals(12.0, debugger.evaluate(scope, null, "twice(kept) + given").getValue().findPrimitive());
            Assertions.assertFalse(debugger.evaluate(scope, null, "assigned = 3").isThrown());
            Assertions.assertNotNull(findProperty(debugger.getProperties(scope, true), "assigned"));
            Assertions.assertEquals("undefined undefined", debugger.evaluate("typeof kept + ' ' + typeof assigned").getValue().findPrimitive());
            Assertions.assertEquals(4950.0, debugger.evaluate(scope, null, "counter()").getValue().findPrimitive());
        }
    }

    @Test
    void typeof_of_an_absent_name_is_undefined_in_the_global_scope() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            ScriptDebugger debugger = requireDebugger(machine);
            ScriptDebugValue global = debugger.getGlobalObject();
            ScriptDebugResult read = debugger.evaluate(global, global, "absent");

            Assertions.assertEquals("undefined", debugger.evaluate(global, global, "typeof absent").getValue().findPrimitive());
            Assertions.assertTrue(read.isThrown());
            Assertions.assertEquals("ReferenceError", read.getValue().getClassName());
            Assertions.assertTrue(debugger.evaluate(global, global, "typeof absent.length").isThrown());

            Assertions.assertFalse(debugger.evaluate(global, global, "assigned = 3").isThrown());
            Assertions.assertEquals("number 3", debugger.evaluate(global, global, "typeof assigned + ' ' + assigned").getValue().findPrimitive());
            Assertions.assertEquals(3.0, debugger.evaluate("assigned").getValue().findPrimitive());
        }
    }

    @Test
    void typeof_of_an_absent_name_throws_in_another_scope() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            ScriptDebugger debugger = requireDebugger(machine);
            ScriptDebugValue scope = debugger.evaluate("({ given: 2 })").getValue();
            ScriptDebugResult result = debugger.evaluate(scope, null, "typeof absent");

            Assertions.assertEquals("number", debugger.evaluate(scope, null, "typeof given").getValue().findPrimitive());
            Assertions.assertTrue(result.isThrown());
            Assertions.assertEquals("ReferenceError", result.getValue().getClassName());
        }
    }

    @Test
    void a_restored_snapshot_drops_the_values() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            ScriptDebugger debugger = requireDebugger(machine);
            ScriptSnapshot snapshot = ScriptFrameScenario.captureSnapshot(machine);
            ScriptDebugValue object = debugger.evaluate("({ a: 1 })").getValue();

            snapshot.restore(machine);

            Assertions.assertThrows(IllegalArgumentException.class, () -> debugger.getProperties(object, true));
            Assertions.assertEquals(2.0, debugger.evaluate("1 + 1").getValue().findPrimitive());
        }

        ScriptRuntime runtime = WasmtimeTestResources.requireScriptRuntime();

        try (ScriptMachine release = runtime.createMachine(new ScriptMachineSettings.Builder(SEED).build());
             ScriptMachine debuggable = createMachine()) {
            ScriptSnapshot snapshot = ScriptFrameScenario.captureSnapshot(release);

            Assertions.assertThrows(IllegalArgumentException.class, () -> snapshot.restore(debuggable));
        }
    }

    @Test
    void skipped_files_never_pause() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            ScriptDebugger debugger = requireDebugger(machine);
            RecordingListener listener = new RecordingListener(debugger);

            machine.evaluate("library.js", "function quiet() { debugger; return stop(); }");

            debugger.setListener(listener);
            debugger.setSkippedFiles(fileName -> fileName.equals("library.js"));
            debugger.setEnabled(true);

            listener.action = (current, pause) -> {
                Assertions.assertEquals(List.of("stop"), pause.getFrames().stream().map(ScriptDebugFrame::getFunctionName).toList());

                current.resume();
            };

            Assertions.assertEquals(5, machine.call("quiet"));

            listener.checkNoFailure();

            Assertions.assertEquals(List.of("DEBUGGER_STATEMENT stop:10"), listener.pauses);
        }
    }

    @Test
    void lines_resolve_to_the_next_line_with_code() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            ScriptDebugger debugger = requireDebugger(machine);
            RecordingListener listener = new RecordingListener(debugger);

            machine.evaluate("lines.js", """
                                         function gap() {
                                             var a = Math.abs(-1);
                                         
                                             // a comment
                                         
                                             return a;
                                         }
                                         """);

            int resolved = debugger.findBreakpointLine("lines.js", 3);

            Assertions.assertEquals(2, debugger.findBreakpointLine("lines.js", 2));
            Assertions.assertEquals(6, resolved);
            Assertions.assertEquals(ScriptDebugger.NO_LINE, debugger.findBreakpointLine("lines.js", 100));
            Assertions.assertEquals(ScriptDebugger.NO_LINE, debugger.findBreakpointLine("missing.js", 2));
            Assertions.assertThrows(IllegalArgumentException.class, () -> debugger.findBreakpointLine("lines.js", 0));

            debugger.addBreakpoint("lines.js", resolved);
            debugger.setListener(listener);
            debugger.setEnabled(true);

            Assertions.assertEquals(1, machine.call("gap"));

            listener.checkNoFailure();

            Assertions.assertEquals(List.of("BREAKPOINT gap:6"), listener.pauses);
        }
    }

    @Test
    void evaluation_in_a_frame_writes_back_only_the_changed_variables() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            ScriptDebugger debugger = requireDebugger(machine);
            RecordingListener listener = new RecordingListener(debugger);

            machine.evaluate("shadow.js", """
                                          function shadow() { let x = 1; { let x = 2; } debugger; return x; }
                                          function bumped() { var c = 1; function bump() { c = 10; } debugger; return c; }
                                          """);

            debugger.setListener(listener);
            debugger.setEnabled(true);

            listener.action = (current, pause) -> {
                ScriptDebugFrame frame = pause.getFrames().getFirst();

                Assertions.assertFalse(current.evaluate(frame, "x + 1").isThrown());

                current.resume();
            };

            Assertions.assertEquals(1, machine.call("shadow"));

            listener.action = (current, pause) -> {
                Assertions.assertFalse(current.evaluate(pause.getFrames().getFirst(), "bump()").isThrown());

                current.resume();
            };

            Assertions.assertEquals(10, machine.call("bumped"));

            listener.checkNoFailure();

            Assertions.assertEquals(List.of("DEBUGGER_STATEMENT shadow:1", "DEBUGGER_STATEMENT bumped:2"), listener.pauses);
        }
    }

    @Test
    void evaluation_sees_no_names_of_the_debugger() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            ScriptDebugger debugger = requireDebugger(machine);
            RecordingListener listener = new RecordingListener(debugger);

            debugger.setListener(listener);
            debugger.setEnabled(true);

            listener.action = (current, pause) -> {
                ScriptDebugFrame frame = pause.getFrames().getFirst();

                Assertions.assertEquals("undefined", current.evaluate(frame, "typeof describe").getValue().findPrimitive());
                Assertions.assertFalse(current.evaluate(frame, "describe = 1").isThrown());
                Assertions.assertEquals(5.0, current.evaluate(frame, "v").getValue().findPrimitive());

                current.resume();
            };

            Assertions.assertEquals(5, machine.call("stop"));

            listener.checkNoFailure();

            Assertions.assertEquals(1.0, debugger.evaluate("describe").getValue().findPrimitive());
            Assertions.assertEquals("undefined", debugger.evaluate("typeof consoles").getValue().findPrimitive());
        }
    }

    @Test
    void a_console_refuses_an_evaluation_while_its_earlier_one_is_paused() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            ScriptDebugger debugger = requireDebugger(machine);
            RecordingListener listener = new RecordingListener(debugger);
            ScriptDebugValue scope = debugger.evaluate("({})").getValue();
            List<ScriptDebugResult> nested = new ArrayList<>();

            debugger.setListener(listener);
            debugger.setEnabled(true);

            listener.action = (current, pause) -> {
                nested.add(current.evaluate(scope, null, "1 + 1"));

                current.resume();
            };

            Assertions.assertEquals(5.0, debugger.evaluate(scope, null, "stop()").getValue().findPrimitive());

            listener.checkNoFailure();

            String description = nested.getFirst().getValue().getDescription();

            Assertions.assertTrue(nested.getFirst().isThrown());
            Assertions.assertTrue(description.contains("earlier evaluation"), description);
            Assertions.assertEquals(2.0, debugger.evaluate(scope, null, "1 + 1").getValue().findPrimitive());
        }
    }

    @Test
    void the_debug_build_runs_the_steps_of_the_release_build() throws IOException, ScriptException {
        ScriptRuntime runtime = WasmtimeTestResources.requireScriptRuntime();

        try (ScriptMachine release = runtime.createMachine(new ScriptMachineSettings.Builder(SEED).build());
             ScriptMachine debuggable = createMachine()) {
            release.evaluate(FILE_NAME, SCRIPT);
            requireDebugger(debuggable).setEnabled(true);

            for (String function : List.of("counter", "caught", "outer")) {
                Assertions.assertEquals(release.call(function, 3), debuggable.call(function, 3), function);
                Assertions.assertEquals(release.getLastCallUsage().getSteps(), debuggable.getLastCallUsage().getSteps(), function);
            }
        }
    }

    @Test
    void a_late_resume_leaves_the_next_pause() throws Exception {
        try (ScriptMachine machine = createMachine()) {
            ScriptDebugger debugger = requireDebugger(machine);
            BlockingQueue<ScriptPause> pauses = new LinkedBlockingQueue<>();
            AtomicReference<Thread> late = new AtomicReference<>();

            debugger.addBreakpoint(FILE_NAME, 7);
            debugger.addBreakpoint(FILE_NAME, 8);
            debugger.setEnabled(true);
            debugger.setListener(new ScriptDebugListener() {
                @Override
                public void onPaused(@NotNull ScriptPause pause) {
                    if (pause.getFrames().getFirst().getLine() == 7) {
                        Thread thread = new Thread(debugger::resume);

                        debugger.resume();
                        late.set(thread);
                        thread.start();
                        awaitWaiting(thread);
                    }

                    pauses.add(pause);
                }

                @Override
                public void onResumed(@NotNull ScriptPause pause) {
                }
            });

            CompletableFuture<Object> call = CompletableFuture.supplyAsync(() -> {
                try {
                    return machine.call("outer", 3);
                } catch (ScriptException exception) {
                    throw Exceptions.newIllegalStateException(exception, "The outer call failed.");
                }
            });

            ScriptPause first = Objects.requireNonNull(pauses.poll(WAIT_SECONDS, TimeUnit.SECONDS));
            ScriptPause second = Objects.requireNonNull(pauses.poll(WAIT_SECONDS, TimeUnit.SECONDS));
            AtomicReference<ScriptPause> pauseInPause = new AtomicReference<>();

            late.get().join(TimeUnit.SECONDS.toMillis(WAIT_SECONDS));

            Assertions.assertFalse(late.get().isAlive());
            Assertions.assertTrue(first.isEnded());
            Assertions.assertTrue(debugger.runInPause(() -> pauseInPause.set(debugger.findPause())));
            Assertions.assertSame(second, pauseInPause.get());
            Assertions.assertFalse(second.isEnded());

            debugger.resume();

            Assertions.assertEquals(8, call.get(WAIT_SECONDS, TimeUnit.SECONDS));
        }
    }

    @Test
    void describing_an_object_runs_no_getter() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            ScriptDebugger debugger = requireDebugger(machine);
            ScriptDebugValue tagged = debugger.evaluate("""
                                                        globalThis.reads = 0;
                                                        ({ get [Symbol.toStringTag]() { reads++; return 'Promise'; } })
                                                        """).getValue();
            ScriptDebugValue pattern = debugger.evaluate("/a+/gi").getValue();

            debugger.getProperties(tagged, false);

            Assertions.assertEquals(ScriptDebugValue.Type.OBJECT, tagged.getType());
            Assertions.assertEquals(ScriptDebugValue.Subtype.NONE, tagged.getSubtype());
            Assertions.assertEquals(0.0, debugger.evaluate("reads").getValue().findPrimitive());
            Assertions.assertEquals(ScriptDebugValue.Subtype.REGEXP, pattern.getSubtype());
            Assertions.assertEquals("/a+/gi", pattern.getDescription());
        }
    }

    @Test
    void an_error_that_a_skipped_caller_catches_pauses_as_uncaught() throws IOException, ScriptException {
        try (ScriptMachine machine = createMachine()) {
            ScriptDebugger debugger = requireDebugger(machine);
            RecordingListener listener = new RecordingListener(debugger);

            machine.evaluate("library.js", "function guarded() { try { fail(); } catch (e) { return 'guarded'; } }");

            debugger.setListener(listener);
            debugger.setSkippedFiles(fileName -> fileName.equals("library.js"));
            debugger.setExceptionPause(ScriptDebugger.ExceptionPause.UNCAUGHT);
            debugger.setEnabled(true);

            Assertions.assertEquals("caught", machine.call("caught"));
            Assertions.assertEquals("guarded", machine.call("guarded"));

            listener.checkNoFailure();

            Assertions.assertEquals(List.of("EXCEPTION fail:11"), listener.pauses);
        }
    }
}
