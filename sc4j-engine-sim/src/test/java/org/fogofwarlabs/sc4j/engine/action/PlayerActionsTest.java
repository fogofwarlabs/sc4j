package org.fogofwarlabs.sc4j.engine.action;

import org.fogofwarlabs.sc4j.engine.command.SurrenderCommandType;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.economy.TypeAmounts;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.MapTestResources;
import org.fogofwarlabs.sc4j.engine.map.format.json.JsonMapLoader;
import org.fogofwarlabs.sc4j.engine.order.*;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests the checks and actions of {@link PlayerActions} in an engine-only skirmish game.
 */
final class PlayerActionsTest {
    private static final int GOLD = 1000;
    private static final int SITE_DISTANCE = 160;
    private static final int COMMAND_ID = 0;

    /**
     * Gives a unit of a group order its order in the group's form, as a test sets it.
     */
    @FunctionalInterface
    private interface GroupForm {
        @NotNull ActionVerdict issue(@NotNull GroupOrder group, @NotNull Unit unit, @NotNull OrderType orderType);
    }

    /**
     * Gives the units of a group order their orders in the group's form the test sets, and no unit an order on its own.
     */
    private static final class GroupFormOrders implements OrderSystem, TickPhase {
        private @Nullable GroupForm form;

        private GroupFormOrders() {
            this.form = null;
        }

        private void setForm(@NotNull GroupForm form) {
            this.form = form;
        }

        @Override
        public @Nullable OrderType findOrderType(@NotNull Unit unit) {
            return null;
        }

        @Override
        public int getOrderTargetX(@NotNull Unit unit) {
            return unit.getPositionX();
        }

        @Override
        public int getOrderTargetY(@NotNull Unit unit) {
            return unit.getPositionY();
        }

        @Override
        public @Nullable Unit findOrderTargetUnit(@NotNull Unit unit) {
            return null;
        }

        @Override
        public void setOrderTarget(@NotNull Unit unit, int targetX, int targetY) {
        }

        @Override
        public void setOrderTargetUnit(@NotNull Unit unit, @Nullable Unit targetUnit) {
        }

        @Override
        public int getQueuedOrderCount(@NotNull Unit unit) {
            return 0;
        }

        @Override
        public @NotNull List<@NotNull QueuedOrder> getQueuedOrders(@NotNull Unit unit) {
            return List.of();
        }

        @Override
        public void attach(@NotNull Game game) {
        }

        @Override
        public @NotNull ActionVerdict checkOrder(@NotNull ActionRequest request, @NotNull Unit unit, @NotNull OrderType orderType,
                                                 @NotNull OrderTarget target, boolean queued) {
            return ActionVerdict.UNSUPPORTED;
        }

        @Override
        public @NotNull ActionVerdict issue(@NotNull ActionRequest request, @NotNull Unit unit, @NotNull OrderType orderType,
                                            @NotNull OrderTarget target, boolean queued) {
            return ActionVerdict.UNSUPPORTED;
        }

        @Override
        public @NotNull ActionVerdict issue(@NotNull GroupOrder group, @NotNull Unit unit, @NotNull OrderType orderType) {
            GroupForm current = this.form;

            Assertions.assertNotNull(current, "The test sets the group form first.");

            return current.issue(group, unit, orderType);
        }

        @Override
        public @NotNull ActionVerdict assignOrder(@NotNull Unit unit, @NotNull OrderType orderType, @NotNull OrderTarget target, boolean queued) {
            return ActionVerdict.UNSUPPORTED;
        }

        @Override
        public void finishOrder(@NotNull Unit unit) {
        }

        @Override
        public void update(@NotNull Unit unit) {
        }

        @Override
        public void removeOrders(@NotNull Unit unit) {
        }

        @Override
        public void run(@NotNull Game game) {
        }
    }

    /**
     * Keeps what the group form of a test did with one group order: the units it ordered and an order type for each.
     */
    private static final class GroupState {
        private final @NotNull List<@NotNull Unit> units;
        private final @NotNull List<@NotNull OrderType> orderTypes;

        private GroupState() {
            this.units      = new ArrayList<>();
            this.orderTypes = new ArrayList<>();
        }

        private @NotNull List<@NotNull Unit> getUnits() {
            return this.units;
        }

        private @NotNull List<@NotNull OrderType> getOrderTypes() {
            return this.orderTypes;
        }

        private void add(@NotNull Unit unit, @NotNull OrderType orderType) {
            this.units.add(unit);
            this.orderTypes.add(orderType);
        }
    }

    /**
     * Keeps the requests the production, research and construction systems of a test are handed, and answers them as a game whose rules take
     * commands only: a request without command is refused.
     */
    private static final class CommandRequests {
        private final @NotNull List<@NotNull ActionRequest> requests;

        private CommandRequests() {
            this.requests = new ArrayList<>();
        }

        private @NotNull List<@NotNull ActionRequest> getRequests() {
            return this.requests;
        }

        private @NotNull ActionVerdict take(@NotNull ActionRequest request) {
            this.requests.add(request);

            return request.findCommand() != null ? ActionVerdict.ALLOWED : ActionVerdict.UNSUPPORTED;
        }
    }

    /**
     * Names an entry of a producer's queue that no production system read.
     */
    private static final class LooseEntry implements QueueEntry {
        private final @NotNull Unit producer;
        private final int slot;
        private final @NotNull UnitType type;

