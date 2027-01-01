package org.fogofwarlabs.sc4j.engine.client.view;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.production.ConstructionSystem;
import org.jetbrains.annotations.NotNull;

/**
 * Reads the construction facet of a unit as the engine default {@link ConstructionView}, through the game's {@link ConstructionSystem}.
 */
public class StandardConstructionView implements ConstructionView {
    /**
     * Creates a {@link StandardConstructionView} instance for a unit.
     *
     * @param game the game of the unit
     * @param unit the unit
     * @return the created {@link StandardConstructionView} instance
     */
    public static @NotNull ConstructionView create(@NotNull Game game, @NotNull Unit unit) {
        return new StandardConstructionView(unit, game.getSystem(ConstructionSystem.KEY));
    }


    private final @NotNull Unit unit;
    private final @NotNull ConstructionSystem construction;

    /**
     * Creates a {@link StandardConstructionView} instance for a unit.
     *
     * @param unit         the unit
     * @param construction the construction system of the game
     */
    protected StandardConstructionView(@NotNull Unit unit, @NotNull ConstructionSystem construction) {
        this.unit         = unit;
        this.construction = construction;
    }

    /**
     * @return {@code true} while the unit is under construction, {@code false} otherwise
     */
    @Override
    public boolean isPresent() {
        return this.unit.findType() != null && this.unit.getLifecycleState() == UnitLifecycleState.UNDER_CONSTRUCTION;
    }

    /**
     * @return how far the construction is, from {@code 0} (just placed) to {@code 1} (complete)
     */
    @Override
    public float getProgress() {
        int totalTime = this.construction.getConstructionTotalTime(this.unit);

        if (totalTime <= 0) {
            return 0;
        }

        int remaining = Math.min(this.construction.getConstructionRemainingTime(this.unit), totalTime);

        return (float) (totalTime - remaining) / totalTime;
    }
}
