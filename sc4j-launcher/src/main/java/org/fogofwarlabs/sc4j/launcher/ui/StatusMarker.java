package org.fogofwarlabs.sc4j.launcher.ui;

import javafx.scene.layout.Region;
import org.jetbrains.annotations.NotNull;

/**
 * Shows a diamond status marker, the cell of the logo grid, in the colour of its tone.
 */
public final class StatusMarker extends Region {
    private static final @NotNull String MARKER_STYLE_CLASS = "status-marker";
    private static final @NotNull String MARKER_PREFIX = "status-marker-";

    /**
     * Creates a {@link StatusMarker} instance.
     *
     * @param tone the colour role
     */
    public StatusMarker(@NotNull Tone tone) {
        this.getStyleClass().addAll(MARKER_STYLE_CLASS, MARKER_PREFIX + tone.getSuffix());
    }
}
