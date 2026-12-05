package org.fogofwarlabs.sc4j.engine.content.registry;

import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.property.TypeProperty;
import org.fogofwarlabs.sc4j.engine.content.type.ContentKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Holds one registered kind: its types with their definitions, its properties and its per-player properties with their initial value sources.
 * The registry fills it; the frozen copy belongs to the content definition.
 *
 * @param <T> the identity type
 */
final class KindEntry<T extends ContentType> {
    private final @NotNull ContentKind<T> kind;

    private final @NotNull TypeRegistry<T> types;
    private final @NotNull List<@NotNull TypeDefinition<T>> definitions;

    private final @NotNull List<@NotNull TypeProperty<?>> properties;
    private final @NotNull List<@NotNull TypeProperty<?>> playerProperties;
    private final @NotNull List<@Nullable TypeProperty<?>> initialValues;

    /**
     * Creates a {@link KindEntry} instance without types.
     *
     * @param kind the kind
     */
    KindEntry(@NotNull ContentKind<T> kind) {
        this.kind = kind;

        this.types       = new TypeRegistry<>(kind.getName());
        this.definitions = new ArrayList<>();

        this.properties       = new ArrayList<>();
        this.playerProperties = new ArrayList<>();
        this.initialValues    = new ArrayList<>();
    }

    private KindEntry(@NotNull KindEntry<T> open) {
        this.kind = open.kind;

        this.types       = open.types;
        this.definitions = List.copyOf(open.definitions);

        this.properties       = List.copyOf(open.properties);
        this.playerProperties = List.copyOf(open.playerProperties);
        this.initialValues    = new ArrayList<>(open.initialValues);
    }

    /**
     * @return the kind
     */
    @NotNull ContentKind<T> getKind() {
        return this.kind;
    }

    /**
     * @return the registry of the types
     */
    @NotNull TypeRegistry<T> getTypes() {
        return this.types;
    }

    /**
     * @return the definitions, at the indices of their types
     */
    @NotNull List<@NotNull TypeDefinition<T>> getDefinitions() {
        return this.definitions;
    }

    /**
     * @return the properties in registration order
     */
    @NotNull List<@NotNull TypeProperty<?>> getProperties() {
        return this.properties;
    }

    /**
     * @return the per-player properties in registration order
     */
    @NotNull List<@NotNull TypeProperty<?>> getPlayerProperties() {
        return this.playerProperties;
    }

    /**
     * Returns the property whose definition values a per-player property starts at.
     *
     * @param playerProperty the per-player property
     * @return the property of the types, or {@code null} for the default of the per-player property
     */
    @Nullable TypeProperty<?> getInitialValues(@NotNull TypeProperty<?> playerProperty) {
        for (int index = 0; index < this.playerProperties.size(); index++) {
            if (this.playerProperties.get(index) == playerProperty) {
                return this.initialValues.get(index);
            }
        }

        return null;
    }


    /**
     * Adds a property at the next position and gives it that position as its index.
     *
     * @param property the property
     * @throws IllegalArgumentException if the property has another position elsewhere
     */
    void addProperty(@NotNull TypeProperty<?> property) {
        property.bindIndex(this.properties.size());

        this.properties.add(property);
    }

    /**
     * Adds a per-player property at the next position and gives it that position as its index.
     *
     * @param property      the per-player property
     * @param initialValues the property of the types whose definition values the per-player property starts at, or {@code null} for its default
     * @throws IllegalArgumentException if the property has another position elsewhere
     */
    void addPlayerProperty(@NotNull TypeProperty<?> property, @Nullable TypeProperty<?> initialValues) {
        property.bindIndex(this.playerProperties.size());

        this.playerProperties.add(property);
        this.initialValues.add(initialValues);
    }

    /**
     * Freezes the registry of the types and creates the frozen copy of this entry.
     *
     * @return the frozen copy
     */
    @NotNull KindEntry<T> freeze() {
        this.types.freeze();

        return new KindEntry<>(this);
    }
}
