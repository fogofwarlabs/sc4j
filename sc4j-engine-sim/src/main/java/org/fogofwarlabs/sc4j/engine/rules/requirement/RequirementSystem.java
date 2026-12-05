package org.fogofwarlabs.sc4j.engine.rules.requirement;

import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Decides whether a player may do an action with a type: build a unit, research an upgrade or a tech, use a tech, issue an order, or an action
 * a mod declares ({@link RequirementAction}). The engine default is
 * {@link org.fogofwarlabs.sc4j.engine.rules.requirement.declarative.DeclarativeRequirementSystem}; a mod replaces the whole system by
 * registering another factory for {@link #KEY}. A game without requirement system gets the declarative one without declared requirements, which
 * checks only the actions' own conditions ({@link RequirementAction#getBaseCondition}).
 * <p>
 * Determinism contract: a check reads the game state and changes nothing, draws no random value and allocates nothing; the same state gives the
 * same result on every machine. Production, the command card and the computer players all ask the same system, so they agree.
 */
public interface RequirementSystem extends GameSystem {
    /**
     * The key of the requirement system.
     */
    @NotNull SystemKey<RequirementSystem> KEY = SystemKey.of("requirements", RequirementSystem.class);

    /**
     * Checks whether a player may do an action with a type.
     *
     * @param <T>    the identity type of the action's subject kind
     * @param action the action
     * @param type   the type
     * @param player the player
     * @param actor  the acting unit, which the requirement may test, or {@code null} without one
     * @return the result; {@link RequirementResult#isMet()} if the player may do it
     */
    <T extends ContentType> @NotNull RequirementResult check(@NotNull RequirementAction<T> action, @NotNull T type,
                                                             @NotNull Player player, @Nullable Unit actor);
}
