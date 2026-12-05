package org.fogofwarlabs.sc4j.demo.client;

import org.fogofwarlabs.sc4j.demo.game.DemoGames;
import org.fogofwarlabs.sc4j.demo.rules.DemoRules;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.client.camera.Camera;
import org.fogofwarlabs.sc4j.engine.client.command.ConstructAction;
import org.fogofwarlabs.sc4j.engine.client.command.RallyAction;
import org.fogofwarlabs.sc4j.engine.client.display.DisplayScale;
import org.fogofwarlabs.sc4j.engine.client.game.GameScreen;
import org.fogofwarlabs.sc4j.engine.client.hud.*;
import org.fogofwarlabs.sc4j.engine.client.input.Hotkey;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.client.projection.WorldProjection;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.ui.ComboBox;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.view.*;
import org.fogofwarlabs.sc4j.engine.client.world.layer.PlacementLayer;
import org.fogofwarlabs.sc4j.engine.client.world.layer.UnitSpriteLayer;
import org.fogofwarlabs.sc4j.engine.collision.CollisionSystem;
import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.economy.HarvestSystem;
import org.fogofwarlabs.sc4j.engine.economy.StandardHarvestSystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.engine.session.SimulationPacer;
import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.awt.geom.Path2D;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests the demo's game screen offscreen at window sizes and display scales: with a town hall training, the console spans the logical width with its
 * sections inside it, the production queue panel stands in its region between the selection panel and the command card with slots large enough to
 * read, and the selected unit's name fits its panel; a worker without gold sees its build buttons refused with a message; the view keeps its centre
 * over the map at the map's corner; a unit of the person that takes damage pings the minimap; and without a queue the selection panel takes the
 * queue's region, while a town hall whose entry waits for supply says so once. A building that waits for its site shows its sprite as a ghost,
 * blocked over the town hall and free beside it; a right press with the town hall selected sets its rally point; a fighter counts its kill; and the
 * minimap shows the diamond at the map's aspect in a well wider than high.
 */
final class DemoGameScreenTest {
    private static final long UPDATE_MILLISECONDS = (long) DemoRules.TICK_MILLISECONDS * SimulationPacer.DEFAULT_MAXIMUM_TICKS_PER_UPDATE;

    private static final int GOLD = 1000;
    private static final int QUEUED_ENTRIES = 3;
    private static final int QUEUE_PROGRESS_TICKS = 20;

    /**
     * The smallest side of a queue slot in logical units, at which its unit icon still reads; the lowest console (at the engine minimum
     * height) leaves the five slots this much.
     */
    private static final float SMALLEST_QUEUE_SLOT = 32;
    /**
     * The padding of the selection panel's texts in logical units.
     */
    private static final float SELECTION_PADDING = 6;

    private static final @NotNull String NO_GOLD_MESSAGE = "Not enough Gold.";
    private static final @NotNull String NO_SUPPLY_MESSAGE = "Not enough Supply.";

    /**
     * The largest share of the world view that the void beside the map may take: the centre of the view stays over the map.
     */
    private static final float LARGEST_VOID_SHARE = 0.55f;
    /**
     * The smallest share of the logical height the world view keeps between the resource bar and the console.
     */
    private static final float SMALLEST_WORLD_SHARE = 0.6f;
    /**
     * The smallest side of a command button in logical units, at which its icon still reads.
     */
    private static final float SMALLEST_COMMAND_BUTTON = 24;

    private static final int OUTLINE_LENGTH = 8;
    private static final int COORDINATES_PER_CORNER = 2;
    private static final float ASPECT_TOLERANCE = 0.01f;

    /**
     * How far from the town hall the free building site and the rally point lie on each axis, in world units.
     */
    private static final int SITE_DISTANCE = 128;

    /**
     * How far from a worker the selection test looks for a gold mine, in world pixels, and how many updates it waits at most for the worker
     * to carry gold.
     */
    private static final int MINE_RANGE = 4096;
    private static final int GATHER_UPDATES = 2000;

    /**
     * The offset into a command button from its top left pixel.
     */
    private static final int POINT_INSET = 2;

    private static void startGame(@NotNull DemoClientScenario scenario, int factionIndex) throws IOException {
        scenario.runFrame();
        scenario.type("s");
        scenario.runFrame();

        GameSetupScene setup = Assertions.assertInstanceOf(GameSetupScene.class, scenario.getScene());

        setup.getController().get(GameSetupScene.FACTION_ID, ComboBox.class).setSelection(factionIndex);
        setup.getController().get(GameSetupScene.OPPONENT_FACTION_ID, ComboBox.class).setSelection(1 - factionIndex);

        scenario.press(Key.ENTER);
        scenario.runFrame();
        scenario.runFrame();
        scenario.runFrame();
        scenario.runFrame();
    }

