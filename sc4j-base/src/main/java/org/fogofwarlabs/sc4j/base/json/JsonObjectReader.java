package org.fogofwarlabs.sc4j.base.json;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.*;

/**
 * Reads the typed fields of one parsed JSON object (the values {@link JsonReader} produces): engine data files, maps, settings and the file
 * stores of the programs. Every field failure is a {@link JsonFieldException} that names the field path, such as {@code units.json.hitPoints}
 * or {@code settings[1].label}, and what is wrong.
 * <p>
 * The location of an object is the path of its fields: a file name for a file root, an empty string for a root without a name. A field path
 * joins it and the field name with a dot, an array element path appends {@code [index]}. A field whose value is {@code null} counts as
 * absent.
 * <p>
 * The reader keeps the names of the fields it was asked for, so that {@link #checkNoOtherFields} can refuse the fields nobody reads.
 */
public final class JsonObjectReader {
    private static final char PATH_SEPARATOR = '.';

    /**
     * Creates a {@link JsonObjectReader} instance of a data file that holds one JSON object.
     *
     * @param contents the file contents
     * @param location the file location, for diagnostics
     * @return the created {@link JsonObjectReader} instance
     * @throws IOException if the contents are not JSON or not an object
     */
    public static @NotNull JsonObjectReader parse(byte @NotNull [] contents, @NotNull String location) throws IOException {
        return of(parseValue(contents, location), location);
    }

    /**
     * Creates a {@link JsonObjectReader} instance of a data file that holds one JSON object, read from a buffer without copying its bytes
     * ({@link JsonReader#parse(ByteBuffer)}): the bytes from the buffer's position up to its limit, which stay as they are.
     *
     * @param contents the buffer whose remaining bytes are the file contents
     * @param location the file location, for diagnostics
     * @return the created {@link JsonObjectReader} instance
     * @throws IOException if the contents are not JSON or not an object
     */
    public static @NotNull JsonObjectReader parse(@NotNull ByteBuffer contents, @NotNull String location) throws IOException {
        return of(parseValue(contents, location), location);
    }

    /**
     * Parses a data file that holds one JSON array.
     *
     * @param contents the file contents
     * @param location the file location, for diagnostics
     * @return the array elements
     * @throws IOException if the contents are not JSON or not an array
     */
    public static @NotNull List<?> parseArray(byte @NotNull [] contents, @NotNull String location) throws IOException {
        return toArray(parseValue(contents, location), location);
    }

    /**
     * Parses a data file that holds one JSON array from a buffer without copying its bytes ({@link JsonReader#parse(ByteBuffer)}): the bytes
     * from the buffer's position up to its limit, which stay as they are.
     *
     * @param contents the buffer whose remaining bytes are the file contents
     * @param location the file location, for diagnostics
     * @return the array elements
     * @throws IOException if the contents are not JSON or not an array
     */
    public static @NotNull List<?> parseArray(@NotNull ByteBuffer contents, @NotNull String location) throws IOException {
        return toArray(parseValue(contents, location), location);
    }

    private static @Nullable Object parseValue(byte @NotNull [] contents, @NotNull String location) throws IOException {
        try {
            return JsonReader.parse(contents);
        } catch (IOException exception) {
            throw newInvalidJsonException(location, exception);
        }
    }

    private static @Nullable Object parseValue(@NotNull ByteBuffer contents, @NotNull String location) throws IOException {
        try {
            return JsonReader.parse(contents);
        } catch (IOException exception) {
            throw newInvalidJsonException(location, exception);
        }
    }

    private static @NotNull IOException newInvalidJsonException(@NotNull String location, @NotNull IOException exception) {
        return Exceptions.newIOException(exception, "{0}: invalid JSON: {1}", location, exception.getMessage());
    }

    /**
     * Creates a {@link JsonObjectReader} instance of a parsed value that must be an object.
     *
     * @param value    the parsed value
     * @param location the location of the value, for diagnostics
     * @return the created {@link JsonObjectReader} instance
     * @throws JsonFieldException if the value is not an object
     */
    public static @NotNull JsonObjectReader of(@Nullable Object value, @NotNull String location) throws JsonFieldException {
        if (!(value instanceof Map<?, ?> object)) {
            throw newTypeException(location, "a JSON object", value);
        }

        return new JsonObjectReader(object, location);
    }

