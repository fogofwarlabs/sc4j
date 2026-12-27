package org.fogofwarlabs.sc4j.engine.state.snapshot;

import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.TickListener;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.*;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests that systems with local state rebuild it after every restore, before the tick listeners hear the restore, and that a rebuild that
 * changes the shared state fails a checked restore only.
 */
final class LocalStateRebuilderTest {
    private static final int CAPTURED_COUNT = 3;

    private static final @NotNull SystemKey<TallySystem> KEY = SystemKey.of("tally", TallySystem.class);

    /**
     * Keeps a shared count and a local copy of it rebuilt after every restore.
     */
    private static final class TallySystem implements GameSystem, StateHashContributor, SnapshotContributor, LocalStateRebuilder {
        int count;

        int localCopy;

        int rebuilds;
        boolean changingSharedState;

        @Override
        public void attach(@NotNull Game game) {
            game.addStateContributor(KEY.getName(), this, StateScope.SHARED);
        }

        @Override
        public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
            hash.mix(this.count);
        }

        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            writer.writeInt(this.count);
        }

        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            this.count = reader.readInt();
        }

        @Override
        public void rebuildLocalState() {
            this.localCopy = this.count;
            this.rebuilds++;

            if (this.changingSharedState) {
                this.count++;
            }
        }
    }

    private static @NotNull Game createGame() {
        GameDefinition definition = new GameDefinition.Builder().useSystem(KEY, context -> new TallySystem()).build();
        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .build();

        return Game.create(definition, setup);
    }

    @Test
    void a_restore_rebuilds_the_local_state_before_the_tick_listeners_hear_it() throws IOException {
        Game game = createGame();
        TallySystem tally = game.getSystem(KEY);
        Simulation simulation = new Simulation(game);
        StateSnapshotBuffer buffer = new StateSnapshotBuffer();
        List<String> log = new ArrayList<>();

        simulation.addTickListener(new TickListener() {
            @Override
            public void onTick(@NotNull Game tickGame, int tick) {
            }

            @Override
            public void onRestore(@NotNull Game restoredGame, int tick) {
                log.add("restore " + tally.localCopy);
            }
        });

        tally.count = CAPTURED_COUNT;
        buffer.capture(game, true);
        tally.count = CAPTURED_COUNT + 1;

        Assertions.assertEquals(0, tally.rebuilds, "the creation of a game rebuilds nothing");

        simulation.restore(buffer, false);

        Assertions.assertEquals(List.of("restore " + CAPTURED_COUNT), log, "the listeners hear the rebuilt local state");
        Assertions.assertEquals(1, tally.rebuilds);

        Game loaded = createGame();

        StateSnapshot.capture(game).restore(loaded);

        Assertions.assertEquals(CAPTURED_COUNT, loaded.getSystem(KEY).localCopy, "a game read from a snapshot rebuilds its local state too");
    }

    @Test
    void restore_should_rebuild_nothing_when_it_rejects_the_snapshot() throws IOException {
        Game game = createGame();
        Game loaded = createGame();
        StateSnapshot snapshot = StateSnapshot.capture(game);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();

        snapshot.write(new DataOutputStream(bytes));

        byte[] wire = bytes.toByteArray();
        int sharedSize = snapshot.getSize() - snapshot.getLocalSize();
        int sharedEnd = Integer.BYTES + Long.BYTES + Integer.BYTES + sharedSize;
        byte[] longer = new byte[wire.length + 1];

        // The wire form holds the tick, the state hash and the length of the shared values in front of them, then the local section.
        System.arraycopy(wire, 0, longer, 0, sharedEnd);
        System.arraycopy(wire, sharedEnd, longer, sharedEnd + 1, wire.length - sharedEnd);
        ByteBuffer.wrap(longer).putInt(Integer.BYTES + Long.BYTES, sharedSize + 1);
        ByteBuffer.wrap(wire).putLong(Integer.BYTES, snapshot.getStateHash() + 1);

        StateSnapshot leftover = StateSnapshot.read(new DataInputStream(new ByteArrayInputStream(longer)));
        StateSnapshot otherHash = StateSnapshot.read(new DataInputStream(new ByteArrayInputStream(wire)));

        Assertions.assertThrows(IOException.class, () -> leftover.restore(loaded), "values are left over");
        Assertions.assertThrows(IOException.class, () -> otherHash.restore(loaded), "the restored game does not reach the snapshot's hash");
        Assertions.assertEquals(0, loaded.getSystem(KEY).rebuilds);
    }

    @Test
    void restore_should_fail_when_a_rebuild_changes_the_shared_state_and_the_restore_checks_the_state_hash() {
        Game game = createGame();
        TallySystem tally = game.getSystem(KEY);
        StateSnapshotBuffer buffer = new StateSnapshotBuffer();
        StateSnapshot snapshot = StateSnapshot.capture(game);

        buffer.capture(game, true);
        tally.changingSharedState = true;

        Assertions.assertThrows(IllegalStateException.class, () -> buffer.restore(game, true));
        Assertions.assertThrows(IllegalStateException.class, () -> snapshot.restore(game), "a snapshot read from elsewhere always checks");
        Assertions.assertEquals(2, tally.rebuilds);
    }

    @Test
    void restore_should_rebuild_without_any_check_when_the_restore_is_unchecked() throws IOException {
        Game game = createGame();
        TallySystem tally = game.getSystem(KEY);
        StateSnapshotBuffer buffer = new StateSnapshotBuffer();

        tally.count = CAPTURED_COUNT;
        buffer.capture(game, false);
        tally.changingSharedState = true;

        Assertions.assertFalse(buffer.isHashed(), "a capture asked without the state hash computes none");
        Assertions.assertThrows(IllegalStateException.class, () -> buffer.restore(game, true), "a checked restore needs the state hash");
        Assertions.assertEquals(0, tally.rebuilds, "a refused restore reads and rebuilds nothing");

        buffer.restore(game, false);

        Assertions.assertEquals(1, tally.rebuilds);
        Assertions.assertEquals(CAPTURED_COUNT, tally.localCopy);
        Assertions.assertEquals(CAPTURED_COUNT + 1, tally.count, "an unchecked restore does not check the rebuild");
    }
}
