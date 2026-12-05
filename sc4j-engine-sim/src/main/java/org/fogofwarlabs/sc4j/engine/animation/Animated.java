package org.fogofwarlabs.sc4j.engine.animation;

import org.fogofwarlabs.sc4j.engine.content.type.VisualType;
import org.fogofwarlabs.sc4j.engine.entity.Entity;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Represents the entity an animation runs on, any entity with a visual: a unit, a projectile or an entity of a game's own kind. The context of
 * an update gives it to the instructions ({@link AnimationContext#getAnimated()}), and an instruction passes it to the effect services it
 * calls. It is valid only during the instruction that received it; neither an instruction nor an effect keeps it.
 * <p>
 * Determinism contract: {@link #showFrame} changes only the frame of this entity's visual and draws no random value.
 */
public interface Animated {
    /**
     * @return the animated entity; an effect checks its class, such as {@code Unit}, to reach the rest of its state
     */
    @NotNull Entity getEntity();

    /**
     * @return the visual type the entity shows, or {@code null} for none
     */
    @Nullable VisualType getVisualType();

    /**
     * @return the frame the entity's visual shows
     */
    int getFrame();

    /**
     * Shows a frame on the entity's visual.
     *
     * @param frame the frame number of the visual; how it maps to a picture (facing, mirroring) is up to the client that draws it
     */
    void showFrame(int frame);
}
