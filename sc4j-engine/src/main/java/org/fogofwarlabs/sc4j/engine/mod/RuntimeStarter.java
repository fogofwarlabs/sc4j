package org.fogofwarlabs.sc4j.engine.mod;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHostOptions;
import org.fogofwarlabs.sc4j.install.runtime.RuntimeCommand;
import org.fogofwarlabs.sc4j.install.runtime.RuntimeProcess;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Creates the commands of new runs of the runtime with the running mod, such as a mod tool that starts the game on a map it prepared: the
 * runtime program the running runtime was started with, the install, the mod and the mod's files, then the given mod arguments. The mod
 * starts the command with {@link RuntimeProcess}.
 * <p>
 * The host that runs the mod sets it ({@link ModHostOptions.Builder#setRuntimeStarter}); a mod host without one has the unavailable starter
 * ({@link #unavailable()}).
 */
@FunctionalInterface
public interface RuntimeStarter {
    /**
     * Returns the starter of a run that cannot start runtimes: every command it is asked for fails.
     *
     * @return the unavailable starter
     */
    static @NotNull RuntimeStarter unavailable() {
        return modArguments -> {
            throw Exceptions.newUnsupportedOperationException("This run starts no runtime.");
        };
    }

    /**
     * Creates the command of a new run of the runtime with the running mod. The arguments of the returned builder end with the mod arguments;
     * the caller adds JVM options and environment variables and may change the working folder, which is the install folder.
     *
     * @param modArguments the arguments of the mod in the new run, which only the mod interprets
     * @return the created {@link RuntimeCommand.Builder} instance
     * @throws UnsupportedOperationException if the run cannot start runtimes
     */
    @NotNull RuntimeCommand.Builder createCommand(@NotNull List<@NotNull String> modArguments);
}
