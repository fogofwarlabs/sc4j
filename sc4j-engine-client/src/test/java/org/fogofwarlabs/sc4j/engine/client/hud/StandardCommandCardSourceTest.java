package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.client.SkirmishSessionScenario;
import org.fogofwarlabs.sc4j.engine.client.command.*;
import org.fogofwarlabs.sc4j.engine.client.input.Hotkey;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.KeyBindingTable;
import org.fogofwarlabs.sc4j.engine.client.input.KeyModifier;
import org.fogofwarlabs.sc4j.engine.client.render.CanvasPoolScenario;
import org.fogofwarlabs.sc4j.engine.client.render.PictureRenderer;
import org.fogofwarlabs.sc4j.engine.client.render.TextureSampling;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Icon;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.IconCatalog;
import org.fogofwarlabs.sc4j.engine.client.view.RallyPointView;
import org.fogofwarlabs.sc4j.engine.client.view.UnitFacets;
import org.fogofwarlabs.sc4j.engine.content.definition.*;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.content.value.LevelCost;
import org.fogofwarlabs.sc4j.engine.content.value.LevelCurve;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.economy.StandardEconomySystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.order.IssueOrderCommandType;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.*;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Picture;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PixelStorage;
import org.fogofwarlabs.sc4j.engine.resource.pack.PackAssets;
import org.fogofwarlabs.sc4j.engine.rules.requirement.MissingUnitResult;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Tests the engine default command card source: its cancel, rally, production and research buttons, their refusals, icons and hotkeys.
 */
final class StandardCommandCardSourceTest {
    private static final int ORDER_ID = 0;
    private static final int TRAIN_ID = 1;
    private static final int CONSTRUCT_ID = 2;
    private static final int CANCEL_ID = 3;
    private static final int RALLY_ID = 4;
    private static final int RALLY_X = 520;
    private static final int RALLY_Y = 410;
    private static final @NotNull String RALLY_LABEL = "Rally";
    private static final int CARD_CELLS = 9;
    private static final int KEEP_X = 300;
    private static final int KEEP_Y = 300;
    private static final int GOLD = 2000;
    private static final int SELECTION_CAPACITY = 4;
    private static final int SITE_TRIES = 16;
    private static final int SITE_STEP = SkirmishScenario.TILE_SIZE;
    private static final @NotNull String CANCEL_LABEL = "Cancel";
    private static final @NotNull String BARRACKS_LABEL = "barracks";
    private static final @NotNull String KEEPER_LABEL = "keeper";
    private static final @NotNull String KEEP_LABEL = "keep";
    private static final @NotNull String GRANARY_LABEL = "granary";
    private static final @NotNull String MOVE_LABEL = "Move";
    private static final @NotNull String PATROL_LABEL = "Patrol";
    private static final int QUEUE_CAPACITY = 5;
    private static final int OPAQUE_YELLOW = 0xFFFFCC00;
    private static final int TECH_ID = 5;
    private static final int UPGRADE_ID = 6;
    private static final int TECH_COST = 100;
    private static final int UPGRADE_COST = 10;
    private static final int UPGRADE_LEVELS = 3;
    private static final int RESEARCH_TIME = 20;
    private static final int UNIT_LIMIT = 4;

    private static @NotNull List<@NotNull String> getLabels(@NotNull List<@NotNull CommandButton> buttons) {
        return buttons.stream().map(CommandButton::getLabel).toList();
    }

    private static @NotNull CommandButton findButton(@NotNull List<@NotNull CommandButton> buttons, @NotNull String label) {
        return buttons.stream().filter(button -> button.getLabel().equals(label)).findFirst().orElseThrow();
    }

    private static @NotNull String describe(@NotNull ActionVerdict refusal) {
        return new HudTexts(Locale.ENGLISH).describe(refusal, type -> type.getId().getName());
    }

    private static @NotNull StandardCommandCardSource.Builder createBuilder(@NotNull Game game) {
        StandardCommandCardSource.Builder builder = new StandardCommandCardSource.Builder(game, new IssueOrderCommandType(ORDER_ID),
                                                                                          type -> type.getId().getName());

        return builder.setCancellation(new CancelProductionCommandType(CANCEL_ID))
                      .setProduction(new TrainUnitCommandType(TRAIN_ID), new ConstructBuildingCommandType(CONSTRUCT_ID));
    }