        private LooseEntry(@NotNull Unit producer, int slot, @NotNull UnitType type) {
            this.producer = producer;
            this.slot     = slot;
            this.type     = type;
        }

        @Override
        public @NotNull Unit getProducer() {
            return this.producer;
        }

        @Override
        public int getSlot() {
            return this.slot;
        }

        @Override
        public @NotNull UnitType getType() {
            return this.type;
        }

        @Override
        public @NotNull OrderTarget getTarget() {
            return OrderTarget.NONE;
        }
    }

    /**
     * Trains and cancels only with the request of an action, which it hands to the requests of the test; every queue stays empty, and the forms
     * without request refuse.
     */
    private static final class CommandProduction implements ProductionSystem, TickPhase {
        private final @NotNull CommandRequests requests;

        private CommandProduction(@NotNull CommandRequests requests) {
            this.requests = requests;
        }

        @Override
        public int getQueueCapacity(@NotNull Unit producer) {
            return 0;
        }

        @Override
        public int getQueueLength(@NotNull Unit producer) {
            return 0;
        }

        @Override
        public @NotNull List<@NotNull QueueEntry> getQueueEntries(@NotNull Unit producer) {
            return List.of();
        }

        @Override
        public boolean isQueueStarted(@NotNull Unit producer) {
            return false;
        }

        @Override
        public int getQueueRemainingTime(@NotNull Unit producer) {
            return 0;
        }

        @Override
        public void setQueueRemainingTime(@NotNull Unit producer, int time) {
        }

        @Override
        public int getQueueTotalTime(@NotNull Unit producer) {
            return 0;
        }

        @Override
        public boolean isWaitingForCapacity(@NotNull Unit producer) {
            return false;
        }

        @Override
        public @NotNull ResourceCost getCost(@NotNull UnitType type) {
            return ResourceCost.NONE;
        }

        @Override
        public @NotNull TypeAmounts<CapacityKind> getCapacityCost(@NotNull UnitType type) {
            return TypeAmounts.empty();
        }

        @Override
        public void attach(@NotNull Game game) {
        }

        @Override
        public boolean isOffered(@NotNull Unit producer, @NotNull UnitType type) {
            return false;
        }

        @Override
        public @NotNull ActionVerdict checkTraining(@NotNull Unit producer, @NotNull UnitType type) {
            return ActionVerdict.UNSUPPORTED;
        }

        @Override
        public @NotNull ActionVerdict checkWaiting(@NotNull Unit producer, @NotNull UnitType type) {
            return ActionVerdict.ALLOWED;
        }

        @Override
        public @NotNull ActionVerdict enqueue(@NotNull ActionRequest request, @NotNull Unit producer, @NotNull UnitType type,
                                              @NotNull OrderTarget target) {
            return this.requests.take(request);
        }

        @Override
        public @NotNull ActionVerdict cancelTraining(@NotNull ActionRequest request, @NotNull QueueEntry entry) {
            return this.requests.take(request);
        }

        @Override
        public void run(@NotNull Game game) {
        }
    }

    /**
     * Researches, upgrades and cancels only with the request of an action, which it hands to the requests of the test; no producer researches,
     * and the forms without request refuse.
     */
    private static final class CommandResearch implements ResearchSystem, TickPhase {
        private final @NotNull CommandRequests requests;

        private CommandResearch(@NotNull CommandRequests requests) {
            this.requests = requests;
        }

        @Override
        public boolean isResearching(@NotNull Unit producer) {
            return false;
        }

        @Override
        public @Nullable TechType findResearchedTech(@NotNull Unit producer) {
            return null;
        }

        @Override
        public @Nullable UpgradeType findResearchedUpgrade(@NotNull Unit producer) {
            return null;
        }

        @Override
        public int getResearchRemainingTime(@NotNull Unit producer) {
            return 0;
        }

        @Override
        public void setResearchRemainingTime(@NotNull Unit producer, int time) {
        }

        @Override
        public int getResearchTotalTime(@NotNull Unit producer) {
            return 0;
        }

        @Override
        public @NotNull ResourceCost getCost(@NotNull TechType tech) {
            return ResourceCost.NONE;
        }

        @Override
        public @NotNull ResourceCost getCost(@NotNull UpgradeType upgrade, int level) {
            return ResourceCost.NONE;
        }

        @Override
        public void attach(@NotNull Game game) {
        }

        @Override
        public @NotNull ActionVerdict checkResearch(@NotNull Unit producer, @NotNull TechType tech) {
            return ActionVerdict.UNSUPPORTED;
        }

        @Override
        public @NotNull ActionVerdict checkUpgrade(@NotNull Unit producer, @NotNull UpgradeType upgrade) {
            return ActionVerdict.UNSUPPORTED;
        }

        @Override
        public @NotNull ActionVerdict startResearch(@NotNull Unit producer, @NotNull TechType tech) {
            return ActionVerdict.UNSUPPORTED;
        }

        @Override
        public @NotNull ActionVerdict startResearch(@NotNull ActionRequest request, @NotNull Unit producer, @NotNull TechType tech) {
            return this.requests.take(request);
        }

        @Override
        public @NotNull ActionVerdict startUpgrade(@NotNull Unit producer, @NotNull UpgradeType upgrade) {
            return ActionVerdict.UNSUPPORTED;
        }

