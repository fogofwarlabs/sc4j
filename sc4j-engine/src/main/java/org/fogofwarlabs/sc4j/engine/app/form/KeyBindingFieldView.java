package org.fogofwarlabs.sc4j.engine.app.form;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.ui.*;
import org.fogofwarlabs.sc4j.engine.client.ui.model.TextEditModel;
import org.fogofwarlabs.sc4j.manifest.settings.KeyBindingSetting;
import org.fogofwarlabs.sc4j.manifest.settings.KeyStroke;
import org.fogofwarlabs.sc4j.manifest.settings.form.FormField;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Shows the field of a {@code keyBindings} setting: one row per action of the setting, with the action's name and a text input of its key
 * stroke in the stroke's text form ({@link KeyStroke#parse}). An empty input leaves the action unbound; a text that is no key stroke is a problem
 * of the field.
 */
public final class KeyBindingFieldView implements FieldView {
    private static final float NAME_SHARE = 0.5f;

    private final @NotNull FormField field;
    private final @NotNull Runnable onChange;

    private final @NotNull List<@NotNull String> actions;

    private final @NotNull Container panel;
    private final @NotNull List<@NotNull Label> names;
    private final @NotNull List<@NotNull TextInput> inputs;

    /**
     * Creates a {@link KeyBindingFieldView} instance showing the field's current value.
     *
     * @param field    the field of a {@code keyBindings} setting
     * @param onChange called after the view passed an edit to the field
     * @throws IllegalArgumentException if the field's setting is not a {@code keyBindings} setting
     */
    public KeyBindingFieldView(@NotNull FormField field, @NotNull Runnable onChange) {
        if (!(field.getDefinition() instanceof KeyBindingSetting setting)) {
            throw Exceptions.newIllegalArgumentException("The setting {0} has no key bindings.", field.getDefinition().getName());
        }

        this.field    = field;
        this.onChange = onChange;

        this.actions = setting.getActions();

        this.panel  = new Container();
        this.names  = new ArrayList<>();
        this.inputs = new ArrayList<>();

        for (String action : this.actions) {
            Label name = new Label(action);
            TextInput input = new TextInput(TextEditModel.UNLIMITED);

            this.names.add(name);
            this.inputs.add(input);
            this.panel.add(name);
            this.panel.add(input);
        }

        this.panel.setLayout(this::arrange);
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
     * @return the widget a form places in the field's row: a container of the actions' rows
     */
    @Override
    public @NotNull Widget getWidget() {
        return this.panel;
    }

    /**
     * @return the number of rows the widget takes in a form: one per action, at least one
     */
    @Override
    public int getRowCount() {
        return Math.max(this.actions.size(), 1);
    }

    /**
     * @return the text inputs of the actions' key strokes, in the order of the setting's actions
     */
    public @NotNull List<@NotNull TextInput> getInputs() {
        return List.copyOf(this.inputs);
    }


    /**
     * Binds the change handlers of the view's widgets in the controller of the layer the form joins; the bindings end when the widgets leave
     * the layer.
     *
     * @param controller the controller of the layer
     */
    @Override
    public void bind(@NotNull LayerController controller) {
        for (TextInput input : this.inputs) {
            controller.bind(input).onChanged(changed -> {
                this.readValue();
                this.onChange.run();
            });
        }
    }

    /**
     * Shows the field's current value again, after the form changed it (for example a reset to the defaults).
     */
    @Override
    public void showValue() {
        Map<?, ?> bindings = this.field.getValue() instanceof Map<?, ?> value ? value : Map.of();

        for (int index = 0; index < this.actions.size(); index++) {
            Object stroke = bindings.get(this.actions.get(index));

            this.inputs.get(index).setText(stroke == null ? "" : String.valueOf(stroke));
        }
    }

    /**
     * Passes the value the view's widgets show to the field, also a value code set in a widget, for example on OK of a dialog.
     */
    @Override
    public void readValue() {
        Map<String, Object> bindings = new LinkedHashMap<>();

        for (int index = 0; index < this.actions.size(); index++) {
            String text = this.inputs.get(index).getText().strip();

            if (!text.isEmpty()) {
                bindings.put(this.actions.get(index), text);
            }
        }

        this.field.setInput(bindings);
    }

    private void arrange(@NotNull Container container) {
        float rowHeight = container.getHeight() / this.getRowCount();
        float nameWidth = container.getWidth() * NAME_SHARE;

        for (int index = 0; index < this.actions.size(); index++) {
            float top = rowHeight * index;

            this.names.get(index).setBounds(0, top, nameWidth, rowHeight);
            this.inputs.get(index).setBounds(nameWidth, top, container.getWidth() - nameWidth, rowHeight);
        }
    }
}
