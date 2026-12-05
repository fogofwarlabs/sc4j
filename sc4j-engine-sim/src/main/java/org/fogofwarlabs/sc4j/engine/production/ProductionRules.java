package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.column.ValueColumn;
import org.fogofwarlabs.sc4j.engine.content.definition.TechProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.UpgradeProperties;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.economy.TypeAmounts;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.table.GameContent;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.content.value.LevelCost;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementAction;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementResult;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementSystem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Checks and pays what making something costs: the rules the production, research and construction systems share, so that a requirement, a
 * cost and a capacity are checked the same way wherever a player makes something. A standard system creates one for its game when it is
 * attached; a mod's own system may do the same.
 * <p>
 * The costs are the content's: a unit type's {@link UnitProperties#COST}, a tech's {@link TechProperties#COST} and an upgrade level's
 * {@link UpgradeProperties#COST}, each as a {@link ResourceCost} of the kinds it costs anything of, made once for the game. A requirement is the
 * game's {@link RequirementSystem}, a payment and the capacity the game's {@link EconomySystem}.
 * <p>
 * Determinism contract: the checks change nothing, draw no random value and allocate nothing, except that a requirement result that is not met
 * gets a new verdict when it differs from the previous one and an upgrade level above the content's maximum level gets its cost when asked.
 */
public final class ProductionRules {
    /**
     * The whole in percent.
     */
    private static final int PERCENT = 100;

    private static void addAmount(ResourceCost.@NotNull Builder cost, @NotNull ResourceKind kind, int amount) {
        if (amount != 0) {
            cost.add(kind, amount);
        }
    }

    private final @NotNull RequirementSystem requirements;
    private final @NotNull EconomySystem economy;

    private final @NotNull TypeTable<UnitType> unitTypes;
    private final @NotNull TypeTable<UpgradeType> upgrades;
    private final @NotNull TypeRegistry<TechType> techRegistry;
    private final @NotNull TypeRegistry<UpgradeType> upgradeRegistry;
    private final @NotNull TypeRegistry<ResourceKind> resourceRegistry;
    private final @NotNull TypeRegistry<CapacityKind> capacityRegistry;

    private final @NotNull ResourceCost @NotNull [] unitCosts;
    private final @NotNull List<@NotNull TypeAmounts<CapacityKind>> capacityCosts;
    private final @NotNull ResourceCost @NotNull [] techCosts;
    private final @NotNull ResourceCost @NotNull [] @NotNull [] upgradeCosts;

    private final @NotNull ValueColumn<LevelCost> upgradeCostColumn;
    private long upgradeCostWriteCount;

    private final @NotNull ActionVerdict @NotNull [] missingResources;
    private final @NotNull ActionVerdict @NotNull [] missingCapacities;

    private @Nullable RequirementResult lastRequirement;
    private @NotNull ActionVerdict lastRequirementVerdict;

    /**
     * Creates a {@link ProductionRules} instance for a game whose systems exist: it makes the costs of every unit type, tech and upgrade level of
     * the content and keeps the game's requirement and economy systems.
     *
     * @param game the game
     */
    public ProductionRules(@NotNull Game game) {
        GameContent content = game.getContent();
        ContentDefinition definition = content.getDefinition();
        List<ResourceKind> resourceKinds = definition.getTypes(ResourceKind.KIND).getTypes();
        List<CapacityKind> capacityKinds = definition.getTypes(CapacityKind.KIND).getTypes();
        TypeRegistry<UnitType> unitRegistry = definition.getTypes(UnitType.KIND);

        this.requirements = game.getSystem(RequirementSystem.KEY);
        this.economy      = game.getSystem(EconomySystem.KEY);

        this.unitTypes        = content.getTable(UnitType.KIND);
        this.upgrades         = content.getTable(UpgradeType.KIND);
        this.techRegistry     = definition.getTypes(TechType.KIND);
        this.upgradeRegistry  = definition.getTypes(UpgradeType.KIND);
        this.resourceRegistry = definition.getTypes(ResourceKind.KIND);
        this.capacityRegistry = definition.getTypes(CapacityKind.KIND);

        this.unitCosts     = new ResourceCost[unitRegistry.getCount()];
        this.capacityCosts = new ArrayList<>(unitRegistry.getCount());
        this.techCosts     = new ResourceCost[this.techRegistry.getCount()];
        this.upgradeCosts  = new ResourceCost[this.upgradeRegistry.getCount()][];

        this.upgradeCostColumn     = this.upgrades.getColumn(UpgradeProperties.COST);
        this.upgradeCostWriteCount = -1L;

        this.missingResources  = new ActionVerdict[resourceKinds.size()];
        this.missingCapacities = new ActionVerdict[capacityKinds.size()];

        this.lastRequirement        = null;
        this.lastRequirementVerdict = ActionVerdict.ALLOWED;

        TypeTable<TechType> techs = content.getTable(TechType.KIND);

        for (int index = 0; index < this.unitCosts.length; index++) {
            UnitType type = unitRegistry.get(index);
            ResourceCost.Builder cost = new ResourceCost.Builder();
            TypeAmounts.Builder<CapacityKind> capacity = new TypeAmounts.Builder<>();

            for (ResourceKind kind : resourceKinds) {
                addAmount(cost, kind, this.unitTypes.get(UnitProperties.COST, type, kind));
            }

            for (CapacityKind kind : capacityKinds) {
                int amount = this.unitTypes.get(UnitProperties.CAPACITY_USED, type, kind);

                if (amount > 0) {
                    capacity.add(kind, amount);
                }
            }

            this.unitCosts[index] = cost.build();
            this.capacityCosts.add(capacity.build());
        }

        for (int index = 0; index < this.techCosts.length; index++) {
            ResourceCost.Builder cost = new ResourceCost.Builder();

            for (ResourceKind kind : resourceKinds) {
                addAmount(cost, kind, techs.get(TechProperties.COST, this.techRegistry.get(index), kind));
            }

            this.techCosts[index] = cost.build();
        }

        this.resolveUpgradeCosts();

        for (int index = 0; index < this.missingResources.length; index++) {
            this.missingResources[index] = ActionVerdict.ofMissingResource(resourceKinds.get(index));
        }

        for (int index = 0; index < this.missingCapacities.length; index++) {
            this.missingCapacities[index] = ActionVerdict.ofMissingCapacity(capacityKinds.get(index));
        }
    }

    /**
     * Returns what a unit type costs.
     *
     * @param type the unit type
     * @return the cost, of the resource kinds the type costs anything of
     */
    public @NotNull ResourceCost getCost(@NotNull UnitType type) {
        return this.unitCosts[this.unitTypes.indexOf(type)];
    }

    /**
     * Returns what researching a tech costs.
     *
     * @param tech the tech
     * @return the cost, of the resource kinds the tech costs anything of
     */
    public @NotNull ResourceCost getCost(@NotNull TechType tech) {
        return this.techCosts[this.techRegistry.indexOf(tech)];
    }

    /**
     * Returns what one level of an upgrade costs.
     *
     * @param upgrade the upgrade
     * @param level   the level, at least {@code 1}
     * @return the cost, of the resource kinds the level costs anything of
     */
    public @NotNull ResourceCost getCost(@NotNull UpgradeType upgrade, int level) {
        if (this.upgradeCostColumn.getWriteCount() != this.upgradeCostWriteCount) {
            this.resolveUpgradeCosts();
        }

        ResourceCost[] levels = this.upgradeCosts[this.upgradeRegistry.indexOf(upgrade)];

        return level <= levels.length ? levels[level - 1] : this.createUpgradeCost(upgrade, level);
    }

    /**
     * Returns the capacity of each kind one unit of a type uses.
     *
     * @param type the unit type
     * @return the capacity amounts, of the kinds the type uses any of
     */
    public @NotNull TypeAmounts<CapacityKind> getCapacityCost(@NotNull UnitType type) {
        return this.capacityCosts.get(this.unitTypes.indexOf(type));
    }


    /**
     * Checks a requirement of an action with the game's requirement system.
     *
     * @param <T>    the identity type of the action's subject kind
     * @param action the action
     * @param type   the type
     * @param owner  the player
     * @param actor  the acting unit, or {@code null} without one
     * @return {@link ActionVerdict#ALLOWED} if the requirement is met, else the verdict of the missing requirement
     */
    public <T extends ContentType> @NotNull ActionVerdict checkRequirement(@NotNull RequirementAction<T> action, @NotNull T type,
                                                                           @NotNull Player owner, @Nullable Unit actor) {
        RequirementResult result = this.requirements.check(action, type, owner, actor);

        if (result.isMet()) {
            return ActionVerdict.ALLOWED;
        }

        if (result != this.lastRequirement) {
            this.lastRequirement        = result;
            this.lastRequirementVerdict = ActionVerdict.ofRequirement(result);
        }

        return this.lastRequirementVerdict;
    }

    /**
     * Checks whether a player can pay a cost.
     *
     * @param owner the player
     * @param cost  the cost
     * @return {@link ActionVerdict#ALLOWED} if the player can pay it, else the verdict of the first resource kind of the cost the player lacks
     */
    public @NotNull ActionVerdict checkCost(@NotNull Player owner, @NotNull ResourceCost cost) {
        if (this.economy.canAfford(owner, cost)) {
            return ActionVerdict.ALLOWED;
        }

        for (int index = 0; index < cost.getCount(); index++) {
            ResourceKind kind = cost.getKind(index);

            if (this.economy.getAmount(owner, kind) < cost.getAmount(index)) {
                return this.missingResources[this.resourceRegistry.indexOf(kind)];
            }
        }

        return this.missingResources[this.resourceRegistry.indexOf(cost.getKind(0))];
    }

    /**
     * Checks whether a player has the free capacity of every kind one more unit of a type uses.
     *
     * @param owner the player
     * @param type  the unit type
     * @return {@link ActionVerdict#ALLOWED} if the player has it, else the verdict of the first capacity kind the player lacks
     */
    public @NotNull ActionVerdict checkCapacity(@NotNull Player owner, @NotNull UnitType type) {
        if (this.economy.hasCapacityFor(owner, type)) {
            return ActionVerdict.ALLOWED;
        }

        TypeAmounts<CapacityKind> capacity = this.getCapacityCost(type);
        Faction faction = this.unitTypes.get(UnitProperties.FACTION, type);

        for (int index = 0; index < capacity.getCount(); index++) {
            CapacityKind kind = capacity.getType(index);
            int used = this.economy.getCapacityUsed(owner, kind, faction) + capacity.getAmount(index);

            if (used > this.economy.getCapacityProvided(owner, kind, faction)) {
                return this.missingCapacities[this.capacityRegistry.indexOf(kind)];
            }
        }

        return this.missingCapacities[this.capacityRegistry.indexOf(capacity.getType(0))];
    }

    /**
     * Takes a cost from a player if the player can pay all of it.
     *
     * @param owner the player
     * @param cost  the cost
     * @return {@code true} if the cost was taken, {@code false} if nothing changed
     */
    public boolean spend(@NotNull Player owner, @NotNull ResourceCost cost) {
        return this.economy.spend(owner, cost);
    }

    /**
     * Gives a share of a cost back to a player, each amount rounded down.
     *
     * @param owner   the player
     * @param cost    the cost
     * @param percent the share in percent, {@code 0} up to {@code 100}
     */
    public void refund(@NotNull Player owner, @NotNull ResourceCost cost, int percent) {
        for (int index = 0; index < cost.getCount(); index++) {
            ResourceKind kind = cost.getKind(index);

            this.economy.setAmount(owner, kind, this.economy.getAmount(owner, kind) + cost.getAmount(index) * percent / PERCENT);
        }
    }

    /**
     * Changes the capacity of every kind a number of units of a type use for a player.
     *
     * @param owner the player
     * @param type  the unit type
     * @param count the number of units, negative when the capacity is given back
     */
    public void addCapacityUsed(@NotNull Player owner, @NotNull UnitType type, int count) {
        this.economy.addCapacityUsed(owner, type, count);
    }

    /**
     * Resolves the cost of every level of every upgrade from the game's upgrade table, which a game may change during the game.
     */
    private void resolveUpgradeCosts() {
        for (int index = 0; index < this.upgradeCosts.length; index++) {
            UpgradeType upgrade = this.upgradeRegistry.get(index);
            ResourceCost[] levels = new ResourceCost[Math.max(0, this.upgrades.get(UpgradeProperties.MAXIMUM_LEVEL, upgrade))];

            for (int level = 1; level <= levels.length; level++) {
                levels[level - 1] = this.createUpgradeCost(upgrade, level);
            }

            this.upgradeCosts[index] = levels;
        }

        this.upgradeCostWriteCount = this.upgradeCostColumn.getWriteCount();
    }

    private @NotNull ResourceCost createUpgradeCost(@NotNull UpgradeType upgrade, int level) {
        LevelCost levelCost = this.upgrades.get(UpgradeProperties.COST, upgrade);
        ResourceCost.Builder cost = new ResourceCost.Builder();

        for (int index = 0; index < levelCost.getCount(); index++) {
            addAmount(cost, levelCost.getKind(index), levelCost.getAmount(levelCost.getKind(index), level));
        }

        return cost.build();
    }
}
