package org.fogofwarlabs.sc4j.engine.animation;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.AnimationKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.ContentKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Holds the animations of one visual: for each {@link AnimationKind} it has, the program and the position the animation starts at. A visual
 * type names its set by the set's content id; the library that registers a set owns its index.
 * <p>
 * A set has few animations; the lookups by kind compare the kinds of the set in the order they were added and run when an animation starts,
 * not in every update.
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

        private final @NotNull List<@NotNull AnimationKind> kinds;
        private final @NotNull List<@NotNull AnimationProgram> programs;
        private final @NotNull List<@NotNull Integer> startPositions;

        /**
         * Creates a {@link Builder} instance of a set without animations.
         *
         * @param id the content id of the set
         */
        public Builder(@NotNull ContentId id) {
            this.id = id;

            this.kinds          = new ArrayList<>();
            this.programs       = new ArrayList<>();
            this.startPositions = new ArrayList<>();
        }

        /**
         * Sets the animation of a kind.
         *
         * @param kind          the kind
         * @param program       the program of the animation
         * @param startPosition the position the animation starts at
         * @return this instance for chaining
         * @throws IllegalArgumentException if the start position lies outside the program or the kind is already set
         */
        public @NotNull Builder setAnimation(@NotNull AnimationKind kind, @NotNull AnimationProgram program, int startPosition) {
            if (!program.contains(startPosition)) {
                throw Exceptions.newIllegalArgumentException("The animation {0} of set {1} starts outside program {2}: {3}",
                                                             kind, this.id, program, startPosition);
            }

            if (this.kinds.contains(kind)) {
                throw Exceptions.newIllegalArgumentException("The animation {0} of set {1} is set twice.", kind, this.id);
            }

            this.kinds.add(kind);
            this.programs.add(program);
            this.startPositions.add(startPosition);

            return this;
        }


        /**
         * Builds an {@link AnimationSet} instance.
         *
         * @return the built {@link AnimationSet} instance
         */
        public @NotNull AnimationSet build() {
            int[] starts = new int[this.startPositions.size()];

            for (int position = 0; position < starts.length; position++) {
                starts[position] = this.startPositions.get(position);
            }

            return new AnimationSet(this.id, this.kinds.toArray(new AnimationKind[0]), this.programs.toArray(new AnimationProgram[0]), starts);
        }
    }

    private final @NotNull AnimationKind @NotNull [] kinds;
    private final @NotNull AnimationProgram @NotNull [] programs;
    private final int @NotNull [] startPositions;

    private AnimationSet(@NotNull ContentId id,
                         @NotNull AnimationKind @NotNull [] kinds, @NotNull AnimationProgram @NotNull [] programs, int @NotNull [] startPositions) {
        super(id);

        this.kinds          = kinds;
        this.programs       = programs;
        this.startPositions = startPositions;
    }

    /**
     * @return the number of animations of the set
     */
    public int getAnimationCount() {
        return this.kinds.length;
    }

    /**
     * Returns the kind of an animation of the set.
     *
     * @param animation the position of the animation in the set, in the order the animations were added
     * @return the kind
     * @throws IndexOutOfBoundsException if the set has no animation at the position
     */
    public @NotNull AnimationKind getKind(int animation) {
        return this.kinds[animation];
    }

    /**
     * Checks whether the set has the animation of a kind.
     *
     * @param kind the kind
     * @return {@code true} if the set has the animation, {@code false} otherwise
     */
    public boolean contains(@NotNull AnimationKind kind) {
        return this.find(kind) >= 0;
    }

    /**
     * Returns the program of an animation.
     *
     * @param kind the kind
     * @return the program, or {@code null} if the set has no animation of the kind
     */
    public @Nullable AnimationProgram getProgram(@NotNull AnimationKind kind) {
        int animation = this.find(kind);

        return animation >= 0 ? this.programs[animation] : null;
    }

    /**
     * Returns the start position of an animation.
     *
     * @param kind the kind
     * @return the start position, or {@link #NO_START_POSITION} if the set has no animation of the kind
     */
    public int getStartPosition(@NotNull AnimationKind kind) {
        int animation = this.find(kind);

        return animation >= 0 ? this.startPositions[animation] : NO_START_POSITION;
    }

    private int find(@NotNull AnimationKind kind) {
        for (int animation = 0; animation < this.kinds.length; animation++) {
            if (this.kinds[animation] == kind) {
                return animation;
            }
        }

        return -1;
    }


    /**
     * @return the kind of the animation sets of the animation library, {@link #KIND}
     */
    @Override
    public @NotNull ContentKind<AnimationSet> getKind() {
        return KIND;
    }
}