    private static @NotNull DemoGameScene requireGameScene(@NotNull DemoClientScenario scenario) {
        DemoGameScene gameScene = Assertions.assertInstanceOf(DemoGameScene.class, scenario.getScene());

        Assertions.assertNotNull(gameScene.getGame());
        Assertions.assertNotNull(gameScene.getScreen());

        return gameScene;
    }

    /**
     * Finds the key a player presses for a hotkey on a US layout: the demo's train and build hotkeys are characters.
     */
    private static @Nullable Key findKey(@Nullable Hotkey hotkey) {
        return hotkey != null ? hotkey.findDefaultKey() : null;
    }

    private static @NotNull Unit findTownHall(@NotNull Game game, @NotNull GameView view, @NotNull Player owner) {
        return findUnits(game, view, owner, UnitTag.RESOURCE_DEPOT).getFirst();
    }

    private static @NotNull List<@NotNull Unit> findUnits(@NotNull Game game, @NotNull GameView view, @NotNull Player owner, @NotNull UnitTag tag) {
        List<Unit> found = new ArrayList<>();

        for (Unit unit : view.getUnits()) {
            UnitView unitView = view.getUnitView(unit);
            UnitType type = unitView.getType();

            if (unitView.getOwner() == owner && type != null && game.getContent().getTable(UnitType.KIND).has(UnitProperties.TAGS, type, tag)) {
                found.add(unit);
            }
        }

        Assertions.assertFalse(found.isEmpty(), "the person has a unit of the tag " + tag);

        return found;
    }

    /**
     * Measures the side of a queue slot: the columns of the HUD's queue region whose rows show the slot.
     */
    private static float measureSlot(@NotNull GameScreen screen, @NotNull ProductionQueuePanel panel, int slot) {
        Widget region = screen.getHud().getQueueRegion();
        float smallestX = Float.MAX_VALUE;
        float largestX = -1;

        for (float y = region.getTop(); y < region.getTop() + region.getHeight(); y++) {
            for (float x = region.getLeft(); x < region.getLeft() + region.getWidth(); x++) {
                if (panel.findSlotAt(x, y) == slot) {
                    smallestX = Math.min(smallestX, x);
                    largestX  = Math.max(largestX, x);
                }
            }
        }

        return largestX < 0 ? 0 : largestX - smallestX + 1;
    }

    /**
     * Measures the height of a command button: the rows of the card that show the button.
     */
    private static float measureButtonHeight(@NotNull CommandCard card, @NotNull CommandButton button) {
        float smallestY = Float.MAX_VALUE;
        float largestY = -1;

        for (float y = card.getTop(); y < card.getTop() + card.getHeight(); y++) {
            for (float x = card.getLeft(); x < card.getLeft() + card.getWidth(); x++) {
                if (card.findButtonAt(x, y) == button) {
                    smallestY = Math.min(smallestY, y);
                    largestY  = Math.max(largestY, y);
                }
            }
        }

        return largestY < 0 ? 0 : largestY - smallestY + 1;
    }

    /**
     * Finds a logical position on a command button.
     */
    private static float @NotNull [] findButtonPoint(@NotNull CommandCard card, @NotNull CommandButton button) {
        for (float y = card.getTop(); y < card.getTop() + card.getHeight(); y++) {
            for (float x = card.getLeft(); x < card.getLeft() + card.getWidth(); x++) {
                if (card.findButtonAt(x, y) == button) {
                    return new float[]{x + POINT_INSET, y + POINT_INSET};
                }
            }
        }

        return Assertions.fail("the button is on the card");
    }

    /**
     * Creates the logical screen outline of the map.
     */
    private static @NotNull Path2D.Float createMapOutline(@NotNull Camera camera) {
        float[] corners = new float[OUTLINE_LENGTH];
        Path2D.Float outline = new Path2D.Float();

        camera.getProjection().outlineFootprint(0, 0, camera.getMapWidth(), camera.getMapHeight(), corners);

        for (int index = 0; index < OUTLINE_LENGTH; index += COORDINATES_PER_CORNER) {
            float x = (corners[index] - camera.getX()) * camera.getZoom();
            float y = (corners[index + 1] - camera.getY()) * camera.getZoom();

            if (index == 0) {
                outline.moveTo(x, y);
            } else {
                outline.lineTo(x, y);
            }
        }

        outline.closePath();

        return outline;
    }

    /**
     * Converts a world position to the frame's pixels through the camera of the screen.
     */
    private static float @NotNull [] toFramePixels(@NotNull GameScreen screen, int worldX, int worldY, float scale) {
        Camera camera = screen.getCamera();
        WorldProjection projection = camera.getProjection();

        return new float[]{(projection.toProjectedX(worldX, worldY) - camera.getX()) * camera.getZoom() * scale,
                           (projection.toProjectedY(worldX, worldY) - camera.getY()) * camera.getZoom() * scale};
    }

