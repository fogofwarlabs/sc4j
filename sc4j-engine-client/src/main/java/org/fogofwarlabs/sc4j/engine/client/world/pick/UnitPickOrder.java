package org.fogofwarlabs.sc4j.engine.client.world.pick;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.Nullable;

/**
 * Decides which unit the pointer picks at a world position where units overlap, for the {@link WorldPicker}. The engine default is
 * {@link org.fogofwarlabs.sc4j.engine.client.view.GameView#findUnitAt}.
 */
@FunctionalInterface
public interface UnitPickOrder {
    /**
     * Finds the unit picked at a world position.
     *
     * @param x the world x
     * @param y the world y
     * @return the unit, or {@code null} if no unit is picked there
     */
    @Nullable Unit findUnitAt(int x, int y);
}
