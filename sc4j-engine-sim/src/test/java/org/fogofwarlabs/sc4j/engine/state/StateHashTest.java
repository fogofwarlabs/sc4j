package org.fogofwarlabs.sc4j.engine.state;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the state hash function against fixed values and its lane folds against the documented composition.
 */
final class StateHashTest {
    /**
     * A quiet NaN with a payload other than the one of {@link Float#NaN}.
     */
    private static final int QUIET_NAN_BITS = 0x7fc12345;
    /**
     * A signaling NaN with a payload, negative.
     */
    private static final int SIGNALING_NAN_BITS = 0xff812345;

    @Test
    void mix_should_follow_the_documented_function() {
        StateHash hash = new StateHash();

        Assertions.assertEquals(StateHash.OFFSET_BASIS, hash.getValue());
        Assertions.assertEquals(0xa769ab7d50b1b123L, hash.mix(0x12345678).mix(-1).getValue());
        Assertions.assertEquals(StateHash.OFFSET_BASIS, hash.reset().getValue());
    }

    @Test
    void the_part_hash_covers_the_values_mixed_since_the_part_started() {
        StateHash hash = new StateHash().mix(5).mixLong(7L);

        Assertions.assertEquals(hash.getValue(), hash.getPartValue());

        hash.startPart().mix(0x12345678).mix(-1);

        Assertions.assertEquals(0xa769ab7d50b1b123L, hash.getPartValue());
        Assertions.assertEquals(new StateHash().mix(5).mixLong(7L).mix(0x12345678).mix(-1).getValue(), hash.getValue(), "the hash goes on");
        Assertions.assertEquals(StateHash.OFFSET_BASIS, hash.reset().getPartValue());
    }

    @Test
    void mixed_values_change_the_hash_by_value_and_order() {
        long forward = new StateHash().mix(1).mix(2).getValue();
        long backward = new StateHash().mix(2).mix(1).getValue();

        Assertions.assertEquals(forward, new StateHash().mix(1).mix(2).getValue());
        Assertions.assertNotEquals(forward, backward);
        Assertions.assertNotEquals(new StateHash().mixBoolean(false).getValue(), new StateHash().mixBoolean(true).getValue());
    }

    @Test
    void mix_long_and_mix_array_should_mix_their_parts_in_order() {
        long value = 0x0123456789abcdefL;

        Assertions.assertEquals(new StateHash().mix(0x89abcdef).mix(0x01234567).getValue(), new StateHash().mixLong(value).getValue());
        Assertions.assertEquals(new StateHash().mix(2).mix(7).mix(9).getValue(), new StateHash().mixArray(new int[]{7, 9}).getValue());
    }

