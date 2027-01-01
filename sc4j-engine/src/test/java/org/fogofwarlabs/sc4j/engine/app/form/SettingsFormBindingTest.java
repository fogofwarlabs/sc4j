package org.fogofwarlabs.sc4j.engine.app.form;

import org.fogofwarlabs.sc4j.engine.client.ui.Slider;
import org.fogofwarlabs.sc4j.engine.client.ui.UiKey;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.manifest.settings.IntegerSetting;
import org.fogofwarlabs.sc4j.manifest.settings.SettingsSchema;
import org.fogofwarlabs.sc4j.manifest.settings.StringSetting;
import org.fogofwarlabs.sc4j.manifest.settings.form.FormField;
import org.fogofwarlabs.sc4j.manifest.settings.form.SettingsForm;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Tests that a settings form shown in a dialog's own sliders starts at the stop nearest to each value and applies the slider's stop: the
 * slider's own value in its range and steps, or one of the offered values.
 */
final class SettingsFormBindingTest {
    private static final int VOLUME_DEFAULT = 60;
    private static final int SPEED_DEFAULT = 130;

    private static final @NotNull IntegerSetting VOLUME = new IntegerSetting("volume", LocalizedText.of(Map.of("en", "Volume")), null, false,
                                                                             VOLUME_DEFAULT, null, 0, 100);
    private static final @NotNull IntegerSetting SPEED = new IntegerSetting("speed", LocalizedText.of(Map.of("en", "Speed")), null, false,
                                                                            SPEED_DEFAULT, null, 50, 200);
    private static final @NotNull StringSetting NAME = new StringSetting("name", LocalizedText.of(Map.of("en", "Name")), null, false, "a", null,
                                                                         Pattern.compile("[a-z]+"));

    private static final @NotNull List<@NotNull Integer> SPEEDS = List.of(50, 100, 150, 200);

    private static final @NotNull Runnable NO_REACTION = () -> {
    };

    private static @NotNull UiLayer host(@NotNull Slider @NotNull ... sliders) {
        UiLayer layer = new UiLayer("options", Theme.EMPTY, false);

        layer.setBounds(0, 0, 100, 100);

        for (int index = 0; index < sliders.length; index++) {
            sliders[index].setBounds(0, index * 10, 100, 10);
            layer.add(sliders[index]);
        }

        return layer;
    }

    @Test
    void attach_slider_should_show_the_nearest_stop_and_apply_the_moved_stop() throws SettingValuesException {
        SettingValues values = SettingValues.ofDefaults(SettingsSchema.of(List.of(VOLUME, SPEED)));
        SettingsFormBinding binding = new SettingsFormBinding(SettingsForm.create(values));
        Slider volume = new Slider();
        Slider speed = new Slider();
        UiLayer layer = host(volume, speed);

        volume.setRange(0, 100);
        volume.setStep(25);

        SliderFieldView volumeView = binding.attachSlider(layer.getController(), volume, VOLUME.getKey());
        SliderFieldView speedView = binding.attachSlider(layer.getController(), speed, SPEED.getKey(), SPEEDS);

        Assertions.assertEquals(50, volume.getValue(), "60 lies nearest to the stop 50");
        Assertions.assertEquals(2, speed.getValue(), "130 lies nearest to the offered 150");
        Assertions.assertNull(volumeView.findValues());
        Assertions.assertEquals(SPEEDS, speedView.findValues());

        layer.setFocused(volume);
        layer.handleKey(UiKey.RIGHT);
        layer.setFocused(speed);
        layer.handleKey(UiKey.HOME);
        binding.apply(values);

        Assertions.assertEquals(75, values.get(VOLUME.getKey()));
        Assertions.assertEquals(50, values.get(SPEED.getKey()));
    }

    @Test
    void a_slider_shows_only_a_setting_of_whole_numbers() throws SettingValuesException {
        SettingValues values = SettingValues.ofDefaults(SettingsSchema.of(List.of(VOLUME, NAME)));
        SettingsFormBinding binding = new SettingsFormBinding(SettingsForm.create(values));
        Slider slider = new Slider();
        UiLayer layer = host(slider);

        FormField name = binding.getForm().getField(NAME.getKey());

        Assertions.assertThrows(IllegalArgumentException.class, () -> SliderFieldView.ofRange(name, slider, NO_REACTION));
        Assertions.assertThrows(IllegalArgumentException.class, () -> binding.attachSlider(layer.getController(), slider, VOLUME.getKey(),
                                                                                           List.of()));
    }
}
