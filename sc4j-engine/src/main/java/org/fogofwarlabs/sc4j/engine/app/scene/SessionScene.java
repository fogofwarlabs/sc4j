package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.app.AppText;
import org.fogofwarlabs.sc4j.engine.app.ClientScene;
import org.fogofwarlabs.sc4j.engine.app.FrameContext;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.camera.Camera;
import org.fogofwarlabs.sc4j.engine.client.console.Console;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommandRegistry;
import org.fogofwarlabs.sc4j.engine.client.console.ProfileCommands;
import org.fogofwarlabs.sc4j.engine.client.game.GameScreen;
import org.fogofwarlabs.sc4j.engine.client.game.SessionCommands;
import org.fogofwarlabs.sc4j.engine.client.hud.MessageDisplay;
import org.fogofwarlabs.sc4j.engine.client.hud.MessagePanel;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.view.StandardGameView;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.profile.PacerProfile;
import org.fogofwarlabs.sc4j.engine.profile.SessionProfileSource;
import org.fogofwarlabs.sc4j.engine.profile.TimelineProfileSource;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.SimulationPacer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;

/**
 * Shows a session on the engine {@link GameScreen}, the common part of the default game and replay scenes: the screen in the look's world
 * ({@link ClientLook#createWorld}) with the console of messages and typed lines and a status line at the top right in the HUD's message display
 * ({@link MessagePanel}), the screen's and the session's slash commands ({@link SessionCommands}), the elapsed time of each update and the game menu
 * (Escape or F10) with resume and leave. A line starting with {@code /} runs a command, any other line shows as a message.
 * <p>
 * The scene owns the session it shows and measures it in the client's profile ({@link SceneClient#getProfile()}) through a {@link SceneSession}:
 * the first screen starts a session of the profile, the pacer's ticks run through a {@link PacerProfile} under the update section, a network
 * session adds a {@link SessionProfileSource} and a session with a timeline a {@link TimelineProfileSource}, and {@code /perf} shows the last
 * report ({@link ProfileCommands}). A replaced screen closes the session it showed unless it shows the same one. Leaving or closing the scene
 * ends the profile's session; closing it also closes the session.
 */
public abstract class SessionScene implements ClientScene {
    /**
     * The time a message shows fully, in milliseconds.
     */
    public static final long MESSAGE_SHOWN_MILLISECONDS = 10000;
    /**
     * The time a message then fades out over, in milliseconds.
     */
    public static final long MESSAGE_FADE_MILLISECONDS = 2000;

    private static final int PAGE_LINES = 8;
    private static final int MESSAGE_LINES = 8;

    private static final float HALF = 2;

    private final @NotNull StandardClient standard;

    private final @NotNull SceneSession sceneSession;

    private @Nullable GameScreen screen;
    private @Nullable GameWorld world;
    private @Nullable Console console;
    private @Nullable UiLayer menu;

    private long lastTime;
    private boolean centered;
    private boolean left;

