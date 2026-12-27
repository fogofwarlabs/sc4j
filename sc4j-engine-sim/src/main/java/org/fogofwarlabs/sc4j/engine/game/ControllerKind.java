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
    OBSERVER;

    /**
     * @return {@code true} if a person or a computer plays a slot of the kind, {@code false} otherwise
     */
    public boolean isPlaying() {
        return this == HUMAN || this == COMPUTER;
    }
}
