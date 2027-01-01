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
     * Runs the function for a call of a script.
     * <p>
     * The result becomes the script's value by the value rule of {@link ScriptMachine}: {@code null} {@code undefined},
     * {@link ScriptNull#INSTANCE} {@code null}, a {@link Boolean} a boolean, an {@link Integer}, {@link Short}, {@link Byte}, {@link Long}
     * (exact up to 2<sup>53</sup>), {@link Double} or {@link Float} a number, a {@link String} a string, a {@link java.util.List},
     * {@code int[]} or {@code double[]} a new array and a {@link java.util.Map} with {@link String} keys a new plain object of its entries in
     * their order. A thrown {@link ScriptException} becomes an error that the script can catch, of the type of its error name
     * ({@link ScriptErrorType}, else {@code Error}) with its message, except a {@link ScriptTrapException} of a nested call, which traps the
     * calling code too. A thrown {@link ScriptRefusalException} becomes an error of its type with its message and its properties. Any other
     * exception, also for a result that scripts do not accept, traps the calling code ({@link ScriptTrapException} with it as the cause), except a
     * {@link RuntimeException} that a function of a script namespace throws, which becomes an {@code Error} ({@link ScriptNamespace}). When a
     * nested call met an error that no catch of the script stops, such as the step limit or running out of memory, the calling code ends with
     * the same error, whatever the function returns or throws.
     *
     * @param call the arguments of the call
     * @return the result, {@code null} for {@code undefined}
     * @throws ScriptException if the function refuses the call
     */
    @Nullable Object call(@NotNull ScriptCall call) throws ScriptException;
}
