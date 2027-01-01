package org.fogofwarlabs.sc4j.engine.script.console;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.script.*;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;

/**
 * Holds the script API ({@link ScriptApiDefinition}) and the limits of one {@link ScriptConsole}.
 * <p>
 * Besides the functions of a {@link ScriptNamespace}, a console has functions that return a promise ({@link #definePromiseFunction}). The
 * preludes also use the global object {@code sc4j}, which has two functions: {@code on(event, listener)} adds a listener of an event
 * ({@link ScriptConsole#sendEvent}) and returns a function that removes it; {@code addCondition(function)} adds a condition and returns its id,
 * which a prelude passes to a promise function ({@link ScriptConsoleCall#findCondition}).
 */
public final class ScriptConsoleDefinition {
    private static final long DEFAULT_STEP_LIMIT = 5_000_000L;

    private final @NotNull Function<@NotNull ScriptConsoleOperation, @NotNull ScriptFunction> startFactory;

    private final @NotNull ScriptApiDefinition api;
    private final @NotNull List<@NotNull String> promiseFunctions;

    private @NotNull ScriptBudget budget;
    private long memoryLimit;

    /**
     * Creates a {@link ScriptConsoleDefinition} instance without functions, with the default limits.
     *
     * @param startFactory creates the function that starts an operation of the console and returns the id of its promise
     */
    ScriptConsoleDefinition(@NotNull Function<@NotNull ScriptConsoleOperation, @NotNull ScriptFunction> startFactory) {
        this.startFactory = startFactory;

        this.api              = new ScriptApiDefinition();
        this.promiseFunctions = new ArrayList<>();

        this.budget      = ScriptBudget.ofSteps(DEFAULT_STEP_LIMIT);
        this.memoryLimit = ScriptMachineSettings.DEFAULT_MEMORY_LIMIT;
    }

    /**
     * @return an unmodifiable view of the paths of the functions that return a promise, in the order of their definitions
     */
    @NotNull List<@NotNull String> getPromiseFunctions() {
        return Collections.unmodifiableList(this.promiseFunctions);
    }

    /**
     * Checks whether a file belongs to the host's own code ({@link ScriptApiDefinition#isHostFile}).
     *
     * @param fileName the file name, as the machine evaluated the file
     * @return {@code true} if the file is of the host's own code, {@code false} otherwise
     */
    boolean isHostFile(@NotNull String fileName) {
        return this.api.isHostFile(fileName);
    }

    /**
     * @return the budget of each call of the machine
     */
    @NotNull ScriptBudget getBudget() {
        return this.budget;
    }

    /**
     * Sets the budget of each call of the machine: an evaluation, an event or a condition. By default a call runs at most {@code 5,000,000} steps.
     *
     * @param budget the budget
     * @return this instance for chaining
     */
    public @NotNull ScriptConsoleDefinition setBudget(@NotNull ScriptBudget budget) {
        this.budget = budget;

        return this;
    }

    /**
     * @return the memory limit of the script machine in bytes
     */
    long getMemoryLimit() {
        return this.memoryLimit;
    }

    /**
     * Sets the memory limit of the script machine; by default {@link ScriptMachineSettings#DEFAULT_MEMORY_LIMIT}.
     *
     * @param memoryLimit the memory limit in bytes, at most {@link ScriptMachineSettings#MAXIMUM_MEMORY_LIMIT}
     * @return this instance for chaining
     */
    public @NotNull ScriptConsoleDefinition setMemoryLimit(long memoryLimit) {
        this.memoryLimit = memoryLimit;

        return this;
    }


    /**
     * Creates a namespace that is a global object of the clients' code ({@link ScriptApiDefinition#createNamespace}). Its functions run on the
     * machine's thread while the owner's thread is blocked in the machine call, and may read the owner's state.
     *
     * @param name the name of the global, an identifier of ASCII characters
     * @return the created {@link ScriptNamespace} instance
     * @throws IllegalArgumentException if the name is no identifier or reserved ({@code host}, {@code console}, {@code sc4j}), or the console has a namespace of the name
     */
    public @NotNull ScriptNamespace createNamespace(@NotNull String name) {
        return this.api.createNamespace(name);
    }

    /**
     * Creates a namespace that only the preludes can use, as the property {@code host.<name>} ({@link ScriptApiDefinition#createHostNamespace}).
     *
     * @param name the name of the namespace, an identifier of ASCII characters
     * @return the created {@link ScriptNamespace} instance
     * @throws IllegalArgumentException if the name is no identifier or reserved ({@code host}, {@code console}, {@code sc4j}), or the console has a namespace of the name
     */
    public @NotNull ScriptNamespace createHostNamespace(@NotNull String name) {
        return this.api.createHostNamespace(name);
    }

    /**
     * Defines a function of a namespace that returns a promise. The owner settles it with the {@link ScriptConsolePromise} that the operation
     * receives. An exception of the operation that becomes an error in the script, as {@link ScriptNamespace} describes, rejects the promise with
     * that error; any other exception traps the machine.
     *
     * @param namespace     the namespace
     * @param name          the name of the function, an identifier of ASCII characters
     * @param argumentCount the number of arguments it expects
     * @param operation     the operation that a call starts
     * @return this instance for chaining
     * @throws IllegalArgumentException if the namespace is not of this console, the name is no identifier, the namespace has a member of the name or the argument count is negative
     */
    public @NotNull ScriptConsoleDefinition definePromiseFunction(@NotNull ScriptNamespace namespace, @NotNull String name,
                                                                  int argumentCount, @NotNull ScriptConsoleOperation operation) {
        if (!this.api.hasNamespace(namespace)) {
            throw Exceptions.newIllegalArgumentException("The namespace {0} belongs to another definition.", namespace.getPath());
        }

        namespace.defineFunction(name, argumentCount, this.startFactory.apply(operation));

        this.promiseFunctions.add(namespace.getPath() + '.' + name);

        return this;
    }

    /**
     * Adds code that runs once when the console opens ({@link ScriptApiDefinition#addPrelude(String, String)}). The file counts as host code
     * ({@link ScriptConsole#isHostFile}): the debugger does not pause in it and error stacks do not contain it.
     *
     * @param fileName the file name of the code
     * @param source   the code
     * @return this instance for chaining
     * @throws IllegalArgumentException if the console has a prelude of the file name
     */
    public @NotNull ScriptConsoleDefinition addPrelude(@NotNull String fileName, @NotNull String source) {
        this.api.addPrelude(fileName, source);

        return this;
    }

    /**
     * Adds code of a UTF-8 resource that runs once when the console opens
     * ({@link ScriptApiDefinition#addPrelude(String, Class, String)}).
     *
     * @param fileName     the file name of the code
     * @param owner        the class that finds the resource
     * @param resourceName the name of the resource, as in {@link Class#getResourceAsStream}
     * @return this instance for chaining
     * @throws IllegalArgumentException     if the console has a prelude of the file name
     * @throws IllegalStateException        if the resource is missing
     * @throws java.io.UncheckedIOException if the resource cannot be read
     */
    public @NotNull ScriptConsoleDefinition addPrelude(@NotNull String fileName, @NotNull Class<?> owner, @NotNull String resourceName) {
        this.api.addPrelude(fileName, owner, resourceName);

        return this;
    }

    /**
     * Installs the functions and the preludes on the machine of the console ({@link ScriptApiDefinition#install}).
     *
     * @param machine the machine
     * @throws ScriptException if a prelude fails or the memory runs out
     */
    void install(@NotNull ScriptMachine machine) throws ScriptException {
        this.api.install(machine);
    }
}
