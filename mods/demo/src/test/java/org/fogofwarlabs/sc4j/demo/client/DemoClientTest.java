package org.fogofwarlabs.sc4j.demo.client;

import org.fogofwarlabs.sc4j.demo.game.DemoGames;
import org.fogofwarlabs.sc4j.demo.rules.DemoRules;
import org.fogofwarlabs.sc4j.engine.app.GameFileListScene;
import org.fogofwarlabs.sc4j.engine.client.camera.ViewTransform;
import org.fogofwarlabs.sc4j.engine.client.command.ConstructAction;
import org.fogofwarlabs.sc4j.engine.client.display.DetailSet;
import org.fogofwarlabs.sc4j.engine.client.display.DisplayScale;
import org.fogofwarlabs.sc4j.engine.client.game.GameScreen;
import org.fogofwarlabs.sc4j.engine.client.hud.*;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.client.render.PictureRenderer;
import org.fogofwarlabs.sc4j.engine.client.text.TextStyle;
import org.fogofwarlabs.sc4j.engine.client.ui.ComboBox;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.view.UnitView;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameTimeUtils;
import org.fogofwarlabs.sc4j.engine.game.PlayerOutcome;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.ConstructionSystem;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.engine.resource.ResourceKey;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Picture;
import org.fogofwarlabs.sc4j.engine.session.SimulationPacer;
import org.fogofwarlabs.sc4j.install.ModFiles;
import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * Tests the demo's client offscreen: from the main menu through the game setup and the loading screen into a game against the computer (an arrow key
 * released while the console is open stops scrolling, training and building through the command card, the computer's units coming to the person's
 * base), to the outcome screen and its stored replay, and through the replay list (players named by their factions) into the replay viewer with
 * its speed and seek commands by game time, its replay panel (seek bar, next player) and the followed player's top bar and skin. At a display scale
 * the main menu keeps its logical layout, is drawn larger with the font's detail face and takes the pointer in logical units, and the game screen
 * draws the skin pictures and the cursor from their detail pictures. The queue panel of the selected town hall cancels the pressed slot with its full
 * cost back, and the one slot of a building under construction cancels the construction, at scale 1 and 2.
 */
final class DemoClientTest {
    private static final long UPDATE_MILLISECONDS = (long) DemoRules.TICK_MILLISECONDS * SimulationPacer.DEFAULT_MAXIMUM_TICKS_PER_UPDATE;
    private static final int TICK_LIMIT = 60000;
    private static final int TRAINING_TICKS = 200;
    private static final int START_WORKERS = 4;

    private static final int CENTER_X = DemoClientScenario.WIDTH / 2;
    private static final int CENTER_Y = DemoClientScenario.HEIGHT / 2;
    private static final int SITE_STEP = 48;
    private static final int SITE_TRIES = 8;

    private static final int WAVE_SIZE = 3;

    private static final int LATE_PERCENT = 92;
    private static final int PERCENT = 100;
    /**
     * The game time the replay viewer seeks to, and its tick.
     */
    private static final @NotNull String SEEK_TIME = "2:06";
    private static final int SEEK_TICK = 3000;
    /**
     * The earlier game time the replay viewer seeks back to, and its tick.
     */
    private static final @NotNull String SEEK_BACK_TIME = "1:03";
    private static final int SEEK_BACK_TICK = 1500;
    private static final @NotNull String END_TIME = "99:00";

    private static final @NotNull String REPLAY_PLAYERS = "Dawnhold vs Cindermaw";
    private static final int PLAYERS_COLUMN = 1;

    private static final @NotNull String TILLER = "tiller";
    private static final @NotNull String HEARTHSTEAD = "hearthstead";
    private static final @NotNull String EMBER_LODGE = "ember-lodge";

    private static final int SECOND_FACTION = 1;

    private static final int QUEUE_GOLD = 1000;
    private static final int QUEUED_ENTRIES = 3;
    private static final int QUEUE_PROGRESS_TICKS = 20;
    private static final int TILLER_COST = 50;

    private static final @NotNull String LARDER = "larder";
    private static final @NotNull String GOLD_MINE = "gold-mine";
    private static final @NotNull String NO_GOLD_MESSAGE = "Not enough Gold.";
    private static final int LARDER_COST = 100;
    private static final int GATHER_TICKS = 6000;

