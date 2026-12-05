package org.fogofwarlabs.sc4j.engine.path;

import org.fogofwarlabs.sc4j.engine.content.type.MovementLayer;
import org.fogofwarlabs.sc4j.engine.game.SkirmishScenario;
import org.fogofwarlabs.sc4j.engine.terrain.GameTerrain;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainGrid;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests the walk clearance of the standard pathfinding: an update after scattered terrain and structure changes, which recomputes only what the
 * changed cells reach, gives the clearance and the components of a recompute of every cell, also where a change splits or joins components.
 */
final class WalkClearanceTest {
    private static final int MAP_TILES = 12;
    private static final int CELL_SIZE = SkirmishScenario.WALK_CELL_SIZE;

    private static final int SCATTERED_COUNT = 9;
    private static final int COLUMN_STRIDE = 17;
    private static final int COLUMN_START = 3;
    private static final int ROW_STRIDE = 29;
    private static final int ROW_START = 7;

    private static final int WALL_COLUMN = 20;
    private static final int GAP_ROW = 30;

    private static final int WEST_COLUMN = 2;
    private static final int EAST_COLUMN = 45;
    private static final int PROBE_ROW = 2;

    private static void setScattered(@NotNull GameTerrain terrain, int first, boolean passable) {
        int columnCount = terrain.getWalkGrid().getColumnCount();
        int rowCount = terrain.getWalkGrid().getRowCount();

        for (int index = first; index < first + SCATTERED_COUNT; index++) {
            int column = (index * COLUMN_STRIDE + COLUMN_START) % columnCount;
            int row = (index * ROW_STRIDE + ROW_START) % rowCount;

            terrain.setPassable(MovementLayer.GROUND, column, row, passable);
        }
    }

    private static void assertEqualsRecompute(@NotNull WalkClearance clearance, @NotNull GameTerrain terrain, @NotNull List<int[]> structures) {
        WalkClearance recomputed = new WalkClearance(terrain, MovementLayer.GROUND);

        for (int[] structure : structures) {
            recomputed.addStructure(structure[0], structure[1], structure[2], structure[3]);
        }

        clearance.update();
        recomputed.update();

        for (int cell = 0; cell < clearance.getCellCount(); cell++) {
            int checked = cell;

            Assertions.assertEquals(recomputed.getClearance(cell), clearance.getClearance(cell), () -> "the clearance of the cell " + checked);
            Assertions.assertEquals(recomputed.getComponent(cell), clearance.getComponent(cell), () -> "the component of the cell " + checked);
        }
    }

    private static boolean isJoined(@NotNull WalkClearance clearance, @NotNull GameTerrain terrain) {
        int columnCount = terrain.getWalkGrid().getColumnCount();

        return clearance.getComponent(PROBE_ROW * columnCount + WEST_COLUMN) == clearance.getComponent(PROBE_ROW * columnCount + EAST_COLUMN);
    }

    @Test
    void an_update_after_scattered_changes_equals_a_recompute_of_every_cell() {
        TerrainGrid map = SkirmishScenario.createOpenTerrain(MAP_TILES, MAP_TILES);

        map.seal();

        GameTerrain terrain = new GameTerrain(map);
        WalkClearance clearance = new WalkClearance(terrain, MovementLayer.GROUND);
        List<int[]> structures = new ArrayList<>();
        int[] plug = {WALL_COLUMN * CELL_SIZE, GAP_ROW * CELL_SIZE, WALL_COLUMN * CELL_SIZE + CELL_SIZE - 1, GAP_ROW * CELL_SIZE + CELL_SIZE - 1};

        terrain.addListener((key, firstColumn, firstRow, lastColumn, lastRow) -> {
            clearance.readTerrain(terrain, key, firstColumn, firstRow, lastColumn, lastRow);
        });

        setScattered(terrain, 0, false);
        assertEqualsRecompute(clearance, terrain, structures);

        for (int row = 0; row < terrain.getWalkGrid().getRowCount(); row++) {
            terrain.setPassable(MovementLayer.GROUND, WALL_COLUMN, row, row == GAP_ROW);
        }

        assertEqualsRecompute(clearance, terrain, structures);
        Assertions.assertTrue(isJoined(clearance, terrain), "the gap in the wall joins both sides");

        clearance.addStructure(plug[0], plug[1], plug[2], plug[3]);
        structures.add(plug);
        assertEqualsRecompute(clearance, terrain, structures);
        Assertions.assertFalse(isJoined(clearance, terrain), "a structure in the gap splits both sides");

        clearance.removeStructure(plug[0], plug[1], plug[2], plug[3]);
        structures.remove(plug);
        setScattered(terrain, SCATTERED_COUNT, false);
        setScattered(terrain, 0, true);
        assertEqualsRecompute(clearance, terrain, structures);
        Assertions.assertTrue(isJoined(clearance, terrain), "the removed structure opens the gap again");
    }
}
