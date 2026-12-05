package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.view.UnitView;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Shows the forces of a player in a {@link SelectionPanel} while nothing is selected: one cell or card of its {@link SelectionGrid} per unit
 * type the player owns, in the order of the type's first unit in the game, with the type's portrait and the number of the player's units of
 * it; the hovered square cell's tooltip names the type. A press on one selects the player's units of that type, up to the selection's
 * capacity.
 */
final class ForceOverview {
    private static final int OVERVIEW_TYPES = 16;

    private final @NotNull SelectionPanel panel;
    private final @NotNull SelectionGrid grid;

    private final @NotNull List<@NotNull Unit> firstUnits;
    private final @NotNull List<@NotNull Unit> selected;

    private int @NotNull [] counts;

    /**
     * Creates a {@link ForceOverview} instance.
     *
     * @param panel the panel the overview shows in
     * @param grid  the panel's grid, which lays the overview's cells out
     */
    ForceOverview(@NotNull SelectionPanel panel, @NotNull SelectionGrid grid) {
        this.panel = panel;
        this.grid  = grid;

        this.firstUnits = new ArrayList<>();
        this.selected   = new ArrayList<>();

        this.counts = new int[OVERVIEW_TYPES];
    }


    /**
     * Draws the overview of the player's forces, then the tooltip of a hovered square cell: the unit type's name and the number of the player's
     * units of it.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     */
    void draw(@NotNull Canvas canvas, @NotNull Theme theme) {
        SelectionPanel shown = this.panel;
        List<Unit> types = this.collect();

        if (types.isEmpty()) {
            return;
        }

        canvas.setClip((int) shown.getLeft(), (int) shown.getTop(), (int) shown.getWidth(), (int) shown.getHeight());
        this.grid.drawCells(canvas, theme, types, this.counts);
        canvas.setClip(0, 0, -1, -1);

        Unit hovered = shown.isHovered() ? this.grid.findCellAt(types, shown.getPointerX(), shown.getPointerY()) : null;
        UnitType type = hovered != null ? shown.getView().getUnitView(hovered).getType() : null;

        if (type == null || !this.grid.isSquare()) {
            return;
        }

        Tooltip tooltip = shown.getTooltip();
        StringBuilder text = shown.getLineText();

        tooltip.clear();
        tooltip.addLine(shown.getNames().getName(type), theme.getColor(HudStyles.TEXT_COLOR));
        text.setLength(0);
        text.append(this.counts[types.indexOf(hovered)]);
        tooltip.addLine(text, theme.getColor(HudStyles.STAT_COLOR));
        tooltip.draw(canvas, theme, shown.getPointerX(), shown.getTop());
    }

    /**
     * Selects the player's units of the unit type whose cell lies under a position, if any.
     *
     * @param x the column of the panel's layer
     * @param y the row of the panel's layer
     * @return {@code true} if a cell lay under the position, {@code false} otherwise
     */
    boolean selectAt(float x, float y) {
        Unit first = this.grid.findCellAt(this.collect(), x, y);

        if (first == null) {
            return false;
        }

        this.selectType(first);

        return true;
    }

    /**
     * Collects the overview of the player's forces: the first unit of each unit type the player owns, in the order of the game's units, and in
     * {@link #counts} the number of the player's units of each.
     *
     * @return the first unit of each type, a list the overview reuses; empty without player
     */
    private @NotNull List<@NotNull Unit> collect() {
        GameView view = this.panel.getView();
        Player player = this.panel.findOverviewPlayer();
        List<Unit> types = this.firstUnits;

        types.clear();

        if (player == null) {
            return types;
        }

        List<Unit> units = view.getUnits();

        for (int index = 0; index < units.size(); index++) {
            Unit unit = units.get(index);
            UnitView unitView = view.getUnitView(unit);
            UnitType type = unitView.getType();

            if (unitView.getOwner() != player || type == null) {
                continue;
            }

            int typeIndex = this.findType(type);

            if (typeIndex >= 0) {
                this.counts[typeIndex]++;
            } else {
                if (types.size() == this.counts.length) {
                    this.counts = Arrays.copyOf(this.counts, this.counts.length * 2);
                }

                this.counts[types.size()] = 1;
                types.add(unit);
            }
        }

        return types;
    }

    private int findType(@NotNull UnitType type) {
        GameView view = this.panel.getView();

        for (int index = 0; index < this.firstUnits.size(); index++) {
            if (view.getUnitView(this.firstUnits.get(index)).getType() == type) {
                return index;
            }
        }

        return -1;
    }

    /**
     * Selects the units of a unit's owner and type in the order of the game's units, up to the selection's capacity.
     */
    private void selectType(@NotNull Unit first) {
        GameView view = this.panel.getView();
        UnitView firstView = view.getUnitView(first);
        List<Unit> units = view.getUnits();
        List<Unit> chosen = this.selected;

        chosen.clear();

        for (int index = 0; index < units.size(); index++) {
            UnitView unitView = view.getUnitView(units.get(index));

            if (unitView.getOwner() == firstView.getOwner() && unitView.getType() == firstView.getType()) {
                chosen.add(units.get(index));
            }
        }

        this.panel.getSelection().select(chosen);
    }
}
