package org.fogofwarlabs.sc4j.engine.script;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayOutputStream;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Encodes plain values into bytes and decodes them back, for the buffers between host and script and for the network commands and saved data
 * of a mod: {@code null}, booleans, numbers, strings, arrays and plain objects, by the value rule of {@link ScriptMachine}: {@code null} is
 * {@link ScriptNull#INSTANCE}, a number an {@link Integer} when it is integral in the range of an {@code int} and not {@code -0}, else a
 * {@link Double}; {@code undefined} (a Java {@code null}) is no plain value inside an array or object.
 * <p>
 * A value is a tag byte, then nothing for {@code null}, {@code false} and {@code true}, 4 bytes for an {@code int}, 8 bytes for a
 * {@code double}, the UTF-8 length as 4 bytes and the UTF-8 bytes for a string, the element count as 4 bytes and the elements for an array,
 * and the property count as 4 bytes and per property its key (as a string without its tag) and its value for an object; every number is
 * little-endian. Arrays and objects nest at most {@value #MAXIMUM_DEPTH} levels.
 */
public final class ScriptPlainValueUtils {
    /**
     * The deepest nesting of arrays and objects in a plain value.
     */
    public static final int MAXIMUM_DEPTH = 64;

    private static final int NULL_TAG = 0;
    private static final int FALSE_TAG = 1;
    private static final int TRUE_TAG = 2;
    private static final int INT_TAG = 3;
    private static final int DOUBLE_TAG = 4;
    private static final int STRING_TAG = 5;
    private static final int ARRAY_TAG = 6;
    private static final int OBJECT_TAG = 7;

    private static final int BYTE_MASK = 0xFF;

    private static final @NotNull ValueLayout.OfInt BUFFER_INT = ValueLayout.JAVA_INT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);
    private static final @NotNull ValueLayout.OfLong BUFFER_LONG = ValueLayout.JAVA_LONG_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN);

    /**
     * The reasons of the build why a script value is no plain value, by the negated result of its writer minus two.
     */
    private static final @NotNull List<@NotNull String> REFUSAL_REASONS = List.of(
            "undefined",
            "a symbol",
            "a big integer",
            "a function",
            "an object that is no array or plain object",
            "a getter or setter",
            "an array with a hole",
            "a value that contains itself",
            "arrays or objects nested deeper than " + MAXIMUM_DEPTH + " levels",
            "a value too large for one buffer"
    );
    /**
     * The first result of the build's writer that refuses a value.
     */
    private static final int FIRST_REFUSAL = -2;

    /**
     * Reads the buffer of a plain value in the linear memory.
     */
    private static final class Reader {
        private final @NotNull MemorySegment data;
        private final long end;

        private long position;

        private Reader(@NotNull MemorySegment data, long address, long size) {
            this.data = data;
            this.end  = address + size;

            this.position = address;
        }

        private int readByte() {
            this.checkRemaining(Byte.BYTES);

            return this.data.get(ValueLayout.JAVA_BYTE, this.position++) & BYTE_MASK;
        }

        private int readInt() {
            this.checkRemaining(Integer.BYTES);

            int value = this.data.get(BUFFER_INT, this.position);

            this.position += Integer.BYTES;

            return value;
        }

        private long readLong() {
            this.checkRemaining(Long.BYTES);

            long value = this.data.get(BUFFER_LONG, this.position);

            this.position += Long.BYTES;

            return value;
        }

        private int readCount() {
            int count = this.readInt();

            if (count < 0 || count > this.end - this.position) {
                throw Exceptions.newIllegalStateException("The plain value holds the count {0} beyond its end", Integer.toUnsignedString(count));
            }

            return count;
        }

        private @NotNull String readString() {
            int length = this.readCount();
            String text = new String(this.data.asSlice(this.position, length).toArray(ValueLayout.JAVA_BYTE), StandardCharsets.UTF_8);

            this.position += length;

            return text;
        }

        private void checkRemaining(int count) {
            if (count > this.end - this.position) {
                throw Exceptions.newIllegalStateException("The plain value ends early");
            }
        }
    }


    /**
     * Encodes a host value: {@link ScriptNull#INSTANCE}, a {@link Boolean}, an {@link Integer}, {@link Short}, {@link Byte}, {@link Long},
     * {@link Double} or {@link Float}, a {@link String}, a {@link List} or an {@code int[]} or {@code double[]} as an array, and a {@link Map}
     * with {@link String} keys as a plain object in its iteration order.
     *
     * @param value the value
     * @return the bytes of the plain value
     * @throws IllegalArgumentException if the value is or holds {@code null}, another type or a non-string map key, contains itself or nests too deep
     */
    public static byte @NotNull [] encode(@NotNull Object value) {
        ByteArrayOutputStream output = new ByteArrayOutputStream();

        writeValue(output, value, new IdentityHashMap<>());

        return output.toByteArray();
    }

    /**
     * Decodes the bytes of a plain value ({@link #encode}): {@code null} becomes {@link ScriptNull#INSTANCE}, a number an {@link Integer} or a
     * {@link Double}, an array a new {@link ArrayList} and an object a new {@link LinkedHashMap} in its property order.
     *
     * @param data the bytes
     * @return the value
     * @throws IllegalStateException if the bytes are not one plain value
     */
    public static @NotNull Object decode(byte @NotNull [] data) {
        return decode(MemorySegment.ofArray(data), 0, data.length);
    }

    /**
     * Decodes the buffer of a plain value that the build wrote: {@code null} becomes {@link ScriptNull#INSTANCE}, a number an {@link Integer}
     * or a {@link Double} ({@link #toHostNumber}), an array a new {@link ArrayList} and an object a new {@link LinkedHashMap} in its property
     * order.
     *
     * @param data    the linear memory
     * @param address the address of the buffer
     * @param size    the size of the buffer in bytes
     * @return the value
     * @throws IllegalStateException if the buffer is not one plain value
     */
    static @NotNull Object decode(@NotNull MemorySegment data, long address, long size) {
        Reader reader = new Reader(data, address, size);
        Object value = readValue(reader, 0);

        if (reader.position != reader.end) {
            throw Exceptions.newIllegalStateException("The plain value ends {0} bytes before its buffer", reader.end - reader.position);
        }

        return value;
    }

    /**
     * Converts a script number to its host value: an {@link Integer} when it is integral in the range of an {@code int} and not {@code -0},
     * else a {@link Double}.
     *
     * @param number the number
     * @return the host value
     */
    static @NotNull Object toHostNumber(double number) {
        if (number == (int) number && (number != 0 || Double.doubleToRawLongBits(number) == 0)) {
            return (int) number;
        }

        return number;
    }

    /**
     * Describes why the build refuses a script value as a plain value.
     *
     * @param status the result of the build's writer, a refusal
     * @return the reason, what the value is or holds
     */
    static @NotNull String describeRefusal(int status) {
        int index = FIRST_REFUSAL - status;

        if (index < 0 || index >= REFUSAL_REASONS.size()) {
            throw Exceptions.newIllegalStateException("The QuickJS build gave the unknown result {0} for a plain value", status);
        }

        return REFUSAL_REASONS.get(index);
    }

    private static void writeValue(@NotNull ByteArrayOutputStream output, @Nullable Object value, @NotNull Map<Object, Boolean> containers) {
        switch (value) {
            case null -> throw Exceptions.newIllegalArgumentException("Scripts do not accept undefined (a Java null) in an array or object");
            case ScriptNull ignored -> output.write(NULL_TAG);
            case Boolean flag -> output.write(flag ? TRUE_TAG : FALSE_TAG);
            case Integer number -> writeInt(output, number);
            case Short number -> writeInt(output, number);
            case Byte number -> writeInt(output, number);
            case Long number when number == number.intValue() -> writeInt(output, number.intValue());
            case Long number -> writeDouble(output, number);
            case Double number -> writeDouble(output, number);
            case Float number -> writeDouble(output, number);
            case String text -> {
                output.write(STRING_TAG);
                writeString(output, text);
            }
            case int[] numbers -> {
                checkDepth(containers);
                writeCount(output, ARRAY_TAG, numbers.length);

                for (int number : numbers) {
                    writeInt(output, number);
                }
            }
            case double[] numbers -> {
                checkDepth(containers);
                writeCount(output, ARRAY_TAG, numbers.length);

                for (double number : numbers) {
                    writeDouble(output, number);
                }
            }
            case List<?> list -> {
                enterContainer(list, containers);
                writeCount(output, ARRAY_TAG, list.size());

                for (Object element : list) {
                    writeValue(output, element, containers);
                }

                containers.remove(list);
            }
            case Map<?, ?> map -> {
                enterContainer(map, containers);
                writeCount(output, OBJECT_TAG, map.size());

                for (Map.Entry<?, ?> entry : map.entrySet()) {
                    if (!(entry.getKey() instanceof String key)) {
                        throw Exceptions.newIllegalArgumentException("Scripts do not accept a map key of {0}", String.valueOf(entry.getKey()));
                    }

                    writeString(output, key);
                    writeValue(output, entry.getValue(), containers);
                }

                containers.remove(map);
            }
            default -> throw Exceptions.newIllegalArgumentException("Scripts do not accept a value of {0}", value.getClass().getName());
        }
    }

    private static void enterContainer(@NotNull Object container, @NotNull Map<Object, Boolean> containers) {
        if (containers.containsKey(container)) {
            throw Exceptions.newIllegalArgumentException("Scripts do not accept a value that contains itself");
        }

        checkDepth(containers);

        containers.put(container, Boolean.TRUE);
    }

    private static void checkDepth(@NotNull Map<Object, Boolean> containers) {
        if (containers.size() >= MAXIMUM_DEPTH) {
            throw Exceptions.newIllegalArgumentException("Scripts do not accept arrays or objects nested deeper than {0} levels", MAXIMUM_DEPTH);
        }
    }

    private static void writeInt(@NotNull ByteArrayOutputStream output, int number) {
        output.write(INT_TAG);
        writeLittleEndian(output, number, Integer.BYTES);
    }

    private static void writeDouble(@NotNull ByteArrayOutputStream output, double number) {
        output.write(DOUBLE_TAG);
        writeLittleEndian(output, Double.doubleToRawLongBits(number), Long.BYTES);
    }

    private static void writeCount(@NotNull ByteArrayOutputStream output, int tag, int count) {
        output.write(tag);
        writeLittleEndian(output, count, Integer.BYTES);
    }

    private static void writeString(@NotNull ByteArrayOutputStream output, @NotNull String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);

        writeLittleEndian(output, bytes.length, Integer.BYTES);
        output.writeBytes(bytes);
    }

    private static void writeLittleEndian(@NotNull ByteArrayOutputStream output, long value, int byteCount) {
        for (int index = 0; index < byteCount; index++) {
            output.write((int) (value >>> index * Byte.SIZE) & BYTE_MASK);
        }
    }

    private static @NotNull Object readValue(@NotNull Reader reader, int depth) {
        int tag = reader.readByte();

        return switch (tag) {
            case NULL_TAG -> ScriptNull.INSTANCE;
            case FALSE_TAG -> Boolean.FALSE;
            case TRUE_TAG -> Boolean.TRUE;
            case INT_TAG -> reader.readInt();
            case DOUBLE_TAG -> toHostNumber(Double.longBitsToDouble(reader.readLong()));
            case STRING_TAG -> reader.readString();
            case ARRAY_TAG -> readArray(reader, depth);
            case OBJECT_TAG -> readObject(reader, depth);
            default -> throw Exceptions.newIllegalStateException("The plain value holds the unknown tag {0}", tag);
        };
    }

    private static @NotNull List<@NotNull Object> readArray(@NotNull Reader reader, int depth) {
        checkReadDepth(depth);

        int count = reader.readCount();
        List<Object> elements = new ArrayList<>(count);

        for (int index = 0; index < count; index++) {
            elements.add(readValue(reader, depth + 1));
        }

        return elements;
    }

    private static @NotNull Map<@NotNull String, @NotNull Object> readObject(@NotNull Reader reader, int depth) {
        checkReadDepth(depth);

        int count = reader.readCount();
        Map<String, Object> properties = LinkedHashMap.newLinkedHashMap(count);

        for (int index = 0; index < count; index++) {
            String key = reader.readString();

            properties.put(key, readValue(reader, depth + 1));
        }

        return properties;
    }

    private static void checkReadDepth(int depth) {
        if (depth >= MAXIMUM_DEPTH) {
            throw Exceptions.newIllegalStateException("The plain value nests arrays or objects deeper than {0} levels", MAXIMUM_DEPTH);
        }
    }

    private ScriptPlainValueUtils() {
    }
}
