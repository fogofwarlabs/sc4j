package org.fogofwarlabs.sc4j.manifest.settings;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the typed engine settings: their saved names and the labels a form shows.
 */
final class EngineSettingsTest {
    private static <T> @NotNull SettingDefinition<T> requireDefinition(@NotNull SettingKey<T> key) {
        SettingDefinition<T> definition = EngineSettings.SCHEMA.findDefinition(key);

        Assertions.assertNotNull(definition, key.getName());

        return definition;
    }

    @Test
    void the_vertical_sync_and_the_window_mode_are_saved_by_their_lower_case_names() {
        SettingDefinition<VsyncMode> vsync = requireDefinition(EngineSettings.VSYNC);
        SettingDefinition<DisplayMode> windowMode = requireDefinition(EngineSettings.WINDOW_MODE);

        Assertions.assertEquals(VsyncMode.OFF, vsync.findDefaultValue());
        Assertions.assertEquals(VsyncMode.ADAPTIVE, vsync.convert("adaptive"));
        Assertions.assertNull(vsync.convert("ADAPTIVE"));
        Assertions.assertEquals(DisplayMode.WINDOWED, windowMode.findDefaultValue());
        Assertions.assertEquals("borderless", windowMode.toJson(DisplayMode.BORDERLESS));
        Assertions.assertEquals(EngineSettings.WINDOW_MODE_OPTIONS, ((EnumSetting<DisplayMode>) windowMode).getOptions());
    }

    @Test
    void the_options_and_special_values_have_labels() {
        EnumSetting<DisplayMode> windowMode = (EnumSetting<DisplayMode>) requireDefinition(EngineSettings.WINDOW_MODE);
        IntegerSetting frameLimit = (IntegerSetting) requireDefinition(EngineSettings.GAME_FRAME_LIMIT);

        Assertions.assertEquals("Borderless", windowMode.getOptionLabel(DisplayMode.BORDERLESS).get("en"));
        Assertions.assertEquals("None", frameLimit.getValueLabels().get(0).get("en"));
        Assertions.assertNull(frameLimit.findValueLabel(60));
    }
}
