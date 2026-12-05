package org.fogofwarlabs.sc4j.engine.content.registry;

import org.fogofwarlabs.sc4j.engine.content.property.TypeProperty;
import org.fogofwarlabs.sc4j.engine.content.type.ContentKind;
import org.fogofwarlabs.sc4j.engine.content.type.TypeResolver;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Describes the content kinds of a content and the properties of each kind: the schema data file readers and the per-game tables are driven
 * by. The open {@link ContentRegistry} is one while a mod registers; the frozen {@link ContentDefinition} is one afterwards. As a
 * {@link TypeResolver} it also gives the types registered so far.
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
