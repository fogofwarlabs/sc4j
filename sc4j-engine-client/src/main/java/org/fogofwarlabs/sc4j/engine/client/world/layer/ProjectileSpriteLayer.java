package org.fogofwarlabs.sc4j.engine.client.world.layer;

import org.fogofwarlabs.sc4j.engine.client.camera.ViewTransform;
import org.fogofwarlabs.sc4j.engine.client.display.DetailSet;
import org.fogofwarlabs.sc4j.engine.client.projection.WorldProjection;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.TeamColorTextures;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.view.ProjectileView;
import org.fogofwarlabs.sc4j.engine.client.world.sprite.ImpactSprite;
import org.fogofwarlabs.sc4j.engine.client.world.sprite.VisualSprite;
import org.fogofwarlabs.sc4j.engine.client.world.sprite.VisualSprites;
import org.fogofwarlabs.sc4j.engine.content.type.VisualType;
import org.fogofwarlabs.sc4j.engine.movement.Direction;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PixelFormat;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteFrame;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Draws the projectiles in flight the local player sees as frames of their visuals' sprite sheets, and the impact effect where a flight ended:
 * the engine default projectile {@link WorldLayer} for a mod with sprite pictures, drawn over the units. The simulation gives every projectile
 * its visual and frame (the animation system); the layer draws the {@link VisualSprite} of the visual type at the frame's column and the row of
 * the projectile's heading turned to the screen through the projection, with the sheet's anchor placed on the screen position of the
 * projectile's ground position. A flight that is gone at a later tick (its pool slot is free or carries another flight) plays the
 * {@link ImpactSprite} of its visual type once at its last position, a presentation effect of the client. Frames are composed and uploaded like
 * the unit sprites ({@link TeamColorTextures}, without team colour) and drawn from the detail sheets like them; the layer keeps the textures
 * until it is closed. An observer without local player sees every projectile.
 * <p>
 * The layer draws RGBA sheets; a projectile without sprite or with an indexed sheet is not drawn.
 */
public final class ProjectileSpriteLayer implements WorldLayer, AutoCloseable {
    private static final int OPAQUE_WHITE = 0xFFFFFFFF;
    private static final int NO_FRAME = -1;
    private static final int NO_TICK = -1;

    /**
     * Holds one flight as the layer saw it last, or an impact effect that plays.
     */
    private static final class Flight {
        private final @NotNull ProjectileView view;
        private final int flight;

        private final @NotNull VisualSprite sprite;
        private final @Nullable ImpactSprite impact;

        private int x;
        private int y;

        private int impactTick;

        private Flight(@NotNull ProjectileView view, @NotNull VisualSprite sprite, @Nullable ImpactSprite impact) {
            this.view   = view;
            this.flight = view.getFlight();

            this.sprite = sprite;
            this.impact = impact;

            this.x = view.getX();
            this.y = view.getY();

            this.impactTick = NO_TICK;
        }

        private boolean isFlying() {
            return this.view.getFlight() == this.flight && this.impactTick == NO_TICK;
        }

        private boolean hasPlayed(int tick) {
            ImpactSprite played = this.impact;

            return this.impactTick != NO_TICK && (played == null || played.selectFrame(tick - this.impactTick) == NO_FRAME);
        }
    }

    private final @NotNull Canvas canvas;
    private final @NotNull GameView view;
    private final @NotNull VisualSprites sprites;
    private final @NotNull Function<@NotNull VisualType, @Nullable ImpactSprite> impacts;

    private final @NotNull TeamColorTextures textures;

    private final @NotNull List<@NotNull Flight> flights;
    private int seenTick;

    /**
     * Creates a {@link ProjectileSpriteLayer} instance; it uploads nothing until it draws.
     *
     * @param canvas  the canvas the layer draws on
     * @param view    the game view
     * @param sprites the sprites of the visual types
     * @param impacts the impact of each projectile visual type, or {@code null} for a flight that ends without one
     */
    public ProjectileSpriteLayer(@NotNull Canvas canvas, @NotNull GameView view, @NotNull VisualSprites sprites,
                                 @NotNull Function<@NotNull VisualType, @Nullable ImpactSprite> impacts) {
        this.canvas  = canvas;
        this.view    = view;
        this.sprites = sprites;
        this.impacts = impacts;

        this.textures = new TeamColorTextures(canvas);

        this.flights  = new ArrayList<>();
        this.seenTick = NO_TICK;
    }

