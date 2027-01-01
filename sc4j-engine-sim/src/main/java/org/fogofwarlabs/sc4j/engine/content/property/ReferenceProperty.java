package org.fogofwarlabs.sc4j.engine.content.property;

import org.fogofwarlabs.sc4j.base.json.JsonObjectReader;
import org.fogofwarlabs.sc4j.engine.column.Column;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.type.ContentKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.TypeResolver;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Declares a reference to one type of another kind, or none. The column holds the index of the referenced type in the content,
 * {@link TypeRegistry#NO_INDEX} for none; a data file writes the content id of the type.
 *
 * @param <R> the referenced identity type
 */
public final class ReferenceProperty<R extends ContentType> extends TypeProperty<R> {
    private final @NotNull ContentKind<R> referencedKind;
    private final @Nullable R defaultValue;
    private final @NotNull ColumnKey<IntColumn> columnKey;

    /**
     * Creates a {@link ReferenceProperty} instance; the default is no type.
     *
     * @param name           the field name in data files
     * @param referencedKind the kind of the referenced types
     * @throws IllegalArgumentException if the name is not a valid property name
     */
    public ReferenceProperty(@NotNull String name, @NotNull ContentKind<R> referencedKind) {
        this(name, referencedKind, null);
    }

    /**
     * Creates a {@link ReferenceProperty} instance with a default type, which every content that uses the property must register.
     *
     * @param name           the field name in data files
     * @param referencedKind the kind of the referenced types
     * @param defaultValue   the type of a type whose definition does not set the property, or {@code null} for none
     * @throws IllegalArgumentException if the name is not a valid property name
     */
    public ReferenceProperty(@NotNull String name, @NotNull ContentKind<R> referencedKind, @Nullable R defaultValue) {
        super(name);

        this.referencedKind = referencedKind;
        this.defaultValue   = defaultValue;
        this.columnKey      = ColumnKey.ofInt(name, TypeRegistry.NO_INDEX, ColumnReset.KEEP);
    }

    /**
     * @return the kind of the referenced types
     */
    public @NotNull ContentKind<R> getReferencedKind() {
        return this.referencedKind;
    }

    /**
     * @return the type of a type whose definition does not set the property, or {@code null} for none
     */
    @Override
    public @Nullable R findDefaultValue() {
        return this.defaultValue;
    }

    /**
     * @return {@code true}: a definition may set no type
     */
    @Override
    public boolean isNullable() {
        return true;
    }


    /**
     * Creates the column of the property for a table, every value at {@link TypeRegistry#NO_INDEX}; a type table writes the default of every
     * type that has one when it is created.
     *
     * @param rowCount the number of rows, the type count or the player count times the type count
     * @param content  the content the table is created for
     * @return the created column of {@code rowCount} values
     */
    @Override
    public @NotNull IntColumn createColumn(int rowCount, @NotNull TypeResolver content) {
        return this.columnKey.createColumn(rowCount);
    }

    /**
     * Writes the index of the referenced type into one row of the column.
     *
     * @param column  the column the property created
     * @param row     the row
     * @param value   the referenced type, or {@code null} for none
     * @param content the content the column was created for, which owns the index
     * @throws IllegalArgumentException if the type is not registered in the content
     */
    @Override
    public void writeValue(@NotNull Column column, int row, @Nullable R value, @NotNull TypeResolver content) {
        ((IntColumn) column).set(row, content.getTypes(this.referencedKind).requireIndex(value));
    }

    /**
     * Reads the value of the property from a data file: the content id of the referenced type.
     *
     * @param value    the parsed JSON value
     * @param location the location of the value, for diagnostics
     * @param context  resolves the content id
     * @return the referenced type
     * @throws IOException if the value is not a string or names no type of the referenced kind
     */
    @Override
    public @NotNull R readJson(@NotNull Object value, @NotNull String location, @NotNull PropertyReadContext context) throws IOException {
        return context.resolve(this.referencedKind, JsonObjectReader.toText(value, location), location);
    }
}
