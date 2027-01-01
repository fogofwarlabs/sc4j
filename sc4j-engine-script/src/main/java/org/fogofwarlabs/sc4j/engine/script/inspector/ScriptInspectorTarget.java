package org.fogofwarlabs.sc4j.engine.script.inspector;

import org.fogofwarlabs.sc4j.engine.script.ScriptDebugger;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Map;

/**
 * Represents a debuggable machine that a host attaches to a {@link ScriptInspector}: its name, its debugger, the sources of its script files,
 * the execution contexts of its console and the files of the host's own code.
 * <p>
 * The files of the host's own code, such as a library that wraps the host functions, stay out of the stacks of errors. An object whose
 * {@code toString} such a file defines is a host object: DevTools describes it by its {@code toString} and shows, as its preview and its
 * internal properties, the values of its methods of such files that take no parameters and whose names are {@code exists} or start with
 * {@code get}, {@code is} or {@code has} and a capital letter.
 * <p>
 * The inspector calls the methods from any thread, {@link #onPaused()} on the thread of the machine; their values stay the same while the target
 * is attached.
 */
public interface ScriptInspectorTarget {
    /**
     * @return the name of the target, the title of its entry in the discovery list of DevTools
     */
    @NotNull String getName();

    /**
     * @return the debugger of the machine
     */
    @NotNull ScriptDebugger getDebugger();

    /**
     * @return the sources of the script files that DevTools lists and sets breakpoints in, by file name as the machine evaluated them
     */
    @NotNull Map<String, String> getSources();

    /**
     * @return the execution contexts of the console, the default one first; by default one context of the globals named after the target
     */
    default @NotNull List<ScriptInspectorContext> getContexts() {
        return List.of(ScriptInspectorContext.createGlobal(this.getName()));
    }

    /**
     * Checks whether a file belongs to the host's own code.
     *
     * @param fileName the file name, as the machine evaluated the file
     * @return {@code true} if the file is of the host's own code, {@code false} otherwise; by default {@code false}
     */
    default boolean isHostFile(@NotNull String fileName) {
        return false;
    }


    /**
     * Called when the debugger pauses the machine, on the thread of the machine and before the connections receive the pause. A breakpoint whose
     * condition is {@code false} does not pause. The call of the machine continues after the pause, so its duration includes the pause. The default
     * does nothing.
     */
    default void onPaused() {
    }
}
