package org.fogofwarlabs.sc4j.launcher.ui;

import javafx.beans.InvalidationListener;
import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Labeled;
import javafx.scene.layout.Region;
import javafx.scene.text.Text;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Shows the dot of a dot badge ({@link #attach}) as the graphic of a labeled control. The graphic has no size and lies over the control's
 * text; the dot sits over the top right corner of the text.
 */
final class DotBadge extends Region {
    private static final @NotNull String DOT_STYLE_CLASS = "dot-badge";

    /**
     * Puts a dot badge on a navigation entry or a button: a small dot in the danger colour over the top right corner of its text. The dot is
     * hidden until {@link #setShown} shows it and takes no room.
     *
     * @param labeled the navigation entry or button, which has no graphic of its own
     */
    static void attach(@NotNull Labeled labeled) {
        labeled.setGraphic(new DotBadge(labeled));
        labeled.setContentDisplay(ContentDisplay.CENTER);
    }

    /**
     * Shows or hides the dot badge of a navigation entry or a button ({@link #attach}).
     *
     * @param labeled the navigation entry or button
     * @param shown   whether the dot is shown
     */
    static void setShown(@NotNull Labeled labeled, boolean shown) {
        if (labeled.getGraphic() instanceof DotBadge badge) {
            badge.setDotShown(shown);
        }
    }


    private final @NotNull Region dot;

    /**
     * Creates a {@link DotBadge} instance for the graphic of a labeled control shown over its text ({@link ContentDisplay#CENTER}).
     *
     * @param labeled the labeled control, whose text the dot follows
     */
    DotBadge(@NotNull Labeled labeled) {
        InvalidationListener relayout = observable -> this.requestLayout();

        this.dot = new Region();

        this.dot.getStyleClass().add(DOT_STYLE_CLASS);
        this.dot.setVisible(false);
        this.getChildren().add(this.dot);
        this.setMouseTransparent(true);

        labeled.textProperty().addListener(relayout);
        labeled.fontProperty().addListener(relayout);
        labeled.widthProperty().addListener(relayout);
        labeled.heightProperty().addListener(relayout);
    }

    /**
     * Shows or hides the dot.
     *
     * @param shown whether the dot is shown
     */
    void setDotShown(boolean shown) {
        this.dot.setVisible(shown);
    }

    /**
     * Computes the minimum width of this region. Returns {@code 0}: the badge takes no room.
     *
     * @param height the height that should be used if the minimum width depends on it
     * @return the computed minimum width of this region
     */
    @Override
    protected double computeMinWidth(double height) {
        return 0;
    }

    /**
     * Computes the minimum height of this region. Returns {@code 0}: the badge takes no room.
     *
     * @param width the width that should be used if the minimum height depends on it
     * @return the computed minimum height of this region
     */
    @Override
    protected double computeMinHeight(double width) {
        return 0;
    }

    /**
     * Computes the preferred width of this region. Returns {@code 0}: the badge takes no room.
     *
     * @param height the height that should be used if the preferred width depends on it
     * @return the computed preferred width of this region
     */
    @Override
    protected double computePrefWidth(double height) {
        return 0;
    }

    /**
     * Computes the preferred height of this region. Returns {@code 0}: the badge takes no room.
     *
     * @param width the width that should be used if the preferred height depends on it
     * @return the computed preferred height of this region
     */
    @Override
    protected double computePrefHeight(double width) {
        return 0;
    }

    /**
     * Computes the maximum width of this region. Returns {@code 0}: the badge takes no room.
     *
     * @param height the height that should be used if the maximum width depends on it
     * @return the computed maximum width of this region
     */
    @Override
    protected double computeMaxWidth(double height) {
        return 0;
    }

    /**
     * Computes the maximum height of this region. Returns {@code 0}: the badge takes no room.
     *
     * @param width the width that should be used if the maximum height depends on it
     * @return the computed maximum height of this region
     */
    @Override
    protected double computeMaxHeight(double width) {
        return 0;
    }

    /**
     * Puts the dot's bottom left corner on the top right corner of the control's text; the stylesheet's translation of the dot moves it
     * from there.
     */
    @Override
    protected void layoutChildren() {
        double width = Math.clamp(this.dot.prefWidth(-1), this.dot.minWidth(-1), this.dot.maxWidth(-1));
        double height = Math.clamp(this.dot.prefHeight(-1), this.dot.minHeight(-1), this.dot.maxHeight(-1));
        Text text = this.findText();
        double x = 0;
        double y = -height;

        if (text != null) {
            Bounds bounds = text.getBoundsInParent();

            x = bounds.getMaxX() - this.getLayoutX();
            y = bounds.getMinY() - this.getLayoutY() - height;
        }

        this.dot.resizeRelocate(this.snapPositionX(x), this.snapPositionY(y), width, height);
    }

    private @Nullable Text findText() {
        Parent parent = this.getParent();

        if (parent == null) {
            return null;
        }

        for (Node node : parent.getChildrenUnmodifiable()) {
            if (node instanceof Text text) {
                return text;
            }
        }

        return null;
    }
}
