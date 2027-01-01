package org.fogofwarlabs.sc4j.base.system;

import org.fogofwarlabs.sc4j.base.permission.OpenToMods;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;

/**
 * Finds font files in the operating system's font folders by file name.
 * <p>
 * The folders of the running system ({@link #ofSystem}) are the machine's before the user's: on Windows {@code %SystemRoot%\Fonts} and
 * {@code %LOCALAPPDATA%\Microsoft\Windows\Fonts}; on macOS {@code /System/Library/Fonts}, {@code /Library/Fonts} and {@code ~/Library/Fonts};
 * on Linux {@code /usr/share/fonts}, {@code /usr/local/share/fonts}, {@code ~/.fonts} and the {@code fonts} folder of {@code XDG_DATA_HOME}
 * ({@code ~/.local/share/fonts} without it).
 * <p>
 * A file name matches without regard to case, in a folder or any of its subfolders: a file of exactly that name directly in the folder first,
 * else the one fewer folders deep, else the one with the smaller path; links to files and folders are followed. The folders are listed once,
 * on the first search that needs it; fonts added later are found only directly in a folder. Folders that do not exist or cannot be read hold
 * no fonts.
 */
public final class PlatformFonts {
    private static final @NotNull String WINDOWS_FONT_FOLDER = "Fonts";
    private static final @NotNull String WINDOWS_USER_FONT_FOLDER = "Microsoft/Windows/Fonts";

    private static final @NotNull String MAC_SYSTEM_FONT_FOLDER = "/System/Library/Fonts";
    private static final @NotNull String MAC_LIBRARY_FONT_FOLDER = "/Library/Fonts";
    private static final @NotNull String MAC_USER_FONT_FOLDER = "Library/Fonts";

    private static final @NotNull String LINUX_SYSTEM_FONT_FOLDER = "/usr/share/fonts";
    private static final @NotNull String LINUX_LOCAL_FONT_FOLDER = "/usr/local/share/fonts";
    private static final @NotNull String LINUX_HOME_FONT_FOLDER = ".fonts";
    private static final @NotNull String LINUX_DATA_FOLDER = ".local/share";
    private static final @NotNull String LINUX_DATA_FONT_FOLDER = "fonts";

    private static final @NotNull String SYSTEM_ROOT_VARIABLE = "SystemRoot";
    private static final @NotNull String LOCAL_APPLICATION_DATA_VARIABLE = "LOCALAPPDATA";
    private static final @NotNull String DATA_HOME_VARIABLE = "XDG_DATA_HOME";
    private static final @NotNull String HOME_PROPERTY = "user.home";

    /**
     * Creates a {@link PlatformFonts} instance with the font folders of the running system, by the operating system's name.
     *
     * @return the created {@link PlatformFonts} instance; without the folders' environment it has fewer folders, or none
     */
    @OpenToMods("Gives only the contents of installed fonts.")
    public static @NotNull PlatformFonts ofSystem() {
        if (OperatingSystemUtils.isCurrentSystemWindows()) {
            return ofWindows(parsePath(System.getenv(SYSTEM_ROOT_VARIABLE)), parsePath(System.getenv(LOCAL_APPLICATION_DATA_VARIABLE)));
        }

        Path home = parsePath(System.getProperty(HOME_PROPERTY, ""));

        if (OperatingSystemUtils.isCurrentSystemMac()) {
            return home == null ? new PlatformFonts(List.of(Path.of(MAC_SYSTEM_FONT_FOLDER), Path.of(MAC_LIBRARY_FONT_FOLDER))) : ofMacOs(home);
        }

        if (home == null) {
            return new PlatformFonts(List.of(Path.of(LINUX_SYSTEM_FONT_FOLDER), Path.of(LINUX_LOCAL_FONT_FOLDER)));
        }

        return ofLinux(home, parsePath(System.getenv(DATA_HOME_VARIABLE)));
    }

    /**
     * Creates a {@link PlatformFonts} instance with the font folders of Windows.
     *
     * @param systemRoot           the Windows folder ({@code %SystemRoot%}), or {@code null} when it is not known
     * @param localApplicationData the user's local application data folder ({@code %LOCALAPPDATA%}), or {@code null} when it is not known
     * @return the created {@link PlatformFonts} instance
     */
    public static @NotNull PlatformFonts ofWindows(@Nullable Path systemRoot, @Nullable Path localApplicationData) {
        List<Path> folders = new ArrayList<>();

        if (systemRoot != null) {
            folders.add(systemRoot.resolve(WINDOWS_FONT_FOLDER));
        }

        if (localApplicationData != null) {
            folders.add(localApplicationData.resolve(WINDOWS_USER_FONT_FOLDER));
        }

        return new PlatformFonts(folders);
    }

    /**
     * Creates a {@link PlatformFonts} instance with the font folders of macOS.
     *
     * @param home the user's home folder
     * @return the created {@link PlatformFonts} instance
     */
    public static @NotNull PlatformFonts ofMacOs(@NotNull Path home) {
        return new PlatformFonts(List.of(Path.of(MAC_SYSTEM_FONT_FOLDER), Path.of(MAC_LIBRARY_FONT_FOLDER), home.resolve(MAC_USER_FONT_FOLDER)));
    }

