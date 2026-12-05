package org.fogofwarlabs.sc4j.manifest.settings.value;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.manifest.settings.*;
import org.fogofwarlabs.sc4j.manifest.validation.ProblemCode;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.jetbrains.annotations.NotNull;

import java.util.*;

/**
 * Reads and writes the values of a settings schema as command line arguments, for example the launch options a mod's client declares: each
 * setting is the option {@code --<key>} followed by its value as text. A {@code boolean} setting is a flag: {@code --<key>} alone is
 * {@code true}, an explicit {@code true} or {@code false} after it is read as its value. A list setting is given once per element. Integers and
 * decimal numbers are read as numbers; every other type as its text, a pair of integers or of decimal numbers as its setting's text form
 * ({@code --window 640x480}, {@link org.fogofwarlabs.sc4j.manifest.settings.PairSetting}; {@code --camera 3850,3800.5},
 * {@link org.fogofwarlabs.sc4j.manifest.settings.DecimalPairSetting}). Key bindings have no command line form.
 * <p>
 * An option may also have aliases, short or alternative names that stand for it, such as {@code -h} for {@code --help}: arguments that start with
 * {@code -}, given to {@link #parse(SettingsSchema, Map, List)} with the setting key of the option they stand for ({@link #checkAliases}). Every
 * argument is an option or an alias, followed by its value; there are no positional arguments. Written arguments ({@link #toArguments}) use the
 * options' own names.
 */
public final class SettingArgumentsUtils {
    private static final @NotNull String OPTION_PREFIX = "--";
    private static final @NotNull String ALIAS_PREFIX = "-";
    private static final @NotNull String TRUE_TEXT = "true";
    private static final @NotNull String FALSE_TEXT = "false";
    private static final @NotNull Set<@NotNull String> BOOLEAN_TEXTS = Set.of(TRUE_TEXT, FALSE_TEXT);
    private static final @NotNull String ARGUMENTS_SUBJECT = "arguments";

    /**
     * Parses command line arguments into the values of a schema, in the form of a settings value file; {@link SettingValues#resolve} then checks
     * and types them. The options have no aliases.
     * <p>
     * The arguments are invalid when an argument is no option of the schema, an option without a flag has no value, an option that is no list
     * repeats, or an option has no command line form.
     *
     * @param schema    the schema of the options
     * @param arguments the arguments, each option followed by its value
     * @return the parsed values by setting key, in the order the arguments give them
     * @throws SettingValuesException if the arguments are invalid
     */
    public static @NotNull Map<@NotNull String, @NotNull Object> parse(@NotNull SettingsSchema schema, @NotNull List<@NotNull String> arguments) throws SettingValuesException {
        return parse(schema, Map.of(), arguments);
    }

    /**
     * Parses command line arguments into the values of a schema, in the form of a settings value file, where an alias stands for its option;
     * {@link SettingValues#resolve} then checks and types them.
     * <p>
     * The arguments are invalid when an argument is no option or alias of the schema, an option without a flag has no value, an option that is
     * no list repeats, or an option has no command line form.
     *
     * @param schema    the schema of the options
     * @param aliases   the setting keys of the options by alias, such as {@code help} by {@code -h}
     * @param arguments the arguments, each option or alias followed by its value
     * @return the parsed values by setting key, in the order the arguments give them
     * @throws IllegalArgumentException if an alias is invalid ({@link #checkAliases})
     * @throws SettingValuesException   if the arguments are invalid
     */
    public static @NotNull Map<@NotNull String, @NotNull Object> parse(@NotNull SettingsSchema schema,
                                                                       @NotNull Map<@NotNull String, @NotNull String> aliases,
                                                                       @NotNull List<@NotNull String> arguments) throws SettingValuesException {
        ValidationResult.Builder problems = new ValidationResult.Builder();
        Map<String, Object> values = new LinkedHashMap<>();
        int index = 0;

        checkAliases(schema, aliases);

        while (index < arguments.size()) {
            String argument = arguments.get(index);
            String aliasedKey = aliases.get(argument);
            String key = aliasedKey == null && argument.startsWith(OPTION_PREFIX) ? argument.substring(OPTION_PREFIX.length()) : aliasedKey;
            SettingDefinition<?> definition = key == null ? null : schema.findDefinition(key);
            String next = index + 1 < arguments.size() ? arguments.get(index + 1) : null;

            index++;

            if (definition == null) {
                problems.add(ProblemCode.VALUES_SYNTAX, ARGUMENTS_SUBJECT, "{0} is not one of the options {1}.",
                             argument, schema.getDefinitions().stream().map(SettingDefinition::getName).toList());

                continue;
            }

            String name = definition.getName();
            SettingType type = definition.getType();

            if (type == SettingType.KEY_BINDINGS) {
                problems.add(ProblemCode.VALUES_SYNTAX, name, "The option {0} has no command line form.", argument);

                continue;
            }

            if (type == SettingType.BOOLEAN && next != null && BOOLEAN_TEXTS.contains(next)) {
                index++;
                addValue(values, definition, Boolean.valueOf(next), problems);

                continue;
            }

            if (type == SettingType.BOOLEAN) {
                addValue(values, definition, Boolean.TRUE, problems);

                continue;
            }

            if (next == null) {
                problems.add(ProblemCode.VALUES_SYNTAX, name, "The option {0} needs a value.", argument);

                continue;
            }

            index++;
            addValue(values, definition, toJson(definition, next), problems);
        }

        if (!problems.isValid()) {
            throw new SettingValuesException(problems.build());
        }

        return values;
    }

