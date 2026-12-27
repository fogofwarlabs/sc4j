package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.engine.app.GameFileListScene;
import org.fogofwarlabs.sc4j.engine.client.camera.Camera;
import org.fogofwarlabs.sc4j.engine.client.command.OrderedSelection;
import org.fogofwarlabs.sc4j.engine.client.game.GameScreen;
import org.fogofwarlabs.sc4j.engine.client.hud.*;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.ui.Button;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.view.UnitView;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.SkirmishScenario;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.engine.save.EngineSaveFormat;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Tests the engine default game scene: the camera's start, the production queue panel's cancel, the HUD's refusal feedback, the HUD and the
 * command card in the run's current locale, the options of the game menu, and a game saved from the game menu and loaded from the main menu,
 * whose replay keeps the replay of the saved game.
 */
final class StandardGameSceneTest {
    private static final int GOLD = 500;
    private static final int QUEUED_KEEPERS = 2;
    private static final float HALF = 2;
    private static final @NotNull String GOLD_REFUSAL = "Not enough gold.";
    private static final @NotNull String SAVED_MESSAGE = "Game saved: ";

    private static final int SAVE_TICK = 300;
    private static final int LATER_TICK_COUNT = 300;
    private static final int STORED_REPLAYS = 2;

    private static boolean isShown(@NotNull Camera camera, float x, float y) {
        return x >= camera.getShownX() && x < camera.getShownX() + camera.getShownWidth() &&
               y >= camera.getShownY() && y < camera.getShownY() + camera.getShownHeight();
    }

    /**
     * Finds the middle of a filled slot of the queue panel in the HUD's queue region; fails if the panel shows no such slot.
     *
     * @param screen the screen whose HUD hosts the panel
     * @param panel  the panel
     * @param slot   the slot index
     * @return the logical x and y of the slot's middle
     */
    private static float @NotNull [] findSlot(@NotNull GameScreen screen, @NotNull ProductionQueuePanel panel, int slot) {
        Widget region = screen.getHud().getQueueRegion();
        float[] box = {Float.MAX_VALUE, Float.MAX_VALUE, -1, -1};

        for (float y = region.getTop(); y < region.getTop() + region.getHeight(); y++) {
            for (float x = region.getLeft(); x < region.getLeft() + region.getWidth(); x++) {
                if (panel.findSlotAt(x, y) == slot) {
                    box[0] = Math.min(box[0], x);
                    box[1] = Math.min(box[1], y);
                    box[2] = Math.max(box[2], x);
                    box[3] = Math.max(box[3], y);
                }
            }
        }

        Assertions.assertTrue(box[2] >= 0, "slot " + slot + " is shown");

        return new float[]{(box[0] + box[2]) / HALF, (box[1] + box[3]) / HALF};
    }

    /**
     * Runs ticks of a session and returns the state hash of its game after each.
     *
     * @param session the session
     * @param count   the number of ticks
     * @return the state hashes in tick order
     */
    private static long @NotNull [] runTicks(@NotNull GameSession session, int count) {
        long[] hashes = new long[count];

        for (int tick = 0; tick < count; tick++) {
            Assertions.assertTrue(session.runTick(), "the session runs tick " + tick);
            hashes[tick] = session.getGame().computeStateHash();
        }

        return hashes;
    }

    private static @NotNull List<@NotNull Path> listFiles(@NotNull Path folder) throws IOException {
        try (Stream<Path> files = Files.list(folder)) {
            return files.toList();
        }
    }

    private static @NotNull List<@NotNull String> readCommandLabels(@NotNull SessionScene scene) {
        CommandDisplay card = scene.getScreen().getHud().getCommandDisplay();

        Assertions.assertNotNull(card, "the HUD shows a command card");

        return card.getButtons().stream().map(CommandButton::getLabel).toList();
    }

    private static @NotNull UnitType findDepotType(@NotNull SkirmishScenario content, int slot) {
        return slot == GameSceneScenario.PERSON_SLOT ? content.getKeep() : content.getLodge();
    }

    private static void select(@NotNull SessionScene scene, @NotNull Unit unit) {
        Assertions.assertInstanceOf(OrderedSelection.class, scene.getScreen().getSelection()).select(unit);
    }

    @ParameterizedTest
    @ValueSource(ints = {GameSceneScenario.PERSON_SLOT, GameSceneScenario.RAIDER_SLOT})
    void game_scene_starts_the_camera_on_the_resource_depot_of_the_local_player(int personSlot, @TempDir @NotNull Path storage) throws IOException,
                                                                                                                                       ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            StandardGameScene scene = scenario.startGame(personSlot);
            SkirmishScenario content = scenario.getContent();
            int otherSlot = personSlot == GameSceneScenario.PERSON_SLOT ? GameSceneScenario.RAIDER_SLOT : GameSceneScenario.PERSON_SLOT;
            UnitView ownDepot = scene.getScreen().getView().getUnitView(scenario.findUnit(scene, personSlot, findDepotType(content, personSlot)));
            UnitView otherDepot = scene.getScreen().getView().getUnitView(scenario.findUnit(scene, otherSlot, findDepotType(content, otherSlot)));
            Camera camera = scene.getScreen().getCamera();

