package org.fogofwarlabs.sc4j.engine.script.console;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.script.*;
import org.fogofwarlabs.sc4j.engine.script.inspector.DevToolsClientScenario;
import org.fogofwarlabs.sc4j.engine.script.inspector.ScriptInspector;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Tests {@link ScriptConsole} with an inspector client: functions, promises, events, conditions, and the state after an exception, an exceeded
 * limit and a trap.
 */
@RequiresWasmtime
final class ScriptConsoleTest {
    private static final @NotNull String PRELUDE_NAME = "clock.js";
    private static final @NotNull String PRELUDE = "clock.onStrike = listener => sc4j.on('strike', listener);";
    /**
     * The step limit of a call.
     */
    private static final long STEP_LIMIT = 200_000L;

    private static final @NotNull String LIMIT_MESSAGE = "The call reached its step limit";

    private static final long OPERATION_TIMEOUT_NANOS = 10_000_000_000L;

    private static @NotNull Object readValue(@NotNull Map<String, Object> result) {
        Assertions.assertNull(result.get("exceptionDetails"), result::toString);

        return DevToolsClientScenario.asObject(result.get("result")).get("value");
    }

    private static @NotNull String readDescription(@NotNull Map<String, Object> details) {
        return (String) DevToolsClientScenario.asObject(details.get("exception")).get("description");
    }


    private final @NotNull ScriptInspector inspector;

    private final @NotNull List<ScriptConsolePromise> pending;
    private final @NotNull List<ScriptConsoleCondition> conditions;

    private @NotNull ScriptConsole console;
    private final @NotNull DevToolsClientScenario client;

    ScriptConsoleTest() throws Exception {
        this.inspector = new ScriptInspector("Test inspector", WasmtimeTestResources.getWork());

        this.pending    = new ArrayList<>();
        this.conditions = new ArrayList<>();

        int port = this.inspector.start(0);

        this.console = this.open(this::define);
        this.client  = DevToolsClientScenario.connect(port, this.inspector::runRequests);

        this.client.call("Runtime.enable", Map.of());
    }

    private void define(@NotNull ScriptConsoleDefinition definition) {
        ScriptNamespace clock = definition.createNamespace("clock");

        clock.defineFunction("add", 2, call -> call.getInt(0) + call.getInt(1))
             .defineFunction("breakDown", 0, call -> {
                 throw Exceptions.newIllegalStateException("the clock is broken");
             })
             .defineFunction("trap", 0, call -> {
                 throw Exceptions.newAssertionError("The host failed.");
             });

        definition.definePromiseFunction(clock, "wait", 1, (call, promise) -> {
            call.getArguments().getString(0);
            this.pending.add(promise);
        });
        definition.addPrelude(PRELUDE_NAME, PRELUDE);
        definition.setBudget(ScriptBudget.ofSteps(STEP_LIMIT));
    }

    private @NotNull ScriptConsole open(@NotNull ScriptConsoleApi @NotNull ... apis) throws IOException, ScriptException {
        return ScriptConsole.open("Test console", WasmtimeTestResources.getWork(), this.inspector, List.of(apis));
    }

    @AfterEach
    void closeConsole() {
        this.client.close();
        this.console.close();
        this.inspector.stop();
    }

    private @NotNull Object evaluate(@NotNull String expression) {
        return readValue(this.client.call("Runtime.evaluate", Map.of("expression", expression, "returnByValue", true)));
    }

    /**
     * Runs statements and ignores their completion value.
     */
    private void run(@NotNull String statements) {
        this.evaluate(statements + "\ntrue");
    }

    private long postAwaited(@NotNull String expression) {
        return this.client.post("Runtime.evaluate", Map.of("expression", expression, "awaitPromise", true, "returnByValue", true));
    }

    private @NotNull Map<String, Object> awaitResult(long request) {
        return DevToolsClientScenario.asObject(this.client.awaitAnswer(request).get("result"));
    }

    private @NotNull Object awaitError(long request) {
        return DevToolsClientScenario.asObject(this.client.awaitAnswer(request).get("error")).get("message");
    }

