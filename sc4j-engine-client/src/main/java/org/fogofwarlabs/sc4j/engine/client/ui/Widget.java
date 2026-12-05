package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.engine.client.host.TextComposition;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.text.Font;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.BoxStyle;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.StyleKey;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.List;

/**
 * Holds one element of the interface: its bounds relative to its parent {@link Container}, whether it is shown, enabled, hovered, pressed and
 * focused, and draws it in a {@link Theme}. The single base of every widget: dialog controls, HUD panels and a game's own widgets; a widget that
 * shows a text and takes a hotkey, Enter or Escape extends {@link TextWidget}. A widget is built and set up in code; it knows no file model. A
 * dialog file ({@code ui.definition}) is one way to set widgets up, through the same setters.
 * <p>
 * The {@link UiLayer} at the root of the tree routes input to its widgets: a widget says through {@link #isPressable}, {@link #isFocusable},
 * {@link #isSolid} and {@link #contains} what it takes, and acts through {@link #onPressed}, {@link #onDragged}, {@link #onReleased},
 * {@link #onPressCanceled}, {@link #onPointerMoved}, {@link #onFocusLost}, {@link #activate} (a released press, Enter or its hotkey),
 * {@link #handleKey}, {@link #handleCharacter}, {@link #handleWheel}, the composition of the input method ({@link #isTextInput},
 * {@link #handleCompositionChanged}, {@link #handleCompositionCommitted}, {@link #handleCompositionCanceled}) and dropped files
 * ({@link #handleFilesDropped}). Positions a widget receives are relative to its own left and top edges. A widget whose value the user changes
 * reports it ({@link #reportChanged}); the layer's {@link LayerController} hands activations, changes and hovers to the handlers bound to the widget,
 * by the widget itself, its id ({@link #getId}) or its name ({@link #getName}). A widget hears when it joins and leaves a layer ({@link #onAttached},
 * {@link #onDetached}), so a widget that binds handlers of its own binds them again each time it is hosted.
 * <p>
 * A widget draws through {@link #drawWidget}; the engine's widgets draw through the {@link org.fogofwarlabs.sc4j.engine.client.ui.theme.WidgetSkin}
 * their theme gives under their skin key, so a game restyles them without subclassing. The style keys of this class are shared by every
 * widget: the font, the text colours, the fill, frame, focus and selection colours, and the field and selection boxes, which fields draw
 * through {@link FieldSkinUtils}. A widget whose look reads resources that can fail reports the failure as a {@link WidgetDrawException}.
 */
public abstract class Widget {
    /**
     * The id of a widget without id.
     */
    public static final int NO_ID = -1;

    /**
     * The font of widget texts; a theme must set it.
     */
    public static final @NotNull StyleKey<Font> FONT = StyleKey.of("font", null);
    /**
     * The colour of enabled texts.
     */
    public static final @NotNull StyleKey<Integer> TEXT_COLOR = StyleKey.of("text-color", 0xE0E0E0FF);
    /**
     * The colour of disabled texts.
     */
    public static final @NotNull StyleKey<Integer> DISABLED_TEXT_COLOR = StyleKey.of("disabled-text-color", 0x808080FF);
    /**
     * The colour of hovered and selected texts.
     */
    public static final @NotNull StyleKey<Integer> HIGHLIGHT_TEXT_COLOR = StyleKey.of("highlight-text-color", 0xFFFFFFFF);
    /**
     * The fill of panels without a panel box.
     */
    public static final @NotNull StyleKey<Integer> BACKGROUND_COLOR = StyleKey.of("background-color", 0x101820E0);
    /**
     * The fill of buttons, inputs and lists without boxes.
     */
    public static final @NotNull StyleKey<Integer> FILL_COLOR = StyleKey.of("fill-color", 0x283848FF);
    /**
     * The fill of pressed buttons without boxes.
     */
    public static final @NotNull StyleKey<Integer> PRESSED_FILL_COLOR = StyleKey.of("pressed-fill-color", 0x182028FF);
    /**
     * The outline of widgets without boxes.
     */
    public static final @NotNull StyleKey<Integer> FRAME_COLOR = StyleKey.of("frame-color", 0x6080A0FF);
    /**
     * The outline of the focused widget.
     */
    public static final @NotNull StyleKey<Integer> FOCUS_COLOR = StyleKey.of("focus-color", 0xFFD040FF);
    /**
     * The fill of selected entries, checked boxes and selected buttons without boxes.
     */
    public static final @NotNull StyleKey<Integer> SELECTION_COLOR = StyleKey.of("selection-color", 0x4060A0FF);
    /**
     * The outline thickness.
     */
    public static final @NotNull StyleKey<Float> FRAME_THICKNESS = StyleKey.of("frame-thickness", 1f);
    /**
     * The box under text inputs, drop-down lists, lists and tables, or none for the fill colour and the frame.
     */
    public static final @NotNull StyleKey<BoxStyle> FIELD = StyleKey.of("field", null);
    /**
     * The distance of a field's text from its edges, the border of the field box.
     */
    public static final @NotNull StyleKey<Float> FIELD_PADDING = StyleKey.of("field-padding", 0f);
    /**
     * The box under the selected entry of lists, tables and open drop-down lists, or none for the selection colour.
     */
    public static final @NotNull StyleKey<BoxStyle> SELECTION = StyleKey.of("selection", null);
    /**
     * The height of one row of lists and open drop-down lists in logical units, or none for the line height of the theme's font.
     */
    public static final @NotNull StyleKey<Float> ROW_HEIGHT = StyleKey.of("row-height", null);

