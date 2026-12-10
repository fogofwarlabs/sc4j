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
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.ui.*;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.IconCatalog;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.client.view.ContentNames;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.economy.TypeAmounts;
import org.fogofwarlabs.sc4j.engine.content.type.CapacityKind;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Shows command buttons in a HUD rectangle: the engine default {@link CommandDisplay}. The buttons are toolkit {@link Button}s in the theme's
 * {@link HudStyles#BUTTON} boxes, placed in the cells of a {@link GridLayout} by {@link CommandDisplay#findCells}; each shows its icon
 * ({@link CommandButton#findIcon}) or else its label. The hovered button shows a {@link Tooltip} with its label, the cost of its action and the
 * action's refusal or warning.
 * <p>
 * A left press on an enabled button or its {@link Hotkey} runs the button's action through the {@link CommandIssuer}, queued while Shift is held.
 * The pending targeted action's button is drawn latched; a disabled button, a refused action's button and every button while nothing is selected
 * are drawn unavailable.
 */
public final class CommandCard extends Container implements CommandDisplay {
    private static final float PADDING = 6;
    private static final float BUTTON_GAP = 4;

    /**
     * Places each button's widget in its cell of the card's grid; a widget without a cell gets no room.
     */
    private final class CellLayout implements Layout {
        /**
         * Sets the bounds of the card's buttons to their cells.
         *
         * @param container the card
         */
        @Override
        public void arrange(@NotNull Container container) {
            List<Widget> children = container.getChildren();
            GridLayout shown = CommandCard.this.grid;
            int[] placed = CommandCard.this.cells;

            for (int index = 0; index < children.size(); index++) {
                Widget child = children.get(index);
                int cell = index < placed.length ? placed[index] : -1;

                if (cell < 0 || cell >= shown.getCellCount()) {
                    child.setBounds(0, 0, 0, 0);

                    continue;
                }

                shown.place(container, child, cell % shown.getColumns(), cell / shown.getColumns());
            }
        }
    }

    private final @NotNull CommandIssuer issuer;
    private final @NotNull ContentNames names;
    private final @NotNull HudTexts texts;

    private final @NotNull List<@NotNull CommandButton> buttons;

    private final @NotNull StringBuilder costText;
    private final @NotNull Tooltip tooltip;

    private @NotNull GridLayout grid;
    private int @NotNull [] cells;

    /**
     * Creates a {@link CommandCard} instance without buttons.
     *
     * @param issuer  the issuer the buttons run their actions through
     * @param font    the font of the tooltip
     * @param names   the shown names of the content, for the costs and the refusals
     * @param texts   the engine texts of the run's locale, for the costs and the refusals
     * @param columns the number of button columns
     * @param rows    the number of button rows
     * @throws IllegalArgumentException if a count is not positive
     */
    public CommandCard(@NotNull CommandIssuer issuer, @NotNull Font font, @NotNull ContentNames names, @NotNull HudTexts texts,
                       int columns, int rows) {
        this.issuer = issuer;
        this.names  = names;
        this.texts  = texts;

        this.buttons = new ArrayList<>();

        this.costText = new StringBuilder();
        this.tooltip  = new Tooltip(font);

        this.grid  = new GridLayout(columns, rows, PADDING, BUTTON_GAP);
        this.cells = new int[0];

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
     * Replaces the hotkey bindings of the replaced buttons with those of the enabled new buttons in the issuer's key bindings.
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
        UiLayer layer = this.getLayer();

        for (CommandButton replaced : this.buttons) {
            Hotkey hotkey = replaced.getHotkey();
            KeyBinding<CommandAction> binding = hotkey != null ? bindings.find(hotkey) : null;

            if (hotkey != null && binding != null && binding.getAction() == replaced.getAction()) {
                bindings.unbind(hotkey);
            }
        }

        this.buttons.clear();
        this.buttons.addAll(buttons);
        this.removeAll();

        this.cells = placed;

        for (CommandButton button : buttons) {
            Hotkey hotkey = button.getHotkey();
            Button widget = new Button(button.getLabel());

            if (hotkey != null && button.isEnabled()) {
                bindings.bind(hotkey, button.getAction(), false);
            }

            widget.setStyleKey(HudStyles.BUTTON);
            widget.setPressActivated(true);
            this.add(widget);
        }

        if (layer != null) {
            this.bindButtons(layer);
        }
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

        GridLayout resized = new GridLayout(columns, rows, PADDING, BUTTON_GAP);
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
     * Draws the widget itself: the card's box, and brings each button's state up to date (icon, latched while its targeted action waits,
     * unavailable while disabled, refused or while nothing is selected); the buttons draw over it.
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

        theme.get(HudStyles.COMMAND_CARD).draw(canvas, x, y, this.getWidth(), this.getHeight());

        for (int index = 0; index < widgets.size(); index++) {
            Button widget = (Button) widgets.get(index);
            CommandButton button = this.buttons.get(index);
            CommandAction action = button.getAction();

            widget.setIcon(button.findIcon(icons));
            widget.setLatched(this.issuer.getPendingAction() == action);
            widget.setAvailable(selected && button.isEnabled() && action.findRefusal(this.issuer) == null);
        }
    }

    /**
     * Draws the tooltip of the hovered button over the card's top edge, its left side at the button's left side: the label, the action's cost
     * if it has one, and the refusal if the action is refused, else the warning if its result will wait.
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
            ActionVerdict refusal = selected ? button.getAction().findRefusal(this.issuer) : null;
            ActionVerdict warning = refusal == null && selected ? button.getAction().findWarning(this.issuer) : null;
            Tooltip shown = this.tooltip;

            shown.clear();
            shown.addLine(button.getLabel(), theme.getColor(HudStyles.TEXT_COLOR));
            shown.addLine(this.writeCost(button.getAction()), theme.getColor(HudStyles.COST_COLOR));

            if (refusal != null) {
                shown.addLine(this.texts.describe(refusal, this.names), theme.getColor(HudStyles.REFUSAL_COLOR));
            } else if (warning != null) {
                shown.addLine(this.texts.describe(warning, this.names), theme.getColor(HudStyles.WARNING_COLOR));
            }

            shown.draw(canvas, theme, x + widget.getX(), y);
        }
    }

    /**
     * Called after the widget joined a layer: binds the activation of the buttons through the layer's controller.
     *
     * @param layer the layer the widget joined
     */
    @Override
    protected void onAttached(@NotNull UiLayer layer) {
        this.bindButtons(layer);
    }

    /**
     * Binds the activation of the buttons through the controller of the card's layer.
     *
     * @param layer the card's layer
     */
    private void bindButtons(@NotNull UiLayer layer) {
        for (Widget widget : this.getChildren()) {
            layer.getController().bind(widget).onActivated(this::runButton);
        }
    }

    /**
     * Runs the action of an activated button through the issuer, queued while Shift is held.
     *
     * @param widget the activated button
     */
    private void runButton(@NotNull Widget widget) {
        int index = this.getChildren().indexOf(widget);
        UiLayer layer = this.getLayer();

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
}
