package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.SkirmishSessionScenario;
import org.fogofwarlabs.sc4j.engine.client.game.GameScreen;
import org.fogofwarlabs.sc4j.engine.client.game.StandardCursorResolver;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.text.TextStyle;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayerStack;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Tests the hit test of a HUD area: by default its whole rectangle, else its hit shape, which the HUD layer and the game screen's HUD step, cursor
 * resolver and target picker follow, also where the shape reaches past the area's bounds; and the left presses a pressable area runs through its
 * press handler, a solid area over it keeping them from it, and an area that is not solid still counting as HUD for the screen's cursor and picks.
 */
final class HudAreaTest {
    private static final int WIDTH = 800;
    private static final int HEIGHT = 600;
    private static final int LINE_HEIGHT = 10;

    private static final float AREA_SIZE = 100;
    private static final float INSIDE_AREA = AREA_SIZE / 2;
    private static final float OFF_AREA = AREA_SIZE * 2;

    /**
     * How far the shaped art reaches above the console strip, in logical units.
     */
    private static final float ART_RISE = 40;
    /**
     * The art of a console plate that reaches {@link #ART_RISE} above its strip over the left half and is transparent over the right half.
     */
    private static final @NotNull HudHitShape LEFT_HALF_RAISED = (area, x, y) -> x >= 0 && x < area.getWidth() / 2 &&
                                                                                 y >= -ART_RISE && y < area.getHeight();

    /**
     * Measures nothing and draws nothing.
     */
    private static final class EmptyFont implements Font {
        /**
         * @return the distance between the tops of two lines in font units (times the style's scale on the canvas)
         */
        @Override
        public int getLineHeight() {
            return LINE_HEIGHT;
        }

        /**
         * @return the style of the forms without one: the font's own colour codes and kerning at one canvas unit per font unit
         */
        @Override
        public @NotNull TextStyle getDefaultStyle() {
            return TextStyle.DEFAULT;
        }


        /**
         * Measures how far the pen moves over a line in a style.
         *
         * @param text  the line, without line breaks
         * @param style the style: its colour codes do not advance, its kerning and scale apply
         * @return the advance of the line in canvas units
         */
        @Override
        public float measure(@NotNull CharSequence text, @NotNull TextStyle style) {
            return 0;
        }

        /**
         * Draws a line in a style. The pen starts at {@code x} and moves by each advance times the style's scale, in canvas units.
         *
         * @param canvas the canvas that draws, between its {@link Canvas#begin} and {@link Canvas#end}
         * @param text   the line, without line breaks
         * @param x      the left edge of the pen in canvas units
         * @param y      the line top in canvas units
         * @param color  the packed {@code 0xRRGGBBAA} colour the line starts in
         * @param style  the style of the line
         * @return the pen position after the line
         */
        @Override
        public float draw(@NotNull Canvas canvas, @NotNull CharSequence text, float x, float y, int color, @NotNull TextStyle style) {
            return x;
        }
    }

    /**
     * Notes the presses, releases and cancels of an area; a release on the area activates it.
     */
    private static final class RecordingPresses implements HudPressHandler {
        private final @NotNull List<@NotNull String> events;

        private RecordingPresses() {
            this.events = new ArrayList<>();
        }

        /**
         * Called when a left press goes to the area.
         *
         * @param area the pressed area
         * @param x    the x relative to the area's left edge
         * @param y    the y relative to the area's top edge
         * @return {@code true} if the press itself activates the area (the layer reports it), {@code false} otherwise
         */
        @Override
        public boolean onPressed(@NotNull HudArea area, float x, float y) {
            this.events.add("pressed");

            return false;
        }

        /**
         * Called when the press of the area is released, on the area or elsewhere; the area no longer holds the press. Only a release on the area
         * activates it: the layer reports no activation for a release elsewhere.
         *
         * @param area   the released area
         * @param x      the x relative to the area's left edge
         * @param y      the y relative to the area's top edge
         * @param inside {@code true} if the release lies on the area (a press there would go to it), {@code false} if it lies elsewhere
         * @return {@code true} if a release on the area activates it (the layer reports it), {@code false} otherwise
         */
        @Override
        public boolean onReleased(@NotNull HudArea area, float x, float y, boolean inside) {
            this.events.add(inside ? "released on" : "released off");

            return inside;
        }

