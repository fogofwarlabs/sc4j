package org.fogofwarlabs.sc4j.manifest;

import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.jetbrains.annotations.NotNull;

/**
 * Describes a folder of a mod's storage that the launcher offers to open, an entry of the manifest's {@code folders}: the folder id, its
 * path below the mod's storage folder and the label of its button.
 */
public final class ModFolder {
    private final @NotNull String id;
    private final @NotNull String path;
    private final @NotNull LocalizedText label;

    /**
     * Creates a {@link ModFolder} instance.
     *
     * @param id    the folder id: a letter followed by letters, digits, {@code _} or {@code -}
     * @param path  the relative path below the mod's storage folder, its segments separated by {@code /}, such as {@code maps} or {@code replays/auto}
     * @param label the label of the launcher's button that opens the folder
     */
    public ModFolder(@NotNull String id, @NotNull String path, @NotNull LocalizedText label) {
        this.id    = id;
        this.path  = path;
        this.label = label;
    }

    /**
     * @return the folder id ({@code id}): a letter followed by letters, digits, {@code _} or {@code -}
     */
    public @NotNull String getId() {
        return this.id;
    }

    /**
     * @return the relative path below the mod's storage folder ({@code path}), normalized, its segments separated by {@code /}
     */
    public @NotNull String getPath() {
        return this.path;
    }

    /**
     * @return the label of the launcher's button that opens the folder ({@code label})
     */
    public @NotNull LocalizedText getLabel() {
        return this.label;
    }
}
