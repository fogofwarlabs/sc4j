package org.fogofwarlabs.sc4j.manifest.settings.value;

import org.fogofwarlabs.sc4j.manifest.settings.*;
import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.fogofwarlabs.sc4j.manifest.validation.ProblemCode;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationProblem;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

/**
 * Tests the command line form of a schema's values: typed options, flags, repeated list options, pairs of integers and decimals, aliases, the
 * arguments written back, and the refused arguments and aliases.
 */
final class SettingArgumentsUtilsTest {
    private static final @NotNull LocalizedText LABEL = LocalizedText.of(Map.of("en", "Option"));
    private static final @NotNull IntegerSetting FRAMES = new IntegerSetting("frames", LABEL, null, false, null, null, 1, null);
    private static final @NotNull DecimalSetting ZOOM = new DecimalSetting("zoom", LABEL, null, false, null, null, 0.5, 4.0);
    private static final @NotNull BooleanSetting HIDDEN = new BooleanSetting("hidden", LABEL, null, false, false, null);
    private static final @NotNull BooleanSetting SOUND = new BooleanSetting("sound", LABEL, null, false, true, null);
    private static final @NotNull ListSetting<Integer> SEEKS = new ListSetting<>("seek", LABEL, null, false, List.of(), null,
                                                                                 new IntegerSetting("frame", LABEL, null, false, null, null, 0, null),
                                                                                 0, 4);
    private static final @NotNull StringSetting MAP = new StringSetting("map", LABEL, null, false, null, null, null);
    private static final @NotNull KeyBindingSetting KEYS = new KeyBindingSetting("keys", LABEL, null, false, null, null, List.of("save"), false);
    private static final @NotNull PairSetting WINDOW = new PairSetting("window", LABEL, null, false, null, null, 'x', new IntegerPair(1, 1), null);
    private static final @NotNull PairSetting CAMERA = new PairSetting("camera", LABEL, null, false, null, null, ',', null, null);
    private static final @NotNull SettingsSchema SCHEMA = SettingsSchema.of(List.of(FRAMES, ZOOM, HIDDEN, SOUND, SEEKS, MAP, KEYS, WINDOW, CAMERA));

    private static final @NotNull Map<@NotNull String, @NotNull String> ALIASES = Map.of("-h", "hidden", "--frame-count", "frames", "-w", "window");

    @Test
    void parse_and_to_arguments_should_round_trip_typed_options_flags_and_repeated_list_options() throws SettingValuesException {
        List<String> arguments = List.of("--frames", "300", "--hidden", "--sound", "false", "--seek", "10", "--seek", "20", "--zoom", "1.5",
                                         "--map", "--Ford");
        SettingValues values = SettingValues.resolve(SCHEMA, SettingArgumentsUtils.parse(SCHEMA, arguments));

        Assertions.assertEquals(300, values.get(FRAMES.getKey()));
        Assertions.assertTrue(values.get(HIDDEN.getKey()));
        Assertions.assertFalse(values.get(SOUND.getKey()));
        Assertions.assertEquals(List.of(10, 20), values.get(SEEKS.getKey()));
        Assertions.assertEquals(1.5, values.get(ZOOM.getKey()));
        Assertions.assertEquals("--Ford", values.get(MAP.getKey()), "a value may start like an option");

        List<String> written = SettingArgumentsUtils.toArguments(SCHEMA, values.toSavedValues());

        Assertions.assertEquals(List.of("--frames", "300", "--zoom", "1.5", "--hidden", "--sound", "false", "--seek", "10", "--seek", "20",
                                        "--map", "--Ford"), written);
        Assertions.assertEquals(values.toSavedValues(), SettingValues.resolve(SCHEMA, SettingArgumentsUtils.parse(SCHEMA, written)).toSavedValues());
    }

    @Test
    void parse_should_refuse_unknown_options_missing_values_repeats_and_options_without_command_line_form() throws SettingValuesException {
        List<String> arguments = List.of("replay.rep", "--speed", "2", "--frames", "1", "--frames", "2", "--keys", "save=S", "--map");
        SettingValuesException exception = Assertions.assertThrows(SettingValuesException.class,
                                                                   () -> SettingArgumentsUtils.parse(SCHEMA, arguments));
        Map<String, Object> notNumber = SettingArgumentsUtils.parse(SCHEMA, List.of("--frames", "many"));

        Assertions.assertEquals(List.of("arguments", "arguments", "arguments", "frames", "keys", "arguments", "map"),
                                exception.getResult().getProblems().stream().map(ValidationProblem::getSubject).toList());
        Assertions.assertTrue(exception.getResult().getProblems().stream().allMatch(problem -> problem.getCode() == ProblemCode.VALUES_SYNTAX));
        Assertions.assertThrows(SettingValuesException.class, () -> SettingValues.resolve(SCHEMA, notNumber), "the type check refuses the text");
        Assertions.assertThrows(IllegalArgumentException.class, () -> SettingArgumentsUtils.toArguments(SCHEMA, Map.of("keys", Map.of("save", "S"))));
    }

