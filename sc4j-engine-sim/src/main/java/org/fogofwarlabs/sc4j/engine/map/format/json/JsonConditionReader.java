package org.fogofwarlabs.sc4j.engine.map.format.json;

import org.fogofwarlabs.sc4j.engine.trigger.TriggerCondition;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Builds the condition of one condition type of the engine map format from its fields; registered by type name in {@link JsonTriggerTypes}.
 */
@FunctionalInterface
public interface JsonConditionReader {
    /**
     * Reads a condition.
     *
     * @param fields the fields of the condition object
     * @return the condition
     * @throws IOException if a field is missing or invalid
     */
    @NotNull TriggerCondition read(@NotNull JsonTriggerFieldReader fields) throws IOException;
}