    /**
     * Runs the queued requests until {@code clock.wait} was called, and checks that one promise is pending.
     */
    private void awaitOperation() {
        long deadline = System.nanoTime() + OPERATION_TIMEOUT_NANOS;

        while (this.pending.isEmpty() && System.nanoTime() < deadline) {
            this.inspector.runRequests();
        }

        Assertions.assertEquals(1, this.pending.size());
    }

    private @NotNull String awaitLogLine() {
        List<Object> arguments = DevToolsClientScenario.asList(this.client.awaitEvent("Runtime.consoleAPICalled").get("args"));

        return (String) DevToolsClientScenario.asObject(arguments.getFirst()).get("value");
    }

    private @NotNull String awaitException() {
        return readDescription(DevToolsClientScenario.asObject(this.client.awaitEvent("Runtime.exceptionThrown").get("exceptionDetails")));
    }


    @Test
    void declared_names_are_visible_to_later_code_and_to_conditions() throws Exception {
        this.run("var count = 1; function twice(value) { return value * 2; }");

        Assertions.assertEquals(6L, this.evaluate("count = 3; twice(count)"));

        ScriptConsoleCondition condition = this.console.createCondition("twice(count) >= 10 // at least ten");

        Assertions.assertFalse(condition.test());

        this.run("count = 5;");

        Assertions.assertTrue(condition.test());

        condition.close();

        Assertions.assertThrows(ScriptException.class, condition::test);
        Assertions.assertThrows(ScriptException.class, () -> this.console.createCondition("count >"));

        ScriptConsoleCondition missing = this.console.createCondition("missing.length");
        ScriptConsoleCondition promised = this.console.createCondition("Promise.resolve(false)");

        Assertions.assertTrue(Assertions.assertThrows(ScriptException.class, missing::test).getMessage().contains("missing"));
        Assertions.assertThrows(ScriptException.class, promised::test);
    }

    @Test
    void typeof_of_an_absent_name_is_undefined_in_an_evaluation() {
        Map<String, Object> read = this.client.call("Runtime.evaluate", Map.of("expression", "absent"));

        Assertions.assertEquals("undefined", this.evaluate("typeof absent"));
        Assertions.assertEquals("none", this.evaluate("typeof absent === 'undefined' ? 'none' : absent"));
        Assertions.assertTrue(readDescription(DevToolsClientScenario.asObject(read.get("exceptionDetails"))).startsWith("ReferenceError"));
    }

    @Test
    void apis_share_one_machine_and_their_host_namespaces_are_not_global() throws Exception {
        this.console.close();
        this.console = this.open(this::define, definition -> {
            definition.createHostNamespace("naming").defineFunction("getName", 0, call -> "second");
            definition.addPrelude("second.js", """
                                               const {getName} = host.naming;
                                               globalThis.sum = clock.add(2, 3);
                                               globalThis.readName = () => getName();
                                               """);
        });

        Assertions.assertEquals(5L, this.evaluate("sum"));
        Assertions.assertEquals("second", this.evaluate("readName()"));
        Assertions.assertEquals(List.of(), this.evaluate("['host', 'naming', 'naming.getName', 'clock.add'].filter(name => name in globalThis)"));
        Assertions.assertEquals(List.of(), this.evaluate("Object.keys(globalThis).filter(name => /sc4j|console|clock/.test(name))"));
    }

    @Test
    void a_promise_function_is_a_frozen_member_of_its_namespace() {
        Assertions.assertEquals(List.of("wait", 1L, true, true, false),
                                this.evaluate("""
                                              [clock.wait.name, clock.wait.length, Object.isFrozen(clock), 'wait' in clock,
                                               Object.prototype.propertyIsEnumerable.call(clock, 'wait')]
                                              """));
    }

    @Test
    void define_promise_function_should_reject_a_namespace_of_another_definition() {
        ScriptNamespace other = new ScriptApiDefinition().createNamespace("clock");

        Assertions.assertThrows(IllegalArgumentException.class, () -> this.open(definition -> {
            definition.createNamespace("clock");
            definition.definePromiseFunction(other, "wait", 0, (call, promise) -> this.pending.add(promise));
        }));
    }

