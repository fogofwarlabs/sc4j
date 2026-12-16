package org.fogofwarlabs.sc4j.base.work;

/**
 * Defines the priorities of the platform threads of a work service. Virtual threads ignore them.
 */
public enum WorkPriority {
    /**
     * Work that runs only when nothing else wants the processor, such as translation.
     */
    MINIMUM(Thread.MIN_PRIORITY),
    /**
     * Work that the frame or simulation thread must not wait behind, such as decoding.
     */
    BELOW_NORMAL(Thread.NORM_PRIORITY - 1),
    /**
     * The priority of ordinary threads.
     */
    NORMAL(Thread.NORM_PRIORITY),
    /**
     * Timing-critical work, such as a capture.
     */
    MAXIMUM(Thread.MAX_PRIORITY);


    private final int value;

    WorkPriority(int value) {
        this.value = value;
    }

    /**
     * @return the Java thread priority, from {@link Thread#MIN_PRIORITY} to {@link Thread#MAX_PRIORITY}
     */
    public int getValue() {
        return this.value;
    }
}
