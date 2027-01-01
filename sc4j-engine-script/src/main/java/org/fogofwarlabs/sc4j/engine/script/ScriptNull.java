package org.fogofwarlabs.sc4j.engine.script;

import org.jetbrains.annotations.NotNull;

/**
 * Represents the script value {@code null} on the host side, where a Java {@code null} is {@code undefined}: in the results of
 * {@link ScriptMachine#evaluate} and {@link ScriptMachine#call}, in their arguments, in the arguments and results of host functions and in the
 * values that {@link ScriptCall#findPlainValue} reads, inside arrays and objects too.
 */
public final class ScriptNull {
    /**
     * The one instance, the script value {@code null}.
     */
    public static final @NotNull ScriptNull INSTANCE = new ScriptNull();

    private ScriptNull() {
    }

    /**
     * @return the text {@code null}
     */
    @Override
    public @NotNull String toString() {
        return "null";
    }
}
