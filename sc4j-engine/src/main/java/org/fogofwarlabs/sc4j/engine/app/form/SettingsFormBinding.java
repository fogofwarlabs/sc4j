package org.fogofwarlabs.sc4j.engine.app.form;

import org.fogofwarlabs.sc4j.engine.client.ui.ComboBox;
import org.fogofwarlabs.sc4j.engine.client.ui.LayerController;
import org.fogofwarlabs.sc4j.engine.client.ui.Slider;
import org.fogofwarlabs.sc4j.manifest.settings.SettingKey;
import org.fogofwarlabs.sc4j.manifest.settings.form.SettingsForm;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Shows the fields of a {@link SettingsForm} in widgets a dialog already has, for example the combo boxes and sliders of a dialog file: each
 * attached view shows a field in one of the dialog's widgets and passes the user's edits to it, and {@link #apply} sets the shown values on the
 * typed values, for example on OK of the dialog. A form whose widgets the form builds itself is a {@link SettingsFormPanel}.
 */
public final class SettingsFormBinding {
    private static final @NotNull Runnable NO_REACTION = () -> {
    };

    private final @NotNull SettingsForm form;
    private final @NotNull List<@NotNull FieldView> views;

    /**
     * Creates a {@link SettingsFormBinding} instance without views.
     *
     * @param form the form whose fields the views show
     */
    public SettingsFormBinding(@NotNull SettingsForm form) {
        this.form  = form;
        this.views = new ArrayList<>();
    }

    /**
     * @return the form whose fields the views show
     */
    public @NotNull SettingsForm getForm() {
        return this.form;
    }

    /**
     * @return the attached views, in the order they were attached
     */
    public @NotNull List<@NotNull FieldView> getViews() {
        return List.copyOf(this.views);
    }


    /**
     * Shows the field of a setting in a combo box of the dialog: the offered values with their names, the field's current value selected
     * ({@link ChoiceFieldView#ofValues}); the view binds the combo box in the dialog's controller.
     *
     * @param <T>        the Java type of the setting's value
     * @param controller the controller of the dialog's layer
     * @param box        the combo box
     * @param key        the setting's key
     * @param values     the offered values, in the order of their names
     * @param names      the shown names of the values
     * @return the created {@link ChoiceFieldView} instance, showing the field's current value
     * @throws IllegalArgumentException if the form has no field of the setting, or the values and the names differ in number
     */
    public <T> @NotNull ChoiceFieldView attachChoice(@NotNull LayerController controller, @NotNull ComboBox box, @NotNull SettingKey<T> key,
                                                     @NotNull List<? extends T> values, @NotNull List<@NotNull String> names) {
        ChoiceFieldView view = ChoiceFieldView.ofValues(this.form.getField(key), box, values, names, NO_REACTION);

        this.attach(controller, view);

        return view;
    }

    /**
     * Shows the field of a setting of whole numbers in a slider of the dialog: the slider's value, in the range and steps the slider is given,
     * starting at the stop nearest to the field's current value ({@link SliderFieldView#ofRange}); the view binds the slider in the dialog's
     * controller.
     *
     * @param controller the controller of the dialog's layer
     * @param slider     the slider, with its range and steps set
     * @param key        the setting's key
     * @return the created {@link SliderFieldView} instance, showing the field's current value
     * @throws IllegalArgumentException if the form has no field of the setting
     */
    public @NotNull SliderFieldView attachSlider(@NotNull LayerController controller, @NotNull Slider slider, @NotNull SettingKey<Integer> key) {
        SliderFieldView view = SliderFieldView.ofRange(this.form.getField(key), slider, NO_REACTION);

        this.attach(controller, view);

        return view;
    }

    /**
     * Shows the field of a setting of whole numbers in a slider of the dialog over some offered values, a stop each, starting at the value
     * nearest to the field's current value ({@link SliderFieldView#ofValues}); the view binds the slider in the dialog's controller.
     *
     * @param controller the controller of the dialog's layer
     * @param slider     the slider, whose range and steps the view sets
     * @param key        the setting's key
     * @param values     the offered values in the order of the stops
     * @return the created {@link SliderFieldView} instance, showing the field's current value
     * @throws IllegalArgumentException if the form has no field of the setting, or no value is offered
     */
    public @NotNull SliderFieldView attachSlider(@NotNull LayerController controller, @NotNull Slider slider, @NotNull SettingKey<Integer> key,
                                                 @NotNull List<@NotNull Integer> values) {
        SliderFieldView view = SliderFieldView.ofValues(this.form.getField(key), slider, values, NO_REACTION);

        this.attach(controller, view);

        return view;
    }

    /**
     * Attaches the view of a field of the form: the view binds its widgets in the dialog's controller, and {@link #apply} reads it.
     *
     * @param controller the controller of the dialog's layer
     * @param view       the view
     */
    public void attach(@NotNull LayerController controller, @NotNull FieldView view) {
        view.bind(controller);
        this.views.add(view);
    }

    /**
     * Passes the values the views' widgets show to their fields, then sets the form's values on the typed values ({@link SettingsForm#applyTo}),
     * the changed settings only.
     *
     * @param values the typed values the form shows
     * @throws IllegalStateException    if a field is not valid
     * @throws IllegalArgumentException if the values' schema has no setting of a field
     */
    public void apply(@NotNull SettingValues values) {
        for (FieldView view : this.views) {
            view.readValue();
        }

        this.form.applyTo(values);
    }
}
