package org.fogofwarlabs.sc4j.engine.production;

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
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Builds buildings with workers: a worker gets the order to construct a building at a site, walks there and places it by the placement rules
 * ({@link #getPlacementRules()}). The building stands under construction until the system's tick phase completes it or the construction is
 * cancelled. Commands and computer players order and cancel constructions through the player actions
 * ({@link PlayerActions}), which pass the request of the action
 * ({@link #orderConstruction(ActionRequest, Unit, UnitType, int, int, OrderType, boolean)}, {@link #cancelConstruction(ActionRequest, Unit)}).
 * <p>
 * A construction is an ordinary order: the build order's target point is the site and its operand the building type
 * ({@link #findConstructionType}). The interface covers the state of the constructions (types, buildings, times, costs), their checks, their
 * orders and the steps of the build order ({@link #placeBuilding}, {@link #attachBuilder}, {@link #detachBuilder}), which the build order behavior
 * ({@link BuildBehavior}) carries out. An implementation whose workers build by steps of its own throws {@link UnsupportedOperationException}
 * from the steps it does not carry out.
 * <p>
 * {@link #checkConstruction} decides whether a worker may build a type, with the site's verdict when a site is named; an order checks the site.
 * A game without a construction system gets {@link NoConstruction}.
 * <p>
 * Positions are world units; a site is the center of the building's footprint.
 * <p>
 * Events: an implementation announces each placed building ({@link ConstructionStartedEvent}), each completed construction
 * ({@link ConstructionCompletedEvent}) and each cancelled construction ({@link ConstructionCancelledEvent}). An implementation that advances
 * constructions by ticks asks before each advance ({@link ConstructionAdvancingEvent}).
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
    @NotNull SystemKey<ConstructionSystem> KEY = SystemKey.of("construction", ConstructionSystem.class, NoConstruction::new);

    /**
     * @return the rules of where buildings may stand
     */
    @NotNull PlacementRules getPlacementRules();

    /**
     * Finds the building type of a worker's current construction order: the operand of its build order.
     *
     * @param worker the worker
     * @return the building type, or {@code null} if the worker's current order constructs nothing
     */
    @Nullable UnitType findConstructionType(@NotNull Unit worker);

    /**
     * Changes the building type of a worker's current construction order: the operand of its build order. Changes nothing for a worker whose
     * current order constructs nothing. An implementation that keeps the building type outside the order operand throws
     * {@link UnsupportedOperationException}.
     *
     * @param worker the worker
     * @param type   the building type
     * @throws UnsupportedOperationException if the implementation keeps the building type outside the order operand
     */
    void setConstructionType(@NotNull Unit worker, @NotNull UnitType type);

    /**
     * Returns the building a worker constructs.
     *
     * @param worker the worker
     * @return the building, or {@code null} if the worker has placed none or it left the game
     */
    @Nullable Unit findConstructedBuilding(@NotNull Unit worker);

    /**
     * Returns the ticks a building under construction still needs.
     *
     * @param building the building
     * @return the remaining ticks, {@code 0} for a unit that is not under construction
     */
    int getConstructionRemainingTime(@NotNull Unit building);

    /**
     * Sets the ticks a building under construction still needs. Changes nothing for a unit that is not under construction. An implementation
     * that keeps no remaining time throws {@link UnsupportedOperationException}.
     *
     * @param building the building
     * @param time     the remaining ticks, {@code 1} or more
     * @throws IllegalArgumentException      if the ticks are below {@code 1}
     * @throws UnsupportedOperationException if the implementation keeps no remaining time
     */
    void setConstructionRemainingTime(@NotNull Unit building, int time);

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
     * Checks whether a worker may construct a building type for its owner, wherever its site is, by the rules {@link #orderConstruction} applies.
     *
     * @param worker the worker
     * @param type   the building type
     * @return {@link ActionVerdict#ALLOWED} if the worker may construct the type, else why not
     */
    @NotNull ActionVerdict checkConstruction(@NotNull Unit worker, @NotNull UnitType type);

    /**
     * Checks whether a worker may construct a building type at a site: {@link #checkConstruction(Unit, UnitType)}, then the site by the placement
     * rules with the worker as builder, as the placement of the building checks it ({@link #placeBuilding}).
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
     * Orders a worker to construct a building at a site with the order the system chooses, in place of its orders
     * ({@link #orderConstruction(ActionRequest, Unit, UnitType, int, int, OrderType, boolean)} without requested order, not queued).
     *
     * @param request the request of the order: the issuing player, the command that carries it and whether it is a preview
     * @param worker  the worker
     * @param type    the building type
     * @param x       the x coordinate of the site's center
     * @param y       the y coordinate of the site's center
     * @return {@link ActionVerdict#ALLOWED} if the worker got the order (or would get it, for a preview), else why not, and nothing changed
     */
    default @NotNull ActionVerdict orderConstruction(@NotNull ActionRequest request, @NotNull Unit worker, @NotNull UnitType type, int x, int y) {
        return this.orderConstruction(request, worker, type, x, y, null, false);
    }

    /**
     * Orders a worker to construct a building at a site after checking the type ({@link #checkConstruction(Unit, UnitType)}) and the site as the
     * worker's owner knows it ({@link PlacementRules#checkSite(Unit, UnitType, int, int, Player)}). The worker goes there and places the building,
     * which checks every unit on the site; the cost is spent at the placement. The build order is issued with the request and the building type as
     * target operand, in place of the worker's orders or queued after them. A queued construction checks its site again when it starts. A preview
     * request ({@link ActionRequest#isPreview()}) is only checked and changes nothing.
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
     * @param queued    whether the order is appended after the worker's orders instead of replacing them
     * @return {@link ActionVerdict#ALLOWED} if the worker got the order (or would get it, for a preview), else why not, and nothing changed
     */
    @NotNull ActionVerdict orderConstruction(@NotNull ActionRequest request,
                                             @NotNull Unit worker, @NotNull UnitType type, int x, int y,
                                             @Nullable OrderType orderType, boolean queued);

    /**
     * Places a building under construction for a worker's owner at a site after checking it ({@link #checkConstruction(Unit, UnitType, int, int)})
     * and spending its cost; the placed building is announced ({@link ConstructionStartedEvent}). A step of the build order.
     *
     * @param worker the worker, the actor of the check
     * @param type   the building type
     * @param x      the x coordinate of the site's center
     * @param y      the y coordinate of the site's center
     * @return the building, or {@code null} if no building is placed
     * @throws UnsupportedOperationException if the implementation carries out no build-order steps
     */
    @Nullable Unit placeBuilding(@NotNull Unit worker, @NotNull UnitType type, int x, int y);

    /**
     * Makes a worker the builder of a building it placed ({@link #findConstructedBuilding}). A step of the build order.
     *
     * @param worker   the worker
     * @param building the building
     * @throws UnsupportedOperationException if the implementation carries out no build-order steps
     */
    void attachBuilder(@NotNull Unit worker, @NotNull Unit building);

    /**
     * Ends a worker's part in the building it constructs: the worker constructs no building ({@link #findConstructedBuilding}). A step of the
     * build order.
     *
     * @param worker the worker
     * @throws UnsupportedOperationException if the implementation carries out no build-order steps
     */
    void detachBuilder(@NotNull Unit worker);

    /**
     * Cancels the construction of a building under construction: the owner gets a share of its cost back, the construction is announced
     * ({@link ConstructionCancelledEvent}) and the building leaves the game.
     *
     * @param building the building
     * @return {@code true} if the construction was cancelled, {@code false} if the unit is not under construction
     */
    boolean cancelConstruction(@NotNull Unit building);

    /**
     * Cancels the construction of a building for the request of an action ({@link PlayerActions#cancelConstruction}), which has checked that
     * the request's player owns the building. A preview request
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
}
