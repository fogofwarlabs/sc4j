package org.fogofwarlabs.sc4j.engine.client.view;

import org.fogofwarlabs.sc4j.engine.cargo.CargoSystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Reads the cargo facet of a unit as the engine default {@link CargoView}, through the game's {@link CargoSystem}.
 */
public class StandardCargoView implements CargoView {
    /**
     * Creates a {@link StandardCargoView} instance for a unit.
     *
     * @param game the game of the unit
     * @param unit the unit
     * @return the created {@link StandardCargoView} instance, or {@code null} if the game has no cargo system
     */
    public static @Nullable CargoView create(@NotNull Game game, @NotNull Unit unit) {
        CargoSystem cargo = game.findSystem(CargoSystem.KEY);

        return cargo != null ? new StandardCargoView(unit, cargo) : null;
    }


    private final @NotNull Unit unit;
    private final @NotNull CargoSystem cargo;

    /**
     * Creates a {@link StandardCargoView} instance for a unit.
     *
     * @param unit  the unit
     * @param cargo the cargo system of the game
     */
    protected StandardCargoView(@NotNull Unit unit, @NotNull CargoSystem cargo) {
        this.unit  = unit;
        this.cargo = cargo;
    }

    /**
     * @return {@code true} while the unit carries units, {@code false} otherwise
     */
    @Override
    public boolean isPresent() {
        return this.unit.findType() != null && this.getCapacity() > 0;
    }

    /**
     * @return the space the unit has for passengers
     */
    @Override
    public int getCapacity() {
        return this.cargo.getCapacity(this.unit);
    }

    /**
     * @return the space the passengers take, {@code 0} without passengers
     */
    @Override
    public int getLoad() {
        return this.cargo.getLoad(this.unit);
    }

    /**
     * @return the passengers in the order they boarded, a new read-only list, empty without passengers
     */
    @Override
    public @NotNull List<@NotNull Unit> getPassengers() {
        return this.cargo.getPassengers(this.unit);
    }
}
