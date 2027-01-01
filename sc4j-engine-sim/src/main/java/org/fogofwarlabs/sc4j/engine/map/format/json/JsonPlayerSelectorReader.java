package org.fogofwarlabs.sc4j.engine.map.format.json;

import org.fogofwarlabs.sc4j.engine.trigger.PlayerSelector;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Builds the player selector of one selector type of the engine map format from its fields; registered by type name in
 * {@link JsonTriggerTypes}.
 */
@FunctionalInterface
public interface JsonPlayerSelectorReader {
    /**
     * Reads a player selector.
     *
     * @param fields the fields of the selector object, none for a selector named by its type name alone
     * @return the player selector
     * @throws IOException if a field is missing or invalid
     */
    @NotNull PlayerSelector read(@NotNull JsonTriggerFieldReader fields) throws IOException;
}
