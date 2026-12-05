package org.fogofwarlabs.sc4j.launcher.ui;

import javafx.beans.InvalidationListener;
import javafx.scene.control.Label;
import javafx.scene.control.Labeled;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.Region;
import javafx.util.Duration;
import org.jetbrains.annotations.NotNull;

/**
 * Creates the labels of the launcher theme: plain labels, paragraphs and badges. Every label shows its whole text on hover while the text is
 * cut short.
 */
public final class LabelUtils {
    private static final @NotNull String BADGE_STYLE_CLASS = "badge";
    private static final @NotNull String BADGE_PREFIX = "badge-";

    private static final @NotNull Duration FULL_TEXT_DELAY = Duration.millis(400);
    private static final double CUT_TOLERANCE = 0.5;

    /**
     * Creates a label; while its text is cut short, hovering it shows the whole text ({@link #showFullTextWhenCut}).
     *
     * @param text         the text
     * @param styleClasses the style classes to add
     * @return the created label
     */
    public static @NotNull Label createLabel(@NotNull String text, @NotNull String @NotNull ... styleClasses) {
        Label label = new Label(text);

        label.getStyleClass().addAll(styleClasses);
        showFullTextWhenCut(label);

        return label;
    }

    /**
     * Creates a label that wraps its text, for paragraphs.
     *
     * @param text         the text
     * @param styleClasses the style classes to add
     * @return the created label
     */
    public static @NotNull Label createParagraph(@NotNull String text, @NotNull String @NotNull ... styleClasses) {
        Label label = createLabel(text, styleClasses);

        label.setWrapText(true);
        label.setMinHeight(Region.USE_PREF_SIZE);

        return label;
    }

    /**
     * Creates a chamfered badge.
     *
     * @param text the text, shown in capitals by the stylesheet
     * @param tone the colour role
     * @return the created badge
     */
    public static @NotNull Label createBadge(@NotNull String text, @NotNull Tone tone) {
        Label badge = createLabel(text, BADGE_STYLE_CLASS, BADGE_PREFIX + tone.getSuffix());

        badge.setMinWidth(Region.USE_PREF_SIZE);

        return badge;
    }

    /**
     * Gives a labeled control a tooltip with its whole text while the text does not fit on one line and is cut short.
     *
     * @param labeled the labeled control
     */
    public static void showFullTextWhenCut(@NotNull Labeled labeled) {
        Tooltip tooltip = new Tooltip();
        InvalidationListener update = observable -> labeled.setTooltip(isCut(labeled) ? tooltip : null);

        tooltip.textProperty().bind(labeled.textProperty());
        tooltip.setShowDelay(FULL_TEXT_DELAY);

        labeled.widthProperty().addListener(update);
        labeled.textProperty().addListener(update);
        labeled.fontProperty().addListener(update);
    }

    private static boolean isCut(@NotNull Labeled labeled) {
        return !labeled.isWrapText() && labeled.getWidth() > 0 && labeled.getWidth() + CUT_TOLERANCE < labeled.prefWidth(-1);
    }


    private LabelUtils() {
    }
}
