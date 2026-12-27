package org.fogofwarlabs.sc4j.engine.client.world.layer;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.QuadrilateralUtils;
import org.fogofwarlabs.sc4j.engine.client.view.CombatView;
import org.jetbrains.annotations.NotNull;

/**
 * Draws the status bars of the world view and the HUD (hit points, damage layers, progress): a filled part for the value over the empty colour.
 * The hit point colour depends on the share of the full hit points. Colours are packed {@code 0xRRGGBBAA}.
 */
public final class StatusBar {
    /**
     * The default colour of hit points.
     */
    public static final int DEFAULT_HIT_POINT_COLOR = 0x30C030FF;
    /**
     * The default colour of hit points of a wounded unit.
     */
    public static final int DEFAULT_WOUNDED_COLOR = 0xE0C030FF;
    /**
     * The default colour of hit points of a badly wounded unit.
     */
    public static final int DEFAULT_CRITICAL_COLOR = 0xE03828FF;

    /**
     * The default share in percent of the full hit points at and below which the hit points show wounded.
     */
    public static final int DEFAULT_WOUNDED_PERCENT = 66;
    /**
     * The default share in percent of the full hit points at and below which the hit points show badly wounded.
     */
    public static final int DEFAULT_CRITICAL_PERCENT = 33;

    /**
     * The default colour of damage layers.
     */
    public static final int DEFAULT_DAMAGE_LAYER_COLOR = 0x3080E0FF;
    /**
     * The default colour of the empty part.
     */
    public static final int DEFAULT_EMPTY_COLOR = 0x202020C0;

    /**
     * The engine default bar look.
     */
    public static final @NotNull StatusBar DEFAULT = new StatusBar(DEFAULT_HIT_POINT_COLOR, DEFAULT_WOUNDED_COLOR, DEFAULT_CRITICAL_COLOR,
                                                                   DEFAULT_WOUNDED_PERCENT, DEFAULT_CRITICAL_PERCENT,
                                                                   DEFAULT_DAMAGE_LAYER_COLOR, DEFAULT_EMPTY_COLOR);

    private static final int PERCENT = 100;

    private static final float UNIT_BAR_HEIGHT = 3;
    private static final float UNIT_BAR_GAP = 2;

    /**
     * Checks whether a unit is at its full hit points and at the full points of every damage layer.
     *
     * @param combat the unit's combat state
     * @return {@code true} if the unit misses no hit point and no damage layer point, {@code false} otherwise
     */
    public static boolean isFull(@NotNull CombatView combat) {
        if (combat.getHitPoints() < combat.getMaximumHitPoints()) {
            return false;
        }

        for (int layer = 0; layer < combat.getDamageLayerCount(); layer++) {
            if (combat.getDamageLayerPoints(layer) < combat.getMaximumDamageLayerPoints(layer)) {
                return false;
            }
        }

        return true;
    }


    private final int hitPointColor;
    private final int woundedColor;
    private final int criticalColor;

    private final int woundedPercent;
    private final int criticalPercent;

    private final int damageLayerColor;
    private final int emptyColor;

    /**
     * Creates a {@link StatusBar} instance.
     *
     * @param hitPointColor    the colour of hit points
     * @param woundedColor     the colour of hit points at and below the wounded share
     * @param criticalColor    the colour of hit points at and below the critical share
     * @param woundedPercent   the wounded share in percent of the full hit points
     * @param criticalPercent  the critical share in percent of the full hit points
     * @param damageLayerColor the colour of damage layers
     * @param emptyColor       the colour of the empty part
     */
    public StatusBar(int hitPointColor, int woundedColor, int criticalColor,
                     int woundedPercent, int criticalPercent,
                     int damageLayerColor, int emptyColor) {
        this.hitPointColor = hitPointColor;
        this.woundedColor  = woundedColor;
        this.criticalColor = criticalColor;

        this.woundedPercent  = woundedPercent;
        this.criticalPercent = criticalPercent;

        this.damageLayerColor = damageLayerColor;
        this.emptyColor       = emptyColor;
    }

    /**
     * @return the colour of damage layers
     */
    public int getDamageLayerColor() {
        return this.damageLayerColor;
    }

    /**
     * @return the colour of the empty part
     */
    public int getEmptyColor() {
        return this.emptyColor;
    }


