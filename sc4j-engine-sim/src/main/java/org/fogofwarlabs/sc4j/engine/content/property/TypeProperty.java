package org.fogofwarlabs.sc4j.engine.content.property;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.column.Column;
import org.fogofwarlabs.sc4j.engine.content.type.TypeResolver;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Declares one property of the types of a content kind: its name in data files, its default value, how a per-game table stores it and how a
 * data file writes it. A mod declares each property once, as a constant, and registers it for a kind in the content registry; the engine
 * registers its own properties the same way. Properties compare by identity.
 * <p>
 * A stored property has one column in the per-game table of its kind ({@link #createColumn}); {@link #getWidth} values per row, row-major. A
 * constant property ({@link #createColumn} returns {@code null}) has no column; its values stay in the type definitions.
 * <p>
 * The content registry gives a property its index when the property is registered: its position among the properties (or the per-player
 * properties) of its kind ({@link #getIndex}). A table finds the column of a property through that index, without a search. A property
 * therefore belongs to one kind and has the same position in every content it is registered in; the engine properties are registered first,
 * in a fixed order, and a mod registers its own properties in a fixed order too.
 * <p>
 * Determinism contract: a column and the values written to it depend only on the content definition and the values of the definitions.
 *
 * @param <V> the value type
 */
public abstract class TypeProperty<V> {
    /**
     * The index of a property that is not registered yet.
     */
    public static final int NO_INDEX = -1;

    /**
     * The pattern of a property name: letters, digits, {@code _}, {@code -} and {@code .}.
     */
    private static final @NotNull Pattern NAME_PATTERN = Pattern.compile("[A-Za-z0-9_.-]+");

    /**
     * Parses the data file name of an enum constant: the constant name in lower case with hyphens, such as {@code "resource-depot"}.
     *
     * @param <E>      the enum type
     * @param type     the enum class
     * @param name     the name
     * @param location the location of the name, for diagnostics
     * @return the constant
     * @throws IOException if no constant has the name
     */
    static <E extends Enum<E>> @NotNull E parseConstant(@NotNull Class<E> type, @NotNull String name, @NotNull String location) throws IOException {
        for (E constant : type.getEnumConstants()) {
            if (constant.name().toLowerCase(Locale.ROOT).replace('_', '-').equals(name)) {
                return constant;
            }
        }

        throw Exceptions.newIOException("{0}: unknown {1} {2}.", location, type.getSimpleName(), name);
    }


    private final @NotNull String name;

    private volatile int index;

    /**
     * Creates a {@link TypeProperty} instance.
     *
     * @param name the field name in data files and the name in diagnostics
     * @throws IllegalArgumentException if the name is not a valid property name
     */
    protected TypeProperty(@NotNull String name) {
        if (!NAME_PATTERN.matcher(name).matches()) {
            throw Exceptions.newIllegalArgumentException("Invalid property name: {0}", name);
        }

        this.name = name;

        this.index = NO_INDEX;
    }

    /**
     * @return the field name in data files and the name in diagnostics
     */
    public final @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the position of the property among the properties of its kind, which the content registry gave it, or {@link #NO_INDEX} before its first registration
     */
    public final int getIndex() {
        return this.index;
    }

    /**
     * Gives the property its position among the properties of its kind. The content registry calls it when it registers the property.
     *
     * @param index the position, at least {@code 0}
     * @throws IllegalArgumentException if the property already has another position: it is registered for another kind, or at another position in another content
     */
    @ApiStatus.Internal
    public final synchronized void bindIndex(int index) {
        if (this.index != NO_INDEX && this.index != index) {
            throw Exceptions.newIllegalArgumentException("The property {0} has the position {1} elsewhere, not {2}.", this.name, this.index, index);
        }

        this.index = index;
    }

    /**
     * @return the value of a type whose definition does not set the property
     */
    public abstract @Nullable V getDefaultValue();

    /**
     * @return {@code true} if a definition may set the value {@code null}, {@code false} otherwise
     */
    public boolean isNullable() {
        return false;
    }

    /**
     * Returns the number of values one row of the column holds, such as one amount per resource kind.
     *
     * @param content the content the column is created for
     * @return the number of values per row, {@code 1} unless the property says otherwise
     */
    public int getWidth(@NotNull TypeResolver content) {
        return 1;
    }


    /**
     * Returns the value a definition keeps: the value itself, or an unmodifiable copy of a collection.
     *
     * @param value the value a definition builder receives
     * @return the value to keep
     */
    public @Nullable V copyValue(@Nullable V value) {
        return value;
    }

    /**
     * Creates the column of the property for a table, every value at the default.
     *
     * @param rowCount the number of rows, the type count or the player count times the type count
     * @param content  the content the table is created for
     * @return the created column of {@code rowCount} times {@link #getWidth} values, or {@code null} for a constant property
     */
    public abstract @Nullable Column createColumn(int rowCount, @NotNull TypeResolver content);

    /**
     * Writes the value of one row into the column of the property.
     *
     * @param column  the column the property created
     * @param row     the row
     * @param value   the value
     * @param content the content the column was created for, which resolves type references
     * @throws IllegalArgumentException if the value names a type that is not registered in the content
     */
    public abstract void writeValue(@NotNull Column column, int row, @Nullable V value, @NotNull TypeResolver content);

    /**
     * Reads the value of the property from a data file.
     *
     * @param value    the parsed JSON value
     * @param location the location of the value, for diagnostics
     * @param context  resolves the content ids the value names
     * @return the value
     * @throws IOException if the value is not a value of the property or names a missing type
     */
    public abstract @Nullable V readJson(@NotNull Object value, @NotNull String location, @NotNull PropertyReadContext context) throws IOException;

    /**
     * @return the property name, for diagnostics
     */
    @Override
    public final @NotNull String toString() {
        return this.name;
    }
}
