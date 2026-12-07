package org.fogofwarlabs.sc4j.engine.script;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Represents a host function that scripts call ({@link ScriptMachine#defineFunction}). It runs on the machine's thread while the script
 * waits; it may call the machine again ({@link ScriptMachine#call}, {@link ScriptMachine#evaluate}).
 */
@FunctionalInterface
public interface ScriptFunction {
    /**
     * The result that is {@code null} for the script; a {@code null} result is {@code undefined}.
     */
    @NotNull Object NULL = new Object();

    /**
     * Runs the function for a call of a script.
     * <p>
     * The result becomes the script's value: an {@link Integer}, {@link Short} or {@link Byte} a number, a {@link Long} a number (exact up to
     * 2<sup>53</sup>), a {@link Double} or {@link Float} a number, a {@link Boolean} a boolean, a {@link String} a string, a
     * {@link java.util.List}, {@code int[]} or {@code double[]} a new array and a {@link java.util.Map} with {@link String} keys a new plain
     * object of its entries in their order, each of these values nested at most 64 levels, {@link #NULL} {@code null} and {@code null}
     * {@code undefined} (in an array or object {@code null}). A thrown {@link ScriptException} becomes an error that the script can catch,
     * of the type of its error name ({@link ScriptErrorType}, else {@code Error}) with its message, except a {@link ScriptTrapException} of a
     * nested call, which traps the calling code too; any other exception, also for a result that scripts cannot take, traps the calling code
     * ({@link ScriptTrapException} with it as the cause). When a nested call met an error that no catch of the script stops, such as the step
     * limit or running out of memory, the calling code ends with the same error, whatever the function returns or throws.
     *
     * @param call the arguments of the call
     * @return the result, {@link #NULL} for {@code null} or {@code null} for {@code undefined}
     * @throws ScriptException if the function refuses the call
     */
    @Nullable Object call(@NotNull ScriptCall call) throws ScriptException;
}
