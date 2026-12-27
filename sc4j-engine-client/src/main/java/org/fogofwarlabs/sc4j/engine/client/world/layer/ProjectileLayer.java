package org.fogofwarlabs.sc4j.engine.client.world.layer;

import org.fogofwarlabs.sc4j.engine.client.camera.ViewTransform;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.view.ProjectileView;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Engine default projectile {@link WorldLayer} without pictures, drawn over the units: draws each projectile the viewed player sees as a square dot
 * on its projected ground position in the theme's {@link WorldStyles#PROJECTILE_COLOR}, scaled with the zoom. Without a viewed player every
 * projectile is drawn.
 */
public final class ProjectileLayer implements WorldLayer {
    /**
     * The side of a dot in projected pixels.
     */
    private static final float DOT_SIZE = 4;
    /**
     * The smallest side of a dot in screen pixels.
     */
    private static final float MINIMUM_DOT_SIZE = 2;

    private final @NotNull Canvas canvas;
    private final @NotNull GameView view;

    private int color;

    /**
     * Creates a {@link ProjectileLayer} instance in the default look of the {@link WorldStyles}.
     *
     * @param canvas the canvas the layer draws on
     * @param view   the game view
     */
    public ProjectileLayer(@NotNull Canvas canvas, @NotNull GameView view) {
        this.canvas = canvas;
        this.view   = view;

        this.color = Theme.EMPTY.getColor(WorldStyles.PROJECTILE_COLOR);
    }

    /**
     * Sets the theme whose {@link WorldStyles#PROJECTILE_COLOR} the dots take.
     *
     * @param theme the theme
     */
    @Override
    public void setTheme(@NotNull Theme theme) {
        this.color = theme.getColor(WorldStyles.PROJECTILE_COLOR);
    }


    /**
     * Draws the layer for a frame: the dot of every projectile the viewed player sees.
     *
     * @param viewport the frame's viewport
     */
    @Override
    public void draw(@NotNull ViewTransform viewport) {
        Player player = this.view.findViewedPlayer();
        List<ProjectileView> projectiles = this.view.getProjectiles();
        float size = Math.max(MINIMUM_DOT_SIZE, DOT_SIZE * viewport.getZoom());

        for (int index = 0; index < projectiles.size(); index++) {
            ProjectileView projectile = projectiles.get(index);
            int x = projectile.getX();
            int y = projectile.getY();

            if (player != null && !this.view.isVisible(player, x, y)) {
                continue;
            }

            float left = viewport.worldToScreenX(x, y) - size / 2;
            float top = viewport.worldToScreenY(x, y) - size / 2;

            if (left + size < 0 || top + size < 0 || left > viewport.getWidth() || top > viewport.getHeight()) {
                continue;
            }

            this.canvas.fillRectangle(left, top, size, size, this.color);
        }
    }
}
