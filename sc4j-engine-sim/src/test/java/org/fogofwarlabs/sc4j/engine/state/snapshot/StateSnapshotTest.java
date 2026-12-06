package org.fogofwarlabs.sc4j.engine.state.snapshot;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepGameScenario;
import org.fogofwarlabs.sc4j.engine.replay.ReplayGameScenario;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.*;
import java.util.Arrays;

/**
 * Tests state snapshots of an engine-only skirmish game (the engine default systems and pools, two computer players): a snapshot restored into
 * another game of the same definition, even one that already ran with another seed, reaches the captured game's state hash in every later
 * tick, a snapshot whose wire form is cut short or whose values were changed is refused, the wire form reads back from an input that reports
 * no available bytes, and a snapshot without the local section restores the shared state and keeps the local state of the game it restores into.
 */
final class StateSnapshotTest {
    private static final int SNAPSHOT_TICK = 900;
    private static final int LATER_TICK_COUNT = 900;
    private static final int DISTURBING_TICK_COUNT = 50;
    /**
     * The position of the lowest byte of the captured tick number in the wire form: after the tick, the state hash and the values length come
     * the values, which start with the tick clock.
     */
    private static final int CLOCK_TICK_LOW_BYTE = Integer.BYTES + Long.BYTES + Integer.BYTES + Integer.BYTES - 1;

    private static final int MARKED_TICK_COUNT = 40;
    private static final int CAPTURED_MARK = 7;
    private static final int OTHER_MARK = 9;

    private static final @NotNull SystemKey<MarkSystem> MARK_KEY = SystemKey.of("mark", MarkSystem.class);

    /**
     * Keeps a mark of this machine in the local section.
     */
    private static final class MarkSystem implements GameSystem, LocalSnapshotContributor {
        int mark;

        @Override
        public void attach(@NotNull Game game) {
        }

        @Override
        public void writeLocalSnapshot(@NotNull StateSnapshotWriter writer) {
            writer.writeInt(this.mark);
        }

        @Override
        public void readLocalSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            this.mark = reader.readInt();
        }
    }

    private static @NotNull Game createMarkedGame() throws IOException {
        LockstepGameScenario scenario = new LockstepGameScenario();
        GameDefinition definition = scenario.createDefinition().useSystem(MARK_KEY, context -> new MarkSystem()).build();

        return Game.create(definition, scenario.createSetup(LockstepGameScenario.SEED));
    }

    private static long @NotNull [] runTicks(@NotNull Game game, int count) {
        Simulation simulation = new Simulation(game);
        long[] hashes = new long[count];

        for (int tick = 0; tick < count; tick++) {
            simulation.tick();
            hashes[tick] = game.computeStateHash();
        }

        return hashes;
    }

    private static byte @NotNull [] writeWireForm(@NotNull StateSnapshot snapshot) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream output = new DataOutputStream(bytes);

        snapshot.write(output);
        output.flush();

        return bytes.toByteArray();
    }

    private static @NotNull StateSnapshot readWireForm(byte @NotNull [] contents) throws IOException {
        return StateSnapshot.read(new DataInputStream(new ByteArrayInputStream(contents)));
    }


    private final @NotNull ReplayGameScenario scenario;

    StateSnapshotTest() throws IOException {
        this.scenario = new ReplayGameScenario();
    }

    @Test
    void restored_skirmish_reaches_the_captured_game_state_hash_in_every_later_tick() throws IOException {
        GameSetup setup = this.scenario.createSetup(ReplayGameScenario.SEED);
        Game captured = this.scenario.createGame(setup);

        runTicks(captured, SNAPSHOT_TICK);

        StateSnapshot snapshot = readWireForm(writeWireForm(StateSnapshot.capture(captured)));
        long[] expected = runTicks(captured, LATER_TICK_COUNT);
        Game restored = this.scenario.createGame(this.scenario.createSetup(ReplayGameScenario.SEED + 1));

        runTicks(restored, DISTURBING_TICK_COUNT);
        snapshot.restore(restored);

        Assertions.assertEquals(SNAPSHOT_TICK, snapshot.getTick());
        Assertions.assertEquals(SNAPSHOT_TICK, restored.getClock().getGameTime());
        Assertions.assertEquals(snapshot.getStateHash(), restored.computeStateHash());
        Assertions.assertArrayEquals(expected, runTicks(restored, LATER_TICK_COUNT));
        Assertions.assertTrue(captured.getPool(Unit.KIND).getAllocatedCount() > 0);
    }

    @Test
    void restore_should_refuse_a_cut_or_changed_snapshot() throws IOException {
        Game captured = this.scenario.createGame(this.scenario.createSetup(ReplayGameScenario.SEED));

        runTicks(captured, SNAPSHOT_TICK);

        byte[] contents = writeWireForm(StateSnapshot.capture(captured));
        byte[] changed = contents.clone();

        changed[CLOCK_TICK_LOW_BYTE]++;

        StateSnapshot changedSnapshot = readWireForm(changed);
        Game target = this.scenario.createGame(this.scenario.createSetup(ReplayGameScenario.SEED));

        Assertions.assertThrows(IOException.class, () -> readWireForm(Arrays.copyOf(contents, contents.length - 1)));
        Assertions.assertThrows(IOException.class, () -> changedSnapshot.restore(target));
    }

    @Test
    void read_should_read_a_snapshot_from_an_input_that_reports_no_available_bytes() throws IOException {
        Game captured = this.scenario.createGame(this.scenario.createSetup(ReplayGameScenario.SEED));
        byte[] contents = writeWireForm(StateSnapshot.capture(captured));
        InputStream unbuffered = new FilterInputStream(new ByteArrayInputStream(contents)) {
            @Override
            public int available() {
                return 0;
            }
        };
        StateSnapshot read = StateSnapshot.read(new DataInputStream(unbuffered));

        Assertions.assertArrayEquals(contents, writeWireForm(read));
    }

    @Test
    void snapshot_without_local_section_restores_the_shared_state_and_keeps_the_local_state() throws IOException {
        Game captured = createMarkedGame();

        captured.getSystem(MARK_KEY).mark = CAPTURED_MARK;
        runTicks(captured, MARKED_TICK_COUNT);

        StateSnapshot full = StateSnapshot.capture(captured);
        StateSnapshot shared = readWireForm(writeWireForm(full.withoutLocalSection()));
        long[] expected = runTicks(captured, MARKED_TICK_COUNT);
        Game restored = createMarkedGame();
        Game refused = createMarkedGame();

        restored.getSystem(MARK_KEY).mark = OTHER_MARK;
        shared.restoreShared(restored);

        Assertions.assertTrue(full.getLocalSize() > 0);
        Assertions.assertEquals(0, shared.getLocalSize());
        Assertions.assertEquals(full.getSize() - full.getLocalSize(), shared.getSize());
        Assertions.assertSame(shared, shared.withoutLocalSection());
        Assertions.assertEquals(full.getStateHash(), restored.computeStateHash());
        Assertions.assertEquals(OTHER_MARK, restored.getSystem(MARK_KEY).mark, "the game keeps its own local state");
        Assertions.assertArrayEquals(expected, runTicks(restored, MARKED_TICK_COUNT));
        Assertions.assertThrows(IOException.class, () -> shared.restore(refused), "a full restore needs the local section");
    }
}