    @Test
    void create_namespace_should_reject_the_names_of_the_console() {
        for (String name : List.of("host", "console", "sc4j")) {
            Assertions.assertThrows(IllegalArgumentException.class, () -> this.open(definition -> definition.createNamespace(name)), name);
        }
    }

    @Test
    void find_condition_should_return_the_condition_of_an_argument() throws Exception {
        this.console.close();
        this.console = this.open(definition -> {
            definition.definePromiseFunction(definition.createHostNamespace("test"), "start", 1, (call, promise) -> {
                this.conditions.add(call.findCondition(0));
                this.pending.add(promise);
            });
            definition.addPrelude("test.js", """
                                             const hostStart = host.test.start;
                                             globalThis.add = sc4j.addCondition;
                                             globalThis.start = id => { hostStart(id); };
                                             globalThis.startAwaited = id => hostStart(id);
                                             """);
        });

        this.run("globalThis.count = 5; globalThis.id = add(() => count === 5); start(id); start(null);");

        ScriptConsoleCondition condition = this.conditions.getFirst();

        Assertions.assertTrue(condition.test());
        Assertions.assertNull(this.conditions.get(1));

        this.run("count = 6;");

        Assertions.assertFalse(condition.test());

        condition.close();

        for (String argument : List.of("id", "id + 1", "undefined")) {
            Map<String, Object> result = this.awaitResult(this.postAwaited("startAwaited(" + argument + ")"));

            Assertions.assertTrue(readDescription(DevToolsClientScenario.asObject(result.get("exceptionDetails"))).startsWith("TypeError: "), argument);
        }

        Assertions.assertEquals(2, this.pending.size());
    }

    @Test
    void open_should_throw_when_a_prelude_fails_or_a_namespace_is_duplicate() {
        ScriptException failure = Assertions.assertThrows(ScriptException.class, () -> {
            this.open(definition -> definition.addPrelude("broken.js", "null.name;"));
        });

        Assertions.assertTrue(failure.getMessage().startsWith("The prelude broken.js failed: "), failure.getMessage());
        Assertions.assertThrows(IllegalArgumentException.class, () -> this.open(this::define, this::define));
        Assertions.assertSame(this.console, this.inspector.findTarget());
    }

    @Test
    void code_after_an_await_runs_when_the_promise_is_settled() {
        long request = this.postAwaited("(async () => { const first = await clock.wait('a'); const second = await clock.wait('b'); " +
                                        "return [first, second]; })()");

        this.evaluate("1");

        Assertions.assertFalse(this.client.isAnswered(request));
        Assertions.assertEquals(1, this.pending.size());

        this.pending.getFirst().resolve(Map.of("ticks", 4));

        Assertions.assertTrue(this.pending.getFirst().isSettled());
        Assertions.assertEquals(2, this.pending.size());

        this.pending.getFirst().resolve(5);
        this.pending.get(1).resolve("done");

        Assertions.assertEquals(List.of(Map.of("ticks", 4L), "done"), readValue(this.awaitResult(request)));

        long rejected = this.postAwaited("clock.wait('c')");

        this.evaluate("1");
        this.pending.get(2).reject("The clock stopped.");

        Assertions.assertTrue(readDescription(DevToolsClientScenario.asObject(this.awaitResult(rejected).get("exceptionDetails")))
                                      .startsWith("Error: The clock stopped."));

        long wrong = this.postAwaited("clock.wait(5)");

        Assertions.assertTrue(readDescription(DevToolsClientScenario.asObject(this.awaitResult(wrong).get("exceptionDetails")))
                                      .startsWith("TypeError: "));
    }

    @ParameterizedTest
    @ValueSource(strings = {"main()", "(async () => { const step = main(); await step; })()", "var test = main(); test"})
    void code_that_exceeds_the_budget_after_an_await_answers_an_error(@NotNull String expression) {
        this.run("async function main() { await clock.wait('a'); for (;;) {} }");

        long request = this.postAwaited(expression);

        this.awaitOperation();
        this.pending.getFirst().resolve(null);

        Assertions.assertFalse(this.awaitException().isEmpty());
        Assertions.assertEquals(LIMIT_MESSAGE, this.awaitError(request));
    }

