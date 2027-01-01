package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.base.work.DirectWorkService;
import org.fogofwarlabs.sc4j.beaconlink.api.BeaconLink;
import org.fogofwarlabs.sc4j.beaconlink.api.ParticipantIdentity;
import org.fogofwarlabs.sc4j.beaconlink.client.ClientBeaconLink;
import org.fogofwarlabs.sc4j.beaconlink.client.ClientConfiguration;
import org.fogofwarlabs.sc4j.beaconlink.client.ClientSetup;
import org.fogofwarlabs.sc4j.beaconlink.peer.account.Account;
import org.fogofwarlabs.sc4j.beaconlink.peer.account.AccountStore;
import org.fogofwarlabs.sc4j.beaconlink.peer.bootstrap.PeerStore;
import org.fogofwarlabs.sc4j.beaconlink.protocol.ProtocolClock;
import org.fogofwarlabs.sc4j.beaconlink.protocol.file.ConfiguredNode;
import org.fogofwarlabs.sc4j.beaconlink.protocol.identity.IdentityKeyPair;
import org.fogofwarlabs.sc4j.beaconlink.protocol.identity.PlayerStamp;
import org.fogofwarlabs.sc4j.beaconlink.test.client.ClientScenario;
import org.fogofwarlabs.sc4j.engine.app.ClientLaunchScenario;
import org.fogofwarlabs.sc4j.engine.app.ClientScene;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.audio.AudioMixer;
import org.fogofwarlabs.sc4j.engine.client.audio.SilentAudioDevice;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.client.text.BitmapFont;
import org.fogofwarlabs.sc4j.engine.client.ui.TableBox;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.MapTestResources;
import org.fogofwarlabs.sc4j.engine.map.format.json.JsonMapLoader;
import org.fogofwarlabs.sc4j.engine.map.storage.MapFolders;
import org.fogofwarlabs.sc4j.engine.mod.*;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.engine.mod.identity.ModIdentity;
import org.fogofwarlabs.sc4j.engine.net.lobby.FolderLobbyMaps;
import org.fogofwarlabs.sc4j.engine.net.lobby.LobbyMaps;
import org.fogofwarlabs.sc4j.engine.rules.StandardCommands;
import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/**
 * Runs one machine of a network game offscreen on 127.0.0.1: boots a test mod that registers the skirmish factions and games on the Twin Rocks
 * map, whose lobby maps are the maps of a folder that holds Twin Rocks or starts empty, and opens an offscreen client of a launch request with
 * the shared services of the default scenes under a look of one font. A machine may have a run's Beacon.Link of one node on 127.0.0.1 and an
 * account of its own, whose stamp has the test difficulty ({@link ClientScenario#STAMP_DIFFICULTY}), and which tries a node that stopped
 * answering again after {@value #NODE_RETRY_MILLIS} ms.
 */
final class LanClientScenario implements AutoCloseable {
    /**
     * The loopback address every network of the scenario binds.
     */
    static final @NotNull String LOOPBACK = "127.0.0.1";
    /**
     * The port with which the system chooses a free one.
     */
    static final int ANY_PORT = 0;

    private static final long FRAME_MILLIS = 16L;
    private static final long WAIT_SECONDS = 60L;
    private static final long NODE_RETRY_MILLIS = 500L;
    private static final float HALF = 0.5f;

    private static final @NotNull String MAP_FILE = "twin-rocks.json";
    private static final @NotNull String MAP_EXTENSION = ".json";
    private static final @NotNull String BEACON_LINK_FOLDER = "beaconlink";

    /**
     * Plays the skirmish games on Twin Rocks: the wardens in the first slot, the raiders in the second and the map's neutral slots, the
     * engine default commands and the maps of a folder.
     */
    private static final class SkirmishGames implements ModGames {
        private final @NotNull SkirmishScenario content;
        private final @NotNull MapModel model;
        private final @NotNull MapReference map;
        private final boolean mapHeld;

        private final @NotNull GameDefinition definition;
        private final @NotNull CommandRegistry<? extends CommandType<?>> commands;
        private final @NotNull GameSetupCodec setupCodec;
        private final @NotNull LobbyMaps lobbyMaps;

