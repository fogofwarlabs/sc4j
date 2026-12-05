package org.fogofwarlabs.sc4j.engine.file;

import org.jetbrains.annotations.NotNull;

/**
 * Creates a mod's {@link GameFileFormat} once the run's session identity is known: a mod registers it while its registration is open
 * ({@code ModRegistration#registerReplayFormat} or {@code ModRegistration#registerSaveFormat} of the mod API), before the runtime computes
 * the identity, and the runtime hands the created format to the mod's application ({@code ModRun#getReplayFormats()},
 * {@code ModRun#getSaveFormats()}). The factory gets the run's context: the identity, the game definition and the mod's resources.
 */
@FunctionalInterface
public interface GameFileFormatFactory {
    /**
     * Creates the format of a run.
     *
     * @param context the identity of the running mod, which the engine formats record and require, the definition of its games and its resources
     * @return the created format
     */
    @NotNull GameFileFormat<?> createFormat(@NotNull GameFileContext context);
}
