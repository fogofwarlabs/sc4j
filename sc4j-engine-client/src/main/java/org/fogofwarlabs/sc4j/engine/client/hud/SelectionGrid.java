package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.text.TextCutUtils;
import org.fogofwarlabs.sc4j.engine.client.ui.Tooltip;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.view.UnitView;
import org.fogofwarlabs.sc4j.engine.client.world.layer.StatusBar;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Lays out and draws the cells of a {@link SelectionPanel}: the selected units or the overview's unit types. When every unit fits as a card, a
 * portrait with texts at least {@value #CARD_TEXT_WIDTH} logical units wide beside it, the units show as cards in the fewest rows that fit;
 * otherwise as square cells of the theme's slot size, smaller when the units need more cells than fit at that size.
 */
final class SelectionGrid {
    /**
     * The count of a cell that shows one selected unit rather than a unit type of the overview.
     */
    private static final int NO_COUNT = -1;
    private static final float SMALLEST_CELL = 16;
    private static final float CELL_BAR_HEIGHT = 4;
    /**
     * The least width in logical units of the texts beside a card's portrait.
     */
    private static final float CARD_TEXT_WIDTH = 120;

    private final @NotNull SelectionPanel panel;
    private final @NotNull List<@NotNull Unit> cells;

    private float cellSize;
    private float cellWidth;
    private int columnCount;

    /**
     * Creates a {@link SelectionGrid} instance without cells.
     *
     * @param panel the panel the grid lays out
     */
    SelectionGrid(@NotNull SelectionPanel panel) {
        this.panel = panel;
        this.cells = new ArrayList<>();

        this.cellSize    = 0;
        this.cellWidth   = 0;
        this.columnCount = 1;
    }

    /**
     * @return {@code true} if the last layout made square cells rather than cards, {@code false} otherwise
     */
    boolean isSquare() {
        return this.cellWidth == this.cellSize;
    }


    /**
     * Arranges the selected units into the panel's cells: grouped by unit type, the types in the order of their first selected unit and each
     * type's units in selection order.
     *
     * @return the units of the cells in their order, a list the grid reuses
     */
    @NotNull List<@NotNull Unit> arrangeCells() {
        GameView view = this.panel.getView();
        List<Unit> units = this.panel.getSelection().getUnits();
        List<Unit> arranged = this.cells;

        arranged.clear();

        for (int index = 0; index < units.size(); index++) {
            Unit unit = units.get(index);

            if (arranged.contains(unit)) {
                continue;
            }

            UnitType type = view.getUnitView(unit).findType();

            for (int other = index; other < units.size(); other++) {
                Unit candidate = units.get(other);

                if (candidate == unit || view.getUnitView(candidate).findType() == type && !arranged.contains(candidate)) {
                    arranged.add(candidate);
                }
            }
        }

        return arranged;
    }

    /**
     * Finds the unit of the cell under a position among cells laid out for their number.
     *
     * @param units    the units of the cells in their order
     * @param pointerX the x relative to the panel's layer
     * @param pointerY the y relative to the panel's layer
     * @return the unit, or {@code null} if the position shows no cell
     */
    @Nullable Unit findCellAt(@NotNull List<@NotNull Unit> units, float pointerX, float pointerY) {
        SelectionPanel shown = this.panel;

        if (units.isEmpty() || !shown.isAt(pointerX, pointerY)) {
            return null;
        }

        this.layOutCells(units.size());

        float gap = this.getCellGap();
        float pitchX = this.cellWidth + gap;
        float pitchY = this.cellSize + gap;
        int columns = this.columnCount;
        float offsetX = pointerX - shown.getLeft() - SelectionPanel.PADDING;
        float offsetY = pointerY - shown.getTop() - SelectionPanel.PADDING;
        int column = (int) Math.floor(offsetX / pitchX);
        int row = (int) Math.floor(offsetY / pitchY);

        if (column < 0 || column >= columns || row < 0 || offsetX - column * pitchX >= this.cellWidth || offsetY - row * pitchY >= this.cellSize) {
            return null;
        }

        int index = row * columns + column;

        return index < units.size() ? units.get(index) : null;
    }

    /**
     * Draws the cells or cards of units: selected units with their hit points and orders, or with counts the overview's unit types.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param units  the units of the cells in their order
     * @param counts the number of the player's units of each overview type, or {@code null} for selected units
     */
    void drawCells(@NotNull Canvas canvas, @NotNull Theme theme, @NotNull List<@NotNull Unit> units, int @Nullable [] counts) {
        SelectionPanel shown = this.panel;
        Font font = shown.getFont();
        StatusBar statusBar = shown.getStatusBar();

        this.layOutCells(units.size());

        float size = this.cellSize;
        float width = this.cellWidth;
        float gap = theme.getSize(SelectionPanel.CELL_GAP);
        float pitchX = width + gap;
        float pitchY = size + gap;
        int columns = this.columnCount;

        for (int index = 0; index < units.size(); index++) {
            UnitView unitView = shown.getView().getUnitView(units.get(index));
            float x = shown.getLeft() + SelectionPanel.PADDING + index % columns * pitchX;
            float y = shown.getTop() + SelectionPanel.PADDING + (float) (index / columns) * pitchY;

            if (y + size > shown.getTop() + shown.getHeight()) {
                break;
            }

            int count = counts != null ? counts[index] : NO_COUNT;

            shown.drawSlot(canvas, theme, unitView, x, y, size);

            if (width > size) {
                this.drawCardTexts(canvas, theme, unitView, count,
                                   x + size + SelectionPanel.PADDING, y, width - size - SelectionPanel.PADDING, y + size);
            } else if (count != NO_COUNT) {
                StringBuilder text = shown.getLineText();

                text.setLength(0);
                text.append(count);
                font.draw(canvas, text, x + size - SelectionPanel.PORTRAIT_INSET - font.measure(text),
                          y + size - SelectionPanel.PORTRAIT_INSET - font.getLineHeight(), theme.getColor(HudStyles.TEXT_COLOR));
            } else {
                int hitPoints = SelectionPanel.getHitPoints(unitView);
                int maximumHitPoints = SelectionPanel.getMaximumHitPoints(unitView);

                statusBar.draw(canvas, x, y + size - CELL_BAR_HEIGHT, size, CELL_BAR_HEIGHT, hitPoints, maximumHitPoints,
                               statusBar.findHitPointColor(hitPoints, maximumHitPoints), statusBar.getEmptyColor());
            }
        }
    }

    /**
     * Draws the tooltip of a hovered cell of a selected unit next to the panel, its left side at the pointer: the unit type's name and the hit
     * points.
     *
     * @param canvas   the canvas that draws
     * @param theme    the theme
     * @param unitView the hovered unit's view
     */
    void drawTooltip(@NotNull Canvas canvas, @NotNull Theme theme, @NotNull UnitView unitView) {
        SelectionPanel shown = this.panel;
        UnitType type = unitView.findType();
        Tooltip tooltip = shown.getTooltip();
        StringBuilder text = shown.getLineText();

        tooltip.clear();

        if (type != null) {
            tooltip.addLine(shown.getNames().getName(type), theme.getColor(HudStyles.TEXT_COLOR));
        }

        text.setLength(0);
        text.append(SelectionPanel.getHitPoints(unitView)).append('/').append(SelectionPanel.getMaximumHitPoints(unitView));
        tooltip.addLine(text, theme.getColor(HudStyles.STAT_COLOR));
        tooltip.draw(canvas, theme, shown.getPointerX(), shown.getTop(), shown.getTop() + shown.getHeight());
    }

    /**
     * Draws the texts of a card beside its portrait from the top down, as many as fit above the card's bottom: the unit type's name, then the
     * overview's unit count or else the hit point bar, the hit points and the current order, each text cut at the card's edge.
     *
     * @param canvas   the canvas that draws
     * @param theme    the theme
     * @param unitView the card's unit view
     * @param count    the overview's unit count, or {@link #NO_COUNT} for a selected unit
     * @param x        the left edge of the texts on the canvas
     * @param y        the top edge of the texts on the canvas
     * @param width    the width of the texts
     * @param bottom   the bottom edge of the card on the canvas
     */
    private void drawCardTexts(@NotNull Canvas canvas, @NotNull Theme theme, @NotNull UnitView unitView, int count,
                               float x, float y, float width, float bottom) {
        SelectionPanel shown = this.panel;
        Font font = shown.getFont();
        StatusBar statusBar = shown.getStatusBar();
        StringBuilder text = shown.getLineText();
        UnitType type = unitView.findType();
        int hitPoints = SelectionPanel.getHitPoints(unitView);
        int maximumHitPoints = SelectionPanel.getMaximumHitPoints(unitView);
        float lineHeight = font.getLineHeight() + SelectionPanel.LINE_GAP;
        float lineY = y;

        if (type != null) {
            text.setLength(0);
            text.append(shown.getNames().getName(type));
            TextCutUtils.cut(font, text, width);
            font.draw(canvas, text, x, lineY, theme.getColor(HudStyles.TEXT_COLOR));
            lineY += lineHeight;
        }

        if (count != NO_COUNT) {
            if (lineY + font.getLineHeight() <= bottom) {
                text.setLength(0);
                text.append(count);
                font.draw(canvas, text, x, lineY, theme.getColor(HudStyles.STAT_COLOR));
            }

            return;
        }

        if (maximumHitPoints > 0 && lineY + SelectionPanel.BAR_HEIGHT <= bottom) {
            statusBar.draw(canvas, x, lineY, width, SelectionPanel.BAR_HEIGHT, hitPoints, maximumHitPoints,
                           statusBar.findHitPointColor(hitPoints, maximumHitPoints), statusBar.getEmptyColor());
            lineY += SelectionPanel.BAR_HEIGHT + SelectionPanel.LINE_GAP;

            if (lineY + font.getLineHeight() <= bottom) {
                text.setLength(0);
                text.append(hitPoints).append('/').append(maximumHitPoints);
                font.draw(canvas, text, x, lineY, theme.getColor(HudStyles.STAT_COLOR));
                lineY += lineHeight;
            }
        }

        if (lineY + font.getLineHeight() <= bottom && shown.appendOrderText(unitView)) {
            TextCutUtils.cut(font, text, width);
            font.draw(canvas, text, x, lineY, theme.getColor(HudStyles.ACTIVITY_COLOR));
        }
    }

    /**
     * Lays the cells out for a number of units: cards in the fewest rows in which every unit gets a card whose portrait is at least the cell
     * size and whose texts get at least {@value #CARD_TEXT_WIDTH} logical units, else square cells of {@link #getCellSize}.
     *
     * @param count the number of units
     */
    private void layOutCells(int count) {
        SelectionPanel shown = this.panel;
        float size = this.getCellSize(count);
        float gap = this.getCellGap();
        float innerWidth = shown.getWidth() - 2 * SelectionPanel.PADDING;
        float innerHeight = shown.getHeight() - 2 * SelectionPanel.PADDING;

        this.cellSize    = size;
        this.cellWidth   = size;
        this.columnCount = this.getColumnCount(size);

        for (int rows = 1; rows <= count; rows++) {
            float height = (innerHeight - (rows - 1) * gap) / rows;

            if (height < size) {
                return;
            }

            int columns = (count + rows - 1) / rows;
            float width = Math.min((innerWidth - (columns - 1) * gap) / columns, height + SelectionPanel.PADDING + SelectionPanel.DETAILS_WIDTH);

            if (width - height - SelectionPanel.PADDING >= CARD_TEXT_WIDTH) {
                this.cellSize    = height;
                this.cellWidth   = width;
                this.columnCount = columns;

                return;
            }
        }
    }

    /**
     * Returns the side of a square cell for a number of units: the theme's slot size if the panel holds that many cells of it, else the largest
     * size at which it holds them, at least {@value #SMALLEST_CELL}.
     *
     * @param count the number of units
     * @return the side of a cell
     */
    private float getCellSize(int count) {
        float size = this.panel.getTheme().getSize(HudStyles.SLOT_SIZE);

        while (size > SMALLEST_CELL && this.getColumnCount(size) * this.getRowCount(size) < count) {
            size--;
        }

        return size;
    }

    private int getColumnCount(float size) {
        float gap = this.getCellGap();

        return Math.max((int) ((this.panel.getWidth() - 2 * SelectionPanel.PADDING + gap) / (size + gap)), 1);
    }

    private int getRowCount(float size) {
        float gap = this.getCellGap();

        return Math.max((int) ((this.panel.getHeight() - 2 * SelectionPanel.PADDING + gap) / (size + gap)), 1);
    }

    private float getCellGap() {
        return this.panel.getTheme().getSize(SelectionPanel.CELL_GAP);
    }
}
