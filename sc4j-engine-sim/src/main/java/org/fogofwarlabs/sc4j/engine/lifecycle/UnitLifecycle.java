package org.fogofwarlabs.sc4j.engine.lifecycle;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.table.GameContent;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityAllocator;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.tick.GameClock;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Carries out the life of the units of a game: spawning ({@link #spawn}), construction ({@link #beginConstruction}), completion ({@link #complete})
 * and the return of a complete unit to construction ({@link #restartConstruction}), removal ({@link #remove}) with an optional dying time, owner
 * changes ({@link #transfer}) and type changes ({@link #setType}). It is the only way a unit enters or leaves the game or changes owner, type or
 * lifecycle state ({@link Unit#setOwner}, {@link Unit#setType}, {@link Unit#setLifecycleState} and {@link Unit#setReleaseTime} are internal), so
 * every system that keeps per-unit state stays consistent. The game creates one and keeps it
 * ({@link org.fogofwarlabs.sc4j.engine.game.Game#getUnitLifecycle()}); it is not replaceable.
 * <p>
 * A unit that dies may stay a while to play its death: the {@link UnitProperties#DYING_TIME} of its type, or the dying time of the removal. It
 * leaves the game at once (every listener hears {@link UnitLifecycleListener#onRemoved}) and becomes {@link UnitLifecycleState#DYING} with its
 * owner, type and position kept; its slot is retired ({@link EntityAllocator#retire}), so no iteration of the used units and no reference sees it,
 * while the animation system and the presentation still find it ({@link EntityPool#getFirstRetired()}). Its slot is freed at the end of the
 * running tick in which its release time is reached ({@link #releaseDyingUnits}), or earlier by {@link #release}. A unit removed until released
 * ({@link #removeUntilReleased}) has no release time: it stays dying until the game releases it, for example when the death animation the game runs
 * ends.
 * <p>
 * A game whose own sequence allocates its units in two steps (the allocator of the unit pool, {@link EntityAllocator#commit}, handed to it by a
 * pool layout) announces each unit it allocated ({@link #announceSpawn}) and then completes it or begins its construction as after a spawn; from
 * then on the unit is in the game like a spawned one.
 * <p>
 * A unit in the game has an owner that is one of the game's players, or none: a game whose own rules give a unit an owner the game has no player
 * for, such as a neutral or raw owner slot, transfers it to no player ({@link #transfer} with {@code null}). A unit without owner counts towards
 * no player; the change to and from no owner is announced like any other owner change.
 * <p>
 * Each place is announced to the listeners ({@link UnitLifecycleListener}): first the unit counts of the players (the player table of the unit
 * types), then every system of the game that implements the listener, in system registration order. A system therefore keeps its own per-unit
 * state: the economy the capacity a unit uses and provides, the spatial index its entries, the orders and the movement their state, production
 * its queue. The unit counts are optional: a game that keeps them under its own rules turns them off
 * ({@link org.fogofwarlabs.sc4j.engine.game.GameDefinition.Builder#setCountingUnits}) and writes the count columns itself.
 * <p>
 * Determinism contract: the places run at the point of the tick their caller runs, call the listeners in the order above and allocate nothing;
 * the lifecycle draws no random value itself.
 */
public final class UnitLifecycle {
    /**
     * The release time of a unit removed until released ({@link #removeUntilReleased}): no game time reaches it.
     */
    public static final int NO_RELEASE_TIME = Integer.MAX_VALUE;

    private final @NotNull EntityAllocator<Unit> units;
    private final @NotNull TypeRegistry<UnitType> unitTypes;
    private final @NotNull TypeTable<UnitType> unitTable;
    private final @NotNull GameClock clock;

    private final @NotNull UnitLifecycleListener @NotNull [] listeners;

    private final @NotNull MutablePoint freePosition;

    /**
     * Creates a {@link UnitLifecycle} instance for a game. The game creates its unit lifecycle when it is created.
     *
     * @param units         the allocator of the unit pool of the game
     * @param content       the content of the game, whose player table of the unit types holds the unit counts
     * @param clock         the clock of the game, whose game time the release times count in
     * @param countingUnits whether the lifecycle keeps the unit counts of the players, as the first listener
     * @param listeners     the systems of the game that implement {@link UnitLifecycleListener}, in system registration order
     */
    @ApiStatus.Internal
    public UnitLifecycle(@NotNull EntityAllocator<Unit> units, @NotNull GameContent content, @NotNull GameClock clock, boolean countingUnits,
                         @NotNull List<@NotNull UnitLifecycleListener> listeners) {
        List<UnitLifecycleListener> subscribed = new ArrayList<>(listeners.size() + 1);

        if (countingUnits) {
            subscribed.add(new UnitProgressListener(content.getPlayerTable(UnitType.KIND)));
        }

        subscribed.addAll(listeners);

        this.units     = units;
        this.unitTypes = content.getDefinition().getTypes(UnitType.KIND);
        this.unitTable = content.getTable(UnitType.KIND);
        this.clock     = clock;

        this.listeners = subscribed.toArray(new UnitLifecycleListener[0]);

        this.freePosition = new MutablePoint();
    }

    /**
     * Spawns a unit of a type for a player exactly at a position ({@link #spawn(Player, UnitType, int, int, UnitPlacement)} without placement).
     *
     * @param owner the owner
     * @param type  the unit type, registered in the game's content
     * @param x     the x coordinate of the position
     * @param y     the y coordinate of the position
     * @return the spawned unit, or {@code null} if the unit pool is full
     * @throws IllegalArgumentException if the type is not registered in the game's content
     */
    public @Nullable Unit spawn(@NotNull Player owner, @NotNull UnitType type, int x, int y) {
        return this.spawn(owner, type, x, y, null);
    }

    /**
     * Spawns a unit of a type for a player near a position: allocates a slot of the unit pool, gives the unit its owner, its type and the
     * position, puts it down where the placement finds a free position (the position itself without placement), sets it
     * {@link UnitLifecycleState#SPAWNED} and announces it ({@link UnitLifecycleListener#onSpawned}). A unit the placement finds no position for
     * leaves its slot free again before any listener hears of it. The spawned unit is not complete: the caller completes it ({@link #complete})
     * or begins its construction ({@link #beginConstruction}).
     *
     * @param owner     the owner
     * @param type      the unit type, registered in the game's content
     * @param x         the x coordinate of the position
     * @param y         the y coordinate of the position
     * @param placement finds the free position near the position, or {@code null} to put the unit down at the position
     * @return the spawned unit, or {@code null} if the unit pool is full or the placement found no position
     * @throws IllegalArgumentException if the type is not registered in the game's content
     */
    public @Nullable Unit spawn(@NotNull Player owner, @NotNull UnitType type, int x, int y, @Nullable UnitPlacement placement) {
        int typeIndex = this.unitTypes.requireIndex(type);
        Unit unit = this.units.allocate();

        if (unit == null) {
            return null;
        }

        unit.setOwner(owner);
        unit.setType(type, typeIndex);
        unit.setPosition(x, y);
        unit.setLifecycleState(UnitLifecycleState.SPAWNED);

        if (placement != null) {
            if (!placement.findFreePosition(unit, x, y, this.freePosition)) {
                unit.setOwner(null);
                unit.setLifecycleState(UnitLifecycleState.REMOVED);
                this.units.free(unit);

                return null;
            }

            unit.setPosition(this.freePosition.getX(), this.freePosition.getY());
        }

        for (UnitLifecycleListener listener : this.listeners) {
            listener.onSpawned(unit);
        }

        return unit;
    }

    /**
     * Announces a unit the game allocated itself in two steps ({@link EntityAllocator#commit}): gives the unit its owner and type, keeps the
     * position the game gave it, sets it {@link UnitLifecycleState#SPAWNED} and announces it ({@link UnitLifecycleListener#onSpawned}). The unit is
     * not complete: the caller completes it ({@link #complete}) or begins its construction ({@link #beginConstruction}). A unit whose owner the game
     * has no player for is announced without owner and counts towards no player until it is transferred to one ({@link #transfer}).
     *
     * @param unit  the allocated unit of the game's unit pool, not announced since its slot was allocated
     * @param owner the owner, or {@code null} for an owner the game has no player for
     * @param type  the unit type, registered in the game's content
     * @throws IllegalArgumentException if the type is not registered in the game's content or the unit is not of the game's unit pool
     * @throws IllegalStateException    if the unit is not allocated or already announced
     */
    public void announceSpawn(@NotNull Unit unit, @Nullable Player owner, @NotNull UnitType type) {
        int typeIndex = this.unitTypes.requireIndex(type);
        EntityPool<Unit> pool = this.units.getPool();

        if (!pool.contains(unit)) {
            throw Exceptions.newIllegalArgumentException("The unit {0} is not of the game's unit pool.", unit.getIndex());
        }

        if (!pool.isAllocated(unit.getIndex()) || unit.getLifecycleState() != UnitLifecycleState.REMOVED) {
            throw Exceptions.newIllegalStateException("The unit {0} is not allocated or already announced.", unit.getIndex());
        }

        unit.setOwner(owner);
        unit.setType(type, typeIndex);
        unit.setLifecycleState(UnitLifecycleState.SPAWNED);

        for (UnitLifecycleListener listener : this.listeners) {
            listener.onSpawned(unit);
        }
    }

    /**
     * Begins the construction of a spawned unit: it becomes {@link UnitLifecycleState#UNDER_CONSTRUCTION} until it is completed ({@link #complete}).
     * No listener is called.
     *
     * @param unit the spawned unit
     * @throws IllegalStateException if the unit is not {@link UnitLifecycleState#SPAWNED}
     */
    public void beginConstruction(@NotNull Unit unit) {
        if (unit.getLifecycleState() != UnitLifecycleState.SPAWNED) {
            throw Exceptions.newIllegalStateException("The unit {0} is {1}, not spawned.", unit.getIndex(), unit.getLifecycleState());
        }

        unit.setLifecycleState(UnitLifecycleState.UNDER_CONSTRUCTION);
    }

    /**
     * Completes a spawned unit or a unit under construction: it becomes {@link UnitLifecycleState#COMPLETE} and is announced
     * ({@link UnitLifecycleListener#onCompleted}).
     *
     * @param unit the unit
     * @throws IllegalStateException if the unit is neither spawned nor under construction
     */
    public void complete(@NotNull Unit unit) {
        UnitLifecycleState state = unit.getLifecycleState();

        if (state != UnitLifecycleState.SPAWNED && state != UnitLifecycleState.UNDER_CONSTRUCTION) {
            throw Exceptions.newIllegalStateException("The unit {0} is {1}; only a spawned unit or one under construction is completed.",
                                                      unit.getIndex(), state);
        }

        unit.setLifecycleState(UnitLifecycleState.COMPLETE);

        for (UnitLifecycleListener listener : this.listeners) {
            listener.onCompleted(unit);
        }
    }

    /**
     * Returns a complete unit to construction, for example a unit that morphs into a building or a structure that is rebuilt: it becomes
     * {@link UnitLifecycleState#UNDER_CONSTRUCTION} again and is announced ({@link UnitLifecycleListener#onConstructionRestarted}), so it no longer
     * counts as completed nor provides its capacity until it is completed again ({@link #complete}).
     *
     * @param unit the complete unit
     * @throws IllegalStateException if the unit is not {@link UnitLifecycleState#COMPLETE}
     */
    public void restartConstruction(@NotNull Unit unit) {
        if (unit.getLifecycleState() != UnitLifecycleState.COMPLETE) {
            throw Exceptions.newIllegalStateException("The unit {0} is {1}, not complete.", unit.getIndex(), unit.getLifecycleState());
        }

        unit.setLifecycleState(UnitLifecycleState.UNDER_CONSTRUCTION);

        for (UnitLifecycleListener listener : this.listeners) {
            listener.onConstructionRestarted(unit);
        }
    }

    /**
     * Removes a unit from the game: a unit that dies ({@link RemovalCause#isDeath()}) stays dying for the {@link UnitProperties#DYING_TIME} of
     * its type, any other leaves at once ({@link #remove(Unit, RemovalCause, int)}).
     *
     * @param unit  the unit, in the game
     * @param cause why the unit leaves the game
     * @throws IllegalStateException if the unit is not in the game
     */
    public void remove(@NotNull Unit unit, @NotNull RemovalCause cause) {
        UnitType type = unit.getType();
        int dyingTime = cause.isDeath() && type != null ? this.unitTable.get(UnitProperties.DYING_TIME, type) : 0;

        this.remove(unit, cause, dyingTime);
    }

    /**
     * Removes a unit from the game: announces the removal ({@link UnitLifecycleListener#onRemoved}) while the unit still has its owner, type and
     * lifecycle state. With a dying time above {@code 0} the unit then becomes {@link UnitLifecycleState#DYING}, keeps its owner, type and
     * position, gets the release time of the current game time plus the dying time and its slot is retired ({@link EntityAllocator#retire});
     * otherwise it becomes {@link UnitLifecycleState#REMOVED} without owner and its slot is freed.
     *
     * @param unit      the unit, in the game
     * @param cause     why the unit leaves the game
     * @param dyingTime the ticks the unit stays dying, {@code 0} or less to free its slot at once
     * @throws IllegalStateException if the unit is not in the game
     */
    public void remove(@NotNull Unit unit, @NotNull RemovalCause cause, int dyingTime) {
        this.announceRemoval(unit, cause);

        if (dyingTime > 0) {
            this.retire(unit, this.clock.getGameTime() + dyingTime);

            return;
        }

        unit.setOwner(null);
        unit.setLifecycleState(UnitLifecycleState.REMOVED);
        this.units.free(unit);
    }

    /**
     * Removes a unit from the game until the game releases it: announces the removal ({@link UnitLifecycleListener#onRemoved}) while the unit still
     * has its owner, type and lifecycle state; the unit then becomes {@link UnitLifecycleState#DYING} with its owner, type and position kept and the
     * release time {@link #NO_RELEASE_TIME}, and its slot is retired ({@link EntityAllocator#retire}) until the game calls {@link #release}.
     *
     * @param unit  the unit, in the game
     * @param cause why the unit leaves the game
     * @throws IllegalStateException if the unit is not in the game
     */
    public void removeUntilReleased(@NotNull Unit unit, @NotNull RemovalCause cause) {
        this.announceRemoval(unit, cause);
        this.retire(unit, NO_RELEASE_TIME);
    }

    /**
     * Ends the dying of a unit before its release time, for example when its death animation ended: it becomes {@link UnitLifecycleState#REMOVED}
     * without owner and its slot is freed ({@link EntityAllocator#release}). No listener is called; they heard the removal when the unit died.
     *
     * @param unit the dying unit
     * @throws IllegalStateException if the unit is not {@link UnitLifecycleState#DYING}
     */
    public void release(@NotNull Unit unit) {
        if (unit.getLifecycleState() != UnitLifecycleState.DYING) {
            throw Exceptions.newIllegalStateException("The unit {0} is {1}, not dying.", unit.getIndex(), unit.getLifecycleState());
        }

        unit.setOwner(null);
        unit.setLifecycleState(UnitLifecycleState.REMOVED);
        this.units.release(unit);
    }

    /**
     * Frees the slots of the dying units whose release time the game time reached, in the order they died ({@link #release}); a unit removed until
     * released stays. The tick runner calls this at the end of every running tick, after the tick phases.
     */
    @ApiStatus.Internal
    public void releaseDyingUnits() {
        int gameTime = this.clock.getGameTime();
        Unit unit = this.units.getPool().getFirstRetired();

        while (unit != null) {
            Unit next = this.units.getPool().getNextRetired(unit);
            int releaseTime = unit.getReleaseTime();

            if (releaseTime != NO_RELEASE_TIME && releaseTime <= gameTime) {
                this.release(unit);
            }

            unit = next;
        }
    }

    /**
     * Gives a unit to another owner and announces the change ({@link UnitLifecycleListener#onOwnerChanged}): a player of the game, or no player for
     * an owner the game has no player for (a neutral or raw owner slot of the game's own rules). The unit's counts and capacities leave the previous
     * owner and go to the new one; a unit without owner counts towards no player. Giving a unit to its owner does nothing.
     *
     * @param unit     the unit, in the game
     * @param newOwner the new owner, or {@code null} for no player
     * @throws IllegalStateException if the unit is not in the game
     */
    public void transfer(@NotNull Unit unit, @Nullable Player newOwner) {
        this.checkInGame(unit);

        Player previousOwner = unit.getOwner();

        if (previousOwner == newOwner) {
            return;
        }

        unit.setOwner(newOwner);

        for (UnitLifecycleListener listener : this.listeners) {
            listener.onOwnerChanged(unit, previousOwner);
        }
    }

    /**
     * Changes the type of a unit in the game together with the type's index in the game's content ({@link Unit#getTypeIndex()}) and announces
     * the change ({@link UnitLifecycleListener#onTypeChanged}). Setting the unit's own type does nothing.
     * <p>
     * A unit may be moved to no type ({@code null}, the index {@link TypeRegistry#NO_INDEX}) and back: a game whose own type value of a unit
     * leaves its content keeps that value itself and moves the unit to no type, so the systems read a unit without type values. The listeners
     * hear of every change, to and from no type.
     *
     * @param unit the unit, in the game
     * @param type the new type, registered in the game's content, or {@code null} for no type
     * @throws IllegalArgumentException if the type is not registered in the game's content
     * @throws IllegalStateException    if the unit is not in the game
     */
    public void setType(@NotNull Unit unit, @Nullable UnitType type) {
        this.checkInGame(unit);

        int typeIndex = this.unitTypes.requireIndex(type);
        UnitType previousType = unit.getType();

        if (previousType == type) {
            return;
        }

        unit.setType(type, typeIndex);

        for (UnitLifecycleListener listener : this.listeners) {
            listener.onTypeChanged(unit, previousType);
        }
    }

    /**
     * Announces the removal of a unit in the game to every listener.
     */
    private void announceRemoval(@NotNull Unit unit, @NotNull RemovalCause cause) {
        this.checkInGame(unit);

        for (UnitLifecycleListener listener : this.listeners) {
            listener.onRemoved(unit, cause);
        }
    }

    /**
     * Makes a removed unit dying until a release time and retires its slot.
     */
    private void retire(@NotNull Unit unit, int releaseTime) {
        unit.setLifecycleState(UnitLifecycleState.DYING);
        unit.setReleaseTime(releaseTime);
        this.units.retire(unit);
    }

    private void checkInGame(@NotNull Unit unit) {
        if (!unit.isInGame()) {
            throw Exceptions.newIllegalStateException("The unit {0} is not in the game.", unit.getIndex());
        }
    }
}