    /**
     * Converts a parsed number to an {@code int}.
     *
     * @param value    the parsed value
     * @param location the location of the value, for diagnostics
     * @return the value
     * @throws JsonFieldException if the value is not an integer of the {@code int} range
     */
    public static int toInt(@Nullable Object value, @NotNull String location) throws JsonFieldException {
        long number = toLong(value, location);

        if (number < Integer.MIN_VALUE || number > Integer.MAX_VALUE) {
            throw JsonFieldException.create(JsonFieldProblem.VALUE, location, "expected an integer of the int range, found {0}.", number);
        }

        return (int) number;
    }

    /**
     * Converts a parsed number to a {@code long}.
     *
     * @param value    the parsed value
     * @param location the location of the value, for diagnostics
     * @return the value
     * @throws JsonFieldException if the value is not an integer
     */
    public static long toLong(@Nullable Object value, @NotNull String location) throws JsonFieldException {
        if (!(value instanceof Long number)) {
            throw newTypeException(location, "an integer", value);
        }

        return number;
    }

    /**
     * Converts a parsed number to a {@code float}.
     *
     * @param value    the parsed value
     * @param location the location of the value, for diagnostics
     * @return the nearest {@code float} to the value
     * @throws JsonFieldException if the value is not a number of the {@code float} range
     */
    public static float toFloat(@Nullable Object value, @NotNull String location) throws JsonFieldException {
        if (!(value instanceof Number number)) {
            throw newTypeException(location, "a number", value);
        }

        float converted = number.floatValue();

        if (!Float.isFinite(converted)) {
            throw JsonFieldException.create(JsonFieldProblem.VALUE, location, "expected a number of the float range, found {0}.", number);
        }

        return converted;
    }

    /**
     * Converts a parsed value to a string.
     *
     * @param value    the parsed value
     * @param location the location of the value, for diagnostics
     * @return the string
     * @throws JsonFieldException if the value is not a string
     */
    public static @NotNull String toText(@Nullable Object value, @NotNull String location) throws JsonFieldException {
        if (!(value instanceof String text)) {
            throw newTypeException(location, "a string", value);
        }

        return text;
    }

    /**
     * Converts a parsed value to an array.
     *
     * @param value    the parsed value
     * @param location the location of the value, for diagnostics
     * @return the elements
     * @throws JsonFieldException if the value is not an array
     */
    public static @NotNull List<?> toArray(@Nullable Object value, @NotNull String location) throws JsonFieldException {
        if (!(value instanceof List<?> array)) {
            throw newTypeException(location, "a JSON array", value);
        }

        return array;
    }

    /**
     * Returns the path of an array element.
     *
     * @param location the location of the array
     * @param index    the element index
     * @return the element path, such as {@code settings[1]}
     */
    public static @NotNull String getElementLocation(@NotNull String location, int index) {
        return location + "[" + index + "]";
    }

    private static @NotNull JsonFieldException newTypeException(@NotNull String location, @NotNull String expected, @Nullable Object value) {
        if (value == null) {
            return JsonFieldException.create(JsonFieldProblem.MISSING, location, "expected {0}, found nothing.", expected);
        }

        return JsonFieldException.create(JsonFieldProblem.TYPE, location, "expected {0}, found {1}.", expected, value);
    }


    private final @NotNull Map<?, ?> object;
    private final @NotNull String location;

    private final @NotNull Set<@NotNull String> readNames;

    private JsonObjectReader(@NotNull Map<?, ?> object, @NotNull String location) {
        this.object   = object;
        this.location = location;

        this.readNames = new HashSet<>();
    }

    /**
     * @return the location of the object, for diagnostics
     */
    public @NotNull String getLocation() {
        return this.location;
    }

