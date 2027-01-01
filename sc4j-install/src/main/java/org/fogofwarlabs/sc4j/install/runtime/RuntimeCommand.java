package org.fogofwarlabs.sc4j.install.runtime;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Holds the command that starts a runtime process: the program that starts its JVM ({@link RuntimeProgram}), the JVM options, the runtime's
 * arguments (its options and the mod arguments after {@code --}), the environment variables the process gets in addition to the starter's and
 * the working folder. Instances are immutable.
 * <p>
 * The runtime's option names are the starter's business; a command holds its arguments as they are written.
 */
public final class RuntimeCommand {
    private static final @NotNull String TEMPORARY_DIRECTORY_OPTION = "-Djava.io.tmpdir=";
    private static final @NotNull String QUOTE = "\"";
    private static final @NotNull String ARGUMENT_SEPARATOR = " ";

    /**
     * Builds {@link RuntimeCommand} instances.
     */
    public static final class Builder {
        private final @NotNull RuntimeProgram program;

        private final @NotNull List<@NotNull String> jvmOptions;
        private final @NotNull List<@NotNull String> arguments;

        private final @NotNull Map<@NotNull String, @NotNull String> environment;
        private @Nullable Path workingDirectory;

        /**
         * Creates a {@link Builder} instance of a command of a program without JVM options, arguments, environment variables or working folder.
         *
         * @param program the program that starts the JVM
         */
        public Builder(@NotNull RuntimeProgram program) {
            this.program = program;

            this.jvmOptions = new ArrayList<>();
            this.arguments  = new ArrayList<>();

            this.environment      = new LinkedHashMap<>();
            this.workingDirectory = null;
        }

        /**
         * Adds a JVM option, such as {@code -Dname=value}.
         *
         * @param option the option
         * @return this instance for chaining
         */
        public @NotNull Builder addJvmOption(@NotNull String option) {
            this.jvmOptions.add(option);

            return this;
        }

        /**
         * Adds the runtime's arguments, such as the output of {@code RuntimeArguments.toArguments()}.
         *
         * @param arguments the arguments, in order
         * @return this instance for chaining
         */
        public @NotNull Builder addArguments(@NotNull List<@NotNull String> arguments) {
            this.arguments.addAll(arguments);

            return this;
        }

        /**
         * Sets an environment variable the process gets in addition to the starter's environment.
         *
         * @param name  the variable's name
         * @param value the variable's value
         * @return this instance for chaining
         */
        public @NotNull Builder putEnvironment(@NotNull String name, @NotNull String value) {
            this.environment.put(name, value);

            return this;
        }

        /**
         * Sets the working folder of the process.
         *
         * @param workingDirectory the folder, or {@code null} for the starter's current folder
         * @return this instance for chaining
         */
        public @NotNull Builder setWorkingDirectory(@Nullable Path workingDirectory) {
            this.workingDirectory = workingDirectory;

            return this;
        }

        /**
         * Builds a {@link RuntimeCommand} instance with the set values.
         *
         * @return the built {@link RuntimeCommand} instance
         */
        public @NotNull RuntimeCommand build() {
            return new RuntimeCommand(this.program, this.jvmOptions, this.arguments, this.environment, this.workingDirectory);
        }
    }


    private final @NotNull RuntimeProgram program;

    private final @NotNull List<@NotNull String> jvmOptions;
    private final @NotNull List<@NotNull String> arguments;

    private final @NotNull Map<@NotNull String, @NotNull String> environment;
    private final @Nullable Path workingDirectory;

    private RuntimeCommand(@NotNull RuntimeProgram program, @NotNull List<@NotNull String> jvmOptions, @NotNull List<@NotNull String> arguments,
                           @NotNull Map<@NotNull String, @NotNull String> environment, @Nullable Path workingDirectory) {
        this.program = program;

        this.jvmOptions = List.copyOf(jvmOptions);
        this.arguments  = List.copyOf(arguments);

        this.environment      = Map.copyOf(environment);
        this.workingDirectory = workingDirectory;
    }

    /**
     * @return the program that starts the JVM
     */
    public @NotNull RuntimeProgram getProgram() {
        return this.program;
    }

    /**
     * @return the JVM options of the command
     */
    public @NotNull List<@NotNull String> getJvmOptions() {
        return this.jvmOptions;
    }

    /**
     * @return the runtime's arguments, after the main class
     */
    public @NotNull List<@NotNull String> getArguments() {
        return this.arguments;
    }

    /**
     * @return the variables the process gets in addition to the starter's environment, which {@link #describe()} leaves out
     */
    public @NotNull Map<@NotNull String, @NotNull String> getEnvironment() {
        return this.environment;
    }

    /**
     * @return the working folder of the process, or {@code null} for the starter's current folder
     */
    public @Nullable Path findWorkingDirectory() {
        return this.workingDirectory;
    }


    /**
     * Creates the full command line: the program's arguments with the JVM options ({@link RuntimeProgram#createArguments}), then the
     * runtime's arguments.
     *
     * @return the Java program followed by its arguments, one path per argument
     */
    public @NotNull List<@NotNull String> toArguments() {
        List<String> commandLine = new ArrayList<>(this.program.createArguments(this.jvmOptions));

        commandLine.addAll(this.arguments);

        return commandLine;
    }

    /**
     * Finds the JVM's temporary folder that the command line names.
     *
     * @return the folder of the first {@code -Djava.io.tmpdir=} option, or {@code null} if there is none
     */
    public @Nullable Path findTemporaryDirectory() {
        for (String argument : this.program.createArguments(this.jvmOptions)) {
            if (argument.startsWith(TEMPORARY_DIRECTORY_OPTION)) {
                return Path.of(argument.substring(TEMPORARY_DIRECTORY_OPTION.length()));
            }
        }

        return null;
    }

    /**
     * Describes the command line on one line for the user, with arguments that are empty or hold spaces in double quotes.
     *
     * @return the command line text
     */
    public @NotNull String describe() {
        List<String> commandLine = this.toArguments();
        List<String> parts = new ArrayList<>(commandLine.size());

        for (String argument : commandLine) {
            parts.add(argument.isEmpty() || argument.contains(ARGUMENT_SEPARATOR) ? QUOTE + argument + QUOTE : argument);
        }

        return String.join(ARGUMENT_SEPARATOR, parts);
    }
}