        /**
         * Called when the layer drops the press of the area without a release: a new press of the HUD, the area hidden or leaving the HUD, the HUD
         * closing, a modal layer opening over the game screen. The area no longer holds the press, and nothing activates.
         *
         * @param area the area whose press ended
         */
        @Override
        public void onPressCanceled(@NotNull HudArea area) {
            this.events.add("canceled");
        }
    }

    private static @NotNull InputEvent createRightPress(float x, float y) {
        return InputEvent.createButtonPressed(PointerButton.RIGHT, 0, x, y, false);
    }

    private static @NotNull InputEvent createLeftPress(float x, float y) {
        return InputEvent.createButtonPressed(PointerButton.LEFT, 0, x, y, false);
    }

    private static @NotNull InputEvent createLeftRelease(float x, float y) {
        return InputEvent.createButtonReleased(PointerButton.LEFT, 0, x, y);
    }

    /**
     * Creates a {@link HudLayer} instance as large as the screen with an area at its origin.
     *
     * @param area the area, {@link #AREA_SIZE} square
     * @return the created {@link HudLayer} instance
     */
    private static @NotNull HudLayer createHud(@NotNull HudArea area) {
        HudLayer hud = new HudLayer(Theme.EMPTY, new HudTexts(Locale.ENGLISH));

        hud.setBounds(0, 0, WIDTH, HEIGHT);
        area.setBounds(0, 0, AREA_SIZE, AREA_SIZE);
        hud.add(area);

        return hud;
    }

    @Test
    void contains_should_take_the_whole_rectangle_by_default() {
        HudArea area = new HudArea();

        area.setBounds(0, 0, AREA_SIZE, AREA_SIZE);

        Assertions.assertSame(HudHitShape.RECTANGLE, area.getHitShape());
        Assertions.assertTrue(area.contains(0, 0));
        Assertions.assertTrue(area.contains(AREA_SIZE - 1, AREA_SIZE - 1));
        Assertions.assertFalse(area.contains(AREA_SIZE, 0), "the right edge lies outside");
        Assertions.assertFalse(area.contains(0, -1));
    }

    @Test
    void hud_layer_takes_the_pointer_on_an_area_only_where_its_hit_shape_takes_it() {
        HudLayer hud = new HudLayer(Theme.EMPTY, new HudTexts(Locale.ENGLISH));
        HudArea area = new HudArea(LEFT_HALF_RAISED);

        hud.setConsolePlate(() -> area);
        hud.layOut(WIDTH, HEIGHT);

        float leftX = WIDTH / 4f;
        float rightX = WIDTH * 3 / 4f;
        float artY = area.getTop() + area.getHeight() / 2;
        float raisedY = area.getTop() - ART_RISE / 2;

        Assertions.assertSame(area, hud.findSolidAt(leftX, artY), "the shaped art takes the pointer");
        Assertions.assertSame(area, hud.findSolidAt(leftX, raisedY), "also above the strip the layout gives the area");
        Assertions.assertNull(hud.findSolidAt(rightX, artY), "the transparent part lets the pointer through");
        Assertions.assertTrue(area.isAt(leftX, raisedY));
        Assertions.assertTrue(hud.takesPointerAt(leftX, raisedY));
        Assertions.assertFalse(hud.takesPointerAt(rightX, artY));
        Assertions.assertTrue(hud.handleInput(createRightPress(leftX, artY)), "a press on the art belongs to the HUD");
        Assertions.assertFalse(hud.handleInput(createRightPress(rightX, artY)), "a press on the transparent part goes on to the world");
    }

    @Test
    void game_screen_routes_and_picks_through_a_hud_area_by_its_hit_shape() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        HudArea area = new HudArea(LEFT_HALF_RAISED);

