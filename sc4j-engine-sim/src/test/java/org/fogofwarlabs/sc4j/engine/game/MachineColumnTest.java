package org.fogofwarlabs.sc4j.engine.game;

import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.property.BooleanProperty;
import org.fogofwarlabs.sc4j.engine.content.property.IntProperty;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.ColumnMarker;
import org.fogofwarlabs.sc4j.engine.entity.EntityKind;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityIndexColumn;
import org.fogofwarlabs.sc4j.engine.state.StateHashBreakdown;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests the machine columns of a shared pool and of a content table and the scope checks of the content properties and the link columns: the
 * shared state hash and its breakdown leave a machine column out, the full state hash and the snapshot hold it, a content property is shared by
 * default and refuses the local scope, and a link column may not refer to a pool whose scope comes later than the column's.
 */
final class MachineColumnTest {
    private static final @NotNull EntityKind<ColumnMarker> MARKER_KIND = new EntityKind<>("markers", ColumnMarker::new);
    private static final @NotNull EntityKind<ColumnMarker> NOTE_KIND = new EntityKind<>("notes", ColumnMarker::new);
    private static final @NotNull ColumnKey<IntColumn> LEVEL = ColumnKey.ofInt("level", 1, ColumnReset.ON_ALLOCATE);
    private static final @NotNull ColumnKey<IntColumn> MARK = ColumnKey.ofInt("mark", 0, ColumnReset.ON_ALLOCATE).withScope(StateScope.MACHINE);
    private static final @NotNull ColumnKey<EntityIndexColumn> MARKER_INDEX = EntityIndexColumn.key("markerIndex", MARKER_KIND, -1, ColumnReset.KEEP);

    private static final @NotNull IntProperty RANK = new IntProperty("rank");
    private static final @NotNull IntProperty LOOKUP = new IntProperty("lookup", 0, StateScope.MACHINE);
    private static final @NotNull UnitType POST = new UnitType(ContentId.of("test", "post"));

    private static final int MARKER_CAPACITY = 4;
    private static final int RAISED_LEVEL = 7;
    private static final int FIRST_MARK = 3;
    private static final int SECOND_MARK = 5;
    private static final int FIRST_LOOKUP = 9;
    private static final int SECOND_LOOKUP = 11;
    private static final int RAISED_RANK = 2;

    private static @NotNull GameDefinition createDefinition() {
        return new GameDefinition.Builder().addEntityKind(MARKER_KIND)
                                           .setPoolCapacity(MARKER_KIND, MARKER_CAPACITY)
                                           .addColumn(MARKER_KIND, LEVEL)
                                           .addColumn(MARKER_KIND, MARK)
                                           .build();
    }

    /**
     * Creates the definition of a game whose unit type table has a shared and a machine column.
     */
    private static @NotNull GameDefinition createContentDefinition() {
        GameDefinition.Builder builder = new GameDefinition.Builder();

        builder.getContent().addProperty(UnitType.KIND, RANK);
        builder.getContent().addProperty(UnitType.KIND, LOOKUP);
        builder.getContent().register(POST);

        return builder.build();
    }

    /**
     * Creates the definition of a pool of notes whose entity index column of a scope names the slots of the pool of markers.
     */
    private static @NotNull GameDefinition createNoteDefinition(@NotNull StateScope noteScope, @NotNull StateScope columnScope,
                                                                @NotNull StateScope markerScope) {
        return new GameDefinition.Builder().addEntityKind(MARKER_KIND)
                                           .addEntityKind(NOTE_KIND)
                                           .setPoolScope(MARKER_KIND, markerScope)
                                           .setPoolScope(NOTE_KIND, noteScope)
                                           .addColumn(NOTE_KIND, MARKER_INDEX.withScope(columnScope))
                                           .build();
    }

    private static @NotNull Game createGame(@NotNull GameDefinition definition) {
        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .build();

        return Game.create(definition, setup);
    }

    private static @NotNull ColumnMarker allocateMarker(@NotNull Game game) {
        ColumnMarker marker = game.claimAllocator(MARKER_KIND).allocate();

        Assertions.assertNotNull(marker);

        return marker;
    }

    @Test
    void the_shared_state_hash_leaves_a_machine_column_out_and_the_snapshot_holds_it() throws IOException {
        GameDefinition definition = createDefinition();
        Game game = createGame(definition);
        Game other = createGame(definition);
        ColumnMarker marker = allocateMarker(game);
        IntColumn marks = game.getPool(MARKER_KIND).getColumn(MARK);
        IntColumn levels = game.getPool(MARKER_KIND).getColumn(LEVEL);

        allocateMarker(other);
        marks.set(marker.getIndex(), FIRST_MARK);

        Assertions.assertSame(StateScope.MACHINE, MARK.getScope());
        Assertions.assertTrue(game.hasMachineState(), "a machine column is machine state");
        Assertions.assertEquals(other.computeSharedStateHash(), game.computeSharedStateHash(), "the shared hash leaves the machine column out");
        Assertions.assertNotEquals(other.computeStateHash(), game.computeStateHash(), "the full hash holds the machine column");

        StateSnapshot snapshot = StateSnapshot.capture(game);

        marks.set(marker.getIndex(), SECOND_MARK);
        levels.set(marker.getIndex(), RAISED_LEVEL);

        snapshot.restore(game);

        Assertions.assertEquals(1, levels.get(marker.getIndex()), "the restore brings the shared column back");
        Assertions.assertEquals(FIRST_MARK, marks.get(marker.getIndex()), "the restore brings the machine column back");

        snapshot.restore(other);

        Assertions.assertEquals(FIRST_MARK, other.getPool(MARKER_KIND).getColumn(MARK).get(marker.getIndex()), "the snapshot holds it");
        Assertions.assertEquals(game.computeStateHash(), other.computeStateHash());
    }