    private static final @NotNull String CANCEL_LABEL = "Cancel";

    private static final float HALF = 2;

    /**
     * The size multiple of a detail picture and of the font's detail face.
     */
    private static final int DETAIL_MULTIPLE = 2;

    /**
     * The site steps of the first larder site the person tries, and the rows the tried sites alternate between.
     */
    private static final int FIRST_SITE_STEPS = 2;
    private static final int SITE_ROWS = 2;

    /**
     * The offset into a replay panel button from its top left pixel.
     */
    private static final int BUTTON_INSET = 2;

    /**
     * The logical size of the main menu dialog and the centre of its Start game button in the dialog.
     */
    private static final int MENU_WIDTH = 400;
    private static final int MENU_HEIGHT = 448;
    private static final int START_BUTTON_X = 200;
    private static final int START_BUTTON_Y = 134;

    /**
     * Skin pictures of both factions and the shared pictures that have a detail picture at twice the size.
     */
    private static final @NotNull List<@NotNull String> DETAIL_PICTURES = List.of(
            "dawnhold-panel", "dawnhold-button-normal", "dawnhold-topbar", "dawnhold-console-command", "dawnhold-slot", "dawnhold-order-move",
            "cindermaw-panel", "cindermaw-console-selection", "cindermaw-supply",
            "emblem-dawnhold", "emblem-cindermaw", "icon-tiller", "portrait-tiller", "portrait-ember-lodge", "resource-gold"
    );

    private static @NotNull List<@NotNull Unit> findUnits(@NotNull GameView view, @NotNull Player owner, @NotNull String typeId) {
        return view.getUnits().stream().filter(unit -> {
            UnitView unitView = view.getUnitView(unit);
            UnitType type = unitView.getType();

            return unitView.getOwner() == owner && type != null && type.getId().getName().equals(typeId);
        }).toList();
    }

    /**
     * Finds the gold mine nearest to the town hall.
     */
    private static @NotNull Unit findNearestMine(@NotNull GameView view, @NotNull UnitView townHall) {
        Unit nearest = null;
        long nearestDistance = Long.MAX_VALUE;

        for (Unit unit : view.getUnits()) {
            UnitView unitView = view.getUnitView(unit);
            UnitType type = unitView.getType();
            long distanceX = unitView.getX() - townHall.getX();
            long distanceY = unitView.getY() - townHall.getY();

            if (type != null && type.getId().getName().equals(GOLD_MINE) && distanceX * distanceX + distanceY * distanceY < nearestDistance) {
                nearest         = unit;
                nearestDistance = distanceX * distanceX + distanceY * distanceY;
            }
        }

        return Assertions.assertInstanceOf(Unit.class, nearest, "the map has a gold mine");
    }

    /**
     * Finds the logical middle of a filled queue slot by searching the HUD's queue region for the slot under the pointer.
     */
    private static float @NotNull [] findSlot(@NotNull GameScreen screen, @NotNull ProductionQueuePanel panel, int slot) {
        Widget region = screen.getHud().getQueueRegion();
        float left = Float.MAX_VALUE;
        float top = Float.MAX_VALUE;
        float right = -1;
        float bottom = -1;

        for (float y = region.getTop(); y < region.getTop() + region.getHeight(); y++) {
            for (float x = region.getLeft(); x < region.getLeft() + region.getWidth(); x++) {
                if (panel.findSlotAt(x, y) == slot) {
                    left   = Math.min(left, x);
                    top    = Math.min(top, y);
                    right  = Math.max(right, x);
                    bottom = Math.max(bottom, y);
                }
            }
        }

        Assertions.assertTrue(right >= 0, "queue slot " + slot + " is shown");

        return new float[]{(left + right) / HALF, (top + bottom) / HALF};
    }

    /**
     * Places a larder under construction for a worker's owner on the first free site on a diagonal away from the town hall.
     */
    private static @NotNull Unit placeLarder(@NotNull Game game, @NotNull Unit worker, @NotNull UnitView townHall) {
        ConstructionSystem construction = game.getSystem(ConstructionSystem.KEY);
        UnitType larder = game.getContent().getDefinition().getTypes(UnitType.KIND).getTypes().stream()
                              .filter(type -> type.getId().getName().equals(LARDER)).findFirst().orElseThrow();

        for (int attempt = 1; attempt <= SITE_TRIES; attempt++) {
            int offset = SITE_STEP * attempt;
            Unit building = construction.requireSteps().placeBuilding(worker, larder, townHall.getX() + offset, townHall.getY() + offset);

            if (building != null) {
                return building;
            }
        }

        return Assertions.fail("No free site for the larder.");
    }

