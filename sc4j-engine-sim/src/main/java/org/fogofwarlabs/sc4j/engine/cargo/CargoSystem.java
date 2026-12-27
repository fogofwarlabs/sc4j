package org.fogofwarlabs.sc4j.engine.cargo;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.collision.CollisionSystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitEnteredContainerEvent;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitExitedContainerEvent;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitPlacement;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Carries units in other units: holds the passengers of each container, checks whether a unit may board a container ({@link #checkLoad}), takes
 * it in ({@link #load}) and sets passengers down ({@link #unload}, {@link #unloadAll}). A passenger is off the map inside its container
 * ({@link UnitLifecycle#enterContainer}, {@link Unit#findContainer()}); it comes back onto the map at a free position around its container
 * ({@link UnitLifecycle#exitContainer(Unit, int, int, UnitPlacement)} with the collision system's search around the container,
 * {@link CollisionSystem#findFreePosition(Unit, int, int, Unit, MutablePoint)}). A unit that leaves its container by another way, or leaves the
 * game, is no passenger any more. Removing a container removes its passengers with it ({@link UnitLifecycle#remove}).
 * <p>
 * The system is optional: a game without it carries no units, and other parts find it with
 * {@link org.fogofwarlabs.sc4j.engine.game.Game#findSystem}. The engine default is {@link StandardCargoSystem}.
 * <p>
 * Events: a check asks {@link UnitLoadingEvent} once the system's own rules allow the load, also for a preview. Boarding and leaving a container
 * are announced by the lifecycle ({@link UnitEnteredContainerEvent}, {@link UnitExitedContainerEvent}); the system publishes no event of its own
 * for them.
 * <p>
 * Positions are world units.
 * <p>
 * Determinism contract: the queries read the simulation state only and draw no random value; only {@link #getPassengers} allocates. A change
 * changes only the named units and containers, in call order, draws no random value and allocates nothing.
 */
public interface CargoSystem extends GameSystem {
    /**
     * The key of the cargo system.
     */
    @NotNull SystemKey<CargoSystem> KEY = SystemKey.of("cargo", CargoSystem.class);

    /**
     * Returns the space a container has for passengers.
     *
     * @param container the container
     * @return the space, {@code 0} for a unit that carries no units
     */
    int getCapacity(@NotNull Unit container);

    /**
     * Returns the space the passengers of a container take.
     *
     * @param container the container
     * @return the space taken, {@code 0} for a container without passengers
     */
    int getLoad(@NotNull Unit container);

    /**
     * Returns the number of passengers of a container.
     *
     * @param container the container
     * @return the number of passengers, {@code 0} for a container without passengers
     */
    int getPassengerCount(@NotNull Unit container);

    /**
     * Returns the passengers of a container, in the order they boarded. The list is a new read-only list.
     *
     * @param container the container
     * @return the passengers, empty if the container has none
     */
    @NotNull List<@NotNull Unit> getPassengers(@NotNull Unit container);


    /**
     * Checks whether a unit may board a container now, without loading it. A check the system's rules allow asks the listeners of
     * {@link UnitLoadingEvent}.
     *
     * @param unit      the unit that would board
     * @param container the container
     * @return {@link ActionVerdict#ALLOWED} if the unit may board, else why not
     */
    @NotNull ActionVerdict checkLoad(@NotNull Unit unit, @NotNull Unit container);

    /**
     * Takes a unit into a container if it may board ({@link #checkLoad}): the unit leaves the map into the container
     * ({@link UnitLifecycle#enterContainer}) and becomes its last passenger.
     *
     * @param unit      the unit that boards
     * @param container the container
     * @return {@code true} if the unit is a passenger of the container, {@code false} if it may not board
     */
    boolean load(@NotNull Unit unit, @NotNull Unit container);

    /**
     * Sets one passenger down at a free position around its container.
     *
     * @param unit the passenger
     * @return {@code true} if the unit is on the map again, {@code false} if it is no passenger, its container is off the map or no place is free
     */
    boolean unload(@NotNull Unit unit);

    /**
     * Sets the passengers of a container down around a point, in the order they boarded, each at a free position near the point and around the
     * container. A passenger without free position stays inside.
     *
     * @param container the container
     * @param x         the x coordinate of the point
     * @param y         the y coordinate of the point
     * @return the number of passengers set down
     */
    int unloadAll(@NotNull Unit container, int x, int y);
}
