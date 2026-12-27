package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Transforms units in place into the target types of the transformations their types list ({@link UnitProperties#TRANSFORMATIONS}), one
 * transformation at a time per unit. Commands and computer players start and cancel transformations through the player actions
 * ({@link PlayerActions#transform}, {@link PlayerActions#cancelTransformation}), which pass the request of the action
 * ({@link #startTransformation(ActionRequest, Unit, UnitType)}, {@link #cancelTransformation(ActionRequest, Unit)}). A start spends the cost of
 * the transformation; a cancel turns the unit back into the type it had and refunds the cost. A transforming unit stays complete.
 * <p>
 * {@link #checkTransformation} holds the start rules that {@link #startTransformation(Unit, UnitType)} applies; previews ask it too.
 * <p>
 * The system is optional: a game without transformations registers none, and the player actions and the other systems find it with
 * {@link Game#findSystem}. The engine default ({@link StandardTransformationSystem}) is also a {@link TickPhase} that the mod lists by the
 * system's key.
 * <p>
 * Determinism contract: a start checks the transformation, then spends its cost, and changes nothing when the check fails;
 * {@link #cancelTransformation(Unit)} refunds the implementation's documented share; an operation with a preview request changes nothing; the
 * operations draw no random value and allocate nothing. The queries and checks change nothing.
 * <p>
 * Events: an implementation asks before a start, previews included ({@link TransformationStartingEvent}), and announces each start
 * ({@link TransformationStartedEvent}), each completed transformation ({@link TransformationCompletedEvent}) and each cancel
 * ({@link TransformationCancelledEvent}).
 */
public interface TransformationSystem extends GameSystem {
    /**
     * The key of the transformation system.
     */
    @NotNull SystemKey<TransformationSystem> KEY = SystemKey.of("transformation", TransformationSystem.class);

    /**
     * Checks whether a unit runs a transformation.
     *
     * @param unit the unit
     * @return {@code true} if the unit transforms, {@code false} otherwise
     */
    boolean isTransforming(@NotNull Unit unit);

    /**
     * Finds the transformation a unit runs.
     *
     * @param unit the unit
     * @return the transformation, or {@code null} if the unit runs none
     */
    @Nullable Transformation findRunningTransformation(@NotNull Unit unit);

    /**
     * Returns the ticks a unit's transformation still needs.
     *
     * @param unit the unit
     * @return the remaining ticks, {@code 0} without transformation
     */
    int getRemainingTime(@NotNull Unit unit);

    /**
     * Sets the ticks a unit's transformation still needs. Changes nothing for a unit that runs no transformation. An implementation that keeps
     * no remaining time throws {@link UnsupportedOperationException}.
     *
     * @param unit the unit
     * @param time the remaining ticks, {@code 0} or more
     * @throws IllegalArgumentException      if the ticks are negative
     * @throws UnsupportedOperationException if the implementation keeps no remaining time
     */
    void setRemainingTime(@NotNull Unit unit, int time);


    /**
     * Checks whether a unit may start transforming into a unit type for its owner, by the rules {@link #startTransformation} applies.
     *
     * @param unit the unit
     * @param type the target type of one of the transformations of the unit's type
     * @return {@link ActionVerdict#ALLOWED} if the transformation would start, else why not
     */
    @NotNull ActionVerdict checkTransformation(@NotNull Unit unit, @NotNull UnitType type);

    /**
     * Starts transforming a unit into a unit type after checking it ({@link #checkTransformation}) and spending its cost.
     *
     * @param unit the unit
     * @param type the target type of one of the transformations of the unit's type
     * @return {@link ActionVerdict#ALLOWED} if the transformation started, else why not, and nothing changed
     */
    @NotNull ActionVerdict startTransformation(@NotNull Unit unit, @NotNull UnitType type);

    /**
     * Starts transforming a unit into a unit type for the request of an action ({@link PlayerActions#transform}), which has checked that the
     * request's player owns the unit. A preview request ({@link ActionRequest#isPreview()}) is only checked and changes nothing. A game whose
     * transformation rules depend on the command that carries the request overrides this method.
     * <p>
     * The default checks a preview ({@link #checkTransformation}) and starts the transformation of an executing request
     * ({@link #startTransformation(Unit, UnitType)}).
     *
     * @param request the request of the action: the issuing player, the command that carries it and whether it is a preview
     * @param unit    the unit
     * @param type    the target type of one of the transformations of the unit's type
     * @return {@link ActionVerdict#ALLOWED} if the transformation started (or would start, for a preview), else why not, and nothing changed
     */
    default @NotNull ActionVerdict startTransformation(@NotNull ActionRequest request, @NotNull Unit unit, @NotNull UnitType type) {
        return request.isPreview() ? this.checkTransformation(unit, type) : this.startTransformation(unit, type);
    }

    /**
     * Cancels the transformation of a unit: the unit becomes the type it had before the transformation started.
     *
     * @param unit the unit
     * @return {@code true} if a transformation was cancelled, {@code false} if the unit runs none
     */
    boolean cancelTransformation(@NotNull Unit unit);

    /**
     * Cancels the transformation of a unit for the request of an action ({@link PlayerActions#cancelTransformation}), which has checked that the
     * request's player owns the unit. A preview request ({@link ActionRequest#isPreview()}) is only checked and changes nothing. A game whose
     * transformation rules depend on the command that carries the request overrides this method.
     * <p>
     * The default answers a preview by whether the unit transforms ({@link #isTransforming}) and cancels the transformation of an executing
     * request ({@link #cancelTransformation(Unit)}).
     *
     * @param request the request of the action: the issuing player, the command that carries it and whether it is a preview
     * @param unit    the unit
     * @return {@link ActionVerdict#ALLOWED} if the transformation was cancelled (or would be), {@link ActionVerdict#INVALID_TARGET} if none runs
     */
    default @NotNull ActionVerdict cancelTransformation(@NotNull ActionRequest request, @NotNull Unit unit) {
        if (request.isPreview()) {
            return this.isTransforming(unit) ? ActionVerdict.ALLOWED : ActionVerdict.INVALID_TARGET;
        }

        return this.cancelTransformation(unit) ? ActionVerdict.ALLOWED : ActionVerdict.INVALID_TARGET;
    }
}
