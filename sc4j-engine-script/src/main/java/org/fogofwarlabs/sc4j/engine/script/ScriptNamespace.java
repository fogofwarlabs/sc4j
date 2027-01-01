package org.fogofwarlabs.sc4j.engine.script;

import org.jetbrains.annotations.NotNull;

/**
 * Represents an object of a {@link ScriptApiDefinition} whose members are host functions and inner namespaces.
 * <p>
 * An exception of a function becomes an error in the script as {@link ScriptFunction#call} describes, with one difference between the kinds of
 * namespaces: in a script namespace ({@link ScriptApiDefinition#createNamespace}) and its inner namespaces, an unexpected
 * {@link RuntimeException} becomes an {@code Error} whose message has the path of the function and the message of the exception. It is logged
 * once for each function and machine. In a host namespace ({@link ScriptApiDefinition#createHostNamespace}) and its inner namespaces it traps
 * the machine, as in a function of {@link ScriptMachine#defineFunction}.
 */
public final class ScriptNamespace {
    private final @NotNull ScriptApiDefinition definition;

    private final @NotNull String name;
    private final @NotNull String path;
    private final boolean host;

    /**
     * Creates a {@link ScriptNamespace} instance without members.
     *
     * @param definition the definition that the namespace belongs to
     * @param name       the name of the namespace
     * @param path       the names of the outer namespaces and of the namespace, separated by dots
     * @param host       {@code true} for a namespace that only the preludes can use, {@code false} for one that scripts can use
     */
    ScriptNamespace(@NotNull ScriptApiDefinition definition, @NotNull String name, @NotNull String path, boolean host) {
        this.definition = definition;

        this.name = name;
        this.path = path;
        this.host = host;
    }

    /**
     * @return the definition that the namespace belongs to
     */
    @NotNull ScriptApiDefinition getDefinition() {
        return this.definition;
    }

    /**
     * @return the name of the namespace, the name of its property in the outer object
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the names of the outer namespaces and of this namespace, separated by dots, such as {@code game.unit}
     */
    public @NotNull String getPath() {
        return this.path;
    }

    /**
     * @return {@code true} if only the preludes can use the namespace, {@code false} otherwise
     */
    boolean isHost() {
        return this.host;
    }


    /**
     * Defines a function of the namespace. {@link ScriptCall#getFunctionName()} returns its path, such as {@code game.unit.remove}.
     *
     * @param name          the name of the function, an identifier of ASCII characters
     * @param argumentCount the {@code length} of the function, the number of arguments it expects
     * @param function      the function; it must not hold state of one machine, because the definition can be installed on several machines
     * @return this instance for chaining
     * @throws IllegalArgumentException if the name is no identifier, the namespace has a member of the name or the argument count is negative
     */
    public @NotNull ScriptNamespace defineFunction(@NotNull String name, int argumentCount, @NotNull ScriptFunction function) {
        this.definition.addFunction(this, name, argumentCount, function);

        return this;
    }

    /**
     * Creates a namespace inside this one.
     *
     * @param name the name of the namespace, an identifier of ASCII characters
     * @return the created {@link ScriptNamespace} instance
     * @throws IllegalArgumentException if the name is no identifier or the namespace has a member of the name
     */
    public @NotNull ScriptNamespace createNamespace(@NotNull String name) {
        return this.definition.addNamespace(this, name, this.host);
    }
}
