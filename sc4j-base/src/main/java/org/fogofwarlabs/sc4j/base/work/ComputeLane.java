package org.fogofwarlabs.sc4j.base.work;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Runs data-parallel work of one scope that the caller waits for: the indexes of a call run on the compute pool and on the caller, which
 * takes part. A call from a compute thread runs inline, so nested calls never wait for each other.
 * <p>
 * The order of the results is the index order, never the order of completion. Every index runs unless a lower index failed before it
 * started; after every running index ended, the failure of the lowest index is rethrown, so the reported failure is the same for any
 * parallelism. A call returns only once every index ended, and everything the indexes wrote is then visible to the caller.
 */
public final class ComputeLane {
    /**
     * The work of one index.
     *
     * @param <E> the type of the checked failure
     */
    @FunctionalInterface
    public interface IndexTask<E extends Exception> {
        /**
         * Runs the work of an index.
         *
         * @param index the index, from {@code 0}
         * @throws E if the work fails
         */
        void run(int index) throws E;
    }

    /**
     * The work of one index that gives a result.
     *
     * @param <T> the type of the result
     * @param <E> the type of the checked failure
     */
    @FunctionalInterface
    public interface IndexFunction<T, E extends Exception> {
        /**
         * Runs the work of an index.
         *
         * @param index the index, from {@code 0}
         * @return the result of the index
         * @throws E if the work fails
         */
        T apply(int index) throws E;
    }

    /**
     * Runs the indexes of one call: each thread takes the next index until none is left.
     *
     * @param <E> the type of the checked failure
     */
    private static final class IndexRun<E extends Exception> {
        private final int count;
        private final @NotNull IndexTask<E> task;

        private final @NotNull AtomicInteger next;
        private final @NotNull AtomicInteger ended;

        private final @NotNull Object lock;
        private volatile int failedIndex;
        private @Nullable Throwable failure;

        private IndexRun(int count, @NotNull IndexTask<E> task) {
            this.count = count;
            this.task  = task;

            this.next  = new AtomicInteger();
            this.ended = new AtomicInteger();

            this.lock        = new Object();
            this.failedIndex = Integer.MAX_VALUE;
            this.failure     = null;
        }

        /**
         * Runs indexes until none is left; an index above a failed index is passed over.
         */
        private void work() {
            while (true) {
                int index = this.next.getAndIncrement();

                if (index >= this.count) {
                    return;
                }

                if (index < this.failedIndex) {
                    try {
                        this.task.run(index);
                    } catch (Throwable throwable) {
                        this.fail(index, throwable);
                    }
                }

                if (this.ended.incrementAndGet() == this.count) {
                    synchronized (this.lock) {
                        this.lock.notifyAll();
                    }
                }
            }
        }

        private void fail(int index, @NotNull Throwable throwable) {
            synchronized (this.lock) {
                if (index < this.failedIndex) {
                    this.failedIndex = index;
                    this.failure     = throwable;
                }
            }
        }

        /**
         * Waits until every index ended, keeping the interrupt flag of the caller.
         */
        private void await() {
            boolean interrupted = false;

            synchronized (this.lock) {
                while (this.ended.get() < this.count) {
                    try {
                        this.lock.wait();
                    } catch (InterruptedException exception) {
                        interrupted = true;
                    }
                }
            }

            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }

        /**
         * Rethrows the failure of the lowest failed index.
         *
         * @throws E if the lowest failed index threw a checked failure
         */
        private void rethrow() throws E {
            Throwable thrown;

            synchronized (this.lock) {
                thrown = this.failure;
            }

            if (thrown == null) {
                return;
            }

            throw WorkService.<E>rethrowUnchecked(thrown);
        }
    }


    private final @NotNull WorkScope scope;

    /**
     * Creates a {@link ComputeLane} instance.
     *
     * @param scope the scope of the calls
     */
    ComputeLane(@NotNull WorkScope scope) {
        this.scope = scope;
    }

    /**
     * @return the number of threads that run the indexes of a call, the caller included
     */
    public int getParallelism() {
        return this.scope.getService().getComputeParallelism();
    }


    /**
     * Runs the work of each index from {@code 0} to {@code count - 1} and waits until every index ended. The indexes of a helper the compute
     * pool refuses run on the other threads of the call, the caller included.
     *
     * @param count the number of indexes
     * @param task  the work of an index
     * @param <E>   the type of the checked failure
     * @throws E                        if an index failed: the failure of the lowest failed index
     * @throws IllegalStateException    if the scope is closed
     * @throws IllegalArgumentException if the count is negative
     */
    public <E extends Exception> void forEachIndex(int count, @NotNull IndexTask<E> task) throws E {
        if (count < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid index count: {0}", count);
        }

        this.scope.requireOpen();

        WorkService service = this.scope.getService();
        IndexRun<E> run = new IndexRun<>(count, task);
        int helpers = service.isComputeThread() ? 0 : Math.min(service.getComputeParallelism(), count) - 1;

        try {
            for (int helper = 0; helper < helpers; helper++) {
                service.executeCompute(run::work);
            }
        } catch (RejectedExecutionException exception) {
            // The indexes of the refused helpers run on the threads that already take indexes, the caller included.
        }

        run.work();
        run.await();
        run.rethrow();
    }

    /**
     * Runs the work of each index from {@code 0} to {@code count - 1} and gives the results in index order.
     *
     * @param count    the number of indexes
     * @param function the work of an index
     * @param <T>      the type of a result
     * @param <E>      the type of the checked failure
     * @return the results in index order
     * @throws E                        if an index failed: the failure of the lowest failed index
     * @throws IllegalStateException    if the scope is closed
     * @throws IllegalArgumentException if the count is negative
     */
    public <T, E extends Exception> @NotNull List<T> map(int count, @NotNull IndexFunction<T, E> function) throws E {
        Object[] results = new Object[Math.max(count, 0)];

        this.forEachIndex(count, index -> results[index] = function.apply(index));

        @SuppressWarnings("unchecked")
        List<T> typed = (List<T>) new ArrayList<>(Arrays.asList(results));

        return typed;
    }
}
