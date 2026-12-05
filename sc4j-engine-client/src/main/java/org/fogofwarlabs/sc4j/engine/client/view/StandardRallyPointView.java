package org.fogofwarlabs.sc4j.engine.client.view;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.RallyPoints;
import org.fogofwarlabs.sc4j.engine.visibility.VisibilitySystem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Reads the rally point of one engine producer through the game's {@link RallyPoints}: the engine default {@link RallyPointView}.
 * <p>
 * A rally point on a unit follows the unit only while the producer's owner sees it ({@link VisibilitySystem#isUnitVisible}); otherwise the view
 * keeps the point where it last saw the unit, and shows none for a unit it never saw, so that a rally point on an enemy unit tells nothing the
 * owner does not see. A game without visibility system shows the target where it is.
 */
final class StandardRallyPointView implements RallyPointView {
    /**
     * Creates the rally point facet of a unit: a {@link StandardRallyPointView} instance over the game's rally points.
     *
     * @param game the game of the unit
     * @param unit the unit
     * @return the created {@link StandardRallyPointView} instance
     */
    static @NotNull RallyPointView create(@NotNull Game game, @NotNull Unit unit) {
        return new StandardRallyPointView(unit, game.getSystem(RallyPoints.KEY), game.findSystem(VisibilitySystem.KEY));
    }


    private final @NotNull Unit unit;

    private final @NotNull RallyPoints rallyPoints;
    private final @Nullable VisibilitySystem visibility;

    private final @NotNull MutablePoint point;

    private @Nullable Unit seenTarget;
    private int seenX;
    private int seenY;

    private StandardRallyPointView(@NotNull Unit unit, @NotNull RallyPoints rallyPoints, @Nullable VisibilitySystem visibility) {
        this.unit = unit;

        this.rallyPoints = rallyPoints;
        this.visibility  = visibility;

        this.point = new MutablePoint();

        this.seenTarget = null;
        this.seenX      = 0;
        this.seenY      = 0;
    }

    /**
     * @return {@code true} while the producer has a rally point its owner may see, {@code false} otherwise
     */
    @Override
    public boolean isPresent() {
        return this.readPoint();
    }

    /**
     * @return the world x of the rally point, {@code 0} without one
     */
    @Override
    public int getX() {
        return this.readPoint() ? this.point.getX() : 0;
    }

    /**
     * @return the world y of the rally point, {@code 0} without one
     */
    @Override
    public int getY() {
        return this.readPoint() ? this.point.getY() : 0;
    }

    /**
     * Reads the rally point into the point: the point of the rally points, for a target unit its position while the owner sees it, else the
     * position the view last saw it at.
     *
     * @return {@code true} if the producer has a rally point its owner may see, {@code false} otherwise
     */
    private boolean readPoint() {
        if (!this.rallyPoints.getRallyPoint(this.unit, this.point)) {
            return false;
        }

        Unit target = this.rallyPoints.findRallyTarget(this.unit);
        Player owner = this.unit.getOwner();
        VisibilitySystem attachedVisibility = this.visibility;

        if (target == null || owner == null || attachedVisibility == null || attachedVisibility.isUnitVisible(owner, target)) {
            this.seenTarget = target;
            this.seenX      = this.point.getX();
            this.seenY      = this.point.getY();

            return true;
        }

        if (this.seenTarget != target) {
            return false;
        }

        this.point.set(this.seenX, this.seenY);

        return true;
    }
}
