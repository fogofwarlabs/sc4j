package org.fogofwarlabs.sc4j.engine.animation;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.AnimationKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.ContentKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.resource.ResourceKey;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Holds the animations of one visual: for each {@link AnimationKind} it has, a clip ({@link AnimationClip}) with the program and the position
 * the animation starts at, and the sprite sheet of its frames if the clip has its own. A lookup by kind scans the kinds of the set linearly.
 */
public final class AnimationSet extends ContentType {
    /**
     * The kind of the animation sets of the animation library.
     */
    public static final @NotNull ContentKind<AnimationSet> KIND = new ContentKind<>("animationSets");

    /**
     * The start position of a kind the set does not have.
     */
    public static final int NO_START_POSITION = -1;

    /**
     * Builds {@link AnimationSet} instances.
     */
    public static final class Builder {
        private final @NotNull ContentId id;

        private final @NotNull List<@NotNull AnimationClip> clips;

        /**
         * Creates a {@link Builder} instance of a set without animations.
         *
         * @param id the content id of the set
         */
        public Builder(@NotNull ContentId id) {
            this.id = id;

            this.clips = new ArrayList<>();
        }

        /**
         * Sets the animation of a kind whose frames are drawn from the sheet of the visual.
         *
         * @param kind          the kind
         * @param program       the program of the animation
         * @param startPosition the position the animation starts at
         * @return this instance for chaining
         * @throws IllegalArgumentException if the start position lies outside the program or the kind is already set
         */
        public @NotNull Builder setAnimation(@NotNull AnimationKind kind, @NotNull AnimationProgram program, int startPosition) {
            return this.addClip(new AnimationClip(kind, program, startPosition, null, 0));
        }

        /**
         * Sets the animation of a kind whose frames are drawn from its own sprite sheet.
         *
         * @param kind          the kind
         * @param program       the program of the animation
         * @param startPosition the position the animation starts at
         * @param sheet         the resource key of the sprite sheet of the frames
         * @param facings       the number of facing rows of the sheet, at least {@code 1}
         * @return this instance for chaining
         * @throws IllegalArgumentException if the start position lies outside the program, the facings are below {@code 1} or the kind is already set
         */
        public @NotNull Builder setAnimation(@NotNull AnimationKind kind, @NotNull AnimationProgram program, int startPosition,
                                             @NotNull ResourceKey sheet, int facings) {
            if (facings < 1) {
                throw Exceptions.newIllegalArgumentException("The animation {0} of set {1} has no facing rows: {2}", kind, this.id, facings);
            }

            return this.addClip(new AnimationClip(kind, program, startPosition, sheet, facings));
        }


        /**
         * Builds an {@link AnimationSet} instance.
         *
         * @return the built {@link AnimationSet} instance
         */
        public @NotNull AnimationSet build() {
            return new AnimationSet(this.id, this.clips.toArray(new AnimationClip[0]));
        }

        private @NotNull Builder addClip(@NotNull AnimationClip clip) {
            if (!clip.getProgram().contains(clip.getStartPosition())) {
                throw Exceptions.newIllegalArgumentException("The animation {0} of set {1} starts outside program {2}: {3}",
                                                             clip.getKind(), this.id, clip.getProgram(), clip.getStartPosition());
            }

            for (AnimationClip added : this.clips) {
                if (added.getKind() == clip.getKind()) {
                    throw Exceptions.newIllegalArgumentException("The animation {0} of set {1} is set twice.", clip.getKind(), this.id);
                }
            }

            this.clips.add(clip);

            return this;
        }
    }

    private final @NotNull AnimationClip @NotNull [] clips;

    private AnimationSet(@NotNull ContentId id, @NotNull AnimationClip @NotNull [] clips) {
        super(id);

        this.clips = clips;
    }

    /**
     * @return the number of animations of the set
     */
    public int getAnimationCount() {
        return this.clips.length;
    }

    /**
     * Returns the kind of an animation of the set.
     *
     * @param animation the position of the animation in the set, in the order the animations were added
     * @return the kind
     * @throws IndexOutOfBoundsException if the set has no animation at the position
     */
    public @NotNull AnimationKind getKind(int animation) {
        return this.clips[animation].getKind();
    }

    /**
     * Returns an animation of the set.
     *
     * @param animation the position of the animation in the set, in the order the animations were added
     * @return the clip of the animation
     * @throws IndexOutOfBoundsException if the set has no animation at the position
     */
    public @NotNull AnimationClip getClip(int animation) {
        return this.clips[animation];
    }

    /**
     * Checks whether the set has the animation of a kind.
     *
     * @param kind the kind
     * @return {@code true} if the set has the animation, {@code false} otherwise
     */
    public boolean contains(@NotNull AnimationKind kind) {
        return this.findClip(kind) != null;
    }

    /**
     * Finds the animation of a kind.
     *
     * @param kind the kind
     * @return the clip of the animation, or {@code null} if the set has no animation of the kind
     */
    public @Nullable AnimationClip findClip(@NotNull AnimationKind kind) {
        for (AnimationClip clip : this.clips) {
            if (clip.getKind() == kind) {
                return clip;
            }
        }

        return null;
    }

    /**
     * Returns the program of an animation.
     *
     * @param kind the kind
     * @return the program, or {@code null} if the set has no animation of the kind
     */
    public @Nullable AnimationProgram findProgram(@NotNull AnimationKind kind) {
        AnimationClip clip = this.findClip(kind);

        return clip != null ? clip.getProgram() : null;
    }

    /**
     * Returns the start position of an animation.
     *
     * @param kind the kind
     * @return the start position, or {@link #NO_START_POSITION} if the set has no animation of the kind
     */
    public int getStartPosition(@NotNull AnimationKind kind) {
        AnimationClip clip = this.findClip(kind);

        return clip != null ? clip.getStartPosition() : NO_START_POSITION;
    }


    /**
     * @return the kind of the animation sets of the animation library, {@link #KIND}
     */
    @Override
    public @NotNull ContentKind<AnimationSet> getKind() {
        return KIND;
    }
}
