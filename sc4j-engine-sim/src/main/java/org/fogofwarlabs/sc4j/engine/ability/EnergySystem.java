package org.fogofwarlabs.sc4j.engine.ability;

import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.type.Stat;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.math.FixedPointUtils;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the energy of each unit: one amount per unit, from {@code 0} up to the unit's maximum energy, which abilities spend
 * ({@link AbilitySystem}). Energy has {@link FixedPointUtils#FRACTION_BITS} fraction bits, like hit points.
 * <p>
 * The system is optional: a game without energy registers none, and other systems look for it with {@link Game#findSystem}. A unit of a game
 * without energy system has no energy.
 * <p>
 * The maximum energy of a unit comes from its type ({@link UnitProperties#MAXIMUM_ENERGY}) after its owner's {@link Stat#MAXIMUM_ENERGY}
 * modifiers; how a unit gains energy is the rule of the implementation. A unit keeps its energy in the game off the map
 * ({@link Unit#isInWorld()}).
 * <p>
 * Events: none; a client reads the values.
 * <p>
 * Determinism contract: the queries read the simulation state only, draw no random value and allocate nothing; a change changes only the named
 * unit.
 */
public interface EnergySystem extends GameSystem {
    /**
     * The key of the energy system.
     */
    @NotNull SystemKey<EnergySystem> KEY = SystemKey.of("energy", EnergySystem.class);

    /**
     * Returns the energy of a unit.
     *
     * @param unit the unit
     * @return the energy in the engine's fixed-point format, {@code 0} for a unit without energy
     */
    int getEnergy(@NotNull Unit unit);

    /**
     * Returns the maximum energy of a unit.
     *
     * @param unit the unit
     * @return the maximum energy in the engine's fixed-point format, {@code 0} for a unit whose type has no energy
     */
    int getMaximumEnergy(@NotNull Unit unit);

    /**
     * Sets the energy of a unit, from {@code 0} up to its maximum energy.
     *
     * @param unit   the unit
     * @param energy the energy in the engine's fixed-point format; a value outside the range is clamped to it
     */
    void setEnergy(@NotNull Unit unit, int energy);

    /**
     * Takes energy from a unit if it has that much.
     *
     * @param unit   the unit
     * @param energy the energy to take in the engine's fixed-point format, at least {@code 0}
     * @return {@code true} if the energy was taken, {@code false} if the unit has less and keeps its energy
     */
    boolean spend(@NotNull Unit unit, int energy);
}
