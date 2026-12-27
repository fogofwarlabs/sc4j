package org.fogofwarlabs.sc4j.engine.resource.graphics;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

/**
 * Names a value that each frame of a sprite layout may carry, such as the flags of a source format or a point of the picture. Properties
 * are open keys: a game declares its own as constants and they compare by identity. A layout without values of a property gives its default
 * for every frame ({@link SpriteLayout#getValues}).
 *
 * @param <T> the type of the values
 */
public final class FrameProperty<T> {
    private final @NotNull String name;
    private final @NotNull Class<T> type;
    private final @NotNull T defaultValue;

    /**
     * Creates a {@link FrameProperty} instance.
     *
     * @param name         the name of the property, for diagnostics
     * @param type         the type of the values
     * @param defaultValue the value of a frame without its own value
     * @throws IllegalArgumentException if the name is blank or the default value is not of the type
     */
    public FrameProperty(@NotNull String name, @NotNull Class<T> type, @NotNull T defaultValue) {
        if (name.isBlank()) {
            throw Exceptions.newIllegalArgumentException("A frame property needs a name.");
        }

        if (!type.isInstance(defaultValue)) {
            throw Exceptions.newIllegalArgumentException("The default value of {0} is not a {1}.", name, type.getName());
        }

        this.name         = name;
        this.type         = type;
        this.defaultValue = defaultValue;
    }

    /**
     * @return the name of the property, for diagnostics
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the type of the values
     */
    public @NotNull Class<T> getType() {
        return this.type;
    }

    /**
     * @return the value of a frame without its own value
     */
    public @NotNull T getDefaultValue() {
        return this.defaultValue;
    }


    /**
     * {@return a string representation of the object}
     *
     * @implSpec Returns the name of the property.
     */
    @Override
    public @NotNull String toString() {
        return this.name;
    }
}
