package org.fogofwarlabs.sc4j.engine.map.format.json;

import org.fogofwarlabs.sc4j.engine.trigger.TriggerAction;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Writes the fields of an action of one action type of the engine map format; registered with its {@link JsonActionReader} by type name in
 * {@link JsonTriggerTypes}.
 */
@FunctionalInterface
public interface JsonActionWriter {
    /**
     * Writes an action if it is of this type.
     *
     * @param action the action
     * @param fields receives the fields of the action object, without its type name
     * @return {@code true} if the action is of this type and its fields are written, {@code false} otherwise
     * @throws IOException if a field cannot be written, such as a region that is not a location of the map
     */
    boolean write(@NotNull TriggerAction action, @NotNull JsonTriggerFieldWriter fields) throws IOException;
}
