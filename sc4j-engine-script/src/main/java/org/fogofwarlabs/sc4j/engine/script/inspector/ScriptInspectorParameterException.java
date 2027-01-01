package org.fogofwarlabs.sc4j.engine.script.inspector;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.io.Serial;

/**
 * Signals that a parameter of a request is missing or has a type or value that the domain does not accept ({@link ScriptInspectorRequest}). The
 * inspector answers the request with an error that names the parameter.
 */
public final class ScriptInspectorParameterException extends RuntimeException {
    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Creates a {@link ScriptInspectorParameterException} instance.
     *
     * @param name     the name of the parameter
     * @param expected what the parameter must be, such as {@code a string}
     */
    public ScriptInspectorParameterException(@NotNull String name, @NotNull String expected) {
        super(Exceptions.format("'{0}' must be {1}.", name, expected));
    }
}