    private int id;
    private @Nullable String name;

    private @Nullable Container parent;

    private float x;
    private float y;
    private float width;
    private float height;

    private boolean visible;
    private boolean enabled;

    private boolean hovered;
    private boolean pressed;
    private boolean focused;

    /**
     * Creates a {@link Widget} instance without id and name, at the origin with no size, shown and enabled.
     */
    protected Widget() {
        this.id   = NO_ID;
        this.name = null;

        this.parent = null;

        this.x      = 0;
        this.y      = 0;
        this.width  = 0;
        this.height = 0;

        this.visible = true;
        this.enabled = true;

        this.hovered = false;
        this.pressed = false;
        this.focused = false;
    }

    /**
     * @return the widget's id, or {@link #NO_ID}
     */
    public final int getId() {
        return this.id;
    }

    /**
     * Sets the widget's id, for content that finds widgets by id ({@link UiLayer#findWidget(int)}, {@link LayerController#bind(int)}).
     *
     * @param id the id, or {@link #NO_ID}
     */
    public final void setId(int id) {
        this.id = id;
    }

    /**
     * @return the widget's name, or {@code null} for a widget without name
     */
    public final @Nullable String getName() {
        return this.name;
    }

    /**
     * Sets the widget's name, for content that finds widgets by name ({@link UiLayer#findWidget(String)}, {@link LayerController#bind(String)}).
     *
     * @param name the name, or {@code null} for none
     */
    public final void setName(@Nullable String name) {
        this.name = name;
    }

    /**
     * @return the container the widget is a child of, or {@code null} for the root of a tree
     */
    public final @Nullable Container getParent() {
        return this.parent;
    }

    /**
     * @return the layer at the root of the widget's tree, or {@code null} if the tree is not in a layer
     */
    public final @Nullable UiLayer getLayer() {
        Widget root = this;

        while (root.parent != null) {
            root = root.parent;
        }

        return root instanceof UiLayer layer ? layer : null;
    }

    /**
     * @return the theme of the widget's layer, or {@link Theme#EMPTY} if the tree is not in a layer
     */
    public @NotNull Theme getTheme() {
        UiLayer layer = this.getLayer();

        return layer != null ? layer.getTheme() : Theme.EMPTY;
    }

    /**
     * @return the left edge relative to the parent
     */
    public final float getX() {
        return this.x;
    }

    /**
     * @return the top edge relative to the parent
     */
    public final float getY() {
        return this.y;
    }

    /**
     * @return the width
     */
    public final float getWidth() {
        return this.width;
    }

    /**
     * @return the height
     */
    public final float getHeight() {
        return this.height;
    }

    /**
     * Sets the bounds of the widget; a container lays its children out again.
     *
     * @param x      the left edge relative to the parent
     * @param y      the top edge relative to the parent
     * @param width  the width
     * @param height the height
     */
    public final void setBounds(float x, float y, float width, float height) {
        this.x      = x;
        this.y      = y;
        this.width  = width;
        this.height = height;

        this.onBoundsChanged();
    }

    /**
     * @return the left edge relative to the widget's layer, or on the canvas for a tree without layer
     */
    public final float getLeft() {
        float left = 0;

        for (Widget widget = this; widget != null && !(widget instanceof UiLayer); widget = widget.parent) {
            left += widget.x;
        }

        return left;
    }

