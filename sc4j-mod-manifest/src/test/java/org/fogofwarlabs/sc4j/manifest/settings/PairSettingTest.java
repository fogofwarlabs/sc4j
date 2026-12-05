package org.fogofwarlabs.sc4j.manifest.settings;

import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.fogofwarlabs.sc4j.manifest.validation.ProblemCode;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationProblem;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

/**
 * Tests the pair setting: two integers read from and written to one text with the setting's separator, checked against the bounds of either
 * integer, and refused separators and bounds.
 */
final class PairSettingTest {
    private static final @NotNull LocalizedText LABEL = LocalizedText.of(Map.of("en", "Window"));
    private static final @NotNull PairSetting WINDOW = new PairSetting("window", LABEL, null, false, null, null,
                                                                       'x', new IntegerPair(1, 1), new IntegerPair(4096, 2160));
    private static final @NotNull PairSetting CAMERA = new PairSetting("camera", LABEL, null, false, null, null, ',', null, null);

    @Test
    void convert_should_read_two_integers_joined_by_the_separator_and_to_json_should_write_them_back() {
        Assertions.assertEquals(new IntegerPair(640, 480), WINDOW.convert("640x480"));
        Assertions.assertEquals(new IntegerPair(-5, 10), CAMERA.convert("-5,+10"));
        Assertions.assertEquals("640x480", WINDOW.toJson(new IntegerPair(640, 480)));
        Assertions.assertEquals("-5,10", CAMERA.toJson(new IntegerPair(-5, 10)));

        for (Object invalid : List.of("640", "640x", "x480", "640x480x2", "640,480", " 640x480", "640x4800000000", 640L)) {
            Assertions.assertNull(WINDOW.convert(invalid), String.valueOf(invalid));
        }
    }

    @Test
    void check_should_refuse_a_value_outside_the_bounds_of_either_integer() {
        ValidationResult.Builder problems = new ValidationResult.Builder();

        WINDOW.validate("640x480", problems);
        WINDOW.validate("0x480", problems);
        WINDOW.validate("640x4000", problems);
        WINDOW.validate("640by480", problems);

        Assertions.assertEquals(List.of(ProblemCode.VALUE_RANGE, ProblemCode.VALUE_RANGE, ProblemCode.VALUE_TYPE),
                                problems.build().getProblems().stream().map(ValidationProblem::getCode).toList());
        Assertions.assertEquals(SettingType.PAIR, WINDOW.getType());
        Assertions.assertFalse(SettingType.PAIR.isManifestType());
    }

    @Test
    void constructor_should_refuse_a_separator_an_integer_contains_and_a_minimum_above_the_maximum() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> new PairSetting("window", LABEL, null, false, null, null, '-', null, null));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new PairSetting("window", LABEL, null, false, null, null, '7', null, null));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> new PairSetting("window", LABEL, null, false, null, null, 'x', new IntegerPair(1, 9), new IntegerPair(9, 1)));
    }
}
