package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.hud.ProductionQueuePanel;
import org.fogofwarlabs.sc4j.engine.game.ControllerKind;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.PlayerSlot;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.SessionFactory;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Plays a local game of the person at this machine against the computer players of the setup, new or loaded from a saved game
 * ({@link #StandardGameScene(StandardClient, Path)}): the engine default game scene, a {@link LocalGameScene} whose local player plays the
 * first human slot. The HUD's queue region holds the engine {@link ProductionQueuePanel}, whose slots cancel their entries. When the game is
 * decided the scene ends and the {@link StandardOutcomeScene} shows the local player's outcome.
 */
public class StandardGameScene extends LocalGameScene {
    private static @NotNull PlayerSlot findPersonSlot(@NotNull GameSetup setup) {
        for (PlayerSlot slot : setup.getPlayers()) {
            if (slot.getControllerKind() == ControllerKind.HUMAN) {
                return slot;
            }
        }

        throw Exceptions.newIllegalArgumentException("The setup has no slot of a person.");
    }


    /**
     * Creates a {@link StandardGameScene} instance; the game is created when the scene is prepared or opens.
     *
     * @param standard the shared services of the default scenes
     * @param setup    the game's setup, the local player in its first human slot
     */
    public StandardGameScene(@NotNull StandardClient standard, @NotNull GameSetup setup) {
        super(standard, setup);
    }

    /**
     * Creates a {@link StandardGameScene} instance that goes on with a saved game; it loads the saved game when it is prepared or opens.
     *
     * @param standard the shared services of the default scenes
     * @param saveFile the file of the saved game, in a save format of the run, the local player in its first human slot
     */
    public StandardGameScene(@NotNull StandardClient standard, @NotNull LocalFile saveFile) {
        super(standard, saveFile);
    }


    /**
     * Opens the scene and loads what it shows. A switcher calls it before the next {@link #update} each time it switches to the scene or covers a
     * scene with it, also when the scene is already open.
     * <p>
     * Opens the local game ({@link LocalGameScene#open}) and sets the look's command card and the production queue panel on the screen
     * ({@link #showCommandCard}); the panel's slots cancel through the command card's cancel action.
     *
     * @param context the client's shared services
     * @throws IOException if the saved game cannot be read, does not fit the games of the mod or its state does not restore
     */
    @Override
    public void open(@NotNull SceneClient context) throws IOException {
        super.open(context);

        this.showCommandCard();
    }

    /**
     * Creates the local session of the game the scene opens ({@link SessionFactory}), for example with the player of the person at this
     * machine.
     * <p>
     * Creates the session of the player of the setup's first human slot.
     *
     * @param context the client's shared services
     * @param game    the created or loaded game, ready for its next tick
     * @return the created {@link GameSession} instance, owned by the scene
     */
    @Override
    protected @NotNull GameSession createSession(@NotNull SceneClient context, @NotNull Game game) {
        Player person = game.getPlayer(findPersonSlot(game.getSetup()).getSlotIndex());

        return SessionFactory.createLocal(context.getWork(), game, this.getStandard().getGames().getCommands(), person);
    }

    /**
     * Called once when the game is decided, after its replay is stored, for example to show the outcome.
     * <p>
     * Ends the session and shows the {@link StandardOutcomeScene} of the local player ({@link #showOutcome}), which returns to the main menu.
     *
     * @param game   the decided game
     * @param replay the stored replay's file name, or an empty text if none was stored
     */
    @Override
    protected void onDecided(@NotNull Game game, @NotNull String replay) {
        this.showOutcome(game, findPersonSlot(game.getSetup()), replay);
    }
}
