package org.fogofwarlabs.sc4j.launcher.ui;

import javafx.beans.binding.Bindings;
import javafx.css.PseudoClass;
import javafx.scene.Scene;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.skin.VirtualFlow;
import javafx.scene.layout.Region;
import org.jetbrains.annotations.NotNull;

/**
 * Creates the list views of the launcher theme and shapes their cells: plain, sunken and log lists, scrolling to the last item, the first
 * row's pseudo-class and cell graphics that span the cell.
 */
public final class ListViewUtils {
    private static final @NotNull String COMPACT_LIST_STYLE_CLASS = "compact";
    private static final @NotNull String SUNKEN_LIST_STYLE_CLASS = "sunken";
    private static final @NotNull String LOG_LIST_STYLE_CLASS = "log-list";

    private static final @NotNull String VIRTUAL_FLOW_SELECTOR = ".virtual-flow";
    private static final @NotNull PseudoClass FIRST_ROW = PseudoClass.getPseudoClass("first-row");

    /**
     * Creates a list view whose items have the given size.
     *
     * @param size the size of the items
     * @param <T>  the item type
     * @return the created list view
     */
    public static <T> @NotNull ListView<T> createListView(@NotNull ListItemSize size) {
        ListView<T> list = new ListView<>();

        if (size == ListItemSize.COMPACT) {
            list.getStyleClass().add(COMPACT_LIST_STYLE_CLASS);
        }

        return list;
    }

    /**
     * Creates a list view in a sunken frame, for a list inside a panel body.
     *
     * @param size the size of the items
     * @param <T>  the item type
     * @return the created list view
     */
    public static <T> @NotNull ListView<T> createSunkenListView(@NotNull ListItemSize size) {
        ListView<T> list = createListView(size);

        list.getStyleClass().add(SUNKEN_LIST_STYLE_CLASS);

        return list;
    }

    /**
     * Creates a list view of log lines that run edge to edge in a flush panel body ({@link PanelUtils#createFlushPanelBody}): the lines sit
     * close together and are not selected, the first line ({@link #markFirstRow}) starts below the header by the room left of the lines, and
     * the room below the last line is the same.
     *
     * @param <T> the item type
     * @return the created list view
     */
    public static <T> @NotNull ListView<T> createLogListView() {
        ListView<T> list = new ListView<>();

        list.getStyleClass().add(LOG_LIST_STYLE_CLASS);

        return list;
    }

    /**
     * Scrolls a list view to its end, now and once more after the scene's next layout pass, in which the items' heights may change (for
     * example when the scroll bar appears and narrows them).
     *
     * @param list the list view
     */
    public static void scrollToLast(@NotNull ListView<?> list) {
        Scene scene = list.getScene();

        if (list.getItems().isEmpty()) {
            return;
        }

        scrollToEnd(list);

        if (scene == null) {
            return;
        }

        Runnable[] again = new Runnable[1];

        again[0] = () -> {
            scene.removePostLayoutPulseListener(again[0]);
            scrollToEnd(list);
        };
        scene.addPostLayoutPulseListener(again[0]);
    }

    private static void scrollToEnd(@NotNull ListView<?> list) {
        list.scrollTo(list.getItems().size() - 1);

        // The list's flow estimates the positions of items it has not measured; scrolling by the rest of its length ends at its last pixel.
        if (list.lookup(VIRTUAL_FLOW_SELECTOR) instanceof VirtualFlow<?> flow) {
            flow.scrollPixels(Double.MAX_VALUE);
        }
    }

    /**
     * Gives a list cell the pseudo-class {@code first-row} while it shows the list's first item.
     *
     * @param cell the list cell
     */
    public static void markFirstRow(@NotNull ListCell<?> cell) {
        cell.indexProperty().addListener((observable, previous, index) -> cell.pseudoClassStateChanged(FIRST_ROW, index.intValue() == 0));
    }

    /**
     * Sets a rich cell graphic that spans the cell width (inside its border and padding), so trailing badges align.
     *
     * @param cell    the list cell
     * @param graphic the graphic
     */
    public static void setCellGraphic(@NotNull ListCell<?> cell, @NotNull Region graphic) {
        graphic.prefWidthProperty().bind(Bindings.createDoubleBinding(
                () -> cell.getWidth() - cell.getInsets().getLeft() - cell.getInsets().getRight(),
                cell.widthProperty(), cell.insetsProperty()
        ));
        graphic.setMinWidth(0);
        cell.setText(null);
        cell.setGraphic(graphic);
    }


    private ListViewUtils() {
    }
}
