package org.fogofwarlabs.sc4j.engine.app.form;

import org.fogofwarlabs.sc4j.engine.client.ui.LayerController;
import org.fogofwarlabs.sc4j.engine.client.ui.TextInput;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.model.TextEditModel;
import org.fogofwarlabs.sc4j.manifest.settings.form.FormField;
import org.jetbrains.annotations.NotNull;

/**
 * Shows a field as a text input: the view of the settings typed as text, such as a string, a path, an integer, a decimal number or a pair. The
 * field converts the text ({@link FormField#setInput}), so a text that is no value of the setting's type is a problem of the field.
 */
public final class TextFieldView implements FieldView {
    private final @NotNull FormField field;
    private final @NotNull Runnable onChange;

    private final @NotNull TextInput input;

    /**
     * Creates a {@link TextFieldView} instance showing the field's current value.
     *
     * @param field    the field
     * @param onChange called after the view passed an edit to the field
     */
    public TextFieldView(@NotNull FormField field, @NotNull Runnable onChange) {
        this.field    = field;
        this.onChange = onChange;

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
        this.input.setText(this.field.getText());
    }

    /**
     * Passes the value the view's widgets show to the field, also a value code set in a widget, for example on OK of a dialog.
     */
    @Override
    public void readValue() {
        this.field.setInput(this.input.getText());
    }
}