        @Override
        public @NotNull ActionVerdict startUpgrade(@NotNull ActionRequest request, @NotNull Unit producer, @NotNull UpgradeType upgrade) {
            return this.requests.take(request);
        }

        @Override
        public boolean cancelResearch(@NotNull Unit producer) {
            return false;
        }

        @Override
        public @NotNull ActionVerdict cancelResearch(@NotNull ActionRequest request, @NotNull Unit producer) {
            return this.requests.take(request);
        }

        @Override
        public void run(@NotNull Game game) {
        }
    }

    /**
     * Cancels constructions only with the request of an action, which it hands to the requests of the test; no worker constructs, its placement
     * rules take no site, and the forms without request refuse.
     */
    private static final class CommandConstruction implements ConstructionSystem, TickPhase {
        private final @NotNull CommandRequests requests;

        private final @NotNull PlacementRules placementRules;

        private CommandConstruction(@NotNull CommandRequests requests) {
            this.requests = requests;

            this.placementRules = new NoConstruction().getPlacementRules();
        }

        @Override
        public @NotNull PlacementRules getPlacementRules() {
            return this.placementRules;
        }

        @Override
        public @Nullable UnitType findConstructionType(@NotNull Unit worker) {
            return null;
        }

        @Override
        public void setConstructionType(@NotNull Unit worker, @NotNull UnitType type) {
        }

        @Override
        public @Nullable Unit findConstructedBuilding(@NotNull Unit worker) {
            return null;
        }

        @Override
        public int getConstructionRemainingTime(@NotNull Unit building) {
            return 0;
        }

        @Override
        public void setConstructionRemainingTime(@NotNull Unit building, int time) {
        }

        @Override
        public int getConstructionTotalTime(@NotNull Unit building) {
            return 0;
        }

        @Override
        public @NotNull ResourceCost getCost(@NotNull UnitType type) {
            return ResourceCost.NONE;
        }

        @Override
        public void attach(@NotNull Game game) {
        }

        @Override
        public @NotNull ActionVerdict checkConstruction(@NotNull Unit worker, @NotNull UnitType type) {
            return ActionVerdict.UNSUPPORTED;
        }

        @Override
        public @NotNull ActionVerdict checkConstruction(@NotNull Unit worker, @NotNull UnitType type, int x, int y) {
            return ActionVerdict.UNSUPPORTED;
        }

        @Override
        public boolean isNearSite(@NotNull Unit worker, @NotNull UnitType type, int x, int y, int reach) {
            return false;
        }

        @Override
        public @NotNull ActionVerdict orderConstruction(@NotNull ActionRequest request, @NotNull Unit worker, @NotNull UnitType type, int x, int y,
                                                        @Nullable OrderType orderType, boolean queued) {
            return ActionVerdict.UNSUPPORTED;
        }

        @Override
        public @Nullable Unit placeBuilding(@NotNull Unit worker, @NotNull UnitType type, int x, int y) {
            return null;
        }

        @Override
        public void attachBuilder(@NotNull Unit worker, @NotNull Unit building) {
        }

        @Override
        public void detachBuilder(@NotNull Unit worker) {
        }

        @Override
        public boolean cancelConstruction(@NotNull Unit building) {
            return false;
        }

        @Override
        public @NotNull ActionVerdict cancelConstruction(@NotNull ActionRequest request, @NotNull Unit building) {
            return this.requests.take(request);
        }

        @Override
        public void run(@NotNull Game game) {
        }
    }


    private final @NotNull SkirmishScenario scenario;

    PlayerActionsTest() {
        this.scenario = new SkirmishScenario();
    }

    @Test
    void actions_with_another_players_unit_are_refused_and_change_nothing() throws IOException {
        Game game = this.createGame();
        PlayerActions actions = game.getPlayerActions();
        Player raiders = game.getPlayer(1);
        ActionRequest request = actions.getRequest(raiders);
        Unit keep = this.findUnit(game, game.getPlayer(0), this.scenario.getKeep());
        Unit keeper = this.findUnit(game, game.getPlayer(0), this.scenario.getKeeper());
        OrderTarget target = OrderTarget.ofPoint(0, 0);

        game.getSystem(EconomySystem.KEY).setAmount(raiders, this.scenario.getGold(), GOLD);

        Assertions.assertSame(ActionVerdict.NOT_OWNED, actions.train(request, keep, this.scenario.getKeeper()));
        Assertions.assertSame(ActionVerdict.NOT_OWNED, actions.build(request, keeper, this.scenario.getLodge(), 0, 0));
        Assertions.assertSame(ActionVerdict.NOT_OWNED, actions.issueOrder(request, keeper, this.scenario.getMove(), target, false));
        Assertions.assertSame(ActionVerdict.NOT_OWNED, actions.assignOrder(request, keeper, this.scenario.getMove(), target));
        Assertions.assertSame(ActionVerdict.NOT_OWNED, actions.cancelTraining(request, new LooseEntry(keep, 0, this.scenario.getKeeper())));
        Assertions.assertSame(ActionVerdict.NOT_OWNED, actions.setRallyPoint(request, keep, 0, 0));
        Assertions.assertSame(ActionVerdict.NOT_OWNED, actions.checkTraining(request, keep, this.scenario.getKeeper()));
        Assertions.assertEquals(0, game.getSystem(ProductionSystem.KEY).getQueueLength(keep));
        Assertions.assertNotSame(this.scenario.getMove(), game.getSystem(OrderSystem.KEY).findOrderType(keeper));
        Assertions.assertEquals(GOLD, game.getSystem(EconomySystem.KEY).getAmount(raiders, this.scenario.getGold()));
    }

