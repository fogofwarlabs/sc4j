package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.type.TechType;
import org.fogofwarlabs.sc4j.engine.content.type.UpgradeType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Implements {@link ResearchSystem} for a game without research: no producer researches and every research is
 * {@link ActionVerdict#UNSUPPORTED}. Keeps no state; its phase does nothing.
 */
public final class NoResearch implements ResearchSystem, TickPhase {
    /**
     * Creates a {@link NoResearch} instance.
     */
    public NoResearch() {
    }

    /**
     * Checks whether a producer researches a tech or an upgrade.
     *
     * @param producer the producing unit
     * @return {@code false}: no producer researches
     */
    @Override
    public boolean isResearching(@NotNull Unit producer) {
        return false;
    }

    /**
     * Returns the tech a producer researches.
     *
     * @param producer the producing unit
     * @return {@code null}: no producer researches
     */
    @Override
    public @Nullable TechType findResearchedTech(@NotNull Unit producer) {
        return null;
    }

    /**
     * Returns the upgrade a producer researches the next level of.
     *
     * @param producer the producing unit
     * @return {@code null}: no producer researches
     */
    @Override
    public @Nullable UpgradeType findResearchedUpgrade(@NotNull Unit producer) {
        return null;
    }

    /**
     * Returns the ticks a producer's research still needs.
     *
     * @param producer the producing unit
     * @return {@code 0}: no producer researches
     */
    @Override
    public int getResearchRemainingTime(@NotNull Unit producer) {
        return 0;
    }

    /**
     * Sets the ticks a producer's research still needs.
     * <p>
     * Does nothing: no unit researches.
     *
     * @param producer the producing unit
     * @param time     the remaining ticks, {@code 0} or more
     */
    @Override
    public void setResearchRemainingTime(@NotNull Unit producer, int time) {
    }

    /**
     * Returns the total ticks of a producer's research.
     *
     * @param producer the producing unit
     * @return {@code 0}: no producer researches
     */
    @Override
    public int getResearchTotalTime(@NotNull Unit producer) {
        return 0;
    }

    /**
     * Returns what researching a tech costs.
     *
     * @param tech the tech
     * @return {@link ResourceCost#NONE}: nothing is researched
     */
    @Override
    public @NotNull ResourceCost getCost(@NotNull TechType tech) {
        return ResourceCost.NONE;
    }

    /**
     * Returns what researching one level of an upgrade costs.
     *
     * @param upgrade the upgrade
     * @param level   the level, at least {@code 1}
     * @return {@link ResourceCost#NONE}: nothing is researched
     */
    @Override
    public @NotNull ResourceCost getCost(@NotNull UpgradeType upgrade, int level) {
        return ResourceCost.NONE;
    }


    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Uses nothing.
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
    }

    /**
     * Checks whether a producer may start researching a tech for its owner, by the rules {@link #startResearch} applies.
     *
     * @param producer the producing unit
     * @param tech     the tech
     * @return {@link ActionVerdict#UNSUPPORTED}: nothing is researched
     */
    @Override
    public @NotNull ActionVerdict checkResearch(@NotNull Unit producer, @NotNull TechType tech) {
        return ActionVerdict.UNSUPPORTED;
    }

    /**
     * Checks whether a producer may start the next level of an upgrade for its owner, by the rules {@link #startUpgrade} applies.
     *
     * @param producer the producing unit
     * @param upgrade  the upgrade
     * @return {@link ActionVerdict#UNSUPPORTED}: nothing is researched
     */
    @Override
    public @NotNull ActionVerdict checkUpgrade(@NotNull Unit producer, @NotNull UpgradeType upgrade) {
        return ActionVerdict.UNSUPPORTED;
    }

    /**
     * Starts researching a tech at a producer after checking it ({@link #checkResearch}) and spending its cost.
     *
     * @param producer the producing unit
     * @param tech     the tech
     * @return {@link ActionVerdict#UNSUPPORTED}: nothing is researched
     */
    @Override
    public @NotNull ActionVerdict startResearch(@NotNull Unit producer, @NotNull TechType tech) {
        return ActionVerdict.UNSUPPORTED;
    }

    /**
     * Starts the next level of an upgrade at a producer after checking it ({@link #checkUpgrade}) and spending its cost.
     *
     * @param producer the producing unit
     * @param upgrade  the upgrade
     * @return {@link ActionVerdict#UNSUPPORTED}: nothing is researched
     */
    @Override
    public @NotNull ActionVerdict startUpgrade(@NotNull Unit producer, @NotNull UpgradeType upgrade) {
        return ActionVerdict.UNSUPPORTED;
    }

    /**
     * Cancels the research of a producer.
     *
     * @param producer the producing unit
     * @return {@code false}: no producer researches
     */
    @Override
    public boolean cancelResearch(@NotNull Unit producer) {
        return false;
    }

    /**
     * Runs this phase of the current tick.
     * <p>
     * Does nothing.
     *
     * @param game the game
     */
    @Override
    public void run(@NotNull Game game) {
    }
}
