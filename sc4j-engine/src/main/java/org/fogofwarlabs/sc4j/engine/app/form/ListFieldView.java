package org.fogofwarlabs.sc4j.engine.app.form;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.ui.*;
import org.fogofwarlabs.sc4j.engine.client.ui.model.TextEditModel;
import org.fogofwarlabs.sc4j.manifest.settings.ListSetting;
import org.fogofwarlabs.sc4j.manifest.settings.form.FormField;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Shows the field of a {@code list} setting: a list box of the elements above a text input for a new element, an add button and a remove
 * button. The text of a new element is converted and checked by the element's setting ({@link ListSetting#getElement}); add appends a valid
 * element, remove takes the selected element out, and the field checks the list as a whole, such as its count.
 */
public final class ListFieldView implements FieldView {
    /**
     * The rows the elements' list box takes; the input row comes below.
     */
    public static final int LIST_ROWS = 3;

    private static final @NotNull String ADD_TEXT = "+";
    private static final @NotNull String REMOVE_TEXT = "-";

    private static @NotNull List<@NotNull Object> readElements(@NotNull FormField field) {
        return field.findValue() instanceof List<?> elements ? new ArrayList<>(elements) : new ArrayList<>();
    }


    private final @NotNull FormField field;
    private final @NotNull FormField element;
    private final @NotNull Runnable onChange;

    private final @NotNull Container panel;
    private final @NotNull ListBox list;
    private final @NotNull TextInput input;
    private final @NotNull Button addButton;
    private final @NotNull Button removeButton;

    /**
     * Creates a {@link ListFieldView} instance showing the field's current value.
     *
     * @param field    the field of a {@code list} setting
     * @param onChange called after the view passed an edit to the field
     * @throws IllegalArgumentException if the field's setting is not a {@code list} setting
     */
    public ListFieldView(@NotNull FormField field, @NotNull Runnable onChange) {
        if (!(field.getDefinition() instanceof ListSetting<?> setting)) {
            throw Exceptions.newIllegalArgumentException("The setting {0} is not a list.", field.getDefinition().getName());
        }

        this.field    = field;
        this.element  = new FormField(setting.getElement(), null);
        this.onChange = onChange;

        this.panel        = new Container();
        this.list         = new ListBox();
        this.input        = new TextInput(TextEditModel.UNLIMITED);
        this.addButton    = new Button(ADD_TEXT);
        this.removeButton = new Button(REMOVE_TEXT);

        this.panel.add(this.list);
        this.panel.add(this.input);
        this.panel.add(this.addButton);
        this.panel.add(this.removeButton);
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
     * @return the widget a form places in the field's row: a container of the list box, the text input and the buttons
     */
    @Override
    public @NotNull Widget getWidget() {
        return this.panel;
    }

    /**
     * @return the number of rows the widget takes in a form: the list box's rows and the input row
     */
    @Override
    public int getRowCount() {
        return LIST_ROWS + 1;
    }

    /**
     * @return the list box of the elements
     */
    public @NotNull ListBox getList() {
        return this.list;
    }

    /**
     * @return the text input of a new element
     */
    public @NotNull TextInput getInput() {
        return this.input;
    }

    /**
     * @return the button that appends the new element
     */
    public @NotNull Button getAddButton() {
        return this.addButton;
    }

    /**
     * @return the button that takes the selected element out
     */
    public @NotNull Button getRemoveButton() {
        return this.removeButton;
    }


    /**
     * Binds the change handlers of the view's widgets in the controller of the layer the form joins; the bindings end when the widgets leave
     * the layer.
     *
     * @param controller the controller of the layer
     */
    @Override
    public void bind(@NotNull LayerController controller) {
        controller.bind(this.addButton).onActivated(button -> this.addElement());
        controller.bind(this.removeButton).onActivated(button -> this.removeElement());
    }

    /**
     * Shows the field's current value again, after the form changed it (for example a reset to the defaults).
     */
    @Override
    public void showValue() {
        List<String> entries = new ArrayList<>();

        for (Object value : readElements(this.field)) {
            entries.add(String.valueOf(value));
        }

        this.list.setEntries(entries);
    }

    /**
     * Passes the value the view's widgets show to the field, also a value code set in a widget, for example on OK of a dialog. The elements the
     * list box shows are the field's value already; a text not added stays out.
     */
    @Override
    public void readValue() {
        this.field.validate();
    }

    private void addElement() {
        if (!this.element.setInput(this.input.getText()) || this.element.findValue() == null) {
            return;
        }

        List<Object> elements = readElements(this.field);

        elements.add(this.element.findValue());
        this.field.setInput(elements);
        this.input.setText("");
        this.showValue();
        this.onChange.run();
    }

    private void removeElement() {
        int selection = this.list.getSelection();
        List<Object> elements = readElements(this.field);

        if (selection < 0 || selection >= elements.size()) {
            return;
        }

        elements.remove(selection);
        this.field.setInput(elements);
        this.showValue();
        this.onChange.run();
    }

    private void arrange(@NotNull Container container) {
        float rowHeight = container.getHeight() / this.getRowCount();
        float inputTop = rowHeight * LIST_ROWS;
        float inputWidth = Math.max(container.getWidth() - 2 * rowHeight, 0);

        this.list.setBounds(0, 0, container.getWidth(), inputTop);
        this.input.setBounds(0, inputTop, inputWidth, rowHeight);
        this.addButton.setBounds(inputWidth, inputTop, rowHeight, rowHeight);
        this.removeButton.setBounds(inputWidth + rowHeight, inputTop, rowHeight, rowHeight);
    }
}