    @Test
    void the_shared_state_hash_and_its_breakdown_leave_a_machine_content_column_out_and_the_snapshot_holds_it() throws IOException {
        GameDefinition definition = createContentDefinition();
        Game game = createGame(definition);
        Game other = createGame(definition);
        TypeTable<UnitType> units = game.getContent().getTable(UnitType.KIND);

        units.set(LOOKUP, POST, FIRST_LOOKUP);

        Assertions.assertTrue(game.hasMachineState(), "a machine content column is machine state");
        Assertions.assertTrue(units.hasMachineState());
        Assertions.assertEquals(other.computeSharedStateHash(), game.computeSharedStateHash(), "the shared hash leaves the machine column out");
        Assertions.assertNotEquals(other.computeStateHash(), game.computeStateHash(), "the full hash holds the machine column");

        StateHashBreakdown parts = game.computeSharedStateHashBreakdown();

        Assertions.assertEquals(other.computeSharedStateHashBreakdown().getNames(), parts.getNames());
        Assertions.assertTrue(parts.getNames().contains("content units rank"));
        Assertions.assertFalse(parts.getNames().contains("content units lookup"), "the breakdown names the shared columns only");
        Assertions.assertEquals(other.computeSharedStateHashBreakdown().getParts(), parts.getParts());

        StateSnapshot snapshot = StateSnapshot.capture(game);

        units.set(LOOKUP, POST, SECOND_LOOKUP);
        units.set(RANK, POST, RAISED_RANK);

        Assertions.assertNotEquals(other.computeSharedStateHash(), game.computeSharedStateHash(), "the shared hash holds the shared column");

        snapshot.restore(game);

        Assertions.assertEquals(0, units.get(RANK, POST), "the restore brings the shared column back");
        Assertions.assertEquals(FIRST_LOOKUP, units.get(LOOKUP, POST), "the restore brings the machine column back");

        snapshot.restore(other);

        Assertions.assertEquals(FIRST_LOOKUP, other.getContent().getTable(UnitType.KIND).get(LOOKUP, POST), "the snapshot holds it");
        Assertions.assertEquals(game.computeStateHash(), other.computeStateHash());
    }

    @Test
    void a_content_property_is_shared_by_default_and_refuses_the_local_scope() {
        Assertions.assertEquals(StateScope.SHARED, RANK.getScope());
        Assertions.assertEquals(StateScope.SHARED, new BooleanProperty("flag", false).getScope());
        Assertions.assertEquals(StateScope.MACHINE, LOOKUP.getScope());
        Assertions.assertEquals(StateScope.MACHINE, new BooleanProperty("flag", false, StateScope.MACHINE).getScope());

        Assertions.assertThrows(IllegalArgumentException.class, () -> new IntProperty("local", 0, StateScope.LOCAL));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new BooleanProperty("local", false, StateScope.LOCAL));
    }

    @Test
    void create_should_refuse_a_link_column_that_refers_to_a_pool_of_a_later_scope() {
        for (StateScope noteScope : StateScope.values()) {
            for (StateScope columnScope : StateScope.values()) {
                for (StateScope markerScope : StateScope.values()) {
                    GameDefinition definition = createNoteDefinition(noteScope, columnScope, markerScope);
                    StateScope scope = columnScope.compareTo(noteScope) > 0 ? columnScope : noteScope;
                    String description = noteScope + " pool, " + columnScope + " column to " + markerScope;

                    if (markerScope.compareTo(scope) > 0) {
                        Assertions.assertThrows(IllegalArgumentException.class, () -> createGame(definition), description);
                    } else {
                        Assertions.assertSame(MARKER_KIND,
                                              createGame(definition).getPool(NOTE_KIND).getColumn(MARKER_INDEX.withScope(columnScope)).getTarget(),
                                              description);
                    }
                }
            }
        }
    }

    @Test
    void create_should_refuse_a_shared_index_column_of_the_units_that_names_a_machine_pool() {
        GameDefinition refused = new GameDefinition.Builder().addEntityKind(MARKER_KIND)
                                                             .setPoolScope(MARKER_KIND, StateScope.MACHINE)
                                                             .addColumn(Unit.KIND, MARKER_INDEX)
                                                             .build();
        GameDefinition allowed = new GameDefinition.Builder().addEntityKind(MARKER_KIND)
                                                             .setPoolScope(MARKER_KIND, StateScope.MACHINE)
                                                             .addColumn(Unit.KIND, MARKER_INDEX.withScope(StateScope.MACHINE))
                                                             .build();
        Game game = createGame(allowed);

        Assertions.assertThrows(IllegalArgumentException.class, () -> createGame(refused));
        Assertions.assertTrue(game.hasMachineState());
        Assertions.assertEquals(-1, game.getPool(Unit.KIND).getColumn(MARKER_INDEX.withScope(StateScope.MACHINE)).get(0), "the value for none");
    }
}
