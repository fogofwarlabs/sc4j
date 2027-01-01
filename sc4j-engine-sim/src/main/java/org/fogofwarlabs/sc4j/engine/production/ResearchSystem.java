package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.type.TechType;
import org.fogofwarlabs.sc4j.engine.content.type.UpgradeType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Researches techs and upgrade levels at producing units, one research at a time per producer. Commands and computer players start and cancel
 * research through the player actions ({@link PlayerActions}), which pass the request of the action
 * ({@link #startResearch(ActionRequest, Unit, TechType)}, {@link #startUpgrade(ActionRequest, Unit, UpgradeType)},
 * {@link #cancelResearch(ActionRequest, Unit)}). The system's tick phase advances the research and, when it completes, marks the tech
 * researched or raises the upgrade level for the producer's owner.
 * <p>
 * {@link #checkResearch} and {@link #checkUpgrade} hold the start rules that {@link #startResearch(Unit, TechType)} and
 * {@link #startUpgrade(Unit, UpgradeType)} apply. A game without a research system gets {@link NoResearch}.
 * <p>
 * Determinism contract: a start checks the research, then spends its cost, and changes nothing when the check fails;
 * {@link #cancelResearch(Unit)} refunds the implementation's documented share; an operation with a preview request changes nothing; the
 * operations draw no random value and allocate nothing. The queries and checks change nothing.
 * <p>
 * The engine default ({@link StandardResearchSystem}) is also a {@link TickPhase} that the mod lists by the system's key. A game that runs this
 * step inside the sequence of another system implements the interface alone and calls its implementation from there.
 * <p>
 * Events: an implementation announces each finished research ({@link ResearchCompletedEvent}). An implementation that advances research by ticks
 * asks before each advance ({@link ResearchAdvancingEvent}).
 * <p>
 * Units off the map ({@link Unit#isInWorld()}) do not advance their research.
 */
public interface ResearchSystem extends GameSystem {
    /**
     * The key of the research system.
     */
    @NotNull SystemKey<ResearchSystem> KEY = SystemKey.of("research", ResearchSystem.class, NoResearch::new);

    /**
     * Checks whether a producer researches a tech or an upgrade.
     *
     * @param producer the producing unit
     * @return {@code true} if the producer researches, {@code false} otherwise
     */
    boolean isResearching(@NotNull Unit producer);

    /**
     * Returns the tech a producer researches.
     *
     * @param producer the producing unit
     * @return the tech, or {@code null} if the producer researches no tech
     */
    @Nullable TechType findResearchedTech(@NotNull Unit producer);

    /**
     * Returns the upgrade a producer researches the next level of.
     *
     * @param producer the producing unit
     * @return the upgrade, or {@code null} if the producer researches no upgrade
     */
    @Nullable UpgradeType findResearchedUpgrade(@NotNull Unit producer);

    /**
     * Returns the ticks a producer's research still needs.
     *
     * @param producer the producing unit
     * @return the remaining ticks, {@code 0} without research
     */
    int getResearchRemainingTime(@NotNull Unit producer);

    /**
     * Sets the ticks a producer's research still needs. Changes nothing for a producer that researches nothing. An implementation that keeps no
     * remaining time throws {@link UnsupportedOperationException}.
     *
     * @param producer the producing unit
     * @param time     the remaining ticks, {@code 0} or more
     * @throws IllegalArgumentException      if the ticks are negative
     * @throws UnsupportedOperationException if the implementation keeps no remaining time
     */
    void setResearchRemainingTime(@NotNull Unit producer, int time);

    /**
     * Returns the total ticks of a producer's research.
     *
     * @param producer the producing unit
     * @return the ticks of the research, {@code 0} without research
     */
    int getResearchTotalTime(@NotNull Unit producer);

    /**
     * Returns what researching a tech costs.
     *
     * @param tech the tech
     * @return the cost
     */
    @NotNull ResourceCost getCost(@NotNull TechType tech);

    /**
     * Returns what researching one level of an upgrade costs.
     *
     * @param upgrade the upgrade
     * @param level   the level, at least {@code 1}
     * @return the cost
     */
    @NotNull ResourceCost getCost(@NotNull UpgradeType upgrade, int level);


    /**
     * Checks whether a producer may start researching a tech for its owner, by the rules {@link #startResearch} applies.
     *
     * @param producer the producing unit
     * @param tech     the tech
     * @return {@link ActionVerdict#ALLOWED} if the research would start, else why not
     */
    @NotNull ActionVerdict checkResearch(@NotNull Unit producer, @NotNull TechType tech);

    /**
     * Checks whether a producer may start the next level of an upgrade for its owner, by the rules {@link #startUpgrade} applies.
     *
     * @param producer the producing unit
     * @param upgrade  the upgrade
     * @return {@link ActionVerdict#ALLOWED} if the upgrade would start, else why not
     */
    @NotNull ActionVerdict checkUpgrade(@NotNull Unit producer, @NotNull UpgradeType upgrade);

    /**
     * Starts researching a tech at a producer after checking it ({@link #checkResearch}) and spending its cost.
     *
     * @param producer the producing unit
     * @param tech     the tech
     * @return {@link ActionVerdict#ALLOWED} if the research started, else why not, and nothing changed
     */
    @NotNull ActionVerdict startResearch(@NotNull Unit producer, @NotNull TechType tech);

    /**
     * Starts researching a tech at a producer for the request of an action ({@link PlayerActions#research}),
     * which has checked that the request's player owns the producer. A preview request ({@link ActionRequest#isPreview()}) is only checked and
     * changes nothing. A game whose research rules depend on the command that carries the request overrides this method.
     * <p>
     * The default checks a preview ({@link #checkResearch}) and starts the research of an executing request ({@link #startResearch(Unit, TechType)}).
     *
     * @param request  the request of the action: the issuing player, the command that carries it and whether it is a preview
     * @param producer the producing unit
     * @param tech     the tech
     * @return {@link ActionVerdict#ALLOWED} if the research started (or would start, for a preview), else why not, and nothing changed
     */
    default @NotNull ActionVerdict startResearch(@NotNull ActionRequest request, @NotNull Unit producer, @NotNull TechType tech) {
        return request.isPreview() ? this.checkResearch(producer, tech) : this.startResearch(producer, tech);
    }

    /**
     * Starts the next level of an upgrade at a producer after checking it ({@link #checkUpgrade}) and spending its cost.
     *
     * @param producer the producing unit
     * @param upgrade  the upgrade
     * @return {@link ActionVerdict#ALLOWED} if the upgrade started, else why not, and nothing changed
     */
    @NotNull ActionVerdict startUpgrade(@NotNull Unit producer, @NotNull UpgradeType upgrade);

    /**
     * Starts the next level of an upgrade at a producer for the request of an action
     * ({@link PlayerActions#upgrade}), which has checked that the request's player owns the producer. A preview
     * request ({@link ActionRequest#isPreview()}) is only checked and changes nothing. A game whose research rules depend on the command that
     * carries the request overrides this method.
     * <p>
     * The default checks a preview ({@link #checkUpgrade}) and starts the upgrade of an executing request ({@link #startUpgrade(Unit, UpgradeType)}).
     *
     * @param request  the request of the action: the issuing player, the command that carries it and whether it is a preview
     * @param producer the producing unit
     * @param upgrade  the upgrade
     * @return {@link ActionVerdict#ALLOWED} if the upgrade started (or would start, for a preview), else why not, and nothing changed
     */
    default @NotNull ActionVerdict startUpgrade(@NotNull ActionRequest request, @NotNull Unit producer, @NotNull UpgradeType upgrade) {
        return request.isPreview() ? this.checkUpgrade(producer, upgrade) : this.startUpgrade(producer, upgrade);
    }

    /**
     * Cancels the research of a producer.
     *
     * @param producer the producing unit
     * @return {@code true} if a research was cancelled, {@code false} if the producer researches nothing
     */
    boolean cancelResearch(@NotNull Unit producer);

    /**
     * Cancels the research of a producer, a tech or an upgrade, for the request of an action
     * ({@link PlayerActions#cancelResearch}), which has checked that the request's player owns the producer. A
     * preview request ({@link ActionRequest#isPreview()}) is only checked and changes nothing. A game whose research rules depend on the command
     * that carries the request overrides this method.
     * <p>
     * The default answers a preview by whether the producer researches ({@link #isResearching}) and cancels the research of an executing request
     * ({@link #cancelResearch(Unit)}).
     *
     * @param request  the request of the action: the issuing player, the command that carries it and whether it is a preview
     * @param producer the producing unit
     * @return {@link ActionVerdict#ALLOWED} if the research was cancelled (or would be), {@link ActionVerdict#INVALID_TARGET} if none runs, else why not
     */
    default @NotNull ActionVerdict cancelResearch(@NotNull ActionRequest request, @NotNull Unit producer) {
        if (request.isPreview()) {
            return this.isResearching(producer) ? ActionVerdict.ALLOWED : ActionVerdict.INVALID_TARGET;
        }

        return this.cancelResearch(producer) ? ActionVerdict.ALLOWED : ActionVerdict.INVALID_TARGET;
    }
}
