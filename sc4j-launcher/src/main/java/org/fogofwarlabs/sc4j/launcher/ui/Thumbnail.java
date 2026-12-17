package org.fogofwarlabs.sc4j.launcher.ui;

import javafx.beans.binding.Bindings;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.StackPane;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Shows an image in the thin thumbnail frame, or the frame with a question mark when there is no image.
 * <p>
 * The frame always has its given size, with or without an image: the image is scaled to fit inside the frame's border, keeping its aspect
 * ratio, and centered.
 */
public final class Thumbnail extends StackPane {
    private static final @NotNull String THUMBNAIL_STYLE_CLASS = "thumbnail";
    private static final @NotNull String PLACEHOLDER_TEXT = "?";

    /**
     * Creates a {@link Thumbnail} instance.
     *
     * @param image  the image, or {@code null} for the placeholder
     * @param width  the width of the frame in pixels
     * @param height the height of the frame in pixels
     */
    public Thumbnail(@Nullable Image image, double width, double height) {
        if (image != null && !image.isError()) {
            ImageView view = new ImageView(image);

            view.fitWidthProperty().bind(Bindings.createDoubleBinding(
                    () -> Math.max(0, width - this.getInsets().getLeft() - this.getInsets().getRight()),
                    this.insetsProperty()
            ));
            view.fitHeightProperty().bind(Bindings.createDoubleBinding(
                    () -> Math.max(0, height - this.getInsets().getTop() - this.getInsets().getBottom()),
                    this.insetsProperty()
            ));
            view.setPreserveRatio(true);
            view.setSmooth(true);
            this.getChildren().add(view);
        } else {
            this.getChildren().add(LabelUtils.createLabel(PLACEHOLDER_TEXT, "text-title", "text-muted"));
        }

        this.getStyleClass().add(THUMBNAIL_STYLE_CLASS);
        this.setMinSize(width, height);
        this.setPrefSize(width, height);
        this.setMaxSize(width, height);
    }
}
