package org.fogofwarlabs.sc4j.launcher.ui;

import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.css.PseudoClass;
import javafx.geometry.Bounds;
import javafx.scene.Scene;
import javafx.scene.control.IndexedCell;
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

    private static final int MAX_SCROLL_PASSES = 8;
    private static final double BOTTOM_TOLERANCE = 1;

    /**
     * Scrolls a list view to its end after each layout pass of its scene until the pass shows the last item in full: a pass can measure the
     * last items again, such as wrapped text, and move the end.
     */
    private static final class EndScroll implements Runnable {
        private final @NotNull ListView<?> list;
        private final @NotNull Scene scene;

        private int passes;

        private EndScroll(@NotNull ListView<?> list, @NotNull Scene scene) {
            this.list  = list;
            this.scene = scene;

            this.passes = 0;
        }

        /**
         * Runs after the next layout pass of the scene.
         */
        private void start() {
            this.scene.addPostLayoutPulseListener(this);
        }

        /**
         * Stops once the last item shows in full, the list left the scene or eight passes scrolled; else scrolls to the end and asks for
         * another pass.
         */
        @Override
        public void run() {
            if (this.list.getScene() != this.scene || showsLastItem(this.list) || this.passes >= MAX_SCROLL_PASSES) {
                this.scene.removePostLayoutPulseListener(this);

                return;
            }

            scrollToEnd(this.list);

            this.passes++;

            Platform.requestNextPulse();
        }
    }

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
     * close together and are not selected, and the room above the first line ({@link #markFirstRow}) and below the last line equals the room
     * left of the lines.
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
     * Scrolls a list view to its end, now and after the scene's next layout passes until a pass shows the last item in full, at most eight
     * passes.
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

        new EndScroll(list, scene).start();
    }

    private static void scrollToEnd(@NotNull ListView<?> list) {
        if (list.getItems().isEmpty()) {
            return;
        }

        list.scrollTo(list.getItems().size() - 1);

        // Scrolls to the flow's last pixel; the flow only estimates the positions of unmeasured items.
        if (list.lookup(VIRTUAL_FLOW_SELECTOR) instanceof VirtualFlow<?> flow) {
            flow.scrollPixels(Double.MAX_VALUE);
        }
    }

    private static boolean showsLastItem(@NotNull ListView<?> list) {
        if (list.getItems().isEmpty()) {
            return true;
        }

        if (!(list.lookup(VIRTUAL_FLOW_SELECTOR) instanceof VirtualFlow<?> flow)) {
            return false;
        }

        IndexedCell<?> cell = flow.getLastVisibleCell();

        if (cell == null || cell.getIndex() != list.getItems().size() - 1) {
            return false;
        }

        Bounds cellBounds = cell.localToScene(cell.getBoundsInLocal());
        Bounds flowBounds = flow.localToScene(flow.getBoundsInLocal());

        return cellBounds.getMaxY() <= flowBounds.getMaxY() + BOTTOM_TOLERANCE;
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
     * Sets a cell graphic that spans the cell width inside its border and padding.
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