    /**
     * Finds a unit type of a faction that fights: no worker, no building, with a weapon.
     */
    private static @NotNull UnitType findFighterType(@NotNull Game game, @NotNull Faction faction) {
        TypeTable<UnitType> table = game.getContent().getTable(UnitType.KIND);

        for (UnitType type : game.getContent().getDefinition().getTypes(UnitType.KIND).getTypes()) {
            if (table.get(UnitProperties.FACTION, type) == faction && !table.has(UnitProperties.TAGS, type, UnitTag.WORKER) &&
                !table.has(UnitProperties.TAGS, type, UnitTag.STRUCTURE) && !table.get(UnitProperties.WEAPONS, type).isEmpty()) {
                return type;
            }
        }

        return Assertions.fail("the faction has a fighter");
    }

    /**
     * Spawns a complete unit at the free position nearest to a point that the game's collision system finds.
     */
    private static @Nullable Unit spawnUnit(@NotNull Game game, @NotNull Player owner, @NotNull UnitType type, int x, int y) {
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        Unit unit = lifecycle.spawn(owner, type, x, y, game.findSystem(CollisionSystem.KEY));

        if (unit != null) {
            lifecycle.complete(unit);
        }

        return unit;
    }

    @ParameterizedTest
    @CsvSource({"1280, 720, 2.0, 1", "1920, 1080, 1.0, 1", "1920, 1080, 2.0, 0", "2560, 1440, 1.0, 0"})
    void demo_game_screen_lays_the_console_out_around_the_queue_of_a_training_town_hall(int width, int height, float scale, int factionIndex,
                                                                                        @TempDir @NotNull Path storage) throws IOException,
                                                                                                                               ManifestException,
                                                                                                                               ModException {
        try (DemoClientScenario scenario = new DemoClientScenario(storage, width, height)) {
            Font font = scenario.getMenu().getDemo().getFont();

            scenario.getClient().setDisplayScale(DisplayScale.of(scale, 1));
            startGame(scenario, factionIndex);

            DemoGameScene gameScene = requireGameScene(scenario);
            Game game = gameScene.getGame();
            DemoGameScreen screen = gameScene.getScreen();

            Assertions.assertNotNull(game);
            Assertions.assertNotNull(screen);

            GameScreen engineScreen = screen.getScreen();
            Player person = game.getPlayer(DemoGames.FIRST_SLOT);
            Unit townHall = findTownHall(game, screen.getView(), person);

            game.getSystem(EconomySystem.KEY).setAmount(person, scenario.getMenu().getDemo().getContent().getGold(), GOLD);
            DemoHudAssert.assertOrderedSelection(engineScreen).select(townHall);
            scenario.runUpdate(UPDATE_MILLISECONDS);

            Key train = findKey(DemoHudAssert.assertCommandCard(engineScreen.getHud()).getButtons().getFirst().getHotkey());

            Assertions.assertNotNull(train, "the town hall's first button trains a unit");

            for (int entry = 0; entry < QUEUED_ENTRIES; entry++) {
                scenario.press(train);
            }

            scenario.runUpdate((long) DemoRules.TICK_MILLISECONDS * QUEUE_PROGRESS_TICKS);
            scenario.runFrame();

            float logicalWidth = width / scale;

            Assertions.assertEquals(logicalWidth, DemoHudAssert.assertConsolePlate(engineScreen.getHud()).getWidth(),
                                    "the console spans the logical width");

            Widget selection = DemoHudAssert.assertSelectionPanel(engineScreen.getHud());
            ProductionQueuePanel queue = screen.getQueuePanel();
            Widget region = engineScreen.getHud().getQueueRegion();
            Widget card = DemoHudAssert.assertCommandCard(engineScreen.getHud());
            UnitType townHallType = screen.getView().getUnitView(townHall).getType();

            Assertions.assertNotNull(townHallType);
            Assertions.assertEquals(QUEUED_ENTRIES, game.getSystem(ProductionSystem.KEY).getQueueLength(townHall), "the town hall trains");
            Assertions.assertSame(queue, engineScreen.getHud().findQueueRegionPart(), "the console hosts the queue panel");
            Assertions.assertNotNull(queue.findShownUnit(), "the queue panel shows the town hall's queue");
            Assertions.assertEquals(selection.getLeft() + selection.getWidth() + StandardHudLayout.SECTION_GAP, region.getLeft(),
                                    "the selection panel reaches the queue panel");
            Assertions.assertEquals(region.getLeft() + region.getWidth() + StandardHudLayout.SECTION_GAP, card.getLeft(),
                                    "the queue panel reaches the command card");
            Assertions.assertEquals(logicalWidth - StandardHudLayout.SECTION_GAP, card.getLeft() + card.getWidth(),
                                    "the command card ends a gap inside");

            float slot = measureSlot(engineScreen, queue, 0);

            Assertions.assertTrue(slot >= SMALLEST_QUEUE_SLOT, "a queue slot is " + slot + " wide");
            Assertions.assertTrue(font.measure(DemoClient.getName(townHallType)) <= selection.getWidth() - 2 * SELECTION_PADDING,
                                  "the selected unit's name fits the selection panel");
        }
    }