        try (GameScreen screen = SkirmishSessionScenario.createScreen(skirmish.getSession(), skirmish.getView(), new ImageCanvas(WIDTH, HEIGHT),
                                                                      new UiLayerStack(), new EmptyFont())) {
            HudLayer hud = screen.getHud();
            StandardCursorResolver resolver = screen.getStandardCursorResolver();

            hud.setConsolePlate(() -> area);
            hud.setMinimapDisplay(null);
            hud.setSelectionDisplay(null);
            hud.setCommandDisplay(null);
            screen.layOut(WIDTH, HEIGHT);

            float leftX = WIDTH / 4f;
            float rightX = WIDTH * 3 / 4f;
            float artY = area.getTop() + area.getHeight() / 2;
            float raisedY = area.getTop() - ART_RISE / 2;

            Assertions.assertTrue(resolver.isOverHud(leftX, raisedY), "the pointer over the raised art is over the HUD");
            Assertions.assertFalse(resolver.isOverHud(rightX, artY), "the pointer over the transparent part is over the world");
            Assertions.assertTrue(screen.handleHudInput(createRightPress(leftX, artY)), "the screen's HUD step takes a press on the art");
            Assertions.assertFalse(screen.handleHudInput(createRightPress(rightX, artY)), "and leaves a press on the transparent part");
            Assertions.assertNull(screen.pick(leftX, raisedY), "the raised art shows no map");
            Assertions.assertNotNull(screen.pick(rightX, artY), "the transparent part picks the world under it");
        }
    }

    @Test
    void hud_layer_runs_the_left_presses_of_a_pressable_area_through_its_handler() {
        RecordingPresses presses = new RecordingPresses();
        HudArea area = new HudArea(HudHitShape.RECTANGLE, presses);
        HudLayer hud = createHud(area);
        List<Widget> activated = new ArrayList<>();

        hud.getController().bindAll().onActivated(activated::add);

        Assertions.assertTrue(area.isPressable());
        Assertions.assertTrue(hud.handleInput(createLeftPress(INSIDE_AREA, INSIDE_AREA)));
        Assertions.assertTrue(hud.handleInput(createLeftRelease(INSIDE_AREA, INSIDE_AREA)));
        Assertions.assertTrue(hud.handleInput(createLeftPress(INSIDE_AREA, INSIDE_AREA)));
        Assertions.assertTrue(hud.handleInput(createLeftRelease(OFF_AREA, OFF_AREA)), "the HUD takes the release of its press");
        Assertions.assertTrue(hud.handleInput(createLeftPress(INSIDE_AREA, INSIDE_AREA)));
        Assertions.assertFalse(hud.handleInput(createLeftPress(OFF_AREA, OFF_AREA)), "a press elsewhere after a lost release goes to the world");
        Assertions.assertTrue(hud.handleInput(createRightPress(INSIDE_AREA, INSIDE_AREA)), "a solid area keeps the other buttons from the world");
        Assertions.assertEquals(List.of("pressed", "released on", "pressed", "released off", "pressed", "canceled"), presses.events);
        Assertions.assertEquals(List.of(area), activated, "only the release on the area activates it");
    }

    @Test
    void area_that_is_not_solid_takes_only_the_left_presses_its_handler_runs() {
        RecordingPresses presses = new RecordingPresses();
        HudArea area = new HudArea(HudHitShape.RECTANGLE, presses, false);
        HudLayer hud = createHud(area);

        Assertions.assertFalse(area.isSolid());
        Assertions.assertNull(hud.findSolidAt(INSIDE_AREA, INSIDE_AREA));
        Assertions.assertFalse(hud.handleInput(createRightPress(INSIDE_AREA, INSIDE_AREA)), "the other buttons go on to the world");
        Assertions.assertTrue(hud.handleInput(createLeftPress(INSIDE_AREA, INSIDE_AREA)));
        Assertions.assertTrue(hud.handleInput(createLeftRelease(INSIDE_AREA, INSIDE_AREA)));
        Assertions.assertEquals(List.of("pressed", "released on"), presses.events);
    }

    @Test
    void game_screen_counts_an_area_that_is_not_solid_as_hud_for_its_cursor_and_picks() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        HudArea area = new HudArea(LEFT_HALF_RAISED, new RecordingPresses(), false);

        try (GameScreen screen = SkirmishSessionScenario.createScreen(skirmish.getSession(), skirmish.getView(), new ImageCanvas(WIDTH, HEIGHT),
                                                                      new UiLayerStack(), new EmptyFont())) {
            HudLayer hud = screen.getHud();

            hud.setConsolePlate(() -> area);
            hud.setMinimapDisplay(null);
            hud.setSelectionDisplay(null);
            hud.setCommandDisplay(null);
            screen.layOut(WIDTH, HEIGHT);

            float leftX = WIDTH / 4f;
            float rightX = WIDTH * 3 / 4f;
            float artY = area.getTop() + area.getHeight() / 2;

            Assertions.assertFalse(screen.handleHudInput(createRightPress(leftX, artY)), "the HUD step leaves the other buttons on the area");
            Assertions.assertTrue(screen.getStandardCursorResolver().isOverHud(leftX, artY), "the cursor counts the area as over the HUD");
            Assertions.assertNull(screen.pick(leftX, artY), "the engine picker picks no world target on the area");
            Assertions.assertNotNull(screen.pick(rightX, artY), "the part its shape leaves picks the world under it");
        }
    }

    @Test
    void solid_area_over_a_pressable_area_keeps_the_presses_from_it() {
        RecordingPresses presses = new RecordingPresses();
        HudArea bar = new HudArea(HudHitShape.RECTANGLE, presses, false);
        AtomicBoolean covering = new AtomicBoolean(true);
        HudArea cover = new HudArea((area, x, y) -> covering.get());
        HudLayer hud = createHud(bar);

        hud.add(cover);

        Assertions.assertTrue(hud.handleInput(createLeftPress(INSIDE_AREA, INSIDE_AREA)), "the cover takes the press");
        Assertions.assertTrue(hud.handleInput(createLeftRelease(INSIDE_AREA, INSIDE_AREA)));
        Assertions.assertNull(hud.findWidgetAt(INSIDE_AREA, INSIDE_AREA));
        Assertions.assertSame(cover, hud.findSolidAt(INSIDE_AREA, INSIDE_AREA));
        Assertions.assertEquals(List.of(), presses.events, "the area under the cover hears nothing");

        covering.set(false);

        Assertions.assertSame(bar, hud.findWidgetAt(INSIDE_AREA, INSIDE_AREA));
    }

    @Test
    void close_should_cancel_the_press_an_area_holds() {
        RecordingPresses presses = new RecordingPresses();
        HudArea area = new HudArea(HudHitShape.RECTANGLE, presses);
        HudLayer hud = createHud(area);

        hud.handleInput(createLeftPress(INSIDE_AREA, INSIDE_AREA));
        hud.close();

        Assertions.assertFalse(area.isPressed());
        Assertions.assertEquals(List.of("pressed", "canceled"), presses.events);
    }

    @Test
    void game_screen_runs_the_presses_of_a_pressable_area_in_its_hud_step() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        RecordingPresses presses = new RecordingPresses();
        HudArea area = new HudArea(HudHitShape.RECTANGLE, presses);

        try (GameScreen screen = SkirmishSessionScenario.createScreen(skirmish.getSession(), skirmish.getView(), new ImageCanvas(WIDTH, HEIGHT),
                                                                      new UiLayerStack(), new EmptyFont())) {
            HudLayer hud = screen.getHud();

            hud.setConsolePlate(() -> area);
            hud.setMinimapDisplay(null);
            hud.setSelectionDisplay(null);
            hud.setCommandDisplay(null);
            screen.layOut(WIDTH, HEIGHT);

            float x = area.getLeft() + area.getWidth() / 2;
            float y = area.getTop() + area.getHeight() / 2;

            Assertions.assertTrue(screen.handleInput(createLeftPress(x, y)));
            Assertions.assertTrue(screen.handleInput(createLeftRelease(x, y)));
            Assertions.assertEquals(List.of("pressed", "released on"), presses.events);
        }
    }
}
