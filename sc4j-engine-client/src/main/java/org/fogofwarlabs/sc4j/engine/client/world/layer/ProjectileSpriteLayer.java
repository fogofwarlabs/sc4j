package org.fogofwarlabs.sc4j.engine.client.world.layer;

import org.fogofwarlabs.sc4j.engine.client.camera.ViewTransform;
import org.fogofwarlabs.sc4j.engine.client.display.DetailSet;
import org.fogofwarlabs.sc4j.engine.client.projection.WorldProjection;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.material.SpriteMaterial;
import org.fogofwarlabs.sc4j.engine.client.render.residency.ResidentSheet;
import org.fogofwarlabs.sc4j.engine.client.render.sprite.SpriteDraw;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.view.ProjectileView;
import org.fogofwarlabs.sc4j.engine.client.world.sprite.ImpactSprite;
import org.fogofwarlabs.sc4j.engine.client.world.sprite.SpriteDrawer;
import org.fogofwarlabs.sc4j.engine.client.world.sprite.VisualSprite;
import org.fogofwarlabs.sc4j.engine.client.world.sprite.VisualSprites;
import org.fogofwarlabs.sc4j.engine.content.type.VisualType;
import org.fogofwarlabs.sc4j.engine.entity.Projectile;
import org.fogofwarlabs.sc4j.engine.event.Delivery;
import org.fogofwarlabs.sc4j.engine.event.PresentationEventBus;
import org.fogofwarlabs.sc4j.engine.event.PresentationListener;
import org.fogofwarlabs.sc4j.engine.event.Subscription;
import org.fogofwarlabs.sc4j.engine.movement.Direction;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.projectile.ProjectileEndedEvent;
import org.fogofwarlabs.sc4j.engine.projectile.ProjectileLaunchedEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Engine default projectile {@link WorldLayer} with sprites, drawn over the units: draws the projectiles the viewed player sees as frames of their
 * visuals' {@link VisualSprite}s, by their heading turned to the screen and anchored at their ground position, through a {@link SpriteDrawer} of
 * the default stages with each sprite's material, without team colour. Without a viewed player every projectile is drawn.
 * <p>
 * The layer hears the predicted projectile events of a presentation bus ({@link PresentationEventBus}, {@link Delivery#PREDICTED}): a launch
 * ({@link ProjectileLaunchedEvent}) adds the flight of a projectile still in flight at the play step, and an end ({@link ProjectileEndedEvent})
 * plays the {@link ImpactSprite} of its visual type once at the position it names. A retracted launch drops its flight, a retracted end lets the
 * flight go on, and a resync takes the projectiles in flight from the game view.
 * <p>
 * A projectile without sprite, with a sheet that is not resident yet or with an indexed colour layer is not drawn.
 */
public final class ProjectileSpriteLayer implements WorldLayer, AutoCloseable {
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

    /**
     * Adds and drops flights.
     */
    private final class LaunchListener implements PresentationListener<ProjectileLaunchedEvent> {
        /**
         * Called at a play step with an event of a tick that ran.
         * <p>
         * Adds the flight of the launched projectile if it is still in flight.
         *
         * @param event the event
         */
        @Override
        public void onEvent(@NotNull ProjectileLaunchedEvent event) {
            ProjectileSpriteLayer layer = ProjectileSpriteLayer.this;
            ProjectileView projectile = layer.findView(event.getProjectile());

            if (projectile != null) {
                layer.addFlight(projectile);
            }
        }

        /**
         * Called when a rollback took back a predicted event the listener received, or changed it; the changed event comes anew.
         * <p>
         * Drops the latest flight of the projectile.
         *
         * @param event the event the listener received
         */
        @Override
        public void onRetracted(@NotNull ProjectileLaunchedEvent event) {
            ProjectileSpriteLayer layer = ProjectileSpriteLayer.this;
            int index = layer.findLatest(event.getProjectile());

            if (index >= 0) {
                layer.flights.remove(index);
            }
        }

        /**
         * Called when the shown course jumped.
         * <p>
         * Drops every flight and impact and adds the flights of the projectiles in flight.
         */
        @Override
        public void onResync() {
            ProjectileSpriteLayer layer = ProjectileSpriteLayer.this;

            layer.flights.clear();

            for (ProjectileView projectile : layer.view.getProjectiles()) {
                layer.addFlight(projectile);
            }
        }
    }

    /**
     * Starts and takes back impacts.
     */
    private final class EndListener implements PresentationListener<ProjectileEndedEvent> {
        /**
         * Called at a play step with an event of a tick that ran.
         * <p>
         * Starts the impact of the projectile's flight at the position of the event, or drops a flight without impact.
         *
         * @param event the event
         */
        @Override
        public void onEvent(@NotNull ProjectileEndedEvent event) {
            ProjectileSpriteLayer layer = ProjectileSpriteLayer.this;
            int index = layer.findLatest(event.getProjectile());

            if (index < 0) {
                return;
            }

            Flight flight = layer.flights.get(index);

            if (flight.impactTick != NO_TICK) {
                return;
            }

            flight.x          = event.getX();
            flight.y          = event.getY();
            flight.impactTick = layer.view.getGameTime();

            if (flight.impact == null) {
                layer.flights.remove(index);
            }
        }

        /**
         * Called when a rollback took back a predicted event the listener received, or changed it; the changed event comes anew.
         * <p>
         * Lets the projectile's flight go on while the projectile is in flight.
         *
         * @param event the event the listener received
         */
        @Override
        public void onRetracted(@NotNull ProjectileEndedEvent event) {
            ProjectileSpriteLayer layer = ProjectileSpriteLayer.this;
            Projectile projectile = event.getProjectile();
            int index = layer.findLatest(projectile);
            Flight flight = index >= 0 ? layer.flights.get(index) : null;

            if (flight != null && flight.impactTick != NO_TICK) {
                layer.flights.remove(index);
            }

            if (flight == null || flight.impactTick != NO_TICK) {
                ProjectileView flying = layer.findView(projectile);

                if (flying != null) {
                    layer.addFlight(flying);
                }
            }
        }
    }


    private final @NotNull GameView view;
    private final @NotNull VisualSprites sprites;
    private final @NotNull Function<@NotNull VisualType, @Nullable ImpactSprite> impacts;

    private final @NotNull SpriteDrawer drawer;
    private final @NotNull SpriteDraw draw;

    private final @NotNull List<@NotNull Flight> flights;
    private int seenTick;

    private final @NotNull Subscription launches;
    private final @NotNull Subscription ends;

    /**
     * Creates a {@link ProjectileSpriteLayer} instance subscribed to the projectile events of a presentation bus until it is closed; it uploads
     * nothing until it draws.
     *
     * @param canvas  the canvas the layer draws on
     * @param view    the game view
     * @param events  the presentation bus of the shown game
     * @param sprites the sprites of the visual types
     * @param impacts the impact of each projectile visual type, or {@code null} for a flight that ends without one
     */
    public ProjectileSpriteLayer(@NotNull Canvas canvas, @NotNull GameView view, @NotNull PresentationEventBus events, @NotNull VisualSprites sprites,
                                 @NotNull Function<@NotNull VisualType, @Nullable ImpactSprite> impacts) {
        this.view    = view;
        this.sprites = sprites;
        this.impacts = impacts;

        this.drawer = new SpriteDrawer(canvas);
        this.draw   = new SpriteDraw();

        this.flights  = new ArrayList<>();
        this.seenTick = NO_TICK;

        this.launches = events.addListener(ProjectileLaunchedEvent.TYPE, new LaunchListener(), Delivery.PREDICTED);
        this.ends     = events.addListener(ProjectileEndedEvent.TYPE, new EndListener(), Delivery.PREDICTED);
    }

    /**
     * @return the number of impact effects that play
     */
    public int getImpactCount() {
        int count = 0;

        for (Flight flight : this.flights) {
            count += flight.impactTick != NO_TICK ? 1 : 0;
        }

        return count;
    }


    /**
     * Draws the layer for a frame: the picture of every projectile the viewed player sees and the impact effects that play.
     *
     * @param viewport the frame's viewport
     */
    @Override
    public void draw(@NotNull ViewTransform viewport) {
        int tick = this.view.getGameTime();

        if (tick != this.seenTick) {
            this.track(tick);
        }

        Player player = this.view.findViewedPlayer();
        WorldProjection projection = viewport.getProjection();

        this.drawer.attach(this.sprites.getPool());

        for (Flight flight : this.flights) {
            if (player != null && !this.view.isVisible(player, flight.x, flight.y)) {
                continue;
            }

            ImpactSprite impact = flight.impact;

            if (flight.impactTick == NO_TICK) {
                Direction screenDirection = projection.toScreenDirection(flight.view.getHeading());
                int frameIndex = flight.sprite.selectFrame(flight.view.getVisualFrame(), screenDirection);

                this.drawFrame(viewport, flight.sprite.getSheets(), flight.sprite.getMaterial(), frameIndex, flight.x, flight.y);
            } else if (impact != null) {
                int impactFrame = impact.selectFrame(tick - flight.impactTick);

                if (impactFrame != NO_FRAME) {
                    this.drawFrame(viewport, impact.getSheets(), impact.getMaterial(), impactFrame, flight.x, flight.y);
                }
            }
        }

        this.drawer.flushStages();
    }

    /**
     * Moves the flights to the positions of a new tick and drops the played impacts and the flights whose pool slot holds another projectile.
     */
    private void track(int tick) {
        List<Flight> tracked = this.flights;

        this.seenTick = tick;

        for (int index = tracked.size() - 1; index >= 0; index--) {
            Flight flight = tracked.get(index);

            if (flight.impactTick != NO_TICK) {
                if (flight.hasPlayed(tick)) {
                    tracked.remove(index);
                }
            } else if (flight.view.getFlight() == flight.flight) {
                flight.x = flight.view.getX();
                flight.y = flight.view.getY();
            } else {
                tracked.remove(index);
            }
        }
    }

    /**
     * Adds the flight of a projectile in flight with a sprite, unless the layer shows it already.
     */
    private void addFlight(@NotNull ProjectileView projectile) {
        VisualType visual = projectile.findVisualType();
        VisualSprite sprite = visual != null ? this.sprites.findSprite(visual) : null;

        for (int index = 0; index < this.flights.size(); index++) {
            Flight flight = this.flights.get(index);

            if (flight.view == projectile && flight.isFlying()) {
                return;
            }
        }

        if (visual != null && sprite != null) {
            this.flights.add(new Flight(projectile, sprite, this.impacts.apply(visual)));
        }
    }

    /**
     * Finds the view of a projectile in flight.
     */
    private @Nullable ProjectileView findView(@NotNull Projectile projectile) {
        for (ProjectileView flying : this.view.getProjectiles()) {
            if (flying.getProjectile() == projectile) {
                return flying;
            }
        }

        return null;
    }

    /**
     * Returns the position of the latest flight of a projectile, {@code -1} for none.
     */
    private int findLatest(@NotNull Projectile projectile) {
        for (int index = this.flights.size() - 1; index >= 0; index--) {
            if (this.flights.get(index).view.getProjectile() == projectile) {
                return index;
            }
        }

        return -1;
    }

    private void drawFrame(@NotNull ViewTransform viewport, @NotNull DetailSet<ResidentSheet> sheets, @NotNull SpriteMaterial material,
                           int frameIndex, int x, int y) {
        this.draw.reset();
        this.drawer.draw(sheets, frameIndex, material, x, y, viewport, this.draw);
    }


    /**
     * Disposes resources: closes the subscriptions. The sheets' textures belong to the sprites ({@link VisualSprites#close}), which the layer
     * does not own.
     */
    @Override
    public void close() {
        this.launches.close();
        this.ends.close();
        this.draw.reset();
    }
}
