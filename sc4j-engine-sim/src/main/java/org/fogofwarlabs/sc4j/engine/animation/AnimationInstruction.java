package org.fogofwarlabs.sc4j.engine.animation;

import org.jetbrains.annotations.NotNull;

/**
 * Represents one instruction of an animation program.
 * <p>
 * An instruction is immutable, holds no simulation state and is shared by every animated entity of every game. {@link #execute} reads and writes
 * the animation state only through the context and the game only through the animated entity and the effect services, and allocates nothing.
 * It draws random values only from {@link AnimationContext#getRandom()}, the same draws for the same state, and uses no clock and no floating
 * point.
 */
public abstract class AnimationInstruction {
    /**
     * Creates an {@link AnimationInstruction} instance.
     */
    protected AnimationInstruction() {
    }


    /**
     * Runs this instruction for the animated entity of the context.
     *
     * @param context the running animation of one entity
     * @return how the program continues
     */
    public abstract @NotNull AnimationStep execute(@NotNull AnimationContext context);
}
