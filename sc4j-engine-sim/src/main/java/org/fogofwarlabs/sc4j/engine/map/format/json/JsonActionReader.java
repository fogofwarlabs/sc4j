package org.fogofwarlabs.sc4j.engine.map.format.json;

import org.fogofwarlabs.sc4j.engine.trigger.TriggerAction;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Builds the action object of one action type of the engine map format from its fields; registered by type name in {@link JsonTriggerTypes}.
 */
@FunctionalInterface
public interface JsonActionReader {
    /**
     * Reads an action.
     *
     * @param fields the fields of the action object
     * @return the action
     * @throws IOException if a field is missing or invalid
     */
    @NotNull TriggerAction read(@NotNull JsonTriggerFields fields) throws IOException;
}
