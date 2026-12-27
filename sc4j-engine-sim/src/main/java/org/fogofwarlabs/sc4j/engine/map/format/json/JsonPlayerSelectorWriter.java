package org.fogofwarlabs.sc4j.engine.map.format.json;

import org.fogofwarlabs.sc4j.engine.trigger.PlayerSelector;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Writes the fields of a player selector of one selector type of the engine map format; registered with its {@link JsonPlayerSelectorReader}
 * by type name in {@link JsonTriggerTypes}.
 */
@FunctionalInterface
public interface JsonPlayerSelectorWriter {
    /**
     * Writes a player selector if it is of this type.
     *
     * @param player the player selector
     * @param fields receives the fields of the selector object, without its type name; a selector without fields is written as its type name
     * @return {@code true} if the selector is of this type and its fields are written, {@code false} otherwise
     * @throws IOException if a field cannot be written, such as a region that is not a location of the map
     */
    boolean write(@NotNull PlayerSelector player, @NotNull JsonTriggerFieldWriter fields) throws IOException;
}
