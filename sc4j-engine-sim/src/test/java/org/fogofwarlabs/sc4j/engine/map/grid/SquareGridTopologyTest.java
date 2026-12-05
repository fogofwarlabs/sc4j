package org.fogofwarlabs.sc4j.engine.map.grid;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the square grid over the world plane: cell lookups of world positions, cell centres and corners, the clockwise neighbours, the rings,
 * the overlap with rectangles and the subdivision into walk cells.
 */
final class SquareGridTopologyTest {
    private static final int CELL_SIZE = 32;
    private static final int COLUMNS = 4;
    private static final int ROWS = 3;

    @Test
    void square_grid_finds_the_cell_of_a_world_position_and_its_centre() {
        SquareGridTopology grid = new SquareGridTopology(CELL_SIZE, COLUMNS, ROWS);

        Assertions.assertEquals(COLUMNS * CELL_SIZE, grid.getWorldWidth());
        Assertions.assertEquals(ROWS * CELL_SIZE, grid.getWorldHeight());

        for (int worldY = -CELL_SIZE; worldY < grid.getWorldHeight() + CELL_SIZE; worldY++) {
            for (int worldX = -CELL_SIZE; worldX < grid.getWorldWidth() + CELL_SIZE; worldX++) {
                int column = grid.findColumn(worldX, worldY);
                int row = grid.findRow(worldX, worldY);

                Assertions.assertEquals(Math.floorDiv(worldX, CELL_SIZE), column);
                Assertions.assertEquals(Math.floorDiv(worldY, CELL_SIZE), row);
                Assertions.assertEquals(worldX >= 0 && worldY >= 0 && worldX < grid.getWorldWidth() && worldY < grid.getWorldHeight(),
                                        grid.contains(column, row));
            }
        }

        Assertions.assertEquals(2 * CELL_SIZE + CELL_SIZE / 2, grid.getCenterX(2, 1));
        Assertions.assertEquals(CELL_SIZE + CELL_SIZE / 2, grid.getCenterY(2, 1));
        Assertions.assertEquals(2, grid.findColumn(grid.getCenterX(2, 1), grid.getCenterY(2, 1)));
        Assertions.assertEquals(1, grid.findRow(grid.getCenterX(2, 1), grid.getCenterY(2, 1)));
    }

    @Test
    void square_grid_lists_eight_neighbours_clockwise_from_the_top() {
        SquareGridTopology grid = new SquareGridTopology(CELL_SIZE, COLUMNS, ROWS);
        int[][] expected = {{1, 0}, {2, 0}, {2, 1}, {2, 2}, {1, 2}, {0, 2}, {0, 1}, {0, 0}};

        Assertions.assertEquals(expected.length, grid.getNeighbourCount());

        for (int neighbour = 0; neighbour < expected.length; neighbour++) {
            Assertions.assertEquals(expected[neighbour][0], grid.getNeighbourColumn(1, 1, neighbour));
            Assertions.assertEquals(expected[neighbour][1], grid.getNeighbourRow(1, 1, neighbour));
        }

        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> grid.getNeighbourColumn(1, 1, expected.length));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new SquareGridTopology(0, COLUMNS, ROWS));
    }

    @Test
    void rings_list_the_square_of_cells_at_their_distance() {
        SquareGridTopology grid = new SquareGridTopology(CELL_SIZE, COLUMNS, ROWS);
        int[][] ringOne = {{0, 0}, {1, 0}, {2, 0}, {0, 2}, {1, 2}, {2, 2}, {0, 1}, {2, 1}};

        Assertions.assertEquals(1, grid.getRingCellCount(0));
        Assertions.assertEquals(1, grid.getRingColumn(1, 1, 0, 0));
        Assertions.assertEquals(ringOne.length, grid.getRingCellCount(1));

        for (int index = 0; index < ringOne.length; index++) {
            Assertions.assertEquals(ringOne[index][0], grid.getRingColumn(1, 1, 1, index));
            Assertions.assertEquals(ringOne[index][1], grid.getRingRow(1, 1, 1, index));
        }

        Assertions.assertEquals(0, grid.getRingCount(0));
        Assertions.assertEquals(1, grid.getRingCount(CELL_SIZE));
        Assertions.assertEquals(2, grid.getRingCount(CELL_SIZE + 1));
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> grid.getRingColumn(1, 1, 1, ringOne.length));
        Assertions.assertThrows(IllegalArgumentException.class, () -> grid.getRingCellCount(-1));
    }

    @Test
    void square_cells_give_their_corners_and_overlap_rectangles() {
        SquareGridTopology grid = new SquareGridTopology(CELL_SIZE, COLUMNS, ROWS);
        CellRange range = new CellRange();

        Assertions.assertEquals(CELL_SIZE, grid.getCornerX(1, 1, 0));
        Assertions.assertEquals(2 * CELL_SIZE, grid.getCornerX(1, 1, 1));
        Assertions.assertEquals(2 * CELL_SIZE, grid.getCornerY(1, 1, 2));
        Assertions.assertEquals(CELL_SIZE, grid.getCornerX(1, 1, 3));
        Assertions.assertEquals(CELL_SIZE, grid.getCornerY(1, 1, 0));
        Assertions.assertTrue(grid.overlaps(1, 1, 2 * CELL_SIZE - 1, 2 * CELL_SIZE - 1, 3 * CELL_SIZE, 3 * CELL_SIZE));
        Assertions.assertFalse(grid.overlaps(1, 1, 2 * CELL_SIZE, CELL_SIZE, 3 * CELL_SIZE, 2 * CELL_SIZE));

        range.set(grid, CELL_SIZE / 2, CELL_SIZE / 2, CELL_SIZE * COLUMNS * 2, CELL_SIZE + 1);

        Assertions.assertEquals(0, range.getFirstColumn());
        Assertions.assertEquals(COLUMNS - 1, range.getLastColumn());
        Assertions.assertEquals(0, range.getFirstRow());
        Assertions.assertEquals(1, range.getLastRow());

        range.set(grid, -CELL_SIZE * 2, 0, -CELL_SIZE, 0);

        Assertions.assertTrue(range.isEmpty());
    }

    @Test
    void subdivided_cells_lie_in_their_parent_cell() {
        SquareGridTopology grid = new SquareGridTopology(CELL_SIZE, COLUMNS, ROWS);
        SquareGridTopology walkCells = grid.subdivide(4);

        Assertions.assertEquals(CELL_SIZE / 4, walkCells.getCellSize());
        Assertions.assertEquals(COLUMNS * 4, walkCells.getColumnCount());
        Assertions.assertEquals(grid.getWorldHeight(), walkCells.getWorldHeight());
        Assertions.assertEquals(1, grid.findColumn(walkCells.getCenterX(7, 0), walkCells.getCenterY(7, 0)));
        Assertions.assertThrows(IllegalArgumentException.class, () -> grid.subdivide(5));
    }
}
