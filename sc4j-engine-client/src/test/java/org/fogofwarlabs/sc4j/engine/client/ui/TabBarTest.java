package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests that a tab bar selects the tab under a press and moves the selection by keys, reports the user's changes, and tells every change of
 * the selection to the bar.
 */
final class TabBarTest {
    private static final int BAR_ID = 1;
    private static final float WIDTH = 90;
    private static final float HEIGHT = 20;

    /**
     * Counts the changes of its selection.
     */
    private static final class CountingTabBar extends TabBar {
        private int selectionChanges;

        @Override
        protected void onSelectionChanged() {
            this.selectionChanges++;
        }
    }

    private static @NotNull UiLayer host(@NotNull TabBar bar, int @NotNull [] changes) {
        UiLayer layer = new UiLayer("tabs", Theme.EMPTY, false);

        layer.setBounds(0, 0, WIDTH, WIDTH);
        bar.setId(BAR_ID);
        bar.setBounds(0, 0, WIDTH, HEIGHT);
        layer.add(bar);
        layer.getController().bind(bar).onChanged(changed -> changes[0]++);

        return layer;
    }

    @Test
    void set_tabs_should_select_the_first_tab_and_set_selection_should_clear_it_for_an_index_of_no_tab() {
        CountingTabBar bar = new CountingTabBar();

        Assertions.assertEquals(TabBar.NO_SELECTION, bar.getSelection());

        bar.setTabs(List.of("Sound", "Game", "Display"));

        Assertions.assertEquals(0, bar.getSelection());
        Assertions.assertEquals(List.of("Sound", "Game", "Display"), bar.getTabs());

        bar.setSelection(2);
        bar.setSelection(5);

        Assertions.assertEquals(TabBar.NO_SELECTION, bar.getSelection());
        Assertions.assertEquals(3, bar.selectionChanges);
    }

    @Test
    void presses_and_keys_select_tabs_and_report_the_changes_of_the_user() {
        CountingTabBar bar = new CountingTabBar();
        int[] changes = new int[1];
        UiLayer layer = host(bar, changes);

        bar.setTabs(List.of("Sound", "Game", "Display"));

        Assertions.assertEquals(30, bar.getTabWidth());

        layer.pressAt(45, 5);

        Assertions.assertNotNull(layer.release(45, 5), "a release on the bar with a selected tab activates it");
        Assertions.assertEquals(1, bar.getSelection());

        layer.setFocused(bar);
        layer.handleKey(UiKey.RIGHT);
        layer.handleKey(UiKey.RIGHT);

        Assertions.assertEquals(2, bar.getSelection());

        layer.handleKey(UiKey.HOME);

        Assertions.assertEquals(0, bar.getSelection());
        Assertions.assertEquals(3, changes[0], "a key that did not move the selection reports nothing");
        Assertions.assertEquals(4, bar.selectionChanges, "the first tab of setTabs and the three user changes");
    }
}
