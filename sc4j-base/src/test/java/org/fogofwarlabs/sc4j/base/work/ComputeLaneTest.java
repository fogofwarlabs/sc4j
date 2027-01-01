package org.fogofwarlabs.sc4j.base.work;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Checks that the compute lane gives the same results and the same failure for any parallelism.
 */
final class ComputeLaneTest {
    private static final int COMPUTE_THREADS = 4;

    private static final int INDEX_COUNT = 1_000;
    private static final int REPEATS = 20;
    private static final int FIRST_FAILING_INDEX = 137;
    private static final int SECOND_FAILING_INDEX = 731;

    private static final int NESTED_COUNT = 8;

    private static @NotNull List<Long> computeSquares(@NotNull ComputeLane lane) {
        return lane.map(INDEX_COUNT, index -> (long) index * index);
    }


    private final @NotNull WorkService service;

    ComputeLaneTest() {
        this.service = WorkService.create(new WorkSettings.Builder().setComputeThreads(COMPUTE_THREADS).build());
    }

    @AfterEach
    void closeService() {
        this.service.close();
    }

    @Test
    void map_should_give_the_results_in_index_order_for_any_parallelism() {
        ComputeLane parallel = this.service.getRoot().getCompute();

        try (DirectWorkService directService = new DirectWorkService()) {
            ComputeLane direct = directService.getRoot().getCompute();

            Assertions.assertEquals(COMPUTE_THREADS + 1, parallel.getParallelism());
            Assertions.assertEquals(1, direct.getParallelism());
            Assertions.assertEquals(computeSquares(direct), computeSquares(parallel));
        }
    }

    @Test
    void for_each_index_should_rethrow_the_failure_of_the_lowest_failed_index() {
        ComputeLane lane = this.service.getRoot().getCompute();

        for (int repeat = 0; repeat < REPEATS; repeat++) {
            IOException failure = Assertions.assertThrows(IOException.class, () -> lane.forEachIndex(INDEX_COUNT, index -> {
                if (index == FIRST_FAILING_INDEX || index == SECOND_FAILING_INDEX) {
                    throw Exceptions.newIOException("index {0}", index);
                }
            }));

            Assertions.assertEquals("index " + FIRST_FAILING_INDEX, failure.getMessage());
        }
    }

    @Test
    void for_each_index_should_run_every_index_below_a_failure() {
        ComputeLane lane = this.service.getRoot().getCompute();
        Set<Integer> run = ConcurrentHashMap.newKeySet();

        Assertions.assertThrows(IllegalStateException.class, () -> lane.forEachIndex(INDEX_COUNT, index -> {
            run.add(index);

            if (index == FIRST_FAILING_INDEX) {
                throw Exceptions.newIllegalStateException("index {0}", index);
            }
        }));

        for (int index = 0; index <= FIRST_FAILING_INDEX; index++) {
            Assertions.assertTrue(run.contains(index), "index " + index + " ran");
        }
    }

    @Test
    void map_should_run_nested_calls_without_waiting_for_each_other() {
        ComputeLane lane = this.service.getRoot().getCompute();
        List<List<Integer>> nested = lane.map(NESTED_COUNT, outer -> lane.map(NESTED_COUNT, inner -> outer * NESTED_COUNT + inner));
        List<Integer> flattened = new ArrayList<>();

        for (List<Integer> row : nested) {
            flattened.addAll(row);
        }

        for (int index = 0; index < NESTED_COUNT * NESTED_COUNT; index++) {
            Assertions.assertEquals(index, flattened.get(index));
        }
    }
}
