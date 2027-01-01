package org.fogofwarlabs.sc4j.engine.file;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.jetbrains.annotations.NotNull;

import java.time.Instant;

/**
 * Describes one stored game file that a format of a mod reads: a replay or a saved game, with the summary the format read from it
 * ({@link GameFileLibrary#list()}).
 */
public final class GameFileEntry {
    private final @NotNull LocalFile file;
    private final @NotNull String formatName;
    private final @NotNull Instant modifiedTime;
    private final @NotNull GameFileSummary summary;

    /**
     * Creates a {@link GameFileEntry} instance.
     *
     * @param file         the file
     * @param formatName   the name of the format that reads it
     * @param modifiedTime the time the file was last written
     * @param summary      what the format read of the file
     */
    public GameFileEntry(@NotNull LocalFile file, @NotNull String formatName, @NotNull Instant modifiedTime, @NotNull GameFileSummary summary) {
        this.file         = file;
        this.formatName   = formatName;
        this.modifiedTime = modifiedTime;
        this.summary      = summary;
    }

    /**
     * @return the file
     */
    public @NotNull LocalFile getFile() {
        return this.file;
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
     * @return what the format read of the file: map, tick, players and session members
     */
    public @NotNull GameFileSummary getSummary() {
        return this.summary;
    }

    /**
     * @return the time the game was recorded or saved: the time the file holds, else the time the file was last written
     */
    public @NotNull Instant getRecordingTime() {
        long recordingMillis = this.summary.getRecordingMillis();

        return recordingMillis != GameFileSummary.NO_RECORDING_TIME ? Instant.ofEpochMilli(recordingMillis) : this.modifiedTime;
    }
}
