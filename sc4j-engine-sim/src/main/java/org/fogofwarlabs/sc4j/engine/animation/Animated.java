package org.fogofwarlabs.sc4j.engine.animation;

import org.fogofwarlabs.sc4j.engine.content.type.VisualType;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Represents the entity with a visual that an animation runs on, such as a unit or a projectile ({@link AnimationContext#getAnimated()}). It
 * is valid only during the instruction that received it and must not be kept.
 */
public interface Animated {
    /**
     * @return the animated entity
     */
    @NotNull Entity getEntity();

    /**
     * @return the visual type the entity shows, or {@code null} for none
     */
    @Nullable VisualType findVisualType();

    /**
     * @return the frame the entity's visual shows
     */
    int getFrame();

    /**
     * Shows a frame on the entity's visual. Changes nothing else and draws no random value.
     *
     * @param frame the frame number of the visual
     */
    void showFrame(int frame);
}
