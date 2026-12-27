package org.fogofwarlabs.sc4j.engine.game;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests that a team is a value of its number, that {@link Team#NONE} is the team of number {@code -1}, and that only the same team other than
 * {@link Team#NONE} is allied.
 */
final class TeamTest {
    @Test
    void of_should_give_equal_teams_for_a_number_and_none_for_minus_one() {
        Assertions.assertEquals(Team.of(2), Team.of(2));
        Assertions.assertEquals(Team.of(2).hashCode(), Team.of(2).hashCode());
        Assertions.assertNotEquals(Team.of(1), Team.of(2));
        Assertions.assertEquals(2, Team.of(2).getNumber());
        Assertions.assertSame(Team.NONE, Team.of(Team.NONE.getNumber()));
        Assertions.assertNotEquals(Team.NONE, Team.of(0));
        Assertions.assertThrows(IllegalArgumentException.class, () -> Team.of(-2));
    }

    @Test
    void is_allied_with_should_hold_for_the_same_team_and_never_for_none() {
        Assertions.assertTrue(Team.of(1).isAlliedWith(Team.of(1)));
        Assertions.assertFalse(Team.of(1).isAlliedWith(Team.of(0)));
        Assertions.assertFalse(Team.NONE.isAlliedWith(Team.NONE));
        Assertions.assertFalse(Team.NONE.isAlliedWith(Team.of(0)));
        Assertions.assertFalse(Team.of(0).isAlliedWith(Team.NONE));
    }
}
