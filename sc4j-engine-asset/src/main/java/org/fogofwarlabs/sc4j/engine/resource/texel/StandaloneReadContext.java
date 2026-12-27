package org.fogofwarlabs.sc4j.engine.resource.texel;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Holds the shared arena and values of reads that run without a graphics device ({@link ContentReadContext#open}).
 */
final class StandaloneReadContext implements ContentReadContext {
    /**
     * Holds one shared value, loaded once while the load succeeds.
     */
    private static final class SharedValue {
        private @Nullable Object value;

        private SharedValue() {
            this.value = null;
        }

        private synchronized @NotNull Object get(@NotNull Callable<?> loader) throws IOException {
            Object loaded = this.value;

            if (loaded == null) {
                try {
                    loaded = loader.call();
                } catch (IOException | RuntimeException exception) {
                    throw exception;
                } catch (Exception exception) {
                    throw Exceptions.newIOException(exception, "A shared value cannot be loaded: {0}", exception.getMessage());
                }

                if (loaded == null) {
                    throw Exceptions.newIllegalStateException("A shared value loader returned null.");
                }

                this.value = loaded;
            }

            return loaded;
        }
    }


    private final @NotNull Arena arena;
    private final @NotNull Map<@NotNull Object, @NotNull SharedValue> sharedValues;

    private volatile boolean closed;

    /**
     * Creates a {@link StandaloneReadContext} instance with a shared arena.
     */
    StandaloneReadContext() {
        this.arena        = Arena.ofShared();
        this.sharedValues = new ConcurrentHashMap<>();

        this.closed = false;
    }

    /**
     * @return the arena for memory that lives as long as this context, shared by all threads
     */
    @Override
    public @NotNull Arena getArena() {
        return this.arena;
    }

    /**
     * Returns a value shared by key, loading it at the first call for the key. The loader runs once per key while it succeeds; a failed
     * load is tried again at the next call.
     *
     * @param <T>    the type of the value
     * @param key    the key of the value, compared by {@link Object#equals}
     * @param loader loads the value
     * @return the value
     * @throws IllegalStateException if the context is closed
     * @throws IOException           if the loader fails
     */
    @Override
    @SuppressWarnings("unchecked")
    public <T> @NotNull T getShared(@NotNull Object key, @NotNull Callable<T> loader) throws IOException {
        if (this.closed) {
            throw Exceptions.newIllegalStateException("The read context is closed.");
        }

        return (T) this.sharedValues.computeIfAbsent(key, ignored -> new SharedValue()).get(loader);
    }


    /**
     * Closes the arena and drops the shared values; a closed context ignores the call.
     */
    @Override
    public synchronized void close() {
        if (this.closed) {
            return;
        }

        this.closed = true;

        this.sharedValues.clear();
        this.arena.close();
    }
}
