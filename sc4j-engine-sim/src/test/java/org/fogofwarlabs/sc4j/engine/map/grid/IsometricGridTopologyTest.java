package org.fogofwarlabs.sc4j.engine.map.grid;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the cell lookups, neighbours, rings, overlaps and subdivision of {@link IsometricGridTopology}.
 */
final class IsometricGridTopologyTest {
    private static final int CELL_WIDTH = 64;
    private static final int CELL_HEIGHT = 32;
    private static final int COLUMNS = 5;
    private static final int ROWS = 4;

    private static final int RING_MAP_SIZE = 40;
    private static final int RING_CENTER = RING_MAP_SIZE / 2;
    private static final int RING_DISTANCE = 200;
    private static final int CELLS_PER_RING_STEP = 8;

    private static final int WALK_DIVISIONS = 4;

    @Test
    void isometric_grid_finds_the_diamond_of_a_world_position() {
        IsometricGridTopology grid = new IsometricGridTopology(CELL_WIDTH, CELL_HEIGHT, COLUMNS, ROWS);

        Assertions.assertEquals((COLUMNS + ROWS) * CELL_WIDTH / 2, grid.getWorldWidth());
        Assertions.assertEquals((COLUMNS + ROWS) * CELL_HEIGHT / 2, grid.getWorldHeight());
        Assertions.assertEquals(ROWS * CELL_WIDTH / 2, grid.getCenterX(0, 0));
        Assertions.assertEquals(CELL_HEIGHT / 2, grid.getCenterY(0, 0));

        for (int row = 0; row < ROWS; row++) {
            for (int column = 0; column < COLUMNS; column++) {
                int centerX = grid.getCenterX(column, row);
                int centerY = grid.getCenterY(column, row);

                Assertions.assertEquals(column, grid.findColumn(centerX, centerY));
                Assertions.assertEquals(row, grid.findRow(centerX, centerY));
                Assertions.assertEquals(column, grid.findColumn(centerX + CELL_WIDTH / 2 - 2, centerY));
                Assertions.assertEquals(row, grid.findRow(centerX, centerY - CELL_HEIGHT / 2 + 1));
            }
        }

        Assertions.assertFalse(grid.contains(grid.findColumn(0, 0), grid.findRow(0, 0)));
        Assertions.assertFalse(grid.contains(grid.findColumn(grid.getWorldWidth() - 1, 0), grid.findRow(grid.getWorldWidth() - 1, 0)));
    }

    @Test
    void isometric_grid_lists_its_neighbours_clockwise_in_the_world() {
        IsometricGridTopology grid = new IsometricGridTopology(CELL_WIDTH, CELL_HEIGHT, COLUMNS, ROWS);
        int centerX = grid.getCenterX(2, 2);
        int centerY = grid.getCenterY(2, 2);
        int[][] offsets = {{CELL_WIDTH / 2, -CELL_HEIGHT / 2}, {CELL_WIDTH, 0}, {CELL_WIDTH / 2, CELL_HEIGHT / 2}, {0, CELL_HEIGHT},
                           {-CELL_WIDTH / 2, CELL_HEIGHT / 2}, {-CELL_WIDTH, 0}, {-CELL_WIDTH / 2, -CELL_HEIGHT / 2}, {0, -CELL_HEIGHT}};

        Assertions.assertEquals(offsets.length, grid.getNeighbourCount());

        for (int neighbour = 0; neighbour < offsets.length; neighbour++) {
            int column = grid.getNeighbourColumn(2, 2, neighbour);
            int row = grid.getNeighbourRow(2, 2, neighbour);

            Assertions.assertEquals(centerX + offsets[neighbour][0], grid.getCenterX(column, row));
            Assertions.assertEquals(centerY + offsets[neighbour][1], grid.getCenterY(column, row));
        }
    }

