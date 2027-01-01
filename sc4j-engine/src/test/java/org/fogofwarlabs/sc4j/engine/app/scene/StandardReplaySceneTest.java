package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.engine.app.AppText;
import org.fogofwarlabs.sc4j.engine.client.camera.Camera;
import org.fogofwarlabs.sc4j.engine.client.game.GameScreen;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.scene.LoadingService;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.view.UnitView;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.GameTimeUtils;
import org.fogofwarlabs.sc4j.engine.game.TickRate;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

/**
 * Tests the engine default replay scene on the replay the default game scene stores: reading the replay while a loading scene shows, the start
 * with every unit shown, the followed player's name, {@code /seek} forward and back, {@code /view} and {@code /follow}, the console and the
 * followed player kept over the new screen of a restart, and a game menu without save.
 */
final class StandardReplaySceneTest {
    private static final long PLAYED_MILLIS = 4000;
    private static final long FRAME_MILLIS = 1000;
    private static final int SEEK_FRAME_LIMIT = 100;
    private static final float HALF = 0.5f;

    private static final @NotNull String FORWARD_TIME = "0:03";
    private static final @NotNull String BACK_TIME = "0:01";

    /**
     * Plays a game in the default game scene for {@value #PLAYED_MILLIS} milliseconds and leaves it, which stores its replay.
     *
     * @param storage the folder of the test install
     * @return the stored replay file
     */
    private static @NotNull Path playGame(@NotNull Path storage) throws IOException, ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            StandardGameScene scene = scenario.startGame();

            for (long time = FRAME_MILLIS; time <= PLAYED_MILLIS; time += FRAME_MILLIS) {
                scenario.runFrame(time);
            }

            scene.leave();

