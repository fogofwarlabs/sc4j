package org.fogofwarlabs.sc4j.runtime;

import org.fogofwarlabs.sc4j.runtime.session.RuntimeSession;
import org.jetbrains.annotations.NotNull;

/**
 * Starts the SC4J runtime: {@code sc4j-runtime --mod <jar> ...} runs one mod or one of its tools and ends the process with the run's exit
 * status.
 */
public final class RuntimeMain {
    /**
     * Runs the runtime and exits with its exit code.
     *
     * @param arguments the command line; {@code --help} describes it
     */
    public static void main(@NotNull String @NotNull [] arguments) {
        ConsoleOutputUtils.install();
        System.exit(RuntimeSession.runProcess(ProgramArgumentUtils.restore(RuntimeMain.class, arguments)));
    }


    private RuntimeMain() {
    }
}
