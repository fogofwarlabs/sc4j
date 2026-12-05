package org.fogofwarlabs.sc4j.launcher.ui;

import javafx.beans.binding.Bindings;
import javafx.beans.binding.BooleanBinding;
import javafx.scene.layout.VBox;

/**
 * Holds content that a screen replaces; the slot takes no room in its parent's layout, spacing included, while it is empty.
 */
public final class Slot extends VBox {
    /**
     * Creates an empty {@link Slot} instance.
     */
    public Slot() {
        BooleanBinding filled = Bindings.isNotEmpty(this.getChildren());

        this.visibleProperty().bind(filled);
        this.managedProperty().bind(filled);
    }
}
