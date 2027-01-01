package org.fogofwarlabs.sc4j.launcher.ui.form;

import javafx.scene.control.ComboBox;
import javafx.scene.control.Spinner;
import org.fogofwarlabs.sc4j.launcher.i18n.LauncherTexts;
import org.fogofwarlabs.sc4j.launcher.i18n.UiLanguage;
import org.fogofwarlabs.sc4j.launcher.ui.LauncherFxScenario;
import org.fogofwarlabs.sc4j.manifest.settings.EnumSetting;
import org.fogofwarlabs.sc4j.manifest.settings.IntegerSetting;
import org.fogofwarlabs.sc4j.manifest.settings.form.FormField;
import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

/**
 * Tests that the launcher's form controls show the labels of options and values and pass the labelled values to their fields.
 */
final class FieldControlLabelTest {
    /**
     * The speeds of an enumeration setting.
     */
    private enum Speed {
        SLOW,
        FAST
    }

    private static @NotNull LocalizedText label(@NotNull String english) {
        return LocalizedText.of(Map.of("en", english));
    }

    @SuppressWarnings("unchecked")
    private static @NotNull ComboBox<String> createComboBox(@NotNull FormField field, @NotNull LauncherTexts texts) {
        return (ComboBox<String>) ChoiceControlFactory.INSTANCE.create(field, texts, () -> {
        }).getNode();
    }

    @BeforeAll
    static void startToolkit() {
        LauncherFxScenario.startToolkit();
    }

    @Test
    void an_enum_field_lists_its_options_by_label_and_keeps_their_saved_names() throws Exception {
        EnumSetting<Speed> speed = new EnumSetting<>("speed", label("Speed"), null, false, Speed.SLOW, null, Speed.class)
                .withOptionLabels(Map.of(Speed.FAST, label("Fast")));
        FormField field = new FormField(speed, null);
        LauncherTexts texts = LauncherTexts.of(UiLanguage.ENGLISH);
        List<Object> shown = LauncherFxScenario.run(() -> {
            ComboBox<String> options = createComboBox(field, texts);

            options.setValue("fast");

            return List.of(List.copyOf(options.getItems()), options.getConverter().toString("slow"), options.getConverter().toString("fast"));
        });

        Assertions.assertEquals(List.of(List.of("slow", "fast"), "slow", "Fast"), shown);
        Assertions.assertEquals("fast", field.findValue());
    }

    @Test
    void an_integer_field_shows_a_labelled_value_by_its_label_and_takes_the_label_as_the_value() throws Exception {
        IntegerSetting frames = new IntegerSetting("frames", label("Frames"), null, false, 60, null, 0, 240)
                .withValueLabels(Map.of(0, label("None")));
        FormField field = new FormField(frames, 0L);
        LauncherTexts texts = LauncherTexts.of(UiLanguage.ENGLISH);
        String shown = LauncherFxScenario.run(() -> {
            Spinner<?> spinner = (Spinner<?>) IntegerControlFactory.INSTANCE.create(field, texts, () -> {
            }).getNode();
            String text = spinner.getEditor().getText();

            spinner.getEditor().setText("120");
            spinner.getEditor().setText("None");

            return text;
        });

        Assertions.assertEquals("None", shown);
        Assertions.assertEquals(0L, field.findValue());
        Assertions.assertTrue(field.isValid());
    }
}
