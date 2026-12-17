package org.fogofwarlabs.sc4j.engine.client.cursor;

import org.fogofwarlabs.sc4j.engine.client.display.DetailSet;
import org.fogofwarlabs.sc4j.engine.client.host.HostWindow;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Picture;
import org.jetbrains.annotations.NotNull;

/**
 * Shows the pointer of a client window as a platform cursor picture with a hot spot. {@link HostWindow#createCursorSurface} serves a host
 * window; {@link HeadlessCursorSurface} serves a client without window.
 * <p>
 * At a scale of {@code n} platform pixels per picture pixel the pointer is built from the detail of {@code n} ({@link DetailSet#find}).
 * <p>
 * A platform may refuse cursor pictures; from then on {@link #isAvailable} is {@code false} and the platform's own arrow is shown.
 */
public interface CursorSurface extends AutoCloseable {
    /**
     * @return {@code true} if the platform shows cursor pictures and has not refused one, {@code false} otherwise
     */
    boolean isAvailable();

    /**
     * Sets how many platform pixels each picture pixel covers and shows a shown picture again at the new scale.
     *
     * @param scale the whole scale, at least {@code 1}
     * @throws IllegalArgumentException if the scale is less than {@code 1}
     */
    void setScale(int scale);


    /**
     * Shows a picture as the pointer, built from the detail of the scale with the picture's anchor as hot spot. Showing the same set again
     * builds nothing new. A refused picture makes the surface unavailable ({@link #isAvailable}) and shows the platform's own arrow.
     *
     * @param pictures the picture with its detail pictures
     */
    void show(@NotNull DetailSet<Picture> pictures);

    /**
     * Shows the platform's own arrow.
     */
    void showDefault();

    /**
     * Shows a blank pointer over the window. Nothing changes while the surface is unavailable.
     */
    void hide();


    /**
     * Disposes resources: shows the platform's own arrow again and releases the built cursors. Closing again does nothing.
     */
    @Override
    void close();
}
