package org.fogofwarlabs.sc4j.engine.script.inspector;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.engine.script.RequiresWasmtime;
import org.fogofwarlabs.sc4j.engine.script.ScriptDebugger;
import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.engine.script.WasmtimeTestResources;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Tests the Chrome DevTools Protocol of {@link ScriptInspector} with a scripted DevTools client against a debuggable machine: the runtime and
 * debugger domains, the execution contexts and host files of a target, and the attaching and detaching of a target.
 */
@RequiresWasmtime
final class ScriptInspectorTest {
    private static final @NotNull String MAIN_SCRIPT = """
                                                       var counter = 3;
                                                       var state = {name: 'base', items: [1, 2, 3]};
                                                       function helper() {
                                                           return counter * 2;
                                                       }
                                                       function onFrame(frame) {
                                                           if (frame === 3) {
                                                               state.missing.call();
                                                           }
                                                       }
                                                       """;
    private static final @NotNull String UTIL_NAME = "util.js";
    private static final @NotNull String UTIL_SCRIPT = """
                                                       var secret = 42;
                                                       var util = {
                                                           twice: function (value) {
                                                               return value * 2;
                                                           }
                                                       };
                                                       """;
    private static final @NotNull String HOST_NAME = InspectedMachineScenario.HOST_FOLDER + "point.js";
    private static final @NotNull String HOST_SCRIPT = """
                                                       function Point(x, y) {
                                                           this.x = x;
                                                           this.y = y;
                                                       }
                                                       Point.prototype.toString = function () {
                                                           return 'Point(' + this.x + ', ' + this.y + ')';
                                                       };
                                                       Point.prototype.getX = function () {
                                                           return this.x;
                                                       };
                                                       Point.prototype.isOrigin = function () {
                                                           return this.x === 0 && this.y === 0;
                                                       };
                                                       Point.prototype.moved = function (dx) {
                                                           return new Point(this.x + dx, this.y);
                                                       };
                                                       function checkNumber(value) {
                                                           if (typeof value !== 'number') {
                                                               throw new TypeError('not a number');
                                                           }
                                                           return value;
                                                       }
                                                       """;
    private static final @NotNull String STEP_SCRIPT = """
                                                       var total = 0;
                                                       function add(value) {
                                                           var doubled = value * 2;
                                                           total += doubled;
                                                           return total;
                                                       }
                                                       function onFrame(frame) {
                                                           add(frame);
                                                       }
                                                       """;

    private static final long SMALL_STEP_LIMIT = 200_000L;

    private static final int RELEASE_ATTEMPTS = 1_000;

    /**
     * The longest wait for the host's thread of a paused call to end, in milliseconds.
     */
    private static final long CALL_END_MILLIS = 10_000;

    /**
     * A function that lists the property names of an object and its prototypes in groups, as the completion function of DevTools does.
     */
    private static final @NotNull String GET_COMPLETIONS = """
                                                           function getCompletions(type) {
                                                               const result = [];
                                                               for (let object = this; object !== null && object !== undefined; object = Object.getPrototypeOf(object)) {
                                                                   result.push({items: Object.getOwnPropertyNames(object)});
                                                               }
                                                               return result;
                                                           }
                                                           """;
    /**
     * The function of DevTools that groups the indices of a long array into ranges, as DevTools sends it.
     */
    private static final @NotNull String PACK_ARRAY_RANGES = """
                                                             function packArrayRanges(fromIndex, toIndex, bucketThreshold, sparseIterationThreshold) {
                                                                 if (fromIndex === undefined || toIndex === undefined || sparseIterationThreshold === undefined ||
                                                                     bucketThreshold === undefined) {
                                                                     return;
                                                                 }
                                                                 let ownPropertyNames = null;
                                                                 const consecutiveRange = (toIndex - fromIndex >= sparseIterationThreshold) && ArrayBuffer.isView(this);
                                                                 function* arrayIndexes(object) {
                                                                     if (toIndex - fromIndex < sparseIterationThreshold) {
                                                                         for (let i = fromIndex; i <= toIndex; ++i) {
                                                                             if (i in object) {
                                                                                 yield i;
                                                                             }
                                                                         }
                                                                     } else {
                                                                         ownPropertyNames = ownPropertyNames || Object.getOwnPropertyNames(object);
                                                                         for (let i = 0; i < ownPropertyNames.length; ++i) {
                                                                             const name = ownPropertyNames[i];
                                                                             const index = Number(name) >>> 0;
                                                                             if ((String(index)) === name && fromIndex <= index && index <= toIndex) {
                                                                                 yield index;
                                                                             }
                                                                         }
                                                                     }
                                                                 }
                                                                 let count = 0;
                                                                 if (consecutiveRange) {
                                                                     count = toIndex - fromIndex + 1;
                                                                 } else {
                                                                     for (const ignored of arrayIndexes(this)) {
                                                                         ++count;
                                                                     }
                                                                 }
                                                                 let bucketSize = count;
                                                                 if (count <= bucketThreshold) {
                                                                     bucketSize = count;
                                                                 } else {
                                                                     bucketSize = Math.pow(bucketThreshold, Math.ceil(Math.log(count) / Math.log(bucketThreshold)) - 1);
                                                                 }
                                                                 const ranges = [];
                                                                 count = 0;
                                                                 let groupStart = -1;
                                                                 let groupEnd = 0;
                                                                 for (const i of arrayIndexes(this)) {
                                                                     if (groupStart === -1) {
                                                                         groupStart = i;
                                                                     }
                                                                     groupEnd = i;
                                                                     if (++count === bucketSize) {
                                                                         ranges.push([groupStart, groupEnd, count]);
                                                                         count = 0;
                                                                         groupStart = -1;
                                                                     }
                                                                 }
                                                                 if (count > 0) {
                                                                     ranges.push([groupStart, groupEnd, count]);
                                                                 }
                                                                 return {ranges};
                                                             }
                                                             """;

