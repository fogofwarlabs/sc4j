package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.engine.app.AppText;
import org.fogofwarlabs.sc4j.engine.app.AppTexts;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.game.GameScreen;
import org.fogofwarlabs.sc4j.engine.client.scene.LoadingService;
import org.fogofwarlabs.sc4j.engine.client.scene.LoadingTask;
import org.fogofwarlabs.sc4j.engine.client.scene.SceneSwitcher;
import org.fogofwarlabs.sc4j.engine.file.GameFileLibrary;
import org.fogofwarlabs.sc4j.engine.file.GameFileStart;
import org.fogofwarlabs.sc4j.engine.file.GameRecording;
import org.fogofwarlabs.sc4j.engine.file.SavedGame;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.GameTimeUtils;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.SessionFactory;
import org.fogofwarlabs.sc4j.engine.session.SimulationPacer;
import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Plays a local game on the session scene, new from a setup or loaded from a saved game ({@link GameFileLibrary#readSave}): the common part of the
 * engine default game scene ({@link StandardGameScene}) and of a mod's own local game scenes. The subclass creates the game's session
 * ({@link #createSession}), for example with or without a local player, and shows what follows the decided game ({@link #onDecided}).
 * <p>
 * A loading scene that prepares the scene ({@link #prepare}) creates or loads the game while it shows; a scene opened without one creates or
 * loads the game when it opens.
 * <p>
 * The game runs its ticks through a {@link SimulationPacer} at the game's current tick rate ({@link SimulationPacer#setGameClock}) times the
 * speed, which starts at the game speed of the run's engine settings ({@link EngineSettings#GAME_SPEED}). It records its replay
 * ({@link StandardClient#createRecording}) with the local person as the session's member ({@link StandardClient#getMemberName()}), an observer
 * in a session without local player, and the current time, and stores it once, when the game is decided or left. The game menu pauses the
 * game while it is open; {@code /speed}, {@code /pause}, {@code /resume} and {@code /leave} are the session commands. Once the game is
 * decided it runs no more ticks.
 */
public abstract class LocalGameScene extends SessionScene {
    /**
     * Creates the game the scene plays when it opens.
     */
    @FunctionalInterface
    private interface GameStart {
        /**
         * Creates the game, ready for its next tick.
         *
         * @param context the client the scene runs on
         * @return the created {@link Game} instance
         * @throws IOException if the game cannot be loaded
         */
        @NotNull Game createGame(@NotNull SceneClient context) throws IOException;
    }

    private static @NotNull Game loadGame(@NotNull StandardClient standard, @NotNull SceneClient context, @NotNull LocalFile file) throws IOException {
        SavedGame saved = context.getRun().getSaves().readSave(file);

        try {
            return saved.createGame(standard.getGames());
        } catch (IllegalArgumentException exception) {
            throw Exceptions.newIOException(exception, "The saved game {0} does not fit the games of the mod.", file);
        }
    }


    private final @NotNull GameStart start;
    private final @NotNull SimulationPacer pacer;

    private @Nullable SceneLoadingTask preparation;
    private @Nullable Game preparedGame;
    private @Nullable Game game;

    private boolean pausedByMenu;
    private boolean decided;

    /**
     * Creates a {@link LocalGameScene} instance; the game is created when the scene is prepared or opens.
     *
     * @param standard the shared services of the scenes
     * @param setup    the game's setup
     */
    protected LocalGameScene(@NotNull StandardClient standard, @NotNull GameSetup setup) {
        this(standard, context -> standard.getGames().createGame(setup));
    }

    /**
     * Creates a {@link LocalGameScene} instance that goes on with a saved game; it loads the saved game when it is prepared or opens.
     *
     * @param standard the shared services of the scenes
     * @param saveFile the file of the saved game, in a save format of the run
     */
    protected LocalGameScene(@NotNull StandardClient standard, @NotNull LocalFile saveFile) {
        this(standard, context -> loadGame(standard, context, saveFile));
    }

    private LocalGameScene(@NotNull StandardClient standard, @NotNull GameStart start) {
        super(standard);

        this.start = start;
        this.pacer = new SimulationPacer(standard.getClient().getRun().getGameDefinition().getTickRate());

        this.preparation  = null;
        this.preparedGame = null;
        this.game         = null;

        this.pausedByMenu = false;
        this.decided      = false;
    }

    /**
     * @return the pacer of the game's ticks
     */
    public @NotNull SimulationPacer getPacer() {
        return this.pacer;
    }

    /**
     * @return the game, or {@code null} before the scene opens
     */
    public @Nullable Game findGame() {
        return this.game;
    }

    /**
     * @return {@code true} once the game is decided, {@code false} otherwise
     */
    public boolean isDecided() {
        return this.decided;
    }


    /**
     * Prepares what the scene shows before a loading scene switches to it or while one covers it ({@link SceneSwitcher#cover}): queues the
     * {@link LoadingTask}s of what the scene still has to load, which the loading scene advances every frame and hands over to the scene once they
     * finished. The scene's next {@link #open} uses what its tasks loaded, and loads it itself when the scene was not prepared. A covered scene
     * stays open and uses it from its next {@link #update}; it is prepared again each time its tasks finished until it queues none. A
     * {@link SceneSwitcher} does not call it. The default queues none.
     * <p>
     * Queues one task that creates the game, or loads the saved game ({@link GameFileLibrary#readSave}), for the next open, or none once the scene
     * has its game.
     *
     * @param loading the loading service of the loading scene
     */
    @Override
    public void prepare(@NotNull LoadingService loading) {
        if (this.game != null) {
            return;
        }

        SceneClient client = this.getStandard().getClient();
        SceneLoadingTask created = new SceneLoadingTask(this.getStandard().getTexts().get(AppText.LOADING_GAME), () -> {
            this.preparedGame = this.start.createGame(client);

            return true;
        });

        this.preparation  = created;
        this.preparedGame = null;

        loading.enqueue(created);
    }

    /**
     * Opens the scene and loads what it shows. A switcher calls it before the next {@link #update} each time it switches to the scene or covers a
     * scene with it, also when the scene is already open.
     * <p>
     * Takes the game the preparation created ({@link #prepare}), or creates the game or loads the saved game ({@link GameFileLibrary#readSave}) when
     * the scene was not prepared, and creates its session ({@link #createSession}) with the replay recorder, sets the game speed of the run's engine
     * settings, opens the screen and shows the game's description ({@link StandardClient#describe}) as a message. The session and the game of an
     * earlier open are closed.
     *
     * @param context the client's shared services
     * @throws IOException if the saved game cannot be read, does not fit the games of the mod or its state does not restore
     */
    @Override
    public void open(@NotNull SceneClient context) throws IOException {
        StandardClient standard = this.getStandard();
        Game previous = this.game;
        Game created = this.takeGame(context);
        GameSession started;

        try {
            started = this.createSession(context, created);
        } catch (RuntimeException exception) {
            created.close();

            throw exception;
        }

        this.game = created;

        GameFileStart recordingStart = new GameFileStart.Builder(created).addMember(standard.getMemberName(), started.findLocalPlayer())
                                                                         .setRecordingMillis(System.currentTimeMillis())
                                                                         .build();
        GameRecording startedRecording = standard.createRecording(recordingStart);

        if (startedRecording != null) {
            started.getSimulation().setRecorder(startedRecording);
        }

        this.setRecording(startedRecording);
        this.pacer.setGameClock(created.getClock());
        this.pacer.setSpeed(context.getRun().getContext().getSettings().get(EngineSettings.GAME_SPEED));
        this.openScreen(started, this.pacer, this.pacer::setPaused);
        this.addMessage(standard.describe(created.getSetup()));

        if (previous != null) {
            previous.close();
        }
    }

    /**
     * Takes the game the preparation created, or creates the game when the scene was not prepared; a failed preparation throws its failure.
     */
    private @NotNull Game takeGame(@NotNull SceneClient context) throws IOException {
        SceneLoadingTask task = this.preparation;
        Game prepared = this.preparedGame;

        this.preparation  = null;
        this.preparedGame = null;

        if (task != null) {
            task.throwFailure();
        }

        return prepared != null ? prepared : this.start.createGame(context);
    }

    /**
     * Creates the local session of the game the scene opens ({@link SessionFactory}), for example with the player of the person at this
     * machine.
     *
     * @param context the client's shared services
     * @param game    the created or loaded game, ready for its next tick
     * @return the created {@link GameSession} instance, owned by the scene
     */
    protected abstract @NotNull GameSession createSession(@NotNull SceneClient context, @NotNull Game game);

    /**
     * Runs the session for the time since the last update.
     * <p>
     * Shows the pacer's pause in the screen's frame time ({@link GameScreen#setPaused}) and runs the ticks the time allows at the game speed;
     * once the game is decided, stores the replay and calls {@link #onDecided} once.
     *
     * @param elapsedMillis the time since the last update in milliseconds
     */
    @Override
    protected final void updateSession(long elapsedMillis) {
        Game current = this.requireGame();
        GameSession playing = this.getSession();

        this.getScreen().setPaused(this.pacer.isPaused());

        if (this.decided) {
            return;
        }

        this.pacer.update(elapsedMillis, () -> !current.getOutcome().isGameOver() && playing.runTick());

        if (!current.getOutcome().isGameOver()) {
            return;
        }

        this.decided = true;

        this.onDecided(current, this.storeReplay());
    }

    /**
     * Called once when the game is decided, after its replay is stored, for example to show the outcome.
     *
     * @param game   the decided game
     * @param replay the stored replay's file name, or an empty text if none was stored
     */
    protected abstract void onDecided(@NotNull Game game, @NotNull String replay);

    /**
     * @return the status line at the top right: the game time, the speed other than the normal speed and the pause
     */
    @Override
    protected @NotNull String describeStatus() {
        Game current = this.requireGame();
        AppTexts texts = this.getStandard().getTexts();
        String time = GameTimeUtils.format(current.getClock().getGameTime(), current.getDefinition().getTickRate());
        int speed = this.pacer.getSpeed();
        String status = speed != SimulationPacer.NORMAL_SPEED ? time + "  " + texts.format(AppText.STATUS_SPEED, speed) : time;

        return this.pacer.isPaused() ? status + "  " + texts.get(AppText.STATUS_PAUSED) : status;
    }

    /**
     * Called when the game menu opens or closes: the game pauses while it is open, unless it was paused already.
     *
     * @param open {@code true} when the menu opened, {@code false} when it closed
     */
    @Override
    protected final void onMenuOpened(boolean open) {
        if (open) {
            this.pausedByMenu = !this.pacer.isPaused();
        }

        if (this.pausedByMenu) {
            this.pacer.setPaused(open);
        }
    }

    /**
     * Returns the game; it exists once the scene opened.
     *
     * @return the game
     * @throws IllegalStateException if the scene is not open
     */
    protected final @NotNull Game requireGame() {
        Game current = this.game;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The local game scene is not open.");
        }

        return current;
    }

    /**
     * Closes the scene's session, then its game ({@link Game#close()}) and a prepared game the scene did not open.
     */
    @Override
    public void close() {
        Game current = this.game;
        Game prepared = this.preparedGame;

        this.preparedGame = null;

        super.close();

        if (current != null) {
            current.close();
        }

        if (prepared != null) {
            prepared.close();
        }
    }
}
