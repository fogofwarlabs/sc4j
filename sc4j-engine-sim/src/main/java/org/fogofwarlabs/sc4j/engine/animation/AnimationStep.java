package org.fogofwarlabs.sc4j.engine.animation;

/**
 * Says how a program continues after one instruction.
 */
public enum AnimationStep {
    /**
     * The program goes on in the same update at the next position, or where the instruction jumped ({@link AnimationContext#jump}).
     */
    CONTINUE,
    /**
     * The program pauses for the updates the instruction set ({@link AnimationContext#setWait}; one if it set none), then goes on at the next
     * position or where the instruction jumped.
     */
    WAIT,
    /**
     * The program ends; the entity keeps its frame and runs no instruction until an animation is started again.
     */
    END
}
