package org.fogofwarlabs.sc4j.exampleclient.client;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.app.*;
import org.fogofwarlabs.sc4j.engine.app.scene.*;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.QuadrilateralUtils;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.text.TextStyle;
import org.fogofwarlabs.sc4j.engine.client.ui.LayerController;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.file.GameFileEntry;
import org.fogofwarlabs.sc4j.engine.file.GameFileSummary;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.mod.ModGames;
import org.fogofwarlabs.sc4j.engine.mod.ModRun;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Locale;

/**
 * Shows the example's title, drawn in code: a dark backdrop with a band of diamonds, the mod's name in large letters and a dialog of the engine
 * menu builder ({@link MenuLayerUtils}) with watch ({@link WatchScene}), replays (the engine's list of stored replays, then the engine
 * {@link StandardLoadingScene} and {@link StandardReplayScene}), options (the engine {@link StandardOptionsPopup}) and quit. The replay list shows
 * the same backdrop. The buttons play the look's button sounds and the title plays the menu music each time it shows. The client keeps the title
 * open while the other scenes show (its retained scene); it owns the shared services of the scenes and closes them when the client closes it.
 */
public final class TitleScene implements ClientScene, GameFileListScene.Listener {
    /**
     * The id of the watch button.
     */
    public static final int WATCH_ID = MenuLayerUtils.FIRST_BUTTON_ID;
    /**
     * The id of the replays button.
     */
    public static final int REPLAYS_ID = WATCH_ID + 1;
    /**
     * The id of the options button.
     */
    public static final int OPTIONS_ID = WATCH_ID + 2;
    /**
     * The id of the quit button.
     */
    public static final int QUIT_ID = WATCH_ID + 3;

    private static final int BACKDROP_COLOR = 0x1C2430FF;
    private static final int BAND_COLOR = 0x2A3646FF;
    private static final int TITLE_COLOR = 0xF0E6C8FF;
    private static final int @NotNull [] DIAMOND_COLORS = {0xD05A3CFF, 0x3C7AD0FF};

    private static final float TITLE_SCALE = 3;

    private static final float BAND_TOP_SHARE = 2f / 3;
    private static final float BAND_HEIGHT = 36;
    private static final int DIAMOND_COUNT = 9;
    private static final float DIAMOND_SIZE = 18;
    private static final float DIAMOND_GAP = 14;

    private static final float HALF = 0.5f;

    /**
     * Returns the mod's name in the run's language, the title the scene shows.
     *
     * @param run the run of the mod
     * @return the name of the run's manifest in the run's language
     */
    public static @NotNull String findTitle(@NotNull ModRun run) {
        return run.getContext().getManifest().getName().get(run.getContext().getLocale().getLanguage());
    }


    private final @NotNull StandardClient standard;
    private final @NotNull String title;
    private final @NotNull TextStyle titleStyle;

    private final @NotNull UiLayer layer;
    private final float @NotNull [] diamond;

    /**
     * Creates a {@link TitleScene} instance that owns the shared services of the scenes: binds the button sounds ({@link StandardClient#bindSounds})
     * and each button to the scene it starts, the options popup or the end of the client.
     *
     * @param standard the shared services, closed with the scene
     */
    public TitleScene(@NotNull StandardClient standard) {
        AppTexts texts = standard.getTexts();
        Locale locale = texts.getLocale();
        SceneClient client = standard.getClient();

        this.standard   = standard;
        this.title      = findTitle(standard.getClient().getRun());
        this.titleStyle = new TextStyle.Builder(standard.getLook().getFont().getDefaultStyle()).setScale(TITLE_SCALE).build();

        this.layer   = MenuLayerUtils.create("title", standard.getLook().getTheme(), false, ExampleText.COMPUTER_GAME.get(locale), List.of(),
                                             List.of(ExampleText.WATCH.get(locale), texts.get(AppText.MENU_REPLAYS),
                                                     texts.get(AppText.MENU_OPTIONS), texts.get(AppText.MENU_QUIT)));
        this.diamond = new float[QuadrilateralUtils.CORNER_VALUES];

        LayerController controller = this.layer.getController();

        standard.bindSounds(this.layer);
        controller.bind(WATCH_ID).onActivated(button -> client.getScenes().replace(new WatchScene(standard, this.createSetup(client))));
        controller.bind(REPLAYS_ID).onActivated(button -> client.getScenes().replace(this.createReplayList()));
        controller.bind(OPTIONS_ID).onActivated(button -> StandardOptionsPopup.open(standard));
        controller.bind(QUIT_ID).onActivated(button -> client.requestQuit());
    }

