package org.fogofwarlabs.sc4j.manifest.settings;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Names the setting types of a settings schema, as the manifest's {@code type} field writes them, with what a value of each type is. The
 * conversion and the checks of a type's values belong to its {@link SettingDefinition} subclass.
 * <p>
 * The types of a manifest ({@link #isManifestType}) are the pre-run settings the launcher shows; the other types are for the schemas a mod
 * builds in code, such as its in-game options: an enumeration, a decimal number, key bindings, lists, pairs of integers and pairs of decimal
 * numbers.
 */
public enum SettingType {
    /**
     * A directory ({@link DirectorySetting}); the JSON value is its path.
     */
    DIRECTORY("directory", "a directory path"),
    /**
     * A file ({@link FileSetting}); the JSON value is its path.
     */
    FILE("file", "a file path"),
    /**
     * One of a list of options ({@link ChoiceSetting}).
     */
    CHOICE("choice", "one of the options"),
    /**
     * {@code true} or {@code false} ({@link BooleanSetting}).
     */
    BOOLEAN("boolean", "true or false"),
    /**
     * A 32-bit integer ({@link IntegerSetting}).
     */
    INTEGER("integer", "an integer"),
    /**
     * A text ({@link StringSetting}).
     */
    STRING("string", "a text"),
    /**
     * One constant of an enumeration ({@link EnumSetting}); declared in code only.
     */
    ENUM("enum", "one of the options", false),
    /**
     * A decimal number ({@link DecimalSetting}); declared in code only.
     */
    DECIMAL("decimal", "a number", false),
    /**
     * The keys bound to a set of actions ({@link KeyBindingSetting}); declared in code only.
     */
    KEY_BINDINGS("keyBindings", "key bindings by action", false),
    /**
     * A list of values of one type ({@link ListSetting}); declared in code only.
     */
    LIST("list", "a list", false),
    /**
     * Two integers joined by a separator, such as a size {@code 640x480} ({@link PairSetting}); declared in code only.
     */
    PAIR("pair", "two integers joined by a separator", false),
    /**
     * Two decimal numbers joined by a separator, such as a position {@code 3850,3800.5} ({@link DecimalPairSetting}); declared in code only.
     */
    DECIMAL_PAIR("decimalPair", "two numbers joined by a separator", false);

    /**
     * Returns the type of a manifest type name.
     *
     * @param name the type name, such as {@code directory}
     * @return the type, or {@code null} for an unknown name
     */
    public static @Nullable SettingType fromName(@NotNull String name) {
        for (SettingType type : values()) {
            if (type.name.equals(name)) {
                return type;
            }
        }

        return null;
    }


    private final @NotNull String name;
    private final @NotNull String expectation;
    private final boolean manifestType;

    /**
     * Creates a {@link SettingType} instance of a type that a manifest may declare.
     *
     * @param name        the manifest name
     * @param expectation what a value of the type is, for messages
     */
    SettingType(@NotNull String name, @NotNull String expectation) {
        this(name, expectation, true);
    }

    /**
     * Creates a {@link SettingType} instance.
     *
     * @param name         the type name
     * @param expectation  what a value of the type is, for messages
     * @param manifestType whether a manifest may declare a setting of the type
     */
    SettingType(@NotNull String name, @NotNull String expectation, boolean manifestType) {
        this.name         = name;
        this.expectation  = expectation;
        this.manifestType = manifestType;
    }

    /**
     * @return the manifest name, such as {@code directory}
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return what a value of the type is, such as {@code a directory path}, for messages
     */
    public @NotNull String getExpectation() {
        return this.expectation;
    }

    /**
     * @return {@code true} if a manifest may declare a setting of the type and the launcher shows it, {@code false} if only code may declare it
     */
    public boolean isManifestType() {
        return this.manifestType;
    }
}
