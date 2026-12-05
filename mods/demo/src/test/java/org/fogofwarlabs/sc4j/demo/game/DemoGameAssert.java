package org.fogofwarlabs.sc4j.demo.game;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;

/**
 * Compares played games of the demo.
 */
public final class DemoGameAssert {
    /**
     * Asserts that two runs of a game are the same game: the same ticks, the same state hash after every tick and the same outcomes.
     *
     * @param expected the first run
     * @param actual   the second run
     */
    public static void assertSameGame(DemoGameScenario.@NotNull Outcome expected, DemoGameScenario.@NotNull Outcome actual) {
        Assertions.assertEquals(expected.getTicks(), actual.getTicks());
        Assertions.assertEquals(expected.getTickHashes().size(), actual.getTickHashes().size());

        for (int tick = 0; tick < expected.getTickHashes().size(); tick++) {
            Assertions.assertEquals(expected.getTickHashes().get(tick), actual.getTickHashes().get(tick), "state hash after tick " + tick);
        }

        Assertions.assertEquals(expected.getOutcomes(), actual.getOutcomes());
    }

    private DemoGameAssert() {
    }
}
