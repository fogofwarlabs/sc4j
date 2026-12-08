package org.fogofwarlabs.sc4j.engine.net.lobby;

import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.map.storage.MapFolders;
import org.fogofwarlabs.sc4j.net.transfer.FileTransferSource;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;

/**
 * Gives a lobby the maps of the {@link MapFolders} of a mod, the engine's default {@link LobbyMaps}: a map is any file in the read folders whose
 * contents have the reference's digest, whatever the file's name ({@link #findFile}), and the host sends it from its file. A joiner receives a
 * missing map into a partial file of the save folder ({@link MapFolders#getPartialFile}, named by the map's digest), up to a largest length; a
 * complete map that passes the game's {@link MapFileCheck} is saved under the reference's name and the mod's map file extension
 * ({@link MapFolders#moveFile}). A download that failed or was canceled leaves its partial file for the next download of the map to resume
 * after, unless its bytes are known bad ({@link FileMapReceiver}), and each new receiver first deletes the stale partial files of the save
 * folder ({@link MapFolders#deleteStalePartialFiles}). No map is held in memory as a whole. The engine's mod context gives a mod's default
 * folders ({@code ModContext.createMapFolders()}).
 * <p>
 * The digest of a file is kept while the file keeps its size and modification time, so a check reads only new or changed files. The lobby
 * calls it on the thread that polls the lobby; it is not thread-safe.
 */
public final class FolderLobbyMaps implements LobbyMaps {
    /**
     * The longest map a joiner receives unless the maps are created with another length, in bytes.
     */
    public static final long DEFAULT_MAXIMUM_MAP_LENGTH = 1L << 28;

    /**
     * The characters a map name cannot keep in its file name; each becomes {@link #REPLACEMENT}.
     */
    private static final @NotNull String FORBIDDEN_CHARACTERS = "\\/:*?\"<>|";
    private static final char REPLACEMENT = '_';
    /**
     * The first character a file name can hold; the control characters below it become {@link #REPLACEMENT}.
     */
    private static final char FIRST_NAME_CHARACTER = ' ';

    /**
     * The most partial files a joiner tries for one map: the first is the map's own, the others serve runs that receive the map at the same
     * time.
     */
    private static final int PARTIAL_FILE_LIMIT = 9;

    /**
     * Holds the digest of a file's contents with the size and modification time it was read at.
     */
    private static final class FileDigest {
        private final long size;
        private final @NotNull FileTime modified;
        private final byte @NotNull [] digest;

        private FileDigest(long size, @NotNull FileTime modified, byte @NotNull [] digest) {
            this.size     = size;
            this.modified = modified;
            this.digest   = digest;
        }
    }

    /**
     * Creates the file name of a map: its name, every character a file name cannot hold replaced by {@code _}, and the extension.
     */
    private static @NotNull String createFileName(@NotNull String mapName, @NotNull String fileExtension) {
        StringBuilder name = new StringBuilder(mapName.length() + fileExtension.length());

        for (int index = 0; index < mapName.length(); index++) {
            char character = mapName.charAt(index);

            name.append(character < FIRST_NAME_CHARACTER || FORBIDDEN_CHARACTERS.indexOf(character) >= 0 ? REPLACEMENT : character);
        }

        return name.append(fileExtension).toString();
    }


    private final @NotNull MapFolders folders;
    private final @NotNull String fileExtension;
    private final long maximumMapLength;
    private final @NotNull MapFileCheck check;

    private final @NotNull Map<@NotNull Path, @NotNull FileDigest> digests;

    /**
     * Creates a {@link FolderLobbyMaps} instance that receives maps of up to {@value #DEFAULT_MAXIMUM_MAP_LENGTH} bytes and saves them
     * unchecked.
     *
     * @param folders       the map folders
     * @param fileExtension the extension of a saved map's file name with its dot, such as {@code .json}
     */
    public FolderLobbyMaps(@NotNull MapFolders folders, @NotNull String fileExtension) {
        this(folders, fileExtension, DEFAULT_MAXIMUM_MAP_LENGTH, MapFileCheck.NONE);
    }

    /**
     * Creates a {@link FolderLobbyMaps} instance.
     *
     * @param folders          the map folders
     * @param fileExtension    the extension of a saved map's file name with its dot, such as {@code .json}
     * @param maximumMapLength the longest map a joiner receives, in bytes
     * @param check            the check of a received map before it is saved
     */
    public FolderLobbyMaps(@NotNull MapFolders folders, @NotNull String fileExtension, long maximumMapLength, @NotNull MapFileCheck check) {
        this.folders          = folders;
        this.fileExtension    = fileExtension;
        this.maximumMapLength = maximumMapLength;
        this.check            = check;

        this.digests = new HashMap<>();
    }

