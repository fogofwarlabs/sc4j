package org.fogofwarlabs.sc4j.engine.client.game;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.client.camera.Camera;
import org.fogofwarlabs.sc4j.engine.client.camera.CameraDriver;
import org.fogofwarlabs.sc4j.engine.client.camera.ContinuousScrollRate;
import org.fogofwarlabs.sc4j.engine.client.camera.StandardCameraDriver;
import org.fogofwarlabs.sc4j.engine.client.command.*;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommandRegistry;
import org.fogofwarlabs.sc4j.engine.client.cursor.CursorController;
import org.fogofwarlabs.sc4j.engine.client.cursor.CursorPresenter;
import org.fogofwarlabs.sc4j.engine.client.display.UiSurface;
import org.fogofwarlabs.sc4j.engine.client.hud.*;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.InputHandler;
import org.fogofwarlabs.sc4j.engine.client.input.KeyBindingTable;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.client.projection.WorldProjection;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayerStack;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.BoxStyle;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.ThemeTable;
import org.fogofwarlabs.sc4j.engine.client.view.ContentNames;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.world.layer.*;
import org.fogofwarlabs.sc4j.engine.client.world.pick.WorldPicker;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.ProductionWaitListener;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.SessionStatus;
import org.fogofwarlabs.sc4j.engine.session.SimulationPacer;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;

/**
 * Shows a headless {@link GameSession} through its read-only {@link GameView} as the engine default in-game screen of an RTS client: a composition
 * root over parts, each a contract with an engine default that a game swaps for its own when it differs ({@link Builder}).
 * <ul>
 *     <li>Camera: the {@link Camera} of the mod's {@link WorldProjection} over the whole framebuffer, or a camera of the game's own that
 *     outlives the screen ({@link Builder#setCamera}), moved by the screen's {@link CameraDriver} (by default the {@link StandardCameraDriver}:
 *     the arrow keys and the screen edges at a {@link ContinuousScrollRate}, both replaceable) at every frame and at every interface tick that
 *     the screen's interface pacer counts ({@link #getInterfacePacer}); camera extras are slash commands ({@link #registerCommands}).</li>
 *     <li>Selection: the local player's {@link ScreenSelection} (by default the {@link StandardScreenSelection}: selection, picker and selection
 *     box, of any number of units unless the game sets a capacity, {@link #setSelectionCapacity}).</li>
 *     <li>Commands: the {@link CommandIssuer} of the local player (by default the {@link StandardCommandIssuer}; none issues in a replay) with the
 *     screen as its target picker ({@link #pick}: the minimap's map position, nothing on the HUD, the snapped site of a building that waits for its
 *     site, else the selection's world target).</li>
 *     <li>World layers: the {@link WorldView} (by default the mod's terrain and unit layers, the colour {@link TerrainLayer} and the footprint
 *     {@link UnitLayer} without them, the {@link SelectionLayer} of the selection part's selection and drag, the rally points of the selection
 *     ({@link RallyLayer}), the placement footprint ({@link PlacementLayer}, {@link #getPlacement}) and the fog), over the screen's backdrop where
 *     no map lies ({@link #setBackdrop}, by default black). The world layers and the placement footprint take their colours from the screen's theme
 *     ({@link WorldStyles}, {@link WorldLayer#setTheme}); the world layers run their timed visuals at every update ({@link WorldLayer#update}).</li>
 *     <li>HUD layer: one {@link HudLayer} with a part per role, drawn over the world, placed by its {@link HudLayout} ({@link StandardHudLayout} by
 *     default, {@link HudLayer#setHudLayout}) and drawn in one {@link Theme} ({@link #setTheme}) or the theme a {@link ThemeTable} chooses by the
 *     local (or viewed) player's faction ({@link #setThemes}), in the engine texts of the run's locale ({@link HudTexts}). By default its roles hold
 *     the engine widgets: the console plate, the resource bar, the minimap (which also picks targets and moves the camera), the selection panel of
 *     the selection part's selection and the command card, which shows the buttons the mod sets or its {@link CommandCardSource} creates for the
 *     selection. A game puts a part of its own in a role ({@link HudLayer#setMinimapDisplay} and the other setters), also a part its own renderer
 *     draws ({@link HudArea}), or supplies its own HUD layer; the screen works the part that fills a role at the time, so a part set later shows
 *     the command buttons and the viewed player.</li>
 *     <li>Notifications: the {@link ScreenNotices} (by default the {@link StandardScreenNotices}) tell the {@link HudListener} of presses,
 *     selections, refusals and waiting producers.</li>
 *     <li>Input routing: the {@link ScreenInput} hands an event, by default in this order, to the running drag of the client's
 *     {@link UiLayerStack} pointer capture, the camera driver's keys, the command issuer ({@link #handleIssuerInput}), the HUD layer
 *     ({@link #handleHudInput}) and the selection; a game adds its own handlers to the route or supplies a route of its own.</li>
 *     <li>Pointer: the {@link ScreenPointer} whose position the edge scroll, the cursor and the placement footprint follow, by default the input
 *     route's last moved position, or a pointer of the game's own ({@link Builder#setPointer}).</li>
 *     <li>Cursor: with a {@link CursorPresenter} ({@link #setCursor}; the engine's is the {@link CursorController}) the screen shows the cursor
 *     context its {@link CursorResolver} finds, by default the {@link StandardCursorResolver} ({@link #setCursorResolver}).</li>
 * </ul>
 * The screen works the parts through their contracts at every update, frame and input event, so a part a game supplies takes the place of the
 * engine's in all of them. Its update runs in steps ({@link #update(long, int)}: the tick effects, the parts, the placement footprint, the cursor)
 * that a game calls itself in an order of its own or takes over, and its layout runs without drawing ({@link #layOut}) for a game whose own renderer
 * draws the world and the HUD. A network session's status ({@link GameSession#getNetworkStatus()}) puts the {@link WaitingDialog} on the client's
 * layer stack, a modal layer over the centre of the world the HUD leaves free, while the session waits for overdue participants
 * ({@link #getWaitingDialog}); opening it cancels the press the HUD holds ({@link HudLayer#cancelPress}), whose release goes to the dialog. A
 * replay session has no local player: its screen shows everything, issues nothing and gives the command display no room; the resource display
 * and the selection display's overview show the viewed player ({@link #setViewedPlayer}).
 * <p>
 * Sizes, positions and pointer events are in the logical units of the canvas ({@link UiSurface}): {@link #draw} begins the canvas on the
 * frame's surface, and the caller hands {@link #handleInput} pointer positions in the same units ({@link UiSurface#toLogicalX},
 * {@link UiSurface#toLogicalY}), as the engine's scene client does for its scenes.
 */
public final class GameScreen implements TargetPicker, AutoCloseable {
    /**
     * The most interface ticks one update of a screen counts at first ({@link #getInterfacePacer}).
     */
    public static final int INTERFACE_MAXIMUM_TICKS_PER_UPDATE = 8;

