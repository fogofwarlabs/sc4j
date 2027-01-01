package org.fogofwarlabs.sc4j.engine.rules.requirement.declarative;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementAction;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Holds the declarative requirements of a mod: at most one {@link Requirement} per action and type, for the engine actions and the actions of
 * the mod. A type without a requirement has only the built-in condition of its action ({@link RequirementAction#findBaseCondition}). The set is
 * immutable and shared by every game of a definition.
 */
public final class DeclarativeRequirements {
    /**
     * Builds {@link DeclarativeRequirements} instances.
     */
    public static final class Builder {
        private final @NotNull List<@NotNull RequirementAction<?>> actions;
        private final @NotNull List<@NotNull ContentType> types;
        private final @NotNull List<@NotNull Requirement> requirements;

        /**
         * Creates a {@link Builder} instance without requirements.
         */
        public Builder() {
            this.actions      = new ArrayList<>();
            this.types        = new ArrayList<>();
            this.requirements = new ArrayList<>();
        }

        /**
         * Sets the requirement of an action with a type.
         *
         * @param <T>         the identity type of the action's subject kind
         * @param action      the action
         * @param type        the type
         * @param requirement the requirement
         * @return this instance for chaining
         * @throws IllegalArgumentException if the type already has a requirement for the action
         */
        public <T extends ContentType> @NotNull Builder require(@NotNull RequirementAction<T> action, @NotNull T type,
                                                                @NotNull Requirement requirement) {
            for (int index = 0; index < this.actions.size(); index++) {
                if (this.actions.get(index) == action && this.types.get(index) == type) {
                    throw Exceptions.newIllegalArgumentException("The type {0} already has a requirement for {1}.", type, action);
                }
            }

            this.actions.add(action);
            this.types.add(type);
            this.requirements.add(requirement);

            return this;
        }

        /**
         * Sets the requirement of building a unit type ({@link RequirementAction#BUILD_UNIT}).
         *
         * @param unitType    the unit type
         * @param requirement the requirement
         * @return this instance for chaining
         * @throws IllegalArgumentException if the unit type already has a build requirement
         */
        public @NotNull Builder requireBuild(@NotNull UnitType unitType, @NotNull Requirement requirement) {
            return this.require(RequirementAction.BUILD_UNIT, unitType, requirement);
        }

        /**
         * Sets the requirement of researching the next level of an upgrade ({@link RequirementAction#RESEARCH_UPGRADE}).
         *
         * @param upgrade     the upgrade
         * @param requirement the requirement
         * @return this instance for chaining
         * @throws IllegalArgumentException if the upgrade already has a requirement
         */
        public @NotNull Builder requireUpgrade(@NotNull UpgradeType upgrade, @NotNull Requirement requirement) {
            return this.require(RequirementAction.RESEARCH_UPGRADE, upgrade, requirement);
        }

        /**
         * Sets the requirement of researching a tech ({@link RequirementAction#RESEARCH_TECH}).
         *
         * @param tech        the tech
         * @param requirement the requirement
         * @return this instance for chaining
         * @throws IllegalArgumentException if the tech already has a research requirement
         */
        public @NotNull Builder requireResearch(@NotNull TechType tech, @NotNull Requirement requirement) {
            return this.require(RequirementAction.RESEARCH_TECH, tech, requirement);
        }

        /**
         * Sets the requirement of using a tech ({@link RequirementAction#USE_TECH}).
         *
         * @param tech        the tech
         * @param requirement the requirement
         * @return this instance for chaining
         * @throws IllegalArgumentException if the tech already has a use requirement
         */
        public @NotNull Builder requireTechUse(@NotNull TechType tech, @NotNull Requirement requirement) {
            return this.require(RequirementAction.USE_TECH, tech, requirement);
        }

        /**
         * Sets the requirement of issuing an order ({@link RequirementAction#ISSUE_ORDER}).
         *
         * @param order       the order type
         * @param requirement the requirement
         * @return this instance for chaining
         * @throws IllegalArgumentException if the order type already has a requirement
         */
        public @NotNull Builder requireOrder(@NotNull OrderType order, @NotNull Requirement requirement) {
            return this.require(RequirementAction.ISSUE_ORDER, order, requirement);
        }


        /**
         * Builds a {@link DeclarativeRequirements} instance from the requirements set so far.
         *
         * @return the built {@link DeclarativeRequirements} instance
         */
        public @NotNull DeclarativeRequirements build() {
            return new DeclarativeRequirements(List.copyOf(this.actions), List.copyOf(this.types), List.copyOf(this.requirements));
        }
    }

    private final @NotNull List<@NotNull RequirementAction<?>> actions;
    private final @NotNull List<@NotNull ContentType> types;
    private final @NotNull List<@NotNull Requirement> requirements;

    private DeclarativeRequirements(@NotNull List<@NotNull RequirementAction<?>> actions, @NotNull List<@NotNull ContentType> types,
                                    @NotNull List<@NotNull Requirement> requirements) {
        this.actions      = actions;
        this.types        = types;
        this.requirements = requirements;
    }

    /**
     * @return the actions that have a requirement, each once, in the order their first requirement was set
     */
    @NotNull List<@NotNull RequirementAction<?>> getActions() {
        List<RequirementAction<?>> distinct = new ArrayList<>();

        for (RequirementAction<?> action : this.actions) {
            if (!distinct.contains(action)) {
                distinct.add(action);
            }
        }

        return distinct;
    }

    /**
     * Returns the requirements of an action by type index, for a game whose types are registered.
     *
     * @param action the action
     * @param types  the registry of the action's subject kind in the game's content, which owns the type indices
     * @return one entry per type index, {@code null} for a type without a requirement
     * @throws IllegalArgumentException if a requirement names a type that is not registered
     */
    @Nullable Requirement @NotNull [] resolve(@NotNull RequirementAction<?> action, @NotNull TypeRegistry<?> types) {
        Requirement[] resolved = new Requirement[types.getCount()];

        for (int entry = 0; entry < this.actions.size(); entry++) {
            if (this.actions.get(entry) != action) {
                continue;
            }

            int typeIndex = types.indexOf(this.types.get(entry));

            if (typeIndex == TypeRegistry.NO_INDEX) {
                throw Exceptions.newIllegalArgumentException("The requirement of {0} for {1} names a type that is not registered.",
                                                             this.types.get(entry), action);
            }

            resolved[typeIndex] = this.requirements.get(entry);
        }

        return resolved;
    }
}
