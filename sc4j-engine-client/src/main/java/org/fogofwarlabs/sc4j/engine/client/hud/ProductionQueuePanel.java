package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.client.command.CancelAction;
import org.fogofwarlabs.sc4j.engine.client.command.CommandIssuer;
import org.fogofwarlabs.sc4j.engine.client.command.Selection;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.PictureRenderer;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.ui.*;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Icon;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.IconCatalog;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.StyleKey;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.client.view.*;
import org.fogofwarlabs.sc4j.engine.client.world.layer.StatusBar;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.TechType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.UpgradeType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.QueueEntry;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Shows what the one selected unit makes in a HUD rectangle: the engine default {@link QueueDisplay}. It is visible while one unit of the local
 * player, or any unit in a replay, is selected that stands under construction, researches or has production queue entries ({@link UnitFacets}).
 * Positions are positions of its layer.
 * <p>
 * The slots are toolkit {@link Button}s in the theme's {@link HudStyles#BUTTON} boxes, in as many rows as give the largest square slots, over a
 * progress bar: a construction shows one slot with the unit's own type, a research one slot with the researched type and a queue the slots of its
 * capacity. A slot shows the theme's icon of its type, else a unit type's portrait in the owner's team colour, else the type's name. A waiting
 * front entry ({@link ProductionView#getWaitingVerdict}) shows unavailable over a {@link HudStyles#WAITING_BAR_COLOR} bar. The hovered filled
 * slot shows a {@link Tooltip} with its type's name and the wait's refusal. A left press on a filled slot cancels it through the
 * {@link CancelAction} ({@link #setCancelAction}). The panel draws no box of its own.
 */
public final class ProductionQueuePanel extends Container implements QueueDisplay {
    /**
     * The least distance of the slots from the panel's edges.
     */
    public static final @NotNull StyleKey<Float> PADDING = StyleKey.of("hud-queue-panel-padding", 6f);
    /**
     * The distance between two slots.
     */
    public static final @NotNull StyleKey<Float> SLOT_GAP = StyleKey.of("hud-queue-panel-slot-gap", 4f);
    /**
     * The distance between the slots and the progress bar.
     */
    public static final @NotNull StyleKey<Float> BAR_GAP = StyleKey.of("hud-queue-panel-bar-gap", 4f);

    private static final float BAR_HEIGHT = 8;

    /**
     * What the shown unit makes.
     */
    private enum Making {
        /**
         * The unit itself, under construction.
         */
        CONSTRUCTION,
        /**
         * A tech or an upgrade.
         */
        RESEARCH,
        /**
         * The entries of its production queue.
         */
        QUEUE
    }

    private static @Nullable Making findMaking(@NotNull UnitView unit) {
        ProductionView production = unit.find(UnitFacets.PRODUCTION);

        if (unit.find(UnitFacets.CONSTRUCTION) != null) {
            return Making.CONSTRUCTION;
        }

        if (unit.find(UnitFacets.RESEARCH) != null) {
            return Making.RESEARCH;
        }

        return production != null && production.getQueueLength() > 0 ? Making.QUEUE : null;
    }

    private static boolean isWaiting(@NotNull UnitView unit, @NotNull Making making) {
        ProductionView production = unit.find(UnitFacets.PRODUCTION);

        return making == Making.QUEUE && production != null && !production.getWaitingVerdict().isAllowed();
    }

    private static float findProgress(@NotNull UnitView unit, @NotNull Making making) {
        ConstructionView construction = unit.find(UnitFacets.CONSTRUCTION);
        ResearchView research = unit.find(UnitFacets.RESEARCH);
        ProductionView production = unit.find(UnitFacets.PRODUCTION);

        return switch (making) {
            case CONSTRUCTION -> construction != null ? construction.getProgress() : 0;
            case RESEARCH -> research != null ? research.getProgress() : 0;
            case QUEUE -> production != null ? production.getProgress() : 0;
        };
    }

    private static @Nullable ContentType findSlotType(@NotNull UnitView unit, @NotNull Making making, int slot) {
        ResearchView research = unit.find(UnitFacets.RESEARCH);
        QueueEntry entry = findEntry(unit, slot);

        return switch (making) {
            case CONSTRUCTION -> unit.findType();
            case RESEARCH -> research != null ? research.findResearchedType() : null;
            case QUEUE -> entry != null ? entry.getType() : null;
        };
    }

    private static @Nullable QueueEntry findEntry(@NotNull UnitView unit, int slot) {
        ProductionView production = unit.find(UnitFacets.PRODUCTION);
        List<QueueEntry> entries = production != null ? production.getQueueEntries() : List.of();

        return slot < entries.size() ? entries.get(slot) : null;
    }

    private static int getSlotCount(@NotNull UnitView unit, @NotNull Making making) {
        ProductionView production = unit.find(UnitFacets.PRODUCTION);

        return making == Making.QUEUE && production != null ? Math.max(production.getQueueCapacity(), production.getQueueLength()) : 1;
    }

    /**
     * Returns the number of slots the rows are laid out for: the queue capacity, also for a construction or a research.
     *
     * @param unit the shown unit
     * @return the slot count, at least {@code 1}
     */
    private static int getLayoutCount(@NotNull UnitView unit) {
        ProductionView production = unit.find(UnitFacets.PRODUCTION);

        return production != null ? Math.max(Math.max(production.getQueueCapacity(), production.getQueueLength()), 1) : 1;
    }

    private static @Nullable Icon findIcon(@NotNull IconCatalog icons, @NotNull ContentType type) {
        return switch (type) {
            case UnitType unitType -> icons.find(HudIcons.UNIT, unitType);
            case TechType tech -> icons.find(HudIcons.TECH, tech);
            case UpgradeType upgrade -> icons.find(HudIcons.UPGRADE, upgrade);
            default -> null;
        };
    }


    private final @NotNull GameView view;
    private final @NotNull Selection selection;
    private final @NotNull CommandIssuer issuer;
    private final @NotNull ContentNames names;
    private final @NotNull HudTexts texts;

    private final @NotNull Tooltip tooltip;

    private @Nullable CancelAction cancelAction;

    private int columns;
    private int rows;
    private float slotSize;

    /**
     * Creates a {@link ProductionQueuePanel} instance without a cancel action.
     *
     * @param view      the game view
     * @param selection the local player's selection
     * @param issuer    the issuer the slots cancel through
     * @param font      the font of the tooltip
     * @param names     the shown names of the content
     * @param texts     the engine texts of the run's locale, for the refusals
     */
    public ProductionQueuePanel(@NotNull GameView view, @NotNull Selection selection, @NotNull CommandIssuer issuer, @NotNull Font font,
                                @NotNull ContentNames names, @NotNull HudTexts texts) {
        this.view      = view;
        this.selection = selection;
        this.issuer    = issuer;
        this.names     = names;
        this.texts     = texts;

        this.tooltip = new Tooltip(font);

        this.cancelAction = null;

        this.columns  = 1;
        this.rows     = 1;
        this.slotSize = 0;
    }

    /**
     * @return the widget that shows the part in the HUD layer: the panel itself
     */
    @Override
    public @NotNull Widget getWidget() {
        return this;
    }

    /**
     * @return the action a press on a filled slot cancels it with, or {@code null} if slots cancel nothing
     */
    public @Nullable CancelAction findCancelAction() {
        return this.cancelAction;
    }

    /**
     * Sets the action a press on a filled slot cancels it with.
     *
     * @param cancelAction the action, or {@code null} if slots cancel nothing
     */
    public void setCancelAction(@Nullable CancelAction cancelAction) {
        this.cancelAction = cancelAction;
    }

    /**
     * @return {@code true} if the panel is set visible and its unit makes something ({@link #findShownUnit}), {@code false} otherwise
     */
    @Override
    public boolean isVisible() {
        return super.isVisible() && this.findShownUnit() != null;
    }

    /**
     * @return {@code true} always: every press on the panel belongs to the HUD
     */
    @Override
    public boolean isSolid() {
        return true;
    }


    /**
     * Finds the unit whose production the display shows: the one selected unit, of the local player while the view has one, that stands under
     * construction, researches or has queue entries.
     *
     * @return the unit's view, or {@code null} while the display shows none
     */
    @Override
    public @Nullable UnitView findShownUnit() {
        List<Unit> units = this.selection.getUnits();

        if (units.size() != 1) {
            return null;
        }

        UnitView unit = this.view.getUnitView(units.getFirst());
        Player player = this.view.findLocalPlayer();

        if (unit.findType() == null || player != null && unit.findOwner() != player) {
            return null;
        }

        return findMaking(unit) != null ? unit : null;
    }

    /**
     * Finds the filled slot under a position of the layer.
     *
     * @param x the x relative to the layer
     * @param y the y relative to the layer
     * @return the filled slot, or {@code -1} if the position shows no filled slot
     */
    public int findSlotAt(float x, float y) {
        UnitView unit = this.findShownUnit();
        Making making = unit != null ? findMaking(unit) : null;

        if (unit == null || making == null) {
            return -1;
        }

        this.updateSlots(unit, making);

        List<Widget> slots = this.getChildren();

        for (int slot = 0; slot < slots.size(); slot++) {
            Widget button = slots.get(slot);

            if (button.isEnabled() && button.isAt(x, y)) {
                return slot;
            }
        }

        return -1;
    }

    /**
     * Draws the widget itself: brings the slots up to date for the shown unit, then draws the progress bar under them; the slots draw over it.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param x      the widget's left edge on the canvas
     * @param y      the widget's top edge on the canvas
     */
    @Override
    protected void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
        UnitView unit = this.findShownUnit();
        Making making = unit != null ? findMaking(unit) : null;

        if (unit == null || making == null) {
            return;
        }

        this.updateSlots(unit, making);

        StatusBar bar = theme.get(HudStyles.STATUS_BAR);
        float barTop = y + this.getGridTop() + this.getGridHeight() + theme.getSize(BAR_GAP);
        int emptyColor = isWaiting(unit, making) ? theme.getColor(HudStyles.WAITING_BAR_COLOR) : bar.getEmptyColor();
        int progressColor = theme.getColor(HudStyles.PROGRESS_COLOR);

        bar.drawProgress(canvas, x + theme.getSize(PADDING), barTop, this.getGridWidth(), BAR_HEIGHT, findProgress(unit, making), progressColor, emptyColor);
    }

    /**
     * Draws the tooltip of the hovered filled slot next to the panel: the type's name and, for a front entry that waits, the refused verdict of the
     * wait.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param x      the widget's left edge on the canvas
     * @param y      the widget's top edge on the canvas
     */
    @Override
    protected void drawOverlay(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
        UnitView unit = this.findShownUnit();
        Making making = unit != null ? findMaking(unit) : null;
        List<Widget> slots = this.getChildren();

        if (unit == null || making == null) {
            return;
        }

        for (int slot = 0; slot < slots.size(); slot++) {
            Widget button = slots.get(slot);

            if (!button.isHovered() || !button.isEnabled()) {
                continue;
            }

            ContentType type = findSlotType(unit, making, slot);
            ProductionView production = unit.find(UnitFacets.PRODUCTION);
            ActionVerdict waiting = making == Making.QUEUE && slot == 0 && production != null
                                    ? production.getWaitingVerdict()
                                    : ActionVerdict.ALLOWED;
            Tooltip shown = this.tooltip;

            shown.clear();

            if (type != null) {
                shown.addLine(this.names.getName(type), theme.getColor(HudStyles.TEXT_COLOR));
            }

            if (!waiting.isAllowed()) {
                shown.addLine(this.texts.describe(waiting, this.names), theme.getColor(HudStyles.REFUSAL_COLOR));
            }

            shown.draw(canvas, theme, x + button.getX(), y, y + this.getHeight());
        }
    }

    private void updateSlots(@NotNull UnitView unit, @NotNull Making making) {
        ProductionView production = unit.find(UnitFacets.PRODUCTION);
        int filled = making == Making.QUEUE && production != null ? production.getQueueLength() : 1;
        int count = getSlotCount(unit, making);
        boolean waiting = isWaiting(unit, making);
        Player owner = unit.findOwner();
        IconCatalog icons = this.getTheme().get(HudStyles.ICONS);
        UiLayer layer = this.findLayer();

        this.layOut(getLayoutCount(unit));

        while (this.getChildren().size() > count) {
            this.remove(this.getChildren().getLast());
        }

        while (this.getChildren().size() < count) {
            Button slot = this.createSlot();

            this.add(slot);

            if (layer != null) {
                this.bindSlot(layer, slot);
            }
        }

        for (int slot = 0; slot < count; slot++) {
            Button button = (Button) this.getChildren().get(slot);
            ContentType type = slot < filled ? findSlotType(unit, making, slot) : null;
            Icon icon = type != null ? findIcon(icons, type) : null;
            Icon portrait = type instanceof UnitType unitType && icon == null ? icons.find(HudIcons.PORTRAIT, unitType) : null;

            button.setBounds(this.getSlotX(slot), this.getGridTop() + (float) (slot / this.columns) * (this.slotSize + this.getSlotGap()),
                             this.slotSize, this.slotSize);
            button.setEnabled(slot < filled);
            button.setAvailable(!(waiting && slot == 0));
            button.setIcon(icon != null ? icon : portrait);
            button.setIconTeamColor(portrait != null && owner != null ? this.view.getPlayerView(owner).getColor() : PictureRenderer.NO_TEAM_COLOR);
            button.setText(type != null ? this.names.getName(type) : "");
        }
    }

    private @NotNull Button createSlot() {
        Button button = new Button("");

        button.setStyleKey(HudStyles.BUTTON);
        button.setPressActivated(true);

        return button;
    }

    /**
     * Called after the widget joined a layer: binds the activation of the slots through the layer's controller.
     *
     * @param layer the layer the widget joined
     */
    @Override
    protected void onAttached(@NotNull UiLayer layer) {
        for (Widget slot : this.getChildren()) {
            this.bindSlot(layer, slot);
        }
    }

    /**
     * Binds the activation of a slot through the controller of the panel's layer.
     *
     * @param layer the panel's layer
     * @param slot  the slot's button
     */
    private void bindSlot(@NotNull UiLayer layer, @NotNull Widget slot) {
        layer.getController().bind(slot).onActivated(this::cancelSlot);
    }

    private void cancelSlot(@NotNull Widget pressed) {
        int slot = this.getChildren().indexOf(pressed);
        UnitView unit = this.findShownUnit();
        Making making = unit != null ? findMaking(unit) : null;
        CancelAction action = this.cancelAction;

        if (slot < 0 || unit == null || making == null || action == null) {
            return;
        }

        QueueEntry entry = findEntry(unit, slot);

        if (making == Making.CONSTRUCTION) {
            action.cancelConstruction(this.issuer, unit.getUnit());
        } else if (making == Making.RESEARCH) {
            action.cancelResearch(this.issuer, unit.getUnit());
        } else if (entry != null) {
            action.cancelEntry(this.issuer, entry);
        }
    }

    /**
     * Chooses the row count that gives the largest square slots for a slot count, with the bar below them.
     *
     * @param count the slot count
     */
    private void layOut(int count) {
        Theme theme = this.getTheme();
        float padding = theme.getSize(PADDING);
        float slotGap = theme.getSize(SLOT_GAP);
        float barGap = theme.getSize(BAR_GAP);
        float bestSize = -1;
        int bestRows = 1;

        for (int rowCount = 1; rowCount <= count; rowCount++) {
            int columnCount = (count + rowCount - 1) / rowCount;
            float byWidth = (this.getWidth() - 2 * padding - (columnCount - 1) * slotGap) / columnCount;
            float byHeight = (this.getHeight() - 2 * padding - barGap - BAR_HEIGHT - (rowCount - 1) * slotGap) / rowCount;
            float size = Math.min(byWidth, byHeight);

            if (size > bestSize) {
                bestSize = size;
                bestRows = rowCount;
            }
        }

        this.columns  = (count + bestRows - 1) / bestRows;
        this.rows     = bestRows;
        this.slotSize = Math.max(bestSize, 0);
    }

    private float getSlotGap() {
        return this.getTheme().getSize(SLOT_GAP);
    }

    private float getGridWidth() {
        return this.columns * this.slotSize + (this.columns - 1) * this.getSlotGap();
    }

    private float getGridHeight() {
        return this.rows * this.slotSize + (this.rows - 1) * this.getSlotGap();
    }

    private float getGridTop() {
        Theme theme = this.getTheme();

        return Math.max((this.getHeight() - this.getGridHeight() - theme.getSize(BAR_GAP) - BAR_HEIGHT) / 2, theme.getSize(PADDING));
    }

    private float getSlotX(int slot) {
        return this.getTheme().getSize(PADDING) + slot % this.columns * (this.slotSize + this.getSlotGap());
    }
}
