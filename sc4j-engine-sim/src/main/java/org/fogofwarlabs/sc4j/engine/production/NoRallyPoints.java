package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Implements {@link RallyPoints} for a game without rally points: setting one returns {@link ActionVerdict#UNSUPPORTED}. Keeps no state.
 */
public final class NoRallyPoints implements RallyPoints {
    /**
     * Creates a {@link NoRallyPoints} instance.
     */
    public NoRallyPoints() {
    }

    /**
     * Reads the rally point of a producer.
     *
     * @param producer the producing unit
     * @param point    receives the rally point
     * @return {@code false}: no producer has a rally point
     */
    @Override
    public boolean getRallyPoint(@NotNull Unit producer, @NotNull MutablePoint point) {
        return false;
    }

    /**
     * Finds the unit a producer's rally point targets.
     *
     * @param producer the producing unit
     * @return {@code null}: no producer has a rally point
     */
    @Override
    public @Nullable Unit findRallyTarget(@NotNull Unit producer) {
        return null;
    }


    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Uses nothing.
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
    }

    /**
     * Checks whether a producer may have a rally point, for the producer's owner.
     *
     * @param producer the producing unit
     * @return {@link ActionVerdict#UNSUPPORTED}: no producer has a rally point
     */
    @Override
    public @NotNull ActionVerdict checkRallyPoint(@NotNull Unit producer) {
        return ActionVerdict.UNSUPPORTED;
    }

    /**
     * Sets the rally point of a producer after checking it ({@link #checkRallyPoint}).
     *
     * @param producer the producing unit
     * @param x        the x coordinate of the rally point
     * @param y        the y coordinate of the rally point
     * @return {@link ActionVerdict#UNSUPPORTED}: no producer has a rally point
     */
    @Override
    public @NotNull ActionVerdict setRallyPoint(@NotNull Unit producer, int x, int y) {
        return ActionVerdict.UNSUPPORTED;
    }

    /**
     * Sets the rally point of a producer to a unit after checking it ({@link #checkRallyPoint}).
     *
     * @param producer the producing unit
     * @param target   the target unit
     * @return {@link ActionVerdict#UNSUPPORTED}: no producer has a rally point
     */
    @Override
    public @NotNull ActionVerdict setRallyTarget(@NotNull Unit producer, @NotNull Unit target) {
        return ActionVerdict.UNSUPPORTED;
    }

    /**
     * Removes the rally point of a producer.
     * <p>
     * Does nothing.
     *
     * @param producer the producing unit
     */
    @Override
    public void clearRallyPoint(@NotNull Unit producer) {
    }

    /**
     * Sends a unit a producer made to the producer's rally point, if it has one.
     * <p>
     * Does nothing.
     *
     * @param producer the producing unit
     * @param unit     the unit it made
     */
    @Override
    public void sendToRallyPoint(@NotNull Unit producer, @NotNull Unit unit) {
    }
}
