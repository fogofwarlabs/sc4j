package org.fogofwarlabs.sc4j.engine.game;

import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.entity.ColumnMarker;
import org.fogofwarlabs.sc4j.engine.entity.EntityKind;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityAllocator;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityRefColumn;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests the local pools of a game: the state hash and the state snapshot leave them out, a restore leaves them as they are, and a shared
 * column may not refer to a pool whose scope comes later than its own pool's.
 */
final class LocalPoolTest {
    private static final @NotNull EntityKind<ColumnMarker> MARKER_KIND = new EntityKind<>("markers", ColumnMarker::new);
    private static final @NotNull EntityKind<ColumnMarker> NOTE_KIND = new EntityKind<>("notes", ColumnMarker::new);
    private static final @NotNull ColumnKey<IntColumn> LEVEL = ColumnKey.ofInt("level", 1, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<EntityRefColumn<ColumnMarker>> MARKED = EntityRefColumn.key("marked", MARKER_KIND, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<EntityRefColumn<Unit>> OWNER = EntityRefColumn.key("owner", Unit.KIND, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<EntityRefColumn<ColumnMarker>> NOTED = EntityRefColumn.key("noted", MARKER_KIND, ColumnReset.ON_ALLOCATE);

    private static final int MARKER_CAPACITY = 4;
    private static final int RAISED_LEVEL = 7;

    private static @NotNull GameDefinition createDefinition(@NotNull StateScope scope) {
        return new GameDefinition.Builder().addEntityKind(MARKER_KIND)
                                           .setPoolCapacity(MARKER_KIND, MARKER_CAPACITY)
                                           .addColumn(MARKER_KIND, LEVEL)
                                           .setPoolScope(MARKER_KIND, scope)
                                           .build();
    }

    /**
     * Creates the definition of a pool of notes, whose shared column refers to the pool of markers.
     */
    private static @NotNull GameDefinition createNoteDefinition(@NotNull StateScope noteScope, @NotNull StateScope markerScope) {
        return new GameDefinition.Builder().addEntityKind(MARKER_KIND)
                                           .addEntityKind(NOTE_KIND)
                                           .setPoolScope(MARKER_KIND, markerScope)
                                           .setPoolScope(NOTE_KIND, noteScope)
                                           .addColumn(NOTE_KIND, NOTED)
                                           .build();
    }

    private static @NotNull Game createGame(@NotNull GameDefinition definition) {
        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .build();

        return Game.create(definition, setup);
    }

    private static @NotNull ColumnMarker allocateMarker(@NotNull EntityAllocator<ColumnMarker> markers) {
        ColumnMarker marker = markers.allocate();

        Assertions.assertNotNull(marker);

        return marker;
    }

    @Test
    void the_state_hash_leaves_a_local_pool_out() {
        GameDefinition definition = createDefinition(StateScope.LOCAL);
        Game game = createGame(definition);
        Game other = createGame(definition);
        ColumnMarker marker = allocateMarker(game.claimAllocator(MARKER_KIND));

        game.getPool(MARKER_KIND).getColumn(LEVEL).set(marker.getIndex(), RAISED_LEVEL);

        Assertions.assertSame(StateScope.LOCAL, definition.getPoolScope(MARKER_KIND));
        Assertions.assertSame(StateScope.LOCAL, game.getPoolScope(MARKER_KIND));
        Assertions.assertSame(StateScope.SHARED, game.getPoolScope(Unit.KIND), "a pool is shared unless another scope is set");
        Assertions.assertEquals(other.computeStateHash(), game.computeStateHash(), "games whose local pools differ have the same hash");

        GameDefinition sharedDefinition = createDefinition(StateScope.SHARED);
        Game shared = createGame(sharedDefinition);

        allocateMarker(shared.claimAllocator(MARKER_KIND));

        Assertions.assertNotEquals(createGame(sharedDefinition).computeStateHash(), shared.computeStateHash(), "a shared pool is in the hash");
    }

    @Test
    void a_restore_leaves_a_local_pool_as_it_is() throws IOException {
        Game game = createGame(createDefinition(StateScope.LOCAL));
        EntityAllocator<ColumnMarker> markers = game.claimAllocator(MARKER_KIND);

        allocateMarker(markers);

        StateSnapshot snapshot = StateSnapshot.capture(game);

        allocateMarker(markers);
        snapshot.restore(game);

        Assertions.assertEquals(2, game.getPool(MARKER_KIND).getAllocatedCount(), "the restore keeps the markers allocated after the capture");

        Game other = createGame(createDefinition(StateScope.LOCAL));

        snapshot.restore(other);

        Assertions.assertEquals(0, other.getPool(MARKER_KIND).getAllocatedCount(), "the snapshot holds no marker");
    }

    @Test
    void create_should_refuse_a_shared_column_that_refers_to_a_local_pool() {
        GameDefinition refused = new GameDefinition.Builder().addEntityKind(MARKER_KIND)
                                                             .setPoolScope(MARKER_KIND, StateScope.LOCAL)
                                                             .addColumn(Unit.KIND, MARKED)
                                                             .build();
        GameDefinition allowed = new GameDefinition.Builder().addEntityKind(MARKER_KIND)
                                                             .setPoolScope(MARKER_KIND, StateScope.LOCAL)
                                                             .addColumn(MARKER_KIND, OWNER)
                                                             .build();

        Assertions.assertThrows(IllegalArgumentException.class, () -> createGame(refused));
        Assertions.assertSame(StateScope.SHARED, createGame(allowed).getPoolScope(Unit.KIND), "a local pool may refer to a shared one");
    }

    @Test
    void create_should_refuse_a_shared_column_that_refers_to_a_pool_of_a_later_scope() {
        for (StateScope noteScope : StateScope.values()) {
            for (StateScope markerScope : StateScope.values()) {
                GameDefinition definition = createNoteDefinition(noteScope, markerScope);
                String pair = noteScope + " to " + markerScope;

                if (markerScope.compareTo(noteScope) > 0) {
                    Assertions.assertThrows(IllegalArgumentException.class, () -> createGame(definition), pair);
                } else {
                    Assertions.assertSame(noteScope, createGame(definition).getPoolScope(NOTE_KIND), pair);
                }
            }
        }
    }
}
