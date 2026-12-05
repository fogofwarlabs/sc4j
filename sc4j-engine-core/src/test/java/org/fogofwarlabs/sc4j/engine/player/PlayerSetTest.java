package org.fogofwarlabs.sc4j.engine.player;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests that a player set holds the players it is made of, beyond one word of players, and leaves itself unchanged by its operations.
 */
final class PlayerSetTest {
    private static final int PLAYER_COUNT = 70;
    private static final int HIGH_INDEX = 66;

    @Test
    void with_should_add_a_player_and_keep_the_set_unchanged() {
        Player low = new Player(1);
        Player high = new Player(HIGH_INDEX);
        PlayerSet empty = PlayerSet.none(PLAYER_COUNT);
        PlayerSet set = empty.with(low).with(high);

        Assertions.assertTrue(empty.isEmpty());
        Assertions.assertEquals(2, set.getSize());
        Assertions.assertTrue(set.contains(low));
        Assertions.assertTrue(set.contains(high));
        Assertions.assertFalse(set.contains(new Player(2)));
        Assertions.assertFalse(set.contains(new Player(PLAYER_COUNT)));
        Assertions.assertEquals(2, set.getWordCount());
        Assertions.assertSame(set, set.with(low));
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> set.with(new Player(PLAYER_COUNT)));
    }

    @Test
    void find_next_index_should_visit_the_players_in_ascending_order() {
        PlayerSet set = PlayerSet.of(PLAYER_COUNT, new Player(HIGH_INDEX), new Player(3), new Player(0));

        Assertions.assertEquals(0, set.findNextIndex(0));
        Assertions.assertEquals(3, set.findNextIndex(1));
        Assertions.assertEquals(HIGH_INDEX, set.findNextIndex(4));
        Assertions.assertEquals(-1, set.findNextIndex(HIGH_INDEX + 1));
        Assertions.assertEquals("PlayerSet[0, 3, 66]", set.toString());
    }

    @Test
    void union_and_without_should_combine_sets_of_one_player_count() {
        PlayerSet first = PlayerSet.of(PLAYER_COUNT, new Player(0), new Player(HIGH_INDEX));
        PlayerSet second = PlayerSet.of(PLAYER_COUNT, new Player(1));
        PlayerSet union = first.union(second);

        Assertions.assertEquals(PlayerSet.of(PLAYER_COUNT, new Player(0), new Player(1), new Player(HIGH_INDEX)), union);
        Assertions.assertEquals(second, union.without(new Player(0)).without(new Player(HIGH_INDEX)));
        Assertions.assertEquals(PLAYER_COUNT, PlayerSet.all(PLAYER_COUNT).getSize());
        Assertions.assertNotEquals(PlayerSet.none(PLAYER_COUNT), PlayerSet.none(PLAYER_COUNT - 1));
        Assertions.assertThrows(IllegalArgumentException.class, () -> first.union(PlayerSet.none(PLAYER_COUNT - 1)));
    }
}
