package org.fogofwarlabs.sc4j.engine.animation.system;

import org.fogofwarlabs.sc4j.engine.content.type.AnimationKind;
import org.fogofwarlabs.sc4j.engine.content.type.VisualType;
import org.jetbrains.annotations.Nullable;

/**
 * Receives what a {@link VisualBinding} selects for one entity ({@link VisualBinding#bind}): the visual type it shows, the animation kind it
 * plays and whether that animation starts again. The animation system owns one selection and resets it before each call, so binding allocates
 * nothing.
 */
public final class VisualSelection {
    private @Nullable VisualType visualType;
    private @Nullable AnimationKind animationKind;
    private boolean restarted;

    /**
     * Creates a {@link VisualSelection} instance with the values of {@link #reset()}.
     */
    public VisualSelection() {
        this.visualType    = null;
        this.animationKind = null;
        this.restarted     = false;
    }

    /**
     * @return the visual type the entity shows, or {@code null} for none
     */
    public @Nullable VisualType findVisualType() {
        return this.visualType;
    }

    /**
     * Sets the visual type the entity shows.
     *
     * @param visualType the visual type, or {@code null} for none
     */
    public void setVisualType(@Nullable VisualType visualType) {
        this.visualType = visualType;
    }

    /**
     * @return the animation kind the entity plays, or {@code null} to leave the animation to the game ({@link AnimationSystem#play})
     */
    public @Nullable AnimationKind findAnimationKind() {
        return this.animationKind;
    }

    /**
     * Sets the animation kind the entity plays. The system starts it when it differs from the running one, and plays
     * {@link AnimationKind#IDLE} when the entity's set lacks it.
     *
     * @param animationKind the kind, or {@code null} to leave the animation to the game ({@link AnimationSystem#play})
     */
    public void setAnimationKind(@Nullable AnimationKind animationKind) {
        this.animationKind = animationKind;
    }

    /**
     * @return {@code true} if the system starts the selected animation again even when it runs already, {@code false} otherwise
     */
    public boolean isRestarted() {
        return this.restarted;
    }

    /**
     * Sets whether the system starts the selected animation again even when it runs already, such as for each shot of an attack.
     *
     * @param restarted whether the animation starts again
     */
    public void setRestarted(boolean restarted) {
        this.restarted = restarted;
    }


    /**
     * Resets the selection to no visual type, no animation kind and no restart.
     */
    public void reset() {
        this.visualType    = null;
        this.animationKind = null;
        this.restarted     = false;
    }
}
