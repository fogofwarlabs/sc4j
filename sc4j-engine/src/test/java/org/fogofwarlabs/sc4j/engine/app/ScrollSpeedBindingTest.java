package org.fogofwarlabs.sc4j.engine.app;

import org.fogofwarlabs.sc4j.engine.client.camera.ContinuousScrollRate;
import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.manifest.settings.SettingsSchema;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests that a continuous scroll rate follows the scroll speed setting while it is bound and refuses a value set without the setting.
 */
final class ScrollSpeedBindingTest {
    private static final float TOLERANCE = 0.001f;
    private static final float PERCENT = 100f;

    private static final int FAST = 150;
    private static final int SLOW = 50;
    private static final int FASTEST = 200;

    @Test
    void binding_follows_the_scroll_speed_until_closed() throws SettingValuesException {
        SettingValues values = SettingValues.ofDefaults(EngineSettings.SCHEMA);
        ContinuousScrollRate rate = new ContinuousScrollRate();

        values.set(EngineSettings.SCROLL_SPEED, FAST);

        ScrollSpeedBinding binding = new ScrollSpeedBinding(values, EngineSettings.SCROLL_SPEED, rate);

        Assertions.assertEquals(ContinuousScrollRate.DEFAULT_KEY_SPEED * FAST / PERCENT, rate.getKeySpeed(), TOLERANCE);
        Assertions.assertEquals(ContinuousScrollRate.DEFAULT_EDGE_SPEED * FAST / PERCENT, rate.getEdgeSpeed(), TOLERANCE);

        values.set(EngineSettings.SCROLL_SPEED, SLOW);

        Assertions.assertEquals(ContinuousScrollRate.DEFAULT_KEY_SPEED * SLOW / PERCENT, rate.getKeySpeed(), TOLERANCE);
        Assertions.assertEquals(ContinuousScrollRate.DEFAULT_EDGE_SPEED * SLOW / PERCENT, rate.getEdgeSpeed(), TOLERANCE);

        binding.close();
        values.set(EngineSettings.SCROLL_SPEED, FASTEST);

        Assertions.assertEquals(ContinuousScrollRate.DEFAULT_KEY_SPEED * SLOW / PERCENT, rate.getKeySpeed(), TOLERANCE,
                                "A closed binding changed the rate.");
    }

    @Test
    void binding_refuses_a_value_set_without_the_setting() throws SettingValuesException {
        SettingValues values = SettingValues.ofDefaults(SettingsSchema.of(List.of()));

        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> new ScrollSpeedBinding(values, EngineSettings.SCROLL_SPEED, new ContinuousScrollRate()));
    }
}