    /**
     * Places a keep under construction on the first free site on a diagonal away from the worker.
     *
     * @param construction the construction system of the game
     * @param worker       the worker that places the keep
     * @param content      the skirmish content
     * @return the placed keep
     */
    private static @NotNull Unit placeBuilding(@NotNull ConstructionSystem construction, @NotNull Unit worker, @NotNull SkirmishScenario content) {
        for (int step = 1; step <= SITE_TRIES; step++) {
            int offset = step * SITE_STEP;
            Unit building = construction.placeBuilding(worker, content.getKeep(), KEEP_X + offset, KEEP_Y + offset);

            if (building != null) {
                return building;
            }
        }

        return Assertions.fail("No free site for the keep.");
    }

    @Test
    void refused_buttons_name_the_missing_unit_resource_or_full_queue_and_the_issuer_does_not_run_them() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        SkirmishScenario content = skirmish.getScenario();
        GameSession session = skirmish.getSession();
        Game game = session.getGame();
        Player player = session.findLocalPlayer();
        ProductionSystem production = game.getSystem(ProductionSystem.KEY);

        Assertions.assertNotNull(player);
        Assertions.assertNotNull(session.findCommandSink());

        StandardCommandCardSource source = createBuilder(game).build();
        OrderedSelection selection = new OrderedSelection(SELECTION_CAPACITY);
        CommandIssuer issuer = new StandardCommandIssuer(player, session.findCommandSink(), selection, new KeyBindingTable<>(), (x, y) -> null);
        List<ActionVerdict> refusals = new ArrayList<>();
        Unit worker = SkirmishScenario.spawnUnit(game, player, content.getKeeper(), KEEP_X, KEEP_Y);

        Assertions.assertNotNull(worker);

        issuer.addListener(new CommandIssuer.Listener() {
            @Override
            public void onCommandRefused(@NotNull ActionVerdict refusal) {
                refusals.add(refusal);
            }
        });
        game.getSystem(EconomySystem.KEY).setAmount(player, content.getGold(), GOLD);
        selection.select(worker);

        CommandButton barracks = findButton(source.createButtons(player, List.of(worker), CARD_CELLS), BARRACKS_LABEL);
        ActionVerdict missingKeep = barracks.getAction().findRefusal(issuer);

        Assertions.assertNotNull(missingKeep, "the barracks needs a completed keep");
        Assertions.assertSame(ActionVerdict.Reason.MISSING_REQUIREMENT, missingKeep.getReason());
        Assertions.assertSame(content.getKeep(), Assertions.assertInstanceOf(MissingUnitResult.class, missingKeep.findRequirement()).getUnitType());
        Assertions.assertEquals("Needs keep", describe(missingKeep));
        Assertions.assertTrue(issuer.run(barracks.getAction(), false));
        Assertions.assertNull(issuer.findPendingAction(), "a refused construction does not wait for its site");
        Assertions.assertEquals(List.of(missingKeep), refusals, "the issuer reports the refusal");

        Unit keep = SkirmishScenario.spawnUnit(game, player, content.getKeep(), KEEP_X, KEEP_Y);

        Assertions.assertNotNull(keep);
        Assertions.assertNull(barracks.getAction().findRefusal(issuer), "a completed keep meets the requirement");

        game.getSystem(EconomySystem.KEY).setAmount(player, content.getGold(), 0);

        ActionVerdict noGold = barracks.getAction().findRefusal(issuer);

        Assertions.assertNotNull(noGold);
        Assertions.assertSame(ActionVerdict.Reason.MISSING_RESOURCE, noGold.getReason());
        Assertions.assertSame(content.getGold(), noGold.findResourceKind());
        Assertions.assertEquals("Not enough gold", describe(noGold));
        Assertions.assertTrue(barracks.getAction().getCost().getAmount(content.getGold()) > 0, "the button states the cost");

        game.getSystem(EconomySystem.KEY).setAmount(player, content.getGold(), GOLD);
        selection.select(keep);

        CommandButton keeper = findButton(source.createButtons(player, List.of(keep), CARD_CELLS), KEEPER_LABEL);

        for (int entry = 0; entry < QUEUE_CAPACITY; entry++) {
            Assertions.assertNull(keeper.getAction().findRefusal(issuer), "entry " + entry + " fits the queue");

            production.enqueue(game.getPlayerActions().getRequest(player), keep, content.getKeeper(), OrderTarget.NONE);
        }

        ActionVerdict fullQueue = keeper.getAction().findRefusal(issuer);

