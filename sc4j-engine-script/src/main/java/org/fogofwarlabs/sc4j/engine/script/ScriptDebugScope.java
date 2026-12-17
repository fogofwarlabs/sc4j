package org.fogofwarlabs.sc4j.engine.script;

import org.jetbrains.annotations.NotNull;

/**
 * Represents a scope of a paused frame ({@link ScriptDebugger#getScopes}): an object whose properties are the variables of the scope, a copy
 * for the local and closure scopes and the global object for the global scope.
 */
public final class ScriptDebugScope {
    /**
     * The types of a scope.
     */
    public enum Type {
        /**
         * The arguments and local variables of the frame.
         */
        LOCAL,
        /**
         * The variables of the enclosing functions that the frame's function uses.
         */
        CLOSURE,
        /**
         * The global object.
         */
        GLOBAL
    }


    private final @NotNull Type type;
    private final @NotNull ScriptDebugValue object;

    /**
     * Creates a {@link ScriptDebugScope} instance.
     *
     * @param type   the type
     * @param object the object of the variables
     */
    ScriptDebugScope(@NotNull Type type, @NotNull ScriptDebugValue object) {
        this.type   = type;
        this.object = object;
    }

    /**
     * @return the type of the scope
     */
    public @NotNull Type getType() {
        return this.type;
    }

    /**
     * @return the object whose properties are the variables of the scope
     */
    public @NotNull ScriptDebugValue getObject() {
        return this.object;
    }
}
