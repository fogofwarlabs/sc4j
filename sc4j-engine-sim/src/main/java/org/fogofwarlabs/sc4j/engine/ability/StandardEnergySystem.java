package org.fogofwarlabs.sc4j.engine.ability;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.Stat;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.event.EventBus;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitSpawnedEvent;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitTypeChangedEvent;
import org.fogofwarlabs.sc4j.engine.math.FixedPointUtils;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rules.ContentRules;
import org.fogofwarlabs.sc4j.engine.rules.modifier.StatQuery;
import org.fogofwarlabs.sc4j.engine.rules.modifier.TechResearchedModifier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the energy of the units in a unit column and lets complete units gain energy each tick: the engine default {@link EnergySystem}. A mod
 * registers it under {@link EnergySystem#KEY} and lists it as a tick phase:
 * {@snippet :
 * builder.useSystem(EnergySystem.KEY, context -> new StandardEnergySystem())
 *        .addTickPhaseAfter(ProductionSystem.KEY, EnergySystem.KEY);
 *}
 * <p>
 * The maximum energy of a unit is that of its type ({@link UnitProperties#MAXIMUM_ENERGY}, whole points) after its owner's
 * {@link Stat#MAXIMUM_ENERGY} modifiers of the content's {@link ContentRules}, such as a {@link TechResearchedModifier}; a type without
 * maximum energy gets none from modifiers. A spawned unit gets the start energy of its type ({@link UnitProperties#START_ENERGY}, whole points).
 * <p>
 * Each tick the phase adds the energy regeneration of its type ({@link UnitProperties#ENERGY_REGENERATION}) to every complete unit, also inside
 * a container, up to its maximum energy, and lowers the energy of a unit above its maximum energy to it, such as after its owner changed. A
 * unit whose type changes keeps its energy up to the maximum energy of its new type.
 * <p>
 * Determinism contract: the phase visits the units in pool order; the system draws no random value and allocates nothing after it is attached.
 * Its state is in its unit column, which the unit pool mixes into the state hash.
 */
public class StandardEnergySystem implements EnergySystem, TickPhase {
    /**
     * The unit column holding the energy of a unit in the engine's fixed-point format.
     */
    private static final @NotNull ColumnKey<IntColumn> ENERGY = ColumnKey.ofInt("energy.amount", 0, ColumnReset.ON_ALLOCATE);

    private static <T> @NotNull T requireAttached(@Nullable T value) {
        if (value == null) {
            throw Exceptions.newIllegalStateException("The standard energy system is not attached.");
        }

        return value;
    }


    private @Nullable ContentRules rules;
    private @Nullable StatQuery<UnitType> statQuery;

    private int @Nullable [] maximumEnergies;
    private int @Nullable [] startEnergies;
    private int @Nullable [] regenerations;

    private @Nullable EntityPool<Unit> units;
    private @Nullable IntColumn energies;

    /**
     * Creates a {@link StandardEnergySystem} instance that holds no energy until it is attached.
     */
    public StandardEnergySystem() {
        this.rules     = null;
        this.statQuery = null;

        this.maximumEnergies = null;
        this.startEnergies   = null;
        this.regenerations   = null;

        this.units    = null;
        this.energies = null;
    }

    /**
     * Declares the columns this system keeps per entity; the game creates them in its pools after the columns of the game definition, in system
     * registration order. Called once per game, after every system is created and before the pools exist.
     * <p>
     * Declares the unit column of the energy.
     *
     * @param registrar receives the columns
     */
    @Override
    public void declareColumns(@NotNull ColumnRegistrar registrar) {
        registrar.addColumn(Unit.KIND, ENERGY);
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Reads the maximum energy, start energy and regeneration of every unit type, binds the content rules, the unit pool and its energy column,
     * then listens to {@link UnitSpawnedEvent} and {@link UnitTypeChangedEvent}.
     *
     * @param game the game
     * @throws IllegalArgumentException if the unit pool lacks the column of this system ({@link #declareColumns})
     */
    @Override
    public void attach(@NotNull Game game) {
        TypeRegistry<UnitType> unitTypes = game.getContent().getDefinition().getTypes(UnitType.KIND);
        TypeTable<UnitType> unitTable = game.getContent().getTable(UnitType.KIND);
        int typeCount = unitTypes.getCount();
        int[] maximums = new int[typeCount];
        int[] starts = new int[typeCount];
        int[] rates = new int[typeCount];

        for (int index = 0; index < typeCount; index++) {
            UnitType type = unitTypes.get(index);

            maximums[index] = unitTable.get(UnitProperties.MAXIMUM_ENERGY, type);
            starts[index]   = unitTable.get(UnitProperties.START_ENERGY, type);
            rates[index]    = unitTable.get(UnitProperties.ENERGY_REGENERATION, type);
        }

        this.rules     = game.getContent().getDefinition().getRules();
        this.statQuery = new StatQuery<>(game);

        this.maximumEnergies = maximums;
        this.startEnergies   = starts;
        this.regenerations   = rates;

        this.units    = game.getPool(Unit.KIND);
        this.energies = this.units.getColumn(ENERGY);

        EventBus events = game.getEvents();

        events.addListener(UnitSpawnedEvent.TYPE, this::onUnitSpawned);
        events.addListener(UnitTypeChangedEvent.TYPE, this::onUnitTypeChanged);
    }


    /**
     * Returns the energy of a unit.
     *
     * @param unit the unit
     * @return the energy in the engine's fixed-point format, {@code 0} for a unit without energy
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public int getEnergy(@NotNull Unit unit) {
        return requireAttached(this.energies).get(unit.getIndex());
    }

    /**
     * Returns the maximum energy of a unit.
     * <p>
     * The maximum energy is that of the unit's type after its owner's {@link Stat#MAXIMUM_ENERGY} modifiers, at least {@code 0}; a unit without
     * owner has that of its type.
     *
     * @param unit the unit
     * @return the maximum energy in the engine's fixed-point format, {@code 0} for a unit whose type has no energy
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public int getMaximumEnergy(@NotNull Unit unit) {
        int typeIndex = unit.getTypeIndex();
        UnitType type = unit.findType();
        Player owner = unit.findOwner();

        if (type == null || typeIndex == TypeRegistry.NO_INDEX) {
            return 0;
        }

        int maximum = requireAttached(this.maximumEnergies)[typeIndex];

        if (maximum == 0 || owner == null) {
            return maximum << FixedPointUtils.FRACTION_BITS;
        }

        int modified = requireAttached(this.rules).apply(Stat.MAXIMUM_ENERGY, requireAttached(this.statQuery).set(owner, type, type, unit), maximum);

        return Math.max(0, modified) << FixedPointUtils.FRACTION_BITS;
    }

    /**
     * Sets the energy of a unit, from {@code 0} up to its maximum energy.
     *
     * @param unit   the unit
     * @param energy the energy in the engine's fixed-point format; a value outside the range is clamped to it
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void setEnergy(@NotNull Unit unit, int energy) {
        requireAttached(this.energies).set(unit.getIndex(), Math.clamp(energy, 0, this.getMaximumEnergy(unit)));
    }

    /**
     * Takes energy from a unit if it has that much.
     *
     * @param unit   the unit
     * @param energy the energy to take in the engine's fixed-point format, at least {@code 0}
     * @return {@code true} if the energy was taken, {@code false} if the unit has less and keeps its energy
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public boolean spend(@NotNull Unit unit, int energy) {
        IntColumn column = requireAttached(this.energies);
        int stored = column.get(unit.getIndex());

        if (stored < energy) {
            return false;
        }

        column.set(unit.getIndex(), stored - energy);

        return true;
    }


    /**
     * Runs this phase of the current tick.
     * <p>
     * Adds the energy regeneration of its type to every complete unit up to its maximum energy, and lowers the energy of every unit above its
     * maximum energy to it, in pool order.
     *
     * @param game the game
     * @throws IllegalStateException if the system is not attached
     */
    @Override
    public void run(@NotNull Game game) {
        EntityPool<Unit> pool = requireAttached(this.units);
        IntColumn column = requireAttached(this.energies);
        int[] maximums = requireAttached(this.maximumEnergies);
        int[] rates = requireAttached(this.regenerations);

        for (Unit unit = pool.findFirstUsed(); unit != null; unit = pool.findNextUsed(unit)) {
            int typeIndex = unit.getTypeIndex();
            int energy = column.get(unit.getIndex());

            if (typeIndex == TypeRegistry.NO_INDEX || maximums[typeIndex] == 0 && energy == 0) {
                continue;
            }

            int rate = unit.isComplete() ? rates[typeIndex] : 0;
            int updated = Math.min(this.getMaximumEnergy(unit), energy + rate);

            if (updated != energy) {
                column.set(unit.getIndex(), updated);
            }
        }
    }

    /**
     * Gives the unit the start energy of its type, up to its maximum energy.
     *
     * @param event the event of the spawned unit
     * @throws IllegalStateException if the system is not attached
     */
    protected void onUnitSpawned(@NotNull UnitSpawnedEvent event) {
        Unit unit = event.getUnit();
        int typeIndex = unit.getTypeIndex();
        int start = typeIndex != TypeRegistry.NO_INDEX ? requireAttached(this.startEnergies)[typeIndex] : 0;

        this.setEnergy(unit, start << FixedPointUtils.FRACTION_BITS);
    }

    /**
     * Keeps the energy of the unit up to the maximum energy of its new type.
     *
     * @param event the event of the unit with its new type
     * @throws IllegalStateException if the system is not attached
     */
    protected void onUnitTypeChanged(@NotNull UnitTypeChangedEvent event) {
        Unit unit = event.getUnit();

        this.setEnergy(unit, this.getEnergy(unit));
    }
}
