package org.fogofwarlabs.sc4j.engine.client.camera;

import org.fogofwarlabs.sc4j.engine.client.camera.scripted.LinearScrollStepTable;
import org.fogofwarlabs.sc4j.engine.client.camera.scripted.SteppedScrollRate;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.KeyModifier;
import org.fogofwarlabs.sc4j.engine.client.projection.SquareProjection;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the engine camera driver: the default bindings scroll by the arrow keys with any modifier while they are held, a continuous rate scrolls
 * at the frame's update by the time, a game rebinds the scroll keys, and a stepped rate scrolls one table step per interface tick whatever the
 * time.
 */
final class StandardCameraDriverTest {
    private static final int MAP_SIZE = 4000;
    private static final int SCREEN_WIDTH = 800;
    private static final int SCREEN_HEIGHT = 600;
    private static final long MILLISECONDS = 100;
    private static final float MILLISECONDS_PER_SECOND = 1000;
    private static final float CONTINUOUS_DISTANCE = ContinuousScrollRate.DEFAULT_KEY_SPEED * MILLISECONDS / MILLISECONDS_PER_SECOND;
    private static final int STEP_UNIT = 5;
    private static final float DELTA = 0.001f;
    /**
     * The pointer column of an update without pointer: no edge scroll.
     */
    private static final float NO_POINTER = -1;

    private static @NotNull StandardCameraDriver createDriver() {
        Camera camera = new Camera(new SquareProjection(), MAP_SIZE, MAP_SIZE);

        camera.setScreenSize(SCREEN_WIDTH, SCREEN_HEIGHT);

        return new StandardCameraDriver(camera, new ContinuousScrollRate(), StandardCameraDriver.createDefaultBindings());
    }

    private static boolean press(@NotNull StandardCameraDriver driver, @NotNull Key key, int modifiers) {
        return driver.handleKey(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, key, modifiers));
    }

    private static boolean release(@NotNull StandardCameraDriver driver, @NotNull Key key) {
        return driver.handleKey(InputEvent.createKey(InputEvent.Type.KEY_RELEASED, key, 0));
    }

    private static void update(@NotNull StandardCameraDriver driver, long milliseconds) {
        driver.update(milliseconds, NO_POINTER, NO_POINTER, false);
    }

    private static void updateTick(@NotNull StandardCameraDriver driver) {
        driver.updateTick(NO_POINTER, NO_POINTER, false);
    }

    @Test
    void default_bindings_scroll_by_the_held_arrow_keys() {
        StandardCameraDriver driver = createDriver();
        Camera camera = driver.getCamera();

        Assertions.assertTrue(press(driver, Key.RIGHT, KeyModifier.SHIFT.getMask()), "an arrow key scrolls with any modifier");
        Assertions.assertTrue(press(driver, Key.DOWN, 0));

        updateTick(driver);

        Assertions.assertEquals(0, camera.getX(), DELTA, "a continuous rate does not scroll at an interface tick");

        update(driver, MILLISECONDS);

        Assertions.assertEquals(CONTINUOUS_DISTANCE, camera.getX(), DELTA);
        Assertions.assertEquals(CONTINUOUS_DISTANCE, camera.getY(), DELTA);
        Assertions.assertTrue(release(driver, Key.RIGHT));
        Assertions.assertTrue(release(driver, Key.DOWN));
        Assertions.assertFalse(release(driver, Key.LEFT), "a key that holds nothing");
        Assertions.assertFalse(press(driver, Key.A, 0), "an unbound key");

        update(driver, MILLISECONDS);

        Assertions.assertEquals(CONTINUOUS_DISTANCE, camera.getX(), DELTA, "released keys scroll no more");
    }

    @Test
    void a_game_rebinds_the_scroll_keys_and_drives_the_camera_at_a_stepped_rate() {
        StandardCameraDriver driver = createDriver();
        Camera camera = driver.getCamera();

        driver.getBindings().unbind(Key.RIGHT, 0);
        driver.getBindings().bind(Key.D, 0, ScrollDirection.RIGHT, true);
        driver.setScrollRate(new SteppedScrollRate(new LinearScrollStepTable(1, 2, STEP_UNIT)));

        Assertions.assertFalse(press(driver, Key.RIGHT, 0), "the unbound arrow key");
        Assertions.assertTrue(press(driver, Key.D, 0));
        Assertions.assertSame(driver.getScrollRate(), driver.getScroll().getRate());

        update(driver, MILLISECONDS);

        Assertions.assertEquals(0, camera.getX(), DELTA, "a stepped rate does not scroll at a frame");

        updateTick(driver);
        update(driver, MILLISECONDS * 2);
        updateTick(driver);

        Assertions.assertEquals(2 * STEP_UNIT, camera.getX(), DELTA, "one step per interface tick, whatever the time");
    }
}