    @ParameterizedTest
    @CsvSource({"1280, 720, 1.0, 0", "1280, 720, 1.5, 1", "1280, 720, 2.0, 1", "1920, 1080, 1.5, 0", "2560, 1440, 1.0, 0"})
    void demo_game_screen_console_leaves_the_world_view_its_room_at_every_window_size_and_scale(int width, int height, float scale, int factionIndex,
                                                                                                @TempDir @NotNull Path storage) throws IOException,
                                                                                                                                       ManifestException,
                                                                                                                                       ModException {
        try (DemoClientScenario scenario = new DemoClientScenario(storage, width, height)) {
            Font font = scenario.getMenu().getDemo().getFont();

            scenario.getClient().setDisplayScale(DisplayScale.of(scale, 1));
            startGame(scenario, factionIndex);

            DemoGameScene gameScene = requireGameScene(scenario);
            Game game = gameScene.getGame();
            DemoGameScreen screen = gameScene.getScreen();

            Assertions.assertNotNull(game);
            Assertions.assertNotNull(screen);

            GameScreen engineScreen = screen.getScreen();
            Player person = game.getPlayer(DemoGames.FIRST_SLOT);
            Unit townHall = findTownHall(game, screen.getView(), person);

            game.getSystem(EconomySystem.KEY).setAmount(person, scenario.getMenu().getDemo().getContent().getGold(), GOLD);
            DemoHudAssert.assertOrderedSelection(engineScreen).select(townHall);
            scenario.runUpdate(UPDATE_MILLISECONDS);

            Key train = findKey(DemoHudAssert.assertCommandCard(engineScreen.getHud()).getButtons().getFirst().getHotkey());

            Assertions.assertNotNull(train, "the town hall's first button trains a unit");

            for (int entry = 0; entry < QUEUED_ENTRIES; entry++) {
                scenario.press(train);
            }

            scenario.runUpdate((long) DemoRules.TICK_MILLISECONDS * QUEUE_PROGRESS_TICKS);
            scenario.runFrame();

            int logicalHeight = scenario.getClient().getHeight();
            Widget console = DemoHudAssert.assertConsolePlate(engineScreen.getHud());
            Widget minimap = DemoHudAssert.assertMinimap(engineScreen.getHud());
            Widget selection = DemoHudAssert.assertSelectionPanel(engineScreen.getHud());
            ProductionQueuePanel queue = screen.getQueuePanel();
            Widget region = engineScreen.getHud().getQueueRegion();
            CommandCard card = DemoHudAssert.assertCommandCard(engineScreen.getHud());
            UnitType townHallType = screen.getView().getUnitView(townHall).getType();
            float worldRows = console.getTop() - StandardHudLayout.RESOURCE_BAR_HEIGHT;

            Assertions.assertNotNull(townHallType);
            Assertions.assertEquals(logicalHeight, console.getTop() + console.getHeight(), "the console stands on the bottom edge");
            Assertions.assertTrue(worldRows >= logicalHeight * SMALLEST_WORLD_SHARE,
                                  "the world view keeps " + worldRows + " of " + logicalHeight + " logical rows");

            for (Widget section : List.of(minimap, selection, region, card)) {
                Assertions.assertTrue(section.getTop() >= console.getTop() && section.getTop() + section.getHeight() <= logicalHeight,
                                      section.getClass().getSimpleName() + " lies on the console");
            }

            Camera camera = engineScreen.getCamera();
            Minimap engineMinimap = DemoHudAssert.assertMinimap(engineScreen.getHud());
            float mapAspect = (camera.getBoundsRight() - camera.getBoundsLeft()) / (camera.getBoundsBottom() - camera.getBoundsTop());

            Assertions.assertEquals(mapAspect, engineMinimap.getMapAreaWidth() / engineMinimap.getMapAreaHeight(), ASPECT_TOLERANCE,
                                    "the minimap shows the diamond at the map's aspect");
            Assertions.assertTrue(engineMinimap.getMapAreaWidth() >= engineMinimap.getWidth() - 1 ||
                                  engineMinimap.getMapAreaHeight() >= engineMinimap.getHeight() - 1,
                                  "the map fills its well along one side");
            Assertions.assertTrue(minimap.getWidth() > minimap.getHeight(), "the well is wider than high for the isometric map");
            Assertions.assertNotNull(queue.findShownUnit(), "the queue panel shows the town hall's queue");

            float slot = measureSlot(engineScreen, queue, 0);

            Assertions.assertTrue(slot >= SMALLEST_QUEUE_SLOT, "a queue slot is " + slot + " wide");
            Assertions.assertTrue(font.measure(DemoClient.getName(townHallType)) <= selection.getWidth() - 2 * SELECTION_PADDING,
                                  "the selected unit's name fits the selection panel");

            float buttonHeight = measureButtonHeight(card, card.getButtons().getFirst());

            Assertions.assertTrue(buttonHeight >= SMALLEST_COMMAND_BUTTON, "a command button is " + buttonHeight + " high");
        }
    }