    @Test
    void mix_ints_should_fold_the_range_in_lanes_then_mix_the_count_and_the_lanes() {
        int[] values = {-1, 1, 2, 3, 4, 5, 6, -1};
        long expected = new StateHash().mix(6)
                                       .mixLong(new StateHash().mix(1).mix(5).getValue())
                                       .mixLong(new StateHash().mix(2).mix(6).getValue())
                                       .mixLong(new StateHash().mix(3).getValue())
                                       .mixLong(new StateHash().mix(4).getValue())
                                       .getValue();

        Assertions.assertEquals(expected, new StateHash().mixInts(values, 1, 7).getValue());
        Assertions.assertEquals(new StateHash().mix(0).mixLong(StateHash.OFFSET_BASIS).mixLong(StateHash.OFFSET_BASIS)
                                               .mixLong(StateHash.OFFSET_BASIS).mixLong(StateHash.OFFSET_BASIS).getValue(),
                                new StateHash().mixInts(values, 3, 3).getValue(), "an empty range mixes its count and the lanes");
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> new StateHash().mixInts(values, 2, 9));
    }

    @Test
    void long_boolean_and_byte_ranges_fold_as_int_ranges_do() {
        long expectedLongs = new StateHash().mix(2)
                                            .mixLong(new StateHash().mixLong(0x0123456789abcdefL).getValue())
                                            .mixLong(new StateHash().mixLong(-2L).getValue())
                                            .mixLong(StateHash.OFFSET_BASIS)
                                            .mixLong(StateHash.OFFSET_BASIS)
                                            .getValue();

        Assertions.assertEquals(expectedLongs, new StateHash().mixLongs(new long[]{0x0123456789abcdefL, -2L}, 0, 2).getValue());
        Assertions.assertEquals(new StateHash().mixInts(new int[]{1, 0, 1, 1, 0}, 0, 5).getValue(),
                                new StateHash().mixBooleans(new boolean[]{true, false, true, true, false}, 0, 5).getValue());
        Assertions.assertEquals(new StateHash().mixInts(new int[]{-1, 2, -128}, 0, 3).getValue(),
                                new StateHash().mixBytes(new byte[]{-1, 2, -128}, 0, 3).getValue());
    }

    @Test
    void mix_float_should_mix_the_raw_bits_of_every_nan_payload_and_both_zeros() {
        float quietNan = Float.intBitsToFloat(QUIET_NAN_BITS);
        float signalingNan = Float.intBitsToFloat(SIGNALING_NAN_BITS);

        Assertions.assertEquals(new StateHash().mix(Float.floatToRawIntBits(1.5F)).getValue(), new StateHash().mixFloat(1.5F).getValue());
        Assertions.assertEquals(new StateHash().mix(QUIET_NAN_BITS).getValue(), new StateHash().mixFloat(quietNan).getValue());
        Assertions.assertEquals(new StateHash().mix(SIGNALING_NAN_BITS).getValue(), new StateHash().mixFloat(signalingNan).getValue());
        Assertions.assertNotEquals(new StateHash().mixFloat(Float.NaN).getValue(), new StateHash().mixFloat(quietNan).getValue());
        Assertions.assertNotEquals(new StateHash().mixFloat(0.0F).getValue(), new StateHash().mixFloat(-0.0F).getValue());
    }

    @Test
    void mix_floats_should_fold_the_raw_bits_as_an_int_range() {
        float[] values = {-0.0F, 0.0F, Float.intBitsToFloat(QUIET_NAN_BITS), Float.intBitsToFloat(SIGNALING_NAN_BITS), 1.5F};
        int[] bits = new int[values.length];

        for (int index = 0; index < values.length; index++) {
            bits[index] = Float.floatToRawIntBits(values[index]);
        }

        long intHash = new StateHash().mixInts(bits, 0, bits.length).getValue();

        Assertions.assertEquals(intHash, new StateHash().mixFloats(values, 0, values.length).getValue());
        Assertions.assertEquals(new StateHash().mixInts(bits, 1, 4).getValue(), new StateHash().mixFloats(values, 1, 4).getValue());
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> new StateHash().mixFloats(values, 2, 6));
    }

    @Test
    void lanes_take_the_parts_in_turn_and_finish_into_the_hash() {
        StateHash hash = new StateHash().mix(5);

        hash.startLanes();
        hash.getLane(0).mix(1);
        hash.getLane(1).mix(2);
        hash.getLane(4).mix(3);
        hash.finishLanes();

        long expected = new StateHash().mix(5)
                                       .mixLong(new StateHash().mix(1).mix(3).getValue())
                                       .mixLong(new StateHash().mix(2).getValue())
                                       .mixLong(StateHash.OFFSET_BASIS)
                                       .mixLong(StateHash.OFFSET_BASIS)
                                       .getValue();

        Assertions.assertEquals(expected, hash.getValue());
        Assertions.assertEquals(expected, hash.getPartValue());
        Assertions.assertThrows(IllegalStateException.class, () -> hash.getLane(0));
        Assertions.assertThrows(IllegalStateException.class, hash::finishLanes);
        Assertions.assertThrows(IllegalStateException.class, () -> hash.startLanes().startLanes());

        hash.reset().startLanes().finishLanes();

        Assertions.assertEquals(new StateHash().mixLong(StateHash.OFFSET_BASIS).mixLong(StateHash.OFFSET_BASIS)
                                               .mixLong(StateHash.OFFSET_BASIS).mixLong(StateHash.OFFSET_BASIS).getValue(),
                                hash.getValue(), "a reset ends the started lanes and the next start resets them");
    }
}