    /**
     * Creates a {@link PlatformFonts} instance with the font folders of Linux.
     *
     * @param home     the user's home folder
     * @param dataHome the user's data folder ({@code XDG_DATA_HOME}), or {@code null} for {@code ~/.local/share}
     * @return the created {@link PlatformFonts} instance
     */
    public static @NotNull PlatformFonts ofLinux(@NotNull Path home, @Nullable Path dataHome) {
        Path data = dataHome != null ? dataHome : home.resolve(LINUX_DATA_FOLDER);

        return new PlatformFonts(List.of(Path.of(LINUX_SYSTEM_FONT_FOLDER), Path.of(LINUX_LOCAL_FONT_FOLDER),
                                         home.resolve(LINUX_HOME_FONT_FOLDER), data.resolve(LINUX_DATA_FONT_FOLDER)));
    }

    /**
     * Creates a {@link PlatformFonts} instance without fonts.
     *
     * @return the created {@link PlatformFonts} instance
     */
    public static @NotNull PlatformFonts ofNone() {
        return new PlatformFonts(List.of());
    }

    private static @Nullable Path parsePath(@Nullable String text) {
        try {
            return text == null || text.isBlank() ? null : Path.of(text);
        } catch (InvalidPathException exception) {
            return null;
        }
    }

    private static @NotNull String normalizeName(@NotNull String fileName) {
        return fileName.toLowerCase(Locale.ROOT);
    }

    /**
     * Lists the files of a folder and its subfolders by normalized file name, following links: of two with the same name, the one fewer folders
     * deep, else the one with the smaller path. A link that leads back into a folder it lies in is skipped.
     *
     * @param folder the folder
     * @return the files by normalized name, those read before a failure when the folder cannot be listed whole
     */
    private static @NotNull Map<@NotNull String, @NotNull Path> listFiles(@NotNull Path folder) {
        Map<String, Path> files = new HashMap<>();

        if (!Files.isDirectory(folder)) {
            return files;
        }

        try {
            Files.walkFileTree(folder, EnumSet.of(FileVisitOption.FOLLOW_LINKS), Integer.MAX_VALUE, new SimpleFileVisitor<>() {
                @Override
                public @NotNull FileVisitResult visitFile(@NotNull Path file, @NotNull BasicFileAttributes attributes) {
                    if (attributes.isRegularFile()) {
                        files.merge(normalizeName(file.getFileName().toString()), file, PlatformFonts::selectFile);
                    }

                    return FileVisitResult.CONTINUE;
                }

                @Override
                public @NotNull FileVisitResult visitFileFailed(@NotNull Path file, @NotNull IOException exception) {
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException exception) {
            // A folder that cannot be listed whole keeps the files read before the failure.
        }

        return files;
    }

    private static @NotNull Path selectFile(@NotNull Path first, @NotNull Path second) {
        if (first.getNameCount() != second.getNameCount()) {
            return first.getNameCount() < second.getNameCount() ? first : second;
        }

        return first.compareTo(second) <= 0 ? first : second;
    }


    private final @NotNull List<@NotNull Path> folders;

    /**
     * The files of each folder and its subfolders by normalized file name, listed on first use.
     */
    private @Nullable List<@NotNull Map<@NotNull String, @NotNull Path>> listedFiles;

    private PlatformFonts(@NotNull List<@NotNull Path> folders) {
        this.folders = List.copyOf(folders);

        this.listedFiles = null;
    }


    /**
     * Checks whether the operating system has one of the candidate font files.
     *
     * @param fileNames the candidate file names, such as {@code malgun.ttf}
     * @return {@code true} if a font folder holds one of the names, {@code false} otherwise
     */
    @OpenToMods("Gives only the contents of installed fonts.")
    public boolean hasFont(@NotNull List<@NotNull String> fileNames) {
        return this.findFile(fileNames) != null;
    }

    /**
     * Finds the first of the candidate font files, the first name in the folders in their order, then the next name, and reads it.
     *
     * @param fileNames the candidate file names in order of preference, such as {@code malgun.ttf}
     * @return the contents of the font file, or {@code null} if no folder holds any of the names
     * @throws IOException if the font file cannot be read
     */
    @OpenToMods("Gives only the contents of installed fonts.")
    public byte @Nullable [] findFont(@NotNull List<@NotNull String> fileNames) throws IOException {
        Path file = this.findFile(fileNames);

        return file == null ? null : Files.readAllBytes(file);
    }

    private synchronized @Nullable Path findFile(@NotNull List<@NotNull String> fileNames) {
        for (String fileName : fileNames) {
            for (int index = 0; index < this.folders.size(); index++) {
                Path file = this.findFontInFolder(index, fileName);

                if (file != null) {
                    return file;
                }
            }
        }

        return null;
    }

    private @Nullable Path findFontInFolder(int folderIndex, @NotNull String fileName) {
        Path folder = this.folders.get(folderIndex);
        Path direct;

        try {
            direct = folder.resolve(fileName).normalize();
        } catch (InvalidPathException exception) {
            return null;
        }

        // Only the name of a file directly in a font folder: any program text may stand here.
        if (!folder.normalize().equals(direct.getParent())) {
            return null;
        }

        if (Files.isRegularFile(direct)) {
            return direct;
        }

        List<Map<String, Path>> files = this.listedFiles;

        if (files == null) {
            files = new ArrayList<>(this.folders.size());

            for (Path listed : this.folders) {
                files.add(listFiles(listed));
            }

            this.listedFiles = files;
        }

        return files.get(folderIndex).get(normalizeName(fileName));
    }
}
