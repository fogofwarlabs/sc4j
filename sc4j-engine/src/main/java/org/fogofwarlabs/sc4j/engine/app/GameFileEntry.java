package org.fogofwarlabs.sc4j.engine.app;

import org.fogofwarlabs.sc4j.engine.file.GameFileSummary;
import org.jetbrains.annotations.NotNull;

import java.nio.file.Path;
import java.time.Instant;

/**
 * Describes one stored game file a mod's registered format reads: a replay or a saved game, with the summary its format read from the file's
 * header and the time the file was last written.
 */
public final class GameFileEntry {
    private final @NotNull Path path;
    private final @NotNull String formatName;
    private final @NotNull Instant modifiedTime;
    private final @NotNull GameFileSummary summary;

    /**
     * Creates a {@link GameFileEntry} instance.
     *
     * @param path         the file
     * @param formatName   the name of the format that reads it
     * @param modifiedTime the time the file was last written
     * @param summary      what the format read of the file: map, tick and players
     */
    public GameFileEntry(@NotNull Path path, @NotNull String formatName, @NotNull Instant modifiedTime, @NotNull GameFileSummary summary) {
        this.path         = path;
        this.formatName   = formatName;
        this.modifiedTime = modifiedTime;
        this.summary      = summary;
    }

    /**
     * @return the file
     */
    public @NotNull Path getPath() {
        return this.path;
    }

    /**
     * @return the name of the format that reads the file
     */
    public @NotNull String getFormatName() {
        return this.formatName;
    }

    /**
     * @return the time the file was last written
     */
    public @NotNull Instant getModifiedTime() {
        return this.modifiedTime;
    }

    /**
     * @return what the format read of the file: map, tick and players
     */
    public @NotNull GameFileSummary getSummary() {
        return this.summary;
    }
}
