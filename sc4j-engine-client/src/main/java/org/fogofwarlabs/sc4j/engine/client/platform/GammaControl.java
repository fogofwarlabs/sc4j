package org.fogofwarlabs.sc4j.engine.client.platform;

import org.fogofwarlabs.sc4j.base.permission.OpenToMods;
import org.jetbrains.annotations.Nullable;

/**
 * Sets the gamma ramp of the monitor of a fullscreen window ({@link PlatformExtras#findGammaControl}).
 */
public interface GammaControl {
    /**
     * The number of values of each colour channel of a gamma ramp.
     */
    int RAMP_SIZE = 256;
    /**
     * The number of colour channels of a gamma ramp: red, green and blue.
     */
    int RAMP_CHANNEL_COUNT = 3;

    /**
     * Applies a gamma ramp to the monitor of the fullscreen window while the window is focused; otherwise, or for a {@code null} ramp, gives
     * the monitor its original ramp back. A monitor is written only when the target monitor or the ramp changes; closing the window restores
     * the original ramp.
     *
     * @param ramp the {@link #RAMP_SIZE} red, then green, then blue values (unsigned 16-bit), or {@code null} for the original ramp
     * @throws IllegalArgumentException if the ramp does not hold {@link #RAMP_CHANNEL_COUNT} times {@link #RAMP_SIZE} values
     */
    @OpenToMods("The window of the game itself.")
    void apply(short @Nullable [] ramp);
}