        Assertions.assertNotNull(fullQueue);
        Assertions.assertSame(ActionVerdict.Reason.QUEUE_FULL, fullQueue.getReason());
        Assertions.assertEquals("Queue is full", describe(fullQueue));
        Assertions.assertEquals(1, keeper.getAction().getCapacityCost().getAmount(content.getSupply()), "the button states the supply");
    }

    @Test
    void the_cancel_button_shows_for_something_to_cancel_and_cancels_the_last_entry_or_the_construction() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        SkirmishScenario content = skirmish.getScenario();
        GameSession session = skirmish.getSession();
        Game game = session.getGame();
        Player player = session.findLocalPlayer();
        ProductionSystem production = game.getSystem(ProductionSystem.KEY);

        Assertions.assertNotNull(player);
        Assertions.assertNotNull(session.findCommandSink());

        StandardCommandCardSource source = createBuilder(game).build();
        OrderedSelection selection = new OrderedSelection(SELECTION_CAPACITY);
        CommandIssuer issuer = new StandardCommandIssuer(player, session.findCommandSink(), selection, new KeyBindingTable<>(), (x, y) -> null);
        Unit keep = SkirmishScenario.spawnUnit(game, player, content.getKeep(), KEEP_X, KEEP_Y);

        Assertions.assertNotNull(keep);

        game.getSystem(EconomySystem.KEY).setAmount(player, content.getGold(), GOLD);
        selection.select(keep);

        List<CommandButton> idle = source.createButtons(player, List.of(keep), CARD_CELLS);

        Assertions.assertFalse(getLabels(idle).contains(CANCEL_LABEL), "an empty queue has nothing to cancel");
        Assertions.assertInstanceOf(TrainAction.class, idle.getFirst().getAction());

        production.enqueue(game.getPlayerActions().getRequest(player), keep, content.getKeeper(), OrderTarget.NONE);
        production.enqueue(game.getPlayerActions().getRequest(player), keep, content.getKeeper(), OrderTarget.NONE);

        List<CommandButton> training = source.createButtons(player, List.of(keep), CARD_CELLS);

        Assertions.assertEquals(CANCEL_LABEL, training.getLast().getLabel());
        Assertions.assertNull(training.getLast().findHotkey());
        Assertions.assertSame(source.findCancelAction(), training.getLast().getAction());

        issuer.run(source.findCancelAction(), false);
        session.runTick();

        Assertions.assertEquals(1, production.getQueueLength(keep), "the last entry is cancelled");

        Unit worker = SkirmishScenario.spawnUnit(game, player, content.getKeeper(), KEEP_X, KEEP_Y);

        Assertions.assertNotNull(worker);

        Unit building = placeBuilding(game.getSystem(ConstructionSystem.KEY), worker, content);

        Assertions.assertEquals(List.of(CANCEL_LABEL), getLabels(source.createButtons(player, List.of(building), CARD_CELLS)));
        Assertions.assertInstanceOf(CancelAction.class, source.createButtons(player, List.of(building), CARD_CELLS).getFirst().getAction());

        selection.select(building);
        issuer.run(source.findCancelAction(), false);
        session.runTick();

        Assertions.assertFalse(game.getPool(Unit.KIND).isAllocated(building.getIndex()), "the construction is cancelled");
    }

    @Test
    void a_source_without_a_cancel_command_shows_no_cancel_button() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        SkirmishScenario content = skirmish.getScenario();
        Game game = skirmish.getSession().getGame();
        Player player = skirmish.getSession().findLocalPlayer();

        Assertions.assertNotNull(player);

        StandardCommandCardSource source = createBuilder(game).setCancellation(null).build();
        Unit keep = SkirmishScenario.spawnUnit(game, player, content.getKeep(), KEEP_X, KEEP_Y);
        Unit worker = SkirmishScenario.spawnUnit(game, player, content.getKeeper(), KEEP_X, KEEP_Y);

        Assertions.assertNotNull(keep);
        Assertions.assertNotNull(worker);

        game.getSystem(EconomySystem.KEY).setAmount(player, content.getGold(), GOLD);

        Unit building = placeBuilding(game.getSystem(ConstructionSystem.KEY), worker, content);

        Assertions.assertTrue(game.getSystem(ProductionSystem.KEY).enqueue(game.getPlayerActions().getRequest(player), keep, content.getKeeper(),
                                                                           OrderTarget.NONE).isAllowed());
        Assertions.assertNull(source.findCancelAction());
        Assertions.assertFalse(getLabels(source.createButtons(player, List.of(keep), CARD_CELLS)).contains(CANCEL_LABEL));
        Assertions.assertTrue(source.createButtons(player, List.of(building), CARD_CELLS).isEmpty());
    }

    @Test
    void the_rally_button_shows_for_a_producer_and_sets_its_rally_point_that_the_view_reads() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        SkirmishScenario content = skirmish.getScenario();
        GameSession session = skirmish.getSession();
        Game game = session.getGame();
        Player player = session.findLocalPlayer();

        Assertions.assertNotNull(player);
        Assertions.assertNotNull(session.findCommandSink());

        StandardCommandCardSource source = createBuilder(game).setRallying(new SetRallyPointCommandType(RALLY_ID)).build();
        OrderedSelection selection = new OrderedSelection(SELECTION_CAPACITY);
        CommandIssuer issuer = new StandardCommandIssuer(player, session.findCommandSink(), selection, new KeyBindingTable<>(), (x, y) -> null);
        Unit keep = SkirmishScenario.spawnUnit(game, player, content.getKeep(), KEEP_X, KEEP_Y);
        Unit worker = SkirmishScenario.spawnUnit(game, player, content.getKeeper(), KEEP_X, KEEP_Y);
        RallyAction rally = source.findRallyAction();

        Assertions.assertNotNull(keep);
        Assertions.assertNotNull(worker);
        Assertions.assertNotNull(rally);
        Assertions.assertTrue(getLabels(source.createButtons(player, List.of(keep), CARD_CELLS)).contains(RALLY_LABEL),
                              "a producer shows the rally button");
        Assertions.assertFalse(getLabels(source.createButtons(player, List.of(worker), CARD_CELLS)).contains(RALLY_LABEL), "a worker shows none");
        Assertions.assertNull(skirmish.getView().getUnitView(keep).find(UnitFacets.RALLY_POINT));

        selection.select(keep);

        Assertions.assertTrue(rally.issue(issuer, CommandTarget.at(RALLY_X, RALLY_Y), false));

        session.runTick();

        RallyPointView rallyPoint = skirmish.getView().getUnitView(keep).find(UnitFacets.RALLY_POINT);

        Assertions.assertNotNull(rallyPoint, "the command sets the rally point");
        Assertions.assertEquals(RALLY_X, rallyPoint.getX());
        Assertions.assertEquals(RALLY_Y, rallyPoint.getY());
        Assertions.assertTrue(rally.issue(issuer, CommandTarget.of(worker), false));

        session.runTick();

        RallyPointView unitRallyPoint = skirmish.getView().getUnitView(keep).find(UnitFacets.RALLY_POINT);

        Assertions.assertNotNull(unitRallyPoint);
        Assertions.assertSame(worker, game.getSystem(RallyPoints.KEY).findRallyTarget(keep), "a unit target sets the rally point on the unit");
        Assertions.assertEquals(worker.getPositionX(), unitRallyPoint.getX());
        Assertions.assertEquals(worker.getPositionY(), unitRallyPoint.getY());

        selection.select(worker);

        Assertions.assertFalse(rally.issue(issuer, CommandTarget.at(RALLY_X, RALLY_Y), false), "a worker takes no rally point");
    }

    @Test
    void create_buttons_should_map_orders_to_their_icons_and_production_to_the_unit_icon(@TempDir @NotNull Path folder) throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        SkirmishScenario content = skirmish.getScenario();
        Game game = skirmish.getSession().getGame();
        Player player = skirmish.getSession().findLocalPlayer();
        Picture picture = new Picture(PixelStorage.ofRgba(1, 1, new int[]{OPAQUE_YELLOW}));
        List<OrderButton> orderButtons = List.of(new OrderButton(content.getMove(), MOVE_LABEL, Hotkey.of(Key.M), true),
                                                 new OrderButton(content.getPatrol(), PATROL_LABEL, Hotkey.of(Key.P), true));
        StandardCommandCardSource source = createBuilder(game).setOrderButtons(orderButtons).build();

        Assertions.assertNotNull(player);

        Unit keep = SkirmishScenario.spawnUnit(game, player, content.getKeep(), KEEP_X, KEEP_Y);
        Unit worker = SkirmishScenario.spawnUnit(game, player, content.getKeeper(), KEEP_X, KEEP_Y);

        Assertions.assertNotNull(keep);
        Assertions.assertNotNull(worker);

        Files.writeString(folder.resolve("pack.json"), "{\"format\": 1, \"namespace\": \"test\"}", StandardCharsets.UTF_8);

        ImageCanvas canvas = new ImageCanvas(1, 1);

        try (PackAssets pack = PackAssets.open(LocalFolder.of(folder));
             CanvasPoolScenario residency = new CanvasPoolScenario(canvas.getDevice());
             PictureRenderer renderer = new PictureRenderer(canvas, pack, residency.getPool(), TextureSampling.PICTURE)) {
            IconCatalog icons = new IconCatalog(renderer);

            icons.put(HudIcons.ORDER, content.getMove(), picture);
            icons.put(HudIcons.UNIT, content.getKeeper(), picture);

            List<CommandButton> workerButtons = source.createButtons(player, List.of(worker), CARD_CELLS);
            Icon moveIcon = findButton(workerButtons, MOVE_LABEL).findIcon(icons);
            Icon trainIcon = findButton(source.createButtons(player, List.of(keep), CARD_CELLS), KEEPER_LABEL).findIcon(icons);

            Assertions.assertNotNull(moveIcon);
            Assertions.assertSame(picture, moveIcon.getPicture());
            Assertions.assertNull(findButton(workerButtons, PATROL_LABEL).findIcon(icons));
            Assertions.assertNotNull(trainIcon);
            Assertions.assertSame(picture, trainIcon.getPicture());
            Assertions.assertThrows(IllegalStateException.class, () -> IconCatalog.createEmpty().put(HudIcons.UNIT, content.getKeeper(), picture),
                                    "a catalog without renderer takes no pictures");
        }
    }

    @Test
    void a_content_button_drops_a_hotkey_an_earlier_button_binds_as_the_screen_compares_it() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        SkirmishScenario content = skirmish.getScenario();
        Game game = skirmish.getSession().getGame();
        Player player = skirmish.getSession().findLocalPlayer();
        Hotkey granaryHotkey = Hotkey.of(Key.G, KeyModifier.SHIFT.getMask());
        CommandHotkeys hotkeys = new CommandHotkeys();
        OrderButton move = new OrderButton(content.getMove(), MOVE_LABEL, Hotkey.of(Key.M), true);
        StandardCommandCardSource source = createBuilder(game).setOrderButtons(List.of(move)).setHotkeys(hotkeys).build();

        Assertions.assertNotNull(player);

        Unit worker = SkirmishScenario.spawnUnit(game, player, content.getKeeper(), KEEP_X, KEEP_Y);

        Assertions.assertNotNull(worker);

        hotkeys.setHotkey(content.getKeep(), Hotkey.ofCharacter('m', 0));
        hotkeys.setHotkey(content.getGranary(), granaryHotkey);
        hotkeys.setHotkey(content.getBarracks(), Hotkey.of(Key.G));

        List<CommandButton> buttons = source.createButtons(player, List.of(worker), CARD_CELLS);

        Assertions.assertEquals(Hotkey.of(Key.M), findButton(buttons, MOVE_LABEL).findHotkey());
        Assertions.assertNull(findButton(buttons, KEEP_LABEL).findHotkey(), "the character the move key types is taken");
        Assertions.assertEquals(granaryHotkey, findButton(buttons, GRANARY_LABEL).findHotkey());
        Assertions.assertNull(findButton(buttons, BARRACKS_LABEL).findHotkey(), "the screen's bindings ignore Shift");
    }

    @Test
    void an_order_button_shows_only_for_the_units_its_filter_accepts() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        SkirmishScenario content = skirmish.getScenario();
        Game game = skirmish.getSession().getGame();
        Player player = skirmish.getSession().findLocalPlayer();
        OrderButton move = new OrderButton(content.getMove(), null, MOVE_LABEL, Hotkey.of(Key.M), true, null, null,
                                           unit -> unit.findType() == content.getScout());
        StandardCommandCardSource source = createBuilder(game).setOrderButtons(List.of(move)).build();

        Assertions.assertNotNull(player);

        Unit worker = SkirmishScenario.spawnUnit(game, player, content.getKeeper(), KEEP_X, KEEP_Y);
        Unit scout = SkirmishScenario.spawnUnit(game, player, content.getScout(), KEEP_X, KEEP_Y);

        Assertions.assertNotNull(worker);
        Assertions.assertNotNull(scout);

        List<CommandButton> workerButtons = source.createButtons(player, List.of(worker), CARD_CELLS);

        Assertions.assertTrue(workerButtons.stream().noneMatch(button -> button.getLabel().equals(MOVE_LABEL)), "the filter rejects a worker");
        Assertions.assertEquals(MOVE_LABEL, findButton(source.createButtons(player, List.of(scout), CARD_CELLS), MOVE_LABEL).getLabel());
        Assertions.assertEquals(MOVE_LABEL, findButton(source.createButtons(player, List.of(worker, scout), CARD_CELLS), MOVE_LABEL).getLabel());
    }

    @Test
    void research_buttons_show_the_techs_and_upgrades_the_rules_let_the_unit_research() {
        ResourceKind ore = new ResourceKind(ContentId.of("test", "ore"));
        UnitType academy = new UnitType(ContentId.of("test", "academy"));
        TechType shieldWall = new TechType(ContentId.of("test", "shield-wall"));
        UpgradeType plating = new UpgradeType(ContentId.of("test", "plating"));
        GameDefinition.Builder definition = new GameDefinition.Builder()
                .setPoolCapacity(Unit.KIND, UNIT_LIMIT)
                .useSystem(EconomySystem.KEY, context -> new StandardEconomySystem())
                .useSystem(ResearchSystem.KEY, context -> new StandardResearchSystem(0));

        definition.getContent().register(ore);
        definition.getContent().register(academy, new TypeDefinition.Builder<>(UnitType.KIND)
                .set(UnitProperties.HIT_POINTS, 100)
                .set(UnitProperties.RESEARCHES, List.of(shieldWall))
                .set(UnitProperties.UPGRADES, List.of(plating))
                .build());
        definition.getContent().register(shieldWall, new TypeDefinition.Builder<>(TechType.KIND)
                .set(TechProperties.COST, ResourceCost.of(ore, TECH_COST))
                .set(TechProperties.RESEARCH_TIME, RESEARCH_TIME)
                .build());
        definition.getContent().register(plating, new TypeDefinition.Builder<>(UpgradeType.KIND)
                .set(UpgradeProperties.COST, new LevelCost.Builder().set(ore, LevelCurve.linear(UPGRADE_COST, UPGRADE_COST)).build())
                .set(UpgradeProperties.TIME, LevelCurve.linear(RESEARCH_TIME, RESEARCH_TIME))
                .set(UpgradeProperties.MAXIMUM_LEVEL, UPGRADE_LEVELS)
                .build());

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .build();
        Game game = Game.create(definition.build(), setup);
        Player player = game.getPlayer(0);

        game.getContent().getPlayerTable(TechType.KIND).set(PlayerProperties.TECH_AVAILABLE, player, shieldWall, true);
        game.getContent().getPlayerTable(UpgradeType.KIND).set(PlayerProperties.MAXIMUM_UPGRADE_LEVEL, player, plating, UPGRADE_LEVELS);

        Unit academyUnit = SkirmishScenario.spawnUnit(game, player, academy, KEEP_X, KEEP_Y);

        Assertions.assertNotNull(academyUnit);

        StandardCommandCardSource source = createBuilder(game)
                .setResearch(new ResearchTechCommandType(TECH_ID), new ResearchUpgradeCommandType(UPGRADE_ID), null)
                .build();
        OrderedSelection selection = new OrderedSelection(SELECTION_CAPACITY);
        CommandIssuer issuer = new StandardCommandIssuer(player, null, selection, new KeyBindingTable<>(), (x, y) -> null);
        List<CommandButton> buttons = source.createButtons(player, List.of(academyUnit), CARD_CELLS);

        selection.select(academyUnit);

        Assertions.assertEquals(List.of("shield-wall", "plating"), getLabels(buttons));

        ResearchAction tech = Assertions.assertInstanceOf(ResearchAction.class, buttons.get(0).getAction());
        ResearchAction upgrade = Assertions.assertInstanceOf(ResearchAction.class, buttons.get(1).getAction());

        Assertions.assertSame(shieldWall, tech.getResearchedType());
        Assertions.assertEquals(TECH_COST, tech.getCost().getAmount(0));
        Assertions.assertEquals(UPGRADE_COST, upgrade.getCost().getAmount(0), "the first level's cost");

        ActionVerdict refusal = tech.findRefusal(issuer);

        Assertions.assertNotNull(refusal);
        Assertions.assertSame(ore, refusal.findResourceKind(), "the player cannot pay");

        game.getSystem(EconomySystem.KEY).setAmount(player, ore, TECH_COST);

        Assertions.assertNull(tech.findRefusal(issuer));
    }
}
