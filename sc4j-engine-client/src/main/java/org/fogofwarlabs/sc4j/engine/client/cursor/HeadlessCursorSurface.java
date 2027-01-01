package org.fogofwarlabs.sc4j.engine.client.cursor;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.display.DetailSet;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Picture;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Serves a client without window: it shows nothing and remembers the last shown picture. It is never available ({@link #isAvailable}).
 */
public final class HeadlessCursorSurface implements CursorSurface {
    private @Nullable DetailSet<Picture> shown;
    private int scale;

    /**
     * Creates a {@link HeadlessCursorSurface} instance that shows the platform's own arrow.
     */
    public HeadlessCursorSurface() {
        this.shown = null;
        this.scale = 1;
    }

    /**
     * @return the last shown picture with its detail pictures, or {@code null} while the platform's own arrow or no pointer is shown
     */
    public @Nullable DetailSet<Picture> findShown() {
        return this.shown;
    }

    /**
     * @return the platform pixels each picture pixel covers
     */
    public int getScale() {
        return this.scale;
    }

    /**
     * @return {@code false}: without window no platform shows cursor pictures
     */
    @Override
    public boolean isAvailable() {
        return false;
    }

    /**
     * Sets how many platform pixels each picture pixel covers and shows a shown picture again at the new scale.
     * <p>
     * Without window it only remembers the scale.
     *
     * @param scale the whole scale, at least {@code 1}
     * @throws IllegalArgumentException if the scale is less than {@code 1}
     */
    @Override
    public void setScale(int scale) {
        if (scale < 1) {
            throw Exceptions.newIllegalArgumentException("Invalid cursor scale {0}", scale);
        }

        this.scale = scale;
    }


    /**
     * Shows a picture as the pointer, built from the detail of the scale with the picture's anchor as hot spot. Showing the same set again
     * builds nothing new.
     * <p>
     * Without window it only remembers the picture.
     *
     * @param pictures the picture with its detail pictures
     */
    @Override
    public void show(@NotNull DetailSet<Picture> pictures) {
        this.shown = pictures;
    }

    /**
     * Shows the platform's own arrow.
     */
    @Override
    public void showDefault() {
        this.shown = null;
    }

    /**
     * Shows a blank pointer over the window. Nothing changes while the surface is unavailable.
     * <p>
     * Without window it only forgets the shown picture.
     */
    @Override
    public void hide() {
        this.shown = null;
    }


    /**
     * Disposes resources: shows the platform's own arrow again and releases the built cursors. Closing again does nothing.
     */
    @Override
    public void close() {
        this.shown = null;
    }
}
