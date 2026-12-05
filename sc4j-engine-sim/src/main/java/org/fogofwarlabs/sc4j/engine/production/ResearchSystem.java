package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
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
 * research through the player actions ({@link org.fogofwarlabs.sc4j.engine.action.PlayerActions}), which hand the system the request of the
 * action ({@link #startResearch(ActionRequest, Unit, TechType)}, {@link #startUpgrade(ActionRequest, Unit, UpgradeType)},
 * {@link #cancelResearch(ActionRequest, Unit)}), so a game whose research rules depend on the command that carries it applies them there; the
 * system's tick phase advances the research and, when it is done, marks the tech researched or raises the upgrade level for the producer's owner.
 * <p>
 * Whether a research may start is one check per kind ({@link #checkResearch}, {@link #checkUpgrade}), which the starts apply
 * ({@link #startResearch(Unit, TechType)}, {@link #startUpgrade(Unit, UpgradeType)}); the client and the computer players read it through the
 * player actions, as the preview of {@link #startResearch(ActionRequest, Unit, TechType)} and
 * {@link #startUpgrade(ActionRequest, Unit, UpgradeType)}, which a game whose research rules depend on the command overrides. A game without
 * research system gets {@link NoResearch}, under which nothing is researched.
 * <p>
 * Determinism contract: a start checks the research and spends its cost in that order and changes nothing when the check fails;
 * {@link #cancelResearch(Unit)} refunds in the implementation's documented share; an operation with a preview request changes nothing; the
 * operations draw no random value and allocate nothing. The queries and checks change nothing.
 * <p>
 * The interface does not force a tick phase: the standard implementation is also a {@link TickPhase} that the mod lists by the system's key
 * (the default), and a game that runs this step inside its own sequence of another system implements the interface alone and calls its own
 * implementation where its sequence needs it.
 */
public interface ResearchSystem extends GameSystem {
    /**
     * The key of the research system.
     */
    @NotNull SystemKey<ResearchSystem> KEY = SystemKey.of("research", ResearchSystem.class);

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
    @Nullable TechType getResearchedTech(@NotNull Unit producer);

    /**
     * Returns the upgrade a producer researches the next level of.
     *
     * @param producer the producing unit
     * @return the upgrade, or {@code null} if the producer researches no upgrade
     */
    @Nullable UpgradeType getResearchedUpgrade(@NotNull Unit producer);

    /**
     * Returns the ticks a producer's research still needs.
     *
     * @param producer the producing unit
     * @return the remaining ticks, {@code 0} without research
     */
    int getResearchRemainingTime(@NotNull Unit producer);

    /**
     * Returns the ticks a producer's research takes in all, so that its progress is the share of this time that has passed.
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
     * Checks whether a producer may start researching a tech now, by the rules {@link #startResearch} applies. The owner of the producer is the
     * player the check is for.
     *
     * @param producer the producing unit
     * @param tech     the tech
     * @return {@link ActionVerdict#ALLOWED} if the research would start, else why not
     */
    @NotNull ActionVerdict checkResearch(@NotNull Unit producer, @NotNull TechType tech);

    /**
     * Checks whether a producer may start the next level of an upgrade now, by the rules {@link #startUpgrade} applies. The owner of the producer
     * is the player the check is for.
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
     * Starts researching a tech at a producer for the request of an action: the research of the player actions
     * ({@link org.fogofwarlabs.sc4j.engine.action.PlayerActions#research}), which checked before that the request's player owns the producer. A
     * preview request ({@link ActionRequest#isPreview()}) is only checked and changes nothing; the player actions check a research with it. A game
     * whose research rules depend on the command that carries the request, such as its own command checks, overrides this form.
     * <p>
     * The default checks a preview ({@link #checkResearch}) and starts the research of an executing request ({@link #startResearch(Unit, TechType)}),
     * whatever command carries it.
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
     * Starts the next level of an upgrade at a producer for the request of an action: the upgrade of the player actions
     * ({@link org.fogofwarlabs.sc4j.engine.action.PlayerActions#upgrade}), which checked before that the request's player owns the producer. A
     * preview request ({@link ActionRequest#isPreview()}) is only checked and changes nothing; the player actions check an upgrade with it. A game
     * whose research rules depend on the command that carries the request, such as its own command checks, overrides this form.
     * <p>
     * The default checks a preview ({@link #checkUpgrade}) and starts the upgrade of an executing request ({@link #startUpgrade(Unit, UpgradeType)}),
     * whatever command carries it.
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
     * Cancels the research of a producer, a tech or an upgrade, for the request of an action: the research cancel of the player actions
     * ({@link org.fogofwarlabs.sc4j.engine.action.PlayerActions#cancelResearch}), which checked before that the request's player owns the
     * producer. A preview request ({@link ActionRequest#isPreview()}) is only checked and changes nothing. A game whose research rules depend on
     * the command that carries the request, such as separate commands for a tech and an upgrade, overrides this form.
     * <p>
     * The default answers a preview by whether the producer researches ({@link #isResearching}) and cancels the research of an executing request
     * ({@link #cancelResearch(Unit)}), whatever command carries it.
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
