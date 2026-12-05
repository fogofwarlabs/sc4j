package org.fogofwarlabs.sc4j.engine.resource;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

/**
 * Names one kind of resource that a {@link ResourceProvider} loads, with the class of its model objects. Types are open keys: the engine
 * declares its own ({@link ResourceTypes}) and a mod declares the types of its own formats the same way, as constants. Types compare by
 * identity.
 *
 * @param <T> the model type of the resources
 */
public final class ResourceType<T> {
    private final @NotNull String name;
    private final @NotNull Class<T> modelClass;

    /**
     * Creates a {@link ResourceType} instance.
     *
     * @param name       the name of the type, for diagnostics, such as {@code "sprite sheet"}
     * @param modelClass the class of the model objects of the type
     * @throws IllegalArgumentException if the name is blank
     */
    public ResourceType(@NotNull String name, @NotNull Class<T> modelClass) {
        if (name.isBlank()) {
            throw Exceptions.newIllegalArgumentException("A resource type needs a name.");
        }

        this.name       = name;
        this.modelClass = modelClass;
    }

    /**
     * @return the name of the type, for diagnostics
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the class of the model objects of the type
     */
    public @NotNull Class<T> getModelClass() {
        return this.modelClass;
    }


    /**
     * Casts a loaded object to the model type.
     *
     * @param resource the loaded object
     * @return the object as the model type
     * @throws ClassCastException if the object is not of the model class
     */
    public @NotNull T cast(@NotNull Object resource) {
        return this.modelClass.cast(resource);
    }

    /**
     * {@return a string representation of the object}
     *
     * @implSpec Returns the name of the type.
     */
    @Override
    public @NotNull String toString() {
        return this.name;
    }
}
