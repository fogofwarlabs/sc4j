package org.fogofwarlabs.sc4j.engine.app.form;

import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.KeyModifier;
import org.fogofwarlabs.sc4j.engine.client.ui.*;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.manifest.settings.*;
import org.fogofwarlabs.sc4j.manifest.settings.form.SettingsForm;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Tests the options form in the client UI toolkit: a panel built from a settings schema shows a view of every setting type, the user's edits
 * reach the form, the first problem is shown, and applying the form sets the run's typed values; a panel hosted again binds its views again,
 * a game's own view of one setting comes before the view of its type, and options, actions and integer values show by their labels.
 */
final class SettingsFormPanelTest {
    private static final float ROW_HEIGHT = 20;
    private static final float LABEL_WIDTH = 100;
    private static final float PANEL_WIDTH = 400;

    private static final int SETTING_COUNT = 12;
    private static final int ROW_COUNT = 17;

    private static final double GAMMA = 1.25;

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

    private static @NotNull SettingsSchema createSchema() {
        IntegerSetting seek = new IntegerSetting("seek", label("Seek"), null, false, null, null, 0, null);

        return SettingsSchema.of(List.of(
                new DirectorySetting("folder", label("Folder"), null, false, null, null, List.of(), List.of(), List.of(), List.of(), null),
                new FileSetting("replay", label("Replay"), null, false, null, null, List.of("sc4r")),
                new ChoiceSetting("locale", label("Language"), null, false, "en-US", null, List.of("en-US", "ko-KR"), false),
                new BooleanSetting("sound", label("Sound"), null, false, true, null),
                new IntegerSetting("frames", label("Frames"), null, false, 60, null, 30, 240),
                new StringSetting("player", label("Player"), null, true, "Player", null, Pattern.compile("[A-Za-z]+")),
                new EnumSetting<>("speed", label("Speed"), null, false, Speed.SLOW, null, Speed.class),
                new DecimalSetting("gamma", label("Gamma"), null, false, 1.0, null, 0.5, 2.0),
                new KeyBindingSetting("keys", label("Keys"), null, false, KeyBindings.EMPTY, null, List.of("save", "load"), false),
                new ListSetting<>("seeks", label("Seeks"), null, false, List.of(), null, seek, 0, 3),
                new PairSetting("window", label("Window"), null, false, new IntegerPair(640, 480), null, 'x', new IntegerPair(1, 1), null),
                new DecimalPairSetting("scale", label("Scale"), null, false, new DecimalPair(1, 1), null, 'x',
                                       new DecimalPair(0.5, 0.5), new DecimalPair(4, 4))
        ));
    }

    private static @NotNull UiLayer host(@NotNull SettingsFormPanel panel) {
        UiLayer layer = new UiLayer("options", Theme.EMPTY, false);

        layer.setBounds(0, 0, PANEL_WIDTH, panel.getPreferredHeight());
        panel.setBounds(0, 0, PANEL_WIDTH, panel.getPreferredHeight());
        layer.add(panel);

        return layer;
    }

    private static <W extends Widget> @NotNull W requireWidget(@NotNull SettingsFormPanel panel, @NotNull SettingKey<?> key, @NotNull Class<W> type) {
        FieldView view = panel.findView(key);

        Assertions.assertNotNull(view, key.getName());

        return Assertions.assertInstanceOf(type, view.getWidget(), key.getName());
    }

    private static void type(@NotNull UiLayer layer, @NotNull TextInput input, @NotNull String text) {
        layer.setFocused(input);
        layer.handleKey(UiKey.END);

        while (!input.getText().isEmpty()) {
            layer.handleKey(UiKey.BACKSPACE);
        }

        text.codePoints().forEach(layer::handleCharacter);
    }

    private static void activate(@NotNull UiLayer layer, @NotNull Widget widget) {
        layer.setFocused(widget);
        layer.handleKey(UiKey.ENTER);
    }


