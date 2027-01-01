package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.app.ClientScene;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.scene.LoadingService;
import org.fogofwarlabs.sc4j.engine.client.scene.Scene;
import org.fogofwarlabs.sc4j.engine.client.scene.SceneSwitcher;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.text.TextStyle;
import org.fogofwarlabs.sc4j.engine.client.ui.FieldSkinUtils;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.file.GameFileSummary;
import org.fogofwarlabs.sc4j.engine.game.ControllerKind;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.PlayerSlot;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Shows that a game is loading, in text: the map's name and below it the players of the playing slots by their shown names
 * ({@link StandardClient#getPlayerName}), two of them as {@code A vs B}, over the look's loading picture ({@link ClientLook#drawLoadingPicture}).
 * <p>
 * After its first drawn frame, or at its second update if no frame was drawn, for example in a minimized window, it prepares the scene of the game
 * ({@link Scene#prepare}) on its {@link LoadingService}. While the tasks the scene queued run, one advance a frame within about 12 ms, it shows
 * their progress ({@link LoadingService#getQueueProgress}) as a bar under the players with the title of the running task. Once they finished, or
 * at once for a scene that queued none, it switches to the scene of the game, which opens with what its tasks loaded; the loading screen stays
 * until the game's first frame. If the scene of the game fails to open, the loading scene closes it and shows the main menu again
 * ({@link StandardClient#showMenu}).
 */
public class StandardLoadingScene extends LoadingScene {
    private static final float TITLE_SCALE = 2;
    private static final float LINE_GAP = 12;
    private static final float HALF = 0.5f;
    private static final float BAR_WIDTH = 320;
    private static final float BAR_HEIGHT = 8;
    private static final float BAR_FRAME = 1;

    /**
     * The stage of the hand-over to the scene of the game.
     */
    private enum Stage {
        /**
         * The loading scene holds the scene of the game and closes it when it closes.
         */
        LOADING,
        /**
         * The switch to the scene of the game is requested; the switcher opens it.
         */
        HANDING_OVER,
        /**
         * The loading scene is closed or the scene of the game failed to open; the loading scene does nothing more.
         */
        ENDED
    }

    private static @Nullable Faction findPersonFaction(@NotNull List<@NotNull PlayerSlot> players) {
        for (PlayerSlot slot : players) {
            if (slot.getControllerKind() == ControllerKind.HUMAN) {
                return slot.findFaction();
            }
        }

        return null;
    }


    private final @NotNull StandardClient standard;

    private final @NotNull String title;
    private final @NotNull String players;
    private final @Nullable Faction faction;
    private final @NotNull TextStyle titleStyle;

    private final @NotNull ClientScene next;

    private boolean ready;
    private boolean prepared;
    private @Nullable String taskTitle;
    private @NotNull Stage stage;

    /**
     * Creates a {@link StandardLoadingScene} instance for a new game.
     *
     * @param standard the shared services of the default scenes
     * @param setup    the game's setup
     * @param next     the scene of the game, shown next
     */
    public StandardLoadingScene(@NotNull StandardClient standard, @NotNull GameSetup setup, @NotNull ClientScene next) {
        this(standard, setup.getMap().getName(), setup.getPlayers(), next);
    }

    /**
     * Creates a {@link StandardLoadingScene} instance.
     *
     * @param standard the shared services of the default scenes
     * @param mapName  the name of the game's map
     * @param players  the game's player slots, the local player in the first human slot; an empty list shows no players
     * @param next     the scene of the game, shown next
     */
    public StandardLoadingScene(@NotNull StandardClient standard, @NotNull String mapName, @NotNull List<@NotNull PlayerSlot> players,
                                @NotNull ClientScene next) {
        this(standard, mapName, players, findPersonFaction(players), next);
    }

    /**
     * Creates a {@link StandardLoadingScene} instance whose loading picture is of the local player's faction.
     *
     * @param standard the shared services of the default scenes
     * @param mapName  the name of the game's map
     * @param players  the game's player slots; an empty list shows no players
     * @param faction  the faction of the local player, or {@code null} for a game without one
     * @param next     the scene of the game, shown next
     */
    public StandardLoadingScene(@NotNull StandardClient standard, @NotNull String mapName, @NotNull List<@NotNull PlayerSlot> players,
                                @Nullable Faction faction, @NotNull ClientScene next) {
        super(new LoadingService());

        List<String> names = new ArrayList<>();

        for (PlayerSlot slot : GameFileSummary.findPlayingSlots(players)) {
            names.add(standard.getPlayerName(slot));
        }

        this.standard = standard;

        this.title      = mapName;
        this.players    = standard.getTexts().joinPlayers(names);
        this.faction    = faction;
        this.titleStyle = new TextStyle.Builder(standard.getLook().getFont().getDefaultStyle()).setScale(TITLE_SCALE).build();

        this.next = next;

        this.ready     = false;
        this.prepared  = false;
        this.taskTitle = null;
        this.stage     = Stage.LOADING;
    }

    /**
     * @return the scene of the game, shown next
     */
    public @NotNull ClientScene getNext() {
        return this.next;
    }

    /**
     * Finds the scene that loads. The default finds the scene this scene covers ({@link SceneSwitcher#findCoveredScene}).
     * <p>
     * Finds the scene of the game until the loading scene hands over to it.
     *
     * @return the scene, or {@code null} if none loads now, so the loading scene only shows
     */
    @Override
    protected @Nullable ClientScene findLoadedScene() {
        return this.stage == Stage.LOADING ? this.next : null;
    }


    /**
     * Updates the scene at the supplied time.
     * <p>
     * Advances the tasks of the scene of the game and hands over to it once they finished. If the loading scene is still shown after the switch
     * to the scene of the game was applied, that scene failed to open: closes it once and shows the main menu again
     * ({@link StandardClient#showMenu}).
     *
     * @param time the client time in milliseconds
     */
    @Override
    public void update(long time) {
        if (this.stage != Stage.HANDING_OVER) {
            super.update(time);

            return;
        }

        SceneSwitcher<SceneClient, Canvas, ClientScene> scenes = this.standard.getClient().getScenes();

        if (scenes.findScene() != this || scenes.findPendingScene() != null) {
            return;
        }

        this.stage = Stage.ENDED;

        IgnoreException.execute(
                this.next::close
        );
        this.standard.showMenu();
    }

    /**
     * Advances the tasks of the scene that loads by one frame. Called at each update while a scene loads.
     * <p>
     * Prepares the scene of the game once, after the first drawn frame of the loading scene, or at the second call if no frame was drawn; a scene
     * that queued tasks gets a frame that shows the empty bar before they run. Then advances the tasks within {@link #LOADING_BUDGET_NANOS} and
     * ends the loading in the frame of the last step.
     *
     * @param scene the scene that loads
     * @param time  the client time in milliseconds
     * @return {@code true} if the loading scene goes on showing, {@code false} once it makes way for the scene
     */
    @Override
    protected boolean advanceLoading(@NotNull ClientScene scene, long time) {
        if (!this.ready) {
            this.ready = true;

            return true;
        }

        LoadingService loading = this.getLoading();

        if (this.prepared) {
            loading.advance(LOADING_BUDGET_NANOS);
        } else {
            this.prepared = true;

            scene.prepare(loading);
        }

        return loading.isLoading();
    }

    /**
     * Makes way for the scene that loaded. Called once {@link #advanceLoading} ended the loading.
     * <p>
     * Requests the switch to the scene of the game ({@link SceneSwitcher#replace}).
     *
     * @param scene the scene that loaded
     * @param time  the client time in milliseconds
     */
    @Override
    protected void finishLoading(@NotNull ClientScene scene, long time) {
        this.stage = Stage.HANDING_OVER;

        this.standard.getClient().getScenes().replace(scene);
    }

    /**
     * Draws the scene: the look's loading picture, then the map's name and the players, centered, and under them the progress of the tasks of
     * the scene of the game with the title of the running task once the scene queued tasks.
     *
     * @param surface the surface
     * @throws IOException if the look's picture cannot be read
     */
    @Override
    public void draw(@NotNull Canvas surface) throws IOException {
        ClientLook look = this.standard.getLook();
        Font font = look.getFont();
        int color = look.getTheme().getColor(Widget.TEXT_COLOR);
        float width = surface.getWidth();
        float titleHeight = font.getLineHeight() * TITLE_SCALE;
        float top = (surface.getHeight() - titleHeight - LINE_GAP - font.getLineHeight()) * HALF;

        look.drawLoadingPicture(surface, this.faction);
        font.draw(surface, this.title, (width - font.measure(this.title, this.titleStyle)) * HALF, top, color, this.titleStyle);
        font.draw(surface, this.players, (width - font.measure(this.players)) * HALF, top + titleHeight + LINE_GAP, color);

        String running = this.getLoading().findTitle();

        if (running != null) {
            this.taskTitle = running;
        }

        String shownTitle = this.taskTitle;

        if (shownTitle != null) {
            float barLeft = (width - BAR_WIDTH) * HALF;
            float barTop = top + titleHeight + LINE_GAP + font.getLineHeight() + LINE_GAP;
            int frameColor = look.getTheme().getColor(Widget.FRAME_COLOR);

            FieldSkinUtils.drawFrame(surface, barLeft, barTop, BAR_WIDTH, BAR_HEIGHT, BAR_FRAME, frameColor);
            surface.fillRectangle(barLeft, barTop, BAR_WIDTH * this.getLoading().getQueueProgress(), BAR_HEIGHT, frameColor);
            font.draw(surface, shownTitle, (width - font.measure(shownTitle)) * HALF, barTop + BAR_HEIGHT + LINE_GAP, color);
        }

        this.ready = true;
    }

    /**
     * Handles an input event the scene's stack hands to it: the loading scene takes none.
     *
     * @param event the event
     * @return {@code false}, the scene uses no event
     */
    @Override
    public boolean handleInput(@NotNull InputEvent event) {
        return false;
    }

    /**
     * Closes the scene and releases what it holds. A switcher closes a scene it opened when the scene is left or the switcher closes, and the
     * retained scene only when the switcher closes, also if it never opened it. It closes no other scene it never opened.
     * <p>
     * Cancels the tasks of the scene of the game that still run, and closes the scene of the game if the loading scene has not handed over to
     * it, also when the switch to it is still requested ({@link SceneSwitcher#findPendingScene}) because the switcher closes; a scene of the game
     * that failed to open is closed already.
     */
    @Override
    public void close() {
        Stage closed = this.stage;

        this.stage = Stage.ENDED;

        super.close();

        boolean waiting = closed == Stage.HANDING_OVER && this.standard.getClient().getScenes().findPendingScene() == this.next;

        if (closed != Stage.LOADING && !waiting) {
            return;
        }

        IgnoreException.execute(
                this.next::close
        );
    }
}
