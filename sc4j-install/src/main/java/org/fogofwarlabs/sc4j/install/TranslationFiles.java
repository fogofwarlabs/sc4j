package org.fogofwarlabs.sc4j.install;

import org.jetbrains.annotations.NotNull;

import java.nio.file.Path;

/**
 * Resolves the translation files of an install ({@link InstallLayout#getTranslationFiles()}), which the translation service uses:
 * {@snippet lang = "text":
 * <userdata>/translation/presets/<preset id>/   the installed files of each preset
 * <userdata>/translation/cache/                 the disk cache of translations
 *}
 */
public final class TranslationFiles {
    private static final @NotNull String PRESETS_FOLDER = "presets";
    private static final @NotNull String CACHE_FOLDER = "cache";

    /**
     * Creates a {@link TranslationFiles} instance for a translation folder, such as one of a test.
     *
     * @param directory the translation folder, made absolute and normalized
     * @return the created {@link TranslationFiles} instance
     */
    public static @NotNull TranslationFiles of(@NotNull Path directory) {
        return new TranslationFiles(directory.toAbsolutePath().normalize());
    }


    private final @NotNull Path directory;

    /**
     * Creates a {@link TranslationFiles} instance.
     *
     * @param directory the absolute, normalized translation folder
     */
    private TranslationFiles(@NotNull Path directory) {
        this.directory = directory;
    }

    /**
     * @return the translation folder, {@code <userdata>/translation} in an install
     */
    public @NotNull Path getDirectory() {
        return this.directory;
    }

    /**
     * Returns the folder of a preset's installed files.
     *
     * @param presetId the preset id
     * @return {@code <translation folder>/presets/<presetId>}
     */
    public @NotNull Path getPresetDirectory(@NotNull String presetId) {
        return this.directory.resolve(PRESETS_FOLDER).resolve(presetId);
    }

    /**
     * @return {@code <translation folder>/cache}, the disk cache of translations
     */
    public @NotNull Path getCacheDirectory() {
        return this.directory.resolve(CACHE_FOLDER);
    }
}
