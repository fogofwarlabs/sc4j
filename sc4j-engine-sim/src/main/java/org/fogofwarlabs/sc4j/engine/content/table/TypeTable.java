package org.fogofwarlabs.sc4j.engine.content.table;

import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.property.*;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.type.ContentKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.value.CollisionShape;
import org.fogofwarlabs.sc4j.engine.content.value.Footprint;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Set;

/**
 * Holds the per-game values of the types of one content kind: one column per stored property of the kind, one row per type at the type index.
 * A game creates the table from the content definition when it is created, so every game starts from the definitions and changes only its own
 * copy; the write, hash and snapshot rules of {@link PropertyTable} apply.
 * <p>
 * The typed accessors name the property and the type; an index form exists only through the column of a property ({@code getColumn}).
 *
 * @param <T> the identity type
 */
public final class TypeTable<T extends ContentType> extends PropertyTable<T> {
    /**
     * Creates a {@link TypeTable} instance from the definitions of the types of a kind.
     *
     * @param content the content definition
     * @param kind    the kind
     * @throws IllegalArgumentException if a definition refers to a type that is not registered in the content
     */
    TypeTable(@NotNull ContentDefinition content, @NotNull ContentKind<T> kind) {
        super(content, kind, content.getProperties(kind), content.getTypes(kind).getCount());

        for (int index = 0; index < this.getTypeCount(); index++) {
            TypeDefinition<T> definition = content.getDefinition(kind, index);

            for (TypeProperty<?> property : this.getStoredProperties()) {
                this.copyInitialValue(property, index, definition);
            }
        }
    }

    private <V> void copyInitialValue(@NotNull TypeProperty<V> property, int index, @NotNull TypeDefinition<T> definition) {
        this.initialize(property, index, definition.get(property));
    }

    /**
     * Sets the value of a stored property of any family, written through the property itself, such as a value a schema-driven reader read
     * (map settings). Code that names an engine property uses the typed setters.
     *
     * @param <V>      the value type
     * @param property the property
     * @param type     the type
     * @param value    the value
     * @throws IllegalArgumentException if the property is not a stored property of the table or a type is not registered in the content
     */
    public <V> void setValue(@NotNull TypeProperty<V> property, @NotNull T type, @Nullable V value) {
        this.initialize(property, this.requireIndex(type), value);
    }

    /**
     * @param property the property
     * @param type     the type
     * @return the value of the type
     * @throws IllegalArgumentException if the property is not a stored property of the table or the type is not registered in the content
     */
    public int get(@NotNull IntProperty property, @NotNull T type) {
        return this.getColumn(property).get(this.requireIndex(type));
    }

    /**
     * Sets the value of a type.
     *
     * @param property the property
     * @param type     the type
     * @param value    the value
     * @throws IllegalArgumentException if the property is not a stored property of the table or the type is not registered in the content
     */
    public void set(@NotNull IntProperty property, @NotNull T type, int value) {
        this.getColumn(property).set(this.requireIndex(type), value);
    }

    /**
     * @param property the property
     * @param type     the type
     * @return the value of the type
     * @throws IllegalArgumentException if the property is not a stored property of the table or the type is not registered in the content
     */
    public boolean get(@NotNull BooleanProperty property, @NotNull T type) {
        return this.getColumn(property).get(this.requireIndex(type));
    }

    /**
     * Sets the value of a type.
     *
     * @param property the property
     * @param type     the type
     * @param value    the value
     * @throws IllegalArgumentException if the property is not a stored property of the table or the type is not registered in the content
     */
    public void set(@NotNull BooleanProperty property, @NotNull T type, boolean value) {
        this.getColumn(property).set(this.requireIndex(type), value);
    }

    /**
     * @param <R>      the referenced identity type
     * @param property the property
     * @param type     the type
     * @return the referenced type, or {@code null} for none
     * @throws IllegalArgumentException  if the property is not a stored property of the table or the type is not registered in the content
     * @throws IndexOutOfBoundsException if the stored index names no registered type
     */
    public <R extends ContentType> @Nullable R get(@NotNull ReferenceProperty<R> property, @NotNull T type) {
        return this.getContent().getTypes(property.getReferencedKind()).resolve(this.getColumn(property).get(this.requireIndex(type)));
    }