            Assertions.assertSame(scene.getSession().getGame().getPlayer(personSlot), scene.getScreen().getView().getLocalPlayer());
            Assertions.assertTrue(isShown(camera, ownDepot.getX(), ownDepot.getY()), "the person's depot is shown");
            Assertions.assertFalse(isShown(camera, otherDepot.getX(), otherDepot.getY()), "the other player's depot is not shown");
            Assertions.assertFalse(isShown(camera, camera.getMapWidth() / HALF, camera.getMapHeight() / HALF), "the camera left the middle");
        }
    }

    @Test
    void a_press_on_a_queue_slot_cancels_its_entry(@TempDir @NotNull Path storage) throws IOException, ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            StandardGameScene scene = scenario.startGame();
            SkirmishScenario content = scenario.getContent();
            Game game = scene.getSession().getGame();
            Player person = game.getPlayer(GameSceneScenario.PERSON_SLOT);
            ProductionSystem production = game.getSystem(ProductionSystem.KEY);
            Unit keep = scenario.findUnit(scene, GameSceneScenario.PERSON_SLOT, content.getKeep());

            game.getSystem(EconomySystem.KEY).setAmount(person, content.getGold(), GOLD);

            for (int entry = 0; entry < QUEUED_KEEPERS; entry++) {
                Assertions.assertTrue(production.enqueue(game.getPlayerActions().getRequest(person), keep, content.getKeeper(), OrderTarget.NONE)
                                                .isAllowed());
            }

            select(scene, keep);
            scenario.runFrame(GameSceneScenario.TICK_MILLISECONDS);

            ProductionQueuePanel panel = Assertions.assertInstanceOf(ProductionQueuePanel.class, scene.getScreen().getHud().getQueueDisplay());
            float[] second = findSlot(scene.getScreen(), panel, 1);

            Assertions.assertNotNull(panel.getCancelAction(), "the panel cancels through the command card");

            scenario.click(second[0], second[1]);
            scenario.runFrame(2 * GameSceneScenario.TICK_MILLISECONDS);

            Assertions.assertEquals(QUEUED_KEEPERS - 1, production.getQueueLength(keep), "the pressed entry is cancelled");
            Assertions.assertTrue(scenario.getLook().getSounds().contains(ClientSound.CLICK), "the press clicks");
        }
    }

    @Test
    void a_refused_command_shows_its_message_and_plays_the_refusal_sound(@TempDir @NotNull Path storage) throws IOException, ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            StandardGameScene scene = scenario.startGame();
            SkirmishScenario content = scenario.getContent();
            Game game = scene.getSession().getGame();
            Unit keep = scenario.findUnit(scene, GameSceneScenario.PERSON_SLOT, content.getKeep());

            game.getSystem(EconomySystem.KEY).setAmount(game.getPlayer(GameSceneScenario.PERSON_SLOT), content.getGold(), 0);
            select(scene, keep);
            scenario.runFrame(GameSceneScenario.TICK_MILLISECONDS);
            scenario.press(GameSceneScenario.KEEPER_KEY);

            Assertions.assertTrue(scenario.getMessages(scene).contains(GOLD_REFUSAL), "the refusal shows as a message");
            Assertions.assertEquals(ClientSound.REFUSAL, scenario.getLook().getSounds().getLast());
            Assertions.assertEquals(0, game.getSystem(ProductionSystem.KEY).getQueueLength(keep));
        }
    }

    @Test
    void a_change_of_the_run_locale_shows_the_hud_and_the_command_card_in_the_new_locale(@TempDir @NotNull Path storage) throws IOException,
                                                                                                                                ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            StandardGameScene scene = scenario.startGame();
            Unit keep = scenario.findUnit(scene, GameSceneScenario.PERSON_SLOT, scenario.getContent().getKeep());

            select(scene, keep);
            scenario.runFrame(GameSceneScenario.TICK_MILLISECONDS);

            Assertions.assertTrue(readCommandLabels(scene).contains(new HudTexts(Locale.ENGLISH).get(HudText.COMMAND_RALLY)));

            scenario.getClient().getRun().getContext().setLocale(Locale.KOREAN);
            scenario.runFrame(2 * GameSceneScenario.TICK_MILLISECONDS);

            Assertions.assertEquals(Locale.KOREAN, scene.getScreen().getTexts().getLocale(), "the HUD texts follow the run's locale");
            Assertions.assertTrue(readCommandLabels(scene).contains(new HudTexts(Locale.KOREAN).get(HudText.COMMAND_RALLY)),
                                  "the command card is shown again in the new locale");
        }
    }

    @Test
    void the_game_menu_opens_the_options_over_the_paused_game_and_closing_the_scene_closes_both(@TempDir @NotNull Path storage) throws IOException,
                                                                                                                                       ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            StandardGameScene scene = scenario.startGame();

            scenario.press(Key.ESCAPE);
            scenario.runFrame(GameSceneScenario.TICK_MILLISECONDS);

            UiLayer menu = scenario.getClient().getLayers().getTop();

            Assertions.assertNotNull(menu);
            Assertions.assertTrue(scene.getPacer().isPaused(), "the open menu pauses the game");

            scenario.click(menu, SessionScene.OPTIONS_ID);
            scenario.runFrame(GameSceneScenario.TICK_MILLISECONDS);

            UiLayer popup = scenario.getClient().getLayers().getTop();

            Assertions.assertNotNull(popup);
            Assertions.assertNotSame(menu, popup, "the options open over the menu");
            Assertions.assertInstanceOf(Button.class, popup.findWidget(StandardOptionsPopup.OK_ID), "the options show their OK button");
            Assertions.assertTrue(scenario.getClient().getLayers().contains(menu), "the menu stays open under the options");

            scene.close();

            Assertions.assertFalse(scenario.getClient().getLayers().contains(popup), "the closed scene closes the options");
            Assertions.assertFalse(scenario.getClient().getLayers().contains(menu), "the closed scene closes the menu");
        }
    }

    @Test
    void a_game_saved_in_the_game_menu_and_loaded_in_the_main_menu_goes_on_like_the_unbroken_game(@TempDir @NotNull Path storage) throws IOException,
                                                                                                                                         ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            StandardMenuScene mainMenu = scenario.addMenu();
            StandardGameScene scene = scenario.startGame();
            GameSession session = scene.getSession();
            long time = GameSceneScenario.TICK_MILLISECONDS;

            runTicks(session, SAVE_TICK - session.getGame().getClock().getTick());
            scenario.press(Key.ESCAPE);
            time += GameSceneScenario.TICK_MILLISECONDS;
            scenario.runFrame(time);

            UiLayer menu = scenario.getClient().getLayers().getTop();

            Assertions.assertNotNull(menu);

            scenario.click(menu, SessionScene.SAVE_ID);

            String saved = scenario.getMessages(scene).getLast();
            long[] expected = runTicks(session, LATER_TICK_COUNT);

            Assertions.assertTrue(saved.startsWith(SAVED_MESSAGE) && saved.endsWith("." + EngineSaveFormat.FILE_EXTENSION), saved);
            Assertions.assertFalse(scenario.getClient().getLayers().contains(menu), "saving closes the menu");

            scene.leave();
            time += GameSceneScenario.TICK_MILLISECONDS;
            scenario.runFrame(time);
            Assertions.assertSame(mainMenu, scenario.getScene());

            Path replay = listFiles(scenario.getReplaysDirectory()).getFirst();
            byte[] replayContents = Files.readAllBytes(replay);

            scenario.click(mainMenu.getLayer(), StandardMenuScene.LOAD_ID);
            time += GameSceneScenario.TICK_MILLISECONDS;
            scenario.runFrame(time);

            GameFileListScene saves = Assertions.assertInstanceOf(GameFileListScene.class, scenario.getScene());

            Assertions.assertEquals(List.of(saved.substring(SAVED_MESSAGE.length())),
                                    saves.getEntries().stream().map(entry -> entry.getPath().getFileName().toString()).toList());

            scenario.press(Key.ENTER);
            time += GameSceneScenario.TICK_MILLISECONDS;
            scenario.runFrame(time);

            StandardLoadingScene loading = Assertions.assertInstanceOf(StandardLoadingScene.class, scenario.getScene());

            for (int frame = 0; frame < GameSceneScenario.LOADING_FRAMES; frame++) {
                time += GameSceneScenario.TICK_MILLISECONDS;
                scenario.runFrame(time);
            }

            StandardGameScene loaded = Assertions.assertInstanceOf(StandardGameScene.class, scenario.getScene());

            Assertions.assertSame(loading.getNext(), loaded, "the loading scene hands over to the loaded game");
            GameSession resumed = loaded.getSession();

            Assertions.assertNotSame(session, resumed);
            Assertions.assertEquals(SAVE_TICK, resumed.getGame().getClock().getTick());
            Assertions.assertSame(resumed.getGame().getPlayer(GameSceneScenario.PERSON_SLOT), resumed.getLocalPlayer());
            Assertions.assertArrayEquals(expected, runTicks(resumed, LATER_TICK_COUNT));

            loaded.leave();
            time += GameSceneScenario.TICK_MILLISECONDS;
            scenario.runFrame(time);

            Assertions.assertEquals(STORED_REPLAYS, listFiles(scenario.getReplaysDirectory()).size(), "the loaded game stores a replay of its own");
            Assertions.assertArrayEquals(replayContents, Files.readAllBytes(replay), "the replay of the saved game stays");
        }
    }
}
