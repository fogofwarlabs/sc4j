package org.fogofwarlabs.sc4j.engine.client.ui.theme;

import org.jetbrains.annotations.NotNull;

/**
 * Names one kind of content picture in an {@link IconCatalog} by the class of its subject, for example the icon of a unit type or the
 * portrait of a unit type. A game declares its own kinds beside the engine's ({@code HudIcons}); kinds compare by identity.
 *
 * @param <K> the class of the subject an icon of this kind shows
 */
public final class IconKind<K> {
    /**
     * Creates an {@link IconKind} instance.
     *
     * @param <K>  the class of the subject an icon of this kind shows
     * @param name the kind name, for diagnostics
     * @return the created {@link IconKind} instance
     */
    public static <K> @NotNull IconKind<K> of(@NotNull String name) {
        return new IconKind<>(name);
    }


    private final @NotNull String name;

    private IconKind(@NotNull String name) {
        this.name = name;
    }

    /**
     * @return the kind name, for diagnostics
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the kind name
     */
    @Override
    public @NotNull String toString() {
        return this.name;
    }
}
