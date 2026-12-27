package org.fogofwarlabs.sc4j.engine.animation;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.ContentKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;

/**
 * Holds one flattened animation program: its instructions in position order and its labels. Several animation sets and kinds may enter the
 * same program at different positions.
 * <p>
 * After an instruction the program goes on at the following position, or at the position its successor table names
 * ({@link #getNextPosition}).
 * <p>
 * Every label, branch target ({@link BranchInstruction}) and successor must lie inside the program (a successor may also be the program length,
 * the end), and label names must be unique.
 */
public final class AnimationProgram extends ContentType {
    /**
     * The kind of the animation programs of the animation library.
     */
    public static final @NotNull ContentKind<AnimationProgram> KIND = new ContentKind<>("animationPrograms");

    private final @NotNull AnimationInstruction @NotNull [] instructions;
    private final @NotNull List<@NotNull AnimationLabel> labels;
    private final int @Nullable [] successors;

    /**
     * Creates an {@link AnimationProgram} instance whose instructions go on at the following position.
     *
     * @param id           the content id
     * @param instructions the instructions in position order, at least one, copied
     * @param labels       the labels, copied
     * @throws IllegalArgumentException if there is no instruction, a label or branch target lies outside the program or a label name is used twice
     */
    public AnimationProgram(@NotNull ContentId id, @NotNull List<@NotNull AnimationInstruction> instructions,
                            @NotNull List<@NotNull AnimationLabel> labels) {
        this(id, instructions, labels, null);
    }

    /**
     * Creates an {@link AnimationProgram} instance with an optional successor table.
     *
     * @param id           the content id
     * @param instructions the instructions in position order, at least one, copied
     * @param labels       the labels, copied
     * @param successors   the next position of each position, one per instruction, copied, or {@code null} for the following position
     * @throws IllegalArgumentException if there is no instruction, the successor table has another length than the program or a check fails
     */
    public AnimationProgram(@NotNull ContentId id, @NotNull List<@NotNull AnimationInstruction> instructions,
                            @NotNull List<@NotNull AnimationLabel> labels, int @Nullable [] successors) {
        super(id);

        if (instructions.isEmpty()) {
            throw Exceptions.newIllegalArgumentException("The program {0} needs instructions.", id);
        }

        this.instructions = instructions.toArray(new AnimationInstruction[0]);
        this.labels       = List.copyOf(labels);
        this.successors   = successors == null ? null : successors.clone();

        if (this.successors != null) {
            if (this.successors.length != this.instructions.length) {
                throw Exceptions.newIllegalArgumentException("The successor table of program {0} has {1} entries for {2} instructions.",
                                                             id, this.successors.length, this.instructions.length);
            }

            for (int position = 0; position < this.successors.length; position++) {
                if (this.successors[position] < 0 || this.successors[position] > this.instructions.length) {
                    throw Exceptions.newIllegalArgumentException("The instruction at {0} of program {1} goes on outside the program: {2}",
                                                                 position, id, this.successors[position]);
                }
            }
        }

        for (int position = 0; position < this.instructions.length; position++) {
            if (this.instructions[position] instanceof BranchInstruction branch && !this.contains(branch.getTargetPosition())) {
                throw Exceptions.newIllegalArgumentException("The instruction at {0} of program {1} branches outside the program: {2}",
                                                             position, id, branch.getTargetPosition());
            }
        }

        for (int labelIndex = 0; labelIndex < this.labels.size(); labelIndex++) {
            AnimationLabel label = this.labels.get(labelIndex);

            if (!this.contains(label.getPosition())) {
                throw Exceptions.newIllegalArgumentException("The label {0} of program {1} lies outside the program.", label.getName(), id);
            }

            for (int earlier = 0; earlier < labelIndex; earlier++) {
                if (this.labels.get(earlier).getName().equals(label.getName())) {
                    throw Exceptions.newIllegalArgumentException("The label {0} of program {1} is defined twice.", label.getName(), id);
                }
            }
        }
    }

    /**
     * @return the number of instructions
     */
    public int getLength() {
        return this.instructions.length;
    }

    /**
     * Returns one instruction.
     *
     * @param position the position, {@code 0} up to {@link #getLength()} minus one
     * @return the instruction
     * @throws IndexOutOfBoundsException if the position is outside the program
     */
    public @NotNull AnimationInstruction get(int position) {
        return this.instructions[position];
    }

    /**
     * Returns the position the program goes on at after an instruction that neither jumps nor ends.
     *
     * @param position the position of the instruction, {@code 0} up to {@link #getLength()} minus one
     * @return the next position, {@code 0} up to {@link #getLength()}; the length is the end of the program
     * @throws IndexOutOfBoundsException if the position is outside the program
     */
    public int getNextPosition(int position) {
        int[] table = this.successors;

        if (table == null) {
            Objects.checkIndex(position, this.instructions.length);

            return position + 1;
        }

        return table[position];
    }

    /**
     * @return {@code true} if a successor table names the next positions, {@code false} if every instruction goes on at the following position
     */
    public boolean hasSuccessorTable() {
        return this.successors != null;
    }

    /**
     * @return the labels in their given order, unmodifiable
     */
    public @NotNull List<@NotNull AnimationLabel> getLabels() {
        return this.labels;
    }

    /**
     * Finds a label by name.
     *
     * @param labelName the label name
     * @return the label, or {@code null} if the program has none of the name
     */
    public @Nullable AnimationLabel findLabel(@NotNull String labelName) {
        for (AnimationLabel label : this.labels) {
            if (label.getName().equals(labelName)) {
                return label;
            }
        }

        return null;
    }

    /**
     * Checks whether a position lies inside the program.
     *
     * @param position the position
     * @return {@code true} if the position names an instruction, {@code false} otherwise
     */
    public boolean contains(int position) {
        return position >= 0 && position < this.instructions.length;
    }

    /**
     * Reads one pass of the program from a position: the frames it shows and the tick each starts at ({@link ClipTimeline}).
     *
     * @param startPosition the position the pass starts at, such as the start of an animation
     * @return the pass, or {@code null} if it waits no tick
     * @throws IndexOutOfBoundsException if the position is outside the program
     */
    public @Nullable ClipTimeline findTimeline(int startPosition) {
        Objects.checkIndex(startPosition, this.instructions.length);

        return ClipTimeline.read(this, startPosition);
    }


    /**
     * @return the kind of the animation programs of the animation library, {@link #KIND}
     */
    @Override
    public @NotNull ContentKind<AnimationProgram> getKind() {
        return KIND;
    }
}
