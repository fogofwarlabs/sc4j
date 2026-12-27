package org.fogofwarlabs.sc4j.engine.map.format.json;

import org.fogofwarlabs.sc4j.engine.trigger.TriggerCondition;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Writes the fields of a condition of one condition type of the engine map format; registered with its {@link JsonConditionReader} by type
 * name in {@link JsonTriggerTypes}.
 */
@FunctionalInterface
public interface JsonConditionWriter {
    /**
     * Writes a condition if it is of this type.
     *
     * @param condition the condition
     * @param fields    receives the fields of the condition object, without its type name
     * @return {@code true} if the condition is of this type and its fields are written, {@code false} otherwise
     * @throws IOException if a field cannot be written, such as a region that is not a location of the map
     */
    boolean write(@NotNull TriggerCondition condition, @NotNull JsonTriggerFieldWriter fields) throws IOException;
}
