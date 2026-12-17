package org.fogofwarlabs.sc4j.engine.state;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests the parts of a state hash breakdown: each part hashed alone in the pass of the breakdown's scope, and the names of nested parts.
 */
final class StateHashPartsTest {
    private static final long STATE_HASH = 0x1234L;

    /**
     * Names one part of its own and the parts of a nested contributor.
     */
    private static final class NestingPart implements StateHashPartContributor {
        private final int value;
        private final @NotNull StateHashPartContributor nested;

        private NestingPart(int value, @NotNull StateHashPartContributor nested) {
            this.value  = value;
            this.nested = nested;
        }

        @Override
        public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
            hash.mix(this.value);
            this.nested.contributeStateHash(hash, scope);
        }

        @Override
        public void contributeStateHashParts(@NotNull StateHashParts parts) {
            parts.add("value", (hash, scope) -> hash.mix(this.value));
            parts.addParts("nested", this.nested);
        }
    }

    /**
     * Names one part.
     */
    private static final class LeafPart implements StateHashPartContributor {
        private final int value;

        private LeafPart(int value) {
            this.value = value;
        }

        @Override
        public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
            hash.mix(this.value);
        }

        @Override
        public void contributeStateHashParts(@NotNull StateHashParts parts) {
            parts.add("leaf", this);
        }
    }

    @Test
    void add_should_hash_each_part_alone() {
        StateHashParts parts = new StateHashParts(0, StateScope.SHARED);

        parts.add("first", (hash, scope) -> hash.mix(1));
        parts.add("second", (hash, scope) -> hash.mix(2).mix(3));
        parts.add("known", new StateHash().mix(4).getValue());

        StateHashBreakdown breakdown = parts.createBreakdown(STATE_HASH);

        Assertions.assertEquals(STATE_HASH, breakdown.getStateHash());
        Assertions.assertEquals(List.of("first", "second", "known"), breakdown.getNames());
        Assertions.assertEquals(new StateHash().mix(1).getValue(), breakdown.getParts().get(0).getHash());
        Assertions.assertEquals(new StateHash().mix(2).mix(3).getValue(), breakdown.getParts().get(1).getHash());
        Assertions.assertEquals(new StateHash().mix(4).getValue(), breakdown.getParts().get(2).getHash());
    }

    @Test
    void add_should_hash_each_part_in_the_pass_of_the_scope() {
        StateHashContributor part = (hash, scope) -> hash.mix(scope.ordinal());
        StateHashParts shared = new StateHashParts(1, StateScope.SHARED);
        StateHashParts full = new StateHashParts(1, StateScope.MACHINE);

        shared.add("part", part);
        full.add("part", part);

        Assertions.assertSame(StateScope.MACHINE, full.getScope());
        Assertions.assertEquals(new StateHash().mix(StateScope.SHARED.ordinal()).getValue(),
                                shared.createBreakdown(STATE_HASH).getParts().get(0).getHash());
        Assertions.assertEquals(new StateHash().mix(StateScope.MACHINE.ordinal()).getValue(),
                                full.createBreakdown(STATE_HASH).getParts().get(0).getHash());
        Assertions.assertThrows(IllegalArgumentException.class, () -> new StateHashParts(0, StateScope.LOCAL));
    }

    @Test
    void add_parts_should_name_nested_parts_after_their_holders() {
        StateHashParts parts = new StateHashParts(1, StateScope.SHARED);
        NestingPart part = new NestingPart(5, new LeafPart(7));

        parts.add("system outer", part);
        parts.addParts("system outer", part);
        parts.add("after", (hash, scope) -> hash.mix(9));

        StateHashBreakdown breakdown = parts.createBreakdown(STATE_HASH);

        Assertions.assertEquals(List.of("system outer", "system outer value", "system outer nested leaf", "after"), breakdown.getNames());
        Assertions.assertEquals(4, parts.getCount());
        Assertions.assertEquals(new StateHash().mix(5).mix(7).getValue(), breakdown.getParts().get(0).getHash());
        Assertions.assertEquals(new StateHash().mix(7).getValue(), breakdown.getParts().get(2).getHash());
    }
}
