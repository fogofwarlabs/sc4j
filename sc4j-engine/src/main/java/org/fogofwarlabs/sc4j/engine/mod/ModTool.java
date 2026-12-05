package org.fogofwarlabs.sc4j.engine.mod;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Runs a command line tool of a mod, such as a data check or an export, inside the mod's run: the mod registers it under an id of the
 * manifest's {@code tools} ({@link ModRegistration#registerTool}), and the mod host runs it instead of a client or headless runner
 * ({@code sc4j-runtime --tool <id>}, or the launcher command {@code tool <mod id> <tool id>}).
 */
@FunctionalInterface
public interface ModTool {
    /**
     * Runs the tool to its end.
     *
     * @param run       the mod's run: context, game definition, resources, formats and services
     * @param arguments the tool's arguments
     * @return the tool's exit status, {@code 0} for success
     * @throws ModException if the tool refuses its arguments or fails
     */
    int run(@NotNull ModRun run, @NotNull List<@NotNull String> arguments) throws ModException;
}
