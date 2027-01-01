package org.fogofwarlabs.sc4j.engine.mod;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.function.Function;

/**
 * Holds the options of a program, for example a task or a tool, parsed from its arguments ({@link ProgramArguments#parseOptions}): options with a
 * value ({@code --map Crossing} as two arguments) and flags ({@code --rollback}), each given at most once. An argument the program does not know is
 * refused.
 */
public final class ProgramOptions {
    /**
     * Parses the arguments of a program.
     *
     * @param name         the name of the program, for the messages
     * @param arguments    the arguments
     * @param valueOptions the options that take a value
     * @param flags        the options without a value
     * @return the created {@link ProgramOptions} instance
     * @throws ModException if an argument is unknown or given twice, or an option lacks its value
     */
    static @NotNull ProgramOptions parse(@NotNull String name, @NotNull ProgramArguments arguments,
                                         @NotNull Set<@NotNull String> valueOptions, @NotNull Set<@NotNull String> flags) throws ModException {
        List<String> texts = arguments.getTexts();
        Map<String, String> values = new HashMap<>();
        Set<String> givenFlags = new HashSet<>();

        for (int index = 0; index < texts.size(); index++) {
            String argument = texts.get(index);

            if (values.containsKey(argument) || givenFlags.contains(argument)) {
                throw ModException.create("{0} got {1} twice.", name, argument);
            }

            if (flags.contains(argument)) {
                givenFlags.add(argument);
            } else if (valueOptions.contains(argument)) {
                if (index + 1 >= texts.size()) {
                    throw ModException.create("The option {0} of {1} needs a value.", argument, name);
                }

                values.put(argument, texts.get(++index));
            } else {
                throw ModException.create("{0} has no option {1}; its options are {2} and {3}.", name, argument,
                                          new TreeSet<>(valueOptions), new TreeSet<>(flags));
            }
        }

        return new ProgramOptions(name, arguments, values, givenFlags);
    }


    private final @NotNull String name;
    private final @NotNull ProgramArguments arguments;
    private final @NotNull Map<@NotNull String, @NotNull String> values;
    private final @NotNull Set<@NotNull String> flags;

    private ProgramOptions(@NotNull String name, @NotNull ProgramArguments arguments,
                           @NotNull Map<@NotNull String, @NotNull String> values, @NotNull Set<@NotNull String> flags) {
        this.name      = name;
        this.arguments = arguments;
        this.values    = values;
        this.flags     = flags;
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
            throw ModException.create(exception, "The option {0} of {1} needs a number, not {2}.", option, this.name, text);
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
            throw ModException.create("The option {0} of {1} needs a number from {2} to {3}, not {4}.", option, this.name,
                                      minimum, maximum, value);
        }

        return (int) value;
    }

    /**
     * Finds the file an option names, to read it.
     *
     * @param option the option
     * @return the file, or {@code null} if the option is not given
     * @throws ModException if the value is no path
     */
    public @Nullable LocalFile findFile(@NotNull String option) throws ModException {
        return this.findPlace(option, this.arguments::getFile);
    }

    /**
     * Finds the file an option names, to write it.
     *
     * @param option the option
     * @return the file, or {@code null} if the option is not given
     * @throws ModException if the value is no path
     */
    public @Nullable LocalFile findSaveFile(@NotNull String option) throws ModException {
        return this.findPlace(option, this.arguments::getSaveFile);
    }

    /**
     * Finds the folder an option names, to read it with everything in it.
     *
     * @param option the option
     * @return the folder, or {@code null} if the option is not given
     * @throws ModException if the value is no path
     */
    public @Nullable LocalFolder findFolder(@NotNull String option) throws ModException {
        return this.findPlace(option, this.arguments::getFolder);
    }

    /**
     * Finds the folder an option names, to write in it.
     *
     * @param option the option
     * @return the folder, or {@code null} if the option is not given
     * @throws ModException if the value is no path
     */
    public @Nullable LocalFolder findSaveFolder(@NotNull String option) throws ModException {
        return this.findPlace(option, this.arguments::getSaveFolder);
    }

    private <T> @Nullable T findPlace(@NotNull String option, @NotNull Function<@NotNull String, @NotNull T> factory) throws ModException {
        String text = this.values.get(option);

        if (text == null) {
            return null;
        }

        try {
            return factory.apply(text);
        } catch (IllegalArgumentException exception) {
            throw ModException.create(exception, "The option {0} of {1} has an invalid path: {2}", option, this.name, text);
        }
    }
}
