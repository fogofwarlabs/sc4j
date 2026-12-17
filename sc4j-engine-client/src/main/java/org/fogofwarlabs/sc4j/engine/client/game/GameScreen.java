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
 * Shows a headless {@link GameSession} through its read-only {@link GameView} as the engine default in-game screen.
 * <p>
 * The screen is composed of parts, each a contract with an engine default that a mod replaces through {@link Builder}:
 * <ul>
 *     <li>the {@link CameraDriver} of the {@link Camera}, by default a {@link StandardCameraDriver};</li>
 *     <li>the {@link ScreenSelection}, by default a {@link StandardScreenSelection};</li>
 *     <li>the {@link CommandIssuer} of the local player, by default a {@link StandardCommandIssuer} with the screen as its target picker;</li>
 *     <li>the {@link WorldView}, by default the terrain, unit, selection, rally, placement and fog layers;</li>
 *     <li>the {@link HudLayer}, by default with the console plate, resource bar, minimap, selection panel and command card;</li>
 *     <li>the {@link ScreenNotices}, by default a {@link StandardScreenNotices};</li>
 *     <li>the {@link ScreenInput}, by default the pointer capture, the camera driver's keys, the issuer, the HUD and the selection in this
 *     order;</li>
 *     <li>the {@link ScreenPointer}, by default the input route;</li>
 *     <li>the {@link CursorResolver}, by default a {@link StandardCursorResolver}.</li>
 * </ul>
 * <p>
 * A network session shows the {@link WaitingDialog} on the client's layer stack while it waits for participants. A replay session has no local
 * player: the screen issues nothing and the HUD shows the viewed player ({@link #setViewedPlayer}).
 * <p>
 * Sizes, positions and pointer events are in the logical units of the canvas ({@link UiSurface}).
 */
public final class GameScreen implements TargetPicker, AutoCloseable {
    /**
     * The initial maximum of interface ticks per update of the interface pacer.
     */
    public static final int INTERFACE_MAXIMUM_TICKS_PER_UPDATE = 8;

    private static final int CLEAR_COLOR = 0x000000FF;
    private static final float HALF = 2;
    /**
     * The selection change count that refreshes the command card at the next update.
     */
    private static final int STALE_CARD = -1;
    /**
     * The tick of the interface pacer, which only counts the ticks.
     */
    private static final @NotNull BooleanSupplier COUNTED_TICK = () -> true;

    /**
     * Creates a part of a game screen while the screen is built.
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
     * Holds what a {@link PartFactory} creates its part from: the screen's context, its target picker and input steps, and the parts created before.
     * <p>
     * The parts are created in the order camera driver, selection, command issuer, placement layer, world view, HUD, notices and input route.
     * The target picker and the input steps act once the screen is built.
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
         * @return the engine texts of the run's locale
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
         * @return the screen as the target picker, which picks once the screen is built
         */
        public @NotNull TargetPicker getTargetPicker() {
            return this.screen;
        }

        /**
         * @return the issuer step of the input route ({@link GameScreen#handleIssuerInput})
         */
        public @NotNull InputHandler getIssuerStep() {
            return this.screen::handleIssuerInput;
        }

        /**
         * @return the HUD step of the input route ({@link GameScreen#handleHudInput})
         */
        public @NotNull InputHandler getHudStep() {
            return this.screen::handleHudInput;
        }

        /**
         * Returns the camera driver.
         *
         * @return the camera driver
         * @throws IllegalStateException if the camera driver is not created yet
         */
        public @NotNull CameraDriver getCameraDriver() {
            return requirePart(this.screen.cameraDriver, "camera driver");
        }

        /**
         * Returns the selection part.
         *
         * @return the selection part
         * @throws IllegalStateException if the selection part is not created yet
         */
        public @NotNull ScreenSelection getScreenSelection() {
            return requirePart(this.screen.selection, "selection");
        }

        /**
         * Returns the command issuer.
         *
         * @return the command issuer
         * @throws IllegalStateException if the command issuer is not created yet
         */
        public @NotNull CommandIssuer getIssuer() {
            return requirePart(this.screen.issuer, "command issuer");
        }

        /**
         * Returns the placement layer.
         *
         * @return the placement layer
         * @throws IllegalStateException if the placement layer is not created yet
         */
        public @NotNull PlacementLayer getPlacement() {
            return requirePart(this.screen.placement, "placement layer");
        }

        /**
         * Returns the world view.
         *
         * @return the world view
         * @throws IllegalStateException if the world view is not created yet
         */
        public @NotNull WorldView getWorldView() {
            return requirePart(this.screen.worldView, "world view");
        }

        /**
         * Returns the HUD layer.
         *
         * @return the HUD layer
         * @throws IllegalStateException if the HUD layer is not created yet
         */
        public @NotNull HudLayer getHud() {
            return requirePart(this.screen.hud, "HUD layer");
        }

        /**
         * Returns the notices.
         *
         * @return the notices
         * @throws IllegalStateException if the notices are not created yet
         */
        public @NotNull ScreenNotices getNotices() {
            return requirePart(this.screen.notices, "notices");
        }
    }

    /**
     * Builds {@link GameScreen} instances.
     * <p>
     * Every part that the mod does not supply is the engine default.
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
         * @param layers     the client's layer stack, whose pointer capture holds the screen's drags and which shows the waiting dialog
         * @param font       the font of the HUD texts
         * @param projection the projection of the camera the screen creates, unused with a camera set by {@link #setCamera}
         * @param names      the shown names of the content
         * @param locale     the run's locale, the language of the engine HUD texts
         */
        public Builder(@NotNull GameSession session, @NotNull GameView view,
                       @NotNull Canvas canvas, @NotNull UiLayerStack layers, @NotNull Font font,
                       @NotNull WorldProjection projection,
                       @NotNull ContentNames names, @NotNull Locale locale) {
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
         * Sets the terrain layer of the engine world view, drawn first.
         * <p>
         * The caller closes a layer that holds resources.
         *
         * @param terrainLayer the layer, or {@code null} for the colour {@link TerrainLayer}
         * @return this instance for chaining
         */
        public @NotNull Builder setTerrainLayer(@Nullable WorldLayer terrainLayer) {
            this.terrainLayer = terrainLayer;

            return this;
        }

        /**
         * Sets the unit layer of the engine world view, drawn over the terrain.
         * <p>
         * The caller closes a layer that holds resources.
         *
         * @param unitLayer the layer, or {@code null} for the footprint {@link UnitLayer}
         * @return this instance for chaining
         */
        public @NotNull Builder setUnitLayer(@Nullable WorldLayer unitLayer) {
            this.unitLayer = unitLayer;

            return this;
        }

        /**
         * Sets the camera of the world view.
         * <p>
         * The screen moves the camera, sets its screen size and view insets at each layout and does not close it. Its projection and map size
         * replace the builder's projection and the view's map size.
         *
         * @param camera the camera, or {@code null} for a camera of the builder's projection over the view's map, which the screen creates
         * @return this instance for chaining
         */
        public @NotNull Builder setCamera(@Nullable Camera camera) {
            this.camera = camera;

            return this;
        }

        /**
         * Sets the factory of the camera driver.
         *
         * @param factory the factory, or {@code null} for the {@link StandardCameraDriver} at a {@link ContinuousScrollRate} on the arrow keys
         * @return this instance for chaining
         */
        public @NotNull Builder setCameraDriver(@Nullable PartFactory<CameraDriver> factory) {
            this.cameraDriverFactory = factory;

            return this;
        }

        /**
         * Sets the factory of the selection part.
         *
         * @param factory the factory, or {@code null} for the {@link StandardScreenSelection}
         * @return this instance for chaining
         */
        public @NotNull Builder setSelection(@Nullable PartFactory<ScreenSelection> factory) {
            this.selectionFactory = factory;

            return this;
        }

        /**
         * Sets the factory of the command issuer.
         * <p>
         * The screen sets the issuer's refusal listener to its notices.
         *
         * @param factory the factory, or {@code null} for the {@link StandardCommandIssuer} with the screen as its target picker
         * @return this instance for chaining
         */
        public @NotNull Builder setIssuer(@Nullable PartFactory<CommandIssuer> factory) {
            this.issuerFactory = factory;

            return this;
        }

        /**
         * Sets the factory of the world view.
         * <p>
         * The factory may include the placement layer ({@link PartContext#getPlacement}). A factory replaces the terrain and unit layers set on
         * the builder, and the screen creates no colour terrain layer.
         *
         * @param factory the factory, or {@code null} for the engine world view
         * @return this instance for chaining
         */
        public @NotNull Builder setWorldView(@Nullable PartFactory<WorldView> factory) {
            this.worldViewFactory = factory;

            return this;
        }

        /**
         * Sets the factory of the HUD layer.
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
         * Sets the factory of the input route.
         * <p>
         * The route may hold the screen's steps {@link PartContext#getIssuerStep} and {@link PartContext#getHudStep}.
         *
         * @param factory the factory, or {@code null} for the engine route
         * @return this instance for chaining
         */
        public @NotNull Builder setInput(@Nullable PartFactory<ScreenInput> factory) {
            this.inputFactory = factory;

            return this;
        }

        /**
         * Sets the pointer whose position the screen's parts follow.
         * <p>
         * The input route still hands the events their own positions.
         *
         * @param pointer the pointer, or {@code null} for the input route's last moved position
         * @return this instance for chaining
         */
        public @NotNull Builder setPointer(@Nullable ScreenPointer pointer) {
            this.pointer = pointer;

            return this;
        }


        /**
         * Builds a {@link GameScreen} instance of the builder's context and parts.
         * <p>
         * The screen uploads nothing until it draws.
         *
         * @return the created {@link GameScreen} instance
         */
        public @NotNull GameScreen build() {
            return new GameScreen(this);
        }
    }


    /**
     * Creates a part by the mod's factory if set, else by the engine default.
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
     * Creates the engine world view: terrain, units (footprints without a unit layer), selection, rally points, placement and fog.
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
     * Creates the engine HUD in the screen's font: console plate, resource bar, minimap, selection panel and command card.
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
     * Creates the engine input route: pointer capture, camera driver keys, issuer, HUD and selection.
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
     * @return the engine texts of the run's locale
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
     * Returns the pacer that counts the interface ticks of each {@link #update(long)} from the frame time.
     * <p>
     * It starts at the game's tick rate with at most {@value #INTERFACE_MAXIMUM_TICKS_PER_UPDATE} ticks per update.
     *
     * @return the pacer of the interface ticks
     */
    public @NotNull SimulationPacer getInterfacePacer() {
        return this.interfacePacer;
    }

    /**
     * @return the driver of the camera by the player's input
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
     * Sets the most units the selection of the {@link StandardScreenSelection} holds.
     *
     * @param capacity the most units, or {@link OrderedSelection#UNBOUNDED_CAPACITY}
     * @throws IllegalArgumentException if the capacity is not positive
     * @throws IllegalStateException    if the screen has a selection part of the mod's own
     */
    public void setSelectionCapacity(int capacity) {
        if (!(this.selection instanceof StandardScreenSelection standard)) {
            throw Exceptions.newIllegalStateException("A selection part of the game's own keeps its own capacity.");
        }

        standard.getSelection().setCapacity(capacity);
    }

    /**
     * @return the selection part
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
     * @return the world view the screen draws through the camera
     */
    public @NotNull WorldView getWorldView() {
        return this.worldView;
    }

    /**
     * @return the placement footprint, which follows the pointer while it is shown
     */
    public @NotNull PlacementLayer getPlacement() {
        return this.placement;
    }

    /**
     * @return the HUD layer, which the screen draws over the world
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
     * @return the input route of the screen
     */
    public @NotNull ScreenInput getInput() {
        return this.input;
    }

    /**
     * @return the pointer whose position the screen's parts follow, the input route unless the builder set one
     */
    public @NotNull ScreenPointer getPointer() {
        return this.pointer;
    }

    /**
     * @return the finder of the pointer's cursor context
     */
    public @NotNull CursorResolver getCursorResolver() {
        return this.cursorResolver;
    }

    /**
     * Sets the finder of the pointer's cursor context.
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
     * Sets the box drawn over the whole screen under the world view.
     *
     * @param backdrop the box, or {@code null} for black
     */
    public void setBackdrop(@Nullable BoxStyle backdrop) {
        this.backdrop = backdrop;
    }

    /**
     * Sets the player that the resource display and the selection display's overview show while the session has no local player.
     * <p>
     * A display set later shows the player from the next update. With a theme table ({@link #setThemes}) the HUD takes the theme of the
     * player's faction.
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
     * Sets the command display's buttons and the action of a right press on the map.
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
     * Sets the source of the command display's buttons and the action of a right press on the map.
     * <p>
     * Each update asks the source for the buttons of the local player's selection when the selection, the game time or the command display
     * changed, and shows them when their labels changed.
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
     * Sets the theme of the HUD, the waiting dialog and the world layers and drops the theme table.
     * <p>
     * A theme without a font takes the screen's font.
     *
     * @param theme the theme
     */
    public void setTheme(@NotNull Theme theme) {
        this.themes = null;
        this.applyTheme(theme);
    }

    /**
     * Sets the table that chooses the theme by the faction of the local player, else of the viewed player, and applies its choice.
     * <p>
     * The choice is applied again at every update. A theme without a font takes the screen's font.
     *
     * @param themes the theme table
     */
    public void setThemes(@NotNull ThemeTable themes) {
        this.themes = themes;
        this.applyTheme(this.findTheme(themes));
    }

    /**
     * Sets the presenter of the pointer's cursor, such as {@link CursorController}, which {@link #updateCursor} tells the cursor context.
     *
     * @param cursor the presenter, or {@code null} to leave the pointer alone
     */
    public void setCursor(@Nullable CursorPresenter cursor) {
        this.cursor = cursor;
    }

    /**
     * Sets the listener of the HUD's button presses, selections, refused actions and waiting producers.
     *
     * @param listener the listener, or {@code null} for none
     */
    public void setListener(@Nullable HudListener listener) {
        this.notices.setListener(listener);
    }


    /**
     * Registers the screen's slash commands: those of the camera driver.
     *
     * @param registry the registry of the client's commands
     */
    public void registerCommands(@NotNull ConsoleCommandRegistry registry) {
        this.cameraDriver.registerCommands(registry);
    }

    /**
     * Updates the screen for the time since the last frame with the interface ticks its interface pacer counts for that time.
     *
     * @param milliseconds the time since the last frame in milliseconds
     */
    public void update(long milliseconds) {
        this.update(milliseconds, this.interfacePacer.update(milliseconds, COUNTED_TICK));
    }

    /**
     * Updates the screen for the time since the last frame and the interface ticks due since.
     * <p>
     * Runs {@link #playEffects}, {@link #updateParts(long, int)}, {@link #updatePlacement} and {@link #updateCursor} in this order. A mod may
     * call these steps itself instead.
     *
     * @param milliseconds   the time since the last frame in milliseconds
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
     * Plays the effects that the session's ticks submitted since the last play step, the first step of {@link #update(long, int)}.
     */
    public void playEffects() {
        this.simulation.getEffects().play();
    }

    /**
     * Updates the screen's parts for the time since the last frame with the interface ticks its interface pacer counts for that time.
     *
     * @param milliseconds the time since the last frame in milliseconds
     */
    public void updateParts(long milliseconds) {
        this.updateParts(milliseconds, this.interfacePacer.update(milliseconds, COUNTED_TICK));
    }

    /**
     * Updates the screen's parts for the time since the last frame and the interface ticks due since, the second step of
     * {@link #update(long, int)}.
     * <p>
     * Updates the selection, the camera driver once per interface tick and once for the time, the world view, the minimap, the viewed player,
     * the command card, the notices, the message display and the theme of the theme table.
     *
     * @param milliseconds   the time since the last frame in milliseconds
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
     * Shows the placement footprint while the pending action waits for a building's site and hides it otherwise, the third step of
     * {@link #update(long, int)}.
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
     * Shows the pointer's cursor context with the order type of the pending action on the cursor presenter, if set, the last step of
     * {@link #update(long, int)}.
     */
    public void updateCursor() {
        CursorPresenter presenter = this.cursor;
        CommandAction pending = this.issuer.getPendingAction();

        if (presenter != null) {
            presenter.show(this.cursorResolver.findContext(), pending != null ? pending.findOrderType() : null);
        }
    }

    /**
     * Lays the screen out on a canvas of a size without drawing.
     * <p>
     * Sets the camera's screen size and view insets, lays the HUD out, places the waiting dialog and moves a shown placement footprint to the
     * pointer. {@link #drawContent} calls it before drawing.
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
     * Draws the screen into the framebuffer in the logical units of a surface: the backdrop, the world view and the HUD.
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
     * Lays the screen out and draws it on a begun canvas: the backdrop, the world view and the HUD.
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
     * Handles an input event through the screen's input route and reports the HUD press and a changed, non-empty selection to the notices.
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
     * Hands a key event, or a pointer press while an action is pending or of a button other than the left one, to the issuer.
     * <p>
     * An event the issuer takes cancels the selection drag.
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
     * Hands an event with a position to the HUD.
     * <p>
     * A pointer move updates the HUD's hover and is never taken. The HUD takes no key events.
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
     * Shows the viewed player on the resource display and the selection display's overview if the display changed since it was last shown.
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
     * Asks the card source for the buttons of the selection when the selection, the game time or the command display changed, and shows them
     * when their labels changed.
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
     * Applies a theme with the screen's font as fallback to the HUD, the waiting dialog, the world layers and the placement layer, unless it is
     * applied already.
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
     * Places the waiting dialog at the center of the free view and keeps it on the layer stack while the session waits.
     * <p>
     * Pushing the dialog cancels the HUD's held press.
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
     * Disposes resources.
     * <p>
     * Removes the production wait listener and the waiting dialog, and closes the HUD and the colour terrain layer the screen created. A camera
     * and world layers given by the mod stay open.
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
