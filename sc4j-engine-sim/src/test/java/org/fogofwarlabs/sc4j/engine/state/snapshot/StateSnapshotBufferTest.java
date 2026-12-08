package org.fogofwarlabs.sc4j.engine.state.snapshot;

import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.ColumnScope;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepGameScenario;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests that a buffer keeps the state hash of a capture only when asked, and that a restore checks the read state against it only when asked: a
 * checked restore of a capture that misses hashed state fails, an unchecked one computes no hash and leaves the missed state as it is. On the
 * headless skirmish game, a restore brings the local section back, the restored local columns with it, while a restore of the shared part keeps
 * the local state and rebuilds the rest, and no state hash covers the local section. A capture with a reference capture copies a part whose
 * revision did not change from there, with the bytes a full capture writes.
 */
final class StateSnapshotBufferTest {
    private static final int CAPTURED_COUNT = 3;
    private static final int CAPTURED_HIDDEN = 5;

    private static final int CAPTURED_MARK = 7;
    private static final int CAPTURED_ALERT = 11;
    private static final int CAPTURED_HOVER = 13;
    private static final int TICK_COUNT = 4;

    private static final int TABLE_SIZE = 64;
    private static final int CHANGED_INDEX = 5;
    private static final int CHANGED_VALUE = 17;

    private static final @NotNull SystemKey<CounterSystem> KEY = SystemKey.of("counter", CounterSystem.class);
    private static final @NotNull SystemKey<InterfaceSystem> INTERFACE_KEY = SystemKey.of("interface", InterfaceSystem.class);
    private static final @NotNull SystemKey<TableSystem> TABLE_KEY = SystemKey.of("table", TableSystem.class);

    private static final @NotNull ColumnKey<IntColumn> ALERT = ColumnKey.ofInt("alert", 0, ColumnReset.ON_ALLOCATE).withScope(ColumnScope.RESTORED_LOCAL);
    private static final @NotNull ColumnKey<IntColumn> HOVER = ColumnKey.ofInt("hover", 0, ColumnReset.ON_ALLOCATE).withScope(ColumnScope.LOCAL);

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

    /**
     * Keeps local interface values of this machine: a mark in the local section, a restored local alert column and a local hover column of the
     * units, and the number of its local state rebuilds.
     */
    private static final class InterfaceSystem implements GameSystem, LocalSnapshotContributor, LocalStateRebuilder {
        int mark;
        int rebuilds;

        @Override
        public void declareColumns(@NotNull ColumnRegistrar registrar) {
            registrar.addColumn(Unit.KIND, ALERT);
            registrar.addColumn(Unit.KIND, HOVER);
        }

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

        @Override
        public void rebuildLocalState() {
            this.rebuilds++;
        }
    }

    /**
     * Keeps a table of values that it hashes and snapshots, with a revision that every change of the table and every read of it increases, and
     * counts how often it writes its values.
     */
    private static final class TableSystem implements GameSystem, StateHashContributor, SnapshotContributor {
        final int @NotNull [] values;
        long revision;
        int writes;

        TableSystem() {
            this.values   = new int[TABLE_SIZE];
            this.revision = 0L;
            this.writes   = 0;
        }

        void set(int index, int value) {
            this.values[index] = value;
            this.revision++;
        }

        @Override
        public void attach(@NotNull Game game) {
        }

        @Override
        public void contributeStateHash(@NotNull StateHash hash) {
            hash.mixArray(this.values);
        }

