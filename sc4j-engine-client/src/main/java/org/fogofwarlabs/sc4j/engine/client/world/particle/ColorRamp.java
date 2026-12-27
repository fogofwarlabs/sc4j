package org.fogofwarlabs.sc4j.engine.client.world.particle;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the colour and alpha of a particle over its life: keyframes at shares of the life, from birth to death, mixed linearly between them,
 * the first before the first keyframe and the last after the last one. The ramp is kept as a table of {@value #STEPS} colours, so that a
 * particle reads its colour without arithmetic per channel.
 */
public final class ColorRamp {
    /**
     * The number of colours of the table.
     */
    public static final int STEPS = 64;
    /**
     * The scale of the shares in the keyframes of {@link #of}: a share is given in percent of the life.
     */
    public static final int PERCENT = 100;

    /**
     * Opaque white that fades out over the life.
     */
    public static final @NotNull ColorRamp WHITE_FADING = of(0, 0xFFFFFFFF, PERCENT, 0xFFFFFF00);

    private static final int BYTE_MASK = 0xFF;
    private static final int RED_SHIFT = 24;
    private static final int GREEN_SHIFT = 16;
    private static final int BLUE_SHIFT = 8;
    private static final float HALF = 0.5f;

    /**
     * Creates a {@link ColorRamp} instance from keyframes.
     *
     * @param keyframes pairs of a share of the life in percent, rising from {@code 0} to {@value #PERCENT}, and a colour packed {@code 0xRRGGBBAA}
     * @return the created {@link ColorRamp} instance
     * @throws IllegalArgumentException if no keyframe is given, a pair is incomplete or a share is out of order
     */
    public static @NotNull ColorRamp of(int @NotNull ... keyframes) {
        if (keyframes.length < 2 || keyframes.length % 2 != 0) {
            throw Exceptions.newIllegalArgumentException("A colour ramp needs pairs of a share and a colour, not {0} values.", keyframes.length);
        }

        int count = keyframes.length / 2;
        float[] shares = new float[count];
        int[] colors = new int[count];

        for (int index = 0; index < count; index++) {
            int percent = keyframes[index * 2];

            if (percent < 0 || percent > PERCENT || index > 0 && percent < keyframes[index * 2 - 2]) {
                throw Exceptions.newIllegalArgumentException("The share {0} of a colour ramp is out of order.", percent);
            }

            shares[index] = (float) percent / PERCENT;
            colors[index] = keyframes[index * 2 + 1];
        }

        return new ColorRamp(shares, colors);
    }

    /**
     * Mixes two packed {@code 0xRRGGBBAA} colours channel by channel.
     *
     * @return the mixed colour
     */
    private static int mix(int first, int second, float share) {
        int red = mixChannel(first, second, RED_SHIFT, share);
        int green = mixChannel(first, second, GREEN_SHIFT, share);
        int blue = mixChannel(first, second, BLUE_SHIFT, share);
        int alpha = mixChannel(first, second, 0, share);

        return red << RED_SHIFT | green << GREEN_SHIFT | blue << BLUE_SHIFT | alpha;
    }

    private static int mixChannel(int first, int second, int shift, float share) {
        return Math.round((first >>> shift & BYTE_MASK) * (1 - share) + (second >>> shift & BYTE_MASK) * share);
    }


    private final int @NotNull [] table;

    private ColorRamp(float @NotNull [] shares, int @NotNull [] colors) {
        this.table = new int[STEPS];

        for (int step = 0; step < STEPS; step++) {
            float share = (float) step / (STEPS - 1);
            int next = 0;

            while (next < shares.length && shares[next] < share) {
                next++;
            }

            if (next == 0) {
                this.table[step] = colors[0];
            } else if (next == shares.length) {
                this.table[step] = colors[shares.length - 1];
            } else {
                float span = shares[next] - shares[next - 1];

                this.table[step] = span > 0 ? mix(colors[next - 1], colors[next], (share - shares[next - 1]) / span) : colors[next];
            }
        }
    }

    /**
     * Finds the colour at a share of the life.
     *
     * @param share the share of the life, {@code 0} at birth to {@code 1} at death; a value outside is clamped
     * @return the colour, packed {@code 0xRRGGBBAA}
     */
    public int findColor(float share) {
        return this.table[(int) (Math.clamp(share, 0, 1) * (STEPS - 1) + HALF)];
    }
}