    @Test
    void code_after_an_event_that_exceeds_the_budget_answers_an_error() {
        this.run("var strike = new Promise(resolve => clock.onStrike(resolve));");

        long request = this.postAwaited("var test = (async () => { await strike; for (;;) {} })(); test");

        this.evaluate("1");
        this.console.sendEvent("strike", 1);

        Assertions.assertEquals(LIMIT_MESSAGE, this.awaitError(request));
    }

    @Test
    void a_listener_that_exceeds_the_budget_does_not_end_awaited_requests() {
        this.run("clock.onStrike(() => { for (;;) {} });");

        long request = this.postAwaited("(async () => await clock.wait('a'))()");

        this.awaitOperation();
        this.console.sendEvent("strike");

        Assertions.assertFalse(this.awaitException().isEmpty());
        Assertions.assertFalse(this.client.isAnswered(request));

        this.pending.getFirst().resolve(5);

        Assertions.assertEquals(5L, readValue(this.awaitResult(request)));
    }

    @Test
    void a_pending_job_that_exceeds_the_budget_does_not_end_awaited_requests() {
        long request = this.postAwaited("new Promise(resolve => { globalThis.done = resolve; })");
        String expression = """
                            for (let count = 0; count < 2; count++) {
                                Promise.resolve().then(() => { for (;;) {} });
                            }
                            """;
        Map<String, Object> stopped = this.client.call("Runtime.evaluate", Map.of("expression", expression));

        Assertions.assertNotNull(stopped.get("exceptionDetails"), stopped::toString);
        Assertions.assertFalse(this.awaitException().isEmpty(), "the second job is stopped too");
        Assertions.assertFalse(this.client.isAnswered(request));

        this.run("done(5);");

        Assertions.assertEquals(5L, readValue(this.awaitResult(request)));
    }

    @Test
    void an_exception_of_a_function_is_a_script_error() {
        Assertions.assertEquals(5L, this.evaluate("clock.add(2, 3)"));
        Assertions.assertEquals("clock.breakDown failed: the clock is broken",
                                this.evaluate("(() => { try { clock.breakDown(); } catch (error) { return error.message; } })()"));
        Assertions.assertEquals("TypeError", this.evaluate("(() => { try { clock.add('a', 3); } catch (error) { return error.name; } })()"));
    }

    @Test
    void send_event_should_throw_when_a_host_function_calls_it() throws Exception {
        List<ScriptConsole> opened = new ArrayList<>();

        this.console.close();
        this.console = this.open(definition -> {
            definition.createNamespace("sender").defineFunction("send", 0, call -> {
                opened.getFirst().sendEvent("strike");

                return null;
            });
        });

        opened.add(this.console);

        Assertions.assertTrue(((String) this.evaluate("(() => { try { sender.send(); } catch (error) { return error.message; } })()"))
                                      .startsWith("sender.send failed: "));
    }

    @Test
    void send_event_should_keep_the_listeners_when_a_value_is_not_plain() {
        this.run("var hours = []; clock.onStrike(hour => hours.push(hour));");

        Assertions.assertThrows(IllegalArgumentException.class, () -> this.console.sendEvent("strike", new Object()));
        Assertions.assertTrue(this.console.isListened("strike"));

        this.console.sendEvent("strike", 1);

        Assertions.assertEquals(List.of(1L), this.evaluate("hours"));
    }

    @Test
    void send_event_should_call_the_listeners_until_they_are_removed() {
        this.run("var hours = []; var stop = clock.onStrike(hour => hours.push(hour));");
        this.run("clock.onStrike(hour => { if (hour === 2) { throw new RangeError('two'); } });");
        this.run("clock.onStrike(async hour => { if (hour === 3) { throw new RangeError('three'); } }); clock.onStrike(hour => hours.push(-hour));");

        Assertions.assertTrue(this.console.isListened("strike"));

        this.console.sendEvent("strike", 1);
        this.console.sendEvent("strike", 2);

        String first = this.awaitException();

        this.console.sendEvent("strike", 3);

        String second = this.awaitException();

        Assertions.assertTrue(first.startsWith("RangeError: two"), first);
        Assertions.assertTrue(second.startsWith("RangeError: three"), second);
        Assertions.assertEquals(List.of(1L, -1L, 2L, -2L, 3L, -3L), this.evaluate("hours"));

        this.run("stop();");
        this.console.sendEvent("strike", 4);

        Assertions.assertEquals(-4L, this.evaluate("hours.pop()"));
        Assertions.assertEquals(-3L, this.evaluate("hours.pop()"));
    }

