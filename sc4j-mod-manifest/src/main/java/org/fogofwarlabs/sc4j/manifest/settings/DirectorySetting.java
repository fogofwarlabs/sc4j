package org.fogofwarlabs.sc4j.manifest.settings;

import org.fogofwarlabs.sc4j.base.io.LocalPathUtils;
import org.fogofwarlabs.sc4j.base.permission.OpenToMods;
import org.fogofwarlabs.sc4j.install.records.InstallationRecords;
import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.fogofwarlabs.sc4j.manifest.validation.ProblemCode;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Defines a {@code directory} setting: the value is the path of a directory as text. It permits nothing: a mod that opens the directory still
 * asks for it. With place checks ({@link SettingsSchema#withPlaceChecks}) the directory must exist, hold every relative path of
 * {@code check.contains} and, if {@code check.containsAny} lists paths, at least one of them.
 * <p>
 * A directory setting may declare where a directory of its kind is recorded on the computer ({@code detect}): the names of uninstall entries
 * ({@code uninstallEntries}) and folder names below the program folders ({@code programFolders}); an empty value is filled with the first
 * recorded directory that passes the checks ({@link #detect}). With {@code shared} the value is stored once under that name for every mod that
 * declares the same name.
 */
public final class DirectorySetting extends SettingDefinition<String> {
    private static final @NotNull String PATH_LIST_SEPARATOR = ", ";

    private final @NotNull List<@NotNull String> containedPaths;
    private final @NotNull List<@NotNull String> anyContainedPaths;

    private final @NotNull List<@NotNull String> uninstallEntries;
    private final @NotNull List<@NotNull String> programFolders;

    private final @Nullable String sharedName;

    private final boolean checkingPlace;

    /**
     * Creates a {@link DirectorySetting} instance.
     *
     * @param key               the key of the value in the settings value file
     * @param label             the label of the form field
     * @param description       the longer description, or {@code null}
     * @param required          whether a value (or a default) must exist before the mod runs
     * @param defaultValue      the directory used when none is saved, or {@code null}
     * @param message           the localized message a form shows when a check fails, or {@code null} for the generic one
     * @param containedPaths    the relative paths, with {@code /} separators, that must exist in the directory
     * @param anyContainedPaths the relative paths, with {@code /} separators, of which one must exist in the directory; empty for no check
     * @param uninstallEntries  the names of the uninstall entries whose install location is a directory of this kind
     * @param programFolders    the folder names below the program folders, with {@code /} separators, of a directory of this kind
     * @param sharedName        the name under which mods share one value, or {@code null} for a value of this mod only
     */
    public DirectorySetting(@NotNull String key, @NotNull LocalizedText label, @Nullable LocalizedText description,
                            boolean required, @Nullable String defaultValue, @Nullable LocalizedText message,
                            @NotNull List<@NotNull String> containedPaths, @NotNull List<@NotNull String> anyContainedPaths,
                            @NotNull List<@NotNull String> uninstallEntries, @NotNull List<@NotNull String> programFolders,
                            @Nullable String sharedName) {
        this(key, label, description, required, defaultValue, message, containedPaths, anyContainedPaths, uninstallEntries, programFolders, sharedName,
             false);
    }

    /**
     * Creates a {@link DirectorySetting} instance.
     *
     * @param key               the key of the value in the settings value file
     * @param label             the label of the form field
     * @param description       the longer description, or {@code null}
     * @param required          whether a value (or a default) must exist before the mod runs
     * @param defaultValue      the directory used when none is saved, or {@code null}
     * @param message           the localized message a form shows when a check fails, or {@code null} for the generic one
     * @param containedPaths    the relative paths that must exist in the directory
     * @param anyContainedPaths the relative paths of which one must exist in the directory; empty for no check
     * @param uninstallEntries  the names of the uninstall entries whose install location is a directory of this kind
     * @param programFolders    the folder names below the program folders of a directory of this kind
     * @param sharedName        the name under which mods share one value, or {@code null} for a value of this mod only
     * @param checkingPlace     whether the checks look at the file system
     */
    private DirectorySetting(@NotNull String key, @NotNull LocalizedText label, @Nullable LocalizedText description,
                             boolean required, @Nullable String defaultValue, @Nullable LocalizedText message,
                             @NotNull List<@NotNull String> containedPaths, @NotNull List<@NotNull String> anyContainedPaths,
                             @NotNull List<@NotNull String> uninstallEntries, @NotNull List<@NotNull String> programFolders,
                             @Nullable String sharedName, boolean checkingPlace) {
        super(SettingKey.of(key, String.class), label, description, required, defaultValue, message);

        this.containedPaths    = List.copyOf(containedPaths);
        this.anyContainedPaths = List.copyOf(anyContainedPaths);

        this.uninstallEntries = List.copyOf(uninstallEntries);
        this.programFolders   = List.copyOf(programFolders);

        this.sharedName = sharedName;

        this.checkingPlace = checkingPlace;
    }

    /**
     * @return the type of the setting
     */
    @Override
    public @NotNull SettingType getType() {
        return SettingType.DIRECTORY;
    }

    /**
     * Returns the name under which mods share one value of the setting ({@code shared}); only a {@code directory} setting declares one.
     *
     * @return the shared name, or {@code null} when the value belongs to this mod only
     */
    @Override
    public @Nullable String findSharedName() {
        return this.sharedName;
    }

    /**
     * @return the relative paths, with {@code /} separators, that must exist in the directory ({@code check.contains})
     */
    public @NotNull List<@NotNull String> getContainedPaths() {
        return this.containedPaths;
    }

    /**
     * @return the relative paths, with {@code /} separators, of which one must exist in the directory ({@code check.containsAny}); empty for no check
     */
    public @NotNull List<@NotNull String> getAnyContainedPaths() {
        return this.anyContainedPaths;
    }

    /**
     * @return the names of the uninstall entries whose install location is a directory of this kind ({@code detect.uninstallEntries})
     */
    public @NotNull List<@NotNull String> getUninstallEntries() {
        return this.uninstallEntries;
    }

    /**
     * @return the folder names below the program folders of a directory of this kind ({@code detect.programFolders})
     */
    public @NotNull List<@NotNull String> getProgramFolders() {
        return this.programFolders;
    }

    /**
     * Detects a directory of this kind where the computer records it: the install locations of the uninstall entries first, then the folders
     * below the program folders. Only recorded locations are looked at; no drive is searched.
     *
     * @param records the computer's installation records
     * @return the first recorded directory that passes the checks, or {@code null} when none does or the setting declares no {@code detect}
     */
    public @Nullable String detect(@NotNull InstallationRecords records) {
        List<Path> candidates = new ArrayList<>();

        for (String uninstallEntry : this.uninstallEntries) {
            candidates.addAll(records.findUninstallLocations(uninstallEntry));
        }

        for (Path programDirectory : records.getProgramDirectories()) {
            for (String programFolder : this.programFolders) {
                candidates.add(programDirectory.resolve(programFolder));
            }
        }

        for (Path candidate : candidates) {
            ValidationResult.Builder problems = new ValidationResult.Builder();

            this.checkPlace(candidate, problems);

            if (problems.isValid()) {
                return candidate.toAbsolutePath().normalize().toString();
            }
        }

        return null;
    }

    /**
     * Creates the same setting with another default value; the schema reader converts the manifest's {@code default} with the setting first.
     *
     * @param defaultValue the value used when none is saved, or {@code null}
     * @return the created setting
     */
    @Override
    @NotNull DirectorySetting withDefaultValue(@Nullable String defaultValue) {
        return new DirectorySetting(this.getName(), this.getLabel(), this.findDescription(), this.isRequired(), defaultValue, this.findMessage(),
                                    this.containedPaths, this.anyContainedPaths, this.uninstallEntries, this.programFolders, this.sharedName,
                                    this.checkingPlace);
    }

    /**
     * Creates the same setting whose checks also look at the file system.
     *
     * @return the created setting
     */
    @Override
    @NotNull DirectorySetting withPlaceChecks() {
        return new DirectorySetting(this.getName(), this.getLabel(), this.findDescription(), this.isRequired(), this.findDefaultValue(), this.findMessage(),
                                    this.containedPaths, this.anyContainedPaths, this.uninstallEntries, this.programFolders, this.sharedName, true);
    }

    /**
     * Describes what the checks expect: the paths of {@code check.containsAny} for a problem of that check, else the paths of {@code check.contains}.
     *
     * @param code     the kind of the problem
     * @param language the display language, such as {@code ko}
     * @return the expectation
     */
    @Override
    @NotNull String describeExpectation(@NotNull ProblemCode code, @NotNull String language) {
        return String.join(LIST_SEPARATOR, code == ProblemCode.VALUE_CONTAINS_ANY ? this.anyContainedPaths : this.containedPaths);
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
     * @param directory the value
     * @param problems  receives a problem for each failed check, with this setting's {@link #findMessage() message}
     */
    @OpenToMods("Looks at the disk only with SettingsSchema.withPlaceChecks, which is closed.")
    @Override
    public void check(@NotNull String directory, @NotNull ValidationResult.Builder problems) {
        if (convertPath(directory) == null) {
            problems.addCheckFailure(ProblemCode.VALUE_DIRECTORY, this.getName(), this.findMessage(), "Not a path: {0}", directory);

            return;
        }

        Path place = Path.of(directory);

        if (this.checkingPlace && !LocalPathUtils.isNetworkShare(place)) {
            this.checkPlace(place, problems);
        }
    }

    private void checkPlace(@NotNull Path directory, @NotNull ValidationResult.Builder problems) {
        if (!Files.isDirectory(directory)) {
            problems.addCheckFailure(ProblemCode.VALUE_DIRECTORY, this.getName(), this.findMessage(), "Not a directory: {0}", directory);

            return;
        }

        for (String containedPath : this.containedPaths) {
            if (!Files.exists(directory.resolve(containedPath))) {
                problems.addCheckFailure(ProblemCode.VALUE_CONTAINS, this.getName(), this.findMessage(),
                                         "The directory {0} does not contain {1}.", directory, containedPath);
            }
        }

        if (this.anyContainedPaths.isEmpty()) {
            return;
        }

        for (String anyContainedPath : this.anyContainedPaths) {
            if (Files.exists(directory.resolve(anyContainedPath))) {
                return;
            }
        }

        problems.addCheckFailure(ProblemCode.VALUE_CONTAINS_ANY, this.getName(), this.findMessage(), "The directory {0} contains none of {1}.",
                                 directory, String.join(PATH_LIST_SEPARATOR, this.anyContainedPaths));
    }
}
