package org.fogofwarlabs.sc4j.engine.action;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.property.ReferenceListProperty;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameOutcome;
import org.fogofwarlabs.sc4j.engine.game.PlayerOutcome;
import org.fogofwarlabs.sc4j.engine.order.OrderResolver;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.fogofwarlabs.sc4j.engine.order.OrderValidator;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.ConstructionSystem;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.engine.production.RallyPoints;
import org.fogofwarlabs.sc4j.engine.production.ResearchSystem;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Does what a player asks of the game: issue an order (to one unit or a group), train, research, upgrade, build, cancel, set a rally point,
 * surrender. The engine commands and the computer players act through it alike, so an action is validated once, by the same rules, whoever asks:
 * the player must own the acting unit, and the game's systems check the rest (the order validator of the order system,
 * {@link OrderSystem#checkOrder}; requirements, costs, capacity, queue room and sites, {@link ProductionSystem#checkTraining} and the other
 * checks). Every action returns the verdict of what it did; a refused action changes nothing. The checks without action tell the client and the
 * computer players beforehand what an action would answer, and the offers say what a unit makes at all, as the content of its type lists it
 * ({@link #getTrainingOffers} and the others).
 * <p>
 * Every action and check takes the request of the action ({@link ActionRequest}): the issuing player, the kind of command that carries it and
 * whether it is a preview. A command type names itself ({@link ActionRequest#ofCommand}); a computer player and the game's own rules use the
 * player's request without command ({@link #getRequest}). A client checks a command before it submits it with the preview of the command's
 * request ({@code ActionRequest.ofCommand(player, commandType).getPreview()}), so the check gets the verdict the command gets when it executes.
 * The checks run as a preview ({@link ActionRequest#getPreview()}), and an action of a preview request is its check and changes nothing. The
 * order system hands the request to its validator ({@link OrderValidator}).
 * <p>
 * A group order ({@link #issueGroupOrder}) orders each unit of a group on its own: it resolves the order each unit takes for the request
 * ({@link OrderResolver}), gives it through the order system with the group order ({@link GroupOrder}: the request, the requested order type, the
 * group's target and a state the game keeps for the group), so the system gives it in the group's form
 * ({@link OrderSystem#issue(GroupOrder, Unit, OrderType)}), and keeps the verdict of each unit ({@link GroupVerdicts}). An order the computer
 * player's rules chose for a unit of its player takes the trusted path ({@link #assignOrder}): the owner is checked, the order validator is not,
 * and the order replaces the unit's orders or, queued, is appended after them.
 * <p>
 * A construction ({@link #build}) carries the order its command asked for when the game's commands build by different orders, so the
 * construction system gives the worker that order ({@link ConstructionSystem#orderConstruction(ActionRequest, Unit, UnitType, int, int,
 * OrderType)}).
 * <p>
 * Training, research, upgrades and cancels hand their request to the production, research and construction systems as well
 * ({@link ProductionSystem#enqueueUnit(ActionRequest, Unit, UnitType)}, {@link ProductionSystem#cancel(ActionRequest, Unit, int)},
 * {@link ResearchSystem#startResearch(ActionRequest, Unit, TechType)}, {@link ResearchSystem#startUpgrade(ActionRequest, Unit, UpgradeType)},
 * {@link ResearchSystem#cancelResearch(ActionRequest, Unit)}, {@link ConstructionSystem#cancelConstruction(ActionRequest, Unit)}), and their
 * checks hand the request's preview, so a game whose production rules depend on the command, such as its own command checks, applies them in
 * its systems.
 * <p>
 * The game owns one ({@link Game#getPlayerActions()}); it uses the game's order, production, research, construction and rally point systems,
 * which are always registered (the game definition registers their defaults when a mod leaves one out).
 * <p>
 * Determinism contract: an action changes only what its system documents, draws no random value and allocates nothing, except a refused order
 * whose requirement is not met, which gets a new verdict ({@link OrderValidator}), a group larger than every group its verdicts held before, and
 * a group order given while another one runs, which gets a group order of its own.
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

    private final @NotNull GroupOrder groupOrder;

    /**
     * Creates a {@link PlayerActions} instance for a game whose systems and outcome exist. Only the game creates its player actions.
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

        this.groupOrder = new GroupOrder();
    }

    /**
     * Returns the request of a player's actions without command: the actions a computer player or the game's own rules take for the player. One
     * request per player, kept by the player actions, so asking for it allocates nothing. A client checks a command with the preview of the
     * command's request ({@link ActionRequest#ofCommand}) instead, so a validator that tells commands apart answers the check as it answers the
     * command.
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
     * Returns the unit types a unit trains, as the content of its type lists them ({@link UnitProperties#TRAINS}): what a command card offers it
     * to train. Whether an offer is accepted now is {@link #checkTraining}; whether it can be met at all is the verdict's
     * {@link ActionVerdict#isAttainable()}. Allocates nothing.
     *
     * @param unit the unit
     * @return the unit types in content order, unmodifiable, empty for a unit without type
     */
    public @NotNull List<@NotNull UnitType> getTrainingOffers(@NotNull Unit unit) {
        return this.getOffers(unit, UnitProperties.TRAINS);
    }

    /**
     * Returns the building types a worker constructs, as the content of its type lists them ({@link UnitProperties#BUILDS}): what a command card
     * offers it to build. Whether an offer is accepted now is {@link #checkConstruction(ActionRequest, Unit, UnitType)}. Allocates nothing.
     *
     * @param worker the worker
     * @return the building types in content order, unmodifiable, empty for a unit without type
     */
    public @NotNull List<@NotNull UnitType> getConstructionOffers(@NotNull Unit worker) {
        return this.getOffers(worker, UnitProperties.BUILDS);
    }

    /**
     * Returns the techs a unit researches, as the content of its type lists them ({@link UnitProperties#RESEARCHES}): what a command card offers
     * it to research. Whether an offer is accepted now is {@link #checkResearch}. Allocates nothing.
     *
     * @param unit the unit
     * @return the techs in content order, unmodifiable, empty for a unit without type
     */
    public @NotNull List<@NotNull TechType> getResearchOffers(@NotNull Unit unit) {
        return this.getOffers(unit, UnitProperties.RESEARCHES);
    }

    /**
     * Returns the upgrades a unit researches the levels of, as the content of its type lists them ({@link UnitProperties#UPGRADES}): what a
     * command card offers it to upgrade. Whether an offer is accepted now is {@link #checkUpgrade}. Allocates nothing.
     *
     * @param unit the unit
     * @return the upgrades in content order, unmodifiable, empty for a unit without type
     */
    public @NotNull List<@NotNull UpgradeType> getUpgradeOffers(@NotNull Unit unit) {
        return this.getOffers(unit, UnitProperties.UPGRADES);
    }

    private <T extends ContentType> @NotNull List<@NotNull T> getOffers(@NotNull Unit unit, @NotNull ReferenceListProperty<T> property) {
        UnitType type = unit.getType();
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
        return unit.getOwner() != request.getPlayer() ? ActionVerdict.NOT_OWNED
                                                      : this.orders.checkOrder(request.getPreview(), unit, orderType, target, queued);
    }

    /**
     * Checks whether a player may queue a unit type at a producer: the player owns the producer, then the production system's check of the
     * request's preview ({@link ProductionSystem#enqueueUnit(ActionRequest, Unit, UnitType)}).
     *
     * @param request  the request of the action
     * @param producer the producing unit
     * @param type     the unit type to make
     * @return {@link ActionVerdict#ALLOWED} if the entry would be accepted, else why not
     */
    public @NotNull ActionVerdict checkTraining(@NotNull ActionRequest request, @NotNull Unit producer, @NotNull UnitType type) {
        return producer.getOwner() != request.getPlayer() ? ActionVerdict.NOT_OWNED
                                                          : this.production.enqueueUnit(request.getPreview(), producer, type);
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
        return producer.getOwner() != request.getPlayer() ? ActionVerdict.NOT_OWNED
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
        return producer.getOwner() != request.getPlayer() ? ActionVerdict.NOT_OWNED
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
        return worker.getOwner() != request.getPlayer() ? ActionVerdict.NOT_OWNED : this.construction.checkConstruction(worker, type);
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
        return worker.getOwner() != request.getPlayer() ? ActionVerdict.NOT_OWNED : this.construction.checkConstruction(worker, type, x, y);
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
        return producer.getOwner() != request.getPlayer() ? ActionVerdict.NOT_OWNED : this.rallyPoints.checkRallyPoint(producer);
    }


    /**
     * Gives a player's unit an order after checking that the player owns it; the order system checks and gives the order
     * ({@link OrderSystem#issue(ActionRequest, Unit, OrderType, OrderTarget, boolean)}): it replaces the unit's orders, or with {@code queued} is
     * appended after them.
     *
     * @param request   the request of the order; a preview is only checked
     * @param unit      the unit
     * @param orderType the order type
     * @param target    what the order is aimed at, with its operand
     * @param queued    whether the order is appended after the unit's orders instead of replacing them
     * @return {@link ActionVerdict#ALLOWED} if the order was given (or would be, for a preview), {@link ActionVerdict#QUEUE_FULL} if the unit's order queue is full, else why not
     */
    public @NotNull ActionVerdict issueOrder(@NotNull ActionRequest request, @NotNull Unit unit,
                                             @NotNull OrderType orderType, @NotNull OrderTarget target, boolean queued) {
        return unit.getOwner() != request.getPlayer() ? ActionVerdict.NOT_OWNED : this.orders.issue(request, unit, orderType, target, queued);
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
     * @return {@link ActionVerdict#ALLOWED} if a unit took the order (or would take it, for a preview), else the verdict of the first unit, or {@link ActionVerdict#UNSUPPORTED} for an empty group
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
     * @return {@link ActionVerdict#ALLOWED} if a unit took the order (or would take it, for a preview), else the verdict of the first unit, or {@link ActionVerdict#UNSUPPORTED} for an empty group
     */
    public @NotNull ActionVerdict issueGroupOrder(@NotNull ActionRequest request, @NotNull List<? extends Unit> units,
                                                  @NotNull OrderType orderType, @NotNull OrderTarget target, boolean queued,
                                                  @NotNull OrderResolver resolver, @NotNull GroupVerdicts verdicts) {
        return this.issueGroupOrder(request, units, orderType, target, queued, resolver, null, verdicts);
    }

    /**
     * Gives each unit of a player's group the order it takes for the request, each on its own, in the group's form. While the units are ordered,
     * a group order ({@link GroupOrder}) holds the request, the units, the requested order type, the target, the queueing and the state the
     * caller keeps for the group. For each unit in turn, the resolver chooses the unit's order type from the group order, and a unit without one
     * is left out ({@link ActionVerdict#UNSUPPORTED}). A unit the request's player does not own is refused ({@link ActionVerdict#NOT_OWNED});
     * any other takes its order from the order system with the group order ({@link OrderSystem#issue(GroupOrder, Unit, OrderType)}), which
     * gives it in the group's form or, by default, as {@link #issueOrder} gives it. Every unit gets its own verdict; a refused unit does not stop
     * the others. The group order is emptied when the call returns.
     *
     * @param request   the request of the order; a preview is only checked
     * @param units     the units of the group, in the order they are ordered
     * @param orderType the requested order type
     * @param target    what the order is aimed at, with its operand
     * @param queued    whether the order is appended after each unit's orders instead of replacing them
     * @param resolver  chooses the order each unit takes for the request
     * @param state     the state the game keeps for the group, which the resolver and the order system read from the group order ({@link GroupOrder#findState}), or {@code null} for none
     * @param verdicts  receives the order and the verdict of each unit, cleared first
     * @return {@link ActionVerdict#ALLOWED} if a unit took the order (or would take it, for a preview), else the verdict of the first unit, or {@link ActionVerdict#UNSUPPORTED} for an empty group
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
                    verdict = unit.getOwner() != request.getPlayer() ? ActionVerdict.NOT_OWNED : this.orders.issue(group, unit, resolved);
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
     * @return {@link ActionVerdict#ALLOWED} if the order was given (or would be, for a preview), {@link ActionVerdict#UNSUPPORTED} for a request a command carries, else why not
     */
    public @NotNull ActionVerdict assignOrder(@NotNull ActionRequest request, @NotNull Unit unit,
                                              @NotNull OrderType orderType, @NotNull OrderTarget target) {
        return this.assignOrder(request, unit, orderType, target, false);
    }

    /**
     * Gives a player's unit an order the game's own rules chose for the player, such as a computer player's, after checking that the player owns
     * it: the trusted path, which gives the order without the order system's validator ({@link OrderSystem#assignOrder(Unit, OrderType,
     * OrderTarget, boolean)}). The order replaces the unit's orders, or with {@code queued} is appended after them by the order system's queue
     * rules, so a computer player queues the orders it chose. A command never takes it. A preview is checked by the order system as the order
     * would be given ({@link OrderSystem#checkAssignment}) and changes nothing.
     *
     * @param request   the request of the order, without command; a preview is only checked
     * @param unit      the unit
     * @param orderType the order type
     * @param target    what the order is aimed at, with its operand
     * @param queued    whether the order is appended after the unit's orders instead of replacing them
     * @return {@link ActionVerdict#ALLOWED} if the order was given (or would be, for a preview), {@link ActionVerdict#QUEUE_FULL} if no queued order is left, {@link ActionVerdict#UNSUPPORTED} for a request a command carries, else why not
     */
    public @NotNull ActionVerdict assignOrder(@NotNull ActionRequest request, @NotNull Unit unit,
                                              @NotNull OrderType orderType, @NotNull OrderTarget target, boolean queued) {
        if (request.findCommand() != null) {
            return ActionVerdict.UNSUPPORTED;
        }

        if (unit.getOwner() != request.getPlayer()) {
            return ActionVerdict.NOT_OWNED;
        }

        if (request.isPreview()) {
            return this.orders.checkAssignment(unit, orderType, target, queued);
        }

        return this.orders.assignOrder(unit, orderType, target, queued);
    }

    /**
     * Queues a unit type at a player's producer after checking that the player owns it; the production system checks and queues the entry with
     * the request ({@link ProductionSystem#enqueueUnit(ActionRequest, Unit, UnitType)}).
     *
     * @param request  the request of the action; a preview is only checked ({@link #checkTraining})
     * @param producer the producing unit
     * @param type     the unit type to make
     * @return {@link ActionVerdict#ALLOWED} if the entry was queued (or would be, for a preview), else why not
     */
    public @NotNull ActionVerdict train(@NotNull ActionRequest request, @NotNull Unit producer, @NotNull UnitType type) {
        return producer.getOwner() != request.getPlayer() ? ActionVerdict.NOT_OWNED : this.production.enqueueUnit(request, producer, type);
    }

    /**
     * Starts researching a tech at a player's producer after checking that the player owns it; the research system checks and starts the research
     * with the request ({@link ResearchSystem#startResearch(ActionRequest, Unit, TechType)}).
     *
     * @param request  the request of the action; a preview is only checked ({@link #checkResearch})
     * @param producer the producing unit
     * @param tech     the tech
     * @return {@link ActionVerdict#ALLOWED} if the research started (or would start, for a preview), else why not
     */
    public @NotNull ActionVerdict research(@NotNull ActionRequest request, @NotNull Unit producer, @NotNull TechType tech) {
        return producer.getOwner() != request.getPlayer() ? ActionVerdict.NOT_OWNED : this.research.startResearch(request, producer, tech);
    }

    /**
     * Starts the next level of an upgrade at a player's producer after checking that the player owns it; the research system checks and starts the
     * upgrade with the request ({@link ResearchSystem#startUpgrade(ActionRequest, Unit, UpgradeType)}).
     *
     * @param request  the request of the action; a preview is only checked ({@link #checkUpgrade})
     * @param producer the producing unit
     * @param upgrade  the upgrade
     * @return {@link ActionVerdict#ALLOWED} if the upgrade started (or would start, for a preview), else why not
     */
    public @NotNull ActionVerdict upgrade(@NotNull ActionRequest request, @NotNull Unit producer, @NotNull UpgradeType upgrade) {
        return producer.getOwner() != request.getPlayer() ? ActionVerdict.NOT_OWNED : this.research.startUpgrade(request, producer, upgrade);
    }

    /**
     * Orders a player's worker to construct a building at a site with the order the construction system chooses
     * ({@link #build(ActionRequest, Unit, UnitType, int, int, OrderType)} without requested order).
     *
     * @param request the request of the action; a preview is only checked
     * @param worker  the worker
     * @param type    the building type
     * @param x       the x coordinate of the site's center
     * @param y       the y coordinate of the site's center
     * @return {@link ActionVerdict#ALLOWED} if the worker got the order (or would get it, for a preview), else why not
     */
    public @NotNull ActionVerdict build(@NotNull ActionRequest request, @NotNull Unit worker, @NotNull UnitType type, int x, int y) {
        return this.build(request, worker, type, x, y, null);
    }

    /**
     * Orders a player's worker to construct a building at a site after checking that the player owns it; the construction system checks and
     * orders the construction with the request and the requested order ({@link ConstructionSystem#orderConstruction(ActionRequest, Unit,
     * UnitType, int, int, OrderType)}), the site too if it checks the site on order. A command of a game whose commands build by different
     * orders passes the order it asked for, so the worker gets that order.
     *
     * @param request   the request of the action; a preview is only checked
     * @param worker    the worker
     * @param type      the building type
     * @param x         the x coordinate of the site's center
     * @param y         the y coordinate of the site's center
     * @param orderType the order the request asks the worker to construct with, or {@code null} for the order the construction system chooses
     * @return {@link ActionVerdict#ALLOWED} if the worker got the order (or would get it, for a preview), else why not
     */
    public @NotNull ActionVerdict build(@NotNull ActionRequest request, @NotNull Unit worker, @NotNull UnitType type, int x, int y,
                                        @Nullable OrderType orderType) {
        if (worker.getOwner() != request.getPlayer()) {
            return ActionVerdict.NOT_OWNED;
        }

        return this.construction.orderConstruction(request, worker, type, x, y, orderType);
    }

    /**
     * Cancels what a player's producer makes after checking that the player owns it, with the request: for a building under construction its
     * construction, whatever the slot ({@link ConstructionSystem#cancelConstruction(ActionRequest, Unit)}), for any other unit the entry in a slot
     * of its queue ({@link ProductionSystem#cancel(ActionRequest, Unit, int)}).
     *
     * @param request  the request of the action; a preview is only checked
     * @param producer the producing unit or the building under construction
     * @param slot     the queue slot
     * @return {@link ActionVerdict#ALLOWED} if something was cancelled (or would be), {@link ActionVerdict#INVALID_TARGET} if nothing was, else why not
     */
    public @NotNull ActionVerdict cancel(@NotNull ActionRequest request, @NotNull Unit producer, int slot) {
        if (producer.getOwner() != request.getPlayer()) {
            return ActionVerdict.NOT_OWNED;
        }

        return producer.getLifecycleState() == UnitLifecycleState.UNDER_CONSTRUCTION ? this.construction.cancelConstruction(request, producer)
                                                                                     : this.production.cancel(request, producer, slot);
    }

    /**
     * Cancels the research of a player's producer after checking that the player owns it, with the request
     * ({@link ResearchSystem#cancelResearch(ActionRequest, Unit)}).
     *
     * @param request  the request of the action; a preview is only checked
     * @param producer the producing unit
     * @return {@link ActionVerdict#ALLOWED} if the research was cancelled (or would be), {@link ActionVerdict#INVALID_TARGET} if none runs, else why not
     */
    public @NotNull ActionVerdict cancelResearch(@NotNull ActionRequest request, @NotNull Unit producer) {
        return producer.getOwner() != request.getPlayer() ? ActionVerdict.NOT_OWNED : this.research.cancelResearch(request, producer);
    }

    /**
     * Sets the rally point of a player's producer after checking that the player owns it; the rally points check and set it
     * ({@link RallyPoints#setRallyPoint}).
     *
     * @param request  the request of the action; a preview is only checked ({@link #checkRallyPoint})
     * @param producer the producing unit
     * @param x        the x coordinate of the rally point
     * @param y        the y coordinate of the rally point
     * @return {@link ActionVerdict#ALLOWED} if the rally point was set (or would be, for a preview), else why not
     */
    public @NotNull ActionVerdict setRallyPoint(@NotNull ActionRequest request, @NotNull Unit producer, int x, int y) {
        if (request.isPreview()) {
            return this.checkRallyPoint(request, producer);
        }

        return producer.getOwner() != request.getPlayer() ? ActionVerdict.NOT_OWNED : this.rallyPoints.setRallyPoint(producer, x, y);
    }

    /**
     * Sets the rally point of a player's producer on a unit after checking that the player owns the producer; the rally points check and set it
     * ({@link RallyPoints#setRallyTarget}).
     *
     * @param request  the request of the action; a preview is only checked ({@link #checkRallyPoint})
     * @param producer the producing unit
     * @param target   the target unit
     * @return {@link ActionVerdict#ALLOWED} if the rally point was set (or would be, for a preview), else why not
     */
    public @NotNull ActionVerdict setRallyTarget(@NotNull ActionRequest request, @NotNull Unit producer, @NotNull Unit target) {
        if (request.isPreview()) {
            return this.checkRallyPoint(request, producer);
        }

        return producer.getOwner() != request.getPlayer() ? ActionVerdict.NOT_OWNED : this.rallyPoints.setRallyTarget(producer, target);
    }

    /**
     * Makes a player lose: decides a defeat for the request's player in the outcome of the game ({@link GameOutcome#decide}); a player decided
     * before keeps its outcome.
     *
     * @param request the request of the action; a preview checks only whether the player is playing
     * @return {@link ActionVerdict#ALLOWED} if the defeat was decided (or would be, for a preview), {@link ActionVerdict#INVALID_TARGET} if the player was decided before
     */
    public @NotNull ActionVerdict surrender(@NotNull ActionRequest request) {
        Player player = request.getPlayer();

        if (request.isPreview()) {
            return this.outcome.getOutcome(player) == PlayerOutcome.PLAYING ? ActionVerdict.ALLOWED : ActionVerdict.INVALID_TARGET;
        }

        return this.outcome.decide(player, PlayerOutcome.DEFEAT) ? ActionVerdict.ALLOWED : ActionVerdict.INVALID_TARGET;
    }
}
