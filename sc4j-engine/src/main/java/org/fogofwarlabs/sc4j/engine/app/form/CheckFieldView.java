package org.fogofwarlabs.sc4j.engine.app.form;

import org.fogofwarlabs.sc4j.engine.client.ui.CheckBox;
import org.fogofwarlabs.sc4j.engine.client.ui.LayerController;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.manifest.settings.form.FormField;
import org.jetbrains.annotations.NotNull;

/**
 * Shows the field of a {@code boolean} setting as a check box, checked for {@code true}.
 */
public final class CheckFieldView implements FieldView {
    private final @NotNull FormField field;
    private final @NotNull Runnable onChange;

    private final @NotNull CheckBox box;

    /**
     * Creates a {@link CheckFieldView} instance showing the field's current value.
     *
     * @param field    the field of a {@code boolean} setting
     * @param onChange called after the view passed an edit to the field
     */
    public CheckFieldView(@NotNull FormField field, @NotNull Runnable onChange) {
        this.field    = field;
        this.onChange = onChange;

        this.box = new CheckBox("", false);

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
     * @return the widget a form places in the field's row: the check box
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
        this.box.setChecked(Boolean.TRUE.equals(this.field.findValue()));
    }

    /**
     * Passes the value the view's widgets show to the field, also a value code set in a widget, for example on OK of a dialog.
     */
    @Override
    public void readValue() {
        this.field.setInput(this.box.isChecked());
    }
}
