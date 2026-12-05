package org.fogofwarlabs.sc4j.engine.mod;

import org.fogofwarlabs.sc4j.engine.file.GameFileFormat;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Names a replay to play and the mod's replay format it is in.
 */
public final class ReplayRequest {
    /**
     * Finds the format of a replay file among a mod's replay formats: the first the file starts like ({@link GameFileFormat#find}).
     *
     * @param file    the replay file
     * @param formats the mod's replay formats ({@link ModRun#getReplayFormats()})
     * @return the created {@link ReplayRequest} instance, or {@code null} if the file is in none of the formats
     * @throws IOException if the file cannot be read
     */
    public static @Nullable ReplayRequest find(@NotNull Path file, @NotNull List<@NotNull GameFileFormat<?>> formats) throws IOException {
        GameFileFormat<?> format = GameFileFormat.find(formats, Files.readAllBytes(file));

        return format == null ? null : new ReplayRequest(file, format);
    }


    private final @NotNull Path file;
    private final @NotNull GameFileFormat<?> format;

    /**
     * Creates a {@link ReplayRequest} instance.
     *
     * @param file   the replay file
     * @param format the format of the replay, one of the mod's replay formats
     */
    public ReplayRequest(@NotNull Path file, @NotNull GameFileFormat<?> format) {
        this.file   = file;
        this.format = format;
    }

    /**
     * @return the replay file
     */
    public @NotNull Path getFile() {
        return this.file;
    }

    /**
     * @return the format of the replay, one of the mod's replay formats
     */
    public @NotNull GameFileFormat<?> getFormat() {
        return this.format;
    }
}
