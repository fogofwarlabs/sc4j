package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.engine.app.ClientDisplay;
import org.fogofwarlabs.sc4j.engine.app.ClientLaunchScenario;
import org.fogofwarlabs.sc4j.engine.app.FrameContext;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.ui.*;
import org.fogofwarlabs.sc4j.engine.mod.Mod;
import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.ModRegistration;
import org.fogofwarlabs.sc4j.manifest.settings.*;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesFile;
import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Tests that the engine default options popup shows the mod's in-game options in schema order and then only the engine settings the manifest
 * names, applies and saves the chosen values on OK, keeps them on Cancel, and stays open while an entered value is not valid.
 */
final class StandardOptionsPopupTest {
    private static final int FRAME_LIMIT = 60;
    private static final int GAME_SPEED = 4;
    private static final int SCROLL_SPEED = 150;

    private static final int ZOOM_DEFAULT = 2;
    private static final int ZOOM_MAXIMUM = 4;
    private static final int CHOSEN_ZOOM = 3;
    private static final @NotNull String TOO_LARGE_ZOOM = "9";

    private static final @NotNull IntegerSetting ZOOM = new IntegerSetting("zoom", LocalizedText.of(Map.of("en", "Zoom")), null, false,
                                                                           ZOOM_DEFAULT, null, 1, ZOOM_MAXIMUM);
    private static final @NotNull BooleanSetting HINTS = new BooleanSetting("hints", LocalizedText.of(Map.of("en", "Hints")), null, false, true,
                                                                            null);

    private static final @NotNull List<@NotNull SettingKey<?>> SHOWN_SETTINGS = List.of(
            EngineSettings.SOUND_VOLUME, EngineSettings.MUSIC_VOLUME, EngineSettings.UI_SCALE,
            EngineSettings.WINDOW_MODE, EngineSettings.VSYNC, EngineSettings.GAME_FRAME_LIMIT,
            EngineSettings.GAME_SPEED, EngineSettings.SCROLL_SPEED
    );

    /**
     * Registers the given in-game options and nothing else.
     */
    private static final class OptionsMod implements Mod {
        private final @NotNull SettingsSchema options;

        private OptionsMod(@NotNull SettingsSchema options) {
            this.options = options;
        }

        @Override
        public void load(@NotNull ModContext context, @NotNull ModRegistration registration) {
            registration.registerOptions(this.options);
        }

        @Override
        public void close() {
            // The test mod opened nothing.
        }
    }

    private static @NotNull StandardClientScenario open(@NotNull Path storage, @NotNull SettingsSchema options,
                                                        @NotNull List<@NotNull SettingKey<?>> shownSettings) throws IOException, ModException {
        return new StandardClientScenario(ClientLaunchScenario.openHostWithShownSettings(storage, new OptionsMod(options), shownSettings));
    }

    private static <W extends Widget> @NotNull W requireWidget(@NotNull UiLayer popup, @NotNull SettingKey<?> key, @NotNull Class<W> type) {
        return Assertions.assertInstanceOf(type, popup.findWidget(key.getName()), key.getName());
    }

    private static void select(@NotNull UiLayer popup, @NotNull SettingKey<?> key, @NotNull String entry) {
        ComboBox box = requireWidget(popup, key, ComboBox.class);
        int index = box.getEntries().indexOf(entry);

        Assertions.assertTrue(index >= 0, () -> "The list " + key + " has no entry " + entry + ": " + box.getEntries());

        box.setSelection(index);
    }

    private static void selectChoices(@NotNull UiLayer popup) {
        select(popup, EngineSettings.WINDOW_MODE, "Borderless");
        select(popup, EngineSettings.VSYNC, "On");
        select(popup, EngineSettings.GAME_FRAME_LIMIT, Integer.toString(FRAME_LIMIT));
        select(popup, EngineSettings.GAME_SPEED, "x" + GAME_SPEED);
        select(popup, EngineSettings.SCROLL_SPEED, SCROLL_SPEED + "%");
    }

