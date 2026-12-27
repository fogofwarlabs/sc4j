package org.fogofwarlabs.sc4j.engine.client.hud;

import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Locale;

/**
 * Tests that the engine HUD layout covers the top bar and the console only for the parts a HUD has and places the selection and queue region.
 */
final class StandardHudLayoutTest {
    private static final int WIDTH = 800;
    private static final int HEIGHT = 600;
    private static final float LEFT = 10;
    private static final float TOP = 20;
    private static final float ROOM = 300;
    private static final float ROOM_HEIGHT = 100;
    private static final float GAP = 6;

    @Test
    void lay_out_should_cover_nothing_for_a_hud_without_parts() {
        HudLayer hud = new HudLayer(Theme.EMPTY, new HudTexts(Locale.ENGLISH));

        hud.layOut(WIDTH, HEIGHT);

        Assertions.assertEquals(0, hud.getViewInsetTop(), "no resource display covers no top bar");
        Assertions.assertEquals(0, hud.getViewInsetBottom(), "no console part covers no console");
        Assertions.assertEquals(0, hud.getViewInsetLeft());
        Assertions.assertEquals(0, hud.getViewInsetRight());
    }

    @Test
    void lay_out_should_cover_the_console_for_a_console_part_alone() {
        HudLayer hud = new HudLayer(Theme.EMPTY, new HudTexts(Locale.ENGLISH));
        ConsolePlate plate = new ConsolePlate();

        hud.setConsolePlate(plate);
        hud.layOut(WIDTH, HEIGHT);

        Assertions.assertEquals(0, hud.getViewInsetTop(), "no resource display covers no top bar");
        Assertions.assertEquals(StandardHudLayout.getConsoleHeight(HEIGHT), hud.getViewInsetBottom());
        Assertions.assertEquals(HEIGHT - StandardHudLayout.getConsoleHeight(HEIGHT), plate.getWidget().getY());
        Assertions.assertEquals(WIDTH, plate.getWidget().getWidth());
    }

    @Test
    void place_selection_should_hide_the_queue_region_without_its_part() {
        HudLayer hud = new HudLayer(Theme.EMPTY, new HudTexts(Locale.ENGLISH));
        Widget region = hud.getQueueRegion();

        StandardHudLayout.placeSelection(hud, LEFT, TOP, ROOM, ROOM_HEIGHT, GAP);

        Assertions.assertFalse(region.isVisible());
        Assertions.assertEquals(LEFT + ROOM, region.getX(), "the hidden region stands at the right edge of the rectangle");
        Assertions.assertEquals(0, region.getWidth());
        Assertions.assertEquals(ROOM_HEIGHT, region.getHeight());
    }
}
