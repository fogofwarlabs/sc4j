package org.fogofwarlabs.sc4j.engine.animation.instruction;

import org.fogofwarlabs.sc4j.engine.animation.AnimationContext;
import org.fogofwarlabs.sc4j.engine.animation.AnimationInstruction;
import org.fogofwarlabs.sc4j.engine.animation.AnimationStep;
import org.fogofwarlabs.sc4j.engine.animation.effect.MovementEffects;
import org.jetbrains.annotations.NotNull;

/**
 * Moves the animated entity forward ({@link MovementEffects#move}) and goes on.
 */
public final class Move extends AnimationInstruction {
    private final int distance;

    /**
     * Creates a {@link Move} instance.
     *
     * @param distance the distance in world units
     */
    public Move(int distance) {
        this.distance = distance;
    }

    /**
     * @return the distance in world units
     */
    public int getDistance() {
        return this.distance;
    }


    /**
     * Runs this instruction for the animated object of the context.
     * <p>
     * Moves the entity through the game's {@link MovementEffects} and continues at the next position; a game without them fails with an
     * {@link IllegalStateException}.
     *
     * @param context the running animation of one object
     * @return how the program continues
     */
    @Override
    public @NotNull AnimationStep execute(@NotNull AnimationContext context) {
        context.require(MovementEffects.class).move(context.getAnimated(), this.distance);

        return AnimationStep.CONTINUE;
    }
}
