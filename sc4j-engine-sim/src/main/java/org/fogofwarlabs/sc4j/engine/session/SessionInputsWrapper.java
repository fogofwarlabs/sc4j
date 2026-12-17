package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.engine.simulation.TickInputs;
import org.jetbrains.annotations.NotNull;

/**
 * Wraps the inputs of a network session into the inputs its simulation runs, for a game whose tick has phases of its own around the command
 * point. A session calls {@link #wrap} once, when it is created.
 * <p>
 * At every run of a tick the wrapped inputs call the session's {@link TickInputs#prepare} first and the session's
 * {@link TickInputs#submitInputs} exactly once, before the end of the game's command point. What they hand over depends only on the tick, the
 * simulation state and the session's commands, also when a rollback runs the tick again.
 * <p>
 * The session records each confirmed tick with the session's commands of that tick; a wrapper that runs them at other ticks keeps its own
 * recording.
 */
@FunctionalInterface
public interface SessionInputsWrapper {
    /**
     * Wraps nothing: the session's commands execute at the command point of their own tick.
     */
    @NotNull SessionInputsWrapper NONE = sessionInputs -> sessionInputs;

    /**
     * Wraps the inputs of a session into the inputs the session's simulation runs.
     *
     * @param sessionInputs the inputs of the session
     * @return the inputs the simulation runs
     */
    @NotNull TickInputs wrap(@NotNull TickInputs sessionInputs);
}
