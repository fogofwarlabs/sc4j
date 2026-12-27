package org.fogofwarlabs.sc4j.engine.app.form;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.manifest.settings.SettingKey;
import org.fogofwarlabs.sc4j.manifest.settings.SettingType;
import org.fogofwarlabs.sc4j.manifest.settings.form.FormField;
import org.jetbrains.annotations.NotNull;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;

/**
 * Holds the view factories of a settings form: one per setting type, and one for a single setting that a mod shows another way, such as a
 * volume offered in steps. The view of a field is the factory of its setting when one is registered, the factory of its type otherwise.
 */
public final class FieldViewRegistry {
    /**
     * Creates a {@link FieldViewRegistry} instance with the engine's view of every setting type: a text input for the types typed as text
     * (directory, file, string, integer, decimal, pair and decimal pair) that shows a labelled integer value by its label, a check box for a
     * {@code boolean}, a combo box of the options' labels for a {@code choice} and an {@code enum}, the elements with an input for a
     * {@code list}, and a row per action with its label for {@code keyBindings}.
     *
     * @return the created {@link FieldViewRegistry} instance
     */
    public static @NotNull FieldViewRegistry createStandard() {
        FieldViewRegistry registry = new FieldViewRegistry();

        for (SettingType type : SettingType.values()) {
            FieldViewFactory factory = switch (type) {
                case DIRECTORY, FILE, STRING, INTEGER, DECIMAL, PAIR, DECIMAL_PAIR -> TextFieldView::new;
                case BOOLEAN -> (field, language, onChange) -> new CheckFieldView(field, onChange);
                case CHOICE, ENUM -> ChoiceFieldView::ofOptions;
                case LIST -> (field, language, onChange) -> new ListFieldView(field, onChange);
                case KEY_BINDINGS -> KeyBindingFieldView::new;
            };

            registry.register(type, factory);
        }

        return registry;
    }


    private final @NotNull Map<@NotNull SettingType, @NotNull FieldViewFactory> typeFactories;
    private final @NotNull Map<@NotNull String, @NotNull FieldViewFactory> settingFactories;

    /**
     * Creates an empty {@link FieldViewRegistry} instance.
     */
    public FieldViewRegistry() {
        this.typeFactories    = new EnumMap<>(SettingType.class);
        this.settingFactories = new HashMap<>();
    }

    /**
     * Sets the view factory of a setting type.
     *
     * @param type    the setting type
     * @param factory the factory of the views of the type's fields
     */
    public void register(@NotNull SettingType type, @NotNull FieldViewFactory factory) {
        this.typeFactories.put(type, factory);
    }

    /**
     * Sets the view factory of one setting, which comes before the factory of its type.
     *
     * @param key     the setting's key
     * @param factory the factory of the view of the setting's field
     */
    public void register(@NotNull SettingKey<?> key, @NotNull FieldViewFactory factory) {
        this.settingFactories.put(key.getName(), factory);
    }

    /**
     * Creates a {@link FieldView} instance of a field: by the factory of its setting, or of its setting's type.
     *
     * @param field    the field
     * @param language the display language of the view's labels, such as {@code ko}
     * @param onChange called after the view passed an edit to the field
     * @return the created {@link FieldView} instance, showing the field's current value
     * @throws IllegalStateException if neither the setting nor its type has a factory
     */
    public @NotNull FieldView create(@NotNull FormField field, @NotNull String language, @NotNull Runnable onChange) {
        FieldViewFactory factory = this.settingFactories.get(field.getDefinition().getName());

        if (factory == null) {
            factory = this.typeFactories.get(field.getDefinition().getType());
        }

        if (factory == null) {
            throw Exceptions.newIllegalStateException("No view shows the {0} setting {1}.", field.getDefinition().getType().getName(),
                                                      field.getDefinition().getName());
        }

        return factory.create(field, language, onChange);
    }
}
