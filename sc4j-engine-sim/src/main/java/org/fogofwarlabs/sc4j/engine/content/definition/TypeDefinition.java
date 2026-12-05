package org.fogofwarlabs.sc4j.engine.content.definition;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.property.ReferenceListProperty;
import org.fogofwarlabs.sc4j.engine.content.property.TypeProperty;
import org.fogofwarlabs.sc4j.engine.content.property.TypeSetProperty;
import org.fogofwarlabs.sc4j.engine.content.type.ContentKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * Holds the initial values of one type: the properties a definition sets, each a value of the property's type; every other registered property
 * of the kind has its default. Each game copies the values into the per-game table of the kind when it is created. A definition is immutable;
 * type references are identities that must be registered in the same content.
 *
 * @param <T> the identity type
 */
public final class TypeDefinition<T extends ContentType> {
    /**
     * Builds {@link TypeDefinition} instances. Every property starts unset, at its default.
     *
     * @param <T> the identity type
     */
    public static final class Builder<T extends ContentType> {
        private final @NotNull ContentKind<T> kind;
        private final @NotNull Map<@NotNull TypeProperty<?>, @Nullable Object> values;

        /**
         * Creates a {@link Builder} instance with every property unset.
         *
         * @param kind the kind of the type
         */
        public Builder(@NotNull ContentKind<T> kind) {
            this.kind   = kind;
            this.values = new LinkedHashMap<>();
        }

        /**
         * Sets the value of a property; a later value of the same property replaces it.
         *
         * @param <V>      the value type
         * @param property the property
         * @param value    the value, {@code null} only for a property that allows it
         * @return this instance for chaining
         * @throws IllegalArgumentException if the value is {@code null} and the property does not allow it
         */
        public <V> @NotNull Builder<T> set(@NotNull TypeProperty<V> property, @Nullable V value) {
            if (value == null && !property.isNullable()) {
                throw Exceptions.newIllegalArgumentException("The property {0} has no null value.", property);
            }

            this.values.put(property, property.copyValue(value));

            return this;
        }

        /**
         * Adds a member to the type set of a property.
         *
         * @param <R>      the member identity type
         * @param property the property
         * @param member   the member
         * @return this instance for chaining
         */
        @SuppressWarnings("unchecked")
        public <R extends ContentType> @NotNull Builder<T> add(@NotNull TypeSetProperty<R> property, @NotNull R member) {
            // The builder stores a value of the property's type under the property.
            Set<R> current = (Set<R>) this.values.get(property);
            Set<R> members = new LinkedHashSet<>(current != null ? current : property.getDefaultValue());

            members.add(member);

            return this.set(property, members);
        }

        /**
         * Adds a type at the end of the list of a property.
         *
         * @param <R>      the referenced identity type
         * @param property the property
         * @param type     the type
         * @return this instance for chaining
         */
        @SuppressWarnings("unchecked")
        public <R extends ContentType> @NotNull Builder<T> add(@NotNull ReferenceListProperty<R> property, @NotNull R type) {
            // The builder stores a value of the property's type under the property.
            List<R> current = (List<R>) this.values.get(property);
            List<R> types = new ArrayList<>(current != null ? current : property.getDefaultValue());

            types.add(type);

            return this.set(property, types);
        }


        /**
         * Builds a {@link TypeDefinition} instance from the current values.
         *
         * @return the built {@link TypeDefinition} instance
         */
        public @NotNull TypeDefinition<T> build() {
            return new TypeDefinition<>(this.kind, new LinkedHashMap<>(this.values));
        }
    }

    private final @NotNull ContentKind<T> kind;
    private final @NotNull Map<@NotNull TypeProperty<?>, @Nullable Object> values;

    private TypeDefinition(@NotNull ContentKind<T> kind, @NotNull Map<@NotNull TypeProperty<?>, @Nullable Object> values) {
        this.kind   = kind;
        this.values = Collections.unmodifiableMap(values);
    }

    /**
     * @return the kind of the type
     */
    public @NotNull ContentKind<T> getKind() {
        return this.kind;
    }

    /**
     * @return the properties the definition sets, in the order they were first set
     */
    public @NotNull List<@NotNull TypeProperty<?>> getProperties() {
        return List.copyOf(this.values.keySet());
    }

    /**
     * Returns the value of a property.
     *
     * @param <V>      the value type
     * @param property the property
     * @return the value the definition sets, or the default of the property
     */
    @SuppressWarnings("unchecked")
    public <V> @Nullable V get(@NotNull TypeProperty<V> property) {
        if (!this.values.containsKey(property)) {
            return property.getDefaultValue();
        }

        // The builder stores a value of the property's type under the property.
        return (V) this.values.get(property);
    }

    /**
     * Checks whether the definition sets a property.
     *
     * @param property the property
     * @return {@code true} if the definition sets the property, {@code false} if the property has its default
     */
    public boolean has(@NotNull TypeProperty<?> property) {
        return this.values.containsKey(property);
    }
}
