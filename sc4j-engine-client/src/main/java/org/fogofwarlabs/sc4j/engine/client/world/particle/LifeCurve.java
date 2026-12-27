package org.fogofwarlabs.sc4j.engine.client.world.particle;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

/**
 * Holds a value of a particle over its life: keyframes at shares of the life, from birth to death, mixed linearly between them, the first
 * before the first keyframe and the last after the last one. The curve is kept as a table of {@value #STEPS} values.
 */
public final class LifeCurve {
    /**
     * The number of values of the table.
     */
    public static final int STEPS = 64;

    /**
     * Rises evenly from {@code 0} at birth to {@code 1} at death.
     */
    public static final @NotNull LifeCurve LINEAR = of(0, 0, 1, 1);
    /**
     * Rises from {@code 0} at birth to {@code 1} at death, fast at first and slower later: {@code 1 - (1 - share)²}.
     */
    public static final @NotNull LifeCurve EASE_OUT = createEaseOut();

    private static final float HALF = 0.5f;

    /**
     * Creates a {@link LifeCurve} instance from keyframes.
     *
     * @param keyframes pairs of a share of the life, rising from {@code 0} to {@code 1}, and a value
     * @return the created {@link LifeCurve} instance
     * @throws IllegalArgumentException if no keyframe is given, a pair is incomplete or a share is out of order
     */
    public static @NotNull LifeCurve of(float @NotNull ... keyframes) {
        if (keyframes.length < 2 || keyframes.length % 2 != 0) {
            throw Exceptions.newIllegalArgumentException("A life curve needs pairs of a share and a value, not {0} values.", keyframes.length);
        }

        int count = keyframes.length / 2;
        float[] table = new float[STEPS];

        for (int index = 0; index < count; index++) {
            float share = keyframes[index * 2];

            if (!(share >= 0 && share <= 1) || index > 0 && share < keyframes[index * 2 - 2]) {
                throw Exceptions.newIllegalArgumentException("The share {0} of a life curve is out of order.", share);
            }
        }

        for (int step = 0; step < STEPS; step++) {
            float share = (float) step / (STEPS - 1);
            int next = 0;

            while (next < count && keyframes[next * 2] < share) {
                next++;
            }

            if (next == 0) {
                table[step] = keyframes[1];
            } else if (next == count) {
                table[step] = keyframes[count * 2 - 1];
            } else {
                float start = keyframes[next * 2 - 2];
                float span = keyframes[next * 2] - start;
                float first = keyframes[next * 2 - 1];
                float second = keyframes[next * 2 + 1];

                table[step] = span > 0 ? first + (second - first) * (share - start) / span : second;
            }
        }

        return new LifeCurve(table);
    }

    private static @NotNull LifeCurve createEaseOut() {
        float[] table = new float[STEPS];

        for (int step = 0; step < STEPS; step++) {
            float remaining = 1 - (float) step / (STEPS - 1);

            table[step] = 1 - remaining * remaining;
        }

        return new LifeCurve(table);
    }


    private final float @NotNull [] table;

    private LifeCurve(float @NotNull [] table) {
        this.table = table;
    }

    /**
     * Finds the value at a share of the life.
     *
     * @param share the share of the life, {@code 0} at birth to {@code 1} at death; a value outside is clamped
     * @return the value
     */
    public float findValue(float share) {
        return this.table[(int) (Math.clamp(share, 0, 1) * (STEPS - 1) + HALF)];
    }
}
