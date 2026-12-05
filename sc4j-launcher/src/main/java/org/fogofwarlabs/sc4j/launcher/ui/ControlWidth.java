package org.fogofwarlabs.sc4j.launcher.ui;

import javafx.scene.layout.Region;
import org.jetbrains.annotations.NotNull;

/**
 * Lists the widths of input controls in forms and dialogs ({@link #applyTo}, {@link FittedComboBox}).
 */
public enum ControlWidth {
    /**
     * 120 pixels, such as a number or a port.
     */
    S(120),
    /**
     * 240 pixels, such as a choice.
     */
    M(240),
    /**
     * 360 pixels, such as a text, a path or a repository.
     */
    L(360);

    private final double width;

    /**
     * Creates a {@link ControlWidth} instance.
     *
     * @param width the width in pixels
     */
    ControlWidth(double width) {
        this.width = width;
    }

    /**
     * @return the width in pixels
     */
    public double getWidth() {
        return this.width;
    }


    /**
     * Gives an input control this width.
     *
     * @param control the control, such as a text field or a spinner
     */
    public void applyTo(@NotNull Region control) {
        control.setPrefWidth(this.width);
        control.setMaxWidth(this.width);
    }
}
