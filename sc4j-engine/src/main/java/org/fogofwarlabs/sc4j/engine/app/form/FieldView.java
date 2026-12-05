package org.fogofwarlabs.sc4j.engine.app.form;

import org.fogofwarlabs.sc4j.engine.client.ui.LayerController;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.manifest.settings.form.FormField;
import org.jetbrains.annotations.NotNull;

/**
 * Shows one {@link FormField} in the client UI toolkit: its widget shows the field's value ({@link #showValue}) and passes every edit of the user
 * to the field ({@link FormField#setInput}), then tells the form; {@link #readValue} passes what the widget shows on request.
 */
public interface FieldView {
    /**
     * @return the field the view shows
     */
    @NotNull FormField getField();

    /**
     * @return the widget a form places in the field's row
     */
    @NotNull Widget getWidget();

    /**
     * @return the number of rows the widget takes in a form, at least one
     */
    int getRowCount();

    /**
     * Binds the change handlers of the view's widgets in the controller of the layer the form joins; the bindings end when the widgets leave
     * the layer.
     *
     * @param controller the controller of the layer
     */
    void bind(@NotNull LayerController controller);

    /**
     * Shows the field's current value again, after the form changed it (for example a reset to the defaults).
     */
    void showValue();

    /**
     * Passes the value the view's widgets show to the field, also a value code set in a widget, for example on OK of a dialog.
     */
    void readValue();
}
