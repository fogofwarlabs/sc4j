package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Fills the command card role of a HUD: shows command buttons in a grid of cells, placed by {@link #findCells}, and runs the enabled ones. The
 * engine default is the {@link CommandCard}.
 */
public interface CommandDisplay extends HudPart {
    /**
     * Finds the cell of each button in a grid: a button that names its cell ({@link CommandButton#hasCell}) takes it, the others take the free
     * cells row by row in their order. The buttons do not fit if there are more buttons than cells, a named cell lies outside the grid or two
     * buttons name one cell.
     *
     * @param buttons the buttons; the ones without a cell in the order they take the free cells
     * @param columns the number of button columns
     * @param rows    the number of button rows
     * @return the cell index (row times the columns plus the column) of each button in button order, or {@code null} if the buttons do not fit
     * @throws IllegalArgumentException if a count is not positive
     */
    static int @Nullable [] findCells(@NotNull List<@NotNull CommandButton> buttons, int columns, int rows) {
        if (columns <= 0 || rows <= 0) {
            throw Exceptions.newIllegalArgumentException("Invalid command card grid {0}x{1}", columns, rows);
        }

        int[] cells = new int[buttons.size()];
        boolean[] taken = new boolean[columns * rows];

        for (int index = 0; index < buttons.size(); index++) {
            CommandButton button = buttons.get(index);

            if (!button.hasCell()) {
                continue;
            }

            if (button.getColumn() >= columns || button.getRow() >= rows) {
                return null;
            }

            int cell = button.getRow() * columns + button.getColumn();

            if (taken[cell]) {
                return null;
            }

            taken[cell]  = true;
            cells[index] = cell;
        }

        int next = 0;

        for (int index = 0; index < buttons.size(); index++) {
            if (buttons.get(index).hasCell()) {
                continue;
            }

            while (next < taken.length && taken[next]) {
                next++;
            }

            if (next >= taken.length) {
                return null;
            }

            taken[next]  = true;
            cells[index] = next;
        }

        return cells;
    }


    /**
     * @return a copy of the shown buttons in the order they were set
     */
    @NotNull List<@NotNull CommandButton> getButtons();

    /**
     * Sets the shown buttons: a button that names its cell shows there, the others take the free cells row by row ({@link #findCells}).
     *
     * @param buttons the buttons; the ones without a cell in the order they take the free cells
     * @throws IllegalArgumentException if the buttons do not fit the grid ({@link #findCells} returns {@code null})
     */
    void setButtons(@NotNull List<@NotNull CommandButton> buttons);

    /**
     * @return the number of button cells: the grid's columns times its rows
     */
    int getCellCount();

    /**
     * Sets the grid of the buttons, for example from the HUD layout: the buttons keep their cells in the new grid, or are all dropped if they do
     * not all fit it.
     *
     * @param columns the number of button columns
     * @param rows    the number of button rows
     * @throws IllegalArgumentException if a count is not positive
     */
    void setGrid(int columns, int rows);
}
