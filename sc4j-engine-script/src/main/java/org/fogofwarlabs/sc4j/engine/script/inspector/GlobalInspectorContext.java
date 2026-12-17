package org.fogofwarlabs.sc4j.engine.script.inspector;

import org.fogofwarlabs.sc4j.engine.script.ScriptDebugValue;
import org.fogofwarlabs.sc4j.engine.script.ScriptDebugger;
import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Represents an execution context whose scope object is the global object ({@link ScriptInspectorContext#createGlobal}).
 */
final class GlobalInspectorContext implements ScriptInspectorContext {
    private final @NotNull String name;

    /**
     * Creates a {@link GlobalInspectorContext} instance.
     *
     * @param name the name of the context
     */
    GlobalInspectorContext(@NotNull String name) {
        this.name = name;
    }

    /**
     * @return the name of the context
     */
    @Override
    public @NotNull String getName() {
        return this.name;
    }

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
    @Override
    public <T> @Nullable T run(@NotNull ScriptDebugger debugger, boolean inspection, @NotNull ConsoleCall<T> call) throws ScriptException {
        ScriptDebugValue scope = debugger.getGlobalObject();

        try {
            return call.run(scope);
        } finally {
            debugger.release(scope);
        }
    }
}
