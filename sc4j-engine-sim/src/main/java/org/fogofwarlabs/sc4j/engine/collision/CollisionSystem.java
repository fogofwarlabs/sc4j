package org.fogofwarlabs.sc4j.engine.collision;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.hook.HookComposition;
import org.fogofwarlabs.sc4j.engine.hook.HookPoint;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitPlacement;
import org.fogofwarlabs.sc4j.engine.math.MutablePoint;
import org.jetbrains.annotations.NotNull;

/**
 * Keeps units apart: which units block each other, where a unit can be put down near a position ({@link UnitPlacement}), and which units
 * cannot be pushed. Positions are world units.
 * <p>
 * Determinism contract: the operations run at their caller's point of the tick, draw no random value and allocate nothing; {@link #isBlocking}
 * and {@link #findFreePosition} change no unit. Candidate units are visited in spatial index order.
 * <p>
 * An implementation that resolves overlaps is also a {@link TickPhase} listed by the system's key. A game without collision system gets
 * {@link NoCollision}.
 */
public interface CollisionSystem extends GameSystem, UnitPlacement {
    /**
     * The key of the collision system.
     */
    @NotNull SystemKey<CollisionSystem> KEY = SystemKey.of("collision", CollisionSystem.class);
    /**
     * The hook point asked for two colliding units: a hook may decide that the other unit blocks or passes ({@link HookComposition#FIRST_ANSWER});
     * without an answer it blocks.
     */
    @NotNull HookPoint<BlockingHook> BLOCKING = HookPoint.of("collision.blocking", BlockingHook.class, HookComposition.FIRST_ANSWER);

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
     * Makes a unit immovable for other units: pushing does not move it until it moves again by itself.
     *
     * @param unit the unit
     */
    void makeImmovable(@NotNull Unit unit);
}
