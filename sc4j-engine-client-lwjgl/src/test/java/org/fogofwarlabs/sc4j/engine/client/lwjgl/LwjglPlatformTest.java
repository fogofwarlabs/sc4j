package org.fogofwarlabs.sc4j.engine.client.lwjgl;

import org.fogofwarlabs.sc4j.engine.client.host.HostTickClock;
import org.fogofwarlabs.sc4j.engine.client.host.SystemPointerSpeed;
import org.fogofwarlabs.sc4j.engine.client.lwjgl.windows.WindowsHostTickClock;
import org.fogofwarlabs.sc4j.engine.client.video.VideoDecoder;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Locale;

/**
 * Tests the parts of the LWJGL platform without a window: the pointer speed and tick clock extras, the given video decoder and the OpenGL
 * context version, with the Windows services where the tests run on Windows and the pointer speed only read, never set.
 */
final class LwjglPlatformTest {
    /**
     * The longest time between two clock readings of the test, in milliseconds.
     */
    private static final int CLOCK_TOLERANCE_MILLISECONDS = 10_000;

    private static final @NotNull String OPERATING_SYSTEM_PROPERTY = "os.name";
    private static final @NotNull String WINDOWS_PREFIX = "windows";

    private static final int LATER_MAJOR_VERSION = 4;
    private static final int LATER_MINOR_VERSION = 6;
    private static final int EARLIER_MINOR_VERSION = 2;

    private static boolean isWindows() {
        return System.getProperty(OPERATING_SYSTEM_PROPERTY, "").toLowerCase(Locale.ROOT).startsWith(WINDOWS_PREFIX);
    }

    @Test
    void pointer_speed_extra_reads_the_platform_speed_in_range() {
        SystemPointerSpeed speed = new LwjglPlatform(VideoDecoder.NONE).getExtras().findPointerSpeed();

        Assertions.assertEquals(isWindows(), speed != null);

        if (speed != null) {
            int current = speed.readSpeed();

            Assertions.assertTrue(current == -1 || current >= SystemPointerSpeed.MINIMUM_SPEED && current <= SystemPointerSpeed.MAXIMUM_SPEED,
                                  "speed " + current);
        }
    }

    @Test
    void tick_clock_extra_counts_forward_in_milliseconds_on_windows() {
        HostTickClock clock = new LwjglPlatform(VideoDecoder.NONE).getExtras().findTickClock();

        Assertions.assertEquals(isWindows(), clock instanceof WindowsHostTickClock);

        if (clock != null) {
            int first = clock.readTicks();
            int second = clock.readTicks();

            Assertions.assertTrue(Integer.toUnsignedLong(second - first) <= CLOCK_TOLERANCE_MILLISECONDS);
        }
    }

    @Test
    void context_version_is_the_default_or_a_later_given_one() {
        LwjglPlatform defaults = new LwjglPlatform(VideoDecoder.NONE);
        LwjglPlatform later = new LwjglPlatform(VideoDecoder.NONE, LATER_MAJOR_VERSION, LATER_MINOR_VERSION);

        Assertions.assertEquals(LwjglPlatform.DEFAULT_CONTEXT_MAJOR_VERSION, defaults.getContextMajorVersion());
        Assertions.assertEquals(LwjglPlatform.DEFAULT_CONTEXT_MINOR_VERSION, defaults.getContextMinorVersion());
        Assertions.assertEquals(LATER_MAJOR_VERSION, later.getContextMajorVersion());
        Assertions.assertEquals(LATER_MINOR_VERSION, later.getContextMinorVersion());
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> new LwjglPlatform(VideoDecoder.NONE, LwjglPlatform.DEFAULT_CONTEXT_MAJOR_VERSION, EARLIER_MINOR_VERSION));
    }

    @Test
    void video_decoder_is_the_given_one() {
        Assertions.assertSame(VideoDecoder.NONE, new LwjglPlatform(VideoDecoder.NONE).getVideoDecoder());
    }
}
