package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.game.tick.StalledTickException;
import org.fogofwarlabs.sc4j.engine.game.tick.TickRunner;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Map;

/**
 * Tests the reasons, messages and details of the {@link SimulationEnd}s that the factory methods create.
 */
final class SimulationEndTest {
    private static final long TICK_TIME_LIMIT = 200L;

    @Test
    void of_failure_should_use_the_message_of_the_failure_or_its_class_name() {
        SimulationEnd described = SimulationEnd.ofFailure(Exceptions.newIllegalStateException("The map is missing."));
        SimulationEnd unnamed = SimulationEnd.ofFailure(new StackOverflowError());

        Assertions.assertEquals(SimulationEnd.ERROR_REASON, described.getReason());
        Assertions.assertEquals("The map is missing.", described.getMessage());
        Assertions.assertEquals(StackOverflowError.class.getName(), unnamed.getMessage());
    }

    @Test
    void of_failure_should_have_the_stalled_reason_when_a_stalled_tick_caused_the_failure() {
        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0])).build();
        TickRunner runner = Game.create(new GameDefinition.Builder().build(), setup).getTickRunner();
        StalledTickException stalled = Assertions.assertThrows(StalledTickException.class, () -> runner.runTick(() -> {
            Assertions.assertTrue(runner.requestStop(runner.getRunningTick(), TICK_TIME_LIMIT));

            throw StalledTickException.create(runner);
        }));
        SimulationEnd end = SimulationEnd.ofFailure(Exceptions.newIllegalStateException(stalled, "The game failed."));

        Assertions.assertEquals(SimulationEnd.STALLED_REASON, end.getReason());
        Assertions.assertEquals(stalled.getMessage(), end.getMessage());
        Assertions.assertEquals(Map.of(SimulationEnd.MILLIS_DETAIL, TICK_TIME_LIMIT), end.getDetails());
    }

    @Test
    void to_builder_should_keep_the_reason_the_message_and_the_details() {
        SimulationEnd end = SimulationEnd.ofOutcome(PlayerOutcome.VICTORY);
        SimulationEnd extended = end.toBuilder().addDetail("score", TICK_TIME_LIMIT).build();

        Assertions.assertEquals(end.getReason(), extended.getReason());
        Assertions.assertEquals(end.getMessage(), extended.getMessage());
        Assertions.assertEquals(Map.of(SimulationEnd.RESULT_DETAIL, "victory", "score", TICK_TIME_LIMIT), extended.getDetails());
        Assertions.assertEquals(1, end.getDetails().size());
    }
}
