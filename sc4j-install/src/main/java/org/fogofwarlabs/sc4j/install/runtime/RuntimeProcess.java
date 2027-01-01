package org.fogofwarlabs.sc4j.install.runtime;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.system.OperatingSystemUtils;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.jetbrains.annotations.NotNull;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

/**
 * Runs a runtime as a separate process with a {@link RuntimeCommand}: its environment variables added to the starter's, in its working folder.
 * {@link #start} streams its standard output and standard error, merged in output order, to a {@link RuntimeListener} from a task of the
 * blocking lane of a work scope of its own, opened in a parent scope and closed when the runtime has ended; {@link #startInheritingOutput}
 * shares the standard streams of the starter instead.
 * <p>
 * The output task reads what the runtime has written and checks again every {@value #OUTPUT_POLL_MILLIS} ms, so that the close of the scope
 * ends it at once; the runtime keeps running then and the listener receives nothing more. The runtime writes its output in UTF-8 on
 * Windows and in the platform's native encoding elsewhere. The JVM's temporary folder of the command is created before the process starts.
 */
public final class RuntimeProcess {
    private static final @NotNull String WORK_SCOPE_NAME = "runtime";
    private static final @NotNull String OUTPUT_TASK_LABEL = "runtime-output";
    private static final @NotNull String NATIVE_ENCODING_PROPERTY = "native.encoding";
    private static final long OUTPUT_POLL_MILLIS = 50L;
    private static final @NotNull Duration OUTPUT_POLL = Duration.ofMillis(OUTPUT_POLL_MILLIS);
    private static final int END_OF_STREAM = -1;
    private static final char LINE_FEED = '\n';
    private static final char CARRIAGE_RETURN = '\r';

    /**
     * Starts a runtime whose output goes to a listener.
     *
     * @param command  the command
     * @param parent   the scope the work scope of the runtime's output opens in; closing it stops reading the output of a running runtime
     * @param listener the listener that receives the output lines and the exit status on the output task
     * @return the created {@link RuntimeProcess} instance
     * @throws IOException           if the JVM's temporary folder cannot be created or the process cannot be started
     * @throws IllegalStateException if the parent scope is closed
     */
    public static @NotNull RuntimeProcess start(@NotNull RuntimeCommand command, @NotNull WorkScope parent, @NotNull RuntimeListener listener) throws IOException {
        ProcessBuilder builder = createBuilder(command);

        builder.redirectErrorStream(true);

        WorkScope work = parent.openChild(WORK_SCOPE_NAME);
        Process process;

        try {
            process = builder.start();
            process.getOutputStream().close();
        } catch (IOException | RuntimeException exception) {
            work.close();

            throw exception;
        }

        RuntimeProcess runtime = new RuntimeProcess(process);

        try {
            work.getBlocking().execute(OUTPUT_TASK_LABEL, () -> runtime.forwardOutput(listener, work));
        } catch (IllegalStateException exception) {
            runtime.stop();
            work.close();

            throw exception;
        }

        return runtime;
    }

    /**
     * Starts a runtime that shares the standard input, output and error of the starter.
     *
     * @param command the command
     * @return the created {@link RuntimeProcess} instance
     * @throws IOException if the JVM's temporary folder cannot be created or the process cannot be started
     */
    public static @NotNull RuntimeProcess startInheritingOutput(@NotNull RuntimeCommand command) throws IOException {
        return new RuntimeProcess(createBuilder(command).inheritIO().start());
    }

    private static @NotNull ProcessBuilder createBuilder(@NotNull RuntimeCommand command) throws IOException {
        ProcessBuilder builder = new ProcessBuilder(command.toArguments());
        Path temporaryDirectory = command.findTemporaryDirectory();
        Path workingDirectory = command.findWorkingDirectory();

        if (temporaryDirectory != null) {
            Files.createDirectories(temporaryDirectory);
        }

        if (workingDirectory != null) {
            builder.directory(workingDirectory.toFile());
        }

        builder.environment().putAll(command.getEnvironment());

        return builder;
    }

    private static @NotNull Charset getOutputCharset() {
        if (OperatingSystemUtils.isCurrentSystemWindows()) {
            return StandardCharsets.UTF_8;
        }

        String name = System.getProperty(NATIVE_ENCODING_PROPERTY);

        return name == null ? Charset.defaultCharset() : Charset.forName(name, Charset.defaultCharset());
    }


    private final @NotNull Process process;

    /**
     * Creates a {@link RuntimeProcess} instance.
     *
     * @param process the started process
     */
    private RuntimeProcess(@NotNull Process process) {
        this.process = process;
    }

    /**
     * @return the process id of the runtime
     */
    public long getPid() {
        return this.process.pid();
    }


    /**
     * Waits for the runtime to end.
     *
     * @return the process exit status
     * @throws InterruptedException if the wait is interrupted; the runtime keeps running
     */
    public int waitFor() throws InterruptedException {
        return this.process.waitFor();
    }

    /**
     * Waits at most a time for the runtime to end.
     *
     * @param timeout the longest wait
     * @return {@code true} if the runtime has ended, {@code false} otherwise
     * @throws InterruptedException if the wait is interrupted; the runtime keeps running
     */
    public boolean waitFor(@NotNull Duration timeout) throws InterruptedException {
        return this.process.waitFor(timeout);
    }

    /**
     * Asks the runtime to end: the processes it started, then the runtime itself. A listener receives the remaining output and the exit status.
     */
    public void stop() {
        this.process.descendants().forEach(ProcessHandle::destroy);
        this.process.destroy();
    }

    /**
     * Passes the runtime's output lines and its exit status to the listener, then closes the output's work scope. Returns without the exit
     * status when the scope closes while the runtime runs.
     *
     * @param listener the listener
     * @param work     the work scope of the output
     */
    private void forwardOutput(@NotNull RuntimeListener listener, @NotNull WorkScope work) {
        BufferedReader reader = new BufferedReader(new InputStreamReader(this.process.getInputStream(), getOutputCharset()));

        try {
            try {
                this.readOutput(reader, listener);
            } catch (IOException exception) {
                listener.onOutput(String.valueOf(exception.getMessage()));
            }

            listener.onExit(this.process.waitFor());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        } finally {
            IgnoreException.execute(
                    reader::close
            );

            work.close();
        }
    }

    /**
     * Reads the output until the runtime has ended and every line it wrote is passed on. Reads only what the runtime has written, so the wait
     * between checks is the only wait.
     *
     * @param reader   the reader of the runtime's output
     * @param listener the listener that receives the lines
     * @throws IOException          if the output cannot be read
     * @throws InterruptedException if the output's work scope closes
     */
    private void readOutput(@NotNull BufferedReader reader, @NotNull RuntimeListener listener) throws IOException, InterruptedException {
        StringBuilder line = new StringBuilder();
        boolean lineOpen = false;
        boolean carriageReturn = false;

        while (true) {
            boolean alive = this.process.isAlive();

            while (reader.ready()) {
                int character = reader.read();

                if (character == END_OF_STREAM) {
                    break;
                }

                if (character == LINE_FEED && carriageReturn) {
                    carriageReturn = false;

                    continue;
                }

                carriageReturn = character == CARRIAGE_RETURN;

                if (character == LINE_FEED || character == CARRIAGE_RETURN) {
                    listener.onOutput(line.toString());
                    line.setLength(0);
                    lineOpen = false;
                } else {
                    line.append((char) character);
                    lineOpen = true;
                }
            }

            if (!alive) {
                break;
            }

            Thread.sleep(OUTPUT_POLL);
        }

        if (lineOpen) {
            listener.onOutput(line.toString());
        }
    }
}
