package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests that a tab pane lays its tab bar across the top and its pages below it, and shows only the page of the selected tab, whether the user
 * or the owner selects it.
 */
final class TabPaneTest {
    private static final float WIDTH = 100;
    private static final float HEIGHT = 80;
    private static final float BAR_HEIGHT = 20;

    @Test
    void the_pane_shows_the_page_of_the_selected_tab_only() {
        UiLayer layer = new UiLayer("tabs", new Theme.Builder().set(TabPane.BAR_HEIGHT, BAR_HEIGHT).build(), false);
        TabPane pane = new TabPane();
        Panel sound = new Panel();
        Panel display = new Panel();

        layer.setBounds(0, 0, WIDTH, HEIGHT);
        pane.setBounds(0, 0, WIDTH, HEIGHT);
        layer.add(pane);
        pane.addTab("Sound", sound);
        pane.addTab("Display", display);

        Assertions.assertEquals(List.of("Sound", "Display"), pane.getTabBar().getTabs());
        Assertions.assertEquals(List.of(sound, display), pane.getPages());
        Assertions.assertEquals(0, pane.getSelection());
        Assertions.assertEquals(BAR_HEIGHT, pane.getTabBar().getHeight());
        Assertions.assertEquals(BAR_HEIGHT, display.getY());
        Assertions.assertEquals(HEIGHT - BAR_HEIGHT, display.getHeight());
        Assertions.assertTrue(sound.isVisible());
        Assertions.assertFalse(display.isVisible());

        layer.pressAt(75, 5);
        layer.release(75, 5);

        Assertions.assertEquals(1, pane.getSelection());
        Assertions.assertFalse(sound.isVisible());
        Assertions.assertTrue(display.isVisible());

        pane.setSelection(0);

        Assertions.assertTrue(sound.isVisible());
        Assertions.assertFalse(display.isVisible());

        pane.setSelection(TabBar.NO_SELECTION);

        Assertions.assertFalse(sound.isVisible());
        Assertions.assertFalse(display.isVisible());
    }
}
