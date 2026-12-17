package org.fogofwarlabs.sc4j.engine.app;

import org.fogofwarlabs.sc4j.engine.client.audio.VolumeSource;
import org.fogofwarlabs.sc4j.manifest.settings.BooleanSetting;
import org.fogofwarlabs.sc4j.manifest.settings.IntegerSetting;
import org.fogofwarlabs.sc4j.manifest.settings.SettingKey;
import org.fogofwarlabs.sc4j.manifest.settings.SettingsSchema;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Tests the volume of settings in a value set: the gain from the volume setting in percent and the on/off switch, the refused keys, and the
 * listeners that hear the changes of the gain.
 */
final class SettingVolumeTest {
    private static final float TOLERANCE = 0.0001f;
    private static final float PERCENT = 100f;

    private static final int DEFAULT_VOLUME = 80;
    private static final int CHANGED_VOLUME = 30;
    private static final int OTHER_VOLUME = 50;
    private static final int LOUDER_THAN_FULL = 150;
    private static final int BELOW_SILENT = -20;
    private static final int SPEED = 4;

    private static final @NotNull SettingKey<Integer> VOLUME = SettingKey.of("musicVolume", Integer.class);
    private static final @NotNull SettingKey<Boolean> ENABLED = SettingKey.of("music", Boolean.class);
    private static final @NotNull SettingKey<Integer> SPEED_KEY = SettingKey.of("speed", Integer.class);

    private static @NotNull LocalizedText label(@NotNull String english) {
        return LocalizedText.of(Map.of("en", english));
    }

    /**
     * Creates the values of a volume setting without bounds, its switch, on by default, and a setting of another kind.
     */
    private static @NotNull SettingValues createValues() throws SettingValuesException {
        return SettingValues.ofDefaults(SettingsSchema.of(List.of(
                new IntegerSetting(VOLUME.getName(), label("Music volume"), null, false, DEFAULT_VOLUME, null, null, null),
                new BooleanSetting(ENABLED.getName(), label("Music"), null, false, true, null),
                new IntegerSetting(SPEED_KEY.getName(), label("Speed"), null, false, null, null, null, null)
        )));
    }

    /**
     * Creates a listener that records the gains it hears in percent, after its name.
     */
    private static @NotNull VolumeSource.Listener createRecorder(@NotNull List<@NotNull String> heard, @NotNull String name) {
        return volume -> heard.add(name + " " + Math.round(volume.getGain() * PERCENT));
    }


    @Test
    void the_gain_is_the_volume_settings_percent_of_full_and_full_without_a_value() throws SettingValuesException {
        SettingValues values = createValues();
        SettingVolume volume = new SettingVolume(values, VOLUME);

        Assertions.assertSame(values, volume.getValues());
        Assertions.assertSame(VOLUME, volume.getVolumeKey());
        Assertions.assertNull(volume.findEnabledKey());
        Assertions.assertEquals(VOLUME.getName(), volume.toString(), "the diagnostics name the setting");
        Assertions.assertEquals(DEFAULT_VOLUME / PERCENT, volume.getGain(), TOLERANCE);

        values.set(VOLUME, CHANGED_VOLUME);

        Assertions.assertEquals(CHANGED_VOLUME / PERCENT, volume.getGain(), TOLERANCE);

        values.set(VOLUME, null);

        Assertions.assertEquals(1, volume.getGain(), TOLERANCE, "full while the setting has no value");

        values.set(VOLUME, LOUDER_THAN_FULL);

        Assertions.assertEquals(1, volume.getGain(), TOLERANCE, "at most full");

        values.set(VOLUME, BELOW_SILENT);

        Assertions.assertEquals(0, volume.getGain(), TOLERANCE, "at least silent");
    }

    @Test
    void the_switch_silences_the_volume_and_the_listeners_hear_only_the_changes_of_the_gain_in_their_order() throws SettingValuesException {
        SettingValues values = createValues();
        SettingVolume volume = new SettingVolume(values, VOLUME, ENABLED);
        List<String> heard = new ArrayList<>();
        VolumeSource.Listener first = createRecorder(heard, "first");
        VolumeSource.Listener second = createRecorder(heard, "second");

        volume.addListener(first);
        volume.addListener(second);

        values.set(ENABLED, false);
        values.set(VOLUME, CHANGED_VOLUME);
        values.set(SPEED_KEY, SPEED);

        Assertions.assertSame(ENABLED, volume.findEnabledKey());
        Assertions.assertEquals(VOLUME.getName() + " (switch " + ENABLED.getName() + ")", volume.toString(), "the diagnostics name both settings");
        Assertions.assertEquals(0, volume.getGain(), TOLERANCE, "silent while the switch is off");
        Assertions.assertEquals(List.of("first 0", "second 0"), heard, "a change that keeps the gain or of another setting reaches no listener");

        values.set(ENABLED, null);

        Assertions.assertEquals(CHANGED_VOLUME / PERCENT, volume.getGain(), TOLERANCE, "a switch without value is on");

        volume.removeListener(first);
        values.set(VOLUME, OTHER_VOLUME);

        volume.removeListener(second);
        values.set(VOLUME, DEFAULT_VOLUME);

        Assertions.assertEquals(List.of("first 0", "second 0", "first 30", "second 30", "second 50"), heard);
        Assertions.assertEquals(DEFAULT_VOLUME / PERCENT, volume.getGain(), TOLERANCE, "the gain reads the values without listeners too");
    }

    @Test
    void a_volume_of_a_setting_the_values_do_not_hold_is_refused() throws SettingValuesException {
        SettingValues values = createValues();
        SettingKey<Boolean> volumeAsSwitch = SettingKey.of(VOLUME.getName(), Boolean.class);

        Assertions.assertThrows(IllegalArgumentException.class, () -> new SettingVolume(values, SettingKey.of("missing", Integer.class)));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new SettingVolume(values, VOLUME, SettingKey.of("missing", Boolean.class)));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new SettingVolume(values, VOLUME, volumeAsSwitch), "a setting of another type");
    }
}
