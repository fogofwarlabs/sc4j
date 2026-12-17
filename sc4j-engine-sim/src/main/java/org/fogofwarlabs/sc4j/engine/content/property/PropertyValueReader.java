package org.fogofwarlabs.sc4j.engine.content.property;

import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Reads the value object of a {@link ConstantProperty} or a {@link ValueProperty} from a data file.
 *
 * @param <V> the value type
 */
@FunctionalInterface
public interface PropertyValueReader<V> {
    /**
     * Reads a value.
     *
     * @param value    the parsed JSON value
     * @param location the location of the value, for diagnostics
     * @param context  resolves the content ids the value names
     * @return the value
     * @throws IOException if the value is not a value of the property or names a missing type
     */
    @NotNull V read(@NotNull Object value, @NotNull String location, @NotNull PropertyReadContext context) throws IOException;
}
