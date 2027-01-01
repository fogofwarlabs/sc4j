package org.fogofwarlabs.sc4j.base.work;

import org.jetbrains.annotations.NotNull;

/**
 * Defines the pools a {@link WorkLane} runs its tasks on.
 */
enum LaneKind {
    /**
     * One virtual thread per task, named by the task's label: I/O and waits. A closing scope interrupts its running tasks.
     */
    BLOCKING("blocking", true),
    /**
     * A bounded pool of platform threads below normal priority: decode, parse and prepare work. A closing scope never interrupts its tasks.
     */
    BACKGROUND("background", false),
    /**
     * The thread that runs a {@link WorkQueue}. A closing scope never interrupts it.
     */
    QUEUE("queue", false);


    private final @NotNull String title;
    private final boolean interruptible;

    LaneKind(@NotNull String title, boolean interruptible) {
        this.title         = title;
        this.interruptible = interruptible;
    }

    /**
     * @return the name of the lane, the label of a task that has none
     */
    @NotNull String getTitle() {
        return this.title;
    }

    /**
     * @return {@code true} if cancelling a running task interrupts its thread, {@code false} otherwise
     */
    boolean isInterruptible() {
        return this.interruptible;
    }
}
