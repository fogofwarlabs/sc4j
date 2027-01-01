package org.fogofwarlabs.sc4j.engine.content.property;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.json.JsonObjectReader;
import org.fogofwarlabs.sc4j.engine.column.Column;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.economy.TypeAmounts;
import org.fogofwarlabs.sc4j.engine.content.type.ContentKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.TypeResolver;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Declares an amount of every type of another kind, such as the capacity of each capacity kind a unit type provides. A row of the column holds
 * one amount per type of the kind, at the type index ({@code row * typeCount + typeIndex}); a data file writes an object from content ids to
 * amounts, and a type it does not name has {@code 0}.
 *
 * @param <K> the identity type of the kind
 */
public final class AmountsProperty<K extends ContentType> extends TypeProperty<TypeAmounts<K>> {
    private final @NotNull ContentKind<K> amountKind;
    private final @NotNull ColumnKey<IntColumn> columnKey;

    /**
     * Creates an {@link AmountsProperty} instance; the default is no amount.
     *
     * @param name       the field name in data files
     * @param amountKind the kind of the types that have an amount
     * @throws IllegalArgumentException if the name is not a valid property name
     */
    public AmountsProperty(@NotNull String name, @NotNull ContentKind<K> amountKind) {
        super(name);

        this.amountKind = amountKind;
        this.columnKey  = ColumnKey.ofInt(name, 0, ColumnReset.KEEP);
    }

    /**
     * @return the kind of the types that have an amount
     */
    public @NotNull ContentKind<K> getAmountKind() {
        return this.amountKind;
    }

    /**
     * @return the amounts without any entry
     */
    @Override
    public @NotNull TypeAmounts<K> findDefaultValue() {
        return TypeAmounts.empty();
    }

    /**
     * Returns the number of values one row of the column holds: the number of types of the kind.
     *
     * @param content the content the column is created for
     * @return the number of types of the kind in the content
     */
    @Override
    public int getWidth(@NotNull TypeResolver content) {
        return content.getTypes(this.amountKind).getCount();
    }


    /**
     * Creates the column of the property for a table, every amount {@code 0}.
     *
     * @param rowCount the number of rows, the type count or the player count times the type count
     * @param content  the content the table is created for
     * @return the created column of {@code rowCount} times the type count values
     */
    @Override
    public @NotNull IntColumn createColumn(int rowCount, @NotNull TypeResolver content) {
        return this.columnKey.createColumn(rowCount * this.getWidth(content));
    }

    /**
     * Writes one row of the column: the amount of each type at its index, {@code 0} for the other types.
     *
     * @param column  the column the property created
     * @param row     the row
     * @param value   the amounts
     * @param content the content the column was created for, which owns the type indices
     * @throws IllegalArgumentException if the amounts name a type that is not registered in the content
     */
    @Override
    public void writeValue(@NotNull Column column, int row, @NotNull TypeAmounts<K> value, @NotNull TypeResolver content) {
        IntColumn amounts = (IntColumn) column;
        TypeRegistry<K> types = content.getTypes(this.amountKind);
        int offset = row * types.getCount();

        for (int entry = 0; entry < value.getCount(); entry++) {
            types.requireIndex(value.getType(entry));
        }

        for (int index = 0; index < types.getCount(); index++) {
            amounts.set(offset + index, value.getAmount(types.get(index)));
        }
    }

    /**
     * Reads the value of the property from a data file: an object from content ids to amounts.
     *
     * @param value    the parsed JSON value
     * @param location the location of the value, for diagnostics
     * @param context  resolves the content ids
     * @return the amounts
     * @throws IOException if the value is not such an object, names a missing type or names one type twice
     */
    @Override
    public @NotNull TypeAmounts<K> readJson(@NotNull Object value, @NotNull String location, @NotNull PropertyReadContext context) throws IOException {
        JsonObjectReader amounts = JsonObjectReader.of(value, location);
        TypeAmounts.Builder<K> builder = new TypeAmounts.Builder<>();
        List<K> namedTypes = new ArrayList<>();

        for (Object name : amounts.getNames()) {
            String id = String.valueOf(name);
            String entryLocation = amounts.getLocation(id);
            K type = context.resolve(this.amountKind, id, entryLocation);

            if (namedTypes.contains(type)) {
                throw Exceptions.newIOException("{0}: the type {1} is named twice.", entryLocation, type);
            }

            namedTypes.add(type);
            builder.add(type, amounts.getInt(id));
        }

        return builder.build();
    }
}
