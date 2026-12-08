package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.app.AppText;
import org.fogofwarlabs.sc4j.engine.app.AppTexts;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.game.GameScreen;
import org.fogofwarlabs.sc4j.engine.client.hud.SelectionDisplay;
import org.fogofwarlabs.sc4j.engine.file.GameRecording;
import org.fogofwarlabs.sc4j.engine.file.RecordingStart;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.SessionFactory;
import org.fogofwarlabs.sc4j.engine.session.SimulationPacer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Plays a local game of the person at this machine against the computer players of the setup: the engine default game scene. The game runs its ticks
 * through a {@link SimulationPacer} at the game's current tick rate ({@link SimulationPacer#setGameClock}) times the speed, records its replay
 * ({@link StandardClient#createRecording}) and stores it when the game ends or is left. The game menu pauses the game while it is open;
 * {@code /speed}, {@code /pause}, {@code /resume} and {@code /leave} are the session commands. When the game is decided the outcome shows as a
 * message and the scene returns to the main menu on the next leave.
 */
public final class StandardGameScene extends SessionScene {
    private static int findPersonSlot(@NotNull GameSetup setup) {
        for (PlayerSlot slot : setup.getPlayers()) {
            if (slot.getControllerKind() == ControllerKind.HUMAN) {
                return slot.getSlotIndex();
            }
        }

        throw Exceptions.newIllegalArgumentException("The setup has no slot of a person.");
    }


    private final @NotNull GameSetup setup;
    private final @NotNull SimulationPacer pacer;

    private @Nullable Game game;
    private @Nullable GameSession session;
    private @Nullable GameRecording recording;

    private boolean pausedByMenu;
    private boolean decided;

    /**
     * Creates a {@link StandardGameScene} instance; the game starts when the scene opens.
     *
     * @param standard the shared services of the default scenes
     * @param setup    the game's setup, the person in its first human slot
     */
    public StandardGameScene(@NotNull StandardClient standard, @NotNull GameSetup setup) {
        super(standard);

        this.setup = setup;
        this.pacer = new SimulationPacer(standard.getClient().getRun().getGameDefinition().getTickRate());

        this.game      = null;
        this.session   = null;
        this.recording = null;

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
    public @Nullable Game getGame() {
        return this.game;
    }


    /**
     * Opens the scene: loads what it shows. Called each time a switcher switches to the scene or covers a scene with it, before its next
     * {@link #update}, also while the scene is open: the retained scene that comes back or the current scene switched to again.
     * <p>
     * Creates the game and its local session with the replay recorder, and the screen with the look's command card.
     *
     * @param context the client's shared services
     */
    @Override
    public void open(@NotNull SceneClient context) {
        StandardClient standard = this.getStandard();
        Game created = standard.getGames().createGame(this.setup);
        Player person = created.getPlayer(findPersonSlot(this.setup));
        GameSession started = SessionFactory.createLocal(created, standard.getGames().getCommands(), person);
        GameRecording startedRecording = standard.createRecording(RecordingStart.of(created));

        if (startedRecording != null) {
            started.getSimulation().setRecorder(startedRecording);
        }

        this.game      = created;
        this.session   = started;
        this.recording = startedRecording;

        this.pacer.setGameClock(created.getClock());
        this.openScreen(started, this.pacer, this.pacer::setPaused);

        GameScreen screen = this.getScreen();
        CommandCardSetup card = standard.getLook().createCommandCard(created, standard.getGames(), context.getRun().getContext().getLocale());
        SelectionDisplay selected = screen.getHud().getSelectionDisplay();

        if (card != null) {
            screen.setCommandCardSource(card.getSource(), card.getDefaultAction());

            if (card.getOrderTexts() != null && selected != null) {
                selected.setOrderTexts(card.getOrderTexts());
            }
        }

        this.addMessage(this.setup.getMap().getName());
    }

    /**
     * Runs the session for the time since the last update.
     * <p>
     * Runs the ticks the time allows at the game speed; once the game is decided, shows the person's outcome and stores the replay.
     *
     * @param elapsedMilliseconds the time since the last update in milliseconds
     */
    @Override
    protected void updateSession(long elapsedMilliseconds) {
        Game current = this.requireGame();
        GameSession playing = this.requireSession();

        if (this.decided) {
            return;
        }

        this.pacer.update(elapsedMilliseconds, () -> !current.getOutcome().isGameOver() && playing.runTick());

        if (!current.getOutcome().isGameOver()) {
            return;
        }

        Player person = playing.getLocalPlayer();
        PlayerOutcome outcome = person == null ? null : current.getOutcome().getOutcome(person);
        AppTexts texts = this.getStandard().getTexts();
        AppText title = outcome == PlayerOutcome.VICTORY ? AppText.OUTCOME_VICTORY
                                                         : outcome == PlayerOutcome.DRAW ? AppText.OUTCOME_DRAW
                                                                                         : AppText.OUTCOME_DEFEAT;

        this.decided = true;

        this.addMessage(texts.get(title));
        this.storeReplay();
    }

    /**
     * @return the status line at the top right: the game time and the speed or the playback state
     */
    @Override
    protected @NotNull String describeStatus() {
        Game current = this.requireGame();
        AppTexts texts = this.getStandard().getTexts();
        String time = GameTimeUtils.format(current.getClock().getGameTime(), current.getDefinition().getTickRate());
        int speed = this.pacer.getSpeed();
        String status = speed > SimulationPacer.NORMAL_SPEED ? time + "  " + texts.format(AppText.STATUS_SPEED, speed) : time;

        return this.pacer.isPaused() ? status + "  " + texts.get(AppText.STATUS_PAUSED) : status;
    }

    /**
     * Called when the game menu opens or closes: the game pauses while it is open, unless it was paused already.
     *
     * @param open {@code true} when the menu opened, {@code false} when it closed
     */
    @Override
    protected void onMenuOpened(boolean open) {
        if (open) {
            this.pausedByMenu = !this.pacer.isPaused();
        }

        if (this.pausedByMenu) {
            this.pacer.setPaused(open);
        }
    }

    /**
     * Called once when the session is left or ended: stores the replay.
     */
    @Override
    protected void onLeft() {
        this.storeReplay();
    }

    private void storeReplay() {
        GameRecording current = this.recording;

        if (current == null) {
            return;
        }

        this.recording = null;

        this.getStandard().storeReplay(current, this.setup.getSeed());
    }

    private @NotNull Game requireGame() {
        Game current = this.game;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The game scene is not open.");
        }

        return current;
    }

    private @NotNull GameSession requireSession() {
        GameSession current = this.session;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The game scene is not open.");
        }

        return current;
    }
}
