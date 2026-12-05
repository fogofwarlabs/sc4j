package org.fogofwarlabs.sc4j.engine.lifecycle;

import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Hears the places of a unit's life that the unit lifecycle of the game carries out ({@link UnitLifecycle}). A system that keeps per-unit state
 * implements it: the game subscribes every system that implements it, in system registration order, when the game is created. Each method has an
 * empty default, so a system implements only the places it keeps state for.
 * <p>
 * Determinism contract: the listeners of a place run in subscription order, inside the simulation tick at the caller's point; a listener draws
 * random values only from the game generator with the sources its system documents and allocates nothing.
 */
public interface UnitLifecycleListener {
    /**
     * Called when a unit is spawned: it has its owner, type and position and is
     * {@link org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState#SPAWNED}; its pool columns hold their reset values.
     *
     * @param unit the spawned unit
     */
    default void onSpawned(@NotNull Unit unit) {
    }

    /**
     * Called when a unit is complete ({@link org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState#COMPLETE}).
     *
     * @param unit the completed unit
     */
    default void onCompleted(@NotNull Unit unit) {
    }

    /**
     * Called when a complete unit is under construction again ({@link org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState#UNDER_CONSTRUCTION}),
     * for example one that morphs into a building: it no longer counts as completed nor provides its capacity.
     *
     * @param unit the unit under construction again
     */
    default void onConstructionRestarted(@NotNull Unit unit) {
    }

    /**
     * Called when a unit leaves the game, before its slot is freed: it still has its owner, its type and the lifecycle state it had.
     *
     * @param unit  the removed unit
     * @param cause why the unit leaves the game
     */
    default void onRemoved(@NotNull Unit unit, @NotNull RemovalCause cause) {
    }

    /**
     * Called when a unit has a new owner: a player of the game, or none ({@link Unit#getOwner()} is {@code null}) for an owner the game has no
     * player for.
     *
     * @param unit          the unit with its new owner
     * @param previousOwner the owner the unit had before, or {@code null} if no player owned it
     */
    default void onOwnerChanged(@NotNull Unit unit, @Nullable Player previousOwner) {
    }

    /**
     * Called when a unit in the game has a new type, for example one that morphs into another, or moves to or from no type
     * ({@link UnitLifecycle#setType}): the new type ({@link Unit#getType()}) is {@code null} for no type.
     *
     * @param unit         the unit with its new type
     * @param previousType the type the unit had before, or {@code null} if it had none
     */
    default void onTypeChanged(@NotNull Unit unit, @Nullable UnitType previousType) {
    }
}
