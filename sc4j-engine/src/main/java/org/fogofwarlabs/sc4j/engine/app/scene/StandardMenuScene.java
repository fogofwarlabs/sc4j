package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.app.*;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.ui.LayerController;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Shows the engine default main menu, built in code: start a game against the computer ({@link SkirmishSetupScene}), watch a replay (the
 * engine's list of stored games, then the {@link StandardReplayScene}), options ({@link StandardOptionsPopup}) and quit. The client keeps it open
 * while the other scenes show (its retained scene); it owns the shared services of the default scenes and closes them when the client closes it.
 */
public final class StandardMenuScene implements ClientScene, GameFileListScene.Listener {
    /**
     * The id of the start button.
     */
    public static final int START_ID = MenuLayerUtils.FIRST_BUTTON_ID;
    /**
     * The id of the replays button.
     */
    public static final int REPLAYS_ID = START_ID + 1;
    /**
     * The id of the options button.
     */
    public static final int OPTIONS_ID = START_ID + 2;
    /**
     * The id of the quit button.
     */
    public static final int QUIT_ID = START_ID + 3;

    private final @NotNull StandardClient standard;
    private final @NotNull UiLayer layer;

    /**
     * Creates a {@link StandardMenuScene} instance that owns the shared services of the default scenes.
     *
     * @param standard the shared services, closed with the scene
     */
    public StandardMenuScene(@NotNull StandardClient standard) {
        AppTexts texts = standard.getTexts();

        this.standard = standard;
        this.layer    = MenuLayerUtils.create("main-menu", standard.getLook().getTheme(), false,
                                              standard.getClient().getRun().getContext().getManifest().getName()
                                                      .get(texts.getLocale().toLanguageTag()),
                                              List.of(), List.of(texts.get(AppText.MENU_START), texts.get(AppText.MENU_REPLAYS),
                                                                 texts.get(AppText.MENU_OPTIONS), texts.get(AppText.MENU_QUIT)));
    }

    /**
     * @return the dialog of the menu
     */
    public @NotNull UiLayer getLayer() {
        return this.layer;
    }


    /**
     * Opens the scene: loads what it shows. Called each time a switcher switches to the scene or covers a scene with it, before its next
     * {@link #update}, also while the scene is open: the retained scene that comes back or the current scene switched to again.
     * <p>
     * Binds each button to the scene it starts, the options popup or the end of the client.
     *
     * @param context the client's shared services
     */
    @Override
    public void open(@NotNull SceneClient context) {
        StandardClient services = this.standard;
        LayerController controller = this.layer.getController();

        controller.bind(START_ID).onActivated(button -> context.getScenes().replace(new SkirmishSetupScene(services)));
        controller.bind(REPLAYS_ID).onActivated(button -> context.getScenes().replace(this.createReplayList()));
        controller.bind(OPTIONS_ID).onActivated(button -> StandardOptionsPopup.open(services));
        controller.bind(QUIT_ID).onActivated(button -> context.requestQuit());
    }

    private @NotNull GameFileListScene createReplayList() {
        StandardClient services = this.standard;

        return GameFileListScene.createReplayList(services.getLook().getTheme(), services.getTexts(),
                                                  services.getClient().getRun().getGameDefinition().getTickRate(), this);
    }

    /**
     * Updates the scene at the supplied time. The menu changes only on input.
     *
     * @param time the client time in milliseconds
     */
    @Override
    public void update(long time) {
    }

    /**
     * Draws the scene: the menu, centred.
     *
     * @param surface the surface
     */
    @Override
    public void draw(@NotNull Canvas surface) {
        this.layer.place(surface.getWidth(), surface.getHeight());
        this.layer.draw(surface);
    }

    /**
     * Handles an input event the scene's stack hands to it: the menu takes it.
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
     * @return {@code true} if a text input of the menu's layer has the focus, {@code false} otherwise
     */
    @Override
    public boolean isTakingText() {
        return this.layer.isTakingText();
    }

    /**
     * Called when the user opens an entry.
     * <p>
     * Shows the replay scene of the stored replay.
     *
     * @param entry the entry
     */
    @Override
    public void onChosen(@NotNull GameFileEntry entry) {
        this.standard.getClient().getScenes().replace(new StandardReplayScene(this.standard, entry.getPath()));
    }

    /**
     * Called when the user leaves the list without choosing.
     * <p>
     * Shows the main menu again.
     */
    @Override
    public void onCancelled() {
        this.standard.showMenu();
    }

    /**
     * Closes the scene: releases what it holds. A switcher closes a scene it opened when the scene is left or the switcher closes, and the
     * retained scene ({@link org.fogofwarlabs.sc4j.engine.client.scene.SceneSwitcher#setRetainedScene}) only when the switcher closes,
     * also if it never opened it. It closes no other scene it never opened, such as a requested scene it never switched to or a scene that
     * failed to open.
     * <p>
     * The client closes the main menu when it ends; the shared services close with it.
     */
    @Override
    public void close() {
        IgnoreException.execute(
                this.standard::close
        );
    }
}
