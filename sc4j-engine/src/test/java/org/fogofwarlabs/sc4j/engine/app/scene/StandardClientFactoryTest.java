package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.app.ClientLaunchScenario;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.grid.SquareGridTopology;
import org.fogofwarlabs.sc4j.engine.mod.JoinTarget;
import org.fogofwarlabs.sc4j.engine.mod.LaunchRequest;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.ModGames;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.engine.net.lobby.LobbyMaps;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomMember;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainGrid;
import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * Tests that the engine default client shows its games in the look its factory creates, asks for the room list from its menu and starts in the
 * room a join launch names. The tests check the requested room list without opening it, since the default room list binds every interface.
 */
final class StandardClientFactoryTest {
    private static final @NotNull List<@NotNull Integer> TEAM_COLORS = List.of(0x123456, 0x654321);

    private static final int TILE_SIZE = 32;
    private static final int MAP_TILES = 8;

    private static final @NotNull MapReference MAP = new MapReference("empty", 0L, new byte[0]);


    /**
     * Offers one map whose setup has two computer slots, and creates its games without content.
     */
    private static final class OneMapGames implements ModGames {
        private final @NotNull GameDefinition definition;
        private final @NotNull CommandRegistry<CommandType<?>> commands;

        private OneMapGames(@NotNull GameDefinition definition) {
            this.definition = definition;
            this.commands   = new CommandRegistry<>(0);

            this.commands.freeze();
        }

        @Override
        public @NotNull List<@NotNull MapReference> getMaps() {
            return List.of(MAP);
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
            return new GameSetup.Builder(map).addPlayer(new PlayerSlot(0, ControllerKind.COMPUTER, Team.NONE, 0, null))
                                             .addPlayer(new PlayerSlot(1, ControllerKind.COMPUTER, Team.NONE, 1, null))
                                             .setSeed(seed)
                                             .build();
        }
    }

    private static @NotNull MapModel createMap() {
        SquareGridTopology tiles = new SquareGridTopology(TILE_SIZE, MAP_TILES, MAP_TILES);

        return new MapModel.Builder(MAP.getName(), new TerrainGrid(tiles, tiles)).build();
    }

    private static void pressEnter(@NotNull SceneClient client, long time) throws IOException {
        client.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.ENTER, 0));
        client.runFrame(time, ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);
    }


    @Test
    void a_started_game_should_show_the_players_in_the_team_colors_of_the_factory_look(@TempDir @NotNull Path storage) throws IOException,
                                                                                                                              ModException {
        ImageCanvas canvas = new ImageCanvas(ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);
        MapModel map = createMap();
        StandardClientFactory factory = new StandardClientFactory(client -> new StandardLook.Builder().setTeamColors(TEAM_COLORS).build());

        try (ModHost host = ClientLaunchScenario.openHostWithGames(storage, setup -> map, OneMapGames::new);
             SceneClient client = ClientLaunchScenario.createClient(host, canvas)) {
            client.start(factory);
            client.runFrame(0, ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);
            pressEnter(client, 1);
            pressEnter(client, 2);
            client.runFrame(3, ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);
            client.runFrame(4, ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);
            client.runFrame(5, ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);

            StandardGameScene scene = Assertions.assertInstanceOf(StandardGameScene.class, client.getScenes().findScene());
            Game game = scene.findGame();

            Assertions.assertNotNull(game);

            GameView view = scene.getScreen().getView();

            Assertions.assertEquals(TEAM_COLORS.get(0), view.getPlayerView(game.getPlayer(0)).getColor());
            Assertions.assertEquals(TEAM_COLORS.get(1), view.getPlayerView(game.getPlayer(1)).getColor());
        }
    }

    @Test
    void the_network_entry_of_the_menu_should_ask_for_the_room_list(@TempDir @NotNull Path storage) throws IOException, ModException {
        try (LanClientScenario scenario = new LanClientScenario(storage, true)) {
            scenario.startDefaultClient();

            StandardMenuScene menu = scenario.requireScene(StandardMenuScene.class);

            scenario.click(menu.getLayer(), StandardMenuScene.NETWORK_ID);
            Assertions.assertInstanceOf(LanScene.class, scenario.getClient().getScenes().findPendingScene());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {LanClientScenario.LOOPBACK, "localhost"})
    void a_join_launch_should_start_in_the_room_at_its_address(@NotNull String hostName, @TempDir @NotNull Path storage) throws IOException,
                                                                                                                                ModException {
        try (LanClientScenario host = new LanClientScenario(storage.resolve("host"), true)) {
            host.start(host.createLanScene(LanClientScenario.ANY_PORT).host(host.getMap()));

            RoomScene hostRoom = host.requireScene(RoomScene.class);
            NetworkAddress address = Assertions.assertInstanceOf(NetworkAddress.class, hostRoom.getSession().getNetwork().getLocalAddress());
            JoinTarget join = JoinTarget.parse(hostName + ":" + address.getPort()).lookUp();
            LaunchRequest request = new LaunchRequest.Builder().setJoin(join).build();

            try (LanClientScenario joiner = new LanClientScenario(storage.resolve("joiner"), false, request)) {
                joiner.startDefaultClient();

                RoomScene joinerRoom = joiner.requireScene(RoomScene.class);

                LanClientScenario.runUntil("the launch joins the room", () -> {
                    RoomMember local = joinerRoom.getSession().getLobby().findLocalMember();

                    return local != null && hostRoom.getSession().getLobby().findRoom() != null;
                }, host, joiner);

                joiner.click(joinerRoom.getLayer(), RoomScene.LEAVE_ID);
                Assertions.assertInstanceOf(LanScene.class, joiner.getClient().getScenes().findPendingScene(), "Leave asks for the room list");
            }
        }
    }
}
