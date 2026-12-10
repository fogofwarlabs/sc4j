package org.fogofwarlabs.sc4j.engine.entity;

/**
 * Names the lifecycle state of a unit ({@link Unit#getLifecycleState()}). The game's
 * {@link org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle} moves a unit between the states.
 */
public enum UnitLifecycleState {
    /**
     * The unit is spawned and not complete: it counts towards its owner's units, but not as completed and not towards provided capacity.
     */
    SPAWNED,
    /**
     * The unit is a building under construction: like {@link #SPAWNED}, and it neither produces nor researches.
     */
    UNDER_CONSTRUCTION,
    /**
     * The unit is complete: it counts as completed and provides its capacity.
     */
    COMPLETE,
    /**
     * The unit died and plays its death. It is removed from the game
     * ({@link org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycleListener#onRemoved}) and its slot is retired: no iteration of the used slots
     * visits it and no reference resolves to it. The slot is freed at the release time ({@link Unit#getReleaseTime()}).
     */
    DYING,
    /**
     * The unit is not in the game: its slot is free.
     */
    REMOVED
}
