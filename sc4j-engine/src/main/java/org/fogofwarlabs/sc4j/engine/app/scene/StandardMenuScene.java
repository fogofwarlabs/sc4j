package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.app.*;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.ui.Button;
import org.fogofwarlabs.sc4j.engine.client.ui.LayerController;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.file.GameFileEntry;
import org.fogofwarlabs.sc4j.engine.file.GameFileSummary;
import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Locale;

/**
 * Shows the engine default main menu, built in code: start a game against the computer ({@link SkirmishSetupScene}), load a saved game (the engine's
 * list of saved games, then the {@link StandardLoadingScene} and the {@link StandardGameScene} that goes on with it; enabled for a run with a save
 * format), play on a local network ({@link LanScene}) or over Beacon.Link ({@link LinkScene}; enabled for a run with a Beacon.Link), watch a replay
 * (the engine's list of stored replays, then the {@link StandardLoadingScene} and the {@link StandardReplayScene}), options
 * ({@link StandardOptionsPopup}) and quit. Its buttons and those of the lists play the look's button sounds ({@link StandardClient#bindSounds}), and
 * it plays the menu music each time it shows. The menu is in the run's current locale and is built again when the locale changes
 * ({@link ModContext#setLocale}). The client keeps it open while the other scenes show (its retained scene); it owns the shared services of the
 * default scenes and closes them when the client closes it.
 */
public class StandardMenuScene implements ClientScene, GameFileListScene.Listener {
    /**
     * The id of the start button.
     */
    public static final int START_ID = MenuLayerUtils.FIRST_BUTTON_ID;
    /**
     * The id of the load button.
     */
    public static final int LOAD_ID = START_ID + 1;
    /**
     * The id of the network button.
     */
    public static final int NETWORK_ID = START_ID + 2;
    /**
     * The id of the Beacon.Link button.
     */
    public static final int BEACON_LINK_ID = START_ID + 3;
    /**
     * The id of the replays button.
     */
    public static final int REPLAYS_ID = START_ID + 4;
    /**
     * The id of the options button.
     */
    public static final int OPTIONS_ID = START_ID + 5;
    /**
     * The id of the quit button.
     */
    public static final int QUIT_ID = START_ID + 6;

    private static final int DIALOG_MARGIN = 16;

    /**
     * Receives the choice made in the list of saved games: an opened entry goes on in the game scene, going back shows the menu again.
     */
    private static final class SaveListener implements GameFileListScene.Listener {
        private final @NotNull StandardClient standard;

        private SaveListener(@NotNull StandardClient standard) {
            this.standard = standard;
        }

        /**
         * Called when the user opens an entry.
         * <p>
         * Shows the loading scene of the saved game, then the game scene that goes on with it.
         *
         * @param entry the entry
         */
        @Override
        public void onChosen(@NotNull GameFileEntry entry) {
            GameFileSummary summary = entry.getSummary();
            StandardGameScene game = new StandardGameScene(this.standard, entry.getFile());

            this.standard.getClient().getScenes().replace(new StandardLoadingScene(this.standard, summary.getMapName(), summary.getPlayers(), game));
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
    }

    private final @NotNull StandardClient standard;
    private final ModContext.@NotNull LocaleListener localeListener;

    private @NotNull UiLayer layer;

    /**
     * Creates a {@link StandardMenuScene} instance that owns the shared services of the default scenes: binds the button sounds
     * ({@link StandardClient#bindSounds}) and each button to the scene it starts, the options popup or the end of the client.
     *
     * @param standard the shared services, closed with the scene
     */
    // The scene binds its load and replay buttons to its own list scenes before a subclass constructs.
    @SuppressWarnings("this-escape")
    public StandardMenuScene(@NotNull StandardClient standard) {
        this.standard       = standard;
        this.localeListener = this::changeLocale;

        this.layer = this.createLayer();

        standard.getClient().getRun().getContext().addLocaleListener(this.localeListener);
    }

    /**
     * @return the dialog of the menu, built again when the run's locale changes
     */
    public @NotNull UiLayer getLayer() {
        return this.layer;
    }


    /**
     * Opens the scene and loads what it shows. A switcher calls it before the next {@link #update} each time it switches to the scene or covers a
     * scene with it, also when the scene is already open.
     * <p>
     * Plays the menu music ({@link ClientLook#playMusic}, {@link ClientMusic#MENU}).
     *
     * @param context the client's shared services
     */
    @Override
    public void open(@NotNull SceneClient context) {
        this.standard.getLook().playMusic(ClientMusic.MENU);
    }

