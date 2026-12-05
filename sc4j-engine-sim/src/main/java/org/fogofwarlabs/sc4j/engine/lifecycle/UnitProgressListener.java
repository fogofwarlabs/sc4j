package org.fogofwarlabs.sc4j.engine.lifecycle;

import org.fogofwarlabs.sc4j.engine.content.definition.PlayerProperties;
import org.fogofwarlabs.sc4j.engine.content.table.PlayerTable;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Keeps the unit counts of the players in the player table of the unit types: a unit counts towards its owner's unit count
 * ({@link PlayerProperties#UNIT_COUNT}) from its spawn and towards the completed unit count ({@link PlayerProperties#COMPLETED_UNIT_COUNT}) while
 * it is complete, until it leaves the game, changes owner or changes type; a unit without owner counts towards no player. The unit lifecycle
 * subscribes it before every system unless the game keeps the counts itself.
 */
final class UnitProgressListener implements UnitLifecycleListener {
    private final @NotNull PlayerTable<UnitType> progress;

    /**
     * Creates a {@link UnitProgressListener} instance over the player table of the unit types of a game.
     *
     * @param progress the player table of the unit types
     */
    UnitProgressListener(@NotNull PlayerTable<UnitType> progress) {
        this.progress = progress;
    }

    /**
     * Called when a unit is spawned: it has its owner, type and position and is
     * {@link org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState#SPAWNED}; its pool columns hold their reset values.
     * <p>
     * Counts the unit towards its owner's unit count.
     *
     * @param unit the spawned unit
     */
    @Override
    public void onSpawned(@NotNull Unit unit) {
        this.addCounts(unit.getOwner(), unit.getType(), false, 1);
    }

    /**
     * Called when a unit is complete ({@link org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState#COMPLETE}).
     * <p>
     * Counts the unit towards its owner's completed unit count.
     *
     * @param unit the completed unit
     */
    @Override
    public void onCompleted(@NotNull Unit unit) {
        Player owner = unit.getOwner();
        UnitType type = unit.getType();

        if (owner == null || type == null) {
            return;
        }

        this.progress.set(PlayerProperties.COMPLETED_UNIT_COUNT, owner, type,
                          this.progress.get(PlayerProperties.COMPLETED_UNIT_COUNT, owner, type) + 1);
    }

    /**
     * Called when a complete unit is under construction again ({@link org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState#UNDER_CONSTRUCTION}),
     * for example one that morphs into a building: it no longer counts as completed nor provides its capacity.
     * <p>
     * Takes the unit out of its owner's completed unit count.
     *
     * @param unit the unit under construction again
     */
    @Override
    public void onConstructionRestarted(@NotNull Unit unit) {
        Player owner = unit.getOwner();
        UnitType type = unit.getType();

        if (owner == null || type == null) {
            return;
        }

        this.progress.set(PlayerProperties.COMPLETED_UNIT_COUNT, owner, type,
                          this.progress.get(PlayerProperties.COMPLETED_UNIT_COUNT, owner, type) - 1);
    }

    /**
     * Called when a unit leaves the game, before its slot is freed: it still has its owner, its type and the lifecycle state it had.
     * <p>
     * Takes the unit out of its owner's counts.
     *
     * @param unit  the removed unit
     * @param cause why the unit leaves the game
     */
    @Override
    public void onRemoved(@NotNull Unit unit, @NotNull RemovalCause cause) {
        this.addCounts(unit.getOwner(), unit.getType(), unit.isComplete(), -1);
    }

    /**
     * Called when a unit has a new owner: a player of the game, or none ({@link Unit#getOwner()} is {@code null}) for an owner the game has no
     * player for.
     * <p>
     * Moves the unit's counts from the previous owner to the new one; no player has counts of a unit without owner.
     *
     * @param unit          the unit with its new owner
     * @param previousOwner the owner the unit had before, or {@code null} if no player owned it
     */
    @Override
    public void onOwnerChanged(@NotNull Unit unit, @Nullable Player previousOwner) {
        this.addCounts(previousOwner, unit.getType(), unit.isComplete(), -1);
        this.addCounts(unit.getOwner(), unit.getType(), unit.isComplete(), 1);
    }

    /**
     * Called when a unit in the game has a new type, for example one that morphs into another, or moves to or from no type
     * ({@link UnitLifecycle#setType}): the new type ({@link Unit#getType()}) is {@code null} for no type.
     * <p>
     * Moves the unit's counts from the previous type to the new one; a unit without type is counted under none.
     *
     * @param unit         the unit with its new type
     * @param previousType the type the unit had before, or {@code null} if it had none
     */
    @Override
    public void onTypeChanged(@NotNull Unit unit, @Nullable UnitType previousType) {
        this.addCounts(unit.getOwner(), previousType, unit.isComplete(), -1);
        this.addCounts(unit.getOwner(), unit.getType(), unit.isComplete(), 1);
    }

    /**
     * Adds a unit to the unit count of an owner and type, and to the completed unit count if it is complete, or takes it away with a negative change.
     */
    private void addCounts(@Nullable Player owner, @Nullable UnitType type, boolean completed, int change) {
        if (owner == null || type == null) {
            return;
        }

        this.progress.set(PlayerProperties.UNIT_COUNT, owner, type, this.progress.get(PlayerProperties.UNIT_COUNT, owner, type) + change);

        if (completed) {
            int completedCount = this.progress.get(PlayerProperties.COMPLETED_UNIT_COUNT, owner, type);

            this.progress.set(PlayerProperties.COMPLETED_UNIT_COUNT, owner, type, completedCount + change);
        }
    }
}
