package org.fogofwarlabs.sc4j.engine.content.value;

import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.state.snapshot.ValueCodecScenario;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests the value per level of the engine {@link LevelCurve} forms: constant, linear from level {@code 1} and a table whose last value holds,
 * and the state snapshot form of both.
 */
final class LevelCurveTest {
    private static final int FIRST = 100;
    private static final int INCREMENT = 50;

    @Test
    void curves_give_the_value_of_each_level() {
        LevelCurve constant = LevelCurve.constant(FIRST);
        LevelCurve linear = LevelCurve.linear(FIRST, INCREMENT);
        LevelCurve table = LevelCurve.table(10, 30, 70);

        Assertions.assertEquals(FIRST, constant.getValue(1));
        Assertions.assertEquals(FIRST, constant.getValue(5));
        Assertions.assertEquals(FIRST, linear.getValue(1));
        Assertions.assertEquals(FIRST + 2 * INCREMENT, linear.getValue(3));
        Assertions.assertEquals(10, table.getValue(1));
        Assertions.assertEquals(70, table.getValue(3));
        Assertions.assertEquals(70, table.getValue(4));
        Assertions.assertEquals(0, LevelCurve.ZERO.getValue(2));
    }

    @Test
    void curves_should_reject_levels_below_the_first_and_empty_tables() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> LevelCurve.linear(FIRST, INCREMENT).getValue(0));
        Assertions.assertThrows(IllegalArgumentException.class, () -> LevelCurve.table(1).getValue(0));
        Assertions.assertThrows(IllegalArgumentException.class, LevelCurve::table);
    }

    @Test
    void codec_reads_back_a_linear_curve_and_a_table() throws IOException {
        ContentRegistry content = new ContentRegistry();
        LevelCurve linear = ValueCodecScenario.roundTrip(LevelCurve.CODEC, content, LevelCurve.linear(FIRST, INCREMENT));
        LevelCurve table = ValueCodecScenario.roundTrip(LevelCurve.CODEC, content, LevelCurve.table(10, 30, 70));

        Assertions.assertEquals(FIRST + 2 * INCREMENT, linear.getValue(3));
        Assertions.assertEquals(10, table.getValue(1));
        Assertions.assertEquals(30, table.getValue(2));
        Assertions.assertEquals(70, table.getValue(4));
    }
}
