package org.fogofwarlabs.sc4j.engine.script.console;

import org.jetbrains.annotations.NotNull;

/**
 * Defines namespaces and preludes of a {@link ScriptConsole}. A console can have more than one API; all namespaces and preludes are in the same
 * script machine.
 */
@FunctionalInterface
public interface ScriptConsoleApi {
    /**
     * Adds the namespaces, functions and preludes of the API to the definition of a console.
     *
     * @param definition the definition of the console
     */
    void define(@NotNull ScriptConsoleDefinition definition);
}
