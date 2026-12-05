package org.fogofwarlabs.sc4j.engine.client.view;

import org.fogofwarlabs.sc4j.engine.animation.system.AnimationSystem;
import org.fogofwarlabs.sc4j.engine.animation.system.VisualState;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.VisualType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.movement.Direction;
import org.fogofwarlabs.sc4j.engine.movement.DirectionResolution;
import org.fogofwarlabs.sc4j.engine.movement.MotionState;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.spatial.UnitBounds;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Reads the state of one engine unit for the client: the engine default {@link UnitView}. Position, owner and type come from the engine
 * {@link Unit}, the bounds from the game's {@link UnitBounds}, the order from the game's {@link OrderSystem}, heading and motion from the motion
 * state of its movement system (a game without one faces up and stands), the visual from the animation system's visual state. Each facet is
 * created once by its factory on first use and given while it is present.
 */
final class StandardUnitView implements UnitView {
    /**
     * The directions of a unit of a game without movement system, which faces up.
     */
    private static final @NotNull DirectionResolution UNMOVED_DIRECTIONS = new DirectionResolution(4);

    private final @NotNull Game game;
    private final @NotNull Unit unit;

    private final @NotNull UnitBounds bounds;
    private final @NotNull OrderSystem orders;
    private final @Nullable MotionState motion;
    private final @Nullable VisualState visuals;

    private final @NotNull ViewFacet<?> @NotNull [] facets;
    private final @NotNull UnitFacetFactory<?> @NotNull [] factories;

    private final @Nullable UnitFacet @NotNull [] created;
    private final boolean @NotNull [] resolved;

    /**
     * Creates a {@link StandardUnitView} instance with the facets of a game view ({@link StandardGameView#getUnitView}).
     *
     * @param game      the game of the unit
     * @param unit      the unit
     * @param facets    the facets, shared with the game view and not changed
     * @param factories the factory of each facet, shared with the game view and not changed
     */
    StandardUnitView(@NotNull Game game, @NotNull Unit unit,
                     @NotNull ViewFacet<?> @NotNull [] facets, @NotNull UnitFacetFactory<?> @NotNull [] factories) {
        MovementSystem movement = game.findSystem(MovementSystem.KEY);
        AnimationSystem animation = game.findSystem(AnimationSystem.KEY);

        this.game = game;
        this.unit = unit;

        this.bounds  = game.getUnitBounds();
        this.orders  = game.getSystem(OrderSystem.KEY);
        this.motion  = movement != null ? movement.getMotionState() : null;
        this.visuals = animation != null ? animation.findVisuals(Unit.KIND) : null;

        this.facets    = facets;
        this.factories = factories;

        this.created  = new UnitFacet[facets.length];
        this.resolved = new boolean[facets.length];
    }

    /**
     * @return the unit, the identity commands name
     */
    @Override
    public @NotNull Unit getUnit() {
        return this.unit;
    }

    /**
     * @return the unit's type, or {@code null} for a free pool slot
     */
    @Override
    public @Nullable UnitType getType() {
        return this.unit.getType();
    }

    /**
     * @return the owner, or {@code null} for a free pool slot
     */
    @Override
    public @Nullable Player getOwner() {
        return this.unit.getOwner();
    }

    /**
     * @return the world x of the position
     */
    @Override
    public int getX() {
        return this.unit.getPositionX();
    }

    /**
     * @return the world y of the position
     */
    @Override
    public int getY() {
        return this.unit.getPositionY();
    }

    /**
     * @return the left edge of the bounds
     */
    @Override
    public int getLeft() {
        return this.bounds.getLeft(this.unit);
    }

    /**
     * @return the top edge of the bounds
     */
    @Override
    public int getTop() {
        return this.bounds.getTop(this.unit);
    }

    /**
     * @return the right edge of the bounds, inclusive
     */
    @Override
    public int getRight() {
        return this.bounds.getRight(this.unit);
    }

    /**
     * @return the bottom edge of the bounds, inclusive
     */
    @Override
    public int getBottom() {
        return this.bounds.getBottom(this.unit);
    }

    /**
     * @return {@code true} if the unit is placed on the map, {@code false} otherwise
     */
    @Override
    public boolean isPlaced() {
        return this.bounds.isPlaced(this.unit);
    }

    /**
     * @return the current order type, or {@code null} if the unit has no order
     */
    @Override
    public @Nullable OrderType getOrderType() {
        return this.orders.getOrderType(this.unit);
    }

    /**
     * @return the unit the current order aims at, or {@code null} if the order has no target unit
     */
    @Override
    public @Nullable Unit getOrderTarget() {
        return this.orders.getOrderTargetUnit(this.unit);
    }

    /**
     * @return the direction the unit faces, in the resolution of the simulation's motion model; up for a game without movement system
     */
    @Override
    public @NotNull Direction getHeading() {
        MotionState attachedMotion = this.motion;

        return attachedMotion != null ? attachedMotion.getHeading(this.unit) : UNMOVED_DIRECTIONS.get(0);
    }

    /**
     * @return {@code true} if the unit's current speed is above {@code 0}, {@code false} otherwise
     */
    @Override
    public boolean isMoving() {
        MotionState attachedMotion = this.motion;

        return attachedMotion != null && attachedMotion.getCurrentSpeed(this.unit) > 0;
    }

    /**
     * @return the visual type the unit shows, from the visual state of the animation system, or {@code null} for none (a unit drawn as its footprint)
     */
    @Override
    public @Nullable VisualType getVisualType() {
        VisualState attachedVisuals = this.visuals;

        return attachedVisuals != null ? attachedVisuals.getVisualType(this.unit) : null;
    }

    /**
     * @return the frame the unit's visual shows, from the visual state of the animation system; the picture's facing row comes from the heading
     */
    @Override
    public int getVisualFrame() {
        VisualState attachedVisuals = this.visuals;

        return attachedVisuals != null ? attachedVisuals.getFrame(this.unit) : 0;
    }

    /**
     * Finds a facet of the unit: the reader of an aspect a system of the game keeps, given while the unit has the aspect.
     * <p>
     * The facet's factory creates the facet on the first call; the facet is given while it is present ({@link UnitFacet#isPresent}).
     *
     * @param <T>   the facet interface
     * @param facet the facet
     * @return the facet, or {@code null} if the game gives no such facet or the unit does not have the aspect now
     */
    @Override
    public <T extends UnitFacet> @Nullable T find(@NotNull ViewFacet<T> facet) {
        for (int index = 0; index < this.facets.length; index++) {
            if (this.facets[index] != facet) {
                continue;
            }

            if (!this.resolved[index]) {
                this.created[index]  = this.factories[index].createFacet(this.game, this.unit);
                this.resolved[index] = true;
            }

            UnitFacet found = this.created[index];

            return found != null && found.isPresent() ? facet.getType().cast(found) : null;
        }

        return null;
    }
}
