package org.fogofwarlabs.sc4j.engine.map;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.DataKey;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Reads the typed extensions ({@link DataKey}) of a map, built ({@link MapModel}) or being built ({@link MapModel.Builder}). A reader of a
 * map file takes this view to look at the data read before it.
 */
public interface MapDataView {
    /**
     * @return the map name
     */
    @NotNull String getName();

    /**
     * Finds the data of an extension.
     *
     * @param <T> the type of the data
     * @param key the key of the extension
     * @return the data, or {@code null} if the map has none of the key
     */
    <T> @Nullable T find(@NotNull DataKey<T> key);

    /**
     * Returns the data of an extension.
     *
     * @param <T> the type of the data
     * @param key the key of the extension
     * @return the data
     * @throws IllegalStateException if the map has no data of the key
     */
    default <T> @NotNull T get(@NotNull DataKey<T> key) {
        T value = this.find(key);

        if (value == null) {
            throw Exceptions.newIllegalStateException("The map {0} has no data {1}.", this.getName(), key);
        }

        return value;
    }
}
