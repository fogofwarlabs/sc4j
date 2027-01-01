package org.fogofwarlabs.sc4j.engine.client.game;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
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
import org.fogofwarlabs.sc4j.engine.client.input.*;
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
import org.fogofwarlabs.sc4j.engine.event.PresentationEventBus;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.SessionStatus;
import org.fogofwarlabs.sc4j.engine.session.SimulationPacer;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.StatePart;
import org.fogofwarlabs.sc4j.engine.simulation.TickListener;
import org.fogofwarlabs.sc4j.engine.state.snapshot.LocalSnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.engine.visibility.Sighting;
import org.fogofwarlabs.sc4j.engine.visibility.SightingMemory;
import org.fogofwarlabs.sc4j.engine.visibility.VisibilitySystem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

/**
 * Shows a headless {@link GameSession} through its read-only {@link GameView} as the engine default in-game screen.
 * <p>
 * The screen is composed of parts, each a contract with an engine default that a mod replaces through {@link Builder}:
 * <ul>
 *     <li>the {@link CameraDriver} of the {@link Camera}, by default a {@link StandardCameraDriver};</li>
 *     <li>the {@link ScreenSelection}, by default a {@link StandardScreenSelection};</li>
 *     <li>the {@link CommandIssuer} of the local player, by default a {@link StandardCommandIssuer} with the screen as its target picker;</li>
 *     <li>the {@link PlacementLayer}, by default one that shows the queued sites of the selection;</li>
 *     <li>the {@link WorldView}, by default the terrain, unit, selection, rally, placement and fog layers ({@link #createStandardWorldLayers});</li>
 *     <li>the {@link HudLayer}, by default with the console plate, resource bar, minimap, selection panel and command card;</li>
 *     <li>the {@link WaitingDialog} of a network session, by default in the screen's font, unless it is off
 *     ({@link Builder#setWaitingDialogShown});</li>
 *     <li>the {@link ScreenNotices}, by default a {@link StandardScreenNotices};</li>
 *     <li>the {@link ScreenInput}, by default the pointer capture, the camera driver's keys, the issuer, the HUD and the selection in this
 *     order;</li>
 *     <li>the {@link ScreenPointer}, by default the input route;</li>
 *     <li>the {@link CursorResolver}, by default a {@link StandardCursorResolver}.</li>
 * </ul>
 * <p>
 * A network session shows the waiting dialog on the client's layer stack while it waits for participants. A replay session has no local
 * player: the screen issues nothing. The HUD's resources and overview show the view's viewed player ({@link GameView#findViewedPlayer()}) by
 * the screen's player names ({@link #setPlayerNames}). With the settings of a sighting memory ({@link Builder#setSightingMemory}) the screen
 * keeps what the viewed player last saw ({@link #findSightingMemory()}) and sets it on the world view ({@link WorldLayer#setSightingMemory}),
 * whose unit layers draw it under the fog, and a target picked on a remembered unit is its seen position.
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
     * The name of the sighting memory among the local snapshot parts of the session's game.
     */
    private static final @NotNull String SIGHTING_PART = "screen sighting memory";

    /**
     * Tells the screen's notices of the refused actions of the command issuer.
     */
    private final class RefusalNotices implements CommandIssuer.Listener {
        /**
         * Called when an action the player tries to run is refused.
         *
         * @param refusal the refused verdict
         */
        @Override
        public void onCommandRefused(@NotNull ActionVerdict refusal) {
            GameScreen.this.notices.reportRefusal(refusal);
        }
    }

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
     * The parts are created in the order camera driver, selection, command issuer, placement layer, world view, HUD, waiting dialog, notices and
     * input route. The target picker and the input steps act once the screen is built.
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
         * @return the presentation bus of the shown session that the parts subscribe to ({@link Builder#setPresentationEvents}), or
         *         {@code null} if the screen has none
         */
        public @Nullable PresentationEventBus findPresentationEvents() {
            return this.screen.presentationEvents;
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
         * @return the engine HUD texts in the screen's locale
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

        private @Nullable PresentationEventBus presentationEvents;

        private @NotNull TerrainColors terrainColors;
        private @Nullable WorldLayer terrainLayer;
        private @Nullable WorldLayer unitLayer;
        private boolean damagedUnitBarsShown;

        private @Nullable Camera camera;
        private @Nullable PartFactory<CameraDriver> cameraDriverFactory;
        private @Nullable PartFactory<ScreenSelection> selectionFactory;
        private @Nullable PartFactory<CommandIssuer> issuerFactory;
        private @Nullable PartFactory<PlacementLayer> placementFactory;
        private @Nullable PartFactory<WorldView> worldViewFactory;
        private @Nullable PartFactory<HudLayer> hudFactory;
        private boolean waitingDialogShown;
        private @Nullable PartFactory<WaitingDialog> waitingDialogFactory;
        private @Nullable PartFactory<ScreenNotices> noticesFactory;
        private @Nullable PartFactory<ScreenInput> inputFactory;
        private @Nullable ScreenPointer pointer;

        private SightingMemory.@Nullable Builder sightingMemory;

        /**
         * Creates a {@link Builder} instance with the default terrain colours, the colour terrain layer, the shape unit layer and the engine
         * parts.
         *
         * @param session    the session the screen shows
         * @param view       the read-only view of the session's game
         * @param canvas     the canvas the screen draws on
         * @param layers     the client's layer stack, whose pointer capture holds the screen's drags and which shows the waiting dialog
         * @param font       the font of the HUD texts
         * @param projection the projection of the camera the screen creates, unused with a camera set by {@link #setCamera}
         * @param names      the shown names of the content
         * @param locale     the first locale of the engine HUD texts, changed by {@link GameScreen#setLocale}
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

            this.presentationEvents = null;

            this.terrainColors        = new TerrainColors();
            this.terrainLayer         = null;
            this.unitLayer            = null;
            this.damagedUnitBarsShown = false;

            this.camera               = null;
            this.cameraDriverFactory  = null;
            this.selectionFactory     = null;
            this.issuerFactory        = null;
            this.placementFactory     = null;
            this.worldViewFactory     = null;
            this.hudFactory           = null;
            this.waitingDialogShown   = true;
            this.waitingDialogFactory = null;
            this.noticesFactory       = null;
            this.inputFactory         = null;
            this.pointer              = null;

            this.sightingMemory = null;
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
         * @param terrainLayer the layer, or {@code null} for the colour {@link GroundLayer}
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
         * @param unitLayer the layer, or {@code null} for the shapes and projectile dots of {@link UnitLayer#createStandardView}
         * @return this instance for chaining
         */
        public @NotNull Builder setUnitLayer(@Nullable WorldLayer unitLayer) {
            this.unitLayer = unitLayer;

            return this;
        }

        /**
         * Sets whether the engine selection layer also draws the bars of the damaged units that are not selected
         * ({@link SelectionLayer#setDamagedUnitBarsShown}). The default unit layer always shows them.
         *
         * @param damagedUnitBarsShown {@code true} to draw the bars of damaged units, {@code false} to draw the bars of selected units only
         * @return this instance for chaining
         */
        public @NotNull Builder setDamagedUnitBarsShown(boolean damagedUnitBarsShown) {
            this.damagedUnitBarsShown = damagedUnitBarsShown;

            return this;
        }

        /**
         * Sets the presentation bus that the screen's parts subscribe to ({@link PartContext#findPresentationEvents()}). Its owner attaches it to
         * the simulation of the session and closes the subscriptions of the parts it creates; the screen neither attaches nor detaches it.
         *
         * @param events the presentation bus, or {@code null} for none, the default
         * @return this instance for chaining
         */
        public @NotNull Builder setPresentationEvents(@Nullable PresentationEventBus events) {
            this.presentationEvents = events;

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
         * The screen adds its notices as a listener of the issuer's refusals.
         *
         * @param factory the factory, or {@code null} for the {@link StandardCommandIssuer} with the screen as its target picker
         * @return this instance for chaining
         */
        public @NotNull Builder setIssuer(@Nullable PartFactory<CommandIssuer> factory) {
            this.issuerFactory = factory;

            return this;
        }

        /**
         * Sets the factory of the placement layer, which shows the footprint of a building while the pending action waits for its site.
         * <p>
         * The screen moves, shows and hides the layer and picks the site from it; the world view draws it where it includes it.
         *
         * @param factory the factory, or {@code null} for the engine {@link PlacementLayer} that shows the queued sites of the selection
         * @return this instance for chaining
         */
        public @NotNull Builder setPlacement(@Nullable PartFactory<PlacementLayer> factory) {
            this.placementFactory = factory;

            return this;
        }

        /**
         * Sets the factory of the world view.
         * <p>
         * The factory may include the placement layer ({@link PartContext#getPlacement}) and start from the engine layers
         * ({@link #createStandardWorldLayers}). A factory replaces the terrain and unit layers set on the builder, and the screen creates no colour
         * terrain layer.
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
         * Sets whether the screen of a network session has a waiting dialog. The default is {@code true}. A game that shows the wait for the other
         * participants with its own widgets sets {@code false}; the factory of the dialog ({@link #setWaitingDialog}) is then not called.
         *
         * @param waitingDialogShown {@code true} for a screen with the dialog, {@code false} for a screen without one
         * @return this instance for chaining
         */
        public @NotNull Builder setWaitingDialogShown(boolean waitingDialogShown) {
            this.waitingDialogShown = waitingDialogShown;

            return this;
        }

        /**
         * Sets the factory of the waiting dialog, created only for a network session ({@link GameSession#findNetworkStatus}).
         * <p>
         * The screen places the dialog at the center of the free view and keeps it on the layer stack while the session waits.
         *
         * @param factory the factory, or {@code null} for the engine {@link WaitingDialog} in the screen's font
         * @return this instance for chaining
         */
        public @NotNull Builder setWaitingDialog(@Nullable PartFactory<WaitingDialog> factory) {
            this.waitingDialogFactory = factory;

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
         * Sets the settings of the memory the screen keeps of what the viewed player last saw ({@link GameView#findViewedPlayer()}).
         * <p>
         * The screen builds a memory of the viewed player from the settings, updates it after each tick of the session's game and builds a new
         * one when the viewed player changes. It sets the memory on the world view ({@link WorldLayer#setSightingMemory}), whose engine unit
         * layers draw the sightings. A view without viewed player shows everything and has no memory, and so does a game without
         * {@link VisibilitySystem}. The memory is a local snapshot part of the game ({@link Game#getLocalParts()}): a restore brings back the
         * memory of the restored tick, or starts it again from the restored sight when the snapshot holds no memory of the viewed player.
         *
         * @param sightingMemory the settings, or {@code null} for no memory, the default
         * @return this instance for chaining
         */
        public @NotNull Builder setSightingMemory(SightingMemory.@Nullable Builder sightingMemory) {
            this.sightingMemory = sightingMemory;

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
     * Keeps the screen's sighting memory with the session's game: follows the viewed player and updates the memory after each tick, and holds the
     * memory in the local section of the game's state snapshots.
     */
    private final class SightingKeeper implements TickListener, LocalSnapshotContributor {
        private boolean restored;

        /**
         * Creates a {@link SightingKeeper} instance before any restore.
         */
        private SightingKeeper() {
            this.restored = false;
        }

        /**
         * Follows the viewed player and updates the sighting memory after a tick of the session's game.
         *
         * @param game the game in its state after the tick
         * @param tick the tick, {@code 0} for the first
         */
        @Override
        public void onTick(@NotNull Game game, int tick) {
            GameScreen.this.updateSightingMemory();
        }

        /**
         * Clears the sighting memory unless the restore read it back, then follows the viewed player and updates the memory from the restored
         * sight.
         *
         * @param game the game in its restored state
         * @param tick the tick that runs next
         */
        @Override
        public void onRestore(@NotNull Game game, int tick) {
            SightingMemory memory = GameScreen.this.sightingMemory;
            boolean read = this.restored;

            this.restored = false;

            if (memory != null && !read) {
                memory.clear();
            }

            GameScreen.this.updateSightingMemory();
        }

        /**
         * Writes whether the screen keeps a sighting memory, then its player and its sightings.
         *
         * @param writer the writer of the snapshot
         */
        @Override
        public void writeLocalSnapshot(@NotNull StateSnapshotWriter writer) {
            SightingMemory memory = GameScreen.this.sightingMemory;

            writer.writeBoolean(memory != null);

            if (memory != null) {
                writer.writePlayer(memory.getPlayer());
                memory.writeLocalSnapshot(writer);
            }
        }

        /**
         * Reads the sightings back into the sighting memory if it is the memory of the written player, else skips them.
         *
         * @param reader the reader of the snapshot
         * @throws IOException if the local section ends early or its values do not fit a sighting memory
         */
        @Override
        public void readLocalSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
            SightingMemory.Builder settings = GameScreen.this.sightingSettings;
            SightingMemory memory = GameScreen.this.sightingMemory;

            this.restored = false;

            if (!reader.readBoolean()) {
                return;
            }

            Player player = reader.readPlayer();

            if (player == null || settings == null) {
                throw Exceptions.newIOException("The state snapshot holds a sighting memory without player.");
            }

            if (memory != null && memory.getPlayer() == player) {
                memory.readLocalSnapshot(reader);

                this.restored = true;
            } else {
                settings.build(GameScreen.this.simulation.getGame(), player).readLocalSnapshot(reader);
            }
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

        return new StandardCommandIssuer(session.findLocalPlayer(), session.findCommandSink(), context.getScreenSelection().getSelection(),
                                         new KeyBindingTable<>(StandardCommandIssuer.COMPARED_MODIFIERS), context.getTargetPicker());
    }

    private static @NotNull PlacementLayer createStandardPlacement(@NotNull PartContext context) {
        GameView view = context.getView();

        return new PlacementLayer(context.getCanvas(), view, new WorldPicker(view, context.getCamera()), context.getScreenSelection().getSelection());
    }

    /**
     * Creates the layers of the engine world view in drawing order: terrain, units (shapes and projectile dots without a unit layer), selection
     * with the unit bars, rally points, placement and fog.
     * <p>
     * A world view factory ({@link Builder#setWorldView}) inserts, replaces or removes layers in the list and wraps it in a {@link WorldView}.
     * The caller closes a given layer that holds resources and the created {@link FogLayer}, which holds a texture from its first drawing.
     *
     * @param context              the context of the screen that is being built, with its selection and placement layer created
     * @param terrainLayer         the terrain layer, drawn first
     * @param unitLayer            the unit layer, or {@code null} for the shapes and projectile dots of {@link UnitLayer#createStandardView}
     * @param damagedUnitBarsShown whether the selection layer also draws the bars of damaged units that are not selected, always with no unit layer
     * @return the created layers, a new modifiable list
     * @throws IllegalStateException if the selection or the placement layer is not created yet
     */
    public static @NotNull List<@NotNull WorldLayer> createStandardWorldLayers(@NotNull PartContext context,
                                                                               @NotNull WorldLayer terrainLayer, @Nullable WorldLayer unitLayer,
                                                                               boolean damagedUnitBarsShown) {
        Canvas canvas = context.getCanvas();
        GameView view = context.getView();
        ScreenSelection selection = context.getScreenSelection();
        PlacementLayer placement = context.getPlacement();
        SelectionLayer selectionLayer = new SelectionLayer(canvas, view, selection.getSelection(), selection.getDrag());
        List<WorldLayer> worldLayers = new ArrayList<>();

        selectionLayer.setDamagedUnitBarsShown(damagedUnitBarsShown || unitLayer == null);

        worldLayers.add(terrainLayer);
        worldLayers.add(unitLayer != null ? unitLayer : UnitLayer.createStandardView(canvas, view));
        worldLayers.add(selectionLayer);
        worldLayers.add(new RallyLayer(canvas, view, selection.getSelection()));
        worldLayers.add(placement);
        worldLayers.add(new FogLayer(canvas, view));

        return worldLayers;
    }

    private static @Nullable FogLayer findFogLayer(@NotNull WorldView worldView) {
        List<WorldLayer> layers = worldView.getLayers();

        for (int index = layers.size() - 1; index >= 0; index--) {
            if (layers.get(index) instanceof FogLayer fogLayer) {
                return fogLayer;
            }
        }

        return null;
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
        created.setCommandDisplay(new CommandCard(view, context.getIssuer(), font, names, texts,
                                                  layout.getCommandColumns(), layout.getCommandRows()));

        return created;
    }

    private static @NotNull WaitingDialog createStandardWaitingDialog(@NotNull PartContext context, @NotNull SessionStatus network) {
        Font font = context.getFont();

        return new WaitingDialog(network, font, context.getTexts(), createFontTheme(font));
    }

    private static @NotNull ScreenNotices createStandardNotices(@NotNull PartContext context) {
        return new StandardScreenNotices(context.getTexts(), context.getNames());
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
        return new Theme.Builder().set(Widget.FONT, font).build();
    }

    private static void checkInterfaceTicks(int interfaceTicks) {
        if (interfaceTicks < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid interface tick count: {0}", interfaceTicks);
        }
    }


    private final @NotNull GameSession session;
    private final @NotNull GameView view;
    private final @NotNull Simulation simulation;
    private final @Nullable PresentationEventBus presentationEvents;

    private final @NotNull Canvas canvas;
    private final @NotNull UiLayerStack layers;
    private final @NotNull Font font;

    private final @NotNull ContentNames names;
    private final @NotNull HudTexts texts;

    private final @NotNull TerrainColors terrainColors;

    private final @NotNull Camera camera;

    private final @NotNull SimulationPacer interfacePacer;
    private final @NotNull FrameTime frameTime;
    private int frameGameTime;
    private boolean paused;
    private boolean timeJumped;

    private final @NotNull CameraDriver cameraDriver;
    private final @NotNull ScreenSelection selection;
    private final @NotNull CommandIssuer issuer;

    private final @NotNull PlacementLayer placement;
    private final @Nullable GroundLayer standardTerrainLayer;
    private final @NotNull WorldView worldView;
    private final @Nullable FogLayer standardFogLayer;

    private final @NotNull HudLayer hud;
    private final @Nullable WaitingDialog waitingDialog;
    private final @NotNull ScreenNotices notices;

    private final @NotNull RefusalNotices refusalNotices;

    private final @NotNull ScreenInput input;
    private final @NotNull ScreenPointer pointer;
    private final @NotNull StandardCursorResolver standardCursorResolver;

    private @Nullable BoxStyle backdrop;

    private @Nullable ThemeTable themes;
    private @Nullable Theme appliedTheme;

    private @Nullable CursorPresenter cursor;
    private @NotNull CursorResolver cursorResolver;

    private @NotNull Function<@NotNull Player, @NotNull String> playerNames;

    private @Nullable Player viewedPlayer;
    private @Nullable ResourceDisplay viewedResources;
    private @Nullable SelectionDisplay viewedSelection;

    private final SightingMemory.@Nullable Builder sightingSettings;
    private final @Nullable VisibilitySystem sightingVisibility;
    private final @Nullable SightingKeeper sightingKeeper;
    private @Nullable SightingMemory sightingMemory;

    private @Nullable CommandCardSource commandCardSource;

    private @Nullable CommandDisplay commandCardDisplay;
    private int commandCardChanges;
    private int commandCardTime;
    private @NotNull CommandPage commandCardPage;
    private final @NotNull List<@NotNull CommandButton> commandCardButtons;

    private @NotNull CommandPage commandPage;
    private int commandPageChanges;
    private boolean commandPageWaiting;

    private final @NotNull StatePart viewPart;

    private GameScreen(@NotNull Builder builder) {
        PartContext context = new PartContext(this);
        GameSession shownSession = builder.session;
        GameView shownView = builder.view;
        SessionStatus network = shownSession.findNetworkStatus();
        PartFactory<WorldView> worldViewFactory = builder.worldViewFactory;
        Camera givenCamera = builder.camera;
        ScreenPointer givenPointer = builder.pointer;
        VisibilitySystem sightingSystem = builder.sightingMemory != null ? shownSession.getGame().findSystem(VisibilitySystem.KEY) : null;
        GroundLayer standardTerrain = null;

        if (worldViewFactory == null) {
            WorldLayer givenTerrain = builder.terrainLayer;
            WorldLayer unitLayer = builder.unitLayer;
            boolean damagedUnitBarsShown = builder.damagedUnitBarsShown;
            WorldLayer terrainLayer;

            if (givenTerrain != null) {
                terrainLayer = givenTerrain;
            } else {
                standardTerrain = new GroundLayer(builder.canvas, shownView, builder.terrainColors);
                terrainLayer    = standardTerrain;
            }

            worldViewFactory = parts -> new WorldView(createStandardWorldLayers(parts, terrainLayer, unitLayer, damagedUnitBarsShown));
        }

        this.session            = shownSession;
        this.view               = shownView;
        this.simulation         = shownSession.getSimulation();
        this.presentationEvents = builder.presentationEvents;

        this.canvas = builder.canvas;
        this.layers = builder.layers;
        this.font   = builder.font;

        this.names = builder.names;
        this.texts = new HudTexts(builder.locale);

        this.terrainColors = builder.terrainColors;

        this.camera = givenCamera != null ? givenCamera : new Camera(builder.projection, shownView.getMapWidth(), shownView.getMapHeight());

        this.interfacePacer = new SimulationPacer(shownSession.getGame().getDefinition().getTickRate(), INTERFACE_MAXIMUM_TICKS_PER_UPDATE);
        this.frameTime      = new FrameTime();
        this.frameGameTime  = shownView.getGameTime();
        this.paused         = false;
        this.timeJumped     = false;

        this.cameraDriver = create(context, builder.cameraDriverFactory, GameScreen::createStandardCameraDriver);
        this.selection    = create(context, builder.selectionFactory, GameScreen::createStandardSelection);
        this.issuer       = create(context, builder.issuerFactory, GameScreen::createStandardIssuer);

        this.placement            = create(context, builder.placementFactory, GameScreen::createStandardPlacement);
        this.standardTerrainLayer = standardTerrain;
        this.worldView            = worldViewFactory.create(context);
        this.standardFogLayer     = builder.worldViewFactory == null ? findFogLayer(this.worldView) : null;

        this.hud           = create(context, builder.hudFactory, GameScreen::createStandardHud);
        this.waitingDialog = network != null && builder.waitingDialogShown
                             ? create(context, builder.waitingDialogFactory, parts -> createStandardWaitingDialog(parts, network))
                             : null;
        this.notices       = create(context, builder.noticesFactory, GameScreen::createStandardNotices);

        this.refusalNotices = new RefusalNotices();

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

        this.playerNames = player -> "";

        this.viewedPlayer    = null;
        this.viewedResources = null;
        this.viewedSelection = null;

        this.sightingSettings   = sightingSystem != null ? builder.sightingMemory : null;
        this.sightingVisibility = sightingSystem;
        this.sightingKeeper     = sightingSystem != null ? new SightingKeeper() : null;
        this.sightingMemory     = null;

        this.commandCardSource = null;

        this.commandCardDisplay = this.hud.findCommandDisplay();
        this.commandCardChanges = STALE_CARD;
        this.commandCardTime    = 0;
        this.commandCardPage    = CommandPage.ROOT;
        this.commandCardButtons = new ArrayList<>();

        this.commandPage        = CommandPage.ROOT;
        this.commandPageChanges = 0;
        this.commandPageWaiting = false;

        this.viewPart = this::saveView;

        this.issuer.addListener(this.refusalNotices);
        this.simulation.addStatePart(this.viewPart);

        if (this.sightingKeeper != null) {
            this.simulation.addTickListener(this.sightingKeeper);
            this.simulation.getGame().getLocalParts().add(SIGHTING_PART, this.sightingKeeper);
            this.followViewedPlayer();
        }

        this.hud.setCommanding(shownSession.findLocalPlayer() != null);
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
     * @return the presentation bus of the shown session that the screen's parts subscribe to ({@link Builder#setPresentationEvents}), or
     *         {@code null} if the screen has none
     */
    public @Nullable PresentationEventBus findPresentationEvents() {
        return this.presentationEvents;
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
     * @return the engine HUD texts in the screen's locale, which every engine part of the screen reads
     */
    public @NotNull HudTexts getTexts() {
        return this.texts;
    }

    /**
     * Sets the locale of the engine HUD texts ({@link HudTexts#setLocale}): the engine parts show the texts of the locale from the next
     * frame, and the next update asks the command card source for the buttons again.
     *
     * @param locale the locale
     */
    public void setLocale(@NotNull Locale locale) {
        this.texts.setLocale(locale);

        this.commandCardChanges = STALE_CARD;
        this.commandCardButtons.clear();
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
     * Returns the time of the last frame the parts step updated, which the world view's layers received ({@link WorldLayer#update}).
     *
     * @return the frame time, filled again every frame
     */
    public @NotNull FrameTime getFrameTime() {
        return this.frameTime;
    }

    /**
     * @return {@code true} if the frame time reports the shown game paused, {@code false} otherwise
     */
    public boolean isPaused() {
        return this.paused;
    }

    /**
     * Sets whether the frame time reports the shown game paused, from the next parts step on; its owner, such as the scene that paces the
     * game, sets it. A screen starts not paused.
     *
     * @param paused whether the game is paused
     */
    public void setPaused(boolean paused) {
        this.paused = paused;
    }

    /**
     * Reports that the time of the shown game jumped instead of running on, such as for a replay seek: the next parts step reports the jump in
     * the frame time ({@link FrameTime#hasJumped}). A game time that went back since the last parts step counts as a jump without a report.
     */
    public void reportTimeJump() {
        this.timeJumped = true;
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
     * @return the network waiting dialog of a session with a network status, or {@code null} for a local game, a replay and a screen without the
     *         dialog ({@link Builder#setWaitingDialogShown})
     */
    public @Nullable WaitingDialog findWaitingDialog() {
        return this.waitingDialog;
    }

    /**
     * @return the notices of the HUD's listeners
     */
    public @NotNull ScreenNotices getNotices() {
        return this.notices;
    }

    /**
     * Finds the memory of what the viewed player last saw, which the screen keeps with the builder's settings
     * ({@link Builder#setSightingMemory}).
     *
     * @return the memory of the viewed player, or {@code null} without settings or without viewed player
     */
    public @Nullable SightingMemory findSightingMemory() {
        return this.sightingMemory;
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
    public @Nullable BoxStyle findBackdrop() {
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
     * Sets the names the resource display shows for the viewed player ({@link ResourceDisplay#setViewedPlayer}). The display gets the name again at
     * the next update.
     *
     * @param playerNames the name of each player; by default every name is empty
     */
    public void setPlayerNames(@NotNull Function<@NotNull Player, @NotNull String> playerNames) {
        this.playerNames     = playerNames;
        this.viewedResources = null;
    }

    /**
     * Sets the command display's buttons and the action of a right press on the map.
     *
     * @param buttons       the buttons; a button that names its cell shows there, the others take the free cells row by row
     * @param defaultAction the action of a right press on the map, or {@code null} for none
     */
    public void setCommands(@NotNull List<@NotNull CommandButton> buttons, @Nullable CommandAction defaultAction) {
        CommandDisplay commands = this.hud.findCommandDisplay();

        if (commands != null) {
            commands.setButtons(buttons);
        }

        this.issuer.setDefaultAction(defaultAction);
    }

    /**
     * Sets the source of the command display's buttons and the action of a right press on the map.
     * <p>
     * Each update asks the source for the buttons of the local player's selection and the command display's open page when the selection, the
     * game time, the page or the command display changed, and shows them when the page or their labels or descriptions changed. The update
     * closes the open page when the selection changed since the page opened and when the action that waited for its target while the page was
     * open waits no longer; Escape closes it while no action waits ({@link #handleIssuerInput}). Setting a source closes the open page.
     *
     * @param source        the source, or {@code null} to keep the buttons set with {@link #setCommands}
     * @param defaultAction the action of a right press on the map, or {@code null} for none
     */
    public void setCommandCardSource(@Nullable CommandCardSource source, @Nullable CommandAction defaultAction) {
        CommandDisplay commands = this.hud.findCommandDisplay();

        this.commandCardSource  = source;
        this.commandCardChanges = STALE_CARD;
        this.commandCardButtons.clear();
        this.issuer.setDefaultAction(defaultAction);

        if (commands != null) {
            commands.closePage();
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
     * Adds a listener of the HUD's button presses, selections and refused actions, called after the listeners added before it.
     *
     * @param listener the listener
     */
    public void addListener(@NotNull HudListener listener) {
        this.notices.addListener(listener);
    }

    /**
     * Removes a listener of the HUD's button presses, selections and refused actions.
     *
     * @param listener the listener
     * @return {@code true} if the screen held the listener, {@code false} otherwise
     */
    public boolean removeListener(@NotNull HudListener listener) {
        return this.notices.removeListener(listener);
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
     * @param millis the time since the last frame in milliseconds
     */
    public void update(long millis) {
        this.update(millis, this.interfacePacer.update(millis, COUNTED_TICK));
    }

    /**
     * Updates the screen for the time since the last frame and the interface ticks due since.
     * <p>
     * Runs {@link #playEffects}, {@link #updateParts(long, int)}, {@link #updatePlacement} and {@link #updateCursor} in this order. A mod may
     * call these steps itself instead.
     *
     * @param millis         the time since the last frame in milliseconds
     * @param interfaceTicks the number of interface ticks due since the last frame
     * @throws IllegalArgumentException if the number of interface ticks is negative
     */
    public void update(long millis, int interfaceTicks) {
        checkInterfaceTicks(interfaceTicks);

        this.playEffects();
        this.updateParts(millis, interfaceTicks);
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
     * @param millis the time since the last frame in milliseconds
     */
    public void updateParts(long millis) {
        this.updateParts(millis, this.interfacePacer.update(millis, COUNTED_TICK));
    }

    /**
     * Updates the screen's parts for the time since the last frame and the interface ticks due since, the second step of
     * {@link #update(long, int)}.
     * <p>
     * Updates the selection, the camera driver once per interface tick and once for the time, the frame time and with it the world view, the
     * minimap, the sighting memory and the HUD of the viewed player, the command card, the notices, the message display and the theme of the
     * theme table.
     *
     * @param millis         the time since the last frame in milliseconds
     * @param interfaceTicks the number of interface ticks due since the last frame
     * @throws IllegalArgumentException if the number of interface ticks is negative
     */
    public void updateParts(long millis, int interfaceTicks) {
        checkInterfaceTicks(interfaceTicks);

        Player player = this.view.findLocalPlayer();
        ThemeTable table = this.themes;
        MinimapDisplay minimap = this.hud.findMinimapDisplay();
        MessageDisplay messages = this.hud.findMessageDisplay();

        this.selection.update();

        float pointerX = this.pointer.getPointerX();
        float pointerY = this.pointer.getPointerY();
        boolean dragging = this.selection.getDrag().isDragging();

        for (int tick = 0; tick < interfaceTicks; tick++) {
            this.cameraDriver.updateTick(pointerX, pointerY, dragging);
        }

        this.cameraDriver.update(millis, pointerX, pointerY, dragging);
        this.updateFrameTime(millis, interfaceTicks);
        this.worldView.update(this.frameTime);

        if (minimap != null) {
            minimap.update(millis);
        }

        this.followViewedPlayer();
        this.showViewedPlayer();
        this.updateCommandCard(player);
        this.notices.update();

        if (messages != null) {
            messages.update(millis);
        }

        if (table != null) {
            this.applyTheme(this.findTheme(table));
        }
    }

    /**
     * Fills the frame time: the time and interface ticks of the frame, the game ticks since the last parts step, the pause and the jump.
     */
    private void updateFrameTime(long millis, int interfaceTicks) {
        FrameTime time = this.frameTime;
        int gameTime = this.view.getGameTime();
        boolean jumped = this.timeJumped || gameTime < this.frameGameTime;

        time.setMillis(millis);
        time.setInterfaceTicks(interfaceTicks);
        time.setGameTicks(jumped ? 0 : gameTime - this.frameGameTime);
        time.setPaused(this.paused);
        time.setJumped(jumped);

        this.frameGameTime = gameTime;
        this.timeJumped    = false;
    }

    /**
     * Shows the placement footprint while the pending action waits for a building's site and hides it otherwise, the third step of
     * {@link #update(long, int)}.
     */
    public void updatePlacement() {
        CommandAction pending = this.issuer.findPendingAction();
        UnitType placed = pending != null ? pending.findPlacementType() : null;
        Unit builder = pending != null && placed != null ? pending.findPlacementBuilder(this.issuer) : null;

        if (placed != null) {
            if (this.placement.findType() != placed || this.placement.findBuilder() != builder) {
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
        CommandAction pending = this.issuer.findPendingAction();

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
     * Escape while no action is pending closes the command display's open page instead ({@link CommandDisplay#closePage}), whatever button
     * holds the key. An event the issuer takes cancels the selection drag.
     *
     * @param event the event
     * @return {@code true} if the issuer took the event or Escape closed a page, {@code false} otherwise
     */
    public boolean handleIssuerInput(@NotNull InputEvent event) {
        boolean pointerPress = event.getType() == InputEvent.Type.BUTTON_PRESSED;
        boolean translated = this.issuer.findPendingAction() != null || event.findButton() != PointerButton.LEFT;
        CommandDisplay card = this.hud.findCommandDisplay();

        if (event.isKeyDown() && event.getKey() == Key.ESCAPE && this.issuer.findPendingAction() == null && card != null && card.closePage()) {
            return true;
        }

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
     * the selection's world target; a world position on a unit of the sighting memory becomes the unit's seen position.
     *
     * @param x the logical column
     * @param y the logical row
     * @return the target, or {@code null} if the position shows no map (for example the HUD)
     */
    @Override
    public @Nullable CommandTarget pick(float x, float y) {
        MinimapDisplay minimap = this.hud.findMinimapDisplay();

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

        CommandTarget target = this.selection.getPicker().pick(x, y);
        SightingMemory memory = this.sightingMemory;
        Sighting sighting = memory != null && target != null && target.findUnit() == null ? memory.findSightingAt(target.getX(), target.getY()) : null;

        return sighting != null ? CommandTarget.at(sighting.getX(), sighting.getY()) : target;
    }

    /**
     * Shows the view's viewed player on the resource display and the selection display's overview if the player or the display changed since it
     * was last shown.
     */
    private void showViewedPlayer() {
        ResourceDisplay resources = this.hud.findResourceDisplay();
        SelectionDisplay selected = this.hud.findSelectionDisplay();
        Player viewed = this.view.findViewedPlayer();
        boolean changed = viewed != this.viewedPlayer;

        if (resources != null && (changed || resources != this.viewedResources)) {
            resources.setViewedPlayer(viewed, viewed != null ? this.playerNames.apply(viewed) : "");
        }

        if (selected != null && (changed || selected != this.viewedSelection)) {
            selected.setOverviewPlayer(viewed);
        }

        this.viewedPlayer    = viewed;
        this.viewedResources = resources;
        this.viewedSelection = selected;
    }

    /**
     * Builds a new sighting memory when the view's viewed player changed since the last one was built, sets it (or none) on the world view
     * ({@link WorldLayer#setSightingMemory}) and updates it from the current sight.
     */
    private void followViewedPlayer() {
        SightingMemory.Builder settings = this.sightingSettings;
        VisibilitySystem visibility = this.sightingVisibility;
        SightingMemory memory = this.sightingMemory;
        Player viewed = this.view.findViewedPlayer();

        if (settings == null || visibility == null || (memory != null ? memory.getPlayer() == viewed : viewed == null)) {
            return;
        }

        Game game = this.session.getGame();
        SightingMemory followed = viewed != null ? settings.build(game, viewed) : null;

        this.sightingMemory = followed;
        this.worldView.setSightingMemory(followed);

        if (followed != null) {
            followed.update(visibility);
        }
    }

    /**
     * Follows the viewed player and updates the sighting memory from the current sight.
     */
    private void updateSightingMemory() {
        VisibilitySystem visibility = this.sightingVisibility;

        this.followViewedPlayer();

        SightingMemory memory = this.sightingMemory;

        if (memory != null && visibility != null) {
            memory.update(visibility);
        }
    }

    /**
     * Closes the command display's open page when it is due ({@link #updateCommandPage}), then asks the card source for the buttons of the
     * selection and the open page when the selection, the game time, the page or the command display changed, and shows them when the selection,
     * the page or their labels or descriptions changed.
     */
    private void updateCommandCard(@Nullable Player player) {
        CommandCardSource source = this.commandCardSource;
        CommandDisplay card = this.hud.findCommandDisplay();
        Selection selected = this.selection.getSelection();
        int changes = selected.getChangeCount();
        int time = this.view.getGameTime();

        if (card != this.commandCardDisplay) {
            this.commandCardDisplay = card;
            this.commandCardChanges = STALE_CARD;
            this.commandCardButtons.clear();
        }

        CommandPage page = card != null ? this.updateCommandPage(card, changes) : CommandPage.ROOT;

        if (source == null || player == null || card == null ||
            changes == this.commandCardChanges && time == this.commandCardTime && page == this.commandCardPage) {
            return;
        }

        boolean turned = page != this.commandCardPage || changes != this.commandCardChanges;

        this.commandCardChanges = changes;
        this.commandCardTime    = time;
        this.commandCardPage    = page;

        List<Unit> units = selected.getUnits();
        List<CommandButton> buttons = units.isEmpty() ? List.of() : source.createButtons(player, units, card.getCellCount(), page);

        if (!turned && this.hasTexts(buttons)) {
            return;
        }

        this.commandCardButtons.clear();
        this.commandCardButtons.addAll(buttons);

        card.setButtons(buttons);
    }

    /**
     * Closes the command display's open page when the selection changed since the page opened and when the action that waited for its target
     * while the page was open waits no longer.
     *
     * @param card    the command display
     * @param changes the selection's change count
     * @return the open page afterwards
     */
    private @NotNull CommandPage updateCommandPage(@NotNull CommandDisplay card, int changes) {
        CommandPage page = card.getPage();
        boolean waiting = this.issuer.findPendingAction() != null;

        if (page != this.commandPage) {
            this.commandPage        = page;
            this.commandPageChanges = changes;
        } else if (page != CommandPage.ROOT && (changes != this.commandPageChanges || this.commandPageWaiting && !waiting)) {
            card.closePage();

            page = card.getPage();

            this.commandPage        = page;
            this.commandPageChanges = changes;
        }

        this.commandPageWaiting = waiting;

        return page;
    }

    /**
     * Checks whether buttons have the labels and descriptions of the shown command card, in order.
     */
    private boolean hasTexts(@NotNull List<@NotNull CommandButton> buttons) {
        if (buttons.size() != this.commandCardButtons.size()) {
            return false;
        }

        for (int index = 0; index < buttons.size(); index++) {
            CommandButton button = buttons.get(index);
            CommandButton shown = this.commandCardButtons.get(index);

            if (!button.getLabel().equals(shown.getLabel()) || !Objects.equals(button.findDescription(), shown.findDescription())) {
                return false;
            }
        }

        return true;
    }

    private @NotNull Theme findTheme(@NotNull ThemeTable themes) {
        Player local = this.view.findLocalPlayer();
        Player player = local != null ? local : this.view.findViewedPlayer();

        return themes.findTheme(player != null ? this.view.getPlayerView(player).findFaction() : null);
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
     * Saves the position and the zoom of the camera, the values of its driver, the selection, the pending action and the open page of the command
     * display. The restore ends a running selection drag.
     */
    private StatePart.@NotNull SavedValues saveView() {
        float x = this.camera.getX();
        float y = this.camera.getY();
        float zoom = this.camera.getZoom();
        StatePart.SavedValues scroll = this.cameraDriver.saveValues();
        StatePart.SavedValues selected = this.selection.getSelection().saveValues();
        StatePart.SavedValues pending = this.issuer.saveValues();
        StatePart.SavedValues page = this.saveCommandPage();

        return () -> {
            this.camera.setZoom(zoom);
            this.camera.moveTo(x, y);
            scroll.restore();

            this.selection.cancelDrag();
            selected.restore();
            pending.restore();
            page.restore();
        };
    }

    /**
     * Saves the open page of the command display and how often the selection changed since it opened. Restored after the selection.
     */
    private StatePart.@NotNull SavedValues saveCommandPage() {
        CommandDisplay shown = this.hud.findCommandDisplay();
        CommandPage open = shown != null ? shown.getPage() : CommandPage.ROOT;
        CommandPage followed = this.commandPage;
        int changes = this.selection.getSelection().getChangeCount() - this.commandPageChanges;
        boolean waiting = this.commandPageWaiting;

        return () -> {
            CommandDisplay card = this.hud.findCommandDisplay();

            if (card != null && card.getPage() != open) {
                card.openPage(open);
            }

            this.commandPage        = followed;
            this.commandPageChanges = this.selection.getSelection().getChangeCount() - changes;
            this.commandPageWaiting = waiting;
        };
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
     * Cancels the running selection drag, removes the issuer's refusal listener, the state part of the view, the sighting memory's tick
     * listener and local snapshot part, the world view's sighting memory and the waiting dialog, and closes the HUD and the colour terrain and fog
     * layers the screen created. A camera and world layers given by the mod stay open.
     */
    @Override
    public void close() {
        WaitingDialog dialog = this.waitingDialog;
        GroundLayer terrainLayer = this.standardTerrainLayer;
        FogLayer fogLayer = this.standardFogLayer;
        SightingKeeper keeper = this.sightingKeeper;

        IgnoreException.execute(
                this.selection::cancelDrag,
                () -> this.issuer.removeListener(this.refusalNotices),
                () -> this.simulation.removeStatePart(this.viewPart),
                () -> {
                    if (keeper != null) {
                        this.simulation.removeTickListener(keeper);
                        this.simulation.getGame().getLocalParts().remove(keeper);
                        this.worldView.setSightingMemory(null);
                    }
                },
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
                },
                () -> {
                    if (fogLayer != null) {
                        fogLayer.close();
                    }
                }
        );
    }
}
