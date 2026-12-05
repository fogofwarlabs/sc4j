package org.fogofwarlabs.sc4j.engine.client.ui.definition;

import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Creates the widget of a control of one {@link ControlKind} and sets it up from the kind's own properties of the definition. The
 * {@link DialogBuilder} applies the rest of the definition afterwards: id, name, bounds, text, alignment, the common properties and the children;
 * a definition with a text needs a {@link org.fogofwarlabs.sc4j.engine.client.ui.TextWidget} and one with children a
 * {@link org.fogofwarlabs.sc4j.engine.client.ui.Container}. A factory whose widgets keep the text or the children in their own way, for
 * example a game's control that shows a text and holds part records without being a text widget or a container, takes them itself
 * ({@link #appliesText}, {@link #buildsChildren}), and one whose widgets follow a shown or enabled flag of their own sets their state itself
 * ({@link #appliesState}). A kind declares its factory, or the client binds one in a {@link WidgetFactoryRegistry}.
 */
@FunctionalInterface
public interface WidgetFactory {
    /**
     * Creates the widget of a definition, without its children.
     *
     * @param definition the control definition
     * @param builder    the builder that builds the dialog: its context and pictures
     * @return the created {@link Widget} instance
     * @throws IOException if a resource the widget needs, such as its picture, cannot be read
     */
    @NotNull Widget createWidget(@NotNull ControlDefinition definition, @NotNull DialogBuilder builder) throws IOException;

    /**
     * Tells whether the factory's widgets take the definition's text, alignment, hotkey and default and cancel flags themselves, in
     * {@link #createWidget}. The builder then applies none of them, and the widget need not be a text widget. The default is {@code false}.
     *
     * @return {@code true} if the factory applies the text and its flags, {@code false} if the builder applies them to a text widget
     */
    default boolean appliesText() {
        return false;
    }

    /**
     * Tells whether the factory builds the definition's children into its widget itself, in {@link #createWidget}, for example with
     * {@link DialogBuilder#buildWidget} for each child or as part records of its own. The builder then adds no child, and the widget need not
     * be a container. The default is {@code false}.
     *
     * @return {@code true} if the factory builds the children, {@code false} if the builder adds them to a container
     */
    default boolean buildsChildren() {
        return false;
    }

    /**
     * Tells whether the factory's widgets take their shown and enabled state themselves, in {@link #createWidget}, for example from a visible
     * flag of a game's control record. The builder then applies neither the definition's {@link ControlProperties#HIDDEN} nor its
     * {@link ControlProperties#DISABLED} property. The default is {@code false}.
     *
     * @return {@code true} if the factory sets the shown and enabled state, {@code false} if the builder applies the definition's properties
     */
    default boolean appliesState() {
        return false;
    }
}
