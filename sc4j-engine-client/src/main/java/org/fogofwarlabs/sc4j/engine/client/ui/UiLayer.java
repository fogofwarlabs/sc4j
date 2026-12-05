package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.StyleKey;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Holds the root of one widget tree on a {@link UiLayerStack}: a dialog, a popup, the in-game HUD. It places itself on the surface
 * ({@link Placement}), draws its widgets in its {@link Theme}, and runs its input: the pointer here, the focus, Enter, Escape and hotkeys through
 * its own key routing object.
 * <p>
 * A left press goes to an open list first, else to the topmost shown widget at the pointer that is solid ({@link Widget#isSolid}) or takes
 * presses while enabled, when that widget is enabled and takes presses: a solid widget, also one that is disabled or takes no presses, keeps the
 * press from the widgets under it. The pressed widget takes the focus when it takes the focus. The release goes to the pressed widget wherever
 * it lies ({@link Widget#onReleased}), and only a release on the widget activates it; a press the layer drops without a release is a cancel the
 * widget hears ({@link #cancelPress}, {@link Widget#onPressCanceled}). A press of another button on a solid widget is taken without an action.
 * Keys and characters go to the focused widget first. Tab moves the focus through the focusable widgets in drawing order; Enter activates the
 * focused widget, else the default widget; Escape activates the cancel widget, else reports a cancel; a typed hotkey activates the first widget
 * with it. Activations, value changes, each widget the pointer moves onto and cancels go to the layer's {@link LayerController}
 * ({@link #getController}), which runs the handlers bound to them. A modal layer takes all pointer input and every key while it is on a stack.
 * <p>
 * A layer lives on the surface of its stack, or in a coordinate space of its own that a scene's renderer draws it into ({@link #setSpace}),
 * for example a game's dialogs on a compose target of the game's native resolution.
 * <p>
 * A game whose layers follow other rules extends this class: {@link #findWidgetAt} chooses the widget a press goes to, {@link #findHoverAt} the
 * widget the pointer hovers (by default the same), {@link #isFocusedOnPress} whether a press moves the focus; its own key routing can replace
 * {@link #handleKey}, {@link #handleCharacter}, {@link #handleComposition} and {@link #isTakingText}. A layer whose input a game runs by its own
 * procedures replaces {@link #handleInput} and {@link #handleHeldMove}, which the stack hands the events routed to the layer, and presses, drags
 * and releases its widgets itself ({@link #pressAt}, {@link #press}, {@link #drag}, {@link #release}). A layer that hovers while a press is held
 * ({@link #setHoveringWhilePressed}) moves its hover with the pointer during the press. While a layer holds a press, its {@link MoveRouting} says
 * whether it takes every pointer move (the engine rule) or keeps only the press and lets the hover go on to the layer under the pointer
 * ({@link #setMoveRouting}).
 * <p>
 * Widgets are addressed as objects; {@link #findWidget(int)} and {@link #findWidget(String)} find one by id or name, for content that names
 * widgets.
 */
public class UiLayer extends Container {
    /**
     * The colour a stack fills the surface with under a modal layer; transparent by default.
     */
    public static final @NotNull StyleKey<Integer> MODAL_BACKDROP_COLOR = StyleKey.of("modal-backdrop-color", 0);

    private static final float HALF = 2;

    /**
     * Names how a layer places itself on the surface of its stack ({@link UiLayerStack#place}).
     */
    public enum Placement {
        /**
         * The layer keeps the position it is given ({@link #setPosition}).
         */
        FIXED,
        /**
         * The layer stands at the centre of the surface.
         */
        CENTERED,
        /**
         * The layer covers the whole surface, for example a HUD.
         */
        FILL
    }

    /**
     * Names how the stack routes a pointer move while the layer holds a press ({@link #setMoveRouting}).
     */
    public enum MoveRouting {
        /**
         * The layer takes the move, the engine rule: it drags its pressed widget and, when it hovers while pressed
         * ({@link #isHoveringWhilePressed}), moves its hover; every other layer hovers nothing.
         */
        PRESS_HOLDER,
        /**
         * The press stays with the layer and the hover goes on: the layer drags its pressed widget, and the move hovers as if no layer held a
         * press, in the first layer, top first, that is modal or hovers a widget under the pointer ({@link #findHoverAt}); every other layer
         * hovers nothing. When that layer is the press holder itself, its hover follows {@link #isHoveringWhilePressed}.
         */
        HOVER_UNDER_POINTER
    }

    private final boolean modal;

    private @NotNull Placement placement;
    private float margin;
    private @Nullable UiSpace space;

    private boolean hoveringWhilePressed;
    private @NotNull MoveRouting moveRouting;

    private final @NotNull LayerController controller;
    private final @NotNull KeyRouter keyRouter;

    private @NotNull Theme theme;

    private @Nullable Widget hovered;
    private @Nullable Widget pressed;
    private int modifiers;

    /**
     * Creates an empty {@link UiLayer} instance at the origin with the fixed placement and a controller without bindings, keeping its hover
     * while a press is held and taking every pointer move while it holds a press ({@link MoveRouting#PRESS_HOLDER}).
     *
     * @param name  the layer name, its widget name ({@link #getName}), for diagnostics
     * @param theme the theme its widgets draw in
     * @param modal {@code true} if the layer takes all input while on a stack
     */
    @SuppressWarnings("this-escape")
    public UiLayer(@NotNull String name, @NotNull Theme theme, boolean modal) {
        this.modal = modal;

        this.placement = Placement.FIXED;
        this.margin    = 0;
        this.space     = null;

        this.hoveringWhilePressed = false;
        this.moveRouting          = MoveRouting.PRESS_HOLDER;

        this.controller = new LayerController(this);
        this.keyRouter  = new KeyRouter(this);

        this.theme = theme;

        this.hovered   = null;
        this.pressed   = null;
        this.modifiers = 0;

        this.setName(name);
    }

    /**
     * @return {@code true} if the layer takes all input while on a stack, {@code false} otherwise
     */
    public final boolean isModal() {
        return this.modal;
    }

    /**
     * @return how the layer places itself on the surface
     */
    public final @NotNull Placement getPlacement() {
        return this.placement;
    }

    /**
     * Sets how the layer places itself on the surface.
     *
     * @param placement the placement
     */
    public final void setPlacement(@NotNull Placement placement) {
        this.placement = placement;
    }

    /**
     * @return the room a centred or fixed layer keeps from the surface's edges, for the smallest surface it fits ({@link #getMinimumWidth})
     */
    public final float getMargin() {
        return this.margin;
    }

    /**
     * Sets the room a centred or fixed layer keeps from the surface's edges.
     *
     * @param margin the margin in logical units
     */
    public final void setMargin(float margin) {
        this.margin = margin;
    }

    /**
     * @return the coordinate space the layer lives in, or {@code null} if it lives on the surface of its stack
     */
    public final @Nullable UiSpace findSpace() {
        return this.space;
    }

    /**
     * Sets the coordinate space the layer lives in: on a stack it is placed in the space's size, receives the pointer positions mapped into the
     * space, and is drawn by the renderer of the space ({@link UiLayerStack#draw(Canvas, UiSpace)}) instead of with the surface's layers. The
     * stack places it anew at its next placement.
     *
     * @param space the space, or {@code null} for the surface of the stack
     */
    public final void setSpace(@Nullable UiSpace space) {
        this.space = space;
    }

    /**
     * @return {@code true} if the hover follows the pointer while a widget of the layer holds the press, {@code false} if the hover stays
     */
    public final boolean isHoveringWhilePressed() {
        return this.hoveringWhilePressed;
    }

    /**
     * Sets whether the hover follows the pointer while a widget of the layer holds the press: a pointer move then drags the pressed widget and
     * hovers the widget under the pointer ({@link #findHoverAt}); otherwise the hover stays until the release.
     *
     * @param hoveringWhilePressed {@code true} to move the hover while a press is held, {@code false} to keep it
     */
    public final void setHoveringWhilePressed(boolean hoveringWhilePressed) {
        this.hoveringWhilePressed = hoveringWhilePressed;
    }

    /**
     * @return how the stack routes a pointer move while the layer holds a press
     */
    public final @NotNull MoveRouting getMoveRouting() {
        return this.moveRouting;
    }

    /**
     * Sets how the stack routes a pointer move while the layer holds a press: the layer takes every move ({@link MoveRouting#PRESS_HOLDER}, the
     * engine rule), or it keeps the press and the hover goes on to the layer under the pointer ({@link MoveRouting#HOVER_UNDER_POINTER}), for
     * example for dialogs whose hover follows the pointer across dialogs during a press.
     *
     * @param moveRouting the routing of a pointer move during the layer's press
     */
    public final void setMoveRouting(@NotNull MoveRouting moveRouting) {
        this.moveRouting = moveRouting;
    }

    /**
     * @return the smallest surface width the layer fits: its width and margins, {@code 0} for a layer that fills the surface
     */
    public final int getMinimumWidth() {
        return this.placement == Placement.FILL ? 0 : (int) Math.ceil(this.getWidth() + 2 * this.margin);
    }

    /**
     * @return the smallest surface height the layer fits: its height and margins, {@code 0} for a layer that fills the surface
     */
    public final int getMinimumHeight() {
        return this.placement == Placement.FILL ? 0 : (int) Math.ceil(this.getHeight() + 2 * this.margin);
    }

    /**
     * @return the theme its widgets draw in
     */
    @Override
    public final @NotNull Theme getTheme() {
        return this.theme;
    }

    /**
     * Sets the theme its widgets draw in, for example the theme of the viewed player's faction.
     *
     * @param theme the theme
     */
    public final void setTheme(@NotNull Theme theme) {
        this.theme = theme;
    }

    /**
     * @return the controller that runs the handlers bound to the layer's widgets
     */
    public final @NotNull LayerController getController() {
        return this.controller;
    }

    /**
     * Sets the position of the layer on the surface.
     *
     * @param left the left edge on the surface
     * @param top  the top edge on the surface
     */
    public final void setPosition(float left, float top) {
        this.setBounds(left, top, this.getWidth(), this.getHeight());
    }

    /**
     * @return {@code true} if a widget of the layer holds a press, {@code false} otherwise
     */
    public final boolean hasPressedWidget() {
        return this.pressed != null;
    }

    /**
     * @return the hovered widget, or {@code null}
     */
    public final @Nullable Widget getHovered() {
        return this.hovered;
    }

    /**
     * Sets the hovered widget; a widget that was not hovered before is reported to the controller.
     *
     * @param widget the hovered widget, or {@code null} for none
     */
    public final void setHovered(@Nullable Widget widget) {
        Widget previous = this.hovered;

        if (previous != null) {
            previous.setHovered(false);
        }

        this.hovered = widget;

        if (widget != null) {
            widget.setHovered(true);

            if (widget != previous) {
                this.controller.reportHovered(widget);
            }
        }
    }

    /**
     * @return the widget holding the press, or {@code null}
     */
    public final @Nullable Widget getPressed() {
        return this.pressed;
    }

    /**
     * @return the focused widget, or {@code null}
     */
    public final @Nullable Widget getFocused() {
        return this.keyRouter.getFocused();
    }

    /**
     * Sets the focused widget.
     *
     * @param widget the widget that takes the focus, or {@code null} to clear it; a widget that does not take the focus clears it too
     */
    public final void setFocused(@Nullable Widget widget) {
        this.keyRouter.setFocused(widget);
    }

    /**
     * Returns the modifier mask of the input event the layer handles, for a widget that acts on modifiers.
     *
     * @return the modifier mask ({@link org.fogofwarlabs.sc4j.engine.client.input.KeyModifier#getMask()} bits), {@code 0} outside input handling
     */
    public final int getModifiers() {
        return this.modifiers;
    }


    /**
     * Places the layer on a surface as its placement says: a fixed layer stays, a centred layer moves to the centre, a filling layer takes the
     * whole surface.
     *
     * @param surfaceWidth  the surface width
     * @param surfaceHeight the surface height
     */
    public final void place(float surfaceWidth, float surfaceHeight) {
        switch (this.placement) {
            case FIXED -> {
                // A fixed layer keeps its position.
            }
            case CENTERED -> this.setPosition((surfaceWidth - this.getWidth()) / HALF, (surfaceHeight - this.getHeight()) / HALF);
            case FILL -> this.setBounds(0, 0, surfaceWidth, surfaceHeight);
        }
    }

    /**
     * @return every widget of the layer, depth first in drawing order
     */
    public final @NotNull List<@NotNull Widget> getAllWidgets() {
        List<Widget> widgets = new ArrayList<>();

        this.collect(widgets);

        return widgets;
    }

    /**
     * Finds a widget by its id, for content that names widgets by id.
     *
     * @param id the id
     * @return the first top-level widget with the id in drawing order, else the first descendant with it, or {@code null} if no widget has it
     */
    public @Nullable Widget findWidget(int id) {
        for (Widget child : this.getChildren()) {
            if (child.getId() == id) {
                return child;
            }
        }

        for (Widget widget : this.getAllWidgets()) {
            if (widget.getId() == id) {
                return widget;
            }
        }

        return null;
    }

    /**
     * Finds a widget by its name, for content that names widgets.
     *
     * @param name the name
     * @return the first widget with the name, depth first in drawing order, or {@code null} if no widget has it
     */
    public @Nullable Widget findWidget(@NotNull String name) {
        for (Widget widget : this.getAllWidgets()) {
            if (name.equals(widget.getName())) {
                return widget;
            }
        }

        return null;
    }

    /**
     * Puts a widget in the place of a widget of this layer: content that turns a built widget into a richer one (a list its screen fills, a
     * widget a game attaches) uses it instead of a factory. The replacement takes the replaced widget's place in drawing order, its id, name, bounds,
     * shown, enabled and text state, its children (a container's), and the hover, press and focus it held (the focus only when the replacement
     * takes it); then {@link Widget#onReplacing} lets the replacement take over its own state. A replace is the replaced tree leaving the layer
     * and the replacement's tree joining it: the bindings of the replaced widget and its children end ({@link LayerController#bind(Widget)};
     * the bindings by id and name hold on), every widget of the replaced tree hears {@link Widget#onDetached}, and the replacement and the
     * children it took hear {@link Widget#onAttached}, so a widget that binds its own handlers or its children's binds them once again.
     *
     * @param <T>         the class of the replacement
     * @param widget      a widget of this layer
     * @param replacement the new widget: in no container, without children, a container if the replaced widget has children
     * @return the replacement, now a widget of this layer
     * @throws IllegalArgumentException if the widget is not one of this layer's, or the replacement is in a container, has children, or cannot take the replaced widget's children
     */
    public final <T extends Widget> @NotNull T replaceWidget(@NotNull Widget widget, @NotNull T replacement) {
        Container parent = widget.getParent();
        boolean replacedChildren = widget instanceof Container container && !container.getChildren().isEmpty();

        if (widget.getLayer() != this || parent == null) {
            throw Exceptions.newIllegalArgumentException("The widget {0} is not a widget of the layer {1}.", widget.getId(), this.getName());
        }

        if (replacement.getParent() != null || replacement instanceof Container target && !target.getChildren().isEmpty() ||
            replacedChildren && !(replacement instanceof Container)) {
            throw Exceptions.newIllegalArgumentException("The replacement of the widget {0} must be in no container and take its children.",
                                                         widget.getId());
        }

        boolean wasHovered = this.hovered == widget;
        boolean wasPressed = this.pressed == widget;
        boolean wasFocused = this.keyRouter.getFocused() == widget;

        this.dropState(widget);

        replacement.setId(widget.getId());
        replacement.setName(widget.getName());
        replacement.setBounds(widget.getX(), widget.getY(), widget.getWidth(), widget.getHeight());
        replacement.setVisible(widget.isVisible());
        replacement.setEnabled(widget.isEnabled());

        if (widget instanceof TextWidget source && replacement instanceof TextWidget target) {
            target.setText(source.getText());
        }

        parent.replaceChild(widget, replacement);
        widget.detachTree(this);

        if (widget instanceof Container source && replacement instanceof Container target) {
            source.moveChildrenTo(target);
            target.arrange();
        }

        replacement.onReplacing(widget);
        replacement.attachTree(this);

        if (wasHovered) {
            this.hovered = replacement;
            replacement.setHovered(true);
        }

        if (wasPressed) {
            this.pressed = replacement;
            replacement.setPressed(true);
        }

        if (wasFocused) {
            this.setFocused(replacement);
        }

        return replacement;
    }

    /**
     * Drops the hover, the press and the focus a widget or one of its descendants holds, and the bindings of the widget and its descendants,
     * for a widget that leaves the layer.
     *
     * @param widget the widget
     */
    final void dropState(@NotNull Widget widget) {
        if (this.hovered != null && isWithin(this.hovered, widget)) {
            this.setHovered(null);
        }

        if (this.pressed != null && isWithin(this.pressed, widget)) {
            this.cancelPress();
        }

        Widget currentFocused = this.keyRouter.getFocused();

        if (currentFocused != null && isWithin(currentFocused, widget)) {
            this.setFocused(null);
        }

        this.controller.forget(widget);
    }

    private static boolean isWithin(@NotNull Widget widget, @NotNull Widget ancestor) {
        for (Widget current = widget; current != null; current = current.getParent()) {
            if (current == ancestor) {
                return true;
            }
        }

        return false;
    }

    /**
     * Finds the widget a press at a point goes to: an open list first, else the topmost shown widget there that is solid or takes presses while
     * enabled, when that widget is enabled and takes presses. A solid widget that is disabled or takes no presses keeps the press from the
     * widgets under it.
     *
     * @param x the x relative to the layer
     * @param y the y relative to the layer
     * @return the widget, or {@code null}
     */
    public @Nullable Widget findWidgetAt(float x, float y) {
        Widget overlay = this.findOverlayAt(x, y);

        if (overlay != null) {
            return overlay;
        }

        Widget topmost = this.findWidgetAt(x, y, false);

        return topmost != null && topmost.isEnabled() && topmost.isPressable() ? topmost : null;
    }

    /**
     * Finds the widget the pointer hovers at a point: what a pointer move hovers and the stack's move routing asks. By default the widget a press
     * goes there ({@link #findWidgetAt}); a game's layer may hover more, for example shown widgets that are disabled.
     *
     * @param x the x relative to the layer
     * @param y the y relative to the layer
     * @return the widget, or {@code null}
     */
    public @Nullable Widget findHoverAt(float x, float y) {
        return this.findWidgetAt(x, y);
    }

    /**
     * Finds the topmost shown widget at a point that takes every press on it ({@link Widget#isSolid}).
     *
     * @param x the x relative to the layer
     * @param y the y relative to the layer
     * @return the widget, or {@code null}
     */
    public final @Nullable Widget findSolidAt(float x, float y) {
        return this.findWidgetAt(x, y, true);
    }

    /**
     * Checks whether a pointer press at a point belongs to the layer: a widget takes it, or the layer is modal.
     *
     * @param x the x on the surface
     * @param y the y on the surface
     * @return {@code true} if the layer takes the press, {@code false} if it belongs to what lies under the layer
     */
    public final boolean takesPointerAt(float x, float y) {
        float layerX = x - this.getX();
        float layerY = y - this.getY();

        return this.modal || this.findWidgetAt(layerX, layerY) != null || this.findSolidAt(layerX, layerY) != null;
    }

    /**
     * Presses at a point: finds the widget there ({@link #findWidgetAt}) and presses it.
     *
     * @param x the x relative to the layer
     * @param y the y relative to the layer
     * @return the pressed widget, or {@code null} for the layer's empty area
     */
    protected final @Nullable Widget pressAt(float x, float y) {
        Widget widget = this.findWidgetAt(x, y);

        this.press(widget, x, y);

        return widget;
    }

    /**
     * Marks a widget pressed and focuses it, or presses the empty area; a widget its press activates is reported to the controller. A press the
     * layer still holds, whose release was lost, is canceled first ({@link #cancelPress}).
     *
     * @param widget the widget the press went to, or {@code null} for the layer's empty area
     * @param x      the x of the press relative to the layer
     * @param y      the y of the press relative to the layer
     */
    protected final void press(@Nullable Widget widget, float x, float y) {
        this.cancelPress();

        this.pressed = widget;

        if (widget == null) {
            return;
        }

        widget.setPressed(true);

        if (this.isFocusedOnPress(widget)) {
            this.setFocused(widget);
        }

        if (widget.onPressed(x - widget.getLeft(), y - widget.getTop())) {
            this.controller.reportActivated(widget);
        }
    }

    /**
     * Checks whether a press moves the focus to the pressed widget.
     *
     * @param widget the pressed widget
     * @return {@code true} if the widget takes the focus ({@link Widget#isFocusable}), {@code false} otherwise
     */
    protected boolean isFocusedOnPress(@NotNull Widget widget) {
        return widget.isFocusable();
    }

    /**
     * Ends the held press without a release, so nothing activates, for example when the pressed widget starts a pointer drag of its own; the
     * widget hears the cancel ({@link Widget#onPressCanceled}). A new press of the layer, a left press elsewhere on its stack, a widget hidden or
     * leaving the layer and the layer leaving its stack cancel the held press the same way.
     */
    public final void cancelPress() {
        Widget widget = this.pressed;

        this.pressed = null;

        if (widget != null) {
            widget.setPressed(false);
            widget.onPressCanceled();
        }
    }

    /**
     * Moves the pointer while a widget holds the press.
     *
     * @param x the x relative to the layer
     * @param y the y relative to the layer
     */
    protected final void drag(float x, float y) {
        Widget widget = this.pressed;

        if (widget != null) {
            widget.onDragged(x - widget.getLeft(), y - widget.getTop());
        }
    }

    /**
     * Releases the held press: tests whether the release lies on the pressed widget while it still holds the press ({@link #findWidgetAt}),
     * ends the press and tells the widget, on it or elsewhere ({@link Widget#onReleased}). A widget a release on it activates is reported to the
     * controller.
     *
     * @param x the x relative to the layer
     * @param y the y relative to the layer
     * @return the activated widget, or {@code null}
     */
    protected final @Nullable Widget release(float x, float y) {
        Widget widget = this.pressed;

        if (widget == null) {
            return null;
        }

        boolean inside = this.findWidgetAt(x, y) == widget;

        this.pressed = null;
        widget.setPressed(false);

        boolean activated = widget.onReleased(x - widget.getLeft(), y - widget.getTop(), inside);

        if (!inside || !activated) {
            return null;
        }

        this.controller.reportActivated(widget);

        return widget;
    }

    /**
     * Takes a key through the layer's key routing: the focused widget first, then Tab, Enter and Escape.
     *
     * @param key the key
     * @return {@code true} if the layer used the key, {@code false} otherwise
     */
    public boolean handleKey(@NotNull UiKey key) {
        return this.keyRouter.handleKey(key);
    }

    /**
     * Returns whether typed text goes to a widget of the layer that edits text, so the client lets the input method compose text: by default
     * whether the focused widget is shown, enabled and edits text ({@link Widget#isTextInput}).
     *
     * @return {@code true} if the layer takes text, {@code false} otherwise
     */
    public boolean isTakingText() {
        return this.keyRouter.isTakingText();
    }

    /**
     * Moves the focus to the next shown, enabled, focusable widget in drawing order, wrapping around.
     *
     * @return {@code true} if a widget took the focus, {@code false} if none takes it
     */
    public final boolean focusNext() {
        return this.keyRouter.focusNext();
    }

    /**
     * Takes a typed character through the layer's key routing: the focused widget first, else the first shown, enabled widget whose hotkey the
     * character stands for ({@link TextWidget#findHotkey}, a Latin letter in either case or a digit) activates.
     *
     * @param codePoint the character
     * @return {@code true} if the layer used the character, {@code false} otherwise
     */
    public boolean handleCharacter(int codePoint) {
        return this.keyRouter.handleCharacter(codePoint);
    }

    /**
     * Takes an event of the input method's composition through the layer's key routing: the focused widget only.
     *
     * @param event the change, commit or cancel of the composition
     * @return {@code true} if the layer used the event, {@code false} otherwise
     */
    public boolean handleComposition(@NotNull InputEvent event) {
        return this.keyRouter.handleComposition(event);
    }

    /**
     * Takes wheel steps: the hovered widget, else the focused one.
     *
     * @param steps the steps, positive toward the end
     * @return {@code true} if a widget used the steps, {@code false} otherwise
     */
    public boolean handleWheel(int steps) {
        Widget currentHovered = this.hovered;
        Widget currentFocused = this.keyRouter.getFocused();

        if (currentHovered != null && currentHovered.handleWheel(steps)) {
            return true;
        }

        return currentFocused != null && currentFocused.handleWheel(steps);
    }

    /**
     * Handles an input event with the left button as the pressing button: a pointer movement drags the held press (and moves the hover of a layer
     * that hovers while pressed) or updates the hovered widget ({@link #findHoverAt}), a left press and release go to {@link #pressAt} and
     * {@link #release}, a press or release of another button is taken on a solid widget only, a key press or repeat goes to {@link #handleKey}
     * ({@link UiKey#find}), a typed character to {@link #handleCharacter}, a wheel movement to {@link #handleWheel}, one step per wheel unit
     * toward the user, an event of the input method's composition to {@link #handleComposition}, and dropped files to the widget a press there
     * goes to ({@link Widget#handleFilesDropped}), else to a solid widget there. Pointer positions are relative to the layer's surface; the
     * layer's position is subtracted.
     *
     * @param event the event
     * @return {@code true} if the layer used the event (a modal layer uses every left press and release and every drop), {@code false} otherwise
     */
    public boolean handleInput(@NotNull InputEvent event) {
        float x = event.getX() - this.getX();
        float y = event.getY() - this.getY();

        this.modifiers = event.getModifiers();

        try {
            return switch (event.getType()) {
                case POINTER_MOVED -> this.movePointer(x, y);
                case BUTTON_PRESSED -> {
                    if (event.getButton() != PointerButton.LEFT) {
                        yield this.findSolidAt(x, y) != null;
                    }

                    yield this.pressAt(x, y) != null || this.modal || this.findSolidAt(x, y) != null;
                }
                case BUTTON_RELEASED -> {
                    if (event.getButton() != PointerButton.LEFT) {
                        yield this.findSolidAt(x, y) != null;
                    }

                    if (this.pressed == null) {
                        yield this.modal || this.findSolidAt(x, y) != null;
                    }

                    this.release(x, y);

                    yield true;
                }
                case KEY_PRESSED, KEY_REPEATED -> {
                    UiKey key = UiKey.find(event.getKey());

                    yield key != null && this.handleKey(key);
                }
                case CHARACTER_TYPED -> this.handleCharacter(event.getCodePoint());
                case WHEEL_SCROLLED -> {
                    int steps = (int) -Math.round(event.getVerticalOffset());

                    yield steps != 0 && this.handleWheel(steps);
                }
                case COMPOSITION_CHANGED, COMPOSITION_COMMITTED, COMPOSITION_CANCELED -> this.handleComposition(event);
                case FILES_DROPPED -> {
                    Widget target = this.findWidgetAt(x, y);
                    Widget solid = this.findSolidAt(x, y);

                    if (target != null && target.handleFilesDropped(event.getFiles())) {
                        yield true;
                    }

                    if (solid != null && solid != target && solid.handleFilesDropped(event.getFiles())) {
                        yield true;
                    }

                    yield this.modal || solid != null;
                }
                case KEY_RELEASED -> false;
            };
        } finally {
            this.modifiers = 0;
        }
    }

    /**
     * Handles a pointer move while the layer holds a press and the hover goes on to another layer ({@link MoveRouting#HOVER_UNDER_POINTER}):
     * the move drags the pressed widget, and the layer's hover stays as the stack set it. A layer that handles its input by procedures of its own
     * ({@link #handleInput}) takes these moves here too. The pointer position is relative to the layer's surface; the layer's position is
     * subtracted.
     *
     * @param event the pointer move
     */
    protected void handleHeldMove(@NotNull InputEvent event) {
        this.drag(event.getX() - this.getX(), event.getY() - this.getY());
    }

    private boolean movePointer(float x, float y) {
        if (this.pressed != null) {
            this.drag(x, y);

            if (this.hoveringWhilePressed) {
                this.setHovered(this.findHoverAt(x, y));
            }

            return true;
        }

        Widget widget = this.findHoverAt(x, y);

        this.setHovered(widget);

        if (widget == null) {
            return false;
        }

        widget.onPointerMoved(x - widget.getLeft(), y - widget.getTop());

        return true;
    }

    /**
     * Draws the layer's widgets in drawing order at the layer's position, then the parts shown over all widgets, in the layer's theme.
     *
     * @param canvas the canvas that draws, between its {@link Canvas#begin} and {@link Canvas#end}
     * @throws WidgetDrawException if a resource a widget draws cannot be read
     */
    public void draw(@NotNull Canvas canvas) {
        Theme current = this.theme;

        this.draw(canvas, current, 0, 0);
        this.drawOverlays(canvas, current, this.getX(), this.getY());
    }
}