    private static @NotNull List<@NotNull Unit> findVisibleEnemyFighters(@NotNull Game game, @NotNull GameView view, @NotNull Player person) {
        List<Unit> units = view.getUnits();
        List<Unit> fighters = new ArrayList<>();

        for (Unit unit : units) {
            UnitView unitView = view.getUnitView(unit);
            UnitType type = unitView.getType();

            if (type != null && unitView.getOwner() == game.getPlayer(DemoGames.SECOND_SLOT) && view.isUnitVisible(person, unitView.getUnit()) &&
                !game.getContent().getTable(UnitType.KIND).has(UnitProperties.TAGS, type, UnitTag.STRUCTURE) &&
                !game.getContent().getTable(UnitType.KIND).has(UnitProperties.TAGS, type, UnitTag.WORKER)) {
                fighters.add(unitView.getUnit());
            }
        }

        return fighters;
    }

    @ParameterizedTest
    @ValueSource(floats = {1.0f, 1.5f, 2.0f})
    void demo_client_lays_the_main_menu_out_in_logical_units_at_a_display_scale(float scale, @TempDir @NotNull Path storage) throws IOException,
                                                                                                                                    ManifestException,
                                                                                                                                    ModException {
        try (DemoClientScenario scenario = new DemoClientScenario(storage, Math.round(DemoClientScenario.WIDTH * scale),
                                                                  Math.round(DemoClientScenario.HEIGHT * scale))) {
            scenario.getClient().setDisplayScale(DisplayScale.of(scale, 1));
            scenario.runFrame();

            Assertions.assertEquals(DemoClientScenario.WIDTH, scenario.getClient().getWidth());
            Assertions.assertEquals(DemoClientScenario.HEIGHT, scenario.getClient().getHeight());
            Assertions.assertEquals(scale > 1 ? DETAIL_MULTIPLE : 1,
                                    scenario.getMenu().getDemo().getFont().findDrawnMultiple(scenario.getClient().getCanvas(), TextStyle.DEFAULT));

            // The Start game button is at its logical place: a click there in framebuffer pixels opens the game setup.
            float buttonX = (DemoClientScenario.WIDTH - MENU_WIDTH) / 2f + START_BUTTON_X;
            float buttonY = (DemoClientScenario.HEIGHT - MENU_HEIGHT) / 2f + START_BUTTON_Y;

            scenario.click(PointerButton.LEFT, buttonX * scale, buttonY * scale);
            scenario.runFrame();
            Assertions.assertInstanceOf(GameSetupScene.class, scenario.getScene());
        }
    }

