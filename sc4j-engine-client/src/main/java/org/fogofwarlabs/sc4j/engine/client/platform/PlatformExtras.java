package org.fogofwarlabs.sc4j.engine.client.platform;

import org.fogofwarlabs.sc4j.engine.client.host.HostTickClock;
import org.fogofwarlabs.sc4j.engine.client.host.HostWindow;
import org.fogofwarlabs.sc4j.engine.client.host.SystemPointerSpeed;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Offers the operating system services that only some platforms have ({@link ClientPlatform#getExtras}): the system pointer speed, the
 * operating system's tick count and the gamma ramp of a fullscreen window's monitor. A client checks for each one and goes without it where
 * the platform has none.
 */
public interface PlatformExtras {
    /**
     * The extras of a platform that has none.
     */
    @NotNull PlatformExtras NONE = new PlatformExtras() {
    };

    /**
     * Finds the system pointer speed.
     *
     * @return the pointer speed, or {@code null} if the platform does not let a program set it
     */
    default @Nullable SystemPointerSpeed findPointerSpeed() {
        return null;
    }

    /**
     * Finds the operating system's millisecond tick counter, for a client whose timing follows the host's own tick count. Without one a client
     * may count on a {@link org.fogofwarlabs.sc4j.engine.client.host.MonotonicHostTickClock} instead.
     *
     * @return the tick clock, or {@code null} if the platform reads no tick count
     */
    default @Nullable HostTickClock findTickClock() {
        return null;
    }

    /**
     * Finds the gamma control of a window: the window closes it.
     *
     * @param window the window of this platform
     * @return the gamma control, one per window, or {@code null} if the platform does not let a program set gamma ramps
     */
    default @Nullable GammaControl findGammaControl(@NotNull HostWindow window) {
        return null;
    }
}
