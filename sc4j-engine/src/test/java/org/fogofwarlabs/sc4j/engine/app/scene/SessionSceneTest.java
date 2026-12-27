package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.camera.ContinuousScrollRate;
import org.fogofwarlabs.sc4j.engine.client.camera.StandardCameraDriver;
import org.fogofwarlabs.sc4j.engine.client.game.GameScreen;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.view.UnitView;
import org.fogofwarlabs.sc4j.engine.client.world.layer.PlacementLayer;
import org.fogofwarlabs.sc4j.engine.client.world.pick.WorldPicker;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.ModGames;
import org.fogofwarlabs.sc4j.engine.net.lobby.LobbyMaps;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rules.StandardCommands;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.visibility.SightingMemory;
import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests that the default session scenes follow the run's engine settings: a local game starts at the game speed, and the screen's camera
 * scrolls at the scroll speed while the screen is shown, also after the scene opens again. Also tests that the game menu cannot save a local
 * game without local player, that a game scene plays the game music, and that only a session with local player notifies, while its screen is
 * shown, and that a scene configures the screen it opens, whose sighting memory is on unless the scene turns it off.
 */
final class SessionSceneTest {
    private static final int MAP_SIZE = 16;
    private static final int PERSON_SLOT = 0;
    private static final int COMPUTER_SLOT = 1;
    private static final long SEED = 7L;

    private static final int GAME_SPEED = 4;
    private static final int FAST = 150;
    private static final int SLOW = 50;

    private static final float PERCENT = 100f;
    private static final float TOLERANCE = 0.001f;

    /**
     * Creates games of the skirmish content on an open map: the person plays the wardens against the raiders of a computer player.
     */
    private static final class OpenMapGames implements ModGames {
        private final @NotNull SkirmishScenario content;
        private final @NotNull MapReference map;

        private final @NotNull GameDefinition definition;
        private final @NotNull CommandRegistry<CommandType<?>> commands;

        private OpenMapGames() {
            SkirmishScenario skirmish = new SkirmishScenario();

            this.content = skirmish;
            this.map     = MapReference.create("open", "open".getBytes(StandardCharsets.UTF_8));

            this.definition = skirmish.createDefinition(SkirmishScenario.createOpenMap(MAP_SIZE, MAP_SIZE)).build();
            this.commands   = new StandardCommands.Builder().build().getRegistry();
        }

        @Override
        public @NotNull List<@NotNull MapReference> getMaps() {
            return List.of(this.map);
        }

        @Override
        public @NotNull LobbyMaps getLobbyMaps() {
            throw Exceptions.newUnsupportedOperationException("The test games have no lobby maps.");
        }

        @Override
        public @NotNull GameSetupCodec getSetupCodec() {
            throw Exceptions.newUnsupportedOperationException("The test games have no setup codec.");
        }

        @Override
        public @NotNull Game createGame(@NotNull GameSetup setup) {
            return Game.create(this.definition, setup);
        }

        @Override
        public @NotNull CommandRegistry<? extends CommandType<?>> getCommands() {
            return this.commands;
        }

        @Override
        public @NotNull GameSetup createSetup(@NotNull MapReference map, long seed) {
            return new GameSetup.Builder(map)
                    .addPlayer(new PlayerSlot(PERSON_SLOT, ControllerKind.HUMAN, Team.NONE, PERSON_SLOT, this.content.getWardens()))
                    .addPlayer(new PlayerSlot(COMPUTER_SLOT, ControllerKind.COMPUTER, Team.NONE, COMPUTER_SLOT, this.content.getRaiders()))
                    .setSeed(seed)
                    .build();
        }
    }

    private static @NotNull StandardGameScene createGameScene(@NotNull StandardClientScenario scenario, @NotNull OpenMapGames games) {
        return new StandardGameScene(scenario.getStandard(), games.createSetup(games.getMaps().getFirst(), SEED));
    }

    private static @NotNull ContinuousScrollRate findScrollRate(@NotNull SessionScene scene) {
        StandardCameraDriver driver = Assertions.assertInstanceOf(StandardCameraDriver.class, scene.getScreen().getCameraDriver());

        return Assertions.assertInstanceOf(ContinuousScrollRate.class, driver.getScrollRate());
    }

    private static void assertScrollSpeed(int percent, @NotNull ContinuousScrollRate rate, @NotNull String message) {
        Assertions.assertEquals(ContinuousScrollRate.DEFAULT_KEY_SPEED * percent / PERCENT, rate.getKeySpeed(), TOLERANCE, message);
        Assertions.assertEquals(ContinuousScrollRate.DEFAULT_EDGE_SPEED * percent / PERCENT, rate.getEdgeSpeed(), TOLERANCE, message);
    }