    /**
     * Returns the path of a field.
     *
     * @param name the field name
     * @return the field path, such as {@code images.icon}
     */
    public @NotNull String getLocation(@NotNull String name) {
        return this.location.isEmpty() ? name : this.location + PATH_SEPARATOR + name;
    }

    /**
     * @return the field names in file order
     */
    public @NotNull Set<?> getNames() {
        return this.object.keySet();
    }

    /**
     * @return the names of the fields no read of this reader asked for, in file order
     */
    public @NotNull List<@NotNull String> getUnreadNames() {
        List<String> names = new ArrayList<>();

        for (Object key : this.object.keySet()) {
            String name = String.valueOf(key);

            if (!this.readNames.contains(name)) {
                names.add(name);
            }
        }

        return names;
    }

    /**
     * Checks whether the object has a field that is not {@code null}.
     *
     * @param name the field name
     * @return {@code true} if the field is present, {@code false} otherwise
     */
    public boolean has(@NotNull String name) {
        return this.get(name) != null;
    }

    /**
     * Returns the raw value of a field.
     *
     * @param name the field name
     * @return the value, or {@code null} if the field is absent
     */
    public @Nullable Object get(@NotNull String name) {
        this.readNames.add(name);

        return this.object.get(name);
    }

    /**
     * Returns an integer field of the {@code int} range.
     *
     * @param name the field name
     * @return the value
     * @throws JsonFieldException if the field is absent, not an integer or outside the {@code int} range
     */
    public int getInt(@NotNull String name) throws JsonFieldException {
        return toInt(this.get(name), this.getLocation(name));
    }

    /**
     * Returns an optional integer field of the {@code int} range.
     *
     * @param name         the field name
     * @param defaultValue the value of an absent field
     * @return the value
     * @throws JsonFieldException if the field is present but not an integer of the {@code int} range
     */
    public int getInt(@NotNull String name, int defaultValue) throws JsonFieldException {
        return this.has(name) ? this.getInt(name) : defaultValue;
    }

    /**
     * Returns an integer field.
     *
     * @param name the field name
     * @return the value
     * @throws JsonFieldException if the field is absent or not an integer
     */
    public long getLong(@NotNull String name) throws JsonFieldException {
        return toLong(this.get(name), this.getLocation(name));
    }

    /**
     * Returns an optional integer field.
     *
     * @param name the field name
     * @return the value, or {@code null} if the field is absent
     * @throws JsonFieldException if the field is present but not an integer
     */
    public @Nullable Long findLong(@NotNull String name) throws JsonFieldException {
        return this.has(name) ? this.getLong(name) : null;
    }

    /**
     * Returns a number field of the {@code float} range.
     *
     * @param name the field name
     * @return the nearest {@code float} to the value
     * @throws JsonFieldException if the field is absent, not a number or outside the {@code float} range
     */
    public float getFloat(@NotNull String name) throws JsonFieldException {
        return toFloat(this.get(name), this.getLocation(name));
    }

    /**
     * Returns an optional number field of the {@code float} range.
     *
     * @param name         the field name
     * @param defaultValue the value of an absent field
     * @return the nearest {@code float} to the value
     * @throws JsonFieldException if the field is present but not a number of the {@code float} range
     */
    public float getFloat(@NotNull String name, float defaultValue) throws JsonFieldException {
        return this.has(name) ? this.getFloat(name) : defaultValue;
    }

    /**
     * Returns a boolean field.
     *
     * @param name the field name
     * @return the value
     * @throws JsonFieldException if the field is absent or not a boolean
     */
    public boolean getBoolean(@NotNull String name) throws JsonFieldException {
        Object value = this.get(name);

        if (!(value instanceof Boolean flag)) {
            throw newTypeException(this.getLocation(name), "true or false", value);
        }

        return flag;
    }

    /**
     * Returns an optional boolean field.
     *
     * @param name         the field name
     * @param defaultValue the value of an absent field
     * @return the value
     * @throws JsonFieldException if the field is present but not a boolean
     */
    public boolean getBoolean(@NotNull String name, boolean defaultValue) throws JsonFieldException {
        return this.has(name) ? this.getBoolean(name) : defaultValue;
    }

