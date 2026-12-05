package org.fogofwarlabs.sc4j.engine.content.property;

import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Reads the value of a property from a data file: the reader of a value object, such as a splash profile, that a {@link ConstantProperty}
 * or a {@link ValueProperty} declares.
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
