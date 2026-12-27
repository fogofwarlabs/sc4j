package org.fogofwarlabs.sc4j.engine.resource.graphics;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the values of one {@link FrameProperty} for every frame of a sprite layout, one per frame, never changed. A reader takes them once
 * per sheet ({@link SpriteLayout#getValues}); a lookup is an array index.
 *
 * @param <T> the type of the values
 */
public final class FrameValues<T> {
    private final @NotNull FrameProperty<T> property;
    private final int frameCount;
    private final @NotNull Object @Nullable [] values;

    /**
     * Creates a {@link FrameValues} instance.
     *
     * @param property   the property
     * @param frameCount the number of frames
     * @param values     the value of each frame, owned by the instance, or {@code null} for the property's default for every frame
     */
    FrameValues(@NotNull FrameProperty<T> property, int frameCount, @NotNull Object @Nullable [] values) {
        this.property   = property;
        this.frameCount = frameCount;
        this.values     = values;
    }

    /**
     * @return the property of the values
     */
    public @NotNull FrameProperty<T> getProperty() {
        return this.property;
    }

    /**
     * @return the number of frames, the number of the layout's frames
     */
    public int getFrameCount() {
        return this.frameCount;
    }

    /**
     * Returns the value of one frame.
     *
     * @param frame the frame index
     * @return the value of the frame
     * @throws IndexOutOfBoundsException if the layout has no such frame
     */
    public @NotNull T get(int frame) {
        if (frame < 0 || frame >= this.frameCount) {
            throw Exceptions.newIndexOutOfBoundsException("No frame {0}; the layout has {1}.", frame, this.frameCount);
        }

        Object[] frameValues = this.values;

        return frameValues != null ? this.property.getType().cast(frameValues[frame]) : this.property.getDefaultValue();
    }
}
