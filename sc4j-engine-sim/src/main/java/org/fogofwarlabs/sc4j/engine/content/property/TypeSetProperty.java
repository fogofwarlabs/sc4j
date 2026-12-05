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

import java.io.IOException;
import java.util.*;

/**
 * Declares a set of types of another kind, such as the tags of a unit type: a bit set over the types of the kind, sized by their count. A row
 * of the column holds {@link #getWidth} words of {@value #WORD_BITS} bits; the type at index {@code i} is bit {@code i % 32} of word
 * {@code i / 32}. A data file writes an array of content ids. The default is the empty set.
 *
 * @param <R> the member identity type
 */
public final class TypeSetProperty<R extends ContentType> extends TypeProperty<Set<R>> {
    /**
     * The number of bits of one word of the column.
     */
    public static final int WORD_BITS = Integer.SIZE;

    /**
     * The shift from a member index to its word.
     */
    private static final int WORD_SHIFT = 5;
    /**
     * The mask of a member index's bit in its word.
     */
    private static final int BIT_MASK = WORD_BITS - 1;

    /**
     * Returns the number of words a set of a number of types needs.
     *
     * @param typeCount the number of types of the member kind
     * @return the number of words per row
     */
    public static int getWordCount(int typeCount) {
        return (typeCount + BIT_MASK) >>> WORD_SHIFT;
    }

    /**
     * Checks whether one row of a column of the property holds a member, for code that resolved the column once. Allocates nothing.
     *
     * @param column      the column
     * @param wordCount   the number of words per row ({@link #getWidth})
     * @param row         the row
     * @param memberIndex the index of the member type in the content
     * @return {@code true} if the set of the row holds the member, {@code false} otherwise or for {@link TypeRegistry#NO_INDEX}
     */
    public static boolean contains(@NotNull IntColumn column, int wordCount, int row, int memberIndex) {
        if (memberIndex < 0) {
            return false;
        }

        return (column.get(row * wordCount + (memberIndex >>> WORD_SHIFT)) & (1 << (memberIndex & BIT_MASK))) != 0;
    }

    private final @NotNull ContentKind<R> memberKind;
    private final @NotNull ColumnKey<IntColumn> columnKey;

    /**
     * Creates a {@link TypeSetProperty} instance; the default is the empty set.
     *
     * @param name       the field name in data files
     * @param memberKind the kind of the types the set holds
     * @throws IllegalArgumentException if the name is not a valid property name
     */
    public TypeSetProperty(@NotNull String name, @NotNull ContentKind<R> memberKind) {
        super(name);

        this.memberKind = memberKind;
        this.columnKey  = ColumnKey.ofInt(name, 0, ColumnReset.KEEP);
    }

    /**
     * @return the kind of the types the set holds
     */
    public @NotNull ContentKind<R> getMemberKind() {
        return this.memberKind;
    }

    /**
     * @return the empty set
     */
    @Override
    public @NotNull Set<R> getDefaultValue() {
        return Set.of();
    }

    /**
     * Returns the number of words one row of the column holds: one bit per type of the member kind.
     *
     * @param content the content the column is created for
     * @return the number of words per row
     */
    @Override
    public int getWidth(@NotNull TypeResolver content) {
        return getWordCount(content.getTypes(this.memberKind).getCount());
    }


    /**
     * Returns the value a definition keeps: an unmodifiable copy of the set in its iteration order.
     *
     * @param value the value a definition builder receives
     * @return the copy
     */
    @Override
    public @NotNull Set<R> copyValue(@NotNull Set<R> value) {
        return Collections.unmodifiableSet(new LinkedHashSet<>(value));
    }

    /**
     * Creates the column of the property for a table, every set empty.
     *
     * @param rowCount the number of rows, the type count or the player count times the type count
     * @param content  the content the table is created for
     * @return the created column of {@code rowCount} times the word count values
     */
    @Override
    public @NotNull IntColumn createColumn(int rowCount, @NotNull TypeResolver content) {
        return this.columnKey.createColumn(rowCount * this.getWidth(content));
    }

    /**
     * Writes the bits of a set into one row of the column.
     *
     * @param column  the column the property created
     * @param row     the row
     * @param value   the set
     * @param content the content the column was created for, which owns the member indices
     * @throws IllegalArgumentException if the set holds a type that is not registered in the content
     */
    @Override
    public void writeValue(@NotNull Column column, int row, @NotNull Set<R> value, @NotNull TypeResolver content) {
        IntColumn words = (IntColumn) column;
        TypeRegistry<R> members = content.getTypes(this.memberKind);
        int wordCount = getWordCount(members.getCount());
        int[] bits = new int[wordCount];

        for (R member : value) {
            int memberIndex = members.requireIndex(member);

            bits[memberIndex >>> WORD_SHIFT] |= 1 << (memberIndex & BIT_MASK);
        }

        for (int word = 0; word < wordCount; word++) {
            words.set(row * wordCount + word, bits[word]);
        }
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
    public @NotNull Set<R> readJson(@NotNull Object value, @NotNull String location, @NotNull PropertyReadContext context) throws IOException {
        List<?> ids = JsonObjectReader.toArray(value, location);
        List<R> members = new ArrayList<>(ids.size());

        for (int index = 0; index < ids.size(); index++) {
            String elementLocation = JsonObjectReader.getElementLocation(location, index);

            members.add(context.resolve(this.memberKind, JsonObjectReader.toText(ids.get(index), elementLocation), elementLocation));
        }

        return this.copyValue(new LinkedHashSet<>(members));
    }
}