    /**
     * Represents an execution context of the globals that records whether each console call it runs is an inspection.
     */
    private static final class RecordingContext implements ScriptInspectorContext {
        private final @NotNull ScriptInspectorContext global;
        private final @NotNull List<Boolean> inspections;

        private RecordingContext(@NotNull String name) {
            this.global      = ScriptInspectorContext.createGlobal(name);
            this.inspections = new CopyOnWriteArrayList<>();
        }

        /**
         * @return the name of the context
         */
        @Override
        public @NotNull String getName() {
            return this.global.getName();
        }

        /**
         * Runs console code in the scope object of the context. The inspector calls it on the host's thread between the calls of the
         * machine, or on any thread within a pause of the debugger.
         *
         * @param debugger   the debugger of the target's machine
         * @param inspection whether the code only reads values
         * @param call       the code, which operates the debugger
         * @param <T>        the type of the result
         * @return the result of the code
         * @throws ScriptException       if the code runs out of memory or budget
         * @throws IllegalStateException if the machine is closed
         */
        @Override
        public <T> @Nullable T run(@NotNull ScriptDebugger debugger, boolean inspection, @NotNull ConsoleCall<T> call) throws ScriptException {
            this.inspections.add(inspection);

            return this.global.run(debugger, inspection, call);
        }
    }

    private static @NotNull InspectedMachineScenario start() throws IOException, ScriptException {
        return InspectedMachineScenario.start(MAIN_SCRIPT, UTIL_NAME, UTIL_SCRIPT);
    }

    private static int readLineNumber(@NotNull Object location) {
        return ((Number) DevToolsClientScenario.asObject(location).get("lineNumber")).intValue();
    }

    private static @NotNull List<String> readPropertyNames(@NotNull Map<String, Object> properties, @NotNull String key) {
        List<String> names = new ArrayList<>();

        for (Object property : DevToolsClientScenario.asList(properties.get(key))) {
            names.add((String) DevToolsClientScenario.asObject(property).get("name"));
        }

        return names;
    }

    private static @NotNull String readExceptionDescription(@NotNull Map<String, Object> result) {
        Map<String, Object> details = DevToolsClientScenario.asObject(result.get("exceptionDetails"));

        return (String) DevToolsClientScenario.asObject(details.get("exception")).get("description");
    }

    private static @NotNull Map<String, Object> readFirstCallFrame(@NotNull Map<String, Object> details) {
        List<Object> callFrames = DevToolsClientScenario.asList(DevToolsClientScenario.asObject(details.get("stackTrace")).get("callFrames"));

        return DevToolsClientScenario.asObject(callFrames.getFirst());
    }


    @Test
    void runtime_enable_announces_the_default_context_named_after_the_target() throws Exception {
        try (InspectedMachineScenario scenario = start();
             DevToolsClientScenario client = scenario.connect()) {
            client.call("Runtime.enable", Map.of());

            Map<String, Object> context = DevToolsClientScenario.asObject(client.awaitEvent("Runtime.executionContextCreated").get("context"));

            Assertions.assertEquals(InspectedMachineScenario.TARGET_NAME, context.get("name"));
            Assertions.assertEquals(Boolean.TRUE, DevToolsClientScenario.asObject(context.get("auxData")).get("isDefault"));
            Assertions.assertEquals(InspectedMachineScenario.TARGET_NAME,
                                    DevToolsClientScenario.readTargets(scenario.getPort()).getFirst().get("title"));
        }
    }

    @Test
    void the_contexts_of_the_target_run_the_console_code_and_the_inspections() throws Exception {
        RecordingContext first = new RecordingContext("First");
        RecordingContext second = new RecordingContext("Second");

        try (InspectedMachineScenario scenario = InspectedMachineScenario.start(List.of(first, second), MAIN_SCRIPT);
             DevToolsClientScenario client = scenario.connect()) {
            client.call("Runtime.enable", Map.of());

            Map<String, Object> created = DevToolsClientScenario.asObject(client.awaitEvent("Runtime.executionContextCreated").get("context"));
            Map<String, Object> other = DevToolsClientScenario.asObject(client.awaitEvent("Runtime.executionContextCreated").get("context"));

            Assertions.assertEquals("First", created.get("name"));
            Assertions.assertEquals(Boolean.TRUE, DevToolsClientScenario.asObject(created.get("auxData")).get("isDefault"));
            Assertions.assertEquals("Second", other.get("name"));
            Assertions.assertEquals(Boolean.FALSE, DevToolsClientScenario.asObject(other.get("auxData")).get("isDefault"));

            Map<String, Object> inSecond = client.call("Runtime.evaluate", Map.of("expression", "counter", "contextId", other.get("id")));
            Map<String, Object> inspected = client.call("Runtime.evaluate", Map.of("expression", "state.name", "throwOnSideEffect", true));

            Assertions.assertEquals(3L, DevToolsClientScenario.asObject(inSecond.get("result")).get("value"));
            Assertions.assertEquals("base", DevToolsClientScenario.asObject(inspected.get("result")).get("value"));
            Assertions.assertEquals(List.of(false), second.inspections);
            Assertions.assertEquals(List.of(true), first.inspections);
        }
    }

