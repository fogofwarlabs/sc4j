package org.fogofwarlabs.sc4j.engine.app.form;

import org.fogofwarlabs.sc4j.engine.client.ui.LayerController;
import org.fogofwarlabs.sc4j.engine.client.ui.TextInput;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.model.TextEditModel;
import org.fogofwarlabs.sc4j.manifest.settings.IntegerSetting;
import org.fogofwarlabs.sc4j.manifest.settings.form.FormField;
import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.Map;

/**
 * Shows a field as a text input: the view of the settings typed as text, such as a string, a path, an integer, a decimal number or a pair. The
 * field converts the text ({@link FormField#setInput}) and reports a text that is no value of the setting's type as its problem. A value with a
 * label ({@link IntegerSetting#getValueLabels()}) shows as its label in the display language, and the label typed or shown goes to the field
 * as its value.
 */
public final class TextFieldView implements FieldView {
    /**
     * Finds the shown labels of the values of a field's setting: the value labels of an {@code integer} setting, none for other settings.
     *
     * @param field    the field
     * @param language the display language of the labels, such as {@code ko}
     * @return the labels in the display language, by the value's text
     */
    private static @NotNull Map<@NotNull String, @NotNull String> findLabels(@NotNull FormField field, @NotNull String language) {
        Map<String, String> labels = new HashMap<>();

        if (field.getDefinition() instanceof IntegerSetting integer) {
            for (Map.Entry<Integer, LocalizedText> label : integer.getValueLabels().entrySet()) {
                labels.put(String.valueOf(label.getKey()), label.getValue().get(language));
            }
        }

        return labels;
    }


    private final @NotNull FormField field;
    private final @NotNull Runnable onChange;

    private final @NotNull Map<@NotNull String, @NotNull String> labels;
    private final @NotNull Map<@NotNull String, @NotNull String> labelledTexts;

    private final @NotNull TextInput input;

    /**
     * Creates a {@link TextFieldView} instance showing the field's current value, each value as its text.
     *
     * @param field    the field
     * @param onChange called after the view passed an edit to the field
     */
    public TextFieldView(@NotNull FormField field, @NotNull Runnable onChange) {
        this(field, Map.of(), onChange);
    }

    /**
     * Creates a {@link TextFieldView} instance showing the field's current value, a value with a label of the field's setting as its label.
     *
     * @param field    the field
     * @param language the display language of the labels, such as {@code ko}
     * @param onChange called after the view passed an edit to the field
     */
    public TextFieldView(@NotNull FormField field, @NotNull String language, @NotNull Runnable onChange) {
        this(field, findLabels(field, language), onChange);
    }

    /**
     * Creates a {@link TextFieldView} instance showing the field's current value.
     *
     * @param field    the field
     * @param labels   the shown labels of some values, by the value's text
     * @param onChange called after the view passed an edit to the field
     */
    private TextFieldView(@NotNull FormField field, @NotNull Map<@NotNull String, @NotNull String> labels, @NotNull Runnable onChange) {
        Map<String, String> labelledTexts = new HashMap<>();

        for (Map.Entry<String, String> label : labels.entrySet()) {
            labelledTexts.put(label.getValue(), label.getKey());
        }

        this.field    = field;
        this.onChange = onChange;

        this.labels        = Map.copyOf(labels);
        this.labelledTexts = Map.copyOf(labelledTexts);

        this.input = new TextInput(TextEditModel.UNLIMITED);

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
     * @return the widget a form places in the field's row: the text input
     */
    @Override
    public @NotNull Widget getWidget() {
        return this.input;
    }

    /**
     * @return the number of rows the widget takes in a form: one
     */
    @Override
    public int getRowCount() {
        return 1;
    }


    /**
     * Binds the change handlers of the view's widgets in the controller of the layer the form joins; the bindings end when the widgets leave
     * the layer.
     *
     * @param controller the controller of the layer
     */
    @Override
    public void bind(@NotNull LayerController controller) {
        controller.bind(this.input).onChanged(input -> {
            this.readValue();
            this.onChange.run();
        });
    }

    /**
     * Shows the field's current value again, after the form changed it (for example a reset to the defaults).
     */
    @Override
    public void showValue() {
        String text = this.field.getText();

        this.input.setText(this.labels.getOrDefault(text, text));
    }

    /**
     * Passes the value the view's widgets show to the field, also a value code set in a widget, for example on OK of a dialog.
     */
    @Override
    public void readValue() {
        String text = this.input.getText();

        this.field.setInput(this.labelledTexts.getOrDefault(text, text));
    }
}
