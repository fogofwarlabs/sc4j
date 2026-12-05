package org.fogofwarlabs.sc4j.engine.content.table;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.property.TypeProperty;
import org.fogofwarlabs.sc4j.engine.content.type.ContentKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Holds values that replace the initial values of the per-game tables of a game, such as the unit settings of a map: values of type properties
 * and values of per-player properties for one player. {@link #apply} writes them into a new game's content before the first tick, in the order
 * they were added; a later value of the same property, type and player replaces an earlier one.
 */
public final class ContentSettings {
    /**
     * The settings without values.
     */
    public static final @NotNull ContentSettings EMPTY = new Builder().build();

    /**
     * The player index of a value of a type property.
     */
    private static final int NO_PLAYER = -1;

    /**
     * Builds {@link ContentSettings} instances.
     */
    public static final class Builder {
        private final @NotNull List<@NotNull Setting<?, ?>> settings;

        /**
         * Creates a {@link Builder} instance without values.
         */
        public Builder() {
            this.settings = new ArrayList<>();
        }

        /**
         * Adds the value of a property of one type.
         *
         * @param <T>      the identity type
         * @param <V>      the value type
         * @param type     the type
         * @param property a property of the type's kind
         * @param value    the value, {@code null} only for a property that allows it
         * @return this instance for chaining
         * @throws IllegalArgumentException if the value is {@code null} and the property does not allow it
         */
        public <T extends ContentType, V> @NotNull Builder set(@NotNull T type, @NotNull TypeProperty<V> property, @Nullable V value) {
            if (value == null && !property.isNullable()) {
                throw Exceptions.newIllegalArgumentException("The property {0} has no null value.", property);
            }

            this.settings.add(new Setting<>(NO_PLAYER, type, property, property.copyValue(value)));

            return this;
        }

        /**
         * Adds the value of a per-player property of one type for one player.
         *
         * @param <T>         the identity type
         * @param <V>         the value type
         * @param playerIndex the index of the player
         * @param type        the type
         * @param property    a per-player property of the type's kind
         * @param value       the value, {@code null} only for a property that allows it
         * @return this instance for chaining
         * @throws IllegalArgumentException if the value is {@code null} and the property does not allow it
         */
        public <T extends ContentType, V> @NotNull Builder setPlayer(int playerIndex, @NotNull T type,
                                                                     @NotNull TypeProperty<V> property, @Nullable V value) {
            if (value == null && !property.isNullable()) {
                throw Exceptions.newIllegalArgumentException("The property {0} has no null value.", property);
            }

            this.settings.add(new Setting<>(playerIndex, type, property, property.copyValue(value)));

            return this;
        }


        /**
         * Builds a {@link ContentSettings} instance from the current values.
         *
         * @return the built {@link ContentSettings} instance
         */
        public @NotNull ContentSettings build() {
            return new ContentSettings(List.copyOf(this.settings));
        }
    }

    /**
     * Holds one value.
     *
     * @param <T> the identity type
     * @param <V> the value type
     */
    private static final class Setting<T extends ContentType, V> {
        private final int playerIndex;
        private final @NotNull T type;
        private final @NotNull TypeProperty<V> property;
        private final @Nullable V value;

        private Setting(int playerIndex, @NotNull T type, @NotNull TypeProperty<V> property, @Nullable V value) {
            this.playerIndex = playerIndex;
            this.type        = type;
            this.property    = property;
            this.value       = value;
        }

        @SuppressWarnings("unchecked")
        private void apply(@NotNull GameContent content) {
            // The kind of an identity holds identities of the identity's class.
            ContentKind<T> kind = (ContentKind<T>) this.type.getKind();

            if (this.playerIndex == NO_PLAYER) {
                content.getTable(kind).setValue(this.property, this.type, this.value);

                return;
            }

            PlayerTable<T> table = content.getPlayerTable(kind);

            if (this.playerIndex < table.getPlayerCount()) {
                table.setValue(this.property, new Player(this.playerIndex), this.type, this.value);
            }
        }
    }

    private final @NotNull List<@NotNull Setting<?, ?>> settings;

    private ContentSettings(@NotNull List<@NotNull Setting<?, ?>> settings) {
        this.settings = settings;
    }

    /**
     * @return {@code true} if the settings hold no value, {@code false} otherwise
     */
    public boolean isEmpty() {
        return this.settings.isEmpty();
    }


    /**
     * Writes the values into the tables of a game's content in the order they were added; a value for a player the game does not have is
     * skipped.
     *
     * @param content the content of the game
     * @throws IllegalArgumentException if a kind, type or property is not registered in the content, or a value names a type that is not
     */
    public void apply(@NotNull GameContent content) {
        for (Setting<?, ?> setting : this.settings) {
            setting.apply(content);
        }
    }
}