    @Test
    void demo_game_screen_refuses_a_build_button_without_gold_with_a_message(@TempDir @NotNull Path storage) throws IOException,
                                                                                                                    ManifestException,
                                                                                                                    ModException {
        try (DemoClientScenario scenario = new DemoClientScenario(storage)) {
            startGame(scenario, 0);

            DemoGameScene gameScene = requireGameScene(scenario);
            Game game = gameScene.getGame();
            DemoGameScreen screen = gameScene.getScreen();

            Assertions.assertNotNull(game);
            Assertions.assertNotNull(screen);

            GameScreen engineScreen = screen.getScreen();
            Player person = game.getPlayer(DemoGames.FIRST_SLOT);
            Unit worker = findUnits(game, screen.getView(), person, UnitTag.WORKER).getFirst();

            game.getSystem(EconomySystem.KEY).setAmount(person, scenario.getMenu().getDemo().getContent().getGold(), 0);
            DemoHudAssert.assertOrderedSelection(engineScreen).select(worker);
            scenario.runUpdate(UPDATE_MILLISECONDS);

            CommandButton build = DemoHudAssert.assertCommandCard(engineScreen.getHud()).getButtons().stream()
                                               .filter(button -> button.getAction() instanceof ConstructAction)
                                               .findFirst()
                                               .orElseThrow();
            float[] point = findButtonPoint(DemoHudAssert.assertCommandCard(engineScreen.getHud()), build);
            Key hotkey = findKey(build.getHotkey());

            Assertions.assertNotNull(hotkey, "the build button has a hotkey");

            scenario.getClient().handleInput(InputEvent.createPointerMoved(point[0], point[1]));
            scenario.runFrame();
            scenario.press(hotkey);
            scenario.runFrame();

            Assertions.assertNull(engineScreen.getIssuer().getPendingAction(), "a refused build does not wait for its site");
            Assertions.assertTrue(screen.getConsole().getLines().contains(NO_GOLD_MESSAGE), "the refusal shows a message");
        }
    }

    @ParameterizedTest
    @CsvSource({"1280, 720, 2.0, 1", "1920, 1080, 1.0, 1", "1920, 1080, 2.0, 0", "2560, 1440, 1.0, 0"})
    void demo_game_screen_keeps_the_map_in_view_at_its_corner(int width, int height, float scale, int factionIndex,
                                                              @TempDir @NotNull Path storage) throws IOException,
                                                                                                     ManifestException,
                                                                                                     ModException {
        try (DemoClientScenario scenario = new DemoClientScenario(storage, width, height)) {
            scenario.getClient().setDisplayScale(DisplayScale.of(scale, 1));
            startGame(scenario, factionIndex);

            DemoGameScreen screen = requireGameScene(scenario).getScreen();

            Assertions.assertNotNull(screen);

            Camera camera = screen.getScreen().getCamera();

            camera.moveTo(camera.getBoundsLeft(), camera.getBoundsTop());
            scenario.runFrame();

            Path2D.Float outline = createMapOutline(camera);
            int voidPixels = 0;
            int mapPixels = 0;

            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    if (outline.contains(x / scale, y / scale)) {
                        mapPixels++;
                    } else {
                        voidPixels++;
                    }
                }
            }