    private @NotNull UiLayer createLayer() {
        StandardClient services = this.standard;
        AppTexts texts = services.getTexts();
        SceneClient client = services.getClient();
        UiLayer created = MenuLayerUtils.create("main-menu", services.getLook().getTheme(), false,
                                                client.getRun().getContext().getManifest().getName().get(texts.getLocale().toLanguageTag()),
                                                List.of(), List.of(texts.get(AppText.MENU_START), texts.get(AppText.MENU_LOAD),
                                                                   texts.get(AppText.MENU_NETWORK), texts.get(AppText.MENU_BEACON_LINK),
                                                                   texts.get(AppText.MENU_REPLAYS), texts.get(AppText.MENU_OPTIONS),
                                                                   texts.get(AppText.MENU_QUIT)));
        LayerController controller = created.getController();

        created.setMargin(DIALOG_MARGIN);
        controller.get(LOAD_ID, Button.class).setEnabled(!client.getRun().getSaves().getFormats().isEmpty());
        controller.get(BEACON_LINK_ID, Button.class).setEnabled(client.getRun().getServices().findBeaconLink() != null);

        services.bindSounds(created);
        controller.bind(START_ID).onActivated(button -> client.getScenes().replace(new SkirmishSetupScene(services)));
        controller.bind(LOAD_ID).onActivated(button -> client.getScenes().replace(this.createSaveList()));
        controller.bind(NETWORK_ID).onActivated(button -> client.getScenes().replace(new LanScene(services)));
        controller.bind(BEACON_LINK_ID).onActivated(button -> client.getScenes().replace(new LinkScene(services)));
        controller.bind(REPLAYS_ID).onActivated(button -> client.getScenes().replace(this.createReplayList()));
        controller.bind(OPTIONS_ID).onActivated(button -> StandardOptionsPopup.open(services));
        controller.bind(QUIT_ID).onActivated(button -> client.requestQuit());

        return created;
    }

    private void changeLocale(@NotNull Locale locale) {
        this.layer = this.createLayer();
    }

    private @NotNull GameFileListScene createSaveList() {
        StandardClient services = this.standard;
        GameFileListScene list = GameFileListScene.createSaveList(services.getLook().getTheme(), services.getTexts(),
                                                                  services.getClient().getRun().getGameDefinition().getTickRate(),
                                                                  new SaveListener(services));

        list.setPlayerNames(services::getPlayerName);
        services.bindSounds(list.getLayer());

        return list;
    }

    private @NotNull GameFileListScene createReplayList() {
        StandardClient services = this.standard;
        GameFileListScene list = GameFileListScene.createReplayList(services.getLook().getTheme(), services.getTexts(),
                                                                    services.getClient().getRun().getGameDefinition().getTickRate(), this);

        list.setPlayerNames(services::getPlayerName);
        services.bindSounds(list.getLayer());

        return list;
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
     * Returns the logical width the scene needs to show whole: the menu's width with a margin on each side.
     *
     * @return the logical width the scene needs
     */
    @Override
    public int getMinimumWidth() {
        return this.layer.getMinimumWidth();
    }

    /**
     * Returns the logical height the scene needs to show whole: the menu's height with a margin on each side.
     *
     * @return the logical height the scene needs
     */
    @Override
    public int getMinimumHeight() {
        return this.layer.getMinimumHeight();
    }

    /**
     * Draws the scene: the menu, centered.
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
     * Shows the loading scene of the stored replay, then the replay scene that plays it.
     *
     * @param entry the entry
     */
    @Override
    public void onChosen(@NotNull GameFileEntry entry) {
        GameFileSummary summary = entry.getSummary();
        StandardReplayScene replay = new StandardReplayScene(this.standard, entry.getFile());

        this.standard.getClient().getScenes().replace(new StandardLoadingScene(this.standard, summary.getMapName(), summary.getPlayers(), replay));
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
     * Closes the scene and releases what it holds. A switcher closes a scene it opened when the scene is left or the switcher closes, and the
     * retained scene only when the switcher closes, also if it never opened it. It closes no other scene it never opened.
     * <p>
     * The client closes the main menu when it ends; it stops following the run's locale and the shared services close with it.
     */
    @Override
    public void close() {
        this.standard.getClient().getRun().getContext().removeLocaleListener(this.localeListener);

        IgnoreException.execute(
                this.standard::close
        );
    }
}