    @ParameterizedTest
    @ValueSource(floats = {1.0f, 2.0f})
    void demo_client_draws_the_game_screen_from_detail_pictures_at_a_display_scale(float scale, @TempDir @NotNull Path storage) throws IOException,
                                                                                                                                       ManifestException,
                                                                                                                                       ModException {
        try (DemoClientScenario scenario = new DemoClientScenario(storage, Math.round(DemoClientScenario.WIDTH * scale),
                                                                  Math.round(DemoClientScenario.HEIGHT * scale))) {
            scenario.getClient().setDisplayScale(DisplayScale.of(scale, 1));
            scenario.runFrame();
            scenario.type("s");
            scenario.runFrame();
            scenario.press(Key.ENTER);
            scenario.runFrame();
            scenario.runFrame();
            scenario.runFrame();
            scenario.runFrame();

            DemoGameScene gameScene = Assertions.assertInstanceOf(DemoGameScene.class, scenario.getScene());
            Game game = gameScene.getGame();
            DemoGameScreen screen = gameScene.getScreen();

            Assertions.assertNotNull(game);
            Assertions.assertNotNull(screen);

            GameScreen engineScreen = screen.getScreen();
            GameView view = screen.getView();
            UnitView townHall = view.getUnitView(findUnits(view, game.getPlayer(DemoGames.FIRST_SLOT), HEARTHSTEAD).getFirst());
            ViewTransform viewport = engineScreen.getCamera().getTransform();

            scenario.runUpdate(UPDATE_MILLISECONDS);
            scenario.runFrame();
            scenario.click(PointerButton.LEFT, viewport.worldToScreenX(townHall.getX(), townHall.getY()) * scale,
                           viewport.worldToScreenY(townHall.getX(), townHall.getY()) * scale);
            scenario.runUpdate(DemoRules.TICK_MILLISECONDS);
            scenario.runFrame();

            Assertions.assertEquals(1, engineScreen.getSelection().getSize(), "a press on the town hall at its logical place selects it");
            Assertions.assertEquals(DemoClientScenario.WIDTH, engineScreen.getCamera().getScreenWidth(), "the screen is in logical units");

            try (PictureRenderer pictures = new PictureRenderer(scenario.getClient().getCanvas(), gameScene.getDemo().getContent().getPack())) {
                for (String id : DETAIL_PICTURES) {
                    Assertions.assertEquals(scale > 1 ? DETAIL_MULTIPLE : 1, pictures.findDrawnMultiple(pictures.getPicture(ResourceKey.of(id)), 1),
                                            id);
                }
            }

            DetailSet<Picture> cursor = gameScene.getDemo().getSkin().getCursor().getShown();

            Assertions.assertNotNull(cursor);
            Assertions.assertEquals(scale > 1 ? DETAIL_MULTIPLE : 1, cursor.findMultiple(Math.round(scale)),
                                    "the cursor at the cursor surface's scale");
        }
    }

    @ParameterizedTest
    @ValueSource(floats = {1.0f, 2.0f})
    void demo_client_queue_panel_cancels_the_pressed_slot_and_a_construction(float scale, @TempDir @NotNull Path storage) throws IOException,
                                                                                                                                 ManifestException,
                                                                                                                                 ModException {
        try (DemoClientScenario scenario = new DemoClientScenario(storage, Math.round(DemoClientScenario.WIDTH * scale),
                                                                  Math.round(DemoClientScenario.HEIGHT * scale))) {
            scenario.getClient().setDisplayScale(DisplayScale.of(scale, 1));
            scenario.runFrame();
            scenario.type("s");
            scenario.runFrame();
            scenario.press(Key.ENTER);
            scenario.runFrame();
            scenario.runFrame();
            scenario.runFrame();
            scenario.runFrame();

            DemoGameScene gameScene = Assertions.assertInstanceOf(DemoGameScene.class, scenario.getScene());
            Game game = gameScene.getGame();
            DemoGameScreen screen = gameScene.getScreen();

            Assertions.assertNotNull(game);
            Assertions.assertNotNull(screen);

            GameScreen engineScreen = screen.getScreen();
            ProductionQueuePanel panel = screen.getQueuePanel();
            GameView view = screen.getView();
            Player person = game.getPlayer(DemoGames.FIRST_SLOT);
            Unit townHall = findUnits(view, person, HEARTHSTEAD).getFirst();
            ResourceKind gold = gameScene.getDemo().getContent().getGold();

            game.getSystem(EconomySystem.KEY).setAmount(person, gold, QUEUE_GOLD);
            DemoHudAssert.assertOrderedSelection(engineScreen).select(townHall);
            scenario.runUpdate(DemoRules.TICK_MILLISECONDS);

            for (int entry = 0; entry < QUEUED_ENTRIES; entry++) {
                scenario.press(Key.T);
            }

            scenario.runUpdate(DemoRules.TICK_MILLISECONDS * QUEUE_PROGRESS_TICKS);

            Assertions.assertEquals(QUEUED_ENTRIES, game.getSystem(ProductionSystem.KEY).getQueueLength(townHall));
            Assertions.assertEquals(QUEUE_GOLD - QUEUED_ENTRIES * TILLER_COST, game.getSystem(EconomySystem.KEY).getAmount(person, gold));
            Assertions.assertTrue(DemoHudAssert.assertCommandCard(engineScreen.getHud()).getButtons().stream()
                                               .anyMatch(button -> button.getLabel().equals(CANCEL_LABEL)),
                                  "the command card shows the cancel button");

            scenario.runFrame();

            float[] secondSlot = findSlot(engineScreen, panel, 1);

            scenario.getClient().handleInput(InputEvent.createPointerMoved(secondSlot[0] * scale, secondSlot[1] * scale));
            scenario.runFrame();
            scenario.click(PointerButton.LEFT, secondSlot[0] * scale, secondSlot[1] * scale);
            scenario.runUpdate(DemoRules.TICK_MILLISECONDS);

            Assertions.assertEquals(QUEUED_ENTRIES - 1, game.getSystem(ProductionSystem.KEY).getQueueLength(townHall),
                                    "the pressed slot is cancelled");
            Assertions.assertEquals(QUEUE_GOLD - (QUEUED_ENTRIES - 1) * TILLER_COST, game.getSystem(EconomySystem.KEY).getAmount(person, gold),
                                    "the full cost comes back");

            Unit tiller = findUnits(view, person, TILLER).getFirst();
            Unit larder = placeLarder(game, tiller, view.getUnitView(townHall));

            DemoHudAssert.assertOrderedSelection(engineScreen).select(larder);
            scenario.runUpdate(DemoRules.TICK_MILLISECONDS * QUEUE_PROGRESS_TICKS);
            scenario.runFrame();

            List<CommandButton> buttons = DemoHudAssert.assertCommandCard(engineScreen.getHud()).getButtons();

            Assertions.assertEquals(List.of(CANCEL_LABEL), buttons.stream().map(CommandButton::getLabel).toList(),
                                    "a building under construction shows only the cancel button");

            float[] constructionSlot = findSlot(engineScreen, panel, 0);

            scenario.click(PointerButton.LEFT, constructionSlot[0] * scale, constructionSlot[1] * scale);
            scenario.runUpdate(DemoRules.TICK_MILLISECONDS);

            Assertions.assertTrue(findUnits(view, person, LARDER).isEmpty(), "the construction is cancelled");
            Assertions.assertEquals(QUEUE_GOLD - (QUEUED_ENTRIES - 1) * TILLER_COST, game.getSystem(EconomySystem.KEY).getAmount(person, gold),
                                    "the construction's full cost comes back");
        }
    }

