package org.fogofwarlabs.sc4j.engine.content.property;

import org.fogofwarlabs.sc4j.engine.content.type.ContentKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Resolves the content ids a property value names in a data file: the reader of a pack or a map, which knows the namespace of bare ids and
 * the types declared so far.
 */
public interface PropertyReadContext {
    /**
     * Returns the identity a content id names.
     *
     * @param <T>      the identity type
     * @param kind     the kind of the identity
     * @param text     the content id, bare in the namespace of the data file or full
     * @param location the location of the id, for diagnostics
     * @return the identity
     * @throws IOException if the text is not a content id or no identity of the kind has it
     */
    <T extends ContentType> @NotNull T resolve(@NotNull ContentKind<T> kind, @NotNull String text, @NotNull String location) throws IOException;
}
