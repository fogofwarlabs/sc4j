package org.fogofwarlabs.sc4j.engine.state;

import org.fogofwarlabs.sc4j.engine.state.StateHashBreakdown.Part;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests that a {@link StateHashBreakdown} holds its parts unchanged and names the parts that differ from another breakdown.
 */
final class StateHashBreakdownTest {
    private static final long STATE_HASH = 0x1234L;

    @Test
    void find_different_parts_should_name_the_changed_parts_then_the_parts_only_the_other_holds() {
        List<Part> ownParts = List.of(new Part("same", 1L), new Part("changed", 2L), new Part("own only", 3L));
        List<Part> otherParts = List.of(new Part("other only", 4L), new Part("changed", 5L), new Part("same", 1L));
        StateHashBreakdown own = new StateHashBreakdown(STATE_HASH, ownParts);
        StateHashBreakdown other = new StateHashBreakdown(STATE_HASH, otherParts);

        Assertions.assertEquals(List.of("changed", "own only", "other only"), own.findDifferentParts(other));
        Assertions.assertEquals(List.of(), own.findDifferentParts(own));
        Assertions.assertEquals(List.of("same", "changed", "own only"), own.getNames());
        Assertions.assertThrows(UnsupportedOperationException.class, () -> own.getParts().add(new Part("added", 6L)));
    }

    @Test
    void find_different_parts_should_compare_a_repeated_name_in_its_order() {
        StateHashBreakdown own = new StateHashBreakdown(STATE_HASH, List.of(new Part("region", 1L), new Part("region", 2L), new Part("region", 3L)));
        StateHashBreakdown other = new StateHashBreakdown(STATE_HASH, List.of(new Part("region", 1L), new Part("region", 9L)));

        Assertions.assertEquals(List.of("region", "region"), own.findDifferentParts(other));
        Assertions.assertEquals(List.of("region", "region"), other.findDifferentParts(own));
    }
}
