package org.fogofwarlabs.sc4j.engine.game;

/**
 * Names who controls a player slot.
 */
public enum ControllerKind {
    /**
     * A person.
     */
    HUMAN,
    /**
     * A computer player.
     */
    COMPUTER,
    /**
     * Nobody: the slot owns map objects and issues no commands.
     */
    NEUTRAL,
    /**
     * A person who watches and owns nothing.
     */
    OBSERVER
}
