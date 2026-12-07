package org.fogofwarlabs.sc4j.engine.game;

import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.ColumnScope;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.entity.ColumnMarker;
import org.fogofwarlabs.sc4j.engine.entity.EntityKind;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityRefColumn;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests the local columns of a shared pool: the state hash and the state snapshot leave them out, a restore leaves their values as they are,
 * and a local reference column of a shared pool may refer to a local pool.
 */
final class LocalColumnTest {
    private static final @NotNull EntityKind<ColumnMarker> MARKER_KIND = new EntityKind<>("markers", ColumnMarker::new);
    private static final @NotNull ColumnKey<IntColumn> LEVEL = ColumnKey.ofInt("level", 1, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> MARK = ColumnKey.ofInt("mark", 0, ColumnReset.ON_ALLOCATE).withScope(ColumnScope.LOCAL);
    private static final @NotNull ColumnKey<EntityRefColumn<ColumnMarker>> LOCAL_MARKED = EntityRefColumn.key("marked", MARKER_KIND, ColumnReset.ON_ALLOCATE)
                                                                                                         .withScope(ColumnScope.LOCAL);

    private static final int MARKER_CAPACITY = 4;
    private static final int RAISED_LEVEL = 7;
    private static final int FIRST_MARK = 3;
    private static final int SECOND_MARK = 5;

    private static @NotNull GameDefinition createDefinition() {
        return new GameDefinition.Builder().addEntityKind(MARKER_KIND)
                                           .setPoolCapacity(MARKER_KIND, MARKER_CAPACITY)
                                           .addColumn(MARKER_KIND, LEVEL)
                                           .addColumn(MARKER_KIND, MARK)
                                           .build();
    }

    private static @NotNull Game createGame(@NotNull GameDefinition definition) {
        GameSetup setup = new GameSetup.Builder(new MapReference("empty", new byte[0])).addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, 0, 0, null))
                                                                                       .build();

        return Game.create(definition, setup);
    }

    private static @NotNull ColumnMarker allocateMarker(@NotNull Game game) {
        ColumnMarker marker = game.claimAllocator(MARKER_KIND).allocate();

        Assertions.assertNotNull(marker);

        return marker;
    }

    @Test
    void the_state_hash_and_the_snapshot_leave_a_local_column_out() throws IOException {
        GameDefinition definition = createDefinition();
        Game game = createGame(definition);
        Game other = createGame(definition);
        ColumnMarker marker = allocateMarker(game);
        IntColumn marks = game.getPool(MARKER_KIND).getColumn(MARK);
        IntColumn levels = game.getPool(MARKER_KIND).getColumn(LEVEL);

        allocateMarker(other);
        marks.set(marker.getIndex(), FIRST_MARK);

        Assertions.assertSame(PoolScope.SHARED, game.getPoolScope(MARKER_KIND));
        Assertions.assertEquals(other.computeStateHash(), game.computeStateHash(), "games whose local columns differ have the same hash");

        StateSnapshot snapshot = StateSnapshot.capture(game);

        marks.set(marker.getIndex(), SECOND_MARK);
        levels.set(marker.getIndex(), RAISED_LEVEL);

        Assertions.assertNotEquals(snapshot.getStateHash(), game.computeStateHash(), "a shared column is in the hash");

        snapshot.restore(game);

        Assertions.assertEquals(1, levels.get(marker.getIndex()), "the restore brings the shared column back");
        Assertions.assertEquals(SECOND_MARK, marks.get(marker.getIndex()), "the restore leaves the local column as it is");

        snapshot.restore(other);

        Assertions.assertEquals(0, other.getPool(MARKER_KIND).getColumn(MARK).get(marker.getIndex()), "the snapshot holds no local value");
    }

    @Test
    void create_should_accept_a_local_column_of_a_shared_pool_that_refers_to_a_local_pool() {
        GameDefinition definition = new GameDefinition.Builder().addEntityKind(MARKER_KIND)
                                                                .setPoolScope(MARKER_KIND, PoolScope.LOCAL)
                                                                .addColumn(Unit.KIND, LOCAL_MARKED)
                                                                .build();
        Game game = createGame(definition);

        Assertions.assertSame(PoolScope.SHARED, game.getPoolScope(Unit.KIND));
        Assertions.assertSame(MARKER_KIND, game.getPool(Unit.KIND).getColumn(LOCAL_MARKED).getTarget(), "the local column refers to the local pool");
    }
}
