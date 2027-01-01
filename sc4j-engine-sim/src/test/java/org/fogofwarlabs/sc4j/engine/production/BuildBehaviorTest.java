package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.combat.StandardCombatSystem;
import org.fogofwarlabs.sc4j.engine.content.definition.*;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.economy.TypeAmounts;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.content.value.CollisionShape;
import org.fogofwarlabs.sc4j.engine.content.value.Footprint;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.economy.StandardEconomySystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState;
import org.fogofwarlabs.sc4j.engine.event.EventListenerFactory;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitRemovingEvent;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.math.FixedPointUtils;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.movement.StandardMovementSystem;
import org.fogofwarlabs.sc4j.engine.order.*;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.spatial.SpatialIndex;
import org.fogofwarlabs.sc4j.engine.spatial.StandardSpatialIndex;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainGrid;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

/**
 * Tests the engine default construction system with the build behavior: site checks, the worker build order, queued constructions, the
 * construction time and its events, cancel refunds and units that change owner or return to construction.
 */
final class BuildBehaviorTest {
    private static final int UNIT_LIMIT = 8;
    private static final int ORDER_LIMIT = 8;

    private static final int TILE_SIZE = 32;
    private static final int MAP_TILES = 16;

    private static final int FARM_COST = 100;
    private static final int FARM_TIME = 30;
    private static final int FARM_SUPPLY = 8;
    private static final int FARM_HIT_POINTS = 100;
    private static final int FARM_TILES = 2;

    private static final int REFUND_PERCENT = 75;
    private static final int START_PERCENT = 10;

    private static final int FRAME_LIMIT = 600;
    private static final int WORKER_SITE_X = 160;
    private static final int WORKER_SITE_Y = 64;

    /**
     * The refusal of the placement rules of a test game.
     */
    private static final @NotNull ActionVerdict TOO_CLOSE = ActionVerdict.ofSiteRefusal("test:too-close");

    /**
     * Places buildings by the engine default placement rules, with something on every site that no player sees.
     */
    private static final class HiddenBlockerRules extends StandardPlacementRules {
        private HiddenBlockerRules(@NotNull Game game) {
            super(game);
        }

        @Override
        public @NotNull ActionVerdict checkSite(@Nullable Unit builder, @NotNull UnitType type, int x, int y, @Nullable Player viewer) {
            return viewer == null ? ActionVerdict.BLOCKED : super.checkSite(builder, type, x, y, viewer);
        }
    }

    /**
     * Places buildings by the engine default placement rules but refuses every site for a reason of the game's own.
     */
    private static final class RefusingRules implements PlacementRules {
        private final @NotNull PlacementRules standard;

        private RefusingRules(@NotNull Game game) {
            this.standard = new StandardPlacementRules(game);
        }

        @Override
        public int getFootprintWidth(@NotNull UnitType type) {
            return this.standard.getFootprintWidth(type);
        }

        @Override
        public int getFootprintHeight(@NotNull UnitType type) {
            return this.standard.getFootprintHeight(type);
        }

        @Override
        public int getSiteStep(@NotNull UnitType type) {
            return this.standard.getSiteStep(type);
        }

        @Override
        public boolean isPlacementBlocker(@NotNull Unit unit) {
            return this.standard.isPlacementBlocker(unit);
        }

        @Override
        public @Nullable GridTopology findSiteGrid() {
            return this.standard.findSiteGrid();
        }

        @Override
        public @NotNull ActionVerdict checkSite(@Nullable Unit builder, @NotNull UnitType type, int x, int y, @Nullable Player viewer) {
            return TOO_CLOSE;
        }

        @Override
        public @NotNull ActionVerdict checkCell(@Nullable Unit builder, @NotNull UnitType type, int x, int y, int column, int row,
                                                @Nullable Player viewer) {
            return TOO_CLOSE;
        }
    }

    private final @NotNull ResourceKind gold;
    private final @NotNull Faction humans;
    private final @NotNull CapacityKind supply;
    private final @NotNull MotionProfile walker;
    private final @NotNull OrderType idle;
    private final @NotNull OrderType build;
    private final @NotNull OrderType warp;
    private final @NotNull UnitType hall;
    private final @NotNull UnitType farm;
    private final @NotNull UnitType peasant;

    private final @NotNull MapModel map;

