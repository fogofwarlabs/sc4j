package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.display.UiSurface;
import org.fogofwarlabs.sc4j.engine.client.render.*;
import org.fogofwarlabs.sc4j.engine.client.render.material.SpriteMaterial;
import org.fogofwarlabs.sc4j.engine.client.render.sprite.SpriteDraw;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.StyleKey;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Shows a vertically scrolled part of a taller content: the content ({@link #getContent}) lies in the pane at the scroll offset, as wide as the
 * pane less the bar and as high as its content height ({@link #setContentHeight}). The pane draws its children only inside its bounds, a clip
 * that a child's own clip stays within, and takes presses only there. While the content is taller than the pane, a {@link ScrollBar} at the
 * right edge moves the offset: a press or drag on it, the wheel over the pane and over its widgets that do not use the wheel and Up and Down on
 * the focused bar by the step ({@link #setStep}), Page Up and Page Down by the pane's height. A widget of the content that takes the focus is
 * scrolled into view. User changes of the offset are reported ({@link #reportChanged}).
 * <p>
 * The pane itself draws nothing; the bar's width is the theme's {@link #BAR_WIDTH}.
 */
public class ScrollPane extends Container {
    /**
     * The width of a pane's scroll bar.
     */
    public static final @NotNull StyleKey<Float> BAR_WIDTH = StyleKey.of("scroll-pane-bar-width", 12f);

    private static final int DEFAULT_STEP = 16;

    /**
     * Draws through another canvas with every clip limited to a rectangle: a set clip is cut to the rectangle, a lifted clip returns to it. The
     * rectangle stays in the coordinates of the canvas at {@link #open}: a clip set under a transform is cut there.
     */
    private static final class ClippedCanvas implements Canvas {
        /**
         * Holds the transform at a save together with the state the canvas drawn through saved, reused by later saves once closed.
         */
        private final class ClippedState implements CanvasState {
            private final int depth;
            private final @NotNull Affine2 transform;

            private @Nullable CanvasState targetState;

            private ClippedState(int depth) {
                this.depth     = depth;
                this.transform = new Affine2();

                this.targetState = null;
            }

            /**
             * Restores the transform, the opacity, the blend mode and the clip of the canvas to those at the save; the states saved after this
             * one are closed with it. Closing a closed state does nothing until a later save returns the state again; closing it then closes
             * that save.
             */
            @Override
            public void close() {
                ClippedCanvas.this.restore(this);
            }
        }


        private @Nullable Canvas target;

        private int clipX;
        private int clipY;
        private int clipWidth;
        private int clipHeight;

        private final @NotNull Affine2 transform;
        private final @NotNull Affine2 inverse;

        private final @NotNull List<@NotNull ClippedState> states;
        private int stateCount;

        private ClippedCanvas() {
            this.target = null;

            this.clipX      = 0;
            this.clipY      = 0;
            this.clipWidth  = 0;
            this.clipHeight = 0;

            this.transform = new Affine2();
            this.inverse   = new Affine2();

            this.states     = new ArrayList<>();
            this.stateCount = 0;
        }

        private @NotNull Canvas getTarget() {
            Canvas current = this.target;

            if (current == null) {
                throw Exceptions.newIllegalStateException("The clipped canvas draws through no canvas.");
            }

            return current;
        }

        /**
         * Starts drawing through a canvas limited to a rectangle and sets the rectangle as its clip.
         */
        private void open(@NotNull Canvas canvas, int x, int y, int width, int height) {
            this.target = canvas;

            this.clipX      = x;
            this.clipY      = y;
            this.clipWidth  = Math.max(width, 0);
            this.clipHeight = Math.max(height, 0);

            this.transform.setToIdentity();
            this.dropStates(0);

            canvas.setClip(this.clipX, this.clipY, this.clipWidth, this.clipHeight);
        }

        /**
         * Lifts the clip of the canvas drawn through and stops drawing through it.
         */
        private void close() {
            this.getTarget().setClip(0, 0, -1, -1);

            this.target = null;
        }

        @Override
        public void begin(int width, int height) {
            this.getTarget().begin(width, height);
        }

        @Override
        public void begin(int width, int height, int clipX, int clipY, int clipWidth, int clipHeight) {
            this.getTarget().begin(width, height, clipX, clipY, clipWidth, clipHeight);
        }

        @Override
        public void begin(@NotNull UiSurface surface) {
            this.getTarget().begin(surface);
        }

        @Override
        public void begin(@NotNull RenderTarget target, int coordinateWidth, int coordinateHeight) {
            this.getTarget().begin(target, coordinateWidth, coordinateHeight);
        }

        @Override
        public void begin(@NotNull RenderTarget target, int coordinateWidth, int coordinateHeight,
                          int clipX, int clipY, int clipWidth, int clipHeight) {
            this.getTarget().begin(target, coordinateWidth, coordinateHeight, clipX, clipY, clipWidth, clipHeight);
        }

        @Override
        public int getWidth() {
            return this.getTarget().getWidth();
        }

        @Override
        public int getHeight() {
            return this.getTarget().getHeight();
        }

        @Override
        public float getPixelScaleX() {
            return this.getTarget().getPixelScaleX();
        }

        @Override
        public float getPixelScaleY() {
            return this.getTarget().getPixelScaleY();
        }

        @Override
        public boolean supportsMaterial(@NotNull SpriteMaterial material) {
            return this.getTarget().supportsMaterial(material);
        }

        /**
         * Sets the clip of the canvas drawn through, cut to the rectangle. Under a transform the clip is the axis-aligned rectangle around the
         * transformed one, cut to the rectangle in the coordinates at {@link #open} and set there: the transform of the canvas drawn through
         * returns to those coordinates for the call. Under a transform with no inverse the clip is empty.
         *
         * @param x      the left coordinate
         * @param y      the top coordinate
         * @param width  the width, or a negative value to lift the limit to the rectangle
         * @param height the height
         */
        @Override
        public void setClip(int x, int y, int width, int height) {
            Canvas current = this.getTarget();
            Affine2 drawn = this.transform;

            if (width < 0) {
                this.setTargetClip(current, drawn, this.clipX, this.clipY, this.clipX + this.clipWidth, this.clipY + this.clipHeight);

                return;
            }

            int left = x;
            int top = y;
            int right = x + width;
            int bottom = y + Math.max(height, 0);

            if (!drawn.isIdentity()) {
                float firstX = drawn.transformX(left, top);
                float secondX = drawn.transformX(right, top);
                float thirdX = drawn.transformX(right, bottom);
                float fourthX = drawn.transformX(left, bottom);
                float firstY = drawn.transformY(left, top);
                float secondY = drawn.transformY(right, top);
                float thirdY = drawn.transformY(right, bottom);
                float fourthY = drawn.transformY(left, bottom);

                left   = (int) Math.floor(Math.min(Math.min(firstX, secondX), Math.min(thirdX, fourthX)));
                top    = (int) Math.floor(Math.min(Math.min(firstY, secondY), Math.min(thirdY, fourthY)));
                right  = (int) Math.ceil(Math.max(Math.max(firstX, secondX), Math.max(thirdX, fourthX)));
                bottom = (int) Math.ceil(Math.max(Math.max(firstY, secondY), Math.max(thirdY, fourthY)));
            }

            this.setTargetClip(current, drawn, Math.max(left, this.clipX), Math.max(top, this.clipY), Math.min(right, this.clipX + this.clipWidth),
                               Math.min(bottom, this.clipY + this.clipHeight));
        }

        @Override
        public @NotNull CanvasState save() {
            CanvasState targetState = this.getTarget().save();

            if (this.stateCount == this.states.size()) {
                this.states.add(new ClippedState(this.stateCount));
            }

            ClippedState state = this.states.get(this.stateCount);

            this.stateCount++;

            state.transform.set(this.transform);
            state.targetState = targetState;

            return state;
        }

        @Override
        public void translate(float x, float y) {
            this.getTarget().translate(x, y);
            this.transform.translate(x, y);
        }

        @Override
        public void scale(float x, float y) {
            this.getTarget().scale(x, y);
            this.transform.scale(x, y);
        }

        @Override
        public void rotate(float radians) {
            this.getTarget().rotate(radians);
            this.transform.rotate(radians);
        }

        @Override
        public void transform(@NotNull Affine2 transform) {
            this.getTarget().transform(transform);
            this.transform.concatenate(transform);
        }

        @Override
        public float getOpacity() {
            return this.getTarget().getOpacity();
        }

        @Override
        public void setOpacity(float opacity) {
            this.getTarget().setOpacity(opacity);
        }

        @Override
        public @NotNull BlendMode getBlendMode() {
            return this.getTarget().getBlendMode();
        }

        @Override
        public void setBlendMode(@NotNull BlendMode mode) {
            this.getTarget().setBlendMode(mode);
        }

        @Override
        public @NotNull Texture uploadTexture(int width, int height, int @NotNull [] colors, @NotNull TextureSampling sampling) {
            return this.getTarget().uploadTexture(width, height, colors, sampling);
        }

        @Override
        public void drawTexture(@NotNull Texture texture, float x, float y, float width, float height, int color) {
            this.getTarget().drawTexture(texture, x, y, width, height, color);
        }

        @Override
        public void drawTexture(@NotNull Texture texture, float x, float y, float width, float height,
                                float left, float top, float right, float bottom,
                                int color) {
            this.getTarget().drawTexture(texture, x, y, width, height, left, top, right, bottom, color);
        }

        @Override
        public void drawTextureLayer(@NotNull TextureArray array, int layer, float x, float y, float width, float height,
                                     float left, float top, float right, float bottom,
                                     int color) {
            this.getTarget().drawTextureLayer(array, layer, x, y, width, height, left, top, right, bottom, color);
        }

        @Override
        public void drawSprite(@NotNull SpriteDraw draw) {
            this.getTarget().drawSprite(draw);
        }

        @Override
        public void drawDistanceField(@NotNull Texture page,
                                      float x, float y, float width, float height,
                                      float left, float top, float right, float bottom,
                                      int color,
                                      float shadowOffset, float shadowPower) {
            this.getTarget().drawDistanceField(page, x, y, width, height, left, top, right, bottom, color, shadowOffset, shadowPower);
        }

        @Override
        public void fillRectangle(float x, float y, float width, float height, int color) {
            this.getTarget().fillRectangle(x, y, width, height, color);
        }

        @Override
        public void drawRectangle(float x, float y, float width, float height, float thickness, int color) {
            this.getTarget().drawRectangle(x, y, width, height, thickness, color);
        }

        @Override
        public void drawLine(float sourceX, float sourceY, float destinationX, float destinationY, float thickness, int color) {
            this.getTarget().drawLine(sourceX, sourceY, destinationX, destinationY, thickness, color);
        }

        @Override
        public void fillQuadrilateral(float @NotNull [] corners, int color) {
            this.getTarget().fillQuadrilateral(corners, color);
        }

        @Override
        public void drawQuadrilateral(float @NotNull [] corners, float thickness, int color) {
            this.getTarget().drawQuadrilateral(corners, thickness, color);
        }

        @Override
        public void end() {
            this.getTarget().end();
        }

        /**
         * Sets a clip rectangle in the coordinates at {@link #open} on the canvas drawn through, turning its transform back to those coordinates
         * for the call.
         */
        private void setTargetClip(@NotNull Canvas current, @NotNull Affine2 drawn, int left, int top, int right, int bottom) {
            int width = Math.max(right - left, 0);
            int height = Math.max(bottom - top, 0);

            if (drawn.isIdentity()) {
                current.setClip(left, top, width, height);

                return;
            }

            float determinant = drawn.getScaleX() * drawn.getScaleY() - drawn.getShearX() * drawn.getShearY();

            if (determinant == 0 || !Float.isFinite(determinant)) {
                current.setClip(left, top, 0, 0);

                return;
            }

            current.transform(this.inverse.set(drawn).invert());
            current.setClip(left, top, width, height);
            current.transform(drawn);
        }

        private void restore(@NotNull ClippedState state) {
            CanvasState targetState = state.targetState;

            if (targetState == null) {
                return;
            }

            this.dropStates(state.depth);
            this.transform.set(state.transform);

            targetState.close();
        }

        private void dropStates(int depth) {
            for (int index = depth; index < this.stateCount; index++) {
                this.states.get(index).targetState = null;
            }

            this.stateCount = depth;
        }
    }

    /**
     * The pane's scroll bar: every user change of its value moves the content.
     */
    private final class PaneBar extends ScrollBar {
        @Override
        protected boolean onPressed(float x, float y) {
            boolean activated = super.onPressed(x, y);

            ScrollPane.this.followBar();

            return activated;
        }

        @Override
        protected void onDragged(float x, float y) {
            super.onDragged(x, y);

            ScrollPane.this.followBar();
        }

        @Override
        public boolean handleKey(@NotNull UiKey key) {
            int value = this.getValue();

            switch (key) {
                case UP -> this.setValue(value - ScrollPane.this.step);
                case DOWN -> this.setValue(value + ScrollPane.this.step);
                default -> {
                    if (!super.handleKey(key)) {
                        return false;
                    }
                }
            }

            ScrollPane.this.followBar();

            return true;
        }

        @Override
        public boolean handleWheel(int steps) {
            return ScrollPane.this.handleWheel(steps);
        }
    }


    private final @NotNull Container content;
    private final @NotNull PaneBar bar;

    private final @NotNull ClippedCanvas clippedCanvas;

    private float contentHeight;
    private int step;

    private int shownScroll;

    /**
     * Creates a {@link ScrollPane} instance with an empty content of no height, scrolled to the top, with a step of {@value #DEFAULT_STEP}.
     */
    @SuppressWarnings("this-escape")
    public ScrollPane() {
        this.content = new Container();
        this.bar     = new PaneBar();

        this.clippedCanvas = new ClippedCanvas();

        this.contentHeight = 0;
        this.step          = DEFAULT_STEP;

        this.shownScroll = 0;

        this.add(this.content);
        this.add(this.bar);
        this.arrangeView();
    }

    /**
     * @return the container the pane scrolls, to which the owner adds the shown widgets in content coordinates
     */
    public final @NotNull Container getContent() {
        return this.content;
    }

    /**
     * @return the height of the content
     */
    public final float getContentHeight() {
        return this.contentHeight;
    }

    /**
     * Sets the height of the content and keeps the scroll offset within the new range.
     *
     * @param contentHeight the height of the content, at least {@code 0}
     */
    public final void setContentHeight(float contentHeight) {
        this.contentHeight = Math.max(contentHeight, 0);

        this.arrangeView();
    }

    /**
     * @return the distance a wheel step and an arrow key move the scroll offset
     */
    public final int getStep() {
        return this.step;
    }

    /**
     * Sets the distance a wheel step and an arrow key move the scroll offset.
     *
     * @param step the distance, at least {@code 1}
     */
    public final void setStep(int step) {
        this.step = Math.max(step, 1);
    }

    /**
     * @return the scroll offset: the distance of the content's top above the pane's top
     */
    public final int getScroll() {
        return this.bar.getValue();
    }

    /**
     * Sets the scroll offset.
     *
     * @param scroll the distance of the content's top above the pane's top, clamped to {@code 0} through {@link #getMaximumScroll}
     */
    public final void setScroll(int scroll) {
        this.bar.setValue(scroll);

        this.arrangeView();
    }

    /**
     * @return the largest scroll offset: how much taller the content is than the pane, {@code 0} when it fits
     */
    public final int getMaximumScroll() {
        return this.bar.getMaximum();
    }

    /**
     * @return {@code true} always: the pane takes the presses and the wheel over the content between its widgets
     */
    @Override
    public boolean isPressable() {
        return true;
    }


    /**
     * Activates the widget: a scroll pane reports no activation.
     *
     * @return {@code false} always
     */
    @Override
    public boolean activate() {
        return false;
    }

    /**
     * Takes wheel steps while the widget is hovered or focused: moves the scroll offset by the step per wheel step.
     *
     * @param steps the steps, positive toward the end
     * @return {@code true} if the content is taller than the pane, {@code false} otherwise
     */
    @Override
    public boolean handleWheel(int steps) {
        if (this.getMaximumScroll() == 0) {
            return false;
        }

        this.bar.setValue(this.bar.getValue() + steps * this.step);
        this.followBar();

        return true;
    }

    /**
     * Called after the bounds changed: lays out the content and the bar.
     */
    @Override
    protected void onBoundsChanged() {
        this.arrangeView();
    }

    /**
     * Called after the widget joined a layer, by being added with its tree or through {@link UiLayer#replaceWidget}. A parent hears it before
     * its children.
     * <p>
     * Lays out the content and the bar in the layer's theme.
     *
     * @param layer the layer the widget joined
     */
    @Override
    protected void onAttached(@NotNull UiLayer layer) {
        this.arrangeView();
    }

    /**
     * Draws the children of the widget over the widget itself, in drawing order, limited to the pane's bounds.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param left   the widget's left edge on the canvas
     * @param top    the widget's top edge on the canvas
     * @throws WidgetDrawException if a resource a child draws cannot be read
     */
    @Override
    void drawChildren(@NotNull Canvas canvas, @NotNull Theme theme, float left, float top) {
        ClippedCanvas clipped = this.clippedCanvas;

        clipped.open(canvas, (int) left, (int) top, (int) this.getWidth(), (int) this.getHeight());

        try {
            super.drawChildren(clipped, theme, left, top);
        } finally {
            clipped.close();
        }
    }

    /**
     * Called after a widget of the container's tree took the focus of its layer, on every container from the widget's parent up.
     * <p>
     * Scrolls a widget of the content into view: its top to the pane's top when it lies above, its bottom to the pane's bottom when it lies
     * below, its top first when it is taller than the pane.
     *
     * @param widget the focused widget
     */
    @Override
    void onDescendantFocused(@NotNull Widget widget) {
        float top = 0;
        Widget current = widget;

        while (current != null && current.findParent() != this.content) {
            top += current.getY();
            current = current.findParent();
        }

        if (current == null) {
            return;
        }

        top += current.getY();

        int scroll = this.getScroll();
        float bottom = top + widget.getHeight();

        if (top < scroll || widget.getHeight() > this.getHeight()) {
            this.bar.setValue((int) Math.floor(top));
        } else if (bottom > scroll + this.getHeight()) {
            this.bar.setValue((int) Math.ceil(bottom - this.getHeight()));
        }

        this.followBar();
    }

    /**
     * Finds the topmost shown widget at a point inside the pane, depth first from the last child: one that takes every press on it
     * ({@link Widget#isSolid}), and without {@code solid} also an enabled one that takes presses. Nothing of the pane lies outside its bounds.
     *
     * @param x     the x relative to this container
     * @param y     the y relative to this container
     * @param solid {@code true} to find a solid widget, {@code false} to find a solid or pressable one
     * @return the widget, or {@code null}
     */
    @Override
    @Nullable Widget findWidgetAt(float x, float y, boolean solid) {
        if (!this.contains(x, y)) {
            return null;
        }

        return super.findWidgetAt(x, y, solid);
    }

    /**
     * Moves the content to the bar's value and reports a changed offset.
     */
    private void followBar() {
        int previousScroll = this.shownScroll;

        this.arrangeView();

        if (this.shownScroll != previousScroll) {
            this.reportChanged();
        }
    }

    private void arrangeView() {
        float width = this.getWidth();
        float height = this.getHeight();
        int maximumScroll = (int) Math.ceil(Math.max(this.contentHeight - height, 0));
        float barWidth = maximumScroll > 0 ? Math.min(this.getTheme().getSize(BAR_WIDTH), width) : 0;

        this.bar.setRange(0, maximumScroll);
        this.bar.setPage(Math.max((int) height, 1));
        this.bar.setVisible(maximumScroll > 0);
        this.bar.setBounds(width - barWidth, 0, barWidth, height);

        this.shownScroll = this.bar.getValue();

        this.content.setBounds(0, -this.shownScroll, width - barWidth, this.contentHeight);
    }
}
