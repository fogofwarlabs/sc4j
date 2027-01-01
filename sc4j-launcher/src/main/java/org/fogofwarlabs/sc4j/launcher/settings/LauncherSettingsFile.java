package org.fogofwarlabs.sc4j.launcher.settings;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.io.AtomicFileUtils;
import org.fogofwarlabs.sc4j.base.json.JsonObjectReader;
import org.fogofwarlabs.sc4j.base.json.JsonWriterUtils;
import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.catalog.github.ReleaseRepository;
import org.fogofwarlabs.sc4j.launcher.i18n.UiLanguage;
import org.fogofwarlabs.sc4j.translate.service.model.TranslationDevice;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Reads and writes the launcher settings file {@code userdata/launcher.json}:
 * {@snippet lang = "json":
 * {
 *   "format": 1,
 *   "language": "ko",
 *   "lastMod": "my-mod.jar",
 *   "window": {"x": 120, "y": 80, "width": 1280, "height": 800, "maximized": false},
 *   "updateRepository": "owner/name",
 *   "skippedVersion": "1.2.0",
 *   "chatSoundMuted": true,
 *   "translationPreset": "nllb-200-distilled-600m",
 *   "translationDevice": "cpu",
 *   "highPerformanceGpu": false
 * }
 *}
 * Every field but {@code format} is optional: without {@code language} the launcher follows the operating system's language, without
 * {@code updateRepository} it updates from {@link LauncherSettings#DEFAULT_UPDATE_REPOSITORY}, without {@code skippedVersion} it skips
 * no version, without {@code chatSoundMuted} the chat sound is on, without {@code translationPreset} the chat is not translated, without
 * {@code translationDevice} the translation model runs on the {@code automatic} device, and without {@code highPerformanceGpu} runs use the
 * high-performance GPU.
 */
public final class LauncherSettingsFile {
    /**
     * The launcher settings format that is read and written.
     */
    public static final int FORMAT = 1;

    private static final @NotNull String FORMAT_FIELD = "format";
    private static final @NotNull String LANGUAGE_FIELD = "language";
    private static final @NotNull String LAST_MOD_FIELD = "lastMod";
    private static final @NotNull String WINDOW_FIELD = "window";
    private static final @NotNull String UPDATE_REPOSITORY_FIELD = "updateRepository";
    private static final @NotNull String SKIPPED_VERSION_FIELD = "skippedVersion";
    private static final @NotNull String CHAT_SOUND_MUTED_FIELD = "chatSoundMuted";
    private static final @NotNull String TRANSLATION_PRESET_FIELD = "translationPreset";
    private static final @NotNull String TRANSLATION_DEVICE_FIELD = "translationDevice";
    private static final @NotNull String HIGH_PERFORMANCE_GPU_FIELD = "highPerformanceGpu";

    private static final @NotNull String X_FIELD = "x";
    private static final @NotNull String Y_FIELD = "y";
    private static final @NotNull String WIDTH_FIELD = "width";
    private static final @NotNull String HEIGHT_FIELD = "height";
    private static final @NotNull String MAXIMIZED_FIELD = "maximized";

    private static @Nullable UiLanguage readLanguage(@NotNull JsonObjectReader file) throws IOException {
        String code = file.findText(LANGUAGE_FIELD);

        if (code == null) {
            return null;
        }

        UiLanguage language = UiLanguage.fromCode(code);

        if (language == null) {
            throw Exceptions.newIOException("{0}: unknown language {1}", file.getLocation(LANGUAGE_FIELD), code);
        }

        return language;
    }

    private static @NotNull TranslationDevice readTranslationDevice(@NotNull JsonObjectReader file) throws IOException {
        String name = file.findText(TRANSLATION_DEVICE_FIELD);

        if (name == null) {
            return LauncherSettings.DEFAULT.getTranslationDevice();
        }

        for (TranslationDevice device : TranslationDevice.values()) {
            if (device.name().toLowerCase(Locale.ROOT).equals(name)) {
                return device;
            }
        }

        throw Exceptions.newIOException("{0}: unknown translation device {1}", file.getLocation(TRANSLATION_DEVICE_FIELD), name);
    }

    private static @Nullable WindowState readWindow(@NotNull JsonObjectReader file) throws IOException {
        JsonObjectReader window = file.findObject(WINDOW_FIELD);

        if (window == null) {
            return null;
        }

        return new WindowState(window.getInt(X_FIELD), window.getInt(Y_FIELD), window.getInt(WIDTH_FIELD), window.getInt(HEIGHT_FIELD),
                               window.getBoolean(MAXIMIZED_FIELD));
    }


    private final @NotNull Path path;

    /**
     * Creates a {@link LauncherSettingsFile} instance.
     *
     * @param path the file path, normally {@code <install>/userdata/launcher.json}
     */
    public LauncherSettingsFile(@NotNull Path path) {
        this.path = path;
    }

    /**
     * @return the file path
     */
    public @NotNull Path getPath() {
        return this.path;
    }

    /**
     * Reads the settings. A missing file holds the {@link LauncherSettings#DEFAULT} settings.
     *
     * @return the settings
     * @throws IOException if the file exists but cannot be read, is not valid JSON or is not in the launcher settings format
     */
    public @NotNull LauncherSettings read() throws IOException {
        byte[] contents;

        try {
            contents = Files.readAllBytes(this.path);
        } catch (NoSuchFileException exception) {
            return LauncherSettings.DEFAULT;
        }

        JsonObjectReader file = JsonObjectReader.parse(contents, this.path.toString());

        if (file.getLong(FORMAT_FIELD) != FORMAT) {
            throw Exceptions.newIOException("Invalid launcher settings file {0}: expected format {1}", this.path, FORMAT);
        }

        String updateRepository = file.findText(UPDATE_REPOSITORY_FIELD);

        if (updateRepository != null && ReleaseRepository.parse(updateRepository) == null) {
            throw Exceptions.newIOException("Invalid launcher settings file {0}: updateRepository must be owner/name", this.path);
        }

        String skippedVersion = file.findText(SKIPPED_VERSION_FIELD);

        if (skippedVersion != null && SemanticVersion.parseTag(skippedVersion) == null) {
            throw Exceptions.newIOException("Invalid launcher settings file {0}: skippedVersion must be a version", this.path);
        }

        return new LauncherSettings(readLanguage(file), file.findText(LAST_MOD_FIELD), readWindow(file), updateRepository, skippedVersion,
                                    file.getBoolean(CHAT_SOUND_MUTED_FIELD, false), file.findText(TRANSLATION_PRESET_FIELD),
                                    readTranslationDevice(file), file.getBoolean(HIGH_PERFORMANCE_GPU_FIELD, true));
    }

    /**
     * Writes the settings, replacing the file atomically where the file system allows. A missing folder is created.
     *
     * @param settings the settings
     * @throws IOException if the file cannot be written
     */
    public void write(@NotNull LauncherSettings settings) throws IOException {
        Map<String, Object> object = new LinkedHashMap<>();
        UiLanguage language = settings.findLanguage();
        WindowState window = settings.findWindow();

        object.put(FORMAT_FIELD, (long) FORMAT);

        if (language != null) {
            object.put(LANGUAGE_FIELD, language.getCode());
        }

        if (settings.findLastMod() != null) {
            object.put(LAST_MOD_FIELD, settings.findLastMod());
        }

        if (window != null) {
            Map<String, Object> windowObject = new LinkedHashMap<>();

            windowObject.put(X_FIELD, (long) window.getX());
            windowObject.put(Y_FIELD, (long) window.getY());
            windowObject.put(WIDTH_FIELD, (long) window.getWidth());
            windowObject.put(HEIGHT_FIELD, (long) window.getHeight());
            windowObject.put(MAXIMIZED_FIELD, window.isMaximized());

            object.put(WINDOW_FIELD, windowObject);
        }

        if (settings.findSavedUpdateRepository() != null) {
            object.put(UPDATE_REPOSITORY_FIELD, settings.findSavedUpdateRepository());
        }

        if (settings.findSkippedVersion() != null) {
            object.put(SKIPPED_VERSION_FIELD, settings.findSkippedVersion());
        }

        if (settings.isChatSoundMuted()) {
            object.put(CHAT_SOUND_MUTED_FIELD, true);
        }

        if (settings.findTranslationPreset() != null) {
            object.put(TRANSLATION_PRESET_FIELD, settings.findTranslationPreset());
        }

        if (settings.getTranslationDevice() != LauncherSettings.DEFAULT.getTranslationDevice()) {
            object.put(TRANSLATION_DEVICE_FIELD, settings.getTranslationDevice().name().toLowerCase(Locale.ROOT));
        }

        if (!settings.isHighPerformanceGpu()) {
            object.put(HIGH_PERFORMANCE_GPU_FIELD, false);
        }

        AtomicFileUtils.write(this.path, JsonWriterUtils.write(object).getBytes(StandardCharsets.UTF_8));
    }
}