    @Test
    void demo_client_plays_a_game_from_the_main_menu_and_views_its_replay(@TempDir @NotNull Path storage) throws IOException,
                                                                                                                 ManifestException,
                                                                                                                 ModException {
        try (DemoClientScenario scenario = new DemoClientScenario(storage)) {
            scenario.runFrame();
            Assertions.assertSame(scenario.getMenu(), scenario.getScene());

            scenario.type("s");
            scenario.runFrame();
            Assertions.assertInstanceOf(GameSetupScene.class, scenario.getScene());

            scenario.press(Key.ENTER);
            scenario.runFrame();

            LoadingScene loading = Assertions.assertInstanceOf(LoadingScene.class, scenario.getScene());

            scenario.runFrame();
            scenario.runFrame();
            scenario.runFrame();

            DemoGameScene gameScene = Assertions.assertInstanceOf(DemoGameScene.class, scenario.getScene());

            Assertions.assertSame(loading.getGame(), gameScene, "the loading screen hands over to the game");

            Game game = gameScene.getGame();
            DemoGameScreen screen = gameScene.getScreen();

            Assertions.assertNotNull(game);
            Assertions.assertNotNull(screen);

            GameView view = screen.getView();
            GameScreen engineScreen = screen.getScreen();
            Player person = game.getPlayer(DemoGames.FIRST_SLOT);

            Unit townHall = findUnits(view, person, HEARTHSTEAD).getFirst();
            UnitView townHallView = view.getUnitView(townHall);
            ViewTransform viewport = engineScreen.getCamera().getTransform();

            scenario.runUpdate(UPDATE_MILLISECONDS);
            scenario.runFrame();

            float startX = engineScreen.getCamera().getX();

            scenario.getClient().handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.RIGHT, 0));
            scenario.runUpdate(DemoRules.TICK_MILLISECONDS);
            Assertions.assertNotEquals(startX, engineScreen.getCamera().getX(), "a held arrow key scrolls the camera");

            scenario.press(Key.ENTER);
            Assertions.assertTrue(screen.getConsole().isOpen(), "Enter opens the console while the arrow key is held");

            scenario.getClient().handleInput(InputEvent.createKey(InputEvent.Type.KEY_RELEASED, Key.RIGHT, 0));
            scenario.press(Key.ESCAPE);

