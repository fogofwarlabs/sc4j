package org.fogofwarlabs.sc4j.engine.random;

import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the engine default generator: the PCG32 reference sequence, the active gate, ranges and saved states.
 */
final class PcgRandomTest {
    private static @NotNull PcgRandom createActive(long seed, long stream) {
        PcgRandom random = new PcgRandom(seed, stream);

        random.setActive(true);

        return random;
    }

    private static long computeHash(@NotNull RandomState state) {
        PcgRandom random = new PcgRandom(0L, 0L);

        random.restoreState(state);

        return computeHash(random);
    }

    private static long computeHash(@NotNull PcgRandom random) {
        StateHash hash = new StateHash();

        random.contributeStateHash(hash, StateScope.MACHINE);

        return hash.getValue();
    }


    @Test
    void next_should_return_the_high_bits_of_the_pcg32_reference_sequence() {
        // The 32-bit outputs of the PCG32 reference generator for seed 42 and stream 54.
        int[] reference = {0xa15c02b7, 0x7b47f409, 0xba1d3330, 0x83d2f293, 0xbfa4784b, 0xcbed606e};
        PcgRandom random = createActive(42L, 54L);

        for (int expected : reference) {
            Assertions.assertEquals(expected >>> 1, random.next());
        }

        Assertions.assertEquals(31, random.getOutputBits());
    }

    @Test
    void inactive_generator_refuses_a_draw_without_advancing() {
        PcgRandom random = new PcgRandom(7L, PcgRandom.DEFAULT_STREAM);
        RandomState before = random.saveState();

        Assertions.assertFalse(random.isActive());
        Assertions.assertThrows(IllegalStateException.class, random::next);
        Assertions.assertThrows(IllegalStateException.class, () -> random.nextRange(-5, 5));
        Assertions.assertEquals(before, random.saveState());

        Assertions.assertFalse(random.setActive(true));
        Assertions.assertTrue(random.setActive(true));
    }

    @Test
    void next_range_should_cover_the_inclusive_range() {
        PcgRandom random = createActive(11L, PcgRandom.DEFAULT_STREAM);
        boolean[] seen = new boolean[4];

        for (int draw = 0; draw < 1000; draw++) {
            int value = random.nextRange(10, 13);

            Assertions.assertTrue(value >= 10 && value <= 13, () -> "out of range: " + value);

            seen[value - 10] = true;
        }

        for (boolean value : seen) {
            Assertions.assertTrue(value);
        }

        Assertions.assertEquals(Integer.MIN_VALUE, createActive(1L, 1L).nextRange(Integer.MIN_VALUE, Integer.MIN_VALUE));
        Assertions.assertThrows(IllegalArgumentException.class, () -> random.nextRange(2, 1));
    }

    @Test
    void next_bits_should_join_the_high_bits_of_as_many_values_as_the_count_needs() {
        PcgRandom values = createActive(42L, 54L);
        long first = values.next();
        long second = values.next();
        long third = values.next();
        PcgRandom random = createActive(42L, 54L);
        RandomState start = random.saveState();
        RandomState end = values.saveState();

        Assertions.assertEquals(first << 31 | second, random.nextBits(62));
        Assertions.assertEquals(third >>> 26, random.nextBits(5));
        Assertions.assertEquals(end, random.saveState(), "each value is drawn once");

        random.restoreState(start);

        Assertions.assertEquals(first << 21 | second >>> 10, random.nextBits(52));

        random.restoreState(start);

        Assertions.assertEquals(first << 33 | second << 2 | third >>> 29, random.nextBits(Long.SIZE));
        Assertions.assertThrows(IllegalArgumentException.class, () -> random.nextBits(0));
        Assertions.assertThrows(IllegalArgumentException.class, () -> random.nextBits(Long.SIZE + 1));
    }

    @Test
    void restore_state_should_reproduce_the_draws_and_keep_the_gate() {
        PcgRandom random = createActive(99L, PcgRandom.DEFAULT_STREAM);

        random.next();

        RandomState saved = random.saveState();
        int[] expected = new int[16];

        for (int index = 0; index < expected.length; index++) {
            expected[index] = random.next();
        }

        random.restoreState(saved);

        for (int index = 0; index < expected.length; index++) {
            Assertions.assertEquals(expected[index], random.next());
        }

        PcgRandom other = new PcgRandom(5L, 5L);

        other.restoreState(saved);

        Assertions.assertEquals(saved, other.saveState());
        Assertions.assertFalse(other.isActive());
        Assertions.assertEquals(computeHash(saved), computeHash(other.saveState()));
    }

    @Test
    void active_flag_should_stay_out_of_the_saved_state_and_the_hash() {
        PcgRandom random = new PcgRandom(3L, PcgRandom.DEFAULT_STREAM);
        RandomState inactiveState = random.saveState();
        long inactiveHash = computeHash(random);

        random.setActive(true);

        Assertions.assertEquals(inactiveState, random.saveState());
        Assertions.assertEquals(inactiveHash, computeHash(random));
    }

    @Test
    void restore_state_should_reject_a_state_of_another_generator() {
        PcgRandom random = new PcgRandom(1L, 1L);

        Assertions.assertThrows(IllegalArgumentException.class, () -> random.restoreState(RandomState.of(1, 2, 3)));
        Assertions.assertThrows(IllegalArgumentException.class, () -> random.restoreState(RandomState.of(1, 2, 2, 0)));
    }

    @Test
    void factory_should_create_equal_generators_for_equal_seeds() {
        RandomFactory factory = PcgRandom.factory();

        Assertions.assertEquals(factory.create(123L).saveState(), factory.create(123L).saveState());
        Assertions.assertNotEquals(factory.create(123L).saveState(), factory.create(124L).saveState());
    }
}