    /**
     * Creates a {@link SessionScene} instance; the screen opens with the scene.
     *
     * @param standard the shared services of the default scenes
     */
    protected SessionScene(@NotNull StandardClient standard) {
        this.standard = standard;

        this.sceneSession = new SceneSession(standard.getClient());

        this.screen  = null;
        this.world   = null;
        this.console = null;
        this.menu    = null;

        this.lastTime = -1;
        this.centered = false;
        this.left     = false;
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
        GameSession current = this.sceneSession.getSession();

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
     * Opens the screen of a session: the view, the look's world and command card, the console and the commands. The scene owns the session
     * and measures it ({@link SceneSession#open}); the session it showed before, if another one, is closed.
     *
     * @param session the session
     * @param pacer   the pacer of the session's ticks
     * @param pause   pauses the session, or {@code null} for a session this machine does not pace alone
     */
    protected final void openScreen(@NotNull GameSession session, @NotNull SimulationPacer pacer, SessionCommands.@Nullable Pause pause) {
        StandardClient services = this.standard;
        SceneClient client = services.getClient();
        ClientLook look = services.getLook();
        Game game = session.getGame();
        GameView view = new StandardGameView.Builder(game).setLocalPlayer(session.getLocalPlayer()).build();
        GameWorld shownWorld = look.createWorld(client.getCanvas(), view);
        GameScreen shown = new GameScreen.Builder(session, view, client.getCanvas(), client.getLayers(), look.getFont(), shownWorld.getProjection(),
                                                  look.getNames(), client.getRun().getContext().getLocale())
                .setTerrainColors(shownWorld.getTerrainColors())
                .setTerrainLayer(shownWorld.getTerrainLayer())
                .setUnitLayer(shownWorld.getUnitLayer())
                .build();
        ConsoleCommandRegistry commands = new ConsoleCommandRegistry(PAGE_LINES);
        Console shownConsole = new Console(commands, this::addMessage, MESSAGE_LINES);

        this.screen  = shown;
        this.world   = shownWorld;
        this.console = shownConsole;

        shownConsole.setLineTimes(MESSAGE_SHOWN_MILLISECONDS, MESSAGE_FADE_MILLISECONDS);
        shown.getHud().setMessageDisplay(new MessagePanel(shownConsole, look.getFont()));
        shown.getPlacement().setGhost(shownWorld.findGhost());

        shown.registerCommands(commands);
        new SessionCommands(pacer, pause, this::leave).register(commands);
        new ProfileCommands(client.getProfile()).register(commands);
        this.registerCommands(commands);

        this.sceneSession.open(session, pacer);
    }

    /**
     * Replaces the open screen by one over the session's game, such as the new game of a replay restarted for a seek back: closes the screen
     * and the world, opens them again ({@link #openScreen}), which closes the session shown before, and keeps the camera's place and zoom.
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

        this.closeScreen();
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
     * Registers the scene's own slash commands. The default registers none.
     *
     * @param commands the registry of the screen's commands
     */
    protected void registerCommands(@NotNull ConsoleCommandRegistry commands) {
    }

    /**
     * Shows a message line over the game, the oldest line making room.
     *
     * @param message the message
     */
    public void addMessage(@NotNull String message) {
        Console current = this.console;

        if (current != null) {
            current.addLine(message);
        }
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
     * Updates the scene at the supplied time: runs the session for the time since the last update ({@link #updateSession}) and updates the
     * screen, whose message display moves the console's lines on.
     *
     * @param time the client time in milliseconds
     */
    @Override
    public final void update(long time) {
        long elapsed = this.lastTime < 0 ? 0 : Math.max(0, time - this.lastTime);

        this.lastTime = time;

        if (this.left) {
            return;
        }

        this.updateSession(elapsed);

        GameScreen current = this.screen;

        if (current != null && !this.left) {
            current.update(elapsed);
        }
    }

    /**
     * Runs the session for the time since the last update.
     *
     * @param elapsedMilliseconds the time since the last update in milliseconds
     */
    protected abstract void updateSession(long elapsedMilliseconds);

    /**
     * @return the status line at the top right: the game time and the speed or the playback state
     */
    protected abstract @NotNull String describeStatus();

    /**
     * Draws the scene: the screen with the messages and the status line in its message display.
     *
     * @param surface the surface
     * @throws IOException if a resource the screen draws cannot be read
     */
    @Override
    public void draw(@NotNull Canvas surface) throws IOException {
        GameScreen current = this.getScreen();
        int width = surface.getWidth();
        int height = surface.getHeight();
        MessageDisplay messages = current.getHud().getMessageDisplay();

        if (!this.centered) {
            this.centered = true;

            current.getCamera().setScreenSize(width, height);
            current.getCamera().centerOn(current.getView().getMapWidth() / HALF, current.getView().getMapHeight() / HALF);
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

        if (shownConsole != null && shownConsole.isOpen()) {
            return shownConsole.handleInput(event) || event.getType() == InputEvent.Type.KEY_RELEASED && current.handleInput(event);
        }

        if (shownConsole != null && pressed && (event.getKey() == Key.ENTER || event.getKey() == Key.KEYPAD_ENTER)) {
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
        Console shownConsole = this.console;

        return shownConsole != null && shownConsole.isOpen();
    }

    /**
     * Opens the game menu over the session: resume closes it, leave leaves the session. The press the screen's HUD holds ends as a cancel; the
     * menu takes its release.
     */
    private void openMenu() {
        StandardClient services = this.standard;
        UiLayer shown = MenuLayerUtils.create("game-menu", services.getLook().getTheme(), true, services.getTexts().get(AppText.GAME_MENU_TITLE),
                                              List.of(), List.of(services.getTexts().get(AppText.GAME_MENU_RESUME),
                                                                 services.getTexts().get(AppText.GAME_MENU_LEAVE)));

        shown.getController().bind(MenuLayerUtils.FIRST_BUTTON_ID).onActivated(button -> this.closeMenu());
        shown.getController().bind(MenuLayerUtils.FIRST_BUTTON_ID + 1).onActivated(button -> {
            this.closeMenu();
            this.leave();
        });

        this.menu = shown;

        this.onMenuOpened(true);
        this.getScreen().getHud().cancelPress();
        services.openPopup(shown);
    }

    private void closeMenu() {
        UiLayer shown = this.menu;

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
     * Leaves the session and shows the main menu; {@link #onLeft} runs first, once.
     *
     * @return the reply line of {@code /leave}
     */
    public final @NotNull String leave() {
        if (!this.left) {
            this.left = true;

            this.sceneSession.endProfile();
            this.onLeft();
            this.standard.showMenu();
        }

        return this.standard.getTexts().get(AppText.GAME_MENU_LEAVE) + ".";
    }

    /**
     * Ends the session without showing the main menu, for a scene that shows what comes next itself.
     */
    protected final void end() {
        if (!this.left) {
            this.left = true;

            this.sceneSession.endProfile();
            this.onLeft();
        }
    }

    /**
     * Called once when the session is left or ended, for example to store the replay. The default does nothing.
     */
    protected void onLeft() {
    }

    /**
     * Closes the scene: releases what it holds. A switcher closes a scene it opened when the scene is left or the switcher closes, and the
     * retained scene ({@link org.fogofwarlabs.sc4j.engine.client.scene.SceneSwitcher#setRetainedScene}) only when the switcher closes,
     * also if it never opened it. It closes no other scene it never opened, such as a requested scene it never switched to or a scene that
     * failed to open.
     * <p>
     * Ends the profile's session, then releases the game menu, the screen and the world, then closes the session
     * ({@link SceneSession#close()}).
     */
    @Override
    public void close() {
        this.sceneSession.endProfile();
        this.closeMenu();
        this.closeScreen();
        this.sceneSession.close();
    }

    private void closeScreen() {
        GameScreen shown = this.screen;
        GameWorld shownWorld = this.world;

        this.screen = null;
        this.world  = null;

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
