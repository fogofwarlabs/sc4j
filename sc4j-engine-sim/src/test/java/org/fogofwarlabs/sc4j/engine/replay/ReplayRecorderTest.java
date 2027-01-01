package org.fogofwarlabs.sc4j.engine.replay;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;

/**
 * Tests that a {@link ReplayRecorder} creates a replay on another thread than the one that records the ticks.
 */
final class ReplayRecorderTest {
    private static final int TICK_COUNT = 100_000;
    private static final int REPLAY_COUNT = 1_000;
    private static final int STALLED_TICK = 3;
    private static final int TIMEOUT_SECONDS = 60;

    /**
     * Records the first ticks with their number as state hash.
     */
    private static void recordTicks(@NotNull ReplayRecorder recorder, int count) {
        for (int tick = 0; tick < count; tick++) {
            int hash = tick;

            recorder.recordTick(tick, () -> hash);
        }
    }

    private static @NotNull ReplayRecorder createRecorder() throws IOException {
        ReplayGameScenario scenario = new ReplayGameScenario();

        return scenario.createFormat(ReplayGameScenario.createIdentity("1.0.0", 1))
                       .createRecorder(scenario.createGame(scenario.createSetup(ReplayGameScenario.SEED)), 1);
    }

    @Test
    @Timeout(TIMEOUT_SECONDS)
    void create_replay_should_hold_whole_ticks_while_another_thread_records() throws IOException, InterruptedException {
        ReplayRecorder recorder = createRecorder();
        Thread ticks = Thread.ofPlatform().start(() -> recordTicks(recorder, TICK_COUNT));

        for (int index = 0; index < REPLAY_COUNT && ticks.isAlive(); index++) {
            EngineReplay replay = recorder.createReplay();

            Assertions.assertEquals(Math.max(0, replay.getEndTick() - 1), replay.getCheckpoints().size(), "every tick after the first has a hash");
        }

        ticks.join();

        Assertions.assertEquals(TICK_COUNT, recorder.createReplay().getEndTick());
    }

    @Test
    @Timeout(TIMEOUT_SECONDS)
    void create_replay_should_not_wait_for_a_tick_that_stalls_in_its_state_hash() throws IOException, InterruptedException, ExecutionException {
        ReplayRecorder recorder = createRecorder();
        CountDownLatch hashing = new CountDownLatch(1);
        CompletableFuture<Long> hash = new CompletableFuture<>();
        Thread tick = new Thread(() -> recorder.recordTick(STALLED_TICK, () -> {
            hashing.countDown();

            return hash.join();
        }));

        recordTicks(recorder, STALLED_TICK);
        tick.start();
        hashing.await();

        EngineReplay stalled = CompletableFuture.supplyAsync(recorder::createReplay).get();

        Assertions.assertEquals(STALLED_TICK, stalled.getEndTick());

        hash.complete(1L);
        tick.join();

        Assertions.assertEquals(STALLED_TICK + 1, recorder.createReplay().getEndTick());
        Assertions.assertEquals(STALLED_TICK, stalled.getEndTick(), "a created replay stays as it is");
    }
}
