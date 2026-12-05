package org.fogofwarlabs.sc4j.engine.rules.combat;

import org.fogofwarlabs.sc4j.engine.game.PlayerRelation;
import org.fogofwarlabs.sc4j.engine.game.PlayerRelations;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Names how the owner of a target stands to the owner of the attacking unit, for the relation terms of a {@link TargetFilter}: the attacker's own
 * units, allies, neutral players and enemies.
 */
public enum TargetRelation {
    /**
     * A unit of the attacker's owner.
     */
    OWN,
    /**
     * A unit of a player the attacker's owner treats as an ally.
     */
    ALLY,
    /**
     * A unit of a player the attacker's owner treats as neutral.
     */
    NEUTRAL,
    /**
     * A unit of a player the attacker's owner treats as an enemy.
     */
    ENEMY;

    /**
     * Returns how a target's owner stands to an attacker's owner.
     *
     * @param relations   the player relations of the game
     * @param owner       the owner of the attacking unit, or {@code null} for none
     * @param targetOwner the owner of the target, or {@code null} for none
     * @return the relation, or {@code null} if either unit has no owner
     */
    public static @Nullable TargetRelation of(@NotNull PlayerRelations relations, @Nullable Player owner, @Nullable Player targetOwner) {
        if (owner == null || targetOwner == null) {
            return null;
        }

        if (owner == targetOwner) {
            return OWN;
        }

        PlayerRelation relation = relations.getRelation(owner, targetOwner);

        return switch (relation) {
            case ALLY -> ALLY;
            case NEUTRAL -> NEUTRAL;
            case ENEMY -> ENEMY;
        };
    }
}