    /**
     * Runs the first tick of an unconfirmed game scene, whose units the notifications take in, and plays its effects.
     */
    private static void runFirstTick(@NotNull SessionScene scene) {
        scene.getSession().getSimulation().tick();
        scene.getScreen().playEffects();
    }

    /**
     * Returns the place of the keep of the player at {@link GameSceneScenario#PERSON_SLOT} in a scene's view.
     */
    private static int @NotNull [] findKeep(@NotNull GameSceneScenario scenario, @NotNull SessionScene scene) {
        Unit keep = scenario.findUnit(scene, GameSceneScenario.PERSON_SLOT, scenario.getContent().getKeep());
        UnitView shown = scene.getScreen().getView().getUnitView(keep);

        return new int[]{shown.getX(), shown.getY()};
    }

    /**
     * Spawns a keeper of the player at {@link GameSceneScenario#PERSON_SLOT} near a place of a session's game.
     */
    private static void spawnKeeper(@NotNull GameSceneScenario scenario, @NotNull GameSession session, int @NotNull [] place) {
        Game game = session.getGame();
        Player owner = game.getPlayer(GameSceneScenario.PERSON_SLOT);
        Unit keeper = SkirmishScenario.spawnUnit(game, owner, scenario.getContent().getKeeper(), place[0], place[1]);

        Assertions.assertNotNull(keeper, "The keeper has no free place.");
    }

    /**
     * Spawns a keeper near a place of a session's game, runs a tick on the session's simulation and plays its effects.
     */
    private static void runTickWithKeeper(@NotNull GameSceneScenario scenario, @NotNull GameSession session, int @NotNull [] place) {
        Simulation simulation = session.getSimulation();

        spawnKeeper(scenario, session, place);
        simulation.tick();
        simulation.getEffects().play();
    }

    @Test
    void game_scene_plays_the_game_music_when_it_opens(@TempDir @NotNull Path storage) throws IOException, ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            scenario.startGame();

