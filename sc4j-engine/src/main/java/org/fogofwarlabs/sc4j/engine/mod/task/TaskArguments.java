package org.fogofwarlabs.sc4j.engine.mod.task;

import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.*;

/**
 * Holds the arguments of a headless task: options with a value ({@code --map Ashen Ford} as two arguments) and flags ({@code --rollback}),
 * each given at most once. An argument the task does not know is refused, so a mistyped option never goes unnoticed.
 */
public final class TaskArguments {
    /**
     * Parses the arguments of a task.
     *
     * @param task         the name of the task, for the messages
     * @param arguments    the arguments
     * @param valueOptions the options that take a value
     * @param flags        the options without a value
     * @return the created {@link TaskArguments} instance
     * @throws ModException if an argument is unknown or given twice, or an option lacks its value
     */
    public static @NotNull TaskArguments parse(@NotNull String task, @NotNull List<@NotNull String> arguments,
                                               @NotNull Set<@NotNull String> valueOptions, @NotNull Set<@NotNull String> flags) throws ModException {
        Map<String, String> values = new HashMap<>();
        Set<String> givenFlags = new HashSet<>();

        for (int index = 0; index < arguments.size(); index++) {
            String argument = arguments.get(index);

            if (values.containsKey(argument) || givenFlags.contains(argument)) {
                throw ModException.create("The task {0} got {1} twice.", task, argument);
            }

            if (flags.contains(argument)) {
                givenFlags.add(argument);
            } else if (valueOptions.contains(argument)) {
                if (index + 1 >= arguments.size()) {
                    throw ModException.create("The option {0} of the task {1} needs a value.", argument, task);
                }

                values.put(argument, arguments.get(++index));
            } else {
                throw ModException.create("The task {0} has no option {1}; its options are {2} and {3}.", task, argument,
                                          new TreeSet<>(valueOptions), new TreeSet<>(flags));
            }
        }

        return new TaskArguments(task, values, givenFlags);
    }


    private final @NotNull String task;
    private final @NotNull Map<@NotNull String, @NotNull String> values;
    private final @NotNull Set<@NotNull String> flags;

    private TaskArguments(@NotNull String task, @NotNull Map<@NotNull String, @NotNull String> values, @NotNull Set<@NotNull String> flags) {
        this.task   = task;
        this.values = values;
        this.flags  = flags;
    }

    /**
     * Finds the value of an option.
     *
     * @param option the option, such as {@code --map}
     * @return the value, or {@code null} if the option is not given
     */
    public @Nullable String find(@NotNull String option) {
        return this.values.get(option);
    }

    /**
     * Checks whether a flag is given.
     *
     * @param flag the flag, such as {@code --rollback}
     * @return {@code true} if the flag is given, {@code false} otherwise
     */
    public boolean has(@NotNull String flag) {
        return this.flags.contains(flag);
    }

    /**
     * Reads the value of an option as a whole number.
     *
     * @param option       the option
     * @param defaultValue the value when the option is not given
     * @return the value
     * @throws ModException if the value is not a whole number
     */
    public long readLong(@NotNull String option, long defaultValue) throws ModException {
        String text = this.values.get(option);

        if (text == null) {
            return defaultValue;
        }

        try {
            return Long.parseLong(text.trim());
        } catch (NumberFormatException exception) {
            throw ModException.create(exception, "The option {0} of the task {1} needs a number, not {2}.", option, this.task, text);
        }
    }

    /**
     * Reads the value of an option as a whole number in a range.
     *
     * @param option       the option
     * @param defaultValue the value when the option is not given
     * @param minimum      the smallest allowed value
     * @param maximum      the largest allowed value
     * @return the value
     * @throws ModException if the value is not a whole number from {@code minimum} to {@code maximum}
     */
    public int readInt(@NotNull String option, int defaultValue, int minimum, int maximum) throws ModException {
        long value = this.readLong(option, defaultValue);

        if (value < minimum || value > maximum) {
            throw ModException.create("The option {0} of the task {1} needs a number from {2} to {3}, not {4}.", option, this.task,
                                      minimum, maximum, value);
        }

        return (int) value;
    }

    /**
     * Finds the value of an option as a path.
     *
     * @param option the option
     * @return the absolute path, or {@code null} if the option is not given
     * @throws ModException if the value is not a valid path
     */
    public @Nullable Path findPath(@NotNull String option) throws ModException {
        String text = this.values.get(option);

        if (text == null) {
            return null;
        }

        try {
            return Path.of(text).toAbsolutePath().normalize();
        } catch (InvalidPathException exception) {
            throw ModException.create(exception, "The option {0} of the task {1} has an invalid path: {2}", option, this.task, text);
        }
    }
}
