package org.fogofwarlabs.sc4j.engine.collision;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitPlacement;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Keeps units apart: which units block each other and where a unit can be put down near a position ({@link UnitPlacement}). Positions are world
 * units. A unit in the game off the map ({@link Unit#isInWorld()}) is not pushed and blocks no other unit's placement or push. An immovable unit
 * ({@link MovementSystem#isImmovable}) is not pushed.
 * <p>
 * Determinism contract: the operations run at their caller's point of the tick, draw no random value and allocate nothing; {@link #isBlocking}
 * and {@link #findFreePosition} change no unit. Candidate units are visited in spatial index order.
 * <p>
 * An implementation that resolves overlaps is also a {@link TickPhase} listed by the system's key. A game without collision system gets
 * {@link NoCollision}.
 * <p>
 * Events: an implementation that lets units block each other asks whether a colliding unit blocks ({@link UnitBlockingEvent#askListeners}); an
 * implementation that pushes overlapping units apart asks which units of each overlapping pair the push moves
 * ({@link UnitPushingEvent#askListeners}).
 */
public interface CollisionSystem extends GameSystem, UnitPlacement {
    /**
     * The key of the collision system.
     */
    @NotNull SystemKey<CollisionSystem> KEY = SystemKey.of("collision", CollisionSystem.class, NoCollision::new);

    /**
     * Checks whether one unit blocks the movement of another.
     *
     * @param unit      the moving unit
     * @param otherUnit the unit in the way
     * @return {@code true} if the other unit blocks the moving unit, {@code false} otherwise
     */
    boolean isBlocking(@NotNull Unit unit, @NotNull Unit otherUnit);

    /**
     * Finds a free position for a unit near a position, within the implementation's search area: the requested position if the unit can stand
     * there, else the nearest free one found. The unit lifecycle calls it for a new unit ({@link UnitPlacement}) before the unit is in the spatial
     * index.
     *
     * @param unit     the unit to put down
     * @param x        the x coordinate to search around
     * @param y        the y coordinate to search around
     * @param position receives the found position
     * @return {@code true} if a free position was found and written, {@code false} otherwise
     */
    @Override
    boolean findFreePosition(@NotNull Unit unit, int x, int y, @NotNull MutablePoint position);

    /**
     * Finds a free position for a unit that comes out of another unit near a position, such as a unit a producer makes or a unit that exits a
     * container ({@link org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle#exitContainer(Unit, int, int, UnitPlacement)}): a position the unit
     * can stand at, within the implementation's search area. A caller passes it as the {@link UnitPlacement} of a spawn or an exit.
     * <p>
     * Without an override it ignores the source and finds the position as {@link #findFreePosition(Unit, int, int, MutablePoint)} does.
     *
     * @param unit     the unit to put down
     * @param x        the x coordinate to search around
     * @param y        the y coordinate to search around
     * @param source   the unit the unit comes out of, or {@code null} for none
     * @param position receives the found position
     * @return {@code true} if a free position was found and written, {@code false} otherwise
     */
    default boolean findFreePosition(@NotNull Unit unit, int x, int y, @Nullable Unit source, @NotNull MutablePoint position) {
        return this.findFreePosition(unit, x, y, position);
    }
}
