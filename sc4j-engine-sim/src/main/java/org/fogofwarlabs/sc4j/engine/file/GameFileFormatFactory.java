package org.fogofwarlabs.sc4j.engine.file;

import org.jetbrains.annotations.NotNull;

/**
 * Creates a mod's {@link GameFileFormat} once the run's session identity is known. A mod registers the factory before the identity is
 * computed ({@code ModRegistration#registerReplayFormat}, {@code ModRegistration#registerSaveFormat}).
 */
@FunctionalInterface
public interface GameFileFormatFactory {
    /**
     * Creates the format of a run.
     *
     * @param context the context of the run
     * @return the created format
     */
    @NotNull GameFileFormat<?> createFormat(@NotNull GameFileContext context);
}