    /**
     * @return the number of impact effects that play now
     */
    public int getImpactCount() {
        int count = 0;

        for (Flight flight : this.flights) {
            count += flight.impactTick != NO_TICK ? 1 : 0;
        }

        return count;
    }


    /**
     * Draws the layer for a frame: the picture of every projectile the local player sees and the impact effects that play.
     *
     * @param viewport the frame's viewport
     */
    @Override
    public void draw(@NotNull ViewTransform viewport) {
        int tick = this.view.getGameTime();

        if (tick != this.seenTick) {
            this.track(tick);
        }

        Player player = this.view.getLocalPlayer();
        WorldProjection projection = viewport.getProjection();

        for (Flight flight : this.flights) {
            if (player != null && !this.view.isVisible(player, flight.x, flight.y)) {
                continue;
            }

            ImpactSprite impact = flight.impact;

            if (flight.impactTick == NO_TICK) {
                Direction screenDirection = projection.toScreenDirection(flight.view.getHeading());
                int frameIndex = flight.sprite.selectFrame(flight.view.getVisualFrame(), screenDirection);

                this.drawFrame(viewport, flight.sprite.getSheets(), frameIndex, flight.x, flight.y);
            } else if (impact != null) {
                int impactFrame = impact.selectFrame(tick - flight.impactTick);

                if (impactFrame != NO_FRAME) {
                    this.drawFrame(viewport, impact.getSheets(), impactFrame, flight.x, flight.y);
                }
            }
        }
    }

    /**
     * Takes the projectiles of a new tick: a flight that is gone starts its impact at this tick, an impact that played is dropped, and a
     * new flight is added.
     */
    private void track(int tick) {
        List<ProjectileView> projectiles = this.view.getProjectiles();

        this.seenTick = tick;
        this.flights.removeIf(flight -> flight.impactTick != NO_TICK && flight.hasPlayed(tick));

        for (Flight flight : this.flights) {
            if (flight.impactTick != NO_TICK) {
                continue;
            }

            if (flight.isFlying() && projectiles.contains(flight.view)) {
                flight.x = flight.view.getX();
                flight.y = flight.view.getY();
            } else {
                flight.impactTick = tick;
            }
        }

        this.flights.removeIf(flight -> flight.impactTick == tick && flight.impact == null);

        for (ProjectileView projectile : projectiles) {
            VisualType visual = projectile.getVisualType();
            VisualSprite sprite = visual != null ? this.sprites.findSprite(visual) : null;

            if (visual != null && sprite != null && this.findFlying(projectile) == null) {
                this.flights.add(new Flight(projectile, sprite, this.impacts.apply(visual)));
            }
        }
    }

    private @Nullable Flight findFlying(@NotNull ProjectileView projectile) {
        for (Flight flight : this.flights) {
            if (flight.view == projectile && flight.isFlying()) {
                return flight;
            }
        }

        return null;
    }

    private void drawFrame(@NotNull ViewTransform viewport, @NotNull DetailSet<SpriteSheet> sheets, int frameIndex, int x, int y) {
        SpriteSheet sheet = sheets.getResource();

        if (sheet.getColor().getFormat() != PixelFormat.RGBA_8888) {
            return;
        }

        WorldProjection projection = viewport.getProjection();
        SpriteFrame frame = sheet.getFrame(frameIndex);
        float zoom = viewport.getZoom();
        float left = viewport.toScreenX(projection.toProjectedX(x, y) - sheet.getAnchorX() + frame.getX());
        float top = viewport.toScreenY(projection.toProjectedY(x, y) - sheet.getAnchorY() + frame.getY());
        float width = frame.getWidth() * zoom;
        float height = frame.getHeight() * zoom;

        if (frame.getWidth() == 0 || frame.getHeight() == 0 ||
            left + width < 0 || top + height < 0 || left > viewport.getWidth() || top > viewport.getHeight()) {
            return;
        }

        SpriteSheet drawn = sheets.find(this.canvas.getPixelScale() * zoom);

        this.canvas.drawTexture(this.textures.getTexture(drawn, frameIndex, TeamColorTextures.NO_TEAM_COLOR), left, top, width, height, OPAQUE_WHITE);
    }


    /**
     * Disposes resources: releases the uploaded frame textures.
     */
    @Override
    public void close() {
        this.textures.close();
    }
}
