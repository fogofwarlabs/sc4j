package org.fogofwarlabs.sc4j.demo.client;

import org.fogofwarlabs.sc4j.demo.rules.DemoRules;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.ui.Label;
import org.fogofwarlabs.sc4j.engine.client.ui.LayerController;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.game.GameTimeUtils;
import org.fogofwarlabs.sc4j.engine.game.PlayerOutcome;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Shows how a game of the demo ended for the local player over the victory or defeat backdrop, with the emblem of the local player's faction
 * above: victory or defeat, the game, its game time and where its replay was stored. Continue returns to the main menu.
 */
public final class OutcomeScene extends DemoMenuScene {
    /**
     * The pack id of the outcome's dialog.
     */
    public static final @NotNull String DIALOG = "outcome";

    /**
     * The id of the title.
     */
    public static final int TITLE_ID = 2;
    /**
     * The id of the game's description.
     */
    public static final int GAME_ID = 3;
    /**
     * The id of the game's length.
     */
    public static final int LENGTH_ID = 4;
    /**
     * The id of the replay's file.
     */
    public static final int REPLAY_ID = 5;

    /**
     * The id of the continue button.
     */
    public static final int CONTINUE_ID = 10;

    private static final float EMBLEM_GAP = 8;
    private static final float HALF = 2;

    private final @NotNull MainMenuScene menu;

    private final @NotNull PlayerOutcome outcome;
    private final @Nullable Faction faction;

    private final @NotNull String game;
    private final int gameTime;

    private final @NotNull String replay;

    /**
     * Creates an {@link OutcomeScene} instance.
     *
     * @param demo     the demo's shared services
     * @param menu     the main menu the continue button returns to
     * @param outcome  the local player's outcome
     * @param faction  the local player's faction, whose emblem shows, or {@code null} for none
     * @param game     the game's description
     * @param gameTime the game time in ticks the game ran
     * @param replay   the stored replay's file name, or an empty text when none was stored
     */
    public OutcomeScene(@NotNull DemoClient demo, @NotNull MainMenuScene menu, @NotNull PlayerOutcome outcome, @Nullable Faction faction,
                        @NotNull String game, int gameTime, @NotNull String replay) {
        super(demo, DIALOG);

        this.menu = menu;

        this.outcome = outcome;
        this.faction = faction;

        this.game     = game;
        this.gameTime = gameTime;

        this.replay = replay;
    }

    /**
     * @return the local player's outcome
     */
    public @NotNull PlayerOutcome getOutcome() {
        return this.outcome;
    }

    /**
     * Called when the scene opened and its dialog is built: fills the dialog's controls and binds their handlers in its controller
     * ({@link #getController}). The default does nothing.
     * <p>
     * Shows the outcome, the game, its length and the replay; continue returns to the main menu.
     */
    @Override
    protected void onOpened() {
        LayerController controller = this.getController();
        String title = this.outcome == PlayerOutcome.VICTORY ? "Victory" : this.outcome == PlayerOutcome.DRAW ? "Draw" : "Defeat";

        controller.get(TITLE_ID, Label.class).setText(title);
        controller.get(GAME_ID, Label.class).setText(this.game);
        controller.get(LENGTH_ID, Label.class).setText("Game time " + GameTimeUtils.format(this.gameTime, DemoRules.TICK_RATE));
        controller.get(REPLAY_ID, Label.class).setText(this.replay.isEmpty() ? "No replay stored." : "Replay: " + this.replay);

        controller.bind(CONTINUE_ID).onActivated(button -> this.menu.show());
    }

    /**
     * Returns the screen picture under the dialog. The default is the menu background.
     * <p>
     * A victory shows the victory backdrop, a defeat the defeat backdrop and a draw the menu background.
     *
     * @return the pack id of the picture
     */
    @Override
    protected @NotNull String getScreenPicture() {
        if (this.outcome == PlayerOutcome.DRAW) {
            return super.getScreenPicture();
        }

        return this.outcome == PlayerOutcome.VICTORY ? DemoSkin.VICTORY_BACKDROP : DemoSkin.DEFEAT_BACKDROP;
    }

    /**
     * Draws over the screen after the dialog.
     * <p>
     * Draws the emblem of the local player's faction centered above the dialog, at most {@value DemoMenuScene#EMBLEM_SIZE} pixels and smaller where
     * the space above is lower.
     *
     * @param surface the surface
     * @param left    the left coordinate of the dialog
     * @param top     the top coordinate of the dialog
     * @param width   the width of the dialog
     * @param height  the height of the dialog
     * @throws IOException if a picture cannot be read
     */
    @Override
    protected void drawOver(@NotNull Canvas surface, float left, float top, float width, float height) throws IOException {
        float size = Math.min(EMBLEM_SIZE, top - EMBLEM_GAP * HALF);

        this.getDemo().getSkin().drawEmblem(surface, this.faction, left + width / HALF, top - EMBLEM_GAP - size / HALF, size);
    }
}
