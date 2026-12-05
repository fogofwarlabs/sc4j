package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Attaches behaviour to the widgets of one {@link UiLayer}, whether they were built in code or from a dialog file: the one way a game reacts to
 * its dialogs. Each layer has its controller ({@link UiLayer#getController}).
 * <p>
 * A {@link Binding} selects widgets by a widget itself ({@link #bind(Widget)}), by id ({@link #bind(int)}) or by name ({@link #bind(String)}), or
 * every widget of the layer ({@link #bindAll}), and holds the handlers of their activations (a released press, Enter, Escape or a hotkey), changes (a
 * value the user changed, {@link Widget#reportChanged}) and hovers (the pointer moved onto the widget). A binding by id or name also holds for a
 * widget that takes the place of another ({@link UiLayer#replaceWidget}); a binding of a widget ends when the widget leaves the layer, and a widget
 * that binds handlers of its own binds them again when it joins a layer again ({@link Widget#onAttached}). Handlers run in the order of their
 * bindings, and of their registration within a binding. The layer's cancel handlers run when Escape reaches a layer without a cancel widget
 * ({@link #onCancelled}).
 * <p>
 * {@link #get(int, Class)} and {@link #get(String, Class)} give typed access to the layer's widgets.
 */
public final class LayerController {
    /**
     * Names the events of a widget that bindings handle.
     */
    private enum Event {
        ACTIVATED,
        CHANGED,
        HOVERED
    }

    /**
     * Handles one event of a widget.
     *
     * @param <W> the class of the widget
     */
    @FunctionalInterface
    public interface Handler<W extends Widget> {
        /**
         * Called when the event happens.
         *
         * @param widget the widget
         */
        void handle(@NotNull W widget);
    }

    /**
     * Holds the handlers of the widgets one selector selects: a widget, an id, a name or every widget of the layer.
     *
     * @param <W> the class the selected widgets must have
     */
    public static final class Binding<W extends Widget> {
        private final @Nullable Widget widget;
        private final int id;
        private final @Nullable String name;
        private final @NotNull Class<W> type;

        private final @NotNull List<@NotNull Handler<? super W>> activatedHandlers;
        private final @NotNull List<@NotNull Handler<? super W>> changedHandlers;
        private final @NotNull List<@NotNull Handler<? super W>> hoveredHandlers;

        private Binding(@Nullable Widget widget, int id, @Nullable String name, @NotNull Class<W> type) {
            this.widget = widget;
            this.id     = id;
            this.name   = name;
            this.type   = type;

            this.activatedHandlers = new ArrayList<>();
            this.changedHandlers   = new ArrayList<>();
            this.hoveredHandlers   = new ArrayList<>();
        }

        /**
         * Adds a handler of the activations of the selected widgets.
         *
         * @param handler the handler
         * @return this instance for chaining
         */
        public @NotNull Binding<W> onActivated(@NotNull Handler<? super W> handler) {
            this.activatedHandlers.add(handler);

            return this;
        }

        /**
         * Adds a handler of the value changes of the selected widgets.
         *
         * @param handler the handler
         * @return this instance for chaining
         */
        public @NotNull Binding<W> onChanged(@NotNull Handler<? super W> handler) {
            this.changedHandlers.add(handler);

            return this;
        }

        /**
         * Adds a handler of the pointer moving onto the selected widgets.
         *
         * @param handler the handler
         * @return this instance for chaining
         */
        public @NotNull Binding<W> onHovered(@NotNull Handler<? super W> handler) {
            this.hoveredHandlers.add(handler);

            return this;
        }

        private boolean selects(@NotNull Widget candidate) {
            if (this.widget != null) {
                return this.widget == candidate;
            }

            if (this.id != Widget.NO_ID) {
                return this.id == candidate.getId();
            }

            return this.name == null || this.name.equals(candidate.getName());
        }

        private void handle(@NotNull Event event, @NotNull Widget candidate) {
            List<Handler<? super W>> handlers = switch (event) {
                case ACTIVATED -> this.activatedHandlers;
                case CHANGED -> this.changedHandlers;
                case HOVERED -> this.hoveredHandlers;
            };

            if (handlers.isEmpty() || !this.selects(candidate)) {
                return;
            }

            if (!this.type.isInstance(candidate)) {
                throw Exceptions.newIllegalStateException("The widget {0} is a {1}, not a {2}.", describe(candidate),
                                                          candidate.getClass().getSimpleName(), this.type.getSimpleName());
            }

            W selected = this.type.cast(candidate);

            for (Handler<? super W> handler : List.copyOf(handlers)) {
                handler.handle(selected);
            }
        }
    }

    private static @NotNull String describe(@NotNull Widget widget) {
        String name = widget.getName();

        return name != null ? name : Integer.toString(widget.getId());
    }

    private static boolean isWithin(@NotNull Widget widget, @NotNull Widget ancestor) {
        for (Widget current = widget; current != null; current = current.getParent()) {
            if (current == ancestor) {
                return true;
            }
        }

        return false;
    }


    private final @NotNull UiLayer layer;

    private final @NotNull List<@NotNull Binding<?>> bindings;
    private final @NotNull List<@NotNull Runnable> cancelHandlers;

    /**
     * Creates a {@link LayerController} instance without bindings.
     *
     * @param layer the layer whose widgets it handles
     */
    LayerController(@NotNull UiLayer layer) {
        this.layer = layer;

        this.bindings       = new ArrayList<>();
        this.cancelHandlers = new ArrayList<>();
    }

    /**
     * Returns a widget of the layer by its id, with its class checked.
     *
     * @param <W>  the class of the widget
     * @param id   the id
     * @param type the class the widget must have
     * @return the widget ({@link UiLayer#findWidget(int)})
     * @throws IllegalStateException if the layer has no widget with the id, or the widget does not have the class
     */
    public <W extends Widget> @NotNull W get(int id, @NotNull Class<W> type) {
        return this.require(this.layer.findWidget(id), Integer.toString(id), type);
    }

    /**
     * Returns a widget of the layer by its name, with its class checked.
     *
     * @param <W>  the class of the widget
     * @param name the name
     * @param type the class the widget must have
     * @return the widget ({@link UiLayer#findWidget(String)})
     * @throws IllegalStateException if the layer has no widget with the name, or the widget does not have the class
     */
    public <W extends Widget> @NotNull W get(@NotNull String name, @NotNull Class<W> type) {
        return this.require(this.layer.findWidget(name), name, type);
    }

    private <W extends Widget> @NotNull W require(@Nullable Widget widget, @NotNull String selector, @NotNull Class<W> type) {
        if (widget == null) {
            throw Exceptions.newIllegalStateException("The layer {0} has no widget {1}.", this.layer.getName(), selector);
        }

        if (!type.isInstance(widget)) {
            throw Exceptions.newIllegalStateException("The widget {0} of the layer {1} is a {2}, not a {3}.", selector, this.layer.getName(),
                                                      widget.getClass().getSimpleName(), type.getSimpleName());
        }

        return type.cast(widget);
    }


    /**
     * Binds handlers to one widget; the binding ends when the widget leaves the layer.
     *
     * @param <W>    the class of the widget
     * @param widget the widget
     * @return the binding
     */
    @SuppressWarnings("unchecked")
    public <W extends Widget> @NotNull Binding<W> bind(@NotNull W widget) {
        return this.add(new Binding<>(widget, Widget.NO_ID, null, (Class<W>) widget.getClass()));
    }

    /**
     * Binds handlers to the widgets with an id.
     *
     * @param id the id
     * @return the binding
     * @throws IllegalArgumentException if the id is {@link Widget#NO_ID}
     */
    public @NotNull Binding<Widget> bind(int id) {
        return this.bind(id, Widget.class);
    }

    /**
     * Binds handlers to the widgets with an id, which must have a class.
     *
     * @param <W>  the class of the widgets
     * @param id   the id
     * @param type the class the widgets must have; an event of a widget of another class fails
     * @return the binding
     * @throws IllegalArgumentException if the id is {@link Widget#NO_ID}
     */
    public <W extends Widget> @NotNull Binding<W> bind(int id, @NotNull Class<W> type) {
        if (id == Widget.NO_ID) {
            throw Exceptions.newIllegalArgumentException("A binding by id needs an id.");
        }

        return this.add(new Binding<>(null, id, null, type));
    }

    /**
     * Binds handlers to the widgets with a name.
     *
     * @param name the name
     * @return the binding
     */
    public @NotNull Binding<Widget> bind(@NotNull String name) {
        return this.bind(name, Widget.class);
    }

    /**
     * Binds handlers to the widgets with a name, which must have a class.
     *
     * @param <W>  the class of the widgets
     * @param name the name
     * @param type the class the widgets must have; an event of a widget of another class fails
     * @return the binding
     */
    public <W extends Widget> @NotNull Binding<W> bind(@NotNull String name, @NotNull Class<W> type) {
        return this.add(new Binding<>(null, Widget.NO_ID, name, type));
    }

    /**
     * Binds handlers to every widget of the layer, for example the sound of every activated button.
     *
     * @return the binding
     */
    public @NotNull Binding<Widget> bindAll() {
        return this.add(new Binding<>(null, Widget.NO_ID, null, Widget.class));
    }

    private <W extends Widget> @NotNull Binding<W> add(@NotNull Binding<W> binding) {
        this.bindings.add(binding);

        return binding;
    }

    /**
     * Adds a handler of Escape reaching the layer without a cancel widget.
     *
     * @param handler the handler
     */
    public void onCancelled(@NotNull Runnable handler) {
        this.cancelHandlers.add(handler);
    }

    void reportActivated(@NotNull Widget widget) {
        this.report(Event.ACTIVATED, widget);
    }

    void reportChanged(@NotNull Widget widget) {
        this.report(Event.CHANGED, widget);
    }

    void reportHovered(@NotNull Widget widget) {
        this.report(Event.HOVERED, widget);
    }

    private void report(@NotNull Event event, @NotNull Widget widget) {
        for (Binding<?> binding : List.copyOf(this.bindings)) {
            binding.handle(event, widget);
        }
    }

    void reportCancelled() {
        for (Runnable handler : List.copyOf(this.cancelHandlers)) {
            handler.run();
        }
    }

    /**
     * Ends the bindings of a widget that leaves the layer, and of its descendants.
     *
     * @param widget the widget
     */
    void forget(@NotNull Widget widget) {
        this.bindings.removeIf(binding -> {
            Widget bound = binding.widget;

            return bound != null && isWithin(bound, widget);
        });
    }
}
