package org.fogofwarlabs.sc4j.manifest.settings;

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
 * Defines a {@code file} setting: the value must name an existing regular file whose extension, when
 * {@code extensions} lists any, is one of them (compared without case).
 */
public final class FileSetting extends SettingDefinition<Path> {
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
                       boolean required, @Nullable Path defaultValue, @Nullable LocalizedText message,
                       @NotNull List<@NotNull String> extensions) {
        super(SettingKey.of(key, Path.class), label, description, required, defaultValue, message);

        List<String> normalized = new ArrayList<>(extensions.size());

        for (String extension : extensions) {
            normalized.add(normalizeExtension(extension));
        }

        this.extensions = List.copyOf(normalized);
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
    @NotNull FileSetting withDefaultValue(@Nullable Path defaultValue) {
        return new FileSetting(this.getName(), this.getLabel(), this.getDescription(), this.isRequired(), defaultValue, this.getMessage(),
                               this.extensions);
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
     * @return the path, or {@code null} if the JSON value is not a valid path string
     */
    @Override
    public @Nullable Path convert(@NotNull Object json) {
        return convertPath(json);
    }

    /**
     * Converts a value to its JSON value.
     *
     * @param value the value
     * @return the JSON value: the path as a string
     */
    @Override
    public @NotNull Object toJson(@NotNull Path value) {
        return value.toString();
    }

    /**
     * Runs the type's declarative checks on a value.
     *
     * @param file     the value
     * @param problems receives a problem for each failed check, with this setting's {@link #getMessage() message}
     */
    @Override
    public void check(@NotNull Path file, @NotNull ValidationResult.Builder problems) {
        if (!Files.isRegularFile(file)) {
            problems.addCheckFailure(ProblemCode.VALUE_FILE, this.getName(), this.getMessage(), "Not a file: {0}", file);

            return;
        }

        Path fileName = file.getFileName();
        String name = fileName == null ? "" : fileName.toString();
        int separator = name.lastIndexOf(EXTENSION_SEPARATOR);
        String extension = separator < 0 ? "" : name.substring(separator + 1).toLowerCase(Locale.ROOT);

        if (!this.extensions.isEmpty() && !this.extensions.contains(extension)) {
            problems.addCheckFailure(ProblemCode.VALUE_EXTENSION, this.getName(), this.getMessage(),
                                     "The file {0} does not have one of the extensions {1}.", file, this.extensions);
        }
    }
}
