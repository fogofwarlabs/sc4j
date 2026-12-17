package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.engine.app.AppText;
import org.fogofwarlabs.sc4j.engine.app.AppTexts;
import org.fogofwarlabs.sc4j.engine.app.ClientScene;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.ui.LayerController;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.game.ControllerKind;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.game.PlayerSlot;
import org.fogofwarlabs.sc4j.engine.mod.ModGames;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Shows the engine default game setup, built in code: the map among the mod's maps ({@link ModGames#getMaps()}).
 * Start plays the mod's setup of the map ({@link ModGames#createSetup}) with the local player in its first
 * computer slot ({@link #createPersonSetup}) in a {@link StandardGameScene}, and does nothing for a mod without maps; back returns to the main
 * menu. The game's seed is the client time of the start.
 */
public final class SkirmishSetupScene implements ClientScene {
    /**
     * The id of the start button.
     */
    public static final int START_ID = MenuLayerUtils.FIRST_BUTTON_ID;
    /**
     * The id of the back button.
     */
    public static final int BACK_ID = START_ID + 1;

    private static final int MAP_LIST = 0;

    /**
     * Creates the setup of a game of the local player from a setup of computer players: the first computer slot becomes a human slot.
     *
     * @param setup the setup of computer players
     * @return the created {@link GameSetup} instance, with the setup's map, seed, options and capacities
     */
    public static @NotNull GameSetup createPersonSetup(@NotNull GameSetup setup) {
        GameSetup.Builder builder = new GameSetup.Builder(setup.getMap());
        boolean personPlaced = false;

        for (PlayerSlot slot : setup.getPlayers()) {
            if (!personPlaced && slot.getControllerKind() == ControllerKind.COMPUTER) {
                personPlaced = true;

                builder.addPlayer(new PlayerSlot(slot.getSlotIndex(), ControllerKind.HUMAN, slot.getTeam(), slot.getColorIndex(), slot.getFaction()));
            } else {
                builder.addPlayer(slot);
            }
        }

        return builder.setPlayerCount(setup.getPlayerCount())
                      .setSeed(setup.getSeed())
                      .setOptions(setup.getOptions())
                      .setPoolCapacities(setup.getPoolCapacities())
                      .build();
    }


    private final @NotNull StandardClient standard;
    private final @NotNull UiLayer layer;

    /**
     * Creates a {@link SkirmishSetupScene} instance.
     *
     * @param standard the shared services of the default scenes
     */
    public SkirmishSetupScene(@NotNull StandardClient standard) {
        AppTexts texts = standard.getTexts();

        this.standard = standard;
        this.layer    = MenuLayerUtils.create("game-setup", standard.getLook().getTheme(), false, texts.get(AppText.SETUP_TITLE),
                                              List.of(texts.get(AppText.SETUP_MAP)),
                                              List.of(texts.get(AppText.SETUP_START), texts.get(AppText.BACK)));
    }

    /**
     * @return the dialog of the setup
     */
    public @NotNull UiLayer getLayer() {
        return this.layer;
    }


    /**
     * Opens the scene and loads what it shows. A switcher calls it before the next {@link #update} each time it switches to the scene or covers a
     * scene with it, also when the scene is already open.
     * <p>
     * Lists the maps and binds start and back.
     *
     * @param context the client's shared services
     */
    @Override
    public void open(@NotNull SceneClient context) {
        LayerController controller = this.layer.getController();
        List<String> maps = new ArrayList<>();

        for (MapReference map : this.standard.getGames().getMaps()) {
            maps.add(map.getName());
        }

        MenuLayerUtils.fill(this.layer, MAP_LIST, maps, 0);

        controller.bind(START_ID).onActivated(button -> this.start(context));
        controller.bind(BACK_ID).onActivated(button -> this.standard.showMenu());
    }

    private void start(@NotNull SceneClient context) {
        List<MapReference> maps = this.standard.getGames().getMaps();

        if (maps.isEmpty()) {
            return;
        }

        MapReference map = maps.get(Math.min(MenuLayerUtils.readSelection(this.layer, MAP_LIST), maps.size() - 1));
        GameSetup setup = createPersonSetup(this.standard.getGames().createSetup(map, context.getTime()));

        context.getScenes().replace(new StandardGameScene(this.standard, setup));
    }

    /**
     * Updates the scene at the supplied time. The setup changes only on input.
     *
     * @param time the client time in milliseconds
     */
    @Override
    public void update(long time) {
    }

    /**
     * Draws the scene: the setup, centered.
     *
     * @param surface the surface
     */
    @Override
    public void draw(@NotNull Canvas surface) {
        this.layer.place(surface.getWidth(), surface.getHeight());
        this.layer.draw(surface);
    }

    /**
     * Handles an input event the scene's stack hands to it: the setup takes it.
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
     * @return {@code true} if a text input of the setup's layer has the focus, {@code false} otherwise
     */
    @Override
    public boolean isTakingText() {
        return this.layer.isTakingText();
    }

    /**
     * Closes the scene and releases what it holds. A switcher closes a scene it opened when the scene is left or the switcher closes, and the
     * retained scene only when the switcher closes, also if it never opened it. It closes no other scene it never opened.
     * <p>
     * The dialog holds nothing to release.
     */
    @Override
    public void close() {
    }
}
