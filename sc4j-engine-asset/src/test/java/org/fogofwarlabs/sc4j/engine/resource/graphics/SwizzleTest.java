package org.fogofwarlabs.sc4j.engine.resource.graphics;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the channel sources of swizzles and their equality.
 */
final class SwizzleTest {
    @Test
    void swizzles_read_their_channels_from_the_given_sources() {
        Swizzle font = Swizzle.of(Channel.ONE, Channel.ONE, Channel.ONE, Channel.RED);
        Swizzle mask = Swizzle.broadcast(Channel.ALPHA);

        Assertions.assertEquals(Channel.GREEN, Swizzle.IDENTITY.getSource(Channel.GREEN));
        Assertions.assertEquals(Channel.ONE, font.getSource(Channel.BLUE));
        Assertions.assertEquals(Channel.RED, font.getSource(Channel.ALPHA));
        Assertions.assertEquals(Channel.ALPHA, mask.getSource(Channel.RED));
        Assertions.assertEquals(Channel.ALPHA, mask.getSource(Channel.ALPHA));
    }

    @Test
    void swizzles_of_the_same_sources_are_equal() {
        Assertions.assertEquals(Swizzle.IDENTITY, Swizzle.of(Channel.RED, Channel.GREEN, Channel.BLUE, Channel.ALPHA));
        Assertions.assertEquals(Swizzle.IDENTITY.hashCode(), Swizzle.of(Channel.RED, Channel.GREEN, Channel.BLUE, Channel.ALPHA).hashCode());
        Assertions.assertNotEquals(Swizzle.IDENTITY, Swizzle.broadcast(Channel.RED));
    }

    @Test
    void get_source_should_refuse_a_constant_target() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> Swizzle.IDENTITY.getSource(Channel.ZERO));
        Assertions.assertThrows(IllegalArgumentException.class, () -> Swizzle.IDENTITY.getSource(Channel.ONE));
    }
}