    @Test
    void offers_list_what_the_type_of_a_unit_makes() throws IOException {
        Game game = this.createGame();
        PlayerActions actions = game.getPlayerActions();
        Unit keep = this.findUnit(game, game.getPlayer(0), this.scenario.getKeep());
        Unit keeper = this.findUnit(game, game.getPlayer(0), this.scenario.getKeeper());

        Assertions.assertEquals(List.of(this.scenario.getKeeper()), actions.getTrainingOffers(keep));
        Assertions.assertEquals(List.of(), actions.getConstructionOffers(keep));
        Assertions.assertEquals(List.of(this.scenario.getKeep(), this.scenario.getGranary(), this.scenario.getBarracks()),
                                actions.getConstructionOffers(keeper));
        Assertions.assertEquals(List.of(), actions.getTrainingOffers(keeper));
        Assertions.assertEquals(List.of(), actions.getResearchOffers(keeper));
        Assertions.assertEquals(List.of(), actions.getUpgradeOffers(keep));
    }

    @Test
    void training_and_cancelling_go_through_the_production_rules() throws IOException {
        Game game = this.createGame();
        PlayerActions actions = game.getPlayerActions();
        Player wardens = game.getPlayer(0);
        ActionRequest request = actions.getRequest(wardens);
        Unit keep = this.findUnit(game, wardens, this.scenario.getKeep());

        game.getSystem(EconomySystem.KEY).setAmount(wardens, this.scenario.getGold(), 0);

        Assertions.assertSame(this.scenario.getGold(), actions.checkTraining(request, keep, this.scenario.getKeeper()).findResourceKind());
        Assertions.assertSame(this.scenario.getGold(), actions.train(request, keep, this.scenario.getKeeper()).findResourceKind());

        game.getSystem(EconomySystem.KEY).setAmount(wardens, this.scenario.getGold(), GOLD);

        Assertions.assertSame(ActionVerdict.ALLOWED, actions.train(request, keep, this.scenario.getKeeper()));
        Assertions.assertEquals(1, game.getSystem(ProductionSystem.KEY).getQueueLength(keep));
        QueueEntry entry = game.getSystem(ProductionSystem.KEY).getQueueEntries(keep).getFirst();

        Assertions.assertSame(ActionVerdict.ALLOWED, actions.cancelTraining(request, entry));
        Assertions.assertSame(ActionVerdict.INVALID_TARGET, actions.cancelTraining(request, entry), "the entry left the queue");
        Assertions.assertEquals(GOLD, game.getSystem(EconomySystem.KEY).getAmount(wardens, this.scenario.getGold()));
    }

    @Test
    void training_research_and_cancels_hand_their_request_to_the_systems() throws IOException {
        CommandRequests requests = new CommandRequests();
        Game game = this.createGame(null, new CommandProduction(requests), new CommandResearch(requests), null);
        PlayerActions actions = game.getPlayerActions();
        Player wardens = game.getPlayer(0);
        ActionRequest withoutCommand = actions.getRequest(wardens);
        ActionRequest raidersRequest = actions.getRequest(game.getPlayer(1));
        ActionRequest train = ActionRequest.ofCommand(wardens, new TrainUnitCommandType(COMMAND_ID));
        ActionRequest cancel = ActionRequest.ofCommand(wardens, new CancelProductionCommandType(COMMAND_ID));
        ActionRequest research = ActionRequest.ofCommand(wardens, new ResearchTechCommandType(COMMAND_ID));
        ActionRequest upgrade = ActionRequest.ofCommand(wardens, new ResearchUpgradeCommandType(COMMAND_ID));
        ActionRequest cancelResearch = ActionRequest.ofCommand(wardens, new CancelResearchCommandType(COMMAND_ID));
        Unit keep = this.findUnit(game, wardens, this.scenario.getKeep());
        UnitType keeper = this.scenario.getKeeper();
        TechType ward = new TechType(ContentId.of("test", "ward"));
        UpgradeType plating = new UpgradeType(ContentId.of("test", "plating"));

        Assertions.assertSame(ActionVerdict.ALLOWED, actions.train(train, keep, keeper));
        Assertions.assertSame(ActionVerdict.ALLOWED, actions.checkTraining(train, keep, keeper));
        Assertions.assertSame(ActionVerdict.UNSUPPORTED, actions.train(withoutCommand, keep, keeper), "the system refuses a request without command");
        Assertions.assertSame(ActionVerdict.ALLOWED, actions.cancelTraining(cancel, new LooseEntry(keep, 0, keeper)));
        Assertions.assertSame(ActionVerdict.ALLOWED, actions.research(research, keep, ward));
        Assertions.assertSame(ActionVerdict.ALLOWED, actions.checkResearch(research, keep, ward));
        Assertions.assertSame(ActionVerdict.ALLOWED, actions.upgrade(upgrade, keep, plating));
        Assertions.assertSame(ActionVerdict.ALLOWED, actions.checkUpgrade(upgrade, keep, plating));
        Assertions.assertSame(ActionVerdict.ALLOWED, actions.cancelResearch(cancelResearch, keep));
        Assertions.assertSame(ActionVerdict.NOT_OWNED, actions.train(raidersRequest, keep, keeper));
        Assertions.assertSame(ActionVerdict.NOT_OWNED, actions.cancelResearch(raidersRequest, keep));

        List<ActionRequest> handed = List.of(train, train.getPreview(), withoutCommand, cancel,
                                             research, research.getPreview(), upgrade, upgrade.getPreview(), cancelResearch);

        Assertions.assertEquals(handed, requests.getRequests(), "each system gets the request, a check its preview, another player's unit nothing");
    }

