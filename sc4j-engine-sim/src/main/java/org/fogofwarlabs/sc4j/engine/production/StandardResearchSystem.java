package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.definition.PlayerProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.TechProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.UpgradeProperties;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.table.GameContent;
import org.fogofwarlabs.sc4j.engine.content.table.PlayerTable;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.TechType;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.UpgradeType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.event.EventChannel;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitRemovedEvent;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementAction;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Researches techs and upgrade levels at producers, one at a time per producer: the engine default {@link ResearchSystem}. A mod registers it under
 * {@link ResearchSystem#KEY} and lists it as a tick phase; the system declares its unit columns ({@link #declareColumns}).
 * {@snippet :
 * builder.useSystem(ResearchSystem.KEY, context -> new StandardResearchSystem())
 *        .addTickPhase(ResearchSystem.KEY);
 *}
 * <p>
 * A research starts ({@link #checkResearch}, {@link #checkUpgrade}) when the producer has an owner, is complete and researches nothing, no other
 * producer of the owner researches the same tech or upgrade ({@link ActionVerdict#BUSY}), the requirement system allows
 * {@link RequirementAction#RESEARCH_TECH} or {@link RequirementAction#RESEARCH_UPGRADE}, and the owner can pay the cost (for an upgrade, of its
 * next level, {@link UpgradeProperties#COST}), which is spent at once. The checks and the payment use the game's {@link ProductionRules}.
 * <p>
 * The producer keeps the upgrade level it researches; the time ({@link UpgradeProperties#TIME}), refund and result are those of that level. An
 * upgrade research without a kept level researches the owner's next level. A research takes at least one tick. A finished tech is researched
 * for the owner; a finished upgrade raises the owner's level to its level unless the owner has that level already or it is above the owner's
 * maximum level. Cancelling refunds the refund share of the cost ({@link #StandardResearchSystem(int)}, the whole cost by default).
 * <p>
 * Each tick a research asks before it advances ({@link ResearchAdvancingEvent}, one tick without an answer); a held research keeps its remaining
 * time. A finished research is announced after the producer researches nothing ({@link ResearchCompletedEvent}).
 * <p>
 * A producer that leaves the game ({@link UnitRemovedEvent}) loses its research and its spent cost.
 * <p>
 * Determinism contract: the phase visits the producers that are on the map ({@link Unit#isInWorld()}) and not under construction in pool order;
 * the system draws no random value and allocates nothing after it is attached. Its state is in its unit columns, which the unit pool mixes
 * into the state hash.
 */
public class StandardResearchSystem implements ResearchSystem, TickPhase {
    /**
     * The unit column holding the tech index of a producer's research plus one, {@code 0} for none.
     */
    private static final @NotNull ColumnKey<IntColumn> RESEARCH_TECH = ColumnKey.ofInt("production.research-tech", 0, ColumnReset.ON_ALLOCATE);
    /**
     * The unit column holding the upgrade index of a producer's research plus one, {@code 0} for none.
     */
    private static final @NotNull ColumnKey<IntColumn> RESEARCH_UPGRADE = ColumnKey.ofInt("production.research-upgrade", 0, ColumnReset.ON_ALLOCATE);
    /**
     * The unit column holding the ticks a producer's research still needs.
     */
    private static final @NotNull ColumnKey<IntColumn> RESEARCH_REMAINING_TIME = ColumnKey.ofInt("production.research-remaining-time", 0,
                                                                                                 ColumnReset.ON_ALLOCATE);
    /**
     * The unit column holding the upgrade level a producer researches, {@code 0} for none.
     */
    private static final @NotNull ColumnKey<IntColumn> RESEARCH_LEVEL = ColumnKey.ofInt("production.research-level", 0, ColumnReset.ON_ALLOCATE);

    /**
     * The smallest number of ticks a research takes.
     */
    private static final int MINIMUM_TIME = 1;
    /**
     * The whole in percent.
     */
    private static final int PERCENT = 100;
    /**
     * The column value of no tech, upgrade or upgrade level.
     */
    private static final int NONE = 0;

    private static <T> @NotNull T requireAttached(@Nullable T value) {
        if (value == null) {
            throw Exceptions.newIllegalStateException("The standard research system is not attached.");
        }

        return value;
    }

    private final int refundPercent;

    private @Nullable ProductionRules rules;

    private @Nullable GameContent content;
    private @Nullable TypeRegistry<TechType> techRegistry;
    private @Nullable TypeRegistry<UpgradeType> upgradeRegistry;

    private @Nullable EntityPool<Unit> units;

    private @Nullable EventChannel<ResearchAdvancingEvent> advancing;
    private @Nullable EventChannel<ResearchCompletedEvent> completed;

    private @Nullable IntColumn researchTechs;
    private @Nullable IntColumn researchUpgrades;
    private @Nullable IntColumn researchLevels;
    private @Nullable IntColumn remainingTimes;

    /**
     * Creates a {@link StandardResearchSystem} instance that refunds the whole cost of a cancelled research.
     */
    public StandardResearchSystem() {
        this(PERCENT);
    }

    /**
     * Creates a {@link StandardResearchSystem} instance.
     *
     * @param refundPercent the share of its cost a cancelled research refunds, in percent, {@code 0} up to {@code 100}
     * @throws IllegalArgumentException if the share is outside {@code 0} to {@code 100}
     */
    public StandardResearchSystem(int refundPercent) {
        this.refundPercent = StandardProductionSystem.requirePercent(refundPercent);

        this.rules = null;

        this.content         = null;
        this.techRegistry    = null;
        this.upgradeRegistry = null;

        this.units = null;

        this.advancing = null;
        this.completed = null;

        this.researchTechs    = null;
        this.researchUpgrades = null;
        this.researchLevels   = null;
        this.remainingTimes   = null;
    }

    /**
     * Checks whether a producer researches a tech or an upgrade.
     *
     * @param producer the producing unit
     * @return {@code true} if the producer researches, {@code false} otherwise
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean isResearching(@NotNull Unit producer) {
        int index = producer.getIndex();

        return requireAttached(this.researchTechs).get(index) != NONE || requireAttached(this.researchUpgrades).get(index) != NONE;
    }

    /**
     * Returns the tech a producer researches.
     *
     * @param producer the producing unit
     * @return the tech, or {@code null} if the producer researches no tech
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @Nullable TechType findResearchedTech(@NotNull Unit producer) {
        int value = requireAttached(this.researchTechs).get(producer.getIndex());

        return value != NONE ? requireAttached(this.techRegistry).get(value - 1) : null;
    }

    /**
     * Returns the upgrade a producer researches the next level of.
     *
     * @param producer the producing unit
     * @return the upgrade, or {@code null} if the producer researches no upgrade
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @Nullable UpgradeType findResearchedUpgrade(@NotNull Unit producer) {
        int value = requireAttached(this.researchUpgrades).get(producer.getIndex());

        return value != NONE ? requireAttached(this.upgradeRegistry).get(value - 1) : null;
    }

    /**
     * Returns the ticks a producer's research still needs.
     *
     * @param producer the producing unit
     * @return the remaining ticks, {@code 0} without research
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public int getResearchRemainingTime(@NotNull Unit producer) {
        return requireAttached(this.remainingTimes).get(producer.getIndex());
    }

    /**
     * Sets the ticks a producer's research still needs; the research completes in the next run of the phase once they reach {@code 0}. Changes
     * nothing for a producer that researches nothing.
     *
     * @param producer the producing unit
     * @param time     the remaining ticks, {@code 0} or more
     * @throws IllegalArgumentException if the ticks are negative
     * @throws IllegalStateException    if the system is not attached
     */
    @Override
    public void setResearchRemainingTime(@NotNull Unit producer, int time) {
        if (time < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid remaining time of a research: {0}", time);
        }

        if (this.isResearching(producer)) {
            requireAttached(this.remainingTimes).set(producer.getIndex(), time);
        }
    }

    /**
     * Returns the total ticks of a producer's research.
     * <p>
     * The time is the tech's research time or the upgrade's time of the level it researches, at least one tick.
     *
     * @param producer the producing unit
     * @return the ticks of the research, {@code 0} without research
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public int getResearchTotalTime(@NotNull Unit producer) {
        TechType tech = this.findResearchedTech(producer);
        UpgradeType upgrade = this.findResearchedUpgrade(producer);
        Player owner = producer.findOwner();

        if (tech != null) {
            return this.getResearchTime(tech);
        }

        return upgrade != null && owner != null ? this.getUpgradeTime(upgrade, this.getResearchLevel(producer, owner, upgrade)) : 0;
    }

    /**
     * Returns what researching a tech costs.
     *
     * @param tech the tech
     * @return the cost of the tech in the content
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @NotNull ResourceCost getCost(@NotNull TechType tech) {
        return requireAttached(this.rules).getCost(tech);
    }

    /**
     * Returns what researching one level of an upgrade costs.
     *
     * @param upgrade the upgrade
     * @param level   the level, at least {@code 1}
     * @return the cost of the level in the content
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @NotNull ResourceCost getCost(@NotNull UpgradeType upgrade, int level) {
        return requireAttached(this.rules).getCost(upgrade, level);
    }


    /**
     * Declares the columns this system keeps per entity; the game creates them in its pools after the columns of the game definition, in system
     * registration order. Called once per game, after every system is created and before the pools exist.
     * <p>
     * Declares the unit columns of this system: the researched tech, the researched upgrade, its level and the remaining time.
     *
     * @param registrar receives the columns
     */
    @Override
    public void declareColumns(@NotNull ColumnRegistrar registrar) {
        registrar.addColumn(Unit.KIND, RESEARCH_TECH);
        registrar.addColumn(Unit.KIND, RESEARCH_UPGRADE);
        registrar.addColumn(Unit.KIND, RESEARCH_LEVEL);
        registrar.addColumn(Unit.KIND, RESEARCH_REMAINING_TIME);
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Binds the production rules of the game ({@link ProductionRules}), the content, the channels of the research events and the unit pool with
     * this system's columns.
     *
     * @param game the game
     * @throws IllegalArgumentException if the unit pool lacks a column of this system
     */
    @Override
    public void attach(@NotNull Game game) {
        EntityPool<Unit> pool = game.getPool(Unit.KIND);

        this.rules = new ProductionRules(game);

        this.content         = game.getContent();
        this.techRegistry    = game.getContent().getDefinition().getTypes(TechType.KIND);
        this.upgradeRegistry = game.getContent().getDefinition().getTypes(UpgradeType.KIND);

        this.units = pool;

        this.advancing = game.getEvents().getChannel(ResearchAdvancingEvent.TYPE);
        this.completed = game.getEvents().getChannel(ResearchCompletedEvent.TYPE);

        this.researchTechs    = pool.getColumn(RESEARCH_TECH);
        this.researchUpgrades = pool.getColumn(RESEARCH_UPGRADE);
        this.researchLevels   = pool.getColumn(RESEARCH_LEVEL);
        this.remainingTimes   = pool.getColumn(RESEARCH_REMAINING_TIME);

        game.getEvents().addListener(UnitRemovedEvent.TYPE, this::onUnitRemoved);
    }

    /**
     * Checks whether a producer may start researching a tech for its owner, by the rules {@link #startResearch} applies.
     * <p>
     * In this order: the producer has an owner, is complete and researches nothing, no other producer of the owner researches the tech
     * ({@link ActionVerdict#BUSY}), the requirement, the cost.
     *
     * @param producer the producing unit
     * @param tech     the tech
     * @return {@link ActionVerdict#ALLOWED} if the research would start, else why not
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @NotNull ActionVerdict checkResearch(@NotNull Unit producer, @NotNull TechType tech) {
        ProductionRules attachedRules = requireAttached(this.rules);
        Player owner = producer.findOwner();
        ActionVerdict verdict = this.checkProducer(producer, owner);
        int techIndex = requireAttached(this.techRegistry).indexOf(tech);

        if (verdict.isAllowed() && owner != null && this.isResearchedBy(owner, requireAttached(this.researchTechs), techIndex)) {
            verdict = ActionVerdict.BUSY;
        }

        if (verdict.isAllowed() && owner != null) {
            verdict = attachedRules.checkRequirement(RequirementAction.RESEARCH_TECH, tech, owner, producer);
        }

        if (verdict.isAllowed() && owner != null) {
            verdict = attachedRules.checkCost(owner, attachedRules.getCost(tech));
        }

        return verdict;
    }

    /**
     * Checks whether a producer may start the next level of an upgrade for its owner, by the rules {@link #startUpgrade} applies.
     * <p>
     * In this order: the producer has an owner, is complete and researches nothing, no other producer of the owner researches the upgrade
     * ({@link ActionVerdict#BUSY}), the requirement, the cost of the next level.
     *
     * @param producer the producing unit
     * @param upgrade  the upgrade
     * @return {@link ActionVerdict#ALLOWED} if the upgrade would start, else why not
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @NotNull ActionVerdict checkUpgrade(@NotNull Unit producer, @NotNull UpgradeType upgrade) {
        ProductionRules attachedRules = requireAttached(this.rules);
        Player owner = producer.findOwner();
        ActionVerdict verdict = this.checkProducer(producer, owner);
        int upgradeIndex = requireAttached(this.upgradeRegistry).indexOf(upgrade);

        if (verdict.isAllowed() && owner != null && this.isResearchedBy(owner, requireAttached(this.researchUpgrades), upgradeIndex)) {
            verdict = ActionVerdict.BUSY;
        }

        if (verdict.isAllowed() && owner != null) {
            verdict = attachedRules.checkRequirement(RequirementAction.RESEARCH_UPGRADE, upgrade, owner, producer);
        }

        if (verdict.isAllowed() && owner != null) {
            verdict = attachedRules.checkCost(owner, attachedRules.getCost(upgrade, this.getLevel(owner, upgrade) + 1));
        }

        return verdict;
    }

    /**
     * Starts researching a tech at a producer after checking it ({@link #checkResearch}) and spending its cost.
     *
     * @param producer the producing unit
     * @param tech     the tech
     * @return {@link ActionVerdict#ALLOWED} if the research started, else why not, and nothing changed
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @NotNull ActionVerdict startResearch(@NotNull Unit producer, @NotNull TechType tech) {
        ActionVerdict verdict = this.checkResearch(producer, tech);
        Player owner = producer.findOwner();

        if (!verdict.isAllowed() || owner == null) {
            return verdict;
        }

        ProductionRules attachedRules = requireAttached(this.rules);
        int index = producer.getIndex();

        attachedRules.spend(owner, attachedRules.getCost(tech));

        requireAttached(this.researchTechs).set(index, requireAttached(this.techRegistry).indexOf(tech) + 1);
        requireAttached(this.remainingTimes).set(index, this.getResearchTime(tech));

        return verdict;
    }

    /**
     * Starts the next level of an upgrade at a producer after checking it ({@link #checkUpgrade}) and spending its cost.
     *
     * @param producer the producing unit
     * @param upgrade  the upgrade
     * @return {@link ActionVerdict#ALLOWED} if the upgrade started, else why not, and nothing changed
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public @NotNull ActionVerdict startUpgrade(@NotNull Unit producer, @NotNull UpgradeType upgrade) {
        ActionVerdict verdict = this.checkUpgrade(producer, upgrade);
        Player owner = producer.findOwner();

        if (!verdict.isAllowed() || owner == null) {
            return verdict;
        }

        ProductionRules attachedRules = requireAttached(this.rules);
        int level = this.getLevel(owner, upgrade) + 1;
        int index = producer.getIndex();

        attachedRules.spend(owner, attachedRules.getCost(upgrade, level));

        requireAttached(this.researchUpgrades).set(index, requireAttached(this.upgradeRegistry).indexOf(upgrade) + 1);
        requireAttached(this.researchLevels).set(index, level);
        requireAttached(this.remainingTimes).set(index, this.getUpgradeTime(upgrade, level));

        return verdict;
    }

    /**
     * Cancels the research of a producer.
     * <p>
     * Refunds the refund share of the research's cost; for an upgrade, the cost of the level it researches.
     *
     * @param producer the producing unit
     * @return {@code true} if a research was cancelled, {@code false} if the producer researches nothing
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean cancelResearch(@NotNull Unit producer) {
        TechType tech = this.findResearchedTech(producer);
        UpgradeType upgrade = this.findResearchedUpgrade(producer);
        Player owner = producer.findOwner();

        if (tech == null && upgrade == null) {
            return false;
        }

        ProductionRules attachedRules = requireAttached(this.rules);

        if (owner != null && tech != null) {
            attachedRules.refund(owner, attachedRules.getCost(tech), this.refundPercent);
        } else if (owner != null && upgrade != null) {
            attachedRules.refund(owner, attachedRules.getCost(upgrade, this.getResearchLevel(producer, owner, upgrade)), this.refundPercent);
        }

        this.clearResearch(producer.getIndex());

        return true;
    }

    /**
     * Ends the research of the unit; its spent cost is lost.
     *
     * @param event the event of the removed unit
     * @throws IllegalStateException if the system is not attached
     */
    protected void onUnitRemoved(@NotNull UnitRemovedEvent event) {
        Unit unit = event.getUnit();

        this.clearResearch(unit.getIndex());
    }

    /**
     * Runs this phase of the current tick.
     * <p>
     * Advances the research of every unit on the map that is not under construction, in pool order.
     *
     * @param game the game
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void run(@NotNull Game game) {
        EntityPool<Unit> pool = requireAttached(this.units);

        for (Unit producer = pool.findFirstUsed(); producer != null; producer = pool.findNextUsed(producer)) {
            if (producer.isInWorld() && producer.getLifecycleState() != UnitLifecycleState.UNDER_CONSTRUCTION) {
                this.updateResearch(producer);
            }
        }
    }

    private void updateResearch(@NotNull Unit producer) {
        int index = producer.getIndex();
        Player owner = producer.findOwner();
        IntColumn remaining = requireAttached(this.remainingTimes);

        if (owner == null || !this.isResearching(producer)) {
            return;
        }

        int amount = this.askAdvance(producer);

        if (amount < 0) {
            return;
        }

        remaining.set(index, Math.max(0, remaining.get(index) - amount));

        if (remaining.get(index) > 0) {
            return;
        }

        GameContent attachedContent = requireAttached(this.content);
        TechType tech = this.findResearchedTech(producer);
        UpgradeType upgrade = this.findResearchedUpgrade(producer);
        int level = 1;

        if (tech != null) {
            attachedContent.getPlayerTable(TechType.KIND).set(PlayerProperties.TECH_RESEARCHED, owner, tech, true);
        } else if (upgrade != null) {
            PlayerTable<UpgradeType> levels = attachedContent.getPlayerTable(UpgradeType.KIND);
            int researched = this.getResearchLevel(producer, owner, upgrade);
            boolean reached = levels.get(PlayerProperties.UPGRADE_LEVEL, owner, upgrade) >= researched;

            if (!reached && researched <= levels.get(PlayerProperties.MAXIMUM_UPGRADE_LEVEL, owner, upgrade)) {
                levels.set(PlayerProperties.UPGRADE_LEVEL, owner, upgrade, researched);
            }

            level = levels.get(PlayerProperties.UPGRADE_LEVEL, owner, upgrade);
        }

        this.clearResearch(index);

        EventChannel<ResearchCompletedEvent> channel = requireAttached(this.completed);

        if (channel.isListened() && (tech != null || upgrade != null)) {
            ResearchCompletedEvent event = channel.prepare();

            event.set(producer, owner, tech != null ? tech : upgrade, level);
            channel.publish(event);
        }
    }

    /**
     * Asks the listeners how many ticks the research of a producer advances by; one tick without an enabled listener.
     *
     * @return the ticks, or {@code -1} if a listener holds the research
     */
    private int askAdvance(@NotNull Unit producer) {
        EventChannel<ResearchAdvancingEvent> channel = requireAttached(this.advancing);

        if (!channel.isListened()) {
            return 1;
        }

        ResearchAdvancingEvent event = channel.prepare();

        event.reset(producer, 1);
        channel.publish(event);

        return event.isCancelled() ? -1 : event.getAmount();
    }

    /**
     * Checks that a producer may research at all: it has an owner, is complete and researches nothing.
     */
    private @NotNull ActionVerdict checkProducer(@NotNull Unit producer, @Nullable Player owner) {
        if (owner == null) {
            return ActionVerdict.NOT_OWNED;
        }

        if (!producer.isComplete()) {
            return ActionVerdict.NOT_COMPLETE;
        }

        return this.isResearching(producer) ? ActionVerdict.BUSY : ActionVerdict.ALLOWED;
    }

    /**
     * Checks whether a producer of a player researches the tech or upgrade of a registry index, read from the research column of its kind.
     */
    private boolean isResearchedBy(@NotNull Player owner, @NotNull IntColumn researches, int typeIndex) {
        if (typeIndex == TypeRegistry.NO_INDEX) {
            return false;
        }

        EntityPool<Unit> pool = requireAttached(this.units);

        for (Unit unit = pool.findFirstUsed(); unit != null; unit = pool.findNextUsed(unit)) {
            if (unit.findOwner() == owner && researches.get(unit.getIndex()) == typeIndex + 1) {
                return true;
            }
        }

        return false;
    }

    private void clearResearch(int index) {
        requireAttached(this.researchTechs).set(index, NONE);
        requireAttached(this.researchUpgrades).set(index, NONE);
        requireAttached(this.researchLevels).set(index, NONE);
        requireAttached(this.remainingTimes).set(index, 0);
    }

    private int getLevel(@NotNull Player owner, @NotNull UpgradeType upgrade) {
        return requireAttached(this.content).getPlayerTable(UpgradeType.KIND).get(PlayerProperties.UPGRADE_LEVEL, owner, upgrade);
    }

    /**
     * Returns the upgrade level a producer researches: the level kept when its research started, else the owner's next level.
     */
    private int getResearchLevel(@NotNull Unit producer, @NotNull Player owner, @NotNull UpgradeType upgrade) {
        int level = requireAttached(this.researchLevels).get(producer.getIndex());

        return level != NONE ? level : this.getLevel(owner, upgrade) + 1;
    }

    private int getResearchTime(@NotNull TechType tech) {
        TypeTable<TechType> techs = requireAttached(this.content).getTable(TechType.KIND);

        return Math.max(MINIMUM_TIME, techs.get(TechProperties.RESEARCH_TIME, tech));
    }

    private int getUpgradeTime(@NotNull UpgradeType upgrade, int level) {
        TypeTable<UpgradeType> upgrades = requireAttached(this.content).getTable(UpgradeType.KIND);

        return Math.max(MINIMUM_TIME, upgrades.get(UpgradeProperties.TIME, upgrade).getValue(level));
    }
}