            float scrolledX = engineScreen.getCamera().getX();
            float scrolledY = engineScreen.getCamera().getY();

            scenario.runUpdate(DemoRules.TICK_MILLISECONDS);
            Assertions.assertEquals(scrolledX, engineScreen.getCamera().getX(), "the arrow key released in the console stops scrolling");
            Assertions.assertEquals(scrolledY, engineScreen.getCamera().getY());

            scenario.click(PointerButton.LEFT, viewport.worldToScreenX(townHallView.getX(), townHallView.getY()),
                           viewport.worldToScreenY(townHallView.getX(), townHallView.getY()));
            Assertions.assertEquals(1, engineScreen.getSelection().getSize(), "a press on the town hall selects it");

            scenario.runUpdate(DemoRules.TICK_MILLISECONDS);
            Assertions.assertEquals("Tiller", DemoHudAssert.assertCommandCard(engineScreen.getHud()).getButtons().getFirst().getLabel(),
                                    "the town hall trains tillers");

            scenario.press(Key.T);

            for (int tick = 0; tick < TRAINING_TICKS; tick += SimulationPacer.DEFAULT_MAXIMUM_TICKS_PER_UPDATE) {
                scenario.runUpdate(UPDATE_MILLISECONDS);
            }

            List<Unit> tillers = findUnits(view, person, TILLER);

            Assertions.assertEquals(START_WORKERS + 1, tillers.size(), "the trained tiller joins the start workers");

            DemoHudAssert.assertOrderedSelection(engineScreen).select(tillers.getFirst());
            scenario.runUpdate(DemoRules.TICK_MILLISECONDS);
            scenario.press(Key.L);
            Assertions.assertNull(engineScreen.getIssuer().getPendingAction(), "the larder is refused without its gold");
            Assertions.assertTrue(screen.getConsole().getLines().contains(NO_GOLD_MESSAGE), "the refusal shows a message");

            DemoHudAssert.assertOrderedSelection(engineScreen).select(tillers);

            UnitView mine = view.getUnitView(findNearestMine(view, townHallView));

            scenario.click(PointerButton.RIGHT, viewport.worldToScreenX(mine.getX(), mine.getY()), viewport.worldToScreenY(mine.getX(), mine.getY()));

            for (int tick = 0; tick < GATHER_TICKS &&
                               game.getSystem(EconomySystem.KEY).getAmount(person, gameScene.getDemo().getContent().getGold()) < LARDER_COST;
                 tick += SimulationPacer.DEFAULT_MAXIMUM_TICKS_PER_UPDATE) {
                scenario.runUpdate(UPDATE_MILLISECONDS);
            }

            DemoHudAssert.assertOrderedSelection(engineScreen).select(tillers.getFirst());
            scenario.runUpdate(DemoRules.TICK_MILLISECONDS);
            scenario.press(Key.L);
            Assertions.assertInstanceOf(ConstructAction.class, engineScreen.getIssuer().getPendingAction(),
                                        "with the gathered gold the larder waits for its site");

            for (int attempt = 0; attempt < SITE_TRIES && engineScreen.getIssuer().getPendingAction() != null; attempt++) {
                scenario.runUpdate(DemoRules.TICK_MILLISECONDS);
                scenario.runFrame();
                scenario.click(PointerButton.LEFT, CENTER_X + SITE_STEP * (attempt + FIRST_SITE_STEPS), CENTER_Y + SITE_STEP * (attempt % SITE_ROWS));
            }

            Assertions.assertNull(engineScreen.getIssuer().getPendingAction(), "a press on buildable ground orders the larder");

            scenario.runUpdate(UPDATE_MILLISECONDS);
            Assertions.assertSame(gameScene.getDemo().getContent().getOrders().getBuild(), view.getUnitView(tillers.getFirst()).getOrderType(),
                                  "the worker goes to build the larder");

            boolean midGameSaved = false;

            while (!game.getOutcome().isGameOver() && game.getClock().getGameTime() < TICK_LIMIT) {
                scenario.runUpdate(UPDATE_MILLISECONDS);

                List<Unit> enemies = midGameSaved || scenario.getScene() != gameScene ? List.of() : findVisibleEnemyFighters(game, view, person);

                if (enemies.size() >= WAVE_SIZE) {
                    UnitView enemyView = view.getUnitView(enemies.getFirst());

                    engineScreen.getCamera().centerOn(enemyView.getX(), enemyView.getY());
                    scenario.runFrame();
                    midGameSaved = true;
                }
            }

