package org.fogofwarlabs.sc4j.engine.resource;

import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Reads the resources of one {@link ResourceType} from their files in one storage format: the engine has a loader for every engine type
 * in its standard pack format, and a mod adds a loader for each type and format of its own.
 *
 * @param <T> the model type of the resources
 */
@FunctionalInterface
public interface ResourceLoader<T> {
    /**
     * Reads one resource.
     *
     * @param files the files of the provider
     * @param path  the path of the resource's file
     * @return the resource, an immutable model object
     * @throws IOException if the file cannot be read or is not a resource of the format
     */
    @NotNull T load(@NotNull ResourceFiles files, @NotNull String path) throws IOException;
}
