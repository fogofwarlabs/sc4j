package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.client.view.*;
import org.fogofwarlabs.sc4j.engine.client.world.layer.StatusBar;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.jetbrains.annotations.NotNull;

/**
 * Draws the details of the one selected unit of a {@link SelectionPanel}: its type name across the top, its portrait below it at the left (at
 * most a third of the panel's width), and at its right, from the facets of its view, its hit points as text and a bar, each damage layer as its
 * name and points and a bar, its armour, its weapon damage with the unit's kill count and, while it stands under construction or researches,
 * the progress as text and a bar; a unit without hit points shows no stats. Beside the stats when the panel is wide enough, else under them,
 * follows what the unit does: its current order's text and the resources it carries or holds. The texts and bars take at most
 * {@value SelectionPanel#DETAILS_WIDTH} logical units across. The formatted stat texts are kept until their values change.
 */
final class UnitDetails {
    private static final float PORTRAIT_SHARE = 3;
    /**
     * The least room right of the stats in logical units that takes the activity lines beside the stats instead of under them.
     */
    private static final float ACTIVITY_WIDTH = 160;
    private static final float PERCENT = 100;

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
        UnitType type = unitView.getType();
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
        ContentType researched = research != null ? research.getResearchedType() : null;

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
     * Draws what one unit does from a position down: its current order's text, then the resources it carries or holds.
     */
    private void drawActivity(@NotNull Canvas canvas, @NotNull Theme theme, @NotNull UnitView unitView, float x, float y) {
        SelectionPanel shown = this.panel;
        Font font = shown.getFont();
        ContentNames names = shown.getNames();
        ResourceView resources = unitView.find(UnitFacets.RESOURCES);
        ResourceKind carriedKind = resources != null ? resources.getCarriedKind() : null;
        ResourceKind heldKind = resources != null ? resources.getHeldKind() : null;
        int statColor = theme.getColor(HudStyles.STAT_COLOR);
        float lineY = y;

        if (shown.appendOrderText(unitView)) {
            font.draw(canvas, shown.getLineText(), x, lineY, theme.getColor(HudStyles.ACTIVITY_COLOR));
            lineY += font.getLineHeight() + SelectionPanel.LINE_GAP;
        }

        if (resources == null) {
            return;
        }

        if (carriedKind != null && resources.getCarriedAmount() > 0) {
            font.draw(canvas, this.carryingText.formatValueFirst(resources.getCarriedAmount(), names.getName(carriedKind)), x, lineY, statColor);
        } else if (heldKind != null && resources.getHeldAmount() > 0) {
            font.draw(canvas, this.holdingText.formatValueFirst(resources.getHeldAmount(), names.getName(heldKind)), x, lineY, statColor);
        }
    }
}