    @Test
    void evaluate_returns_primitives_by_value_and_objects_with_previews() throws Exception {
        try (InspectedMachineScenario scenario = start();
             DevToolsClientScenario client = scenario.connect()) {
            Assertions.assertEquals(4L, client.evaluateValue("counter + 1").get("value"));
            Assertions.assertEquals(6L, client.evaluateValue("helper()").get("value"));
            Assertions.assertEquals(0.5, client.evaluateValue("1 / 2").get("value"));
            Assertions.assertEquals("ab", client.evaluateValue("'a' + 'b'").get("value"));
            Assertions.assertEquals("undefined", client.evaluateValue("undefined").get("type"));
            Assertions.assertEquals("null", client.evaluateValue("null").get("subtype"));
            Assertions.assertEquals("NaN", client.evaluateValue("0 / 0").get("unserializableValue"));
            Assertions.assertEquals("-0", client.evaluateValue("-0").get("unserializableValue"));
            Assertions.assertEquals("10n", client.evaluateValue("10n").get("unserializableValue"));

            Map<String, Object> state = client.evaluateValue("state");
            Map<String, Object> preview = DevToolsClientScenario.asObject(state.get("preview"));

            Assertions.assertEquals("object", state.get("type"));
            Assertions.assertEquals("Object", state.get("className"));
            Assertions.assertNotNull(state.get("objectId"));
            Assertions.assertEquals(List.of("name", "items"), readPropertyNames(preview, "properties"));
            Assertions.assertEquals("Array(3)",
                                    DevToolsClientScenario.asObject(DevToolsClientScenario.asList(preview.get("properties")).get(1)).get("value"));

            Map<String, Object> items = client.evaluateValue("state.items");

            Assertions.assertEquals("array", items.get("subtype"));
            Assertions.assertEquals("Array(3)", items.get("description"));
            Assertions.assertEquals("function", client.evaluateValue("helper").get("type"));

            Map<String, Object> byValue = client.call("Runtime.evaluate", Map.of("expression", "state", "returnByValue", true));

            Assertions.assertEquals(Map.of("name", "base", "items", List.of(1L, 2L, 3L)),
                                    DevToolsClientScenario.asObject(byValue.get("result")).get("value"));
        }
    }

    @Test
    void get_properties_lists_own_properties_the_prototype_and_inherited_accessors() throws Exception {
        try (InspectedMachineScenario scenario = start();
             DevToolsClientScenario client = scenario.connect()) {
            String objectId = (String) client.evaluateValue("state").get("objectId");
            Map<String, Object> properties = client.call("Runtime.getProperties", Map.of("objectId", objectId, "ownProperties", true,
                                                                                         "generatePreview", true));

            Assertions.assertEquals(List.of("name", "items"), readPropertyNames(properties, "result"));
            Assertions.assertEquals(List.of("[[Prototype]]"), readPropertyNames(properties, "internalProperties"));

            Object itemsProperty = DevToolsClientScenario.asList(properties.get("result")).get(1);
            Map<String, Object> items = DevToolsClientScenario.asObject(DevToolsClientScenario.asObject(itemsProperty).get("value"));
            Map<String, Object> elements = client.call("Runtime.getProperties", Map.of("objectId", items.get("objectId"), "ownProperties", true));

            Assertions.assertEquals(List.of("0", "1", "2", "length"), readPropertyNames(elements, "result"));

            String withGetter = (String) client.evaluateValue("Object.create({get doubled() { return 2; }})").get("objectId");
            Map<String, Object> accessors = client.call("Runtime.getProperties", Map.of("objectId", withGetter, "accessorPropertiesOnly", true));

            Assertions.assertTrue(readPropertyNames(accessors, "result").contains("doubled"), accessors::toString);

            client.call("Runtime.releaseObjectGroup", Map.of("objectGroup", "console"));

            Map<String, Object> released = client.send("Runtime.getProperties", Map.of("objectId", objectId, "ownProperties", true));

            Assertions.assertEquals("Could not find object with given id", DevToolsClientScenario.asObject(released.get("error")).get("message"));
        }
    }

    @Test
    void call_function_on_calls_a_declaration_with_this_and_arguments() throws Exception {
        try (InspectedMachineScenario scenario = start();
             DevToolsClientScenario client = scenario.connect()) {
            String objectId = (String) client.evaluateValue("state").get("objectId");
            Map<String, Object> result = client.call("Runtime.callFunctionOn", Map.of(
                    "functionDeclaration", "function (first, second) { return this.items.length + first + second.length; }",
                    "objectId", objectId,
                    "arguments", List.of(Map.of("value", 4), Map.of("value", List.of(1, 2))),
                    "returnByValue", true
            ));

            Assertions.assertEquals(9L, DevToolsClientScenario.asObject(result.get("result")).get("value"));
        }
    }

