package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.command.EditableSelection;
import org.fogofwarlabs.sc4j.engine.client.input.KeyModifier;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.PictureRenderer;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.text.TextCutUtils;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.*;
import org.fogofwarlabs.sc4j.engine.client.view.*;
import org.fogofwarlabs.sc4j.engine.client.world.layer.StatusBar;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Shows the selected units in a HUD rectangle: the engine default selection display ({@link SelectionDisplay}). One selected unit shows its details
 * ({@link UnitDetails}): its type name, portrait and, from the facets of its view, its hit points, damage layers, armour, weapon damage with the
 * unit's kill count ({@link UnitFacets#COMBAT}), the progress of its construction or research ({@link UnitFacets#CONSTRUCTION},
 * {@link UnitFacets#RESEARCH}), and what it does: its current order's text from the {@link OrderTexts} ({@link #setOrderTexts}), with the type name
 * of the order's target unit when the text names it, and the resources it carries ({@code Carrying 8 Gold}) or, for a resource container, holds
 * ({@code 1500 Gold}, {@link UnitFacets#RESOURCES}). Several show grouped by unit type in the cells or cards of a grid ({@link SelectionGrid}): the
 * types in the order of their first selected unit and each type's units in selection order; a card shows its unit type's name, its hit point bar, its
 * hit points and its current order, each text cut at the card's edge ({@link TextCutUtils}); a cell shows the unit's portrait in its owner's team
 * colour and its hit point bar, and the hovered cell shows a {@link Tooltip} over the panel's top edge with its unit type's name and hit points. Hit
 * point bars take the colour of their share ({@link StatusBar#findHitPointColor}). A left press on a cell or card selects that unit alone, with Shift
 * held it removes the unit from the selection.
 * <p>
 * With nothing selected the panel shows the forces of its player ({@link #setOverviewPlayer}, by default the local player) through its
 * {@link ForceOverview}: one cell or card per unit type the player owns with the number of the player's units of it; a left press on one selects
 * the player's units of that type, up to the selection's capacity.
 * <p>
 * Its look is the theme's {@link #SKIN}; the plain skin draws what this description says, the engine texts in the run's locale
 * ({@link HudTexts}). The plain skin draws in the theme's {@link HudStyles#SELECTION_PANEL} box, the cells as the theme's
 * {@link HudStyles#SELECTION_SLOT} slots (team colour squares without a slot box), portraits from the theme's icon catalog
 * ({@link HudStyles#ICONS}, {@link HudIcons#PORTRAIT}) and texts in the theme's {@link HudStyles#TEXT_COLOR}, {@link HudStyles#STAT_COLOR} and
 * {@link HudStyles#ACTIVITY_COLOR}, progress in its {@link HudStyles#PROGRESS_COLOR}. Positions are positions of its layer, which for the HUD is
 * the screen. Everything is cut at the panel's edge.
 */
public final class SelectionPanel extends Widget implements SelectionDisplay {
    /**
     * The skin of the selection panel: what it draws for the selection (portraits, stats, cards and cells) and for the overview.
     */
    public static final @NotNull StyleKey<WidgetSkin<SelectionPanel>> SKIN = StyleKey.of("hud-selection-panel-skin", SelectionPanel::drawPlain);

    /**
     * The distance of the content from the panel's edges, and between a portrait and its texts, in logical units.
     */
    static final float PADDING = 6;
    /**
     * The distance of a portrait from its slot's edges in logical units.
     */
    static final float PORTRAIT_INSET = 2;
    /**
     * The height of a hit point, damage layer or progress bar in logical units.
     */
    static final float BAR_HEIGHT = 6;
    /**
     * The gap below a line of text or a bar in logical units.
     */
    static final float LINE_GAP = 2;
    /**
     * The largest width of the texts and bars of one unit in logical units, however wide the panel is.
     */
    static final float DETAILS_WIDTH = 240;

    private static final int CELL_ALPHA = 0xC0;

    /**
     * Draws a selection panel in the engine's plain look.
     */
    private static void drawPlain(@NotNull Canvas canvas, @NotNull Theme theme, @NotNull SelectionPanel panel, float x, float y) {
        panel.drawContent(canvas, theme, x, y);
    }

    static int getHitPoints(@NotNull UnitView unitView) {
        CombatView combat = unitView.find(UnitFacets.COMBAT);

        return combat != null ? combat.getHitPoints() : 0;
    }

    static int getMaximumHitPoints(@NotNull UnitView unitView) {
        CombatView combat = unitView.find(UnitFacets.COMBAT);

        return combat != null ? combat.getMaximumHitPoints() : 0;
    }


    private final @NotNull GameView view;
    private final @NotNull EditableSelection selection;
    private final @NotNull Font font;
    private final @NotNull ContentNames names;

    private final @NotNull StringBuilder text;
    private final @NotNull Tooltip tooltip;

    private final @NotNull SelectionGrid grid;
    private final @NotNull UnitDetails details;
    private final @NotNull ForceOverview overview;

    private @Nullable OrderTexts orderTexts;
    private @Nullable Player overviewPlayer;

    private @NotNull StatusBar statusBar;

    private float pointerX;
    private float pointerY;

    /**
     * Creates a {@link SelectionPanel} instance without order texts.
     *
     * @param view      the game view
     * @param selection the local player's selection, which a press on a unit asks for changes
     * @param font      the font of the texts
     * @param names     the shown names of the content
     * @param texts     the engine texts of the run's locale
     */
    public SelectionPanel(@NotNull GameView view, @NotNull EditableSelection selection, @NotNull Font font, @NotNull ContentNames names,
                          @NotNull HudTexts texts) {
        this.view      = view;
        this.selection = selection;
        this.font      = font;
        this.names     = names;

        this.text    = new StringBuilder();
        this.tooltip = new Tooltip(font);

        this.grid     = new SelectionGrid(this);
        this.details  = new UnitDetails(this, texts);
        this.overview = new ForceOverview(this, this.grid);

        this.orderTexts     = null;
        this.overviewPlayer = null;

        this.statusBar = StatusBar.DEFAULT;

        this.pointerX = -1;
        this.pointerY = -1;
    }

    /**
     * @return the widget that shows the part in the HUD layer: the panel itself
     */
    @Override
    public @NotNull Widget getWidget() {
        return this;
    }

    /**
     * @return the game view the panel shows
     */
    public @NotNull GameView getView() {
        return this.view;
    }

    /**
     * @return the local player's selection the panel shows
     */
    public @NotNull EditableSelection getSelection() {
        return this.selection;
    }

    /**
     * @return the texts of the current orders, or {@code null} if the panel shows no order
     */
    @Override
    public @Nullable OrderTexts getOrderTexts() {
        return this.orderTexts;
    }

    /**
     * Sets the texts of the current order of one selected unit.
     *
     * @param orderTexts the order texts, or {@code null} to show no order
     */
    @Override
    public void setOrderTexts(@Nullable OrderTexts orderTexts) {
        this.orderTexts = orderTexts;
    }

    /**
     * @return the player whose forces the panel shows while nothing is selected, or {@code null} for the local player
     */
    @Override
    public @Nullable Player getOverviewPlayer() {
        return this.overviewPlayer;
    }

    /**
     * Sets the player whose forces the panel shows while nothing is selected, for example the viewed player of a replay.
     *
     * @param player the player, or {@code null} for the local player
     */
    @Override
    public void setOverviewPlayer(@Nullable Player player) {
        this.overviewPlayer = player;
    }

    /**
     * @return {@code true} always: every press on the panel belongs to the HUD
     */
    @Override
    public boolean isSolid() {
        return true;
    }

    /**
     * @return {@code true} always: a left press selects
     */
    @Override
    public boolean isPressable() {
        return true;
    }

    @NotNull Font getFont() {
        return this.font;
    }

    @NotNull ContentNames getNames() {
        return this.names;
    }

    /**
     * @return the text the panel's parts write a line into before they draw it, shared so that drawing allocates nothing
     */
    @NotNull StringBuilder getLineText() {
        return this.text;
    }

    @NotNull Tooltip getTooltip() {
        return this.tooltip;
    }

    /**
     * @return the look of the bars, from the theme of the last draw
     */
    @NotNull StatusBar getStatusBar() {
        return this.statusBar;
    }

    /**
     * @return the column of the layer the pointer last moved to over the panel
     */
    float getPointerX() {
        return this.pointerX;
    }

    /**
     * @return the row of the layer the pointer last moved to over the panel
     */
    float getPointerY() {
        return this.pointerY;
    }

    /**
     * @return the player whose forces the overview shows: the overview player, else the local player, or {@code null} for none
     */
    @Nullable Player findOverviewPlayer() {
        return this.overviewPlayer != null ? this.overviewPlayer : this.view.getLocalPlayer();
    }


    /**
     * Returns the selected unit of the cell under a framebuffer position.
     *
     * @param pointerX the framebuffer column
     * @param pointerY the framebuffer row
     * @return the unit, or {@code null} if the position shows no cell or card (or one unit is selected)
     */
    public @Nullable Unit findUnitAt(float pointerX, float pointerY) {
        List<Unit> units = this.grid.arrangeCells();

        return units.size() > 1 ? this.grid.findCellAt(units, pointerX, pointerY) : null;
    }

    /**
     * Draws the widget itself through the theme's {@link #SKIN}.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param x      the widget's left edge on the canvas
     * @param y      the widget's top edge on the canvas
     */
    @Override
    protected void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
        theme.get(SKIN).draw(canvas, theme, this, x, y);
    }

    /**
     * Draws the slot of a unit: the theme's slot, or without one a square in the owner's team colour, and over it the unit type's portrait in
     * the owner's team colour when the icon catalog has one.
     */
    void drawSlot(@NotNull Canvas canvas, @NotNull Theme theme, @NotNull UnitView unitView, float x, float y, float size) {
        BoxStyle slot = theme.find(HudStyles.SELECTION_SLOT);
        Player owner = unitView.getOwner();
        UnitType type = unitView.getType();
        Icon portrait = type != null ? theme.get(HudStyles.ICONS).find(HudIcons.PORTRAIT, type) : null;
        int teamColor = owner != null ? this.view.getPlayerView(owner).getColor() : PictureRenderer.NO_TEAM_COLOR;

        if (slot != null) {
            slot.draw(canvas, x, y, size, size);
        } else if (owner != null) {
            canvas.fillRectangle(x, y, size, size, teamColor << Byte.SIZE | CELL_ALPHA);
        }

        if (portrait != null) {
            portrait.draw(canvas, x + PORTRAIT_INSET, y + PORTRAIT_INSET, size - 2 * PORTRAIT_INSET, size - 2 * PORTRAIT_INSET,
                          teamColor, PictureRenderer.OPAQUE_WHITE);
        }
    }

    /**
     * Puts the text of a unit's current order into the panel's text ({@link #getLineText}): the order's text from the {@link OrderTexts}, followed by
     * the type name of the order's target unit when the text names it.
     *
     * @param unitView the unit's view
     * @return {@code true} if the unit's order has a text, {@code false} otherwise (the panel's text is then unchanged)
     */
    boolean appendOrderText(@NotNull UnitView unitView) {
        OrderTexts texts = this.orderTexts;
        OrderType orderType = unitView.getOrderType();
        String orderText = texts != null ? texts.findText(orderType) : null;

        if (texts == null || orderType == null || orderText == null) {
            return false;
        }

        Unit target = unitView.getOrderTarget();
        UnitType targetType = target != null && texts.isTargetNamed(orderType) ? this.view.getUnitView(target).getType() : null;

        this.text.setLength(0);
        this.text.append(orderText);

        if (targetType != null) {
            this.text.append(' ').append(this.names.getName(targetType));
        }

        return true;
    }

    /**
     * Draws the plain look: the background and the one unit's details, the cards or the cells (the overview of the player's forces while nothing
     * is selected), then the tooltip of the hovered cell.
     */
    private void drawContent(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
        List<Unit> units = this.selection.getUnits();

        this.statusBar = theme.get(HudStyles.STATUS_BAR);

        theme.get(HudStyles.SELECTION_PANEL).draw(canvas, x, y, this.getWidth(), this.getHeight());

        if (units.isEmpty()) {
            this.overview.draw(canvas, theme);

            return;
        }

        canvas.setClip((int) this.getLeft(), (int) this.getTop(), (int) this.getWidth(), (int) this.getHeight());

        if (units.size() == 1) {
            this.details.draw(canvas, theme, this.view.getUnitView(units.getFirst()));
        } else {
            this.grid.drawCells(canvas, theme, this.grid.arrangeCells(), null);
        }

        canvas.setClip(0, 0, -1, -1);

        Unit hovered = this.isHovered() ? this.findUnitAt(this.pointerX, this.pointerY) : null;

        if (hovered != null && this.grid.isSquare()) {
            this.grid.drawTooltip(canvas, theme, this.view.getUnitView(hovered));
        }
    }

    /**
     * Called when the pointer moves over the widget: remembers the pointer for the hovered cell.
     *
     * @param x the x relative to the widget
     * @param y the y relative to the widget
     */
    @Override
    protected void onPointerMoved(float x, float y) {
        this.pointerX = x + this.getLeft();
        this.pointerY = y + this.getTop();
    }

    /**
     * Called when a left press goes to the widget: a press on a cell or card selects its unit alone, or removes it with Shift held; while
     * nothing is selected a press on a unit type of the overview selects the player's units of it.
     *
     * @param x the x relative to the widget
     * @param y the y relative to the widget
     * @return {@code false} always: the press activates nothing
     */
    @Override
    protected boolean onPressed(float x, float y) {
        UiLayer layer = this.getLayer();
        float pressX = x + this.getLeft();
        float pressY = y + this.getTop();
        boolean shift = layer != null && (layer.getModifiers() & KeyModifier.SHIFT.getMask()) != 0;

        if (this.selection.isEmpty() && this.overview.selectAt(pressX, pressY)) {
            return false;
        }

        Unit unit = this.findUnitAt(pressX, pressY);

        if (unit == null) {
            return false;
        }

        if (shift) {
            this.selection.remove(unit);
        } else {
            this.selection.select(unit);
        }

        return false;
    }

    /**
     * Called when the press of the widget is released, on the widget or elsewhere: the press selected already.
     *
     * @param x      the x relative to the widget
     * @param y      the y relative to the widget
     * @param inside {@code true} if the release lies on the widget (a press there would go to it), {@code false} if it lies elsewhere
     * @return {@code false} always
     */
    @Override
    protected boolean onReleased(float x, float y, boolean inside) {
        return false;
    }
}