    private static void type(@NotNull UiLayer popup, @NotNull TextInput input, @NotNull String text) {
        popup.setFocused(input);
        popup.handleKey(UiKey.END);

        while (!input.getText().isEmpty()) {
            popup.handleKey(UiKey.BACKSPACE);
        }

        text.codePoints().forEach(popup::handleCharacter);
        popup.setFocused(null);
    }

    /**
     * Lists the names of the rows the popup shows, from the top, among the settings of the tests and two engine settings no test names.
     */
    private static @NotNull List<@NotNull String> listRows(@NotNull UiLayer popup) {
        List<Widget> rows = new ArrayList<>();

        for (SettingKey<?> key : List.of(ZOOM.getKey(), HINTS.getKey(), EngineSettings.SOUND_VOLUME, EngineSettings.MUSIC_VOLUME,
                                         EngineSettings.UI_SCALE, EngineSettings.WINDOW_WIDTH)) {
            Widget widget = popup.findWidget(key.getName());

            if (widget != null) {
                rows.add(widget);
            }
        }

        rows.sort(Comparator.comparingDouble(Widget::getTop));

        return rows.stream().map(Widget::getName).toList();
    }

    @Test
    void ok_applies_and_saves_the_chosen_options_at_once(@TempDir @NotNull Path storage) throws IOException, ModException, SettingValuesException {
        try (StandardClientScenario scenario = open(storage, SettingsSchema.EMPTY, SHOWN_SETTINGS)) {
            SettingValues settings = scenario.getSettings();
            ClientDisplay display = scenario.getClient().getDisplay();

            scenario.start(new StandardMenuScene(scenario.getStandard()));

            UiLayer popup = StandardOptionsPopup.open(scenario.getStandard());

            selectChoices(popup);
            scenario.press(Key.ENTER);

            Assertions.assertFalse(scenario.getClient().getLayers().contains(popup), "OK left the popup open.");
            Assertions.assertEquals(DisplayMode.BORDERLESS, display.getWindow().getDisplayMode());
            Assertions.assertEquals(VsyncMode.ON, display.getAppliedVsync());
            Assertions.assertEquals(FRAME_LIMIT, display.getFrameLimit(FrameContext.GAME));
            Assertions.assertEquals(GAME_SPEED, settings.get(EngineSettings.GAME_SPEED));
            Assertions.assertEquals(SCROLL_SPEED, settings.get(EngineSettings.SCROLL_SPEED));

            Map<String, Object> saved = new SettingValuesFile(scenario.getHost().getRun().getContext().getFiles().getSettingsFile()).read();

            Assertions.assertEquals("borderless", saved.get(EngineSettings.WINDOW_MODE.getName()));
            Assertions.assertEquals((long) GAME_SPEED, saved.get(EngineSettings.GAME_SPEED.getName()));
            Assertions.assertEquals((long) SCROLL_SPEED, saved.get(EngineSettings.SCROLL_SPEED.getName()));
        }
    }

    @Test
    void cancel_keeps_the_settings(@TempDir @NotNull Path storage) throws IOException, ModException {
        try (StandardClientScenario scenario = open(storage, SettingsSchema.EMPTY, SHOWN_SETTINGS)) {
            SettingValues settings = scenario.getSettings();
            int gameSpeed = settings.get(EngineSettings.GAME_SPEED);
            int scrollSpeed = settings.get(EngineSettings.SCROLL_SPEED);

            scenario.start(new StandardMenuScene(scenario.getStandard()));

            UiLayer popup = StandardOptionsPopup.open(scenario.getStandard());

            selectChoices(popup);
            scenario.press(Key.ESCAPE);

            Assertions.assertFalse(scenario.getClient().getLayers().contains(popup), "Cancel left the popup open.");
            Assertions.assertEquals(DisplayMode.WINDOWED, scenario.getClient().getDisplay().getWindow().getDisplayMode());
            Assertions.assertEquals(gameSpeed, settings.get(EngineSettings.GAME_SPEED));
            Assertions.assertEquals(scrollSpeed, settings.get(EngineSettings.SCROLL_SPEED));
        }
    }

