package org.fogofwarlabs.sc4j.engine.collision;

/**
 * Names which of two overlapping units a push moves apart ({@link UnitPushingEvent}): the unit whose overlaps are resolved, the other unit, both,
 * or neither. A unit that cannot be pushed stays where it is whatever the kind.
 */
public enum PushKind {
    /**
     * The unit gives way: it takes the whole push.
     */
    UNIT,
    /**
     * The other unit gives way: it takes the whole push.
     */
    OTHER_UNIT,
    /**
     * Both units give way: each takes half of the push.
     */
    BOTH,
    /**
     * Neither unit is pushed; the units stay overlapping.
     */
    NONE
}
