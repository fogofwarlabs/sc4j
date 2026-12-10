package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Keeps the rally points of producing units and sends the units they make there ({@link #sendToRallyPoint}). A game without rally points gets
 * {@link NoRallyPoints}.
 * <p>
 * A rally point is a point or a unit ({@link #setRallyTarget}). The point of a unit target is the unit's position; a target that left the game
 * leaves the point where it was last set.
 * <p>
 * Positions are world units.
 * <p>
 * Determinism contract: the operations change only the named producer's rally point or the sent unit's orders, draw no random value and allocate
 * nothing.
 */
public interface RallyPoints extends GameSystem {
    /**
     * The key of the rally points.
     */
    @NotNull SystemKey<RallyPoints> KEY = SystemKey.of("rally-points", RallyPoints.class);

    /**
     * Reads the rally point of a producer.
     *
     * @param producer the producing unit
     * @param point    receives the rally point
     * @return {@code true} if the producer has a rally point and it was written, {@code false} otherwise
     */
    boolean getRallyPoint(@NotNull Unit producer, @NotNull MutablePoint point);

    /**
     * Finds the unit a producer's rally point targets.
     *
     * @param producer the producing unit
     * @return the target unit, or {@code null} if the producer has no rally point, a point rally point or a target that left the game
     */
    @Nullable Unit findRallyTarget(@NotNull Unit producer);


    /**
     * Checks whether a producer may have a rally point, for the producer's owner.
     *
     * @param producer the producing unit
     * @return {@link ActionVerdict#ALLOWED} if a rally point can be set, else why not
     */
    @NotNull ActionVerdict checkRallyPoint(@NotNull Unit producer);

    /**
     * Sets the rally point of a producer after checking it ({@link #checkRallyPoint}).
     *
     * @param producer the producing unit
     * @param x        the x coordinate of the rally point
     * @param y        the y coordinate of the rally point
     * @return {@link ActionVerdict#ALLOWED} if the rally point was set, else why not, and nothing changed
     */
    @NotNull ActionVerdict setRallyPoint(@NotNull Unit producer, int x, int y);

    /**
     * Sets the rally point of a producer to a unit after checking it ({@link #checkRallyPoint}).
     *
     * @param producer the producing unit
     * @param target   the target unit
     * @return {@link ActionVerdict#ALLOWED} if the rally point was set, else why not, and nothing changed
     */
    @NotNull ActionVerdict setRallyTarget(@NotNull Unit producer, @NotNull Unit target);

    /**
     * Removes the rally point of a producer.
     *
     * @param producer the producing unit
     */
    void clearRallyPoint(@NotNull Unit producer);

    /**
     * Sends a unit a producer made to the producer's rally point, if it has one.
     *
     * @param producer the producing unit
     * @param unit     the unit it made
     */
    void sendToRallyPoint(@NotNull Unit producer, @NotNull Unit unit);
}