    @Test
    void the_panel_shows_a_view_of_every_setting_type_and_applies_the_edits_of_the_user_to_the_values() throws SettingValuesException {
        SettingValues values = SettingValues.ofDefaults(createSchema());
        SettingsForm form = SettingsForm.create(values);
        List<String> reports = new ArrayList<>();
        SettingsFormPanel panel = new SettingsFormPanel(form, FieldViewRegistry.createStandard(), "en", ROW_HEIGHT, LABEL_WIDTH,
                                                        () -> reports.add("changed"));
        Map<String, Class<?>> viewTypes = new LinkedHashMap<>();

        for (FieldView view : panel.getViews()) {
            viewTypes.put(view.getField().getDefinition().getName(), view.getClass());
        }

        Assertions.assertEquals(SETTING_COUNT, viewTypes.size());
        Assertions.assertEquals(List.of(TextFieldView.class, TextFieldView.class, ChoiceFieldView.class, CheckFieldView.class, TextFieldView.class,
                                        TextFieldView.class, ChoiceFieldView.class, TextFieldView.class, KeyBindingFieldView.class,
                                        ListFieldView.class, TextFieldView.class, TextFieldView.class), List.copyOf(viewTypes.values()));
        Assertions.assertEquals(ROW_COUNT, panel.getRowCount(), "a row per setting, four for the list, one per action and the problem row");
        Assertions.assertEquals("", panel.getProblemText());

        UiLayer layer = host(panel);
        TextInput gamma = requireWidget(panel, SettingKey.of("gamma", Double.class), TextInput.class);
        ListFieldView seeks = Assertions.assertInstanceOf(ListFieldView.class, panel.findView(SettingKey.ofList("seeks", Integer.class)));
        KeyBindingFieldView keys = Assertions.assertInstanceOf(KeyBindingFieldView.class, panel.findView(SettingKey.of("keys", KeyBindings.class)));

        Assertions.assertEquals("1.0", gamma.getText(), "a view shows the field's value");
        Assertions.assertEquals("1.0x1.0", requireWidget(panel, SettingKey.of("scale", DecimalPair.class), TextInput.class).getText());

        type(layer, gamma, "3");

        Assertions.assertFalse(form.isValid());
        Assertions.assertTrue(panel.getProblemText().startsWith("Gamma: "), panel.getProblemText());

        type(layer, gamma, Double.toString(GAMMA));
        type(layer, requireWidget(panel, SettingKey.of("scale", DecimalPair.class), TextInput.class), "1.5x2.25");
        layer.setFocused(requireWidget(panel, SettingKey.of("speed", Speed.class), ComboBox.class));
        layer.handleKey(UiKey.DOWN);
        activate(layer, requireWidget(panel, SettingKey.of("sound", Boolean.class), CheckBox.class));
        type(layer, seeks.getInput(), "10");
        activate(layer, seeks.getAddButton());
        type(layer, seeks.getInput(), "20");
        activate(layer, seeks.getAddButton());
        layer.setFocused(keys.getKeyFields().getFirst());
        layer.handleKey(UiKey.ENTER);
        layer.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, Key.S, KeyModifier.CONTROL.getMask()));

        Assertions.assertEquals("", panel.getProblemText());
        Assertions.assertTrue(form.isValid());
        Assertions.assertFalse(reports.isEmpty(), "every edit is reported");
        Assertions.assertEquals(List.of("10", "20"), seeks.getList().getEntries());

        form.applyTo(values);

        Assertions.assertEquals(GAMMA, values.get(SettingKey.of("gamma", Double.class)));
        Assertions.assertEquals(new DecimalPair(1.5, 2.25), values.get(SettingKey.of("scale", DecimalPair.class)));
        Assertions.assertEquals(Speed.FAST, values.get(SettingKey.of("speed", Speed.class)));
        Assertions.assertFalse(values.get(SettingKey.of("sound", Boolean.class)));
        Assertions.assertEquals(List.of(10, 20), values.get(SettingKey.ofList("seeks", Integer.class)));
        Assertions.assertEquals(KeyStroke.of("S", KeyStroke.CONTROL), values.get(SettingKey.of("keys", KeyBindings.class)).find("save"),
                                "the next key press after Enter is the action's key stroke");
        Assertions.assertEquals(new IntegerPair(640, 480), values.get(SettingKey.of("window", IntegerPair.class)), "an unchanged setting stays");
    }

    @Test
    void a_panel_hosted_again_binds_its_views_again_and_reads_values_code_set_in_its_widgets() throws SettingValuesException {
        SettingValues values = SettingValues.ofDefaults(createSchema());
        SettingsForm form = SettingsForm.create(values);
        SettingsFormPanel panel = new SettingsFormPanel(form, FieldViewRegistry.createStandard(), "en", ROW_HEIGHT, LABEL_WIDTH, () -> {
        });
        UiLayer layer = host(panel);
        TextInput frames = requireWidget(panel, SettingKey.of("frames", Integer.class), TextInput.class);

        layer.remove(panel);
        layer.add(panel);
        type(layer, frames, "144");

        Assertions.assertEquals(144L, form.getField(SettingKey.of("frames", Integer.class)).getValue(),
                                "the views work again in the panel hosted again");

        requireWidget(panel, SettingKey.of("locale", String.class), ComboBox.class).setSelection(1);
        frames.setText("500");
        panel.readValues();

        Assertions.assertEquals("ko-KR", form.getField(SettingKey.of("locale", String.class)).getValue());
        Assertions.assertTrue(panel.getProblemText().startsWith("Frames: "), panel.getProblemText());

        panel.resetToDefaults();

        Assertions.assertEquals("60", frames.getText(), "a reset shows the defaults");
        Assertions.assertEquals(0, requireWidget(panel, SettingKey.of("locale", String.class), ComboBox.class).getSelection());
        Assertions.assertEquals("", panel.getProblemText());
    }

    @Test
    void a_view_registered_for_one_setting_comes_before_the_view_of_its_type() throws SettingValuesException {
        SettingKey<Integer> frames = SettingKey.of("frames", Integer.class);
        SettingKey<Double> gamma = SettingKey.of("gamma", Double.class);
        SettingValues values = SettingValues.ofDefaults(createSchema());
        SettingsForm form = SettingsForm.create(values, List.of(frames, gamma));
        FieldViewRegistry registry = FieldViewRegistry.createStandard();

        registry.register(frames, (field, language, onChange) -> ChoiceFieldView.ofValues(field, new ComboBox(), List.of(30, 60, 120),
                                                                                          List.of("Low", "Normal", "High"), onChange));

        SettingsFormPanel panel = new SettingsFormPanel(form, registry, "en", ROW_HEIGHT, LABEL_WIDTH, () -> {
        });
        UiLayer layer = host(panel);
        ComboBox steps = requireWidget(panel, frames, ComboBox.class);

        Assertions.assertEquals(List.of("Low", "Normal", "High"), steps.getEntries());
        Assertions.assertEquals(1, steps.getSelection(), "the current value is selected");
        Assertions.assertInstanceOf(TextInput.class, requireWidget(panel, gamma, Widget.class), "the other settings keep their type's view");

        layer.setFocused(steps);
        layer.handleKey(UiKey.DOWN);
        form.applyTo(values);

        Assertions.assertEquals(120, values.get(frames));
        Assertions.assertEquals(2, form.getFields().size(), "the form holds the chosen settings only");
    }

    @Test
    void the_views_show_the_labels_of_options_and_actions_and_the_problem_names_the_setting_and_the_options() throws SettingValuesException {
        ChoiceSetting quality = new ChoiceSetting("quality", label("Quality"), null, false, "low", null, List.of("low", "high"), false)
                .withOptionLabels(Map.of("low", label("Low")));
        EnumSetting<Speed> speed = new EnumSetting<>("speed", label("Speed"), null, false, Speed.SLOW, null, Speed.class)
                .withOptionLabels(Map.of(Speed.SLOW, label("Slow"), Speed.FAST, label("Fast")));
        KeyBindingSetting keys = new KeyBindingSetting("keys", label("Keys"), null, false, KeyBindings.EMPTY, null, List.of("save", "load"), false)
                .withActionLabels(Map.of("save", label("Save game")));
        SettingsForm form = SettingsForm.create(SettingValues.ofDefaults(SettingsSchema.of(List.of(quality, speed, keys))));
        SettingsFormPanel panel = new SettingsFormPanel(form, FieldViewRegistry.createStandard(), "en", ROW_HEIGHT, LABEL_WIDTH, () -> {
        });
        List<String> actionNames = new ArrayList<>();

        for (Widget child : requireWidget(panel, keys.getKey(), Container.class).getChildren()) {
            if (child instanceof Label name) {
                actionNames.add(name.getText());
            }
        }

        Assertions.assertEquals(List.of("Low", "high"), requireWidget(panel, quality.getKey(), ComboBox.class).getEntries());
        Assertions.assertEquals(List.of("Slow", "Fast"), requireWidget(panel, speed.getKey(), ComboBox.class).getEntries());
        Assertions.assertEquals(List.of("Save game", "load"), actionNames);

        form.getFields().getFirst().setInput("medium");
        panel.showValues();

        Assertions.assertEquals("Quality: one of Low, high.", panel.getProblemText());
    }

    @Test
    void an_integer_value_with_a_label_shows_as_its_label_and_the_label_typed_sets_the_value() throws SettingValuesException {
        IntegerSetting delay = new IntegerSetting("delay", label("Delay"), null, false, 0, null, 0, 10)
                .withValueLabels(Map.of(0, label("None")));
        SettingValues values = SettingValues.ofDefaults(SettingsSchema.of(List.of(delay)));
        SettingsForm form = SettingsForm.create(values);
        SettingsFormPanel panel = new SettingsFormPanel(form, FieldViewRegistry.createStandard(), "en", ROW_HEIGHT, LABEL_WIDTH, () -> {
        });
        UiLayer layer = host(panel);
        TextInput input = requireWidget(panel, delay.getKey(), TextInput.class);

        Assertions.assertEquals("None", input.getText());

        type(layer, input, "5");

        Assertions.assertEquals(5L, form.getFields().getFirst().getValue());

        type(layer, input, "None");

        Assertions.assertEquals(0L, form.getFields().getFirst().getValue());
        Assertions.assertEquals("", panel.getProblemText());

        form.getFields().getFirst().setInput("0");
        panel.showValues();

        Assertions.assertEquals("None", input.getText(), "a value set by code shows as its label");
    }
}
