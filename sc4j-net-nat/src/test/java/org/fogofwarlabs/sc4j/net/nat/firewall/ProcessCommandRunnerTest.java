package org.fogofwarlabs.sc4j.net.nat.firewall;

import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.base.work.WorkService;
import org.fogofwarlabs.sc4j.base.work.WorkSettings;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * Tests the process command runner with the running Java executable: the exit code and output of a command, and the failure when the scope
 * of its lane is closed.
 */
final class ProcessCommandRunnerTest {
    private static final @NotNull Path JAVA = Path.of(System.getProperty("java.home"), "bin", "java");
    private static final @NotNull List<@NotNull String> COMMAND = List.of(JAVA.toString(), "-version");
    private static final long TIMEOUT_MILLIS = 30_000L;

    private @NotNull WorkService service;

    @BeforeEach
    void createService() {
        this.service = WorkService.create(WorkSettings.createDefault());
    }

    @AfterEach
    void closeService() {
        this.service.close();
    }

    @Test
    void run_should_return_the_exit_code_and_output() throws IOException {
        WorkScope scope = this.service.getRoot().openChild("firewall");
        CommandResult result = new ProcessCommandRunner(scope.getBlocking()).run(COMMAND, TIMEOUT_MILLIS);

        Assertions.assertEquals(0, result.getExitCode());
        Assertions.assertFalse(result.getOutput().isBlank());
    }

    @Test
    void run_should_throw_an_io_exception_when_the_scope_is_closed() {
        WorkScope scope = this.service.getRoot().openChild("firewall");

        scope.close();

        Assertions.assertThrows(IOException.class, () -> new ProcessCommandRunner(scope.getBlocking()).run(COMMAND, TIMEOUT_MILLIS));
    }
}
