package org.fogofwarlabs.sc4j.install;

import org.fogofwarlabs.sc4j.base.permission.ProtectedPlaces;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.net.URISyntaxException;
import java.nio.file.Path;
import java.security.CodeSource;
import java.util.List;

/**
 * Resolves the folders of an SC4J install: its programs, the mod jars and the user data. Every file lives below the install folder; SC4J
 * never writes to the operating system's user folders:
 * {@snippet lang = "text":
 * <install>/
 *   SC4J.bat, SC4J                    the start of the launcher for users
 *   java/                             the Java runtime the user package bundles
 *   launcher/bin, launcher/lib        the launcher distribution
 *   runtime/bin, runtime/lib          the runtime distribution
 *   mods/<mod>.jar                    the mod jars
 *   userdata/                         the user data
 *   userdata/shared-settings.json     the pre-run settings the mods share
 *}
 * The files below the user data belong to their owners, each with a layout of its own: a mod ({@link #getModLayout}), the launcher
 * ({@link #getLauncherFiles()}), Beacon.Link ({@link #getBeaconLinkFiles()}) and translation ({@link #getTranslationFiles()}).
 * <p>
 * A program finds the install from the location of its own classes ({@link #detect}); a run from the class folders of the source tree uses
 * the development install ({@link DevelopmentInstall}).
 */
public final class InstallLayout {
    /**
     * The launcher distribution folder.
     */
    public static final @NotNull String LAUNCHER_FOLDER = "launcher";
    /**
     * The runtime distribution folder.
     */
    public static final @NotNull String RUNTIME_FOLDER = "runtime";
    /**
     * The folder of the Java runtime that the user package bundles.
     */
    public static final @NotNull String JAVA_FOLDER = "java";
    /**
     * The mod jar folder.
     */
    public static final @NotNull String MODS_FOLDER = "mods";
    /**
     * The user data folder.
     */
    public static final @NotNull String USER_DATA_FOLDER = "userdata";

    private static final @NotNull String LIBRARY_FOLDER = "lib";
    private static final @NotNull String BINARY_FOLDER = "bin";
    private static final @NotNull String JAR_EXTENSION = ".jar";

    private static final @NotNull String SHARED_SETTINGS_FILE = "shared-settings.json";
    private static final @NotNull String TRANSLATION_FOLDER = "translation";

    /**
     * Detects the install from the location of a program's classes.
     *
     * @param programClass       a class of the program's own jar or class folder, such as its main class
     * @param distributionFolder the program's distribution folder below the install, {@link #LAUNCHER_FOLDER} or {@link #RUNTIME_FOLDER}
     * @return the detected install layout, or {@code null} when the classes are neither in an install nor in the source tree
     */
    public static @Nullable InstallLayout detect(@NotNull Class<?> programClass, @NotNull String distributionFolder) {
        try {
            CodeSource source = programClass.getProtectionDomain().getCodeSource();

            return source == null ? null : fromCodeLocation(Path.of(source.getLocation().toURI()), distributionFolder);
        } catch (URISyntaxException | RuntimeException exception) {
            return null;
        }
    }

    /**
     * Creates an {@link InstallLayout} instance from the location of a program's classes. A jar in {@code <install>/<distributionFolder>/lib}
     * gives {@code <install>}; a class folder of a module of the source tree gives the development install ({@link DevelopmentInstall}).
     *
     * @param codeLocation       a jar or a class folder
     * @param distributionFolder the program's distribution folder below the install, {@link #LAUNCHER_FOLDER} or {@link #RUNTIME_FOLDER}
     * @return the created {@link InstallLayout} instance, or {@code null} for any other location
     */
    public static @Nullable InstallLayout fromCodeLocation(@NotNull Path codeLocation, @NotNull String distributionFolder) {
        Path location = codeLocation.toAbsolutePath().normalize();
        Path fileName = location.getFileName();
        Path library = location.getParent();
        Path distribution = library == null ? null : library.getParent();

        if (fileName != null && fileName.toString().endsWith(JAR_EXTENSION) && library != null && distribution != null &&
            isNamed(library, LIBRARY_FOLDER) && isNamed(distribution, distributionFolder) && distribution.getParent() != null) {
            return new InstallLayout(distribution.getParent());
        }

        Path developmentInstall = DevelopmentInstall.find(location);

        return developmentInstall == null ? null : new InstallLayout(developmentInstall);
    }

