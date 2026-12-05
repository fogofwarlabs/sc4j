package org.fogofwarlabs.sc4j.launcher.ui;

import javafx.scene.control.ComboBox;
import javafx.scene.control.ComboBoxBase;
import javafx.scene.control.skin.ComboBoxListViewSkin;
import javafx.scene.layout.Region;
import org.jetbrains.annotations.NotNull;

/**
 * Shows a combo box whose drop-down list is exactly as wide as the combo box.
 *
 * @param <T> the item type
 */
public final class FittedComboBox<T> extends ComboBox<T> {
    /**
     * Creates an empty {@link FittedComboBox} instance.
     *
     * @param width the preferred width
     */
    public FittedComboBox(@NotNull ControlWidth width) {
        this.setPrefWidth(width.getWidth());
        this.addEventHandler(ComboBoxBase.ON_SHOWING, event -> this.fitList());
    }

    private void fitList() {
        if (this.getSkin() instanceof ComboBoxListViewSkin<?> skin && skin.getPopupContent() instanceof Region list) {
            list.setMinWidth(this.getWidth());
            list.setPrefWidth(this.getWidth());
            list.setMaxWidth(this.getWidth());
        }
    }
}
