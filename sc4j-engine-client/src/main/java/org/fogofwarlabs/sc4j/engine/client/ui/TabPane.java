package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.engine.client.ui.theme.StyleKey;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Shows one of several pages under a {@link TabBar} of their titles: the bar lies across the pane's top, {@link #BAR_HEIGHT} high, and the page
 * of the selected tab fills the rest; the other pages are hidden. Selecting a tab, by the user or through {@link #setSelection}, shows its page,
 * and the bar reports user changes of the selection ({@link #getTabBar}).
 * <p>
 * The pane itself draws nothing.
 */
public class TabPane extends Container {
    /**
     * The height of a pane's tab bar.
     */
    public static final @NotNull StyleKey<Float> BAR_HEIGHT = StyleKey.of("tab-pane-bar-height", 24f);

    /**
     * The pane's tab bar: every change of its selection shows the selected page.
     */
    private final class PaneTabBar extends TabBar {
        @Override
        protected void onSelectionChanged() {
            TabPane.this.showSelectedPage();
        }
    }


    private final @NotNull PaneTabBar tabBar;
    private final @NotNull List<@NotNull Widget> pages;

    /**
     * Creates a {@link TabPane} instance without tabs.
     */
    @SuppressWarnings("this-escape")
    public TabPane() {
        this.tabBar = new PaneTabBar();
        this.pages  = new ArrayList<>();

        this.add(this.tabBar);
        this.arrangePages();
    }

    /**
     * @return the bar of the tab titles, which reports user changes of the selection
     */
    public final @NotNull TabBar getTabBar() {
        return this.tabBar;
    }

    /**
     * @return the pages in the order of their tabs, unmodifiable
     */
    public final @NotNull List<@NotNull Widget> getPages() {
        return List.copyOf(this.pages);
    }

    /**
     * @return the index of the selected tab, or {@link TabBar#NO_SELECTION}
     */
    public final int getSelection() {
        return this.tabBar.getSelection();
    }

    /**
     * Selects a tab and shows its page.
     *
     * @param selection the tab index, or {@link TabBar#NO_SELECTION}; an index that is not a tab's hides every page
     */
    public final void setSelection(int selection) {
        this.tabBar.setSelection(selection);
    }


    /**
     * Adds a tab after the others; the first tab added is selected.
     *
     * @param title the tab's title
     * @param page  the page the tab shows, in no container
     * @throws IllegalArgumentException if the page is in a container already or is a layer
     */
    public final void addTab(@NotNull String title, @NotNull Widget page) {
        int selection = this.tabBar.getSelection();
        List<String> titles = new ArrayList<>(this.tabBar.getTabs());

        this.add(page);
        this.pages.add(page);

        titles.add(title);
        this.tabBar.setTabs(titles);
        this.tabBar.setSelection(selection == TabBar.NO_SELECTION ? 0 : selection);

        this.arrangePages();
        this.showSelectedPage();
    }

    /**
     * Called after the bounds changed: lays out the bar and the pages.
     */
    @Override
    protected void onBoundsChanged() {
        this.arrangePages();
    }

    /**
     * Called after the widget joined a layer, by being added with its tree or through {@link UiLayer#replaceWidget}. A parent hears it before
     * its children.
     * <p>
     * Lays out the bar and the pages in the layer's theme.
     *
     * @param layer the layer the widget joined
     */
    @Override
    protected void onAttached(@NotNull UiLayer layer) {
        this.arrangePages();
    }

    private void showSelectedPage() {
        int selection = this.tabBar.getSelection();

        for (int index = 0; index < this.pages.size(); index++) {
            this.pages.get(index).setVisible(index == selection);
        }
    }

    private void arrangePages() {
        float width = this.getWidth();
        float height = this.getHeight();
        float barHeight = Math.min(this.getTheme().getSize(BAR_HEIGHT), height);

        this.tabBar.setBounds(0, 0, width, barHeight);

        for (Widget page : this.pages) {
            page.setBounds(0, barHeight, width, height - barHeight);
        }
    }
}