        @Override
        public long getSnapshotRevision() {
            return this.revision;
        }

        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            this.writes++;
            writer.writeInts(this.values);
        }

        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            reader.readInts(this.values);
            this.revision++;
        }
    }

    /**
     * Collects the parts that a capture copies from its reference capture.
     */
    private static final class CopiedParts implements SnapshotPartListener {
        final @NotNull List<@NotNull SnapshotContributor> copied;

        CopiedParts() {
            this.copied = new ArrayList<>();
        }

        @Override
        public void onPartStarted(int index, @NotNull SnapshotContributor part) {
        }

        @Override
        public void onPartWritten(int index, @NotNull SnapshotContributor part, int bytes, boolean copied) {
            if (copied) {
                this.copied.add(part);
            }
        }
    }

    private static @NotNull Game createTableGame() {
        GameDefinition definition = new GameDefinition.Builder()
                .useSystem(KEY, context -> new CounterSystem())
                .useSystem(TABLE_KEY, context -> new TableSystem())
                .build();
        GameSetup setup = new GameSetup.Builder(new MapReference("empty", new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, 0, 0, null))
                .build();

        return Game.create(definition, setup);
    }

    private static byte @NotNull [] toWireBytes(@NotNull StateSnapshotBuffer buffer) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();

        try (DataOutputStream output = new DataOutputStream(bytes)) {
            buffer.toSnapshot().write(output);
        }

        return bytes.toByteArray();
    }

    private static @NotNull Game createSkirmishGame() throws IOException {
        LockstepGameScenario scenario = new LockstepGameScenario();
        GameDefinition definition = scenario.createDefinition().useSystem(INTERFACE_KEY, context -> new InterfaceSystem()).build();

        return Game.create(definition, scenario.createSetup(LockstepGameScenario.SEED));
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
        buffer.capture(game, true);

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
        buffer.capture(game, true);
        counter.count  = CAPTURED_COUNT + 1;
        counter.hidden = CAPTURED_HIDDEN + 1;

        Assertions.assertThrows(IOException.class, () -> buffer.restore(game, true), "the read state misses the hidden value");
        Assertions.assertEquals(CAPTURED_COUNT, counter.count);

        counter.count = CAPTURED_COUNT + 1;

        buffer.restore(game, false);

        Assertions.assertEquals(CAPTURED_COUNT, counter.count);
        Assertions.assertEquals(CAPTURED_HIDDEN + 1, counter.hidden, "an unchecked restore leaves the missed value as it is");
        Assertions.assertNotEquals(buffer.getStateHash(), game.computeStateHash());

        counter.hidden = CAPTURED_HIDDEN;

        buffer.restore(game, true);

        Assertions.assertEquals(buffer.getStateHash(), game.computeStateHash(), "a restore that reaches the captured state hash passes the check");
    }

    @Test
    void restore_brings_back_the_local_section() throws IOException {
        Game game = createSkirmishGame();
        InterfaceSystem ui = game.getSystem(INTERFACE_KEY);
        Simulation simulation = new Simulation(game);
        StateSnapshotBuffer buffer = new StateSnapshotBuffer();

        ui.mark = CAPTURED_MARK;
        buffer.capture(game, true);

        for (int tick = 0; tick < TICK_COUNT; tick++) {
            simulation.tick();
        }

        ui.mark = CAPTURED_MARK + 1;
        buffer.restore(game, true);

        Assertions.assertEquals(0, game.getTick());
        Assertions.assertEquals(CAPTURED_MARK, ui.mark, "the local section holds the mark");
        Assertions.assertEquals(1, ui.rebuilds, "the rest of the local state is rebuilt after the read");
        Assertions.assertEquals(buffer.getSize(), buffer.toSnapshot().getSize());
        Assertions.assertEquals(buffer.getLocalSize(), buffer.toSnapshot().getLocalSize());

        ui.mark = CAPTURED_MARK + 2;
        buffer.toSnapshot().restore(game);

        Assertions.assertEquals(CAPTURED_MARK, ui.mark, "an immutable snapshot carries the local section");
    }

    @Test
    void restore_of_the_shared_part_keeps_the_local_state() throws IOException {
        Game game = createSkirmishGame();
        InterfaceSystem ui = game.getSystem(INTERFACE_KEY);
        Simulation simulation = new Simulation(game);
        StateSnapshotBuffer buffer = new StateSnapshotBuffer();

        ui.mark = CAPTURED_MARK;
        buffer.capture(game, true);

        for (int tick = 0; tick < TICK_COUNT; tick++) {
            simulation.tick();
        }

        ui.mark = CAPTURED_MARK + 1;
        buffer.restoreShared(game, true);

        Assertions.assertEquals(0, game.getTick(), "the shared state is restored");
        Assertions.assertEquals(buffer.getStateHash(), game.computeStateHash());
        Assertions.assertEquals(CAPTURED_MARK + 1, ui.mark, "this machine's local state stays");
        Assertions.assertEquals(1, ui.rebuilds, "the local state is rebuilt from the restored shared state");
    }

    @Test
    void local_section_is_outside_the_state_hash() throws IOException {
        Game game = createSkirmishGame();
        InterfaceSystem ui = game.getSystem(INTERFACE_KEY);
        EntityPool<Unit> units = game.getPool(Unit.KIND);
        Unit unit = units.getFirstUsed();
        long stateHash = game.computeStateHash();
        long sharedHash = game.computeSharedStateHash();
        StateSnapshotBuffer buffer = new StateSnapshotBuffer();

        Assertions.assertNotNull(unit);

        ui.mark = CAPTURED_MARK;
        units.getColumn(ALERT).set(unit.getIndex(), CAPTURED_ALERT);

        Assertions.assertEquals(stateHash, game.computeStateHash());
        Assertions.assertEquals(sharedHash, game.computeSharedStateHash());

        buffer.capture(game, true);

        Assertions.assertEquals(stateHash, buffer.getStateHash());
        Assertions.assertTrue(buffer.getLocalSize() > 0);
        Assertions.assertTrue(buffer.getLocalSize() < buffer.getSize());

        ui.mark = CAPTURED_MARK + 1;
        units.getColumn(ALERT).set(unit.getIndex(), CAPTURED_ALERT + 1);

        Assertions.assertEquals(stateHash, game.computeStateHash(), "other local values keep the state hash");

        buffer.restore(game, true);

        Assertions.assertEquals(CAPTURED_MARK, ui.mark, "a checked restore reads the local section after the check");
    }

    @Test
    void restored_local_column_follows_the_restore() throws IOException {
        Game game = createSkirmishGame();
        EntityPool<Unit> units = game.getPool(Unit.KIND);
        IntColumn alert = units.getColumn(ALERT);
        IntColumn hover = units.getColumn(HOVER);
        Unit unit = units.getFirstUsed();
        StateSnapshotBuffer buffer = new StateSnapshotBuffer();

        Assertions.assertNotNull(unit);

        int index = unit.getIndex();

        alert.set(index, CAPTURED_ALERT);
        hover.set(index, CAPTURED_HOVER);
        buffer.capture(game, true);
        alert.set(index, CAPTURED_ALERT + 1);
        hover.set(index, CAPTURED_HOVER + 1);
        buffer.restore(game, true);

        Assertions.assertEquals(CAPTURED_ALERT, alert.get(index), "the restored local column follows the restore");
        Assertions.assertEquals(CAPTURED_HOVER + 1, hover.get(index), "a local column keeps its value");

        alert.set(index, CAPTURED_ALERT + 2);
        buffer.restoreShared(game, true);

        Assertions.assertEquals(CAPTURED_ALERT + 2, alert.get(index), "a restore of the shared part keeps the restored local column");
    }

    @Test
    void capture_copies_a_part_whose_revision_did_not_change_from_the_reference_capture() throws IOException {
        Game game = createTableGame();
        TableSystem table = game.getSystem(TABLE_KEY);
        CopiedParts listener = new CopiedParts();
        StateSnapshotBuffer first = new StateSnapshotBuffer();
        StateSnapshotBuffer second = new StateSnapshotBuffer();
        StateSnapshotBuffer full = new StateSnapshotBuffer();

        table.set(CHANGED_INDEX, CHANGED_VALUE);
        first.capture(game, true, null, listener);

        Assertions.assertEquals(1, table.writes);
        Assertions.assertTrue(listener.copied.isEmpty(), "a capture without reference writes every part");

        second.capture(game, true, first, listener);
        full.capture(game, true);

        Assertions.assertEquals(List.of(table), listener.copied, "only the part with a tracked revision is copied");
        Assertions.assertEquals(2, table.writes, "the full capture writes the table, the one with the reference does not");
        Assertions.assertArrayEquals(toWireBytes(full), toWireBytes(second), "the copied part holds the bytes the part writes");

        listener.copied.clear();
        table.set(CHANGED_INDEX, CHANGED_VALUE + 1);
        first.capture(game, true, second, listener);

        Assertions.assertTrue(listener.copied.isEmpty(), "a changed part writes its values");
        Assertions.assertEquals(3, table.writes);

        table.set(CHANGED_INDEX, 0);
        second.restore(game, true);

        Assertions.assertEquals(CHANGED_VALUE, table.values[CHANGED_INDEX], "the copied capture restores the table");

        first.capture(game, true, second, listener);

        Assertions.assertTrue(listener.copied.isEmpty(), "a read changes the revision, so the next capture writes the part");
        Assertions.assertEquals(4, table.writes);
    }

    @Test
    void capture_copies_nothing_from_the_capture_of_another_game_or_from_itself() {
        Game game = createTableGame();
        Game other = createTableGame();
        TableSystem table = game.getSystem(TABLE_KEY);
        CopiedParts listener = new CopiedParts();
        StateSnapshotBuffer buffer = new StateSnapshotBuffer();
        StateSnapshotBuffer reference = new StateSnapshotBuffer();

        reference.capture(other, true);
        buffer.capture(game, true, reference, listener);

        Assertions.assertTrue(listener.copied.isEmpty(), "the capture of another game is no reference");

        buffer.capture(game, true, buffer, listener);

        Assertions.assertTrue(listener.copied.isEmpty(), "a buffer is no reference of itself");
        Assertions.assertEquals(2, table.writes);
    }
}