    @Test
    void completion_lists_the_names_of_the_scripts_and_the_globals() throws Exception {
        try (InspectedMachineScenario scenario = start();
             DevToolsClientScenario client = scenario.connect()) {
            Map<String, Object> scope = client.call("Runtime.evaluate", Map.of("expression", "this", "objectGroup", "completion",
                                                                               "throwOnSideEffect", true));
            String scopeId = (String) DevToolsClientScenario.asObject(scope.get("result")).get("objectId");
            Map<String, Object> result = client.call("Runtime.callFunctionOn", Map.of(
                    "functionDeclaration", GET_COMPLETIONS,
                    "objectId", scopeId,
                    "arguments", List.of(Map.of("value", "object")),
                    "returnByValue", true
            ));
            List<String> names = new ArrayList<>();

            for (Object group : DevToolsClientScenario.asList(DevToolsClientScenario.asObject(result.get("result")).get("value"))) {
                for (Object item : DevToolsClientScenario.asList(DevToolsClientScenario.asObject(group).get("items"))) {
                    names.add((String) item);
                }
            }

            Assertions.assertTrue(names.containsAll(List.of("counter", "helper", "util", "Math")), names::toString);

            Map<String, Object> global = client.call("Runtime.evaluate", Map.of("expression", "globalThis", "objectGroup", "completion",
                                                                                "includeCommandLineAPI", true, "silent", true,
                                                                                "throwOnSideEffect", true, "timeout", 500, "replMode", true));
            String globalId = (String) DevToolsClientScenario.asObject(global.get("result")).get("objectId");
            Map<String, Object> properties = client.call("Runtime.getProperties", Map.of("objectId", globalId, "ownProperties", false,
                                                                                         "accessorPropertiesOnly", false, "generatePreview", false,
                                                                                         "nonIndexedPropertiesOnly", true));

            Assertions.assertTrue(readPropertyNames(properties, "result").containsAll(List.of("counter", "helper", "util", "Math")),
                                  properties::toString);
        }
    }

    @Test
    void array_ranges_of_devtools_group_the_indices_of_a_long_array() throws Exception {
        try (InspectedMachineScenario scenario = start();
             DevToolsClientScenario client = scenario.connect()) {
            String arrayId = (String) client.evaluateValue("var long = []; for (var index = 0; index < 250; index++) { long.push(index); } long")
                                            .get("objectId");
            Map<String, Object> result = client.call("Runtime.callFunctionOn", Map.of(
                    "functionDeclaration", PACK_ARRAY_RANGES,
                    "objectId", arrayId,
                    "arguments", List.of(Map.of("value", 0), Map.of("value", 249), Map.of("value", 100), Map.of("value", 250000)),
                    "returnByValue", true
            ));

            Assertions.assertEquals(Map.of("ranges", List.of(List.of(0L, 99L, 100L), List.of(100L, 199L, 100L), List.of(200L, 249L, 50L))),
                                    DevToolsClientScenario.asObject(result.get("result")).get("value"));
        }
    }

    @Test
    void exceptions_give_the_error_and_its_location() throws Exception {
        try (InspectedMachineScenario scenario = start();
             DevToolsClientScenario client = scenario.connect()) {
            Map<String, Object> typeError = client.evaluate("null.x");

            Assertions.assertTrue(readExceptionDescription(typeError).startsWith("TypeError: "), typeError::toString);

            Map<String, Object> thrown = client.evaluate("throw new RangeError('boom')");
            Map<String, Object> thrownObject = DevToolsClientScenario.asObject(thrown.get("result"));

            Assertions.assertEquals("error", thrownObject.get("subtype"));
            Assertions.assertTrue(((String) thrownObject.get("description")).startsWith("RangeError: boom"), thrownObject::toString);
            Assertions.assertTrue(readExceptionDescription(client.evaluate("1 +* 2")).startsWith("SyntaxError: "));

            Map<String, Object> inScript = client.evaluate("util.twice(Symbol())");
            Map<String, Object> frame = readFirstCallFrame(DevToolsClientScenario.asObject(inScript.get("exceptionDetails")));

            Assertions.assertEquals(UTIL_NAME, frame.get("url"));
            Assertions.assertEquals(3L, frame.get("lineNumber"));
        }
    }

    @Test
    void console_messages_and_errors_of_the_host_become_console_and_exception_events() throws Exception {
        try (InspectedMachineScenario scenario = start();
             DevToolsClientScenario client = scenario.connect()) {
            client.call("Runtime.enable", Map.of());
            scenario.getInspector().sendConsoleMessage(scenario.getTarget(), LogLevel.WARNING, "main.js: frame 2");

            Assertions.assertNotNull(scenario.runFrame(3));

            Map<String, Object> message = client.awaitEvent("Runtime.consoleAPICalled");
            Map<String, Object> argument = DevToolsClientScenario.asObject(DevToolsClientScenario.asList(message.get("args")).getFirst());

            Assertions.assertEquals("warning", message.get("type"));
            Assertions.assertEquals("main.js: frame 2", argument.get("value"));

            Map<String, Object> details = DevToolsClientScenario.asObject(client.awaitEvent("Runtime.exceptionThrown").get("exceptionDetails"));
            String description = (String) DevToolsClientScenario.asObject(details.get("exception")).get("description");

            Assertions.assertEquals(InspectedMachineScenario.MAIN_NAME, details.get("url"));
            Assertions.assertEquals(7L, details.get("lineNumber"));
            Assertions.assertTrue(description.startsWith("TypeError: "), description);
        }
    }

    @Test
    void the_last_result_and_the_declarations_stay_for_the_later_console_code() throws Exception {
        try (InspectedMachineScenario scenario = start();
             DevToolsClientScenario client = scenario.connect()) {
            client.evaluateValue("counter + 4");

            Assertions.assertEquals(70L, client.evaluateValue("$_ * 10").get("value"));
            Assertions.assertEquals(8L, client.evaluateValue("var mine = 4; mine * 2").get("value"));
            Assertions.assertEquals(8L, client.evaluateValue("util.twice(mine)").get("value"));
        }
    }

