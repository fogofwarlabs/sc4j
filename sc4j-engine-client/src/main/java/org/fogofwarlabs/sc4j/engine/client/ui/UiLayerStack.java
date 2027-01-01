package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.client.input.PointerCapture;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.ui.model.TextClipboard;
import org.fogofwarlabs.sc4j.engine.client.ui.model.WindowClipboard;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Holds the open {@link UiLayer}s of a client in front-to-back order and the {@link PointerCapture} of the running pointer drag.
 * <p>
 * Input goes to the running drag first. A pointer move goes to the first layer, top first, that holds a press, is modal or hovers a widget under
 * the pointer ({@link UiLayer#findHoverAt}); every other layer hovers nothing. A press holder with {@link UiLayer.MoveRouting#HOVER_UNDER_POINTER}
 * only drags its pressed widget ({@link UiLayer#handleHeldMove}), and the move hovers in the first layer that is modal or hovers a widget under
 * the pointer. A press or dropped files go to the first layer that takes them ({@link UiLayer#takesPointerAt}), a release to the press holder,
 * else like a press; a left press first cancels every held press ({@link UiLayer#cancelPress}). Keys, characters and composition events go to
 * the top modal layer, else to the layers top first until one uses them; a modal layer takes every key and character but only the composition
 * events it uses. Opening a modal layer cancels the running drag.
 * <p>
 * The stack draws its layers from bottom to top, a modal layer over its theme's {@link UiLayer#MODAL_BACKDROP_COLOR}. A layer in its own
 * {@link UiSpace} ({@link UiLayer#setSpace}) keeps its place in the order, is placed in the space's size, adds nothing to the surface's smallest
 * size and is drawn by {@link #draw(Canvas, UiSpace)}.
 */
public final class UiLayerStack {
    private static final int ALPHA_MASK = 0xFF;

    /**
     * Gives a layer an input event in its coordinates: a pointer or wheel event mapped into the layer's space, else the event itself.
     */
    private static @NotNull InputEvent toLayerEvent(@NotNull UiLayer layer, @NotNull InputEvent event) {
        UiSpace space = layer.findSpace();

        if (space == null || !event.hasPosition()) {
            return event;
        }

        return event.createAt(space.toSpaceX(event.getX()), space.toSpaceY(event.getY()));
    }

    /**
     * Maps an x on the surface into the space of a layer.
     */
    private static float toSpaceX(@NotNull UiLayer layer, float x) {
        UiSpace space = layer.findSpace();

        return space != null ? space.toSpaceX(x) : x;
    }

    /**
     * Maps a y on the surface into the space of a layer.
     */
    private static float toSpaceY(@NotNull UiLayer layer, float y) {
        UiSpace space = layer.findSpace();

        return space != null ? space.toSpaceY(y) : y;
    }


    private final @NotNull List<@NotNull UiLayer> layers;
    private final @NotNull PointerCapture pointerCapture;
    private final @NotNull TextClipboard clipboard;

    private float surfaceWidth;
    private float surfaceHeight;

    /**
     * Creates an empty {@link UiLayerStack} instance with a clipboard that holds no text.
     */
    public UiLayerStack() {
        this(new WindowClipboard(() -> null));
    }

    /**
     * Creates an empty {@link UiLayerStack} instance.
     *
     * @param clipboard the clipboard of the layers it opens
     */
    public UiLayerStack(@NotNull TextClipboard clipboard) {
        this.layers         = new ArrayList<>();
        this.pointerCapture = new PointerCapture();
        this.clipboard      = clipboard;

        this.surfaceWidth  = 0;
        this.surfaceHeight = 0;
    }

    /**
     * @return the open layers, top first, unmodifiable
     */
    public @NotNull List<@NotNull UiLayer> getLayers() {
        return Collections.unmodifiableList(this.layers);
    }

    /**
     * @return the layer drawn last and asked first, or {@code null} without layers
     */
    public @Nullable UiLayer findTop() {
        return this.layers.isEmpty() ? null : this.layers.getFirst();
    }

    /**
     * @return the top modal layer, or {@code null} if no modal layer is open
     */
    public @Nullable UiLayer findModal() {
        for (UiLayer layer : this.layers) {
            if (layer.isModal()) {
                return layer;
            }
        }

        return null;
    }

    /**
     * @return {@code true} if a modal layer is open, {@code false} otherwise
     */
    public boolean hasModal() {
        return this.findModal() != null;
    }

    /**
     * Returns whether typed text goes to a layer that takes text ({@link UiLayer#isTakingText}): the top modal layer when one is open, else
     * any layer.
     *
     * @return {@code true} if a layer takes typed text, {@code false} otherwise
     */
    public boolean isTakingText() {
        UiLayer modal = this.findModal();

        if (modal != null) {
            return modal.isTakingText();
        }

        for (UiLayer layer : this.layers) {
            if (layer.isTakingText()) {
                return true;
            }
        }

        return false;
    }

    /**
     * @return the pointer capture of the client's drags, cancelled when a modal layer opens
     */
    public @NotNull PointerCapture getPointerCapture() {
        return this.pointerCapture;
    }

    /**
     * @return the clipboard of the layers it opens
     */
    public @NotNull TextClipboard getClipboard() {
        return this.clipboard;
    }

    /**
     * @return the smallest surface width every open layer of the surface fits
     */
    public int getMinimumWidth() {
        int width = 0;

        for (UiLayer layer : this.layers) {
            if (layer.findSpace() == null) {
                width = Math.max(width, layer.getMinimumWidth());
            }
        }

        return width;
    }

    /**
     * @return the smallest surface height every open layer of the surface fits
     */
    public int getMinimumHeight() {
        int height = 0;

        for (UiLayer layer : this.layers) {
            if (layer.findSpace() == null) {
                height = Math.max(height, layer.getMinimumHeight());
            }
        }

        return height;
    }


    /**
     * Opens a layer over the others, sets its clipboard and places it on the last surface or in its space; a layer already open moves to the top.
     * A modal layer cancels the running pointer drag.
     *
     * @param layer the layer
     */
    public void push(@NotNull UiLayer layer) {
        if (layer.isModal()) {
            this.pointerCapture.cancel();
        }

        this.layers.remove(layer);
        this.layers.addFirst(layer);
        layer.setClipboard(this.clipboard);
        this.placeLayer(layer);
    }

    /**
     * Closes a layer; it gives up its hover and cancels its press ({@link UiLayer#cancelPress}).
     *
     * @param layer the layer
     * @return {@code true} if the layer was open, {@code false} otherwise
     */
    public boolean remove(@NotNull UiLayer layer) {
        if (!this.layers.remove(layer)) {
            return false;
        }

        layer.setHovered(null);
        layer.cancelPress();

        return true;
    }

    /**
     * Checks whether a layer is open on this stack.
     *
     * @param layer the layer
     * @return {@code true} if the layer is open on this stack, {@code false} otherwise
     */
    public boolean contains(@NotNull UiLayer layer) {
        return this.layers.contains(layer);
    }

    /**
     * Places every layer on a surface, a layer in a space of its own in the space's size ({@link UiLayer#place}); the stack keeps the size for
     * the layers opened later.
     *
     * @param width  the surface width in logical units
     * @param height the surface height in logical units
     */
    public void place(float width, float height) {
        this.surfaceWidth  = width;
        this.surfaceHeight = height;

        for (int index = 0; index < this.layers.size(); index++) {
            this.placeLayer(this.layers.get(index));
        }
    }

    private void placeLayer(@NotNull UiLayer layer) {
        UiSpace space = layer.findSpace();

        if (space == null) {
            layer.place(this.surfaceWidth, this.surfaceHeight);
        } else {
            layer.place(space.getWidth(), space.getHeight());
        }
    }

    /**
     * Handles an input event: the running drag first, then the layers as the class describes; a layer in a space of its own receives the
     * pointer position mapped into its space.
     *
     * @param event the event, positions on the surface
     * @return {@code true} if the drag or a layer took the event, {@code false} if it belongs to what lies under the layers
     */
    public boolean handleInput(@NotNull InputEvent event) {
        if (this.pointerCapture.handleInput(event)) {
            return true;
        }

        return switch (event.getType()) {
            case POINTER_MOVED -> this.movePointer(event);
            case BUTTON_PRESSED -> {
                if (event.findButton() == PointerButton.LEFT) {
                    for (UiLayer layer : List.copyOf(this.layers)) {
                        layer.cancelPress();
                    }
                }

                yield this.routePointer(event);
            }
            case WHEEL_SCROLLED, FILES_DROPPED -> this.routePointer(event);
            case BUTTON_RELEASED -> {
                UiLayer holder = this.findPressHolder();

                yield holder != null ? holder.handleInput(toLayerEvent(holder, event)) : this.routePointer(event);
            }
            case KEY_PRESSED,
                 KEY_REPEATED,
                 KEY_RELEASED,
                 CHARACTER_TYPED,
                 COMPOSITION_CHANGED,
                 COMPOSITION_COMMITTED,
                 COMPOSITION_CANCELLED -> this.routeKey(event);
        };
    }

    private boolean movePointer(@NotNull InputEvent event) {
        UiLayer holder = this.findPressHolder();
        UiLayer target = this.findMoveLayer(event.getX(), event.getY());

        this.clearHovers(target);

        if (holder == null || holder == target || holder.getMoveRouting() == UiLayer.MoveRouting.PRESS_HOLDER) {
            return target != null && (target.handleInput(toLayerEvent(target, event)) || target.isModal());
        }

        holder.handleHeldMove(toLayerEvent(holder, event));

        if (target != null) {
            target.handleInput(toLayerEvent(target, event));
        }

        return true;
    }

    private boolean routePointer(@NotNull InputEvent event) {
        UiLayer target = this.findPressLayer(event.getX(), event.getY());

        return target != null && (target.handleInput(toLayerEvent(target, event)) || target.isModal());
    }

    /**
     * Finds the first layer, top first, whose widget holds a press.
     */
    private @Nullable UiLayer findPressHolder() {
        for (UiLayer layer : this.layers) {
            if (layer.hasPressedWidget()) {
                return layer;
            }
        }

        return null;
    }

    /**
     * Finds the layer a pointer move goes to: the first layer, top first, that holds a press, is modal or hovers a widget under the point; while a
     * layer whose press lets the hover go on holds a press, the first that is modal or hovers a widget under the point.
     */
    private @Nullable UiLayer findMoveLayer(float x, float y) {
        UiLayer holder = this.findPressHolder();
        boolean holderTakesMove = holder == null || holder.getMoveRouting() == UiLayer.MoveRouting.PRESS_HOLDER;

        for (UiLayer layer : this.layers) {
            if (holderTakesMove && layer.hasPressedWidget() || layer.isModal() ||
                layer.findHoverAt(toSpaceX(layer, x) - layer.getX(), toSpaceY(layer, y) - layer.getY()) != null) {
                return layer;
            }
        }

        return null;
    }

    /**
     * Finds the layer a press goes to: the first layer, top first, that takes it.
     */
    private @Nullable UiLayer findPressLayer(float x, float y) {
        for (UiLayer layer : this.layers) {
            if (layer.takesPointerAt(toSpaceX(layer, x), toSpaceY(layer, y))) {
                return layer;
            }
        }

        return null;
    }

    /**
     * Takes the hover from every layer but one.
     */
    private void clearHovers(@Nullable UiLayer kept) {
        for (UiLayer layer : this.layers) {
            if (layer != kept) {
                layer.setHovered(null);
            }
        }
    }

    /**
     * Routes a key, a character or an event of the composition: the top modal layer takes it (a composition event only if it uses it), else the
     * layers top first until one uses it.
     */
    private boolean routeKey(@NotNull InputEvent event) {
        UiLayer modal = this.findModal();

        if (modal != null) {
            return modal.handleInput(event) || !event.isCompositionEvent();
        }

        for (UiLayer layer : List.copyOf(this.layers)) {
            if (layer.handleInput(event)) {
                return true;
            }
        }

        return false;
    }

    /**
     * Draws the layers of the surface from bottom to top, a modal layer over its backdrop colour across the surface. Layers in a space of their
     * own are not drawn.
     *
     * @param canvas the canvas that draws, between its {@link Canvas#begin} and {@link Canvas#end}
     * @throws WidgetDrawException if a resource a widget draws cannot be read
     */
    public void draw(@NotNull Canvas canvas) {
        this.drawLayers(canvas, null);
    }

    /**
     * Draws the layers of a space from bottom to top on the canvas of the space's target, in the space's units, a modal layer over its backdrop
     * colour across the canvas.
     *
     * @param canvas the canvas that draws into the space's target, between its {@link Canvas#begin} and {@link Canvas#end}
     * @param space  the space
     * @throws WidgetDrawException if a resource a widget draws cannot be read
     */
    public void draw(@NotNull Canvas canvas, @NotNull UiSpace space) {
        this.drawLayers(canvas, space);
    }

    private void drawLayers(@NotNull Canvas canvas, @Nullable UiSpace space) {
        for (int index = this.layers.size() - 1; index >= 0; index--) {
            UiLayer layer = this.layers.get(index);

            if (layer.findSpace() != space) {
                continue;
            }

            int backdrop = layer.getTheme().getColor(UiLayer.MODAL_BACKDROP_COLOR);

            if (layer.isModal() && (backdrop & ALPHA_MASK) != 0) {
                canvas.fillRectangle(0, 0, canvas.getWidth(), canvas.getHeight(), backdrop);
            }

            layer.draw(canvas);
        }
    }

    /**
     * Closes every layer and cancels the running pointer drag.
     */
    public void close() {
        this.pointerCapture.cancel();

        while (!this.layers.isEmpty()) {
            this.remove(this.layers.getFirst());
        }
    }
}
