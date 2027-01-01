package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.*;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests that a scroll pane moves its content by the scroll offset, its bar and the wheel, scrolls a focused widget of its content into view,
 * reports the user's changes, takes presses only inside its bounds, and keeps the clips its content sets within its bounds.
 */
final class ScrollPaneTest {
    private static final float WIDTH = 100;
    private static final float HEIGHT = 50;
    private static final float CONTENT_HEIGHT = 200;
    private static final float BAR_WIDTH = 12;
    private static final int STEP = 10;

    private static final int ROW_ID = 1;
    private static final float ROW_TOP = 120;
    private static final float ROW_HEIGHT = 20;
    private static final int ROW_COUNT = 10;

    /**
     * Takes presses and draws nothing.
     */
    private static final class Row extends Widget {
        @Override
        public boolean isPressable() {
            return true;
        }

        @Override
        protected void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
        }
    }

    /**
     * Limits its drawing to its bounds and lifts the limit again, as a widget that clips its text does.
     */
    private static final class ClippingRow extends Widget {
        @Override
        protected void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
            canvas.setClip((int) x, (int) y, (int) this.getWidth(), (int) this.getHeight());
            canvas.setClip(0, 0, -1, -1);
        }
    }

    /**
     * Limits its drawing to a rectangle under a moved and scaled transform of its own, lifts the limit and restores the transform.
     */
    private static final class TransformedClippingRow extends Widget {
        @Override
        protected void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
            try (CanvasState ignored = canvas.save()) {
                canvas.translate(x + 10, y + 20);
                canvas.scale(2, 2);
                canvas.setClip(0, 0, 50, 50);
                canvas.setClip(0, 0, -1, -1);
            }
        }
    }

    /**
     * Records the clips set on it in drawing coordinates, the rectangle around the transformed one, and draws nothing.
     */
    private static final class ClipRecordingCanvas implements Canvas {
        private final @NotNull List<@NotNull List<@NotNull Integer>> clips;
        private final @NotNull Affine2 transform;

        private ClipRecordingCanvas() {
            this.clips     = new ArrayList<>();
            this.transform = new Affine2();
        }

        @Override
        public void begin(int width, int height) {
        }

        @Override
        public int getWidth() {
            return (int) WIDTH;
        }

        @Override
        public int getHeight() {
            return (int) WIDTH;
        }

        @Override
        public void setClip(int x, int y, int width, int height) {
            if (width < 0) {
                this.clips.add(List.of(x, y, width, height));

                return;
            }

            Affine2 current = this.transform;
            int left = Math.round(Math.min(current.transformX(x, y), current.transformX(x + width, y + height)));
            int top = Math.round(Math.min(current.transformY(x, y), current.transformY(x + width, y + height)));
            int right = Math.round(Math.max(current.transformX(x, y), current.transformX(x + width, y + height)));
            int bottom = Math.round(Math.max(current.transformY(x, y), current.transformY(x + width, y + height)));

            this.clips.add(List.of(left, top, right - left, bottom - top));
        }

        @Override
        public @NotNull CanvasState save() {
            Affine2 saved = new Affine2(this.transform);

            return () -> this.transform.set(saved);
        }

        @Override
        public void translate(float x, float y) {
            this.transform.translate(x, y);
        }

        @Override
        public void scale(float x, float y) {
            this.transform.scale(x, y);
        }

        @Override
        public void rotate(float radians) {
            this.transform.rotate(radians);
        }

        @Override
        public void transform(@NotNull Affine2 transform) {
            this.transform.concatenate(transform);
        }

        @Override
        public float getOpacity() {
            return 1;
        }

        @Override
        public void setOpacity(float opacity) {
        }

        @Override
        public @NotNull BlendMode getBlendMode() {
            return BlendMode.ALPHA_COVERAGE;
        }

        @Override
        public @NotNull Texture uploadTexture(int width, int height, int @NotNull [] colors, @NotNull TextureSampling sampling) {
            throw Exceptions.newUnsupportedOperationException("The recording canvas uploads no textures.");
        }

        @Override
        public void drawTexture(@NotNull Texture texture, float x, float y, float width, float height, int color) {
        }

        @Override
        public void drawTexture(@NotNull Texture texture, float x, float y, float width, float height,
                                float left, float top, float right, float bottom,
                                int color) {
        }

        @Override
        public void fillRectangle(float x, float y, float width, float height, int color) {
        }

        @Override
        public void drawRectangle(float x, float y, float width, float height, float thickness, int color) {
        }

        @Override
        public void drawLine(float sourceX, float sourceY, float destinationX, float destinationY, float thickness, int color) {
        }

        @Override
        public void end() {
        }
    }

    private static @NotNull UiLayer host(@NotNull ScrollPane pane) {
        UiLayer layer = new UiLayer("pane", new Theme.Builder().set(ScrollPane.BAR_WIDTH, BAR_WIDTH).build(), false);

        layer.setBounds(0, 0, WIDTH * 2, WIDTH * 3);
        pane.setBounds(0, 0, WIDTH, HEIGHT);
        layer.add(pane);

        return layer;
    }

    @Test
    void the_content_follows_the_scroll_offset_and_takes_presses_only_inside_the_pane() {
        ScrollPane pane = new ScrollPane();
        Row row = new Row();
        UiLayer layer = host(pane);

        row.setId(ROW_ID);
        row.setBounds(0, ROW_TOP, WIDTH, ROW_HEIGHT);
        pane.getContent().add(row);
        pane.setContentHeight(CONTENT_HEIGHT);

        Assertions.assertEquals(CONTENT_HEIGHT - HEIGHT, pane.getMaximumScroll());
        Assertions.assertEquals(WIDTH - BAR_WIDTH, pane.getContent().getWidth(), "the bar takes its width while the content is taller");
        Assertions.assertNotSame(row, layer.findWidgetAt(10, ROW_TOP + 5), "a row scrolled below the pane takes no press");

        pane.setScroll(100);

        Assertions.assertEquals(-100, pane.getContent().getY());
        Assertions.assertSame(row, layer.findWidgetAt(10, ROW_TOP - 100 + 5));

        pane.setScroll(1000);

        Assertions.assertEquals(pane.getMaximumScroll(), pane.getScroll());

        pane.setContentHeight(HEIGHT);

        Assertions.assertEquals(0, pane.getScroll());
        Assertions.assertEquals(WIDTH, pane.getContent().getWidth(), "a content that fits shows no bar");
    }

    @Test
    void the_bar_and_the_wheel_move_the_offset_and_report_the_changes_of_the_user() {
        ScrollPane pane = new ScrollPane();
        int[] changes = new int[1];
        UiLayer layer = host(pane);

        pane.setContentHeight(CONTENT_HEIGHT);
        pane.setStep(STEP);
        layer.getController().bind(pane).onChanged(changed -> changes[0]++);

        layer.pressAt(WIDTH - BAR_WIDTH / 2, HEIGHT - 5);
        layer.release(WIDTH - BAR_WIDTH / 2, HEIGHT - 5);

        Assertions.assertEquals((int) HEIGHT, pane.getScroll(), "a press on the bar's track after the thumb moves a page");
        Assertions.assertEquals(-HEIGHT, pane.getContent().getY());

        layer.setHovered(pane);
        layer.handleWheel(2);

        Assertions.assertEquals((int) HEIGHT + 2 * STEP, pane.getScroll());
        Assertions.assertEquals(2, changes[0]);

        pane.setContentHeight(HEIGHT);

        Assertions.assertFalse(pane.handleWheel(1), "a content that fits leaves the wheel to the layer");
    }

    private static @NotNull List<@NotNull CheckBox> addCheckBoxRows(@NotNull ScrollPane pane) {
        List<CheckBox> rows = new ArrayList<>();

        for (int index = 0; index < ROW_COUNT; index++) {
            CheckBox row = new CheckBox("row", false);

            row.setBounds(0, index * ROW_HEIGHT, WIDTH, ROW_HEIGHT);
            pane.getContent().add(row);
            rows.add(row);
        }

        pane.setContentHeight(ROW_COUNT * ROW_HEIGHT);

        return rows;
    }

    @Test
    void the_wheel_over_a_widget_of_the_content_that_does_not_use_it_moves_the_offset() {
        ScrollPane pane = new ScrollPane();
        UiLayer layer = host(pane);
        List<CheckBox> rows = addCheckBoxRows(pane);

        pane.setStep(STEP);
        layer.setHovered(rows.getFirst());

        Assertions.assertTrue(layer.handleWheel(2));
        Assertions.assertEquals(2 * STEP, pane.getScroll());
    }

    @Test
    void a_focused_widget_of_the_content_is_scrolled_into_view() {
        ScrollPane pane = new ScrollPane();
        UiLayer layer = host(pane);
        List<CheckBox> rows = addCheckBoxRows(pane);
        int[] changes = new int[1];

        layer.getController().bind(pane).onChanged(changed -> changes[0]++);

        for (int index = 0; index < ROW_COUNT; index++) {
            layer.handleKey(UiKey.TAB);
        }

        Assertions.assertSame(rows.getLast(), layer.findFocused());
        Assertions.assertEquals((int) (ROW_COUNT * ROW_HEIGHT - HEIGHT), pane.getScroll(), "the last row's bottom meets the pane's bottom");

        layer.setFocused(rows.getFirst());

        Assertions.assertEquals(0, pane.getScroll(), "the first row's top meets the pane's top");
        Assertions.assertTrue(changes[0] > 0);
    }

    @Test
    void the_clips_of_the_content_stay_within_the_pane() {
        ScrollPane pane = new ScrollPane();
        ClippingRow row = new ClippingRow();
        UiLayer layer = host(pane);
        ClipRecordingCanvas canvas = new ClipRecordingCanvas();

        row.setBounds(0, 30, WIDTH, 40);
        pane.getContent().add(row);
        pane.setContentHeight(HEIGHT);
        layer.draw(canvas);

        Assertions.assertEquals(List.of(List.of(0, 0, (int) WIDTH, (int) HEIGHT),
                                        List.of(0, 30, (int) WIDTH, (int) HEIGHT - 30),
                                        List.of(0, 0, (int) WIDTH, (int) HEIGHT),
                                        List.of(0, 0, -1, -1)), canvas.clips);
    }

    @Test
    void the_clips_of_the_content_set_under_a_transform_stay_within_the_pane() {
        ScrollPane pane = new ScrollPane();
        TransformedClippingRow row = new TransformedClippingRow();
        UiLayer layer = host(pane);
        ClipRecordingCanvas canvas = new ClipRecordingCanvas();

        row.setBounds(0, 0, WIDTH, HEIGHT);
        pane.getContent().add(row);
        pane.setContentHeight(HEIGHT);
        layer.draw(canvas);

        Assertions.assertEquals(List.of(List.of(0, 0, (int) WIDTH, (int) HEIGHT),
                                        List.of(10, 20, (int) WIDTH - 10, (int) HEIGHT - 20),
                                        List.of(0, 0, (int) WIDTH, (int) HEIGHT),
                                        List.of(0, 0, -1, -1)), canvas.clips);
        Assertions.assertTrue(canvas.transform.isIdentity(), "the row's transform is restored");
    }
}
