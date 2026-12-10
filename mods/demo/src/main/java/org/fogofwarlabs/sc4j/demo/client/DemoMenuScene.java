package org.fogofwarlabs.sc4j.demo.client;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.app.ClientScene;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.cursor.CursorContext;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.scene.SceneSwitcher;
import org.fogofwarlabs.sc4j.engine.client.ui.LayerController;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Shows one dialog of the demo's pack as a screen: the dialog is built from the pack each time the scene opens, drawn centred over a screen picture
 * of the demo's skin (by default the menu background), and takes the input; the pointer shows the arrow cursor and the menu music plays. A subclass
 * fills the dialog's controls and binds their handlers in the dialog's controller when it opens, and may draw over the screen, for example the
 * factions' emblems. The scene needs the dialog's size with a margin ({@link #getMinimumWidth}, {@link #getMinimumHeight}), so the client draws a
 * smaller window at a lower scale instead of cutting the dialog.
 */
public abstract class DemoMenuScene implements ClientScene {
    /**
     * The largest side of an emblem drawn beside the dialog.
     */
    protected static final float EMBLEM_SIZE = 160;
    private static final float EMBLEM_MARGIN = 16;

    /**
     * The logical margin the client keeps around the dialog on each side.
     */
    private static final int DIALOG_MARGIN = 16;

    private static final int HALF = 2;

    private final @NotNull DemoClient demo;
    private final @NotNull String dialogId;

    private @Nullable UiLayer dialog;

    /**
     * Creates a {@link DemoMenuScene} instance; it reads its dialog when it opens.
     *
     * @param demo     the demo's shared services
     * @param dialogId the pack id of the dialog
     */
    protected DemoMenuScene(@NotNull DemoClient demo, @NotNull String dialogId) {
        this.demo     = demo;
        this.dialogId = dialogId;

        this.dialog = null;
    }

    /**
     * @return the demo's shared services
     */
    public final @NotNull DemoClient getDemo() {
        return this.demo;
    }

    /**
     * Returns the dialog of the open scene.
     *
     * @return the dialog
     * @throws IllegalStateException if the scene is not open
     */
    public final @NotNull UiLayer requireLayer() {
        UiLayer current = this.dialog;

        if (current == null) {
            throw Exceptions.newIllegalStateException("The {0} screen is not open.", this.dialogId);
        }

        return current;
    }

    /**
     * Returns the controller of the open scene's dialog: typed access to its controls and the handlers bound to them.
     *
     * @return the controller
     * @throws IllegalStateException if the scene is not open
     */
    public final @NotNull LayerController getController() {
        return this.requireLayer().getController();
    }

    /**
     * Returns the logical width the scene needs to show whole: the dialog's width with a margin on each side.
     *
     * @return the logical width the scene needs, {@code 0} before the scene opened
     */
    @Override
    public int getMinimumWidth() {
        UiLayer current = this.dialog;

        return current != null ? (int) current.getWidth() + 2 * DIALOG_MARGIN : 0;
    }

    /**
     * Returns the logical height the scene needs to show whole: the dialog's height with a margin on each side.
     *
     * @return the logical height the scene needs, {@code 0} before the scene opened
     */
    @Override
    public int getMinimumHeight() {
        UiLayer current = this.dialog;

        return current != null ? (int) current.getHeight() + 2 * DIALOG_MARGIN : 0;
    }

    /**
     * Opens the scene: loads what it shows. Called each time a switcher switches to the scene or covers a scene with it, before its next
     * {@link #update}, also while the scene is open: the retained scene that comes back or the current scene switched to again.
     * <p>
     * Builds the dialog from the pack, lets the subclass fill it and bind its handlers, shows the arrow cursor and plays the menu music.
     *
     * @param context the client's shared services
     * @throws IOException if the dialog cannot be read
     */
    @Override
    public final void open(@NotNull SceneClient context) throws IOException {
        this.dialog = this.demo.createDialog(this.dialogId);

        this.onOpened();
        this.demo.getSkin().getCursor().show(CursorContext.NORMAL, null);
        this.demo.playMusic(DemoClient.MENU_MUSIC);
    }

    /**
     * Called when the scene opened and its dialog is built: fills the dialog's controls and binds their handlers in its controller
     * ({@link #getController}). The default does nothing.
     */
    protected void onOpened() {
    }

    /**
     * Updates the scene at the supplied time. A menu changes only on input.
     *
     * @param time the client time in milliseconds
     */
    @Override
    public void update(long time) {
    }

    /**
     * Draws the scene: the screen picture, the dialog, centred, and what the subclass draws over them.
     *
     * @param surface the surface
     * @throws IOException if a picture cannot be read
     */
    @Override
    public final void draw(@NotNull Canvas surface) throws IOException {
        UiLayer current = this.requireLayer();
        float width = current.getWidth();
        float height = current.getHeight();
        float left = (surface.getWidth() - width) / HALF;
        float top = (surface.getHeight() - height) / HALF;

        this.demo.getSkin().drawScreen(surface, this.getScreenPicture());
        current.setPosition(left, top);
        current.draw(surface);
        this.drawOver(surface, left, top, width, height);
    }

    /**
     * Returns the screen picture under the dialog. The default is the menu background.
     *
     * @return the pack id of the picture
     */
    protected @NotNull String getScreenPicture() {
        return DemoSkin.MENU_BACKGROUND;
    }

    /**
     * Draws over the screen after the dialog. The default draws nothing.
     *
     * @param surface the surface
     * @param left    the left coordinate of the dialog
     * @param top     the top coordinate of the dialog
     * @param width   the width of the dialog
     * @param height  the height of the dialog
     * @throws IOException if a picture cannot be read
     */
    protected void drawOver(@NotNull Canvas surface, float left, float top, float width, float height) throws IOException {
    }

    /**
     * Draws two emblems beside the dialog, each centred in the free space between the dialog and the screen edge, at most
     * {@value #EMBLEM_SIZE} pixels and smaller where the space is narrower.
     *
     * @param surface      the surface
     * @param left         the left coordinate of the dialog
     * @param top          the top coordinate of the dialog
     * @param width        the width of the dialog
     * @param height       the height of the dialog
     * @param leftFaction  the faction whose emblem shows left of the dialog, or {@code null} for none
     * @param rightFaction the faction whose emblem shows right of the dialog, or {@code null} for none
     * @throws IOException if a picture cannot be read
     */
    protected final void drawEmblemsBeside(@NotNull Canvas surface, float left, float top, float width, float height,
                                           @Nullable Faction leftFaction, @Nullable Faction rightFaction) throws IOException {
        float size = Math.min(EMBLEM_SIZE, left - EMBLEM_MARGIN * HALF);
        float centerY = top + height / HALF;

        this.demo.getSkin().drawEmblem(surface, leftFaction, left / HALF, centerY, size);
        this.demo.getSkin().drawEmblem(surface, rightFaction, left + width + left / HALF, centerY, size);
    }

    /**
     * Handles an input event the scene's stack hands to it: the dialog takes it.
     *
     * @param event the event
     * @return {@code true} if the scene used the event, {@code false} otherwise
     */
    @Override
    public final boolean handleInput(@NotNull InputEvent event) {
        return this.requireLayer().handleInput(event);
    }

    /**
     * Closes the scene: releases what it holds. A switcher closes a scene it opened when the scene is left or the switcher closes, and the
     * retained scene ({@link SceneSwitcher#setRetainedScene}) only when the switcher closes, also if it never opened it. It closes no other
     * scene it never opened, such as a requested scene it never switched to or a scene that failed to open.
     * <p>
     * The dialog holds nothing to release.
     */
    @Override
    public void close() {
        this.dialog = null;
    }
}
