package org.fogofwarlabs.sc4j.engine.client.camera;

import org.fogofwarlabs.sc4j.engine.client.camera.scripted.LinearScrollStepTable;
import org.fogofwarlabs.sc4j.engine.client.camera.scripted.SteppedScrollRate;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommandRegistry;
import org.fogofwarlabs.sc4j.engine.client.projection.SquareProjection;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests that the camera slash commands change the camera, its scroll and the speeds of a continuous rate only, and that the camera moves through
 * its control.
 */
final class CameraCommandsTest {
    private static final int MAP_SIZE = 2000;
    private static final int SCREEN_WIDTH = 800;
    private static final int SCREEN_HEIGHT = 600;
    private static final float DELTA = 0.001f;
    private static final int PAGE_LINES = 100;
    private static final float KEY_SCROLL_SPEED = 1500;
    private static final int STEP_ROWS = 5;
    private static final int BOTTOM_INSET = 200;

    @Test
    void register_should_add_camera_commands_that_change_the_camera() {
        Camera camera = new Camera(new SquareProjection(), MAP_SIZE, MAP_SIZE);
        ContinuousScrollRate rate = new ContinuousScrollRate();
        CameraScroll scroll = new CameraScroll(CameraScroll.DEFAULT_EDGE_WIDTH, rate);
        ConsoleCommandRegistry registry = new ConsoleCommandRegistry(PAGE_LINES);

        camera.setScreenSize(SCREEN_WIDTH, SCREEN_HEIGHT);
        new CameraCommands(camera, camera, scroll).register(registry);

        Assertions.assertEquals("Zoom 150%, limits 50% to 200%.", registry.run("/zoom 150"));
        Assertions.assertEquals("Zoom 100%, limits 50% to 200%.", registry.run("/zoom reset"));
        Assertions.assertEquals("Zoom 100%, limits 80% to 120%.", registry.run("/zoom limits 80 120"));
        Assertions.assertEquals("Zoom 120%, limits 80% to 120%.", registry.run("/zoom 400"));
        Assertions.assertEquals("Not a zoom percent: x.", registry.run("/zoom x"));
        Assertions.assertTrue(registry.run("/camera 1000 1000").startsWith("Camera at "));
        Assertions.assertEquals(1000, camera.getX() + camera.getViewWidth() / 2, DELTA);
        Assertions.assertEquals("Edge scrolling off, 900 px/s within 4 px of an edge.", registry.run("/edgescroll off"));
        Assertions.assertFalse(scroll.isEdgeScrolling());
        Assertions.assertEquals("Edge scrolling off, 600 px/s within 4 px of an edge.", registry.run("/edgescroll 600"));
        Assertions.assertEquals("Key scrolling on, 900 px/s.", registry.run("/keyscroll"));
        Assertions.assertEquals("Key scrolling on, 1500 px/s.", registry.run("/keyscroll 1500"));
        Assertions.assertEquals("Key scrolling off, 1500 px/s.", registry.run("/keyscroll off"));
        Assertions.assertFalse(scroll.isKeyScrolling());
        Assertions.assertEquals(KEY_SCROLL_SPEED, rate.getKeySpeed(), DELTA);
        Assertions.assertEquals("Not a key scroll speed: fast.", registry.run("/keyscroll fast"));

        List<String> help = registry.getCommandHelpLines("zoom");

        Assertions.assertTrue(help.stream().anyMatch(line -> line.contains("limits <minimum> <maximum>")), String.join("\n", help));
        Assertions.assertTrue(registry.getHelpLines().stream().anyMatch(line -> line.startsWith("/edgescroll")));
    }

    @Test
    void scroll_speed_commands_keep_the_speed_of_a_stepped_rate() {
        Camera camera = new Camera(new SquareProjection(), MAP_SIZE, MAP_SIZE);
        SteppedScrollRate rate = new SteppedScrollRate(new LinearScrollStepTable(STEP_ROWS, STEP_ROWS));
        CameraScroll scroll = new CameraScroll(CameraScroll.DEFAULT_EDGE_WIDTH, rate);
        ConsoleCommandRegistry registry = new ConsoleCommandRegistry(PAGE_LINES);

        new CameraCommands(camera, camera, scroll).register(registry);

        Assertions.assertEquals("Key scrolling on.", registry.run("/keyscroll"));
        Assertions.assertEquals("The game sets the scroll speed.", registry.run("/keyscroll 1500"));
        Assertions.assertEquals("Edge scrolling off within 4 px of an edge.", registry.run("/edgescroll off"));
        Assertions.assertEquals("The game sets the scroll speed.", registry.run("/edgescroll 600"));
    }

    @Test
    void camera_command_moves_through_the_jump_camera() {
        Camera camera = new Camera(new SquareProjection(), MAP_SIZE, MAP_SIZE);
        CameraScroll scroll = new CameraScroll(CameraScroll.DEFAULT_EDGE_WIDTH, new ContinuousScrollRate());
        WholePixelCameraFixture jumpCamera = new WholePixelCameraFixture(0, 0, MAP_SIZE, MAP_SIZE, SCREEN_WIDTH, SCREEN_HEIGHT);
        ConsoleCommandRegistry registry = new ConsoleCommandRegistry(PAGE_LINES);

        camera.setScreenSize(SCREEN_WIDTH, SCREEN_HEIGHT);
        new CameraCommands(camera, jumpCamera, scroll).register(registry);

        Assertions.assertEquals("Camera at 0,0, showing 800x600 of 2000x2000 at 100%.", registry.run("/camera 1000 900"));
        Assertions.assertEquals(1000 - SCREEN_WIDTH / 2, jumpCamera.getX(), DELTA);
        Assertions.assertEquals(900 - SCREEN_HEIGHT / 2, jumpCamera.getY(), DELTA);
    }

    @Test
    void camera_command_centers_in_the_part_that_no_inset_covers() {
        Camera camera = new Camera(new SquareProjection(), MAP_SIZE, MAP_SIZE);
        CameraScroll scroll = new CameraScroll(CameraScroll.DEFAULT_EDGE_WIDTH, new ContinuousScrollRate());
        ConsoleCommandRegistry registry = new ConsoleCommandRegistry(PAGE_LINES);

        camera.setScreenSize(SCREEN_WIDTH, SCREEN_HEIGHT);
        camera.setViewInsets(0, 0, 0, BOTTOM_INSET);
        new CameraCommands(camera, camera, scroll).register(registry);
        registry.run("/camera 1000 900");

        Assertions.assertEquals(1000, camera.getShownX() + camera.getShownWidth() / 2, DELTA);
        Assertions.assertEquals(900, camera.getShownY() + camera.getShownHeight() / 2, DELTA);
        Assertions.assertEquals(900 - (SCREEN_HEIGHT - BOTTOM_INSET) / 2f, camera.getY(), DELTA);
    }
}