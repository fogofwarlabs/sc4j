package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.client.view.*;
import org.fogofwarlabs.sc4j.engine.client.world.layer.StatusBar;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Draws the details of the one selected unit of a {@link SelectionPanel}: its type name, its portrait at the left, at most a third of the
 * panel's width, and beside it the hit points, damage layers, armour, weapon damage with kill count and the construction or research progress.
 * A unit without hit points shows no stats. Its current order, the resources it carries or holds and the slots of its passengers follow beside
 * the stats when the panel is wide enough, else under them; the passengers show for a unit of the local player, or for every unit without one.
 * The texts, bars and slots take at most {@value SelectionPanel#DETAILS_WIDTH} logical units across.
 */
final class UnitDetails {
    private static final float PORTRAIT_SHARE = 3;
    /**
     * The least room right of the stats, in logical units, for the activity lines to stand beside the stats.
     */
    private static final float ACTIVITY_WIDTH = 160;
    private static final float PERCENT = 100;
    /**
     * The side of a passenger slot in lines of the font.
     */
    private static final float PASSENGER_LINES = 2;

    private final @NotNull SelectionPanel panel;

    private final @NotNull ShownText buildingText;
    private final @NotNull ShownText armorText;
    private final @NotNull ShownText damageText;
    private final @NotNull ShownText researchText;
    private final @NotNull ShownText carryingText;
    private final @NotNull ShownText holdingText;

    /**
     * Creates a {@link UnitDetails} instance.
     *
     * @param panel the panel the details draw in
     * @param texts the engine texts of the run's locale
     */
    UnitDetails(@NotNull SelectionPanel panel, @NotNull HudTexts texts) {
        this.panel = panel;

        this.buildingText = new ShownText(texts, HudText.SELECTION_BUILDING);
        this.armorText    = new ShownText(texts, HudText.SELECTION_ARMOR);
        this.damageText   = new ShownText(texts, HudText.SELECTION_DAMAGE);
        this.researchText = new ShownText(texts, HudText.SELECTION_RESEARCH);
        this.carryingText = new ShownText(texts, HudText.SELECTION_CARRYING);
        this.holdingText  = new ShownText(texts, HudText.SELECTION_HOLDING);
    }


    /**
     * Draws the details of one unit: the name across the top, the portrait below it at the left and the stats at its right.
     *
     * @param canvas   the canvas that draws
     * @param theme    the theme
     * @param unitView the selected unit's view
     */
    void draw(@NotNull Canvas canvas, @NotNull Theme theme, @NotNull UnitView unitView) {
        SelectionPanel shown = this.panel;
        Font font = shown.getFont();
        StatusBar statusBar = shown.getStatusBar();
        StringBuilder text = shown.getLineText();
        UnitType type = unitView.findType();
        CombatView combat = unitView.find(UnitFacets.COMBAT);
        float lineHeight = font.getLineHeight() + SelectionPanel.LINE_GAP;
        float x = shown.getLeft() + SelectionPanel.PADDING;
        float y = shown.getTop() + SelectionPanel.PADDING;
        float right = shown.getLeft() + shown.getWidth() - SelectionPanel.PADDING;
        int textColor = theme.getColor(HudStyles.TEXT_COLOR);
        int statColor = theme.getColor(HudStyles.STAT_COLOR);

        if (type != null) {
            font.draw(canvas, shown.getNames().getName(type), x, y, textColor);
        }

        y += lineHeight;

        if (type != null && theme.get(HudStyles.ICONS).find(HudIcons.PORTRAIT, type) != null) {
            float size = Math.max(Math.min(shown.getTop() + shown.getHeight() - SelectionPanel.PADDING - y, (right - x) / PORTRAIT_SHARE), 0);

            shown.drawSlot(canvas, theme, unitView, x, y, size);
            x += size + SelectionPanel.PADDING;
        }

        float width = Math.max(Math.min(right - x, SelectionPanel.DETAILS_WIDTH), 0);
        float top = y;
        int hitPoints = SelectionPanel.getHitPoints(unitView);
        int maximumHitPoints = SelectionPanel.getMaximumHitPoints(unitView);

        if (combat == null || maximumHitPoints <= 0) {
            this.drawActivity(canvas, theme, unitView, x, y);

            return;
        }

        text.setLength(0);
        text.append(hitPoints).append('/').append(maximumHitPoints);
        font.draw(canvas, text, x, y, textColor);
        y += font.getLineHeight();
        statusBar.draw(canvas, x, y, width, SelectionPanel.BAR_HEIGHT, hitPoints, maximumHitPoints,
                       statusBar.findHitPointColor(hitPoints, maximumHitPoints), statusBar.getEmptyColor());
        y += SelectionPanel.BAR_HEIGHT + SelectionPanel.LINE_GAP;

        for (int layer = 0; layer < combat.getDamageLayerCount(); layer++) {
            int layerPoints = combat.getDamageLayerPoints(layer);
            int maximumLayerPoints = combat.getMaximumDamageLayerPoints(layer);

            if (maximumLayerPoints <= 0) {
                continue;
            }

            text.setLength(0);
            text.append(combat.getDamageLayerName(layer)).append(' ').append(layerPoints).append('/').append(maximumLayerPoints);
            font.draw(canvas, text, x, y, textColor);
            y += font.getLineHeight();
            statusBar.draw(canvas, x, y, width, SelectionPanel.BAR_HEIGHT, layerPoints, maximumLayerPoints,
                           statusBar.getDamageLayerColor(), statusBar.getEmptyColor());
            y += SelectionPanel.BAR_HEIGHT + SelectionPanel.LINE_GAP;
        }

        ConstructionView construction = unitView.find(UnitFacets.CONSTRUCTION);

        if (construction != null) {
            int percent = Math.round(construction.getProgress() * PERCENT);

            font.draw(canvas, this.buildingText.format(percent), x, y, statColor);
            y += font.getLineHeight();
            statusBar.drawProgress(canvas, x, y, width, SelectionPanel.BAR_HEIGHT, construction.getProgress(),
                                   theme.getColor(HudStyles.PROGRESS_COLOR), statusBar.getEmptyColor());

            return;
        }

        font.draw(canvas, this.armorText.format(combat.getArmor()), x, y, statColor);
        y += lineHeight;

        if (combat.getWeaponDamage() > 0) {
            font.draw(canvas, this.damageText.format(combat.getWeaponDamage(), combat.getKillCount()), x, y, statColor);
            y += lineHeight;
        }

        ResearchView research = unitView.find(UnitFacets.RESEARCH);
        ContentType researched = research != null ? research.findResearchedType() : null;

        if (research != null && researched != null) {
            int percent = Math.round(research.getProgress() * PERCENT);

            font.draw(canvas, this.researchText.formatNameFirst(shown.getNames().getName(researched), percent), x, y, statColor);
            y += font.getLineHeight();
            statusBar.drawProgress(canvas, x, y, width, SelectionPanel.BAR_HEIGHT, research.getProgress(),
                                   theme.getColor(HudStyles.PROGRESS_COLOR), statusBar.getEmptyColor());
            y += SelectionPanel.BAR_HEIGHT + SelectionPanel.LINE_GAP;
        }

        float besideX = x + width + 2 * SelectionPanel.PADDING;

        if (right - besideX >= ACTIVITY_WIDTH) {
            this.drawActivity(canvas, theme, unitView, besideX, top);
        } else {
            this.drawActivity(canvas, theme, unitView, x, y);
        }
    }

    /**
     * Draws what one unit does from a position down: its current order's text, then the resources it carries or holds, then its passengers.
     *
     * @param canvas   the canvas that draws
     * @param theme    the theme
     * @param unitView the unit's view
     * @param x        the left edge of the lines on the canvas
     * @param y        the top edge of the first line on the canvas
     */
    private void drawActivity(@NotNull Canvas canvas, @NotNull Theme theme, @NotNull UnitView unitView, float x, float y) {
        SelectionPanel shown = this.panel;
        Font font = shown.getFont();
        ContentNames names = shown.getNames();
        ResourceView resources = unitView.find(UnitFacets.RESOURCES);
        ResourceKind carriedKind = resources != null ? resources.findCarriedKind() : null;
        ResourceKind heldKind = resources != null ? resources.findHeldKind() : null;
        int statColor = theme.getColor(HudStyles.STAT_COLOR);
        float lineY = y;

        if (shown.appendOrderText(unitView)) {
            font.draw(canvas, shown.getLineText(), x, lineY, theme.getColor(HudStyles.ACTIVITY_COLOR));
            lineY += font.getLineHeight() + SelectionPanel.LINE_GAP;
        }

        if (resources != null && carriedKind != null && resources.getCarriedAmount() > 0) {
            font.draw(canvas, this.carryingText.formatValueFirst(resources.getCarriedAmount(), names.getName(carriedKind)), x, lineY, statColor);
            lineY += font.getLineHeight() + SelectionPanel.LINE_GAP;
        } else if (resources != null && heldKind != null && resources.getHeldAmount() > 0) {
            font.draw(canvas, this.holdingText.formatValueFirst(resources.getHeldAmount(), names.getName(heldKind)), x, lineY, statColor);
            lineY += font.getLineHeight() + SelectionPanel.LINE_GAP;
        }

        CargoView cargo = unitView.find(UnitFacets.CARGO);
        Player localPlayer = shown.getView().findLocalPlayer();

        if (cargo != null && (localPlayer == null || unitView.findOwner() == localPlayer)) {
            this.drawPassengers(canvas, theme, cargo, x, lineY);
        }
    }

    /**
     * Draws the slots of a unit's passengers from a position, in the order they boarded, row by row within the details width.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param cargo  the unit's cargo facet
     * @param x      the left edge of the first slot on the canvas
     * @param y      the top edge of the first slot on the canvas
     */
    private void drawPassengers(@NotNull Canvas canvas, @NotNull Theme theme, @NotNull CargoView cargo, float x, float y) {
        SelectionPanel shown = this.panel;
        GameView view = shown.getView();
        List<Unit> passengers = cargo.getPassengers();
        float size = shown.getFont().getLineHeight() * PASSENGER_LINES;
        float step = size + SelectionPanel.LINE_GAP;
        int columns = Math.max((int) ((SelectionPanel.DETAILS_WIDTH + SelectionPanel.LINE_GAP) / step), 1);

        for (int index = 0; index < passengers.size(); index++) {
            shown.drawSlot(canvas, theme, view.getUnitView(passengers.get(index)), x + index % columns * step, y + index / columns * step, size);
        }
    }
}
