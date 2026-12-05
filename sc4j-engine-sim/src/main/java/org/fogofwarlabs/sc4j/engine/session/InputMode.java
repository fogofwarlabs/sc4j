package org.fogofwarlabs.sc4j.engine.session;

/**
 * Names how a machine of a network game treats a tick whose remote inputs did not arrive yet.
 */
public enum InputMode {
    /**
     * The machine waits until every input of the tick arrived, as in classic lockstep; its input delay covers the network latency.
     */
    DELAY,
    /**
     * The machine predicts the missing inputs and runs the tick; an arrived input that differs from its prediction rolls the game back to the
     * tick and runs it again.
     */
    ROLLBACK
}