            Assertions.assertTrue(voidPixels <= (voidPixels + mapPixels) * LARGEST_VOID_SHARE,
                                  "the void takes " + voidPixels + " of " + (voidPixels + mapPixels) + " pixels at the map's corner");
        }
    }

    @ParameterizedTest
    @CsvSource({"1280, 720, 2.0, 1", "1920, 1080, 1.0, 1", "1920, 1080, 2.0, 0", "2560, 1440, 1.0, 0"})
    void demo_game_screen_shows_a_queue_that_waits_for_supply_and_no_queue_region_without_a_queue(int width, int height, float scale, int factionIndex,
                                                                                                  @TempDir @NotNull Path storage) throws IOException,
                                                                                                                                         ManifestException,
                                                                                                                                         ModException {
        try (DemoClientScenario scenario = new DemoClientScenario(storage, width, height)) {
            CapacityKind supply = scenario.getMenu().getDemo().getContent().getSupply();

            scenario.getClient().setDisplayScale(DisplayScale.of(scale, 1));
            startGame(scenario, factionIndex);

            DemoGameScene gameScene = requireGameScene(scenario);
            Game game = gameScene.getGame();
            DemoGameScreen screen = gameScene.getScreen();

            Assertions.assertNotNull(game);
            Assertions.assertNotNull(screen);

            GameScreen engineScreen = screen.getScreen();
            GameView view = screen.getView();
            Player person = game.getPlayer(DemoGames.FIRST_SLOT);
            Unit townHall = findTownHall(game, view, person);
            Unit worker = findUnits(game, view, person, UnitTag.WORKER).getFirst();
            UnitType workerType = view.getUnitView(worker).getType();
            Widget selection = DemoHudAssert.assertSelectionPanel(engineScreen.getHud());
            Widget card = DemoHudAssert.assertCommandCard(engineScreen.getHud());

            Assertions.assertNotNull(workerType);

            DemoHudAssert.assertOrderedSelection(engineScreen).select(worker);
            scenario.runUpdate(UPDATE_MILLISECONDS);
            scenario.runFrame();

            Assertions.assertEquals(selection.getLeft() + selection.getWidth() + StandardHudLayout.SECTION_GAP, card.getLeft(),
                                    "without a queue the selection panel reaches the command card");

            while (view.getCapacityUsed(person, supply) < view.getCapacityProvided(person, supply)) {
                Assertions.assertNotNull(spawnUnit(game, person, workerType, view.getUnitView(townHall).getX(), view.getUnitView(townHall).getY()));
            }

            game.getSystem(EconomySystem.KEY).setAmount(person, scenario.getMenu().getDemo().getContent().getGold(), GOLD);
            DemoHudAssert.assertOrderedSelection(engineScreen).select(townHall);
            scenario.runUpdate(UPDATE_MILLISECONDS);

            Key train = findKey(DemoHudAssert.assertCommandCard(engineScreen.getHud()).getButtons().getFirst().getHotkey());

            Assertions.assertNotNull(train, "the town hall's first button trains a unit");

            scenario.press(train);
            scenario.runUpdate(UPDATE_MILLISECONDS);
            scenario.runUpdate(UPDATE_MILLISECONDS);

            Widget region = engineScreen.getHud().getQueueRegion();

            Assertions.assertEquals(1, game.getSystem(ProductionSystem.KEY).getQueueLength(townHall), "the town hall queues the unit");
            Assertions.assertEquals(1, screen.getConsole().getLines().stream().filter(NO_SUPPLY_MESSAGE::equals).count(),
                                    "the wait shows its message once");

            scenario.runFrame();

            Assertions.assertEquals(region.getLeft() + region.getWidth() + StandardHudLayout.SECTION_GAP, card.getLeft(), "the queue region is back");

            CommandButton trainButton = DemoHudAssert.assertCommandCard(engineScreen.getHud()).getButtons().getFirst();
            float[] trainPoint = findButtonPoint(DemoHudAssert.assertCommandCard(engineScreen.getHud()), trainButton);

            Assertions.assertNull(trainButton.getAction().findRefusal(engineScreen.getIssuer()), "the train button stays enabled at the cap");

            ActionVerdict warning = trainButton.getAction().findWarning(engineScreen.getIssuer());

            Assertions.assertNotNull(warning, "the train button's tooltip warns that a further unit waits for supply too");
            Assertions.assertSame(ActionVerdict.Reason.MISSING_CAPACITY, warning.getReason());
            Assertions.assertSame(supply, warning.getCapacityKind());

            scenario.getClient().handleInput(InputEvent.createPointerMoved(trainPoint[0] * scale, trainPoint[1] * scale));
            scenario.runFrame();
        }
    }

    @ParameterizedTest
    @CsvSource({"1280, 720, 1.0, 0", "1920, 1080, 2.0, 1"})
    void demo_game_screen_shows_the_ghost_of_a_waiting_building_and_the_rally_point_of_a_producer(int width, int height, float scale, int factionIndex,
                                                                                                  @TempDir @NotNull Path storage) throws IOException,
                                                                                                                                         ManifestException,
                                                                                                                                         ModException {
        try (DemoClientScenario scenario = new DemoClientScenario(storage, width, height)) {
            scenario.getClient().setDisplayScale(DisplayScale.of(scale, 1));
            startGame(scenario, factionIndex);

            DemoGameScene gameScene = requireGameScene(scenario);
            Game game = gameScene.getGame();
            DemoGameScreen screen = gameScene.getScreen();

            Assertions.assertNotNull(game);
            Assertions.assertNotNull(screen);

            GameScreen engineScreen = screen.getScreen();
            GameView view = screen.getView();
            Player person = game.getPlayer(DemoGames.FIRST_SLOT);
            Unit townHall = findTownHall(game, view, person);
            Unit worker = findUnits(game, view, person, UnitTag.WORKER).getFirst();
            UnitView hallView = view.getUnitView(townHall);

            game.getSystem(EconomySystem.KEY).setAmount(person, scenario.getMenu().getDemo().getContent().getGold(), GOLD);
            DemoHudAssert.assertOrderedSelection(engineScreen).select(worker);
            scenario.runUpdate(UPDATE_MILLISECONDS);

            CommandButton build = DemoHudAssert.assertCommandCard(engineScreen.getHud()).getButtons().stream()
                                               .filter(button -> button.getAction() instanceof ConstructAction)
                                               .findFirst()
                                               .orElseThrow();
            Key hotkey = findKey(build.getHotkey());

            Assertions.assertNotNull(hotkey, "the build button has a hotkey");

            scenario.press(hotkey);

            float[] blocked = toFramePixels(engineScreen, hallView.getX(), hallView.getY(), scale);

            scenario.getClient().handleInput(InputEvent.createPointerMoved(blocked[0], blocked[1]));
            scenario.runFrame();

            PlacementLayer placement = engineScreen.getPlacement();

            Assertions.assertSame(((ConstructAction) build.getAction()).getBuildingType(), placement.getType(), "the building waits for its site");
            Assertions.assertInstanceOf(UnitSpriteLayer.class, placement.getGhost(), "the building's sprite is its ghost");
            Assertions.assertFalse(placement.isBuildable(), "the site over the town hall is blocked");

            // Left of the town hall on the screen: the same distance down the map's x axis and up its y axis.
            float[] free = toFramePixels(engineScreen, hallView.getX() - SITE_DISTANCE, hallView.getY() + SITE_DISTANCE, scale);

            scenario.getClient().handleInput(InputEvent.createPointerMoved(free[0], free[1]));
            scenario.runFrame();

            Assertions.assertTrue(placement.isBuildable(), "free ground beside the town hall takes the building");

            scenario.press(Key.ESCAPE);
            DemoHudAssert.assertOrderedSelection(engineScreen).select(townHall);
            scenario.runUpdate(UPDATE_MILLISECONDS);

            List<CommandButton> hallButtons = DemoHudAssert.assertCommandCard(engineScreen.getHud()).getButtons();

            Assertions.assertTrue(hallButtons.stream().anyMatch(button -> button.getAction() instanceof RallyAction),
                                  "the town hall's card has a rally button");

            // Right of the town hall on the screen, towards the gold mines.
            float[] rally = toFramePixels(engineScreen, hallView.getX() + SITE_DISTANCE, hallView.getY() - SITE_DISTANCE, scale);

            scenario.click(PointerButton.RIGHT, rally[0], rally[1]);
            scenario.runUpdate(DemoRules.TICK_MILLISECONDS);
            scenario.runFrame();

            Assertions.assertNotNull(hallView.find(UnitFacets.RALLY_POINT), "a right press sets the town hall's rally point");
        }
    }

    @Test
    void demo_game_screen_shows_what_a_selected_worker_does_and_the_gold_it_carries(@TempDir @NotNull Path storage) throws IOException,
                                                                                                                           ManifestException,
                                                                                                                           ModException {
        try (DemoClientScenario scenario = new DemoClientScenario(storage)) {
            startGame(scenario, 0);

            DemoGameScene gameScene = requireGameScene(scenario);
            Game game = gameScene.getGame();
            DemoGameScreen screen = gameScene.getScreen();

            Assertions.assertNotNull(game);
            Assertions.assertNotNull(screen);

            GameView view = screen.getView();
            StandardHarvestSystem harvest = (StandardHarvestSystem) game.getSystem(HarvestSystem.KEY);
            Unit worker = findUnits(game, view, game.getPlayer(DemoGames.FIRST_SLOT), UnitTag.WORKER).getFirst();
            Unit mine = harvest.findResourceContainer(null, view.getUnitView(worker).getX(), view.getUnitView(worker).getY(), MINE_RANGE);
            OrderType gather = gameScene.getDemo().getContent().getOrders().getGather();

            Assertions.assertNotNull(mine);

            game.getSystem(OrderSystem.KEY).assignOrder(worker, gather, OrderTarget.of(mine.getPositionX(), mine.getPositionY(), mine));
            DemoHudAssert.assertOrderedSelection(screen.getScreen()).select(worker);

            for (int update = 0; update < GATHER_UPDATES && harvest.getCarriedAmount(worker) == 0; update++) {
                scenario.runUpdate(UPDATE_MILLISECONDS);
            }

            scenario.runFrame();

            UnitView workerView = view.getUnitView(worker);
            ResourceView carried = workerView.find(UnitFacets.RESOURCES);
            OrderTexts texts = DemoHudAssert.assertSelectionPanel(screen.getScreen().getHud()).getOrderTexts();

            Assertions.assertNotNull(texts);
            Assertions.assertNotNull(carried, "the worker carries gold");
            Assertions.assertTrue(carried.getCarriedAmount() > 0, "the worker carries gold");
            Assertions.assertNotNull(texts.findText(workerView.getOrderType()), "the worker's order has a text: " + workerView.getOrderType());

            DemoHudAssert.assertOrderedSelection(screen.getScreen()).select(mine);
            scenario.runUpdate(UPDATE_MILLISECONDS);
            scenario.runFrame();

            ResourceView held = view.getUnitView(mine).find(UnitFacets.RESOURCES);

            Assertions.assertNotNull(held, "the mine shows the gold it holds");
            Assertions.assertTrue(held.getHeldAmount() > 0, "the mine shows the gold it holds");
        }
    }

    @Test
    void demo_game_screen_counts_the_kills_of_a_selected_fighter(@TempDir @NotNull Path storage) throws IOException,
                                                                                                        ManifestException,
                                                                                                        ModException {
        try (DemoClientScenario scenario = new DemoClientScenario(storage)) {
            Faction faction = scenario.getMenu().getDemo().getContent().getFactions().getFirst();

            startGame(scenario, 0);

            DemoGameScene gameScene = requireGameScene(scenario);
            Game game = gameScene.getGame();
            DemoGameScreen screen = gameScene.getScreen();

            Assertions.assertNotNull(game);
            Assertions.assertNotNull(screen);

            GameView view = screen.getView();
            Player person = game.getPlayer(DemoGames.FIRST_SLOT);
            Player computer = game.getPlayer(DemoGames.SECOND_SLOT);
            Unit townHall = findTownHall(game, view, person);
            UnitType fighterType = findFighterType(game, faction);
            Unit fighter = spawnUnit(game, person, fighterType, view.getUnitView(townHall).getX(), view.getUnitView(townHall).getY());
            Unit victim = findUnits(game, view, computer, UnitTag.WORKER).getFirst();

            Assertions.assertNotNull(fighter);

            game.getSystem(CombatSystem.KEY).dealDamage(victim, game.getSystem(CombatSystem.KEY).getHitPoints(victim), fighter);
            DemoHudAssert.assertOrderedSelection(screen.getScreen()).select(fighter);
            scenario.runUpdate(UPDATE_MILLISECONDS);
            scenario.runFrame();

            CombatView combat = view.getUnitView(fighter).find(UnitFacets.COMBAT);

            Assertions.assertNotNull(combat);
            Assertions.assertEquals(1, combat.getKillCount(), "the fighter counts its kill");
        }
    }

    @Test
    void demo_game_screen_pings_the_minimap_where_a_unit_of_the_person_takes_damage(@TempDir @NotNull Path storage) throws IOException,
                                                                                                                           ManifestException,
                                                                                                                           ModException {
        try (DemoClientScenario scenario = new DemoClientScenario(storage)) {
            startGame(scenario, 0);

            DemoGameScene gameScene = requireGameScene(scenario);
            Game game = gameScene.getGame();
            DemoGameScreen screen = gameScene.getScreen();

            Assertions.assertNotNull(game);
            Assertions.assertNotNull(screen);

            Unit worker = findUnits(game, screen.getView(), game.getPlayer(DemoGames.FIRST_SLOT), UnitTag.WORKER).getFirst();

            scenario.runUpdate(UPDATE_MILLISECONDS);

            MinimapPings pings = DemoHudAssert.assertMinimap(screen.getScreen().getHud()).getPings();

            Assertions.assertFalse(pings.isAnyActive(), "no ping before the damage");

            game.getSystem(CombatSystem.KEY).setHitPoints(worker, game.getSystem(CombatSystem.KEY).getHitPoints(worker) / 2);
            scenario.runUpdate(DemoRules.TICK_MILLISECONDS);

            Assertions.assertTrue(pings.isAnyActive(), "the damage pings the minimap");
            Assertions.assertSame(DemoNotifications.ATTACK_PING, pings.findKind(0), "with the demo's attack ping");
        }
    }
}
