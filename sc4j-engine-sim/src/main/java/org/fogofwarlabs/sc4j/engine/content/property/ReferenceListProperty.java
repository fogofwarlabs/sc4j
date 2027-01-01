package org.fogofwarlabs.sc4j.engine.content.property;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.json.JsonObjectReader;
import org.fogofwarlabs.sc4j.engine.column.Column;
import org.fogofwarlabs.sc4j.engine.content.type.ContentKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.TypeResolver;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Declares a constant list of types of another kind, such as the start units of a faction: the list stays in the type definitions and has no
 * column in the per-game table. A data file writes an array of content ids; a type may be listed more than once.
 *
 * @param <R> the referenced identity type
 */
public final class ReferenceListProperty<R extends ContentType> extends TypeProperty<List<R>> {
    private final @NotNull ContentKind<R> referencedKind;

    /**
     * Creates a {@link ReferenceListProperty} instance; the default is the empty list.
     *
     * @param name           the field name in data files
     * @param referencedKind the kind of the listed types
     * @throws IllegalArgumentException if the name is not a valid property name
     */
    public ReferenceListProperty(@NotNull String name, @NotNull ContentKind<R> referencedKind) {
        super(name);

        this.referencedKind = referencedKind;
    }

    /**
     * @return the kind of the listed types
     */
    public @NotNull ContentKind<R> getReferencedKind() {
        return this.referencedKind;
    }

    /**
     * @return the empty list
     */
    @Override
    public @NotNull List<R> findDefaultValue() {
        return List.of();
    }


    /**
     * Returns the value a definition keeps: an unmodifiable copy of the list.
     *
     * @param value the value a definition builder receives
     * @return the copy
     */
    @Override
    public @NotNull List<R> copyValue(@NotNull List<R> value) {
        return List.copyOf(value);
    }

    /**
     * Returns {@code null}: the property is constant and has no column.
     *
     * @param rowCount the number of rows
     * @param content  the content the table is created for
     * @return {@code null}
     */
    @Override
    public @Nullable Column createColumn(int rowCount, @NotNull TypeResolver content) {
        return null;
    }

    /**
     * Fails: the property has no column.
     *
     * @param column  the column
     * @param row     the row
     * @param value   the value
     * @param content the content
     * @throws UnsupportedOperationException always
     */
    @Override
    public void writeValue(@NotNull Column column, int row, @NotNull List<R> value, @NotNull TypeResolver content) {
        throw Exceptions.newUnsupportedOperationException("The constant property {0} has no column.", this);
    }

    /**
     * Reads the value of the property from a data file: an array of content ids.
     *
     * @param value    the parsed JSON value
     * @param location the location of the value, for diagnostics
     * @param context  resolves the content ids
     * @return the types in array order
     * @throws IOException if the value is not an array of strings or names a missing type
     */
    @Override
    public @NotNull List<R> readJson(@NotNull Object value, @NotNull String location, @NotNull PropertyReadContext context) throws IOException {
        List<?> ids = JsonObjectReader.toArray(value, location);
        List<R> types = new ArrayList<>(ids.size());

        for (int index = 0; index < ids.size(); index++) {
            String elementLocation = JsonObjectReader.getElementLocation(location, index);

            types.add(context.resolve(this.referencedKind, JsonObjectReader.toText(ids.get(index), elementLocation), elementLocation));
        }

        return List.copyOf(types);
    }
}
