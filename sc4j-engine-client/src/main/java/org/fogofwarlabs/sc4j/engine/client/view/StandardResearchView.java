package org.fogofwarlabs.sc4j.engine.client.view;

import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.TechType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.production.ResearchSystem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Reads the research facet of a unit as the engine default {@link ResearchView}, through the game's {@link ResearchSystem}.
 */
public class StandardResearchView implements ResearchView {
    /**
     * Creates a {@link StandardResearchView} instance for a unit.
     *
     * @param game the game of the unit
     * @param unit the unit
     * @return the created {@link StandardResearchView} instance
     */
    public static @NotNull ResearchView create(@NotNull Game game, @NotNull Unit unit) {
        return new StandardResearchView(unit, game.getSystem(ResearchSystem.KEY));
    }


    private final @NotNull Unit unit;
    private final @NotNull ResearchSystem research;

    /**
     * Creates a {@link StandardResearchView} instance for a unit.
     *
     * @param unit     the unit
     * @param research the research system of the game
     */
    protected StandardResearchView(@NotNull Unit unit, @NotNull ResearchSystem research) {
        this.unit     = unit;
        this.research = research;
    }

    /**
     * @return {@code true} while the unit researches a tech or an upgrade, {@code false} otherwise
     */
    @Override
    public boolean isPresent() {
        return this.unit.findType() != null && this.research.isResearching(this.unit);
    }

    /**
     * @return the tech or upgrade type the unit researches, or {@code null} if it researches nothing
     */
    @Override
    public @Nullable ContentType findResearchedType() {
        TechType tech = this.research.findResearchedTech(this.unit);

        return tech != null ? tech : this.research.findResearchedUpgrade(this.unit);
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
