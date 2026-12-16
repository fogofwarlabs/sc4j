package org.fogofwarlabs.sc4j.base.work;

/**
 * One step of a loop that a dedicated thread runs until it is stopped ({@link WorkScope#startLoop}): the thread runs the step, then sleeps the
 * loop's period. An {@link InterruptedException} ends the loop; any other exception is logged and the loop goes on.
 */
@FunctionalInterface
public interface ServiceLoop {
    /**
     * Runs one step of the loop.
     *
     * @throws InterruptedException if the thread is interrupted, which ends the loop
     * @throws Exception            if the step fails; the failure is logged and the loop goes on
     */
    void step() throws Exception;
}
