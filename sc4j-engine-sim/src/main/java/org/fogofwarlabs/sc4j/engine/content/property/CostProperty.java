package org.fogofwarlabs.sc4j.engine.content.property;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.json.JsonObjectReader;
import org.fogofwarlabs.sc4j.engine.column.Column;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.economy.ResourceCost;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.TypeResolver;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Declares an amount of every resource kind, such as the cost of a unit type. A row of the column holds one amount per resource kind of the
 * content, at the kind index ({@code row * kindCount + kindIndex}); a data file writes an object from resource kind ids to amounts, and a kind
 * it does not name costs {@code 0}.
 */
public final class CostProperty extends TypeProperty<ResourceCost> {
    private final @NotNull ColumnKey<IntColumn> columnKey;

    /**
     * Creates a {@link CostProperty} instance; the default is {@link ResourceCost#NONE}.
     *
     * @param name the field name in data files
     * @throws IllegalArgumentException if the name is not a valid property name
     */
    public CostProperty(@NotNull String name) {
        super(name);

        this.columnKey = ColumnKey.ofInt(name, 0, ColumnReset.KEEP);
    }

    /**
     * @return {@link ResourceCost#NONE}
     */
    @Override
    public @NotNull ResourceCost findDefaultValue() {
        return ResourceCost.NONE;
    }

    /**
     * Returns the number of values one row of the column holds: the number of resource kinds.
     *
     * @param content the content the column is created for
     * @return the number of resource kinds of the content
     */
    @Override
    public int getWidth(@NotNull TypeResolver content) {
        return content.getTypes(ResourceKind.KIND).getCount();
    }


    /**
     * Creates the column of the property for a table, every amount {@code 0}.
     *
     * @param rowCount the number of rows, the type count or the player count times the type count
     * @param content  the content the table is created for
     * @return the created column of {@code rowCount} times the resource kind count values
     */
    @Override
    public @NotNull IntColumn createColumn(int rowCount, @NotNull TypeResolver content) {
        return this.columnKey.createColumn(rowCount * this.getWidth(content));
    }

    /**
     * Writes one row of the column: the amount of each kind of the cost at the kind index, {@code 0} for the other kinds.
     *
     * @param column  the column the property created
     * @param row     the row
     * @param value   the cost
     * @param content the content the column was created for, which owns the kind indices
     * @throws IllegalArgumentException if the cost names a resource kind that is not registered in the content
     */
    @Override
    public void writeValue(@NotNull Column column, int row, @NotNull ResourceCost value, @NotNull TypeResolver content) {
        IntColumn amounts = (IntColumn) column;
        TypeRegistry<ResourceKind> kinds = content.getTypes(ResourceKind.KIND);
        int offset = row * kinds.getCount();

        for (int entry = 0; entry < value.getCount(); entry++) {
            kinds.requireIndex(value.getKind(entry));
        }

        for (int kind = 0; kind < kinds.getCount(); kind++) {
            amounts.set(offset + kind, value.getAmount(kinds.get(kind)));
        }
    }

    /**
     * Reads the value of the property from a data file: an object from resource kind ids to amounts.
     *
     * @param value    the parsed JSON value
     * @param location the location of the value, for diagnostics
     * @param context  resolves the resource kind ids
     * @return the cost
     * @throws IOException if the value is not such an object, names a missing resource kind or names one resource kind twice
     */
    @Override
    public @NotNull ResourceCost readJson(@NotNull Object value, @NotNull String location, @NotNull PropertyReadContext context) throws IOException {
        JsonObjectReader amounts = JsonObjectReader.of(value, location);
        ResourceCost.Builder builder = new ResourceCost.Builder();
        List<ResourceKind> namedKinds = new ArrayList<>();

        for (Object name : amounts.getNames()) {
            String id = String.valueOf(name);
            String entryLocation = amounts.getLocation(id);
            ResourceKind kind = context.resolve(ResourceKind.KIND, id, entryLocation);

            if (namedKinds.contains(kind)) {
                throw Exceptions.newIOException("{0}: the resource kind {1} is named twice.", entryLocation, kind);
            }

            namedKinds.add(kind);
            builder.add(kind, amounts.getInt(id));
        }

        return builder.build();
    }
}
