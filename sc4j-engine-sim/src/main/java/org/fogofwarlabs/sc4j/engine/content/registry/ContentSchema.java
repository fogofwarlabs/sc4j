package org.fogofwarlabs.sc4j.engine.content.registry;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.property.TypeProperty;
import org.fogofwarlabs.sc4j.engine.content.type.ContentKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.TypeResolver;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Describes the content kinds of a content and the properties of each kind, as a {@link TypeResolver} of the types registered so far. The
 * open {@link ContentRegistry} and the frozen {@link ContentDefinition} implement it.
 */
public interface ContentSchema extends TypeResolver {
    /**
     * @return the registered kinds in registration order, the engine kinds first; the order of the per-game tables
     */
    @NotNull List<@NotNull ContentKind<?>> getKinds();

    /**
     * Returns the properties of the types of a kind.
     *
     * @param kind the kind
     * @return the properties in registration order, the engine properties first
     * @throws IllegalArgumentException if the kind is not registered
     */
    @NotNull List<@NotNull TypeProperty<?>> getProperties(@NotNull ContentKind<?> kind);

    /**
     * Returns the per-player properties of the types of a kind.
     *
     * @param kind the kind
     * @return the properties in registration order, the engine properties first
     * @throws IllegalArgumentException if the kind is not registered
     */
    @NotNull List<@NotNull TypeProperty<?>> getPlayerProperties(@NotNull ContentKind<?> kind);


    /**
     * Finds a registered kind by its name.
     *
     * @param name the kind name, the section name in data files
     * @return the kind, or {@code null} if no registered kind has the name
     */
    default @Nullable ContentKind<?> findKind(@NotNull String name) {
        for (ContentKind<?> kind : this.getKinds()) {
            if (kind.getName().equals(name)) {
                return kind;
            }
        }

        return null;
    }

    /**
     * Finds a property of the types of a kind by its name.
     *
     * @param kind the kind
     * @param name the property name, the field name in data files
     * @return the property, or {@code null} if the kind has no property of the name
     * @throws IllegalArgumentException if the kind is not registered
     */
    default @Nullable TypeProperty<?> findProperty(@NotNull ContentKind<?> kind, @NotNull String name) {
        return findByName(this.getProperties(kind), name);
    }

    /**
     * Finds a per-player property of the types of a kind by its name.
     *
     * @param kind the kind
     * @param name the property name, the field name in data files
     * @return the property, or {@code null} if the kind has no per-player property of the name
     * @throws IllegalArgumentException if the kind is not registered
     */
    default @Nullable TypeProperty<?> findPlayerProperty(@NotNull ContentKind<?> kind, @NotNull String name) {
        return findByName(this.getPlayerProperties(kind), name);
    }

    /**
     * Returns the index of the kind of an optional identity among the registered kinds ({@link #getKinds()}); with the index of the identity in
     * the registry of its kind ({@link #requireIndex}) it names the identity in a stored form ({@link #findType(int, int)}).
     *
     * @param type the identity, or {@code null} for none
     * @return the kind index, or {@link TypeRegistry#NO_INDEX} if the identity is {@code null}
     * @throws IllegalArgumentException if the kind of the identity is not registered
     */
    default int requireKindIndex(@Nullable ContentType type) {
        if (type == null) {
            return TypeRegistry.NO_INDEX;
        }

        int kindIndex = this.getKinds().indexOf(type.getKind());

        if (kindIndex < 0) {
            throw Exceptions.newIllegalArgumentException("The kind of the type {0} is not registered.", type);
        }

        return kindIndex;
    }

    /**
     * Finds the identity a kind index ({@link #requireKindIndex}) and an index in the registry of that kind ({@link #requireIndex}) name.
     *
     * @param kindIndex the kind index, or {@link TypeRegistry#NO_INDEX} for none
     * @param index     the index of the identity in the registry of its kind
     * @return the identity, or {@code null} if the kind index is {@link TypeRegistry#NO_INDEX}
     * @throws IndexOutOfBoundsException if no kind or no identity of the kind has the index
     */
    default @Nullable ContentType findType(int kindIndex, int index) {
        if (kindIndex == TypeRegistry.NO_INDEX) {
            return null;
        }

        return this.getTypes(this.getKinds().get(kindIndex)).get(index);
    }

    /**
     * Finds a property of a list by its name.
     *
     * @param properties the properties
     * @param name       the property name
     * @return the property, or {@code null} if no property of the list has the name
     */
    private static @Nullable TypeProperty<?> findByName(@NotNull List<@NotNull TypeProperty<?>> properties, @NotNull String name) {
        for (TypeProperty<?> property : properties) {
            if (property.getName().equals(name)) {
                return property;
            }
        }

        return null;
    }
}
