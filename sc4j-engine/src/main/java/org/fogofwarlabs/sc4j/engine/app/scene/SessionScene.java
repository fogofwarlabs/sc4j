package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.app.*;
import org.fogofwarlabs.sc4j.engine.client.camera.Camera;
import org.fogofwarlabs.sc4j.engine.client.camera.ContinuousScrollRate;
import org.fogofwarlabs.sc4j.engine.client.camera.StandardCameraDriver;
import org.fogofwarlabs.sc4j.engine.client.console.Console;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommand;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommandRegistry;
import org.fogofwarlabs.sc4j.engine.client.console.ProfileCommands;
import org.fogofwarlabs.sc4j.engine.client.game.GameScreen;
import org.fogofwarlabs.sc4j.engine.client.game.SessionCommands;
import org.fogofwarlabs.sc4j.engine.client.hud.*;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.text.StyledText;
import org.fogofwarlabs.sc4j.engine.client.ui.Button;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.view.StandardGameView;
import org.fogofwarlabs.sc4j.engine.client.view.UnitView;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.PresentationEventBus;
import org.fogofwarlabs.sc4j.engine.event.StandardPresentationEventBus;
import org.fogofwarlabs.sc4j.engine.file.AutomaticReplay;
import org.fogofwarlabs.sc4j.engine.file.GameFileStart;
import org.fogofwarlabs.sc4j.engine.file.GameRecording;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.PlayerOutcome;
import org.fogofwarlabs.sc4j.engine.game.PlayerSlot;
import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.profile.PacerProfile;
import org.fogofwarlabs.sc4j.engine.profile.SessionProfileSource;
import org.fogofwarlabs.sc4j.engine.profile.TimelineProfileSource;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.SimulationEnd;
import org.fogofwarlabs.sc4j.engine.session.SimulationPacer;
import org.fogofwarlabs.sc4j.engine.visibility.SightingMemory;
import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Shows a session on the engine {@link GameScreen}, the common part of the default game and replay scenes: the screen in the look's world
 * ({@link ClientLook#createWorld}) with the console of messages and typed lines and a status line at the top right in the HUD's message display
 * ({@link MessagePanel}), the screen's and the session's slash commands ({@link SessionCommands}), the elapsed time of each update and the game menu
 * (Escape or F10) with resume, save, options ({@link StandardOptionsPopup}) and leave. A line starting with {@code /} runs a command, any other
 * line goes to {@link #onLineSubmitted}, which shows it as a message by default. Save is enabled for a local session with a local player of a
 * run with a save format: it saves the game in the mod's save folder ({@link StandardClient#storeSave}), closes the menu and shows the file
 * name as a message.
 * <p>
 * The camera starts on the first resource depot of the start player ({@link #findStartPlayer}), by default the local player, of any player for a
 * scene without start player, or else on the middle of the map. Its scroll speed follows the scroll speed of the run's engine settings
 * ({@link EngineSettings#SCROLL_SPEED}, {@link ScrollSpeedBinding}) while the screen is open, so a change in the options applies at once. The
 * HUD's feedback plays the look's sounds ({@link ClientLook#play}): a click for a HUD button, a selection sound for the units the player selects,
 * and a refusal sound with the message line of a refused action. A session with a local player notifies it of its units, of its producers that
 * start waiting and of the messages triggers send to it ({@link StandardNotifications}), and each opened screen plays the game music
 * ({@link ClientLook#playMusic}, {@link ClientMusic#GAME}). The screen follows the run's current locale ({@link ModContext#setLocale}): a change
 * sets the locale of its HUD texts ({@link GameScreen#setLocale}) and shows the command card of the new locale again ({@link #showCommandCard}).
 * <p>
 * The console and its command registry live as long as the scene: their message lines and {@code /perf} stay when the scene shows another
 * session, for example the new game of a restarted replay. The commands of each screen, of its session and of the scene ({@link #registerCommands})
 * join the registry when the screen opens and leave it when the screen closes.
 * <p>
 * The scene's presentation bus ({@link #getPresentationEvents()}) follows the simulation of the shown session: each opened screen attaches it
 * and hands it to its parts ({@link GameScreen.Builder#setPresentationEvents}), its subscriptions stay when another session is shown, and the
 * screen's effect play step delivers its events ({@link GameScreen#playEffects}).
 * <p>
 * A scene that records its game ({@link #setRecording}) stores the replay once, at the latest when the session is left or ended, and a decided
 * game can end with the {@link StandardOutcomeScene} of a player ({@link #showOutcome}).
 * <p>
 * The scene owns the session it shows, unless another owner closes it ({@link #openSharedScreen}), and measures it in the client's profile
 * ({@link SceneClient#getProfile()}) through a {@link ShownSession}: the first screen starts a session of the profile, the pacer's ticks run
 * through a {@link PacerProfile} under the update section, a network session adds a {@link SessionProfileSource} and a session with a timeline a
 * {@link TimelineProfileSource}, and {@code /perf} shows the last report ({@link ProfileCommands}). A replaced screen closes the session it
 * showed unless it shows the same one. Leaving or closing the scene ends the profile's session; closing it also closes the session it owns.
 */
public abstract class SessionScene implements ClientScene {
    /**
     * The time a message shows fully, in milliseconds.
     */
    public static final long MESSAGE_SHOWN_MILLIS = 10000;
    /**
     * The time a message then fades out over, in milliseconds.
     */
    public static final long MESSAGE_FADE_MILLIS = 2000;

    /**
     * The id of the game menu's resume button.
     */
    public static final int RESUME_ID = MenuLayerUtils.FIRST_BUTTON_ID;
    /**
     * The id of the game menu's save button.
     */
    public static final int SAVE_ID = RESUME_ID + 1;
    /**
     * The id of the game menu's options button.
     */
    public static final int OPTIONS_ID = SAVE_ID + 1;
    /**
     * The id of the game menu's leave button.
     */
    public static final int LEAVE_ID = OPTIONS_ID + 1;

    private static final int PAGE_LINES = 8;
    private static final int MESSAGE_LINES = 8;

    private static final float HALF = 2;

    /**
     * Plays the look's click, selection and refusal sounds and shows the message line of a refusal.
     */
    private static final class Feedback implements HudListener {
        private final @NotNull ClientLook look;
        private final @NotNull Console console;

        private final @NotNull GameView view;
        private final @NotNull TypeTable<UnitType> unitTypes;

        private Feedback(@NotNull ClientLook look, @NotNull Console console, @NotNull GameView view, @NotNull TypeTable<UnitType> unitTypes) {
            this.look    = look;
            this.console = console;

            this.view      = view;
            this.unitTypes = unitTypes;
        }

        /**
         * Called when a press on a HUD button runs it: a command card button or a queue slot.
         * <p>
         * Plays {@link ClientSound#CLICK}.
         */
        @Override
        public void onButtonPressed() {
            this.look.play(ClientSound.CLICK);
        }

        /**
         * Called when the player's input changed the selection and units are selected. Selection changes by the game are not reported.
         * <p>
         * Plays {@link ClientSound#SELECT_STRUCTURE} if the first unit is a building that holds no resources, {@link ClientSound#SELECT}
         * otherwise.
         *
         * @param units the selected units in selection order, a read-only view that changes with the selection
         */
        @Override
        public void onUnitsSelected(@NotNull List<@NotNull Unit> units) {
            UnitType type = this.view.getUnitView(units.getFirst()).findType();
            boolean structure = type != null && this.unitTypes.has(UnitProperties.TAGS, type, UnitTag.STRUCTURE) &&
                                !this.unitTypes.has(UnitProperties.TAGS, type, UnitTag.RESOURCE_CONTAINER);

            this.look.play(structure ? ClientSound.SELECT_STRUCTURE : ClientSound.SELECT);
        }

        /**
         * Called when an action the player runs by a button or a hotkey is refused.
         * <p>
         * Plays {@link ClientSound#REFUSAL} and shows the message.
         *
         * @param refusal the refused verdict of the game's rules
         * @param message the refusal as a short message line in the HUD's locale, for example {@code Not enough Gold.}
         */
        @Override
        public void onCommandRefused(@NotNull ActionVerdict refusal, @NotNull String message) {
            this.look.play(ClientSound.REFUSAL);
            this.console.addLine(message);
        }
    }

    /**
     * Centers a screen's camera on the first resource depot of a player, of any player for no player, or else on the middle of the map.
     *
     * @param screen the screen
     * @param player the player whose depot the camera shows, or {@code null} for the depot of any player
     */
    private static void centerOnStart(@NotNull GameScreen screen, @Nullable Player player) {
        GameView view = screen.getView();
        TypeTable<UnitType> unitTypes = screen.getSession().getGame().getContent().getTable(UnitType.KIND);

        for (Unit unit : view.getUnits()) {
            UnitView shown = view.getUnitView(unit);
            UnitType type = shown.findType();
            Player owner = shown.findOwner();

            if (type != null && owner != null && (player == null || owner == player) &&
                unitTypes.has(UnitProperties.TAGS, type, UnitTag.RESOURCE_DEPOT)) {
                screen.getCamera().centerOn(shown.getX(), shown.getY());

                return;
            }
        }

        screen.getCamera().centerOn(view.getMapWidth() / HALF, view.getMapHeight() / HALF);
    }


    private final @NotNull StandardClient standard;

    private final @NotNull ShownSession shownSession;
    private final ModContext.@NotNull LocaleListener localeListener;
    private final @NotNull StandardPresentationEventBus presentationEvents;

    private final @NotNull ConsoleCommandRegistry commands;
    private final @NotNull Console console;
    private final @NotNull List<@NotNull ConsoleCommand> screenCommands;

    private @Nullable GameScreen screen;
    private @Nullable GameWorld world;
    private @Nullable ScrollSpeedBinding scrollSpeed;
    private @Nullable StandardNotifications notifications;
    private @Nullable UiLayer menu;
    private @Nullable UiLayer options;
    private boolean cardShown;

    private @Nullable AutomaticReplay replay;

    private long lastTime;
    private boolean centered;
    private boolean left;

    /**
     * Creates a {@link SessionScene} instance with its console, whose registry holds {@code /perf}; the screen opens with the scene.
     *
     * @param standard the shared services of the default scenes
     */
    // The console calls back into the scene only on input, after construction.
    @SuppressWarnings("this-escape")
    protected SessionScene(@NotNull StandardClient standard) {
        this.standard = standard;

        this.shownSession       = new ShownSession(standard.getClient());
        this.localeListener     = this::changeLocale;
        this.presentationEvents = new StandardPresentationEventBus();

        this.commands       = new ConsoleCommandRegistry(PAGE_LINES);
        this.console        = new Console(this.commands, this::onLineSubmitted, MESSAGE_LINES, standard.getClient().getLayers().getClipboard());
        this.screenCommands = new ArrayList<>();

        this.screen        = null;
        this.world         = null;
        this.scrollSpeed   = null;
        this.notifications = null;
        this.menu          = null;
        this.options       = null;
        this.cardShown     = false;

        this.replay = null;

        this.lastTime = -1;
        this.centered = false;
        this.left     = false;

        this.console.setLineTimes(MESSAGE_SHOWN_MILLIS, MESSAGE_FADE_MILLIS);
        new ProfileCommands(standard.getClient().getProfile()).register(this.commands);
    }

    /**
     * @return the presentation bus of the scene, attached to the simulation of the shown session; its subscriptions stay when the scene shows
     *         another session
     */
    public @NotNull PresentationEventBus getPresentationEvents() {
        return this.presentationEvents;
    }

    /**
     * @return the shared services of the default scenes
     */
    public @NotNull StandardClient getStandard() {
        return this.standard;
    }

    /**
     * @return the screen of the session
     * @throws IllegalStateException if the scene is not open
     */
    public @NotNull GameScreen getScreen() {
        GameScreen current = this.screen;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The session scene is not open.");
        }

        return current;
    }

    /**
     * @return the shown session
     * @throws IllegalStateException if the scene is not open
     */
    public @NotNull GameSession getSession() {
        GameSession current = this.shownSession.findSession();

        if (current == null) {
            throw Exceptions.newIllegalStateException("The session scene is not open.");
        }

        return current;
    }

    /**
     * @return {@code true} once the session was left or ended, {@code false} otherwise
     */
    public boolean isLeft() {
        return this.left;
    }


    /**
     * Opens the screen of a session: the view, the look's world, the camera with its scroll speed binding, the scene's console, the HUD's
     * feedback, the notifications of the local player and the commands of the screen, the session and the scene, and plays the game music. The
     * screen's HUD texts are in the run's current locale and follow its changes. The screen, the world, the scroll speed binding and the
     * notifications shown before are closed. The scene owns the session and measures it ({@link ShownSession#open}); the session it showed before,
     * if another one, is closed.
     *
     * @param session the session
     * @param pacer   the pacer of the session's ticks
     * @param pause   pauses the session, or {@code null} for a session this machine does not pace alone
     */
    protected final void openScreen(@NotNull GameSession session, @NotNull SimulationPacer pacer, SessionCommands.@Nullable Pause pause) {
        this.showScreen(session, pacer, pause, true);
    }

    /**
     * Opens the screen of a session another owner closes, such as the session of a network game's room, as {@link #openScreen} does; the scene
     * only holds the session and measures it ({@link ShownSession#openShared}).
     *
     * @param session the session
     * @param pacer   the pacer of the session's ticks
     * @param pause   pauses the session, or {@code null} for a session this machine does not pace alone
     */
    protected final void openSharedScreen(@NotNull GameSession session, @NotNull SimulationPacer pacer, SessionCommands.@Nullable Pause pause) {
        this.showScreen(session, pacer, pause, false);
    }

    private void showScreen(@NotNull GameSession session, @NotNull SimulationPacer pacer, SessionCommands.@Nullable Pause pause, boolean owned) {
        this.closeScreen();

        StandardClient services = this.standard;
        SceneClient client = services.getClient();
        ClientLook look = services.getLook();
        Game game = session.getGame();
        GameView view = new StandardGameView.Builder(game).setLocalPlayer(session.findLocalPlayer()).setTeamColors(look.getTeamColors()).build();
        GameWorld shownWorld = look.createWorld(client.getCanvas(), view);
        ContinuousScrollRate scrollRate = new ContinuousScrollRate();

        this.presentationEvents.attach(session.getSimulation());

        GameScreen.Builder builder = new GameScreen.Builder(session, view, client.getCanvas(), client.getLayers(), look.getFont(),
                                                            shownWorld.getProjection(), look.getNames(), client.getRun().getContext().getLocale())
                .setPresentationEvents(this.presentationEvents)
                .setTerrainColors(shownWorld.getTerrainColors())
                .setTerrainLayer(shownWorld.getTerrainLayer())
                .setUnitLayer(shownWorld.getUnitLayer())
                .setCameraDriver(context -> new StandardCameraDriver(context.getCamera(), scrollRate,
                                                                     StandardCameraDriver.createDefaultBindings()))
                .setDamagedUnitBarsShown(shownWorld.isDamagedUnitBarsShown())
                .setSightingMemory(new SightingMemory.Builder());

        this.configureScreen(builder);

        GameScreen shown = builder.build();
        ConsoleCommandRegistry bound = new ConsoleCommandRegistry(PAGE_LINES);
        TypeTable<UnitType> unitTypes = game.getContent().getTable(UnitType.KIND);
        Player person = session.findLocalPlayer();

        StandardNotifications shownNotifications = person != null ? new StandardNotifications(services, shown, this.console, person) : null;

        this.screen        = shown;
        this.world         = shownWorld;
        this.scrollSpeed   = new ScrollSpeedBinding(client.getRun().getContext().getSettings(), EngineSettings.SCROLL_SPEED, scrollRate);
        this.notifications = shownNotifications;
        this.cardShown     = false;

        shown.getHud().setMessageDisplay(new MessagePanel(this.console, look.getFont()));
        shown.getPlacement().setGhost(shownWorld.findGhost());
        shown.addListener(new Feedback(look, this.console, view, unitTypes));

        if (shownNotifications != null) {
            shownNotifications.subscribe(this.presentationEvents);
        }

        client.getRun().getContext().addLocaleListener(this.localeListener);
        shown.registerCommands(bound);
        new SessionCommands(pacer, pause, this::leave).register(bound);
        this.registerCommands(bound);

        for (ConsoleCommand command : bound.getCommands()) {
            this.commands.register(command);
            this.screenCommands.add(command);
        }

        if (owned) {
            this.shownSession.open(session, pacer);
        } else {
            this.shownSession.openShared(session, pacer);
        }

        look.playMusic(ClientMusic.GAME);
    }

    /**
     * Replaces the open screen by one over the session's game, such as the new game of a replay restarted for a seek back: opens the screen
     * again ({@link #openScreen}), which closes the screen, the world and the session shown before, and keeps the camera's place and zoom.
     *
     * @param session the session
     * @param pacer   the pacer of the session's ticks
     * @param pause   pauses the session, or {@code null} for a session this machine does not pace alone
     * @throws IllegalStateException if the scene is not open
     */
    protected final void replaceScreen(@NotNull GameSession session, @NotNull SimulationPacer pacer, SessionCommands.@Nullable Pause pause) {
        Camera camera = this.getScreen().getCamera();
        int screenWidth = camera.getScreenWidth();
        int screenHeight = camera.getScreenHeight();
        float zoom = camera.getZoom();
        float cameraX = camera.getX();
        float cameraY = camera.getY();

        this.openScreen(session, pacer, pause);

        if (!this.centered) {
            return;
        }

        Camera replaced = this.getScreen().getCamera();

        replaced.setScreenSize(screenWidth, screenHeight);
        replaced.setZoom(zoom);
        replaced.moveTo(cameraX, cameraY);
    }

    /**
     * Configures the builder of each screen the scene opens, after the scene set the look's terrain colours, terrain and unit layers, the camera
     * driver at the scroll speed of the run's engine settings, the unit bars and the sighting memory of the structures the viewed player saw
     * ({@link GameScreen.Builder#setSightingMemory}), and before the screen is built. The default changes nothing.
     * <p>
     * A scene replaces or adds screen parts here ({@link GameScreen.Builder}); a camera driver it sets does not follow the scroll speed setting,
     * and setting no sighting memory turns the memory off.
     *
     * @param builder the builder of the screen
     */
    protected void configureScreen(GameScreen.@NotNull Builder builder) {
    }

    /**
     * Registers the scene's own slash commands for each screen the scene opens; they join the scene's registry after the commands of the screen
     * and the session, and leave it when the screen closes. The default registers none.
     *
     * @param commands the registry of the screen's commands
     */
    protected void registerCommands(@NotNull ConsoleCommandRegistry commands) {
    }

    /**
     * Called with a line submitted in the console that is no slash command. The default shows it as a message.
     *
     * @param line the line
     */
    protected void onLineSubmitted(@NotNull String line) {
        this.addMessage(line);
    }

    /**
     * Sets the look's command card of the session's game ({@link ClientLook#createCommandCard}) in the run's current locale and the engine
     * {@link ProductionQueuePanel} on the open screen, for a scene whose local player gives orders; the panel's slots cancel through the command
     * card's cancel action. A change of the run's locale shows them again.
     *
     * @throws IllegalStateException if the scene is not open
     */
    protected final void showCommandCard() {
        GameScreen shown = this.getScreen();
        ClientLook look = this.standard.getLook();
        Locale locale = this.standard.getClient().getRun().getContext().getLocale();
        CommandCardSetup card = look.createCommandCard(this.getSession().getGame(), this.standard.getGames(), locale);
        SelectionDisplay selected = shown.getHud().findSelectionDisplay();
        ProductionQueuePanel queue = new ProductionQueuePanel(shown.getView(), shown.getSelection(), shown.getIssuer(), look.getFont(),
                                                              look.getNames(), shown.getTexts());

        if (card != null) {
            shown.setCommandCardSource(card.getSource(), card.findDefaultAction());
            queue.setCancelAction(card.findCancelAction());

            if (card.findOrderTexts() != null && selected != null) {
                selected.setOrderTexts(card.findOrderTexts());
            }
        }

        shown.getHud().setQueueDisplay(queue);

        this.cardShown = true;
    }

    private void changeLocale(@NotNull Locale locale) {
        GameScreen shown = this.screen;

        if (shown == null) {
            return;
        }

        shown.setLocale(locale);

        if (this.cardShown) {
            this.showCommandCard();
        }
    }

    /**
     * Shows a message line in one colour over the game ({@link #addMessage(StyledText)}).
     *
     * @param message the message
     */
    public void addMessage(@NotNull String message) {
        this.addMessage(StyledText.of(message));
    }

    /**
     * Shows a message line whose spans show in colours of their own over the game, the oldest line making room.
     *
     * @param message the message
     */
    public void addMessage(@NotNull StyledText message) {
        this.console.addLine(message);
    }

    /**
     * Returns what the scene shows, which chooses the frame limit of the run's engine settings while it is current.
     *
     * @return {@link FrameContext#GAME}: the scene shows a running game or replay
     */
    @Override
    public @NotNull FrameContext getFrameContext() {
        return FrameContext.GAME;
    }

    /**
     * Updates the scene at the supplied time: runs the session for the time since the last update ({@link #updateSession}), updates the
     * screen, whose message display moves the console's lines on, and ends the frame of the notifications ({@link StandardNotifications#update}).
     * Once the session was left or ended, it runs {@link #updateLeftSession} only.
     *
     * @param time the client time in milliseconds
     */
    @Override
    public final void update(long time) {
        long elapsed = this.lastTime < 0 ? 0 : Math.max(0, time - this.lastTime);

        this.lastTime = time;

        if (this.left) {
            this.updateLeftSession(elapsed);

            return;
        }

        this.updateSession(elapsed);

        GameScreen current = this.screen;
        StandardNotifications currentNotifications = this.notifications;

        if (current == null || this.left) {
            return;
        }

        current.update(elapsed);

        if (currentNotifications != null) {
            currentNotifications.update();
        }
    }

    /**
     * Runs the session for the time since the last update.
     *
     * @param elapsedMillis the time since the last update in milliseconds
     */
    protected abstract void updateSession(long elapsedMillis);

    /**
     * Called at each update once the session was left or ended, until the scene closes, for example to answer the other machines of a network
     * game until this machine's departure is complete. The default does nothing.
     *
     * @param elapsedMillis the time since the last update in milliseconds
     */
    protected void updateLeftSession(long elapsedMillis) {
    }

    /**
     * @return the status line at the top right: the game time and the speed or the playback state
     */
    protected abstract @NotNull String describeStatus();

    /**
     * Returns the player whose start the camera shows on the first frame. The default returns the local player of the screen's view.
     *
     * @return the player, or {@code null} to start on the first resource depot of any player
     * @throws IllegalStateException if the scene is not open
     */
    protected @Nullable Player findStartPlayer() {
        return this.getScreen().getView().findLocalPlayer();
    }

    /**
     * Draws the scene: the screen with the messages and the status line in its message display. The first frame places the camera on the start
     * of the shown player.
     *
     * @param surface the surface
     * @throws IOException if a resource the screen draws cannot be read
     */
    @Override
    public void draw(@NotNull Canvas surface) throws IOException {
        GameScreen current = this.getScreen();
        int width = surface.getWidth();
        int height = surface.getHeight();
        MessageDisplay messages = current.getHud().findMessageDisplay();

        if (!this.centered) {
            this.centered = true;

            current.getCamera().setScreenSize(width, height);
            centerOnStart(current, this.findStartPlayer());
        }

        if (messages != null) {
            messages.setStatus(this.describeStatus());
        }

        current.drawContent(width, height);
    }

    /**
     * Handles an input event: the open console takes it, Enter opens the console, Escape or F10 that the screen does not use opens the game menu,
     * anything else goes to the screen.
     *
     * @param event the event
     * @return {@code true} if the scene used the event, {@code false} otherwise
     */
    @Override
    public boolean handleInput(@NotNull InputEvent event) {
        GameScreen current = this.getScreen();
        Console shownConsole = this.console;
        boolean pressed = event.getType() == InputEvent.Type.KEY_PRESSED;

        if (shownConsole.isOpen()) {
            return shownConsole.handleInput(event) || event.getType() == InputEvent.Type.KEY_RELEASED && current.handleInput(event);
        }

        if (pressed && (event.getKey() == Key.ENTER || event.getKey() == Key.KEYPAD_ENTER)) {
            shownConsole.open();

            return true;
        }

        if (current.handleInput(event)) {
            return true;
        }

        if (!pressed || event.getKey() != Key.ESCAPE && event.getKey() != Key.F10 || this.left) {
            return false;
        }

        this.openMenu();

        return true;
    }

    /**
     * Returns whether an edit control of the scene has the focus.
     *
     * @return {@code true} if the console is open, {@code false} otherwise
     */
    @Override
    public boolean isTakingText() {
        return this.console.isOpen();
    }

    /**
     * Opens the game menu over the session: resume closes it, save saves the game of a local session with a local player, options opens the
     * options over it, leave leaves the session. Closing the menu also closes its options. The press the screen's HUD holds ends as a cancel; the
     * menu takes its release.
     */
    private void openMenu() {
        StandardClient services = this.standard;
        AppTexts texts = services.getTexts();
        UiLayer shown = MenuLayerUtils.create("game-menu", services.getLook().getTheme(), true, texts.get(AppText.GAME_MENU_TITLE),
                                              List.of(), List.of(texts.get(AppText.GAME_MENU_RESUME), texts.get(AppText.GAME_MENU_SAVE),
                                                                 texts.get(AppText.MENU_OPTIONS), texts.get(AppText.GAME_MENU_LEAVE)));
        GameSession session = this.getSession();
        boolean savable = session.getKind() == GameSession.Kind.LOCAL && session.findLocalPlayer() != null &&
                          !services.getClient().getRun().getSaves().getFormats().isEmpty();

        shown.getController().get(SAVE_ID, Button.class).setEnabled(savable);
        shown.getController().bind(RESUME_ID).onActivated(button -> this.closeMenu());
        shown.getController().bind(SAVE_ID).onActivated(button -> this.saveGame());
        shown.getController().bind(OPTIONS_ID).onActivated(button -> this.options = StandardOptionsPopup.open(services));
        shown.getController().bind(LEAVE_ID).onActivated(button -> {
            this.closeMenu();
            this.leave();
        });

        this.menu = shown;

        this.onMenuOpened(true);
        this.getScreen().getHud().cancelPress();
        services.openPopup(shown);
    }

    private void saveGame() {
        AppTexts texts = this.standard.getTexts();
        GameSession session = this.getSession();
        LocalFile saved = this.standard.storeSave(new GameFileStart.Builder(session.getGame())
                                                          .addMember(this.standard.getMemberName(), session.findLocalPlayer())
                                                          .setRecordingMillis(System.currentTimeMillis())
                                                          .build());

        this.closeMenu();
        this.addMessage(saved == null ? texts.get(AppText.GAME_NOT_SAVED) : texts.format(AppText.GAME_SAVED, saved.getName()));
    }

    private void closeMenu() {
        UiLayer shownOptions = this.options;
        UiLayer shown = this.menu;

        this.options = null;

        if (shownOptions != null) {
            this.standard.closePopup(shownOptions);
        }

        if (shown == null) {
            return;
        }

        this.menu = null;

        this.standard.closePopup(shown);
        this.onMenuOpened(false);
    }

    /**
     * Called when the game menu opens or closes, for example to pause a local game while it is open. The default does nothing.
     *
     * @param open {@code true} when the menu opened, {@code false} when it closed
     */
    protected void onMenuOpened(boolean open) {
    }

    /**
     * Sets the recording of the shown game, whose replay the scene stores once ({@link #storeReplay()}), at the latest when the session is left or
     * ended.
     *
     * @param recording the recording, or {@code null} to store no replay
     */
    protected final void setRecording(@Nullable GameRecording recording) {
        this.replay = recording == null ? null : new AutomaticReplay(this.standard.getClient().getRun().getReplays(), recording::write);
    }

    /**
     * Stores the replay of the recording ({@link #setRecording}) in the mod's replay folder unless it was stored already.
     *
     * @return the stored replay's file name, or an empty text if none was stored
     */
    protected final @NotNull String storeReplay() {
        AutomaticReplay current = this.replay;

        if (current == null) {
            return "";
        }

        current.storeAtEnd();

        LocalFile stored = current.findStored();

        return stored == null ? "" : stored.getName();
    }

    /**
     * Ends the game of the session on the stage of the client ({@link ShownSession#end}), for an end that the engine does not detect, such as a
     * network failure. The scene keeps the session.
     *
     * @param end the end
     */
    protected final void endGame(@NotNull SimulationEnd end) {
        this.shownSession.end(end);
    }

    /**
     * Leaves the session and shows the main menu; the replay is stored ({@link #storeReplay()}) and {@link #onLeft} runs first, once.
     *
     * @return the reply line of {@code /leave}
     */
    public final @NotNull String leave() {
        if (!this.left) {
            this.left = true;

            this.shownSession.leave();
            this.storeReplay();
            this.onLeft();
            this.standard.showMenu();
        }

        return this.standard.getTexts().get(AppText.GAME_MENU_LEAVE) + ".";
    }

    /**
     * Ends the session without showing the main menu, for a scene that shows what comes next itself; the replay is stored
     * ({@link #storeReplay()}) and {@link #onLeft} runs first, once.
     */
    protected final void end() {
        if (!this.left) {
            this.left = true;

            this.shownSession.leave();
            this.storeReplay();
            this.onLeft();
        }
    }

    /**
     * Ends the session ({@link #end()}) and shows the {@link StandardOutcomeScene} of a player of the decided game, which returns to the main
     * menu.
     *
     * @param game   the decided game
     * @param slot   the slot of the player whose outcome shows
     * @param replay the stored replay's file name, or an empty text if none was stored
     */
    protected final void showOutcome(@NotNull Game game, @NotNull PlayerSlot slot, @NotNull String replay) {
        PlayerOutcome outcome = game.getOutcome().getOutcome(game.getPlayer(slot.getSlotIndex()));
        StandardOutcomeScene shown = new StandardOutcomeScene(this.standard, game.getSetup(), slot, outcome, game.getClock().getGameTime(),
                                                              game.getDefinition().getTickRate(), replay);

        this.end();
        this.standard.getClient().getScenes().replace(shown);
    }

    /**
     * Called once when the session is left or ended, after the replay is stored, for example to leave a network game. The default does nothing.
     */
    protected void onLeft() {
    }

    /**
     * Closes the scene and releases what it holds. A switcher closes a scene it opened when the scene is left or the switcher closes, and the
     * retained scene only when the switcher closes, also if it never opened it. It closes no other scene it never opened.
     * <p>
     * Leaves the game of the session ({@link ShownSession#leave()}), then releases the game menu with its options, the notifications, the scroll
     * speed binding, the screen and the world, then closes the session the scene owns ({@link ShownSession#close()}).
     */
    @Override
    public void close() {
        this.shownSession.leave();
        this.closeMenu();
        this.closeScreen();
        this.presentationEvents.detach();
        this.shownSession.close();
    }

    private void closeScreen() {
        GameScreen shown = this.screen;
        GameWorld shownWorld = this.world;
        ScrollSpeedBinding shownScrollSpeed = this.scrollSpeed;
        StandardNotifications shownNotifications = this.notifications;

        this.screen        = null;
        this.world         = null;
        this.scrollSpeed   = null;
        this.notifications = null;

        for (ConsoleCommand command : this.screenCommands) {
            this.commands.unregister(command);
        }

        this.screenCommands.clear();

        if (shownNotifications != null) {
            shownNotifications.close();
        }

        if (shown != null) {
            this.standard.getClient().getRun().getContext().removeLocaleListener(this.localeListener);
        }

        if (shownScrollSpeed != null) {
            shownScrollSpeed.close();
        }

        if (shown != null) {
            IgnoreException.execute(
                    shown::close
            );
        }

        if (shownWorld != null) {
            IgnoreException.execute(
                    shownWorld::close
            );
        }
    }
}
