package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.column.BooleanColumn;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityRefColumn;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.fogofwarlabs.sc4j.engine.order.MutableOrderTarget;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Keeps one rally point per producing unit in unit columns and sends each unit a producer makes there with a rally order: the engine default
 * {@link RallyPoints}. A mod registers it under {@link RallyPoints#KEY} with the order type of its moves; the system declares its unit columns
 * ({@link #declareColumns}).
 * {@snippet :
 * builder.useSystem(RallyPoints.KEY, context -> new StandardRallyPoints(move));
 *}
 * <p>
 * Every unit with an owner may have a rally point, on a point or on any unit. A unit sent to its producer's rally point gets the rally order on
 * the point, or on the target unit at its position ({@link OrderSystem#assignOrder}); a target that left the game leaves the point where it was
 * last set.
 * <p>
 * Determinism contract: the system draws no random value and allocates nothing after it is attached. Its state is in its unit columns, which the
 * unit pool mixes into the state hash.
 */
public final class StandardRallyPoints implements RallyPoints {
    /**
     * The unit column holding whether a producer has a rally point.
     */
    public static final @NotNull ColumnKey<BooleanColumn> RALLY_POINT_SET = ColumnKey.ofBoolean("production.rally-point-set", false,
                                                                                                ColumnReset.ON_ALLOCATE);
    /**
     * The unit column holding the x coordinate of a producer's rally point.
     */
    public static final @NotNull ColumnKey<IntColumn> RALLY_POINT_X = ColumnKey.ofInt("production.rally-point-x", 0, ColumnReset.ON_ALLOCATE);
    /**
     * The unit column holding the y coordinate of a producer's rally point.
     */
    public static final @NotNull ColumnKey<IntColumn> RALLY_POINT_Y = ColumnKey.ofInt("production.rally-point-y", 0, ColumnReset.ON_ALLOCATE);
    /**
     * The unit column holding the reference to the unit a producer's rally point targets.
     */
    public static final @NotNull ColumnKey<EntityRefColumn<Unit>> RALLY_TARGET = EntityRefColumn.key("production.rally-target", Unit.KIND,
                                                                                                     ColumnReset.ON_ALLOCATE);

    private static <T> @NotNull T requireAttached(@Nullable T value) {
        if (value == null) {
            throw Exceptions.newIllegalStateException("The standard rally points are not attached.");
        }

        return value;
    }

    private final @NotNull OrderType rallyOrder;

    private final @NotNull MutableOrderTarget rallyTarget;

    private @Nullable OrderSystem orders;

    private @Nullable BooleanColumn rallyPointsSet;
    private @Nullable IntColumn rallyPointsX;
    private @Nullable IntColumn rallyPointsY;
    private @Nullable EntityRefColumn<Unit> rallyTargets;

    /**
     * Creates a {@link StandardRallyPoints} instance; it is attached to its game afterwards.
     *
     * @param rallyOrder the order a made unit gets towards its producer's rally point
     */
    public StandardRallyPoints(@NotNull OrderType rallyOrder) {
        this.rallyOrder = rallyOrder;

        this.rallyTarget = new MutableOrderTarget();

        this.orders = null;

        this.rallyPointsSet = null;
        this.rallyPointsX   = null;
        this.rallyPointsY   = null;
        this.rallyTargets   = null;
    }

    /**
     * @return the order a made unit gets towards its producer's rally point
     */
    public @NotNull OrderType getRallyOrder() {
        return this.rallyOrder;
    }

    /**
     * Reads the rally point of a producer.
     *
     * @param producer the producing unit
     * @param point    receives the rally point
     * @return {@code true} if the producer has a rally point and it was written, {@code false} otherwise
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean getRallyPoint(@NotNull Unit producer, @NotNull MutablePoint point) {
        int index = producer.getIndex();

        if (!requireAttached(this.rallyPointsSet).get(index)) {
            return false;
        }

        Unit target = requireAttached(this.rallyTargets).get(index);

        if (target != null) {
            point.set(target.getPositionX(), target.getPositionY());
        } else {
            point.set(requireAttached(this.rallyPointsX).get(index), requireAttached(this.rallyPointsY).get(index));
        }

        return true;
    }

    /**
     * Finds the unit a producer's rally point targets.
     *
     * @param producer the producing unit
     * @return the target unit, or {@code null} if the producer has no rally point, a point rally point or a target that left the game
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @Nullable Unit findRallyTarget(@NotNull Unit producer) {
        int index = producer.getIndex();

        return requireAttached(this.rallyPointsSet).get(index) ? requireAttached(this.rallyTargets).get(index) : null;
    }


    /**
     * Declares the columns this system keeps per entity, such as its per-unit state; the game creates them in its pools after the columns of
     * the game definition, in system registration order. Called once per game, after every system is created and before the pools exist; the
     * default declares nothing.
     * <p>
     * Declares the unit columns of the rally points: whether one is set, its coordinates and its target unit.
     *
     * @param registrar receives the columns
     */
    @Override
    public void declareColumns(@NotNull ColumnRegistrar registrar) {
        registrar.addColumn(Unit.KIND, RALLY_POINT_SET);
        registrar.addColumn(Unit.KIND, RALLY_POINT_X);
        registrar.addColumn(Unit.KIND, RALLY_POINT_Y);
        registrar.addColumn(Unit.KIND, RALLY_TARGET);
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Binds the order system and the unit pool with this system's columns.
     *
     * @param game the game
     * @throws IllegalArgumentException if the unit pool lacks a column of this system
     */
    @Override
    public void attach(@NotNull Game game) {
        EntityPool<Unit> pool = game.getPool(Unit.KIND);

        this.orders = game.getSystem(OrderSystem.KEY);

        this.rallyPointsSet = pool.getColumn(RALLY_POINT_SET);
        this.rallyPointsX   = pool.getColumn(RALLY_POINT_X);
        this.rallyPointsY   = pool.getColumn(RALLY_POINT_Y);
        this.rallyTargets   = pool.getColumn(RALLY_TARGET);
    }

    /**
     * Checks whether a producer may have a rally point. The owner of the producer is the player the check is for.
     * <p>
     * Every unit with an owner may have one.
     *
     * @param producer the producing unit
     * @return {@link ActionVerdict#ALLOWED} if a rally point can be set, else {@link ActionVerdict#NOT_OWNED} for a unit without owner
     */
    @Override
    public @NotNull ActionVerdict checkRallyPoint(@NotNull Unit producer) {
        return producer.getOwner() != null ? ActionVerdict.ALLOWED : ActionVerdict.NOT_OWNED;
    }

    /**
     * Sets the rally point of a producer after checking it ({@link #checkRallyPoint}): the units it makes from now on are sent there.
     *
     * @param producer the producing unit
     * @param x        the x coordinate of the rally point
     * @param y        the y coordinate of the rally point
     * @return {@link ActionVerdict#ALLOWED} if the rally point was set, else why not, and nothing changed
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @NotNull ActionVerdict setRallyPoint(@NotNull Unit producer, int x, int y) {
        ActionVerdict verdict = this.checkRallyPoint(producer);

        if (!verdict.isAllowed()) {
            return verdict;
        }

        int index = producer.getIndex();

        requireAttached(this.rallyPointsSet).set(index, true);
        requireAttached(this.rallyPointsX).set(index, x);
        requireAttached(this.rallyPointsY).set(index, y);
        requireAttached(this.rallyTargets).set(index, null);

        return verdict;
    }

    /**
     * Sets the rally point of a producer to a unit after checking it ({@link #checkRallyPoint}): the units it makes from now on are sent to the
     * unit.
     * <p>
     * The rally point keeps the target's position as its point, for when the target leaves the game.
     *
     * @param producer the producing unit
     * @param target   the target unit
     * @return {@link ActionVerdict#ALLOWED} if the rally point was set, else why not, and nothing changed
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @NotNull ActionVerdict setRallyTarget(@NotNull Unit producer, @NotNull Unit target) {
        ActionVerdict verdict = this.checkRallyPoint(producer);

        if (!verdict.isAllowed()) {
            return verdict;
        }

        int index = producer.getIndex();

        requireAttached(this.rallyPointsSet).set(index, true);
        requireAttached(this.rallyPointsX).set(index, target.getPositionX());
        requireAttached(this.rallyPointsY).set(index, target.getPositionY());
        requireAttached(this.rallyTargets).set(index, target);

        return verdict;
    }

    /**
     * Removes the rally point of a producer: the units it makes stay where they appear.
     *
     * @param producer the producing unit
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void clearRallyPoint(@NotNull Unit producer) {
        requireAttached(this.rallyPointsSet).set(producer.getIndex(), false);
        requireAttached(this.rallyTargets).set(producer.getIndex(), null);
    }

    /**
     * Sends a unit a producer made to the producer's rally point, if it has one.
     * <p>
     * The unit gets the rally order on the point, or on the target unit at its position.
     *
     * @param producer the producing unit
     * @param unit     the unit it made
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void sendToRallyPoint(@NotNull Unit producer, @NotNull Unit unit) {
        int index = producer.getIndex();

        if (!requireAttached(this.rallyPointsSet).get(index)) {
            return;
        }

        Unit target = requireAttached(this.rallyTargets).get(index);

        if (target != null) {
            this.rallyTarget.set(target.getPositionX(), target.getPositionY(), target);
        } else {
            this.rallyTarget.setPoint(requireAttached(this.rallyPointsX).get(index), requireAttached(this.rallyPointsY).get(index));
        }

        requireAttached(this.orders).assignOrder(unit, this.rallyOrder, this.rallyTarget);
    }
}
