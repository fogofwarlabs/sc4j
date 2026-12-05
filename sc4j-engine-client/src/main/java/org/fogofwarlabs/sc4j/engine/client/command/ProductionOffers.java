package org.fogofwarlabs.sc4j.engine.client.command;

import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.TechType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.UpgradeType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementAction;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementSystem;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Decides what the game's rules let a unit make, now or later: the offers of a command card. A unit type, tech or upgrade is offered to a unit
 * whose type lists it ({@link PlayerActions#getConstructionOffers}, {@link PlayerActions#getTrainingOffers},
 * {@link PlayerActions#getResearchOffers}, {@link PlayerActions#getUpgradeOffers}) and whose requirement for it is attainable
 * ({@link org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementResult#isAttainable}); training needs a production queue as well. A
 * producer is a unit that is offered the training of a unit type. The client decides no rule itself: the content, the requirement system and
 * the production system do.
 */
public final class ProductionOffers {
    private final @NotNull PlayerActions actions;
    private final @NotNull RequirementSystem requirements;
    private final @NotNull ProductionSystem production;

    /**
     * Creates a {@link ProductionOffers} instance.
     *
     * @param game the game
     */
    public ProductionOffers(@NotNull Game game) {
        this.actions      = game.getPlayerActions();
        this.requirements = game.getSystem(RequirementSystem.KEY);
        this.production   = game.getSystem(ProductionSystem.KEY);
    }

    /**
     * Checks whether a unit of a player is offered the construction of a unit type.
     *
     * @param player the player
     * @param unit   the unit
     * @param type   the unit type
     * @return {@code true} if the unit's type lists the type among its constructions and its requirement is attainable for the unit, {@code false} otherwise
     */
    public boolean isConstructionOffered(@NotNull Player player, @NotNull Unit unit, @NotNull UnitType type) {
        return this.isOffered(RequirementAction.BUILD_UNIT, type, this.actions.getConstructionOffers(unit), player, unit);
    }

    /**
     * Checks whether a unit of a player is offered the training of a unit type.
     *
     * @param player the player
     * @param unit   the unit
     * @param type   the unit type
     * @return {@code true} if the unit has a production queue, its type lists the type among its trainings and the type's requirement is attainable for the unit, {@code false} otherwise
     */
    public boolean isTrainingOffered(@NotNull Player player, @NotNull Unit unit, @NotNull UnitType type) {
        return this.production.getQueueCapacity(unit) > 0 &&
               this.isOffered(RequirementAction.BUILD_UNIT, type, this.actions.getTrainingOffers(unit), player, unit);
    }

    /**
     * Checks whether a unit of a player is offered the research of a tech.
     *
     * @param player the player
     * @param unit   the unit
     * @param tech   the tech
     * @return {@code true} if the unit's type lists the tech among its researches and the tech's research requirement is attainable for the unit, {@code false} otherwise
     */
    public boolean isResearchOffered(@NotNull Player player, @NotNull Unit unit, @NotNull TechType tech) {
        return this.isOffered(RequirementAction.RESEARCH_TECH, tech, this.actions.getResearchOffers(unit), player, unit);
    }

    /**
     * Checks whether a unit of a player is offered the research of an upgrade's next level.
     *
     * @param player  the player
     * @param unit    the unit
     * @param upgrade the upgrade
     * @return {@code true} if the unit's type lists the upgrade among its upgrades and the upgrade's research requirement is attainable for the unit, {@code false} otherwise
     */
    public boolean isUpgradeOffered(@NotNull Player player, @NotNull Unit unit, @NotNull UpgradeType upgrade) {
        return this.isOffered(RequirementAction.RESEARCH_UPGRADE, upgrade, this.actions.getUpgradeOffers(unit), player, unit);
    }

    /**
     * Checks whether a unit is a producer: it has an owner and is offered the training of a unit type.
     *
     * @param unit the unit
     * @return {@code true} if the unit trains units, {@code false} otherwise
     */
    public boolean isProducer(@NotNull Unit unit) {
        Player owner = unit.getOwner();

        if (owner == null || this.production.getQueueCapacity(unit) <= 0) {
            return false;
        }

        for (UnitType type : this.actions.getTrainingOffers(unit)) {
            if (this.requirements.check(RequirementAction.BUILD_UNIT, type, owner, unit).isAttainable()) {
                return true;
            }
        }

        return false;
    }

    /**
     * Checks whether a unit of a player is offered a content type: the offers of the unit's type list it and the requirement of the action is
     * attainable for the unit.
     *
     * @param <T>    the class of the content type
     * @param action the requirement action of the offer
     * @param type   the content type
     * @param offers the offers of the unit's type
     * @param player the player
     * @param unit   the unit
     * @return {@code true} if the offers list the type and its requirement is attainable for the unit, {@code false} otherwise
     */
    private <T extends ContentType> boolean isOffered(@NotNull RequirementAction<T> action, @NotNull T type, @NotNull List<@NotNull T> offers,
                                                      @NotNull Player player, @NotNull Unit unit) {
        return offers.contains(type) && this.requirements.check(action, type, player, unit).isAttainable();
    }
}
