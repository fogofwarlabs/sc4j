package org.fogofwarlabs.sc4j.net.nat.firewall;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.work.WorkLane;
import org.jetbrains.annotations.NotNull;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

/**
 * Runs commands as child processes: the output and standard error are read together as a task of the runner's lane, and a command that
 * runs longer than its timeout is ended.
 */
final class ProcessCommandRunner implements CommandRunner {
    private static final @NotNull String OUTPUT_LABEL = "process-output";

    private final @NotNull WorkLane lane;

    /**
     * Creates a {@link ProcessCommandRunner} instance.
     *
     * @param lane the lane that reads the output of the commands, such as a blocking lane
     */
    ProcessCommandRunner(@NotNull WorkLane lane) {
        this.lane = lane;
    }

    /**
     * Runs a command and waits for it to end.
     *
     * @param command       the program and its arguments
     * @param timeoutMillis the longest time the command may run, in milliseconds
     * @return the command's exit code and output
     * @throws IOException if the command cannot be started, runs longer than the timeout, or the lane's scope closes before the output is read
     */
    @Override
    public @NotNull CommandResult run(@NotNull List<@NotNull String> command, long timeoutMillis) throws IOException {
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        CompletableFuture<Void> reader;

        try {
            reader = this.lane.submit(OUTPUT_LABEL, () -> {
                try (InputStream input = process.getInputStream()) {
                    input.transferTo(output);
                } catch (IOException exception) {
                    // Keeps the output read before the failure.
                }

                return null;
            });
        } catch (IllegalStateException exception) {
            process.destroyForcibly();

            throw Exceptions.newIOException(exception, "The output of the command {0} cannot be read.", command.getFirst());
        }

        try {
            process.getOutputStream().close();

            if (!process.waitFor(timeoutMillis, TimeUnit.MILLISECONDS)) {
                process.destroyForcibly();

                throw Exceptions.newIOException("The command {0} ran longer than {1} ms.", command.getFirst(), timeoutMillis);
            }

            reader.get();
        } catch (ExecutionException exception) {
            throw Exceptions.newIOException(exception.getCause(), "The output of the command {0} cannot be read.", command.getFirst());
        } catch (CancellationException exception) {
            process.destroyForcibly();

            throw Exceptions.newIOException(exception, "The output of the command {0} cannot be read.", command.getFirst());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();

            throw Exceptions.newIOException(exception, "The command {0} was interrupted.", command.getFirst());
        }

        return new CommandResult(process.exitValue(), output.toString(Charset.defaultCharset()));
    }
}
