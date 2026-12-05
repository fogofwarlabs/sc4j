package org.fogofwarlabs.sc4j.engine.client.view;

import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.economy.HarvestSystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Reads the resources of one engine unit through the game's {@link HarvestSystem}: the engine default {@link ResourceView}.
 */
final class StandardResourceView implements ResourceView {
    /**
     * Creates the resource facet of a unit: a {@link StandardResourceView} instance over the game's harvest system.
     *
     * @param game the game of the unit
     * @param unit the unit
     * @return the created {@link StandardResourceView} instance, or {@code null} for a game without harvest system
     */
    static @Nullable ResourceView create(@NotNull Game game, @NotNull Unit unit) {
        HarvestSystem harvest = game.findSystem(HarvestSystem.KEY);

        return harvest != null ? new StandardResourceView(unit, harvest) : null;
    }


    private final @NotNull Unit unit;
    private final @NotNull HarvestSystem harvest;

    private StandardResourceView(@NotNull Unit unit, @NotNull HarvestSystem harvest) {
        this.unit    = unit;
        this.harvest = harvest;
    }

    /**
     * @return {@code true} while the unit holds or carries resources, {@code false} otherwise
     */
    @Override
    public boolean isPresent() {
        return this.unit.getType() != null && (this.getHeldAmount() > 0 || this.getCarriedAmount() > 0);
    }

    /**
     * @return the kind of resource the unit holds, or {@code null} if it holds none
     */
    @Override
    public @Nullable ResourceKind getHeldKind() {
        return this.harvest.getResourceKind(this.unit);
    }

    /**
     * @return the amount the unit holds, {@code 0} if it holds none
     */
    @Override
    public int getHeldAmount() {
        return this.harvest.getResourceAmount(this.unit);
    }

    /**
     * @return the kind of resource the unit carries, or {@code null} if it carries none
     */
    @Override
    public @Nullable ResourceKind getCarriedKind() {
        return this.harvest.getCarriedKind(this.unit);
    }

    /**
     * @return the amount the unit carries, {@code 0} if it carries none
     */
    @Override
    public int getCarriedAmount() {
        return this.harvest.getCarriedAmount(this.unit);
    }
}
