package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.engine.animation.effect.SoundEffectListener;
import org.fogofwarlabs.sc4j.engine.animation.effect.SoundPlayback;
import org.fogofwarlabs.sc4j.engine.app.ClientLaunchScenario;
import org.fogofwarlabs.sc4j.engine.app.ClientScene;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.hud.CommandHotkeys;
import org.fogofwarlabs.sc4j.engine.client.hud.MessagePanel;
import org.fogofwarlabs.sc4j.engine.client.input.Hotkey;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.client.text.BitmapFont;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.text.StyledText;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.view.UnitView;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.lockstep.WaitingTimes;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.MapTestResources;
import org.fogofwarlabs.sc4j.engine.map.format.json.JsonMapLoader;
import org.fogofwarlabs.sc4j.engine.map.storage.MapFolders;
import org.fogofwarlabs.sc4j.engine.mod.LaunchRequest;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.ModGames;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.engine.mod.room.ModRoomRules;
import org.fogofwarlabs.sc4j.engine.net.lobby.FolderLobbyMaps;
import org.fogofwarlabs.sc4j.engine.net.lobby.LobbyMaps;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomState;
import org.fogofwarlabs.sc4j.engine.net.room.NetworkGameSettings;
import org.fogofwarlabs.sc4j.engine.net.room.RoomSession;
import org.fogofwarlabs.sc4j.engine.net.transport.TransportTimeouts;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.replay.EngineReplayFormat;
import org.fogofwarlabs.sc4j.engine.rules.StandardCommands;
import org.fogofwarlabs.sc4j.engine.save.EngineSaveFormat;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.SessionFactory;
import org.fogofwarlabs.sc4j.engine.session.SimulationPacer;
import org.fogofwarlabs.sc4j.engine.simulation.LocalInputs;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.SimulationDriver;
import org.fogofwarlabs.sc4j.net.GameNetwork;
import org.fogofwarlabs.sc4j.net.discovery.RoomJoin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Runs the engine default game and replay scenes offscreen on the engine-only skirmish content: games of the Twin Rocks map with the engine
 * commands, recorded in the engine replay format and saved in the engine save format, under a look of one font that keeps the sounds it plays
 * and trains the keeper on {@link #KEEPER_KEY}. The person plays the wardens at slot {@value #PERSON_SLOT} against the raiders of a computer
 * player at slot {@value #RAIDER_SLOT}, or the raiders against the wardens, or computer players play both. The client hosts or joins network rooms
 * of the skirmish games, whose members play the persons' slots, with the map in a folder of the test install.
 */
final class GameSceneScenario implements AutoCloseable {
    /**
     * The slot of the person, the first human slot of the setup, and of the wardens.
     */
    static final int PERSON_SLOT = 0;
    /**
     * The slot of the raiders, a computer player unless the person plays them.
     */
    static final int RAIDER_SLOT = 1;
    /**
     * The key of the keeper's command card button.
     */
    static final @NotNull Key KEEPER_KEY = Key.K;
    /**
     * The duration of one tick of the games in milliseconds.
     */
    static final long TICK_MILLIS = 50;
    /**
     * The frames after the first drawn frame of a loading scene until the scene of a local game shows: the frame that prepares it, the frame
     * that creates the game and the frame that opens the scene.
     */
    static final int LOADING_FRAMES = 3;

    private static final int NEUTRAL_SLOT = 2;
    private static final int SCOUT_SLOT = 3;
    private static final long SEED = 0x5C4A_2026_1217L;

    private static final int ROOM_CAPACITY = 2;
    private static final @NotNull String NO_PASSWORD = "";
    private static final @NotNull String MAP_FOLDER = "lobby-maps";
    private static final @NotNull String MAP_FILE = "twin-rocks.json";
    private static final @NotNull String MAP_EXTENSION = ".json";

    private static final @NotNull String ENGINE_VERSION = "0.1";
    private static final @NotNull String MOD_ID = "scenes";
    private static final @NotNull String MOD_VERSION = "1.0.0";
    private static final int DIGEST_LENGTH = 32;

    /**
     * Creates the games of the skirmish content on its one map.
     */
    private static final class SkirmishGames implements ModGames {
        private final @NotNull SkirmishScenario content;
        private final @NotNull MapReference map;

        private final @NotNull GameDefinition definition;
        private final @NotNull CommandRegistry<CommandType<?>> commands;
        private final @NotNull GameSetupCodec setupCodec;
        private final @NotNull LobbyMaps lobbyMaps;

        private SkirmishGames(@NotNull SkirmishScenario content, @NotNull MapModel model, byte @NotNull [] contents, @NotNull Path mapFolder) {
            this.content = content;
            this.map     = MapReference.create(model.getName(), contents);

            this.definition = content.createDefinition(model).build();
            this.commands   = new StandardCommands.Builder().build().getRegistry();
            this.setupCodec = new GameSetupCodec(List.of(content.getWardens(), content.getRaiders()), List.of());
            this.lobbyMaps  = new FolderLobbyMaps(MapFolders.of(List.of(LocalFolder.of(mapFolder)), MapFolders.DOWNLOAD_FOLDER), MAP_EXTENSION);
        }

        @Override
        public @NotNull List<@NotNull MapReference> getMaps() {
            return List.of(this.map);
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
            return this.createSetup(ControllerKind.COMPUTER, ControllerKind.COMPUTER, seed);
        }

        private @NotNull GameSetup createSetup(@NotNull ControllerKind wardens, @NotNull ControllerKind raiders, long seed) {
            return new GameSetup.Builder(this.map)
                    .addPlayer(new PlayerSlot(PERSON_SLOT, wardens, Team.of(PERSON_SLOT), PERSON_SLOT, this.content.getWardens()))
                    .addPlayer(new PlayerSlot(RAIDER_SLOT, raiders, Team.of(RAIDER_SLOT), RAIDER_SLOT, this.content.getRaiders()))
                    .addPlayer(new PlayerSlot(NEUTRAL_SLOT, ControllerKind.NEUTRAL, Team.of(NEUTRAL_SLOT), NEUTRAL_SLOT, null))
                    .addPlayer(new PlayerSlot(SCOUT_SLOT, wardens, Team.of(PERSON_SLOT), SCOUT_SLOT, this.content.getWardens()))
                    .setSeed(seed)
                    .build();
        }
    }

    /**
     * Plays a recorded sound for {@link SoundEffectListener#DEFAULT_MINIMUM_STOPPED_REMAINDER_NANOS} until it is stopped, which it keeps.
     */
    private static final class RecordedPlayback implements SoundPlayback {
        private final @NotNull ClientSound sound;
        private final @NotNull List<@NotNull ClientSound> stoppedSounds;

        private boolean playing;

        private RecordedPlayback(@NotNull ClientSound sound, @NotNull List<@NotNull ClientSound> stoppedSounds) {
            this.sound         = sound;
            this.stoppedSounds = stoppedSounds;

            this.playing = true;
        }

        @Override
        public long getRemainingNanos() {
            return this.playing ? SoundEffectListener.DEFAULT_MINIMUM_STOPPED_REMAINDER_NANOS : 0;
        }

        @Override
        public void stop() {
            if (!this.playing) {
                return;
            }

            this.playing = false;
            this.stoppedSounds.add(this.sound);
        }
    }

    /**
     * Looks like the default scenes with one font, trains the keeper on {@link #KEEPER_KEY} and keeps the sounds it plays, the sounds stopped
     * while they still play, the music it plays and the factions and outcomes of the loading and outcome pictures it draws. Its command card can
     * be set to fail.
     */
    static final class RecordingLook implements ClientLook {
        private final @NotNull Font font;
        private final @NotNull UnitType keeper;

        private final @NotNull List<@NotNull ClientSound> sounds;
        private final @NotNull List<@NotNull ClientSound> stoppedSounds;
        private final @NotNull List<@NotNull ClientMusic> music;
        private final @NotNull List<@Nullable Faction> loadingPictures;
        private final @NotNull List<@NotNull PlayerOutcome> outcomePictures;

        private boolean commandCardFailing;

        private RecordingLook(@NotNull Font font, @NotNull UnitType keeper) {
            this.font   = font;
            this.keeper = keeper;

            this.sounds          = new ArrayList<>();
            this.stoppedSounds   = new ArrayList<>();
            this.music           = new ArrayList<>();
            this.loadingPictures = new ArrayList<>();
            this.outcomePictures = new ArrayList<>();

            this.commandCardFailing = false;
        }

        /**
         * @return the played sounds in playing order
         */
        @NotNull List<@NotNull ClientSound> getSounds() {
            return this.sounds;
        }

        /**
         * @return the sounds stopped while they still played, in stopping order
         */
        @NotNull List<@NotNull ClientSound> getStoppedSounds() {
            return this.stoppedSounds;
        }

        /**
         * @return the played music in playing order
         */
        @NotNull List<@NotNull ClientMusic> getMusic() {
            return this.music;
        }

        /**
         * @return the faction of each drawn loading picture in drawing order
         */
        @NotNull List<@Nullable Faction> getLoadingPictures() {
            return this.loadingPictures;
        }

        /**
         * @return the outcome of each drawn outcome picture in drawing order
         */
        @NotNull List<@NotNull PlayerOutcome> getOutcomePictures() {
            return this.outcomePictures;
        }

        /**
         * Sets whether creating the command card fails with an {@link IllegalStateException}.
         *
         * @param failing {@code true} to fail, {@code false} to create the default command card
         */
        void setCommandCardFailing(boolean failing) {
            this.commandCardFailing = failing;
        }

        @Override
        public @NotNull Font getFont() {
            return this.font;
        }

        @Override
        public @Nullable CommandCardSetup createCommandCard(@NotNull Game game, @NotNull ModGames games, @NotNull Locale locale) {
            if (this.commandCardFailing) {
                throw Exceptions.newIllegalStateException("The command card fails.");
            }

            return ClientLook.super.createCommandCard(game, games, locale);
        }

        @Override
        public @NotNull CommandHotkeys createHotkeys() {
            CommandHotkeys hotkeys = CommandCardUtils.createHotkeys();

            hotkeys.setHotkey(this.keeper, Hotkey.of(KEEPER_KEY));

            return hotkeys;
        }

        /**
         * Keeps the sound and returns a playback that plays for {@link SoundEffectListener#DEFAULT_MINIMUM_STOPPED_REMAINDER_NANOS} until it is
         * stopped.
         */
        @Override
        public @NotNull SoundPlayback play(@NotNull ClientSound sound) {
            this.sounds.add(sound);

            return new RecordedPlayback(sound, this.stoppedSounds);
        }

        @Override
        public void playMusic(@NotNull ClientMusic played) {
            this.music.add(played);
        }

        @Override
        public void drawLoadingPicture(@NotNull Canvas surface, @Nullable Faction faction) {
            this.loadingPictures.add(faction);
        }

        @Override
        public void drawOutcomePicture(@NotNull Canvas surface, @NotNull PlayerOutcome outcome, @Nullable Faction faction) {
            this.outcomePictures.add(outcome);
        }

        @Override
        public void close() {
            // The scenario closes the font.
        }
    }

    /**
     * Plays a local game of computer players only, a session without local player, on the default session screen.
     */
    private static final class ComputerGameScene extends SessionScene {
        private final @NotNull ModGames games;
        private final @NotNull GameSetup setup;
        private final @NotNull SimulationPacer pacer;

        private ComputerGameScene(@NotNull StandardClient standard, @NotNull GameSetup setup) {
            super(standard);

            this.games = standard.getGames();
            this.setup = setup;
            this.pacer = new SimulationPacer(standard.getClient().getRun().getGameDefinition().getTickRate());
        }

        @Override
        public void open(@NotNull SceneClient context) {
            Game created = this.games.createGame(this.setup);

            this.pacer.setGameClock(created.getClock());
            this.openScreen(SessionFactory.createLocal(context.getWork(), created, this.games.getCommands()), this.pacer, this.pacer::setPaused);
        }

        @Override
        protected void updateSession(long elapsedMillis) {
            GameSession playing = this.getSession();

            this.pacer.update(elapsedMillis, playing::runTick);
        }

        @Override
        protected @NotNull String describeStatus() {
            return "";
        }
    }

    /**
     * Shows a local game of the person whose ticks the test runs itself ({@link Simulation#tick}) and never confirms, so that it may restore
     * them ({@link Simulation#restore}). The scene's updates run no tick.
     */
    private static final class UnconfirmedGameScene extends SessionScene {
        private final @NotNull ModGames games;
        private final @NotNull GameSetup setup;
        private final @NotNull SimulationPacer pacer;

        private UnconfirmedGameScene(@NotNull StandardClient standard, @NotNull GameSetup setup) {
            super(standard);

            this.games = standard.getGames();
            this.setup = setup;
            this.pacer = new SimulationPacer(standard.getClient().getRun().getGameDefinition().getTickRate());
        }

        @Override
        public void open(@NotNull SceneClient context) {
            Game created = this.games.createGame(this.setup);
            LocalInputs inputs = new LocalInputs();
            Simulation simulation = new Simulation(created, inputs);
            SimulationDriver driver = new SimulationDriver() {
                @Override
                public @NotNull Simulation getSimulation() {
                    return simulation;
                }

                @Override
                public boolean runTick() {
                    simulation.tick();

                    return true;
                }
            };

            this.pacer.setGameClock(created.getClock());
            this.openScreen(SessionFactory.createLocal(context.getWork(), driver, this.games.getCommands(), created.getPlayer(PERSON_SLOT), inputs),
                            this.pacer, null);
        }

        @Override
        protected void updateSession(long elapsedMillis) {
            // The test runs the ticks.
        }

        @Override
        protected @NotNull String describeStatus() {
            return "";
        }
    }

    /**
     * Finds a point of a layer's widget in client coordinates; fails if no point of the layer presses the widget.
     *
     * @param layer  the layer, placed by a drawn frame
     * @param widget the widget
     * @return the logical x and y of the point
     */
    static float @NotNull [] findWidget(@NotNull UiLayer layer, @NotNull Widget widget) {
        for (float y = 0; y < layer.getHeight(); y++) {
            for (float x = 0; x < layer.getWidth(); x++) {
                if (layer.findWidgetAt(x, y) == widget) {
                    return new float[]{layer.getX() + x, layer.getY() + y};
                }
            }
        }

        return Assertions.fail("The widget " + widget.getId() + " takes no press.");
    }


    private final @NotNull SkirmishScenario content;
    private final @NotNull SkirmishGames games;

    private final @NotNull ModHost host;
    private final @NotNull BitmapFont font;
    private final @NotNull SceneClient client;
    private final @NotNull RecordingLook look;
    private final @NotNull StandardClient standard;
    private final @NotNull List<@NotNull RoomSession<?>> rooms;
    private @NotNull NetworkGameSettings networkSettings;

    /**
     * Creates a {@link GameSceneScenario} instance: boots the test mod with the engine replay and save formats in a folder and opens an offscreen
     * client with the shared services of the default scenes over the skirmish games.
     *
     * @param storage the folder of the test install; the replays of its games and the map of its rooms are stored in it
     * @throws IOException  if the map cannot be read or the storage folder cannot be created
     * @throws ModException if the mod cannot be booted
     */
    GameSceneScenario(@NotNull Path storage) throws IOException, ModException {
        this(storage, LaunchRequest.CLIENT);
    }

    /**
     * Creates a {@link GameSceneScenario} instance whose client has a launch request, for example one with a control port.
     *
     * @param storage the folder of the test install; the replays of its games and the map of its rooms are stored in it
     * @param request the launch request
     * @throws IOException  if the map cannot be read or the storage folder cannot be created
     * @throws ModException if the mod cannot be booted
     */
    GameSceneScenario(@NotNull Path storage, @NotNull LaunchRequest request) throws IOException, ModException {
        byte[] contents = MapTestResources.read(MapTestResources.TWIN_ROCKS);
        Path mapFolder = Files.createDirectories(storage.resolve(MAP_FOLDER));
        SkirmishScenario skirmish = new SkirmishScenario();
        MapModel map = new JsonMapLoader(skirmish.createSchema()).read(contents, MapTestResources.TWIN_ROCKS);
        SkirmishGames created = new SkirmishGames(skirmish, map, contents, mapFolder);
        SessionIdentity createdIdentity = SessionIdentity.of(ENGINE_VERSION, MOD_ID, SemanticVersion.parse(MOD_VERSION), new byte[DIGEST_LENGTH],
                                                             new byte[DIGEST_LENGTH]);
        ImageCanvas canvas = new ImageCanvas(ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);

        Files.write(mapFolder.resolve(MAP_FILE), contents);

        this.content = skirmish;
        this.games   = created;

        this.host     = ClientLaunchScenario.openHost(storage, List.of(new EngineReplayFormat(createdIdentity, created.commands, created.setupCodec)),
                                                      List.of(new EngineSaveFormat(createdIdentity, created.setupCodec)));
        this.font     = ClientLaunchScenario.createFont(canvas);
        this.client   = ClientLaunchScenario.createClient(this.host, request, canvas);
        this.look     = new RecordingLook(this.font, skirmish.getKeeper());
        this.standard = new StandardClient(this.client, created, this.look);
        this.rooms    = new ArrayList<>();

        this.networkSettings = new NetworkGameSettings(created.definition.getTickRate());
    }

    /**
     * @return the skirmish content
     */
    @NotNull SkirmishScenario getContent() {
        return this.content;
    }

    /**
     * @return the offscreen client
     */
    @NotNull SceneClient getClient() {
        return this.client;
    }

    /**
     * @return the look of the default scenes
     */
    @NotNull RecordingLook getLook() {
        return this.look;
    }

    /**
     * @return the shared services of the default scenes
     */
    @NotNull StandardClient getStandard() {
        return this.standard;
    }

    /**
     * Sets the waiting times of the network games whose rooms are hosted or joined after the call. The default is {@link WaitingTimes#STANDARD}.
     *
     * @param times the waiting times
     */
    void setWaitingTimes(@NotNull WaitingTimes times) {
        this.networkSettings = this.networkSettings.withTimeouts(new TransportTimeouts(TransportTimeouts.DEFAULT_RESEND_MILLIS, times));
    }

    /**
     * @return the mod's replay folder
     */
    @NotNull Path getReplaysDirectory() {
        return Path.of(this.host.getRun().getContext().getFiles().getReplaysFolder().getLocation());
    }


    /**
     * @return the scene the client shows
     */
    @NotNull ClientScene getScene() {
        return this.client.getScenes().requireScene();
    }


    /**
     * Creates the engine default main menu and sets it as the menu the scenes return to.
     *
     * @return the main menu
     */
    @NotNull StandardMenuScene addMenu() {
        StandardMenuScene menu = new StandardMenuScene(this.standard);

        this.standard.setMenu(menu);

        return menu;
    }

    /**
     * Creates the setup of a game of the person against a computer player. The person plays the wardens at slot {@value #PERSON_SLOT} or the
     * raiders at slot {@value #RAIDER_SLOT}; the other faction is a computer player.
     *
     * @param personSlot the person's slot, {@value #PERSON_SLOT} or {@value #RAIDER_SLOT}
     * @return the setup
     */
    @NotNull GameSetup createPersonSetup(int personSlot) {
        ControllerKind wardens = personSlot == PERSON_SLOT ? ControllerKind.HUMAN : ControllerKind.COMPUTER;
        ControllerKind raiders = personSlot == RAIDER_SLOT ? ControllerKind.HUMAN : ControllerKind.COMPUTER;

        return this.games.createSetup(wardens, raiders, SEED);
    }

    /**
     * Starts the client on the game scene of the person playing the wardens at slot {@value #PERSON_SLOT}.
     *
     * @return the open game scene
     * @throws IOException  if the first frame cannot be drawn
     * @throws ModException if the client refuses the start
     */
    @NotNull StandardGameScene startGame() throws IOException, ModException {
        return this.startGame(PERSON_SLOT);
    }

    /**
     * Starts the client on the game scene of the person's setup and runs its first frame and the frame of its first tick, which shows the
     * person's units. The person plays the wardens at slot {@value #PERSON_SLOT} or the raiders at slot {@value #RAIDER_SLOT}; the other
     * faction is a computer player.
     *
     * @param personSlot the person's slot, {@value #PERSON_SLOT} or {@value #RAIDER_SLOT}
     * @return the open game scene
     * @throws IOException  if the first frame cannot be drawn
     * @throws ModException if the client refuses the start
     */
    @NotNull StandardGameScene startGame(int personSlot) throws IOException, ModException {
        StandardGameScene scene = new StandardGameScene(this.standard, this.createPersonSetup(personSlot));

        this.client.start(started -> scene);
        this.runFrame(0);
        this.runFrame(TICK_MILLIS);

        return scene;
    }

    /**
     * Starts the client on a scene of a local game of computer players only, without local player, and runs its first frame.
     *
     * @return the open scene
     * @throws IOException  if the first frame cannot be drawn
     * @throws ModException if the client refuses the start
     */
    @NotNull SessionScene startComputerGame() throws IOException, ModException {
        SessionScene scene = new ComputerGameScene(this.standard, this.games.createSetup(ControllerKind.COMPUTER, ControllerKind.COMPUTER, SEED));

        this.client.start(started -> scene);
        this.runFrame(0);

        return scene;
    }

    /**
     * Starts the client on a scene of a local game of the person playing the wardens at slot {@value #PERSON_SLOT} against computer raiders,
     * whose ticks the test runs on the session's simulation and may restore; the scene runs none. Runs the first frame.
     *
     * @return the open scene
     * @throws IOException  if the first frame cannot be drawn
     * @throws ModException if the client refuses the start
     */
    @NotNull SessionScene startUnconfirmedGame() throws IOException, ModException {
        SessionScene scene = new UnconfirmedGameScene(this.standard, this.games.createSetup(ControllerKind.HUMAN, ControllerKind.COMPUTER, SEED));

        this.client.start(started -> scene);
        this.runFrame(0);

        return scene;
    }

    /**
     * Hosts a network room of the skirmish games on Twin Rocks for two members on a network, at the default turn rate; the members play the
     * slots of persons. The scenario closes the room unless a scene closed it.
     *
     * @param <A>     the type of the network's addresses
     * @param network the network, which the room closes
     * @param name    the host's name
     * @return the created {@link RoomSession} instance
     * @throws IOException if the room's map cannot be read
     */
    <A> @NotNull RoomSession<A> hostRoom(@NotNull GameNetwork<A> network, @NotNull String name) throws IOException {
        ModRoomRules rules = new ModRoomRules(this.games);
        NetworkGameSettings settings = this.networkSettings;
        RoomState room = rules.createRoom(this.games.map, ROOM_CAPACITY, settings.createTurnBasedRules(settings.getDefaultTurnRate()));
        RoomSession<A> created = this.standard.createRoomSessionFactory(settings).host(network, rules, room, name, NO_PASSWORD, null, name);

        this.rooms.add(created);

        return created;
    }

    /**
     * Joins a network room of the skirmish games. The scenario closes the room unless a scene closed it.
     *
     * @param <A>     the type of the network's addresses
     * @param network the network, which the room closes
     * @param join    the join of the room
     * @param name    this member's name
     * @return the created {@link RoomSession} instance
     */
    <A> @NotNull RoomSession<A> joinRoom(@NotNull GameNetwork<A> network, @NotNull RoomJoin<A> join, @NotNull String name) {
        RoomSession<A> created = this.standard.createRoomSessionFactory(this.networkSettings).join(network, join, name);

        this.rooms.add(created);

        return created;
    }

    /**
     * Starts the client on the network game scene of a room whose game this machine created and runs its first frame, which reports that this
     * machine is ready.
     *
     * @param room the room, which the scene closes
     * @return the open network game scene
     * @throws IOException  if the first frame cannot be drawn
     * @throws ModException if the client refuses the start
     */
    @NotNull NetworkGameScene startNetworkGame(@NotNull RoomSession<?> room) throws IOException, ModException {
        NetworkGameScene scene = new NetworkGameScene(this.standard, room);

        this.client.start(started -> scene);
        this.runFrame(0);

        return scene;
    }

    /**
     * Starts the client on the replay scene of a replay file and runs its first frame.
     *
     * @param file the replay file
     * @return the open replay scene
     * @throws IOException  if the replay cannot be read or the first frame cannot be drawn
     * @throws ModException if the client refuses the start
     */
    @NotNull StandardReplayScene startReplay(@NotNull Path file) throws IOException, ModException {
        StandardReplayScene scene = new StandardReplayScene(this.standard, LocalFile.of(file));

        this.client.start(started -> scene);
        this.runFrame(0);

        return scene;
    }

    /**
     * Runs a frame of the client at a client time.
     *
     * @param time the client time in milliseconds
     * @throws IOException if the frame cannot be drawn
     */
    void runFrame(long time) throws IOException {
        this.client.runFrame(time, ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);
    }

    /**
     * Presses and releases the left pointer button at a point.
     *
     * @param x the logical x
     * @param y the logical y
     */
    void click(float x, float y) {
        this.client.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, x, y, false));
        this.client.handleInput(InputEvent.createButtonReleased(PointerButton.LEFT, 0, x, y));
    }

    /**
     * Presses and releases the left pointer button on a point of a layer's widget ({@link #findWidget}).
     *
     * @param layer the layer, placed by a drawn frame
     * @param id    the widget's id
     */
    void click(@NotNull UiLayer layer, int id) {
        float[] point = findWidget(layer, layer.getController().get(id, Widget.class));

        this.click(point[0], point[1]);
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
     * Types a line into the console of a session scene: Enter opens it, the characters fill it and Enter submits it.
     *
     * @param line the line
     */
    void typeLine(@NotNull String line) {
        this.press(Key.ENTER);
        line.codePoints().forEach(codePoint -> this.client.handleInput(InputEvent.createCharacterTyped(codePoint)));
        this.press(Key.ENTER);
    }

    /**
     * Returns the message lines of a session scene's console.
     *
     * @param scene the open scene
     * @return the lines, the oldest first
     */
    @NotNull List<@NotNull String> getMessages(@NotNull SessionScene scene) {
        return this.getStyledMessages(scene).stream().map(StyledText::getText).toList();
    }

    /**
     * Returns the message lines of a session scene's console with their colours.
     *
     * @param scene the open scene
     * @return the lines, the oldest first
     */
    @NotNull List<@NotNull StyledText> getStyledMessages(@NotNull SessionScene scene) {
        MessagePanel messages = Assertions.assertInstanceOf(MessagePanel.class, scene.getScreen().getHud().findMessageDisplay());

        return messages.getConsole().getLines();
    }

    /**
     * Finds the first unit of a type that a player owns in a scene's view; fails if there is none.
     *
     * @param scene the open scene
     * @param slot  the player's slot
     * @param type  the unit type
     * @return the unit
     */
    @NotNull Unit findUnit(@NotNull SessionScene scene, int slot, @NotNull UnitType type) {
        GameView view = scene.getScreen().getView();
        Player owner = scene.getSession().getGame().getPlayer(slot);

        for (Unit unit : view.getUnits()) {
            UnitView shown = view.getUnitView(unit);

            if (shown.findOwner() == owner && shown.findType() == type) {
                return unit;
            }
        }

        return Assertions.fail("No " + type + " of slot " + slot + ".");
    }

    /**
     * Disposes resources: closes the shared services of the default scenes, the client with its scenes, the rooms, the font and the mod's host.
     */
    @Override
    public void close() {
        IgnoreException.execute(
                this.standard::close,
                this.client::close,
                () -> this.rooms.forEach(RoomSession::close),
                this.font::close,
                this.host::close
        );
    }
}
