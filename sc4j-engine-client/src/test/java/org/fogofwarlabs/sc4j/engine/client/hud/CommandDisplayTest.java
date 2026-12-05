package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.command.CommandAction;
import org.fogofwarlabs.sc4j.engine.client.command.CommandIssuer;
import org.fogofwarlabs.sc4j.engine.client.command.CommandTarget;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests the placement rule of the command display: buttons in the cells they name, the others in the free cells row by row, and the buttons
 * that do not fit a grid.
 */
final class CommandDisplayTest {
    private static final int COLUMNS = 3;
    private static final int ROWS = 2;
    private static final int SINGLE_CELL_GRID = 1;

    /**
     * Runs nothing and waits for no target.
     */
    private static final class IdleAction implements CommandAction {
        /**
         * @return {@code true} if the action needs a target the player points at, {@code false} if it runs at once
         */
        @Override
        public boolean isTargeted() {
            return false;
        }

        /**
         * Submits the action's commands. A targeted action is still the waiting action of the issuer's
         * {@link org.fogofwarlabs.sc4j.engine.client.command.TargetingMode} while it is issued; it may refuse the target (for example a place a
         * building cannot stand on), and then it keeps waiting for another.
         *
         * @param issuer the issuer: the local player, the selection and the command sink
         * @param target the target the player pointed at, or {@code null} for an action without a target
         * @param queued whether the commands queue after the units' current orders (Shift held)
         * @return {@code true} if the action took the target (or ran without one), {@code false} if it refused the target
         */
        @Override
        public boolean issue(@NotNull CommandIssuer issuer, @Nullable CommandTarget target, boolean queued) {
            return false;
        }
    }

    private static @NotNull CommandButton createPlacedButton(int column, int row) {
        return CommandButton.builder("Placed", new IdleAction()).setCell(column, row).build();
    }

    private static @NotNull CommandButton createFreeButton() {
        return CommandButton.builder("Free", new IdleAction()).build();
    }

    private static @NotNull List<@NotNull CommandButton> createFreeButtons(int count) {
        List<CommandButton> buttons = new ArrayList<>();

        for (int index = 0; index < count; index++) {
            buttons.add(createFreeButton());
        }

        return buttons;
    }

    @Test
    void find_cells_should_place_named_buttons_in_their_cells_and_the_others_in_the_free_cells_row_by_row() {
        List<CommandButton> buttons = List.of(createFreeButton(), createPlacedButton(0, 0), createFreeButton(), createPlacedButton(1, 1),
                                              createFreeButton());

        Assertions.assertArrayEquals(new int[]{1, 0, 2, 4, 3}, CommandDisplay.findCells(buttons, COLUMNS, ROWS));
        Assertions.assertArrayEquals(new int[0], CommandDisplay.findCells(List.of(), COLUMNS, ROWS));
    }

    @Test
    void find_cells_should_return_null_when_the_buttons_do_not_fit() {
        CommandButton corner = createPlacedButton(COLUMNS - 1, ROWS - 1);
        List<CommandButton> blocked = List.of(createFreeButton(), createPlacedButton(0, 0));

        Assertions.assertNotNull(CommandDisplay.findCells(createFreeButtons(COLUMNS * ROWS), COLUMNS, ROWS), "as many buttons as cells fit");
        Assertions.assertNull(CommandDisplay.findCells(createFreeButtons(COLUMNS * ROWS + 1), COLUMNS, ROWS), "more buttons than cells");
        Assertions.assertNull(CommandDisplay.findCells(List.of(createPlacedButton(COLUMNS, 0)), COLUMNS, ROWS), "a column outside the grid");
        Assertions.assertNull(CommandDisplay.findCells(List.of(createPlacedButton(0, ROWS)), COLUMNS, ROWS), "a row outside the grid");
        Assertions.assertNull(CommandDisplay.findCells(List.of(corner, corner), COLUMNS, ROWS), "two buttons in one cell");
        Assertions.assertNull(CommandDisplay.findCells(blocked, SINGLE_CELL_GRID, SINGLE_CELL_GRID), "the named cell leaves no free cell");
    }

    @Test
    void find_cells_should_refuse_a_grid_without_cells() {
        List<CommandButton> buttons = List.of(createFreeButton());

        Assertions.assertThrows(IllegalArgumentException.class, () -> CommandDisplay.findCells(buttons, 0, ROWS));
        Assertions.assertThrows(IllegalArgumentException.class, () -> CommandDisplay.findCells(buttons, COLUMNS, -1));
    }
}