    private static final int CLEAR_COLOR = 0x000000FF;
    private static final float HALF = 2;
    /**
     * The selection change count of a command card that is refreshed at the next update.
     */
    private static final int STALE_CARD = -1;
    /**
     * The tick of the interface pacer: it only counts, and the screen runs the counted ticks in its update.
     */
    private static final @NotNull BooleanSupplier COUNTED_TICK = () -> true;

    /**
     * Creates a part of a game screen while the screen is built, for a game that supplies the part ({@link Builder}).
     *
     * @param <T> the contract of the part
     */
    @FunctionalInterface
    public interface PartFactory<T> {
        /**
         * Creates the part.
         *
         * @param context the screen's context and the parts created before this one
         * @return the created part
         */
        @NotNull T create(@NotNull PartContext context);
    }

    /**
     * Holds what a part factory creates its part from while a screen is built ({@link PartFactory}): the screen's context (session, view, canvas,
     * layer stack, font, names, texts, terrain colours, camera), the screen's target picker and input steps, which act once the screen is built,
     * and the parts created before the factory's own, in the order camera driver, selection, command issuer, placement layer, world view, HUD and
     * notices, then the input route.
     */
    public static final class PartContext {
        private static <T> @NotNull T requirePart(@Nullable T part, @NotNull String name) {
            if (part == null) {
                throw Exceptions.newIllegalStateException("The screen's {0} is not created yet.", name);
            }

            return part;
        }


        private final @NotNull GameScreen screen;

        private PartContext(@NotNull GameScreen screen) {
            this.screen = screen;
        }

        /**
         * @return the session the screen shows
         */
        public @NotNull GameSession getSession() {
            return this.screen.session;
        }

        /**
         * @return the read-only view of the shown game
         */
        public @NotNull GameView getView() {
            return this.screen.view;
        }

        /**
         * @return the canvas the screen draws on
         */
        public @NotNull Canvas getCanvas() {
            return this.screen.canvas;
        }

        /**
         * @return the client's layer stack, whose pointer capture holds the screen's drags
         */
        public @NotNull UiLayerStack getLayers() {
            return this.screen.layers;
        }

        /**
         * @return the font of the HUD texts
         */
        public @NotNull Font getFont() {
            return this.screen.font;
        }

        /**
         * @return the shown names of the content
         */
        public @NotNull ContentNames getNames() {
            return this.screen.names;
        }

        /**
         * @return the engine texts of the run's locale, which the engine parts show
         */
        public @NotNull HudTexts getTexts() {
            return this.screen.texts;
        }

        /**
         * @return the terrain colours of the engine minimap and of the engine colour terrain layer
         */
        public @NotNull TerrainColors getTerrainColors() {
            return this.screen.terrainColors;
        }

        /**
         * @return the camera of the world view
         */
        public @NotNull Camera getCamera() {
            return this.screen.camera;
        }

        /**
         * @return the screen's target picker ({@link GameScreen#pick}), the engine issuer's, which picks once the screen is built
         */
        public @NotNull TargetPicker getTargetPicker() {
            return this.screen;
        }

        /**
         * @return the screen's issuer step of the input route ({@link GameScreen#handleIssuerInput}), for a route of the game's own
         */
        public @NotNull InputHandler getIssuerStep() {
            return this.screen::handleIssuerInput;
        }

        /**
         * @return the screen's HUD step of the input route ({@link GameScreen#handleHudInput}), for a route of the game's own
         */
        public @NotNull InputHandler getHudStep() {
            return this.screen::handleHudInput;
        }

        /**
         * Returns the camera driver, the part created first.
         *
         * @return the camera driver
         * @throws IllegalStateException if the camera driver is not created yet
         */
        public @NotNull CameraDriver getCameraDriver() {
            return requirePart(this.screen.cameraDriver, "camera driver");
        }

        /**
         * Returns the selection part, created after the camera driver.
         *
         * @return the selection part
         * @throws IllegalStateException if the selection part is not created yet
         */
        public @NotNull ScreenSelection getScreenSelection() {
            return requirePart(this.screen.selection, "selection");
        }

        /**
         * Returns the command issuer, created after the selection part.
         *
         * @return the command issuer
         * @throws IllegalStateException if the command issuer is not created yet
         */
        public @NotNull CommandIssuer getIssuer() {
            return requirePart(this.screen.issuer, "command issuer");
        }

        /**
         * Returns the placement footprint, created after the command issuer for the world view to include.
         *
         * @return the placement layer
         * @throws IllegalStateException if the placement layer is not created yet
         */
        public @NotNull PlacementLayer getPlacement() {
            return requirePart(this.screen.placement, "placement layer");
        }

        /**
         * Returns the world view, created after the placement layer.
         *
         * @return the world view
         * @throws IllegalStateException if the world view is not created yet
         */
        public @NotNull WorldView getWorldView() {
            return requirePart(this.screen.worldView, "world view");
        }

        /**
         * Returns the HUD layer, created after the world view.
         *
         * @return the HUD layer
         * @throws IllegalStateException if the HUD layer is not created yet
         */
        public @NotNull HudLayer getHud() {
            return requirePart(this.screen.hud, "HUD layer");
        }

        /**
         * Returns the notices, created after the HUD layer.
         *
         * @return the notices
         * @throws IllegalStateException if the notices are not created yet
         */
        public @NotNull ScreenNotices getNotices() {
            return requirePart(this.screen.notices, "notices");
        }
    }

    /**
     * Builds {@link GameScreen} instances: the session, its view, the client's canvas, layer stack and font, the projection of the world, the
     * content names and the run's locale, and the parts a game supplies; every part it does not supply is the engine's.
     */
    public static final class Builder {
        private final @NotNull GameSession session;
        private final @NotNull GameView view;

        private final @NotNull Canvas canvas;
        private final @NotNull UiLayerStack layers;
        private final @NotNull Font font;

        private final @NotNull WorldProjection projection;

        private final @NotNull ContentNames names;
        private final @NotNull Locale locale;

        private @NotNull TerrainColors terrainColors;
        private @Nullable WorldLayer terrainLayer;
        private @Nullable WorldLayer unitLayer;

        private @Nullable Camera camera;
        private @Nullable PartFactory<CameraDriver> cameraDriverFactory;
        private @Nullable PartFactory<ScreenSelection> selectionFactory;
        private @Nullable PartFactory<CommandIssuer> issuerFactory;
        private @Nullable PartFactory<WorldView> worldViewFactory;
        private @Nullable PartFactory<HudLayer> hudFactory;
        private @Nullable PartFactory<ScreenNotices> noticesFactory;
        private @Nullable PartFactory<ScreenInput> inputFactory;
        private @Nullable ScreenPointer pointer;

