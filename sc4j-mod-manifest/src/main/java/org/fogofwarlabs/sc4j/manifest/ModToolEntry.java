package org.fogofwarlabs.sc4j.manifest;

import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Describes a mod tool, an entry of the manifest's {@code tools}: the tool id and its description. The runtime runs the tool the mod
 * registers under the same id ({@code --tool <id>}).
 */
public final class ModToolEntry {
    private final @NotNull String id;
    private final @Nullable LocalizedText description;

    /**
     * Creates a {@link ModToolEntry} instance.
     *
     * @param id          the tool id: lower case letters, digits and single hyphens
     * @param description the description of the tool, or {@code null} for none
     */
    public ModToolEntry(@NotNull String id, @Nullable LocalizedText description) {
        this.id          = id;
        this.description = description;
    }

    /**
     * @return the tool id ({@code id}): lower case letters, digits and single hyphens
     */
    public @NotNull String getId() {
        return this.id;
    }

    /**
     * @return the description of the tool ({@code description}), or {@code null} when there is none
     */
    public @Nullable LocalizedText getDescription() {
        return this.description;
    }
}
