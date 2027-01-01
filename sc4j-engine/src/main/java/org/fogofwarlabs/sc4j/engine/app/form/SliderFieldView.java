package org.fogofwarlabs.sc4j.engine.app.form;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.ui.LayerController;
import org.fogofwarlabs.sc4j.engine.client.ui.Slider;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.manifest.settings.form.FormField;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Shows the field of a setting of whole numbers as a {@link Slider}: the slider's value itself, in the range and steps the slider is given
 * ({@link #ofRange}), or one of some offered values, a stop each ({@link #ofValues}). The slider may be of a dialog file or one a form creates.
 * The slider starts at the stop nearest to the field's value, and the view passes the value of the slider's stop to the field.
 */
public final class SliderFieldView implements FieldView {
    /**
     * Creates a {@link SliderFieldView} instance of a field whose value is the slider's value, in the slider's range and steps.
     *
     * @param field    the field of a setting of whole numbers
     * @param slider   the slider, with its range and steps set
     * @param onChange called after the view passed an edit to the field
     * @return the created {@link SliderFieldView} instance, showing the field's current value
     * @throws IllegalArgumentException if the field's setting does not hold whole numbers
     */
    public static @NotNull SliderFieldView ofRange(@NotNull FormField field, @NotNull Slider slider, @NotNull Runnable onChange) {
        return new SliderFieldView(field, slider, null, onChange);
    }

    /**
     * Creates a {@link SliderFieldView} instance of a field that offers some values on a slider: the slider's stops are the values in order.
     *
     * @param field    the field of a setting of whole numbers
     * @param slider   the slider, whose range and steps the view sets
     * @param values   the offered values in the order of the stops
     * @param onChange called after the view passed an edit to the field
     * @return the created {@link SliderFieldView} instance, showing the field's current value
     * @throws IllegalArgumentException if the field's setting does not hold whole numbers, or no value is offered
     */
    public static @NotNull SliderFieldView ofValues(@NotNull FormField field, @NotNull Slider slider, @NotNull List<@NotNull Integer> values,
                                                    @NotNull Runnable onChange) {
        if (values.isEmpty()) {
            throw Exceptions.newIllegalArgumentException("The setting {0} offers no values.", field.getDefinition().getName());
        }

        slider.setRange(0, values.size() - 1);
        slider.setStep(1);

        return new SliderFieldView(field, slider, values, onChange);
    }


    private final @NotNull FormField field;
    private final @NotNull Runnable onChange;

    private final @NotNull Slider slider;
    private final @Nullable List<@NotNull Integer> values;

    /**
     * Creates a {@link SliderFieldView} instance showing the field's current value.
     *
     * @param field    the field
     * @param slider   the slider
     * @param values   the offered values in the order of the stops, or {@code null} for the slider's own values
     * @param onChange called after the view passed an edit to the field
     * @throws IllegalArgumentException if the field's setting does not hold whole numbers
     */
    private SliderFieldView(@NotNull FormField field, @NotNull Slider slider, @Nullable List<@NotNull Integer> values, @NotNull Runnable onChange) {
        if (field.getDefinition().getKey().getValueType() != Integer.class) {
            throw Exceptions.newIllegalArgumentException("The setting {0} holds no whole numbers.", field.getDefinition().getName());
        }

        this.field    = field;
        this.onChange = onChange;

        this.slider = slider;
        this.values = values == null ? null : List.copyOf(values);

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
     * @return the widget a form places in the field's row: the slider
     */
    @Override
    public @NotNull Widget getWidget() {
        return this.slider;
    }

    /**
     * @return the number of rows the widget takes in a form: one
     */
    @Override
    public int getRowCount() {
        return 1;
    }

    /**
     * @return the offered values in the order of the stops, or {@code null} when the field's value is the slider's own value
     */
    public @Nullable List<@NotNull Integer> findValues() {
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
        controller.bind(this.slider).onChanged(slider -> {
            this.readValue();
            this.onChange.run();
        });
    }

    /**
     * Shows the field's current value again, after the form changed it (for example a reset to the defaults): the stop nearest to it. A field
     * without a whole number keeps the slider as it is.
     */
    @Override
    public void showValue() {
        if (!(this.field.findValue() instanceof Number number)) {
            return;
        }

        List<Integer> offered = this.values;
        int value = Math.clamp(number.longValue(), Integer.MIN_VALUE, Integer.MAX_VALUE);

        if (offered == null) {
            this.slider.setValue(value);

            return;
        }

        int nearest = 0;

        for (int index = 1; index < offered.size(); index++) {
            if (Math.abs((long) offered.get(index) - value) < Math.abs((long) offered.get(nearest) - value)) {
                nearest = index;
            }
        }

        this.slider.setValue(nearest);
    }

    /**
     * Passes the value the view's widgets show to the field, also a value code set in a widget, for example on OK of a dialog: the value of
     * the slider's stop.
     */
    @Override
    public void readValue() {
        List<Integer> offered = this.values;
        int stop = this.slider.getValue();
        Integer value = offered == null ? Integer.valueOf(stop) : offered.get(Math.clamp(stop, 0, offered.size() - 1));

        this.field.setInput(this.field.toJson(value));
    }
}
