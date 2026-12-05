package org.fogofwarlabs.sc4j.engine.client.view;

import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.TechType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.production.ResearchSystem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Reads the research of one engine unit through the game's {@link ResearchSystem}: the engine default {@link ResearchView}. The progress comes
 * from the research's remaining and total time.
 */
final class StandardResearchView implements ResearchView {
    /**
     * Creates the research facet of a unit: a {@link StandardResearchView} instance over the game's research system.
     *
     * @param game the game of the unit
     * @param unit the unit
     * @return the created {@link StandardResearchView} instance
     */
    static @NotNull ResearchView create(@NotNull Game game, @NotNull Unit unit) {
        return new StandardResearchView(unit, game.getSystem(ResearchSystem.KEY));
    }


    private final @NotNull Unit unit;
    private final @NotNull ResearchSystem research;

    private StandardResearchView(@NotNull Unit unit, @NotNull ResearchSystem research) {
        this.unit     = unit;
        this.research = research;
    }

    /**
     * @return {@code true} while the unit researches a tech or an upgrade, {@code false} otherwise
     */
    @Override
    public boolean isPresent() {
        return this.unit.getType() != null && this.research.isResearching(this.unit);
    }

    /**
     * @return the tech or upgrade type the unit researches, or {@code null} if it researches nothing
     */
    @Override
    public @Nullable ContentType getResearchedType() {
        TechType tech = this.research.getResearchedTech(this.unit);

        return tech != null ? tech : this.research.getResearchedUpgrade(this.unit);
    }

    /**
     * @return how far the research is, from {@code 0} (just started) to {@code 1} (done)
     */
    @Override
    public float getProgress() {
        int totalTime = this.research.getResearchTotalTime(this.unit);

        if (totalTime <= 0) {
            return 0;
        }

        int remaining = Math.min(this.research.getResearchRemainingTime(this.unit), totalTime);

        return (float) (totalTime - remaining) / totalTime;
    }
}
