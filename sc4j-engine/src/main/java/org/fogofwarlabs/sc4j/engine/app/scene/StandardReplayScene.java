package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.engine.app.AppText;
import org.fogofwarlabs.sc4j.engine.app.AppTexts;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.camera.CameraFollow;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommandRegistry;
import org.fogofwarlabs.sc4j.engine.client.game.GameScreen;
import org.fogofwarlabs.sc4j.engine.client.game.ReplayCommands;
import org.fogofwarlabs.sc4j.engine.client.hud.ReplayPanel;
import org.fogofwarlabs.sc4j.engine.client.scene.LoadingService;
import org.fogofwarlabs.sc4j.engine.client.scene.LoadingTask;
import org.fogofwarlabs.sc4j.engine.client.scene.SceneSwitcher;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.file.GameFileLibrary;
import org.fogofwarlabs.sc4j.engine.file.GamePlayback;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.PlayerSlot;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.fogofwarlabs.sc4j.engine.session.ReplayStart;
import org.fogofwarlabs.sc4j.engine.session.SessionFactory;
import org.fogofwarlabs.sc4j.engine.simulation.TickEffects;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;

/**
 * Plays a replay back: the engine default replay scene. The replay's game runs in a replay session without local player, driven by the
 * {@link ReplayPlayer} the replay creates ({@link GamePlayback#createPlayer}), which keeps a state snapshot every {@value #SNAPSHOT_INTERVAL}
 * ticks for the seeks back, or restarts a game that cannot snapshot: the scene then shows the new game from the next update on. The playback
 * runs at the replayed game's current tick rate times its speed. A seek runs over the next updates ({@link ReplayPlayer#requestSeek}) while the
 * scene keeps drawing its frames. The HUD holds the engine {@link ReplayPanel} as its replay controls; the status line shows the count of state
 * hash checkpoints that did not match, if any. The view starts with every unit shown; the replay panel's player button steps through the
 * playing players, whose sight the view then shows ({@link GameView#setViewedPlayer}), and back to every unit. A followed player shows by the
 * name of its faction ({@link StandardClient#getPlayerName}), and the camera starts on the first playing player's first resource depot. The new
 * game of a restarted playback shows the sight of the same player's slot. Slash commands: the session commands and the replay commands
 * ({@link ReplayCommands}: {@code /seek}, {@code /view} and {@code /follow}, whose {@link CameraFollow} moves the camera at each update).
 * <p>
 * A loading scene that prepares the scene ({@link #prepare}) reads the replay and creates its player while it shows; a scene opened without one
 * does it when it opens.
 */
public class StandardReplayScene extends SessionScene implements ReplayPanel.Viewer, ReplayPlayer.Listener {
    /**
     * The ticks between two state snapshots of the playback.
     */
    public static final int SNAPSHOT_INTERVAL = 1000;

    private final @NotNull LocalFile file;

    private @Nullable SceneLoadingTask preparation;
    private @Nullable GamePlayback preparedPlayback;
    private @Nullable ReplayPlayer preparedPlayer;

    private @Nullable ReplayPlayer player;
    private @Nullable ReplayCommands replayCommands;
    private @Nullable CameraFollow follow;
    private boolean restarted;

    /**
     * Creates a {@link StandardReplayScene} instance; it reads the replay when it is prepared or opens.
     *
     * @param standard the shared services of the default scenes
     * @param file     the replay file, in a replay format of the run that plays games back
     */
    public StandardReplayScene(@NotNull StandardClient standard, @NotNull LocalFile file) {
        super(standard);

        this.file = file;

        this.preparation      = null;
        this.preparedPlayback = null;
        this.preparedPlayer   = null;

        this.player         = null;
        this.replayCommands = null;
        this.follow         = null;
        this.restarted      = false;
    }

    /**
     * @return the player of the replay
     * @throws IllegalStateException if the scene is not open
     */
    public @NotNull ReplayPlayer getPlayer() {
        ReplayPlayer current = this.player;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The replay scene is not open.");
        }