    @Test
    void the_popup_shows_the_mod_options_in_schema_order_then_only_the_named_engine_settings(@TempDir @NotNull Path storage) throws IOException,
                                                                                                                                    ModException {
        List<SettingKey<?>> shownSettings = List.of(EngineSettings.MUSIC_VOLUME, EngineSettings.UI_SCALE);

        try (StandardClientScenario scenario = open(storage, SettingsSchema.of(List.of(ZOOM, HINTS)), shownSettings)) {
            scenario.start(new StandardMenuScene(scenario.getStandard()));

            UiLayer popup = StandardOptionsPopup.open(scenario.getStandard());

            List<String> rows = List.of(ZOOM.getName(), HINTS.getName(), EngineSettings.MUSIC_VOLUME.getName(), EngineSettings.UI_SCALE.getName());

            Assertions.assertEquals(rows, listRows(popup), "the engine settings the manifest does not name show no row");
            Assertions.assertEquals(Integer.toString(ZOOM_DEFAULT), requireWidget(popup, ZOOM.getKey(), TextInput.class).getText());
            Assertions.assertTrue(requireWidget(popup, HINTS.getKey(), CheckBox.class).isChecked());
            Assertions.assertEquals(StandardOptionsPopup.VOLUMES.size(),
                                    requireWidget(popup, EngineSettings.MUSIC_VOLUME, ComboBox.class).getEntries().size(),
                                    "a named engine setting with offered values shows them as a list");
        }
    }

    @Test
    void a_mod_without_options_or_named_engine_settings_shows_no_rows(@TempDir @NotNull Path storage) throws IOException, ModException {
        try (StandardClientScenario scenario = open(storage, SettingsSchema.EMPTY, List.of())) {
            scenario.start(new StandardMenuScene(scenario.getStandard()));

            UiLayer popup = StandardOptionsPopup.open(scenario.getStandard());

            Assertions.assertEquals(List.of(), listRows(popup));

            scenario.press(Key.ENTER);

            Assertions.assertFalse(scenario.getClient().getLayers().contains(popup), "OK left the popup open.");
        }
    }

    @Test
    void ok_keeps_the_popup_open_while_an_entered_option_is_not_valid(@TempDir @NotNull Path storage) throws IOException, ModException,
                                                                                                             SettingValuesException {
        try (StandardClientScenario scenario = open(storage, SettingsSchema.of(List.of(ZOOM, HINTS)), List.of())) {
            SettingValues options = scenario.getHost().getRun().getOptions();

            scenario.start(new StandardMenuScene(scenario.getStandard()));

            UiLayer popup = StandardOptionsPopup.open(scenario.getStandard());
            TextInput zoom = requireWidget(popup, ZOOM.getKey(), TextInput.class);

            type(popup, zoom, TOO_LARGE_ZOOM);
            scenario.press(Key.ENTER);

            Assertions.assertTrue(scenario.getClient().getLayers().contains(popup), "OK closed the popup over a value that is not valid.");
            Assertions.assertEquals(ZOOM_DEFAULT, options.get(ZOOM.getKey()));

            type(popup, zoom, Integer.toString(CHOSEN_ZOOM));
            scenario.press(Key.ENTER);

            Assertions.assertFalse(scenario.getClient().getLayers().contains(popup), "OK left the popup open.");
            Assertions.assertEquals(CHOSEN_ZOOM, options.get(ZOOM.getKey()));

            Map<String, Object> saved = new SettingValuesFile(scenario.getHost().getRun().getContext().getFiles().getOptionsFile()).read();

            Assertions.assertEquals((long) CHOSEN_ZOOM, saved.get(ZOOM.getName()));
        }
    }
}
