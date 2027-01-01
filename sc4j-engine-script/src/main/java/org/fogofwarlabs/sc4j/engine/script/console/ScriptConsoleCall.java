package org.fogofwarlabs.sc4j.engine.script.console;

import org.fogofwarlabs.sc4j.engine.script.ScriptCall;
import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Represents one call of a promise function ({@link ScriptConsoleOperation}), valid only while {@link ScriptConsoleOperation#start} runs. It
 * finds the conditions of the console that the arguments refer to.
 */
public final class ScriptConsoleCall {
    private final @NotNull ScriptConsole console;
    private final @NotNull ScriptCall arguments;

    /**
     * Creates a {@link ScriptConsoleCall} instance.
     *
     * @param console   the console
     * @param arguments the arguments of the call
     */
    ScriptConsoleCall(@NotNull ScriptConsole console, @NotNull ScriptCall arguments) {
        this.console   = console;
        this.arguments = arguments;
    }

    /**
     * @return the arguments of the call
     */
    public @NotNull ScriptCall getArguments() {
        return this.arguments;
    }


    /**
     * Finds the condition of an argument that is the id of a condition, as {@code sc4j.addCondition} returns it.
     *
     * @param index the argument index
     * @return the condition, or {@code null} if the argument is {@code null}
     * @throws ScriptException if the argument is neither {@code null} nor the id of a condition of the console
     */
    public @Nullable ScriptConsoleCondition findCondition(int index) throws ScriptException {
        if (this.arguments.isNull(index)) {
            return null;
        }

        ScriptConsoleCondition condition = this.console.findCondition(this.arguments.getInt(index));

        if (condition == null) {
            throw ScriptException.newTypeError("{0}: argument {1} is not the id of a condition", this.arguments.getFunctionName(), index);
        }

        return condition;
    }
}
