package org.fogofwarlabs.sc4j.engine.rules.requirement;

import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rules.requirement.declarative.DeclarativeRequirements;
import org.fogofwarlabs.sc4j.engine.rules.requirement.declarative.StandardRequirementSystem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Decides whether a player may do an action with a type ({@link RequirementAction}), such as building a unit, researching, using a tech or
 * issuing an order. The engine default is {@link StandardRequirementSystem}; a game without requirement system gets it without declared
 * requirements, which checks only the actions' own conditions ({@link RequirementAction#findBaseCondition}).
 * <p>
 * Determinism contract: a check reads the simulation state, changes nothing, draws no random value and allocates nothing.
 */
public interface RequirementSystem extends GameSystem {
    /**
     * The key of the requirement system.
     */
    @NotNull SystemKey<RequirementSystem> KEY = SystemKey.of("requirements", RequirementSystem.class,
                                                             () -> new StandardRequirementSystem(new DeclarativeRequirements.Builder().build()));

    /**
     * Checks whether a player may do an action with a type.
     *
     * @param <T>    the identity type of the action's subject kind
     * @param action the action
     * @param type   the type
     * @param player the player
     * @param actor  the acting unit, which the requirement may test, or {@code null} without one
     * @return the result, met ({@link RequirementResult#isMet()}) if the player may do the action
     */
    <T extends ContentType> @NotNull RequirementResult check(@NotNull RequirementAction<T> action, @NotNull T type,
                                                             @NotNull Player player, @Nullable Unit actor);
}
