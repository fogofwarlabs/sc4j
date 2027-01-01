package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.engine.client.host.TextComposition;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Routes the keys and typed characters of a {@link UiLayer} and keeps its focus: key presses, keys and characters go to the focused widget
 * first; Tab moves the focus through the focusable widgets in drawing order; Enter activates the focused widget, else the default widget; Escape
 * activates the cancel widget, else reports a cancel; a typed hotkey ({@link TextWidget#findHotkey}) activates the first shown, enabled widget
 * with it. The events of the input method's composition go to the focused widget only. Activations and cancels go to the layer's
 * {@link LayerController}.
 */
final class KeyRouter {
    private final @NotNull UiLayer layer;

    private @Nullable Widget focused;

    /**
     * Creates a {@link KeyRouter} instance without focus.
     *
     * @param layer the layer whose widgets the router routes keys to
     */
    KeyRouter(@NotNull UiLayer layer) {
        this.layer = layer;

        this.focused = null;
    }

    /**
     * @return the focused widget, or {@code null}
     */
    @Nullable Widget findFocused() {
        return this.focused;
    }

    /**
     * @return {@code true} if the focused widget is shown, enabled and edits text ({@link Widget#isTextInput}), {@code false} otherwise
     */
    boolean isTakingText() {
        Widget current = this.focused;

        return current != null && current.isInteractive() && current.isTextInput();
    }

    /**
     * Sets the focused widget and tells the containers above a newly focused widget ({@link Container#onDescendantFocused}).
     *
     * @param widget the widget that takes the focus, or {@code null} to clear it; a widget that does not take the focus clears it too
     */
    void setFocused(@Nullable Widget widget) {
        Widget current = this.focused;
        Widget next = widget != null && widget.isFocusable() ? widget : null;

        if (current == next) {
            return;
        }

        if (current != null) {
            current.setFocused(false);
        }

        this.focused = next;

        if (next == null) {
            return;
        }

        next.setFocused(true);

        for (Container parent = next.findParent(); parent != null; parent = parent.findParent()) {
            parent.onDescendantFocused(next);
        }
    }


    /**
     * Moves the focus to the next shown, enabled, focusable widget in drawing order, wrapping around.
     *
     * @return {@code true} if a widget took the focus, {@code false} if none takes it
     */
    boolean focusNext() {
        List<Widget> widgets = this.layer.getAllWidgets();
        int count = widgets.size();
        int start = this.focused == null ? -1 : widgets.indexOf(this.focused);

        for (int step = 1; step <= count; step++) {
            Widget widget = widgets.get(Math.floorMod(start + step, count));

            if (widget.isInteractive() && widget.isFocusable()) {
                this.setFocused(widget);

                return true;
            }
        }

        return false;
    }

    /**
     * Takes a key: the focused widget first, then Tab, Enter and Escape.
     *
     * @param key the key
     * @return {@code true} if a widget or the routing used the key, {@code false} otherwise
     */
    boolean handleKey(@NotNull UiKey key) {
        Widget current = this.focused;

        if (current != null && current.isInteractive() && current.handleKey(key)) {
            return true;
        }

        return switch (key) {
            case TAB -> this.focusNext();
            case ENTER -> this.enter();
            case ESCAPE -> this.escape();
            default -> false;
        };
    }

    /**
     * Takes the press of a key: the focused widget only.
     *
     * @param key       the pressed key
     * @param modifiers the held modifiers
     * @return {@code true} if the focused widget used the press, {@code false} otherwise
     */
    boolean handleKeyPressed(@NotNull Key key, int modifiers) {
        Widget current = this.focused;

        return current != null && current.isInteractive() && current.handleKeyPressed(key, modifiers);
    }

    /**
     * Takes a typed character: the focused widget first, else the first shown, enabled widget whose hotkey the character stands for activates.
     *
     * @param codePoint the character
     * @return {@code true} if a widget used the character, {@code false} otherwise
     */
    boolean handleCharacter(int codePoint) {
        Widget current = this.focused;

        if (current != null && current.isInteractive() && current.handleCharacter(codePoint)) {
            return true;
        }

        Key hotkey = TextWidget.findHotkey(codePoint);

        if (hotkey == null) {
            return false;
        }

        for (Widget widget : this.layer.getAllWidgets()) {
            if (widget.findHotkey() == hotkey && widget.isInteractive()) {
                return this.activate(widget);
            }
        }

        return false;
    }

    /**
     * Takes an event of the input method's composition: the focused widget only.
     *
     * @param event the change, commit or cancel of the composition
     * @return {@code true} if the focused widget used the event, {@code false} otherwise
     */
    boolean handleComposition(@NotNull InputEvent event) {
        Widget current = this.focused;
        TextComposition composition = event.findComposition();

        if (current == null || !current.isInteractive()) {
            return false;
        }

        return switch (event.getType()) {
            case COMPOSITION_CHANGED -> composition != null && current.handleCompositionChanged(composition);
            case COMPOSITION_COMMITTED -> current.handleCompositionCommitted(event.getText());
            case COMPOSITION_CANCELLED -> current.handleCompositionCancelled();
            default -> false;
        };
    }

    private boolean enter() {
        Widget current = this.focused;

        if (current != null && current.isInteractive() && current.activate()) {
            this.layer.getController().reportActivated(current);

            return true;
        }

        for (Widget widget : this.layer.getAllWidgets()) {
            if (widget.isDefault() && widget.isInteractive()) {
                return this.activate(widget);
            }
        }

        return false;
    }

    private boolean escape() {
        for (Widget widget : this.layer.getAllWidgets()) {
            if (widget.isCancel() && widget.isInteractive()) {
                return this.activate(widget);
            }
        }

        return this.layer.getController().reportCancelled();
    }

    private boolean activate(@NotNull Widget widget) {
        if (widget.activate()) {
            this.layer.getController().reportActivated(widget);
        }

        return true;
    }
}
