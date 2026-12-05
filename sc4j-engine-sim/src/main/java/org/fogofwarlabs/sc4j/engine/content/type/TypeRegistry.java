package org.fogofwarlabs.sc4j.engine.content.type;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * Holds the identities of one content kind in registration order and owns their indices.
 * <p>
 * Determinism contract: the index of an identity is its registration position in this registry, starting at {@code 0}, so two machines that
 * register the same identities in the same order get the same indices. The index belongs to the registry, not to the identity: one identity
 * may be registered in several registries, at a different position in each. {@link #freeze()} ends the registration; the identities, their
 * order and their indices never change afterwards. Lookups never depend on hash order: {@link #indexOf} probes a table keyed by the
 * identity's lookup key and allocates nothing, {@link #find(ContentId)} is meant for loading.
 *
 * @param <T> the identity type
 */
public final class TypeRegistry<T extends ContentType> {
    /**
     * The index of an identity that is not registered, and the stored value of a type reference that names no type.
     */
    public static final int NO_INDEX = TypeIndexTable.NO_VALUE;

    /**
     * Creates a frozen {@link TypeRegistry} instance of a fixed list of identities, for identities that no content definition holds, such as the
     * visual types of a pool outside a game ({@link org.fogofwarlabs.sc4j.engine.animation.system.VisualState}): the index of an identity is its
     * position in the list. Every part that keeps the same instance shares its indices.
     *
     * @param <T>      the identity type
     * @param kindName the name of the content kind, for diagnostics
     * @param types    the identities in index order
     * @return the created {@link TypeRegistry} instance, frozen
     * @throws IllegalArgumentException if an identity or a content id is listed twice
     */
    public static <T extends ContentType> @NotNull TypeRegistry<T> of(@NotNull String kindName, @NotNull List<? extends @NotNull T> types) {
        TypeRegistry<T> registry = new TypeRegistry<>(kindName);

        for (T type : types) {
            registry.register(type);
        }

        registry.freeze();

        return registry;
    }


    private final @NotNull String kindName;

    private final @NotNull List<@NotNull T> types;
    private final @NotNull TypeIndexTable indices;
    private final @NotNull Map<@NotNull ContentId, @NotNull T> typesById;

    private boolean frozen;

    /**
     * Creates a {@link TypeRegistry} instance without types, open for registrations.
     *
     * @param kindName the name of the content kind, for diagnostics
     */
    public TypeRegistry(@NotNull String kindName) {
        this.kindName = kindName;

        this.types     = new ArrayList<>();
        this.indices   = new TypeIndexTable();
        this.typesById = new LinkedHashMap<>();

        this.frozen = false;
    }

    /**
     * @return the name of the content kind, for diagnostics
     */
    public @NotNull String getKindName() {
        return this.kindName;
    }

    /**
     * @return the number of registered identities
     */
    public int getCount() {
        return this.types.size();
    }

    /**
     * @return the registered identities in registration order, unmodifiable
     */
    public @NotNull List<@NotNull T> getTypes() {
        return Collections.unmodifiableList(this.types);
    }

    /**
     * @return {@code true} if the registration is ended, {@code false} otherwise
     */
    public boolean isFrozen() {
        return this.frozen;
    }


    /**
     * Registers an identity at the next index.
     *
     * @param type the identity
     * @return the registered identity, for constant declarations
     * @throws IllegalArgumentException if the identity or another one of its content id is already registered here
     * @throws IllegalStateException    if the registry is frozen
     */
    public @NotNull T register(@NotNull T type) {
        if (this.frozen) {
            throw Exceptions.newIllegalStateException("The {0} registry is frozen; {1} cannot be registered.", this.kindName, type);
        }

        if (this.contains(type) || this.typesById.containsKey(type.getId())) {
            throw Exceptions.newIllegalArgumentException("The {0} {1} is already registered.", this.kindName, type);
        }

        this.indices.add(type, this.types.size());
        this.typesById.put(type.getId(), type);
        this.types.add(type);

        return type;
    }

    /**
     * Ends the registration; later registrations fail. Freezing again has no effect.
     */
    public void freeze() {
        this.frozen = true;
    }

    /**
     * Returns the identity at an index.
     *
     * @param index the registration-order index
     * @return the identity
     * @throws IndexOutOfBoundsException if no identity has the index
     */
    public @NotNull T get(int index) {
        if (index < 0 || index >= this.types.size()) {
            throw Exceptions.newIndexOutOfBoundsException("No {0} has the index {1}; {2} are registered.", this.kindName, index, this.types.size());
        }

        return this.types.get(index);
    }

    /**
     * Returns the identity of a content id. Meant for loading data files and maps, not for the tick.
     *
     * @param id the content id
     * @return the identity
     * @throws IllegalArgumentException if no identity of the id is registered here
     */
    public @NotNull T get(@NotNull ContentId id) {
        T type = this.typesById.get(id);

        if (type == null) {
            throw Exceptions.newIllegalArgumentException("No {0} {1} is registered.", this.kindName, id);
        }

        return type;
    }

    /**
     * Finds the identity of a content id. Meant for loading data files and maps, not for the tick.
     *
     * @param id the content id
     * @return the identity, or {@code null} if no identity of the id is registered here
     */
    public @Nullable T find(@NotNull ContentId id) {
        return this.typesById.get(id);
    }

    /**
     * Checks whether an identity is registered here.
     *
     * @param type the identity
     * @return {@code true} if the identity is registered in this registry, {@code false} otherwise
     */
    public boolean contains(@NotNull ContentType type) {
        return this.indices.get(type) != NO_INDEX;
    }

    /**
     * Returns the index of an identity in this registry. Allocates nothing.
     *
     * @param type the identity
     * @return the registration-order index, or {@link #NO_INDEX} if the identity is not registered here
     */
    public int indexOf(@NotNull ContentType type) {
        return this.indices.get(type);
    }

    /**
     * Returns the index of an optional identity that must be registered here, for resolving a type reference of a definition or a write to a
     * type reference column.
     *
     * @param type the identity, or {@code null} for none
     * @return the index, or {@link #NO_INDEX} if the identity is {@code null}
     * @throws IllegalArgumentException if the identity is not registered here
     */
    public int requireIndex(@Nullable T type) {
        if (type == null) {
            return NO_INDEX;
        }

        int index = this.indices.get(type);

        if (index == NO_INDEX) {
            throw Exceptions.newIllegalArgumentException("The {0} {1} is not registered.", this.kindName, type);
        }

        return index;
    }

    /**
     * Returns the identity a stored type reference names.
     *
     * @param index the stored index, {@link #NO_INDEX} for none
     * @return the identity, or {@code null} for {@link #NO_INDEX}
     * @throws IndexOutOfBoundsException if the index names no identity
     */
    public @Nullable T resolve(int index) {
        return index == NO_INDEX ? null : this.get(index);
    }
}
