package org.fogofwarlabs.sc4j.engine.rules.combat;

import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.state.snapshot.ValueCodecScenario;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests the rings of a {@link SplashProfile}: the share of the first ring that reaches a distance, nothing beyond the last ring, the ring order,
 * and the state snapshot form of a profile.
 */
final class SplashProfileTest {
    private static final int INNER_RADIUS = 6;
    private static final int OUTER_RADIUS = 18;
    private static final int INNER_PERCENT = 100;
    private static final int OUTER_PERCENT = 25;

    @Test
    void get_percent_at_should_take_the_first_ring_that_reaches_the_distance() {
        SplashProfile splash = new SplashProfile.Builder().addRing(INNER_RADIUS, INNER_PERCENT).addRing(OUTER_RADIUS, OUTER_PERCENT).build();

        Assertions.assertEquals(2, splash.getRingCount());
        Assertions.assertEquals(OUTER_RADIUS, splash.getOuterRadius());
        Assertions.assertEquals(INNER_PERCENT, splash.getPercentAt(0));
        Assertions.assertEquals(INNER_PERCENT, splash.getPercentAt((long) INNER_RADIUS * INNER_RADIUS));
        Assertions.assertEquals(OUTER_PERCENT, splash.getPercentAt((long) INNER_RADIUS * INNER_RADIUS + 1));
        Assertions.assertEquals(OUTER_PERCENT, splash.getPercentAt((long) OUTER_RADIUS * OUTER_RADIUS));
        Assertions.assertEquals(0, splash.getPercentAt((long) OUTER_RADIUS * OUTER_RADIUS + 1));
    }

    @Test
    void builder_should_keep_rings_ordered_and_build_none_without_rings() {
        SplashProfile.Builder builder = new SplashProfile.Builder().addRing(OUTER_RADIUS, OUTER_PERCENT);

        Assertions.assertThrows(IllegalArgumentException.class, () -> builder.addRing(INNER_RADIUS, INNER_PERCENT));
        Assertions.assertThrows(IllegalArgumentException.class, () -> builder.addRing(OUTER_RADIUS, INNER_PERCENT));
        Assertions.assertThrows(IllegalArgumentException.class, () -> builder.addRing(OUTER_RADIUS + 1, -1));
        Assertions.assertSame(SplashProfile.NONE, new SplashProfile.Builder().build());
        Assertions.assertTrue(SplashProfile.NONE.isEmpty());
        Assertions.assertEquals(0, SplashProfile.NONE.getPercentAt(0));
    }

    @Test
    void codec_reads_back_the_written_rings() throws IOException {
        ContentRegistry content = new ContentRegistry();
        SplashProfile splash = new SplashProfile.Builder().addRing(INNER_RADIUS, INNER_PERCENT).addRing(OUTER_RADIUS, OUTER_PERCENT).build();
        SplashProfile read = ValueCodecScenario.roundTrip(SplashProfile.CODEC, content, splash);

        Assertions.assertEquals(2, read.getRingCount());
        Assertions.assertEquals(OUTER_RADIUS, read.getOuterRadius());
        Assertions.assertEquals(OUTER_PERCENT, read.getPercentAt((long) OUTER_RADIUS * OUTER_RADIUS));
        Assertions.assertTrue(ValueCodecScenario.roundTrip(SplashProfile.CODEC, content, SplashProfile.NONE).isEmpty());
    }

    @Test
    void codec_refuses_a_ring_count_that_the_unread_bytes_do_not_hold() {
        ContentRegistry content = new ContentRegistry();

        Assertions.assertThrows(IOException.class,
                                () -> ValueCodecScenario.read(SplashProfile.CODEC, content, writer -> writer.writeInt(Integer.MAX_VALUE)));
        Assertions.assertThrows(IOException.class, () -> ValueCodecScenario.read(SplashProfile.CODEC, content, writer -> writer.writeInt(-1)));
    }
}