            try (Stream<Path> files = Files.list(scenario.getReplaysDirectory())) {
                List<Path> replays = files.toList();

                Assertions.assertEquals(1, replays.size(), "leaving the game stores its replay");

                return replays.getFirst();
            }
        }
    }

    /**
     * Types {@code /seek} with a game time, runs frames without elapsed time until the seek is done and one more, in which the scene shows the
     * game of a playback the seek restarted.
     *
     * @param scenario the scenario of the open replay scene
     * @param player   the replay's player
     * @param time     the game time
     */
    private static void seek(@NotNull GameSceneScenario scenario, @NotNull ReplayPlayer player, @NotNull String time) throws IOException {
        scenario.typeLine("/seek " + time);

        for (int frame = 0; frame < SEEK_FRAME_LIMIT && player.isSeeking(); frame++) {
            scenario.runFrame(0);
        }

        Assertions.assertFalse(player.isSeeking(), "the seek to " + time + " ends");

        scenario.runFrame(0);
    }

    @Test
    void replay_scene_reads_the_replay_and_creates_its_player_while_the_loading_scene_shows(@TempDir @NotNull Path storage) throws IOException,
                                                                                                                                   ModException {
        Path replay = playGame(storage);

        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            StandardClient standard = scenario.getStandard();
            StandardReplayScene scene = new StandardReplayScene(standard, LocalFile.of(replay));
            StandardLoadingScene loading = new StandardLoadingScene(standard, "Replay", List.of(), scene);
            LoadingService service = loading.getLoading();

            scenario.getClient().start(started -> loading);
            scenario.runFrame(0);
            scenario.runFrame(0);

            Assertions.assertEquals(standard.getTexts().get(AppText.LOADING_REPLAY), service.findTitle(), "the prepared scene queued its replay");

            scenario.runFrame(0);

            Assertions.assertEquals(HALF, service.getQueueProgress(), "the replay is read before its player is created");

            scenario.runFrame(0);

            Assertions.assertSame(scene, scenario.getClient().getScenes().findPendingScene(), "the player is created while the loading scene shows");

            scenario.runFrame(0);

            Assertions.assertSame(scene, scenario.getScene(), "the loading scene hands over to the replay");
            Assertions.assertSame(scene.getPlayer().getSimulation().getGame(), scene.getSession().getGame(), "the scene plays the prepared player");

            scene.prepare(service);

            Assertions.assertFalse(service.isLoading(), "a scene that has its player queues none");
        }
    }

    @Test
    void replay_scene_starts_with_every_unit_and_follows_players_by_faction(@TempDir @NotNull Path storage) throws IOException, ModException {
        Path replay = playGame(storage);

        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            StandardReplayScene scene = scenario.startReplay(replay);

            Assertions.assertNull(scene.getScreen().getView().findViewedPlayer(), "the replay starts with every unit shown");

            scene.viewNextPlayer();

            Player followed = scene.getScreen().getView().findViewedPlayer();

            Assertions.assertNotNull(followed, "the player button follows a playing player");
            Assertions.assertEquals(scenario.getContent().getWardens().getId().getName(), scene.getViewedPlayerName());
            Assertions.assertNull(scene.getScreen().getView().findLocalPlayer(), "the replay keeps no local player");
        }
    }

    @Test
    void seek_command_plays_the_replay_to_a_game_time_and_back(@TempDir @NotNull Path storage) throws IOException, ModException {
        Path replay = playGame(storage);

        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            StandardReplayScene scene = scenario.startReplay(replay);
            ReplayPlayer player = scene.getPlayer();
            TickRate tickRate = player.getSimulation().getGame().getDefinition().getTickRate();

            seek(scenario, player, FORWARD_TIME);

            Assertions.assertEquals(GameTimeUtils.parse(FORWARD_TIME, tickRate), player.getTick());
            Assertions.assertTrue(scenario.getMessages(scene).stream().anyMatch(line -> line.contains(FORWARD_TIME)), "the command answers");

            seek(scenario, player, BACK_TIME);

            Assertions.assertEquals(GameTimeUtils.parse(BACK_TIME, tickRate), player.getTick());
            Assertions.assertSame(player.getSimulation().getGame(), scene.getSession().getGame(), "the scene shows the played game");
        }
    }

    @Test
    void view_and_follow_commands_choose_the_sight_and_keep_the_selected_unit_in_the_center(@TempDir @NotNull Path storage) throws IOException,
                                                                                                                                   ModException {
        Path replay = playGame(storage);

        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            StandardReplayScene scene = scenario.startReplay(replay);
            GameScreen screen = scene.getScreen();

            scenario.typeLine("/view 1");

            Assertions.assertNotNull(screen.getView().findViewedPlayer(), "the view shows the first player's sight");
            Assertions.assertTrue(scenario.getMessages(scene).contains("Viewing player 1."));

            scenario.typeLine("/view all");

            Assertions.assertNull(screen.getView().findViewedPlayer());

            scenario.typeLine("/follow");

            Assertions.assertTrue(scenario.getMessages(scene).contains("Select a unit to follow."));

            Unit unit = screen.getView().getUnits().getFirst();
            UnitView shown = screen.getView().getUnitView(unit);
            Camera camera = screen.getCamera();

            screen.getSelection().select(unit);
            scenario.typeLine("/follow");
            camera.moveTo(camera.getMinimumX(), camera.getMinimumY());
            scenario.runFrame(0);

            float followedX = camera.getX();
            float followedY = camera.getY();

            camera.centerOn(shown.getX(), shown.getY());

            Assertions.assertEquals(camera.getX(), followedX, "the camera follows the unit");
            Assertions.assertEquals(camera.getY(), followedY);

            scenario.typeLine("/follow off");
            camera.moveTo(camera.getMinimumX(), camera.getMinimumY());
            scenario.runFrame(0);

            Assertions.assertEquals(camera.getMinimumX(), camera.getX(), "the camera stays after the follow ends");
        }
    }

    @Test
    void restart_keeps_the_console_and_the_followed_player_on_the_new_screen(@TempDir @NotNull Path storage) throws IOException, ModException {
        Path replay = playGame(storage);

        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            StandardReplayScene scene = scenario.startReplay(replay);
            GameScreen before = scene.getScreen();

            scene.viewNextPlayer();
            scenario.typeLine("/view");
            scene.onRestarted(scene.getPlayer(), scene.getSession().getGame());
            scenario.runFrame(0);

            GameScreen after = scene.getScreen();

            Assertions.assertNotSame(before, after, "the restart shows a new screen");
            Assertions.assertTrue(scenario.getMessages(scene).contains("Viewing player 1."), "the console keeps its lines");
            Assertions.assertNotNull(after.getView().findViewedPlayer(), "the new screen shows the same player's sight");

            scenario.typeLine("/view all");

            Assertions.assertNull(after.getView().findViewedPlayer(), "the commands act on the new screen");
            Assertions.assertTrue(scenario.getMessages(scene).contains("Viewing every unit."));
        }
    }

    @Test
    void replay_scene_game_menu_cannot_save_the_replayed_game(@TempDir @NotNull Path storage) throws IOException, ModException {
        Path replay = playGame(storage);

        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            scenario.startReplay(replay);
            scenario.press(Key.ESCAPE);
            scenario.runFrame(FRAME_MILLIS);

            UiLayer menu = scenario.getClient().getLayers().findTop();

            Assertions.assertNotNull(menu);
            Assertions.assertFalse(menu.getController().get(SessionScene.SAVE_ID, Widget.class).isEnabled(), "save is disabled");
        }
    }
}
