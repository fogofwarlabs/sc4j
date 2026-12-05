package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.Serial;

/**
 * Reports that a {@link Widget} could not draw because a resource its look reads (an image, a sheet frame, a font) failed to load. The draw methods
 * of {@link Widget} and {@link UiLayer} throw it unchecked, so a game's widget can read resources lazily; the frame that draws the layer decides
 * whether it skips the layer or ends.
 */
public final class WidgetDrawException extends RuntimeException {
    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Creates a {@link WidgetDrawException} instance for a failed resource read.
     *
     * @param cause     the failure of the read
     * @param message   the message with {@code {0}} placeholders
     * @param arguments the placeholder values
     * @return the created {@link WidgetDrawException} instance
     */
    public static @NotNull WidgetDrawException create(@NotNull Throwable cause, @NotNull String message, @Nullable Object @NotNull ... arguments) {
        return new WidgetDrawException(Exceptions.format(message, arguments), cause);
    }


    private WidgetDrawException(@NotNull String message, @NotNull Throwable cause) {
        super(message, cause);
    }
}