    @Test
    void the_cancel_of_a_building_under_construction_hands_its_request_to_the_construction_system() throws IOException {
        CommandRequests productions = new CommandRequests();
        CommandRequests constructions = new CommandRequests();
        Game game = this.createGame(null, new CommandProduction(productions), null, new CommandConstruction(constructions));
        PlayerActions actions = game.getPlayerActions();
        Player wardens = game.getPlayer(0);
        ActionRequest withoutCommand = actions.getRequest(wardens);
        ActionRequest raidersRequest = actions.getRequest(game.getPlayer(1));
        ActionRequest cancel = ActionRequest.ofCommand(wardens, new CancelProductionCommandType(COMMAND_ID));
        Unit keep = this.findUnit(game, wardens, this.scenario.getKeep());
        Unit granary = game.getUnitLifecycle().spawn(wardens, this.scenario.getGranary(), keep.getPositionX() + SITE_DISTANCE, keep.getPositionY());

        Assertions.assertNotNull(granary);

        game.getUnitLifecycle().beginConstruction(granary);

        Assertions.assertSame(ActionVerdict.ALLOWED, actions.cancelConstruction(cancel, granary));
        Assertions.assertSame(ActionVerdict.UNSUPPORTED, actions.cancelConstruction(withoutCommand, granary),
                              "the system refuses a request without command");
        Assertions.assertSame(ActionVerdict.NOT_OWNED, actions.cancelConstruction(raidersRequest, granary));
        Assertions.assertEquals(List.of(cancel, withoutCommand), constructions.getRequests(), "another player's building sends nothing");
        Assertions.assertEquals(List.of(), productions.getRequests(), "the production system gets nothing for a building under construction");
    }

    @Test
    void construction_checks_the_type_and_the_site() throws IOException {
        Game game = this.createGame();
        PlayerActions actions = game.getPlayerActions();
        Player wardens = game.getPlayer(0);
        ActionRequest request = actions.getRequest(wardens);
        Unit keep = this.findUnit(game, wardens, this.scenario.getKeep());
        Unit keeper = this.findUnit(game, wardens, this.scenario.getKeeper());
        UnitType hall = this.scenario.getKeep();
        Integer free = null;

        game.getSystem(EconomySystem.KEY).setAmount(wardens, this.scenario.getGold(), GOLD);

        Assertions.assertSame(ActionVerdict.INVALID_TARGET, actions.build(request, keeper, this.scenario.getKeeper(), 0, 0), "no structure");
        Assertions.assertSame(ActionVerdict.Reason.MISSING_REQUIREMENT, actions.checkConstruction(request, keep, hall).getReason(), "no builder");
        Assertions.assertSame(ActionVerdict.BLOCKED, actions.checkConstruction(request, keeper, hall, keep.getPositionX(), keep.getPositionY()));

        for (int offset : List.of(SITE_DISTANCE, -SITE_DISTANCE)) {
            if (free == null && actions.checkConstruction(request, keeper, hall, keep.getPositionX() + offset, keep.getPositionY()).isAllowed()) {
                free = offset;
            }
        }

        Assertions.assertNotNull(free);
        Assertions.assertSame(ActionVerdict.ALLOWED, actions.build(request, keeper, hall, keep.getPositionX() + free, keep.getPositionY()));
        Assertions.assertSame(hall, game.getSystem(ConstructionSystem.KEY).findConstructionType(keeper));
    }

    @Test
    void a_surrender_decides_a_defeat_once() throws IOException {
        Game game = this.createGame();
        PlayerActions actions = game.getPlayerActions();
        Player raiders = game.getPlayer(1);
        ActionRequest request = actions.getRequest(raiders);

        Assertions.assertSame(ActionVerdict.ALLOWED, actions.surrender(request.getPreview()));
        Assertions.assertSame(PlayerOutcome.PLAYING, game.getOutcome().getOutcome(raiders));
        Assertions.assertSame(ActionVerdict.ALLOWED, actions.surrender(request));
        Assertions.assertSame(PlayerOutcome.DEFEAT, game.getOutcome().getOutcome(raiders));
        Assertions.assertSame(ActionVerdict.INVALID_TARGET, actions.surrender(request));
        Assertions.assertSame(ActionVerdict.INVALID_TARGET, actions.surrender(request.getPreview()));
    }

