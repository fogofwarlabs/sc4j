package org.fogofwarlabs.sc4j.engine.client.platform;

import org.jetbrains.annotations.Nullable;

/**
 * Sets the gamma ramp of the monitor of a fullscreen window ({@link PlatformExtras#findGammaControl}): a platform extra for a client whose
 * options set the brightness.
 */
public interface GammaControl {
    /**
     * The number of values of each color channel of a gamma ramp.
     */
    int RAMP_SIZE = 256;
    /**
     * The number of color channels of a gamma ramp: red, green and blue.
     */
    int RAMP_CHANNEL_COUNT = 3;

    /**
     * Applies a gamma ramp to the monitor of the fullscreen window while the window is focused, and gives the monitor its original ramp back
     * otherwise: when the window is windowed or not focused, has moved to another monitor, or the ramp is {@code null}. A client calls it once
     * per frame; a monitor is written only when the target monitor or the ramp changes. Closing the window gives the monitor its original ramp
     * back.
     *
     * @param ramp the {@link #RAMP_SIZE} red, then green, then blue values (unsigned 16-bit), or {@code null} for the original ramp
     * @throws IllegalArgumentException if the ramp does not hold {@link #RAMP_CHANNEL_COUNT} times {@link #RAMP_SIZE} values
     */
    void apply(short @Nullable [] ramp);
}
