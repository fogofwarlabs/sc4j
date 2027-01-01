package org.fogofwarlabs.sc4j.base.permission;

import org.fogofwarlabs.sc4j.base.io.LocalPathUtils;
import org.fogofwarlabs.sc4j.base.system.OperatingSystemUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/**
 * Knows the folders that SC4J keeps for itself: its programs, the mod jars, the accounts and what the user allowed. A place is protected if it is one
 * of them, lies in one or holds one. The storage folders of the mods lie in them and are open.
 */
public final class ProtectedPlaces {
    private static final @NotNull ProtectedPlaces NONE = new ProtectedPlaces(List.of(), List.of());

    private static final boolean WINDOWS = OperatingSystemUtils.isCurrentSystemWindows();
    private static final @NotNull String VOLUME_SERIAL_NUMBER = "volume:vsn";

    /**
     * Creates a {@link ProtectedPlaces} instance. Reads the disk to follow the links of the folders. A folder that is reached through a link is
     * protected where it lies and where the link lies.
     *
     * @param folders  the protected folders, which need not exist
     * @param storages the folder that holds the storage folders of the mods; it is protected itself
     * @return the created {@link ProtectedPlaces} instance
     */
    public static @NotNull ProtectedPlaces of(@NotNull List<@NotNull Path> folders, @NotNull Path storages) {
        List<Path> storagePlaces = findPlaces(storages).toList();

        return new ProtectedPlaces(Stream.concat(folders.stream().flatMap(ProtectedPlaces::findPlaces), storagePlaces.stream()).distinct().toList(),
                                   storagePlaces);
    }

    /**
     * Returns the places of a test or tool that runs without an install: none.
     *
     * @return the shared instance without protected places
     */
    public static @NotNull ProtectedPlaces ofNone() {
        return NONE;
    }

    private static @NotNull Stream<@NotNull Path> findPlaces(@NotNull Path folder) {
        return Stream.of(folder.toAbsolutePath().normalize(), follow(folder)).distinct();
    }

    /**
     * Follows the links of a path; a share, and a path that leads nowhere, stay as written.
     */
    private static @NotNull Path follow(@NotNull Path path) {
        Path normalized = path.toAbsolutePath().normalize();

        try {
            return LocalPathUtils.isNetworkShare(normalized) ? normalized : LocalPathUtils.resolveRealPath(normalized);
        } catch (IOException exception) {
            return normalized;
        }
    }

    private static boolean isSamePlace(@NotNull Path first, @NotNull Path second) {
        try {
            return Files.isSameFile(first, second);
        } catch (IOException exception) {
            // A missing or closed place is not a folder that SC4J itself opens.
            return false;
        }
    }


    private final @NotNull List<@NotNull Path> folders;
    private final @NotNull List<@NotNull Path> storages;

    private final @NotNull Map<@NotNull Path, @NotNull Object> volumes;

    private ProtectedPlaces(@NotNull List<@NotNull Path> folders, @NotNull List<@NotNull Path> storages) {
        this.folders  = folders;
        this.storages = storages;

        this.volumes = new ConcurrentHashMap<>();
    }

    /**
     * Checks a place that a mod names or the user chose. A share is compared by its text, so no other computer is contacted for it; one that leads
     * back to this computer passes here and is found by {@link #isRealProtected}.
     *
     * @param place the absolute path of a file or folder, which need not exist
     * @return {@code true} if no mod may be allowed the place, {@code false} otherwise
     */
    public boolean isProtected(@NotNull Path place) {
        return this.touches(follow(place));
    }

    /**
     * Checks a place that is about to be opened. A share or drive that may lead to the disk of a protected folder under another name is compared with
     * it folder by folder.
     *
     * @param real the absolute path without links
     * @return {@code true} if no mod may use the place, {@code false} otherwise
     */
    public boolean isRealProtected(@NotNull Path real) {
        if (this.isInStorage(real)) {
            return false;
        }

        if (this.touches(real)) {
            return true;
        }

        for (Path folder : this.folders) {
            if (!this.mayHaveOtherName(real, folder)) {
                continue;
            }

            for (Path current = real; current != null; current = current.getParent()) {
                if (isSamePlace(current, folder)) {
                    return this.touches(folder.resolve(current.relativize(real).toString()).normalize());
                }
            }

            for (Path current = folder.getParent(); current != null; current = current.getParent()) {
                if (isSamePlace(current, real)) {
                    return true;
                }
            }
        }

        return false;
    }

    private boolean isInStorage(@NotNull Path place) {
        return this.storages.stream().anyMatch(storage -> place.startsWith(storage) && !place.equals(storage));
    }

    private boolean touches(@NotNull Path place) {
        return !this.isInStorage(place) && this.folders.stream().anyMatch(folder -> place.startsWith(folder) || folder.startsWith(place));
    }

    /**
     * Checks whether two paths without links can name the same place though their texts differ. On Windows this takes two roots of one volume: a
     * share or a substituted drive. Another system may show a folder at several places.
     */
    private boolean mayHaveOtherName(@NotNull Path real, @NotNull Path folder) {
        if (!WINDOWS) {
            return true;
        }

        if (real.getRoot().equals(folder.getRoot())) {
            return false;
        }

        Object volume = this.findVolume(real.getRoot());
        Object folderVolume = this.findVolume(folder.getRoot());

        return volume == null || folderVolume == null || volume.equals(folderVolume);
    }

    /**
     * Finds the serial number of the volume of a root, or {@code null} if it cannot be read.
     */
    private @Nullable Object findVolume(@NotNull Path root) {
        Object volume = this.volumes.get(root);

        if (volume == null) {
            try {
                volume = Files.getFileStore(root).getAttribute(VOLUME_SERIAL_NUMBER);
            } catch (IOException exception) {
                return null;
            }

            this.volumes.put(root, volume);
        }

        return volume;
    }
}