    @Test
    void side_effect_free_evaluation_runs_only_property_reads() throws Exception {
        try (InspectedMachineScenario scenario = start();
             DevToolsClientScenario client = scenario.connect()) {
            Map<String, Object> read = client.call("Runtime.evaluate", Map.of("expression", "state.items[1]", "throwOnSideEffect", true));
            Map<String, Object> call = client.call("Runtime.evaluate", Map.of("expression", "helper()", "throwOnSideEffect", true));

            Assertions.assertEquals(2L, DevToolsClientScenario.asObject(read.get("result")).get("value"));
            Assertions.assertEquals("EvalError: Possible side-effect in debug-evaluate", readExceptionDescription(call));
        }
    }

    @Test
    void compile_script_distinguishes_incomplete_text_from_errors() throws Exception {
        try (InspectedMachineScenario scenario = start();
             DevToolsClientScenario client = scenario.connect()) {
            Assertions.assertEquals(Map.of(), client.call("Runtime.compileScript", Map.of("expression", "1 + 1", "sourceURL", "",
                                                                                          "persistScript", false)));
            Assertions.assertEquals("SyntaxError: Unexpected end of input",
                                    readExceptionDescription(client.call("Runtime.compileScript", Map.of("expression", "function f() {",
                                                                                                         "sourceURL", "", "persistScript", false))));
            Assertions.assertTrue(readExceptionDescription(client.call("Runtime.compileScript", Map.of("expression", "1 +* 2", "sourceURL", "",
                                                                                                       "persistScript", false)))
                                          .startsWith("SyntaxError: "));
        }
    }

    @Test
    void console_code_over_the_step_limit_ends_and_leaves_the_machine_usable() throws Exception {
        try (InspectedMachineScenario scenario = start();
             DevToolsClientScenario client = scenario.connect()) {
            scenario.getMachine().setBudget(scenario.getMachine().getBudget().withStepLimit(SMALL_STEP_LIMIT));

            Assertions.assertTrue(readExceptionDescription(client.evaluate("while (true) {}")).contains("step limit"));
            Assertions.assertEquals(3L, client.evaluateValue("counter").get("value"));
        }
    }

    @Test
    void debugger_enable_lists_the_scripts_and_their_sources() throws Exception {
        try (InspectedMachineScenario scenario = start();
             DevToolsClientScenario client = scenario.connect()) {
            Assertions.assertNotNull(client.call("Debugger.enable", Map.of()).get("debuggerId"));

            Map<String, Object> main = client.awaitEvent("Debugger.scriptParsed");
            Map<String, Object> util = client.awaitEvent("Debugger.scriptParsed");

            Assertions.assertEquals(InspectedMachineScenario.MAIN_NAME, main.get("url"));
            Assertions.assertEquals(UTIL_NAME, util.get("url"));
            Assertions.assertEquals(6, ((Number) util.get("endLine")).intValue());
            Assertions.assertEquals(UTIL_SCRIPT,
                                    client.call("Debugger.getScriptSource", Map.of("scriptId", util.get("scriptId"))).get("scriptSource"));
            Assertions.assertNotNull(client.send("Debugger.getScriptSource", Map.of("scriptId", "missing")).get("error"));
            Assertions.assertEquals(Map.of("locations", List.of()), client.call("Debugger.getPossibleBreakpoints", Map.of()));
        }
    }

    @Test
    void a_breakpoint_holds_the_call_which_evaluates_in_its_scope_and_steps() throws Exception {
        try (InspectedMachineScenario scenario = InspectedMachineScenario.start(STEP_SCRIPT);
             DevToolsClientScenario client = scenario.connectWithoutPump()) {
            client.call("Debugger.enable", Map.of());

            Map<String, Object> breakpoint = client.call("Debugger.setBreakpointByUrl", Map.of("url", InspectedMachineScenario.MAIN_NAME,
                                                                                               "lineNumber", 3));
            Thread hostThread = Thread.ofPlatform().start(() -> scenario.runFrame(1));

            Map<String, Object> paused = client.awaitEvent("Debugger.paused");
            Map<String, Object> top = DevToolsClientScenario.asObject(DevToolsClientScenario.asList(paused.get("callFrames")).getFirst());
            Map<String, Object> scope = DevToolsClientScenario.asObject(DevToolsClientScenario.asList(top.get("scopeChain")).getFirst());

            Assertions.assertEquals(List.of(breakpoint.get("breakpointId")), paused.get("hitBreakpoints"));
            Assertions.assertEquals("add", top.get("functionName"));
            Assertions.assertEquals(3, readLineNumber(top.get("location")));
            Assertions.assertEquals("local", scope.get("type"));

            Map<String, Object> doubled = client.call("Debugger.evaluateOnCallFrame", Map.of("callFrameId", top.get("callFrameId"),
                                                                                             "expression", "doubled"));

            Assertions.assertEquals(2, ((Number) DevToolsClientScenario.asObject(doubled.get("result")).get("value")).intValue());

            client.call("Debugger.stepOver", Map.of());
            client.awaitEvent("Debugger.resumed");

            Map<String, Object> stepped = client.awaitEvent("Debugger.paused");
            Map<String, Object> next = DevToolsClientScenario.asObject(DevToolsClientScenario.asList(stepped.get("callFrames")).getFirst());

            Assertions.assertEquals(4, readLineNumber(next.get("location")));

            client.call("Debugger.removeBreakpoint", Map.of("breakpointId", breakpoint.get("breakpointId")));
            client.call("Debugger.resume", Map.of());
            client.awaitEvent("Debugger.resumed");
            hostThread.join(CALL_END_MILLIS);

            Assertions.assertFalse(hostThread.isAlive(), "the call ends after the resume");
        }
    }