        private SkirmishGames(@NotNull SkirmishScenario content, @NotNull Path mapFolder, boolean mapHeld) throws IOException {
            byte[] contents = MapTestResources.read(MapTestResources.TWIN_ROCKS);

            this.content = content;
            this.model   = new JsonMapLoader(content.createSchema()).read(contents, MapTestResources.TWIN_ROCKS);
            this.map     = MapReference.create(this.model.getName(), contents);
            this.mapHeld = mapHeld;

            this.definition = content.createDefinition(this.model).build();
            this.commands   = new StandardCommands.Builder().build().getRegistry();
            this.setupCodec = new GameSetupCodec(List.of(content.getWardens(), content.getRaiders()), List.of());
            this.lobbyMaps  = new FolderLobbyMaps(MapFolders.of(List.of(LocalFolder.of(mapFolder)), MapFolders.DOWNLOAD_FOLDER), MAP_EXTENSION);

            Files.createDirectories(mapFolder);

            if (mapHeld) {
                Files.write(mapFolder.resolve(MAP_FILE), contents);
            }
        }

        @Override
        public @NotNull List<@NotNull MapReference> getMaps() {
            return this.mapHeld ? List.of(this.map) : List.of();
        }

        @Override
        public @NotNull LobbyMaps getLobbyMaps() {
            return this.lobbyMaps;
        }

        @Override
        public @NotNull GameSetupCodec getSetupCodec() {
            return this.setupCodec;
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
            GameSetup.Builder builder = new GameSetup.Builder(map)
                    .addPlayer(new PlayerSlot(0, ControllerKind.COMPUTER, Team.NONE, 0, this.content.getWardens()))
                    .addPlayer(new PlayerSlot(1, ControllerKind.COMPUTER, Team.NONE, 1, this.content.getRaiders()));

            for (int slotIndex : this.model.getNeutralSlots()) {
                builder.addPlayer(new PlayerSlot(slotIndex, ControllerKind.NEUTRAL, Team.NONE, slotIndex, null));
            }

            return builder.setSeed(seed).build();
        }
    }

    /**
     * Polls a part of the test between rounds of frames.
     */
    @FunctionalInterface
    interface Poll {
        /**
         * Polls the part once.
         *
         * @throws IOException if a socket fails
         */
        void poll() throws IOException;
    }

    /**
     * Registers the skirmish factions and the skirmish games.
     */
    private static final class SkirmishMod implements Mod {
        private final @NotNull SkirmishGames games;

        private SkirmishMod(@NotNull SkirmishGames games) {
            this.games = games;
        }

        @Override
        public void load(@NotNull ModContext context, @NotNull ModRegistration registration) {
            for (Faction faction : List.of(this.games.content.getWardens(), this.games.content.getRaiders())) {
                registration.getContent().register(faction, new TypeDefinition.Builder<>(Faction.KIND).build());
            }

            registration.getGameDefinition().setMaps(setup -> this.games.model);
            registration.registerGames(definition -> this.games);
        }

        @Override
        public void close() {
            // The test mod opened nothing.
        }
    }

    /**
     * Runs frames of every machine until a condition holds, at most {@value #WAIT_SECONDS} seconds, and fails if it does not.
     *
     * @param goal      what the condition stands for, for the failure message
     * @param condition the condition
     * @param machines  the machines
     * @throws IOException if a frame cannot be drawn
     */
    static void runUntil(@NotNull String goal, @NotNull BooleanSupplier condition,
                         @NotNull LanClientScenario @NotNull ... machines) throws IOException {
        runUntil(goal, condition, () -> {
        }, machines);
    }

