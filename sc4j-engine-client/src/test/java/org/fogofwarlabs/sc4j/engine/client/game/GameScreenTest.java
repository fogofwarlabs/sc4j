package org.fogofwarlabs.sc4j.engine.client.game;

import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.client.SkirmishSessionScenario;
import org.fogofwarlabs.sc4j.engine.client.camera.*;
import org.fogofwarlabs.sc4j.engine.client.command.*;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommandRegistry;
import org.fogofwarlabs.sc4j.engine.client.cursor.CursorContext;
import org.fogofwarlabs.sc4j.engine.client.cursor.CursorController;
import org.fogofwarlabs.sc4j.engine.client.cursor.CursorPresenter;
import org.fogofwarlabs.sc4j.engine.client.cursor.HeadlessCursorSurface;
import org.fogofwarlabs.sc4j.engine.client.display.DisplayScale;
import org.fogofwarlabs.sc4j.engine.client.display.UiSurface;
import org.fogofwarlabs.sc4j.engine.client.hud.*;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.KeyBindingTable;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.client.projection.SquareProjection;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.client.text.BitmapFont;
import org.fogofwarlabs.sc4j.engine.client.text.StyledText;
import org.fogofwarlabs.sc4j.engine.client.text.TextColorHook;
import org.fogofwarlabs.sc4j.engine.client.ui.Button;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayerStack;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.view.UnitFacets;
import org.fogofwarlabs.sc4j.engine.client.view.UnitView;
import org.fogofwarlabs.sc4j.engine.client.world.layer.*;
import org.fogofwarlabs.sc4j.engine.client.world.pick.SelectionDrag;
import org.fogofwarlabs.sc4j.engine.client.world.pick.WorldPicker;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.SkirmishScenario;
import org.fogofwarlabs.sc4j.engine.order.IssueOrderCommandType;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.order.QueuedOrder;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.*;
import org.fogofwarlabs.sc4j.engine.resource.graphics.PixelStorage;
import org.fogofwarlabs.sc4j.engine.resource.text.FontFace;
import org.fogofwarlabs.sc4j.engine.resource.text.FontGlyph;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.simulation.LocalInputs;
import org.fogofwarlabs.sc4j.engine.simulation.SimulationState;
import org.fogofwarlabs.sc4j.engine.simulation.TickEffects;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Tests the selection, command issuing, layout, notices, placement and game-supplied parts of {@link GameScreen} on the skirmish map.
 */
final class GameScreenTest {
    private static final int WIDTH = 800;
    private static final int HEIGHT = 600;
    private static final int GLYPH_SIZE = 4;
    private static final int GLYPH_ADVANCE = 5;
    private static final int LINE_HEIGHT = 6;
    private static final char FIRST_GLYPH = '!';
    private static final char LAST_GLYPH = '~';
    private static final int TICKS = 8;
    private static final int COMMAND_ID = 0;
    private static final int SCOUT_X = 400;
    private static final int SCOUT_Y = 144;
    private static final int GROUND_X = 500;
    private static final int GROUND_Y = 200;
    private static final int DISPLAY_SCALE = 2;
    private static final long KEY_SCROLL_MILLIS = 100;
    private static final float MILLIS_PER_SECOND = 1000;
    /**
     * The position of the first command card button: left of the window's right edge and below the top of the HUD panel.
     */
    private static final int COMMAND_BUTTON_RIGHT_OFFSET = 200;
    private static final int COMMAND_BUTTON_TOP_OFFSET = 20;

    private static final int GOLD = 500;
    private static final int TRAIN_ID = 1;
    private static final int KEEP_X = 300;
    private static final int KEEP_Y = 300;
    private static final float COMMAND_CARD_SHARE = 3;
    private static final int CONSTRUCT_ID = 2;
    /**
     * A site of free ground away from the keep and the scout.
     */
    private static final int FREE_SITE_X = 560;
    private static final int FREE_SITE_Y = 420;
    /**
     * The distance of a selection box's corners from the scout.
     */
    private static final float BOX_MARGIN = 30;

    private static final float GAME_PANEL_HEIGHT = 100;
    private static final float GAME_BUTTON_SIZE = 40;
    private static final int GAME_CARD_COLUMNS = 5;
    private static final int GAME_SELECTION_CAPACITY = 12;
    private static final int GAME_PICK_X = 7;
    private static final int GAME_PICK_Y = 9;
    private static final int GAME_INTERFACE_TICKS = 3;
    private static final long STALL_MILLIS = 10_000;
    /**
     * The column of a game's pointer outside the window.
     */
    private static final float NO_POINTER = -1;
    /**
     * How far a game's pointer moves left between two layouts of a building's footprint.
     */
    private static final float POINTER_SHIFT = 200;

    /**
     * The answer of a forwarding view for a method it forwards.
     */
    private static final @NotNull Object NOT_ANSWERED = new Object();
    /**
     * The number of arguments of the placement rules' cell check with a builder.
     */
    private static final int CHECK_CELL_ARGUMENTS = 7;

    private static final @NotNull TextColorHook NO_COLOR_CODES = new TextColorHook() {
        @Override
        public boolean isColorCode(int codePoint) {
            return false;
        }

        @Override
        public int getColor(int codePoint, int lineColor, int currentColor, int previousColor) {
            return currentColor;
        }
    };

    /**
     * Counts the button presses and keeps the refusal messages and the selections the screen reports.
     */
    private static final class RecordingListener implements HudListener {
        private final @NotNull List<@NotNull String> messages;
        private final @NotNull List<@NotNull List<@NotNull Unit>> selections;
        private int pressCount;

        private RecordingListener() {
            this.messages   = new ArrayList<>();
            this.selections = new ArrayList<>();
            this.pressCount = 0;
        }

        @Override
        public void onButtonPressed() {
            this.pressCount++;
        }

        @Override
        public void onUnitsSelected(@NotNull List<@NotNull Unit> units) {
            this.selections.add(List.copyOf(units));
        }

        @Override
        public void onCommandRefused(@NotNull ActionVerdict refusal, @NotNull String message) {
            this.messages.add(message);
        }
    }

    /**
     * Places a game's HUD: the minimap, the selection panel and a one-row command card of {@link #GAME_CARD_COLUMNS} along the bottom, no
     * resource bar and no console plate.
     */
    private static final class GameHudLayout implements HudLayout {
        /**
         * @return the number of button columns of the command display, positive
         */
        @Override
        public int getCommandColumns() {
            return GAME_CARD_COLUMNS;
        }

        /**
         * @return the number of button rows of the command display, positive
         */
        @Override
        public int getCommandRows() {
            return 1;
        }

        /**
         * Lays the HUD out on a screen.
         *
         * @param hud    the HUD layer, already as large as the screen
         * @param width  the logical width of the screen
         * @param height the logical height of the screen
         */
        @Override
        public void layOut(@NotNull HudLayer hud, float width, float height) {
            float top = height - GAME_PANEL_HEIGHT;

            hud.setViewInsets(0, 0, 0, GAME_PANEL_HEIGHT);
            hidePart(hud.findResourceDisplay());
            hidePart(hud.findConsolePlate());
            placePart(hud.findMinimapDisplay(), 0, top, GAME_PANEL_HEIGHT);
            placePart(hud.findSelectionDisplay(), GAME_PANEL_HEIGHT, top, width - 2 * GAME_PANEL_HEIGHT);
            placePart(hud.findCommandDisplay(), width - GAME_PANEL_HEIGHT, top, GAME_PANEL_HEIGHT);
        }
    }

    /**
     * Counts the drawings and the pointer presses of a hosted queue display.
     */
    private static final class CountingPanel extends Widget implements QueueDisplay {
        private int drawCount;
        private int pressCount;

        private CountingPanel() {
            this.drawCount  = 0;
            this.pressCount = 0;
        }

        /**
         * @return the widget that shows the part in the HUD layer: the panel itself
         */
        @Override
        public @NotNull Widget getWidget() {
            return this;
        }

        /**
         * @return {@code true} always: the panel takes presses
         */
        @Override
        public boolean isPressable() {
            return true;
        }

        /**
         * Finds the unit whose production the display shows.
         *
         * @return {@code null} always: the panel shows no unit
         */
        @Override
        public @Nullable UnitView findShownUnit() {
            return null;
        }

        /**
         * Called when a left press goes to the widget: counts the press.
         *
         * @param x the x relative to the widget
         * @param y the y relative to the widget
         * @return {@code false} always
         */
        @Override
        protected boolean onPressed(float x, float y) {
            this.pressCount++;

            return false;
        }