    /**
     * Creates an {@link InstallLayout} instance for an install folder.
     *
     * @param root the install folder
     * @return the created {@link InstallLayout} instance
     */
    public static @NotNull InstallLayout of(@NotNull Path root) {
        return new InstallLayout(root);
    }

    private static boolean isNamed(@NotNull Path path, @NotNull String name) {
        Path fileName = path.getFileName();

        return fileName != null && fileName.toString().equals(name);
    }


    private final @NotNull Path root;
    private final @NotNull Path userData;

    /**
     * Creates an {@link InstallLayout} instance.
     *
     * @param root the install folder, made absolute and normalized
     */
    private InstallLayout(@NotNull Path root) {
        this.root     = root.toAbsolutePath().normalize();
        this.userData = this.root.resolve(USER_DATA_FOLDER);
    }

    /**
     * @return the absolute, normalized install folder
     */
    public @NotNull Path getRoot() {
        return this.root;
    }

    /**
     * @return {@code <install>/launcher}
     */
    public @NotNull Path getLauncherDirectory() {
        return this.root.resolve(LAUNCHER_FOLDER);
    }

    /**
     * @return {@code <install>/runtime}
     */
    public @NotNull Path getRuntimeDirectory() {
        return this.root.resolve(RUNTIME_FOLDER);
    }

    /**
     * Returns a start script of the runtime distribution.
     *
     * @param scriptName the script file name, such as {@code sc4j-runtime.bat}
     * @return {@code <install>/runtime/bin/<scriptName>}
     */
    public @NotNull Path getRuntimeScript(@NotNull String scriptName) {
        return this.getRuntimeDirectory().resolve(BINARY_FOLDER).resolve(scriptName);
    }

    /**
     * @return {@code <install>/java}, the Java runtime that the user package bundles
     */
    public @NotNull Path getJavaDirectory() {
        return this.root.resolve(JAVA_FOLDER);
    }

    /**
     * @return {@code <install>/mods}, the mod jars
     */
    public @NotNull Path getModsDirectory() {
        return this.root.resolve(MODS_FOLDER);
    }

    /**
     * @return {@code <install>/userdata}
     */
    public @NotNull Path getUserDataDirectory() {
        return this.userData;
    }

    /**
     * Returns the file of the shared setting values ({@code shared}) by shared name; mods that declare the same name share one value.
     *
     * @return {@code <install>/userdata/shared-settings.json}
     */
    public @NotNull Path getSharedSettingsFile() {
        return this.userData.resolve(SHARED_SETTINGS_FILE);
    }


    /**
     * Creates the places that no mod may use: the install, with the mod jars and the user data also where they are links. The storage folders of
     * the mods are open.
     *
     * @return the created {@link ProtectedPlaces} instance
     */
    public @NotNull ProtectedPlaces createProtectedPlaces() {
        return ProtectedPlaces.of(List.of(this.root, this.getModsDirectory(), this.userData), this.userData.resolve(MODS_FOLDER));
    }

    /**
     * Returns the layout of a mod's files.
     *
     * @param modId the mod id
     * @return the created {@link ModLayout} instance
     * @throws IllegalArgumentException if the mod id is not one folder name
     */
    public @NotNull ModLayout getModLayout(@NotNull String modId) {
        return new ModLayout(this.userData, modId);
    }

    /**
     * @return the files of the launcher
     */
    public @NotNull LauncherFiles getLauncherFiles() {
        return new LauncherFiles(this.root, this.userData);
    }

    /**
     * @return the Beacon.Link files of the install
     */
    public @NotNull BeaconLinkFiles getBeaconLinkFiles() {
        return new BeaconLinkFiles(this.getLauncherDirectory(), this.userData);
    }

    /**
     * @return the translation files of the install, {@code <install>/userdata/translation}
     */
    public @NotNull TranslationFiles getTranslationFiles() {
        return TranslationFiles.of(this.userData.resolve(TRANSLATION_FOLDER));
    }
}