    @Test
    void parse_should_read_an_alias_as_its_option_and_a_pair_as_its_text_form() throws SettingValuesException {
        List<String> arguments = List.of("-h", "--frame-count", "300", "-w", "640x480", "--camera", "-5,10");
        SettingValues values = SettingValues.resolve(SCHEMA, SettingArgumentsUtils.parse(SCHEMA, ALIASES, arguments));

        Assertions.assertTrue(values.get(HIDDEN.getKey()));
        Assertions.assertEquals(300, values.get(FRAMES.getKey()));
        Assertions.assertEquals(new IntegerPair(640, 480), values.get(WINDOW.getKey()));
        Assertions.assertEquals(new IntegerPair(-5, 10), values.get(CAMERA.getKey()));
        Assertions.assertEquals(List.of("--frames", "300", "--hidden", "--window", "640x480", "--camera", "-5,10"),
                                SettingArgumentsUtils.toArguments(SCHEMA, values.toSavedValues()), "written arguments use the options' own names");

        Map<String, Object> invalidSize = SettingArgumentsUtils.parse(SCHEMA, ALIASES, List.of("-w", "640by480"));
        Map<String, Object> smallSize = SettingArgumentsUtils.parse(SCHEMA, ALIASES, List.of("-w", "0x480"));

        Assertions.assertThrows(SettingValuesException.class, () -> SettingValues.resolve(SCHEMA, invalidSize), "the type check refuses the text");
        Assertions.assertThrows(SettingValuesException.class, () -> SettingValues.resolve(SCHEMA, smallSize), "the bounds check refuses the size");
        Assertions.assertThrows(SettingValuesException.class, () -> SettingArgumentsUtils.parse(SCHEMA, List.of("-h")), "an alias it is not given");
        Assertions.assertThrows(SettingValuesException.class, () -> SettingArgumentsUtils.parse(SCHEMA, ALIASES, List.of("smoke")), "no positional");
    }

    @Test
    void parse_should_read_a_decimal_pair_by_its_alias_and_to_arguments_should_write_its_text_form() throws SettingValuesException {
        DecimalPairSetting scale = new DecimalPairSetting("scale", LABEL, null, false, null, null,
                                                          'x', new DecimalPair(0.5, 0.5), new DecimalPair(4, 4));
        DecimalPairSetting focus = new DecimalPairSetting("focus", LABEL, null, false, null, null, ',', null, null);
        SettingsSchema schema = SettingsSchema.of(List.of(scale, focus));
        Map<String, String> aliases = Map.of("-s", "scale");
        List<String> arguments = List.of("-s", "1.5x2.25", "--focus", "3850,-3800.5");
        SettingValues values = SettingValues.resolve(schema, SettingArgumentsUtils.parse(schema, aliases, arguments));

        Assertions.assertEquals(new DecimalPair(1.5, 2.25), values.get(scale.getKey()));
        Assertions.assertEquals(new DecimalPair(3850, -3800.5), values.get(focus.getKey()));
        Assertions.assertEquals(List.of("--scale", "1.5x2.25", "--focus", "3850.0,-3800.5"),
                                SettingArgumentsUtils.toArguments(schema, values.toSavedValues()),
                                "written arguments use the options' own names and the numbers' text form");

        Map<String, Object> large = SettingArgumentsUtils.parse(schema, aliases, List.of("-s", "1.5x8"));
        Map<String, Object> word = SettingArgumentsUtils.parse(schema, aliases, List.of("--focus", "1,NaN"));

        Assertions.assertThrows(SettingValuesException.class, () -> SettingValues.resolve(schema, large), "the bounds check refuses the scale");
        Assertions.assertThrows(SettingValuesException.class, () -> SettingValues.resolve(schema, word), "the type check refuses the text");
    }

    @Test
    void parse_should_read_decimals_in_the_text_form_of_the_setting_only() throws SettingValuesException {
        for (String text : List.of("1.5d", "0x1p3", " 1.5 ", "NaN", "Infinity")) {
            Map<String, Object> parsed = SettingArgumentsUtils.parse(SCHEMA, List.of("--zoom", text));

            Assertions.assertEquals(Map.of("zoom", text), parsed, text);
            Assertions.assertThrows(SettingValuesException.class, () -> SettingValues.resolve(SCHEMA, parsed), text);
        }

        Assertions.assertEquals(Map.of("zoom", 2.0), SettingArgumentsUtils.parse(SCHEMA, List.of("--zoom", "2")));
        Assertions.assertEquals(Map.of("zoom", 1500.0), SettingArgumentsUtils.parse(SCHEMA, List.of("--zoom", "1.5E3")));
    }

    @Test
    void check_aliases_should_refuse_aliases_without_a_dash_options_and_aliases_of_no_command_line_option() {
        for (Map<String, String> aliases : List.of(Map.of("h", "hidden"), Map.of("-", "hidden"), Map.of("--", "hidden"), Map.of("--frames", "hidden"),
                                                   Map.of("-k", "keys"), Map.of("-s", "speed"))) {
            String refused = aliases.toString();

            Assertions.assertThrows(IllegalArgumentException.class, () -> SettingArgumentsUtils.checkAliases(SCHEMA, aliases), refused);
            Assertions.assertThrows(IllegalArgumentException.class, () -> SettingArgumentsUtils.parse(SCHEMA, aliases, List.of()), refused);
        }

        SettingArgumentsUtils.checkAliases(SCHEMA, ALIASES);
    }
}
