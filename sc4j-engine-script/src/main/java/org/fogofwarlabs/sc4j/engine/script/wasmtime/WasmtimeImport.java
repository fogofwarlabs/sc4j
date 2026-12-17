package org.fogofwarlabs.sc4j.engine.script.wasmtime;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Describes a function that a module imports: its module and name and the types of its parameters and results.
 */
@ApiStatus.Internal
public final class WasmtimeImport {
    private final @NotNull String moduleName;
    private final @NotNull String name;

    private final @NotNull List<@NotNull WasmtimeValueType> parameterTypes;
    private final @NotNull List<@NotNull WasmtimeValueType> resultTypes;

    /**
     * Creates a {@link WasmtimeImport} instance.
     *
     * @param moduleName     the module the function is imported from
     * @param name           the name of the function in that module
     * @param parameterTypes the parameter types in order
     * @param resultTypes    the result types in order
     */
    public WasmtimeImport(@NotNull String moduleName, @NotNull String name,
                          @NotNull List<@NotNull WasmtimeValueType> parameterTypes, @NotNull List<@NotNull WasmtimeValueType> resultTypes) {
        this.moduleName = moduleName;
        this.name       = name;

        this.parameterTypes = List.copyOf(parameterTypes);
        this.resultTypes    = List.copyOf(resultTypes);
    }

    /**
     * @return the module the function is imported from
     */
    public @NotNull String getModuleName() {
        return this.moduleName;
    }

    /**
     * @return the name of the function in its module
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the parameter types in order
     */
    public @NotNull List<@NotNull WasmtimeValueType> getParameterTypes() {
        return this.parameterTypes;
    }

    /**
     * @return the result types in order
     */
    public @NotNull List<@NotNull WasmtimeValueType> getResultTypes() {
        return this.resultTypes;
    }


    /**
     * Returns the import as {@code module.name[parameters] -> [results]}.
     *
     * @return the import as text
     */
    @Override
    public @NotNull String toString() {
        return this.moduleName + '.' + this.name + this.parameterTypes + " -> " + this.resultTypes;
    }
}
