package org.fogofwarlabs.sc4j.engine.mod;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.engine.file.GameFileFormat;
import org.fogofwarlabs.sc4j.engine.file.GameFileLibrary;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;

/**
 * Names a replay to play and the mod's replay format it is in.
 */
public final class ReplayRequest {
    /**
     * Finds the format of a replay file among a mod's replay formats: the first the file starts like ({@link GameFileFormat#find}).
     *
     * @param file    the replay file
     * @param formats the mod's replay formats ({@link GameFileLibrary#getFormats()})
     * @return the created {@link ReplayRequest} instance, or {@code null} if the file is in none of the formats
     * @throws IOException if the file cannot be read
     */
    public static @Nullable ReplayRequest find(@NotNull LocalFile file,
                                               @NotNull List<? extends @NotNull GameFileFormat<?>> formats) throws IOException {
        GameFileFormat<?> format = GameFileFormat.find(formats, file.readAllBytes());

        return format == null ? null : new ReplayRequest(file, format);
    }


    private final @NotNull LocalFile file;
    private final @NotNull GameFileFormat<?> format;

    /**
     * Creates a {@link ReplayRequest} instance.
     *
     * @param file   the replay file
     * @param format the format of the replay, one of the mod's replay formats
     */
    public ReplayRequest(@NotNull LocalFile file, @NotNull GameFileFormat<?> format) {
        this.file   = file;
        this.format = format;
    }

    /**
     * @return the replay file
     */
    public @NotNull LocalFile getFile() {
        return this.file;
    }

    /**
     * @return the format of the replay, one of the mod's replay formats
     */
    public @NotNull GameFileFormat<?> getFormat() {
        return this.format;
    }
}
