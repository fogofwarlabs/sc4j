package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.PictureRenderer;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.*;
import org.fogofwarlabs.sc4j.engine.client.view.ContentNames;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.content.type.CapacityKind;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Shows the resources and capacities of the local player in a HUD rectangle: the engine default {@link ResourceDisplay}. From the right edge
 * leftwards it draws each capacity kind as {@code used/provided} and each resource kind as {@code name amount} in the theme's
 * {@link HudStyles#RESOURCE_BAR} box; a kind's icon ({@link HudIcons#CAPACITY}, {@link HudIcons#RESOURCE}) stands in place of its name where the
 * theme has one. A session without local player shows the viewed player's entries ({@link #setViewedPlayer}) with that player's name in its team
 * colour at the left edge.
 * <p>
 * Its look is the theme's {@link #SKIN}; the plain skin draws what this description says.
 */
public final class ResourceBar extends Widget implements ResourceDisplay {
    /**
     * The skin of the resource bar: what it draws for the shown player's resources and capacities.
     */
    public static final @NotNull StyleKey<WidgetSkin<ResourceBar>> SKIN = StyleKey.of("hud-resource-bar-skin", ResourceBar::drawPlain);
    /**
     * The distance of the plain skin's texts from the bar's left and right edges.
     */
    public static final @NotNull StyleKey<Float> PADDING = StyleKey.of("hud-resource-bar-padding", 6f);
    /**
     * The distance between two entries of the plain skin.
     */
    public static final @NotNull StyleKey<Float> ENTRY_GAP = StyleKey.of("hud-resource-bar-entry-gap", 16f);
    /**
     * The distance of the plain skin's icons from the bar's top and bottom edges.
     */
    public static final @NotNull StyleKey<Float> ICON_INSET = StyleKey.of("hud-resource-bar-icon-inset", 2f);
    /**
     * The distance between an icon of the plain skin and the text of its entry.
     */
    public static final @NotNull StyleKey<Float> ICON_GAP = StyleKey.of("hud-resource-bar-icon-gap", 4f);

    private static final int OPAQUE_ALPHA = 0xFF;

    /**
     * Draws a resource bar in the engine's plain look.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param bar    the resource bar
     * @param x      the bar's left edge on the canvas
     * @param y      the bar's top edge on the canvas
     */
    private static void drawPlain(@NotNull Canvas canvas, @NotNull Theme theme, @NotNull ResourceBar bar, float x, float y) {
        bar.drawContent(canvas, theme, x, y);
    }


    private final @NotNull GameView view;
    private final @NotNull Font font;
    private final @NotNull ContentNames names;

    private final @NotNull StringBuilder text;

    private @Nullable Player viewedPlayer;
    private @NotNull String viewedName;

    /**
     * Creates a {@link ResourceBar} instance.
     *
     * @param view  the game view
     * @param font  the font of the entries
     * @param names the shown names of the content
     */
    public ResourceBar(@NotNull GameView view, @NotNull Font font, @NotNull ContentNames names) {
        this.view  = view;
        this.font  = font;
        this.names = names;

        this.text = new StringBuilder();

        this.viewedPlayer = null;
        this.viewedName   = "";
    }

    /**
     * @return the widget that shows the part in the HUD layer: the bar itself
     */
    @Override
    public @NotNull Widget getWidget() {
        return this;
    }

    /**
     * @return the game view the bar shows
     */
    public @NotNull GameView getView() {
        return this.view;
    }

    /**
     * @return the player whose resources a session without local player shows, or {@code null} for none
     */
    @Override
    public @Nullable Player findViewedPlayer() {
        return this.viewedPlayer;
    }

    /**
     * Sets the player whose resources a session without local player shows, for example the player a replay's viewer follows.
     *
     * @param player the player, or {@code null} for an empty bar
     * @param name   the player's shown name, drawn at the bar's left edge
     */
    @Override
    public void setViewedPlayer(@Nullable Player player, @NotNull String name) {
        this.viewedPlayer = player;
        this.viewedName   = name;
    }

    /**
     * @return {@code true} always: every press on the bar belongs to the HUD
     */
    @Override
    public boolean isSolid() {
        return true;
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
     * Draws the plain look: the background and the entries of the local player, or of the viewed player with its name.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param x      the widget's left edge on the canvas
     * @param y      the widget's top edge on the canvas
     */
    private void drawContent(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
        int color = theme.getColor(HudStyles.TEXT_COLOR);
        IconCatalog icons = theme.get(HudStyles.ICONS);

        theme.get(HudStyles.RESOURCE_BAR).draw(canvas, x, y, this.getWidth(), this.getHeight());

        Player localPlayer = this.view.findLocalPlayer();
        Player player = localPlayer != null ? localPlayer : this.viewedPlayer;

        if (player == null) {
            return;
        }

        float padding = theme.getSize(PADDING);
        float textY = y + (this.getHeight() - this.font.getLineHeight()) / 2;

        if (localPlayer == null) {
            this.font.draw(canvas, this.viewedName, x + padding, textY, this.view.getPlayerView(player).getColor() << Byte.SIZE | OPAQUE_ALPHA);
        }

        float right = x + this.getWidth() - padding;
        List<CapacityKind> capacities = this.view.getCapacityKinds();

        for (int index = capacities.size() - 1; index >= 0; index--) {
            CapacityKind kind = capacities.get(index);
            Icon icon = icons.find(HudIcons.CAPACITY, kind);

            this.text.setLength(0);

            if (icon == null) {
                this.text.append(this.names.getName(kind)).append(' ');
            }

            this.text.append(this.view.getCapacityUsed(player, kind)).append('/').append(this.view.getCapacityProvided(player, kind));
            right = this.drawEntry(canvas, theme, right, y, textY, icon, color);
        }

        List<ResourceKind> kinds = this.view.getResourceKinds();

        for (int index = kinds.size() - 1; index >= 0; index--) {
            ResourceKind kind = kinds.get(index);
            Icon icon = icons.find(HudIcons.RESOURCE, kind);

            this.text.setLength(0);

            if (icon == null) {
                this.text.append(this.names.getName(kind)).append(' ');
            }

            this.text.append(this.view.getResourceAmount(player, kind));
            right = this.drawEntry(canvas, theme, right, y, textY, icon, color);
        }
    }

    /**
     * Draws {@link #text} ending at a right edge, after its icon if it has one: a square of the bar's height less the inset at both sides.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param right  the right edge of the entry
     * @param top    the top edge of the bar on the canvas
     * @param textY  the top of the text line
     * @param icon   the icon of the entry, or {@code null} for none
     * @param color  the packed text colour
     * @return the right edge of the next entry to the left
     */
    private float drawEntry(@NotNull Canvas canvas, @NotNull Theme theme, float right, float top, float textY, @Nullable Icon icon, int color) {
        float left = right - this.font.measure(this.text);

        this.font.draw(canvas, this.text, left, textY, color);

        if (icon != null) {
            float iconInset = theme.getSize(ICON_INSET);
            float iconSize = Math.max(this.getHeight() - 2 * iconInset, 0);

            left -= theme.getSize(ICON_GAP) + iconSize;
            icon.draw(canvas, left, top + iconInset, iconSize, iconSize, PictureRenderer.NO_TEAM_COLOR, PictureRenderer.OPAQUE_WHITE);
        }

        return left - theme.getSize(ENTRY_GAP);
    }
}