    BuildBehaviorTest() {
        this.gold    = new ResourceKind(ContentId.of("test", "gold"));
        this.humans  = new Faction(ContentId.of("test", "humans"));
        this.supply  = new CapacityKind(ContentId.of("test", "supply"));
        this.walker  = new MotionProfile(ContentId.of("test", "walker"));
        this.idle    = new OrderType(ContentId.of("test", "idle"));
        this.build   = new OrderType(ContentId.of("test", "build"));
        this.warp    = new OrderType(ContentId.of("test", "warp"));
        this.hall    = new UnitType(ContentId.of("test", "hall"));
        this.farm    = new UnitType(ContentId.of("test", "farm"));
        this.peasant = new UnitType(ContentId.of("test", "peasant"));

        TerrainGrid terrain = SkirmishScenario.createOpenTerrain(MAP_TILES, MAP_TILES);

        for (int tileY = 0; tileY < MAP_TILES; tileY++) {
            for (int tileX = 0; tileX < MAP_TILES; tileX++) {
                terrain.setBuildable(tileX, tileY, tileX < MAP_TILES / 2);
            }
        }

        this.map = new MapModel.Builder("half-buildable", terrain).build();
    }

    @Test
    void check_site_should_check_the_terrain_and_the_buildings() {
        Game game = this.createGame();
        PlacementRules rules = game.getSystem(ConstructionSystem.KEY).getPlacementRules();

        this.createUnit(game, this.hall, 100, 100);
        this.createUnit(game, this.peasant, 200, 200);

        Assertions.assertEquals(FARM_TILES * TILE_SIZE, rules.getFootprintWidth(this.farm));
        Assertions.assertSame(ActionVerdict.ALLOWED, rules.checkSite(this.farm, 200, 200));
        Assertions.assertSame(ActionVerdict.BLOCKED, rules.checkSite(this.farm, 110, 110));
        Assertions.assertSame(ActionVerdict.NOT_BUILDABLE, rules.checkSite(this.farm, MAP_TILES / 2 * TILE_SIZE, 200));
        Assertions.assertSame(ActionVerdict.NOT_BUILDABLE, rules.checkSite(this.farm, 10, 200));
    }

    @Test
    void the_builder_of_a_site_blocks_it_only_when_it_stays_where_it_stands() {
        Game game = this.createGame();
        PlacementRules rules = game.getSystem(ConstructionSystem.KEY).getPlacementRules();
        Unit worker = this.createUnit(game, this.peasant, WORKER_SITE_X, WORKER_SITE_Y);
        Unit hall = this.createUnit(game, this.hall, 100, 100);
        GridTopology grid = rules.findSiteGrid();

        game.getSystem(MovementSystem.KEY).setImmovable(worker, true);

        Assertions.assertNotNull(grid);

        int column = grid.findColumn(worker.getPositionX(), worker.getPositionY());
        int row = grid.findRow(worker.getPositionX(), worker.getPositionY());

        Assertions.assertSame(ActionVerdict.BLOCKED, rules.checkSite(this.farm, WORKER_SITE_X, WORKER_SITE_Y), "an immovable worker blocks");
        Assertions.assertSame(ActionVerdict.ALLOWED, rules.checkSite(worker, this.farm, WORKER_SITE_X, WORKER_SITE_Y, null),
                              "a worker goes to its own site");
        Assertions.assertSame(ActionVerdict.BLOCKED, rules.checkCell(this.farm, WORKER_SITE_X, WORKER_SITE_Y, column, row, null));
        Assertions.assertSame(ActionVerdict.ALLOWED, rules.checkCell(worker, this.farm, WORKER_SITE_X, WORKER_SITE_Y, column, row, null));
        Assertions.assertSame(ActionVerdict.BLOCKED, rules.checkSite(hall, this.farm, 110, 110, null), "a building stays on its place");
    }

    @Test
    void a_unit_off_the_map_blocks_no_site() {
        Game game = this.createGame();
        PlacementRules rules = game.getSystem(ConstructionSystem.KEY).getPlacementRules();
        Unit worker = this.createUnit(game, this.peasant, WORKER_SITE_X, WORKER_SITE_Y);

        game.getSystem(MovementSystem.KEY).setImmovable(worker, true);

        Assertions.assertTrue(rules.isPlacementBlocker(worker));

        game.getUnitLifecycle().enterContainer(worker, null);

        Assertions.assertFalse(rules.isPlacementBlocker(worker));
        Assertions.assertSame(ActionVerdict.ALLOWED, rules.checkSite(this.farm, WORKER_SITE_X, WORKER_SITE_Y));
    }