            Assertions.assertTrue(midGameSaved, "the computer's units came to the person's base");

            scenario.runUpdate(UPDATE_MILLISECONDS);
            scenario.runFrame();

            OutcomeScene outcome = Assertions.assertInstanceOf(OutcomeScene.class, scenario.getScene());
            Path replays = storage.resolve(ModFiles.REPLAYS_FOLDER);

            Assertions.assertEquals(PlayerOutcome.DEFEAT, outcome.getOutcome(), "the idle person loses to the computer");

            try (Stream<Path> files = Files.list(replays)) {
                Assertions.assertEquals(1, files.count(), "the game's replay is stored");
            }

            scenario.getClient().getScenes().replace(new OutcomeScene(outcome.getDemo(), scenario.getMenu(), PlayerOutcome.VICTORY,
                                                                      view.getPlayerView(person).getFaction(),
                                                                      "Ashen Ford: Dawnhold against Cindermaw", game.getClock().getGameTime(),
                                                                      "game-1.sc4r"));
            scenario.runFrame();

            scenario.press(Key.ENTER);
            scenario.runFrame();
            Assertions.assertSame(scenario.getMenu(), scenario.getScene(), "continue returns to the main menu");

            scenario.type("r");
            scenario.runFrame();

            GameFileListScene list = Assertions.assertInstanceOf(GameFileListScene.class, scenario.getScene());

            Assertions.assertEquals(1, list.getEntries().size());
            Assertions.assertEquals(REPLAY_PLAYERS, list.getTable().getRows().getFirst().getCells().get(PLAYERS_COLUMN),
                                    "the replay's two players are named by their factions, the neutral slot left out");

            scenario.press(Key.ENTER);
            scenario.runFrame();

            ReplayViewerScene viewer = Assertions.assertInstanceOf(ReplayViewerScene.class, scenario.getScene());
            DemoGameScreen viewerScreen = viewer.getScreen();

            Assertions.assertNotNull(viewerScreen);

            viewerScreen.runCommand("/speed 16");
            viewerScreen.runCommand("/seek " + SEEK_TIME);
            scenario.runSeek(viewer.getPlayer());
            Assertions.assertEquals(SEEK_TICK, viewer.getPlayer().getTick());

            viewerScreen.runCommand("/seek " + SEEK_BACK_TIME);
            scenario.runSeek(viewer.getPlayer());
            Assertions.assertEquals(SEEK_BACK_TICK, viewer.getPlayer().getTick(), "a seek back restores the snapshot before it and plays on");

            viewerScreen.runCommand("/seek " + END_TIME);
            scenario.runSeek(viewer.getPlayer());
            Assertions.assertEquals(viewer.getPlayer().getEndTick(), viewer.getPlayer().getTick());

            String lateTime = GameTimeUtils.format(viewer.getPlayer().getEndTick() * LATE_PERCENT / PERCENT, DemoRules.TICK_RATE);
            String endTime = GameTimeUtils.format(viewer.getPlayer().getEndTick(), DemoRules.TICK_RATE);

            viewerScreen.runCommand("/seek " + lateTime);
            Assertions.assertTrue(viewerScreen.getConsole().getLines().contains("Seeking to " + lateTime + " of " + endTime + "."),
                                  viewerScreen.getConsole().getLines().toString());

            scenario.runSeek(viewer.getPlayer());

            ReplayPanel panel = Assertions.assertInstanceOf(ReplayPanel.class, viewerScreen.getScreen().getHud().findQueueRegionPart(),
                                                            "the console hosts the replay panel");
            Widget region = viewerScreen.getScreen().getHud().getQueueRegion();
            ResourceBar topBar = DemoHudAssert.assertResourceBar(viewerScreen.getScreen().getHud());
            Player first = topBar.getViewedPlayer();

            Assertions.assertNotNull(first, "the top bar follows a player of the replay");
            Assertions.assertEquals("Dawnhold", viewer.getViewedPlayerName());

            scenario.runFrame();

            float[] playerButton = findReplayButton(viewerScreen.getScreen(), panel, ReplayPanel.PLAYER_BUTTON);

