package org.fogofwarlabs.sc4j.engine.script.console;

import org.fogofwarlabs.sc4j.engine.script.ScriptException;
import org.fogofwarlabs.sc4j.engine.script.ScriptRefusalException;
import org.jetbrains.annotations.NotNull;

/**
 * Represents the operation of a function that returns a promise ({@link ScriptConsoleDefinition#definePromiseFunction}).
 */
@FunctionalInterface
public interface ScriptConsoleOperation {
    /**
     * Starts the operation of a call. The promise must be settled after this method returned; settling it within the method throws an
     * {@link IllegalStateException}. A thrown {@link ScriptRefusalException} rejects the promise with an error of its type, message and
     * properties.
     *
     * @param call    the call of the function
     * @param promise the promise that the function returns
     * @throws ScriptException if the arguments are invalid; the promise is rejected with the error
     */
    void start(@NotNull ScriptConsoleCall call, @NotNull ScriptConsolePromise promise) throws ScriptException;
}
