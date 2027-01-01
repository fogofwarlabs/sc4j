package org.fogofwarlabs.sc4j.engine.script;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Represents a script value that a {@link ScriptDebugger} shows: its type, a primitive value as a host value, and for the other kinds a
 * description. A value of an object, function, symbol or big integer holds the script value until {@link ScriptDebugger#release} or
 * {@link ScriptDebugger#releaseAll()} releases it or a restored snapshot replaces the script state; afterwards the debugger refuses it.
 */
public final class ScriptDebugValue {
    /**
     * The length of an object that has none.
     */
    public static final int NO_LENGTH = -1;

    /**
     * The types of a script value.
     */
    public enum Type {
        /**
         * {@code undefined}.
         */
        UNDEFINED,
        /**
         * {@code null}.
         */
        NULL,
        /**
         * A boolean, whose primitive value is a {@link Boolean}.
         */
        BOOLEAN,
        /**
         * A number, whose primitive value is a {@link Double}.
         */
        NUMBER,
        /**
         * A big integer, described by its digits.
         */
        BIG_INT,
        /**
         * A string, whose primitive value is a {@link String}.
         */
        STRING,
        /**
         * A symbol, described as {@code Symbol(description)}.
         */
        SYMBOL,
        /**
         * An object that is no function.
         */
        OBJECT,
        /**
         * A function, described by its source.
         */
        FUNCTION
    }

    /**
     * The subtypes of an object.
     */
    public enum Subtype {
        /**
         * An object of no other subtype, or a value that is no object.
         */
        NONE(""),
        /**
         * An array.
         */
        ARRAY("array"),
        /**
         * An error.
         */
        ERROR("error"),
        /**
         * A regular expression.
         */
        REGEXP("regexp"),
        /**
         * A map.
         */
        MAP("map"),
        /**
         * A set.
         */
        SET("set"),
        /**
         * A weak map.
         */
        WEAK_MAP("weakmap"),
        /**
         * A weak set.
         */
        WEAK_SET("weakset"),
        /**
         * A typed array.
         */
        TYPED_ARRAY("typedarray"),
        /**
         * An array buffer.
         */
        ARRAY_BUFFER("arraybuffer"),
        /**
         * A data view.
         */
        DATA_VIEW("dataview"),
        /**
         * A promise.
         */
        PROMISE("promise"),
        /**
         * A generator.
         */
        GENERATOR("generator");

        /**
         * Finds the subtype of a name of the debugger's helpers.
         *
         * @param name the name, empty for none
         * @return the subtype, {@link #NONE} if no subtype has the name
         */
        static @NotNull Subtype findSubtype(@NotNull String name) {
            for (Subtype subtype : values()) {
                if (subtype.name.equals(name)) {
                    return subtype;
                }
            }

            return NONE;
        }


        private final @NotNull String name;

        Subtype(@NotNull String name) {
            this.name = name;
        }
    }


    private final @NotNull Type type;
    private final @Nullable Object primitive;
    private final @NotNull String description;
    private final @NotNull String className;
    private final @NotNull Subtype subtype;
    private final @NotNull String functionName;
    private final int length;

    private final @Nullable ScriptDebugger owner;
    private final int epoch;
    private long object;

    /**
     * Creates a {@link ScriptDebugValue} instance.
     *
     * @param type         the type
     * @param primitive    the value of a boolean, number or string
     * @param description  the description
     * @param className    the class name of an object or function, empty otherwise
     * @param subtype      the subtype of an object, {@link Subtype#NONE} for none
     * @param functionName the name of a function, empty otherwise
     * @param length       the length or size of an object, or {@link #NO_LENGTH}
     * @param owner        the debugger that holds the script value, or {@code null} if it holds none
     * @param epoch        the script state of the held value
     * @param object       the held, owned script value, or {@link ScriptValueUtils#UNDEFINED} for none
     */
    ScriptDebugValue(@NotNull Type type, @Nullable Object primitive, @NotNull String description,
                     @NotNull String className, @NotNull Subtype subtype, @NotNull String functionName, int length,
                     @Nullable ScriptDebugger owner, int epoch, long object) {
        this.type         = type;
        this.primitive    = primitive;
        this.description  = description;
        this.className    = className;
        this.subtype      = subtype;
        this.functionName = functionName;
        this.length       = length;

        this.owner  = owner;
        this.epoch  = epoch;
        this.object = object;
    }

    /**
     * @return the type of the value
     */
    public @NotNull Type getType() {
        return this.type;
    }

    /**
     * @return the value of a boolean ({@link Boolean}), number ({@link Double}) or string ({@link String}), {@code null} for the other types
     */
    public @Nullable Object findPrimitive() {
        return this.primitive;
    }

    /**
     * @return the description: the text of a big integer or symbol, the source of a function, and for an object its class name with the length
     *         of an array, typed array, map or set, the name, message and stack of an error, or the text of a regular expression; the text of
     *         the primitive for the other types
     */
    public @NotNull String getDescription() {
        return this.description;
    }

    /**
     * @return the name of the constructor of the object's prototype ({@code Object} when it has none), {@code Function} for a function, empty
     *         for a primitive
     */
    public @NotNull String getClassName() {
        return this.className;
    }

    /**
     * @return the subtype of an object, {@link Subtype#NONE} for other objects and other types
     */
    public @NotNull Subtype getSubtype() {
        return this.subtype;
    }

    /**
     * @return the name of a function, empty otherwise
     */
    public @NotNull String getFunctionName() {
        return this.functionName;
    }

    /**
     * @return the length of an array or typed array, the size of a map or set, the byte length of an array buffer or data view, or
     *         {@link #NO_LENGTH}
     */
    public int getLength() {
        return this.length;
    }

    /**
     * @return {@code true} if the value is an object or a function, {@code false} otherwise
     */
    public boolean isObject() {
        return this.type == Type.OBJECT || this.type == Type.FUNCTION;
    }

    @Nullable ScriptDebugger findOwner() {
        return this.owner;
    }

    int getEpoch() {
        return this.epoch;
    }

    /**
     * @return the held, owned script value, or {@link ScriptValueUtils#UNDEFINED} if the value holds none or was released
     */
    long getObject() {
        return this.object;
    }

    /**
     * Forgets the held script value, which the caller frees.
     */
    void clearObject() {
        this.object = ScriptValueUtils.UNDEFINED;
    }

    /**
     * Returns a string representation of the value.
     *
     * @return the description of the value
     */
    @Override
    public @NotNull String toString() {
        return this.description;
    }
}