        return current;
    }

    /**
     * @return the name of the followed player's faction ({@link StandardClient#getPlayerName}), or {@link AppText#REPLAY_EVERYONE} for every unit
     */
    @Override
    public @NotNull String getViewedPlayerName() {
        StandardClient standard = this.getStandard();
        Player viewed = this.getScreen().getView().findViewedPlayer();
        PlayerSlot slot = viewed != null ? this.getSession().getGame().findSlot(viewed) : null;

        return slot == null ? standard.getTexts().get(AppText.REPLAY_EVERYONE) : standard.getPlayerName(slot);
    }


    /**
     * Prepares what the scene shows before a loading scene switches to it or while one covers it ({@link SceneSwitcher#cover}): queues the
     * {@link LoadingTask}s of what the scene still has to load, which the loading scene advances every frame and hands over to the scene once they
     * finished. The scene's next {@link #open} uses what its tasks loaded, and loads it itself when the scene was not prepared. A covered scene
     * stays open and uses it from its next {@link #update}; it is prepared again each time its tasks finished until it queues none. A
     * {@link SceneSwitcher} does not call it. The default queues none.
     * <p>
     * Queues one task that reads the replay and then creates its player at the replay's start of a new game, for the next open, or
     * none once the scene has its player.
     *
     * @param loading the loading service of the loading scene
     */
    @Override
    public void prepare(@NotNull LoadingService loading) {
        if (this.player != null) {
            return;
        }

        SceneLoadingTask created = new SceneLoadingTask(this.getStandard().getTexts().get(AppText.LOADING_REPLAY), () -> {
            this.preparedPlayback = this.readPlayback();

            return true;
        }, () -> {
            GamePlayback read = this.preparedPlayback;

            if (read != null) {
                this.preparedPlayer = this.createPlayer(read);
            }

            return true;
        });

        this.closePreparedPlayer();

        this.preparation = created;

        loading.enqueue(created);
    }

    /**
     * Opens the scene and loads what it shows. A switcher calls it before the next {@link #update} each time it switches to the scene or covers a
     * scene with it, also when the scene is already open.
     * <p>
     * Takes the replay's player the preparation created ({@link #prepare}), or reads the replay and creates its player at the replay's start of
     * a new game when the scene was not prepared, and shows it in a replay session with the screen and the replay panel; the player of an
     * earlier open is closed.
     *
     * @param context the client's shared services
     * @throws IOException if the replay cannot be read, the mod has no map of it or its start does not restore
     */
    @Override
    public void open(@NotNull SceneClient context) throws IOException {
        StandardClient standard = this.getStandard();
        SceneLoadingTask task = this.preparation;
        GamePlayback read = this.preparedPlayback;
        ReplayPlayer playing = this.preparedPlayer;

        this.preparation      = null;
        this.preparedPlayback = null;
        this.preparedPlayer   = null;

        if (task != null) {
            task.throwFailure();
        }

        if (read == null || playing == null) {
            read    = this.readPlayback();
            playing = this.createPlayer(read);
        }

        ReplayPlayer previous = this.player;

        this.player = playing;

        if (previous != null) {
            previous.close();
        }

        playing.addListener(this);
        this.showGame(playing, false);
        this.addMessage(standard.getTexts().format(AppText.REPLAY_OF, standard.describe(read.getSetup())));
    }

    /**
     * Called when a seek back restarted the playback on a new game at the replay's start ({@link ReplayStart.Factory}), before the seek runs the
     * new game's ticks; {@link ReplayPlayer#getSimulation()} returns the new game's simulation. The new journal presents as the previous one did
     * ({@link TickEffects#isPresenting}); effects queued in it until every listener returns are dropped. The player then closes the previous
     * start ({@link ReplayStart#close()}).
     * <p>
     * The scene shows the new game from its next update on.
     *
     * @param restartedPlayer the player
     * @param previousGame    the game the playback ran before
     */
    @Override
    public void onRestarted(@NotNull ReplayPlayer restartedPlayer, @NotNull Game previousGame) {
        this.restarted = true;
    }

    /**
     * Shows the playback's game: the players the viewer follows, the pacing at the game's speed, the screen of its replay session with the replay
     * panel and the players' names; a shown game's screen is replaced, keeping the camera and the slot of the followed player, and its session is
     * closed.
     *
     * @param playing   the replay's player
     * @param replacing {@code true} to replace the screen of a shown game, {@code false} to open the first screen
     */
    private void showGame(@NotNull ReplayPlayer playing, boolean replacing) {
        StandardClient standard = this.getStandard();
        Game game = playing.getSimulation().getGame();
        GameSession session = SessionFactory.createReplay(standard.getClient().getWork(), playing, standard.getGames().getCommands());
        Player viewedBefore = replacing ? this.getScreen().getView().findViewedPlayer() : null;
        PlayerSlot viewedSlot = viewedBefore != null ? this.getSession().getGame().findSlot(viewedBefore) : null;

        playing.getPacer().setGameClock(game.getClock());

        if (replacing) {
            this.replaceScreen(session, playing.getPacer(), playing::setPaused);
        } else {
            this.openScreen(session, playing.getPacer(), playing::setPaused);
        }

        GameScreen shown = this.getScreen();

        shown.getHud().setReplayControls(new ReplayPanel(playing, this, standard.getLook().getFont(), shown.getHud().getTexts()));
        shown.setPlayerNames(viewed -> {
            PlayerSlot slot = game.findSlot(viewed);

            return slot != null ? standard.getPlayerName(slot) : "";
        });

        if (viewedSlot != null) {
            shown.getView().setViewedPlayer(game.getPlayer(viewedSlot.getSlotIndex()));
        }
    }

    /**
     * Creates the player of a read replay at the replay's start of a new game.
     *
     * @param read the read replay
     * @return the created {@link ReplayPlayer} instance
     * @throws IOException if the mod has no map of the replay or its start does not restore
     */
    private @NotNull ReplayPlayer createPlayer(@NotNull GamePlayback read) throws IOException {
        try {
            return read.createPlayer(this.getStandard().getGames(), SNAPSHOT_INTERVAL);
        } catch (IllegalArgumentException exception) {
            throw Exceptions.newIOException(exception, "The replay {0} is of a map the mod does not have.", this.file);
        }
    }

    /**
     * Reads the replay for playback through the replay format of the run that recognizes its contents ({@link GameFileLibrary#readPlayback}).
     *
     * @return the read playback
     * @throws IOException if the replay cannot be read or no replay format of the run plays it
     */
    private @NotNull GamePlayback readPlayback() throws IOException {
        return this.getStandard().getClient().getRun().getReplays().readPlayback(this.file);
    }

    /**
     * Registers the scene's own slash commands for each screen the scene opens: the replay commands ({@link ReplayCommands}) over the screen's view,
     * selection and a new {@link CameraFollow} of its camera; the replay panel's player button steps through their players.
     *
     * @param commands the registry of the screen's commands
     */
    @Override
    protected void registerCommands(@NotNull ConsoleCommandRegistry commands) {
        GameScreen shown = this.getScreen();
        CameraFollow created = new CameraFollow(shown.getCamera(), shown.getView());
        ReplayCommands shownCommands = new ReplayCommands(this.getPlayer(), shown.getView(), shown.getSelection(), created);

        this.replayCommands = shownCommands;
        this.follow         = created;

        shownCommands.register(commands);
    }

    /**
     * Runs the session for the time since the last update: shows the new game of a restarted playback, shows the playback's pause and a running
     * seek as a jump in the screen's frame time ({@link GameScreen#setPaused}, {@link GameScreen#reportTimeJump}), then runs the ticks of the
     * seek or plays the ticks the time allows at the playback speed, then centers the camera on the followed unit ({@link CameraFollow#update}).
     *
     * @param elapsedMillis the time since the last update in milliseconds
     */
    @Override
    protected void updateSession(long elapsedMillis) {
        ReplayPlayer playing = this.getPlayer();

        if (this.restarted) {
            this.restarted = false;

            this.showGame(playing, true);
        }

        GameScreen shown = this.getScreen();

        shown.setPaused(playing.isPaused());

        if (playing.isSeeking()) {
            shown.reportTimeJump();
        }

        playing.update(elapsedMillis);

        CameraFollow following = this.follow;

        if (following != null) {
            following.update();
        }
    }

    /**
     * @return the status line at the top right: the game time and the speed or the playback state
     */
    @Override
    protected @NotNull String describeStatus() {
        ReplayPlayer current = this.player;
        AppTexts texts = this.getStandard().getTexts();
        int mismatches = current == null ? 0 : current.getMismatchCount();

        return mismatches > 0 ? texts.format(AppText.REPLAY_MISSED, mismatches) : texts.get(AppText.REPLAY_STATUS);
    }

    /**
     * Returns the player whose start the camera shows on the first frame.
     *
     * @return the player of the first playing slot, or {@code null} for a replay without playing slots
     * @throws IllegalStateException if the scene is not open
     */
    @Override
    protected @Nullable Player findStartPlayer() {
        List<Player> players = ReplayCommands.findViewablePlayers(this.getSession().getGame());

        return players.isEmpty() ? null : players.getFirst();
    }

    /**
     * Follows the next playing player, or every unit after the last one ({@link ReplayCommands#viewNextPlayer}).
     */
    @Override
    public void viewNextPlayer() {
        ReplayCommands shownCommands = this.replayCommands;

        if (shownCommands != null) {
            shownCommands.viewNextPlayer();
        }
    }

    /**
     * Seeks the playback to a tick and reports a failed seek.
     * <p>
     * The seek runs over the next updates ({@link ReplayPlayer#requestSeek}).
     *
     * @param tick the tick, within the replay
     */
    @Override
    public void seek(int tick) {
        try {
            this.getPlayer().requestSeek(tick);
        } catch (IOException | IllegalStateException | UnsupportedOperationException exception) {
            this.addMessage(exception.getMessage() == null ? exception.toString() : exception.getMessage());
        }
    }

    /**
     * Closes the scene and releases what it holds. A switcher closes a scene it opened when the scene is left or the switcher closes, and the
     * retained scene only when the switcher closes, also if it never opened it. It closes no other scene it never opened.
     * <p>
     * Ends the profile's session, then releases the game menu with its options, the screen and the world, then closes the session of the shown game
     * ({@link GameSession#close()}) and the replay's player ({@link ReplayPlayer#close()}), and a player the preparation created that no open
     * took.
     */
    @Override
    public void close() {
        super.close();

        ReplayPlayer current = this.player;

        if (current != null) {
            current.close();
        }

        this.closePreparedPlayer();
    }

    /**
     * Closes the player the preparation created that no open took, if any.
     */
    private void closePreparedPlayer() {
        ReplayPlayer prepared = this.preparedPlayer;

        this.preparedPlayback = null;
        this.preparedPlayer   = null;

        if (prepared != null) {
            prepared.close();
        }
    }
}
