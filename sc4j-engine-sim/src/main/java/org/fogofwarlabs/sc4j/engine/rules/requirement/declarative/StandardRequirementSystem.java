package org.fogofwarlabs.sc4j.engine.rules.requirement.declarative;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rules.requirement.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Checks requirements from data: the engine default {@link RequirementSystem}.
 * <p>
 * A check tests the built-in condition of the action ({@link RequirementAction#findBaseCondition}) first, then the declared {@link Requirement}
 * of the action and the type, if any. The declared requirements are resolved by type index when the system is attached; a check allocates
 * nothing.
 * <p>
 * A mod with checks of its own extends the class: its {@link #check} tests them and leaves the rest to the inherited one.
 * {@snippet :
 * public final class SiegeRequirementSystem extends StandardRequirementSystem {
 *     @Override
 *     public <T extends ContentType> @NotNull RequirementResult check(@NotNull RequirementAction<T> action, @NotNull T type,
 *                                                                     @NotNull Player player, @Nullable Unit actor) {
 *         return this.isUnderSiege(player) ? StandardRequirementResult.UNAVAILABLE : super.check(action, type, player, actor);
 *     }
 * }
 *}
 */
public class StandardRequirementSystem implements RequirementSystem {
    private final @NotNull DeclarativeRequirements requirements;

    private @Nullable ContentDefinition definition;
    private @Nullable RequirementContext context;

    private @NotNull RequirementAction<?> @NotNull [] actions;
    private @Nullable Requirement @NotNull [] @NotNull [] resolved;

    /**
     * Creates a {@link StandardRequirementSystem} instance.
     *
     * @param requirements the declared requirements, shared by every game
     */
    public StandardRequirementSystem(@NotNull DeclarativeRequirements requirements) {
        this.requirements = requirements;

        this.definition = null;
        this.context    = null;

        this.actions  = new RequirementAction<?>[0];
        this.resolved = new Requirement[0][];
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Resolves the declared requirements by type index.
     *
     * @param game the game
     * @throws IllegalArgumentException if a requirement names a type that is not registered
     */
    @Override
    public void attach(@NotNull Game game) {
        ContentDefinition content = game.getContent().getDefinition();
        List<RequirementAction<?>> declared = this.requirements.getActions();
        Requirement[][] byAction = new Requirement[declared.size()][];

        for (int index = 0; index < byAction.length; index++) {
            RequirementAction<?> action = declared.get(index);

            byAction[index] = this.requirements.resolve(action, content.getTypes(action.getSubjectKind()));
        }

        this.definition = content;
        this.context    = new RequirementContext(game.getContent());

        this.actions  = declared.toArray(new RequirementAction<?>[0]);
        this.resolved = byAction;
    }

    /**
     * Checks whether a player may do an action with a type: the built-in condition of the action, then the declared requirement of the type.
     *
     * @param <T>    the identity type of the action's subject kind
     * @param action the action
     * @param type   the type
     * @param player the player
     * @param actor  the acting unit, which the declared requirement may test, or {@code null} without one
     * @return the result, met ({@link RequirementResult#isMet()}) if the player may do the action
     * @throws IllegalArgumentException if the type is not registered in the content
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public <T extends ContentType> @NotNull RequirementResult check(@NotNull RequirementAction<T> action, @NotNull T type,
                                                                    @NotNull Player player, @Nullable Unit actor) {
        ContentDefinition content = this.definition;
        RequirementContext checkContext = this.context;

        if (content == null || checkContext == null) {
            throw Exceptions.newIllegalStateException("The requirement system is not attached.");
        }

        int typeIndex = content.getTypes(action.getSubjectKind()).indexOf(type);

        if (typeIndex == TypeRegistry.NO_INDEX) {
            throw Exceptions.newIllegalArgumentException("The type {0} of {1} is not registered.", type, action);
        }

        checkContext.set(action, type, typeIndex, player, actor);

        RequirementCondition baseCondition = action.findBaseCondition();

        if (baseCondition != null) {
            RequirementResult builtIn = baseCondition.test(checkContext);

            if (!builtIn.isMet()) {
                return builtIn;
            }
        }

        for (int index = 0; index < this.actions.length; index++) {
            if (this.actions[index] == action) {
                Requirement requirement = this.resolved[index][typeIndex];

                return requirement != null ? requirement.test(checkContext) : StandardRequirementResult.MET;
            }
        }

        return StandardRequirementResult.MET;
    }
}