        /**
         * Creates a {@link Builder} instance with the default terrain colours, the colour terrain layer, the footprint unit layer and the engine
         * parts.
         *
         * @param session    the session the screen shows
         * @param view       the read-only view of the session's game
         * @param canvas     the canvas the screen draws on
         * @param layers     the client's layer stack, whose pointer capture holds the drags of the minimap and the selection box and which shows the waiting dialog
         * @param font       the font of the HUD texts
         * @param projection the projection of the camera the screen creates, which the world view and the minimap draw through; a camera of the game's own keeps its own ({@link #setCamera})
         * @param names      the shown names of the content
         * @param locale     the run's locale, the language of the engine HUD texts
         */
        public Builder(@NotNull GameSession session,
                       @NotNull GameView view,
                       @NotNull Canvas canvas,
                       @NotNull UiLayerStack layers,
                       @NotNull Font font,
                       @NotNull WorldProjection projection,
                       @NotNull ContentNames names,
                       @NotNull Locale locale) {
            this.session = session;
            this.view    = view;

            this.canvas = canvas;
            this.layers = layers;
            this.font   = font;

            this.projection = projection;

            this.names  = names;
            this.locale = locale;

            this.terrainColors = new TerrainColors();
            this.terrainLayer  = null;
            this.unitLayer     = null;

            this.camera              = null;
            this.cameraDriverFactory = null;
            this.selectionFactory    = null;
            this.issuerFactory       = null;
            this.worldViewFactory    = null;
            this.hudFactory          = null;
            this.noticesFactory      = null;
            this.inputFactory        = null;
            this.pointer             = null;
        }

        /**
         * Sets the terrain colours of the engine minimap and of the engine colour terrain layer.
         *
         * @param terrainColors the terrain colours
         * @return this instance for chaining
         */
        public @NotNull Builder setTerrainColors(@NotNull TerrainColors terrainColors) {
            this.terrainColors = terrainColors;

            return this;
        }

        /**
         * Sets the terrain layer of the engine world view, drawn first; the caller closes a layer that holds resources.
         *
         * @param terrainLayer the layer, or {@code null} for the colour {@link TerrainLayer}
         * @return this instance for chaining
         */
        public @NotNull Builder setTerrainLayer(@Nullable WorldLayer terrainLayer) {
            this.terrainLayer = terrainLayer;

            return this;
        }

        /**
         * Sets the unit layer of the engine world view, drawn over the terrain; the caller closes a layer that holds resources.
         *
         * @param unitLayer the layer, or {@code null} for the footprint {@link UnitLayer}
         * @return this instance for chaining
         */
        public @NotNull Builder setUnitLayer(@Nullable WorldLayer unitLayer) {
            this.unitLayer = unitLayer;

            return this;
        }

        /**
         * Sets the camera of the world view, for a camera the game creates with its session that outlives the screen: the screen moves it with
         * its camera driver, gives it the screen size and the edges its HUD covers at each layout ({@link GameScreen#layOut}) and leaves it as it
         * is when it closes. Its projection and map size take the place of the builder's projection and the view's map size.
         *
         * @param camera the camera, or {@code null} for a camera of the builder's projection over the view's map, which the screen creates
         * @return this instance for chaining
         */
        public @NotNull Builder setCamera(@Nullable Camera camera) {
            this.camera = camera;

            return this;
        }

        /**
         * Sets the factory of the camera driver, which moves the screen's camera ({@link PartContext#getCamera}).
         *
         * @param factory the factory, or {@code null} for the {@link StandardCameraDriver} at a {@link ContinuousScrollRate} on the arrow keys
         * @return this instance for chaining
         */
        public @NotNull Builder setCameraDriver(@Nullable PartFactory<CameraDriver> factory) {
            this.cameraDriverFactory = factory;

            return this;
        }

        /**
         * Sets the factory of the selection part. The engine selection layer and selection panel show the part's selection and drag and ask its
         * selection for the player's changes, whichever part it is.
         *
         * @param factory the factory, or {@code null} for the {@link StandardScreenSelection}
         * @return this instance for chaining
         */
        public @NotNull Builder setSelection(@Nullable PartFactory<ScreenSelection> factory) {
            this.selectionFactory = factory;

            return this;
        }

        /**
         * Sets the factory of the command issuer; the screen sets the issuer's refusal listener to its notices.
         *
         * @param factory the factory, or {@code null} for the {@link StandardCommandIssuer} of the session's local player and command sink over the selection, with the screen as its target picker
         * @return this instance for chaining
         */
        public @NotNull Builder setIssuer(@Nullable PartFactory<CommandIssuer> factory) {
            this.issuerFactory = factory;

            return this;
        }

        /**
         * Sets the factory of the world view; the screen's placement layer ({@link PartContext#getPlacement}) is there for it to include, and the
         * screen applies its theme to the world view's layers and the placement layer. A game's world view takes the place of the engine one with
         * its terrain and unit layers ({@link #setTerrainLayer}, {@link #setUnitLayer}), so the screen creates no colour terrain layer.
         *
         * @param factory the factory, or {@code null} for the engine world view
         * @return this instance for chaining
         */
        public @NotNull Builder setWorldView(@Nullable PartFactory<WorldView> factory) {
            this.worldViewFactory = factory;

            return this;
        }

        /**
         * Sets the factory of the HUD layer, for a game's own HUD layer; a game that swaps a role only sets the role's part on the engine HUD.
         *
         * @param factory the factory, or {@code null} for the engine HUD with the engine parts
         * @return this instance for chaining
         */
        public @NotNull Builder setHud(@Nullable PartFactory<HudLayer> factory) {
            this.hudFactory = factory;

            return this;
        }

        /**
         * Sets the factory of the notices.
         *
         * @param factory the factory, or {@code null} for the {@link StandardScreenNotices}
         * @return this instance for chaining
         */
        public @NotNull Builder setNotices(@Nullable PartFactory<ScreenNotices> factory) {
            this.noticesFactory = factory;

            return this;
        }

        /**
         * Sets the factory of the input route; a game's route may hold the screen's steps ({@link PartContext#getIssuerStep},
         * {@link PartContext#getHudStep}) and the parts' own input.
         *
         * @param factory the factory, or {@code null} for the engine route
         * @return this instance for chaining
         */
        public @NotNull Builder setInput(@Nullable PartFactory<ScreenInput> factory) {
            this.inputFactory = factory;

            return this;
        }

        /**
         * Sets the pointer whose position the screen's parts follow: the camera driver's edge scroll at the parts step
         * ({@link GameScreen#updateParts(long, int)}), the engine cursor resolver and the placement footprint at the layout
         * ({@link GameScreen#layOut}), for example a pointer that reads the system cursor by the game's own focus and window rules, or a fixed
         * pointer. The input route still hands the events their own positions.
         *
         * @param pointer the pointer, or {@code null} for the input route's last moved position
         * @return this instance for chaining
         */
        public @NotNull Builder setPointer(@Nullable ScreenPointer pointer) {
            this.pointer = pointer;

            return this;
        }


        /**
         * Builds a {@link GameScreen} instance of the builder's context and parts; it uploads nothing until it draws.
         *
         * @return the created {@link GameScreen} instance
         */
        public @NotNull GameScreen build() {
            return new GameScreen(this);
        }
    }


    /**
     * Creates a part by a game's factory, else by the engine default.
     */
    private static <T> @NotNull T create(@NotNull PartContext context, @Nullable PartFactory<T> factory, @NotNull PartFactory<T> standard) {
        return factory != null ? factory.create(context) : standard.create(context);
    }