    @Test
    void a_listener_added_after_an_await_receives_the_next_event() {
        this.run("""
                 var seen = [];
                 (async () => {
                     for (;;) {
                         seen.push(await new Promise(resolve => {
                             const stop = clock.onStrike(hour => { stop(); resolve(hour); });
                         }));
                     }
                 })();
                 """);

        this.console.sendEvent("strike", 1);
        this.console.sendEvent("strike", 2);
        this.console.sendEvent("strike", 3);

        Assertions.assertEquals(List.of(1L, 2L, 3L), this.evaluate("seen"));
    }

    @Test
    void an_event_without_listeners_runs_no_script_code() {
        this.run("var stop = clock.onStrike(() => {});");

        ScriptCallUsage before = this.console.getDebugger().getMachine().getLastCallUsage();

        Assertions.assertFalse(this.console.isListened("other"));

        this.console.sendEvent("other", 1);

        Assertions.assertSame(before, this.console.getDebugger().getMachine().getLastCallUsage());

        this.run("stop();");
        this.console.sendEvent("strike");

        Assertions.assertFalse(this.console.isListened("strike"));
    }

    @Test
    void a_listener_that_exceeds_the_budget_is_removed_and_reported() {
        this.run("globalThis.calls = 0; clock.onStrike(() => { calls++; }); clock.onStrike(() => { for (;;) {} });");

        this.console.sendEvent("strike");

        Assertions.assertFalse(this.awaitException().isEmpty());
        Assertions.assertTrue(this.awaitLogLine().startsWith("The listeners of the event strike were removed"));
        Assertions.assertFalse(this.console.isListened("strike"));

        this.console.sendEvent("strike");

        Assertions.assertEquals(1L, this.evaluate("calls"));

        this.run("clock.onStrike(() => { calls = 10; });");
        this.console.sendEvent("strike");

        Assertions.assertEquals(10L, this.evaluate("calls"));
    }

    @Test
    void console_functions_send_log_lines_to_the_client() {
        this.run("""
                 const cyclic = {};
                 cyclic.self = cyclic;
                 console.log('tick', 5, {name: 'a'}, undefined);
                 console.warn(cyclic);
                 console.log('x'.repeat(20000));
                 console.assert(1 > 2, 'order');
                 console.error(new RangeError('far'));
                 """);

        Assertions.assertEquals("tick 5 {\"name\":\"a\"} undefined", this.awaitLogLine());

        Map<String, Object> warning = this.client.awaitEvent("Runtime.consoleAPICalled");

        Assertions.assertEquals("warning", warning.get("type"));
        Assertions.assertEquals("[object Object]",
                                DevToolsClientScenario.asObject(DevToolsClientScenario.asList(warning.get("args")).getFirst()).get("value"));
        Assertions.assertEquals(10_000, this.awaitLogLine().length());
        Assertions.assertEquals("Assertion failed order", this.awaitLogLine());
        Assertions.assertTrue(this.awaitLogLine().startsWith("RangeError: far\n"));
    }

    @Test
    void the_console_works_again_after_a_trap() {
        this.run("globalThis.kept = 7; clock.onStrike(() => { kept++; });");

        Map<String, Object> trapped = this.client.call("Runtime.evaluate", Map.of("expression", "kept = 100; clock.trap()"));

        Assertions.assertNotNull(trapped.get("exceptionDetails"));
        Assertions.assertEquals(7L, this.evaluate("kept"));

        this.console.sendEvent("strike");

        Assertions.assertEquals(8L, this.evaluate("kept"));

        long request = this.postAwaited("clock.wait('a')");

        this.evaluate("1");
        this.pending.getFirst().resolve("back");

        Assertions.assertEquals("back", readValue(this.awaitResult(request)));
    }
}
