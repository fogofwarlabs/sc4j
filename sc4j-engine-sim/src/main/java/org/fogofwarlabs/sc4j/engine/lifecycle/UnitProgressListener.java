package org.fogofwarlabs.sc4j.engine.lifecycle;

import org.fogofwarlabs.sc4j.engine.content.definition.PlayerProperties;
import org.fogofwarlabs.sc4j.engine.content.table.PlayerTable;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Keeps the players' unit counts in the player table of the unit types. A unit counts towards its owner's unit count
 * ({@link PlayerProperties#UNIT_COUNT}) while in the game and towards the completed unit count ({@link PlayerProperties#COMPLETED_UNIT_COUNT})
 * while complete; a unit without owner or type counts towards nothing. The unit lifecycle calls it on each change, before it publishes the event
 * of the change.
 */
final class UnitProgressListener {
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
     * Counts a spawned unit towards its owner's unit count.
     *
     * @param unit the spawned unit
     */
    void onSpawned(@NotNull Unit unit) {
        this.addCounts(unit.findOwner(), unit.findType(), false, 1);
    }

    /**
     * Counts a completed unit towards its owner's completed unit count.
     *
     * @param unit the completed unit
     */
    void onCompleted(@NotNull Unit unit) {
        Player owner = unit.findOwner();
        UnitType type = unit.findType();

        if (owner == null || type == null) {
            return;
        }

        this.progress.set(PlayerProperties.COMPLETED_UNIT_COUNT, owner, type,
                          this.progress.get(PlayerProperties.COMPLETED_UNIT_COUNT, owner, type) + 1);
    }

    /**
     * Takes a unit under construction again out of its owner's completed unit count.
     *
     * @param unit the unit under construction again
     */
    void onConstructionRestarted(@NotNull Unit unit) {
        Player owner = unit.findOwner();
        UnitType type = unit.findType();

        if (owner == null || type == null) {
            return;
        }

        this.progress.set(PlayerProperties.COMPLETED_UNIT_COUNT, owner, type,
                          this.progress.get(PlayerProperties.COMPLETED_UNIT_COUNT, owner, type) - 1);
    }

    /**
     * Takes a unit that leaves the game out of its owner's counts; it still has its owner, its type and the lifecycle state it had.
     *
     * @param unit the removed unit
     */
    void onRemoved(@NotNull Unit unit) {
        this.addCounts(unit.findOwner(), unit.findType(), unit.isComplete(), -1);
    }

    /**
     * Moves the counts of a unit with a new owner from the previous owner to the new one; no player has counts of a unit without owner.
     *
     * @param unit          the unit with its new owner
     * @param previousOwner the owner the unit had before, or {@code null} if no player owned it
     */
    void onOwnerChanged(@NotNull Unit unit, @Nullable Player previousOwner) {
        this.addCounts(previousOwner, unit.findType(), unit.isComplete(), -1);
        this.addCounts(unit.findOwner(), unit.findType(), unit.isComplete(), 1);
    }

    /**
     * Moves the counts of a unit with a new type from the previous type to the new one; a unit without type is counted under none.
     *
     * @param unit         the unit with its new type
     * @param previousType the type the unit had before, or {@code null} if it had none
     */
    void onTypeChanged(@NotNull Unit unit, @Nullable UnitType previousType) {
        this.addCounts(unit.findOwner(), previousType, unit.isComplete(), -1);
        this.addCounts(unit.findOwner(), unit.findType(), unit.isComplete(), 1);
    }

    /**
     * Adds a change to the unit count of an owner and type, and to the completed unit count if the unit is complete.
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