    /**
     * @return the top edge relative to the widget's layer, or on the canvas for a tree without layer
     */
    public final float getTop() {
        float top = 0;

        for (Widget widget = this; widget != null && !(widget instanceof UiLayer); widget = widget.parent) {
            top += widget.y;
        }

        return top;
    }

    /**
     * Returns whether the widget itself is visible. A widget that shows something only at times, for example the queue of a selected producer,
     * overrides it to say so; its layout then gives its room to the others.
     *
     * @return {@code true} if the widget itself is visible, {@code false} otherwise
     */
    public boolean isVisible() {
        return this.visible;
    }

    /**
     * Sets whether the widget is shown. Hiding the widget that holds its layer's press cancels the press ({@link #onPressCanceled}), so its
     * release activates nothing.
     *
     * @param visible {@code true} to show the widget and its children
     */
    public final void setVisible(boolean visible) {
        UiLayer layer = this.getLayer();

        this.visible = visible;

        if (!visible && layer != null && layer.getPressed() == this) {
            layer.cancelPress();
        }
    }

    /**
     * @return {@code true} if the widget and every parent are visible, {@code false} otherwise
     */
    public final boolean isShown() {
        Container current = this.parent;

        return this.isVisible() && (current == null || current.isShown());
    }

    /**
     * @return {@code true} if the widget takes input, {@code false} otherwise
     */
    public final boolean isEnabled() {
        return this.enabled;
    }

    /**
     * Sets whether the widget takes input.
     *
     * @param enabled {@code true} to enable the widget
     */
    public final void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    /**
     * @return {@code true} if the widget is shown ({@link #isShown}) and enabled, {@code false} otherwise
     */
    public final boolean isInteractive() {
        return this.enabled && this.isShown();
    }

    /**
     * Returns the key that activates the widget when its letter or digit is typed. A widget without text has none; a {@link TextWidget} keeps
     * its own.
     *
     * @return the hotkey, or {@code null} for none
     */
    public @Nullable Key getHotkey() {
        return null;
    }

    /**
     * Returns whether Enter activates the widget when no focused widget takes it. A widget without text is never the default widget; a
     * {@link TextWidget} keeps its own flag.
     *
     * @return {@code true} if Enter activates the widget when no focused widget takes it, {@code false} otherwise
     */
    public boolean isDefault() {
        return false;
    }

    /**
     * Returns whether Escape activates the widget. A widget without text is never the cancel widget; a {@link TextWidget} keeps its own flag.
     *
     * @return {@code true} if Escape activates the widget, {@code false} otherwise
     */
    public boolean isCancel() {
        return false;
    }

    /**
     * @return {@code true} if the pointer hovers the widget, {@code false} otherwise
     */
    public final boolean isHovered() {
        return this.hovered;
    }

    /**
     * @return {@code true} if the widget holds a press, {@code false} otherwise
     */
    public final boolean isPressed() {
        return this.pressed;
    }

    /**
     * @return {@code true} if the widget has the focus, {@code false} otherwise
     */
    public final boolean isFocused() {
        return this.focused;
    }

    /**
     * @return {@code true} if the widget takes presses, {@code false} otherwise
     */
    public boolean isPressable() {
        return false;
    }

    /**
     * @return {@code true} if the widget takes the focus, {@code false} otherwise
     */
    public boolean isFocusable() {
        return false;
    }

    /**
     * Returns whether the widget edits text, so the client lets the input method compose text while the widget has the focus
     * ({@link #handleCompositionChanged}). The default is {@code false}.
     *
     * @return {@code true} if the widget edits text, {@code false} otherwise
     */
    public boolean isTextInput() {
        return false;
    }

    /**
     * Returns whether pointer presses of any button on the widget belong to it, so they do not reach what lies under its layer, for example a
     * HUD panel over the world view. The default is {@code false}: a dialog widget takes only the presses it acts on.
     *
     * @return {@code true} if the widget takes every press on it, {@code false} otherwise
     */
    public boolean isSolid() {
        return false;
    }

    /**
     * @return {@code true} if the widget shows a part over the other widgets (an open list), {@code false} otherwise
     */
    public boolean isOverlayOpen() {
        return false;
    }

    final void setHovered(boolean hovered) {
        this.hovered = hovered;
    }

    final void setPressed(boolean pressed) {
        this.pressed = pressed;
    }

    final void setFocused(boolean focused) {
        this.focused = focused;

        if (!focused) {
            this.onFocusLost();
        }
    }