            scenario.click(PointerButton.LEFT, playerButton[0], playerButton[1]);

            Assertions.assertNotSame(first, topBar.getViewedPlayer(), "the player button follows the next player");
            Assertions.assertEquals("Cindermaw", viewer.getViewedPlayerName());

            Player second = topBar.getViewedPlayer();

            Assertions.assertNotNull(second);

            Faction secondFaction = viewerScreen.getView().getPlayerView(second).getFaction();
            Theme secondTheme = scenario.getMenu().getDemo().getSkin().getHudThemes().findTheme(secondFaction);

            Assertions.assertSame(secondTheme.get(HudStyles.ICONS), topBar.getTheme().get(HudStyles.ICONS),
                                  "the HUD wears the followed player's theme");

            float barY = region.getTop() + region.getHeight() / 2;
            float barX = region.getLeft() + region.getWidth() / 2;

            for (float y = region.getTop(); y < region.getTop() + region.getHeight(); y++) {
                if (panel.findTickAt(barX, y) >= 0) {
                    barY = y;

                    break;
                }
            }

            scenario.click(PointerButton.LEFT, barX, barY);
            scenario.runSeek(viewer.getPlayer());

            Assertions.assertEquals(viewer.getPlayer().getEndTick() / 2.0, viewer.getPlayer().getTick(),
                                    viewer.getPlayer().getEndTick() / (double) PERCENT,
                                    "a press on the middle of the bar seeks to the middle of the replay");

            scenario.runFrame();
        }
    }

    /**
     * Finds the centre of a button of the replay panel in the HUD's queue region, in the frame's pixels at display scale one.
     */
    private static float @NotNull [] findReplayButton(@NotNull GameScreen screen, @NotNull ReplayPanel panel, int button) {
        Widget region = screen.getHud().getQueueRegion();

        for (float y = region.getTop(); y < region.getTop() + region.getHeight(); y++) {
            for (float x = region.getLeft(); x < region.getLeft() + region.getWidth(); x++) {
                if (panel.findButtonAt(x, y) == button) {
                    return new float[]{x + BUTTON_INSET, y + BUTTON_INSET};
                }
            }
        }

        return Assertions.fail("the replay panel shows button " + button);
    }

    @Test
    void demo_client_shows_the_hud_skin_of_the_person_faction(@TempDir @NotNull Path storage) throws IOException, ManifestException, ModException {
        try (DemoClientScenario scenario = new DemoClientScenario(storage)) {
            scenario.runFrame();
            scenario.type("s");
            scenario.runFrame();

            GameSetupScene setup = Assertions.assertInstanceOf(GameSetupScene.class, scenario.getScene());
            DemoSkin skin = setup.getDemo().getSkin();
            Faction faction = setup.getDemo().getContent().getFactions().get(SECOND_FACTION);

            setup.getController().get(GameSetupScene.FACTION_ID, ComboBox.class).setSelection(SECOND_FACTION);
            setup.getController().get(GameSetupScene.OPPONENT_FACTION_ID, ComboBox.class).setSelection(0);

            scenario.press(Key.ENTER);
            scenario.runFrame();
            scenario.runFrame();
            scenario.runFrame();
            scenario.runFrame();

            DemoGameScene gameScene = Assertions.assertInstanceOf(DemoGameScene.class, scenario.getScene());
            Game game = gameScene.getGame();
            DemoGameScreen screen = gameScene.getScreen();

            Assertions.assertNotNull(game);
            Assertions.assertNotNull(screen);

            Theme factionTheme = skin.getHudThemes().findTheme(faction);
            GameScreen engineScreen = screen.getScreen();

            Assertions.assertNotSame(skin.getHudThemes().getDefaultTheme(), factionTheme, "each faction has its own HUD theme");
            Assertions.assertSame(factionTheme, DemoHudAssert.assertCommandCard(engineScreen.getHud()).getTheme(),
                                  "the HUD shows the theme of the person's faction");

            Unit lodge = findUnits(screen.getView(), game.getPlayer(DemoGames.FIRST_SLOT), EMBER_LODGE).getFirst();

            DemoHudAssert.assertOrderedSelection(engineScreen).select(lodge);
            scenario.runUpdate(UPDATE_MILLISECONDS);
            scenario.runFrame();
        }
    }
}
