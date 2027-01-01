package org.fogofwarlabs.sc4j.manifest;

import org.fogofwarlabs.sc4j.base.json.JsonReader;
import org.fogofwarlabs.sc4j.base.text.WebAddressUtils;
import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.manifest.settings.SettingDefinition;
import org.fogofwarlabs.sc4j.manifest.settings.SettingsSchema;
import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.fogofwarlabs.sc4j.manifest.validation.JsonFieldReader;
import org.fogofwarlabs.sc4j.manifest.validation.ProblemCode;
import org.fogofwarlabs.sc4j.manifest.validation.ValidationResult;
import org.fogofwarlabs.sc4j.manifest.version.EngineVersion;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Reads a mod jar as a zip file: its manifest {@value #FILE_NAME} at the jar root and the images the manifest names. It never loads or runs a
 * class of the mod.
 * <p>
 * Reading validates the manifest and reports every problem found together in one {@link ManifestException}:
 * <ul>
 * <li>no object of the manifest has a field this reader does not know;</li>
 * <li>the required fields {@code format}, {@code id}, {@code name}, {@code version}, {@code engine} and {@code entry}, their syntax, and the
 * types of the optional fields;</li>
 * <li>{@code website}: an {@code http} or {@code https} address ({@link WebAddressUtils#parse});</li>
 * <li>{@code requires}: each entry has an id of the mod id's syntax, unique within the list and not the mod's own, and a version;</li>
 * <li>{@code settings}: the pre-run settings schema ({@link SettingsSchema#read});</li>
 * <li>{@code engineDefaults}: engine setting keys with values that pass the settings' checks;</li>
 * <li>{@code engineSettings}: the engine setting keys the launcher's form shows, each listed once;</li>
 * <li>{@code tools}: each entry has an id of the mod id's syntax, unique within the list, an entry class and an optional description; the tools of
 * a mod whose engine version this release does not support are not read;</li>
 * <li>{@code folders}: each entry has an id of the setting key syntax, unique within the list, a relative path inside the mod's storage
 * folder and a label;</li>
 * <li>every named image is a PNG file in the jar of at most {@link #MAXIMUM_IMAGE_SIZE} bytes.</li>
 * </ul>
 * Whether the runtime supports the mod's engine API version is a separate check ({@link ModManifest#checkEngine}).
 */
public final class ModManifestReader {
    /**
     * The manifest's jar entry.
     */
    public static final @NotNull String FILE_NAME = "sc4j-mod.json";
    /**
     * The manifest format this reader reads.
     */
    public static final int FORMAT = 1;

    /**
     * The largest manifest read, in bytes.
     */
    public static final int MAXIMUM_MANIFEST_SIZE = 1024 * 1024;
    /**
     * The largest image read, in bytes.
     */
    public static final int MAXIMUM_IMAGE_SIZE = 16 * 1024 * 1024;

    private static final @NotNull Pattern ID_PATTERN = Pattern.compile("[a-z0-9]+(-[a-z0-9]+)*");
    private static final @NotNull Pattern ENTRY_PATTERN = Pattern.compile("([A-Za-z_$][A-Za-z0-9_$]*\\.)*[A-Za-z_$][A-Za-z0-9_$]*");
    private static final @NotNull Pattern ENTRY_NAME_PATTERN = Pattern.compile("[A-Za-z0-9_.-]+(/[A-Za-z0-9_.-]+)*");
    private static final @NotNull Pattern FOLDER_ID_PATTERN = Pattern.compile("[A-Za-z][A-Za-z0-9_-]*");

    private static final @NotNull String PARENT_SEGMENT = "..";
    private static final @NotNull String CURRENT_SEGMENT = ".";
    private static final @NotNull String PATH_SEPARATOR = "/";
    private static final @NotNull String WINDOWS_PATH_SEPARATOR = "\\";
    private static final @NotNull String DRIVE_SEPARATOR = ":";

    private static final byte @NotNull [] PNG_SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n'};

    private static final @NotNull String FORMAT_FIELD = "format";
    private static final @NotNull String ID_FIELD = "id";
    private static final @NotNull String NAME_FIELD = "name";
    private static final @NotNull String VERSION_FIELD = "version";
    private static final @NotNull String ENGINE_FIELD = "engine";
    private static final @NotNull String ENTRY_FIELD = "entry";
    private static final @NotNull String DESCRIPTION_FIELD = "description";
    private static final @NotNull String AUTHORS_FIELD = "authors";
    private static final @NotNull String LICENSE_FIELD = "license";
    private static final @NotNull String NOTICES_FIELD = "notices";
    private static final @NotNull String WEBSITE_FIELD = "website";
    private static final @NotNull String IMAGES_FIELD = "images";
    private static final @NotNull String ICON_FIELD = "icon";
    private static final @NotNull String BANNER_FIELD = "banner";
    private static final @NotNull String SCREENSHOTS_FIELD = "screenshots";
    private static final @NotNull String SETTINGS_FIELD = "settings";
    private static final @NotNull String ENGINE_DEFAULTS_FIELD = "engineDefaults";
    private static final @NotNull String ENGINE_SETTINGS_FIELD = "engineSettings";
    private static final @NotNull String TOOLS_FIELD = "tools";
    private static final @NotNull String TOOL_ID_FIELD = "id";
    private static final @NotNull String TOOL_ENTRY_FIELD = "entry";
    private static final @NotNull String TOOL_DESCRIPTION_FIELD = "description";
    private static final @NotNull String REQUIRES_FIELD = "requires";
    private static final @NotNull String REQUIREMENT_ID_FIELD = "id";
    private static final @NotNull String REQUIREMENT_VERSION_FIELD = "version";
    private static final @NotNull String FOLDERS_FIELD = "folders";
    private static final @NotNull String FOLDER_ID_FIELD = "id";
    private static final @NotNull String FOLDER_PATH_FIELD = "path";
    private static final @NotNull String FOLDER_LABEL_FIELD = "label";

    /**
     * Reads and validates a mod jar's manifest and images.
     *
     * @param jar the mod jar
     * @return the archive with the validated manifest and the image contents
     * @throws ManifestException if the jar cannot be read as a zip file, has no manifest, the manifest is invalid or a named image is missing, too large or not a PNG file
     */
    public static @NotNull ModArchive read(@NotNull Path jar) throws ManifestException {
        try (ModJar opened = ModJar.open(jar)) {
            return read(opened);
        } catch (IOException exception) {
            throw createException(ProblemCode.ARCHIVE_UNREADABLE, jar.toString(),
                                  "The mod jar cannot be read as a zip file: {0}", exception.getMessage());
        }
    }

    /**
     * Reads and validates the manifest and images of an opened mod jar, which stays open.
     *
     * @param jar the opened mod jar
     * @return the archive with the validated manifest and the image contents
     * @throws ManifestException if the jar has no manifest, the manifest is invalid or a named image is missing, too large or not a PNG file
     */
    public static @NotNull ModArchive read(@NotNull ModJar jar) throws ManifestException {
        try {
            if (!jar.getEntryNames().contains(FILE_NAME)) {
                throw createException(ProblemCode.MANIFEST_MISSING, FILE_NAME, "The jar has no {0} at its root.", FILE_NAME);
            }

            byte[] contents = readEntry(jar, FILE_NAME, MAXIMUM_MANIFEST_SIZE);

            if (contents == null) {
                throw createException(ProblemCode.MANIFEST_SYNTAX, FILE_NAME, "The manifest is larger than {0} bytes.", MAXIMUM_MANIFEST_SIZE);
            }

            ModManifest manifest = parse(contents);
            ValidationResult.Builder problems = new ValidationResult.Builder();
            Map<String, byte[]> images = new LinkedHashMap<>();

            for (String imageEntry : manifest.getImages().getEntries()) {
                byte[] image = readImage(jar, imageEntry, problems);

                if (image != null) {
                    images.put(imageEntry, image);
                }
            }

            if (!problems.isValid()) {
                throw new ManifestException(problems.build());
            }

            return new ModArchive(jar.getPath(), manifest, images);
        } catch (IOException exception) {
            throw createException(ProblemCode.ARCHIVE_UNREADABLE, jar.getPath().toString(),
                                  "The mod jar cannot be read as a zip file: {0}", exception.getMessage());
        }
    }

    /**
     * Parses and validates manifest contents without a jar; image entries are checked for syntax only.
     *
     * @param contents the UTF-8 JSON contents of {@value #FILE_NAME}
     * @return the validated manifest
     * @throws ManifestException if the contents are not a JSON object or any field is missing or invalid
     */
    public static @NotNull ModManifest parse(byte @NotNull [] contents) throws ManifestException {
        Object parsed;

        try {
            parsed = JsonReader.parse(contents);
        } catch (IOException exception) {
            throw createException(ProblemCode.MANIFEST_SYNTAX, FILE_NAME, "The manifest is not valid JSON: {0}", exception.getMessage());
        }

        ValidationResult.Builder problems = new ValidationResult.Builder();
        JsonFieldReader root = JsonFieldReader.of(parsed, "", problems);

        if (root == null) {
            throw new ManifestException(problems.build());
        }

        Long format = root.readRequiredInteger(FORMAT_FIELD);

        if (format != null && format != FORMAT) {
            problems.add(ProblemCode.FORMAT_UNSUPPORTED, FORMAT_FIELD, "Manifest format {0} is not supported; this release reads format {1}.",
                         format, FORMAT);
        }

        String id = root.readRequiredString(ID_FIELD);

        if (id != null && !ID_PATTERN.matcher(id).matches()) {
            problems.add(ProblemCode.ID_SYNTAX, ID_FIELD, "Invalid id {0}: expected lower case letters and digits, separated by single hyphens.", id);
        }

        SemanticVersion version = parseVersion(root.readRequiredString(VERSION_FIELD), problems);
        EngineVersion engine = parseEngine(root.readRequiredString(ENGINE_FIELD), problems);
        List<ModRequirement> requirements = readRequirements(root, id);
        String entry = readEntryClass(root, ENTRY_FIELD);
        LocalizedText name = root.readRequiredLocalizedText(NAME_FIELD);
        LocalizedText description = root.readOptionalLocalizedText(DESCRIPTION_FIELD);
        List<String> authors = root.readOptionalStringList(AUTHORS_FIELD);
        String license = root.readOptionalString(LICENSE_FIELD);
        List<LocalizedText> notices = root.readOptionalLocalizedTextList(NOTICES_FIELD);
        String website = parseWebsite(root.readOptionalString(WEBSITE_FIELD), problems);
        ModImages images = readImages(root.readOptionalObject(IMAGES_FIELD));

        SettingsSchema settings = SettingsSchema.read(root.readOptionalList(SETTINGS_FIELD), SETTINGS_FIELD, problems);
        SettingsSchema engineSettings = EngineSettings.SCHEMA.readDefaults(root.readOptionalObject(ENGINE_DEFAULTS_FIELD));
        SettingsSchema shownEngineSettings = readShownEngineSettings(root, engineSettings);
        List<ModToolEntry> tools = readTools(root, engine);
        List<ModFolder> folders = readFolders(root);

        root.checkNoOtherFields();

        if (!problems.isValid() || format == null || id == null || version == null || engine == null || entry == null || name == null) {
            throw new ManifestException(problems.build());
        }

        return new ModManifest(format.intValue(), id, version, engine, requirements, entry,
                               name, description, authors == null ? List.of() : authors, license,
                               notices == null ? List.of() : notices, website, images,
                               settings, engineSettings, shownEngineSettings, tools, folders);
    }

    /**
     * Reads the required name of a class that the mod jar provides to the engine.
     *
     * @param object the manifest object with the field
     * @param field  the field name
     * @return the binary name of the class, or {@code null} after a problem
     */
    private static @Nullable String readEntryClass(@NotNull JsonFieldReader object, @NotNull String field) {
        String entry = object.readRequiredString(field);

        if (entry != null && !ENTRY_PATTERN.matcher(entry).matches()) {
            object.getProblems().add(ProblemCode.ENTRY_SYNTAX, object.getPath(field),
                                     "Invalid entry {0}: expected a Java class name such as org.example.ExampleMod.", entry);

            return null;
        }

        return entry;
    }

    /**
     * Reads the optional {@code requires}: a list of objects, each with an {@code id} of the mod id's syntax, unique within the list and not the
     * mod's own id, and a {@code version}.
     */
    private static @NotNull List<@NotNull ModRequirement> readRequirements(@NotNull JsonFieldReader root, @Nullable String ownId) {
        List<?> entries = root.readOptionalList(REQUIRES_FIELD);

        if (entries == null) {
            return List.of();
        }

        List<ModRequirement> requirements = new ArrayList<>(entries.size());
        Set<String> requiredIds = new HashSet<>();

        for (int index = 0; index < entries.size(); index++) {
            JsonFieldReader requirement = JsonFieldReader.of(entries.get(index), REQUIRES_FIELD + "[" + index + "]", root.getProblems());

            if (requirement == null) {
                continue;
            }

            String requiredId = requirement.readRequiredString(REQUIREMENT_ID_FIELD);
            String versionText = requirement.readRequiredString(REQUIREMENT_VERSION_FIELD);
            SemanticVersion requiredVersion = null;

            requirement.checkNoOtherFields();

            if (requiredId != null && !ID_PATTERN.matcher(requiredId).matches()) {
                requirement.getProblems().add(ProblemCode.FIELD_VALUE, requirement.getPath(REQUIREMENT_ID_FIELD),
                                              "Invalid required mod id {0}: expected lower case letters and digits, separated by single hyphens.",
                                              requiredId);
                requiredId = null;
            } else if (requiredId != null && requiredId.equals(ownId)) {
                requirement.getProblems().add(ProblemCode.FIELD_VALUE, requirement.getPath(REQUIREMENT_ID_FIELD), "A mod cannot require itself.");
                requiredId = null;
            } else if (requiredId != null && !requiredIds.add(requiredId)) {
                requirement.getProblems().add(ProblemCode.FIELD_VALUE, requirement.getPath(REQUIREMENT_ID_FIELD),
                                              "Duplicate required mod {0}.", requiredId);
                requiredId = null;
            }

            if (versionText != null) {
                try {
                    requiredVersion = SemanticVersion.parse(versionText);
                } catch (IllegalArgumentException exception) {
                    requirement.getProblems().add(ProblemCode.VERSION_SYNTAX, requirement.getPath(REQUIREMENT_VERSION_FIELD),
                                                  "Invalid required version {0}: expected major.minor.patch such as 1.0.0.", versionText);
                }
            }

            if (requiredId != null && requiredVersion != null) {
                requirements.add(new ModRequirement(requiredId, requiredVersion));
            }
        }

        return requirements;
    }

    /**
     * Reads the optional {@code engineSettings}: a list of the keys of the engine settings the launcher's form shows, each the key of an engine
     * setting and listed once.
     *
     * @param root           the manifest's root object
     * @param engineSettings the engine settings with the mod's defaults
     * @return the listed engine settings with the mod's defaults, in listed order; empty when the manifest lists none
     */
    private static @NotNull SettingsSchema readShownEngineSettings(@NotNull JsonFieldReader root, @NotNull SettingsSchema engineSettings) {
        List<String> names = root.readOptionalStringList(ENGINE_SETTINGS_FIELD);

        if (names == null) {
            return SettingsSchema.EMPTY;
        }

        List<SettingDefinition<?>> shown = new ArrayList<>(names.size());
        Set<String> shownNames = new HashSet<>();

        for (int index = 0; index < names.size(); index++) {
            String name = names.get(index);
            String path = ENGINE_SETTINGS_FIELD + "[" + index + "]";
            SettingDefinition<?> definition = engineSettings.findDefinition(name);

            if (definition == null) {
                root.getProblems().add(ProblemCode.SETTING_INVALID, path, "There is no engine setting {0}.", name);
            } else if (!shownNames.add(name)) {
                root.getProblems().add(ProblemCode.SETTING_DUPLICATE, path, "The engine setting {0} is listed twice.", name);
            } else {
                shown.add(definition);
            }
        }

        return SettingsSchema.of(shown);
    }

    /**
     * Reads the optional {@code tools}: a list of objects, each with an {@code id} of the mod id's syntax, unique within the list, the class name
     * {@code entry} and an optional localized {@code description}. The tools of a mod for an engine version that this release does not support are
     * not read, whatever the field holds.
     *
     * @param root   the manifest's root object
     * @param engine the engine API version of the mod, or {@code null} if it is missing or invalid
     * @return the tools in listed order, empty when the manifest lists none or they are not read
     */
    private static @NotNull List<@NotNull ModToolEntry> readTools(@NotNull JsonFieldReader root, @Nullable EngineVersion engine) {
        if (!root.has(TOOLS_FIELD) || engine != null && !EngineVersion.CURRENT.supports(engine)) {
            return List.of();
        }

        List<?> entries = root.readOptionalList(TOOLS_FIELD);

        if (entries == null) {
            return List.of();
        }

        List<ModToolEntry> tools = new ArrayList<>(entries.size());
        Set<String> toolIds = new HashSet<>();

        for (int index = 0; index < entries.size(); index++) {
            JsonFieldReader tool = JsonFieldReader.of(entries.get(index), TOOLS_FIELD + "[" + index + "]", root.getProblems());

            if (tool == null) {
                continue;
            }

            String toolId = tool.readRequiredString(TOOL_ID_FIELD);
            String entry = readEntryClass(tool, TOOL_ENTRY_FIELD);
            LocalizedText description = tool.readOptionalLocalizedText(TOOL_DESCRIPTION_FIELD);

            tool.checkNoOtherFields();

            if (toolId != null && !ID_PATTERN.matcher(toolId).matches()) {
                tool.getProblems().add(ProblemCode.FIELD_VALUE, tool.getPath(TOOL_ID_FIELD),
                                       "Invalid tool id {0}: expected lower case letters and digits, separated by single hyphens.", toolId);
                toolId = null;
            } else if (toolId != null && !toolIds.add(toolId)) {
                tool.getProblems().add(ProblemCode.FIELD_VALUE, tool.getPath(TOOL_ID_FIELD), "Duplicate tool id {0}.", toolId);
                toolId = null;
            }

            if (toolId != null && entry != null) {
                tools.add(new ModToolEntry(toolId, entry, description));
            }
        }

        return tools;
    }

    /**
     * Reads the optional {@code folders}: a list of objects, each with an {@code id} of the setting key syntax, unique within the list, a
     * relative {@code path} inside the mod's storage folder and a localized {@code label}.
     */
    private static @NotNull List<@NotNull ModFolder> readFolders(@NotNull JsonFieldReader root) {
        List<?> entries = root.readOptionalList(FOLDERS_FIELD);

        if (entries == null) {
            return List.of();
        }

        List<ModFolder> folders = new ArrayList<>(entries.size());
        Set<String> folderIds = new HashSet<>();

        for (int index = 0; index < entries.size(); index++) {
            JsonFieldReader folder = JsonFieldReader.of(entries.get(index), FOLDERS_FIELD + "[" + index + "]", root.getProblems());

            if (folder == null) {
                continue;
            }

            String folderId = folder.readRequiredString(FOLDER_ID_FIELD);
            String path = folder.readRequiredString(FOLDER_PATH_FIELD);
            LocalizedText label = folder.readRequiredLocalizedText(FOLDER_LABEL_FIELD);

            folder.checkNoOtherFields();

            if (folderId != null && !FOLDER_ID_PATTERN.matcher(folderId).matches()) {
                folder.getProblems().add(ProblemCode.FIELD_VALUE, folder.getPath(FOLDER_ID_FIELD),
                                         "Invalid folder id {0}: expected a letter followed by letters, digits, _ or -.", folderId);
                folderId = null;
            } else if (folderId != null && !folderIds.add(folderId)) {
                folder.getProblems().add(ProblemCode.FIELD_VALUE, folder.getPath(FOLDER_ID_FIELD), "Duplicate folder id {0}.", folderId);
                folderId = null;
            }

            String normalizedPath = path == null ? null : normalizeFolderPath(path);

            if (path != null && normalizedPath == null) {
                folder.getProblems().add(ProblemCode.FIELD_VALUE, folder.getPath(FOLDER_PATH_FIELD),
                                         "Invalid folder path {0}: expected a relative path inside the mod storage folder such as maps.", path);
            }

            if (folderId != null && normalizedPath != null && label != null) {
                folders.add(new ModFolder(folderId, normalizedPath, label));
            }
        }

        return folders;
    }

    /**
     * Normalizes a folder path of {@code folders}: drops empty and {@code .} segments and joins the others with {@code /}. The path is invalid if
     * it is absolute, names a drive, uses {@code \} as separator, has a {@code ..} segment or a segment with surrounding white space, cannot be a
     * path of this system or names no folder.
     *
     * @param path the folder path
     * @return the normalized path, or {@code null} if the path is invalid
     */
    private static @Nullable String normalizeFolderPath(@NotNull String path) {
        if (path.startsWith(PATH_SEPARATOR) || path.contains(WINDOWS_PATH_SEPARATOR) || path.contains(DRIVE_SEPARATOR)) {
            return null;
        }

        List<String> segments = new ArrayList<>();

        for (String segment : path.split(PATH_SEPARATOR)) {
            if (segment.equals(PARENT_SEGMENT) || !segment.strip().equals(segment)) {
                return null;
            }

            if (!segment.isEmpty() && !segment.equals(CURRENT_SEGMENT)) {
                segments.add(segment);
            }
        }

        if (segments.isEmpty()) {
            return null;
        }

        String normalized = String.join(PATH_SEPARATOR, segments);

        try {
            Path.of(normalized);
        } catch (InvalidPathException exception) {
            return null;
        }

        return normalized;
    }

    private static @Nullable SemanticVersion parseVersion(@Nullable String text, @NotNull ValidationResult.Builder problems) {
        if (text == null) {
            return null;
        }

        try {
            return SemanticVersion.parse(text);
        } catch (IllegalArgumentException exception) {
            problems.add(ProblemCode.VERSION_SYNTAX, VERSION_FIELD, "Invalid version {0}: expected major.minor.patch such as 1.0.0.", text);

            return null;
        }
    }

    private static @Nullable EngineVersion parseEngine(@Nullable String text, @NotNull ValidationResult.Builder problems) {
        if (text == null) {
            return null;
        }

        try {
            return EngineVersion.parse(text);
        } catch (IllegalArgumentException exception) {
            problems.add(ProblemCode.ENGINE_SYNTAX, ENGINE_FIELD, "Invalid engine version {0}: expected major.minor such as 1.0.", text);

            return null;
        }
    }

    private static @Nullable String parseWebsite(@Nullable String text, @NotNull ValidationResult.Builder problems) {
        if (text == null) {
            return null;
        }

        try {
            WebAddressUtils.parse(text);

            return text;
        } catch (IllegalArgumentException exception) {
            problems.add(ProblemCode.FIELD_VALUE, WEBSITE_FIELD, "Invalid website {0}: expected an http or https address.", text);

            return null;
        }
    }

    private static @NotNull ModImages readImages(@Nullable JsonFieldReader images) {
        if (images == null) {
            return ModImages.NONE;
        }

        String icon = readImageEntry(images, ICON_FIELD, images.readOptionalString(ICON_FIELD));
        String banner = readImageEntry(images, BANNER_FIELD, images.readOptionalString(BANNER_FIELD));
        List<String> screenshots = images.readOptionalStringList(SCREENSHOTS_FIELD);

        images.checkNoOtherFields();

        if (screenshots == null) {
            return new ModImages(icon, banner, List.of());
        }

        for (String screenshot : screenshots) {
            readImageEntry(images, SCREENSHOTS_FIELD, screenshot);
        }

        return new ModImages(icon, banner, screenshots);
    }

    private static @Nullable String readImageEntry(@NotNull JsonFieldReader images, @NotNull String field, @Nullable String entry) {
        if (entry == null) {
            return null;
        }

        if (!ENTRY_NAME_PATTERN.matcher(entry).matches() || Arrays.asList(entry.split("/")).contains(PARENT_SEGMENT)) {
            images.getProblems().add(ProblemCode.FIELD_VALUE, images.getPath(field),
                                     "Invalid jar entry {0}: expected a relative path such as meta/icon.png.", entry);

            return null;
        }

        return entry;
    }

    private static byte @Nullable [] readImage(@NotNull ModJar jar, @NotNull String imageEntry, @NotNull ValidationResult.Builder problems) throws IOException {
        if (!jar.getEntryNames().contains(imageEntry)) {
            problems.add(ProblemCode.IMAGE_MISSING, imageEntry, "The image is not in the jar.");

            return null;
        }

        byte[] contents = readEntry(jar, imageEntry, MAXIMUM_IMAGE_SIZE);

        if (contents == null) {
            problems.add(ProblemCode.IMAGE_MISSING, imageEntry, "The image is larger than {0} bytes.", MAXIMUM_IMAGE_SIZE);

            return null;
        }

        if (contents.length < PNG_SIGNATURE.length || !Arrays.equals(contents, 0, PNG_SIGNATURE.length, PNG_SIGNATURE, 0, PNG_SIGNATURE.length)) {
            problems.add(ProblemCode.IMAGE_MISSING, imageEntry, "The image is not a PNG file.");

            return null;
        }

        return contents;
    }

    private static byte @Nullable [] readEntry(@NotNull ModJar jar, @NotNull String entryName, int maximumSize) throws IOException {
        try (InputStream input = jar.openEntry(entryName)) {
            byte[] contents = input.readNBytes(maximumSize + 1);

            return contents.length > maximumSize ? null : contents;
        }
    }

    private static @NotNull ManifestException createException(@NotNull ProblemCode code, @NotNull String subject,
                                                              @NotNull String text, @Nullable Object @NotNull ... arguments) {
        return new ManifestException(new ValidationResult.Builder().add(code, subject, text, arguments).build());
    }


    private ModManifestReader() {
    }
}
