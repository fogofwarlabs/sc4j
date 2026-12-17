package org.fogofwarlabs.sc4j.engine.content.type;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Represents one content element of a mod, named by its {@link ContentId}, such as a unit type, a faction or an element of any other
 * {@link ContentKind}. Identities compare by reference and hold no per-game values; an immutable content object (an animation program or set)
 * holds its own data.
 * <p>
 * Each registry gives an identity the index of its registration position ({@link TypeRegistry#indexOf}). The identity carries only a lookup
 * key, unique in the JVM, that registries find it by; the key differs between machines and never enters the state.
 */
public abstract class ContentType {
    private static final @NotNull AtomicInteger NEXT_LOOKUP_KEY = new AtomicInteger();

    /**
     * Returns the value a state hash mixes for a type reference: the hash code of the content id, the same on every machine.
     *
     * @param type the type, or {@code null} for none
     * @return the hash code of the content id, or {@code 0} for none
     */
    public static int hashOf(@Nullable ContentType type) {
        return type != null ? type.id.hashCode() : 0;
    }


    private final @NotNull ContentId id;
    private final int lookupKey;

    /**
     * Creates a {@link ContentType} instance.
     *
     * @param id the content id, unique in every registry the identity is registered in
     */
    protected ContentType(@NotNull ContentId id) {
        this.id        = id;
        this.lookupKey = NEXT_LOOKUP_KEY.getAndIncrement();
    }

    /**
     * @return the content id, the name of the identity in data files, maps, saved games and diagnostics
     */
    public final @NotNull ContentId getId() {
        return this.id;
    }

    /**
     * @return the kind of the identity, which names the registry it belongs to in a content
     */
    public abstract @NotNull ContentKind<?> getKind();

    /**
     * @return the lookup key the registries find this identity by, unique in the JVM
     */
    final int getLookupKey() {
        return this.lookupKey;
    }


    /**
     * @return the content id, for diagnostics
     */
    @Override
    public final @NotNull String toString() {
        return this.id.toString();
    }
}