    /**
     * @return the longest map a joiner receives, in bytes
     */
    public long getMaximumMapLength() {
        return this.maximumMapLength;
    }


    /**
     * Checks whether this machine has a map.
     * <p>
     * A file of the read folders has the map when its contents have the reference's digest; the name is not compared.
     *
     * @param map the map reference
     * @return {@code true} if this machine has the map of the reference's digest, {@code false} otherwise
     */
    @Override
    public boolean hasMap(@NotNull MapReference map) {
        return this.findFile(map) != null;
    }

    /**
     * Opens the file contents of a map for the members that miss it: the lobby reads them while it offers the map and closes the source when
     * the offer ends.
     * <p>
     * Opens the first file of the read folders with the reference's digest ({@link FileTransferSource}).
     *
     * @param map the map reference
     * @return the source of the contents of the map of the reference's digest, or {@code null} if no folder holds one
     * @throws IOException if the map cannot be opened
     */
    @Override
    public @Nullable FileTransferSource openMap(@NotNull MapReference map) throws IOException {
        Path file = this.findFile(map);

        return file == null ? null : FileTransferSource.open(file);
    }

    /**
     * Creates the receiver a joiner receives a map it misses into.
     * <p>
     * First deletes the stale partial files of the save folder. The receiver holds the map's partial file of the save folder, which takes at
     * most the longest map length; a partial file another run holds is passed over for the next one. The complete map passes the check and is
     * saved under the reference's name and the file extension; a receiver closed without keeping the map leaves its file to resume after,
     * unless its bytes are known bad.
     *
     * @param map the map reference
     * @return the created {@link FileMapReceiver} instance
     * @throws IOException if there is no save folder, or no partial file of the map can be opened
     */
    @Override
    public @NotNull FileMapReceiver createReceiver(@NotNull MapReference map) throws IOException {
        String key = HexFormat.of().formatHex(map.getDigest());

        this.folders.deleteStalePartialFiles(System.currentTimeMillis());

        for (int number = 1; ; number++) {
            try {
                Path partial = this.folders.getPartialFile(number == 1 ? key : key + "-" + number);

                return FileMapReceiver.open(partial, this.maximumMapLength, file -> this.saveMap(map, file));
            } catch (IOException exception) {
                if (number >= PARTIAL_FILE_LIMIT) {
                    throw exception;
                }
            }
        }
    }

    /**
     * Reads the file contents of a map, for a game that needs them as a whole.
     *
     * @param map the map reference
     * @return the contents of the first file of the read folders with the reference's digest, or {@code null} if no folder holds one
     * @throws IOException if the map cannot be read
     */
    public byte @Nullable [] readMap(@NotNull MapReference map) throws IOException {
        Path file = this.findFile(map);

        if (file == null) {
            return null;
        }

        byte[] contents = Files.readAllBytes(file);

        return MapReference.create(map.getName(), contents).isSameMap(map) ? contents : null;
    }

    /**
     * Finds the file of a map: the first file of the read folders whose contents have the reference's digest, whatever its name. A file's
     * digest is read again only when its size or modification time changed, so a game that looks up its maps here digests each file once.
     *
     * @param map the map reference
     * @return the first file of the read folders with the reference's digest, or {@code null} if no folder holds one
     */
    public @Nullable Path findFile(@NotNull MapReference map) {
        byte[] wanted = map.getDigest();

        return this.folders.findFile(file -> Arrays.equals(wanted, this.readDigest(file)));
    }

    /**
     * Checks a received map file and saves it in the save folder under the reference's name and the file extension.
     */
    private void saveMap(@NotNull MapReference map, @NotNull Path file) throws IOException {
        this.check.check(map, file);
        this.folders.moveFile(createFileName(map.getName(), this.fileExtension), file);
    }

    /**
     * Returns the digest of a file's contents, read in blocks again only when the file's size or modification time changed.
     */
    private byte @NotNull [] readDigest(@NotNull Path file) throws IOException {
        BasicFileAttributes attributes = Files.readAttributes(file, BasicFileAttributes.class);
        FileDigest known = this.digests.get(file);

        if (known != null && known.size == attributes.size() && known.modified.equals(attributes.lastModifiedTime())) {
            return known.digest;
        }

        byte[] digest = MapReference.create(file.toString(), file).getDigest();

        this.digests.put(file, new FileDigest(attributes.size(), attributes.lastModifiedTime(), digest));

        return digest;
    }
}
