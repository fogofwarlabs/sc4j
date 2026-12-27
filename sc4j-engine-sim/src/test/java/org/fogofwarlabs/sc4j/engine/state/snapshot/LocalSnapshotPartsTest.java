package org.fogofwarlabs.sc4j.engine.state.snapshot;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepGameScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests that the local parts added to a running game go into the local section of its snapshots by name, and that a restore skips a part removed
 * since the capture and keeps a part added after it.
 */
final class LocalSnapshotPartsTest {
    private static final int FIRST_VALUE = 3;
    private static final int SECOND_VALUE = 5;
    private static final int CHANGED_VALUE = 7;
    private static final int LATE_VALUE = 11;

    /**
     * Holds one local value in the local section.
     */
    private static final class ValuePart implements LocalSnapshotContributor {
        private int value;

        private ValuePart(int value) {
            this.value = value;
        }

        @Override
        public void writeLocalSnapshot(@NotNull StateSnapshotWriter writer) {
            writer.writeInt(this.value);
        }

        @Override
        public void readLocalSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            this.value = reader.readInt();
        }
    }

    private static @NotNull Game createGame() throws IOException {
        LockstepGameScenario scenario = new LockstepGameScenario();

        return Game.create(scenario.createDefinition().build(), scenario.createSetup(LockstepGameScenario.SEED));
    }

    @Test
    void restore_reads_each_added_part_by_name_and_skips_a_removed_part() throws IOException {
        Game game = createGame();
        LocalSnapshotParts parts = game.getLocalParts();
        ValuePart first = new ValuePart(FIRST_VALUE);
        ValuePart second = new ValuePart(SECOND_VALUE);
        StateSnapshotBuffer snapshot = new StateSnapshotBuffer();

        parts.add("first", first);
        parts.add("second", second);
        snapshot.capture(game, true);

        first.value  = CHANGED_VALUE;
        second.value = CHANGED_VALUE;
        parts.remove(first);

        ValuePart late = new ValuePart(LATE_VALUE);

        parts.add("late", late);
        snapshot.restore(game, false);

        Assertions.assertEquals(SECOND_VALUE, second.value, "an added part takes its values back");
        Assertions.assertEquals(CHANGED_VALUE, first.value, "a removed part is skipped");
        Assertions.assertEquals(LATE_VALUE, late.value, "a part added after the capture keeps its values");
        Assertions.assertEquals(2, parts.getCount());
        Assertions.assertTrue(parts.contains(late));
        Assertions.assertFalse(parts.contains(first));
        Assertions.assertThrows(IllegalArgumentException.class, () -> parts.add("late", new ValuePart(0)), "names are unique");
        Assertions.assertThrows(IllegalArgumentException.class, () -> parts.add("other", second), "a part is added once");

        StateSnapshot copied = snapshot.toSnapshot();

        second.value = CHANGED_VALUE;
        copied.restore(game);

        Assertions.assertEquals(SECOND_VALUE, second.value, "the immutable snapshot holds the same local section");
    }
}