    @Test
    void the_site_checking_event_adds_the_refusals_of_the_game() {
        List<Unit> builders = new ArrayList<>();
        Game game = this.createGame(StandardPlacementRules::new, (context, events) -> events.addListener(SiteCheckingEvent.TYPE, event -> {
            builders.add(event.findBuilder());

            if (event.getX() < TILE_SIZE * 4) {
                event.setRefusal(TOO_CLOSE);
            }
        }));
        ConstructionSystem construction = game.getSystem(ConstructionSystem.KEY);
        PlacementRules rules = construction.getPlacementRules();
        Unit worker = this.createUnit(game, this.peasant, 60, 60);
        ActionRequest request = game.getPlayerActions().getRequest(game.getPlayer(0));

        game.getSystem(EconomySystem.KEY).setAmount(game.getPlayer(0), this.gold, FARM_COST);

        Assertions.assertSame(TOO_CLOSE, rules.checkSite(worker, this.farm, 96, 200, null));
        Assertions.assertSame(ActionVerdict.ALLOWED, rules.checkSite(worker, this.farm, 160, 200, null));
        Assertions.assertSame(ActionVerdict.NOT_BUILDABLE, rules.checkSite(worker, this.farm, 400, 200, null),
                              "unbuildable ground asks nobody");
        Assertions.assertEquals(List.of(worker, worker), builders);
        Assertions.assertSame(TOO_CLOSE, construction.orderConstruction(request, worker, this.farm, 96, 200));
        Assertions.assertNull(construction.findConstructionType(worker));
    }

    @Test
    void the_construction_checks_sites_by_the_placement_rules_of_the_game() {
        Game game = this.createGame(RefusingRules::new);
        ConstructionSystem construction = game.getSystem(ConstructionSystem.KEY);
        Unit worker = this.createUnit(game, this.peasant, 60, 60);

        game.getSystem(EconomySystem.KEY).setAmount(game.getPlayer(0), this.gold, FARM_COST);

        ActionVerdict verdict = construction.checkConstruction(worker, this.farm, 160, 200);

        Assertions.assertInstanceOf(RefusingRules.class, construction.getPlacementRules());
        Assertions.assertSame(ActionVerdict.Reason.INVALID_SITE, verdict.getReason());
        Assertions.assertSame(TOO_CLOSE, verdict, "the game's own refusal reaches the check");
    }

    @Test
    void an_order_checks_the_site() {
        Game game = this.createGame(RefusingRules::new);
        ConstructionSystem construction = game.getSystem(ConstructionSystem.KEY);
        Unit worker = this.createUnit(game, this.peasant, 60, 60);
        ActionRequest request = game.getPlayerActions().getRequest(game.getPlayer(0));

        game.getSystem(EconomySystem.KEY).setAmount(game.getPlayer(0), this.gold, FARM_COST);

        ActionVerdict refused = construction.orderConstruction(request, worker, this.farm, 160, 200);

        Assertions.assertSame(TOO_CLOSE, refused);
        Assertions.assertNull(construction.findConstructionType(worker));
    }

    @Test
    void a_site_blocked_by_something_the_owner_does_not_see_is_refused_when_the_worker_places_the_building() {
        List<ActionVerdict> refusals = new ArrayList<>();
        Game game = this.createGame(HiddenBlockerRules::new,
                                    (context, bus) -> bus.addListener(OrderRefusedEvent.TYPE, event -> refusals.add(event.getRefusal())));
        ConstructionSystem construction = game.getSystem(ConstructionSystem.KEY);
        ActionRequest request = game.getPlayerActions().getRequest(game.getPlayer(0));
        Unit worker = this.createUnit(game, this.peasant, 60, 60);

        game.getSystem(EconomySystem.KEY).setAmount(game.getPlayer(0), this.gold, FARM_COST);

        Assertions.assertSame(ActionVerdict.ALLOWED, construction.orderConstruction(request, worker, this.farm, 160, 200));

        this.runTicks(game, 2);

        Assertions.assertEquals(List.of(), refusals, "the worker walks to the site");
        Assertions.assertSame(this.farm, construction.findConstructionType(worker));

        this.runTicks(game, FRAME_LIMIT);

        Assertions.assertEquals(List.of(ActionVerdict.BLOCKED), refusals);
        Assertions.assertTrue(construction.isNearSite(worker, this.farm, 160, 200, TILE_SIZE));
        Assertions.assertNull(construction.findConstructionType(worker));
    }

