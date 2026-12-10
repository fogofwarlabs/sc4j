package org.fogofwarlabs.sc4j.engine.client.ui.theme;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.PictureRenderer;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Picture;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * Holds the content pictures of the interface apart from the theme: an {@link Icon} per subject of each {@link IconKind}.
 */
public final class IconCatalog {
    /**
     * Creates an empty {@link IconCatalog} instance that takes no pictures.
     *
     * @return the created {@link IconCatalog} instance
     */
    public static @NotNull IconCatalog createEmpty() {
        return new IconCatalog(null);
    }


    private final @Nullable PictureRenderer renderer;
    private final @NotNull Map<@NotNull IconKind<?>, @NotNull Map<@NotNull Object, @NotNull Icon>> icons;

    /**
     * Creates an empty {@link IconCatalog} instance whose pictures a renderer draws.
     *
     * @param renderer the renderer that draws the pictures on the interface canvas, or {@code null} to take no pictures
     */
    public IconCatalog(@Nullable PictureRenderer renderer) {
        this.renderer = renderer;
        this.icons    = new HashMap<>();
    }


    /**
     * Sets the picture of a subject.
     *
     * @param <K>     the class of the subject
     * @param kind    the icon kind
     * @param subject the subject
     * @param picture the picture
     * @throws IllegalStateException if the catalog has no renderer
     */
    public <K> void put(@NotNull IconKind<K> kind, @NotNull K subject, @NotNull Picture picture) {
        PictureRenderer current = this.renderer;

        if (current == null) {
            throw Exceptions.newIllegalStateException("A catalog without a picture renderer takes no pictures.");
        }

        this.icons.computeIfAbsent(kind, ignored -> new HashMap<>()).put(subject, new Icon(current, picture));
    }

    /**
     * Finds the icon of a subject.
     *
     * @param <K>     the class of the subject
     * @param kind    the icon kind
     * @param subject the subject
     * @return the icon, or {@code null} if the catalog has none
     */
    public <K> @Nullable Icon find(@NotNull IconKind<K> kind, @NotNull K subject) {
        Map<Object, Icon> subjects = this.icons.get(kind);

        return subjects != null ? subjects.get(subject) : null;
    }
}
