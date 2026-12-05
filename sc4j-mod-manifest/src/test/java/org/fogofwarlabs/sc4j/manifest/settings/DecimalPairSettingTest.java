package org.fogofwarlabs.sc4j.manifest.settings;

import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesFile;
import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.fogofwarlabs.sc4j.manifest.validation.ProblemCode;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationProblem;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * Tests the decimal pair setting: two decimal numbers read from and written to one text with the setting's separator, checked against the
 * bounds of either number, saved in the settings value file as the text, and refused separators and bounds.
 */
final class DecimalPairSettingTest {
    private static final @NotNull LocalizedText LABEL = LocalizedText.of(Map.of("en", "Scale"));
    private static final @NotNull DecimalPairSetting SCALE = new DecimalPairSetting("scale", LABEL, null, false, new DecimalPair(1, 1), null,
                                                                                    'x', new DecimalPair(0.5, 0.25), new DecimalPair(4, 2));
    private static final @NotNull DecimalPairSetting FOCUS = new DecimalPairSetting("focus", LABEL, null, false, null, null, ',', null, null);

    @Test
    void convert_should_read_two_decimal_numbers_joined_by_the_separator_and_to_json_should_write_them_back() {
        Assertions.assertEquals(new DecimalPair(1.5, 2.25), FOCUS.convert("1.5,2.25"));
        Assertions.assertEquals(new DecimalPair(-3850, 0.5), FOCUS.convert("-3850,+.5"));
        Assertions.assertEquals(new DecimalPair(1500, 2), FOCUS.convert("1.5E3,2."));
        Assertions.assertEquals("1.5,2.25", FOCUS.toJson(new DecimalPair(1.5, 2.25)));
        Assertions.assertEquals("3.0x0.5", SCALE.format(new DecimalPair(3, 0.5)));
        Assertions.assertEquals(new DecimalPair(0.1, 1e-7), FOCUS.parse(FOCUS.format(new DecimalPair(0.1, 1e-7))), "the text reads back the same");

        for (Object invalid : List.of("1.5", "1.5,", ",2", "1,2,3", "1x2", " 1,2", "NaN,1", "1,Infinity", "1e999,1", "0x1p3,1", "1.5d,2", "1,2f",
                                      "., 1", 1.5)) {
            Assertions.assertNull(FOCUS.convert(invalid), String.valueOf(invalid));
        }
    }

    @Test
    void check_should_refuse_a_value_outside_the_bounds_of_either_number() {
        ValidationResult.Builder problems = new ValidationResult.Builder();

        SCALE.validate("1.5x2", problems);
        SCALE.validate("0.5x0.25", problems);
        SCALE.validate("0.4x1", problems);
        SCALE.validate("1x2.5", problems);
        SCALE.validate("1by2", problems);
        SCALE.check(new DecimalPair(Double.NaN, 1), problems);

        Assertions.assertEquals(List.of(ProblemCode.VALUE_RANGE, ProblemCode.VALUE_RANGE, ProblemCode.VALUE_TYPE, ProblemCode.VALUE_RANGE),
                                problems.build().getProblems().stream().map(ValidationProblem::getCode).toList());
        Assertions.assertEquals(SettingType.DECIMAL_PAIR, SCALE.getType());
        Assertions.assertFalse(SettingType.DECIMAL_PAIR.isManifestType());
        Assertions.assertEquals(SettingType.DECIMAL_PAIR, SettingType.fromName("decimalPair"));
    }

    @Test
    void the_settings_value_file_keeps_the_text_and_reads_back_the_same_numbers(@TempDir @NotNull Path directory) throws IOException,
                                                                                                                         SettingValuesException {
        SettingsSchema schema = SettingsSchema.of(List.of(SCALE, FOCUS));
        SettingValues values = SettingValues.ofDefaults(schema);
        SettingValuesFile file = new SettingValuesFile(directory.resolve("settings.json"));

        values.set(SCALE.getKey(), new DecimalPair(2.5, 1.75));
        values.set(FOCUS.getKey(), new DecimalPair(3850, -3800.5));
        file.write(values.toSavedValues());

        Map<String, Object> saved = file.read();
        SettingValues read = SettingValues.resolve(schema, saved);

        Assertions.assertEquals(Map.of("scale", "2.5x1.75", "focus", "3850.0,-3800.5"), saved);
        Assertions.assertEquals(new DecimalPair(2.5, 1.75), read.get(SCALE.getKey()));
        Assertions.assertEquals(new DecimalPair(3850, -3800.5), read.get(FOCUS.getKey()));
        Assertions.assertEquals(new DecimalPair(1, 1), SettingValues.ofDefaults(schema).get(SCALE.getKey()), "the default");
        Assertions.assertThrows(IllegalArgumentException.class, () -> values.set(SCALE.getKey(), new DecimalPair(8, 1)), "the bounds hold");
    }

    @Test
    void constructor_should_refuse_number_separators_infinite_bounds_and_inverted_bounds() {
        for (char separator : List.of('.', 'e', 'E', '+', '-', '7')) {
            Assertions.assertThrows(IllegalArgumentException.class,
                                    () -> new DecimalPairSetting("scale", LABEL, null, false, null, null, separator, null, null),
                                    String.valueOf(separator));
        }

        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> new DecimalPairSetting("scale", LABEL, null, false, null, null, 'x', new DecimalPair(Double.NaN, 1), null));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> new DecimalPairSetting("scale", LABEL, null, false, null, null,
                                                             'x', null, new DecimalPair(1, Double.POSITIVE_INFINITY)));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> new DecimalPairSetting("scale", LABEL, null, false, null, null,
                                                             'x', new DecimalPair(1, 2.5), new DecimalPair(2, 2)));
    }
}