        /**
         * Draws the widget itself: counts the drawing.
         *
         * @param canvas the canvas that draws
         * @param theme  the theme
         * @param x      the widget's left edge on the canvas
         * @param y      the widget's top edge on the canvas
         */
        @Override
        protected void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
            this.drawCount++;
        }
    }

    /**
     * Records what the screen asks of a game's camera driver, which scrolls toward the right edge.
     */
    private static final class GameCameraDriver implements CameraDriver {
        private final @NotNull Camera camera;

        private int keys;
        private int ticks;
        private long millis;

        private boolean dragging;
        private boolean registered;

        private GameCameraDriver(@NotNull Camera camera) {
            this.camera = camera;

            this.keys   = 0;
            this.ticks  = 0;
            this.millis = 0;

            this.dragging   = false;
            this.registered = false;
        }

        @Override
        public @NotNull Camera getCamera() {
            return this.camera;
        }

        @Override
        public int getScrollEdgeX() {
            return 1;
        }

        @Override
        public int getScrollEdgeY() {
            return 0;
        }

        @Override
        public boolean handleKey(@NotNull InputEvent event) {
            this.keys++;

            return true;
        }

        @Override
        public void updateTick(float pointerX, float pointerY, boolean dragging) {
            this.ticks++;
        }

        @Override
        public void update(long millis, float pointerX, float pointerY, boolean dragging) {
            this.millis += millis;
            this.dragging = dragging;
        }

        @Override
        public void registerCommands(@NotNull ConsoleCommandRegistry registry) {
            this.registered = true;
        }
    }

    /**
     * Holds a selection that is simulation state, which the client does not change.
     */
    private static final class GameUnits implements EditableSelection {
        private final @NotNull List<@NotNull Unit> units;

        private GameUnits() {
            this.units = new ArrayList<>();
        }

        @Override
        public int getCapacity() {
            return GAME_SELECTION_CAPACITY;
        }

        @Override
        public @NotNull List<Unit> getUnits() {
            return List.copyOf(this.units);
        }

        @Override
        public int getSize() {
            return this.units.size();
        }

        @Override
        public boolean isEmpty() {
            return this.units.isEmpty();
        }

        @Override
        public boolean isFull() {
            return this.units.size() >= GAME_SELECTION_CAPACITY;
        }

        @Override
        public int getChangeCount() {
            return 0;
        }

        @Override
        public boolean contains(@NotNull Unit unit) {
            return this.units.contains(unit);
        }

        @Override
        public void addListener(@NotNull Listener listener) {
        }

        @Override
        public boolean removeListener(@NotNull Listener listener) {
            return false;
        }

        @Override
        public void select(@NotNull Unit unit) {
        }

        @Override
        public void select(@NotNull Collection<? extends Unit> selected) {
        }

        @Override
        public boolean remove(@NotNull Unit unit) {
            return false;
        }
    }

    /**
     * Counts the input events, updates and picks of a game's selection part with its own drag and a picker of one world position.
     */
    private static final class GameSelection implements ScreenSelection, SelectionDrag, TargetPicker {
        private final @NotNull GameUnits units;

        private int inputs;
        private int updates;
        private int picks;

        private boolean dragging;

        private GameSelection() {
            this.units = new GameUnits();

            this.inputs  = 0;
            this.updates = 0;
            this.picks   = 0;

            this.dragging = false;
        }

        @Override
        public @NotNull EditableSelection getSelection() {
            return this.units;
        }

        @Override
        public @NotNull TargetPicker getPicker() {
            return this;
        }

        @Override
        public @NotNull SelectionDrag getDrag() {
            return this;
        }

        @Override
        public boolean isDragging() {
            return this.dragging;
        }

        @Override
        public float getLeft() {
            return 0;
        }

        @Override
        public float getTop() {
            return 0;
        }

        @Override
        public float getRight() {
            return 0;
        }

        @Override
        public float getBottom() {
            return 0;
        }

        @Override
        public boolean handleInput(@NotNull InputEvent event) {
            this.inputs++;

            return false;
        }

        @Override
        public void cancelDrag() {
            this.dragging = false;
        }

        @Override
        public void update() {
            this.updates++;
        }

        @Override
        public @NotNull CommandTarget pick(float x, float y) {
            this.picks++;

            return CommandTarget.at(GAME_PICK_X, GAME_PICK_Y);
        }
    }

    /**
     * Counts the input events and updates of a game's notices.
     */
    private static final class GameNotices implements ScreenNotices {
        private int events;
        private int updates;

        private GameNotices() {
            this.events  = 0;
            this.updates = 0;
        }

        @Override
        public void addListener(@NotNull HudListener listener) {
        }

        @Override
        public boolean removeListener(@NotNull HudListener listener) {
            return false;
        }

        @Override
        public void beginEvent() {
            this.events++;
        }

        @Override
        public void notePress() {
        }

        @Override
        public void endEvent() {
        }

        @Override
        public void reportPress() {
        }

        @Override
        public void reportRefusal(@NotNull ActionVerdict refusal) {
        }

        @Override
        public void reportSelection(@NotNull List<@NotNull Unit> units) {
        }

        @Override
        public void update() {
            this.updates++;
        }
    }

    /**
     * Counts the updates, drawings and themes of a game's world layer, adds up the time and interface ticks of its updates and keeps the game
     * ticks, the pause and the jump of the last update.
     */
    private static final class CountingLayer implements WorldLayer {
        private int updateCount;
        private long updateMillis;
        private int updateTicks;

        private int lastGameTicks;
        private boolean lastPaused;
        private boolean lastJumped;

        private int drawCount;
        private int themeCount;

        private CountingLayer() {
            this.updateCount  = 0;
            this.updateMillis = 0;
            this.updateTicks  = 0;

            this.lastGameTicks = 0;
            this.lastPaused    = false;
            this.lastJumped    = false;

            this.drawCount  = 0;
            this.themeCount = 0;
        }

        @Override
        public void setTheme(@NotNull Theme theme) {
            this.themeCount++;
        }

        @Override
        public void update(@NotNull FrameTime time) {
            this.updateCount++;
            this.updateMillis += time.getMillis();
            this.updateTicks += time.getInterfaceTicks();

            this.lastGameTicks = time.getGameTicks();
            this.lastPaused    = time.isPaused();
            this.lastJumped    = time.hasJumped();
        }

        @Override
        public void draw(@NotNull ViewTransform viewport) {
            this.drawCount++;
        }
    }

    /**
     * Keeps the last cursor context and order type of a game's cursor presenter and counts how often it is told.
     */
    private static final class GameCursor implements CursorPresenter {
        private @Nullable CursorContext context;
        private @Nullable OrderType orderType;

        private int showCount;

        private GameCursor() {
            this.context   = null;
            this.orderType = null;

            this.showCount = 0;
        }

        @Override
        public void show(@NotNull CursorContext context, @Nullable OrderType orderType) {
            this.context   = context;
            this.orderType = orderType;
            this.showCount++;
        }
    }

    /**
     * Holds a game's pointer at a position the test sets.
     */
    private static final class GamePointer implements ScreenPointer {
        private float x;
        private float y;

        private GamePointer(float x, float y) {
            this.x = x;
            this.y = y;
        }

        @Override
        public float getPointerX() {
            return this.x;
        }

        @Override
        public float getPointerY() {
            return this.y;
        }

        private void moveTo(float x, float y) {
            this.x = x;
            this.y = y;
        }
    }

    /**
     * Holds a game's HUD with one button in the top left corner, no engine parts and no view insets, and counts its layouts.
     */
    private static final class GameHud extends HudLayer {
        private int layoutCount;

        private GameHud(@NotNull Theme theme, @NotNull HudTexts texts) {
            super(theme, texts);

            Button button = new Button("Game");

            this.layoutCount = 0;

            button.setBounds(0, 0, GAME_BUTTON_SIZE, GAME_BUTTON_SIZE);
            this.add(button);
        }

        @Override
        public void layOut(float width, float height) {
            this.layoutCount++;
            this.setBounds(0, 0, width, height);
        }
    }

    /**
     * Fills the minimap role with a {@link HudArea} that picks one world position and adds up the update time.
     */
    private static final class GameMinimap implements MinimapDisplay {
        private final @NotNull HudArea area;

        private long millis;

        private GameMinimap() {
            this.area = new HudArea();

            this.millis = 0;
        }

        @Override
        public @NotNull Widget getWidget() {
            return this.area;
        }

        @Override
        public float getMapAspect() {
            return 1;
        }

        @Override
        public void update(long millis) {
            this.millis += millis;
        }

        @Override
        public void addPing(int worldX, int worldY, @NotNull MinimapPingKind kind) {
            // The test shows no pings.
        }

        @Override
        public void addPing(int worldX, int worldY, @NotNull Player player) {
            // The test shows no pings.
        }

        @Override
        public @Nullable CommandTarget pick(float x, float y) {
            return CommandTarget.at(GAME_PICK_X, GAME_PICK_Y);
        }
    }

    /**
     * Answers a method of a forwarding view itself.
     */
    @FunctionalInterface
    private interface Answer {
        @Nullable Object answer(@NotNull Method method, @Nullable Object @Nullable [] arguments);
    }

    /**
     * Creates a {@link FontFace} instance whose printable ASCII glyphs are all one filled square.
     *
     * @return the created {@link FontFace} instance
     */
    private static @NotNull FontFace createFace() {
        byte[] alphas = new byte[GLYPH_SIZE * GLYPH_SIZE];
        List<FontGlyph> glyphs = new ArrayList<>();

        Arrays.fill(alphas, (byte) -1);
        glyphs.add(new FontGlyph(' ', GLYPH_ADVANCE, 0, 0, 0, 0, 0, 0));

        for (char character = FIRST_GLYPH; character <= LAST_GLYPH; character++) {
            glyphs.add(new FontGlyph(character, GLYPH_ADVANCE, 0, 0, GLYPH_SIZE, GLYPH_SIZE, 0, 0));
        }

        return new FontFace(LINE_HEIGHT, PixelStorage.ofAlpha(GLYPH_SIZE, alphas.length / GLYPH_SIZE, alphas), glyphs);
    }

    private static void hidePart(@Nullable HudPart part) {
        if (part != null) {
            part.getWidget().setVisible(false);
        }
    }

    private static void placePart(@Nullable HudPart part, float left, float top, float width) {
        if (part != null) {
            part.getWidget().setBounds(left, top, width, GAME_PANEL_HEIGHT);
        }
    }

    private static void draw(@NotNull GameScreen screen) {
        try {
            screen.draw(UiSurface.of(WIDTH, HEIGHT, DisplayScale.ONE));
        } catch (IOException exception) {
            Assertions.fail("A world layer cannot read a resource.", exception);
        }
    }

    /**
     * Creates a view that forwards to the engine default view but has no placement rules and unit views without facets.
     */
    private static @NotNull GameView createViewOfItsOwn(@NotNull GameView standard) {
        return forward(GameView.class, standard, (method, arguments) -> switch (method.getName()) {
            case "findPlacementRules" -> null;
            case "getUnitView" -> forward(UnitView.class, standard.getUnitView((Unit) arguments[0]),
                                          (unitMethod, unitArguments) -> unitMethod.getName().equals("find") ? null : NOT_ANSWERED);
            default -> NOT_ANSWERED;
        });
    }

    /**
     * Creates an implementation of an interface that answers some methods itself and forwards the others to a target.
     */
    private static <T> @NotNull T forward(@NotNull Class<T> type, @NotNull T target, @NotNull Answer answer) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, arguments) -> {
            Object answered = answer.answer(method, arguments);

            if (answered != NOT_ANSWERED) {
                return answered;
            }

            try {
                return method.invoke(target, arguments);
            } catch (InvocationTargetException exception) {
                throw exception.getCause();
            }
        }));
    }

    /**
     * Creates a screen with the game's camera driver, selection and notices and the other engine parts.
     */
    private static @NotNull GameScreen createScreenOfGameParts(@NotNull SkirmishSessionScenario skirmish, @NotNull Canvas canvas,
                                                               @NotNull BitmapFont font) {
        return new GameScreen.Builder(skirmish.getSession(), skirmish.getView(), canvas, new UiLayerStack(), font, new SquareProjection(),
                                      type -> type.getId().getName(), Locale.ENGLISH)
                .setCameraDriver(context -> new GameCameraDriver(context.getCamera()))
                .setSelection(context -> new GameSelection())
                .setNotices(context -> new GameNotices())
                .build();
    }

    /**
     * Creates a screen with the game's issuer bindings, world view, HUD and input route, which hands each event to a counter, the HUD, the
     * issuer and the selection.
     */
    private static @NotNull GameScreen createScreenOfGameRoute(@NotNull SkirmishSessionScenario skirmish, @NotNull Canvas canvas,
                                                               @NotNull BitmapFont font, @NotNull KeyBindingTable<CommandAction> bindings,
                                                               @NotNull WorldLayer layer, @NotNull AtomicInteger routed) {
        GameSession session = skirmish.getSession();

        return new GameScreen.Builder(session, skirmish.getView(), canvas, new UiLayerStack(), font, new SquareProjection(),
                                      type -> type.getId().getName(), Locale.ENGLISH)
                .setIssuer(context -> new StandardCommandIssuer(session.findLocalPlayer(), session.findCommandSink(),
                                                                context.getScreenSelection().getSelection(), bindings, context.getTargetPicker()))
                .setWorldView(context -> new WorldView(List.of(layer)))
                .setHud(context -> new GameHud(new Theme.Builder().set(Widget.FONT, context.getFont()).build(), context.getTexts()))
                .setInput(context -> {
                    ScreenInput route = new ScreenInput();

                    route.addHandler(event -> {
                        routed.incrementAndGet();

                        return false;
                    });
                    route.addHandler(context.getHudStep());
                    route.addHandler(context.getIssuerStep());
                    route.addHandler(context.getScreenSelection()::handleInput);

                    return route;
                })
                .build();
    }

    /**
     * Creates a screen of the engine parts on a camera of the game.
     */
    private static @NotNull GameScreen createScreenOnCamera(@NotNull SkirmishSessionScenario skirmish, @NotNull Canvas canvas,
                                                            @NotNull BitmapFont font, @NotNull Camera camera) {
        return new GameScreen.Builder(skirmish.getSession(), skirmish.getView(), canvas, new UiLayerStack(), font, new SquareProjection(),
                                      type -> type.getId().getName(), Locale.ENGLISH)
                .setCamera(camera)
                .build();
    }

    /**
     * Creates a screen of the engine parts that follow a pointer of the game.
     */
    private static @NotNull GameScreen createScreenOnPointer(@NotNull SkirmishSessionScenario skirmish, @NotNull Canvas canvas,
                                                             @NotNull BitmapFont font, @NotNull ScreenPointer pointer) {
        return new GameScreen.Builder(skirmish.getSession(), skirmish.getView(), canvas, new UiLayerStack(), font, new SquareProjection(),
                                      type -> type.getId().getName(), Locale.ENGLISH)
                .setPointer(pointer)
                .build();
    }

    private static void click(@NotNull GameScreen screen, @NotNull PointerButton button, float x, float y) {
        screen.handleInput(InputEvent.createButtonPressed(button, 0, x, y, false));
        screen.handleInput(InputEvent.createButtonReleased(button, 0, x, y));
    }

    @Test
    void game_screen_draws_the_skirmish_and_issues_commands_from_the_hud_and_the_world() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameSession session = skirmish.getSession();
        GameView view = skirmish.getView();
        LocalInputs queue = (LocalInputs) session.findCommandSink();

        Assertions.assertNotNull(queue);

        skirmish.runTicks(TICKS);

        Unit scout = view.findUnitAt(SCOUT_X, SCOUT_Y);

        Assertions.assertNotNull(scout);

        UnitView scoutView = view.getUnitView(scout);
        OrderAction move = new OrderAction(session.getGame(), new IssueOrderCommandType(COMMAND_ID), skirmish.getScenario().getMove(), true);

        try (ImageCanvas canvas = new ImageCanvas(WIDTH, HEIGHT);
             BitmapFont font = new BitmapFont(canvas.getDevice(), createFace(), NO_COLOR_CODES);
             GameScreen screen = SkirmishSessionScenario.createScreen(session, skirmish.getView(), canvas, new UiLayerStack(), font)) {
            ConsoleCommandRegistry registry = new ConsoleCommandRegistry(Integer.MAX_VALUE);

            screen.registerCommands(registry);
            screen.setCommands(List.of(new CommandButton("Move", Key.M, move)), move);
            draw(screen);
            click(screen, PointerButton.LEFT, SCOUT_X, SCOUT_Y);

            Assertions.assertEquals(List.of(scout), screen.getSelection().getUnits());

            draw(screen);

            float buttonX = WIDTH - COMMAND_BUTTON_RIGHT_OFFSET;
            float buttonY = HEIGHT - StandardHudLayout.PANEL_HEIGHT + COMMAND_BUTTON_TOP_OFFSET;

            click(screen, PointerButton.LEFT, buttonX, buttonY);

            Assertions.assertSame(move, screen.getIssuer().findPendingAction(), "the command card button waits for a target");

            click(screen, PointerButton.LEFT, GROUND_X, GROUND_Y);

            Assertions.assertNull(screen.getIssuer().findPendingAction());
            Assertions.assertEquals(1, queue.getQueuedCount(), "a left press on the map issues the pending move");

            screen.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.M, 0));

            Assertions.assertSame(move, screen.getIssuer().findPendingAction(), "the hotkey runs the button's action");

            screen.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.ESCAPE, 0));

            Assertions.assertNull(screen.getIssuer().findPendingAction());

            click(screen, PointerButton.RIGHT, StandardHudLayout.PANEL_HEIGHT / 2f, HEIGHT - StandardHudLayout.PANEL_HEIGHT / 2f);

            Assertions.assertEquals(2, queue.getQueuedCount(), "a right press on the minimap issues the default action");

            click(screen, PointerButton.LEFT, StandardHudLayout.PANEL_HEIGHT / 2f, HEIGHT - StandardHudLayout.PANEL_HEIGHT / 2f);

            Assertions.assertEquals(view.getMapWidth() / 2f, screen.getCamera().getX() + screen.getCamera().getViewWidth() / 2, 1,
                                    "a left press on the minimap centers the camera there");
            Assertions.assertEquals(List.of(scout), screen.getSelection().getUnits(), "presses on the HUD do not select");

            float cameraX = screen.getCamera().getX();

            Assertions.assertTrue(screen.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.RIGHT, 0)));

            screen.update(KEY_SCROLL_MILLIS);

            Assertions.assertEquals(cameraX + ContinuousScrollRate.DEFAULT_KEY_SPEED * KEY_SCROLL_MILLIS / MILLIS_PER_SECOND,
                                    screen.getCamera().getX(), 1, "a held arrow key scrolls the camera");

            screen.handleInput(InputEvent.createKey(InputEvent.Type.KEY_RELEASED, Key.RIGHT, 0));
            cameraX = screen.getCamera().getX();
            screen.update(KEY_SCROLL_MILLIS);

            Assertions.assertEquals(cameraX, screen.getCamera().getX(), 1, "a released arrow key stops the scroll");

            Assertions.assertEquals("Zoom 150%, limits 50% to 200%.", registry.run("/zoom 150"));

            draw(screen);
        }

        session.runTick();

        Assertions.assertEquals(0, queue.getQueuedCount());
        Assertions.assertSame(skirmish.getScenario().getMove(), scoutView.findOrderType());
    }

    @Test
    void draw_should_lay_the_screen_out_in_the_logical_units_of_the_surface() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        ImageCanvas canvas = new ImageCanvas(WIDTH * DISPLAY_SCALE, HEIGHT * DISPLAY_SCALE);

        skirmish.runTicks(TICKS);

        try (BitmapFont font = new BitmapFont(canvas.getDevice(), createFace(), NO_COLOR_CODES);
             GameScreen screen = SkirmishSessionScenario.createScreen(skirmish.getSession(), skirmish.getView(), canvas, new UiLayerStack(), font)) {
            screen.draw(UiSurface.of(WIDTH * DISPLAY_SCALE, HEIGHT * DISPLAY_SCALE, DisplayScale.of(DISPLAY_SCALE, 1)));

            Assertions.assertEquals(WIDTH, screen.getCamera().getScreenWidth());
            Assertions.assertEquals(HEIGHT, screen.getCamera().getScreenHeight());

            StandardCameraDriver driver = Assertions.assertInstanceOf(StandardCameraDriver.class, screen.getCameraDriver());
            Minimap minimap = Assertions.assertInstanceOf(Minimap.class, screen.getHud().findMinimapDisplay());

            Assertions.assertSame(driver.getScrollRate(), driver.getScroll().getRate(), "the camera scroll runs at the screen's rate");
            Assertions.assertEquals(HEIGHT - StandardHudLayout.PANEL_HEIGHT + StandardHudLayout.SECTION_GAP, minimap.getY());
            Assertions.assertEquals(StandardHudLayout.PANEL_HEIGHT - 2 * StandardHudLayout.SECTION_GAP, minimap.getWidth());
        }
    }

    @Test
    void a_game_places_the_hud_and_skins_a_panel_without_a_screen_subclass() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        ImageCanvas canvas = new ImageCanvas(WIDTH, HEIGHT);
        AtomicInteger skinDraws = new AtomicInteger();

        skirmish.runTicks(TICKS);

        try (BitmapFont font = new BitmapFont(canvas.getDevice(), createFace(), NO_COLOR_CODES);
             GameScreen screen = SkirmishSessionScenario.createScreen(skirmish.getSession(), skirmish.getView(), canvas, new UiLayerStack(), font)) {
            HudLayer hud = screen.getHud();

            hud.setHudLayout(new GameHudLayout());

            CommandCard card = Assertions.assertInstanceOf(CommandCard.class, hud.findCommandDisplay());
            Minimap minimap = Assertions.assertInstanceOf(Minimap.class, hud.findMinimapDisplay());

            Assertions.assertEquals(GAME_CARD_COLUMNS, card.getCellCount(), "the layout's grid before the first layout");

            screen.setTheme(new Theme.Builder().set(SelectionPanel.SKIN, (drawCanvas, theme, panel, x, y) -> skinDraws.incrementAndGet()).build());
            draw(screen);

            Assertions.assertEquals(0, minimap.getX());
            Assertions.assertEquals(GAME_PANEL_HEIGHT, hud.getViewInsetBottom());
            Assertions.assertEquals(GAME_PANEL_HEIGHT, screen.getCamera().getViewInsetBottom(), "the camera shows the world above the panel");
            Assertions.assertEquals(GAME_CARD_COLUMNS, card.getCellCount());
            Assertions.assertEquals(1, skinDraws.get(), "the game's skin draws the selection panel");
        }
    }

    @ParameterizedTest
    @CsvSource({"1440, 160", "1080, 160", "720, 160", "540, 160", "480, 144", "360, 108"})
    void get_console_height_should_keep_the_panel_height_and_take_at_most_its_share_of_a_low_screen(int height, int consoleHeight) {
        Assertions.assertEquals(consoleHeight, StandardHudLayout.getConsoleHeight(height));
    }

    @ParameterizedTest
    @CsvSource({"640, 360", "1280, 720", "1920, 1080", "2560, 1440"})
    void set_queue_display_should_host_the_display_between_the_selection_panel_and_the_command_card(int width, int height) throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        ImageCanvas canvas = new ImageCanvas(width, height);
        CountingPanel panel = new CountingPanel();

        try (BitmapFont font = new BitmapFont(canvas.getDevice(), createFace(), NO_COLOR_CODES);
             GameScreen screen = SkirmishSessionScenario.createScreen(skirmish.getSession(), skirmish.getView(), canvas, new UiLayerStack(), font)) {
            HudLayer hud = screen.getHud();
            Widget region = hud.getQueueRegion();
            ConsolePlate plate = Assertions.assertInstanceOf(ConsolePlate.class, hud.findConsolePlate());
            SelectionPanel selectionPanel = Assertions.assertInstanceOf(SelectionPanel.class, hud.findSelectionDisplay());
            CommandCard card = Assertions.assertInstanceOf(CommandCard.class, hud.findCommandDisplay());
            Widget[] sections = {Assertions.assertInstanceOf(Minimap.class, hud.findMinimapDisplay()), selectionPanel, region, card};
            float sectionTop = height - StandardHudLayout.getConsoleHeight(height) + StandardHudLayout.SECTION_GAP;
            float queueWidth = hud.getTheme().getSize(HudStyles.QUEUE_PANEL_WIDTH);

            hud.setQueueDisplay(panel);
            screen.draw(UiSurface.of(width, height, DisplayScale.ONE));

            Assertions.assertSame(panel, hud.findQueueDisplay());
            Assertions.assertEquals(1, panel.drawCount, "the console draws the hosted panel");
            Assertions.assertSame(hud.getTheme(), panel.getTheme(), "the panel wears the HUD theme");
            Assertions.assertEquals(region.getWidth(), panel.getWidth(), "the panel fills the queue region");
            Assertions.assertEquals(0, plate.getLeft());
            Assertions.assertEquals(height - StandardHudLayout.getConsoleHeight(height), plate.getTop());
            Assertions.assertEquals(width, plate.getWidth(), "the console spans the whole width");
            Assertions.assertEquals(StandardHudLayout.SECTION_GAP, sections[0].getLeft());
            Assertions.assertEquals(width - StandardHudLayout.SECTION_GAP, card.getLeft() + card.getWidth());

            for (int index = 0; index < sections.length; index++) {
                Assertions.assertEquals(sectionTop, sections[index].getTop(), "section " + index + " stands a gap inside the console");
                Assertions.assertTrue(sections[index].getWidth() > 0, "section " + index + " has room");

                if (index > 0) {
                    float previousRight = sections[index - 1].getLeft() + sections[index - 1].getWidth();

                    Assertions.assertEquals(previousRight + StandardHudLayout.SECTION_GAP, sections[index].getLeft(),
                                            "section " + index + " stands a gap right of the one before");
                }
            }

            float cardRoom = width - sections[0].getWidth() - 4 * StandardHudLayout.SECTION_GAP;

            Assertions.assertTrue(card.getWidth() <= cardRoom / COMMAND_CARD_SHARE,
                                  "the command card takes at most a third of the room right of the minimap");
            Assertions.assertTrue(panel.getWidth() <= queueWidth, "the panel is at most as wide as the theme asks");
            Assertions.assertTrue(panel.getWidth() <= selectionPanel.getWidth() + StandardHudLayout.SECTION_GAP,
                                  "the panel takes at most half the room between the minimap and the command card");

            click(screen, PointerButton.LEFT, region.getLeft() + region.getWidth() / 2, region.getTop() + region.getHeight() / 2);

            Assertions.assertEquals(1, panel.pressCount, "a press on the panel goes to the panel");
            Assertions.assertTrue(screen.getSelection().isEmpty());

            float selectionWidth = selectionPanel.getWidth();

            hud.setQueueDisplay(null);
            screen.draw(UiSurface.of(width, height, DisplayScale.ONE));

            Assertions.assertNull(hud.findQueueDisplay());
            Assertions.assertEquals(1, panel.drawCount, "a removed panel is not drawn");
            Assertions.assertEquals(selectionWidth + panel.getWidth() + StandardHudLayout.SECTION_GAP, selectionPanel.getWidth(),
                                    "the selection panel takes the region back");
        }
    }

    @Test
    void game_screen_reports_each_selection_by_the_player_but_none_by_code() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameSession session = skirmish.getSession();
        Player player = session.findLocalPlayer();
        ImageCanvas canvas = new ImageCanvas(WIDTH, HEIGHT);
        RecordingListener listener = new RecordingListener();

        Assertions.assertNotNull(player);

        Unit keep = SkirmishScenario.spawnUnit(session.getGame(), player, skirmish.getScenario().getKeep(), KEEP_X, KEEP_Y);

        Assertions.assertNotNull(keep);

        skirmish.runTicks(TICKS);

        try (BitmapFont font = new BitmapFont(canvas.getDevice(), createFace(), NO_COLOR_CODES);
             GameScreen screen = SkirmishSessionScenario.createScreen(session, skirmish.getView(), canvas, new UiLayerStack(), font)) {
            screen.addListener(listener);
            screen.draw(UiSurface.of(WIDTH, HEIGHT, DisplayScale.ONE));
            SkirmishSessionScenario.getOrderedSelection(screen).select(keep);
            SkirmishSessionScenario.getOrderedSelection(screen).clear();

            Assertions.assertTrue(listener.selections.isEmpty(), "a selection changed by code is not reported");

            UnitView keepView = skirmish.getView().getUnitView(keep);
            float keepX = keepView.getX() - screen.getCamera().getX();
            float keepY = keepView.getY() - screen.getCamera().getY();

            click(screen, PointerButton.LEFT, keepX, keepY);

            Assertions.assertEquals(List.of(List.of(keep)), listener.selections, "the click on the keep selects it");

            click(screen, PointerButton.LEFT, keepX, keepY);

            Assertions.assertEquals(List.of(List.of(keep), List.of(keep)), listener.selections, "each click on the keep is reported");

            screen.handleInput(InputEvent.createPointerMoved(keepX + 1, keepY));

            Assertions.assertEquals(2, listener.selections.size(), "a pointer move selects nothing");
        }
    }

    @Test
    void game_screen_reports_button_presses_and_refusals() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameSession session = skirmish.getSession();
        Game game = session.getGame();
        Player player = session.findLocalPlayer();
        ProductionSystem production = game.getSystem(ProductionSystem.KEY);
        ImageCanvas canvas = new ImageCanvas(WIDTH, HEIGHT);
        RecordingListener listener = new RecordingListener();

        Assertions.assertNotNull(player);

        Unit keep = SkirmishScenario.spawnUnit(game, player, skirmish.getScenario().getKeep(), KEEP_X, KEEP_Y);
        TrainAction train = new TrainAction(game, new TrainUnitCommandType(TRAIN_ID), skirmish.getScenario().getKeeper());

        Assertions.assertNotNull(keep);

        try (BitmapFont font = new BitmapFont(canvas.getDevice(), createFace(), NO_COLOR_CODES);
             GameScreen screen = SkirmishSessionScenario.createScreen(session, skirmish.getView(), canvas, new UiLayerStack(), font)) {
            float buttonY = HEIGHT - StandardHudLayout.PANEL_HEIGHT + COMMAND_BUTTON_TOP_OFFSET;

            screen.addListener(listener);
            screen.setCommands(List.of(new CommandButton("Keeper", Key.K, train)), null);
            SkirmishSessionScenario.getOrderedSelection(screen).select(keep);
            game.getSystem(EconomySystem.KEY).setAmount(player, skirmish.getScenario().getGold(), 0);
            screen.draw(UiSurface.of(WIDTH, HEIGHT, DisplayScale.ONE));
            click(screen, PointerButton.LEFT, WIDTH - COMMAND_BUTTON_RIGHT_OFFSET, buttonY);
            screen.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.K, 0));

            Assertions.assertEquals(List.of("Not enough gold.", "Not enough gold."), listener.messages, "the press and the hotkey are refused");
            Assertions.assertEquals(0, listener.pressCount, "a refused press is no button press");
            Assertions.assertEquals(0, production.getQueueLength(keep));

            game.getSystem(EconomySystem.KEY).setAmount(player, skirmish.getScenario().getGold(), GOLD);
            click(screen, PointerButton.LEFT, WIDTH - COMMAND_BUTTON_RIGHT_OFFSET, buttonY);

            Assertions.assertEquals(1, listener.pressCount, "the press runs the button");
            Assertions.assertEquals(2, listener.messages.size());
        }
    }

    @Test
    void a_view_without_placement_rules_and_facets_shows_no_footprint_and_leaves_the_site_to_the_game() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameSession session = skirmish.getSession();
        Game game = session.getGame();
        Player player = session.findLocalPlayer();
        LocalInputs queue = (LocalInputs) session.findCommandSink();
        GameView view = createViewOfItsOwn(skirmish.getView());
        UnitType keepType = skirmish.getScenario().getKeep();
        ImageCanvas canvas = new ImageCanvas(WIDTH, HEIGHT);

        Assertions.assertNotNull(player);
        Assertions.assertNotNull(queue);

        Unit worker = SkirmishScenario.spawnUnit(game, player, skirmish.getScenario().getKeeper(), GROUND_X, GROUND_Y);
        ConstructAction construct = new ConstructAction(game, new ConstructBuildingCommandType(CONSTRUCT_ID), keepType);

        Assertions.assertNotNull(worker);

        game.getSystem(EconomySystem.KEY).setAmount(player, skirmish.getScenario().getGold(), GOLD);
        session.runTick();

        try (BitmapFont font = new BitmapFont(canvas.getDevice(), createFace(), NO_COLOR_CODES);
             GameScreen screen = SkirmishSessionScenario.createScreen(session, view, canvas, new UiLayerStack(), font)) {
            Camera camera = screen.getCamera();

            SkirmishSessionScenario.getOrderedSelection(screen).select(worker);
            screen.getIssuer().run(construct, false);
            screen.update(0);
            draw(screen);

            Assertions.assertNull(view.findPlacementRules());
            Assertions.assertNull(view.getUnitView(worker).find(UnitFacets.COMBAT));
            Assertions.assertFalse(screen.getPlacement().isShown(), "no rules give a footprint");
            Assertions.assertSame(ActionVerdict.NOT_BUILDABLE, screen.getPlacement().checkSite());

            click(screen, PointerButton.LEFT, (FREE_SITE_X - camera.getX()) * camera.getZoom(), (FREE_SITE_Y - camera.getY()) * camera.getZoom());
            draw(screen);

            Assertions.assertNull(screen.getIssuer().findPendingAction());
            Assertions.assertEquals(1, queue.getQueuedCount(), "the build command takes the picked site");
        }
    }

    @Test
    void game_screen_shows_the_ghost_of_a_waiting_building_red_over_a_building_and_green_on_free_ground() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameSession session = skirmish.getSession();
        Game game = session.getGame();
        Player player = session.findLocalPlayer();
        UnitType keepType = skirmish.getScenario().getKeep();
        ImageCanvas canvas = new ImageCanvas(WIDTH, HEIGHT);
        List<String> ghosts = new ArrayList<>();

        Assertions.assertNotNull(player);

        Unit keep = SkirmishScenario.spawnUnit(game, player, keepType, KEEP_X, KEEP_Y);
        Unit worker = SkirmishScenario.spawnUnit(game, player, skirmish.getScenario().getKeeper(), GROUND_X, GROUND_Y);
        ConstructAction construct = new ConstructAction(game, new ConstructBuildingCommandType(CONSTRUCT_ID), keepType);

        Assertions.assertNotNull(keep);
        Assertions.assertNotNull(worker);

        game.getSystem(EconomySystem.KEY).setAmount(player, skirmish.getScenario().getGold(), GOLD);
        // A frame lets the player see the new units.
        session.runTick();

        try (BitmapFont font = new BitmapFont(canvas.getDevice(), createFace(), NO_COLOR_CODES);
             GameScreen screen = SkirmishSessionScenario.createScreen(session, skirmish.getView(), canvas, new UiLayerStack(), font)) {
            PlacementLayer placement = screen.getPlacement();

            placement.setGhost((viewport, type, x, y, color) -> ghosts.add(type.getId().getName() + " " + Integer.toHexString(color)));
            SkirmishSessionScenario.getOrderedSelection(screen).select(worker);
            screen.getIssuer().run(construct, false);
            screen.update(0);
            screen.draw(UiSurface.of(WIDTH, HEIGHT, DisplayScale.ONE));
            ghosts.clear();

            Camera camera = screen.getCamera();

            // The keep stands at the free position nearest to its point.
            screen.handleInput(InputEvent.createPointerMoved((keep.getPositionX() - camera.getX()) * camera.getZoom(),
                                                             (keep.getPositionY() - camera.getY()) * camera.getZoom()));
            screen.draw(UiSurface.of(WIDTH, HEIGHT, DisplayScale.ONE));

            Assertions.assertSame(keepType, placement.findType(), "the waiting construction shows the building's footprint");
            Assertions.assertSame(worker, placement.findBuilder(), "the worker that would build is the builder of the site's checks");
            Assertions.assertFalse(placement.isBuildable(), "a site over the standing keep is blocked");
            Assertions.assertEquals(List.of(keepType.getId().getName() + " " + Integer.toHexString(PlacementLayer.BLOCKED_GHOST_COLOR)), ghosts);

            ghosts.clear();
            screen.handleInput(InputEvent.createPointerMoved((FREE_SITE_X - camera.getX()) * camera.getZoom(),
                                                             (FREE_SITE_Y - camera.getY()) * camera.getZoom()));
            screen.draw(UiSurface.of(WIDTH, HEIGHT, DisplayScale.ONE));

            Assertions.assertTrue(placement.isBuildable(), "free buildable ground takes the building");
            Assertions.assertEquals(List.of(keepType.getId().getName() + " " + Integer.toHexString(PlacementLayer.GHOST_COLOR)), ghosts);
        }
    }

    @Test
    void game_screen_shows_the_queued_construction_sites_of_the_selected_workers() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameSession session = skirmish.getSession();
        Game game = session.getGame();
        Player player = session.findLocalPlayer();
        UnitType keepType = skirmish.getScenario().getKeep();
        ConstructionSystem construction = game.getSystem(ConstructionSystem.KEY);
        ImageCanvas canvas = new ImageCanvas(WIDTH, HEIGHT);
        List<String> ghosts = new ArrayList<>();

        Assertions.assertNotNull(player);

        Unit worker = SkirmishScenario.spawnUnit(game, player, skirmish.getScenario().getKeeper(), GROUND_X, GROUND_Y);
        ActionRequest request = game.getPlayerActions().getRequest(player);

        Assertions.assertNotNull(worker);

        game.getSystem(EconomySystem.KEY).setAmount(player, skirmish.getScenario().getGold(), 2 * GOLD);
        // A frame lets the player see the new unit.
        session.runTick();

        for (boolean queuedOrder : new boolean[]{false, true}) {
            Assertions.assertSame(ActionVerdict.ALLOWED,
                                  construction.orderConstruction(request, worker, keepType, FREE_SITE_X, FREE_SITE_Y, null, queuedOrder));
        }

        QueuedOrder queued = game.getSystem(OrderSystem.KEY).getQueuedOrders(worker).getFirst();
        String queuedGhost = keepType.getId().getName() + " " + queued.getTargetX() + " " + queued.getTargetY() + " "
                             + Integer.toHexString(PlacementLayer.GHOST_COLOR);

        try (BitmapFont font = new BitmapFont(canvas.getDevice(), createFace(), NO_COLOR_CODES);
             GameScreen screen = SkirmishSessionScenario.createScreen(session, skirmish.getView(), canvas, new UiLayerStack(), font)) {
            PlacementLayer placement = screen.getPlacement();

            placement.setGhost((viewport, type, x, y, color) -> ghosts.add(type.getId().getName() + " " + x + " " + y + " "
                                                                           + Integer.toHexString(color)));
            screen.draw(UiSurface.of(WIDTH, HEIGHT, DisplayScale.ONE));

            Assertions.assertEquals(List.of(), ghosts, "no worker is selected");

            SkirmishSessionScenario.getOrderedSelection(screen).select(worker);
            screen.draw(UiSurface.of(WIDTH, HEIGHT, DisplayScale.ONE));

            Assertions.assertFalse(placement.isShown(), "no footprint follows the pointer");
            Assertions.assertEquals(List.of(queuedGhost), ghosts, "the queued site shows, the current one does not");
        }
    }

    @Test
    void game_screen_checks_the_cells_of_the_footprint_with_the_builder() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameSession session = skirmish.getSession();
        Game game = session.getGame();
        Player player = session.findLocalPlayer();
        UnitType keepType = skirmish.getScenario().getKeep();
        PlacementRules standard = skirmish.getView().findPlacementRules();
        ImageCanvas canvas = new ImageCanvas(WIDTH, HEIGHT);
        List<String> ghosts = new ArrayList<>();
        List<String> cells = new ArrayList<>();

        Assertions.assertNotNull(player);
        Assertions.assertNotNull(standard);

        Unit worker = SkirmishScenario.spawnUnit(game, player, skirmish.getScenario().getKeeper(), GROUND_X, GROUND_Y);
        ConstructAction construct = new ConstructAction(game, new ConstructBuildingCommandType(CONSTRUCT_ID), keepType);
        PlacementRules recording = forward(PlacementRules.class, standard, (method, arguments) -> {
            if (method.getName().equals("checkCell") && arguments != null && arguments.length == CHECK_CELL_ARGUMENTS) {
                cells.add(((UnitType) arguments[1]).getId().getName() + " " + arguments[2] + " " + arguments[3] + " " + (arguments[0] == worker));
            }

            return NOT_ANSWERED;
        });
        GameView view = forward(GameView.class, skirmish.getView(),
                                (method, arguments) -> method.getName().equals("findPlacementRules") ? recording : NOT_ANSWERED);

        Assertions.assertNotNull(worker);

        game.getSystem(EconomySystem.KEY).setAmount(player, skirmish.getScenario().getGold(), GOLD);
        // A frame lets the player see the new unit.
        session.runTick();

        try (BitmapFont font = new BitmapFont(canvas.getDevice(), createFace(), NO_COLOR_CODES);
             GameScreen screen = SkirmishSessionScenario.createScreen(session, view, canvas, new UiLayerStack(), font)) {
            PlacementLayer placement = screen.getPlacement();
            Camera camera = screen.getCamera();

            placement.setGhost((viewport, type, x, y, color) -> ghosts.add(type.getId().getName() + " " + x + " " + y));
            SkirmishSessionScenario.getOrderedSelection(screen).select(worker);
            screen.getIssuer().run(construct, false);
            screen.update(0);
            screen.handleInput(InputEvent.createPointerMoved((FREE_SITE_X - camera.getX()) * camera.getZoom(),
                                                             (FREE_SITE_Y - camera.getY()) * camera.getZoom()));
            ghosts.clear();
            cells.clear();
            draw(screen);

            int siteX = placement.getCenterX();
            int siteY = placement.getCenterY();

            Assertions.assertEquals(List.of(keepType.getId().getName() + " " + siteX + " " + siteY), ghosts, "the footprint is drawn at the site");
            Assertions.assertTrue(cells.contains(keepType.getId().getName() + " " + siteX + " " + siteY + " true"),
                                  "the cells of the footprint are checked at its center with the builder: " + cells);
        }
    }

    @Test
    void minimap_drag_ends_when_a_modal_layer_opens_and_later_moves_leave_the_camera_alone() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        ImageCanvas canvas = new ImageCanvas(WIDTH, HEIGHT);
        UiLayerStack stack = new UiLayerStack();

        try (BitmapFont font = new BitmapFont(canvas.getDevice(), createFace(), NO_COLOR_CODES);
             GameScreen screen = SkirmishSessionScenario.createScreen(skirmish.getSession(), skirmish.getView(), canvas, stack, font)) {
            Minimap minimap = Assertions.assertInstanceOf(Minimap.class, screen.getHud().findMinimapDisplay());
            Camera camera = screen.getCamera();

            draw(screen);
            screen.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, minimap.getX() + minimap.getWidth() / 2,
                                                              minimap.getY() + minimap.getHeight() / 2, false));

            Assertions.assertTrue(minimap.isDragging());

            float centerX = camera.getX();

            screen.handleInput(InputEvent.createPointerMoved(minimap.getX(), minimap.getY()));

            Assertions.assertNotEquals(centerX, camera.getX(), "the drag follows the pointer");

            float cameraX = camera.getX();
            float cameraY = camera.getY();

            stack.push(new UiLayer("modal", Theme.EMPTY, true));

            Assertions.assertFalse(minimap.isDragging(), "the modal layer ends the drag");

            screen.handleInput(InputEvent.createPointerMoved(minimap.getX() + minimap.getWidth() / 2, minimap.getY() + minimap.getHeight() / 2));

            Assertions.assertEquals(cameraX, camera.getX(), "a later move leaves the camera alone");
            Assertions.assertEquals(cameraY, camera.getY());
        }

        stack.close();
    }

    @Test
    void a_closed_screen_cancels_its_running_selection_drag() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        ImageCanvas canvas = new ImageCanvas(WIDTH, HEIGHT);
        UiLayerStack stack = new UiLayerStack();

        try (BitmapFont font = new BitmapFont(canvas.getDevice(), createFace(), NO_COLOR_CODES);
             GameScreen screen = SkirmishSessionScenario.createScreen(skirmish.getSession(), skirmish.getView(), canvas, stack, font)) {
            draw(screen);
            screen.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, SCOUT_X, SCOUT_Y, false));

            Assertions.assertTrue(stack.getPointerCapture().isCaptured());
        }

        Assertions.assertFalse(stack.getPointerCapture().isCaptured());
    }

    @Test
    void selection_box_released_over_the_console_plate_selects() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameSession session = skirmish.getSession();
        ImageCanvas canvas = new ImageCanvas(WIDTH, HEIGHT);

        skirmish.runTicks(TICKS);

        Unit scout = skirmish.getView().findUnitAt(SCOUT_X, SCOUT_Y);

        Assertions.assertNotNull(scout);

        try (BitmapFont font = new BitmapFont(canvas.getDevice(), createFace(), NO_COLOR_CODES);
             GameScreen screen = SkirmishSessionScenario.createScreen(session, skirmish.getView(), canvas, new UiLayerStack(), font)) {
            draw(screen);

            UnitView scoutView = skirmish.getView().getUnitView(scout);
            float scoutX = scoutView.getX() - screen.getCamera().getX();
            float scoutY = scoutView.getY() - screen.getCamera().getY();
            float plateY = HEIGHT - StandardHudLayout.SECTION_GAP / 2f;

            Assertions.assertTrue(Assertions.assertInstanceOf(ConsolePlate.class, screen.getHud().findConsolePlate()).isAt(scoutX, plateY));

            screen.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, scoutX - BOX_MARGIN, scoutY - BOX_MARGIN, false));
            screen.handleInput(InputEvent.createPointerMoved(scoutX + BOX_MARGIN, plateY));
            screen.handleInput(InputEvent.createButtonReleased(PointerButton.LEFT, 0, scoutX + BOX_MARGIN, plateY));

            Assertions.assertTrue(screen.getSelection().getUnits().contains(scout), "the box selects on its release over the console");
        }
    }

    @Test
    void game_screen_asks_the_card_source_only_when_the_selection_changes_or_the_game_advances() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameSession session = skirmish.getSession();
        ImageCanvas canvas = new ImageCanvas(WIDTH, HEIGHT);
        AtomicInteger asked = new AtomicInteger();

        skirmish.runTicks(TICKS);

        try (BitmapFont font = new BitmapFont(canvas.getDevice(), createFace(), NO_COLOR_CODES);
             GameScreen screen = SkirmishSessionScenario.createScreen(session, skirmish.getView(), canvas, new UiLayerStack(), font)) {
            Unit scout = skirmish.getView().findUnitAt(SCOUT_X, SCOUT_Y);

            Assertions.assertNotNull(scout);

            screen.setCommandCardSource((player, units, capacity) -> {
                asked.incrementAndGet();

                return List.of();
            }, null);
            SkirmishSessionScenario.getOrderedSelection(screen).select(scout);
            screen.update(1);
            screen.update(1);

            Assertions.assertEquals(1, asked.get(), "a frame without change asks nothing");

            session.runTick();
            screen.update(1);

            Assertions.assertEquals(2, asked.get(), "the game advanced");

            SkirmishSessionScenario.getOrderedSelection(screen).select(scout);
            screen.update(1);

            Assertions.assertEquals(3, asked.get(), "the selection changed");
        }
    }

    @Test
    void game_screen_shows_the_buttons_again_when_a_label_or_a_description_changes() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameSession session = skirmish.getSession();
        ImageCanvas canvas = new ImageCanvas(WIDTH, HEIGHT);
        AtomicReference<StyledText> description = new AtomicReference<>(StyledText.of("Trains in 10 s"));

        skirmish.runTicks(TICKS);

        try (BitmapFont font = new BitmapFont(canvas.getDevice(), createFace(), NO_COLOR_CODES);
             GameScreen screen = SkirmishSessionScenario.createScreen(session, skirmish.getView(), canvas, new UiLayerStack(), font)) {
            CommandCard card = Assertions.assertInstanceOf(CommandCard.class, screen.getHud().findCommandDisplay());
            CommandAction action = new OpenPageAction(card, CommandPage.ROOT);
            Unit scout = skirmish.getView().findUnitAt(SCOUT_X, SCOUT_Y);

            Assertions.assertNotNull(scout);

            screen.setCommandCardSource((player, units, capacity) -> List.of(
                    new CommandButton.Builder("Scout", action).setDescription(description.get()).build()
            ), null);
            SkirmishSessionScenario.getOrderedSelection(screen).select(scout);
            screen.update(1);

            CommandButton shown = card.getButtons().getFirst();

            session.runTick();
            screen.update(1);

            Assertions.assertSame(shown, card.getButtons().getFirst(), "buttons with the same texts stay");

            description.set(StyledText.of("Trains in 9 s"));
            session.runTick();
            screen.update(1);

            Assertions.assertEquals(description.get(), card.getButtons().getFirst().findDescription());
        }
    }

    @Test
    void game_screen_shows_the_buttons_of_a_new_selection_with_the_same_texts() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        ImageCanvas canvas = new ImageCanvas(WIDTH, HEIGHT);

        skirmish.runTicks(TICKS);

        try (BitmapFont font = new BitmapFont(canvas.getDevice(), createFace(), NO_COLOR_CODES);
             GameScreen screen = SkirmishSessionScenario.createScreen(skirmish.getSession(), skirmish.getView(), canvas, new UiLayerStack(), font)) {
            CommandCard card = Assertions.assertInstanceOf(CommandCard.class, screen.getHud().findCommandDisplay());
            AtomicReference<CommandAction> action = new AtomicReference<>(new OpenPageAction(card, CommandPage.ROOT));
            Unit scout = skirmish.getView().findUnitAt(SCOUT_X, SCOUT_Y);

            Assertions.assertNotNull(scout);

            screen.setCommandCardSource((player, units, capacity) -> List.of(new CommandButton("Deploy", null, action.get())), null);
            SkirmishSessionScenario.getOrderedSelection(screen).select(scout);
            screen.update(1);

            action.set(new OpenPageAction(card, CommandPage.ROOT));
            SkirmishSessionScenario.getOrderedSelection(screen).select(scout);
            screen.update(1);

            Assertions.assertSame(action.get(), card.getButtons().getFirst().getAction());
        }
    }

    @Test
    void game_screen_goes_back_to_its_saved_view() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameSession session = skirmish.getSession();
        ImageCanvas canvas = new ImageCanvas(WIDTH, HEIGHT);

        skirmish.runTicks(TICKS);

        try (BitmapFont font = new BitmapFont(canvas.getDevice(), createFace(), NO_COLOR_CODES);
             GameScreen screen = SkirmishSessionScenario.createScreen(session, skirmish.getView(), canvas, new UiLayerStack(), font)) {
            CommandCard card = Assertions.assertInstanceOf(CommandCard.class, screen.getHud().findCommandDisplay());
            CommandPage page = new CommandPage();
            OrderAction move = new OrderAction(session.getGame(), new IssueOrderCommandType(COMMAND_ID), skirmish.getScenario().getMove(), true);
            Unit scout = skirmish.getView().findUnitAt(SCOUT_X, SCOUT_Y);

            Assertions.assertNotNull(scout);

            screen.getSelection().select(scout);
            screen.update(1);
            card.openPage(page);
            screen.getIssuer().run(move, false);
            screen.update(1);

            float x = screen.getCamera().getX();

            try (SimulationState state = session.getSimulation().saveState()) {
                for (int count = 0; count < 2; count++) {
                    screen.getCamera().moveTo(x + 1, 0);
                    screen.getIssuer().cancel();
                    screen.getSelection().clear();
                    screen.update(1);

                    Assertions.assertSame(CommandPage.ROOT, card.getPage());

                    state.restore();
                    screen.update(1);

                    Assertions.assertEquals(x, screen.getCamera().getX());
                    Assertions.assertEquals(List.of(scout), screen.getSelection().getUnits());
                    Assertions.assertSame(move, screen.getIssuer().findPendingAction());
                    Assertions.assertSame(page, card.getPage());
                }
            }

            screen.getSelection().clear();
            screen.update(1);

            Assertions.assertSame(CommandPage.ROOT, card.getPage(), "a later change of the selection closes the page");
        }
    }

    @Test
    void game_screen_takes_the_games_selection_capacity_and_cursor_resolver() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        ImageCanvas canvas = new ImageCanvas(WIDTH, HEIGHT);

        try (BitmapFont font = new BitmapFont(canvas.getDevice(), createFace(), NO_COLOR_CODES);
             GameScreen screen = SkirmishSessionScenario.createScreen(skirmish.getSession(), skirmish.getView(), canvas, new UiLayerStack(), font)) {
            CursorContext gather = CursorContext.of("gather", CursorContext.TARGET);
            CursorResolver standard = screen.getCursorResolver();

            Assertions.assertEquals(OrderedSelection.UNBOUNDED_CAPACITY, screen.getSelection().getCapacity(), "unbounded by default");
            Assertions.assertSame(screen.getStandardCursorResolver(), standard);

            screen.setSelectionCapacity(1);
            screen.getSelection().select(skirmish.getView().getUnits());
            screen.setCursorResolver(() -> gather);

            Assertions.assertEquals(1, screen.getSelection().getSize());
            Assertions.assertSame(gather, screen.getCursorResolver().findContext());
        }
    }

    @Test
    void a_game_builds_the_screen_with_its_own_camera_driver_selection_and_notices_beside_the_engine_parts() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        ImageCanvas canvas = new ImageCanvas(WIDTH, HEIGHT);
        ConsoleCommandRegistry registry = new ConsoleCommandRegistry(Integer.MAX_VALUE);

        skirmish.runTicks(TICKS);

        try (BitmapFont font = new BitmapFont(canvas.getDevice(), createFace(), NO_COLOR_CODES);
             GameScreen screen = createScreenOfGameParts(skirmish, canvas, font)) {
            GameCameraDriver driver = Assertions.assertInstanceOf(GameCameraDriver.class, screen.getCameraDriver());
            GameSelection selection = Assertions.assertInstanceOf(GameSelection.class, screen.getScreenSelection());
            GameNotices notices = Assertions.assertInstanceOf(GameNotices.class, screen.getNotices());
            SelectionPanel panel = Assertions.assertInstanceOf(SelectionPanel.class, screen.getHud().findSelectionDisplay());

            screen.registerCommands(registry);
            draw(screen);

            Assertions.assertTrue(driver.registered, "the screen registers the game driver's commands");
            Assertions.assertSame(selection.getSelection(), screen.getSelection());
            Assertions.assertSame(selection.getSelection(), screen.getIssuer().getSelection(), "the engine issuer commands the game's selection");
            Assertions.assertSame(selection.getSelection(), panel.getSelection(), "the engine selection panel shows and asks the game's selection");
            Assertions.assertInstanceOf(Minimap.class, screen.getHud().findMinimapDisplay(), "the engine HUD stays");
            Assertions.assertTrue(screen.getWorldView().getLayers().contains(screen.getPlacement()));
            Assertions.assertTrue(screen.getWorldView().getLayers().stream().anyMatch(SelectionLayer.class::isInstance),
                                  "the engine selection layer outlines the game's selection and drag");
            Assertions.assertThrows(IllegalStateException.class, () -> screen.setSelectionCapacity(1), "the game's selection keeps its capacity");

            screen.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.RIGHT, 0));
            screen.handleInput(InputEvent.createPointerMoved(GROUND_X, GROUND_Y));

            Assertions.assertEquals(CursorContext.SCROLL_RIGHT, screen.getCursorResolver().findContext(), "the game driver's scroll edge");

            click(screen, PointerButton.LEFT, GROUND_X, GROUND_Y);
            selection.dragging = true;
            screen.update(KEY_SCROLL_MILLIS);

            Assertions.assertEquals(1, driver.keys, "the route hands the game driver the keys");
            Assertions.assertEquals(KEY_SCROLL_MILLIS, driver.millis);
            Assertions.assertEquals(KEY_SCROLL_MILLIS / screen.getInterfacePacer().getTickRate().getMillis(), driver.ticks,
                                    "the screen's interface pacer counts the ticks of the time for the game driver");
            Assertions.assertTrue(driver.dragging, "the edge scroll pauses while the game's selection drags");
            Assertions.assertEquals(3, selection.inputs, "the route hands the game's selection the pointer move, press and release");
            Assertions.assertEquals(1, selection.updates);
            Assertions.assertEquals(4, notices.events, "the screen frames every input event");
            Assertions.assertEquals(1, notices.updates);
            Assertions.assertNotEquals(CursorContext.SCROLL_RIGHT, screen.getCursorResolver().findContext(), "no scroll cursor during a drag");
            Assertions.assertTrue(selection.picks > 0, "the engine cursor finds the hovered unit through the game's picker");

            int ticks = driver.ticks;

            screen.update(0, GAME_INTERFACE_TICKS);

            Assertions.assertEquals(ticks + GAME_INTERFACE_TICKS, driver.ticks, "a game with a clock of its own passes its interface ticks");
            Assertions.assertThrows(IllegalArgumentException.class, () -> screen.update(0, -1));

            screen.update(STALL_MILLIS);

            Assertions.assertEquals(ticks + GAME_INTERFACE_TICKS + GameScreen.INTERFACE_MAXIMUM_TICKS_PER_UPDATE, driver.ticks,
                                    "a stalled client does not catch up in a burst");

            CommandTarget target = screen.pick(GROUND_X, GROUND_Y);

            Assertions.assertNotNull(target);
            Assertions.assertEquals(GAME_PICK_X, target.getX(), "the screen picks in the world through the game's picker");
            Assertions.assertEquals(GAME_PICK_Y, target.getY());
        }
    }

    @Test
    void a_game_builds_the_screen_with_its_own_issuer_world_view_hud_and_input_route() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        Game game = skirmish.getSession().getGame();
        Player player = skirmish.getSession().findLocalPlayer();
        ImageCanvas canvas = new ImageCanvas(WIDTH, HEIGHT);
        RecordingListener listener = new RecordingListener();
        KeyBindingTable<CommandAction> bindings = new KeyBindingTable<>();
        CountingLayer layer = new CountingLayer();
        AtomicInteger routed = new AtomicInteger();

        Assertions.assertNotNull(player);

        Unit keep = SkirmishScenario.spawnUnit(game, player, skirmish.getScenario().getKeep(), KEEP_X, KEEP_Y);

        Assertions.assertNotNull(keep);

        bindings.bind(Key.K, 0, new TrainAction(game, new TrainUnitCommandType(TRAIN_ID), skirmish.getScenario().getKeeper()), false);
        game.getSystem(EconomySystem.KEY).setAmount(player, skirmish.getScenario().getGold(), 0);

        try (BitmapFont font = new BitmapFont(canvas.getDevice(), createFace(), NO_COLOR_CODES);
             GameScreen screen = createScreenOfGameRoute(skirmish, canvas, font, bindings, layer, routed)) {
            GameHud hud = Assertions.assertInstanceOf(GameHud.class, screen.getHud());

            screen.addListener(listener);
            screen.getSelection().select(keep);
            draw(screen);
            click(screen, PointerButton.LEFT, GAME_BUTTON_SIZE / 2, GAME_BUTTON_SIZE / 2);
            screen.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.K, 0));
            screen.update(1);
            screen.setTheme(Theme.EMPTY);

            Assertions.assertSame(bindings, screen.getIssuer().getBindings(), "the screen holds the game's issuer");
            Assertions.assertTrue(hud.isCommanding(), "the screen tells the game's HUD that the local player commands");
            Assertions.assertEquals(1, hud.layoutCount, "the screen lays the game's HUD out");
            Assertions.assertEquals(screen.getCamera().getViewWidth(), screen.getCamera().getShownWidth(),
                                    "a HUD that sets no view insets leaves the whole screen to the world");
            Assertions.assertEquals(screen.getCamera().getViewHeight(), screen.getCamera().getShownHeight());
            Assertions.assertEquals(1, listener.pressCount, "the screen hears the button presses of the game's HUD");
            Assertions.assertEquals(List.of("Not enough gold."), listener.messages, "the game's issuer reports its refusals to the notices");
            Assertions.assertEquals(1, layer.drawCount, "the screen draws the game's world view");
            Assertions.assertEquals(1, layer.themeCount, "the screen themes the game's world view");
            Assertions.assertFalse(screen.getWorldView().getLayers().contains(screen.getPlacement()));
            Assertions.assertEquals(3, routed.get(), "the game's route hands its own handler the press, the release and the key");
        }
    }

    @Test
    void a_game_builds_the_screen_with_its_own_placement_and_a_layer_added_to_the_engine_world_layers() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        ImageCanvas canvas = new ImageCanvas(WIDTH, HEIGHT);
        CountingLayer terrain = new CountingLayer();
        CountingLayer added = new CountingLayer();
        List<PlacementLayer> placements = new ArrayList<>();

        try (BitmapFont font = new BitmapFont(canvas.getDevice(), createFace(), NO_COLOR_CODES);
             GameScreen screen = new GameScreen.Builder(skirmish.getSession(), skirmish.getView(), canvas, new UiLayerStack(), font,
                                                        new SquareProjection(), type -> type.getId().getName(), Locale.ENGLISH)
                     .setPlacement(context -> {
                         PlacementLayer placement = new PlacementLayer(context.getCanvas(), context.getView(),
                                                                       new WorldPicker(context.getView(), context.getCamera()));

                         placements.add(placement);

                         return placement;
                     })
                     .setWorldView(context -> {
                         List<WorldLayer> layers = GameScreen.createStandardWorldLayers(context, terrain, null, false);

                         layers.add(added);

                         return new WorldView(layers);
                     })
                     .build()) {
            List<WorldLayer> layers = screen.getWorldView().getLayers();

            draw(screen);

            Assertions.assertEquals(List.of(screen.getPlacement()), placements, "the screen holds the game's placement layer");
            Assertions.assertEquals(7, layers.size(), "the engine terrain, unit, selection, rally, placement and fog layers and the game's layer");
            Assertions.assertSame(terrain, layers.getFirst());
            Assertions.assertInstanceOf(SelectionLayer.class, layers.get(2));
            Assertions.assertSame(screen.getPlacement(), layers.get(4));
            Assertions.assertSame(added, layers.getLast());
            Assertions.assertEquals(1, terrain.drawCount);
            Assertions.assertEquals(1, added.drawCount);
        }
    }

    @Test
    void every_hud_listener_hears_the_refusals_until_removed_and_a_closed_screen_leaves_a_shared_issuer() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameSession session = skirmish.getSession();
        Game game = session.getGame();
        Player player = session.findLocalPlayer();
        ImageCanvas canvas = new ImageCanvas(WIDTH, HEIGHT);
        OrderedSelection selection = new OrderedSelection(OrderedSelection.UNBOUNDED_CAPACITY);
        CommandIssuer issuer = new StandardCommandIssuer(player, session.findCommandSink(), selection, new KeyBindingTable<>(), (x, y) -> null);
        TrainAction train = new TrainAction(game, new TrainUnitCommandType(TRAIN_ID), skirmish.getScenario().getKeeper());
        RecordingListener first = new RecordingListener();
        RecordingListener second = new RecordingListener();

        Assertions.assertNotNull(player);

        Unit keep = SkirmishScenario.spawnUnit(game, player, skirmish.getScenario().getKeep(), KEEP_X, KEEP_Y);

        Assertions.assertNotNull(keep);

        selection.select(keep);
        game.getSystem(EconomySystem.KEY).setAmount(player, skirmish.getScenario().getGold(), 0);

        try (BitmapFont font = new BitmapFont(canvas.getDevice(), createFace(), NO_COLOR_CODES)) {
            try (GameScreen screen = new GameScreen.Builder(session, skirmish.getView(), canvas, new UiLayerStack(), font, new SquareProjection(),
                                                            type -> type.getId().getName(), Locale.ENGLISH)
                    .setIssuer(context -> issuer)
                    .build()) {
                screen.addListener(first);
                screen.addListener(second);
                issuer.run(train, false);

                Assertions.assertEquals(List.of("Not enough gold."), first.messages);
                Assertions.assertEquals(List.of("Not enough gold."), second.messages);
                Assertions.assertTrue(screen.removeListener(first));
                Assertions.assertFalse(screen.removeListener(first), "a removed listener is held no more");

                issuer.run(train, false);

                Assertions.assertEquals(1, first.messages.size());
                Assertions.assertEquals(2, second.messages.size());
            }

            issuer.run(train, false);

            Assertions.assertEquals(2, second.messages.size(), "the closed screen hears the issuer no more");
        }
    }

    @Test
    void a_game_builds_the_screen_on_a_camera_of_its_own_that_outlives_the_screen() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameView view = skirmish.getView();
        ImageCanvas canvas = new ImageCanvas(WIDTH, HEIGHT);
        Camera camera = new Camera(new SquareProjection(), view.getMapWidth(), view.getMapHeight());

        try (BitmapFont font = new BitmapFont(canvas.getDevice(), createFace(), NO_COLOR_CODES)) {
            try (GameScreen screen = createScreenOnCamera(skirmish, canvas, font, camera)) {
                screen.layOut(WIDTH, HEIGHT);
                camera.moveTo(camera.getMaximumX(), camera.getMaximumY());

                Assertions.assertSame(camera, screen.getCamera());
                Assertions.assertSame(camera, screen.getCameraDriver().getCamera(), "the engine driver moves the game's camera");
                Assertions.assertEquals(WIDTH, camera.getScreenWidth(), "the layout gives the game's camera the screen size");
                Assertions.assertEquals(HEIGHT, camera.getScreenHeight());
                Assertions.assertEquals(screen.getHud().getViewInsetBottom(), camera.getViewInsetBottom(), "and the edges the HUD covers");
                Assertions.assertTrue(camera.getViewInsetBottom() > 0);
            }

            float x = camera.getX();
            float y = camera.getY();

            try (GameScreen screen = createScreenOnCamera(skirmish, canvas, font, camera)) {
                Assertions.assertSame(camera, screen.getCamera());
                Assertions.assertEquals(x, camera.getX(), "the next screen goes on from where the camera stood");
                Assertions.assertEquals(y, camera.getY());
            }
        }
    }

    @Test
    void a_game_shows_the_cursor_context_and_the_waiting_order_type_through_its_own_presenter() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameSession session = skirmish.getSession();
        OrderType move = skirmish.getScenario().getMove();
        OrderAction action = new OrderAction(session.getGame(), new IssueOrderCommandType(COMMAND_ID), move, true);
        ImageCanvas canvas = new ImageCanvas(WIDTH, HEIGHT);
        GameCursor cursor = new GameCursor();

        skirmish.runTicks(TICKS);

        Unit scout = skirmish.getView().findUnitAt(SCOUT_X, SCOUT_Y);

        Assertions.assertNotNull(scout);

        try (BitmapFont font = new BitmapFont(canvas.getDevice(), createFace(), NO_COLOR_CODES);
             GameScreen screen = SkirmishSessionScenario.createScreen(session, skirmish.getView(), canvas, new UiLayerStack(), font)) {
            draw(screen);
            screen.setCursor(cursor);
            SkirmishSessionScenario.getOrderedSelection(screen).select(scout);
            screen.getIssuer().run(action, false);
            screen.handleInput(InputEvent.createPointerMoved(GROUND_X, GROUND_Y));
            screen.update(0);

            Assertions.assertSame(CursorContext.TARGET, cursor.context, "the waiting move asks for its target");
            Assertions.assertSame(move, cursor.orderType, "with its order type");

            screen.getIssuer().cancel();
            screen.update(0);

            Assertions.assertSame(CursorContext.NORMAL, cursor.context, "the free ground");
            Assertions.assertNull(cursor.orderType, "no action waits");
            Assertions.assertEquals(2, cursor.showCount, "the cursor step tells the presenter at every update");

            screen.setCursor(null);
            screen.update(0);

            Assertions.assertEquals(2, cursor.showCount, "without presenter the screen leaves the pointer alone");
        }
    }

    @Test
    void the_parts_step_runs_the_timed_visuals_of_the_world_layers_before_the_frame_draws() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        ImageCanvas canvas = new ImageCanvas(WIDTH, HEIGHT);
        CountingLayer layer = new CountingLayer();

        try (BitmapFont font = new BitmapFont(canvas.getDevice(), createFace(), NO_COLOR_CODES);
             GameScreen screen = createScreenOfGameRoute(skirmish, canvas, font, new KeyBindingTable<>(), layer, new AtomicInteger())) {
            screen.updateParts(KEY_SCROLL_MILLIS, GAME_INTERFACE_TICKS);

            Assertions.assertEquals(1, layer.updateCount);
            Assertions.assertEquals(KEY_SCROLL_MILLIS, layer.updateMillis, "the layer gets the frame time");
            Assertions.assertEquals(GAME_INTERFACE_TICKS, layer.updateTicks, "and the interface ticks due");
            Assertions.assertEquals(0, layer.drawCount, "before the frame draws");

            screen.playEffects();
            screen.updatePlacement();
            screen.updateCursor();
            screen.layOut(WIDTH, HEIGHT);

            Assertions.assertEquals(1, layer.updateCount, "only the parts step updates the layers");

            screen.update(KEY_SCROLL_MILLIS, 0);
            draw(screen);

            Assertions.assertEquals(2, layer.updateCount, "the update runs the parts step");
            Assertions.assertEquals(2 * KEY_SCROLL_MILLIS, layer.updateMillis);
            Assertions.assertEquals(GAME_INTERFACE_TICKS, layer.updateTicks);
            Assertions.assertEquals(1, layer.drawCount);
        }
    }

    @Test
    void the_frame_time_gives_the_world_layers_the_game_ticks_of_the_frame_the_pause_and_a_jump_once() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        ImageCanvas canvas = new ImageCanvas(WIDTH, HEIGHT);
        CountingLayer layer = new CountingLayer();

        try (BitmapFont font = new BitmapFont(canvas.getDevice(), createFace(), NO_COLOR_CODES);
             GameScreen screen = createScreenOfGameRoute(skirmish, canvas, font, new KeyBindingTable<>(), layer, new AtomicInteger())) {
            skirmish.runTicks(TICKS);
            screen.updateParts(KEY_SCROLL_MILLIS, 0);

            Assertions.assertEquals(TICKS, layer.lastGameTicks, "the ticks the game ran since the screen opened");
            Assertions.assertEquals(TICKS, screen.getFrameTime().getGameTicks());
            Assertions.assertFalse(layer.lastPaused);
            Assertions.assertFalse(layer.lastJumped);

            screen.setPaused(true);
            screen.updateParts(KEY_SCROLL_MILLIS, 0);

            Assertions.assertEquals(0, layer.lastGameTicks);
            Assertions.assertTrue(layer.lastPaused, "the screen reports the pause its owner set");

            screen.setPaused(false);
            screen.reportTimeJump();
            skirmish.runTicks(TICKS);
            screen.updateParts(KEY_SCROLL_MILLIS, 0);

            Assertions.assertTrue(layer.lastJumped);
            Assertions.assertEquals(0, layer.lastGameTicks, "a jump runs no ticks for the layers");

            skirmish.runTicks(1);
            screen.updateParts(KEY_SCROLL_MILLIS, 0);

            Assertions.assertFalse(layer.lastJumped, "a jump is reported for one frame");
            Assertions.assertEquals(1, layer.lastGameTicks);
        }
    }

    @Test
    void the_edge_scroll_the_cursor_and_the_footprint_follow_a_pointer_the_game_supplies() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        UnitType keepType = skirmish.getScenario().getKeep();
        ImageCanvas canvas = new ImageCanvas(WIDTH, HEIGHT);
        GamePointer pointer = new GamePointer(WIDTH - 1, GROUND_Y);

        try (BitmapFont font = new BitmapFont(canvas.getDevice(), createFace(), NO_COLOR_CODES);
             GameScreen standard = SkirmishSessionScenario.createScreen(skirmish.getSession(), skirmish.getView(), canvas, new UiLayerStack(), font);
             GameScreen screen = createScreenOnPointer(skirmish, canvas, font, pointer)) {
            Camera camera = screen.getCamera();
            PlacementLayer placement = screen.getPlacement();

            Assertions.assertSame(standard.getInput(), standard.getPointer(), "the input route's last move by default");
            Assertions.assertSame(pointer, screen.getPointer());

            screen.layOut(WIDTH, HEIGHT);
            camera.moveTo(camera.getMinimumX(), camera.getMinimumY());

            float cameraX = camera.getX();

            screen.handleInput(InputEvent.createPointerMoved(GROUND_X, GROUND_Y));
            screen.update(KEY_SCROLL_MILLIS);

            Assertions.assertTrue(camera.getX() > cameraX, "the edge scroll follows the game's pointer, not the route's last move");
            Assertions.assertEquals(CursorContext.SCROLL_RIGHT, screen.getCursorResolver().findContext(), "and so does the cursor");

            pointer.moveTo(NO_POINTER, GROUND_Y);
            cameraX = camera.getX();
            screen.update(KEY_SCROLL_MILLIS);

            Assertions.assertEquals(cameraX, camera.getX(), "a pointer outside the window scrolls nothing");
            Assertions.assertEquals(CursorContext.NORMAL, screen.getCursorResolver().findContext(), "and hovers nothing");

            pointer.moveTo(GROUND_X, GROUND_Y);
            placement.show(keepType);
            screen.layOut(WIDTH, HEIGHT);

            int centerX = placement.getCenterX();

            pointer.moveTo(GROUND_X - POINTER_SHIFT, GROUND_Y);
            screen.layOut(WIDTH, HEIGHT);

            Assertions.assertTrue(placement.getCenterX() < centerX, "the layout places the footprint at the game's pointer");
        }
    }

    @Test
    void a_hud_part_the_games_renderer_draws_is_laid_out_found_and_picked_like_the_engine_parts() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        ImageCanvas canvas = new ImageCanvas(WIDTH, HEIGHT);
        GameMinimap minimap = new GameMinimap();
        Widget area = minimap.getWidget();

        try (BitmapFont font = new BitmapFont(canvas.getDevice(), createFace(), NO_COLOR_CODES);
             GameScreen screen = SkirmishSessionScenario.createScreen(skirmish.getSession(), skirmish.getView(), canvas, new UiLayerStack(), font)) {
            Camera camera = screen.getCamera();

            screen.getHud().setMinimapDisplay(minimap);
            screen.layOut(WIDTH, HEIGHT);
            screen.update(KEY_SCROLL_MILLIS);

            float centerX = area.getLeft() + area.getWidth() / 2;
            float centerY = area.getTop() + area.getHeight() / 2;
            CommandTarget target = screen.pick(centerX, centerY);

            Assertions.assertTrue(area.isShown(), "the engine layout places the game's part");
            Assertions.assertTrue(area.getWidth() > 0);
            Assertions.assertTrue(area.getHeight() > 0);
            Assertions.assertEquals(WIDTH, camera.getScreenWidth(), "the layout step runs without drawing");
            Assertions.assertEquals(screen.getHud().getViewInsetBottom(), camera.getViewInsetBottom());
            Assertions.assertTrue(screen.getStandardCursorResolver().isOverHud(centerX, centerY), "the pointer over the part is over the HUD");
            Assertions.assertNotNull(target);
            Assertions.assertEquals(GAME_PICK_X, target.getX(), "the screen picks through the game's part");
            Assertions.assertEquals(GAME_PICK_Y, target.getY());
            Assertions.assertEquals(KEY_SCROLL_MILLIS, minimap.millis, "the screen moves the part's time on");
        }
    }

    @Test
    void a_game_runs_the_update_steps_in_an_order_of_its_own_and_the_update_runs_them_in_the_default_order() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        ImageCanvas canvas = new ImageCanvas(WIDTH, HEIGHT);
        TickEffects effects = skirmish.getSession().getSimulation().getEffects();
        CursorController cursor = new CursorController(new HeadlessCursorSurface());
        CursorContext gather = CursorContext.of("gather", CursorContext.TARGET);
        List<Integer> heard = new ArrayList<>();

        skirmish.runTicks(TICKS);

        try (BitmapFont font = new BitmapFont(canvas.getDevice(), createFace(), NO_COLOR_CODES);
             GameScreen screen = createScreenOfGameParts(skirmish, canvas, font)) {
            GameCameraDriver driver = Assertions.assertInstanceOf(GameCameraDriver.class, screen.getCameraDriver());
            GameNotices notices = Assertions.assertInstanceOf(GameNotices.class, screen.getNotices());

            effects.submit(TICKS, screen, "first", () -> heard.add(notices.updates));
            screen.setCursor(cursor);
            screen.setCursorResolver(() -> gather);
            screen.updateParts(0, GAME_INTERFACE_TICKS);

            Assertions.assertEquals(GAME_INTERFACE_TICKS, driver.ticks);
            Assertions.assertEquals(1, notices.updates, "the parts step updates the parts");
            Assertions.assertTrue(heard.isEmpty(), "and plays no effect");
            Assertions.assertNotSame(gather, cursor.getContext(), "nor shows the cursor");

            screen.playEffects();
            screen.updateCursor();

            Assertions.assertEquals(List.of(1), heard, "the game plays the effects after the parts");
            Assertions.assertSame(gather, cursor.getContext());

            effects.submit(TICKS, screen, "second", () -> heard.add(notices.updates));
            screen.update(0, 0);

            Assertions.assertEquals(List.of(1, 1), heard, "the update plays the effects before it updates the parts");
            Assertions.assertEquals(2, notices.updates);
            Assertions.assertThrows(IllegalArgumentException.class, () -> screen.updateParts(0, -1));
        }
    }
}
