package org.fogofwarlabs.sc4j.engine.client.view;

import org.fogofwarlabs.sc4j.engine.animation.AnimationClip;
import org.fogofwarlabs.sc4j.engine.animation.system.AnimationSystem;
import org.fogofwarlabs.sc4j.engine.animation.system.VisualState;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.movement.Direction;
import org.fogofwarlabs.sc4j.engine.movement.DirectionResolution;
import org.fogofwarlabs.sc4j.engine.movement.MotionState;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.order.QueuedOrder;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.spatial.UnitBounds;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Reads one unit as the engine default {@link UnitView}, through the game's unit type table, {@link UnitBounds}, {@link OrderSystem}, movement and
 * animation systems. Without a movement system the unit faces up and stands.
 */
final class StandardUnitView implements UnitView {
    /**
     * The directions of a unit in a game without movement system.
     */
    private static final @NotNull DirectionResolution UNMOVED_DIRECTIONS = new DirectionResolution(4);

    private final @NotNull Game game;
    private final @NotNull Unit unit;

    private final @NotNull TypeTable<UnitType> unitTypes;
    private final @NotNull UnitBounds bounds;
    private final @NotNull OrderSystem orders;
    private final @Nullable MotionState motion;
    private final @Nullable VisualState visuals;

    private final @NotNull ViewFacet<?> @NotNull [] facets;
    private final @NotNull UnitFacetFactory<?> @NotNull [] factories;

    private final @Nullable UnitFacet @NotNull [] created;
    private final boolean @NotNull [] resolved;

    /**
     * Creates a {@link StandardUnitView} instance with the facets of a game view.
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

        this.unitTypes = game.getContent().getTable(UnitType.KIND);
        this.bounds    = game.getUnitBounds();
        this.orders    = game.getSystem(OrderSystem.KEY);
        this.motion    = movement != null ? movement.findMotionState() : null;
        this.visuals   = animation != null ? animation.findVisuals(Unit.KIND) : null;

        this.facets    = facets;
        this.factories = factories;

        this.created  = new UnitFacet[facets.length];
        this.resolved = new boolean[facets.length];
    }

    /**
     * @return the unit
     */
    @Override
    public @NotNull Unit getUnit() {
        return this.unit;
    }

    /**
     * @return the unit's type, or {@code null} for a free pool slot
     */
    @Override
    public @Nullable UnitType findType() {
        return this.unit.findType();
    }

    /**
     * @return the owner, or {@code null} for a free pool slot
     */
    @Override
    public @Nullable Player findOwner() {
        return this.unit.findOwner();
    }

    /**
     * Checks whether the unit's type holds a tag ({@link UnitProperties#TAGS}).
     *
     * @param tag the tag
     * @return {@code true} if the unit has a type that holds the tag, {@code false} otherwise
     */
    @Override
    public boolean hasTag(@NotNull UnitTag tag) {
        UnitType type = this.unit.findType();

        return type != null && this.unitTypes.has(UnitProperties.TAGS, type, tag);
    }

    /**
     * Finds the movement layer the unit moves on ({@link UnitProperties#MOVEMENT_LAYER}).
     *
     * @return the movement layer, or {@code null} for a free pool slot
     */
    @Override
    public @Nullable MovementLayer findMovementLayer() {
        UnitType type = this.unit.findType();

        return type != null ? this.unitTypes.get(UnitProperties.MOVEMENT_LAYER, type) : null;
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
    public @Nullable OrderType findOrderType() {
        return this.orders.findOrderType(this.unit);
    }

    /**
     * @return the unit the current order aims at, or {@code null} if the order has no target unit
     */
    @Override
    public @Nullable Unit findOrderTarget() {
        return this.orders.findOrderTargetUnit(this.unit);
    }

    /**
     * Returns the orders queued after the current order, first to last ({@link OrderSystem#getQueuedOrders}).
     *
     * @return the queued orders, empty if the unit has none
     */
    @Override
    public @NotNull List<@NotNull QueuedOrder> getQueuedOrders() {
        return this.orders.getQueuedOrderCount(this.unit) > 0 ? this.orders.getQueuedOrders(this.unit) : List.of();
    }

    /**
     * @return the direction the unit faces, in the resolution of the simulation's motion model, up if the game has no movement system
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
     * @return the visual type the unit shows, or {@code null} for none (a unit drawn as its shape)
     */
    @Override
    public @Nullable VisualType findVisualType() {
        VisualState attachedVisuals = this.visuals;

        return attachedVisuals != null ? attachedVisuals.findVisualType(this.unit) : null;
    }

    /**
     * @return the frame the unit's visual shows; the facing row comes from the heading
     */
    @Override
    public int getVisualFrame() {
        VisualState attachedVisuals = this.visuals;

        return attachedVisuals != null ? attachedVisuals.getFrame(this.unit) : 0;
    }

    /**
     * Returns the animation kind the unit plays, which picks the clip whose sheet the frame is drawn from ({@link AnimationClip}).
     *
     * @return the kind of the running or last animation, or {@code null} for none or a kind the view does not know
     */
    @Override
    public @Nullable AnimationKind findAnimationKind() {
        VisualState attachedVisuals = this.visuals;

        return attachedVisuals != null ? attachedVisuals.findAnimationKind(this.unit) : null;
    }

    /**
     * Finds a facet of the unit. The facet's factory creates the facet on the first call; the facet is given while it is present
     * ({@link UnitFacet#isPresent}).
     *
     * @param <T>   the facet interface
     * @param facet the facet
     * @return the facet, or {@code null} if the game gives no such facet or the unit does not have the aspect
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
