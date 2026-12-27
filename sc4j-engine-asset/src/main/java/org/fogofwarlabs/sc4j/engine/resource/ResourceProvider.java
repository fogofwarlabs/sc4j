package org.fogofwarlabs.sc4j.engine.resource;

import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Loads the resources of a mod as model objects, by {@link ResourceType} and {@link ResourceKey}. A mod registers one provider
 * ({@code ModRegistration#registerResourceProvider} of the mod API); the engine's client, its renderer and the mod's scenes read every
 * picture, sound, font and file through it. The engine types are the constants of {@link ResourceTypes}; a mod's provider may offer types of
 * its own.
 * <p>
 * Contract of {@link #load}:
 * <ul>
 *     <li>It runs outside the simulation and may run on several threads at once, such as the background preparations of GPU uploads; an
 *     implementation is thread-safe and decides itself how it blocks, for example by reading parts of its sources one thread at a time.</li>
 *     <li>It returns an immutable model object of the type's model class, never {@code null}. Loading the same key twice returns equal
 *     objects; whether it returns the same instance (a cache) is up to the provider.</li>
 *     <li>A key the provider does not have, or a resource type the provider does not offer at all, throws
 *     {@link ResourceNotFoundException}. A resource that exists but cannot be read or is malformed throws another {@link IOException} that
 *     names the resource.</li>
 * </ul>
 * {@link #contains} tells whether a key exists, for a resource that is optional; it follows the same thread rule and never returns
 * {@code true} for a key that {@link #load} does not have.
 * <p>
 * The simulation never calls a provider: content, the animation library included, is read before the games are created.
 */
public interface ResourceProvider {
    /**
     * Loads a resource.
     *
     * @param <T>  the model type
     * @param type the resource type
     * @param key  the key of the resource
     * @return the resource
     * @throws ResourceNotFoundException if the provider has no resource of the type under the key, or does not offer the type
     * @throws IOException               if the resource cannot be read
     */
    <T> @NotNull T load(@NotNull ResourceType<T> type, @NotNull ResourceKey key) throws IOException;

    /**
     * Tells whether the provider has a resource, for a reader whose resource is optional. The default loads the resource and tells
     * {@link ResourceNotFoundException} apart from the other failures; a provider that knows its keys answers without loading.
     *
     * @param type the resource type
     * @param key  the key of the resource
     * @return {@code true} if the provider has a resource of the type under the key, {@code false} if it has none or does not offer the type
     * @throws IOException if the resource exists but cannot be read
     */
    default boolean contains(@NotNull ResourceType<?> type, @NotNull ResourceKey key) throws IOException {
        try {
            this.load(type, key);
        } catch (ResourceNotFoundException exception) {
            return false;
        }

        return true;
    }
}