    @Test
    void a_false_condition_never_pauses_and_console_code_runs_within_a_pause() throws Exception {
        try (InspectedMachineScenario scenario = InspectedMachineScenario.start(STEP_SCRIPT);
             DevToolsClientScenario client = scenario.connectWithoutPump()) {
            client.call("Debugger.enable", Map.of());
            client.call("Debugger.setBreakpointByUrl", Map.of("urlRegex", "^main\\.js$", "lineNumber", 3, "condition", "value === 2"));

            Assertions.assertNull(scenario.runFrame(1));
            Assertions.assertEquals(0, scenario.getTarget().getPauses());

            Thread hostThread = Thread.ofPlatform().start(() -> scenario.runFrame(2));
            Map<String, Object> paused = client.awaitEvent("Debugger.paused");

            Assertions.assertEquals(1, scenario.getTarget().getPauses());
            Assertions.assertEquals(1, DevToolsClientScenario.asList(paused.get("hitBreakpoints")).size());
            Assertions.assertEquals(2L, client.evaluateValue("total").get("value"));

            client.call("Debugger.resume", Map.of());
            client.awaitEvent("Debugger.resumed");
            hostThread.join(CALL_END_MILLIS);

            Assertions.assertFalse(hostThread.isAlive(), "the call ends after the resume");
        }
    }

    @Test
    void a_thrown_error_pauses_until_the_session_closes() throws Exception {
        String main = """
                      function onFrame(frame) {
                          null.x;
                      }
                      """;

        try (InspectedMachineScenario scenario = InspectedMachineScenario.start(main)) {
            Thread hostThread;

            try (DevToolsClientScenario client = scenario.connectWithoutPump()) {
                client.call("Debugger.enable", Map.of());
                client.call("Debugger.setPauseOnExceptions", Map.of("state", "all"));

                hostThread = Thread.ofPlatform().start(() -> scenario.runFrame(1));

                Map<String, Object> paused = client.awaitEvent("Debugger.paused");

                Assertions.assertEquals("exception", paused.get("reason"));
                Assertions.assertEquals("error", DevToolsClientScenario.asObject(paused.get("data")).get("subtype"));
            }

            hostThread.join(CALL_END_MILLIS);

            Assertions.assertFalse(hostThread.isAlive(), "the call ends after the session closed");
        }
    }

    @Test
    void a_breakpoint_on_a_line_without_code_sits_on_the_next_line_with_code() throws Exception {
        String main = """
                      var total = 0;
                      function add(value) {
                      
                          total += value;
                          return total;
                      }
                      function onFrame(frame) {
                          add(frame);
                      }
                      """;

        try (InspectedMachineScenario scenario = InspectedMachineScenario.start(main);
             DevToolsClientScenario client = scenario.connectWithoutPump()) {
            client.call("Debugger.enable", Map.of());

            Map<String, Object> byUrl = client.call("Debugger.setBreakpointByUrl", Map.of("url", InspectedMachineScenario.MAIN_NAME,
                                                                                          "lineNumber", 2));
            Map<String, Object> byPattern = client.call("Debugger.setBreakpointByUrl", Map.of("urlRegex", "^main\\.js$", "lineNumber", 3));
            Map<String, Object> past = client.call("Debugger.setBreakpointByUrl", Map.of("url", InspectedMachineScenario.MAIN_NAME,
                                                                                         "lineNumber", 40));

            Assertions.assertEquals(3, readLineNumber(DevToolsClientScenario.asList(byUrl.get("locations")).getFirst()));
            Assertions.assertEquals(3, readLineNumber(DevToolsClientScenario.asList(byPattern.get("locations")).getFirst()));
            Assertions.assertEquals(List.of(), past.get("locations"));

            Thread hostThread = Thread.ofPlatform().start(() -> scenario.runFrame(1));
            Map<String, Object> paused = client.awaitEvent("Debugger.paused");
            Map<String, Object> top = DevToolsClientScenario.asObject(DevToolsClientScenario.asList(paused.get("callFrames")).getFirst());

            Assertions.assertEquals(List.of(byUrl.get("breakpointId"), byPattern.get("breakpointId")), paused.get("hitBreakpoints"));
            Assertions.assertEquals(3, readLineNumber(top.get("location")));

            client.call("Debugger.resume", Map.of());
            client.awaitEvent("Debugger.resumed");
            hostThread.join(CALL_END_MILLIS);

            Assertions.assertFalse(hostThread.isAlive(), "the call ends after the resume");
        }
    }

