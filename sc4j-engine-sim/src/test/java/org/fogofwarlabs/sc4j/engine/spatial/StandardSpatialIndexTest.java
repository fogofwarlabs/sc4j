package org.fogofwarlabs.sc4j.engine.spatial;

import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.value.CollisionShape;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests the engine default spatial index, a bucket grid over the map: rectangle queries in bucket and slot order, nearest queries by the exact
 * distance to the bounds, units that move between buckets or stand outside the map, and the index after a state snapshot, which holds the bucket
 * of every unit and refuses a bucket outside the grid.
 */
final class StandardSpatialIndexTest {
    private static final int MAP_TILES = 16;
    private static final int BUCKET_SIZE = 128;
    private static final int COARSE_BUCKET_SIZE = 256;
    private static final int UNIT_EXTENT = 8;
    private static final int UNIT_LIMIT = 8;
    private static final int CAPACITY = 8;

    private static final @NotNull UnitType BOX = new UnitType(ContentId.of("test", "box"));

    private static boolean containsUnit(@NotNull UnitList list, @NotNull Unit unit) {
        for (int position = 0; position < list.size(); position++) {
            if (list.get(position) == unit) {
                return true;
            }
        }

        return false;
    }

    private static @NotNull Unit spawn(@NotNull Game game, int x, int y) {
        Unit unit = game.getUnitLifecycle().spawn(game.getPlayer(0), BOX, x, y);

        Assertions.assertNotNull(unit);

        return unit;
    }

    private static @NotNull Game createGame(int bucketSize) {
        MapModel map = SkirmishScenario.createOpenMap(MAP_TILES, MAP_TILES);
        GameDefinition.Builder builder = new GameDefinition.Builder()
                .setPoolCapacity(Unit.KIND, UNIT_LIMIT)
                .setMaps(setup -> map)
                .useSystem(SpatialIndex.KEY, context -> new StandardSpatialIndex(bucketSize));

        builder.getContent().register(BOX, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.COLLISION, CollisionShape.box(UNIT_EXTENT))
                                                                                      .build());

        GameSetup setup = new GameSetup.Builder(new MapReference(map.getName(), new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, 0, 0, null))
                .build();

        return Game.create(builder.build(), setup);
    }


    @Test
    void rectangle_queries_return_units_bucket_by_bucket_in_slot_order() {
        Game game = createGame(BUCKET_SIZE);
        SpatialIndex index = game.getSystem(SpatialIndex.KEY);
        Unit far = spawn(game, 300, 20);
        Unit near = spawn(game, 20, 20);
        Unit edge = spawn(game, 130, 20);
        Unit outside = spawn(game, 20, 300);
        UnitList result = new UnitList(CAPACITY);

        index.findInRectangle(0, 0, 400, 100, UnitFilter.ANY, result);

        Assertions.assertEquals(3, result.size());
        Assertions.assertSame(near, result.get(0));
        Assertions.assertSame(edge, result.get(1));
        Assertions.assertSame(far, result.get(2));

        index.findInRectangle(124, 0, 124, 100, UnitFilter.ANY, result);

        Assertions.assertEquals(1, result.size());
        Assertions.assertSame(edge, result.get(0));

        index.findInRectangle(0, 0, 400, 400, unit -> unit != near, result);

        Assertions.assertFalse(containsUnit(result, near));
        Assertions.assertTrue(containsUnit(result, outside));
    }

    @Test
    void nearest_queries_measure_to_the_bounds_and_keep_the_first_of_equals() {
        Game game = createGame(BUCKET_SIZE);
        SpatialIndex index = game.getSystem(SpatialIndex.KEY);
        Unit left = spawn(game, 100, 100);
        Unit right = spawn(game, 140, 100);

        Assertions.assertSame(left, index.findNearest(120, 100, 50, UnitFilter.ANY));
        Assertions.assertSame(right, index.findNearest(130, 100, 50, UnitFilter.ANY));
        Assertions.assertSame(right, index.findNearest(120, 100, 50, unit -> unit != left));
        Assertions.assertNull(index.findNearest(100, 200, 50, UnitFilter.ANY));
        Assertions.assertSame(left, index.findNearest(100, 200, 100 - UNIT_EXTENT, UnitFilter.ANY));
    }

    @Test
    void units_are_found_after_they_move_between_buckets_and_off_the_map() {
        Game game = createGame(BUCKET_SIZE);
        SpatialIndex index = game.getSystem(SpatialIndex.KEY);
        Unit unit = spawn(game, 20, 20);
        UnitList result = new UnitList(CAPACITY);

        unit.setPosition(450, 450);
        index.relocate(unit, 430, 430);
        index.findInRectangle(440, 440, 460, 460, UnitFilter.ANY, result);

        Assertions.assertEquals(1, result.size());

        unit.setPosition(-1000, 3000);
        index.relocate(unit, -1450, 2550);
        index.findInRectangle(-1010, 2990, -990, 3010, UnitFilter.ANY, result);

        Assertions.assertEquals(1, result.size());

        index.findInRectangle(0, 0, 100, 100, UnitFilter.ANY, result);

        Assertions.assertTrue(result.isEmpty());

        game.getUnitLifecycle().remove(unit, RemovalCause.REMOVED);
        index.findInRectangle(-1010, 2990, -990, 3010, UnitFilter.ANY, result);

        Assertions.assertTrue(result.isEmpty());
    }

    @Test
    void a_restored_index_holds_every_unit_in_its_captured_bucket() throws IOException {
        Game game = createGame(BUCKET_SIZE);
        SpatialIndex index = game.getSystem(SpatialIndex.KEY);
        Unit near = spawn(game, 20, 20);
        Unit far = spawn(game, 300, 20);
        Unit moved = spawn(game, 20, 300);
        UnitList result = new UnitList(CAPACITY);

        moved.setPosition(450, 450);

        StateSnapshot snapshot = StateSnapshot.capture(game);

        near.setPosition(450, 20);
        index.relocate(near, 430, 0);
        spawn(game, 200, 20);

        snapshot.restore(game);
        index.findInRectangle(0, 0, 400, 100, UnitFilter.ANY, result);

        Assertions.assertEquals(2, result.size());
        Assertions.assertSame(near, result.get(0));
        Assertions.assertSame(far, result.get(1));

        index.findInRectangle(440, 440, 460, 460, UnitFilter.ANY, result);

        Assertions.assertTrue(result.isEmpty(), "a unit moved without a relocation keeps its bucket");

        index.findInRectangle(0, 256, 460, 460, UnitFilter.ANY, result);

        Assertions.assertEquals(1, result.size());
        Assertions.assertSame(moved, result.get(0));
    }

    @Test
    void read_snapshot_should_refuse_a_bucket_outside_the_grid() {
        Game game = createGame(BUCKET_SIZE);
        Game coarseGame = createGame(COARSE_BUCKET_SIZE);

        spawn(game, 450, 450);

        StateSnapshot snapshot = StateSnapshot.capture(game);
        IOException exception = Assertions.assertThrows(IOException.class, () -> snapshot.restore(coarseGame));

        Assertions.assertEquals("The state snapshot puts the unit 1 in the bucket 15 of 4.", exception.getMessage());
    }
}