    /**
     * @return the dialog of the title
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

    private @NotNull GameSetup createSetup(@NotNull SceneClient context) {
        ModGames games = this.standard.getGames();

        return games.createSetup(games.getMaps().getFirst(), context.getTime());
    }

    private @NotNull GameFileListScene createReplayList() {
        StandardClient services = this.standard;
        GameFileListScene list = GameFileListScene.createReplayList(services.getLook().getTheme(), services.getTexts(),
                                                                    services.getClient().getRun().getGameDefinition().getTickRate(), this);

        list.setBackdrop(this::drawBackdrop);
        services.bindSounds(list.getLayer());

        return list;
    }

    /**
     * Updates the scene at the supplied time. The title changes only on input.
     *
     * @param time the client time in milliseconds
     */
    @Override
    public void update(long time) {
    }

    /**
     * Draws the scene: the backdrop, the name above the dialog and the dialog, centered.
     *
     * @param surface the surface
     */
    @Override
    public void draw(@NotNull Canvas surface) {
        Font font = this.standard.getLook().getFont();
        int width = surface.getWidth();
        int height = surface.getHeight();

        this.layer.place(width, height);
        this.drawBackdrop(surface);

        float titleWidth = font.measure(this.title, this.titleStyle);
        float titleHeight = font.getLineHeight() * TITLE_SCALE;
        float titleTop = (this.layer.getY() - titleHeight) * HALF;

        font.draw(surface, this.title, (width - titleWidth) * HALF, titleTop, TITLE_COLOR, this.titleStyle);
        this.layer.draw(surface);
    }

    /**
     * Draws the backdrop over the whole surface: a dark fill with a band of diamonds in two colours at the top of the lower third.
     *
     * @param surface the surface
     */
    private void drawBackdrop(@NotNull Canvas surface) {
        int width = surface.getWidth();
        int height = surface.getHeight();
        float bandTop = height * BAND_TOP_SHARE;
        float rowWidth = DIAMOND_COUNT * DIAMOND_SIZE + (DIAMOND_COUNT - 1) * DIAMOND_GAP;
        float radius = DIAMOND_SIZE * HALF;
        float centerY = bandTop + BAND_HEIGHT * HALF;
        float[] corners = this.diamond;

        surface.fillRectangle(0, 0, width, height, BACKDROP_COLOR);
        surface.fillRectangle(0, bandTop, width, BAND_HEIGHT, BAND_COLOR);

        for (int index = 0; index < DIAMOND_COUNT; index++) {
            float centerX = (width - rowWidth) * HALF + index * (DIAMOND_SIZE + DIAMOND_GAP) + radius;

            corners[0] = centerX;
            corners[1] = centerY - radius;
            corners[2] = centerX + radius;
            corners[3] = centerY;
            corners[4] = centerX;
            corners[5] = centerY + radius;
            corners[6] = centerX - radius;
            corners[7] = centerY;

            surface.fillQuadrilateral(corners, DIAMOND_COLORS[index % DIAMOND_COLORS.length]);
        }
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
     * Called when the user opens an entry.
     * <p>
     * Shows the engine loading scene of the stored replay, then the engine replay scene that plays it.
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
     * Shows the title again.
     */
    @Override
    public void onCancelled() {
        this.standard.showMenu();
    }

    /**
     * Closes the scene and releases what it holds. A switcher closes a scene it opened when the scene is left or the switcher closes, and the
     * retained scene only when the switcher closes, also if it never opened it. It closes no other scene it never opened.
     * <p>
     * The client closes the title when it ends; the shared services close with it.
     */
    @Override
    public void close() {
        IgnoreException.execute(
                this.standard::close
        );
    }
}