    /**
     * Sets the referenced type of a type.
     *
     * @param <R>      the referenced identity type
     * @param property the property
     * @param type     the type
     * @param value    the referenced type registered in the same content, or {@code null} for none
     * @throws IllegalArgumentException if the property is not a stored property of the table or a type is not registered in the content
     */
    public <R extends ContentType> void set(@NotNull ReferenceProperty<R> property, @NotNull T type, @Nullable R value) {
        this.getColumn(property).set(this.requireIndex(type), this.getContent().getTypes(property.getReferencedKind()).requireIndex(value));
    }

    /**
     * @param property the property
     * @param type     the type
     * @param kind     the resource kind
     * @return the amount of the resource kind
     * @throws IllegalArgumentException if the property is not a stored property of the table or a type is not registered in the content
     */
    public int get(@NotNull CostProperty property, @NotNull T type, @NotNull ResourceKind kind) {
        return this.getColumn(property).get(this.getCostIndex(type, kind));
    }

    /**
     * Sets the amount of one resource kind of a type.
     *
     * @param property the property
     * @param type     the type
     * @param kind     the resource kind
     * @param value    the amount
     * @throws IllegalArgumentException if the property is not a stored property of the table or a type is not registered in the content
     */
    public void set(@NotNull CostProperty property, @NotNull T type, @NotNull ResourceKind kind, int value) {
        this.getColumn(property).set(this.getCostIndex(type, kind), value);
    }

    private int getCostIndex(@NotNull T type, @NotNull ResourceKind kind) {
        TypeRegistry<ResourceKind> kinds = this.getContent().getTypes(ResourceKind.KIND);

        return this.requireIndex(type) * kinds.getCount() + kinds.requireIndex(kind);
    }

    /**
     * Checks whether the type set of a type holds a member.
     *
     * @param <R>      the member identity type
     * @param property the property
     * @param type     the type
     * @param member   the member
     * @return {@code true} if the set holds the member, {@code false} otherwise or if the member is not registered in the content
     * @throws IllegalArgumentException if the property is not a stored property of the table or the type is not registered in the content
     */
    public <R extends ContentType> boolean has(@NotNull TypeSetProperty<R> property, @NotNull T type, @NotNull R member) {
        int memberIndex = this.getContent().getTypes(property.getMemberKind()).indexOf(member);

        return TypeSetProperty.contains(this.getColumn(property), property.getWidth(this.getContent()), this.requireIndex(type), memberIndex);
    }

    /**
     * Sets the type set of a type.
     *
     * @param <R>      the member identity type
     * @param property the property
     * @param type     the type
     * @param members  the members
     * @throws IllegalArgumentException if the property is not a stored property of the table or a type is not registered in the content
     */
    public <R extends ContentType> void set(@NotNull TypeSetProperty<R> property, @NotNull T type, @NotNull Set<R> members) {
        this.initialize(property, this.requireIndex(type), members);
    }

    /**
     * @param <K>      the identity type of the amount kind
     * @param property the property
     * @param type     the type
     * @param key      the type of the amount kind
     * @return the amount of the key
     * @throws IllegalArgumentException if the property is not a stored property of the table or a type is not registered in the content
     */
    public <K extends ContentType> int get(@NotNull AmountsProperty<K> property, @NotNull T type, @NotNull K key) {
        return this.getColumn(property).get(this.getAmountIndex(property, type, key));
    }

    /**
     * Sets the amount of one type of the amount kind for a type.
     *
     * @param <K>      the identity type of the amount kind
     * @param property the property
     * @param type     the type
     * @param key      the type of the amount kind
     * @param value    the amount
     * @throws IllegalArgumentException if the property is not a stored property of the table or a type is not registered in the content
     */
    public <K extends ContentType> void set(@NotNull AmountsProperty<K> property, @NotNull T type, @NotNull K key, int value) {
        this.getColumn(property).set(this.getAmountIndex(property, type, key), value);
    }