    private static @NotNull CameraDriver createStandardCameraDriver(@NotNull PartContext context) {
        return new StandardCameraDriver(context.getCamera(), new ContinuousScrollRate(), StandardCameraDriver.createDefaultBindings());
    }

    private static @NotNull ScreenSelection createStandardSelection(@NotNull PartContext context) {
        return new StandardScreenSelection(context.getView(), context.getCamera(), context.getLayers().getPointerCapture());
    }

    private static @NotNull CommandIssuer createStandardIssuer(@NotNull PartContext context) {
        GameSession session = context.getSession();

        return new StandardCommandIssuer(session.getLocalPlayer(), session.getCommandSink(), context.getScreenSelection().getSelection(),
                                         new KeyBindingTable<>(StandardCommandIssuer.COMPARED_MODIFIERS), context.getTargetPicker());
    }

    /**
     * Creates the engine world view: the terrain and unit layers (the footprint units without a unit layer), the selection layer of the selection
     * part, the rally points of the selection, the placement footprint and the fog.
     */
    private static @NotNull WorldView createStandardWorldView(@NotNull PartContext context,
                                                              @NotNull WorldLayer terrainLayer, @Nullable WorldLayer unitLayer) {
        Canvas canvas = context.getCanvas();
        GameView view = context.getView();
        ScreenSelection selection = context.getScreenSelection();
        List<WorldLayer> worldLayers = new ArrayList<>();

        worldLayers.add(terrainLayer);
        worldLayers.add(unitLayer != null ? unitLayer : new UnitLayer(canvas, view));
        worldLayers.add(new SelectionLayer(canvas, view, selection.getSelection(), selection.getDrag()));
        worldLayers.add(new RallyLayer(canvas, view, selection.getSelection()));
        worldLayers.add(context.getPlacement());
        worldLayers.add(new FogLayer(canvas, view));

        return new WorldView(worldLayers);
    }

    /**
     * Creates the engine HUD in the screen's font: the console plate, the resource bar, the minimap, the selection panel of the selection part's
     * selection and the command card of the issuer.
     */
    private static @NotNull HudLayer createStandardHud(@NotNull PartContext context) {
        GameView view = context.getView();
        Font font = context.getFont();
        ContentNames names = context.getNames();
        HudTexts texts = context.getTexts();
        HudLayer created = new HudLayer(createFontTheme(font), texts);
        HudLayout layout = created.getHudLayout();

        created.setConsolePlate(new ConsolePlate());
        created.setResourceDisplay(new ResourceBar(view, font, names));
        created.setMinimapDisplay(new Minimap(view, context.getCamera(), context.getTerrainColors(), context.getLayers().getPointerCapture()));
        created.setSelectionDisplay(new SelectionPanel(view, context.getScreenSelection().getSelection(), font, names, texts));
        created.setCommandDisplay(new CommandCard(context.getIssuer(), font, names, texts, layout.getCommandColumns(), layout.getCommandRows()));

        return created;
    }

    private static @NotNull ScreenNotices createStandardNotices(@NotNull PartContext context) {
        return new StandardScreenNotices(context.getView(), context.getTexts(), context.getNames());
    }

    /**
     * Creates the engine input route: the pointer capture's running drag, the camera driver's keys, the issuer, the HUD and the selection.
     */
    private static @NotNull ScreenInput createStandardInput(@NotNull PartContext context) {
        ScreenInput created = new ScreenInput();
        CameraDriver driver = context.getCameraDriver();

        created.addHandler(context.getLayers().getPointerCapture()::handleInput);
        created.addHandler(event -> event.isKeyEvent() && driver.handleKey(event));
        created.addHandler(context.getIssuerStep());
        created.addHandler(context.getHudStep());
        created.addHandler(context.getScreenSelection()::handleInput);

        return created;
    }

    private static @NotNull Theme createFontTheme(@NotNull Font font) {
        return Theme.builder().set(Widget.FONT, font).build();
    }

    private static void checkInterfaceTicks(int interfaceTicks) {
        if (interfaceTicks < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid interface tick count: {0}", interfaceTicks);
        }
    }


    private final @NotNull GameSession session;
    private final @NotNull GameView view;
    private final @NotNull Simulation simulation;

    private final @NotNull Canvas canvas;
    private final @NotNull UiLayerStack layers;
    private final @NotNull Font font;

    private final @NotNull ContentNames names;
    private final @NotNull HudTexts texts;

    private final @NotNull TerrainColors terrainColors;

    private final @NotNull Camera camera;

    private final @NotNull SimulationPacer interfacePacer;

    private final @NotNull CameraDriver cameraDriver;
    private final @NotNull ScreenSelection selection;
    private final @NotNull CommandIssuer issuer;

    private final @NotNull PlacementLayer placement;
    private final @Nullable TerrainLayer standardTerrainLayer;
    private final @NotNull WorldView worldView;

    private final @NotNull HudLayer hud;
    private final @Nullable WaitingDialog waitingDialog;
    private final @NotNull ScreenNotices notices;

    private final @NotNull ProductionWaitListener waitListener;

    private final @NotNull ScreenInput input;
    private final @NotNull ScreenPointer pointer;
    private final @NotNull StandardCursorResolver standardCursorResolver;

    private @Nullable BoxStyle backdrop;

    private @Nullable ThemeTable themes;
    private @Nullable Theme appliedTheme;

    private @Nullable CursorPresenter cursor;
    private @NotNull CursorResolver cursorResolver;

    private @Nullable Player viewedPlayer;
    private @NotNull String viewedPlayerName;

    private @Nullable ResourceDisplay viewedResources;
    private @Nullable SelectionDisplay viewedSelection;

    private @Nullable CommandCardSource commandCardSource;

    private @Nullable CommandDisplay commandCardDisplay;
    private int commandCardChanges;
    private int commandCardTime;
    private final @NotNull List<@NotNull String> commandCardLabels;

