package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.engine.app.AppText;
import org.fogofwarlabs.sc4j.engine.app.AppTexts;
import org.fogofwarlabs.sc4j.engine.app.ClientScene;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Shows how a local game ended for the local player, built in code: victory, defeat or draw as the title, the game's description
 * ({@link StandardClient#describe}), its game time and the file name of its stored replay, over the look's outcome picture
 * ({@link ClientLook#drawOutcomePicture}). Continue returns to the main menu ({@link StandardClient#showMenu}).
 */
public class StandardOutcomeScene implements ClientScene {
    /**
     * The id of the continue button.
     */
    public static final int CONTINUE_ID = MenuLayerUtils.FIRST_BUTTON_ID;

    private static final int DIALOG_MARGIN = 16;

    private static @NotNull AppText findTitle(@NotNull PlayerOutcome outcome) {
        return switch (outcome) {
            case VICTORY -> AppText.OUTCOME_VICTORY;
            case DRAW -> AppText.OUTCOME_DRAW;
            case DEFEAT, PLAYING -> AppText.OUTCOME_DEFEAT;
        };
    }


    private final @NotNull StandardClient standard;

    private final @NotNull PlayerOutcome outcome;
    private final @Nullable Faction faction;

    private final @NotNull UiLayer layer;

    /**
     * Creates a {@link StandardOutcomeScene} instance: builds the dialog and binds its button sounds ({@link StandardClient#bindSounds}).
     *
     * @param standard the shared services of the default scenes
     * @param setup    the game's setup
     * @param person   the slot of the local player
     * @param outcome  the local player's outcome; {@link PlayerOutcome#PLAYING} shows as a defeat
     * @param gameTime the game time in ticks the game ran
     * @param tickRate the nominal duration of one tick of the game
     * @param replay   the stored replay's file name, or an empty text if none was stored
     */
    public StandardOutcomeScene(@NotNull StandardClient standard,
                                @NotNull GameSetup setup, @NotNull PlayerSlot person, @NotNull PlayerOutcome outcome,
                                int gameTime, @NotNull TickRate tickRate, @NotNull String replay) {
        AppTexts texts = standard.getTexts();
        PlayerOutcome shown = outcome == PlayerOutcome.PLAYING ? PlayerOutcome.DEFEAT : outcome;
        MenuLayerBuilder dialog = new MenuLayerBuilder("outcome", standard.getLook().getTheme(), false, texts.get(findTitle(shown)));

        this.standard = standard;

        this.outcome = shown;
        this.faction = person.findFaction();

        dialog.addText(standard.describe(setup));
        dialog.addText(texts.format(AppText.OUTCOME_TIME, GameTimeUtils.format(gameTime, tickRate)));
        dialog.addText(replay.isEmpty() ? texts.get(AppText.OUTCOME_NO_REPLAY) : texts.format(AppText.OUTCOME_REPLAY, replay));
        dialog.addButton(texts.get(AppText.OUTCOME_CONTINUE));

        this.layer = dialog.build();

        this.layer.setMargin(DIALOG_MARGIN);
        standard.bindSounds(this.layer);
        this.layer.getController().bind(CONTINUE_ID).onActivated(button -> standard.showMenu());
    }

    /**
     * @return the local player's shown outcome, {@link PlayerOutcome#VICTORY}, {@link PlayerOutcome#DEFEAT} or {@link PlayerOutcome#DRAW}
     */
    public @NotNull PlayerOutcome getOutcome() {
        return this.outcome;
    }

    /**
     * @return the dialog of the scene
     */
    public @NotNull UiLayer getLayer() {
        return this.layer;
    }


    /**
     * Opens the scene and loads what it shows. A switcher calls it before the next {@link #update} each time it switches to the scene or covers a
     * scene with it, also when the scene is already open.
     * <p>
     * The dialog is built with the scene; opening loads nothing.
     *
     * @param context the client's shared services
     */
    @Override
    public void open(@NotNull SceneClient context) {
    }

    /**
     * Updates the scene at the supplied time. The outcome changes only on input.
     *
     * @param time the client time in milliseconds
     */
    @Override
    public void update(long time) {
    }

    /**
     * Returns the logical width the scene needs to show whole: the dialog's width with a margin on each side.
     *
     * @return the logical width the scene needs
     */
    @Override
    public int getMinimumWidth() {
        return this.layer.getMinimumWidth();
    }

    /**
     * Returns the logical height the scene needs to show whole: the dialog's height with a margin on each side.
     *
     * @return the logical height the scene needs
     */
    @Override
    public int getMinimumHeight() {
        return this.layer.getMinimumHeight();
    }

    /**
     * Draws the scene: the look's outcome picture and the dialog, centered.
     *
     * @param surface the surface
     * @throws IOException if the look's picture cannot be read
     */
    @Override
    public void draw(@NotNull Canvas surface) throws IOException {
        this.standard.getLook().drawOutcomePicture(surface, this.outcome, this.faction);
        this.layer.place(surface.getWidth(), surface.getHeight());
        this.layer.draw(surface);
    }

    /**
     * Handles an input event the scene's stack hands to it: the dialog takes it.
     *
     * @param event the event
     * @return {@code true} if the scene used the event, {@code false} otherwise
     */
    @Override
    public boolean handleInput(@NotNull InputEvent event) {
        return this.layer.handleInput(event);
    }

    /**
     * Returns whether an edit control of the scene has the focus.
     *
     * @return {@code true} if a text input of the dialog has the focus, {@code false} otherwise
     */
    @Override
    public boolean isTakingText() {
        return this.layer.isTakingText();
    }

    /**
     * Closes the scene and releases what it holds. A switcher closes a scene it opened when the scene is left or the switcher closes, and the
     * retained scene only when the switcher closes, also if it never opened it. It closes no other scene it never opened.
     * <p>
     * The scene holds nothing to release; the look belongs to the shared services.
     */
    @Override
    public void close() {
    }
}