    final void setParent(@Nullable Container parent) {
        this.parent = parent;
    }


    /**
     * Checks whether a point is on the widget.
     *
     * @param x the x relative to the widget
     * @param y the y relative to the widget
     * @return {@code true} if the point is inside the widget's bounds, {@code false} otherwise
     */
    public boolean contains(float x, float y) {
        return x >= 0 && y >= 0 && x < this.width && y < this.height;
    }

    /**
     * Checks whether a point of the layer lies on the widget.
     *
     * @param x the x relative to the root of the widget's tree (its layer)
     * @param y the y relative to the root of the widget's tree (its layer)
     * @return {@code true} if the widget is shown and contains the point, {@code false} otherwise
     */
    public final boolean isAt(float x, float y) {
        return this.isShown() && this.contains(x - this.getLeft(), y - this.getTop());
    }

    /**
     * Called after the bounds changed. The default does nothing; a container lays out its children.
     */
    protected void onBoundsChanged() {
    }

    /**
     * Called when a left press goes to the widget.
     *
     * @param x the x relative to the widget
     * @param y the y relative to the widget
     * @return {@code true} if the press itself activates the widget (the layer reports it), {@code false} otherwise
     */
    protected boolean onPressed(float x, float y) {
        return false;
    }

    /**
     * Called when the pointer moves while the widget holds the press.
     *
     * @param x the x relative to the widget
     * @param y the y relative to the widget
     */
    protected void onDragged(float x, float y) {
    }

    /**
     * Called when the press of the widget is released, on the widget or elsewhere; the widget no longer holds the press ({@link #isPressed}).
     * Only a release on the widget activates it: the layer reports no activation for a release elsewhere.
     *
     * @param x      the x relative to the widget
     * @param y      the y relative to the widget
     * @param inside {@code true} if the release lies on the widget (a press there would go to it), {@code false} if it lies elsewhere
     * @return {@code true} if a release on the widget activates it (the layer reports it), {@code false} otherwise
     */
    protected boolean onReleased(float x, float y, boolean inside) {
        return inside && this.activate();
    }

    /**
     * Called when the layer drops the press of the widget without a release ({@link UiLayer#cancelPress}): a new press of the layer, a left
     * press elsewhere on its stack, the widget hidden or leaving the layer, the layer leaving its stack or closing. The widget no longer holds the
     * press, and nothing activates. The default does nothing.
     */
    protected void onPressCanceled() {
    }

    /**
     * Called when the pointer moves over the widget while it is hovered and holds no press.
     *
     * @param x the x relative to the widget
     * @param y the y relative to the widget
     */
    protected void onPointerMoved(float x, float y) {
    }

    /**
     * Called when the widget loses the focus.
     */
    protected void onFocusLost() {
    }

    /**
     * Called when this widget has taken the place of another widget of its layer ({@link UiLayer#replaceWidget}), after the shared state moved
     * over; a subclass takes over its own state from the replaced widget here.
     *
     * @param replaced the replaced widget, no longer in the layer
     */
    protected void onReplacing(@NotNull Widget replaced) {
    }

    /**
     * Called after the widget joined a layer: it was added to a container of the layer with the tree it heads, or it heads or was moved into a
     * widget that took the place of another ({@link UiLayer#replaceWidget}). Every widget of a tree that joins hears it, a parent before its
     * children. A widget that binds handlers of its own in the layer's controller ({@link LayerController#bind(Widget)}) binds them here, so
     * they hold again each time the widget is hosted again. The default does nothing.
     *
     * @param layer the layer the widget joined
     */
    protected void onAttached(@NotNull UiLayer layer) {
    }

    /**
     * Called after the widget left a layer: it was removed from a container of the layer with the tree it heads, or another widget took the place
     * of the widget or of the widget it was a child of ({@link UiLayer#replaceWidget}). Every widget of a tree that leaves hears it, the children
     * before their parent; the bindings of the widget in the layer's controller have ended before. The default does nothing.
     *
     * @param layer the layer the widget left
     */
    protected void onDetached(@NotNull UiLayer layer) {
    }

    /**
     * Tells the widget, and a container's children, that the tree it heads joined a layer.
     *
     * @param layer the layer the tree joined
     */
    void attachTree(@NotNull UiLayer layer) {
        this.onAttached(layer);
    }

    /**
     * Tells a container's children, and then the widget, that the tree it heads left a layer.
     *
     * @param layer the layer the tree left
     */
    void detachTree(@NotNull UiLayer layer) {
        this.onDetached(layer);
    }