    private GameScreen(@NotNull Builder builder) {
        PartContext context = new PartContext(this);
        GameSession shownSession = builder.session;
        GameView shownView = builder.view;
        SessionStatus network = shownSession.getNetworkStatus();
        PartFactory<WorldView> worldViewFactory = builder.worldViewFactory;
        Camera givenCamera = builder.camera;
        ScreenPointer givenPointer = builder.pointer;
        TerrainLayer standardTerrain = null;

        if (worldViewFactory == null) {
            WorldLayer givenTerrain = builder.terrainLayer;
            WorldLayer unitLayer = builder.unitLayer;
            WorldLayer terrainLayer;

            if (givenTerrain != null) {
                terrainLayer = givenTerrain;
            } else {
                standardTerrain = new TerrainLayer(builder.canvas, shownView, builder.terrainColors);
                terrainLayer    = standardTerrain;
            }

            worldViewFactory = parts -> createStandardWorldView(parts, terrainLayer, unitLayer);
        }

        this.session    = shownSession;
        this.view       = shownView;
        this.simulation = shownSession.getSimulation();

        this.canvas = builder.canvas;
        this.layers = builder.layers;
        this.font   = builder.font;

        this.names = builder.names;
        this.texts = new HudTexts(builder.locale);

        this.terrainColors = builder.terrainColors;

        this.camera = givenCamera != null ? givenCamera : new Camera(builder.projection, shownView.getMapWidth(), shownView.getMapHeight());

        this.interfacePacer = new SimulationPacer(shownSession.getGame().getDefinition().getTickRate(), INTERFACE_MAXIMUM_TICKS_PER_UPDATE);

        this.cameraDriver = create(context, builder.cameraDriverFactory, GameScreen::createStandardCameraDriver);
        this.selection    = create(context, builder.selectionFactory, GameScreen::createStandardSelection);
        this.issuer       = create(context, builder.issuerFactory, GameScreen::createStandardIssuer);

        this.placement            = new PlacementLayer(this.canvas, shownView, new WorldPicker(shownView, this.camera));
        this.standardTerrainLayer = standardTerrain;
        this.worldView            = worldViewFactory.create(context);

        this.hud           = create(context, builder.hudFactory, GameScreen::createStandardHud);
        this.waitingDialog = network != null ? new WaitingDialog(network, this.font, this.texts, createFontTheme(this.font)) : null;
        this.notices       = create(context, builder.noticesFactory, GameScreen::createStandardNotices);

        this.waitListener = new ProductionWaitListener(this.simulation.getEffects(), this.notices);

        this.input                  = create(context, builder.inputFactory, GameScreen::createStandardInput);
        this.pointer                = givenPointer != null ? givenPointer : this.input;
        this.standardCursorResolver = new StandardCursorResolver(shownView, this.pointer, this.cameraDriver,
                                                                 this.selection, this.hud, this.placement,
                                                                 this.issuer);

        this.backdrop = null;

        this.themes       = null;
        this.appliedTheme = null;

        this.cursor         = null;
        this.cursorResolver = this.standardCursorResolver;

        this.viewedPlayer     = null;
        this.viewedPlayerName = "";

        this.viewedResources = this.hud.getResourceDisplay();
        this.viewedSelection = this.hud.getSelectionDisplay();

        this.commandCardSource = null;

        this.commandCardDisplay = this.hud.getCommandDisplay();
        this.commandCardChanges = STALE_CARD;
        this.commandCardTime    = 0;
        this.commandCardLabels  = new ArrayList<>();

        this.simulation.addTickListener(this.waitListener);
        this.issuer.setRefusalListener(this.notices::reportRefusal);
        this.hud.setCommanding(shownSession.getLocalPlayer() != null);
        this.hud.getController().bindAll().onActivated(widget -> this.notices.notePress());

        if (this.waitingDialog != null) {
            this.waitingDialog.getController().bindAll().onActivated(widget -> this.notices.reportPress());
        }
    }

    /**
     * @return the session the screen shows
     */
    public @NotNull GameSession getSession() {
        return this.session;
    }

    /**
     * @return the read-only view of the shown game
     */
    public @NotNull GameView getView() {
        return this.view;
    }

    /**
     * @return the canvas the screen draws on
     */
    public @NotNull Canvas getCanvas() {
        return this.canvas;
    }

    /**
     * @return the client's layer stack, whose pointer capture holds the screen's drags
     */
    public @NotNull UiLayerStack getLayers() {
        return this.layers;
    }

    /**
     * @return the font of the HUD texts
     */
    public @NotNull Font getFont() {
        return this.font;
    }

    /**
     * @return the shown names of the content
     */
    public @NotNull ContentNames getNames() {
        return this.names;
    }

    /**
     * @return the engine texts of the run's locale, which the engine parts show
     */
    public @NotNull HudTexts getTexts() {
        return this.texts;
    }

    /**
     * @return the camera of the world view
     */
    public @NotNull Camera getCamera() {
        return this.camera;
    }

    /**
     * Returns the pacer of the interface ticks, which counts the ticks of each update ({@link #update(long)}) on the real time of the frames: it
     * starts at the game's nominal tick rate and at most {@value #INTERFACE_MAXIMUM_TICKS_PER_UPDATE} ticks per update, so a client that stalled
     * does not catch up in a burst; a game whose interface runs at a rate of its own sets it ({@link SimulationPacer#setTickRate}).
     *
     * @return the pacer of the interface ticks
     */
    public @NotNull SimulationPacer getInterfacePacer() {
        return this.interfacePacer;
    }

    /**
     * @return the driver of the camera by the player's input (for example for the game's scroll speed option with the {@link StandardCameraDriver})
     */
    public @NotNull CameraDriver getCameraDriver() {
        return this.cameraDriver;
    }

    /**
     * @return the local player's selection
     */
    public @NotNull EditableSelection getSelection() {
        return this.selection.getSelection();
    }

    /**
     * Sets the most units the selection of the engine selection part ({@link StandardScreenSelection}) holds, for example a game's group size; by
     * default it holds any number. A selection part of the game's own keeps its own capacity.
     *
     * @param capacity the most units, or {@link OrderedSelection#UNBOUNDED_CAPACITY}
     * @throws IllegalArgumentException if the capacity is not positive
     * @throws IllegalStateException    if the screen has a selection part of the game's own
     */
    public void setSelectionCapacity(int capacity) {
        if (!(this.selection instanceof StandardScreenSelection standard)) {
            throw Exceptions.newIllegalStateException("A selection part of the game's own keeps its own capacity.");
        }

        standard.getSelection().setCapacity(capacity);
    }

    /**
     * @return the selection part: the selection, its picker, its drag and its input
     */
    public @NotNull ScreenSelection getScreenSelection() {
        return this.selection;
    }

    /**
     * @return the issuer of the local player's input into commands
     */
    public @NotNull CommandIssuer getIssuer() {
        return this.issuer;
    }

    /**
     * @return the world view: the ordered world layers the screen draws through the camera
     */
    public @NotNull WorldView getWorldView() {
        return this.worldView;
    }

    /**
     * @return the placement footprint, which follows the pointer while it is shown; the engine world view draws it
     */
    public @NotNull PlacementLayer getPlacement() {
        return this.placement;
    }

    /**
     * @return the HUD layer, which the screen draws over the world: its parts, layout, theme and texts
     */
    public @NotNull HudLayer getHud() {
        return this.hud;
    }

    /**
     * @return the network waiting dialog of a session with a network status, or {@code null} for a local game or a replay
     */
    public @Nullable WaitingDialog getWaitingDialog() {
        return this.waitingDialog;
    }

    /**
     * @return the notices of the HUD's listener
     */
    public @NotNull ScreenNotices getNotices() {
        return this.notices;
    }

    /**
     * @return the input route of the screen, to which a game adds its own handlers
     */
    public @NotNull ScreenInput getInput() {
        return this.input;
    }

    /**
     * @return the pointer whose position the screen's parts follow: the game's own ({@link Builder#setPointer}), else the input route
     */
    public @NotNull ScreenPointer getPointer() {
        return this.pointer;
    }