    /**
     * Runs frames of every machine, each round followed by a poll, for example the poll of a Beacon.Link node, until a condition holds, at most
     * {@value #WAIT_SECONDS} seconds, and fails if it does not.
     *
     * @param goal      what the condition stands for, for the failure message
     * @param condition the condition
     * @param poll      the poll after each round of frames
     * @param machines  the machines
     * @throws IOException if a frame cannot be drawn or the poll fails
     */
    static void runUntil(@NotNull String goal, @NotNull BooleanSupplier condition, @NotNull Poll poll,
                         @NotNull LanClientScenario @NotNull ... machines) throws IOException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS);

        while (!condition.getAsBoolean() && System.nanoTime() < deadline) {
            for (LanClientScenario machine : machines) {
                machine.runFrame();
            }

            poll.poll();
        }

        Assertions.assertTrue(condition.getAsBoolean(), "the machines did not get there in time: " + goal);
    }

    private static @NotNull Account createAccount(@NotNull Path storage, @NotNull String accountName) throws IOException {
        Path folder = Files.createDirectories(storage.resolve(BEACON_LINK_FOLDER));
        IdentityKeyPair keyPair = IdentityKeyPair.generate(new SecureRandom());

        return AccountStore.of(folder).create(keyPair, PlayerStamp.solve(keyPair.getPublicKey(), accountName, ClientScenario.STAMP_DIFFICULTY),
                                              ClientScenario.STAMP_DIFFICULTY, 0L);
    }


    private final @NotNull SkirmishScenario content;
    private final @NotNull SkirmishGames games;

    private final @NotNull List<@NotNull ClientBeaconLink> beaconLinks;
    private final @NotNull ModHost host;
    private final @NotNull BitmapFont font;
    private final @NotNull SceneClient client;
    private final @NotNull StandardClient standard;

    private long time;

    /**
     * Creates a {@link LanClientScenario} instance of a client launch.
     *
     * @param storage the folder of the test install, whose {@code maps} folder holds the machine's maps
     * @param mapHeld whether the machine holds Twin Rocks
     * @throws IOException  if the map cannot be read or a folder cannot be created
     * @throws ModException if the mod cannot be booted
     */
    LanClientScenario(@NotNull Path storage, boolean mapHeld) throws IOException, ModException {
        this(storage, mapHeld, LaunchRequest.CLIENT);
    }

    /**
     * Creates a {@link LanClientScenario} instance.
     *
     * @param storage the folder of the test install, whose {@code maps} folder holds the machine's maps
     * @param mapHeld whether the machine holds Twin Rocks
     * @param request the launch request of the client
     * @throws IOException  if the map cannot be read or a folder cannot be created
     * @throws ModException if the mod cannot be booted
     */
    LanClientScenario(@NotNull Path storage, boolean mapHeld, @NotNull LaunchRequest request) throws IOException, ModException {
        this(storage, mapHeld, request, null, "");
    }

    /**
     * Creates a {@link LanClientScenario} instance whose run may have a Beacon.Link of one node and an account.
     *
     * @param storage     the folder of the test install, whose {@code maps} folder holds the machine's maps
     * @param mapHeld     whether the machine holds Twin Rocks
     * @param request     the launch request of the client
     * @param node        the address of the node of the run's Beacon.Link, or {@code null} for a run without Beacon.Link
     * @param accountName the name of the run's account, ignored without a node
     * @throws IOException  if the map cannot be read, a folder cannot be created or the account cannot be written
     * @throws ModException if the mod cannot be booted
     */
    LanClientScenario(@NotNull Path storage, boolean mapHeld, @NotNull LaunchRequest request, @Nullable NetworkAddress node,
                      @NotNull String accountName) throws IOException, ModException {
        SkirmishScenario skirmish = new SkirmishScenario();
        SkirmishGames created = new SkirmishGames(skirmish, storage.resolve("maps"), mapHeld);
        ImageCanvas canvas = new ImageCanvas(ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);

        this.content = skirmish;
        this.games   = created;

        this.beaconLinks = new ArrayList<>();

        if (node == null) {
            this.host = ClientLaunchScenario.openHost(storage, new SkirmishMod(created));
        } else {
            ClientSetup setup = ClientSetup.of(createAccount(storage, accountName),
                                               List.of(ConfiguredNode.parse(LOOPBACK + ":" + node.getPort(), null)),
                                               storage.resolve(BEACON_LINK_FOLDER).resolve(PeerStore.FILE_NAME));

            this.host = ClientLaunchScenario.openHost(storage, new SkirmishMod(created), identity -> this.openBeaconLink(setup, identity));
        }

        this.font     = ClientLaunchScenario.createFont(canvas);
        this.client   = new SceneClient(this.host.getRun(), request, canvas, new AudioMixer(new SilentAudioDevice(System::currentTimeMillis)));
        this.standard = new StandardClient(this.client, created, new StandardClientScenario.FontLook(this.font));

        this.time = 0L;
    }

    private @NotNull BeaconLink openBeaconLink(@NotNull ClientSetup setup, @NotNull ModIdentity identity) {
        ClientConfiguration configuration = new ClientConfiguration.Builder().setRetryMillis(NODE_RETRY_MILLIS).build();
        ClientBeaconLink link = new ClientBeaconLink(setup, ParticipantIdentity.of(identity), configuration,
                                                     NetworkAddress.ofLoopback(ANY_PORT).toSocketAddress(), ProtocolClock.SYSTEM,
                                                     new DirectWorkService().getRoot());

        this.beaconLinks.add(link);

        return link;
    }

    /**
     * @return the skirmish content of the machine's games
     */
    @NotNull SkirmishScenario getContent() {
        return this.content;
    }

    /**
     * @return the Twin Rocks map
     */
    @NotNull MapReference getMap() {
        return this.games.map;
    }

    /**
     * @return the machine's lobby maps
     */
    @NotNull LobbyMaps getLobbyMaps() {
        return this.games.lobbyMaps;
    }

    /**
     * @return the offscreen client
     */
    @NotNull SceneClient getClient() {
        return this.client;
    }

    /**
     * @return the shared services of the default scenes
     */
    @NotNull StandardClient getStandard() {
        return this.standard;
    }

    /**
     * Returns the client's current scene, which must be of a class.
     *
     * @param <S>  the class of the scene
     * @param type the class of the scene
     * @return the current scene
     */
    <S extends ClientScene> @NotNull S requireScene(@NotNull Class<S> type) {
        return Assertions.assertInstanceOf(type, this.client.getScenes().findScene());
    }

    /**
     * Returns the network room list scene that hosts its rooms on the loopback address at a port.
     *
     * @param port the port of the hosted rooms, {@code 0} for any free port
     * @return the created {@link LanScene} instance
     */
    @NotNull LanScene createLanScene(int port) {
        return new LanScene(this.standard, NetworkAddress.parse(LOOPBACK, port));
    }


    /**
     * Starts the client on a scene and runs its first frame.
     *
     * @param scene the scene
     * @throws IOException  if the first frame cannot be drawn
     * @throws ModException if the client refuses the start
     */
    void start(@NotNull ClientScene scene) throws IOException, ModException {
        this.client.start(started -> scene);
        this.runFrame();
    }

    /**
     * Starts the client with the engine default client of a one-font look and runs its first frame.
     *
     * @throws IOException  if the first frame cannot be drawn
     * @throws ModException if the client refuses the start
     */
    void startDefaultClient() throws IOException, ModException {
        this.client.start(new StandardClientFactory(started -> new StandardClientScenario.FontLook(this.font)));
        this.runFrame();
    }

    /**
     * Runs a frame of the client {@value #FRAME_MILLIS} ms after the last one.
     *
     * @throws IOException if the frame cannot be drawn
     */
    void runFrame() throws IOException {
        this.time += FRAME_MILLIS;

        this.client.runFrame(this.time, ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);
    }

    /**
     * Presses and releases a key.
     *
     * @param key the key
     */
    void press(@NotNull Key key) {
        this.client.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, key, 0));
        this.client.handleInput(InputEvent.createKey(InputEvent.Type.KEY_RELEASED, key, 0));
    }

    /**
     * Types a text into the focused input.
     *
     * @param text the text
     */
    void type(@NotNull String text) {
        text.codePoints().forEach(codePoint -> this.client.handleInput(InputEvent.createCharacterTyped(codePoint)));
    }

    /**
     * Presses and releases the left pointer button over the middle of a widget of a placed layer.
     *
     * @param layer the layer
     * @param id    the widget's id
     */
    void click(@NotNull UiLayer layer, int id) {
        Widget widget = layer.getController().get(id, Widget.class);
        float x = layer.getX() + widget.getLeft() + widget.getWidth() * HALF;
        float y = layer.getY() + widget.getTop() + widget.getHeight() * HALF;

        this.client.handleInput(InputEvent.createPointerMoved(x, y));
        this.client.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, x, y, false));
        this.client.handleInput(InputEvent.createButtonReleased(PointerButton.LEFT, 0, x, y));
    }

    /**
     * Presses a row of a table with a header twice with the left pointer button, the second time as a double press.
     *
     * @param layer the table's placed layer
     * @param id    the table's id
     * @param row   the shown row
     */
    void doublePress(@NotNull UiLayer layer, int id, int row) {
        TableBox table = layer.getController().get(id, TableBox.class);
        float x = layer.getX() + table.getLeft() + table.getWidth() * HALF;
        float y = layer.getY() + table.getTop() + table.getRowHeight() * (row + 1 + HALF);

        this.client.handleInput(InputEvent.createPointerMoved(x, y));

        for (boolean doublePress : new boolean[]{false, true}) {
            this.client.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, x, y, doublePress));
            this.client.handleInput(InputEvent.createButtonReleased(PointerButton.LEFT, 0, x, y));
        }
    }

    /**
     * Disposes resources: closes the shared services of the default scenes, the client, the font, the mod's host and the run's Beacon.Link.
     */
    @Override
    public void close() {
        IgnoreException.execute(
                this.standard::close,
                this.client::close,
                this.font::close,
                this.host::close
        );

        for (ClientBeaconLink link : this.beaconLinks) {
            IgnoreException.execute(
                    link::close
            );
        }
    }
}
