package org.fogofwarlabs.sc4j.engine.mod.task;

import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.jetbrains.annotations.NotNull;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;

/**
 * Holds how long a step of a headless task may wait in real time, such as for a room, a turn or the final ticks of a network game: the step
 * waits briefly between its polls, and fails once its time from the last restart is over.
 */
final class TaskDeadline {
    /**
     * The pause between two polls of a waiting step in nanoseconds.
     */
    static final long WAIT_NANOS = TimeUnit.MICROSECONDS.toNanos(200L);

    private final @NotNull String task;
    private final long timeoutMillis;

    private long deadlineNanos;

    /**
     * Creates a {@link TaskDeadline} instance whose time starts now.
     *
     * @param task          the name of the task, for the messages
     * @param timeoutMillis the time a step may wait in milliseconds
     */
    TaskDeadline(@NotNull String task, long timeoutMillis) {
        this.task          = task;
        this.timeoutMillis = timeoutMillis;

        this.deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis);
    }

    /**
     * Starts the time of the next step now.
     */
    void restart() {
        this.deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(this.timeoutMillis);
    }

    /**
     * Waits {@link #WAIT_NANOS} before the waiting step polls again.
     *
     * @param awaited what the step waits for, for the message
     * @throws ModException if the step's time is over
     */
    void waitBriefly(@NotNull String awaited) throws ModException {
        this.waitBriefly(awaited, WAIT_NANOS);
    }

    /**
     * Waits a pause before the waiting step polls again.
     *
     * @param awaited    what the step waits for, for the message
     * @param pauseNanos the pause in nanoseconds
     * @throws ModException if the step's time is over
     */
    void waitBriefly(@NotNull String awaited, long pauseNanos) throws ModException {
        if (System.nanoTime() > this.deadlineNanos) {
            throw ModException.create("The task {0} waited more than {1} ms for {2}.", this.task, this.timeoutMillis, awaited);
        }

        LockSupport.parkNanos(pauseNanos);
    }
}