    /**
     * @return the finder of the pointer's cursor context the screen shows the cursor of
     */
    public @NotNull CursorResolver getCursorResolver() {
        return this.cursorResolver;
    }

    /**
     * Sets the finder of the pointer's cursor context, for example a game's resolver that answers its own contexts (gather, repair, an ability's
     * target) and asks the engine default ({@link #getStandardCursorResolver}) otherwise.
     *
     * @param cursorResolver the resolver
     */
    public void setCursorResolver(@NotNull CursorResolver cursorResolver) {
        this.cursorResolver = cursorResolver;
    }

    /**
     * @return the engine default finder of the pointer's cursor context
     */
    public @NotNull StandardCursorResolver getStandardCursorResolver() {
        return this.standardCursorResolver;
    }

    /**
     * @return the box drawn over the whole screen under the world view, or {@code null} for black
     */
    public @Nullable BoxStyle getBackdrop() {
        return this.backdrop;
    }

    /**
     * Sets the box drawn over the whole screen under the world view: what shows beyond the map's edge, for example a dark seamless texture.
     *
     * @param backdrop the box, or {@code null} for black
     */
    public void setBackdrop(@Nullable BoxStyle backdrop) {
        this.backdrop = backdrop;
    }

    /**
     * Sets the player whose resources and capacities the resource display and whose forces the selection display show while the session has no
     * local player (a replay or an observer); a resource or selection display that takes its role later shows the player from the next update.
     * With a theme table ({@link #setThemes}) the HUD wears the theme of the viewed player's faction.
     *
     * @param player the player, or {@code null} for an empty resource display
     * @param name   the player's shown name
     */
    public void setViewedPlayer(@Nullable Player player, @NotNull String name) {
        ThemeTable table = this.themes;

        this.viewedPlayer     = player;
        this.viewedPlayerName = name;
        this.viewedResources  = null;
        this.viewedSelection  = null;

        this.showViewedPlayer();

        if (table != null) {
            this.applyTheme(this.findTheme(table));
        }
    }

    /**
     * Sets the command display's buttons and the action of a right press on the map, for example move.
     *
     * @param buttons       the buttons; a button that names its cell shows there, the others take the free cells row by row
     * @param defaultAction the action of a right press on the map, or {@code null} for none
     */
    public void setCommands(@NotNull List<@NotNull CommandButton> buttons, @Nullable CommandAction defaultAction) {
        CommandDisplay commands = this.hud.getCommandDisplay();

        if (commands != null) {
            commands.setButtons(buttons);
        }

        this.issuer.setDefaultAction(defaultAction);
    }

    /**
     * Sets the source of the command display's buttons and the action of a right press on the map: from then on the screen asks the source for
     * the buttons of the local player's selection when the selection changed, the game advanced or another command display took the role, and
     * shows them when they changed.
     *
     * @param source        the source, or {@code null} to keep the buttons set with {@link #setCommands}
     * @param defaultAction the action of a right press on the map, or {@code null} for none
     */
    public void setCommandCardSource(@Nullable CommandCardSource source, @Nullable CommandAction defaultAction) {
        CommandDisplay commands = this.hud.getCommandDisplay();

        this.commandCardSource  = source;
        this.commandCardChanges = STALE_CARD;
        this.commandCardLabels.clear();
        this.issuer.setDefaultAction(defaultAction);

        if (commands != null) {
            commands.setButtons(List.of());
        }
    }

    /**
     * Sets the theme of the HUD, the waiting dialog and the world layers, from then on regardless of the local player's faction. A theme without
     * a font takes the screen's font.
     *
     * @param theme the theme
     */
    public void setTheme(@NotNull Theme theme) {
        this.themes = null;
        this.applyTheme(theme);
    }

    /**
     * Sets the table that chooses the HUD theme by the local player's faction; the screen applies its choice now and at every update, so a replay
     * or an observer without local player shows the theme of the viewed player's faction ({@link #setViewedPlayer}), or the table's default
     * theme while no player is viewed. A theme without a font takes the screen's font.
     *
     * @param themes the theme table
     */
    public void setThemes(@NotNull ThemeTable themes) {
        this.themes = themes;
        this.applyTheme(this.findTheme(themes));
    }

    /**
     * Sets the presenter of the pointer's cursor: from then on the cursor step of every update ({@link #updateCursor}) tells it the screen's
     * cursor context, for example the engine {@link CursorController} that shows the still pictures of a cursor set on the window's pointer, or
     * a game's presenter that draws an animated cursor at its own scene time.
     *
     * @param cursor the presenter, or {@code null} to leave the pointer alone
     */
    public void setCursor(@Nullable CursorPresenter cursor) {
        this.cursor = cursor;
    }

    /**
     * Sets the listener of the HUD's button presses, selections, refused actions and waiting producers, for example the mod's sounds and messages.
     *
     * @param listener the listener, or {@code null} for none
     */
    public void setListener(@Nullable HudListener listener) {
        this.notices.setListener(listener);
    }


    /**
     * Registers the screen's slash commands: the camera driver's commands.
     *
     * @param registry the registry of the client's commands
     */
    public void registerCommands(@NotNull ConsoleCommandRegistry registry) {
        this.cameraDriver.registerCommands(registry);
    }

    /**
     * Updates the screen for the time since the last frame and the interface ticks its interface pacer counts for that time
     * ({@link #getInterfacePacer}, {@link #update(long, int)}).
     *
     * @param milliseconds the time since the last frame
     */
    public void update(long milliseconds) {
        this.update(milliseconds, this.interfacePacer.update(milliseconds, COUNTED_TICK));
    }

    /**
     * Updates the screen for the time since the last frame and the interface ticks due since, in the default order of its steps: plays the
     * effects of the session's ticks ({@link #playEffects}), updates the parts ({@link #updateParts(long, int)}), shows or hides the placement
     * footprint ({@link #updatePlacement}) and shows the cursor ({@link #updateCursor}). A game that orders the steps around its own playback, for
     * example plays the effects after work of its own, or takes over a step, for example with a placement preview of its own, calls the other
     * steps itself in its order instead. A game whose interface ticks run on a clock of its own passes their count here.
     *
     * @param milliseconds   the time since the last frame
     * @param interfaceTicks the number of interface ticks due since the last frame
     * @throws IllegalArgumentException if the number of interface ticks is negative
     */
    public void update(long milliseconds, int interfaceTicks) {
        checkInterfaceTicks(interfaceTicks);

        this.playEffects();
        this.updateParts(milliseconds, interfaceTicks);
        this.updatePlacement();
        this.updateCursor();
    }

    /**
     * Plays the effects the session's ticks submitted since the last play step, outside the ticks
     * ({@link org.fogofwarlabs.sc4j.engine.simulation.TickEffects#play()}), so the producers that started waiting reach the notices: the first
     * step of {@link #update(long, int)}.
     */
    public void playEffects() {
        this.simulation.getEffects().play();
    }

    /**
     * Updates the screen's parts for the time since the last frame and the interface ticks its interface pacer counts for that time
     * ({@link #getInterfacePacer}, {@link #updateParts(long, int)}).
     *
     * @param milliseconds the time since the last frame
     */
    public void updateParts(long milliseconds) {
        this.updateParts(milliseconds, this.interfacePacer.update(milliseconds, COUNTED_TICK));
    }

