package org.fogofwarlabs.sc4j.engine.script.inspector;

import org.fogofwarlabs.sc4j.engine.script.ScriptDebugValue;
import org.fogofwarlabs.sc4j.engine.script.ScriptDebugger;
import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Represents an execution context of a {@link ScriptInspectorTarget}: the name that DevTools shows in its list of contexts, and the scope object
 * that console code of the context runs in ({@link ScriptDebugger#evaluate(ScriptDebugValue, ScriptDebugValue, String)}). Names resolve in the
 * scope first; a host gives its own console bindings as properties of the scope. The console keeps the declarations of its code for the later
 * code of the same scope, and the last result of the console is {@code $_} of the scope. {@code typeof} of a name that does not exist throws a
 * {@code ReferenceError} if the scope is not the global object.
 * <p>
 * A call for an inspection only reads values: property lists, previews, evaluations without side effects and breakpoint conditions. A context
 * may run it in a way that cannot change the script state.
 */
public interface ScriptInspectorContext {
    /**
     * Represents console code that runs in the scope object of a context.
     *
     * @param <T> the type of the result
     */
    @FunctionalInterface
    interface ConsoleCall<T> {
        /**
         * Runs the code.
         *
         * @param scope the scope object of the context, which the context releases after the call
         * @return the result
         * @throws ScriptException if the code runs out of memory or budget
         */
        @Nullable T run(@NotNull ScriptDebugValue scope) throws ScriptException;
    }


    /**
     * Creates a context whose scope object is the global object: console code reads and changes the globals, and its declarations and its
     * last result become globals.
     *
     * @param name the name of the context
     * @return the created {@link ScriptInspectorContext} instance
     */
    static @NotNull ScriptInspectorContext createGlobal(@NotNull String name) {
        return new GlobalInspectorContext(name);
    }


    /**
     * @return the name of the context
     */
    @NotNull String getName();

    /**
     * Runs console code in the scope object of the context. The inspector calls it on the host's thread between the calls of the machine, or
     * on any thread within a pause of the debugger.
     *
     * @param debugger   the debugger of the target's machine
     * @param inspection whether the code only reads values
     * @param call       the code, which operates the debugger
     * @param <T>        the type of the result
     * @return the result of the code
     * @throws ScriptException       if the code runs out of memory or budget
     * @throws IllegalStateException if the machine is closed
     */
    <T> @Nullable T run(@NotNull ScriptDebugger debugger, boolean inspection, @NotNull ConsoleCall<T> call) throws ScriptException;
}
