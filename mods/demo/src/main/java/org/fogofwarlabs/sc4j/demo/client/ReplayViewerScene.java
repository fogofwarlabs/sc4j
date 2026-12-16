package org.fogofwarlabs.sc4j.demo.client;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.demo.game.DemoGames;
import org.fogofwarlabs.sc4j.engine.app.ClientScene;
import org.fogofwarlabs.sc4j.engine.app.FrameContext;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.app.scene.SceneSession;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommand;
import org.fogofwarlabs.sc4j.engine.client.game.SessionCommands;
import org.fogofwarlabs.sc4j.engine.client.hud.ReplayPanel;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.scene.SceneSwitcher;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.file.GameFileFormat;
import org.fogofwarlabs.sc4j.engine.file.GameFileSummary;
import org.fogofwarlabs.sc4j.engine.file.GamePlayback;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameTimeUtils;
import org.fogofwarlabs.sc4j.engine.game.PlayerSlot;
import org.fogofwarlabs.sc4j.engine.game.TickRate;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.fogofwarlabs.sc4j.engine.session.SessionFactory;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Plays a replay back on the {@link DemoGameScreen} through the replay format of the run that recognizes it ({@link GameFileFormat#find},
 * {@link GameFileFormat#readPlayback}): the replay's game in a replay session without local player (every unit shown), driven by the engine
 * {@link ReplayPlayer} of the playback ({@link GamePlayback#createPlayer}). The player is paced at the game's current tick rate, pausable and
 * seekable, and keeps a state snapshot every {@value #SNAPSHOT_INTERVAL} ticks for seeks back. The playback is measured in the client's
 * profile ({@link SceneSession}) until the scene closes.
 * <p>
 * The console's queue region holds the engine {@link ReplayPanel}: the game time reached and the replay's end time, the speed, a bar to seek
 * and buttons to pause, change the speed and follow the next player. The top bar shows the followed player's resources and supply, named by
 * its faction. The status line names the checkpoints the playback missed.
 * <p>
 * Slash commands, besides the camera commands: the engine session commands ({@link SessionCommands}: {@code /speed}, {@code /pause},
 * {@code /resume}, {@code /leave}) and {@code /seek} (a game time); {@code /help} lists them all.
 */
public final class ReplayViewerScene implements ClientScene, ReplayPanel.Viewer {
    /**
     * The ticks between two state snapshots of the playback.
     */
    public static final int SNAPSHOT_INTERVAL = 1000;

    /**
     * The width of the replay panel's region in the console in logical units.
     */
    public static final float REPLAY_PANEL_WIDTH = 420;

    private static final @NotNull String STATUS = "Replay";

    private final @NotNull DemoClient demo;
    private final @NotNull MainMenuScene menu;

    private final @NotNull Path file;

    private final @NotNull SceneSession sceneSession;

    private @Nullable ReplayPlayer player;
    private @Nullable DemoGameScreen screen;

    private final @NotNull List<@NotNull Player> players;
    private int viewedPlayer;

    private long lastTime;

    /**
     * Creates a {@link ReplayViewerScene} instance; it reads the replay when it opens.
     *
     * @param demo the demo's shared services
     * @param menu the main menu the viewer returns to
     * @param file the replay file
     */
    public ReplayViewerScene(@NotNull DemoClient demo, @NotNull MainMenuScene menu, @NotNull Path file) {
        this.demo = demo;
        this.menu = menu;

        this.file = file;

        this.sceneSession = new SceneSession(demo.getClient());

        this.player = null;
        this.screen = null;

        this.players      = new ArrayList<>();
        this.viewedPlayer = 0;

        this.lastTime = -1;
    }

    /**
     * @return the player of the replay
     * @throws IllegalStateException if the scene is not open
     */
    public @NotNull ReplayPlayer getPlayer() {
        ReplayPlayer current = this.player;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The replay viewer is not open.");
        }

        return current;
    }

    /**
     * @return the shown name of the player the viewer follows: its faction's name
     */
    @Override
    public @NotNull String getViewedPlayerName() {
        if (this.players.isEmpty()) {
            return "";
        }

        Faction faction = this.requireScreen().getView().getPlayerView(this.players.get(this.viewedPlayer)).getFaction();

        return faction != null ? DemoClient.getName(faction) : this.players.get(this.viewedPlayer).toString();
    }

    /**
     * @return the screen of the playback, or {@code null} before the scene opens
     */
    public @Nullable DemoGameScreen getScreen() {
        return this.screen;
    }

    /**
     * Returns what the scene shows, which chooses the frame limit of the run's engine settings while it is current.
     *
     * @return {@link FrameContext#GAME}: the scene shows a replay
     */
    @Override
    public @NotNull FrameContext getFrameContext() {
        return FrameContext.GAME;
    }

    /**
     * Opens the scene: loads what it shows. Called each time a switcher switches to the scene or covers a scene with it, before its next
     * {@link #update}, also while the scene is open: the retained scene that comes back or the current scene switched to again.
     * <p>
     * Reads the replay through the replay format that recognizes it, creates its player at the replay's start of a new game in a replay
     * session, paced at the game's current tick rate, the screen with the playback commands, and plays the game music; the session and the
     * player of an earlier open are closed.
     *
     * @param context the client's shared services
     * @throws IOException if the replay or its tileset cannot be read, no replay format plays it, the demo lacks its map or its start does not restore
     */
    @Override
    public void open(@NotNull SceneClient context) throws IOException {
        GamePlayback read = this.readPlayback(context);
        ReplayPlayer playing;
        MapModel map;

        try {
            map     = this.demo.getMaps().require(read.getSetup());
            playing = read.createPlayer(this.demo.getGames()::createGame, SNAPSHOT_INTERVAL);
        } catch (IllegalArgumentException exception) {
            throw Exceptions.newIOException(exception, "The replay {0} is of a map the demo does not have.", this.file);
        }

        Game created = playing.getSimulation().getGame();
        GameSession session = SessionFactory.createReplay(this.demo.getClient().getWork(), playing, this.demo.getGames().getCommands());
        DemoGameScreen shown = new DemoGameScreen(this.demo, session, map, created.getPlayer(DemoGames.FIRST_SLOT));

        playing.getPacer().setGameClock(created.getClock());

        ReplayPlayer previousPlayer = this.player;

        this.player = playing;
        this.screen = shown;

        this.sceneSession.open(session, playing.getPacer());

        if (previousPlayer != null) {
            previousPlayer.close();
        }

        this.players.clear();

        for (PlayerSlot slot : GameFileSummary.findPlayingSlots(read.getSetup().getPlayers())) {
            this.players.add(created.getPlayer(slot.getSlotIndex()));
        }

        this.viewedPlayer = 0;

        this.showViewedPlayer();

        shown.getScreen().setThemes(this.demo.getSkin().createHudThemes(REPLAY_PANEL_WIDTH));
        shown.getScreen().getHud().setReplayControls(new ReplayPanel(playing, this, this.demo.getFont(), shown.getScreen().getTexts()));
        this.registerCommands(shown);
        shown.addMessage("Replay of " + this.demo.describe(read.getSetup()) + ".");
        this.demo.playMusic(DemoClient.GAME_MUSIC);
    }

    /**
     * Updates the scene at the supplied time.
     * <p>
     * Plays the ticks the time since the last update allows at the playback speed through the replay player.
     *
     * @param time the client time in milliseconds
     */
    @Override
    public void update(long time) {
        long elapsed = this.lastTime < 0 ? 0 : Math.max(0, time - this.lastTime);

        this.lastTime = time;

        this.getPlayer().update(elapsed);
        this.requireScreen().update(elapsed);
    }

    /**
     * Draws the scene.
     *
     * @param surface the surface
     * @throws IOException if a resource the scene draws cannot be read
     */
    @Override
    public void draw(@NotNull Canvas surface) throws IOException {
        int mismatches = this.getPlayer().getMismatchCount();
        String status = mismatches > 0 ? STATUS + "  " + mismatches + " checkpoints missed" : STATUS;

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
        return this.requireScreen().handleInput(event);
    }

    /**
     * Follows the next player.
     * <p>
     * Follows the next player who played; the top bar shows its resources and supply.
     */
    @Override
    public void viewNextPlayer() {
        if (this.players.isEmpty()) {
            return;
        }

        this.viewedPlayer = (this.viewedPlayer + 1) % this.players.size();

        this.showViewedPlayer();
    }

    /**
     * Seeks the playback to a tick, at once ({@link ReplayPlayer#seek}) or over the next updates ({@link ReplayPlayer#requestSeek}), and
     * reports a failed seek.
     * <p>
     * Seeks over the next updates, as the replay panel's bar asks; a failed seek is reported in the console.
     *
     * @param tick the tick, within the replay
     */
    @Override
    public void seek(int tick) {
        try {
            this.getPlayer().requestSeek(tick);
        } catch (IOException | IllegalStateException exception) {
            this.requireScreen().addMessage("The seek failed: " + exception.getMessage());
        }
    }

    private void showViewedPlayer() {
        if (this.players.isEmpty()) {
            return;
        }

        this.requireScreen().getScreen().setViewedPlayer(this.players.get(this.viewedPlayer), this.getViewedPlayerName());
    }

    private void registerCommands(@NotNull DemoGameScreen target) {
        new SessionCommands(this.getPlayer().getPacer(), this.getPlayer()::setPaused, this::leave).register(target.getCommands());

        target.getCommands().register(ConsoleCommand.of("/seek", "<time>", "jump to a game time of the replay")
                                                    .describe("Plays forward to the game time over the next frames, or goes back to it from " +
                                                              "the nearest earlier snapshot of the playback. The time is minutes and seconds, " +
                                                              "or seconds.")
                                                    .otherwise("<time>", "jump to the game time", this::answerSeek)
                                                    .availability("in the replay viewer.")
                                                    .example("/seek 2:30"));
    }

    private @NotNull String answerSeek(@NotNull String @NotNull [] arguments) {
        ReplayPlayer playing = this.getPlayer();
        TickRate tickRate = playing.getSimulation().getGame().getDefinition().getTickRate();
        int target = arguments.length == 1 ? GameTimeUtils.parse(arguments[0], tickRate) : -1;

        if (target < 0) {
            return "Use /seek with a game time, for example /seek 2:30.";
        }

        try {
            playing.requestSeek(target);
        } catch (IOException exception) {
            return "The seek failed: " + exception.getMessage();
        }

        String endTime = GameTimeUtils.format(playing.getEndTick(), tickRate);

        if (playing.isSeeking()) {
            return "Seeking to " + GameTimeUtils.format(playing.getSeekTarget(), tickRate) + " of " + endTime + ".";
        }

        return "At " + GameTimeUtils.format(playing.getTick(), tickRate) + " of " + endTime + ".";
    }

    private @NotNull String leave() {
        this.menu.show();

        return "Left the replay.";
    }

    /**
     * Reads the replay for playback through the replay format of the run that recognizes its contents.
     */
    private @NotNull GamePlayback readPlayback(@NotNull SceneClient context) throws IOException {
        byte[] contents = Files.readAllBytes(this.file);
        GameFileFormat<?> format = GameFileFormat.find(context.getRun().getReplayFormats(), contents);
        GamePlayback playback = format != null ? format.readPlayback(contents) : null;

        if (playback == null) {
            throw Exceptions.newIOException("The demo has no replay format that plays {0}.", this.file);
        }

        return playback;
    }

    private @NotNull DemoGameScreen requireScreen() {
        DemoGameScreen current = this.screen;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The replay viewer is not open.");
        }

        return current;
    }

    /**
     * Closes the scene: releases what it holds. A switcher closes a scene it opened when the scene is left or the switcher closes, and the
     * retained scene ({@link SceneSwitcher#setRetainedScene}) only when the switcher closes, also if it never opened it. It closes no other
     * scene it never opened, such as a requested scene it never switched to or a scene that failed to open.
     * <p>
     * Releases the screen's pictures, ends the profile's session and closes the replay's session ({@link SceneSession#close()}) and its player
     * ({@link ReplayPlayer#close()}).
     */
    @Override
    public void close() {
        DemoGameScreen shown = this.screen;
        ReplayPlayer playing = this.player;

        this.screen = null;

        if (shown != null) {
            IgnoreException.execute(
                    shown::close
            );
        }

        this.sceneSession.close();

        if (playing != null) {
            playing.close();
        }
    }
}