    /**
     * Updates the screen's parts for the time since the last frame and the interface ticks due since, the second step of
     * {@link #update(long, int)}: keeps the selection current, moves the camera once per interface tick ({@link CameraDriver#updateTick}) and
     * then for the time ({@link CameraDriver#update}) with the position of the screen's pointer for the edge scroll ({@link #getPointer}), runs
     * the timed visuals of the world view's layers ({@link WorldView#update}), moves the minimap's time on, shows the viewed player on a resource
     * or selection display that took its role since, refreshes the command display from its source when the selection changed, the game
     * advanced or another display took the role, tells the listener of a producer that starts waiting, moves the message display's time on and
     * applies the theme of its theme table.
     *
     * @param milliseconds   the time since the last frame
     * @param interfaceTicks the number of interface ticks due since the last frame
     * @throws IllegalArgumentException if the number of interface ticks is negative
     */
    public void updateParts(long milliseconds, int interfaceTicks) {
        checkInterfaceTicks(interfaceTicks);

        Player player = this.view.getLocalPlayer();
        ThemeTable table = this.themes;
        MinimapDisplay minimap = this.hud.getMinimapDisplay();
        MessageDisplay messages = this.hud.getMessageDisplay();

        this.selection.update();

        float pointerX = this.pointer.getPointerX();
        float pointerY = this.pointer.getPointerY();
        boolean dragging = this.selection.getDrag().isDragging();

        for (int tick = 0; tick < interfaceTicks; tick++) {
            this.cameraDriver.updateTick(pointerX, pointerY, dragging);
        }

        this.cameraDriver.update(milliseconds, pointerX, pointerY, dragging);
        this.worldView.update(milliseconds, interfaceTicks);

        if (minimap != null) {
            minimap.update(milliseconds);
        }

        this.showViewedPlayer();
        this.updateCommandCard(player);
        this.notices.update();

        if (messages != null) {
            messages.update(milliseconds);
        }

        if (table != null) {
            this.applyTheme(this.findTheme(table));
        }
    }

    /**
     * Shows the placement footprint while the pending action waits for a building's site, with the action's builder, and hides it otherwise:
     * the third step of {@link #update(long, int)}.
     */
    public void updatePlacement() {
        CommandAction pending = this.issuer.getPendingAction();
        UnitType placed = pending != null ? pending.findPlacementType() : null;
        Unit builder = pending != null && placed != null ? pending.findPlacementBuilder(this.issuer) : null;

        if (placed != null) {
            if (this.placement.getType() != placed || this.placement.findBuilder() != builder) {
                this.placement.show(placed, builder);
            }
        } else if (this.placement.isShown()) {
            this.placement.hide();
        }
    }

    /**
     * Shows the cursor of the pointer's cursor context ({@link #getCursorResolver}) with the order type of the pending action on the screen's
     * cursor presenter, while it has one ({@link #setCursor}): the last step of {@link #update(long, int)}.
     */
    public void updateCursor() {
        CursorPresenter presenter = this.cursor;
        CommandAction pending = this.issuer.getPendingAction();

        if (presenter != null) {
            presenter.show(this.cursorResolver.findContext(), pending != null ? pending.findOrderType() : null);
        }
    }

    /**
     * Lays the screen out on a canvas of a size without drawing: gives the camera the size as its screen size, lays the HUD out, gives the camera
     * the edges the HUD covers as its view insets ({@link Camera#setViewInsets}), places the waiting dialog at the centre of the free part and
     * the shown placement footprint at the screen's pointer ({@link #getPointer}). {@link #drawContent} runs it before it draws; a game whose own
     * renderer draws the world and the HUD (for example parts that show through {@link HudArea}s) runs it at each frame instead and draws from the
     * camera and the bounds of the HUD's parts.
     *
     * @param width  the width of the canvas in logical units
     * @param height the height of the canvas in logical units
     */
    public void layOut(int width, int height) {
        this.camera.setScreenSize(width, height);
        this.hud.layOut(width, height);
        this.camera.setViewInsets(this.hud.getViewInsetLeft(), this.hud.getViewInsetTop(),
                                  this.hud.getViewInsetRight(), this.hud.getViewInsetBottom());
        this.placeWaitingDialog(width, height);

        if (this.placement.isShown()) {
            this.placement.moveTo(this.pointer.getPointerX(), this.pointer.getPointerY());
        }
    }

    /**
     * Draws the screen into the framebuffer in the logical units of a surface: begins the canvas on the surface, draws the backdrop over the
     * whole framebuffer, the world view over all of it and the HUD over the world.
     *
     * @param surface the interface surface of the frame
     * @throws IOException if a world layer cannot read a resource it draws
     */
    public void draw(@NotNull UiSurface surface) throws IOException {
        this.canvas.begin(surface);

        try {
            this.drawContent(surface.getWidth(), surface.getHeight());
        } finally {
            this.canvas.end();
        }
    }

    /**
     * Draws the screen on a canvas that has begun, for a scene that draws more over it: lays the screen out ({@link #layOut}), then draws the
     * backdrop over the whole canvas, the world view over all of it and the HUD over the world.
     *
     * @param width  the width of the canvas in logical units
     * @param height the height of the canvas in logical units
     * @throws IOException if a world layer cannot read a resource it draws
     */
    public void drawContent(int width, int height) throws IOException {
        BoxStyle shownBackdrop = this.backdrop;

        this.layOut(width, height);

        if (shownBackdrop != null) {
            shownBackdrop.draw(this.canvas, 0, 0, width, height);
        } else {
            this.canvas.fillRectangle(0, 0, width, height, CLEAR_COLOR);
        }

        this.worldView.draw(this.camera.getTransform());
        this.hud.draw(this.canvas);
    }

    /**
     * Handles an input event through the screen's input route ({@link ScreenInput}); a HUD button the event pressed is told to the listener after
     * the route unless its action was refused, and an event that changed the selection, while units are selected, tells the listener that units
     * were selected.
     *
     * @param event the event
     * @return {@code true} if a part of the screen took the event, {@code false} otherwise
     */
    public boolean handleInput(@NotNull InputEvent event) {
        Selection selected = this.selection.getSelection();
        int changes = selected.getChangeCount();

        this.notices.beginEvent();

        boolean taken = this.input.handleInput(event);

        this.notices.endEvent();

        if (selected.getChangeCount() != changes && !selected.isEmpty()) {
            this.notices.reportSelection(selected.getUnits());
        }

        return taken;
    }

    /**
     * Hands an event to the issuer, the issuer's step of the screen's input route: every key event, and a pointer press while an action waits for
     * its target or of another button than the left one; an issuer action ends a running selection drag.
     *
     * @param event the event
     * @return {@code true} if the issuer took the event, {@code false} otherwise
     */
    public boolean handleIssuerInput(@NotNull InputEvent event) {
        boolean pointerPress = event.getType() == InputEvent.Type.BUTTON_PRESSED;
        boolean translated = this.issuer.getPendingAction() != null || event.getButton() != PointerButton.LEFT;

        if ((event.isKeyEvent() || pointerPress && translated) && this.issuer.handleInput(event)) {
            this.selection.cancelDrag();

            return true;
        }

        return false;
    }