    private <K extends ContentType> int getAmountIndex(@NotNull AmountsProperty<K> property, @NotNull T type, @NotNull K key) {
        TypeRegistry<K> keys = this.getContent().getTypes(property.getAmountKind());

        return this.requireIndex(type) * keys.getCount() + keys.requireIndex(key);
    }

    /**
     * @param property the property
     * @param type     the type
     * @return the footprint of the type, a new value
     * @throws IllegalArgumentException if the property is not a stored property of the table or the type is not registered in the content
     */
    public @NotNull Footprint get(@NotNull FootprintProperty property, @NotNull T type) {
        IntColumn values = this.getColumn(property);
        int offset = this.requireIndex(type) * FootprintProperty.VALUE_COUNT;

        return Footprint.of(values.get(offset + FootprintProperty.WIDTH_OFFSET), values.get(offset + FootprintProperty.HEIGHT_OFFSET));
    }

    /**
     * Sets the footprint of a type.
     *
     * @param property the property
     * @param type     the type
     * @param value    the footprint
     * @throws IllegalArgumentException if the property is not a stored property of the table or the type is not registered in the content
     */
    public void set(@NotNull FootprintProperty property, @NotNull T type, @NotNull Footprint value) {
        this.initialize(property, this.requireIndex(type), value);
    }

    /**
     * @param property the property
     * @param type     the type
     * @return the collision shape of the type, a new value
     * @throws IllegalArgumentException if the property is not a stored property of the table or the type is not registered in the content
     */
    public @NotNull CollisionShape get(@NotNull CollisionShapeProperty property, @NotNull T type) {
        IntColumn values = this.getColumn(property);
        int offset = this.requireIndex(type) * CollisionShapeProperty.VALUE_COUNT;

        return CollisionShape.box(values.get(offset + CollisionShapeProperty.LEFT_OFFSET), values.get(offset + CollisionShapeProperty.UP_OFFSET),
                                  values.get(offset + CollisionShapeProperty.RIGHT_OFFSET), values.get(offset + CollisionShapeProperty.DOWN_OFFSET));
    }

    /**
     * Sets the collision shape of a type.
     *
     * @param property the property
     * @param type     the type
     * @param value    the collision shape
     * @throws IllegalArgumentException if the property is not a stored property of the table or the type is not registered in the content
     */
    public void set(@NotNull CollisionShapeProperty property, @NotNull T type, @NotNull CollisionShape value) {
        this.initialize(property, this.requireIndex(type), value);
    }

    /**
     * Returns the per-game value of a value property of a type. Allocates nothing.
     *
     * @param <V>      the value type
     * @param property the property
     * @param type     the type
     * @return the value of the type in this game
     * @throws IllegalArgumentException if the property is not a stored property of the table or the type is not registered in the content
     */
    public <V> @NotNull V get(@NotNull ValueProperty<V> property, @NotNull T type) {
        return this.getColumn(property).get(this.requireIndex(type));
    }

    /**
     * Sets the per-game value of a value property of a type; the definitions and other games keep their values.
     *
     * @param <V>      the value type
     * @param property the property
     * @param type     the type
     * @param value    the value, immutable
     * @throws IllegalArgumentException if the property is not a stored property of the table or the type is not registered in the content
     */
    public <V> void set(@NotNull ValueProperty<V> property, @NotNull T type, @NotNull V value) {
        this.getColumn(property).set(this.requireIndex(type), value);
    }

    /**
     * Returns the value of a constant property of a type, from its definition.
     *
     * @param <V>      the value type
     * @param property the constant property
     * @param type     the type
     * @return the value the definition sets, or the default of the property
     * @throws IllegalArgumentException if the type is not registered in the content
     */
    public <V> @NotNull V get(@NotNull ConstantProperty<V> property, @NotNull T type) {
        V value = this.getContent().getDefinition(this.getKind(), this.requireIndex(type)).get(property);

        return value != null ? value : property.getDefaultValue();
    }
}