            Assertions.assertEquals(List.of(ClientMusic.GAME), scenario.getLook().getMusic());
        }
    }

    @Test
    void game_scene_starts_at_the_game_speed_of_the_settings(@TempDir @NotNull Path storage) throws IOException, ModException {
        OpenMapGames games = new OpenMapGames();

        try (StandardClientScenario scenario = new StandardClientScenario(storage, games)) {
            StandardGameScene scene = createGameScene(scenario, games);

            scenario.getSettings().set(EngineSettings.GAME_SPEED, GAME_SPEED);
            scenario.start(scene);

            Assertions.assertEquals(GAME_SPEED, scene.getPacer().getSpeed());
        }
    }

    @Test
    void camera_follows_the_scroll_speed_of_the_shown_screen_only(@TempDir @NotNull Path storage) throws IOException, ModException {
        OpenMapGames games = new OpenMapGames();

        try (StandardClientScenario scenario = new StandardClientScenario(storage, games)) {
            SettingValues settings = scenario.getSettings();
            StandardGameScene scene = createGameScene(scenario, games);

            settings.set(EngineSettings.SCROLL_SPEED, FAST);
            scenario.start(scene);

            ContinuousScrollRate first = findScrollRate(scene);

            assertScrollSpeed(FAST, first, "The opened screen scrolls at the scroll speed.");

            settings.set(EngineSettings.SCROLL_SPEED, SLOW);

            assertScrollSpeed(SLOW, first, "The shown screen takes a changed scroll speed at once.");

            scene.open(scenario.getClient());

            ContinuousScrollRate second = findScrollRate(scene);

            settings.set(EngineSettings.SCROLL_SPEED, FAST);

            Assertions.assertNotSame(first, second);
            assertScrollSpeed(FAST, second, "The screen of the scene opened again follows the scroll speed.");
            assertScrollSpeed(SLOW, first, "The replaced screen no longer follows the scroll speed.");
        }
    }

    @Test
    void a_scene_configures_the_screen_it_opens_after_the_engine_parts(@TempDir @NotNull Path storage) throws IOException, ModException {
        OpenMapGames games = new OpenMapGames();
        List<PlacementLayer> placements = new ArrayList<>();

        try (StandardClientScenario scenario = new StandardClientScenario(storage, games)) {
            StandardGameScene scene = new StandardGameScene(scenario.getStandard(), games.createSetup(games.getMaps().getFirst(), SEED)) {
                @Override
                protected void configureScreen(GameScreen.@NotNull Builder builder) {
                    builder.setPlacement(context -> {
                        PlacementLayer placement = new PlacementLayer(context.getCanvas(), context.getView(),
                                                                      new WorldPicker(context.getView(), context.getCamera()));

                        placements.add(placement);

                        return placement;
                    });
                }
            };

            scenario.start(scene);

            Assertions.assertEquals(List.of(scene.getScreen().getPlacement()), placements, "the screen holds the scene's placement layer");
            Assertions.assertInstanceOf(StandardCameraDriver.class, scene.getScreen().getCameraDriver(), "the engine parts stay");
        }
    }

    @Test
    void the_screen_keeps_a_sighting_memory_unless_the_scene_turns_it_off(@TempDir @NotNull Path storage) throws IOException, ModException {
        OpenMapGames games = new OpenMapGames();

        try (StandardClientScenario scenario = new StandardClientScenario(storage.resolve("default"), games)) {
            StandardGameScene scene = createGameScene(scenario, games);

            scenario.start(scene);

            SightingMemory memory = scene.getScreen().findSightingMemory();

            Assertions.assertNotNull(memory, "the engine screen keeps the memory of the viewed player");
            Assertions.assertSame(scene.getScreen().getView().findViewedPlayer(), memory.getPlayer());
        }

        try (StandardClientScenario scenario = new StandardClientScenario(storage.resolve("off"), games)) {
            StandardGameScene scene = new StandardGameScene(scenario.getStandard(), games.createSetup(games.getMaps().getFirst(), SEED)) {
                @Override
                protected void configureScreen(GameScreen.@NotNull Builder builder) {
                    builder.setSightingMemory(null);
                }
            };

            scenario.start(scene);

            Assertions.assertNull(scene.getScreen().findSightingMemory(), "a scene turns the memory off");
        }
    }

    @Test
    void game_menu_cannot_save_a_local_game_without_local_player(@TempDir @NotNull Path storage) throws IOException, ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            scenario.startComputerGame();
            scenario.press(Key.ESCAPE);
            scenario.runFrame(GameSceneScenario.TICK_MILLISECONDS);

            UiLayer menu = scenario.getClient().getLayers().getTop();

            Assertions.assertNotNull(menu);
            Assertions.assertFalse(menu.getController().get(SessionScene.SAVE_ID, Widget.class).isEnabled(), "save is disabled");
        }
    }

    @Test
    void notifications_stop_when_the_screen_is_replaced_or_the_scene_is_left(@TempDir @NotNull Path storage) throws IOException, ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            scenario.addMenu();

            SessionScene scene = scenario.startUnconfirmedGame();
            GameSession replaced = scene.getSession();

            runFirstTick(scene);

            int[] replacedKeep = findKeep(scenario, scene);

            scene.open(scenario.getClient());

            GameSession left = scene.getSession();

            runFirstTick(scene);

            int[] leftKeep = findKeep(scenario, scene);

            scene.leave();
            scenario.runFrame(GameSceneScenario.TICK_MILLISECONDS);

            Assertions.assertNotSame(scene, scenario.getScene(), "the left scene is closed");

            runTickWithKeeper(scenario, replaced, replacedKeep);
            runTickWithKeeper(scenario, left, leftKeep);

            Assertions.assertEquals(List.of(), scenario.getLook().getSounds(), "the closed screens notify nothing");
        }
    }

    @Test
    void only_a_session_with_local_player_notifies_a_ready_unit(@TempDir @NotNull Path storage) throws IOException, ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage.resolve("person"))) {
            StandardGameScene scene = scenario.startGame();

            spawnKeeper(scenario, scene.getSession(), findKeep(scenario, scene));
            scenario.runFrame(2 * GameSceneScenario.TICK_MILLISECONDS);

            Assertions.assertTrue(scenario.getLook().getSounds().contains(ClientSound.UNIT_READY), "the person's keeper is ready");
        }

        try (GameSceneScenario scenario = new GameSceneScenario(storage.resolve("computers"))) {
            SessionScene scene = scenario.startComputerGame();

            scenario.runFrame(GameSceneScenario.TICK_MILLISECONDS);
            spawnKeeper(scenario, scene.getSession(), findKeep(scenario, scene));

            int tick = scene.getSession().getGame().getClock().getTick();

            scenario.runFrame(2 * GameSceneScenario.TICK_MILLISECONDS);

            Assertions.assertTrue(scene.getSession().getGame().getClock().getTick() > tick, "the scene ran a tick");
            Assertions.assertFalse(scenario.getLook().getSounds().contains(ClientSound.UNIT_READY), "no player is told of a ready unit");
        }
    }
}
