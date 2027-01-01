package org.fogofwarlabs.sc4j.manifest.settings;

import org.fogofwarlabs.sc4j.base.io.LocalPathUtils;
import org.fogofwarlabs.sc4j.base.permission.OpenToMods;
import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.fogofwarlabs.sc4j.manifest.validation.ProblemCode;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Defines a {@code file} setting: the value is the path of a file as text, whose extension, when {@code extensions} lists any, is one of them
 * (compared without case). It permits nothing: a mod that opens the file still asks for it. With place checks
 * ({@link SettingsSchema#withPlaceChecks}) the file must exist.
 */
public final class FileSetting extends SettingDefinition<String> {
    private static final char EXTENSION_SEPARATOR = '.';

    /**
     * Normalizes a manifest extension: without a leading dot, in lower case.
     *
     * @param extension the extension as written, such as {@code .sc4r} or {@code SC4R}
     * @return the normalized extension, such as {@code sc4r}
     */
    public static @NotNull String normalizeExtension(@NotNull String extension) {
        String name = !extension.isEmpty() && extension.charAt(0) == EXTENSION_SEPARATOR ? extension.substring(1) : extension;

        return name.toLowerCase(Locale.ROOT);
    }


    private final @NotNull List<@NotNull String> extensions;

    private final boolean checkingPlace;

    /**
     * Creates a {@link FileSetting} instance.
     *
     * @param key          the key of the value in the settings value file
     * @param label        the label of the form field
     * @param description  the longer description, or {@code null}
     * @param required     whether a value (or a default) must exist before the mod runs
     * @param defaultValue the file used when none is saved, or {@code null}
     * @param message      the localized message a form shows when a check fails, or {@code null} for the generic one
     * @param extensions   the allowed extensions, with or without the leading dot; empty allows any file
     */
    public FileSetting(@NotNull String key, @NotNull LocalizedText label, @Nullable LocalizedText description,
                       boolean required, @Nullable String defaultValue, @Nullable LocalizedText message,
                       @NotNull List<@NotNull String> extensions) {
        this(key, label, description, required, defaultValue, message, extensions, false);
    }

    /**
     * Creates a {@link FileSetting} instance.
     *
     * @param key           the key of the value in the settings value file
     * @param label         the label of the form field
     * @param description   the longer description, or {@code null}
     * @param required      whether a value (or a default) must exist before the mod runs
     * @param defaultValue  the file used when none is saved, or {@code null}
     * @param message       the localized message a form shows when a check fails, or {@code null} for the generic one
     * @param extensions    the allowed extensions, with or without the leading dot; empty allows any file
     * @param checkingPlace whether the checks look at the file system
     */
    private FileSetting(@NotNull String key, @NotNull LocalizedText label, @Nullable LocalizedText description,
                        boolean required, @Nullable String defaultValue, @Nullable LocalizedText message,
                        @NotNull List<@NotNull String> extensions, boolean checkingPlace) {
        super(SettingKey.of(key, String.class), label, description, required, defaultValue, message);

        List<String> normalized = new ArrayList<>(extensions.size());

        for (String extension : extensions) {
            normalized.add(normalizeExtension(extension));
        }

        this.extensions = List.copyOf(normalized);

        this.checkingPlace = checkingPlace;
    }

    /**
     * @return the type of the setting
     */
    @Override
    public @NotNull SettingType getType() {
        return SettingType.FILE;
    }

    /**
     * @return the allowed extensions without the leading dot, in lower case; empty when any file is allowed
     */
    public @NotNull List<@NotNull String> getExtensions() {
        return this.extensions;
    }

    /**
     * Creates the same setting with another default value; the schema reader converts the manifest's {@code default} with the setting first.
     *
     * @param defaultValue the value used when none is saved, or {@code null}
     * @return the created setting
     */
    @Override
    @NotNull FileSetting withDefaultValue(@Nullable String defaultValue) {
        return new FileSetting(this.getName(), this.getLabel(), this.findDescription(), this.isRequired(), defaultValue, this.findMessage(),
                               this.extensions, this.checkingPlace);
    }

    /**
     * Creates the same setting whose checks also look at the file system.
     *
     * @return the created setting
     */
    @Override
    @NotNull FileSetting withPlaceChecks() {
        return new FileSetting(this.getName(), this.getLabel(), this.findDescription(), this.isRequired(), this.findDefaultValue(), this.findMessage(),
                               this.extensions, true);
    }

    /**
     * Describes what the checks expect: the extensions.
     *
     * @param code     the kind of the problem
     * @param language the display language, such as {@code ko}
     * @return the expectation
     */
    @Override
    @NotNull String describeExpectation(@NotNull ProblemCode code, @NotNull String language) {
        return String.join(LIST_SEPARATOR, this.extensions);
    }

    /**
     * Converts a parsed JSON value to the Java value of this setting's type. A value of the wrong JSON type is not valid.
     *
     * @param json the parsed JSON value
     * @return the text of the path, or {@code null} if the JSON value is not a valid path string
     */
    @Override
    public @Nullable String convert(@NotNull Object json) {
        return convertPath(json);
    }

    /**
     * Converts a value to its JSON value.
     *
     * @param value the value
     * @return the JSON value: the path as a string
     */
    @Override
    public @NotNull Object toJson(@NotNull String value) {
        return value;
    }

    /**
     * Runs the type's declarative checks on a value. Place checks leave out a network share: a look at it connects to its computer.
     *
     * @param file     the value
     * @param problems receives a problem for each failed check, with this setting's {@link #findMessage() message}
     */
    @OpenToMods("Looks at the disk only with SettingsSchema.withPlaceChecks, which is closed.")
    @Override
    public void check(@NotNull String file, @NotNull ValidationResult.Builder problems) {
        if (convertPath(file) == null) {
            problems.addCheckFailure(ProblemCode.VALUE_FILE, this.getName(), this.findMessage(), "Not a path: {0}", file);

            return;
        }

        Path place = Path.of(file);

        if (this.checkingPlace && !LocalPathUtils.isNetworkShare(place) && !Files.isRegularFile(place)) {
            problems.addCheckFailure(ProblemCode.VALUE_FILE, this.getName(), this.findMessage(), "Not a file: {0}", file);

            return;
        }

        Path fileName = place.getFileName();
        String name = fileName == null ? "" : fileName.toString();
        int separator = name.lastIndexOf(EXTENSION_SEPARATOR);
        String extension = separator < 0 ? "" : name.substring(separator + 1).toLowerCase(Locale.ROOT);

        if (!this.extensions.isEmpty() && !this.extensions.contains(extension)) {
            problems.addCheckFailure(ProblemCode.VALUE_EXTENSION, this.getName(), this.findMessage(),
                                     "The file {0} does not have one of the extensions {1}.", file, this.extensions);
        }
    }
}
