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
 * Researches nothing: the {@link ResearchSystem} of a game without research, which the game definition registers when the mod registers none. No
 * producer researches, and every research is {@link ActionVerdict#UNSUPPORTED}. It keeps no state, and its phase does nothing.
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
    public @Nullable TechType getResearchedTech(@NotNull Unit producer) {
        return null;
    }

    /**
     * Returns the upgrade a producer researches the next level of.
     *
     * @param producer the producing unit
     * @return {@code null}: no producer researches
     */
    @Override
    public @Nullable UpgradeType getResearchedUpgrade(@NotNull Unit producer) {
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
     * Returns the ticks a producer's research takes in all, so that its progress is the share of this time that has passed.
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
     * The system without research uses nothing.
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
    }

    /**
     * Checks whether a producer may start researching a tech now, by the rules {@link #startResearch} applies. The owner of the producer is the
     * player the check is for.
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
     * Checks whether a producer may start the next level of an upgrade now, by the rules {@link #startUpgrade} applies. The owner of the producer
     * is the player the check is for.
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
     * No research advances.
     *
     * @param game the game
     */
    @Override
    public void run(@NotNull Game game) {
    }
}