    /**
     * Writes values of a schema as command line arguments that {@link #parse} reads back, in schema order.
     *
     * @param schema      the schema of the options
     * @param savedValues the values by setting key in the form of a settings value file ({@link SettingValues#toSavedValues()})
     * @return the arguments
     * @throws IllegalArgumentException if a value belongs to a setting without command line form
     */
    public static @NotNull List<@NotNull String> toArguments(@NotNull SettingsSchema schema, @NotNull Map<@NotNull String, ?> savedValues) {
        List<String> arguments = new ArrayList<>();

        for (SettingDefinition<?> definition : schema.getDefinitions()) {
            String option = OPTION_PREFIX + definition.getName();
            Object value = savedValues.get(definition.getName());

            if (value == null) {
                continue;
            }

            switch (definition.getType()) {
                case KEY_BINDINGS -> throw Exceptions.newIllegalArgumentException("The option {0} has no command line form.", option);
                case BOOLEAN -> {
                    arguments.add(option);

                    if (Boolean.FALSE.equals(value)) {
                        arguments.add(FALSE_TEXT);
                    }
                }
                case LIST -> {
                    for (Object element : (List<?>) value) {
                        arguments.add(option);
                        arguments.add(String.valueOf(element));
                    }
                }
                default -> {
                    arguments.add(option);
                    arguments.add(String.valueOf(value));
                }
            }
        }

        return arguments;
    }

    /**
     * Checks the aliases of a schema's options: each alias starts with {@code -}, is longer than that, is neither {@code --} nor the option
     * {@code --<key>} of a setting of the schema, and stands for the key of a setting of the schema that has a command line form.
     *
     * @param schema  the schema of the options
     * @param aliases the setting keys of the options by alias
     * @throws IllegalArgumentException if an alias does not start with {@code -}, is an option or stands for no option with a command line form
     */
    public static void checkAliases(@NotNull SettingsSchema schema, @NotNull Map<@NotNull String, @NotNull String> aliases) {
        for (Map.Entry<String, String> entry : aliases.entrySet()) {
            String alias = entry.getKey();
            SettingDefinition<?> definition = schema.findDefinition(entry.getValue());
            boolean option = alias.startsWith(OPTION_PREFIX) && schema.findDefinition(alias.substring(OPTION_PREFIX.length())) != null;

            if (!alias.startsWith(ALIAS_PREFIX) || alias.length() == ALIAS_PREFIX.length() || alias.equals(OPTION_PREFIX) || option) {
                throw Exceptions.newIllegalArgumentException("The alias {0} does not start with - or is an option itself.", alias);
            }

            if (definition == null || definition.getType() == SettingType.KEY_BINDINGS) {
                throw Exceptions.newIllegalArgumentException("The alias {0} stands for no option with a command line form: {1}",
                                                             alias, entry.getValue());
            }
        }
    }

    /**
     * Adds a parsed value: an element to a list setting's values, else the setting's value, which may not repeat.
     */
    private static void addValue(@NotNull Map<@NotNull String, @NotNull Object> values, @NotNull SettingDefinition<?> definition,
                                 @NotNull Object value, @NotNull ValidationResult.Builder problems) {
        String name = definition.getName();

        if (definition.getType() == SettingType.LIST) {
            List<Object> elements = new ArrayList<>();
            Object previous = values.get(name);

            if (previous instanceof List<?> previousElements) {
                elements.addAll(previousElements);
            }

            elements.add(value);
            values.put(name, elements);

            return;
        }

        if (values.putIfAbsent(name, value) != null) {
            problems.add(ProblemCode.VALUES_SYNTAX, name, "The option --{0} is given twice.", name);
        }
    }

    /**
     * Converts the text of an option's value to the form of a settings value file: a number for an integer setting, and for a decimal setting
     * a number of its text form ({@link DecimalSetting#parse}), else the text itself, which the setting's check then refuses; the text for the
     * other settings. A list setting converts with its element's type.
     */
    private static @NotNull Object toJson(@NotNull SettingDefinition<?> definition, @NotNull String text) {
        SettingDefinition<?> valueDefinition = definition instanceof ListSetting<?> list ? list.getElement() : definition;

        if (valueDefinition instanceof DecimalSetting decimal) {
            Double number = decimal.parse(text);

            return number != null ? number : text;
        }

        try {
            return switch (valueDefinition.getType()) {
                case INTEGER -> Long.parseLong(text);
                case BOOLEAN -> BOOLEAN_TEXTS.contains(text) ? Boolean.valueOf(text) : text;
                default -> text;
            };
        } catch (NumberFormatException exception) {
            return text;
        }
    }

    private SettingArgumentsUtils() {
    }
}