    @Test
    void the_host_files_stay_out_of_stacks_and_describe_host_objects() throws Exception {
        String main = """
                      var point = new Point(2, 0);
                      function scaled(value) {
                          return checkNumber(value) * 2;
                      }
                      """;

        try (InspectedMachineScenario scenario = InspectedMachineScenario.start(main, HOST_NAME, HOST_SCRIPT);
             DevToolsClientScenario client = scenario.connect()) {
            Map<String, Object> point = client.evaluateValue("point");
            Map<String, Object> preview = DevToolsClientScenario.asObject(point.get("preview"));

            Assertions.assertEquals("Point(2, 0)", point.get("description"));
            Assertions.assertEquals(List.of("getX()", "isOrigin()"), readPropertyNames(preview, "properties"));

            Map<String, Object> properties = client.call("Runtime.getProperties", Map.of("objectId", point.get("objectId"), "ownProperties", true));

            Assertions.assertEquals(List.of("getX()", "isOrigin()", "[[Prototype]]"), readPropertyNames(properties, "internalProperties"));

            Map<String, Object> failed = client.evaluate("scaled('a')");
            Map<String, Object> frame = readFirstCallFrame(DevToolsClientScenario.asObject(failed.get("exceptionDetails")));
            String description = readExceptionDescription(failed);

            Assertions.assertEquals(InspectedMachineScenario.MAIN_NAME, frame.get("url"));
            Assertions.assertEquals(2L, frame.get("lineNumber"));
            Assertions.assertTrue(description.startsWith("TypeError: not a number"), description);
            Assertions.assertFalse(description.contains(InspectedMachineScenario.HOST_FOLDER), description);
        }
    }

    @Test
    void a_detached_target_leaves_the_sessions_until_it_is_attached_again() throws Exception {
        try (InspectedMachineScenario scenario = start();
             DevToolsClientScenario client = scenario.connect()) {
            client.call("Runtime.enable", Map.of());

            Map<String, Object> first = DevToolsClientScenario.asObject(client.awaitEvent("Runtime.executionContextCreated").get("context"));

            scenario.getInspector().detach(scenario.getTarget());
            client.awaitEvent("Runtime.executionContextsCleared");

            Assertions.assertNull(scenario.getInspector().findTarget());
            Assertions.assertEquals("Error: No script machine is attached.",
                                    readExceptionDescription(client.call("Runtime.evaluate", Map.of("expression", "1"))));
            Assertions.assertEquals(InspectedMachineScenario.INSPECTOR_NAME,
                                    DevToolsClientScenario.readTargets(scenario.getPort()).getFirst().get("title"));

            Assertions.assertTrue(scenario.getInspector().attach(scenario.getTarget()));

            Map<String, Object> second = DevToolsClientScenario.asObject(client.awaitEvent("Runtime.executionContextCreated").get("context"));

            Assertions.assertNotEquals(first.get("id"), second.get("id"));
            Assertions.assertEquals(3L, client.evaluateValue("counter").get("value"));
        }
    }

    @Test
    void requests_without_a_target_are_answered_at_once() throws Exception {
        ScriptInspector inspector = new ScriptInspector(InspectedMachineScenario.INSPECTOR_NAME, WasmtimeTestResources.getWork());
        int port = inspector.start(0);

        try (DevToolsClientScenario client = DevToolsClientScenario.connect(port, () -> {
        })) {
            Assertions.assertEquals("Error: No script machine is attached.",
                                    readExceptionDescription(client.call("Runtime.evaluate", Map.of("expression", "1"))));
        } finally {
            inspector.stop();
        }
    }

    @Test
    void a_request_that_the_host_does_not_run_ends_with_an_error_after_the_timeout() throws Exception {
        try (InspectedMachineScenario scenario = start();
             DevToolsClientScenario client = scenario.connectWithoutPump()) {
            scenario.getInspector().setRequestTimeout(Duration.ofMillis(1));

            Assertions.assertEquals("Error: The host ran no requests: it is paused or has ended.",
                                    readExceptionDescription(client.call("Runtime.evaluate", Map.of("expression", "counter"))));
        }
    }

    @Test
    void an_awaited_promise_answers_when_it_settles() throws Exception {
        String main = """
                      var pending = [];
                      function wait(name) {
                          return new Promise((resolve, reject) => pending.push({name: name, resolve: resolve, reject: reject}));
                      }
                      function onFrame(frame) {
                          var first = pending.shift();
                          if (frame < 0) {
                              first.reject(new RangeError(first.name + ' failed'));
                          } else {
                              first.resolve({name: first.name, frame: frame});
                          }
                      }
                      """;

        try (InspectedMachineScenario scenario = InspectedMachineScenario.start(main);
             DevToolsClientScenario client = scenario.connect()) {
            long fulfilled = client.post("Runtime.evaluate", Map.of("expression", "wait('a')", "awaitPromise", true, "returnByValue", true));
            long rejected = client.post("Runtime.callFunctionOn", Map.of("functionDeclaration", "async function () { return (await wait('b')).name; }",
                                                                         "executionContextId", 1, "awaitPromise", true));

            Map<String, Object> plain = client.call("Runtime.evaluate", Map.of("expression", "5", "awaitPromise", true));
            Map<String, Object> resolved = client.call("Runtime.evaluate", Map.of("expression", "Promise.resolve(6)", "awaitPromise", true));

            Assertions.assertEquals(5L, DevToolsClientScenario.asObject(plain.get("result")).get("value"));
            Assertions.assertEquals(6L, DevToolsClientScenario.asObject(resolved.get("result")).get("value"));
            Assertions.assertFalse(client.isAnswered(fulfilled));

            Assertions.assertNull(scenario.runFrame(7));

            Map<String, Object> value = DevToolsClientScenario.asObject(client.awaitAnswer(fulfilled).get("result"));

            Assertions.assertEquals(Map.of("name", "a", "frame", 7L), DevToolsClientScenario.asObject(value.get("result")).get("value"));
            Assertions.assertFalse(client.isAnswered(rejected));

            Assertions.assertNull(scenario.runFrame(-1));

            String description = readExceptionDescription(DevToolsClientScenario.asObject(client.awaitAnswer(rejected).get("result")));

            Assertions.assertTrue(description.startsWith("RangeError: b failed"), description);
        }
    }

