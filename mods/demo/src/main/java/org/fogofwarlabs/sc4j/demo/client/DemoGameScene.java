package org.fogofwarlabs.sc4j.demo.client;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.demo.content.DemoContent;
import org.fogofwarlabs.sc4j.demo.game.DemoGames;
import org.fogofwarlabs.sc4j.demo.net.DemoChat;
import org.fogofwarlabs.sc4j.demo.net.DemoLobby;
import org.fogofwarlabs.sc4j.demo.order.DemoOrders;
import org.fogofwarlabs.sc4j.demo.order.SetTickRateCommandType;
import org.fogofwarlabs.sc4j.demo.rules.DemoRules;
import org.fogofwarlabs.sc4j.engine.app.ClientScene;
import org.fogofwarlabs.sc4j.engine.app.FrameContext;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.app.scene.SceneSession;
import org.fogofwarlabs.sc4j.engine.client.command.RallyAction;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommand;
import org.fogofwarlabs.sc4j.engine.client.console.ProfileCommands;
import org.fogofwarlabs.sc4j.engine.client.game.SessionCommands;
import org.fogofwarlabs.sc4j.engine.client.hud.CommandHotkeys;
import org.fogofwarlabs.sc4j.engine.client.hud.OrderButton;
import org.fogofwarlabs.sc4j.engine.client.hud.StandardCommandCardSource;
import org.fogofwarlabs.sc4j.engine.client.hud.WaitingDialog;
import org.fogofwarlabs.sc4j.engine.client.input.Hotkey;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.scene.SceneSwitcher;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.file.GameFileFormat;
import org.fogofwarlabs.sc4j.engine.file.GameRecording;
import org.fogofwarlabs.sc4j.engine.file.RecordingStart;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.GameTimeUtils;
import org.fogofwarlabs.sc4j.engine.game.PlayerOutcome;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.mod.ModRun;
import org.fogofwarlabs.sc4j.engine.net.game.NetworkGame;
import org.fogofwarlabs.sc4j.engine.net.lobby.NetworkGameStart;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomMember;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.SessionFactory;
import org.fogofwarlabs.sc4j.engine.session.SimulationPacer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * Plays a demo game: the person against the computer in a local session, or the started network game of a room ({@link DemoLobby}) of the
 * people at two machines, shown on the {@link DemoGameScreen} with the engine command card of the selection ({@link StandardCommandCardSource}:
 * move, stop, attack (attack-move on the ground or the minimap), patrol, hold position, gather, what the requirements let the selected worker
 * build or building train, rally for a producer, and cancel) with the queue panel, whose slots cancel on a press, and the demo's right press
 * ({@link DemoSmartAction}).
 * <p>
 * The game runs its ticks through the engine {@link SimulationPacer} at the game's current tick rate (its clock's, which {@code /tickrate}
 * changes for every player at a tick) times the game speed, a local game starting at the speed of the options
 * ({@link DemoOptions#getGameSpeed}); a network game through the pacer of its network game ({@link NetworkGame#runDueTicks}), which keeps
 * the time of the ticks that wait for a turn. A network game runs its first tick only once every machine opened its game
 * ({@link DemoLobby#reportReady()}) and a tick only once the other machine's turn for it arrived; while it waits for an overdue machine the
 * screen's waiting dialog names the room's members ({@link WaitingDialog}). A typed line of a network game is chat to every other machine
 * ({@link DemoChat}). The person's notifications play and show after each game tick through the session's effect journal
 * ({@link DemoNotifications}). The game is measured in the client's profile ({@link SceneSession}) until it ends, is left or the scene closes.
 * <p>
 * The replay is recorded in the demo's replay format ({@link GameFileFormat#createRecording}) and stored in the replay folder of the mod
 * storage when the game ends or is left, for a network game on every machine with the same contents; then the outcome screen shows.
 * <p>
 * Escape that cancels nothing, or F10, opens the game menu ({@value #MENU_DIALOG}) over the game, which pauses a local game while it is
 * open: Resume closes it, Options opens the options over it ({@link OptionsPopup}; a changed scroll speed applies to the game at once),
 * Leave game stores the replay and returns to the main menu.
 * <p>
 * Slash commands, besides the camera commands: the engine session commands ({@link SessionCommands}: {@code /speed} among {@link #SPEEDS},
 * {@code /pause}, {@code /resume} in a local game, and {@code /leave}, which stores the replay and returns to the main menu), the engine
 * {@code /perf} ({@link ProfileCommands}), {@code /tickrate}, which shows the tick duration or sends the tick rate command
 * ({@link SetTickRateCommandType}), and in a network game {@code /whisper}, which sends a chat line to one member; {@code /help} lists them all.
 */
public final class DemoGameScene implements ClientScene {
    /**
     * The ticks between two state hash checkpoints of the recorded replay.
     */
    public static final int CHECKPOINT_INTERVAL = 100;

    /**
     * The game speeds {@code /speed} takes.
     */
    public static final @NotNull List<@NotNull Integer> SPEEDS = List.of(1, 2, 4, 8);

    /**
     * The pack id of the game menu's dialog.
     */
    public static final @NotNull String MENU_DIALOG = "game-menu";

    /**
     * The id of the game menu's resume button, which Escape activates.
     */
    public static final int RESUME_ID = 10;
    /**
     * The id of the game menu's leave button.
     */
    public static final int LEAVE_ID = 11;
    /**
     * The id of the game menu's options button.
     */
    public static final int OPTIONS_ID = 12;

    private static final @NotNull Logger LOGGER = Logger.of(DemoGameScene.class);

    /**
     * The demo's key bindings of the train and build buttons by unit type content name: the characters the keys type, so they follow the
     * player's keyboard layout.
     */
    private static final @NotNull Map<@NotNull String, @NotNull Character> UNIT_HOTKEYS = Map.ofEntries(
            Map.entry("tiller", 't'), Map.entry("hearthstead", 'e'), Map.entry("larder", 'l'), Map.entry("muster-yard", 'u'),
            Map.entry("pikeward", 'p'), Map.entry("longeye", 'l'), Map.entry("grubber", 'g'), Map.entry("ember-lodge", 'e'),
            Map.entry("smokehouse", 'o'), Map.entry("brawl-pit", 'b'), Map.entry("cleaver", 'c'), Map.entry("stonehurler", 's')
    );

    private static final @NotNull String REPLAY_PREFIX = "game-";
    private static final @NotNull String WAITING_FOR_PLAYERS = "Waiting for players";

    /**
     * Finds the name of the room member a participant is; a participant without member is named by its number.
     */
    private static @NotNull String findMemberName(@NotNull List<@NotNull RoomMember> members, @NotNull LockstepPeer peer) {
        for (RoomMember member : members) {
            if (member.getPeer().getNumber() == peer.getNumber()) {
                return member.getName();
            }
        }

        return peer.toString();
    }

    private static @NotNull String describeTickRate(@NotNull Game game) {
        return "Tick rate: " + game.getClock().getTickRate().getMilliseconds() + " ms per tick.";
    }


    /**
     * Builds the command card hotkeys of the demo's key bindings: the key of each unit type's train or build button by its content name, and
     * the rally key.
     *
     * @param content the demo content
     * @return the created {@link CommandHotkeys} instance
     */
    private static @NotNull CommandHotkeys createHotkeys(@NotNull DemoContent content) {
        CommandHotkeys hotkeys = new CommandHotkeys();

        for (UnitType type : content.getUnitTypes()) {
            Character character = UNIT_HOTKEYS.get(type.getId().getName());

            hotkeys.setHotkey(type, character != null ? Hotkey.ofCharacter(character, 0) : null);
        }

        hotkeys.setRallyHotkey(Hotkey.of(Key.R));

        return hotkeys;
    }

    /**
     * Returns the started game of a room.
     *
     * @param room the room
     * @return the started game
     * @throws IllegalStateException if the room's game has not started
     */
    private static @NotNull NetworkGameStart<?> requireStart(@NotNull DemoLobby<?> room) {
        NetworkGameStart<?> start = room.getNetworkGame().getStart();

        if (start == null) {
            throw Exceptions.newIllegalStateException("The room's game has not started.");
        }

        return start;
    }

    /**
     * Answers the other machines of a network game between ticks.
     *
     * @param network the network game
     * @throws UncheckedIOException if the network fails
     */
    private static void pollNetwork(@NotNull NetworkGame<?> network) {
        try {
            network.poll();
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }
    }


    private final @NotNull DemoClient demo;
    private final @NotNull MainMenuScene menu;

    private final @NotNull GameSetup setup;

    private final @Nullable DemoLobby<?> room;
    private final @Nullable NetworkGame<?> network;

    private final @NotNull SceneSession sceneSession;

    private @Nullable Game game;
    private @Nullable GameRecording recording;
    private @Nullable SimulationPacer pacer;

    private @Nullable DemoGameScreen screen;
    private @Nullable DemoNotifications notifications;
    private @Nullable DemoChat chat;

    private long lastTime;
    private boolean ended;

    /**
     * Creates a {@link DemoGameScene} instance; the game starts when the scene opens.
     *
     * @param demo  the demo's shared services
     * @param menu  the main menu the game returns to
     * @param setup the game's setup, the person in the first slot
     */
    public DemoGameScene(@NotNull DemoClient demo, @NotNull MainMenuScene menu, @NotNull GameSetup setup) {
        this(demo, menu, setup, null);
    }

    /**
     * Creates a {@link DemoGameScene} instance of a room's started network game; the game's first tick runs when the scene opens. The scene
     * closes the room.
     *
     * @param demo the demo's shared services
     * @param menu the main menu the game returns to
     * @param room the room of this machine, whose network game started
     * @throws IllegalStateException if the room's game has not started
     */
    public DemoGameScene(@NotNull DemoClient demo, @NotNull MainMenuScene menu, @NotNull DemoLobby<?> room) {
        this(demo, menu, requireStart(room).getSetup(), room);
    }

    private DemoGameScene(@NotNull DemoClient demo, @NotNull MainMenuScene menu, @NotNull GameSetup setup, @Nullable DemoLobby<?> room) {
        this.demo = demo;
        this.menu = menu;

        this.setup = setup;

        this.room    = room;
        this.network = room == null ? null : room.getNetworkGame();

        this.sceneSession = new SceneSession(demo.getClient());

        this.game      = null;
        this.recording = null;
        this.pacer     = null;

        this.screen        = null;
        this.notifications = null;
        this.chat          = null;

        this.lastTime = -1;
        this.ended    = false;
    }

    /**
     * @return the demo's shared services
     */
    public @NotNull DemoClient getDemo() {
        return this.demo;
    }

    /**
     * @return the game, or {@code null} before the scene opens
     */
    public @Nullable Game getGame() {
        return this.game;
    }

    /**
     * @return the screen of the game, or {@code null} before the scene opens
     */
    public @Nullable DemoGameScreen getScreen() {
        return this.screen;
    }

    /**
     * @return the network game, or {@code null} for a local game
     */
    public @Nullable NetworkGame<?> getNetwork() {
        return this.network;
    }

    /**
     * @return the game speed: ticks per nominal tick duration of the game, {@link SimulationPacer#NORMAL_SPEED} before the scene opens
     */
    public int getSpeed() {
        SimulationPacer current = this.pacer;

        return current == null ? SimulationPacer.NORMAL_SPEED : current.getSpeed();
    }

    /**
     * Returns what the scene shows, which chooses the frame limit of the run's engine settings while it is current.
     *
     * @return {@link FrameContext#GAME}: the scene shows a running game
     */
    @Override
    public @NotNull FrameContext getFrameContext() {
        return FrameContext.GAME;
    }

    /**
     * Opens the scene: loads what it shows. Called each time a switcher switches to the scene or covers a scene with it, before its next
     * {@link #update}, also while the scene is open: the retained scene that comes back or the current scene switched to again.
     * <p>
     * Creates the game and its local session with the recording of the demo's replay format and a pacer at the speed of the options (a network
     * game brings its own), and the screen with its command card and commands, starts measuring the game in the client's profile and plays the
     * game music; the local session of an earlier open is closed.
     *
     * @param context the client's shared services
     * @throws IOException if the map's tileset cannot be read
     */
    @Override
    public void open(@NotNull SceneClient context) throws IOException {
        DemoOrders orders = this.demo.getContent().getOrders();
        DemoLobby<?> networkRoom = this.room;
        NetworkGame<?> networkGame = this.network;
        MapModel map = this.demo.getMaps().require(this.setup);
        Game created;
        Player person;
        GameSession session;
        GameRecording startedRecording;
        SimulationPacer startedPacer;

        if (networkRoom != null && networkGame != null) {
            Game startedGame = networkGame.getGame();
            GameSession startedSession = networkGame.getSession();
            SimulationPacer networkPacer = networkGame.getPacer();

            if (startedGame == null || startedSession == null || networkPacer == null) {
                throw Exceptions.newIllegalStateException("The room's game has not started.");
            }

            created          = startedGame;
            person           = networkGame.getLocalPlayer();
            session          = startedSession;
            startedRecording = networkRoom.getRecording();
            startedPacer     = networkPacer;
        } else {
            created          = this.demo.getGames().createGame(this.setup);
            person           = created.getPlayer(DemoGames.FIRST_SLOT);
            session          = SessionFactory.createLocal(this.demo.getClient().getWork(), created, this.demo.getGames().getCommands(), person);
            startedRecording = this.demo.getReplayFormat().createRecording(RecordingStart.of(created), CHECKPOINT_INTERVAL);
            startedPacer     = new SimulationPacer(created.getClock().getTickRate());

            startedPacer.setGameClock(created.getClock());
            startedPacer.setSpeed(this.demo.getOptions().getGameSpeed());

            if (startedRecording != null) {
                session.getSimulation().setRecorder(startedRecording);
            }
        }

        DemoGameScreen startedScreen = new DemoGameScreen(this.demo, session, map, person);
        List<OrderButton> buttons = List.of(
                new OrderButton(orders.getMove(), null, "Move", Hotkey.of(Key.M), true, null, UnitTag.STRUCTURE),
                new OrderButton(orders.getStop(), null, "Stop", Hotkey.of(Key.S), false, null, UnitTag.STRUCTURE),
                new OrderButton(orders.getAttack(), orders.getAttackMove(), "Attack", Hotkey.of(Key.A), true, null, UnitTag.STRUCTURE),
                new OrderButton(orders.getPatrol(), null, "Patrol", Hotkey.of(Key.P), true, null, UnitTag.STRUCTURE),
                new OrderButton(orders.getHoldPosition(), null, "Hold", Hotkey.of(Key.H), false, null, UnitTag.STRUCTURE),
                new OrderButton(orders.getGather(), null, "Gather", Hotkey.of(Key.G), true, UnitTag.WORKER, null)
        );

        StandardCommandCardSource commandCard = new StandardCommandCardSource.Builder(created, orders.getOrderCommand(), orders.getCancelCommand(),
                                                                                      DemoClient::getName)
                .setProduction(orders.getTrainCommand(), orders.getConstructCommand())
                .setRallying(orders.getRallyCommand())
                .setOrderButtons(buttons)
                .setHotkeys(createHotkeys(this.demo.getContent()))
                .setLocale(this.demo.getLocale())
                .build();
        RallyAction rally = commandCard.getRallyAction();

        if (rally == null) {
            throw Exceptions.newIllegalStateException("The demo's command card has no rally action.");
        }

        startedScreen.getScreen().setCommandCardSource(commandCard, new DemoSmartAction(created, orders, rally));
        startedScreen.getQueuePanel().setCancelAction(commandCard.getCancelAction());

        WaitingDialog waitingDialog = startedScreen.getScreen().getWaitingDialog();

        if (networkRoom != null && waitingDialog != null) {
            List<RoomMember> members = requireStart(networkRoom).getRoom().getMembers();

            waitingDialog.setPeerNames(peer -> findMemberName(members, peer));
        }

        startedPacer.setSpeedSteps(SPEEDS);

        String durations = SetTickRateCommandType.MINIMUM_MILLISECONDS + " to " + SetTickRateCommandType.MAXIMUM_MILLISECONDS;

        new SessionCommands(startedPacer, this.network == null ? startedPacer::setPaused : null, this::leave).register(startedScreen.getCommands());
        new ProfileCommands(context.getProfile()).register(startedScreen.getCommands());
        startedScreen.getCommands().register(ConsoleCommand.of("/tickrate", "[<milliseconds>]", "show or set the tick duration")
                                                           .describe("Sets how long a tick takes for every player, " + durations + " milliseconds.")
                                                           .whenEmpty("show the tick duration", arguments -> describeTickRate(created))
                                                           .otherwise("<milliseconds>", "set the tick duration", this::setTickRate)
                                                           .availability("in a game.")
                                                           .example("/tickrate " + 2 * DemoRules.TICK_MILLISECONDS));

        startedScreen.addMessage(this.demo.describe(this.setup) + ".");

        DemoChat startedChat = networkRoom == null ? null : networkRoom.createChat();

        if (startedChat != null) {
            ConsoleCommand whisperCommand = ConsoleCommand.of("/whisper", "<name> <text>", "send a chat line to one player")
                                                          .describe("Sends a chat line only to the member of the name.")
                                                          .otherwise("<name> <text>", "send the line", this::whisper)
                                                          .availability("in a network game.")
                                                          .example("/whisper host gg");

            startedScreen.setChat(line -> this.sendChat(startedChat, line));
            startedScreen.getCommands().register(whisperCommand);
        }

        this.game      = created;
        this.recording = startedRecording;
        this.pacer     = startedPacer;

        this.screen        = startedScreen;
        this.notifications = person == null ? null : new DemoNotifications(this.demo, startedScreen, person, startedScreen.getView(),
                                                                           session.getSimulation().getEffects());
        this.chat          = startedChat;

        if (this.notifications != null) {
            session.getSimulation().addTickListener(this.notifications);
        }

        if (networkRoom != null) {
            networkRoom.reportReady();
            this.sceneSession.openShared(session, startedPacer);
        } else {
            this.sceneSession.open(session, startedPacer);
        }

        this.demo.playMusic(DemoClient.GAME_MUSIC);
    }

    /**
     * Updates the scene at the supplied time.
     * <p>
     * Runs the ticks the time since the last update allows at the game speed through the pacer (a network game through its network game,
     * {@link NetworkGame#runDueTicks}, only those whose turns arrived), notifies the person, and stores the replay and shows the outcome once
     * the game is decided.
     *
     * @param time the client time in milliseconds
     */
    @Override
    public void update(long time) {
        Game current = this.requireGame();
        DemoGameScreen shown = this.requireScreen();
        long elapsed = this.lastTime < 0 ? 0 : Math.max(0, time - this.lastTime);

        this.lastTime = time;

        if (this.ended) {
            NetworkGame<?> networkGame = this.network;

            // A network game keeps answering the other machine until this machine's departure is complete.
            if (networkGame != null && !networkGame.isDepartureComplete()) {
                pollNetwork(networkGame);
            }

            return;
        }

        GameSession playing = this.requireSession();
        NetworkGame<?> networkGame = this.network;
        BooleanSupplier tick = () -> !current.getOutcome().isGameOver() && this.runTick(playing);

        if (networkGame != null) {
            networkGame.runDueTicks(elapsed, tick);
        } else {
            this.requirePacer().update(elapsed, tick);
        }

        this.showChat(shown);
        shown.update(elapsed);

        // A tick-stamped game ends only once the ticks that decided it are confirmed.
        if (current.getOutcome().isGameOver() && (networkGame == null || networkGame.update()) && current.getOutcome().isGameOver()) {
            Player person = this.requireSession().getLocalPlayer();

            this.end(person != null ? person : current.getPlayer(DemoGames.FIRST_SLOT));
        }
    }

    /**
     * Draws the scene: the game screen with the game time, the game speed above normal and the pause in its status line.
     *
     * @param surface the surface
     * @throws IOException if a resource the scene draws cannot be read
     */
    @Override
    public void draw(@NotNull Canvas surface) throws IOException {
        Game current = this.requireGame();
        String time = GameTimeUtils.format(current.getClock().getGameTime(), current.getDefinition().getTickRate());
        SimulationPacer runningPacer = this.requirePacer();
        int speed = runningPacer.getSpeed();
        DemoLobby<?> networkRoom = this.room;
        String waiting = networkRoom != null && !networkRoom.isEveryoneReady() ? "  " + WAITING_FOR_PLAYERS : "";
        String status = time + (speed > SimulationPacer.NORMAL_SPEED ? "  x" + speed : "") + (runningPacer.isPaused() ? "  Paused" : "") + waiting;

        this.requireScreen().draw(surface, status);
    }

    /**
     * Handles an input event the scene's stack hands to it: the screen takes it.
     *
     * @param event the event
     * @return {@code true} if the scene used the event, {@code false} otherwise
     */
    @Override
    public boolean handleInput(@NotNull InputEvent event) {
        if (this.requireScreen().handleInput(event)) {
            return true;
        }

        if (event.getType() != InputEvent.Type.KEY_PRESSED || event.getKey() != Key.ESCAPE && event.getKey() != Key.F10 || this.ended) {
            return false;
        }

        this.openMenu();

        return true;
    }

    /**
     * Opens the game menu over the game; a local game pauses while it is open, unless it was paused already.
     */
    private void openMenu() {
        boolean pausing = this.network == null && !this.requirePacer().isPaused();
        DemoPopup menu;

        try {
            menu = DemoPopup.open(this.demo, MENU_DIALOG);
        } catch (IOException exception) {
            LOGGER.warning("GAME MENU: {0}", exception.getMessage());

            return;
        }

        menu.getController().bind(OPTIONS_ID).onActivated(button -> this.openOptions());
        menu.getController().bind(RESUME_ID).onActivated(button -> this.closeMenu(menu, pausing));
        menu.getController().bind(LEAVE_ID).onActivated(button -> {
            this.closeMenu(menu, pausing);
            this.leave();
        });

        if (pausing) {
            this.requirePacer().setPaused(true);
        }
    }

    /**
     * Closes the game menu; a local game the menu paused runs again.
     */
    private void closeMenu(@NotNull DemoPopup menu, boolean pausing) {
        menu.close();

        if (pausing) {
            this.requirePacer().setPaused(false);
        }
    }

    /**
     * Opens the options over the game menu; a changed scroll speed applies to the game's camera at once.
     */
    private void openOptions() {
        try {
            OptionsPopup.open(this.demo, () -> this.demo.getOptions().applyTo(this.requireScreen().getScrollRate()));
        } catch (IOException exception) {
            LOGGER.warning("OPTIONS: {0}", exception.getMessage());
        }
    }

    private boolean runTick(@NotNull GameSession playing) {
        DemoLobby<?> networkRoom = this.room;

        return networkRoom != null ? networkRoom.runTick() : playing.runTick();
    }

    /**
     * Shows the chat lines the other machines sent.
     */
    private void showChat(@NotNull DemoGameScreen shown) {
        DemoChat current = this.chat;

        if (current == null) {
            return;
        }

        for (String line = current.receive(); line != null; line = current.receive()) {
            shown.addMessage(line);
        }
    }

    /**
     * Sends a typed line to every other machine and shows it.
     */
    private void sendChat(@NotNull DemoChat target, @NotNull String line) {
        target.send(line);
        this.requireScreen().addMessage(target.createLocalLine(line));
    }

    /**
     * Sends a chat line of a network game to the member whose name is the first argument.
     */
    private @NotNull String whisper(@NotNull String @NotNull [] arguments) {
        DemoChat target = this.chat;

        if (target == null) {
            return "Only a network game has chat.";
        }

        if (arguments.length < 2) {
            return "Use /whisper with a name and a text.";
        }

        String text = String.join(" ", Arrays.copyOfRange(arguments, 1, arguments.length));

        if (!target.sendTo(arguments[0], text)) {
            return "No player is named " + arguments[0] + ".";
        }

        return "To " + arguments[0] + ": " + text;
    }

    /**
     * Sends the tick rate command of a tick duration in milliseconds for the person's player.
     */
    private @NotNull String setTickRate(@NotNull String @NotNull [] arguments) {
        GameSession playing = this.requireSession();
        Player person = playing.getLocalPlayer();
        CommandSink sink = playing.getCommandSink();
        SetTickRateCommandType command = this.demo.getContent().getOrders().getTickRateCommand();
        int milliseconds;

        try {
            milliseconds = arguments.length == 1 ? Integer.parseInt(arguments[0]) : 0;
        } catch (NumberFormatException exception) {
            milliseconds = 0;
        }

        if (milliseconds < SetTickRateCommandType.MINIMUM_MILLISECONDS || milliseconds > SetTickRateCommandType.MAXIMUM_MILLISECONDS) {
            return "Use /tickrate with " + SetTickRateCommandType.MINIMUM_MILLISECONDS + " to " + SetTickRateCommandType.MAXIMUM_MILLISECONDS + ".";
        }

        if (person == null || sink == null) {
            return "Only a player sets the tick rate.";
        }

        sink.submit(person, command, command.create(milliseconds));

        return "Tick rate changes to " + milliseconds + " ms per tick.";
    }

    private @NotNull String leave() {
        this.storeReplay();
        this.sceneSession.endProfile();

        this.ended = true;

        this.menu.show();

        return "Left the game.";
    }

    private void end(@NotNull Player person) {
        Game current = this.requireGame();
        PlayerOutcome outcome = current.getOutcome().getOutcome(person);
        Faction faction = this.requireScreen().getView().getPlayerView(person).getFaction();
        String replay = this.storeReplay();

        this.sceneSession.endProfile();

        this.ended = true;

        this.demo.getClient().getScenes().replace(new OutcomeScene(this.demo, this.menu, outcome, faction, this.demo.describe(this.setup),
                                                                   current.getClock().getGameTime(), replay));
    }

    /**
     * Stores the replay recorded so far in the replay folder of the mod storage, named with the file name extension of the demo's replay format
     * ({@link ModRun#writeReplay}).
     *
     * @return the replay's file name, or an empty text if it cannot be stored
     */
    private @NotNull String storeReplay() {
        GameRecording current = this.recording;

        if (current == null || this.ended) {
            return "";
        }

        String baseName = REPLAY_PREFIX + this.setup.getSeed();

        try {
            return this.demo.getClient().getRun().writeReplay(current, baseName);
        } catch (IOException exception) {
            LOGGER.warning("REPLAY NOT STORED: {0} ({1})", baseName, exception.getMessage());

            return "";
        }
    }

    private @NotNull Game requireGame() {
        Game current = this.game;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The game scene is not open.");
        }

        return current;
    }

    private @NotNull GameSession requireSession() {
        GameSession current = this.sceneSession.getSession();

        if (current == null) {
            throw Exceptions.newIllegalStateException("The game scene is not open.");
        }

        return current;
    }

    private @NotNull SimulationPacer requirePacer() {
        SimulationPacer current = this.pacer;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The game scene is not open.");
        }

        return current;
    }

    private @NotNull DemoGameScreen requireScreen() {
        DemoGameScreen current = this.screen;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The game scene is not open.");
        }

        return current;
    }

    /**
     * Closes the scene: releases what it holds. A switcher closes a scene it opened when the scene is left or the switcher closes, and the
     * retained scene ({@link SceneSwitcher#setRetainedScene}) only when the switcher closes, also if it never opened it. It closes no other
     * scene it never opened, such as a requested scene it never switched to or a scene that failed to open.
     * <p>
     * Releases the screen's pictures and a network game, which this machine leaves; it answers the other machine until the departure is
     * complete ({@link NetworkGame#finish()}) before it closes the room, which closes the game's session. The session of a local game is
     * closed ({@link GameSession#close()}).
     */
    @Override
    public void close() {
        DemoGameScreen shown = this.screen;
        DemoLobby<?> networkRoom = this.room;

        this.screen = null;

        this.sceneSession.endProfile();

        if (networkRoom != null) {
            networkRoom.getNetworkGame().finish();
            networkRoom.close();
        }

        if (shown != null) {
            IgnoreException.execute(
                    shown::close
            );
        }

        this.sceneSession.close();
    }
}
