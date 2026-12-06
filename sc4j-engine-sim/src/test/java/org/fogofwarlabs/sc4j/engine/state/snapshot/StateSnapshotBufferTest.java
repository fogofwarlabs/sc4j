package org.fogofwarlabs.sc4j.engine.state.snapshot;

import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests that a buffer keeps the state hash of a capture only when asked, and that a restore checks the read state against it only when asked: a
 * checked restore of a capture that misses hashed state fails, an unchecked one computes no hash and leaves the missed state as it is.
 */
final class StateSnapshotBufferTest {
    private static final int CAPTURED_COUNT = 3;
    private static final int CAPTURED_HIDDEN = 5;

    private static final @NotNull SystemKey<CounterSystem> KEY = SystemKey.of("counter", CounterSystem.class);

    /**
     * Keeps a count that it hashes and snapshots and a hidden value that it hashes but leaves out of the snapshot.
     */
    private static final class CounterSystem implements GameSystem, StateHashContributor, SnapshotContributor {
        int count;
        int hidden;

        @Override
        public void attach(@NotNull Game game) {
        }

        @Override
        public void contributeStateHash(@NotNull StateHash hash) {
            hash.mix(this.count);
            hash.mix(this.hidden);
        }

        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            writer.writeInt(this.count);
        }

        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            this.count = reader.readInt();
        }
    }

    private static @NotNull Game createGame() {
        GameDefinition definition = new GameDefinition.Builder().useSystem(KEY, context -> new CounterSystem()).build();
        GameSetup setup = new GameSetup.Builder(new MapReference("empty", new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, 0, 0, null))
                .build();

        return Game.create(definition, setup);
    }

    @Test
    void capture_should_keep_the_state_hash_only_when_asked() {
        Game game = createGame();
        StateSnapshotBuffer buffer = new StateSnapshotBuffer();

        game.getSystem(KEY).count = CAPTURED_COUNT;
        buffer.capture(game);

        Assertions.assertTrue(buffer.isHashed());
        Assertions.assertEquals(game.computeStateHash(), buffer.getStateHash());
        Assertions.assertEquals(game.computeStateHash(), buffer.toSnapshot().getStateHash());

        buffer.capture(game, false);

        Assertions.assertFalse(buffer.isHashed());
        Assertions.assertEquals(0L, buffer.getStateHash());
        Assertions.assertThrows(IllegalStateException.class, buffer::toSnapshot, "an immutable snapshot needs the state hash");
    }

    @Test
    void restore_should_check_the_read_state_against_the_captured_state_hash_only_when_asked() throws IOException {
        Game game = createGame();
        CounterSystem counter = game.getSystem(KEY);
        StateSnapshotBuffer buffer = new StateSnapshotBuffer();

        counter.count  = CAPTURED_COUNT;
        counter.hidden = CAPTURED_HIDDEN;
        buffer.capture(game);
        counter.count  = CAPTURED_COUNT + 1;
        counter.hidden = CAPTURED_HIDDEN + 1;

        Assertions.assertThrows(IOException.class, () -> buffer.restore(game, true), "the read state misses the hidden value");
        Assertions.assertEquals(CAPTURED_COUNT, counter.count);

        counter.count = CAPTURED_COUNT + 1;

        buffer.restore(game);

        Assertions.assertEquals(CAPTURED_COUNT, counter.count);
        Assertions.assertEquals(CAPTURED_HIDDEN + 1, counter.hidden, "an unchecked restore leaves the missed value as it is");
        Assertions.assertNotEquals(buffer.getStateHash(), game.computeStateHash());

        counter.hidden = CAPTURED_HIDDEN;

        buffer.restore(game, true);

        Assertions.assertEquals(buffer.getStateHash(), game.computeStateHash(), "a restore that reaches the captured state hash passes the check");
    }
}