    @Test
    void rings_hold_every_cell_within_their_world_distance() {
        IsometricGridTopology grid = new IsometricGridTopology(CELL_WIDTH, CELL_HEIGHT, RING_MAP_SIZE, RING_MAP_SIZE);
        int ringCount = grid.getRingCount(RING_DISTANCE);
        int centerX = grid.getCenterX(RING_CENTER, RING_CENTER);
        int centerY = grid.getCenterY(RING_CENTER, RING_CENTER);
        boolean[] seen = new boolean[RING_MAP_SIZE * RING_MAP_SIZE];

        for (int ring = 0; ring <= ringCount; ring++) {
            Assertions.assertEquals(ring == 0 ? 1 : CELLS_PER_RING_STEP * ring, grid.getRingCellCount(ring));

            for (int index = 0; index < grid.getRingCellCount(ring); index++) {
                int column = grid.getRingColumn(RING_CENTER, RING_CENTER, ring, index);
                int row = grid.getRingRow(RING_CENTER, RING_CENTER, ring, index);

                Assertions.assertEquals(ring, Math.max(Math.abs(column - RING_CENTER), Math.abs(row - RING_CENTER)));
                Assertions.assertFalse(seen[row * RING_MAP_SIZE + column]);

                seen[row * RING_MAP_SIZE + column] = true;
            }
        }

        for (int row = 0; row < RING_MAP_SIZE; row++) {
            for (int column = 0; column < RING_MAP_SIZE; column++) {
                long horizontal = grid.getCenterX(column, row) - centerX;
                long vertical = grid.getCenterY(column, row) - centerY;

                if (horizontal * horizontal + vertical * vertical <= (long) RING_DISTANCE * RING_DISTANCE) {
                    Assertions.assertTrue(seen[row * RING_MAP_SIZE + column], "cell " + column + "," + row);
                }
            }
        }
    }

    @Test
    void diamonds_overlap_the_rectangles_that_reach_into_them() {
        IsometricGridTopology grid = new IsometricGridTopology(CELL_WIDTH, CELL_HEIGHT, COLUMNS, ROWS);
        int centerX = grid.getCenterX(1, 1);
        int centerY = grid.getCenterY(1, 1);

        Assertions.assertTrue(grid.overlaps(1, 1, centerX, centerY, centerX, centerY));
        Assertions.assertTrue(grid.overlaps(1, 1, centerX + CELL_WIDTH / 2, centerY, centerX + CELL_WIDTH, centerY + 4));
        Assertions.assertFalse(grid.overlaps(1, 1, centerX + CELL_WIDTH / 4 + 2, centerY + CELL_HEIGHT / 4 + 2,
                                             centerX + CELL_WIDTH, centerY + CELL_HEIGHT));
        Assertions.assertEquals(centerX, grid.getCornerX(1, 1, 0));
        Assertions.assertEquals(centerY - CELL_HEIGHT / 2, grid.getCornerY(1, 1, 0));
        Assertions.assertEquals(centerX + CELL_WIDTH / 2, grid.getCornerX(1, 1, 1));
        Assertions.assertEquals(centerY + CELL_HEIGHT / 2, grid.getCornerY(1, 1, 2));
        Assertions.assertEquals(centerX - CELL_WIDTH / 2, grid.getCornerX(1, 1, 3));
    }

    @Test
    void subdivided_cells_lie_in_their_parent_cell() {
        IsometricGridTopology grid = new IsometricGridTopology(CELL_WIDTH, CELL_HEIGHT, COLUMNS, ROWS);
        IsometricGridTopology walkCells = grid.subdivide(WALK_DIVISIONS);

        Assertions.assertEquals(grid.getWorldWidth(), walkCells.getWorldWidth());
        Assertions.assertEquals(grid.getWorldHeight(), walkCells.getWorldHeight());

        for (int row = 0; row < walkCells.getRowCount(); row++) {
            for (int column = 0; column < walkCells.getColumnCount(); column++) {
                int centerX = walkCells.getCenterX(column, row);
                int centerY = walkCells.getCenterY(column, row);

                Assertions.assertEquals(column / WALK_DIVISIONS, grid.findColumn(centerX, centerY));
                Assertions.assertEquals(row / WALK_DIVISIONS, grid.findRow(centerX, centerY));
            }
        }

        Assertions.assertThrows(IllegalArgumentException.class, () -> grid.subdivide(3));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new IsometricGridTopology(63, CELL_HEIGHT, COLUMNS, ROWS));
    }

    @Test
    void subdivide_should_keep_the_shape_when_called_through_the_topology_interface() {
        GridTopology grid = new IsometricGridTopology(CELL_WIDTH, CELL_HEIGHT, COLUMNS, ROWS);
        GridTopology walkCells = grid.subdivide(WALK_DIVISIONS);

        Assertions.assertInstanceOf(IsometricGridTopology.class, walkCells);
        Assertions.assertEquals(COLUMNS * WALK_DIVISIONS, walkCells.getColumnCount());
        Assertions.assertEquals(ROWS * WALK_DIVISIONS, walkCells.getRowCount());
        Assertions.assertEquals(CELL_WIDTH / WALK_DIVISIONS, walkCells.getCellWidth());
    }
}
