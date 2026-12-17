package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Builds buildings with workers: a worker gets the order to construct a building at a site, walks there and places it by the placement rules
 * ({@link #getPlacementRules()}). The building stands under construction until the system's tick phase completes it or the construction is
 * cancelled. Commands and computer players order and cancel constructions through the player actions
 * ({@link PlayerActions}), which pass the request of the action
 * ({@link #orderConstruction(ActionRequest, Unit, UnitType, int, int, OrderType)}, {@link #cancelConstruction(ActionRequest, Unit)}).
 * <p>
 * The interface covers the state of the constructions (types, buildings, times, costs), their checks and their orders. The build-order steps
 * are optional ({@link #findSteps()}): the build order behavior ({@link BuildBehavior}) needs them; a game whose workers build by orders of its
 * own leaves them out.
 * <p>
 * {@link #checkConstruction} decides whether a worker may build a type, with the site's verdict when a site is named. Whether the order checks
 * the site as well is up to the implementation ({@link #isSiteCheckedOnOrder()}). A game without a construction system gets
 * {@link NoConstruction}.
 * <p>
 * Positions are world units; a site is the center of the building's footprint.
 * <p>
 * Determinism contract: a placement checks the building, then spends its cost, and changes nothing when the check fails;
 * {@link #cancelConstruction(Unit)} refunds the implementation's documented share; an operation with a preview request changes nothing; the
 * operations draw no random value and allocate nothing. The queries and checks change nothing.
 * <p>
 * The engine default ({@link StandardConstructionSystem}) is also a {@link TickPhase} that the mod lists by the system's key. A game that runs
 * this step inside the sequence of another system implements the interface alone and calls its implementation from there.
 */
public interface ConstructionSystem extends GameSystem {
    /**
     * The key of the construction system.
     */
    @NotNull SystemKey<ConstructionSystem> KEY = SystemKey.of("construction", ConstructionSystem.class);

    /**
     * @return the rules of where buildings may stand
     */
    @NotNull PlacementRules getPlacementRules();

    /**
     * Returns the building type a worker is ordered to construct.
     *
     * @param worker the worker
     * @return the building type, or {@code null} for none
     */
    @Nullable UnitType getConstructionType(@NotNull Unit worker);

    /**
     * Returns the building a worker constructs.
     *
     * @param worker the worker
     * @return the building, or {@code null} if the worker has placed none or it left the game
     */
    @Nullable Unit getConstructedBuilding(@NotNull Unit worker);

    /**
     * Returns the ticks a building under construction still needs.
     *
     * @param building the building
     * @return the remaining ticks, {@code 0} for a unit that is not under construction
     */
    int getConstructionRemainingTime(@NotNull Unit building);

    /**
     * Returns the total ticks of the construction of a building.
     *
     * @param building the building
     * @return the ticks of the construction, {@code 0} for a unit that is not under construction
     */
    int getConstructionTotalTime(@NotNull Unit building);

    /**
     * Returns what constructing a building type costs.
     *
     * @param type the building type
     * @return the cost
     */
    @NotNull ResourceCost getCost(@NotNull UnitType type);

    /**
     * Checks whether an order to construct checks the site ({@link #orderConstruction}). If so, the order applies
     * {@link #checkConstruction(Unit, UnitType, int, int)}; otherwise it checks the worker and the type, and the site is checked when the building
     * is placed.
     * <p>
     * The default returns {@code false}: the site is checked when the worker places the building.
     *
     * @return {@code true} if an order checks the site, {@code false} otherwise
     */
    default boolean isSiteCheckedOnOrder() {
        return false;
    }


    /**
     * Checks whether a worker may construct a building type for its owner, wherever its site is, by the rules {@link #orderConstruction} applies.
     *
     * @param worker the worker
     * @param type   the building type
     * @return {@link ActionVerdict#ALLOWED} if the worker may construct the type, else why not
     */
    @NotNull ActionVerdict checkConstruction(@NotNull Unit worker, @NotNull UnitType type);

    /**
     * Checks whether a worker may construct a building type at a site: {@link #checkConstruction(Unit, UnitType)}, then the site by the placement
     * rules with the worker as builder, as the placement of the building checks it ({@link ConstructionSteps}).
     *
     * @param worker the worker
     * @param type   the building type
     * @param x      the x coordinate of the site's center
     * @param y      the y coordinate of the site's center
     * @return {@link ActionVerdict#ALLOWED} if the building could be placed there now, else why not
     */
    @NotNull ActionVerdict checkConstruction(@NotNull Unit worker, @NotNull UnitType type, int x, int y);

    /**
     * Checks whether a worker is close enough to a building site to place the building.
     *
     * @param worker the worker
     * @param type   the building type
     * @param x      the x coordinate of the site's center
     * @param y      the y coordinate of the site's center
     * @param reach  the largest distance in world units between the worker and the footprint
     * @return {@code true} if the worker is within the reach of the footprint, {@code false} otherwise
     */
    boolean isNearSite(@NotNull Unit worker, @NotNull UnitType type, int x, int y, int reach);

    /**
     * Orders a worker to construct a building at a site with the order the system chooses
     * ({@link #orderConstruction(ActionRequest, Unit, UnitType, int, int, OrderType)} without requested order).
     *
     * @param request the request of the order: the issuing player, the command that carries it and whether it is a preview
     * @param worker  the worker
     * @param type    the building type
     * @param x       the x coordinate of the site's center
     * @param y       the y coordinate of the site's center
     * @return {@link ActionVerdict#ALLOWED} if the worker got the order (or would get it, for a preview), else why not, and nothing changed
     */
    default @NotNull ActionVerdict orderConstruction(@NotNull ActionRequest request, @NotNull Unit worker, @NotNull UnitType type, int x, int y) {
        return this.orderConstruction(request, worker, type, x, y, null);
    }

    /**
     * Orders a worker to construct a building at a site after checking it ({@link #checkConstruction(Unit, UnitType)}, with the site if
     * {@link #isSiteCheckedOnOrder()}). The worker goes there and places the building; the cost is spent at the placement. The build order is
     * issued with the request and the building type as target operand. A preview request ({@link ActionRequest#isPreview()}) is only checked and
     * changes nothing.
     * <p>
     * The build order is the order the request asks for or, without one, the order the system chooses. The system gives the worker that order
     * or refuses it.
     *
     * @param request   the request of the order: the issuing player, the command that carries it and whether it is a preview
     * @param worker    the worker
     * @param type      the building type
     * @param x         the x coordinate of the site's center
     * @param y         the y coordinate of the site's center
     * @param orderType the order the request asks the worker to construct with, or {@code null} for the order the system chooses
     * @return {@link ActionVerdict#ALLOWED} if the worker got the order (or would get it, for a preview), else why not, and nothing changed
     */
    @NotNull ActionVerdict orderConstruction(@NotNull ActionRequest request,
                                             @NotNull Unit worker, @NotNull UnitType type, int x, int y,
                                             @Nullable OrderType orderType);

    /**
     * Cancels the construction of a building under construction: the owner gets a share of its cost back and the building leaves the game.
     *
     * @param building the building
     * @return {@code true} if the construction was cancelled, {@code false} if the unit is not under construction
     */
    boolean cancelConstruction(@NotNull Unit building);

    /**
     * Cancels the construction of a building for the request of an action ({@link PlayerActions#cancel} for
     * a building under construction), which has checked that the request's player owns the building. A preview request
     * ({@link ActionRequest#isPreview()}) is only checked and changes nothing. A game whose construction rules depend on the command that carries
     * the request overrides this method.
     * <p>
     * The default answers a preview by whether the building is under construction ({@link UnitLifecycleState#UNDER_CONSTRUCTION}) and cancels
     * the construction of an executing request ({@link #cancelConstruction(Unit)}).
     *
     * @param request  the request of the action: the issuing player, the command that carries it and whether it is a preview
     * @param building the building
     * @return {@link ActionVerdict#ALLOWED} if the construction was cancelled (or would be), {@link ActionVerdict#INVALID_TARGET} if none runs, else why not
     */
    default @NotNull ActionVerdict cancelConstruction(@NotNull ActionRequest request, @NotNull Unit building) {
        if (request.isPreview()) {
            return building.getLifecycleState() == UnitLifecycleState.UNDER_CONSTRUCTION ? ActionVerdict.ALLOWED : ActionVerdict.INVALID_TARGET;
        }

        return this.cancelConstruction(building) ? ActionVerdict.ALLOWED : ActionVerdict.INVALID_TARGET;
    }


    /**
     * Finds the steps of a worker's build order this system carries out.
     * <p>
     * The default returns {@code null}.
     *
     * @return the build-order steps, or {@code null} if the system carries out none
     */
    default @Nullable ConstructionSteps findSteps() {
        return null;
    }

    /**
     * Returns the steps of a worker's build order this system carries out.
     *
     * @return the build-order steps
     * @throws IllegalStateException if the system carries out no build-order steps
     */
    default @NotNull ConstructionSteps requireSteps() {
        ConstructionSteps steps = this.findSteps();

        if (steps == null) {
            throw Exceptions.newIllegalStateException("The construction system {0} carries out no build-order steps.", this.getClass().getName());
        }

        return steps;
    }
}
