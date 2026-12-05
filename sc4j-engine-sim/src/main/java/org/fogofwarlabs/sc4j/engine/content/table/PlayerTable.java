package org.fogofwarlabs.sc4j.engine.content.table;

import org.fogofwarlabs.sc4j.engine.content.property.BooleanProperty;
import org.fogofwarlabs.sc4j.engine.content.property.IntProperty;
import org.fogofwarlabs.sc4j.engine.content.property.ReferenceProperty;
import org.fogofwarlabs.sc4j.engine.content.property.TypeProperty;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.type.ContentKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds what each player has of the types of one content kind: one column per stored per-player property of the kind, one row per player and
 * type, player-major ({@code playerIndex * typeCount + typeIndex}). The engine registers the unit availability and counts, the upgrade levels and
 * the tech research of {@code PlayerProperties}; a mod registers its own per-player properties the same way. The write, hash and snapshot rules
 * of {@link PropertyTable} apply.
 * <p>
 * A new table has every value at the property default, or at the definition value of the type for a per-player property registered with initial
 * values (the maximum upgrade level of every player starts at the maximum level of the upgrade type).
 *
 * @param <T> the identity type
 */
public final class PlayerTable<T extends ContentType> extends PropertyTable<T> {
    private final int playerCount;

    /**
     * Creates a {@link PlayerTable} instance with the initial values of the class description.
     *
     * @param content     the content definition
     * @param kind        the kind
     * @param playerCount the number of players
     * @throws IllegalArgumentException if an initial value refers to a type that is not registered in the content
     */
    PlayerTable(@NotNull ContentDefinition content, @NotNull ContentKind<T> kind, int playerCount) {
        super(content, kind, content.getPlayerProperties(kind), playerCount * content.getTypes(kind).getCount());

        this.playerCount = playerCount;

        for (TypeProperty<?> property : this.getStoredProperties()) {
            this.copyInitialValues(content, kind, property);
        }
    }

    private <V> void copyInitialValues(@NotNull ContentDefinition content, @NotNull ContentKind<T> kind, @NotNull TypeProperty<V> property) {
        TypeProperty<V> source = content.getInitialValues(kind, property);
        int typeCount = this.getTypeCount();

        for (int typeIndex = 0; typeIndex < typeCount; typeIndex++) {
            V value = source != null ? content.getDefinition(kind, typeIndex).get(source) : property.getDefaultValue();

            for (int player = 0; player < this.playerCount; player++) {
                this.initialize(property, player * typeCount + typeIndex, value);
            }
        }
    }

    /**
     * @return the number of players
     */
    public int getPlayerCount() {
        return this.playerCount;
    }

    /**
     * Sets the value of a player for a type of a stored per-player property of any family, written through the property itself, such as a value
     * a schema-driven reader read (map settings). Code that names an engine property uses the typed setters.
     *
     * @param <V>      the value type
     * @param property the per-player property
     * @param player   the player
     * @param type     the type
     * @param value    the value
     * @throws IllegalArgumentException if the property is not a stored property of the table or a type is not registered in the content
     */
    public <V> void setValue(@NotNull TypeProperty<V> property, @NotNull Player player, @NotNull T type, @Nullable V value) {
        this.initialize(property, this.getRow(player, type), value);
    }

    /**
     * @param property the per-player property
     * @param player   the player
     * @param type     the type
     * @return the value of the player for the type
     * @throws IllegalArgumentException if the property is not a stored property of the table or the type is not registered in the content
     */
    public int get(@NotNull IntProperty property, @NotNull Player player, @NotNull T type) {
        return this.getColumn(property).get(this.getRow(player, type));
    }

    /**
     * Sets the value of a player for a type.
     *
     * @param property the per-player property
     * @param player   the player
     * @param type     the type
     * @param value    the value
     * @throws IllegalArgumentException if the property is not a stored property of the table or the type is not registered in the content
     */
    public void set(@NotNull IntProperty property, @NotNull Player player, @NotNull T type, int value) {
        this.getColumn(property).set(this.getRow(player, type), value);
    }

    /**
     * @param property the per-player property
     * @param player   the player
     * @param type     the type
     * @return the value of the player for the type
     * @throws IllegalArgumentException if the property is not a stored property of the table or the type is not registered in the content
     */
    public boolean get(@NotNull BooleanProperty property, @NotNull Player player, @NotNull T type) {
        return this.getColumn(property).get(this.getRow(player, type));
    }

    /**
     * Sets the value of a player for a type.
     *
     * @param property the per-player property
     * @param player   the player
     * @param type     the type
     * @param value    the value
     * @throws IllegalArgumentException if the property is not a stored property of the table or the type is not registered in the content
     */
    public void set(@NotNull BooleanProperty property, @NotNull Player player, @NotNull T type, boolean value) {
        this.getColumn(property).set(this.getRow(player, type), value);
    }

    /**
     * @param <R>      the referenced identity type
     * @param property the per-player property
     * @param player   the player
     * @param type     the type
     * @return the referenced type of the player for the type, or {@code null} for none
     * @throws IllegalArgumentException  if the property is not a stored property of the table or the type is not registered in the content
     * @throws IndexOutOfBoundsException if the stored index names no registered type
     */
    public <R extends ContentType> @Nullable R get(@NotNull ReferenceProperty<R> property, @NotNull Player player, @NotNull T type) {
        return this.getContent().getTypes(property.getReferencedKind()).resolve(this.getColumn(property).get(this.getRow(player, type)));
    }

    /**
     * Sets the referenced type of a player for a type.
     *
     * @param <R>      the referenced identity type
     * @param property the per-player property
     * @param player   the player
     * @param type     the type
     * @param value    the referenced type registered in the same content, or {@code null} for none
     * @throws IllegalArgumentException if the property is not a stored property of the table or a type is not registered in the content
     */
    public <R extends ContentType> void set(@NotNull ReferenceProperty<R> property, @NotNull Player player, @NotNull T type, @Nullable R value) {
        this.getColumn(property).set(this.getRow(player, type), this.getContent().getTypes(property.getReferencedKind()).requireIndex(value));
    }

    private int getRow(@NotNull Player player, @NotNull T type) {
        return player.getIndex() * this.getTypeCount() + this.requireIndex(type);
    }
}
