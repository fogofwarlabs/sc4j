package org.fogofwarlabs.sc4j.engine.animation;

import org.fogofwarlabs.sc4j.engine.animation.instruction.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

/**
 * Holds one pass of an animation program: the frames its {@link ShowFrame} instructions show and the tick each frame starts at, for a client
 * that picks the shown frame itself, such as by distance or progress, in place of the frame of the animation system.
 * <p>
 * The pass starts at a position and follows the program: a {@link ShowFrame} sets the frame and a {@link Wait} shows it for its ticks. It ends
 * at the end of the program or at the first branch ({@link BranchInstruction}), {@link End}, {@link Return} or {@link WaitRandom}; other
 * instructions take no tick in the pass. A frame shown without a following wait is not part of the pass.
 */
public final class ClipTimeline {
    /**
     * Reads one pass of a program.
     *
     * @param program       the program
     * @param startPosition the position the pass starts at, inside the program
     * @return the pass, or {@code null} if it waits no tick
     */
    static @Nullable ClipTimeline read(@NotNull AnimationProgram program, int startPosition) {
        int[] frames = new int[program.getLength()];
        int[] startTicks = new int[program.getLength()];
        int count = 0;
        int frame = 0;
        int length = 0;
        int position = startPosition;

        for (int step = 0; step < program.getLength() && program.contains(position); step++) {
            AnimationInstruction instruction = program.get(position);

            if (instruction instanceof ShowFrame shown) {
                frame = shown.getFrame();
            } else if (instruction instanceof Wait wait) {
                frames[count]     = frame;
                startTicks[count] = length;

                count++;
                length += wait.getTicks();
            } else if (instruction instanceof BranchInstruction || instruction instanceof End || instruction instanceof Return ||
                       instruction instanceof WaitRandom) {
                break;
            }

            position = program.getNextPosition(position);
        }

        return length > 0 ? new ClipTimeline(Arrays.copyOf(frames, count), Arrays.copyOf(startTicks, count), length) : null;
    }


    private final int @NotNull [] frames;
    private final int @NotNull [] startTicks;
    private final int length;

    private ClipTimeline(int @NotNull [] frames, int @NotNull [] startTicks, int length) {
        this.frames     = frames;
        this.startTicks = startTicks;
        this.length     = length;
    }

    /**
     * @return the number of frames of the pass, at least {@code 1}
     */
    public int getFrameCount() {
        return this.frames.length;
    }

    /**
     * Returns one frame of the pass.
     *
     * @param index the index of the frame in the pass, {@code 0} up to {@link #getFrameCount()} minus one
     * @return the frame the program shows
     * @throws IndexOutOfBoundsException if the index is outside the pass
     */
    public int getFrame(int index) {
        return this.frames[index];
    }

    /**
     * Returns the tick of the pass one frame starts at.
     *
     * @param index the index of the frame in the pass, {@code 0} up to {@link #getFrameCount()} minus one
     * @return the start tick, {@code 0} for the first frame
     * @throws IndexOutOfBoundsException if the index is outside the pass
     */
    public int getStartTick(int index) {
        return this.startTicks[index];
    }

    /**
     * @return the number of ticks of the pass, at least {@code 1}
     */
    public int getLength() {
        return this.length;
    }


    /**
     * Selects the frame shown at a tick of the pass.
     *
     * @param tick the tick of the pass, {@code 0} up to {@link #getLength()} minus one; an earlier tick gives the first frame, a later one the last
     * @return the frame shown at the tick
     */
    public int selectFrame(int tick) {
        int index = 0;

        while (index + 1 < this.startTicks.length && this.startTicks[index + 1] <= tick) {
            index++;
        }

        return this.frames[index];
    }
}
