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
 * Builds the widgets of a {@link DialogDefinition} into a {@link UiLayer}: the definition layer over the code-first toolkit. Each control
 * becomes the widget of its kind's {@link WidgetFactory}, the one its client binds in the builder's {@link WidgetFactoryRegistry} or else the
 * one the kind declares; the builder then applies the rest of the definition through the widget's code API: id, name and bounds, for a text
 * widget ({@link TextWidget}) the text and alignment when the definition has them and the hotkey, default and cancel flags, the other common
 * properties ({@link ControlProperties#COMMON}: hidden, disabled) and the children, in a container. A factory that takes the text or the
 * children itself ({@link WidgetFactory#appliesText}, {@link WidgetFactory#buildsChildren}) creates any widget for a control that carries both;
 * a factory that sets the shown and enabled state itself ({@link WidgetFactory#appliesState}) keeps it from the hidden and disabled properties.
 * Factories read the context of the builder (for example the client or the game whose dialogs it builds, {@link #requireContext}) and its pictures;
 * lists take their row height from their theme.
 */
public final class DialogBuilder {
    /**
     * Applies the text, alignment, hotkey and default and cancel flags of a definition to a text widget.
     */
    private static void applyText(@NotNull TextWidget widget, @NotNull ControlDefinition definition) {
        String text = definition.getText();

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
     * Creates a {@link DialogBuilder} instance without context, bindings and pictures: every kind uses the factory it declares, and a control
     * with a picture fails to build.
     */
    public DialogBuilder() {
        this(null);
    }

    /**
     * Creates a {@link DialogBuilder} instance without context and bindings: every kind uses the factory it declares.
     *
     * @param pictures the renderer whose provider holds the pictures of controls, or {@code null} for none
     */
    public DialogBuilder(@Nullable PictureRenderer pictures) {
        this(null, new WidgetFactoryRegistry(), pictures);
    }

    /**
     * Creates a {@link DialogBuilder} instance.
     *
     * @param context   the object the factories read, for example the client or the game whose dialogs it builds, or {@code null} for none
     * @param factories the widget factories the client binds to kinds
     * @param pictures  the renderer whose provider holds the pictures of controls, or {@code null} for none
     */
    public DialogBuilder(@Nullable Object context, @NotNull WidgetFactoryRegistry factories, @Nullable PictureRenderer pictures) {
        this.context   = context;
        this.factories = factories;
        this.pictures  = pictures;
    }

    /**
     * @return the widget factories the client binds to kinds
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
     * Loads the picture of a control as a texture of the builder's picture renderer, which keeps it.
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
     * Builds a layer of a dialog definition, at the position and size the definition gives.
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
     * Builds the widgets of a dialog definition into an empty layer, for example of a game's own layer class, and gives the layer the position
     * and size the definition gives.
     *
     * @param layer      the empty layer
     * @param definition the dialog definition
     * @throws IOException              if a picture of a control cannot be read
     * @throws IllegalArgumentException if the layer has widgets, or a control with children is not built as a container
     * @throws IllegalStateException    if the kind of a control has no widget factory
     */
    public void fill(@NotNull UiLayer layer, @NotNull DialogDefinition definition) throws IOException {
        if (!layer.getChildren().isEmpty()) {
            throw Exceptions.newIllegalArgumentException("The layer {0} has widgets already.", layer.getName());
        }

        layer.setBounds(definition.getX(), definition.getY(), definition.getWidth(), definition.getHeight());

        for (ControlDefinition control : definition.getControls()) {
            layer.add(this.buildWidget(control));
        }
    }

    /**
     * Builds the widget of one control with its children, for example to put it into a game's own container.
     *
     * @param definition the control definition
     * @return the built widget
     * @throws IOException              if a picture of the control or a child cannot be read
     * @throws IllegalArgumentException if a control with children is not built as a container, or a control with a text, hotkey, default or cancel flag not as a text widget, by a factory that leaves them to the builder
     * @throws IllegalStateException    if the kind of the control or a child has no widget factory
     */
    public @NotNull Widget buildWidget(@NotNull ControlDefinition definition) throws IOException {
        WidgetFactory factory = this.factories.require(definition.getKind());
        Widget widget = factory.createWidget(definition, this);
        boolean builderAppliesText = !factory.appliesText();

        widget.setId(definition.getId());
        widget.setName(definition.getName());
        widget.setBounds(definition.getX(), definition.getY(), definition.getWidth(), definition.getHeight());

        if (builderAppliesText && widget instanceof TextWidget textWidget) {
            applyText(textWidget, definition);
        } else if (builderAppliesText && (definition.getText() != null || definition.find(ControlProperties.HOTKEY) != null ||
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
