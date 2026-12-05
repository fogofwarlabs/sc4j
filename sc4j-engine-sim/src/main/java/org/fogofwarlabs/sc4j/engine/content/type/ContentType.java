package org.fogofwarlabs.sc4j.engine.content.type;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Represents one content element of a mod, named by its {@link ContentId}: a unit type, a weapon type, a faction, a resource kind, an
 * animation set or an element of any other {@link ContentKind} a mod registers. A mod declares each identity once, as a constant or as it
 * reads its data files, and refers to it in source; identities compare by reference. An identity holds no per-game values, which live in
 * the per-game tables; an immutable content object (an animation program or set) holds its own data.
 * <p>
 * An identity has no index of its own: each registry it is registered in gives it the index of its registration position, so one identity
 * may sit at different indices in different registries ({@link TypeRegistry#indexOf}). It carries only a lookup key, a number fixed when it
 * is created and unique in the JVM, that registries find it by; the key has no meaning, differs between machines and never enters the state.
 */
public abstract class ContentType {
    private static final @NotNull AtomicInteger NEXT_LOOKUP_KEY = new AtomicInteger();

    /**
     * Returns the value a state hash mixes for a type reference: the hash code of the content id, the same on every machine. An entity
     * mixes its type references this way because it holds no content definition to look up the indices in.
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
     * @return the content id, the name of the identity in data files, maps, saves and diagnostics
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
