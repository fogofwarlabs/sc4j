package org.fogofwarlabs.sc4j.engine.script;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Represents the arguments of a script's call of a host function ({@link ScriptFunction}), valid only while the function runs. The typed
 * readers take values of their own type and refuse every other one with a {@code TypeError}, converting nothing but an integral number to an
 * {@code int}; {@link #getPlainValue} reads any plain value by the value rule of {@link ScriptMachine}. A missing argument is
 * {@code undefined}.
 * <p>
 * A host function that reports errors, such as a logger that the script's {@code catch} blocks call with what they caught, reads the stack of
 * a caught error object as its {@code stack} property; a thrown value that is no object has no such property, and
 * {@link #findThrownStack} finds the stack that the machine recorded for it.
 */
public final class ScriptCall {
    private final @NotNull ScriptMachine machine;
    private final @NotNull String functionName;

    private final long argumentAddress;
    private final int argumentCount;

    ScriptCall(@NotNull ScriptMachine machine, @NotNull String functionName, long argumentAddress, int argumentCount) {
        this.machine      = machine;
        this.functionName = functionName;

        this.argumentAddress = argumentAddress;
        this.argumentCount   = argumentCount;
    }

    /**
     * @return the machine whose script calls the function
     */
    public @NotNull ScriptMachine getMachine() {
        return this.machine;
    }

    /**
     * @return the name of the called function
     */
    public @NotNull String getFunctionName() {
        return this.functionName;
    }

    /**
     * @return the number of arguments the script passed
     */
    public int getArgumentCount() {
        return this.argumentCount;
    }


    /**
     * @param index the argument index
     * @return {@code true} if the argument is {@code undefined} or missing, {@code false} otherwise
     */
    public boolean isUndefined(int index) {
        return ScriptValueUtils.getTag(this.readArgument(index)) == ScriptValueUtils.TAG_UNDEFINED;
    }

    /**
     * @param index the argument index
     * @return {@code true} if the argument is {@code null}, {@code false} otherwise
     */
    public boolean isNull(int index) {
        return ScriptValueUtils.getTag(this.readArgument(index)) == ScriptValueUtils.TAG_NULL;
    }

    /**
     * Reads an argument that is a number with an integral value in the range of an {@code int}.
     *
     * @param index the argument index
     * @return the number
     * @throws ScriptException if the argument is no such number
     */
    public int getInt(int index) throws ScriptException {
        long value = this.readArgument(index);

        if (ScriptValueUtils.getTag(value) == ScriptValueUtils.TAG_INT) {
            return (int) value;
        }

        double number = ScriptValueUtils.isFloat64(value) ? ScriptValueUtils.getDouble(value) : Double.NaN;

        if (number != (int) number) {
            throw this.newArgumentException(index, "an integer");
        }

        return (int) number;
    }

    /**
     * Reads an argument that is a number.
     *
     * @param index the argument index
     * @return the number
     * @throws ScriptException if the argument is no number
     */
    public double getDouble(int index) throws ScriptException {
        long value = this.readArgument(index);

        if (!ScriptValueUtils.isNumber(value)) {
            throw this.newArgumentException(index, "a number");
        }

        return ScriptValueUtils.getDouble(value);
    }

    /**
     * Reads an argument that is a boolean.
     *
     * @param index the argument index
     * @return the boolean
     * @throws ScriptException if the argument is no boolean
     */
    public boolean getBoolean(int index) throws ScriptException {
        long value = this.readArgument(index);

        if (ScriptValueUtils.getTag(value) != ScriptValueUtils.TAG_BOOL) {
            throw this.newArgumentException(index, "a boolean");
        }

        return (int) value != 0;
    }

    /**
     * Reads an argument that is a string.
     *
     * @param index the argument index
     * @return the string
     * @throws ScriptException if the argument is no string
     */
    public @NotNull String getString(int index) throws ScriptException {
        long value = this.readArgument(index);

        if (!ScriptValueUtils.isString(value)) {
            throw this.newArgumentException(index, "a string");
        }

        return this.machine.readString(value);
    }

    /**
     * Reads an argument that is a handle of a pool and finds its object.
     *
     * @param <T>     the type of the host objects
     * @param index   the argument index
     * @param handles the pool
     * @return the object of the handle
     * @throws ScriptException if the argument is no integer or names no object of the pool
     */
    public <T> @NotNull T getObject(int index, @NotNull ScriptHandles<T> handles) throws ScriptException {
        T object = handles.findObject(this.getInt(index));

        if (object == null) {
            throw this.newArgumentException(index, "a handle of a live object");
        }

        return object;
    }

    /**
     * Reads an argument that is a plain value by the value rule of {@link ScriptMachine}: {@code undefined} as a whole value, {@code null}, a
     * boolean, a number, a string, or an array or plain object of plain values other than {@code undefined}. {@code undefined} becomes
     * {@code null}, {@code null} {@link ScriptNull#INSTANCE}, a number an {@link Integer} or a {@link Double}, an array a new
     * {@link java.util.List} and a plain object a new {@link java.util.Map} of its own properties in their order. Reading runs no script code.
     *
     * @param index the argument index
     * @return the value, {@code null} for {@code undefined}
     * @throws ScriptException if the argument is no plain value: it is or holds another type, a hole or itself, holds {@code undefined}, or nests too deep
     */
    public @Nullable Object getPlainValue(int index) throws ScriptException {
        return this.machine.readPlainValue(this.readArgument(index), Exceptions.format("{0}: argument {1}", this.functionName, index));
    }

    /**
     * Finds the stack of an argument that a script threw and that is no object, such as a thrown string, which has no stack of its own: the
     * machine records the stack of the last such value a script threw.
     *
     * @param index the argument index
     * @return the stack, or {@code null} if the argument is an object or not the last thrown value that is no object
     */
    public @Nullable String findThrownStack(int index) {
        long value = this.readArgument(index);

        return ScriptValueUtils.getTag(value) == ScriptValueUtils.TAG_OBJECT ? null : this.machine.findThrownStack(value);
    }

    private long readArgument(int index) {
        if (index < 0 || index >= this.argumentCount) {
            return ScriptValueUtils.UNDEFINED;
        }

        return this.machine.readMemoryValue(this.argumentAddress + (long) index * Long.BYTES);
    }

    private @NotNull ScriptException newArgumentException(int index, @NotNull String expected) {
        return new ScriptException(ScriptErrorType.TYPE_ERROR, Exceptions.format("{0}: argument {1} is not {2}", this.functionName, index, expected));
    }
}
