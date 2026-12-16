package org.fogofwarlabs.sc4j.engine.session;

import org.jetbrains.annotations.NotNull;

import java.util.function.BooleanSupplier;

/**
 * Observes the ticks and updates of a {@link SimulationPacer} ({@link SimulationPacer#setObserver}), such as a measure of the ticks in a
 * profile. An observer only measures and never changes which ticks run.
 */
public interface PacerObserver {
    /**
     * Runs one tick of the pacer and returns what the tick returned.
     *
     * @param tick the tick, which returns {@code true} if it ran and {@code false} if it could not run
     * @return what the tick returned
     */
    boolean runTick(@NotNull BooleanSupplier tick);

    /**
     * Ends an update of the pacer that ran ticks.
     *
     * @param fellBehind      whether the update ran its most ticks with a tick's time still owed
     * @param tickNanoseconds the duration of the next tick in nanoseconds
     */
    void endUpdate(boolean fellBehind, long tickNanoseconds);
}