    /**
     * Returns an optional boolean field.
     *
     * @param name the field name
     * @return the value, or {@code null} if the field is absent
     * @throws JsonFieldException if the field is present but not a boolean
     */
    public @Nullable Boolean findBoolean(@NotNull String name) throws JsonFieldException {
        return this.has(name) ? this.getBoolean(name) : null;
    }

    /**
     * Returns a string field.
     *
     * @param name the field name
     * @return the value
     * @throws JsonFieldException if the field is absent or not a string
     */
    public @NotNull String getText(@NotNull String name) throws JsonFieldException {
        return toText(this.get(name), this.getLocation(name));
    }

    /**
     * Returns an optional string field.
     *
     * @param name the field name
     * @return the value, or {@code null} if the field is absent
     * @throws JsonFieldException if the field is present but not a string
     */
    public @Nullable String findText(@NotNull String name) throws JsonFieldException {
        return this.has(name) ? this.getText(name) : null;
    }

    /**
     * Returns an object field.
     *
     * @param name the field name
     * @return the object reader
     * @throws JsonFieldException if the field is absent or not an object
     */
    public @NotNull JsonObjectReader getObject(@NotNull String name) throws JsonFieldException {
        return of(this.get(name), this.getLocation(name));
    }

    /**
     * Returns an optional object field.
     *
     * @param name the field name
     * @return the object reader, or {@code null} if the field is absent
     * @throws JsonFieldException if the field is present but not an object
     */
    public @Nullable JsonObjectReader findObject(@NotNull String name) throws JsonFieldException {
        return this.has(name) ? this.getObject(name) : null;
    }

    /**
     * Returns an optional array field.
     *
     * @param name the field name
     * @return the elements, empty if the field is absent
     * @throws JsonFieldException if the field is present but not an array
     */
    public @NotNull List<?> getArray(@NotNull String name) throws JsonFieldException {
        List<?> array = this.findArray(name);

        return array != null ? array : List.of();
    }

    /**
     * Returns an optional array field.
     *
     * @param name the field name
     * @return the elements, or {@code null} if the field is absent
     * @throws JsonFieldException if the field is present but not an array
     */
    public @Nullable List<?> findArray(@NotNull String name) throws JsonFieldException {
        return this.has(name) ? toArray(this.get(name), this.getLocation(name)) : null;
    }

    /**
     * Returns an optional array field of strings.
     *
     * @param name the field name
     * @return the strings in file order, empty if the field is absent
     * @throws JsonFieldException if the field is present but not an array of strings
     */
    public @NotNull List<@NotNull String> getTextList(@NotNull String name) throws JsonFieldException {
        List<?> array = this.getArray(name);
        List<String> texts = new ArrayList<>(array.size());

        for (int index = 0; index < array.size(); index++) {
            texts.add(toText(array.get(index), getElementLocation(this.getLocation(name), index)));
        }

        return texts;
    }

    /**
     * Returns an optional object field whose values are strings, such as an id to path map.
     *
     * @param name the field name
     * @return the entries in file order, empty if the field is absent
     * @throws JsonFieldException if the field is present but not an object of strings
     */
    public @NotNull Map<@NotNull String, @NotNull String> getTextMap(@NotNull String name) throws JsonFieldException {
        JsonObjectReader entries = this.findObject(name);

        if (entries == null) {
            return Map.of();
        }

        Map<String, String> texts = new LinkedHashMap<>();

        for (Object key : entries.getNames()) {
            String entryName = String.valueOf(key);

            texts.put(entryName, entries.getText(entryName));
        }

        return Collections.unmodifiableMap(texts);
    }


    /**
     * Checks that the object has no field that no read of this reader asked for. Call it after every field of the object was read.
     *
     * @throws JsonFieldException if the object has such a field; the exception names the first one in file order
     */
    public void checkNoOtherFields() throws JsonFieldException {
        List<String> names = this.getUnreadNames();

        if (!names.isEmpty()) {
            throw JsonFieldException.create(JsonFieldProblem.UNKNOWN, this.getLocation(names.getFirst()), "unknown field.");
        }
    }
}
