package org.fogofwarlabs.sc4j.engine.animation;

import org.fogofwarlabs.sc4j.engine.content.type.AnimationKind;
import org.fogofwarlabs.sc4j.engine.resource.ResourceKey;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds one animation of an {@link AnimationSet}: its kind, the program and the position the animation starts at, and the sprite sheet its
 * frames are drawn from. A clip without its own sheet shows frames of the sheet of its visual. The timing of the frames is in the program.
 */
public final class AnimationClip {
    private final @NotNull AnimationKind kind;
    private final @NotNull AnimationProgram program;
    private final int startPosition;

    private final @Nullable ResourceKey sheet;
    private final int facings;

    /**
     * Creates an {@link AnimationClip} instance.
     *
     * @param kind          the kind
     * @param program       the program of the animation
     * @param startPosition the position the animation starts at, inside the program
     * @param sheet         the sprite sheet of the frames, or {@code null} for the sheet of the visual
     * @param facings       the number of facing rows of the sheet, {@code 0} without own sheet
     */
    AnimationClip(@NotNull AnimationKind kind, @NotNull AnimationProgram program, int startPosition, @Nullable ResourceKey sheet, int facings) {
        this.kind          = kind;
        this.program       = program;
        this.startPosition = startPosition;

        this.sheet   = sheet;
        this.facings = facings;
    }

    /**
     * @return the kind of the animation
     */
    public @NotNull AnimationKind getKind() {
        return this.kind;
    }

    /**
     * @return the program of the animation
     */
    public @NotNull AnimationProgram getProgram() {
        return this.program;
    }

    /**
     * @return the position of the program the animation starts at
     */
    public int getStartPosition() {
        return this.startPosition;
    }

    /**
     * @return the resource key of the sprite sheet the frames are drawn from, or {@code null} for the sheet of the visual
     */
    public @Nullable ResourceKey findSheet() {
        return this.sheet;
    }

    /**
     * @return the number of facing rows of the clip's own sheet, {@code 0} for a clip without own sheet
     */
    public int getFacings() {
        return this.facings;
    }


    /**
     * Reads one pass of the animation from its start position ({@link AnimationProgram#findTimeline}).
     *
     * @return the pass, or {@code null} if it waits no tick
     */
    public @Nullable ClipTimeline findTimeline() {
        return this.program.findTimeline(this.startPosition);
    }
}
