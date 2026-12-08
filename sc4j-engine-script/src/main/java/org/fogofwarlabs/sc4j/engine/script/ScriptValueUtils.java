package org.fogofwarlabs.sc4j.engine.script;

/**
 * Encodes and decodes the values of the QuickJS build: a {@code JSValue} is a NaN-boxed 64-bit value, its tag in the high 32 bits. A number
 * is either an {@code int} (tag {@link #TAG_INT}) or a {@code double} stored with an offset in the high bits, whose tags lie above
 * {@link #TAG_FLOAT64_FIRST}; every NaN has the canonical bits.
 */
final class ScriptValueUtils {
    static final int TAG_FIRST = -9;
    static final int TAG_STRING = -7;
    static final int TAG_STRING_ROPE = -6;
    static final int TAG_OBJECT = -1;
    static final int TAG_INT = 0;
    static final int TAG_BOOL = 1;
    static final int TAG_NULL = 2;
    static final int TAG_UNDEFINED = 3;
    static final int TAG_UNINITIALIZED = 4;
    static final int TAG_EXCEPTION = 6;
    /**
     * The first tag of a {@code double}; every larger unsigned tag distance from {@link #TAG_FIRST} is one too.
     */
    static final int TAG_FLOAT64_FIRST = 8;

    static final long UNDEFINED = (long) TAG_UNDEFINED << Integer.SIZE;
    static final long NULL = (long) TAG_NULL << Integer.SIZE;

    /**
     * The offset that the high bits of a stored {@code double} carry.
     */
    private static final long FLOAT64_OFFSET = (0x7FF80000L - TAG_FIRST + 1) << Integer.SIZE;
    private static final long CANONICAL_NAN_BITS = 0x7FF8000000000000L;
    private static final long INT_MASK = 0xFFFFFFFFL;

    /**
     * Returns the tag of a value.
     *
     * @param value the value
     * @return the tag, any {@code double} tag as it is
     */
    static int getTag(long value) {
        return (int) (value >>> Integer.SIZE);
    }

    /**
     * @param value the value
     * @return {@code true} if the value is a {@code double}, {@code false} otherwise
     */
    static boolean isFloat64(long value) {
        return Integer.compareUnsigned(getTag(value) - TAG_FIRST, TAG_FLOAT64_FIRST - TAG_FIRST) >= 0;
    }

    /**
     * @param value the value
     * @return {@code true} if the value is a number, an {@code int} or a {@code double}, {@code false} otherwise
     */
    static boolean isNumber(long value) {
        return getTag(value) == TAG_INT || isFloat64(value);
    }

    /**
     * @param value the value
     * @return {@code true} if the value is a string, flat or a rope, {@code false} otherwise
     */
    static boolean isString(long value) {
        int tag = getTag(value);

        return tag == TAG_STRING || tag == TAG_STRING_ROPE;
    }

    /**
     * Reads a number.
     *
     * @param value the value, a number
     * @return the number
     */
    static double getDouble(long value) {
        if (getTag(value) == TAG_INT) {
            return (int) value;
        }

        return Double.longBitsToDouble(value + FLOAT64_OFFSET);
    }

    /**
     * Creates an {@code int} value.
     *
     * @param number the number
     * @return the value
     */
    static long newInt(int number) {
        return number & INT_MASK;
    }

    /**
     * Creates a {@code double} value; a NaN gets the canonical bits.
     *
     * @param number the number
     * @return the value
     */
    static long newDouble(double number) {
        long bits = Double.doubleToRawLongBits(number);

        return (Double.isNaN(number) ? CANONICAL_NAN_BITS : bits) - FLOAT64_OFFSET;
    }

    /**
     * Creates a {@code boolean} value.
     *
     * @param flag the boolean
     * @return the value
     */
    static long newBoolean(boolean flag) {
        return (long) TAG_BOOL << Integer.SIZE | (flag ? 1 : 0);
    }

    private ScriptValueUtils() {
    }
}
