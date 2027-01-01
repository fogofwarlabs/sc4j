package org.fogofwarlabs.sc4j.engine.script;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.script.wasmtime.WasmtimeException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Holds the host functions of a script API in namespaces ({@link ScriptNamespace}) and its preludes, the script code of the host, and installs
 * them on a {@link ScriptMachine}.
 * <p>
 * A script namespace ({@link #createNamespace}) is a global object of the scripts. A host namespace ({@link #createHostNamespace}) is visible
 * only to the preludes. While the preludes run, the global object {@code host} has every namespace of both kinds as a property, the namespaces
 * have writable members, and a prelude can replace members and add new ones. Afterwards {@code host} is removed, and each script namespace and
 * its inner namespaces are frozen with non-enumerable members. The global property of a script namespace is read-only, permanent and
 * non-enumerable.
 * <p>
 * A definition can be installed on more than one machine. Its functions must not hold state of one machine; a function that needs the
 * machine of the call reads it from {@link ScriptCall#getMachine()}. Machines on which the same unchanged definition was installed, in the same
 * order with the other definitions of functions, can restore each other's snapshots. A change of the definition affects only later
 * installations.
 */
public final class ScriptApiDefinition {
    private static final @NotNull Logger LOGGER = Logger.of(ScriptApiDefinition.class);

    private static final @NotNull String INSTALLER_FILE_NAME = "sc4j:api.js";
    private static final @NotNull String INSTALLER_RESOURCE = "api.js";
    private static final @NotNull String OPEN_NAMESPACES_FUNCTION = "sc4j.openNamespaces";
    private static final @NotNull String CLOSE_NAMESPACES_FUNCTION = "sc4j.closeNamespaces";

    /**
     * The name of the global object that has the namespaces while the preludes run.
     */
    private static final @NotNull String HOST_NAME = "host";
    private static final @NotNull Pattern MEMBER_NAME = Pattern.compile("[A-Za-z_$][A-Za-z0-9_$]*");
    private static final char PATH_SEPARATOR = '.';
    private static final char SIGNATURE_SEPARATOR = '/';

    /**
     * Holds a function of a namespace.
     */
    private static final class DefinedFunction {
        private final @NotNull ScriptNamespace namespace;
        private final int argumentCount;
        private final @NotNull ScriptFunction function;

        private DefinedFunction(@NotNull ScriptNamespace namespace, int argumentCount, @NotNull ScriptFunction function) {
            this.namespace     = namespace;
            this.argumentCount = argumentCount;
            this.function      = function;
        }
    }

    /**
     * Calls a function of a script namespace on one machine and converts an unexpected exception to an error of the script.
     */
    private static final class ConvertingFunction implements ScriptFunction {
        private final @NotNull ScriptFunction function;

        private boolean failureLogged;

        private ConvertingFunction(@NotNull ScriptFunction function) {
            this.function = function;

            this.failureLogged = false;
        }

        /**
         * Runs the function for a call of a script. The result and the exceptions {@link ScriptException} and {@link ScriptRefusalException}
         * are those of the function. Any other {@link RuntimeException} becomes a {@link ScriptException}, except the one of a trap of the
         * machine.
         *
         * @param call the arguments of the call
         * @return the result, {@code null} for {@code undefined}
         * @throws ScriptException if the function refuses the call or fails
         */
        @Override
        public @Nullable Object call(@NotNull ScriptCall call) throws ScriptException {
            try {
                return this.function.call(call);
            } catch (ScriptRefusalException | WasmtimeException exception) {
                throw exception;
            } catch (RuntimeException exception) {
                if (!this.failureLogged) {
                    this.failureLogged = true;

                    LOGGER.exception(LogLevel.ERROR, exception, "SCRIPT: the function {0} failed", call.getFunctionName());
                }

                String message = exception.getMessage();

                throw ScriptException.newError("{0} failed: {1}", call.getFunctionName(), message != null ? message : exception);
            }
        }
    }

    private static @NotNull String readResource(@NotNull Class<?> owner, @NotNull String resourceName) {
        try (InputStream input = owner.getResourceAsStream(resourceName)) {
            if (input == null) {
                throw Exceptions.newIllegalStateException("The resource {0} of {1} is missing.", resourceName, owner.getName());
            }

            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }
    }

    private static void runPrelude(@NotNull ScriptMachine machine, @NotNull String fileName, @NotNull String source) throws ScriptException {
        try {
            machine.run(fileName, source);
        } catch (ScriptException exception) {
            String stack = exception.findScriptStack();
            String message = Exceptions.format("The prelude {0} failed: {1}{2}", fileName, exception.getMessage(), stack == null ? "" : "\n" + stack);

            throw new ScriptException(message, stack, exception);
        }
    }


    private final @NotNull Map<@NotNull String, @NotNull ScriptNamespace> namespaces;
    private final @NotNull Map<@NotNull String, @NotNull DefinedFunction> functions;
    private final @NotNull Map<@NotNull String, @NotNull String> preludes;

    /**
     * Creates a {@link ScriptApiDefinition} instance without namespaces and preludes.
     */
    public ScriptApiDefinition() {
        this.namespaces = new LinkedHashMap<>();
        this.functions  = new LinkedHashMap<>();
        this.preludes   = new LinkedHashMap<>();
    }

    /**
     * Returns the signatures of all functions in the order of their definitions, which is their order on a machine. A signature is the path of
     * the function, {@code /} and its argument count, such as {@code game.unit.remove/1}.
     *
     * @return the signatures
     */
    public @NotNull List<@NotNull String> getFunctionSignatures() {
        List<String> signatures = new ArrayList<>(this.functions.size());

        this.functions.forEach((path, function) -> signatures.add(path + SIGNATURE_SEPARATOR + function.argumentCount));

        return Collections.unmodifiableList(signatures);
    }

    /**
     * @return an unmodifiable view of the sources of the preludes by file name, in the order in which they run
     */
    public @NotNull Map<@NotNull String, @NotNull String> getPreludes() {
        return Collections.unmodifiableMap(this.preludes);
    }

    /**
     * Checks whether a namespace was created by this definition, directly or inside another namespace.
     *
     * @param namespace the namespace
     * @return {@code true} if the namespace belongs to this definition, {@code false} otherwise
     */
    public boolean hasNamespace(@NotNull ScriptNamespace namespace) {
        return namespace.getDefinition() == this;
    }

    /**
     * Checks whether a file is a prelude of this definition or the script that installs the definition. A debugger skips these files
     * ({@link ScriptDebugger#setSkippedFiles}).
     *
     * @param fileName the file name, as the machine evaluated the file
     * @return {@code true} if the file is of the host's own code, {@code false} otherwise
     */
    public boolean isHostFile(@NotNull String fileName) {
        return fileName.equals(INSTALLER_FILE_NAME) || this.preludes.containsKey(fileName);
    }


    /**
     * Creates a script namespace: a global object that the scripts and the preludes can use.
     *
     * @param name the name of the global, an identifier of ASCII characters
     * @return the created {@link ScriptNamespace} instance
     * @throws IllegalArgumentException if the name is no identifier or is {@code host}, or the definition has a namespace of the name
     */
    public @NotNull ScriptNamespace createNamespace(@NotNull String name) {
        return this.addNamespace(null, name, false);
    }

    /**
     * Creates a host namespace, which only the preludes can use, as the property {@code host.<name>}.
     *
     * @param name the name of the namespace, an identifier of ASCII characters
     * @return the created {@link ScriptNamespace} instance
     * @throws IllegalArgumentException if the name is no identifier or is {@code host}, or the definition has a namespace of the name
     */
    public @NotNull ScriptNamespace createHostNamespace(@NotNull String name) {
        return this.addNamespace(null, name, true);
    }

    /**
     * Creates a namespace.
     *
     * @param outer the outer namespace, or {@code null} for a namespace that is no member of another one
     * @param name  the name of the namespace
     * @param host  {@code true} for a namespace that only the preludes can use, {@code false} for one that scripts can use
     * @return the created {@link ScriptNamespace} instance
     * @throws IllegalArgumentException if the name is no identifier or is in use, or the definition reserves it
     */
    @NotNull ScriptNamespace addNamespace(@Nullable ScriptNamespace outer, @NotNull String name, boolean host) {
        if (outer == null && name.equals(HOST_NAME)) {
            throw Exceptions.newIllegalArgumentException("The name {0} is reserved for the object that has the namespaces.", name);
        }

        String path = this.createPath(outer, name);
        ScriptNamespace namespace = new ScriptNamespace(this, name, path, host);

        this.namespaces.put(path, namespace);

        return namespace;
    }

    /**
     * Adds a function of a namespace.
     *
     * @param namespace     the namespace
     * @param name          the name of the function
     * @param argumentCount the number of arguments it expects
     * @param function      the function
     * @throws IllegalArgumentException if the name is no identifier or is in use, or the argument count is negative
     */
    void addFunction(@NotNull ScriptNamespace namespace, @NotNull String name, int argumentCount, @NotNull ScriptFunction function) {
        String path = this.createPath(namespace, name);

        if (argumentCount < 0) {
            throw Exceptions.newIllegalArgumentException("The argument count {0} of {1} is negative.", argumentCount, path);
        }

        this.functions.put(path, new DefinedFunction(namespace, argumentCount, function));
    }

    /**
     * Creates the path of a new member.
     */
    private @NotNull String createPath(@Nullable ScriptNamespace outer, @NotNull String name) {
        if (!MEMBER_NAME.matcher(name).matches()) {
            throw Exceptions.newIllegalArgumentException("The name {0} is no identifier of ASCII characters.", name);
        }

        String path = outer != null ? outer.getPath() + PATH_SEPARATOR + name : name;

        if (this.namespaces.containsKey(path) || this.functions.containsKey(path)) {
            throw Exceptions.newIllegalArgumentException("The script API already has a member {0}.", path);
        }

        return path;
    }

    /**
     * Adds a prelude: global code that runs once on each machine, after the functions are defined and after the preludes that were added before.
     *
     * @param fileName the file name of the code in error stacks
     * @param source   the code
     * @return this instance for chaining
     * @throws IllegalArgumentException if the definition has a host file of the name ({@link #isHostFile})
     */
    public @NotNull ScriptApiDefinition addPrelude(@NotNull String fileName, @NotNull String source) {
        if (this.isHostFile(fileName)) {
            throw Exceptions.newIllegalArgumentException("The script API already has a file {0}.", fileName);
        }

        this.preludes.put(fileName, source);

        return this;
    }

    /**
     * Adds a prelude whose code is a UTF-8 resource ({@link #addPrelude(String, String)}).
     *
     * @param fileName     the file name of the code in error stacks
     * @param owner        the class that finds the resource
     * @param resourceName the name of the resource, as in {@link Class#getResourceAsStream}
     * @return this instance for chaining
     * @throws IllegalArgumentException     if the definition has a host file of the name ({@link #isHostFile})
     * @throws IllegalStateException        if the resource is missing
     * @throws java.io.UncheckedIOException if the resource cannot be read
     */
    public @NotNull ScriptApiDefinition addPrelude(@NotNull String fileName, @NotNull Class<?> owner, @NotNull String resourceName) {
        return this.addPrelude(fileName, readResource(owner, resourceName));
    }

    /**
     * Defines the functions on a machine, runs the preludes and freezes the script namespaces. Each step is a call of the machine under its
     * budget. If the installation fails, the machine keeps the parts that were installed before the failure.
     *
     * @param machine the machine
     * @throws ScriptException       if a prelude fails (the message has the name of the prelude and the script stack), the scripts have a global of the name of a script namespace or of the name {@code host}, or the memory runs out
     * @throws IllegalStateException if the machine is closed, runs a call, waits for a restored snapshot or cannot hold the functions
     */
    public void install(@NotNull ScriptMachine machine) throws ScriptException {
        List<String> globalNames = new ArrayList<>();

        for (ScriptNamespace namespace : this.namespaces.values()) {
            if (!namespace.isHost() && namespace.getPath().equals(namespace.getName())) {
                globalNames.add(namespace.getName());
            }
        }

        for (Map.Entry<String, DefinedFunction> entry : this.functions.entrySet()) {
            DefinedFunction defined = entry.getValue();

            machine.defineFunction(entry.getKey(), defined.argumentCount,
                                   defined.namespace.isHost() ? defined.function : new ConvertingFunction(defined.function));
        }

        machine.run(INSTALLER_FILE_NAME, readResource(ScriptApiDefinition.class, INSTALLER_RESOURCE));
        machine.call(OPEN_NAMESPACES_FUNCTION, globalNames, List.copyOf(this.namespaces.keySet()), List.copyOf(this.functions.keySet()));

        for (Map.Entry<String, String> prelude : this.preludes.entrySet()) {
            runPrelude(machine, prelude.getKey(), prelude.getValue());
        }

        machine.call(CLOSE_NAMESPACES_FUNCTION);
    }
}
