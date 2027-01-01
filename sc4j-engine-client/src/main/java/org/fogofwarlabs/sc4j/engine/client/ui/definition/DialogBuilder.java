package org.fogofwarlabs.sc4j.engine.client.ui.definition;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.PictureRenderer;
import org.fogofwarlabs.sc4j.engine.client.render.Texture;
import org.fogofwarlabs.sc4j.engine.client.ui.Container;
import org.fogofwarlabs.sc4j.engine.client.ui.TextWidget;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.resource.ResourceKey;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Builds the widgets of a {@link DialogDefinition} into a {@link UiLayer}.
 * <p>
 * Each control becomes the widget of its kind's {@link WidgetFactory}: the one bound in the builder's {@link WidgetFactoryRegistry}, else the one
 * the kind declares. The builder then sets the id, name and bounds, the text, alignment, hotkey, default and cancel flags of a
 * {@link TextWidget}, the hidden and disabled state, and adds the children to a container. A factory takes over the text, the state or the
 * children through {@link WidgetFactory#appliesText}, {@link WidgetFactory#appliesState} and {@link WidgetFactory#buildsChildren}.
 */
public final class DialogBuilder {
    /**
     * Applies the text, alignment, hotkey, default and cancel flags of a definition to a text widget.
     *
     * @param widget     the text widget
     * @param definition the control definition
     */
    private static void applyText(@NotNull TextWidget widget, @NotNull ControlDefinition definition) {
        String text = definition.findText();

        if (text != null) {
            widget.setText(text);
        }

        widget.setTextAlignment(definition.getTextAlignment());
        widget.setHotkey(definition.find(ControlProperties.HOTKEY));
        widget.setDefault(definition.get(ControlProperties.DEFAULT, false));
        widget.setCancel(definition.get(ControlProperties.CANCEL, false));
    }


    private final @Nullable Object context;
    private final @NotNull WidgetFactoryRegistry factories;
    private final @Nullable PictureRenderer pictures;

    /**
     * Creates a {@link DialogBuilder} instance without context, factory bindings and pictures.
     */
    public DialogBuilder() {
        this(null);
    }

    /**
     * Creates a {@link DialogBuilder} instance without context and factory bindings.
     *
     * @param pictures the renderer whose provider holds the pictures of controls, or {@code null} for none
     */
    public DialogBuilder(@Nullable PictureRenderer pictures) {
        this(null, new WidgetFactoryRegistry(), pictures);
    }

    /**
     * Creates a {@link DialogBuilder} instance.
     *
     * @param context   the object the factories read, or {@code null} for none
     * @param factories the widget factories bound to kinds
     * @param pictures  the renderer whose provider holds the pictures of controls, or {@code null} for none
     */
    public DialogBuilder(@Nullable Object context, @NotNull WidgetFactoryRegistry factories, @Nullable PictureRenderer pictures) {
        this.context   = context;
        this.factories = factories;
        this.pictures  = pictures;
    }

    /**
     * @return the widget factories bound to kinds
     */
    public @NotNull WidgetFactoryRegistry getFactories() {
        return this.factories;
    }


    /**
     * Finds the context of the builder as a type.
     *
     * @param <C>  the context type
     * @param type the type a factory reads the context as
     * @return the context, or {@code null} if the builder has none or it is not of the type
     */
    public <C> @Nullable C findContext(@NotNull Class<C> type) {
        return type.isInstance(this.context) ? type.cast(this.context) : null;
    }

    /**
     * Returns the context of the builder as a type.
     *
     * @param <C>  the context type
     * @param type the type a factory reads the context as
     * @return the context
     * @throws IllegalStateException if the builder has no context of the type
     */
    public <C> @NotNull C requireContext(@NotNull Class<C> type) {
        C found = this.findContext(type);

        if (found == null) {
            throw Exceptions.newIllegalStateException("The dialog builder has no context of the type {0}.", type.getName());
        }

        return found;
    }

    /**
     * Loads a control picture as a texture of the builder's picture renderer, which keeps the texture.
     *
     * @param key the picture's resource key
     * @return the texture
     * @throws IOException if the builder has no pictures or the picture cannot be read
     */
    public @NotNull Texture loadImage(@NotNull ResourceKey key) throws IOException {
        PictureRenderer current = this.pictures;

        if (current == null) {
            throw Exceptions.newIOException("The dialog builder has no pictures for {0}.", key);
        }

        return current.getTexture(current.getPicture(key), PictureRenderer.NO_TEAM_COLOR);
    }

    /**
     * Builds a layer of a dialog definition at the definition's position and size.
     *
     * @param definition the dialog definition
     * @param theme      the theme its widgets draw in
     * @param modal      {@code true} if the layer takes all input while on a stack
     * @return the built layer
     * @throws IOException              if a picture of a control cannot be read
     * @throws IllegalArgumentException if a control with children is not built as a container
     * @throws IllegalStateException    if the kind of a control has no widget factory
     */
    public @NotNull UiLayer build(@NotNull DialogDefinition definition, @NotNull Theme theme, boolean modal) throws IOException {
        UiLayer layer = new UiLayer(definition.getName(), theme, modal);

        this.fill(layer, definition);

        return layer;
    }

    /**
     * Builds the widgets of a dialog definition into an empty layer and sets the layer to the definition's position and size.
     *
     * @param layer      the empty layer
     * @param definition the dialog definition
     * @throws IOException              if a picture of a control cannot be read
     * @throws IllegalArgumentException if the layer has widgets, or a control with children is not built as a container
     * @throws IllegalStateException    if the kind of a control has no widget factory
     */
    public void fill(@NotNull UiLayer layer, @NotNull DialogDefinition definition) throws IOException {
        if (!layer.getChildren().isEmpty()) {
            throw Exceptions.newIllegalArgumentException("The layer {0} has widgets already.", layer.findName());
        }

        layer.setBounds(definition.getX(), definition.getY(), definition.getWidth(), definition.getHeight());

        for (ControlDefinition control : definition.getControls()) {
            layer.add(this.buildWidget(control));
        }
    }

    /**
     * Builds the widget of a control with its children.
     *
     * @param definition the control definition
     * @return the built widget
     * @throws IOException              if a picture of the control or a child cannot be read
     * @throws IllegalArgumentException if the builder applies children or a text, hotkey, default or cancel flag to a widget that is no container or text widget
     * @throws IllegalStateException    if the kind of the control or a child has no widget factory
     */
    public @NotNull Widget buildWidget(@NotNull ControlDefinition definition) throws IOException {
        WidgetFactory factory = this.factories.require(definition.getKind());
        Widget widget = factory.createWidget(definition, this);
        boolean builderAppliesText = !factory.appliesText();

        widget.setId(definition.getId());
        widget.setName(definition.findName());
        widget.setBounds(definition.getX(), definition.getY(), definition.getWidth(), definition.getHeight());

        if (builderAppliesText && widget instanceof TextWidget textWidget) {
            applyText(textWidget, definition);
        } else if (builderAppliesText && (definition.findText() != null || definition.find(ControlProperties.HOTKEY) != null ||
                                          definition.get(ControlProperties.DEFAULT, false) || definition.get(ControlProperties.CANCEL, false))) {
            throw Exceptions.newIllegalArgumentException("The control {0} has a text, hotkey, default or cancel flag but is no text widget.",
                                                         definition.getId());
        }

        if (!factory.appliesState()) {
            widget.setVisible(!definition.get(ControlProperties.HIDDEN, false));
            widget.setEnabled(!definition.get(ControlProperties.DISABLED, false));
        }

        if (definition.getChildren().isEmpty() || factory.buildsChildren()) {
            return widget;
        }

        if (!(widget instanceof Container container)) {
            throw Exceptions.newIllegalArgumentException("The control {0} has children but is not built as a container.", definition.getId());
        }

        for (ControlDefinition child : definition.getChildren()) {
            container.add(this.buildWidget(child));
        }

        return widget;
    }
}
