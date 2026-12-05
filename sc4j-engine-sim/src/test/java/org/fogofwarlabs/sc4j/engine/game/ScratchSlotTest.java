package org.fogofwarlabs.sc4j.engine.game;

import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.entity.ColumnMarker;
import org.fogofwarlabs.sc4j.engine.entity.EntityFactory;
import org.fogofwarlabs.sc4j.engine.entity.EntityKind;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.entity.pool.SlotPolicy;
import org.fogofwarlabs.sc4j.engine.entity.pool.StandardSlotPolicy;
import org.fogofwarlabs.sc4j.engine.game.system.SystemContext;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;

/**
 * Tests the scratch slot of the pool of a game's entity kind whose state is its columns: the definition sets it, the state hash and the state
 * snapshot leave it out, a restore releases it with its column entries at their defaults, and a zero-based pool has none.
 */
final class ScratchSlotTest {
    private static final @NotNull EntityKind<ColumnMarker> MARKER_KIND = new EntityKind<>("markers", ColumnMarker::new);
    private static final @NotNull EntityKind<ColumnMarker> OTHER_KIND = new EntityKind<>("others", ColumnMarker::new);

    private static final @NotNull ColumnKey<IntColumn> LEVEL = ColumnKey.ofInt("level", 1, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> HISTORY = ColumnKey.ofInt("history", -1, ColumnReset.KEEP);

    private static final int MARKER_CAPACITY = 4;
    private static final int RAISED_LEVEL = 7;
    private static final int WRITTEN_HISTORY = 9;

    /**
     * A layout that makes the pool of the markers zero-based.
     */
    private enum ZeroBasedLayout implements PoolLayout<ColumnMarker> {
        INSTANCE;

        @Override
        public int getIndexBase() {
            return 0;
        }


        @Override
        public @NotNull EntityFactory<? extends ColumnMarker> createFactory(@NotNull SystemContext context) {
            return ColumnMarker::new;
        }

        @Override
        public @NotNull SlotPolicy createPolicy(@NotNull SystemContext context) {
            return StandardSlotPolicy.REUSE_RECENT;
        }
    }

    private static @NotNull GameDefinition createDefinition(boolean scratchSlot) {
        return new GameDefinition.Builder().addEntityKind(MARKER_KIND)
                                           .setPoolCapacity(MARKER_KIND, MARKER_CAPACITY)
                                           .addColumn(MARKER_KIND, LEVEL)
                                           .addColumn(MARKER_KIND, HISTORY)
                                           .setScratchSlot(MARKER_KIND, scratchSlot)
                                           .build();
    }

    private static @NotNull Game createGame(@NotNull GameDefinition definition) {
        GameSetup setup = new GameSetup.Builder(new MapReference("empty", new byte[0])).addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, 0, 0, null))
                                                                                       .build();

        return Game.create(definition, setup);
    }

    private static void allocateMarker(@NotNull Game game) {
        ColumnMarker marker = game.claimAllocator(MARKER_KIND).allocate();

        Assertions.assertNotNull(marker);

        game.getPool(MARKER_KIND).getColumn(LEVEL).set(marker.getIndex(), RAISED_LEVEL);
    }

    private static @NotNull ColumnMarker fillScratch(@NotNull EntityPool<ColumnMarker> markers) {
        ColumnMarker scratch = markers.acquireScratch();

        markers.getColumn(LEVEL).set(scratch.getIndex(), RAISED_LEVEL);
        markers.getColumn(HISTORY).set(scratch.getIndex(), WRITTEN_HISTORY);

        return scratch;
    }

    private static byte @NotNull [] writeSnapshot(@NotNull Game game) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();

        StateSnapshot.capture(game).write(new DataOutputStream(bytes));

        return bytes.toByteArray();
    }

    @Test
    void set_scratch_slot_should_give_the_pool_of_the_kind_a_scratch_slot() {
        GameDefinition definition = createDefinition(true);
        EntityPool<ColumnMarker> markers = createGame(definition).getPool(MARKER_KIND);

        Assertions.assertTrue(definition.hasScratchSlot(MARKER_KIND));
        Assertions.assertFalse(definition.hasScratchSlot(Unit.KIND), "a pool has no scratch slot unless one is set");
        Assertions.assertThrows(IllegalArgumentException.class, () -> definition.hasScratchSlot(OTHER_KIND));
        Assertions.assertTrue(markers.hasScratchSlot());
        Assertions.assertEquals(0, markers.acquireScratch().getIndex());
        Assertions.assertFalse(createGame(createDefinition(false)).getPool(MARKER_KIND).hasScratchSlot());
    }

    @Test
    void the_state_hash_and_the_snapshot_leave_the_scratch_slot_out() throws IOException {
        Game game = createGame(createDefinition(true));
        Game plain = createGame(createDefinition(false));
        EntityPool<ColumnMarker> markers = game.getPool(MARKER_KIND);

        allocateMarker(game);
        allocateMarker(plain);

        byte[] beforeUse = writeSnapshot(game);
        ColumnMarker scratch = fillScratch(markers);

        Assertions.assertEquals(plain.computeStateHash(), game.computeStateHash(), "the state hash leaves the held scratch slot out");
        Assertions.assertThrows(IllegalStateException.class, () -> StateSnapshot.capture(game), "no snapshot holds the held scratch slot");

        markers.releaseScratch(scratch);

        Assertions.assertArrayEquals(beforeUse, writeSnapshot(game), "a use of the scratch slot leaves no trace in the snapshot");
        Assertions.assertArrayEquals(writeSnapshot(plain), writeSnapshot(game), "the snapshot is that of a pool without a scratch slot");
    }

    @Test
    void a_restore_releases_the_scratch_slot_with_its_column_entries_at_their_defaults() throws IOException {
        Game game = createGame(createDefinition(true));
        EntityPool<ColumnMarker> markers = game.getPool(MARKER_KIND);

        allocateMarker(game);

        StateSnapshot snapshot = StateSnapshot.capture(game);
        ColumnMarker scratch = fillScratch(markers);

        snapshot.restore(game);

        Assertions.assertFalse(markers.isScratchHeld());
        Assertions.assertEquals(1, markers.getColumn(LEVEL).get(scratch.getIndex()));
        Assertions.assertEquals(-1, markers.getColumn(HISTORY).get(scratch.getIndex()));
        Assertions.assertEquals(snapshot.getStateHash(), game.computeStateHash());
        Assertions.assertSame(scratch, markers.acquireScratch());
    }

    @Test
    void create_should_refuse_a_zero_based_pool_with_a_scratch_slot() {
        GameDefinition refused = new GameDefinition.Builder().addEntityKind(MARKER_KIND)
                                                             .setPoolLayout(MARKER_KIND, ZeroBasedLayout.INSTANCE)
                                                             .setScratchSlot(MARKER_KIND, true)
                                                             .build();
        GameDefinition allowed = new GameDefinition.Builder().addEntityKind(MARKER_KIND)
                                                             .setPoolLayout(MARKER_KIND, ZeroBasedLayout.INSTANCE)
                                                             .build();

        Assertions.assertThrows(IllegalArgumentException.class, () -> createGame(refused));
        Assertions.assertFalse(createGame(allowed).getPool(MARKER_KIND).hasScratchSlot());
    }
}
