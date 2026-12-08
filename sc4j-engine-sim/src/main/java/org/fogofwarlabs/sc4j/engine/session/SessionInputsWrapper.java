package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.engine.simulation.TickInputs;
import org.jetbrains.annotations.NotNull;

/**
 * Wraps the inputs of a network session into the inputs its simulation runs, for a game whose tick has phases of its own around the command
 * point; {@link #NONE} runs the session's inputs as they are. A session ({@link org.fogofwarlabs.sc4j.engine.lockstep.LockstepSession},
 * {@link org.fogofwarlabs.sc4j.engine.rollback.RollbackSession}) calls {@link #wrap} once, when it is created, and runs every tick of its
 * simulation with the wrapped inputs.
 * <p>
 * Contract of the wrapped inputs: at every run of a tick they call the session's {@link TickInputs#prepare} first, before anything else of the
 * run, and the session's {@link TickInputs#submitInputs} exactly once, before the end of the game's command point, with any sink; the session
 * hands over the tick's commands in execution order. A tick that runs again (a rollback) runs through the wrapped inputs again, so what they
 * hand over depends only on the tick, on the game in its state and on the session's commands.
 * <p>
 * The session records each confirmed tick in the simulation's recorder with the session's commands of that tick; a wrapper that runs them at
 * other ticks keeps its own recording.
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
     * @return the inputs the simulation runs, which call the session's inputs as the contract says
     */
    @NotNull TickInputs wrap(@NotNull TickInputs sessionInputs);
}
