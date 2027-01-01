package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.client.command.CommandAction;
import org.fogofwarlabs.sc4j.engine.client.command.CommandIssuer;
import org.fogofwarlabs.sc4j.engine.client.input.Hotkey;
import org.fogofwarlabs.sc4j.engine.client.input.KeyBinding;
import org.fogofwarlabs.sc4j.engine.client.input.KeyBindingTable;
import org.fogofwarlabs.sc4j.engine.client.input.KeyModifier;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.PictureRenderer;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.text.StyledText;
import org.fogofwarlabs.sc4j.engine.client.ui.*;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.IconCatalog;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.StyleKey;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.client.view.ContentNames;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.economy.TypeAmounts;
import org.fogofwarlabs.sc4j.engine.content.type.CapacityKind;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Shows command buttons in a HUD rectangle: the engine default {@link CommandDisplay}. The buttons are toolkit {@link Button}s in the theme's
 * {@link HudStyles#BUTTON} boxes, placed in the cells of a {@link GridLayout} by {@link CommandDisplay#findCells}; each shows its icon
 * ({@link CommandButton#findIcon}) in the team colour of the issuer's player or else its label. The hovered button shows a {@link Tooltip} with
 * its label, the cost of its action, its description ({@link CommandButton#findDescription}) and the action's refusal or warning.
 * <p>
 * A left press on an enabled button or its {@link Hotkey} runs the button's action through the {@link CommandIssuer}, queued while Shift is held.
 * The pending targeted action's button is drawn latched; a disabled button, a refused action's button and every button while nothing is selected
 * are drawn unavailable.
 * <p>
 * The card holds its open {@link CommandPage} ({@link #openPage}); it starts on {@link CommandPage#ROOT}.
 */
public final class CommandCard extends Container implements CommandDisplay {
    /**
     * The distance of the buttons from the card's edges.
     */
    public static final @NotNull StyleKey<Float> PADDING = StyleKey.of("hud-command-card-padding", 6f);
    /**
     * The distance between two buttons.
     */
    public static final @NotNull StyleKey<Float> BUTTON_GAP = StyleKey.of("hud-command-card-button-gap", 4f);

    private static final int NO_CELL = -1;

    /**
     * Places each button's widget in its cell of the card's grid; a widget without a cell gets no room.
     */
    private final class CellLayout implements Layout {
        /**
         * Sets the bounds of the card's buttons to their cells, with the theme's padding and gap.
         *
         * @param container the card
         */
        @Override
        public void arrange(@NotNull Container container) {
            List<Widget> children = container.getChildren();
            GridLayout shown = CommandCard.this.createGrid(CommandCard.this.grid.getColumns(), CommandCard.this.grid.getRows());
            int[] placed = CommandCard.this.cells;

            CommandCard.this.grid = shown;

            for (int index = 0; index < children.size(); index++) {
                Widget child = children.get(index);
                int cell = index < placed.length ? placed[index] : NO_CELL;

                if (cell < 0 || cell >= shown.getCellCount()) {
                    child.setBounds(0, 0, 0, 0);

                    continue;
                }

                shown.place(container, child, cell % shown.getColumns(), cell / shown.getColumns());
            }
        }
    }

    private static boolean contains(int @NotNull [] cells, int cell) {
        for (int current : cells) {
            if (current == cell) {
                return true;
            }
        }

        return false;
    }


    private final @NotNull GameView view;
    private final @NotNull CommandIssuer issuer;
    private final @NotNull ContentNames names;
    private final @NotNull HudTexts texts;

    private final @NotNull List<@NotNull CommandButton> buttons;

    private final @NotNull StringBuilder costText;
    private final @NotNull Tooltip tooltip;

    private @NotNull GridLayout grid;
    private int @NotNull [] cells;

    private @NotNull CommandPage page;

    /**
     * Creates a {@link CommandCard} instance without buttons.
     *
     * @param view    the game view, for the team colour of the icons
     * @param issuer  the issuer the buttons run their actions through
     * @param font    the font of the tooltip
     * @param names   the shown names of the content, for the costs and the refusals
     * @param texts   the engine texts of the run's locale, for the costs and the refusals
     * @param columns the number of button columns
     * @param rows    the number of button rows
     * @throws IllegalArgumentException if a count is not positive
     */
    public CommandCard(@NotNull GameView view, @NotNull CommandIssuer issuer, @NotNull Font font, @NotNull ContentNames names,
                       @NotNull HudTexts texts, int columns, int rows) {
        this.view   = view;
        this.issuer = issuer;
        this.names  = names;
        this.texts  = texts;

        this.buttons = new ArrayList<>();

        this.costText = new StringBuilder();
        this.tooltip  = new Tooltip(font);

        this.grid  = this.createGrid(columns, rows);
        this.cells = new int[0];

        this.page = CommandPage.ROOT;

        this.setLayout(new CellLayout());
    }

    /**
     * @return the widget that shows the part in the HUD layer: the card itself
     */
    @Override
    public @NotNull Widget getWidget() {
        return this;
    }

    /**
     * @return a copy of the shown buttons in the order they were set
     */
    @Override
    public @NotNull List<@NotNull CommandButton> getButtons() {
        return List.copyOf(this.buttons);
    }

    /**
     * Sets the shown buttons: a button that names its cell shows there, the others take the free cells row by row
     * ({@link CommandDisplay#findCells}).
     * <p>
     * Replaces the hotkey bindings of the replaced buttons with those of the enabled new buttons in the issuer's key bindings. The hover stays on
     * the cell it is on while a new button shows there.
     *
     * @param buttons the buttons; the ones without a cell in the order they take the free cells
     * @throws IllegalArgumentException if the buttons do not fit the grid ({@link CommandDisplay#findCells} returns {@code null})
     */
    @Override
    public void setButtons(@NotNull List<@NotNull CommandButton> buttons) {
        int[] placed = CommandDisplay.findCells(buttons, this.grid.getColumns(), this.grid.getRows());

        if (placed == null) {
            throw Exceptions.newIllegalArgumentException("{0} buttons do not fit the cells of a {1}x{2} command card",
                                                         buttons.size(), this.grid.getColumns(), this.grid.getRows());
        }

        KeyBindingTable<CommandAction> bindings = this.issuer.getBindings();
        UiLayer layer = this.findLayer();
        int hoveredCell = this.findHoveredCell();
        Button kept = null;

        for (CommandButton replaced : this.buttons) {
            Hotkey hotkey = replaced.findHotkey();
            KeyBinding<CommandAction> binding = hotkey != null ? bindings.find(hotkey) : null;

            if (hotkey != null && binding != null && binding.getAction() == replaced.getAction()) {
                bindings.unbind(hotkey);
            }
        }

        for (Widget child : List.copyOf(this.getChildren())) {
            if (child.isHovered() && contains(placed, hoveredCell)) {
                kept = (Button) child;
            } else {
                this.remove(child);
            }
        }

        this.buttons.clear();
        this.buttons.addAll(buttons);

        this.cells = placed;

        for (int index = 0; index < placed.length; index++) {
            CommandButton button = buttons.get(index);
            Hotkey hotkey = button.findHotkey();

            if (hotkey != null && button.isEnabled()) {
                bindings.bind(hotkey, button.getAction(), false);
            }

            if (kept != null && placed[index] == hoveredCell) {
                kept.setText(button.getLabel());

                continue;
            }

            Button widget = new Button(button.getLabel());

            widget.setStyleKey(HudStyles.BUTTON);
            widget.setPressActivated(true);
            this.add(index, widget);

            if (layer != null) {
                this.bindButton(layer, widget);
            }
        }

        this.arrange();
    }

    /**
     * @return the number of button cells: the grid's columns times its rows
     */
    @Override
    public int getCellCount() {
        return this.grid.getCellCount();
    }

    /**
     * Sets the grid of the buttons, for example from the HUD layout: the buttons keep their cells in the new grid, or are all dropped if they do
     * not all fit it.
     *
     * @param columns the number of button columns
     * @param rows    the number of button rows
     * @throws IllegalArgumentException if a count is not positive
     */
    @Override
    public void setGrid(int columns, int rows) {
        if (columns == this.grid.getColumns() && rows == this.grid.getRows()) {
            return;
        }

        GridLayout resized = this.createGrid(columns, rows);
        int[] placed = CommandDisplay.findCells(this.buttons, columns, rows);

        this.grid = resized;

        if (placed != null) {
            this.cells = placed;
            this.arrange();
        } else {
            this.setButtons(List.of());
        }
    }

    /**
     * Returns the open page.
     *
     * @return the open page, {@link CommandPage#ROOT} while no other page is open
     */
    @Override
    public @NotNull CommandPage getPage() {
        return this.page;
    }

    /**
     * Opens a page in place of the open one; {@link CommandPage#ROOT} closes the open page.
     *
     * @param page the page
     */
    @Override
    public void openPage(@NotNull CommandPage page) {
        this.page = page;
    }

    /**
     * @return {@code true} always: every press on the card belongs to the HUD
     */
    @Override
    public boolean isSolid() {
        return true;
    }


    /**
     * Finds the button under a position of the layer.
     *
     * @param x the x relative to the layer
     * @param y the y relative to the layer
     * @return the button, or {@code null} if the position shows no button
     */
    public @Nullable CommandButton findButtonAt(float x, float y) {
        List<Widget> widgets = this.getChildren();

        for (int index = 0; index < widgets.size(); index++) {
            if (widgets.get(index).isAt(x, y)) {
                return this.buttons.get(index);
            }
        }

        return null;
    }

    /**
     * Finds the cell of the hovered button.
     *
     * @return the cell, or {@link #NO_CELL} while no button is hovered
     */
    private int findHoveredCell() {
        List<Widget> widgets = this.getChildren();

        for (int index = 0; index < widgets.size(); index++) {
            if (widgets.get(index).isHovered()) {
                return this.cells[index];
            }
        }

        return NO_CELL;
    }

    /**
     * Draws the widget itself: the card's box, and brings each button's state up to date (icon in the team colour of the issuer's player,
     * latched while its targeted action waits, unavailable while disabled, refused or while nothing is selected); the buttons draw over it.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param x      the widget's left edge on the canvas
     * @param y      the widget's top edge on the canvas
     */
    @Override
    protected void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
        List<Widget> widgets = this.getChildren();
        boolean selected = !this.issuer.getSelection().isEmpty();
        IconCatalog icons = theme.get(HudStyles.ICONS);
        Player player = this.issuer.findPlayer();
        int teamColor = player != null ? this.view.getPlayerView(player).getColor() : PictureRenderer.NO_TEAM_COLOR;

        theme.get(HudStyles.COMMAND_CARD).draw(canvas, x, y, this.getWidth(), this.getHeight());

        for (int index = 0; index < widgets.size(); index++) {
            Button widget = (Button) widgets.get(index);
            CommandButton button = this.buttons.get(index);
            CommandAction action = button.getAction();

            widget.setIcon(button.findIcon(icons));
            widget.setIconTeamColor(teamColor);
            widget.setLatched(this.issuer.findPendingAction() == action);
            widget.setAvailable(selected && button.isEnabled() && action.findRefusal(this.issuer) == null);
        }
    }

    /**
     * Draws the tooltip of the hovered button next to the card, its left side at the button's left side: the label, the action's cost if it has one,
     * the button's description if it has one, and the refusal if the action is refused, else the warning if its result will wait.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param x      the widget's left edge on the canvas
     * @param y      the widget's top edge on the canvas
     */
    @Override
    protected void drawOverlay(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
        List<Widget> widgets = this.getChildren();
        boolean selected = !this.issuer.getSelection().isEmpty();

        for (int index = 0; index < widgets.size(); index++) {
            Widget widget = widgets.get(index);

            if (!widget.isHovered()) {
                continue;
            }

            CommandButton button = this.buttons.get(index);
            StyledText description = button.findDescription();
            ActionVerdict refusal = selected ? button.getAction().findRefusal(this.issuer) : null;
            ActionVerdict warning = refusal == null && selected ? button.getAction().findWarning(this.issuer) : null;
            Tooltip shown = this.tooltip;

            shown.clear();
            shown.addLine(button.getLabel(), theme.getColor(HudStyles.TEXT_COLOR));
            shown.addLine(this.writeCost(button.getAction()), theme.getColor(HudStyles.COST_COLOR));

            if (description != null) {
                shown.addLine(description, theme.getColor(HudStyles.STAT_COLOR));
            }

            if (refusal != null) {
                shown.addLine(this.texts.describe(refusal, this.names), theme.getColor(HudStyles.REFUSAL_COLOR));
            } else if (warning != null) {
                shown.addLine(this.texts.describe(warning, this.names), theme.getColor(HudStyles.WARNING_COLOR));
            }

            shown.draw(canvas, theme, x + widget.getX(), y, y + this.getHeight());
        }
    }

    /**
     * Called after the widget joined a layer: binds the activation of the buttons through the layer's controller.
     *
     * @param layer the layer the widget joined
     */
    @Override
    protected void onAttached(@NotNull UiLayer layer) {
        for (Widget widget : this.getChildren()) {
            this.bindButton(layer, widget);
        }
    }

    /**
     * Binds the activation of a button through the controller of the card's layer.
     *
     * @param layer  the card's layer
     * @param widget the button
     */
    private void bindButton(@NotNull UiLayer layer, @NotNull Widget widget) {
        layer.getController().bind(widget).onActivated(this::runButton);
    }

    /**
     * Runs the action of an activated button through the issuer, queued while Shift is held.
     *
     * @param widget the activated button
     */
    private void runButton(@NotNull Widget widget) {
        int index = this.getChildren().indexOf(widget);
        UiLayer layer = this.findLayer();

        if (index < 0 || layer == null || !this.buttons.get(index).isEnabled()) {
            return;
        }

        this.issuer.run(this.buttons.get(index).getAction(), (layer.getModifiers() & KeyModifier.SHIFT.getMask()) != 0);
    }

    /**
     * Writes the cost of an action, for example {@code 150 Gold, 2 Supply}, into the cost text; an action without cost writes nothing.
     *
     * @param action the action
     * @return the cost text
     */
    private @NotNull StringBuilder writeCost(@NotNull CommandAction action) {
        ResourceCost cost = action.getCost();
        TypeAmounts<CapacityKind> capacityCost = action.getCapacityCost();
        StringBuilder text = this.costText;
        String separator = this.texts.get(HudText.COST_SEPARATOR);

        text.setLength(0);

        for (int index = 0; index < cost.getCount(); index++) {
            if (!text.isEmpty()) {
                text.append(separator);
            }

            text.append(this.texts.format(HudText.COST, cost.getAmount(index), this.names.getName(cost.getKind(index))));
        }

        for (int index = 0; index < capacityCost.getCount(); index++) {
            if (!text.isEmpty()) {
                text.append(separator);
            }

            text.append(this.texts.format(HudText.COST, capacityCost.getAmount(index), this.names.getName(capacityCost.getType(index))));
        }

        return text;
    }

    /**
     * Creates a grid of buttons with the theme's padding and gap.
     *
     * @param columns the number of button columns
     * @param rows    the number of button rows
     * @return the grid
     * @throws IllegalArgumentException if a count is not positive
     */
    private @NotNull GridLayout createGrid(int columns, int rows) {
        Theme theme = this.getTheme();

        return new GridLayout(columns, rows, theme.getSize(PADDING), theme.getSize(BUTTON_GAP));
    }
}
