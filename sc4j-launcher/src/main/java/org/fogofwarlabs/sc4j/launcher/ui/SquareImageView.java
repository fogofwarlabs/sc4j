package org.fogofwarlabs.sc4j.launcher.ui;

import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import org.jetbrains.annotations.NotNull;

/**
 * Shows a square image, such as a logo, at a fixed size, smoothly scaled.
 */
public final class SquareImageView extends ImageView {
    /**
     * Creates a {@link SquareImageView} instance.
     *
     * @param image the image
     * @param size  the width and height in pixels
     */
    public SquareImageView(@NotNull Image image, double size) {
        super(image);

        this.setFitWidth(size);
        this.setFitHeight(size);
        this.setPreserveRatio(true);
        this.setSmooth(true);
    }
}
