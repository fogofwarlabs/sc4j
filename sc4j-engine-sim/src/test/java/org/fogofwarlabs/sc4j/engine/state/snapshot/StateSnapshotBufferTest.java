package org.fogofwarlabs.sc4j.engine.state.snapshot;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.work.ComputeLane;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.base.work.WorkService;
import org.fogofwarlabs.sc4j.base.work.WorkSettings;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.TypeResolver;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepGameScenario;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Tests captures and checked, unchecked and shared-only restores of a state snapshot buffer, the copy of unchanged parts from a reference
 * capture, the constant arrays a capture keeps by reference, the parts a capture writes apart from its frame, and captures whose batches of parts
 * run through a pooled compute lane.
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

    private static final int ARCHIVE_SIZE = 4096;
    private static final int ARCHIVE_MARK = 19;

    private static final int SKIRMISH_TICKS = 48;
    private static final int NESTED_MARK = 23;
    private static final int PART_VALUES = 3;

    private static final int COMPUTE_THREADS = 4;
    private static final int LANE_CAPTURES = 32;
    private static final int LANE_TICKS = 3;
    private static final int MEETING_PARTS = 2;
    private static final long MEETING_SECONDS = 10L;

    private static final @NotNull SystemKey<CounterSystem> KEY = SystemKey.of("counter", CounterSystem.class);
    private static final @NotNull SystemKey<InterfaceSystem> INTERFACE_KEY = SystemKey.of("interface", InterfaceSystem.class);
    private static final @NotNull SystemKey<TableSystem> TABLE_KEY = SystemKey.of("table", TableSystem.class);
    private static final @NotNull SystemKey<ArchiveSystem> ARCHIVE_KEY = SystemKey.of("archive", ArchiveSystem.class);
    private static final @NotNull SystemKey<NestingSystem> NESTING_KEY = SystemKey.of("nesting", NestingSystem.class);
    private static final @NotNull SystemKey<FailingSystem> LOW_KEY = SystemKey.of("low", FailingSystem.class);
    private static final @NotNull SystemKey<FailingSystem> MIDDLE_KEY = SystemKey.of("middle", FailingSystem.class);
    private static final @NotNull SystemKey<FailingSystem> HIGH_KEY = SystemKey.of("high", FailingSystem.class);
    private static final @NotNull SystemKey<ForeignPositionSystem> FOREIGN_KEY = SystemKey.of("foreign", ForeignPositionSystem.class);
    private static final @NotNull SystemKey<ValuesSystem> VALUES_KEY = SystemKey.of("values", ValuesSystem.class);
    private static final @NotNull SystemKey<SharedValueSystem> BEFORE_KEY = SystemKey.of("before", SharedValueSystem.class);
    private static final @NotNull SystemKey<RefreshingSystem> REFRESHING_KEY = SystemKey.of("refreshing", RefreshingSystem.class);
    private static final @NotNull SystemKey<SharedValueSystem> AFTER_KEY = SystemKey.of("after", SharedValueSystem.class);
    private static final @NotNull SystemKey<MeetingSystem> FIRST_MEETING_KEY = SystemKey.of("first-meeting", MeetingSystem.class);
    private static final @NotNull SystemKey<MeetingSystem> SECOND_MEETING_KEY = SystemKey.of("second-meeting", MeetingSystem.class);

    private static final @NotNull ColumnKey<IntColumn> ALERT = ColumnKey.ofInt("alert", 0, ColumnReset.ON_ALLOCATE).withScope(StateScope.MACHINE);
    private static final @NotNull ColumnKey<IntColumn> HOVER = ColumnKey.ofInt("hover", 0, ColumnReset.ON_ALLOCATE).withScope(StateScope.LOCAL);

    /**
     * Keeps a count that it hashes and snapshots and a hidden value that it hashes but leaves out of the snapshot.
     */
    private static final class CounterSystem implements GameSystem, StateHashContributor, SnapshotContributor {
        int count;
        int hidden;

        @Override
        public void attach(@NotNull Game game) {
            game.addStateContributor(KEY.getName(), this, StateScope.SHARED);
        }

        @Override
        public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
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
     * Keeps a mark in the local section, a machine alert column and a local hover column, and counts its local state rebuilds.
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
            game.addStateContributor(INTERFACE_KEY.getName(), this, StateScope.LOCAL);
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
     * Keeps a hashed and snapshotted table with a tracked revision, and counts its writes.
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
            game.addStateContributor(TABLE_KEY.getName(), this, StateScope.SHARED);
        }

        @Override
        public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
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
     * Keeps a constant archive between two marks, with a revision that does not change.
     */
    private static final class ArchiveSystem implements GameSystem, SnapshotContributor {
        byte @NotNull [] archive;
        int mark;

        ArchiveSystem() {
            this.archive = new byte[ARCHIVE_SIZE];
            this.mark    = ARCHIVE_MARK;

            for (int index = 0; index < ARCHIVE_SIZE; index++) {
                this.archive[index] = (byte) index;
            }
        }

        @Override
        public void attach(@NotNull Game game) {
            game.addStateContributor(ARCHIVE_KEY.getName(), this, StateScope.SHARED);
        }

        @Override
        public long getSnapshotRevision() {
            return 0L;
        }

        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            writer.writeInt(this.mark);
            writer.writeConstantBytes(this.archive);
            writer.writeInt(this.mark);
        }

        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            this.mark    = reader.readInt();
            this.archive = reader.readConstantBytes();
            this.mark    = reader.readInt();
        }
    }

    /**
     * Writes a mark, a reserved count, a nested part, a constant archive and the count set into the reserved value, with a revision that does
     * not change, and can be written concurrently.
     */
    private static final class NestingSystem implements GameSystem, SnapshotContributor {
        final @NotNull ArchiveSystem nested;
        int mark;
        int position;

        NestingSystem() {
            this.nested   = new ArchiveSystem();
            this.mark     = NESTED_MARK;
            this.position = -1;
        }

        @Override
        public void attach(@NotNull Game game) {
            game.addStateContributor(NESTING_KEY.getName(), this, StateScope.SHARED);
        }

        @Override
        public boolean canCaptureConcurrently() {
            return true;
        }

        @Override
        public long getSnapshotRevision() {
            return 0L;
        }

        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            writer.writeInt(this.mark);

            this.position = writer.reserveInt();

            writer.writePart(this.nested);
            writer.writeConstantBytes(this.nested.archive);
            writer.setReservedInt(this.position, this.mark + 1);
        }

        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            this.mark = reader.readInt();

            if (reader.readInt() != this.mark + 1) {
                throw Exceptions.newIOException("The reserved value does not follow the mark.");
            }

            reader.readPart(this.nested);
            this.nested.archive = reader.readConstantBytes();
        }
    }

    /**
     * Writes one value or fails with a set failure, and counts its writes; it can be written concurrently when set so.
     */
    private static final class FailingSystem implements GameSystem, SnapshotContributor {
        final @NotNull String name;
        final boolean concurrent;
        @Nullable RuntimeException failure;
        int writes;

        FailingSystem(@NotNull String name, boolean concurrent) {
            this.name       = name;
            this.concurrent = concurrent;
            this.failure    = null;
            this.writes     = 0;
        }

        @Override
        public void attach(@NotNull Game game) {
            game.addStateContributor(this.name, this, StateScope.SHARED);
        }

        @Override
        public boolean canCaptureConcurrently() {
            return this.concurrent;
        }

        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            RuntimeException thrown = this.failure;

            this.writes++;

            if (thrown != null) {
                throw thrown;
            }

            writer.writeInt(this.writes);
        }

        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            reader.readInt();
        }
    }

    /**
     * Can be written concurrently; with a meeting set, its write waits until every part of the meeting started its write, and writes whether
     * they all came. Keeps the thread of its last write.
     */
    private static final class MeetingSystem implements GameSystem, SnapshotContributor {
        final @NotNull String name;
        @Nullable CountDownLatch meeting;
        @Nullable Thread thread;

        MeetingSystem(@NotNull String name) {
            this.name    = name;
            this.meeting = null;
            this.thread  = null;
        }

        @Override
        public void attach(@NotNull Game game) {
            game.addStateContributor(this.name, this, StateScope.SHARED);
        }

        @Override
        public boolean canCaptureConcurrently() {
            return true;
        }

        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            CountDownLatch current = this.meeting;
            boolean met = true;

            this.thread = Thread.currentThread();

            if (current != null) {
                current.countDown();

                try {
                    met = current.await(MEETING_SECONDS, TimeUnit.SECONDS);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();

                    met = false;
                }
            }

            writer.writeBoolean(met);
        }

        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            reader.readBoolean();
        }
    }

    /**
     * Sets the value at the position that the nesting system reserved in its own part.
     */
    private static final class ForeignPositionSystem implements GameSystem, SnapshotContributor {
        @Nullable NestingSystem owner;

        @Override
        public void attach(@NotNull Game game) {
            this.owner = game.getSystem(NESTING_KEY);

            game.addStateContributor(FOREIGN_KEY.getName(), this, StateScope.SHARED);
        }

        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            NestingSystem nesting = this.owner;

            writer.writeInt(0);

            if (nesting != null) {
                writer.setReservedInt(nesting.position, 1);
            }
        }

        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            reader.readInt();
        }
    }

    /**
     * Writes a number of values and reads a number of values, which a test may set apart.
     */
    private static final class ValuesSystem implements GameSystem, SnapshotContributor {
        int read;

        ValuesSystem() {
            this.read = PART_VALUES;
        }

        @Override
        public void attach(@NotNull Game game) {
            game.addStateContributor(VALUES_KEY.getName(), this, StateScope.SHARED);
        }

        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            for (int index = 0; index < PART_VALUES; index++) {
                writer.writeInt(index);
            }
        }

        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            for (int index = 0; index < this.read; index++) {
                reader.readInt();
            }
        }
    }

    /**
     * Keeps a value that it writes, and can be written concurrently.
     */
    private static final class SharedValueSystem implements GameSystem, SnapshotContributor {
        final @NotNull String name;
        int value;

        SharedValueSystem(@NotNull String name) {
            this.name  = name;
            this.value = 0;
        }

        @Override
        public void attach(@NotNull Game game) {
            game.addStateContributor(this.name, this, StateScope.SHARED);
        }

        @Override
        public boolean canCaptureConcurrently() {
            return true;
        }

        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            writer.writeInt(this.value);
        }

        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            this.value = reader.readInt();
        }
    }

    /**
     * Raises the values of the shared value systems before and after it whenever it writes its state, so it is written alone.
     */
    private static final class RefreshingSystem implements GameSystem, SnapshotContributor {
        @Nullable SharedValueSystem before;
        @Nullable SharedValueSystem after;

        @Override
        public void attach(@NotNull Game game) {
            this.before = game.getSystem(BEFORE_KEY);
            this.after  = game.getSystem(AFTER_KEY);

            game.addStateContributor(REFRESHING_KEY.getName(), this, StateScope.SHARED);
        }

        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            SharedValueSystem beforeSystem = this.before;
            SharedValueSystem afterSystem = this.after;

            writer.writeInt(0);

            if (beforeSystem != null && afterSystem != null) {
                beforeSystem.value++;
                afterSystem.value++;
            }
        }

        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            reader.readInt();
        }
    }

    /**
     * Writes two parts with a frame value between them and reads them back in a set order.
     */
    private static final class OrderedSubject implements SnapshotSubject {
        final @NotNull ValuesSystem first;
        final @NotNull ValuesSystem second;
        final @NotNull ContentRegistry types;
        @NotNull ReadOrder order;

        OrderedSubject() {
            this.first  = new ValuesSystem();
            this.second = new ValuesSystem();
            this.types  = new ContentRegistry();
            this.order  = ReadOrder.WRITTEN;
        }

        @Override
        public int getTick() {
            return 0;
        }

        @Override
        public @NotNull TypeResolver getTypes() {
            return this.types;
        }

        @Override
        public int getPlayerCount() {
            return 0;
        }

        @Override
        public @NotNull Player getPlayer(int index) {
            throw Exceptions.newIndexOutOfBoundsException("The subject has no player {0}.", index);
        }

        @Override
        public long computeStateHash() {
            return 0L;
        }

        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            writer.writePart(this.first);
            writer.writeBoolean(true);
            writer.writePart(this.second);
        }

        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            switch (this.order) {
                case WRITTEN -> {
                    reader.readPart(this.first);
                    reader.readBoolean();
                    reader.readPart(this.second);
                }
                case SWAPPED -> {
                    reader.readPart(this.second);
                    reader.readBoolean();
                    reader.readPart(this.first);
                }
                case FRAME_LATE -> {
                    reader.readPart(this.first);
                    reader.readPart(this.second);
                    reader.readBoolean();
                }
            }
        }
    }

    /**
     * The order in which an ordered subject reads its parts and its frame value.
     */
    private enum ReadOrder {
        WRITTEN,
        SWAPPED,
        FRAME_LATE
    }

    /**
     * Collects the parts that a capture lists to its listener, in the order and on the thread of the calls.
     */
    private static final class ListedParts implements SnapshotPartListener {
        final @NotNull List<@NotNull Integer> indices;
        final @NotNull List<@NotNull Thread> threads;
        long nanos;

        ListedParts() {
            this.indices = new ArrayList<>();
            this.threads = new ArrayList<>();
            this.nanos   = 0L;
        }

        @Override
        public void onPartWritten(int index, @NotNull SnapshotContributor part, int bytes, long nanos, boolean copied) {
            this.indices.add(index);
            this.threads.add(Thread.currentThread());
            this.nanos += nanos;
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
        public void onPartWritten(int index, @NotNull SnapshotContributor part, int bytes, long nanos, boolean copied) {
            if (copied) {
                this.copied.add(part);
            }
        }
    }

    private static @NotNull Game createTableGame() {
        return createSystemGame(new GameDefinition.Builder()
                                        .useSystem(KEY, context -> new CounterSystem())
                                        .useSystem(TABLE_KEY, context -> new TableSystem()));
    }

    private static @NotNull Game createArchiveGame() {
        return createSystemGame(new GameDefinition.Builder()
                                        .useSystem(KEY, context -> new CounterSystem())
                                        .useSystem(ARCHIVE_KEY, context -> new ArchiveSystem()));
    }

    private static @NotNull Game createRefreshingGame() {
        return createSystemGame(new GameDefinition.Builder()
                                        .useSystem(BEFORE_KEY, context -> new SharedValueSystem(BEFORE_KEY.getName()))
                                        .useSystem(REFRESHING_KEY, context -> new RefreshingSystem())
                                        .useSystem(AFTER_KEY, context -> new SharedValueSystem(AFTER_KEY.getName())));
    }

    private static @NotNull Game createSystemGame(@NotNull GameDefinition.Builder builder) {
        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .build();

        return Game.create(builder.build(), setup);
    }

    private static @NotNull Game createSkirmishGame() throws IOException {
        LockstepGameScenario scenario = new LockstepGameScenario();
        GameDefinition definition = scenario.createDefinition().useSystem(INTERFACE_KEY, context -> new InterfaceSystem()).build();

        return Game.create(definition, scenario.createSetup(LockstepGameScenario.SEED));
    }

    private static @NotNull Game createGame() {
        return createSystemGame(new GameDefinition.Builder().useSystem(KEY, context -> new CounterSystem()));
    }

    private static @NotNull WorkService createPooledService() {
        return WorkService.create(new WorkSettings.Builder().setComputeThreads(COMPUTE_THREADS).build());
    }

    private static byte @NotNull [] toWireBytes(@NotNull StateSnapshotBuffer buffer) throws IOException {
        return toWireBytes(buffer.toSnapshot());
    }

    private static byte @NotNull [] toWireBytes(@NotNull StateSnapshot snapshot) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();

        try (DataOutputStream output = new DataOutputStream(bytes)) {
            snapshot.write(output);
        }

        return bytes.toByteArray();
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
        Unit unit = units.findFirstUsed();
        long stateHash = game.computeStateHash();
        long sharedHash = game.computeSharedStateHash();
        StateSnapshotBuffer buffer = new StateSnapshotBuffer();

        Assertions.assertNotNull(unit);

        ui.mark = CAPTURED_MARK;
        units.getColumn(HOVER).set(unit.getIndex(), CAPTURED_HOVER);

        Assertions.assertEquals(stateHash, game.computeStateHash());
        Assertions.assertEquals(sharedHash, game.computeSharedStateHash());

        buffer.capture(game, true);

        Assertions.assertEquals(stateHash, buffer.getStateHash());
        Assertions.assertTrue(buffer.getLocalSize() > 0);
        Assertions.assertTrue(buffer.getLocalSize() < buffer.getSize());

        ui.mark = CAPTURED_MARK + 1;
        units.getColumn(HOVER).set(unit.getIndex(), CAPTURED_HOVER + 1);

        Assertions.assertEquals(stateHash, game.computeStateHash(), "other local values keep the state hash");

        buffer.restore(game, true);

        Assertions.assertEquals(CAPTURED_MARK, ui.mark, "a checked restore reads the local section after the check");
    }

    @Test
    void machine_column_follows_the_restore() throws IOException {
        Game game = createSkirmishGame();
        EntityPool<Unit> units = game.getPool(Unit.KIND);
        IntColumn alert = units.getColumn(ALERT);
        IntColumn hover = units.getColumn(HOVER);
        Unit unit = units.findFirstUsed();
        StateSnapshotBuffer buffer = new StateSnapshotBuffer();

        Assertions.assertNotNull(unit);

        int index = unit.getIndex();

        alert.set(index, CAPTURED_ALERT);
        hover.set(index, CAPTURED_HOVER);
        buffer.capture(game, true);
        alert.set(index, CAPTURED_ALERT + 1);
        hover.set(index, CAPTURED_HOVER + 1);
        buffer.restore(game, true);

        Assertions.assertEquals(CAPTURED_ALERT, alert.get(index), "the machine column follows the restore");
        Assertions.assertEquals(CAPTURED_HOVER + 1, hover.get(index), "a local column keeps its value");

        alert.set(index, CAPTURED_ALERT + 2);
        buffer.restoreShared(game, true);

        Assertions.assertEquals(CAPTURED_ALERT, alert.get(index), "a restore of the shared part brings the machine column back too");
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

    @Test
    void capture_keeps_a_constant_array_by_reference_and_the_snapshot_holds_its_bytes() throws IOException {
        Game game = createArchiveGame();
        ArchiveSystem archive = game.getSystem(ARCHIVE_KEY);
        byte[] captured = archive.archive;
        StateSnapshotBuffer buffer = new StateSnapshotBuffer();

        buffer.capture(game, true);

        StateSnapshot snapshot = buffer.toSnapshot();

        Assertions.assertEquals(buffer.getSize() + ARCHIVE_SIZE - Integer.BYTES, snapshot.getSize(), "the snapshot holds the bytes of the array");

        archive.archive = new byte[0];
        archive.mark    = 0;
        buffer.restore(game, true);

        Assertions.assertSame(captured, archive.archive, "a restore from the buffer reads the kept array");
        Assertions.assertEquals(ARCHIVE_MARK, archive.mark);

        archive.archive = new byte[0];
        snapshot.restore(game);

        Assertions.assertNotSame(captured, archive.archive);
        Assertions.assertArrayEquals(captured, archive.archive, "a restore from the snapshot reads the written bytes");
        Assertions.assertEquals(ARCHIVE_MARK, archive.mark);
    }

    @Test
    void capture_copies_the_constant_arrays_of_an_unchanged_part_from_the_reference_capture() throws IOException {
        Game game = createArchiveGame();
        ArchiveSystem archive = game.getSystem(ARCHIVE_KEY);
        byte[] captured = archive.archive;
        CopiedParts listener = new CopiedParts();
        StateSnapshotBuffer first = new StateSnapshotBuffer();
        StateSnapshotBuffer second = new StateSnapshotBuffer();
        StateSnapshotBuffer full = new StateSnapshotBuffer();

        game.getSystem(KEY).count = CAPTURED_COUNT;
        first.capture(game, true);
        second.capture(game, true, first, listener);
        full.capture(game, true);
        first.capture(game, true, full, null);

        Assertions.assertEquals(List.of(archive), listener.copied);
        Assertions.assertArrayEquals(toWireBytes(full), toWireBytes(second), "the copied part names the kept array");

        archive.archive = new byte[0];
        second.restore(game, true);

        Assertions.assertSame(captured, archive.archive, "the copy reads the kept array after its reference was captured again");
    }

    @Test
    void capture_holds_the_values_of_a_single_writer_and_restores_the_state_into_another_game() throws IOException {
        LockstepGameScenario scenario = new LockstepGameScenario();
        GameSetup setup = scenario.createSetup(LockstepGameScenario.SEED);
        Game game = scenario.createGame(setup);
        Simulation simulation = new Simulation(game);
        StateSnapshotBuffer buffer = new StateSnapshotBuffer();

        for (int tick = 0; tick < SKIRMISH_TICKS; tick++) {
            simulation.tick();
        }

        buffer.capture(game, true);

        byte[] contiguous = toWireBytes(StateSnapshot.capture(game));
        Game restored = scenario.createGame(setup);

        Assertions.assertArrayEquals(contiguous, toWireBytes(buffer), "the frame and the parts in order hold the values of one writer");

        buffer.restore(restored, true);

        Assertions.assertEquals(game.computeStateHash(), restored.computeStateHash());
        Assertions.assertArrayEquals(contiguous, toWireBytes(StateSnapshot.capture(restored)), "the restored game holds the captured state");

        buffer.capture(restored, true, buffer, null);

        Assertions.assertArrayEquals(contiguous, toWireBytes(buffer), "a capture again of the restored game holds the same values");
    }

    @Test
    void capture_writes_nested_parts_reserved_values_and_constant_arrays_as_a_single_writer() throws IOException {
        Game game = createSystemGame(new GameDefinition.Builder()
                                             .useSystem(KEY, context -> new CounterSystem())
                                             .useSystem(NESTING_KEY, context -> new NestingSystem()));
        NestingSystem nesting = game.getSystem(NESTING_KEY);
        ListedParts listener = new ListedParts();
        StateSnapshotBuffer first = new StateSnapshotBuffer();
        StateSnapshotBuffer second = new StateSnapshotBuffer();

        first.capture(game, true, null, listener);

        byte[] contiguous = toWireBytes(StateSnapshot.capture(game));

        Assertions.assertArrayEquals(contiguous, toWireBytes(first));
        Assertions.assertEquals(listener.indices.size(), listener.threads.size());

        for (int index = 0; index < listener.indices.size(); index++) {
            Assertions.assertEquals(index, listener.indices.get(index), "the listener hears the parts in part order");
            Assertions.assertSame(Thread.currentThread(), listener.threads.get(index), "the listener runs on the capturing thread");
        }

        Assertions.assertTrue(listener.nanos >= 0L);

        second.capture(game, true, first, null);

        Assertions.assertArrayEquals(contiguous, toWireBytes(second), "a copied part holds the values it writes");

        nesting.mark           = 0;
        nesting.nested.archive = new byte[0];
        second.restore(game, true);

        Assertions.assertEquals(NESTED_MARK, nesting.mark);
        Assertions.assertEquals(ARCHIVE_SIZE, nesting.nested.archive.length, "the nested part and the constant array are read back");
    }

    @Test
    void capture_throws_the_failure_of_the_lowest_part_index() {
        Game game = createSystemGame(new GameDefinition.Builder()
                                             .useSystem(LOW_KEY, context -> new FailingSystem(LOW_KEY.getName(), true))
                                             .useSystem(HIGH_KEY, context -> new FailingSystem(HIGH_KEY.getName(), false)));
        FailingSystem low = game.getSystem(LOW_KEY);
        FailingSystem high = game.getSystem(HIGH_KEY);
        StateSnapshotBuffer buffer = new StateSnapshotBuffer();

        buffer.capture(game, true);

        Assertions.assertTrue(buffer.isCaptured());

        low.failure  = new IllegalStateException("low");
        high.failure = new IllegalStateException("high");

        IllegalStateException thrown = Assertions.assertThrows(IllegalStateException.class, () -> buffer.capture(game, true));

        Assertions.assertSame(low.failure, thrown, "the lower part fails first, though the part written alone fails too");
        Assertions.assertEquals(2, high.writes);
        Assertions.assertFalse(buffer.isCaptured(), "a failed capture leaves no capture");
        Assertions.assertEquals(0, buffer.getSize());

        low.failure = null;

        Assertions.assertSame(high.failure, Assertions.assertThrows(IllegalStateException.class, () -> buffer.capture(game, true)));

        high.failure = null;
        buffer.capture(game, true);

        Assertions.assertTrue(buffer.isCaptured());
    }

    @Test
    void capture_writes_a_part_written_alone_after_the_parts_before_it_and_before_the_parts_after_it() throws IOException {
        Game buffered = createRefreshingGame();
        Game contiguous = createRefreshingGame();
        StateSnapshotBuffer buffer = new StateSnapshotBuffer();

        buffer.capture(buffered, true);

        byte[] expected = toWireBytes(StateSnapshot.capture(contiguous));

        Assertions.assertArrayEquals(expected, toWireBytes(buffer), "the part before it holds its old value, the part after it the raised one");
        Assertions.assertEquals(1, buffered.getSystem(BEFORE_KEY).value);
        Assertions.assertEquals(1, buffered.getSystem(AFTER_KEY).value);

        buffer.restore(contiguous, false);

        Assertions.assertEquals(0, contiguous.getSystem(BEFORE_KEY).value);
        Assertions.assertEquals(1, contiguous.getSystem(AFTER_KEY).value);
    }

    @Test
    void set_reserved_int_should_reject_a_position_of_another_part() {
        Game game = createSystemGame(new GameDefinition.Builder()
                                             .useSystem(NESTING_KEY, context -> new NestingSystem())
                                             .useSystem(FOREIGN_KEY, context -> new ForeignPositionSystem()));

        Assertions.assertThrows(IllegalArgumentException.class, () -> StateSnapshot.capture(game), "a single writer rejects it");
        Assertions.assertThrows(IllegalArgumentException.class, () -> new StateSnapshotBuffer().capture(game, true), "a buffer rejects it");
    }

    @Test
    void restore_should_reject_a_part_that_does_not_read_exactly_its_values() throws IOException {
        Game game = createSystemGame(new GameDefinition.Builder()
                                             .useSystem(VALUES_KEY, context -> new ValuesSystem())
                                             .useSystem(KEY, context -> new CounterSystem()));
        ValuesSystem values = game.getSystem(VALUES_KEY);
        StateSnapshotBuffer buffer = new StateSnapshotBuffer();

        buffer.capture(game, true);
        buffer.restore(game, true);

        values.read = PART_VALUES - 1;

        Assertions.assertThrows(IOException.class, () -> buffer.restore(game, false), "a part that leaves values unread");

        values.read = PART_VALUES + 1;

        Assertions.assertThrows(IOException.class, () -> buffer.restore(game, false), "a part that reads past its values");
    }

    @Test
    void restore_should_reject_parts_read_in_another_order_or_at_another_place() throws IOException {
        OrderedSubject subject = new OrderedSubject();
        StateSnapshotBuffer buffer = new StateSnapshotBuffer();

        buffer.capture(subject, false);
        buffer.restore(subject, false);
        StateSnapshot.capture(subject).restore(subject);

        subject.order = ReadOrder.SWAPPED;

        Assertions.assertThrows(IOException.class, () -> buffer.restore(subject, false), "the parts are read in another order");

        subject.order = ReadOrder.FRAME_LATE;

        Assertions.assertThrows(IOException.class, () -> buffer.restore(subject, false), "a part is read at another place of the frame");
    }


    @Test
    void capture_through_a_pooled_compute_lane_holds_the_values_of_a_single_writer() throws IOException {
        LockstepGameScenario scenario = new LockstepGameScenario();
        GameSetup setup = scenario.createSetup(LockstepGameScenario.SEED);
        Game game = scenario.createGame(setup);
        Game restored = scenario.createGame(setup);
        Simulation simulation = new Simulation(game);
        ListedParts listener = new ListedParts();
        StateSnapshotBuffer buffer = new StateSnapshotBuffer();
        StateSnapshotBuffer copy = new StateSnapshotBuffer();

        try (WorkService service = createPooledService()) {
            ComputeLane lane = service.getRoot().getCompute();

            for (int capture = 0; capture < LANE_CAPTURES; capture++) {
                for (int tick = 0; tick < LANE_TICKS; tick++) {
                    simulation.tick();
                }

                listener.indices.clear();
                listener.threads.clear();
                buffer.capture(game, true, null, listener, lane);

                byte[] contiguous = toWireBytes(StateSnapshot.capture(game));

                Assertions.assertArrayEquals(contiguous, toWireBytes(buffer), "the capture through the lane holds the values of one writer");
                Assertions.assertEquals(game.computeStateHash(), buffer.getStateHash());

                for (int index = 0; index < listener.indices.size(); index++) {
                    Assertions.assertEquals(index, listener.indices.get(index), "the listener hears the parts in part order");
                    Assertions.assertSame(Thread.currentThread(), listener.threads.get(index), "the listener runs on the capturing thread");
                }

                copy.capture(game, true, buffer, null, lane);

                Assertions.assertArrayEquals(contiguous, toWireBytes(copy), "a capture with a reference through the lane holds the same values");

                buffer.restore(restored, true);

                Assertions.assertEquals(game.computeStateHash(), restored.computeStateHash());
                Assertions.assertArrayEquals(contiguous, toWireBytes(StateSnapshot.capture(restored)), "the restored game holds the captured state");
            }
        }
    }

    @Test
    void capture_through_the_lane_of_a_closed_scope_writes_the_parts_on_the_capturing_thread() throws IOException {
        LockstepGameScenario scenario = new LockstepGameScenario();
        Game game = scenario.createGame(scenario.createSetup(LockstepGameScenario.SEED));
        Simulation simulation = new Simulation(game);
        StateSnapshotBuffer buffer = new StateSnapshotBuffer();
        StateSnapshotBuffer copy = new StateSnapshotBuffer();

        for (int tick = 0; tick < LANE_TICKS; tick++) {
            simulation.tick();
        }

        try (WorkService service = createPooledService()) {
            WorkScope scope = service.getRoot().openChild("game");
            ComputeLane lane = scope.getCompute();

            scope.close();

            buffer.capture(game, true, null, null, lane);
            copy.capture(game, true, buffer, null, lane);
        }

        byte[] contiguous = toWireBytes(StateSnapshot.capture(game));

        Assertions.assertArrayEquals(contiguous, toWireBytes(buffer), "the capture holds the values of one writer");
        Assertions.assertArrayEquals(contiguous, toWireBytes(copy), "a capture with a reference holds the same values");
    }

    @Test
    void capture_through_a_pooled_compute_lane_writes_the_parts_of_a_batch_at_once() throws IOException {
        Game game = createSystemGame(new GameDefinition.Builder()
                                             .useSystem(FIRST_MEETING_KEY, context -> new MeetingSystem(FIRST_MEETING_KEY.getName()))
                                             .useSystem(SECOND_MEETING_KEY, context -> new MeetingSystem(SECOND_MEETING_KEY.getName())));
        MeetingSystem first = game.getSystem(FIRST_MEETING_KEY);
        MeetingSystem second = game.getSystem(SECOND_MEETING_KEY);
        CountDownLatch meeting = new CountDownLatch(MEETING_PARTS);
        StateSnapshotBuffer buffer = new StateSnapshotBuffer();

        first.meeting  = meeting;
        second.meeting = meeting;

        try (WorkService service = createPooledService()) {
            buffer.capture(game, true, null, null, service.getRoot().getCompute());
        }

        Assertions.assertNotNull(first.thread);
        Assertions.assertNotSame(first.thread, second.thread, "the parts of the batch ran at once on two threads");

        first.meeting  = null;
        second.meeting = null;

        Assertions.assertArrayEquals(toWireBytes(StateSnapshot.capture(game)), toWireBytes(buffer), "both parts met");
    }

    @Test
    void capture_through_a_pooled_compute_lane_throws_the_failure_of_the_lowest_part_index() {
        Game game = createSystemGame(new GameDefinition.Builder()
                                             .useSystem(LOW_KEY, context -> new FailingSystem(LOW_KEY.getName(), true))
                                             .useSystem(MIDDLE_KEY, context -> new FailingSystem(MIDDLE_KEY.getName(), true))
                                             .useSystem(HIGH_KEY, context -> new FailingSystem(HIGH_KEY.getName(), false)));
        FailingSystem low = game.getSystem(LOW_KEY);
        FailingSystem middle = game.getSystem(MIDDLE_KEY);
        FailingSystem high = game.getSystem(HIGH_KEY);
        StateSnapshotBuffer buffer = new StateSnapshotBuffer();

        try (WorkService service = createPooledService()) {
            ComputeLane lane = service.getRoot().getCompute();

            for (int capture = 0; capture < LANE_CAPTURES; capture++) {
                low.failure    = new IllegalStateException("low");
                middle.failure = new IllegalStateException("middle");
                high.failure   = new IllegalStateException("high");

                IllegalStateException thrown = Assertions.assertThrows(IllegalStateException.class,
                                                                       () -> buffer.capture(game, true, null, null, lane));

                Assertions.assertSame(low.failure, thrown, "the lowest part index fails first on any thread");
                Assertions.assertEquals(List.of(middle.failure, high.failure), List.of(thrown.getSuppressed()), "the other failures in part order");
                Assertions.assertFalse(buffer.isCaptured(), "a failed capture leaves no capture");
            }

            Assertions.assertEquals(LANE_CAPTURES, middle.writes, "every part of the batch is written though a lower part failed");

            low.failure  = null;
            high.failure = null;

            IllegalStateException thrown = Assertions.assertThrows(IllegalStateException.class, () -> buffer.capture(game, true, null, null, lane));

            Assertions.assertSame(middle.failure, thrown);

            middle.failure = null;
            buffer.capture(game, true, null, null, lane);

            Assertions.assertTrue(buffer.isCaptured());
        }
    }
}
