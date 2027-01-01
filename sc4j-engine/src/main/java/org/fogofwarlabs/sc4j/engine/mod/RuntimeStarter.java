package org.fogofwarlabs.sc4j.engine.mod;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.permission.OpenToMods;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.List;

/**
 * Starts the runtime again with the running mod, such as a mod tool that shows a map it packed. The mod gives only its own arguments; the engine sets
 * everything else, and the new run has the permissions this run has. Only a tool's run can start another one.
 */
@FunctionalInterface
public interface RuntimeStarter {
    /**
     * Returns the starter of a run that cannot start runtimes: every start fails.
     *
     * @return the unavailable starter
     */
    static @NotNull RuntimeStarter unavailable() {
        return modArguments -> {
            throw Exceptions.newUnsupportedOperationException("Only a tool can start the mod again.");
        };
    }

    /**
     * Starts a run that shares the console of this one.
     *
     * @param modArguments the arguments of the mod in the new run ({@link ModContext#getArguments()}); a path in them is no permission
     * @return the started run
     * @throws IOException                   if the process cannot be started
     * @throws UnsupportedOperationException if this run cannot start runtimes
     */
    @OpenToMods("Starts only this mod again, with what this run may do.")
    @NotNull StartedRuntime start(@NotNull List<@NotNull String> modArguments) throws IOException;
}