    @Test
    void a_preview_is_checked_and_changes_nothing() throws IOException {
        Game game = this.createGame();
        PlayerActions actions = game.getPlayerActions();
        Player wardens = game.getPlayer(0);
        ActionRequest preview = actions.getRequest(wardens).getPreview();
        Unit keep = this.findUnit(game, wardens, this.scenario.getKeep());
        Unit keeper = this.findUnit(game, wardens, this.scenario.getKeeper());
        OrderTarget target = OrderTarget.ofPoint(0, 0);

        game.getSystem(EconomySystem.KEY).setAmount(wardens, this.scenario.getGold(), GOLD);

        Assertions.assertSame(ActionVerdict.ALLOWED, actions.train(preview, keep, this.scenario.getKeeper()));
        Assertions.assertSame(ActionVerdict.ALLOWED, actions.issueOrder(preview, keeper, this.scenario.getMove(), target, false));
        Assertions.assertSame(ActionVerdict.ALLOWED, actions.assignOrder(preview, keeper, this.scenario.getMove(), target));
        Assertions.assertSame(ActionVerdict.ALLOWED, actions.setRallyPoint(preview, keep, 0, 0));
        Assertions.assertEquals(0, game.getSystem(ProductionSystem.KEY).getQueueLength(keep));
        Assertions.assertNotSame(this.scenario.getMove(), game.getSystem(OrderSystem.KEY).findOrderType(keeper));
        Assertions.assertEquals(GOLD, game.getSystem(EconomySystem.KEY).getAmount(wardens, this.scenario.getGold()));
    }

    @Test
    void a_preview_of_a_cancel_tells_whether_something_would_be_cancelled() throws IOException {
        Game game = this.createGame();
        PlayerActions actions = game.getPlayerActions();
        ProductionSystem production = game.getSystem(ProductionSystem.KEY);
        Player wardens = game.getPlayer(0);
        ActionRequest request = actions.getRequest(wardens);
        ActionRequest preview = request.getPreview();
        Unit keep = this.findUnit(game, wardens, this.scenario.getKeep());

        game.getSystem(EconomySystem.KEY).setAmount(wardens, this.scenario.getGold(), GOLD);

        Assertions.assertSame(ActionVerdict.INVALID_TARGET, actions.cancelTraining(preview, new LooseEntry(keep, 0, this.scenario.getKeeper())),
                              "an empty queue");
        Assertions.assertSame(ActionVerdict.INVALID_TARGET, actions.cancelResearch(preview, keep), "no research");
        Assertions.assertSame(ActionVerdict.ALLOWED, actions.train(request, keep, this.scenario.getKeeper()));
        Assertions.assertSame(ActionVerdict.ALLOWED, actions.cancelTraining(preview, production.getQueueEntries(keep).getFirst()));
        Assertions.assertSame(ActionVerdict.INVALID_TARGET, actions.cancelTraining(preview, new LooseEntry(keep, 1, this.scenario.getKeeper())),
                              "an entry the system did not read");
        Assertions.assertEquals(1, production.getQueueLength(keep), "a preview cancels nothing");

        Unit granary = game.getUnitLifecycle().spawn(wardens, this.scenario.getGranary(), keep.getPositionX() + SITE_DISTANCE, keep.getPositionY());

        Assertions.assertNotNull(granary);

        game.getUnitLifecycle().beginConstruction(granary);

        Assertions.assertSame(ActionVerdict.ALLOWED, actions.cancelConstruction(preview, granary));
        Assertions.assertTrue(game.getPool(Unit.KIND).isAllocated(granary.getIndex()), "a preview keeps the construction");
        Assertions.assertSame(ActionVerdict.ALLOWED, actions.cancelConstruction(request, granary));
        Assertions.assertFalse(game.getPool(Unit.KIND).isAllocated(granary.getIndex()));
    }

    @Test
    void a_group_order_resolves_and_judges_each_unit_on_its_own() throws IOException {
        Game game = this.createGame();
        PlayerActions actions = game.getPlayerActions();
        ActionRequest request = actions.getRequest(game.getPlayer(0));
        Unit keep = this.findUnit(game, game.getPlayer(0), this.scenario.getKeep());
        Unit keeper = this.findUnit(game, game.getPlayer(0), this.scenario.getKeeper());
        Unit lodge = this.findUnit(game, game.getPlayer(1), this.scenario.getLodge());
        OrderTarget target = OrderTarget.ofPoint(0, 0);
        GroupVerdicts verdicts = new GroupVerdicts();

        ActionVerdict verdict = actions.issueGroupOrder(request, List.of(keep, keeper, lodge), this.scenario.getMove(), target, false,
                                                        (group, unit) -> unit == keep ? null : group.getOrderType(), verdicts);

        Assertions.assertSame(ActionVerdict.ALLOWED, verdict);
        Assertions.assertEquals(3, verdicts.getCount());
        Assertions.assertEquals(1, verdicts.getAllowedCount());
        Assertions.assertSame(keep, verdicts.getUnit(0));
        Assertions.assertNull(verdicts.findOrderType(0));
        Assertions.assertSame(ActionVerdict.UNSUPPORTED, verdicts.getVerdict(0));
        Assertions.assertSame(this.scenario.getMove(), verdicts.findOrderType(1));
        Assertions.assertSame(ActionVerdict.ALLOWED, verdicts.getVerdict(1));
        Assertions.assertSame(ActionVerdict.NOT_OWNED, verdicts.getVerdict(2));
        Assertions.assertSame(this.scenario.getMove(), game.getSystem(OrderSystem.KEY).findOrderType(keeper));

        OrderType move = this.scenario.getMove();

        Assertions.assertSame(ActionVerdict.NOT_OWNED, actions.issueGroupOrder(request, List.of(lodge), move, target, false, verdicts));
        Assertions.assertEquals(1, verdicts.getCount());
        Assertions.assertSame(ActionVerdict.UNSUPPORTED, actions.issueGroupOrder(request, List.of(), move, target, false, verdicts));
        Assertions.assertEquals(0, verdicts.getCount());
    }