    /**
     * Finds the colour of hit points: the critical colour at and below the critical share of the full hit points, the wounded colour at and below
     * the wounded share, otherwise the hit point colour.
     *
     * @param hitPoints        the hit points
     * @param maximumHitPoints the full hit points
     * @return the packed colour
     */
    public int findHitPointColor(int hitPoints, int maximumHitPoints) {
        long percent = maximumHitPoints > 0 ? (long) hitPoints * PERCENT / maximumHitPoints : PERCENT;

        if (percent <= this.criticalPercent) {
            return this.criticalColor;
        }

        return percent <= this.woundedPercent ? this.woundedColor : this.hitPointColor;
    }

    /**
     * Draws one bar over the bar's empty colour.
     *
     * @param canvas  the canvas
     * @param x       the left coordinate
     * @param y       the top coordinate
     * @param width   the full width
     * @param height  the height
     * @param value   the value, drawn as the filled part
     * @param maximum the value of the full bar; a bar with no positive maximum draws nothing
     * @param color   the colour of the filled part
     */
    public void draw(@NotNull Canvas canvas, float x, float y, float width, float height, int value, int maximum, int color) {
        this.draw(canvas, x, y, width, height, value, maximum, color, this.emptyColor);
    }

    /**
     * Draws one bar.
     *
     * @param canvas     the canvas
     * @param x          the left coordinate
     * @param y          the top coordinate
     * @param width      the full width
     * @param height     the height
     * @param value      the value, drawn as the filled part
     * @param maximum    the value of the full bar; a bar with no positive maximum draws nothing
     * @param color      the colour of the filled part
     * @param emptyColor the colour of the rest
     */
    public void draw(@NotNull Canvas canvas, float x, float y, float width, float height, int value, int maximum, int color, int emptyColor) {
        if (maximum <= 0) {
            return;
        }

        float filled = width * Math.clamp(value, 0, maximum) / maximum;

        canvas.fillRectangle(x, y, width, height, emptyColor);

        if (filled > 0) {
            canvas.fillRectangle(x, y, filled, height, color);
        }
    }

    /**
     * Draws the bars of a unit in the world view below its outline on screen: the hit points in their colour ({@link #findHitPointColor}), then
     * one bar for each damage layer, as wide as the outline.
     *
     * @param canvas  the canvas
     * @param corners the unit's outline on screen, {@value QuadrilateralUtils#CORNER_VALUES} values
     * @param combat  the unit's combat state
     */
    public void drawUnitBars(@NotNull Canvas canvas, float @NotNull [] corners, @NotNull CombatView combat) {
        float x = QuadrilateralUtils.getLeft(corners);
        float y = QuadrilateralUtils.getBottom(corners) + UNIT_BAR_GAP;
        float width = QuadrilateralUtils.getWidth(corners);
        int hitPoints = combat.getHitPoints();
        int maximumHitPoints = combat.getMaximumHitPoints();

        this.draw(canvas, x, y, width, UNIT_BAR_HEIGHT, hitPoints, maximumHitPoints, this.findHitPointColor(hitPoints, maximumHitPoints));

        for (int layer = 0; layer < combat.getDamageLayerCount(); layer++) {
            this.draw(canvas, x, y + UNIT_BAR_HEIGHT * (layer + 1), width, UNIT_BAR_HEIGHT,
                      combat.getDamageLayerPoints(layer), combat.getMaximumDamageLayerPoints(layer), this.damageLayerColor);
        }
    }

    /**
     * Draws one progress bar.
     *
     * @param canvas     the canvas
     * @param x          the left coordinate
     * @param y          the top coordinate
     * @param width      the full width
     * @param height     the height
     * @param progress   the progress, from {@code 0} (empty) to {@code 1} (full)
     * @param color      the colour of the filled part
     * @param emptyColor the colour of the rest
     */
    public void drawProgress(@NotNull Canvas canvas, float x, float y, float width, float height, float progress, int color, int emptyColor) {
        float filled = width * Math.clamp(progress, 0f, 1f);

        canvas.fillRectangle(x, y, width, height, emptyColor);

        if (filled > 0) {
            canvas.fillRectangle(x, y, filled, height, color);
        }
    }
}
