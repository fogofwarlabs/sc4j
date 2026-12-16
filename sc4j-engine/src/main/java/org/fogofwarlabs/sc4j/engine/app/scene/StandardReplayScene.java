package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.app.AppText;
import org.fogofwarlabs.sc4j.engine.app.AppTexts;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommand;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommandRegistry;
import org.fogofwarlabs.sc4j.engine.client.game.GameScreen;
import org.fogofwarlabs.sc4j.engine.client.hud.ReplayPanel;
import org.fogofwarlabs.sc4j.engine.file.GameFileFormat;
import org.fogofwarlabs.sc4j.engine.file.GameFileSummary;
import org.fogofwarlabs.sc4j.engine.file.GamePlayback;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameTimeUtils;
import org.fogofwarlabs.sc4j.engine.game.PlayerSlot;
import org.fogofwarlabs.sc4j.engine.game.TickRate;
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
 * Plays a replay back: the engine default replay scene. The replay's game runs in a replay session without local player (every unit shown),
 * driven by the {@link ReplayPlayer} the replay creates ({@link GamePlayback#createPlayer}), which keeps a state snapshot every
 * {@value #SNAPSHOT_INTERVAL} ticks for the seeks back, or restarts a game that cannot snapshot: the scene then shows the new game from the next
 * update on. The playback runs at the replayed game's current tick rate times its speed. A seek runs over the next updates
 * ({@link ReplayPlayer#requestSeek}) while the scene keeps drawing its frames. The console's queue region holds the engine
 * {@link ReplayPanel}; the status line names the checkpoints the playback missed. Slash commands: the session commands and {@code /seek} (a game
 * time).
 */
public final class StandardReplayScene extends SessionScene implements ReplayPanel.Viewer, ReplayPlayer.Listener {
    /**
     * The ticks between two state snapshots of the playback.
     */
    public static final int SNAPSHOT_INTERVAL = 1000;

    private final @NotNull Path file;
    private final @NotNull List<@NotNull Player> players;

    private @Nullable ReplayPlayer player;
    private boolean restarted;

    private int viewedPlayer;

    /**
     * Creates a {@link StandardReplayScene} instance; it reads the replay when it opens.
     *
     * @param standard the shared services of the default scenes
     * @param file     the replay file, in a replay format of the run that plays games back
     */
    public StandardReplayScene(@NotNull StandardClient standard, @NotNull Path file) {
        super(standard);

        this.file    = file;
        this.players = new ArrayList<>();

        this.player    = null;
        this.restarted = false;

        this.viewedPlayer = 0;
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
     * @return the shown name of the player the viewer follows
     */
    @Override
    public @NotNull String getViewedPlayerName() {
        return this.players.isEmpty() ? "" : this.players.get(this.viewedPlayer).toString();
    }


    /**
     * Opens the scene: loads what it shows. Called each time a switcher switches to the scene or covers a scene with it, before its next
     * {@link #update}, also while the scene is open: the retained scene that comes back or the current scene switched to again.
     * <p>
     * Reads the replay, creates its player at the replay's start of a new game in a replay session, and the screen with the replay panel; the
     * player of an earlier open is closed.
     *
     * @param context the client's shared services
     * @throws IOException if the replay cannot be read, the mod has no map of it or its start does not restore
     */
    @Override
    public void open(@NotNull SceneClient context) throws IOException {
        StandardClient standard = this.getStandard();
        GamePlayback read = this.readPlayback(context);
        ReplayPlayer playing;

        try {
            playing = read.createPlayer(standard.getGames(), SNAPSHOT_INTERVAL);
        } catch (IllegalArgumentException exception) {
            throw Exceptions.newIOException(exception, "The replay {0} is of a map the mod does not have.", this.file);
        }

        ReplayPlayer previous = this.player;

        this.player = playing;

        if (previous != null) {
            previous.close();
        }

        playing.addListener(this);
        this.showGame(playing, false);
        this.addMessage(standard.getTexts().format(AppText.REPLAY_OF, read.getSetup().getMap().getName()));
    }

    /**
     * Called when a seek back restarted the playback on a new game at the replay's start, before the seek runs the new game's ticks: the scene
     * shows the new game from its next update on.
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
     * panel, and the followed player; a shown game's screen is replaced, keeping the camera, and its session is closed.
     *
     * @param playing   the replay's player
     * @param replacing {@code true} to replace the screen of a shown game, {@code false} to open the first screen
     */
    private void showGame(@NotNull ReplayPlayer playing, boolean replacing) {
        StandardClient standard = this.getStandard();
        Game game = playing.getSimulation().getGame();
        GameSession session = SessionFactory.createReplay(standard.getClient().getWork(), playing, standard.getGames().getCommands());

        this.players.clear();

        for (PlayerSlot slot : GameFileSummary.findPlayingSlots(game.getSetup().getPlayers())) {
            this.players.add(game.getPlayer(slot.getSlotIndex()));
        }

        playing.getPacer().setGameClock(game.getClock());

        if (replacing) {
            this.replaceScreen(session, playing.getPacer(), playing::setPaused);
        } else {
            this.openScreen(session, playing.getPacer(), playing::setPaused);
        }

        GameScreen shown = this.getScreen();

        shown.getHud().setReplayControls(new ReplayPanel(playing, this, standard.getLook().getFont(), shown.getHud().getTexts()));
        this.showViewedPlayer();
    }

    /**
     * Reads the replay for playback through the replay format of the run that recognizes its contents.
     *
     * @param context the client the scene runs on
     * @return the read playback
     * @throws IOException if the replay cannot be read or no replay format of the run plays it
     */
    private @NotNull GamePlayback readPlayback(@NotNull SceneClient context) throws IOException {
        byte[] contents = Files.readAllBytes(this.file);
        GameFileFormat<?> format = GameFileFormat.find(context.getRun().getReplayFormats(), contents);
        GamePlayback playback = format != null ? format.readPlayback(contents) : null;

        if (playback == null) {
            throw Exceptions.newIOException("The mod has no replay format that plays {0}.", this.file);
        }

        return playback;
    }

    /**
     * Registers the scene's own slash commands: {@code /seek}.
     *
     * @param commands the registry of the screen's commands
     */
    @Override
    protected void registerCommands(@NotNull ConsoleCommandRegistry commands) {
        commands.register(ConsoleCommand.of("/seek", "<time>", "jump to a game time of the replay")
                                        .describe("Plays forward to the game time over the next frames, or goes back to it from the nearest " +
                                                  "earlier snapshot of the playback, or from the start of the replay for a game without " +
                                                  "snapshots. The time is minutes and seconds, or seconds.")
                                        .otherwise("<time>", "jump to the game time", this::answerSeek)
                                        .availability("in a replay.")
                                        .example("/seek 2:30"));
    }

    /**
     * Runs the session for the time since the last update: shows the new game of a restarted playback, then runs the ticks of a running seek or
     * plays the ticks the time allows at the playback speed.
     *
     * @param elapsedMilliseconds the time since the last update in milliseconds
     */
    @Override
    protected void updateSession(long elapsedMilliseconds) {
        ReplayPlayer playing = this.getPlayer();

        if (this.restarted) {
            this.restarted = false;

            this.showGame(playing, true);
        }

        playing.update(elapsedMilliseconds);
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
     * Follows the next player.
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

    private void showViewedPlayer() {
        if (!this.players.isEmpty()) {
            this.getScreen().setViewedPlayer(this.players.get(this.viewedPlayer), this.getViewedPlayerName());
        }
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
        } catch (IOException | UnsupportedOperationException exception) {
            return "The seek failed: " + exception.getMessage();
        }

        String endTime = GameTimeUtils.format(playing.getEndTick(), tickRate);

        if (playing.isSeeking()) {
            return "Seeking to " + GameTimeUtils.format(playing.getSeekTarget(), tickRate) + " / " + endTime;
        }

        return GameTimeUtils.format(playing.getTick(), tickRate) + " / " + endTime;
    }

    /**
     * Closes the scene: releases what it holds. A switcher closes a scene it opened when the scene is left or the switcher closes, and the
     * retained scene ({@link org.fogofwarlabs.sc4j.engine.client.scene.SceneSwitcher#setRetainedScene}) only when the switcher closes,
     * also if it never opened it. It closes no other scene it never opened, such as a requested scene it never switched to or a scene that
     * failed to open.
     * <p>
     * Ends the profile's session, then releases the game menu, the screen and the world, then closes the session of the shown game
     * ({@link GameSession#close()}) and the replay's player ({@link ReplayPlayer#close()}).
     */
    @Override
    public void close() {
        super.close();

        ReplayPlayer current = this.player;

        if (current != null) {
            current.close();
        }
    }
}
