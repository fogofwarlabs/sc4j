package org.fogofwarlabs.sc4j.engine.session;

/**
 * Names how the participants of a network game exchange their inputs, the kind of its {@link NetworkSession}.
 */
public enum SessionKind {
    /**
     * Every participant sends one turn per turn step of several ticks, which runs a fixed number of turn steps later on every machine
     * ({@link org.fogofwarlabs.sc4j.engine.lockstep.LockstepSession}).
     */
    TURN_BASED,
    /**
     * Every participant sends one input per tick, stamped with the tick it runs on; each machine chooses its own input delay and mode
     * ({@link org.fogofwarlabs.sc4j.engine.rollback.RollbackSession}).
     */
    TICK_STAMPED
}