    /**
     * Hands a pointer event to the HUD, the HUD's step of the screen's input route: a pointer move updates the HUD's hover and goes on along the
     * route; other pointer events, the wheel and file drops end at a HUD widget. The HUD takes no keys: its keys are the issuer's hotkeys.
     *
     * @param event the event
     * @return {@code true} if the HUD took the event, {@code false} otherwise
     */
    public boolean handleHudInput(@NotNull InputEvent event) {
        if (event.getType() == InputEvent.Type.POINTER_MOVED) {
            this.hud.handleInput(event);

            return false;
        }

        return event.hasPosition() && this.hud.handleInput(event);
    }

    /**
     * Picks the target at a position of the screen, the target picker of the screen's command issuer: the minimap's map position, nothing on the
     * other HUD widgets, the snapped site while the placement footprint is shown (nothing where the game's placement rules do not take it), else
     * the selection's world target.
     *
     * @param x the logical column
     * @param y the logical row
     * @return the target, or {@code null} if the position shows no map (for example the HUD)
     */
    @Override
    public @Nullable CommandTarget pick(float x, float y) {
        MinimapDisplay minimap = this.hud.getMinimapDisplay();

        if (minimap != null && minimap.getWidget().isAt(x, y)) {
            return minimap.pick(x, y);
        }

        if (this.standardCursorResolver.isOverHud(x, y)) {
            return null;
        }

        if (this.placement.isShown()) {
            this.placement.moveTo(x, y);

            return this.placement.isBuildable() ? CommandTarget.at(this.placement.getCenterX(), this.placement.getCenterY()) : null;
        }

        return this.selection.getPicker().pick(x, y);
    }

    /**
     * Shows the viewed player on the resource display and as the selection display's overview player where the display is not the one the player
     * was last shown on, for example a display a game set after {@link #setViewedPlayer}.
     */
    private void showViewedPlayer() {
        ResourceDisplay resources = this.hud.getResourceDisplay();
        SelectionDisplay selected = this.hud.getSelectionDisplay();

        if (resources != null && resources != this.viewedResources) {
            resources.setViewedPlayer(this.viewedPlayer, this.viewedPlayerName);
        }

        if (selected != null && selected != this.viewedSelection) {
            selected.setOverviewPlayer(this.viewedPlayer);
        }

        this.viewedResources = resources;
        this.viewedSelection = selected;
    }

    /**
     * Asks the card source for the buttons of the selection when the selection changed, the game advanced or another command display took the role
     * since the last refresh, and shows them when their labels changed on the shown display.
     */
    private void updateCommandCard(@Nullable Player player) {
        CommandCardSource source = this.commandCardSource;
        CommandDisplay card = this.hud.getCommandDisplay();
        Selection selected = this.selection.getSelection();
        int changes = selected.getChangeCount();
        int time = this.view.getGameTime();

        if (card != this.commandCardDisplay) {
            this.commandCardDisplay = card;
            this.commandCardChanges = STALE_CARD;
            this.commandCardLabels.clear();
        }

        if (source == null || player == null || card == null || changes == this.commandCardChanges && time == this.commandCardTime) {
            return;
        }

        this.commandCardChanges = changes;
        this.commandCardTime    = time;

        List<Unit> units = selected.getUnits();
        List<CommandButton> buttons = units.isEmpty() ? List.of() : source.createButtons(player, units, card.getCellCount());

        if (this.hasLabels(buttons)) {
            return;
        }

        this.commandCardLabels.clear();

        for (CommandButton button : buttons) {
            this.commandCardLabels.add(button.getLabel());
        }

        card.setButtons(buttons);
    }

    /**
     * Checks whether buttons have the labels of the shown command card, in order.
     */
    private boolean hasLabels(@NotNull List<@NotNull CommandButton> buttons) {
        if (buttons.size() != this.commandCardLabels.size()) {
            return false;
        }

        for (int index = 0; index < buttons.size(); index++) {
            if (!buttons.get(index).getLabel().equals(this.commandCardLabels.get(index))) {
                return false;
            }
        }

        return true;
    }

    private @NotNull Theme findTheme(@NotNull ThemeTable themes) {
        Player local = this.view.getLocalPlayer();
        Player player = local != null ? local : this.viewedPlayer;

        return themes.findTheme(player != null ? this.view.getPlayerView(player).getFaction() : null);
    }

    /**
     * Applies a theme to the HUD, the waiting dialog, the world view's layers and the placement layer (also when the world view leaves it out),
     * with the screen's font where the theme has none; a theme applied already changes nothing.
     */
    private void applyTheme(@NotNull Theme theme) {
        WaitingDialog dialog = this.waitingDialog;

        if (this.appliedTheme == theme) {
            return;
        }

        Theme shown = theme.find(Widget.FONT) != null ? theme : theme.toBuilder().set(Widget.FONT, this.font).build();

        this.appliedTheme = theme;
        this.hud.setTheme(shown);

        for (WorldLayer layer : this.worldView.getLayers()) {
            layer.setTheme(shown);
        }

        if (!this.worldView.getLayers().contains(this.placement)) {
            this.placement.setTheme(shown);
        }

        if (dialog != null) {
            dialog.setTheme(shown);
        }
    }

    /**
     * Places the waiting dialog at the centre of the world the HUD leaves free and keeps it on the client's layer stack while the session waits;
     * opening it cancels the press the HUD holds, whose release goes to the dialog.
     */
    private void placeWaitingDialog(int width, int height) {
        WaitingDialog dialog = this.waitingDialog;

        if (dialog == null) {
            return;
        }

        dialog.placeAt((this.hud.getViewInsetLeft() + width - this.hud.getViewInsetRight()) / HALF,
                       (this.hud.getViewInsetTop() + height - this.hud.getViewInsetBottom()) / HALF);

        if (dialog.isWaiting() == this.layers.contains(dialog)) {
            return;
        }

        if (dialog.isWaiting()) {
            this.hud.cancelPress();
            this.layers.push(dialog);
        } else {
            this.layers.remove(dialog);
        }
    }

    /**
     * Disposes resources: stops hearing the simulation's production waits, takes the waiting dialog off the layer stack, closes the HUD's parts
     * (the minimap's uploaded image) and the colour terrain layer the screen created, which stops hearing the terrain.
     */
    @Override
    public void close() {
        WaitingDialog dialog = this.waitingDialog;
        TerrainLayer terrainLayer = this.standardTerrainLayer;

        IgnoreException.execute(
                () -> this.simulation.removeTickListener(this.waitListener),
                () -> {
                    if (dialog != null) {
                        this.layers.remove(dialog);
                    }
                },
                this.hud::close,
                () -> {
                    if (terrainLayer != null) {
                        terrainLayer.close();
                    }
                }
        );
    }
}
