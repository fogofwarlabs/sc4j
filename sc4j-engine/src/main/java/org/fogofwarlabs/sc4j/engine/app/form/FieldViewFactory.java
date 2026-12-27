package org.fogofwarlabs.sc4j.engine.app.form;

import org.fogofwarlabs.sc4j.manifest.settings.form.FormField;
import org.jetbrains.annotations.NotNull;

/**
 * Creates the view of a form field; a {@link FieldViewRegistry} holds one factory per setting type and for single settings.
 */
@FunctionalInterface
public interface FieldViewFactory {
    /**
     * Creates a {@link FieldView} instance of a field.
     *
     * @param field    the field
     * @param language the display language of the view's labels, such as {@code ko}
     * @param onChange called after the view passed an edit to the field
     * @return the created {@link FieldView} instance, showing the field's current value
     */
    @NotNull FieldView create(@NotNull FormField field, @NotNull String language, @NotNull Runnable onChange);
}