    @Test
    void a_queued_construction_starts_after_the_current_one() {
        List<String> events = new ArrayList<>();
        Game game = this.createGame(StandardPlacementRules::new, (context, bus) -> {
            bus.addListener(ConstructionStartedEvent.TYPE, event -> events.add("started " + event.getBuilding().getPositionX()));
            bus.addListener(ConstructionCompletedEvent.TYPE, event -> events.add("completed " + event.getBuilding().getPositionX()));
        });
        Player player = game.getPlayer(0);
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        ConstructionSystem construction = game.getSystem(ConstructionSystem.KEY);
        ActionRequest request = game.getPlayerActions().getRequest(player);
        Unit worker = this.createUnit(game, this.peasant, 60, 60);

        game.getSystem(EconomySystem.KEY).setAmount(player, this.gold, 2 * FARM_COST);

        Assertions.assertSame(ActionVerdict.ALLOWED, construction.orderConstruction(request, worker, this.farm, 160, 200, null, false));
        Assertions.assertSame(ActionVerdict.ALLOWED, construction.orderConstruction(request, worker, this.farm, 96, 200, null, true));
        Assertions.assertEquals(1, orders.getQueuedOrderCount(worker));
        Assertions.assertSame(this.farm, construction.findConstructionType(worker));

        Simulation simulation = new Simulation(game);

        for (int tick = 0; tick < FRAME_LIMIT && events.size() < 4; tick++) {
            simulation.tick();
        }

        Assertions.assertEquals(List.of("started 160", "completed 160", "started 96", "completed 96"), events);
        Assertions.assertEquals(2, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.COMPLETED_UNIT_COUNT, player, this.farm));
    }

    @Test
    void a_queued_construction_whose_site_is_blocked_by_then_is_refused_with_the_site_verdict() {
        List<String> refusals = new ArrayList<>();
        Game game = this.createGame(StandardPlacementRules::new, (context, bus) -> bus.addListener(OrderRefusedEvent.TYPE, event -> {
            OrderTarget target = event.getTarget();

            refusals.add(event.getOrderType() + " " + target.getX() + " " + target.findOperand() + " " + event.getRefusal() + " " + event.isQueued());
        }));
        Player player = game.getPlayer(0);
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        ConstructionSystem construction = game.getSystem(ConstructionSystem.KEY);
        ActionRequest request = game.getPlayerActions().getRequest(player);
        Unit worker = this.createUnit(game, this.peasant, 60, 60);

        game.getSystem(EconomySystem.KEY).setAmount(player, this.gold, 2 * FARM_COST);

        Assertions.assertSame(ActionVerdict.ALLOWED, construction.orderConstruction(request, worker, this.farm, 160, 200, null, false));
        Assertions.assertSame(ActionVerdict.ALLOWED, construction.orderConstruction(request, worker, this.farm, 96, 200, null, true));

        this.createUnit(game, this.hall, 96, 200);

        Simulation simulation = new Simulation(game);

        for (int tick = 0; tick < FRAME_LIMIT && refusals.isEmpty(); tick++) {
            simulation.tick();
        }

        Assertions.assertEquals(List.of(this.build + " 96 " + this.farm + " " + ActionVerdict.BLOCKED + " false"), refusals);
        Assertions.assertEquals(0, orders.getQueuedOrderCount(worker));
        Assertions.assertNull(construction.findConstructionType(worker), "the refused order ended");
        Assertions.assertEquals(1, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.UNIT_COUNT, player, this.farm));
    }

    @Test
    void the_advancing_event_sets_the_progress_of_a_construction_tick() {
        AtomicInteger amount = new AtomicInteger(-1);
        Game game = this.createGame(StandardPlacementRules::new, (context, events) -> events.addListener(ConstructionAdvancingEvent.TYPE, event -> {
            if (amount.get() < 0) {
                event.setCancelled(true);
            } else {
                event.setAmount(amount.get());
            }
        }));
        ConstructionSystem construction = game.getSystem(ConstructionSystem.KEY);
        Unit worker = this.createUnit(game, this.peasant, 160, 160);

        game.getSystem(EconomySystem.KEY).setAmount(game.getPlayer(0), this.gold, FARM_COST);

        Unit building = construction.placeBuilding(worker, this.farm, 160, 192);

        Assertions.assertNotNull(building);

        this.runTicks(game, FARM_TIME);

        Assertions.assertEquals(FARM_TIME, construction.getConstructionRemainingTime(building), "a cancelled advance holds the construction");

        amount.set(2);
        construction.setConstructionRemainingTime(building, FARM_TIME / 2);
        this.runTicks(game, FARM_TIME / 4);

        Assertions.assertSame(UnitLifecycleState.UNDER_CONSTRUCTION, building.getLifecycleState());

        this.runTicks(game, FARM_TIME / 4);

        Assertions.assertSame(UnitLifecycleState.COMPLETE, building.getLifecycleState(), "two ticks a tick finish in half the time");
        Assertions.assertThrows(IllegalArgumentException.class, () -> construction.setConstructionRemainingTime(building, 0));
    }

    @Test
    void check_cell_should_give_the_verdict_of_each_cell_of_the_footprint() {
        Game game = this.createGame();
        PlacementRules rules = game.getSystem(ConstructionSystem.KEY).getPlacementRules();
        GridTopology grid = rules.findSiteGrid();
        int siteX = MAP_TILES / 2 * TILE_SIZE;
        int siteY = 200;
        int lastBuildableColumn = MAP_TILES / 2 - 1;
        int row = (siteY - FARM_TILES * TILE_SIZE / 2) / TILE_SIZE;

        this.createUnit(game, this.hall, 100, 100);

        Assertions.assertNotNull(grid);
        Assertions.assertEquals(TILE_SIZE, grid.getCellWidth());
        Assertions.assertSame(ActionVerdict.ALLOWED, rules.checkCell(this.farm, siteX, siteY, lastBuildableColumn, row, null));
        Assertions.assertSame(ActionVerdict.NOT_BUILDABLE, rules.checkCell(this.farm, siteX, siteY, lastBuildableColumn + 1, row, null));
        Assertions.assertSame(ActionVerdict.NOT_BUILDABLE, rules.checkSite(this.farm, siteX, siteY, null));
        Assertions.assertSame(ActionVerdict.BLOCKED, rules.checkSite(this.farm, 110, 110, game.getPlayer(0)), "the player sees the hall");
        Assertions.assertSame(ActionVerdict.NOT_BUILDABLE, rules.checkCell(this.farm, siteX, siteY, MAP_TILES, row, null), "a cell off the map");
    }

    @Test
    void workers_place_buildings_that_complete_after_their_build_time() {
        Game game = this.createGame();
        CombatSystem combat = game.getSystem(CombatSystem.KEY);
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        Simulation simulation = new Simulation(game);
        Player player = game.getPlayer(0);
        ConstructionSystem construction = game.getSystem(ConstructionSystem.KEY);
        ActionRequest request = game.getPlayerActions().getRequest(player);
        Unit worker = this.createUnit(game, this.peasant, 60, 60);

        Assertions.assertSame(this.gold, construction.orderConstruction(request, worker, this.farm, 160, 200).findResourceKind());

        game.getSystem(EconomySystem.KEY).setAmount(player, this.gold, FARM_COST);

        Assertions.assertSame(ActionVerdict.ALLOWED, construction.orderConstruction(request.getPreview(), worker, this.farm, 160, 200));
        Assertions.assertNull(construction.findConstructionType(worker), "a preview only checks");
        Assertions.assertSame(ActionVerdict.ALLOWED, construction.orderConstruction(request, worker, this.farm, 160, 200));
        Assertions.assertSame(this.farm, construction.findConstructionType(worker));

        Unit building = null;

        for (int tick = 0; tick < FRAME_LIMIT && building == null; tick++) {
            simulation.tick();

            building = construction.findConstructedBuilding(worker);
        }

        Assertions.assertNotNull(building);
        Assertions.assertSame(UnitLifecycleState.UNDER_CONSTRUCTION, building.getLifecycleState());
        Assertions.assertEquals(0, game.getSystem(EconomySystem.KEY).getAmount(player, this.gold));
        Assertions.assertEquals(1, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.UNIT_COUNT, player, this.farm));
        Assertions.assertEquals(0, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.COMPLETED_UNIT_COUNT, player, this.farm));
        Assertions.assertEquals(0, game.getSystem(EconomySystem.KEY).getCapacityProvided(player, this.supply, this.humans));
        Assertions.assertTrue(combat.getHitPoints(building) < FARM_HIT_POINTS << FixedPointUtils.FRACTION_BITS);
        Assertions.assertSame(ActionVerdict.NOT_COMPLETE,
                              game.getSystem(ProductionSystem.KEY).enqueue(request, building, this.peasant, OrderTarget.NONE));
        Assertions.assertEquals(FARM_TIME, construction.getConstructionTotalTime(building));
        Assertions.assertSame(this.build, orders.findOrderType(worker));

        int hitPoints = combat.getHitPoints(building);

        this.runTicks(game, FARM_TIME);

        Assertions.assertSame(UnitLifecycleState.COMPLETE, building.getLifecycleState());
        Assertions.assertTrue(combat.getHitPoints(building) > hitPoints);
        Assertions.assertEquals(1, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.COMPLETED_UNIT_COUNT, player, this.farm));
        Assertions.assertEquals(FARM_SUPPLY, game.getSystem(EconomySystem.KEY).getCapacityProvided(player, this.supply, this.humans));
        Assertions.assertSame(this.idle, orders.findOrderType(worker));
        Assertions.assertNull(construction.findConstructionType(worker));
    }

    @Test
    void a_construction_gives_the_worker_the_build_order_its_request_asks_for() {
        Game game = this.createGame();
        Player player = game.getPlayer(0);
        PlayerActions actions = game.getPlayerActions();
        ActionRequest request = actions.getRequest(player);
        OrderSystem orders = game.getSystem(OrderSystem.KEY);
        ConstructionSystem construction = game.getSystem(ConstructionSystem.KEY);
        Simulation simulation = new Simulation(game);
        Unit worker = this.createUnit(game, this.peasant, 60, 60);

        game.getSystem(EconomySystem.KEY).setAmount(player, this.gold, FARM_COST);

        Assertions.assertSame(ActionVerdict.UNSUPPORTED, actions.build(request, worker, this.farm, 160, 200, this.idle, false), "no build order");
        Assertions.assertSame(this.idle, orders.findOrderType(worker));
        Assertions.assertNull(construction.findConstructionType(worker));
        Assertions.assertSame(ActionVerdict.ALLOWED, actions.build(request, worker, this.farm, 160, 200, this.build, false));
        Assertions.assertSame(this.build, orders.findOrderType(worker), "the build order of the settings may be asked for");
        Assertions.assertSame(ActionVerdict.ALLOWED, actions.build(request, worker, this.farm, 160, 200, this.warp, false));
        Assertions.assertSame(this.warp, orders.findOrderType(worker));
        Assertions.assertSame(this.farm, orders.findOrderOperand(worker));
        Assertions.assertSame(this.farm, construction.findConstructionType(worker));

        for (int tick = 0; tick < FRAME_LIMIT && orders.findOrderType(worker) == this.warp; tick++) {
            simulation.tick();
        }

        Assertions.assertEquals(1, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.UNIT_COUNT, player, this.farm));
        Assertions.assertEquals(0, game.getSystem(EconomySystem.KEY).getAmount(player, this.gold));
        Assertions.assertSame(this.idle, orders.findOrderType(worker), "the warp order leaves its building once it is placed");
        Assertions.assertNull(construction.findConstructionType(worker));
    }

    @Test
    void cancelled_constructions_refund_their_share() {
        Game game = this.createGame();
        Player player = game.getPlayer(0);
        ConstructionSystem construction = game.getSystem(ConstructionSystem.KEY);
        Unit worker = this.createUnit(game, this.peasant, 160, 160);

        game.getSystem(EconomySystem.KEY).setAmount(player, this.gold, FARM_COST);

        Assertions.assertFalse(construction.isNearSite(worker, this.farm, 160, 240, 4));
        Assertions.assertTrue(construction.isNearSite(worker, this.farm, 160, 192, 4));

        Unit building = construction.placeBuilding(worker, this.farm, 160, 192);

        Assertions.assertNotNull(building);
        Assertions.assertNull(construction.placeBuilding(worker, this.farm, 160, 192));
        Assertions.assertTrue(construction.cancelConstruction(building));
        Assertions.assertFalse(construction.cancelConstruction(building));
        Assertions.assertFalse(game.getPool(Unit.KIND).isAllocated(building.getIndex()));
        Assertions.assertEquals(FARM_COST * REFUND_PERCENT / 100, game.getSystem(EconomySystem.KEY).getAmount(player, this.gold));
        Assertions.assertEquals(0, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.UNIT_COUNT, player, this.farm));
    }

    @Test
    void a_cancelled_construction_is_announced_before_the_building_leaves() {
        List<String> events = new ArrayList<>();
        Game game = this.createGame(StandardPlacementRules::new, (context, bus) -> {
            bus.addListener(ConstructionCancelledEvent.TYPE, event -> events.add("cancelled " + event.getBuilding().isInGame()));
            bus.addListener(UnitRemovingEvent.TYPE, event -> events.add("removing " + event.getCause()));
        });
        ConstructionSystem construction = game.getSystem(ConstructionSystem.KEY);
        Unit worker = this.createUnit(game, this.peasant, 160, 160);

        game.getSystem(EconomySystem.KEY).setAmount(game.getPlayer(0), this.gold, FARM_COST);

        Unit building = construction.placeBuilding(worker, this.farm, 160, 192);

        Assertions.assertNotNull(building);
        Assertions.assertTrue(construction.cancelConstruction(building));
        Assertions.assertEquals(List.of("cancelled true", "removing " + RemovalCause.CANCELLED), events);
    }

    @Test
    void no_construction_places_nothing() {
        Game game = this.createGame();
        ConstructionSystem none = new NoConstruction();
        Unit worker = this.createUnit(game, this.peasant, 60, 60);

        Assertions.assertNull(none.placeBuilding(worker, this.farm, 160, 200));
        Assertions.assertNull(none.findConstructionType(worker));
        Assertions.assertSame(ActionVerdict.UNSUPPORTED,
                              none.orderConstruction(game.getPlayerActions().getRequest(game.getPlayer(0)), worker, this.farm, 160, 200));
    }

    @Test
    void transferred_units_move_their_counts_and_supply() {
        Game game = this.createGame();
        Player first = game.getPlayer(0);
        Player second = game.getPlayer(1);
        Unit hallUnit = this.createUnit(game, this.hall, 100, 100);

        game.getUnitLifecycle().transfer(hallUnit, second);

        Assertions.assertSame(second, hallUnit.findOwner());
        Assertions.assertEquals(0, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.UNIT_COUNT, first, this.hall));
        Assertions.assertEquals(1, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.COMPLETED_UNIT_COUNT, second, this.hall));
        Assertions.assertEquals(0, game.getSystem(EconomySystem.KEY).getCapacityProvided(first, this.supply, this.humans));
        Assertions.assertEquals(FARM_SUPPLY, game.getSystem(EconomySystem.KEY).getCapacityProvided(second, this.supply, this.humans));

        game.getUnitLifecycle().remove(hallUnit, RemovalCause.REMOVED);

        Assertions.assertEquals(0, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.UNIT_COUNT, second, this.hall));
        Assertions.assertEquals(0, game.getSystem(EconomySystem.KEY).getCapacityProvided(second, this.supply, this.humans));
    }

    @Test
    void a_complete_unit_back_under_construction_provides_nothing_until_it_is_built_again() {
        Game game = this.createGame();
        Player player = game.getPlayer(0);
        ConstructionSystem construction = game.getSystem(ConstructionSystem.KEY);
        EconomySystem economy = game.getSystem(EconomySystem.KEY);
        Unit farmUnit = this.createUnit(game, this.farm, 160, 192);

        Assertions.assertEquals(FARM_SUPPLY, economy.getCapacityProvided(player, this.supply, this.humans));

        game.getUnitLifecycle().restartConstruction(farmUnit);

        Assertions.assertFalse(farmUnit.isComplete());
        Assertions.assertEquals(FARM_TIME, construction.getConstructionRemainingTime(farmUnit));
        Assertions.assertEquals(0, economy.getCapacityProvided(player, this.supply, this.humans));
        Assertions.assertEquals(0, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.COMPLETED_UNIT_COUNT, player, this.farm));

        this.runTicks(game, FARM_TIME);

        Assertions.assertTrue(farmUnit.isComplete());
        Assertions.assertEquals(FARM_SUPPLY, economy.getCapacityProvided(player, this.supply, this.humans));
        Assertions.assertEquals(1, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.COMPLETED_UNIT_COUNT, player, this.farm));
    }

    private void runTicks(@NotNull Game game, int count) {
        Simulation simulation = new Simulation(game);

        for (int tick = 0; tick < count; tick++) {
            simulation.tick();
        }
    }

    private @NotNull Unit createUnit(@NotNull Game game, @NotNull UnitType type, int x, int y) {
        Unit unit = SkirmishScenario.spawnUnit(game, game.getPlayer(0), type, x, y);

        Assertions.assertNotNull(unit);

        return unit;
    }

    private @NotNull Game createGame() {
        return this.createGame(StandardPlacementRules::new);
    }

    private @NotNull Game createGame(@NotNull Function<@NotNull Game, @NotNull PlacementRules> placementRulesFactory) {
        return this.createGame(placementRulesFactory, (context, events) -> {
        });
    }

    private @NotNull Game createGame(@NotNull Function<@NotNull Game, @NotNull PlacementRules> placementRulesFactory,
                                     @NotNull EventListenerFactory listeners) {
        GameDefinition.Builder builder = new GameDefinition.Builder()
                .setPoolCapacity(Unit.KIND, UNIT_LIMIT)
                .setPoolCapacity(StandardOrderSystem.QUEUED_ORDERS, ORDER_LIMIT)
                .setMaps(setup -> this.map)
                .useSystem(SpatialIndex.KEY, context -> new StandardSpatialIndex())
                .useSystem(MovementSystem.KEY, context -> new StandardMovementSystem(SkirmishScenario.MOTION_MODEL))
                .useSystem(EconomySystem.KEY, context -> new StandardEconomySystem())
                .useSystem(CombatSystem.KEY, context -> new StandardCombatSystem())
                .useSystem(ProductionSystem.KEY, context -> new StandardProductionSystem.Builder(SkirmishScenario.QUEUE_CAPACITY).build())
                .useSystem(ConstructionSystem.KEY, context -> new StandardConstructionSystem.Builder()
                        .setBuildOrder(this.build)
                        .addBuildOrder(this.warp)
                        .setConstructionRefundPercent(REFUND_PERCENT)
                        .setConstructionStartPercent(START_PERCENT)
                        .setPlacementRulesFactory(placementRulesFactory)
                        .build())
                .useSystem(OrderSystem.KEY, context -> new StandardOrderSystem(this::registerBehaviors))
                .addEventListeners(listeners)
                .addTickPhase(OrderSystem.KEY)
                .addTickPhase(ConstructionSystem.KEY)
                .addTickPhase(ProductionSystem.KEY)
                .addTickPhase(MovementSystem.KEY);

        builder.getContent().register(this.gold);
        builder.getContent().register(this.humans);
        builder.getContent().register(this.supply,
                                      new TypeDefinition.Builder<>(CapacityKind.KIND).set(CapacityKindProperties.PER_FACTION, true).build());
        builder.getContent().register(this.idle);
        builder.getContent().register(this.build);
        builder.getContent().register(this.warp);
        builder.getContent().register(this.walker,
                                      new TypeDefinition.Builder<>(MotionProfile.KIND).set(MotionProperties.TOP_SPEED, 512)
                                                                                      .set(MotionProperties.ACCELERATION, 64)
                                                                                      .set(MotionProperties.STOPPING_DISTANCE, 2048)
                                                                                      .set(MotionProperties.TURN_RATE, 40)
                                                                                      .build());
        builder.getContent().register(this.hall,
                                      this.createBox(16).set(UnitProperties.FACTION, this.humans)
                                          .add(UnitProperties.TAGS, UnitTag.STRUCTURE)
                                          .set(UnitProperties.HIT_POINTS, 500)
                                          .set(UnitProperties.CAPACITY_PROVIDED, TypeAmounts.of(this.supply, FARM_SUPPLY))
                                          .build());
        builder.getContent().register(this.farm,
                                      this.createBox(TILE_SIZE - 1).set(UnitProperties.FACTION, this.humans)
                                          .add(UnitProperties.TAGS, UnitTag.STRUCTURE)
                                          .set(UnitProperties.HIT_POINTS, FARM_HIT_POINTS)
                                          .set(UnitProperties.COST, ResourceCost.of(this.gold, FARM_COST))
                                          .set(UnitProperties.BUILD_TIME, FARM_TIME)
                                          .set(UnitProperties.CAPACITY_PROVIDED, TypeAmounts.of(this.supply, FARM_SUPPLY))
                                          .set(UnitProperties.FOOTPRINT, Footprint.of(FARM_TILES, FARM_TILES))
                                          .build());
        builder.getContent().register(this.peasant,
                                      this.createBox(4).set(UnitProperties.FACTION, this.humans)
                                          .add(UnitProperties.TAGS, UnitTag.WORKER)
                                          .set(UnitProperties.MOTION_PROFILE, this.walker)
                                          .set(UnitProperties.HIT_POINTS, 10)
                                          .set(UnitProperties.IDLE_ORDER, this.idle)
                                          .build());

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, Team.NONE, 1, null))
                .build();

        return Game.create(builder.build(), setup);
    }

    private @NotNull TypeDefinition.Builder<UnitType> createBox(int extent) {
        return new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.COLLISION, CollisionShape.box(extent));
    }

    private void registerBehaviors(@NotNull Game game, @NotNull OrderRegistry<OrderBehavior<OrderContext>> behaviors) {
        behaviors.register(this.build, new BuildBehavior(game.getSystem(ConstructionSystem.KEY), 4, true));
        behaviors.register(this.warp, new BuildBehavior(game.getSystem(ConstructionSystem.KEY), 4, false));
    }
}
