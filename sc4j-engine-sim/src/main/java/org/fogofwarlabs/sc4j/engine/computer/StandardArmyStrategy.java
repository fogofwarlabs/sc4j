package org.fogofwarlabs.sc4j.engine.computer;

import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.PlayerRelations;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.StartLocation;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.math.IntegerMathUtils;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.engine.visibility.VisibilitySystem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Trains and sends the army of a computer player by simple rules: the engine default {@link ArmyStrategy}. In every decision:
 * <ul>
 *     <li>every completed structure of the player with an empty queue trains the fighting unit type the player has fewest of (content order
 *     among equal counts) that it may train without waiting for capacity;</li>
 *     <li>once the idle fighting units reach the wave size, they all get the attack-move order of the settings to the target, and the wave
 *     size grows up to its maximum ({@link ComputerSettings#getFirstWaveSize()}, {@link ComputerSettings#getWaveGrowth()},
 *     {@link ComputerSettings#getMaximumWaveSize()}). Without a base, or if the target is an enemy unit, every idle fighting unit goes at
 *     once.</li>
 * </ul>
 * The target, nearest first among what the player knows ({@link ComputerContext#isKnown}), is an enemy building, else an enemy unit, else the
 * start location of an enemy that the player does not see ({@link VisibilitySystem#isVisible}), else the nearest unexplored cell of the map
 * ({@link VisibilitySystem#isExplored}), else the nearest enemy unit wherever it is. Distances count from the base, or from the first idle
 * fighting unit in pool order without base; the unexplored cell is the one nearest to that first idle fighting unit.
 * <p>
 * The size of the next wave is part of the state hash and the snapshot.
 */
public class StandardArmyStrategy implements ArmyStrategy, StateHashContributor, SnapshotContributor {
    /**
     * The queue length below which a production building trains another unit.
     */
    private static final int QUEUE_TARGET = 1;

    /**
     * Names what the wave goes for.
     */
    private enum Target {
        /**
         * Nothing is known or left to explore.
         */
        NONE,
        /**
         * An enemy building.
         */
        BUILDING,
        /**
         * An enemy unit that is no building.
         */
        UNIT,
        /**
         * A point to explore: an enemy start location or an unexplored cell.
         */
        POINT
    }

    private final @NotNull MutablePoint targetPoint;

    private int waveSize;

    /**
     * Creates a {@link StandardArmyStrategy} instance whose first wave has the first wave size of the settings.
     *
     * @param settings the settings of the computer player
     */
    public StandardArmyStrategy(@NotNull ComputerSettings settings) {
        this.targetPoint = new MutablePoint();

        this.waveSize = settings.getFirstWaveSize();
    }

    /**
     * @return the size of the next attack wave
     */
    public int getWaveSize() {
        return this.waveSize;
    }


    /**
     * Makes this strategy's part of one decision of the computer player.
     * <p>
     * Trains fighting units and sends a wave.
     *
     * @param context what the computer player knows and acts through, refreshed for this decision
     */
    @Override
    public void decide(@NotNull ComputerContext context) {
        this.trainFighters(context);
        this.launchWave(context);
    }

    /**
     * Mixes this part of the simulation state into the hash: the size of the next attack wave.
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        hash.mix(this.waveSize);
    }

    /**
     * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}
     * ({@link StateSnapshotBuffer#capture}). Such a part's {@link #writeSnapshot} only reads, or changes
     * only state that no other part's {@link #writeSnapshot}, {@link StateHashContributor#contributeStateHash} or getter reads, and writes the same
     * values on any thread. It never runs while the game runs a tick or while the same part writes its state for another capture. A part made of
     * other contributors answers for them too ({@link SnapshotContributor#isConcurrentCaptureReady}). A part that answers {@code false} is written
     * alone, after every part before it and before every part after it, as a single writer writes it.
     * <p>
     * Writing reads only this part's own state.
     *
     * @return {@code true}
     */
    @Override
    public boolean canCaptureConcurrently() {
        return true;
    }

    /**
     * Writes this part of the simulation state: the size of the next attack wave.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInt(this.waveSize);
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or its values do not fit this part
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        this.waveSize = reader.readInt();
    }

    private void trainFighters(@NotNull ComputerContext context) {
        EntityPool<Unit> units = context.getGame().getPool(Unit.KIND);
        TypeTable<UnitType> table = context.getUnitTypes();
        Player player = context.getPlayer();

        for (Unit producer = units.findFirstUsed(); producer != null; producer = units.findNextUsed(producer)) {
            UnitType type = producer.findType();

            if (producer.findOwner() != player || type == null || !producer.isInWorld() || !table.has(UnitProperties.TAGS, type, UnitTag.STRUCTURE) ||
                !producer.isComplete() || context.getProduction().getQueueLength(producer) >= QUEUE_TARGET) {
                continue;
            }

            UnitType chosen = null;

            for (UnitType fighter : context.getFightingTypes()) {
                if (context.canTrain(fighter, producer) && (chosen == null || context.getCount(fighter) < context.getCount(chosen))) {
                    chosen = fighter;
                }
            }

            if (chosen != null && context.getActions().train(context.getRequest(), producer, chosen).isAllowed()) {
                context.addCount(chosen);
            }
        }
    }

    private void launchWave(@NotNull ComputerContext context) {
        EntityPool<Unit> units = context.getGame().getPool(Unit.KIND);
        Player player = context.getPlayer();
        Unit base = context.findBase();
        Unit firstIdle = null;
        int idle = 0;

        for (Unit unit = units.findFirstUsed(); unit != null; unit = units.findNextUsed(unit)) {
            if (unit.findOwner() == player && unit.isInWorld() && context.isFighter(unit) && context.isIdle(unit)) {
                idle++;
                firstIdle = firstIdle != null ? firstIdle : unit;
            }
        }

        if (firstIdle == null) {
            return;
        }

        Target target = this.findTarget(context, base != null ? base : firstIdle, firstIdle);
        boolean finalBlow = base == null || target == Target.UNIT;

        if (target == Target.NONE || idle < this.waveSize && !finalBlow) {
            return;
        }

        for (Unit unit = units.findFirstUsed(); unit != null; unit = units.findNextUsed(unit)) {
            if (unit.findOwner() == player && unit.isInWorld() && context.isFighter(unit) && context.isIdle(unit)) {
                context.getActions().issueOrder(context.getRequest(), unit, context.getSettings().getAttackMoveOrder(),
                                                context.getScratchTarget().setPoint(this.targetPoint.getX(), this.targetPoint.getY()), false);
            }
        }

        ComputerSettings settings = context.getSettings();

        this.waveSize = Math.min(this.waveSize + settings.getWaveGrowth(), settings.getMaximumWaveSize());
    }

    /**
     * Finds the target of the wave and writes its point.
     *
     * @param reference the base, or the first idle fighting unit without base
     * @param army      the first idle fighting unit, from which unexplored cells are searched
     */
    private @NotNull Target findTarget(@NotNull ComputerContext context, @NotNull Unit reference, @NotNull Unit army) {
        Unit building = this.findEnemy(context, reference, true, true);

        if (building != null) {
            this.targetPoint.set(building.getPositionX(), building.getPositionY());

            return Target.BUILDING;
        }

        Unit enemy = this.findEnemy(context, reference, false, true);

        if (enemy != null) {
            this.targetPoint.set(enemy.getPositionX(), enemy.getPositionY());

            return Target.UNIT;
        }

        if (this.findHiddenStartLocation(context, reference) || this.findUnexploredCell(context, army)) {
            return Target.POINT;
        }

        Unit hidden = this.findEnemy(context, reference, false, false);

        if (hidden == null) {
            return Target.NONE;
        }

        this.targetPoint.set(hidden.getPositionX(), hidden.getPositionY());

        return Target.UNIT;
    }

    /**
     * Finds the enemy unit nearest to a reference unit.
     *
     * @param building whether only buildings count
     * @param known    whether only units the player knows count
     */
    private @Nullable Unit findEnemy(@NotNull ComputerContext context, @NotNull Unit reference, boolean building, boolean known) {
        Game game = context.getGame();
        EntityPool<Unit> units = game.getPool(Unit.KIND);
        TypeTable<UnitType> table = context.getUnitTypes();
        PlayerRelations relations = game.getRelations();
        Player player = context.getPlayer();
        Unit nearest = null;
        long nearestDistance = Long.MAX_VALUE;

        for (Unit unit = units.findFirstUsed(); unit != null; unit = units.findNextUsed(unit)) {
            UnitType type = unit.findType();
            Player owner = unit.findOwner();

            if (type == null || owner == null || !unit.isInWorld() || !relations.isEnemy(player, owner) ||
                building && !table.has(UnitProperties.TAGS, type, UnitTag.STRUCTURE) || known && !context.isKnown(unit)) {
                continue;
            }

            long distance = IntegerMathUtils.getSquaredDistance(unit.getPositionX(), unit.getPositionY(),
                                                                reference.getPositionX(), reference.getPositionY());

            if (distance < nearestDistance) {
                nearest         = unit;
                nearestDistance = distance;
            }
        }

        return nearest;
    }

    /**
     * Writes the start location of an enemy nearest to a reference unit that the player does not see now.
     *
     * @return {@code true} if one was found, {@code false} otherwise
     */
    private boolean findHiddenStartLocation(@NotNull ComputerContext context, @NotNull Unit reference) {
        Game game = context.getGame();
        MapModel map = game.findMap();
        Player player = context.getPlayer();
        long nearestDistance = Long.MAX_VALUE;

        if (map == null) {
            return false;
        }

        for (StartLocation location : map.getStartLocations()) {
            int slot = location.getSlotIndex();

            if (slot >= game.getPlayerCount() || !game.getRelations().isEnemy(player, game.getPlayer(slot)) ||
                context.getVisibility().isVisible(player, location.getX(), location.getY())) {
                continue;
            }

            long distance = IntegerMathUtils.getSquaredDistance(location.getX(), location.getY(), reference.getPositionX(), reference.getPositionY());

            if (distance < nearestDistance) {
                this.targetPoint.set(location.getX(), location.getY());

                nearestDistance = distance;
            }
        }

        return nearestDistance != Long.MAX_VALUE;
    }

    /**
     * Writes the center of the cell of the map's topology nearest to a unit that the player has not explored, in row order among equal distances.
     *
     * @return {@code true} if one was found, {@code false} if the player explored the whole map or the game has no map
     */
    private boolean findUnexploredCell(@NotNull ComputerContext context, @NotNull Unit army) {
        MapModel map = context.getGame().findMap();
        Player player = context.getPlayer();
        long nearestDistance = Long.MAX_VALUE;

        if (map == null) {
            return false;
        }

        GridTopology topology = map.getTopology();

        for (int row = 0; row < topology.getRowCount(); row++) {
            for (int column = 0; column < topology.getColumnCount(); column++) {
                int x = topology.getCenterX(column, row);
                int y = topology.getCenterY(column, row);

                if (context.getVisibility().isExplored(player, x, y)) {
                    continue;
                }

                long distance = IntegerMathUtils.getSquaredDistance(x, y, army.getPositionX(), army.getPositionY());

                if (distance < nearestDistance) {
                    this.targetPoint.set(x, y);

                    nearestDistance = distance;
                }
            }
        }

        return nearestDistance != Long.MAX_VALUE;
    }
}