    /**
     * Reports that the user changed the widget's value, for example a toggled check box or another selected entry: the layer's
     * {@link LayerController} hands it to the change handlers bound to the widget. A widget outside a layer reports nothing.
     */
    protected final void reportChanged() {
        UiLayer layer = this.getLayer();

        if (layer != null) {
            layer.getController().reportChanged(this);
        }
    }

    /**
     * Activates the widget: a released press, Enter on the focused widget or its hotkey.
     *
     * @return {@code true} if the layer reports the activation, {@code false} otherwise
     */
    public boolean activate() {
        return true;
    }

    /**
     * Takes a key while the widget has the focus.
     *
     * @param key the key
     * @return {@code true} if the widget used the key, {@code false} to let the layer handle it
     */
    public boolean handleKey(@NotNull UiKey key) {
        return false;
    }

    /**
     * Takes a typed character while the widget has the focus.
     *
     * @param codePoint the character
     * @return {@code true} if the widget used the character, {@code false} to let the layer handle it
     */
    public boolean handleCharacter(int codePoint) {
        return false;
    }

    /**
     * Takes wheel steps while the widget is hovered or focused.
     *
     * @param steps the steps, positive toward the end
     * @return {@code true} if the widget used the steps, {@code false} otherwise
     */
    public boolean handleWheel(int steps) {
        return false;
    }

    /**
     * Takes a changed composition of the input method while the widget has the focus: the widget shows it in place of the previous one.
     *
     * @param composition the composition; an empty text ends it
     * @return {@code true} if the widget shows or ended the composition, {@code false} to let the layer handle it (the client cancels a composition nothing shows)
     */
    public boolean handleCompositionChanged(@NotNull TextComposition composition) {
        return false;
    }

    /**
     * Takes composed text that is final while the widget has the focus: the widget takes it as typed text in place of its composition.
     *
     * @param text the final text, possibly empty
     * @return {@code true} if the widget took the text, {@code false} to let the layer handle it
     */
    public boolean handleCompositionCommitted(@NotNull String text) {
        return false;
    }

    /**
     * Takes the end of a composition without text while the widget has the focus: the widget forgets the composition it shows.
     *
     * @return {@code true} if the widget used the cancel, {@code false} to let the layer handle it
     */
    public boolean handleCompositionCanceled() {
        return false;
    }

    /**
     * Takes files dropped onto the widget.
     *
     * @param files the dropped files in the platform's order; never empty
     * @return {@code true} if the widget took the files, {@code false} to let the layer handle them
     */
    public boolean handleFilesDropped(@NotNull List<@NotNull Path> files) {
        return false;
    }

    /**
     * Draws the widget and, for a container, its children when it is visible.
     *
     * @param canvas  the canvas that draws, between its {@link Canvas#begin} and {@link Canvas#end}
     * @param theme   the theme
     * @param originX the left edge of the parent on the canvas
     * @param originY the top edge of the parent on the canvas
     * @throws WidgetDrawException if a resource the widget or a child draws cannot be read
     */
    public final void draw(@NotNull Canvas canvas, @NotNull Theme theme, float originX, float originY) {
        if (!this.isVisible()) {
            return;
        }

        float left = originX + this.x;
        float top = originY + this.y;

        this.drawWidget(canvas, theme, left, top);
        this.drawChildren(canvas, theme, left, top);
    }

    /**
     * Draws the widget itself, without its children.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param x      the widget's left edge on the canvas
     * @param y      the widget's top edge on the canvas
     * @throws WidgetDrawException if a resource the widget draws (an image, a sheet frame) cannot be read
     */
    protected abstract void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y);

    /**
     * Draws the part of the widget shown over all widgets of its layer; called after every widget is drawn. The default draws nothing.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param x      the widget's left edge on the canvas
     * @param y      the widget's top edge on the canvas
     * @throws WidgetDrawException if a resource the overlay draws cannot be read
     */
    protected void drawOverlay(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
    }

    /**
     * Draws the children of the widget over the widget itself. A widget without children draws nothing.
     *
     * @param canvas the canvas that draws
     * @param theme  the theme
     * @param left   the widget's left edge on the canvas
     * @param top    the widget's top edge on the canvas
     * @throws WidgetDrawException if a resource a child draws cannot be read
     */
    void drawChildren(@NotNull Canvas canvas, @NotNull Theme theme, float left, float top) {
    }
}
