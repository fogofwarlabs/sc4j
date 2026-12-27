package org.fogofwarlabs.sc4j.engine.trigger.action;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.map.WorldRegion;
import org.fogofwarlabs.sc4j.engine.trigger.*;
import org.jetbrains.annotations.NotNull;

/**
 * Centers a movable region on the first unit in pool order that a filter names ({@link TriggerUnitFilter#findFirst},
 * {@link TriggerRegions#move}). The filter's own region is read before the move. It does nothing when the filter names no unit, and always
 * finishes.
 */
public final class MoveRegionAction implements TriggerAction {
    private final @NotNull WorldRegion region;
    private final @NotNull TriggerUnitFilter units;

    /**
     * Creates a {@link MoveRegionAction} instance.
     *
     * @param region the region the action moves, one the game moves ({@link TriggerRegions#isMovable})
     * @param units  the filter that names the unit the region is centered on
     */
    public MoveRegionAction(@NotNull WorldRegion region, @NotNull TriggerUnitFilter units) {
        this.region = region;
        this.units  = units;
    }

    /**
     * @return the region the action moves
     */
    public @NotNull WorldRegion getRegion() {
        return this.region;
    }

    /**
     * @return the filter that names the unit the region is centered on
     */
    public @NotNull TriggerUnitFilter getUnits() {
        return this.units;
    }


    /**
     * Runs the action for the player whose triggers run.
     * <p>
     * Centers the region on the first unit the filter names.
     *
     * @param context the context of the evaluation
     * @param trigger the running trigger
     * @return {@code true}: the action finishes
     * @throws IllegalStateException    if the context has no regions
     * @throws IllegalArgumentException if the game does not move the region
     */
    @Override
    public boolean execute(@NotNull TriggerContext context, @NotNull RunningTrigger trigger) {
        TriggerRegions regions = context.requireRegions();
        Unit unit = this.units.findFirst(context);

        if (unit != null) {
            Unit outermost = unit.findOutermostContainer();
            Unit placed = outermost != null ? outermost : unit;

            regions.move(this.region, placed.getPositionX(), placed.getPositionY());
        }

        return true;
    }
}
