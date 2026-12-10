package org.fogofwarlabs.sc4j.engine.client.ui.definition;

import org.fogofwarlabs.sc4j.engine.client.ui.Container;
import org.fogofwarlabs.sc4j.engine.client.ui.TextWidget;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Creates the widget of a control of one {@link ControlKind} and sets it up from the kind's own properties.
 * <p>
 * The {@link DialogBuilder} then applies the id, name, bounds, text, alignment, common properties and children. A definition with a text needs a
 * {@link TextWidget} and one with children a {@link Container}, unless the factory takes these over ({@link #appliesText},
 * {@link #buildsChildren}, {@link #appliesState}).
 */
@FunctionalInterface
public interface WidgetFactory {
    /**
     * Creates the widget of a definition without its children.
     *
     * @param definition the control definition
     * @param builder    the dialog builder, for its context and pictures
     * @return the created {@link Widget} instance
     * @throws IOException if a resource of the widget cannot be read
     */
    @NotNull Widget createWidget(@NotNull ControlDefinition definition, @NotNull DialogBuilder builder) throws IOException;

    /**
     * Checks whether the factory applies the definition's text, alignment, hotkey, default and cancel flags in {@link #createWidget}. The
     * builder then applies none of them, and the widget need not be a text widget. The default is {@code false}.
     *
     * @return {@code true} if the factory applies the text and its flags, {@code false} otherwise
     */
    default boolean appliesText() {
        return false;
    }

    /**
     * Checks whether the factory builds the definition's children in {@link #createWidget}. The builder then adds no child, and the widget need
     * not be a container. The default is {@code false}.
     *
     * @return {@code true} if the factory builds the children, {@code false} otherwise
     */
    default boolean buildsChildren() {
        return false;
    }

    /**
     * Checks whether the factory sets the shown and enabled state of its widgets in {@link #createWidget}. The builder then ignores the
     * definition's {@link ControlProperties#HIDDEN} and {@link ControlProperties#DISABLED} properties. The default is {@code false}.
     *
     * @return {@code true} if the factory sets the shown and enabled state, {@code false} otherwise
     */
    default boolean appliesState() {
        return false;
    }
}
