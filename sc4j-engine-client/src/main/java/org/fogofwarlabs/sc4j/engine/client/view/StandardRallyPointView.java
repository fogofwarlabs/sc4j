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
 * Reads the rally point facet of a producer as the engine default {@link RallyPointView}, through the game's {@link RallyPoints}.
 * <p>
 * A rally point on a unit follows the unit only while the producer's owner sees it ({@link VisibilitySystem#isUnitVisible}); otherwise the view
 * keeps the last position it read while the owner saw the target, and shows none if it read none for that target. Without a visibility system
 * the target is always followed.
 */
public class StandardRallyPointView implements RallyPointView {
    /**
     * Creates a {@link StandardRallyPointView} instance for a unit.
     *
     * @param game the game of the unit
     * @param unit the unit
     * @return the created {@link StandardRallyPointView} instance
     */
    public static @NotNull RallyPointView create(@NotNull Game game, @NotNull Unit unit) {
        return new StandardRallyPointView(unit, game.getSystem(RallyPoints.KEY), game.findSystem(VisibilitySystem.KEY));
    }


    private final @NotNull Unit unit;

    private final @NotNull RallyPoints rallyPoints;
    private final @Nullable VisibilitySystem visibility;

    private final @NotNull MutablePoint point;

    private @Nullable Unit seenTarget;
    private int seenX;
    private int seenY;

    /**
     * Creates a {@link StandardRallyPointView} instance for a unit.
     *
     * @param unit        the producer
     * @param rallyPoints the rally points of the game
     * @param visibility  the visibility system of the game, or {@code null} to always follow the target
     */
    protected StandardRallyPointView(@NotNull Unit unit, @NotNull RallyPoints rallyPoints, @Nullable VisibilitySystem visibility) {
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
     * @return the world x of the rally point, {@code 0} if there is none
     */
    @Override
    public int getX() {
        return this.readPoint() ? this.point.getX() : 0;
    }

    /**
     * @return the world y of the rally point, {@code 0} if there is none
     */
    @Override
    public int getY() {
        return this.readPoint() ? this.point.getY() : 0;
    }

    /**
     * Reads the rally point into {@code point}; for a target unit the owner does not see, the position where the view last saw it.
     *
     * @return {@code true} if the producer has a rally point its owner may see, {@code false} otherwise
     */
    private boolean readPoint() {
        if (!this.rallyPoints.getRallyPoint(this.unit, this.point)) {
            return false;
        }

        Unit target = this.rallyPoints.findRallyTarget(this.unit);
        Player owner = this.unit.findOwner();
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
