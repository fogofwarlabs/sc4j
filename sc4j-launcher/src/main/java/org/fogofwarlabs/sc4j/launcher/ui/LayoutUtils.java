package org.fogofwarlabs.sc4j.launcher.ui;

import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.layout.*;
import org.jetbrains.annotations.NotNull;

/**
 * Creates the layouts of the launcher theme: rows, columns, equal columns, form fields and forms, and growing spacers. Spacing and padding come
 * from the stylesheet's spacing classes, never from code.
 */
public final class LayoutUtils {
    private static final @NotNull String FIELD_STYLE_CLASS = "field";
    private static final @NotNull String FIELD_LABEL_STYLE_CLASS = "field-label";
    private static final @NotNull String FORM_STYLE_CLASS = "form";

    private static final double FULL_PERCENT = 100;

    /**
     * Creates a row with the stylesheet's spacing, its children centered vertically.
     *
     * @param spacing  the spacing between the children
     * @param children the children
     * @return the created row
     */
    public static @NotNull HBox createRow(@NotNull Spacing spacing, @NotNull Node @NotNull ... children) {
        HBox row = new HBox(children);

        row.getStyleClass().add(spacing.getStyleClass());
        row.setAlignment(Pos.CENTER_LEFT);

        return row;
    }

    /**
     * Creates a row of a label and a text after it: the label keeps its width, the text takes the rest of the row and wraps, such as a
     * sender's name before a chat line.
     *
     * @param spacing the spacing between the label and the text
     * @param label   the label, or a text flow of it
     * @param text    the text, a paragraph ({@link LabelUtils#createParagraph}) or a text flow
     * @return the created row, its children aligned at the top
     */
    public static @NotNull HBox createTextRow(@NotNull Spacing spacing, @NotNull Region label, @NotNull Region text) {
        HBox row = createRow(spacing, label, text);

        label.setMinWidth(Region.USE_PREF_SIZE);
        text.setMinWidth(0);
        HBox.setHgrow(text, Priority.ALWAYS);
        row.setAlignment(Pos.TOP_LEFT);

        return row;
    }

    /**
     * Creates a column with the stylesheet's spacing.
     *
     * @param spacing  the spacing between the children
     * @param children the children
     * @return the created column
     */
    public static @NotNull VBox createColumn(@NotNull Spacing spacing, @NotNull Node @NotNull ... children) {
        VBox column = new VBox(children);

        column.getStyleClass().add(spacing.getStyleClass());

        return column;
    }

    /**
     * Creates a row of columns of equal width that share the row's width and take its full height, such as the two columns of a screen.
     *
     * @param spacing the spacing between the columns
     * @param columns the columns
     * @return the created row
     */
    public static @NotNull GridPane createEqualColumns(@NotNull Spacing spacing, @NotNull Region @NotNull ... columns) {
        GridPane grid = new GridPane();
        RowConstraints row = new RowConstraints();

        grid.getStyleClass().add(spacing.getStyleClass());
        row.setVgrow(Priority.ALWAYS);
        grid.getRowConstraints().add(row);

        for (int index = 0; index < columns.length; index++) {
            ColumnConstraints column = new ColumnConstraints();

            column.setPercentWidth(FULL_PERCENT / columns.length);
            grid.getColumnConstraints().add(column);
            grid.add(columns[index], index, 0);
            fillHeight(columns[index]);
        }

        return grid;
    }

    /**
     * Creates a form field: a label above its control.
     *
     * @param label   the label text
     * @param control the control
     * @return the created field
     */
    public static @NotNull VBox createField(@NotNull String label, @NotNull Node control) {
        VBox field = new VBox(LabelUtils.createLabel(label, FIELD_LABEL_STYLE_CLASS), control);

        field.getStyleClass().add(FIELD_STYLE_CLASS);

        return field;
    }

    /**
     * Creates a form: its fields ({@link #createField}) stacked in a column, one field per row.
     *
     * @param fields the fields
     * @return the created form
     */
    public static @NotNull VBox createForm(@NotNull Node @NotNull ... fields) {
        VBox form = new VBox(fields);

        form.getStyleClass().add(FORM_STYLE_CLASS);

        return form;
    }

    /**
     * Creates an empty region that takes the free space of a row or a column.
     *
     * @return the created spacer
     */
    public static @NotNull Region createGrowingSpacer() {
        Region spacer = new Region();

        HBox.setHgrow(spacer, Priority.ALWAYS);
        VBox.setVgrow(spacer, Priority.ALWAYS);

        return spacer;
    }

    /**
     * Lets a region take the full height its parent gives it, such as a panel beside a taller one.
     *
     * @param region the region
     */
    public static void fillHeight(@NotNull Region region) {
        region.setMaxHeight(Double.MAX_VALUE);
    }


    private LayoutUtils() {
    }
}
