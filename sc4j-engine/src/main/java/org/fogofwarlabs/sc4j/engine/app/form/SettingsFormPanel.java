package org.fogofwarlabs.sc4j.engine.app.form;

import org.fogofwarlabs.sc4j.engine.client.ui.Container;
import org.fogofwarlabs.sc4j.engine.client.ui.Label;
import org.fogofwarlabs.sc4j.engine.client.ui.Panel;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.manifest.settings.SettingDefinition;
import org.fogofwarlabs.sc4j.manifest.settings.SettingKey;
import org.fogofwarlabs.sc4j.manifest.settings.form.FormField;
import org.fogofwarlabs.sc4j.manifest.settings.form.SettingsForm;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationProblem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Shows a {@link SettingsForm} in the client UI toolkit: one row per setting, in schema order, with the setting's label (and a required mark)
 * and the view the {@link FieldViewRegistry} gives the field, which takes as many rows as it needs, and a last row with the first problem of the
 * form. Every edit goes through the view to its field and is reported to the owner; the owner applies the form to the typed values
 * ({@link SettingsForm#applyTo}) and saves them, for example on OK.
 * <p>
 * The views bind their widgets when the panel joins a layer ({@link #onAttached}), so a panel hosted again works as before.
 */
public final class SettingsFormPanel extends Panel {
    private static final @NotNull String REQUIRED_MARK = " *";
    private static final @NotNull String PROBLEM_SEPARATOR = ": ";

    private final @NotNull SettingsForm form;
    private final @NotNull String language;

    private final float rowHeight;
    private final float labelWidth;

    private final @NotNull Runnable onChange;

    private final @NotNull List<@NotNull FieldView> views;
    private final @NotNull List<@NotNull Label> labels;
    private final @NotNull Label problem;

    /**
     * Creates a {@link SettingsFormPanel} instance with a view of every field of the form.
     *
     * @param form       the form
     * @param registry   the view factories
     * @param language   the display language of the labels and problems, such as {@code ko}
     * @param rowHeight  the height of one row
     * @param labelWidth the width of the labels, left of the views
     * @param onChange   called after a view passed an edit to its field and after a reset to the defaults
     * @throws IllegalStateException if the registry has no view of a field
     */
    public SettingsFormPanel(@NotNull SettingsForm form, @NotNull FieldViewRegistry registry, @NotNull String language,
                             float rowHeight, float labelWidth,
                             @NotNull Runnable onChange) {
        this.form     = form;
        this.language = language;

        this.rowHeight  = rowHeight;
        this.labelWidth = labelWidth;

        this.onChange = onChange;

        this.views   = new ArrayList<>();
        this.labels  = new ArrayList<>();
        this.problem = new Label("");

        for (FormField field : form.getFields()) {
            SettingDefinition<?> definition = field.getDefinition();
            Label label = new Label(definition.getLabel().get(language) + (definition.isRequired() ? REQUIRED_MARK : ""));
            FieldView view = registry.create(field, this::reportChange);

            this.labels.add(label);
            this.views.add(view);
            this.add(label);
            this.add(view.getWidget());
        }

        this.add(this.problem);
        this.setLayout(this::arrangeRows);
        this.showProblem();
    }

    /**
     * @return the form the panel shows
     */
    public @NotNull SettingsForm getForm() {
        return this.form;
    }

    /**
     * @return the views of the fields, in schema order
     */
    public @NotNull List<@NotNull FieldView> getViews() {
        return List.copyOf(this.views);
    }

    /**
     * Finds the view of a setting's field.
     *
     * @param key the setting's key
     * @return the view, or {@code null} when the form has no such setting
     */
    public @Nullable FieldView findView(@NotNull SettingKey<?> key) {
        for (FieldView view : this.views) {
            if (view.getField().getDefinition().getName().equals(key.getName())) {
                return view;
            }
        }

        return null;
    }

    /**
     * @return the number of rows the panel lays out: the rows of the views and the problem row
     */
    public int getRowCount() {
        int rows = 1;

        for (FieldView view : this.views) {
            rows += view.getRowCount();
        }

        return rows;
    }

    /**
     * @return the height that shows every row: the row count times the row height
     */
    public float getPreferredHeight() {
        return this.getRowCount() * this.rowHeight;
    }

    /**
     * @return the shown problem: the label and the message of the first field whose value fails its checks, empty when the form is valid
     */
    public @NotNull String getProblemText() {
        return this.problem.getText();
    }


    /**
     * Shows the fields' current values again, after the form changed them.
     */
    public void showValues() {
        for (FieldView view : this.views) {
            view.showValue();
        }

        this.showProblem();
    }

    /**
     * Passes the values the views' widgets show to the fields and shows the first problem, for example on OK before the owner applies the form.
     */
    public void readValues() {
        for (FieldView view : this.views) {
            view.readValue();
        }

        this.showProblem();
    }

    /**
     * Sets every field of the form's own settings back to its default, shows the result and reports the change.
     */
    public void resetToDefaults() {
        this.form.resetToDefaults();
        this.showValues();
        this.onChange.run();
    }

    /**
     * Called after the widget joined a layer: it was added to a container of the layer with the tree it heads, or it heads or was moved into a
     * widget that took the place of another ({@link UiLayer#replaceWidget}). Every widget of a tree that joins hears it, a parent before its
     * children. The panel binds the views' widgets in the layer's controller here, so they hold again each time the panel is hosted again.
     *
     * @param layer the layer the widget joined
     */
    @Override
    protected void onAttached(@NotNull UiLayer layer) {
        for (FieldView view : this.views) {
            view.bind(layer.getController());
        }
    }

    private void reportChange() {
        this.showProblem();
        this.onChange.run();
    }

    private void showProblem() {
        for (FormField field : this.form.getFields()) {
            ValidationProblem found = field.findProblem();

            if (found != null) {
                String label = field.getDefinition().getLabel().get(this.language);

                this.problem.setText(label + PROBLEM_SEPARATOR + found.getDisplayText(this.language));

                return;
            }
        }

        this.problem.setText("");
    }

    private void arrangeRows(@NotNull Container container) {
        float viewWidth = Math.max(container.getWidth() - this.labelWidth, 0);
        float top = 0;

        for (int index = 0; index < this.views.size(); index++) {
            FieldView view = this.views.get(index);
            float height = view.getRowCount() * this.rowHeight;

            this.labels.get(index).setBounds(0, top, this.labelWidth, this.rowHeight);
            view.getWidget().setBounds(this.labelWidth, top, viewWidth, height);
            top += height;
        }

        this.problem.setBounds(0, top, container.getWidth(), this.rowHeight);
    }
}
