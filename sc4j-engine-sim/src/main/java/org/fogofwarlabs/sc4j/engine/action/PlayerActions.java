package org.fogofwarlabs.sc4j.engine.action;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.property.ReferenceListProperty;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameOutcome;
import org.fogofwarlabs.sc4j.engine.game.PlayerOutcome;
import org.fogofwarlabs.sc4j.engine.order.OrderResolver;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.fogofwarlabs.sc4j.engine.order.OrderValidator;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.*;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Executes and checks the actions a player asks of the game: orders to one unit or a group, training, research, upgrades, construction,
 * cancels, rally points and surrender. Commands and computer players act through it alike. Each action checks that the player owns the acting
 * unit; the game's systems check the rest ({@link OrderSystem#checkOrder}, {@link ProductionSystem#checkTraining} and the others). Every action
 * returns its verdict; a refused action changes nothing. The offers list what a unit's type makes ({@link #getTrainingOffers} and the others).
 * <p>
 * Transformations ({@link #transform}, {@link #cancelTransformation}) need the game's optional {@link TransformationSystem}; without one they
 * are {@link ActionVerdict#UNSUPPORTED}.
 * <p>
 * Every action and check takes an {@link ActionRequest}. A command type names itself ({@link ActionRequest#ofCommand}); a computer player and
 * the game's own rules use the player's request without command ({@link #getRequest}). The checks run with the request's preview
 * ({@link ActionRequest#getPreview()}); an action of a preview request is its check and changes nothing. The systems receive the request
 * ({@link OrderValidator}, {@link ProductionSystem#enqueue} and the others).
 * <p>
 * A group order ({@link #issueGroupOrder}) orders each unit of a group on its own, with the order an {@link OrderResolver} chooses and the
 * {@link GroupOrder}, and records the verdict of each unit ({@link GroupVerdicts}). An order the game's own rules chose goes through
 * {@link #assignOrder}, which skips the order validator.
 * <p>
 * The game owns one instance ({@link Game#getPlayerActions()}).
 * <p>
 * An action changes only what its system documents and draws no random value. It allocates nothing, except for a refused order whose
 * requirement is not met, a group larger than every group its verdicts held before, and a group order given while another one runs.
 */
public final class PlayerActions {
    private final @NotNull GameOutcome outcome;
    private final @NotNull ContentDefinition content;

    private final @NotNull ActionRequest @NotNull [] requests;

    private final @NotNull OrderSystem orders;
    private final @NotNull ProductionSystem production;
    private final @NotNull ResearchSystem research;
    private final @NotNull ConstructionSystem construction;
    private final @NotNull RallyPoints rallyPoints;

    private final @Nullable TransformationSystem transformations;

    private final @NotNull GroupOrder groupOrder;

    /**
     * Creates a {@link PlayerActions} instance for a game whose systems and outcome exist.
     *
     * @param game the game
     */
    @ApiStatus.Internal
    public PlayerActions(@NotNull Game game) {
        this.outcome = game.getOutcome();
        this.content = game.getContentDefinition();

        this.requests = game.getPlayers().stream().map(ActionRequest::of).toArray(ActionRequest[]::new);

        this.orders       = game.getSystem(OrderSystem.KEY);
        this.production   = game.getSystem(ProductionSystem.KEY);
        this.research     = game.getSystem(ResearchSystem.KEY);
        this.construction = game.getSystem(ConstructionSystem.KEY);
        this.rallyPoints  = game.getSystem(RallyPoints.KEY);

        this.transformations = game.findSystem(TransformationSystem.KEY);

        this.groupOrder = new GroupOrder();
    }

    /**
     * Returns the request of a player's actions without command, for the actions a computer player or the game's own rules take for the player.
     * Allocates nothing.
     *
     * @param player the player, of the game
     * @return the executing request of the player without command
     * @throws IllegalArgumentException if the player is not a player of the game
     */
    public @NotNull ActionRequest getRequest(@NotNull Player player) {
        int index = player.getIndex();

        if (index < 0 || index >= this.requests.length || this.requests[index].getPlayer() != player) {
            throw Exceptions.newIllegalArgumentException("The player {0} is not a player of the game.", index);
        }

        return this.requests[index];
    }

    /**
     * Returns the unit types a unit trains, as the content of its type lists them ({@link UnitProperties#TRAINS}). {@link #checkTraining} checks
     * an offer. Allocates nothing.
     *
     * @param unit the unit
     * @return the unit types in content order, unmodifiable, empty for a unit without type
     */
    public @NotNull List<@NotNull UnitType> getTrainingOffers(@NotNull Unit unit) {
        return this.getOffers(unit, UnitProperties.TRAINS);
    }

    /**
     * Returns the building types a worker constructs, as the content of its type lists them ({@link UnitProperties#BUILDS}).
     * {@link #checkConstruction(ActionRequest, Unit, UnitType)} checks an offer. Allocates nothing.
     *
     * @param worker the worker
     * @return the building types in content order, unmodifiable, empty for a unit without type
     */
    public @NotNull List<@NotNull UnitType> getConstructionOffers(@NotNull Unit worker) {
        return this.getOffers(worker, UnitProperties.BUILDS);
    }

    /**
     * Returns the techs a unit researches, as the content of its type lists them ({@link UnitProperties#RESEARCHES}). {@link #checkResearch}
     * checks an offer. Allocates nothing.
     *
     * @param unit the unit
     * @return the techs in content order, unmodifiable, empty for a unit without type
     */
    public @NotNull List<@NotNull TechType> getResearchOffers(@NotNull Unit unit) {
        return this.getOffers(unit, UnitProperties.RESEARCHES);
    }

    /**
     * Returns the upgrades a unit researches the levels of, as the content of its type lists them ({@link UnitProperties#UPGRADES}).
     * {@link #checkUpgrade} checks an offer. Allocates nothing.
     *
     * @param unit the unit
     * @return the upgrades in content order, unmodifiable, empty for a unit without type
     */
    public @NotNull List<@NotNull UpgradeType> getUpgradeOffers(@NotNull Unit unit) {
        return this.getOffers(unit, UnitProperties.UPGRADES);
    }

    /**
     * Returns the transformations a unit starts, as the content of its type lists them ({@link UnitProperties#TRANSFORMATIONS}).
     * {@link #checkTransformation} checks the target type of an offer. Allocates nothing.
     *
     * @param unit the unit
     * @return the transformations in content order, unmodifiable, empty for a unit without type
     */
    public @NotNull List<@NotNull Transformation> getTransformationOffers(@NotNull Unit unit) {
        UnitType type = unit.findType();
        List<Transformation> offers = type != null ? this.content.getDefinition(type).get(UnitProperties.TRANSFORMATIONS) : null;

        return offers != null ? offers : List.of();
    }

    private <T extends ContentType> @NotNull List<@NotNull T> getOffers(@NotNull Unit unit, @NotNull ReferenceListProperty<T> property) {
        UnitType type = unit.findType();
        List<T> offers = type != null ? this.content.getDefinition(type).get(property) : null;

        return offers != null ? offers : List.of();
    }


    /**
     * Checks whether a player may give a unit an order: the player owns the unit, then the order system's check of the request's preview
     * ({@link OrderSystem#checkOrder}).
     *
     * @param request   the request of the order
     * @param unit      the unit
     * @param orderType the order type
     * @param target    what the order is aimed at, with its operand
     * @param queued    whether the order would be appended after the unit's orders instead of replacing them
     * @return {@link ActionVerdict#ALLOWED} if the order would be given, else why not
     */
    public @NotNull ActionVerdict checkOrder(@NotNull ActionRequest request, @NotNull Unit unit,
                                             @NotNull OrderType orderType, @NotNull OrderTarget target, boolean queued) {
        return unit.findOwner() != request.getPlayer() ? ActionVerdict.NOT_OWNED
                                                       : this.orders.checkOrder(request.getPreview(), unit, orderType, target, queued);
    }

    /**
     * Checks whether a player may queue a unit type at a producer: the player owns the producer, then the production system's check of the
     * request's preview ({@link ProductionSystem#enqueue}).
     *
     * @param request  the request of the action
     * @param producer the producing unit
     * @param type     the unit type to make
     * @return {@link ActionVerdict#ALLOWED} if the entry would be accepted, else why not
     */
    public @NotNull ActionVerdict checkTraining(@NotNull ActionRequest request, @NotNull Unit producer, @NotNull UnitType type) {
        return producer.findOwner() != request.getPlayer() ? ActionVerdict.NOT_OWNED
                                                           : this.production.enqueue(request.getPreview(), producer, type, OrderTarget.NONE);
    }

    /**
     * Checks whether a player may research a tech at a producer: the player owns the producer, then the research system's check of the request's
     * preview ({@link ResearchSystem#startResearch(ActionRequest, Unit, TechType)}).
     *
     * @param request  the request of the action
     * @param producer the producing unit
     * @param tech     the tech
     * @return {@link ActionVerdict#ALLOWED} if the research would start, else why not
     */
    public @NotNull ActionVerdict checkResearch(@NotNull ActionRequest request, @NotNull Unit producer, @NotNull TechType tech) {
        return producer.findOwner() != request.getPlayer() ? ActionVerdict.NOT_OWNED
                                                           : this.research.startResearch(request.getPreview(), producer, tech);
    }

    /**
     * Checks whether a player may research the next level of an upgrade at a producer: the player owns the producer, then the research system's
     * check of the request's preview ({@link ResearchSystem#startUpgrade(ActionRequest, Unit, UpgradeType)}).
     *
     * @param request  the request of the action
     * @param producer the producing unit
     * @param upgrade  the upgrade
     * @return {@link ActionVerdict#ALLOWED} if the upgrade would start, else why not
     */
    public @NotNull ActionVerdict checkUpgrade(@NotNull ActionRequest request, @NotNull Unit producer, @NotNull UpgradeType upgrade) {
        return producer.findOwner() != request.getPlayer() ? ActionVerdict.NOT_OWNED
                                                           : this.research.startUpgrade(request.getPreview(), producer, upgrade);
    }

    /**
     * Checks whether a player may have a worker construct a building type, wherever its site will be: the player owns the worker, then the
     * construction system's check ({@link ConstructionSystem#checkConstruction(Unit, UnitType)}).
     *
     * @param request the request of the action
     * @param worker  the worker
     * @param type    the building type
     * @return {@link ActionVerdict#ALLOWED} if the worker would get the order, else why not
     */
    public @NotNull ActionVerdict checkConstruction(@NotNull ActionRequest request, @NotNull Unit worker, @NotNull UnitType type) {
        return worker.findOwner() != request.getPlayer() ? ActionVerdict.NOT_OWNED : this.construction.checkConstruction(worker, type);
    }

    /**
     * Checks whether a player's worker could place a building type at a site now: the player owns the worker, then the construction system's
     * check with the site ({@link ConstructionSystem#checkConstruction(Unit, UnitType, int, int)}).
     *
     * @param request the request of the action
     * @param worker  the worker
     * @param type    the building type
     * @param x       the x coordinate of the site's center
     * @param y       the y coordinate of the site's center
     * @return {@link ActionVerdict#ALLOWED} if the building could be placed there now, else why not
     */
    public @NotNull ActionVerdict checkConstruction(@NotNull ActionRequest request, @NotNull Unit worker, @NotNull UnitType type, int x, int y) {
        return worker.findOwner() != request.getPlayer() ? ActionVerdict.NOT_OWNED : this.construction.checkConstruction(worker, type, x, y);
    }

    /**
     * Checks whether a player may transform a unit into a unit type: the player owns the unit, then the transformation system's check of the
     * request's preview ({@link TransformationSystem#startTransformation(ActionRequest, Unit, UnitType)}).
     *
     * @param request the request of the action
     * @param unit    the unit
     * @param type    the target type of one of the transformations of the unit's type
     * @return {@link ActionVerdict#ALLOWED} if the transformation would start, else why not
     */
    public @NotNull ActionVerdict checkTransformation(@NotNull ActionRequest request, @NotNull Unit unit, @NotNull UnitType type) {
        TransformationSystem system = this.transformations;

        if (unit.findOwner() != request.getPlayer()) {
            return ActionVerdict.NOT_OWNED;
        }

        return system != null ? system.startTransformation(request.getPreview(), unit, type) : ActionVerdict.UNSUPPORTED;
    }

    /**
     * Checks whether a player may set the rally point of a producer: the player owns the producer, then the rally points' check
     * ({@link RallyPoints#checkRallyPoint}).
     *
     * @param request  the request of the action
     * @param producer the producing unit
     * @return {@link ActionVerdict#ALLOWED} if the rally point would be set, else why not
     */
    public @NotNull ActionVerdict checkRallyPoint(@NotNull ActionRequest request, @NotNull Unit producer) {
        return producer.findOwner() != request.getPlayer() ? ActionVerdict.NOT_OWNED : this.rallyPoints.checkRallyPoint(producer);
    }


    /**
     * Gives a player's unit an order after checking that the player owns it; the order system checks and gives the order
     * ({@link OrderSystem#issue(ActionRequest, Unit, OrderType, OrderTarget, boolean)}).
     *
     * @param request   the request of the order; a preview is only checked
     * @param unit      the unit
     * @param orderType the order type
     * @param target    what the order is aimed at, with its operand
     * @param queued    whether the order is appended after the unit's orders instead of replacing them
     * @return {@link ActionVerdict#ALLOWED} if the order was given or would be for a preview, else why not
     */
    public @NotNull ActionVerdict issueOrder(@NotNull ActionRequest request, @NotNull Unit unit,
                                             @NotNull OrderType orderType, @NotNull OrderTarget target, boolean queued) {
        return unit.findOwner() != request.getPlayer() ? ActionVerdict.NOT_OWNED : this.orders.issue(request, unit, orderType, target, queued);
    }

    /**
     * Gives each unit of a player's group the requested order ({@link #issueGroupOrder(ActionRequest, List, OrderType, OrderTarget, boolean,
     * OrderResolver, Object, GroupVerdicts)} with {@link OrderResolver#REQUESTED} and no group state).
     *
     * @param request   the request of the order; a preview is only checked
     * @param units     the units of the group, in the order they are ordered
     * @param orderType the order type
     * @param target    what the order is aimed at, with its operand
     * @param queued    whether the order is appended after each unit's orders instead of replacing them
     * @param verdicts  receives the order and the verdict of each unit, cleared first
     * @return {@link ActionVerdict#ALLOWED} if a unit took the order, else the first unit's verdict, {@link ActionVerdict#UNSUPPORTED} for no unit
     */
    public @NotNull ActionVerdict issueGroupOrder(@NotNull ActionRequest request, @NotNull List<? extends Unit> units,
                                                  @NotNull OrderType orderType, @NotNull OrderTarget target, boolean queued,
                                                  @NotNull GroupVerdicts verdicts) {
        return this.issueGroupOrder(request, units, orderType, target, queued, OrderResolver.REQUESTED, null, verdicts);
    }

    /**
     * Gives each unit of a player's group the order it takes for the request ({@link #issueGroupOrder(ActionRequest, List, OrderType,
     * OrderTarget, boolean, OrderResolver, Object, GroupVerdicts)} without group state).
     *
     * @param request   the request of the order; a preview is only checked
     * @param units     the units of the group, in the order they are ordered
     * @param orderType the requested order type
     * @param target    what the order is aimed at, with its operand
     * @param queued    whether the order is appended after each unit's orders instead of replacing them
     * @param resolver  chooses the order each unit takes for the request
     * @param verdicts  receives the order and the verdict of each unit, cleared first
     * @return {@link ActionVerdict#ALLOWED} if a unit took the order, else the first unit's verdict, {@link ActionVerdict#UNSUPPORTED} for no unit
     */
    public @NotNull ActionVerdict issueGroupOrder(@NotNull ActionRequest request, @NotNull List<? extends Unit> units,
                                                  @NotNull OrderType orderType, @NotNull OrderTarget target, boolean queued,
                                                  @NotNull OrderResolver resolver, @NotNull GroupVerdicts verdicts) {
        return this.issueGroupOrder(request, units, orderType, target, queued, resolver, null, verdicts);
    }

    /**
     * Gives each unit of a player's group the order it takes for the request, each on its own. While the units are ordered, a {@link GroupOrder}
     * holds the request, the units, the requested order type, the target, the queueing and the group state. For each unit in turn, the resolver
     * chooses its order type; a unit without one gets {@link ActionVerdict#UNSUPPORTED}, a unit the player does not own gets
     * {@link ActionVerdict#NOT_OWNED}, and any other takes its order from the order system ({@link OrderSystem#issue(GroupOrder, Unit,
     * OrderType)}). A refused unit does not stop the others.
     *
     * @param request   the request of the order; a preview is only checked
     * @param units     the units of the group, in the order they are ordered
     * @param orderType the requested order type
     * @param target    what the order is aimed at, with its operand
     * @param queued    whether the order is appended after each unit's orders instead of replacing them
     * @param resolver  chooses the order each unit takes for the request
     * @param state     the state the game keeps for the group ({@link GroupOrder#findState}), or {@code null} for none
     * @param verdicts  receives the order and the verdict of each unit, cleared first
     * @return {@link ActionVerdict#ALLOWED} if a unit took the order, else the first unit's verdict, {@link ActionVerdict#UNSUPPORTED} for no unit
     */
    public @NotNull ActionVerdict issueGroupOrder(@NotNull ActionRequest request, @NotNull List<? extends Unit> units,
                                                  @NotNull OrderType orderType, @NotNull OrderTarget target, boolean queued,
                                                  @NotNull OrderResolver resolver, @Nullable Object state, @NotNull GroupVerdicts verdicts) {
        GroupOrder group = this.groupOrder.isRunning() ? new GroupOrder() : this.groupOrder;

        verdicts.clear();
        group.start(request, units, orderType, target, queued, state);

        try {
            for (int index = 0; index < units.size(); index++) {
                Unit unit = units.get(index);
                OrderType resolved = resolver.resolve(group, unit);
                ActionVerdict verdict = ActionVerdict.UNSUPPORTED;

                if (resolved != null) {
                    verdict = unit.findOwner() != request.getPlayer() ? ActionVerdict.NOT_OWNED : this.orders.issue(group, unit, resolved);
                }

                verdicts.add(unit, resolved, verdict);
            }
        } finally {
            group.finish();
        }

        if (verdicts.getAllowedCount() > 0) {
            return ActionVerdict.ALLOWED;
        }

        return verdicts.getCount() > 0 ? verdicts.getVerdict(0) : ActionVerdict.UNSUPPORTED;
    }

    /**
     * Gives a player's unit an order the game's own rules chose for the player in place of its orders
     * ({@link #assignOrder(ActionRequest, Unit, OrderType, OrderTarget, boolean)} without queueing).
     *
     * @param request   the request of the order, without command; a preview is only checked
     * @param unit      the unit
     * @param orderType the order type
     * @param target    what the order is aimed at, with its operand
     * @return {@link ActionVerdict#ALLOWED} if the order was given or would be for a preview, else why not
     */
    public @NotNull ActionVerdict assignOrder(@NotNull ActionRequest request, @NotNull Unit unit,
                                              @NotNull OrderType orderType, @NotNull OrderTarget target) {
        return this.assignOrder(request, unit, orderType, target, false);
    }

    /**
     * Gives a player's unit an order the game's own rules chose for the player, such as a computer player's, after checking that the player owns
     * it. The order skips the order validator ({@link OrderSystem#assignOrder(Unit, OrderType, OrderTarget, boolean)}). A request a command
     * carries is refused. A preview is checked with {@link OrderSystem#checkAssignment} and changes nothing.
     *
     * @param request   the request of the order, without command; a preview is only checked
     * @param unit      the unit
     * @param orderType the order type
     * @param target    what the order is aimed at, with its operand
     * @param queued    whether the order is appended after the unit's orders instead of replacing them
     * @return {@link ActionVerdict#ALLOWED} if the order was given or would be for a preview, else why not
     */
    public @NotNull ActionVerdict assignOrder(@NotNull ActionRequest request, @NotNull Unit unit,
                                              @NotNull OrderType orderType, @NotNull OrderTarget target, boolean queued) {
        if (request.findCommand() != null) {
            return ActionVerdict.UNSUPPORTED;
        }

        if (unit.findOwner() != request.getPlayer()) {
            return ActionVerdict.NOT_OWNED;
        }

        if (request.isPreview()) {
            return this.orders.checkAssignment(unit, orderType, target, queued);
        }

        return this.orders.assignOrder(unit, orderType, target, queued);
    }

    /**
     * Queues a unit type at a player's producer after checking that the player owns it; the production system checks and queues the entry with
     * the request, aimed at nothing ({@link ProductionSystem#enqueue}).
     *
     * @param request  the request of the action; a preview is only checked ({@link #checkTraining})
     * @param producer the producing unit
     * @param type     the unit type to make
     * @return {@link ActionVerdict#ALLOWED} if the entry was queued or would be for a preview, else why not
     */
    public @NotNull ActionVerdict train(@NotNull ActionRequest request, @NotNull Unit producer, @NotNull UnitType type) {
        return producer.findOwner() != request.getPlayer() ? ActionVerdict.NOT_OWNED
                                                           : this.production.enqueue(request, producer, type, OrderTarget.NONE);
    }

    /**
     * Starts researching a tech at a player's producer after checking that the player owns it; the research system checks and starts the research
     * with the request ({@link ResearchSystem#startResearch(ActionRequest, Unit, TechType)}).
     *
     * @param request  the request of the action; a preview is only checked ({@link #checkResearch})
     * @param producer the producing unit
     * @param tech     the tech
     * @return {@link ActionVerdict#ALLOWED} if the research started or would start for a preview, else why not
     */
    public @NotNull ActionVerdict research(@NotNull ActionRequest request, @NotNull Unit producer, @NotNull TechType tech) {
        return producer.findOwner() != request.getPlayer() ? ActionVerdict.NOT_OWNED : this.research.startResearch(request, producer, tech);
    }

    /**
     * Starts the next level of an upgrade at a player's producer after checking that the player owns it; the research system checks and starts the
     * upgrade with the request ({@link ResearchSystem#startUpgrade(ActionRequest, Unit, UpgradeType)}).
     *
     * @param request  the request of the action; a preview is only checked ({@link #checkUpgrade})
     * @param producer the producing unit
     * @param upgrade  the upgrade
     * @return {@link ActionVerdict#ALLOWED} if the upgrade started or would start for a preview, else why not
     */
    public @NotNull ActionVerdict upgrade(@NotNull ActionRequest request, @NotNull Unit producer, @NotNull UpgradeType upgrade) {
        return producer.findOwner() != request.getPlayer() ? ActionVerdict.NOT_OWNED : this.research.startUpgrade(request, producer, upgrade);
    }

    /**
     * Orders a player's worker to construct a building at a site with the order the construction system chooses, in place of its orders
     * ({@link #build(ActionRequest, Unit, UnitType, int, int, OrderType, boolean)} without requested order, not queued).
     *
     * @param request the request of the action; a preview is only checked
     * @param worker  the worker
     * @param type    the building type
     * @param x       the x coordinate of the site's center
     * @param y       the y coordinate of the site's center
     * @return {@link ActionVerdict#ALLOWED} if the worker got the order or would get it for a preview, else why not
     */
    public @NotNull ActionVerdict build(@NotNull ActionRequest request, @NotNull Unit worker, @NotNull UnitType type, int x, int y) {
        return this.build(request, worker, type, x, y, null, false);
    }

    /**
     * Orders a player's worker to construct a building at a site after checking that the player owns it; the construction system checks and
     * orders the construction with the request and the requested order ({@link ConstructionSystem#orderConstruction(ActionRequest, Unit,
     * UnitType, int, int, OrderType, boolean)}).
     *
     * @param request   the request of the action; a preview is only checked
     * @param worker    the worker
     * @param type      the building type
     * @param x         the x coordinate of the site's center
     * @param y         the y coordinate of the site's center
     * @param orderType the order the request asks the worker to construct with, or {@code null} for the order the construction system chooses
     * @param queued    whether the order is appended after the worker's orders instead of replacing them
     * @return {@link ActionVerdict#ALLOWED} if the worker got the order or would get it for a preview, else why not
     */
    public @NotNull ActionVerdict build(@NotNull ActionRequest request, @NotNull Unit worker, @NotNull UnitType type, int x, int y,
                                        @Nullable OrderType orderType, boolean queued) {
        if (worker.findOwner() != request.getPlayer()) {
            return ActionVerdict.NOT_OWNED;
        }

        return this.construction.orderConstruction(request, worker, type, x, y, orderType, queued);
    }

    /**
     * Starts transforming a player's unit into a unit type after checking that the player owns it; the transformation system checks the
     * transformation, spends its cost and starts it with the request ({@link TransformationSystem#startTransformation(ActionRequest, Unit,
     * UnitType)}).
     *
     * @param request the request of the action; a preview is only checked ({@link #checkTransformation})
     * @param unit    the unit
     * @param type    the target type of one of the transformations of the unit's type
     * @return {@link ActionVerdict#ALLOWED} if the transformation started or would start for a preview, else why not
     */
    public @NotNull ActionVerdict transform(@NotNull ActionRequest request, @NotNull Unit unit, @NotNull UnitType type) {
        TransformationSystem system = this.transformations;

        if (unit.findOwner() != request.getPlayer()) {
            return ActionVerdict.NOT_OWNED;
        }

        return system != null ? system.startTransformation(request, unit, type) : ActionVerdict.UNSUPPORTED;
    }

    /**
     * Cancels an entry of a player's producer's queue after checking that the player owns the producer
     * ({@link ProductionSystem#cancelTraining}).
     *
     * @param request the request of the action; a preview is only checked
     * @param entry   the entry, read from the production system ({@link ProductionSystem#getQueueEntries})
     * @return {@link ActionVerdict#ALLOWED} if the entry was cancelled or would be, else why not
     */
    public @NotNull ActionVerdict cancelTraining(@NotNull ActionRequest request, @NotNull QueueEntry entry) {
        return entry.getProducer().findOwner() != request.getPlayer() ? ActionVerdict.NOT_OWNED : this.production.cancelTraining(request, entry);
    }

    /**
     * Cancels the construction of a player's building under construction after checking that the player owns it
     * ({@link ConstructionSystem#cancelConstruction(ActionRequest, Unit)}).
     *
     * @param request  the request of the action; a preview is only checked
     * @param building the building under construction
     * @return {@link ActionVerdict#ALLOWED} if the construction was cancelled or would be, else why not
     */
    public @NotNull ActionVerdict cancelConstruction(@NotNull ActionRequest request, @NotNull Unit building) {
        return building.findOwner() != request.getPlayer() ? ActionVerdict.NOT_OWNED : this.construction.cancelConstruction(request, building);
    }

    /**
     * Cancels the research of a player's producer after checking that the player owns it ({@link ResearchSystem#cancelResearch(ActionRequest,
     * Unit)}).
     *
     * @param request  the request of the action; a preview is only checked
     * @param producer the producing unit
     * @return {@link ActionVerdict#ALLOWED} if the research was cancelled or would be, else why not
     */
    public @NotNull ActionVerdict cancelResearch(@NotNull ActionRequest request, @NotNull Unit producer) {
        return producer.findOwner() != request.getPlayer() ? ActionVerdict.NOT_OWNED : this.research.cancelResearch(request, producer);
    }

    /**
     * Cancels the transformation of a player's unit after checking that the player owns it; the unit becomes the type it had and the cost is
     * refunded ({@link TransformationSystem#cancelTransformation(ActionRequest, Unit)}).
     *
     * @param request the request of the action; a preview is only checked
     * @param unit    the unit
     * @return {@link ActionVerdict#ALLOWED} if the transformation was cancelled or would be, else why not
     */
    public @NotNull ActionVerdict cancelTransformation(@NotNull ActionRequest request, @NotNull Unit unit) {
        TransformationSystem system = this.transformations;

        if (unit.findOwner() != request.getPlayer()) {
            return ActionVerdict.NOT_OWNED;
        }

        return system != null ? system.cancelTransformation(request, unit) : ActionVerdict.UNSUPPORTED;
    }

    /**
     * Sets the rally point of a player's producer after checking that the player owns it; the rally points check and set it
     * ({@link RallyPoints#setRallyPoint}).
     *
     * @param request  the request of the action; a preview is only checked ({@link #checkRallyPoint})
     * @param producer the producing unit
     * @param x        the x coordinate of the rally point
     * @param y        the y coordinate of the rally point
     * @return {@link ActionVerdict#ALLOWED} if the rally point was set or would be for a preview, else why not
     */
    public @NotNull ActionVerdict setRallyPoint(@NotNull ActionRequest request, @NotNull Unit producer, int x, int y) {
        if (request.isPreview()) {
            return this.checkRallyPoint(request, producer);
        }

        return producer.findOwner() != request.getPlayer() ? ActionVerdict.NOT_OWNED : this.rallyPoints.setRallyPoint(producer, x, y);
    }

    /**
     * Sets the rally point of a player's producer on a unit after checking that the player owns the producer; the rally points check and set it
     * ({@link RallyPoints#setRallyTarget}).
     *
     * @param request  the request of the action; a preview is only checked ({@link #checkRallyPoint})
     * @param producer the producing unit
     * @param target   the target unit
     * @return {@link ActionVerdict#ALLOWED} if the rally point was set or would be for a preview, else why not
     */
    public @NotNull ActionVerdict setRallyTarget(@NotNull ActionRequest request, @NotNull Unit producer, @NotNull Unit target) {
        if (request.isPreview()) {
            return this.checkRallyPoint(request, producer);
        }

        return producer.findOwner() != request.getPlayer() ? ActionVerdict.NOT_OWNED : this.rallyPoints.setRallyTarget(producer, target);
    }

    /**
     * Decides a defeat for the request's player in the outcome of the game ({@link GameOutcome#decide}). A player already decided keeps its
     * outcome.
     *
     * @param request the request of the action; a preview checks only whether the player is playing
     * @return {@link ActionVerdict#ALLOWED} if the defeat was decided or would be for a preview, {@link ActionVerdict#INVALID_TARGET} otherwise
     */
    public @NotNull ActionVerdict surrender(@NotNull ActionRequest request) {
        Player player = request.getPlayer();

        if (request.isPreview()) {
            return this.outcome.getOutcome(player) == PlayerOutcome.PLAYING ? ActionVerdict.ALLOWED : ActionVerdict.INVALID_TARGET;
        }

        return this.outcome.decide(player, PlayerOutcome.DEFEAT) ? ActionVerdict.ALLOWED : ActionVerdict.INVALID_TARGET;
    }
}
