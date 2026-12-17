package org.fogofwarlabs.sc4j.engine.profile;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Holds what one {@link ProfileSource} described for a {@link ProfileReport}: the source's name and its description of one or more lines. It is
 * immutable.
 */
public final class ProfileNote {
    private final @NotNull String name;
    private final @NotNull String text;
    private final @NotNull List<@NotNull String> lines;

    /**
     * Creates a {@link ProfileNote} instance.
     *
     * @param name the name of the source ({@link ProfileSource#getName()})
     * @param text the description of the source
     */
    ProfileNote(@NotNull String name, @NotNull String text) {
        this.name  = name;
        this.text  = text;
        this.lines = text.isEmpty() ? List.of(text) : text.lines().toList();
    }

    /**
     * @return the name of the source ({@link ProfileSource#getName()})
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the description of the source, such as {@code "tick 1200, confirmed 1196"}
     */
    public @NotNull String getText() {
        return this.text;
    }

    /**
     * @return the lines of the description, split at its line breaks, at least one
     */
    public @NotNull List<@NotNull String> getLines() {
        return this.lines;
    }

    /**
     * @return the name of the source and its description
     */
    @Override
    public @NotNull String toString() {
        return this.name + " " + this.text;
    }
}
