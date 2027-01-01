package org.fogofwarlabs.sc4j.engine.app.form;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.ui.ComboBox;
import org.fogofwarlabs.sc4j.engine.client.ui.LayerController;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.manifest.settings.ChoiceSetting;
import org.fogofwarlabs.sc4j.manifest.settings.EnumSetting;
import org.fogofwarlabs.sc4j.manifest.settings.SettingDefinition;
import org.fogofwarlabs.sc4j.manifest.settings.form.FormField;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Shows a field as a combo box of offered values, each with its shown name: the view of a {@code choice} or {@code enum} setting
 * ({@link #ofOptions}), and of any setting whose form offers a few values, such as volumes in steps of a quarter ({@link #ofValues}). It can
 * show its choices in a combo box of its own or in one a dialog file built. A value the field holds that is not offered shows no selection.
 */
public final class ChoiceFieldView implements FieldView {
    /**
     * Creates a {@link ChoiceFieldView} instance of a {@code choice} or {@code enum} field in a combo box of its own: the options, each shown by
     * its label ({@link ChoiceSetting#getOptionLabel}, {@link EnumSetting#getOptionLabel}).
     *
     * @param field    the field of a {@code choice} or {@code enum} setting
     * @param language the display language of the labels, such as {@code ko}
     * @param onChange called after the view passed an edit to the field
     * @return the created {@link ChoiceFieldView} instance, showing the field's current value
     * @throws IllegalArgumentException if the field's setting is neither a {@code choice} nor an {@code enum} setting
     */
    public static @NotNull ChoiceFieldView ofOptions(@NotNull FormField field, @NotNull String language, @NotNull Runnable onChange) {
        List<String> options = new ArrayList<>();
        List<String> names = new ArrayList<>();

        switch (field.getDefinition()) {
            case ChoiceSetting choice -> {
                for (String option : choice.getOptions()) {
                    options.add(option);
                    names.add(choice.getOptionLabel(option).get(language));
                }
            }
            case EnumSetting<?> enumeration -> addOptions(enumeration, language, options, names);
            default -> throw Exceptions.newIllegalArgumentException("The setting {0} has no options.", field.getDefinition().getName());
        }

        return new ChoiceFieldView(field, new ComboBox(), options, names, onChange);
    }

    /**
     * Creates a {@link ChoiceFieldView} instance of a field that offers some values of its setting's Java type in a combo box.
     *
     * @param field    the field
     * @param box      the combo box that shows the choices, of the view's own or of a dialog
     * @param values   the offered values of the setting's Java type, in the order of their names
     * @param names    the shown names of the values
     * @param onChange called after the view passed an edit to the field
     * @return the created {@link ChoiceFieldView} instance, showing the field's current value
     * @throws IllegalArgumentException if a value does not have the setting's Java type, or the values and the names differ in number
     */
    public static @NotNull ChoiceFieldView ofValues(@NotNull FormField field, @NotNull ComboBox box,
                                                    @NotNull List<?> values, @NotNull List<@NotNull String> names,
                                                    @NotNull Runnable onChange) {
        List<Object> jsonValues = new ArrayList<>(values.size());

        for (Object value : values) {
            jsonValues.add(field.toJson(value));
        }

        return new ChoiceFieldView(field, box, jsonValues, names, onChange);
    }

    /**
     * Adds each option of an enum setting with its label.
     *
     * @param <E>      the enum type of the setting's options
     * @param setting  the enum setting
     * @param language the display language of the labels, such as {@code ko}
     * @param options  the list that receives each option's stored name
     * @param names    the list that receives each option's label in the display language
     */
    private static <E extends Enum<E>> void addOptions(@NotNull EnumSetting<E> setting, @NotNull String language,
                                                       @NotNull List<@NotNull String> options, @NotNull List<@NotNull String> names) {
        for (E option : setting.getOptions()) {
            options.add(EnumSetting.getOptionName(option));
            names.add(setting.getOptionLabel(option).get(language));
        }
    }


    private final @NotNull FormField field;
    private final @NotNull Runnable onChange;

    private final @NotNull ComboBox box;
    private final @NotNull List<@NotNull Object> values;

    /**
     * Creates a {@link ChoiceFieldView} instance showing the field's current value.
     *
     * @param field    the field
     * @param box      the combo box that shows the choices
     * @param values   the offered values in the settings value file's form ({@link SettingDefinition#toJson})
     * @param names    the shown names of the values
     * @param onChange called after the view passed an edit to the field
     * @throws IllegalArgumentException if the values and the names differ in number
     */
    private ChoiceFieldView(@NotNull FormField field, @NotNull ComboBox box, @NotNull List<?> values, @NotNull List<@NotNull String> names,
                            @NotNull Runnable onChange) {
        if (values.size() != names.size()) {
            throw Exceptions.newIllegalArgumentException("The setting {0} offers {1} values with {2} names.", field.getDefinition().getName(),
                                                         values.size(), names.size());
        }

        this.field    = field;
        this.onChange = onChange;

        this.box    = box;
        this.values = List.copyOf(values);

        box.setEntries(names);
        this.showValue();
    }

    /**
     * @return the field the view shows
     */
    @Override
    public @NotNull FormField getField() {
        return this.field;
    }

    /**
     * @return the widget a form places in the field's row: the combo box
     */
    @Override
    public @NotNull Widget getWidget() {
        return this.box;
    }

    /**
     * @return the number of rows the widget takes in a form: one
     */
    @Override
    public int getRowCount() {
        return 1;
    }

    /**
     * @return the offered values in the settings value file's form, in the order of the combo box's entries
     */
    public @NotNull List<@NotNull Object> getValues() {
        return this.values;
    }


    /**
     * Binds the change handlers of the view's widgets in the controller of the layer the form joins; the bindings end when the widgets leave
     * the layer.
     *
     * @param controller the controller of the layer
     */
    @Override
    public void bind(@NotNull LayerController controller) {
        controller.bind(this.box).onChanged(box -> {
            this.readValue();
            this.onChange.run();
        });
    }

    /**
     * Shows the field's current value again, after the form changed it (for example a reset to the defaults).
     */
    @Override
    public void showValue() {
        this.box.setSelection(this.values.indexOf(this.field.findValue()));
    }

    /**
     * Passes the value the view's widgets show to the field, also a value code set in a widget, for example on OK of a dialog. Without a
     * selection the field keeps its value.
     */
    @Override
    public void readValue() {
        int selection = this.box.getSelection();

        if (selection != ComboBox.NO_SELECTION) {
            this.field.setInput(this.values.get(selection));
        }
    }
}