    @Test
    void a_group_order_hands_its_context_to_the_resolver_and_the_group_form_of_the_order_system() throws IOException {
        GroupFormOrders orders = new GroupFormOrders();
        Game game = this.createGame(orders);
        PlayerActions actions = game.getPlayerActions();
        ActionRequest request = actions.getRequest(game.getPlayer(0));
        Unit keep = this.findUnit(game, game.getPlayer(0), this.scenario.getKeep());
        Unit keeper = this.findUnit(game, game.getPlayer(0), this.scenario.getKeeper());
        Unit lodge = this.findUnit(game, game.getPlayer(1), this.scenario.getLodge());
        List<Unit> units = List.of(keep, keeper, lodge);
        OrderType move = this.scenario.getMove();
        OrderType patrol = this.scenario.getPatrol();
        OrderTarget target = OrderTarget.ofPoint(0, 0);
        GroupState state = new GroupState();
        GroupVerdicts verdicts = new GroupVerdicts();
        List<GroupOrder> groups = new ArrayList<>();

        orders.setForm((group, unit, orderType) -> {
            Assertions.assertSame(request, group.getRequest());
            Assertions.assertSame(units, group.getUnits());
            Assertions.assertSame(move, group.getOrderType(), "the requested order, not the resolved one");
            Assertions.assertSame(target, group.getTarget());
            Assertions.assertTrue(group.isQueued());
            Assertions.assertNull(group.findState(String.class));

            groups.add(group);
            group.requireState(GroupState.class).add(unit, orderType);

            return unit == keep ? ActionVerdict.QUEUE_FULL : ActionVerdict.ALLOWED;
        });

        OrderResolver resolver = (group, unit) -> unit == keeper && group.findState(GroupState.class) == state ? patrol : group.getOrderType();
        ActionVerdict verdict = actions.issueGroupOrder(request, units, move, target, true, resolver, state, verdicts);

        Assertions.assertSame(ActionVerdict.ALLOWED, verdict);
        Assertions.assertEquals(List.of(keep, keeper), state.getUnits(), "the unit of another player is refused before the order system");
        Assertions.assertEquals(List.of(move, patrol), state.getOrderTypes());
        Assertions.assertSame(ActionVerdict.QUEUE_FULL, verdicts.getVerdict(0));
        Assertions.assertSame(patrol, verdicts.findOrderType(1));
        Assertions.assertSame(ActionVerdict.ALLOWED, verdicts.getVerdict(1));
        Assertions.assertSame(ActionVerdict.NOT_OWNED, verdicts.getVerdict(2));
        Assertions.assertThrows(IllegalStateException.class, groups.getFirst()::getRequest, "the group order is emptied when it ends");
        Assertions.assertThrows(IllegalStateException.class, () -> groups.getFirst().findState(GroupState.class));
    }

    @Test
    void a_group_order_given_during_another_runs_with_a_group_order_of_its_own() throws IOException {
        GroupFormOrders orders = new GroupFormOrders();
        Game game = this.createGame(orders);
        PlayerActions actions = game.getPlayerActions();
        ActionRequest request = actions.getRequest(game.getPlayer(0));
        Unit keep = this.findUnit(game, game.getPlayer(0), this.scenario.getKeep());
        Unit keeper = this.findUnit(game, game.getPlayer(0), this.scenario.getKeeper());
        OrderType move = this.scenario.getMove();
        OrderType patrol = this.scenario.getPatrol();
        GroupState outer = new GroupState();
        GroupState inner = new GroupState();
        GroupVerdicts innerVerdicts = new GroupVerdicts();

        orders.setForm((group, unit, orderType) -> {
            if (unit == keep) {
                actions.issueGroupOrder(request, List.of(keeper), patrol, OrderTarget.NONE, false, OrderResolver.REQUESTED, inner, innerVerdicts);
            }

            group.requireState(GroupState.class).add(unit, group.getOrderType());

            return ActionVerdict.ALLOWED;
        });

        ActionVerdict verdict = actions.issueGroupOrder(request, List.of(keep), move, OrderTarget.ofPoint(0, 0), false,
                                                        OrderResolver.REQUESTED, outer, new GroupVerdicts());

        Assertions.assertSame(ActionVerdict.ALLOWED, verdict);
        Assertions.assertEquals(List.of(keep), outer.getUnits());
        Assertions.assertEquals(List.of(move), outer.getOrderTypes(), "the group order keeps its own order after the inner one");
        Assertions.assertEquals(List.of(keeper), inner.getUnits());
        Assertions.assertEquals(List.of(patrol), inner.getOrderTypes());
        Assertions.assertSame(ActionVerdict.ALLOWED, innerVerdicts.getVerdict(0));
    }

    @Test
    void the_trusted_path_gives_an_order_without_command_only() throws IOException {
        Game game = this.createGame();
        PlayerActions actions = game.getPlayerActions();
        Player wardens = game.getPlayer(0);
        Unit keeper = this.findUnit(game, wardens, this.scenario.getKeeper());
        ActionRequest command = ActionRequest.ofCommand(wardens, new SurrenderCommandType(COMMAND_ID));
        OrderTarget target = OrderTarget.ofPoint(0, 0);

        Assertions.assertSame(ActionVerdict.UNSUPPORTED, actions.assignOrder(command, keeper, this.scenario.getMove(), target));
        Assertions.assertNotSame(this.scenario.getMove(), game.getSystem(OrderSystem.KEY).findOrderType(keeper));
        Assertions.assertSame(ActionVerdict.ALLOWED, actions.assignOrder(actions.getRequest(wardens), keeper, this.scenario.getMove(), target));
        Assertions.assertSame(this.scenario.getMove(), game.getSystem(OrderSystem.KEY).findOrderType(keeper));
    }

