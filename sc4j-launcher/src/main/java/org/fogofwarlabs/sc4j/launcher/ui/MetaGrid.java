package org.fogofwarlabs.sc4j.launcher.ui;

import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Region;
import org.jetbrains.annotations.NotNull;

/**
 * Shows key/value metadata in a sunken frame, one entry per row: the key in the faint colour, the value after it.
 */
public final class MetaGrid extends GridPane {
    private static final @NotNull String GRID_STYLE_CLASS = "panel-sunken";
    private static final @NotNull String KEY_STYLE_CLASS = "meta-key";
    private static final @NotNull String VALUE_STYLE_CLASS = "meta-value";

    /**
     * Creates an empty {@link MetaGrid} instance.
     */
    public MetaGrid() {
        this.getStyleClass().addAll(GRID_STYLE_CLASS, Spacing.S.getStyleClass());
    }

    /**
     * Adds an entry of text under the last one; a long value wraps.
     *
     * @param key   the key
     * @param value the value
     */
    public void addEntry(@NotNull String key, @NotNull String value) {
        Label valueLabel = LabelUtils.createLabel(value, VALUE_STYLE_CLASS);

        valueLabel.setWrapText(true);
        this.addEntry(key, valueLabel);
    }

    /**
     * Adds an entry under the last one.
     *
     * @param key   the key
     * @param value the value node, such as a link
     */
    public void addEntry(@NotNull String key, @NotNull Node value) {
        Label keyLabel = LabelUtils.createLabel(key, KEY_STYLE_CLASS);

        keyLabel.setMinWidth(Region.USE_PREF_SIZE);
        this.addRow(this.getRowCount(), keyLabel, value);
    }
}
