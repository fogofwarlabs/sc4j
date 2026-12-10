package org.fogofwarlabs.sc4j.engine.collision;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;

/**
 * Decides whether one unit blocks the movement of another ({@link CollisionSystem#BLOCKING}).
 */
@FunctionalInterface
public interface BlockingHook {
    /**
     * Answers whether another unit blocks the movement of a unit. Called only for units that collide.
     *
     * @param unit      the moving unit
     * @param otherUnit the unit in the way
     * @return {@link CollisionAnswer#BLOCKS} or {@link CollisionAnswer#PASSES}, or {@link CollisionAnswer#NONE} if this hook gives no answer
     */
    @NotNull CollisionAnswer answerBlocking(@NotNull Unit unit, @NotNull Unit otherUnit);
}