    @Test
    void the_trusted_path_queues_an_order_after_the_orders_of_the_unit() throws IOException {
        Game game = this.createGame();
        PlayerActions actions = game.getPlayerActions();
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        Player wardens = game.getPlayer(0);
        ActionRequest request = actions.getRequest(wardens);
        ActionRequest command = ActionRequest.ofCommand(wardens, new SurrenderCommandType(COMMAND_ID));
        Unit keeper = this.findUnit(game, wardens, this.scenario.getKeeper());
        OrderType move = this.scenario.getMove();
        OrderType current = orders.findOrderType(keeper);
        OrderTarget target = OrderTarget.ofPoint(0, 0);

        Assertions.assertSame(ActionVerdict.UNSUPPORTED, actions.assignOrder(command, keeper, move, target, true));
        Assertions.assertSame(ActionVerdict.NOT_OWNED, actions.assignOrder(actions.getRequest(game.getPlayer(1)), keeper, move, target, true));
        Assertions.assertSame(ActionVerdict.ALLOWED, actions.assignOrder(request.getPreview(), keeper, move, target, true));
        Assertions.assertEquals(0, orders.getQueuedOrderCount(keeper), "a preview changes nothing");
        Assertions.assertSame(ActionVerdict.ALLOWED, actions.assignOrder(request, keeper, move, target, true));
        Assertions.assertSame(current, orders.findOrderType(keeper), "the current order stays");
        Assertions.assertEquals(1, orders.getQueuedOrderCount(keeper));
    }

    @Test
    void a_preview_of_the_trusted_path_gets_the_verdict_of_the_order_system() throws IOException {
        Game game = this.createGame(new NoOrders());
        PlayerActions actions = game.getPlayerActions();
        Player wardens = game.getPlayer(0);
        ActionRequest request = actions.getRequest(wardens);
        Unit keeper = this.findUnit(game, wardens, this.scenario.getKeeper());
        OrderType move = this.scenario.getMove();
        OrderTarget target = OrderTarget.ofPoint(0, 0);

        Assertions.assertSame(ActionVerdict.UNSUPPORTED, actions.assignOrder(request.getPreview(), keeper, move, target));
        Assertions.assertSame(ActionVerdict.UNSUPPORTED, actions.assignOrder(request.getPreview(), keeper, move, target, true));
        Assertions.assertSame(ActionVerdict.UNSUPPORTED, actions.assignOrder(request, keeper, move, target, true));
    }

    @Test
    void the_request_of_a_player_is_kept_per_player_of_the_game() throws IOException {
        Game game = this.createGame();
        Game other = this.createGame();
        PlayerActions actions = game.getPlayerActions();
        ActionRequest request = actions.getRequest(game.getPlayer(1));

        Assertions.assertSame(request, actions.getRequest(game.getPlayer(1)));
        Assertions.assertSame(game.getPlayer(1), request.getPlayer());
        Assertions.assertNull(request.findCommand());
        Assertions.assertFalse(request.isPreview());
        Assertions.assertThrows(IllegalArgumentException.class, () -> actions.getRequest(other.getPlayer(1)));
    }

    private @NotNull Game createGame() throws IOException {
        return this.createGame(null);
    }

    private @NotNull Game createGame(@Nullable OrderSystem orders) throws IOException {
        return this.createGame(orders, null, null, null);
    }

    private @NotNull Game createGame(@Nullable OrderSystem orders, @Nullable ProductionSystem production, @Nullable ResearchSystem research,
                                     @Nullable ConstructionSystem construction) throws IOException {
        byte[] contents = MapTestResources.read(MapTestResources.TWIN_ROCKS);
        MapModel map = new JsonMapLoader(this.scenario.createSchema()).read(contents, MapTestResources.TWIN_ROCKS);
        GameSetup setup = new GameSetup.Builder(new MapReference(map.getName(), contents.length, contents))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, this.scenario.getWardens()))
                .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, Team.NONE, 1, this.scenario.getRaiders()))
                .addPlayer(new PlayerSlot(2, ControllerKind.NEUTRAL, Team.NONE, 2, null))
                .build();
        GameDefinition.Builder definition = this.scenario.createDefinition(map);

        if (orders != null) {
            definition.useSystem(OrderSystem.KEY, context -> orders);
        }

        if (production != null) {
            definition.useSystem(ProductionSystem.KEY, context -> production);
        }

        if (research != null) {
            definition.useSystem(ResearchSystem.KEY, context -> research);
        }

        if (construction != null) {
            definition.useSystem(ConstructionSystem.KEY, context -> construction);
        }

        return Game.create(definition.build(), setup);
    }

    private @NotNull Unit findUnit(@NotNull Game game, @NotNull Player owner, @NotNull UnitType type) {
        EntityPool<Unit> units = game.getPool(Unit.KIND);

        for (Unit unit = units.findFirstUsed(); unit != null; unit = units.findNextUsed(unit)) {
            if (unit.findOwner() == owner && unit.findType() == type) {
                return unit;
            }
        }

        return Assertions.fail("No " + type + " of " + owner);
    }
}