    @Test
    void an_awaited_promise_ends_with_the_target() throws Exception {
        try (InspectedMachineScenario scenario = start();
             DevToolsClientScenario client = scenario.connect()) {
            Map<String, Object> parameters = Map.of("expression", "globalThis.open = Promise.withResolvers(); open.promise", "awaitPromise", true);
            long detached = client.post("Runtime.evaluate", parameters);

            client.evaluateValue("counter");
            scenario.getInspector().detach(scenario.getTarget());

            Assertions.assertEquals("The script machine was detached.",
                                    DevToolsClientScenario.asObject(client.awaitAnswer(detached).get("error")).get("message"));

            scenario.getInspector().attach(scenario.getTarget());

            long reset = client.post("Runtime.evaluate", parameters);

            client.evaluateValue("counter");
            scenario.getMachine().defineFunction("trap", 0, call -> {
                throw Exceptions.newIllegalStateException("The host failed.");
            });

            Assertions.assertThrows(ScriptException.class, () -> scenario.getMachine().call("trap"));
            Assertions.assertEquals("The script machine was reset.",
                                    DevToolsClientScenario.asObject(client.awaitAnswer(reset).get("error")).get("message"));
        }
    }

    @Test
    void an_awaited_promise_that_is_garbage_collected_answers_an_error() throws Exception {
        try (InspectedMachineScenario scenario = start();
             DevToolsClientScenario client = scenario.connect()) {
            Map<String, Object> answer = client.send("Runtime.evaluate", Map.of("expression", "new Promise(() => {})", "awaitPromise", true));

            Assertions.assertEquals("The promise was garbage-collected before it settled.",
                                    DevToolsClientScenario.asObject(answer.get("error")).get("message"));
        }
    }

    @Test
    void return_by_value_answers_an_error_for_values_without_json_text() throws Exception {
        try (InspectedMachineScenario scenario = start();
             DevToolsClientScenario client = scenario.connect()) {
            for (String expression : List.of("(() => { const value = {}; value.self = value; return value; })()", "helper", "Symbol('a')",
                                             "({toJSON() { throw new Error('no'); }})")) {
                Map<String, Object> answer = client.send("Runtime.evaluate", Map.of("expression", expression, "returnByValue", true));

                Assertions.assertEquals("Object couldn't be returned by value",
                                        DevToolsClientScenario.asObject(answer.get("error")).get("message"), expression);
            }

            Map<String, Object> missing = client.call("Runtime.evaluate", Map.of("expression", "undefined", "returnByValue", true));
            Map<String, Object> bigInt = client.call("Runtime.evaluate", Map.of("expression", "10n", "returnByValue", true));

            Assertions.assertEquals(Map.of("type", "undefined"), missing.get("result"));
            Assertions.assertEquals("10n", DevToolsClientScenario.asObject(bigInt.get("result")).get("unserializableValue"));
        }
    }

    @Test
    void domain_requests_run_after_the_end_of_a_pause() throws Exception {
        List<String> handled = new CopyOnWriteArrayList<>();

        try (InspectedMachineScenario scenario = InspectedMachineScenario.start(STEP_SCRIPT);
             DevToolsClientScenario client = scenario.connectWithoutPump()) {
            scenario.getInspector().addDomain(new ScriptInspectorDomain() {
                @Override
                public @NotNull String getName() {
                    return "Clock";
                }

                @Override
                public void handleRequest(@NotNull ScriptInspectorRequest request) {
                    handled.add(request.getMethod());
                    request.reply(Map.of());
                }
            });

            client.call("Debugger.enable", Map.of());
            client.call("Debugger.setBreakpointByUrl", Map.of("urlRegex", "^main\\.js$", "lineNumber", 3));

            Thread hostThread = Thread.ofPlatform().start(() -> scenario.runFrame(2));

            client.awaitEvent("Debugger.paused");

            long first = client.post("Clock.first", Map.of());
            long second = client.post("Clock.second", Map.of());

            Assertions.assertEquals(0L, client.evaluateValue("total").get("value"));
            Assertions.assertFalse(client.isAnswered(first));
            Assertions.assertEquals(List.of(), handled);

            client.call("Debugger.resume", Map.of());
            hostThread.join(CALL_END_MILLIS);
            scenario.pump();

            client.awaitAnswer(first);
            client.awaitAnswer(second);

            Assertions.assertEquals(List.of("first", "second"), handled);
        }
    }

    @Test
    void the_objects_of_a_closed_connection_are_released() throws Exception {
        try (InspectedMachineScenario scenario = start();
             DevToolsClientScenario other = scenario.connect()) {
            try (DevToolsClientScenario client = scenario.connect()) {
                String expression = "(() => { const held = {}; globalThis.reference = new WeakRef(held); return held; })()";

                client.call("Runtime.evaluate", Map.of("expression", expression));

                Assertions.assertEquals(Boolean.TRUE, other.evaluateValue("reference.deref() !== undefined").get("value"));
            }

            Map<String, Object> released = Map.of();

            for (int attempt = 0; attempt < RELEASE_ATTEMPTS && !Boolean.TRUE.equals(released.get("value")); attempt++) {
                released = other.evaluateValue("reference.deref() === undefined");
            }

            Assertions.assertEquals(Boolean.TRUE, released.get("value"));
        }
    }
}
