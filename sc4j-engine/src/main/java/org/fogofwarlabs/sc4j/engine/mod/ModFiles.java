package org.fogofwarlabs.sc4j.engine.mod;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.base.io.LocalPathUtils;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.permission.OpenToMods;
import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.base.permission.PermissionStore;
import org.fogofwarlabs.sc4j.base.prompt.FileChoice;
import org.fogofwarlabs.sc4j.base.prompt.FileChoiceKind;
import org.fogofwarlabs.sc4j.base.prompt.UserPrompt;
import org.fogofwarlabs.sc4j.install.ModLayout;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.BiFunction;

/**
 * Gives a mod its files: the storage folder, which is its own and needs no permission, and by absolute path any other place, which the user allows
 * when it is first used ({@link LocalFile}). Mods never share a storage folder.
 */
public final class ModFiles {
    private static final @NotNull Logger LOGGER = Logger.of(ModFiles.class);

    private final @NotNull PermissionStore permissions;
    private final @NotNull UserPrompt prompt;
    private final @NotNull Executor executor;

    private final @NotNull LocalFolder storageFolder;

    /**
     * Creates a {@link ModFiles} instance.
     *
     * @param permissions the permissions of the run, with the storage folder as the mod's own
     * @param prompt      shows the file windows
     * @param executor    completes the futures of the file windows
     */
    public ModFiles(@NotNull PermissionStore permissions, @NotNull UserPrompt prompt, @NotNull Executor executor) {
        this.permissions = permissions;
        this.prompt      = prompt;
        this.executor    = executor;

        this.storageFolder = LocalFolder.of(permissions.getOwnFolder(), permissions);
    }

    /**
     * @return the storage folder of the mod, which exists when the mod loads
     */
    public @NotNull LocalFolder getStorageFolder() {
        return this.storageFolder;
    }

    /**
     * @return the map folder in the storage folder
     */
    public @NotNull LocalFolder getMapsFolder() {
        return this.storageFolder.getFolder(ModLayout.MAPS_FOLDER);
    }

    /**
     * @return the replay folder in the storage folder
     */
    public @NotNull LocalFolder getReplaysFolder() {
        return this.storageFolder.getFolder(ModLayout.REPLAYS_FOLDER);
    }

    /**
     * @return the saved game folder in the storage folder
     */
    public @NotNull LocalFolder getSavesFolder() {
        return this.storageFolder.getFolder(ModLayout.SAVES_FOLDER);
    }

    /**
     * @return the folder in the storage folder for what the mod can build again
     */
    public @NotNull LocalFolder getCacheFolder() {
        return this.storageFolder.getFolder(ModLayout.CACHE_FOLDER);
    }


    /**
     * Returns a file by its path. A path read from a file of someone else, such as a saved game, may name any place, and the user is asked for it
     * when the file is used; {@link LocalFolder#findFile} never leaves its folder and never asks.
     *
     * @param path a path relative to the storage folder, which must stay in it, or an absolute path of any place
     * @return the file, which need not exist
     * @throws IllegalArgumentException if the text names no file
     */
    public @NotNull LocalFile getFile(@NotNull String path) {
        Path outside = this.findOutside(path);

        return outside == null ? this.storageFolder.getFile(path) : LocalFile.of(outside, this.permissions);
    }

    /**
     * Returns a folder by its path.
     *
     * @param path a path relative to the storage folder, which must stay in it, or an absolute path of any place
     * @return the folder, which need not exist
     * @throws IllegalArgumentException if the text names no folder
     */
    public @NotNull LocalFolder getFolder(@NotNull String path) {
        Path outside = this.findOutside(path);

        return outside == null ? this.storageFolder.getFolder(path) : LocalFolder.of(outside, this.permissions);
    }

    /**
     * Lets the user pick a file to read. The pick is the permission for the run; no other window follows.
     *
     * @param choice what the window offers
     * @return the future of the picked file, or of {@code null} if the user cancelled or the run has no window
     */
    @OpenToMods("The user picks the place.")
    public @NotNull CompletableFuture<@Nullable LocalFile> chooseFile(@NotNull FileChoice choice) {
        return this.chooseOne(FileChoiceKind.FILE, choice, LocalFile::of);
    }

    /**
     * Lets the user pick files to read ({@link #chooseFile}).
     *
     * @param choice what the window offers
     * @return the future of the picked files, empty if the user cancelled or the run has no window
     */
    @OpenToMods("The user picks the place.")
    public @NotNull CompletableFuture<@NotNull List<@NotNull LocalFile>> chooseFiles(@NotNull FileChoice choice) {
        return this.choose(FileChoiceKind.FILES, choice, LocalFile::of);
    }

    /**
     * Lets the user pick a folder to read with everything in it ({@link #chooseFile}).
     *
     * @param choice what the window offers; the extensions do not matter
     * @return the future of the picked folder, or of {@code null} if the user cancelled or the run has no window
     */
    @OpenToMods("The user picks the place.")
    public @NotNull CompletableFuture<@Nullable LocalFolder> chooseFolder(@NotNull FileChoice choice) {
        return this.chooseOne(FileChoiceKind.FOLDER, choice, LocalFolder::of);
    }

    /**
     * Lets the user name a file to write ({@link #chooseFile}). The window adds the first extension to a name without one of them and asks before it
     * replaces a file.
     *
     * @param choice what the window offers, with at least one extension
     * @return the future of the file, or of {@code null} if the user cancelled or the run has no window
     * @throws IllegalArgumentException if the choice has no extension
     */
    @OpenToMods("The user picks the place.")
    public @NotNull CompletableFuture<@Nullable LocalFile> chooseSaveFile(@NotNull FileChoice choice) {
        if (choice.getExtensions().isEmpty()) {
            throw Exceptions.newIllegalArgumentException("A file to save needs an extension.");
        }

        return this.chooseOne(FileChoiceKind.SAVE_FILE, choice, LocalFile::of);
    }

    private <T> @NotNull CompletableFuture<@Nullable T> chooseOne(@NotNull FileChoiceKind kind, @NotNull FileChoice choice,
                                                                  @NotNull BiFunction<@NotNull Path, @NotNull PermissionStore, @NotNull T> factory) {
        return this.choose(kind, choice, factory).thenApply(places -> places.isEmpty() ? null : places.getFirst());
    }

    /**
     * Shows a file window and grants what the user picked. A place that belongs to SC4J itself is not granted and counts as not picked.
     */
    private <T> @NotNull CompletableFuture<@NotNull List<@NotNull T>> choose(
            @NotNull FileChoiceKind kind, @NotNull FileChoice choice, @NotNull BiFunction<@NotNull Path, @NotNull PermissionStore, @NotNull T> factory
    ) {
        return this.prompt.choose(kind, choice).handleAsync((picked, failure) -> {
            if (failure != null) {
                LOGGER.warning("FILE WINDOW: nothing picked, {0}", failure.getMessage());

                return List.of();
            }

            List<T> places = new ArrayList<>(picked.size());

            for (Permission permission : picked) {
                Path place = permission.findPath();

                if (place != null && permission.getKind() == kind.getPermissionKind() && this.permissions.grant(permission)) {
                    places.add(factory.apply(place, this.permissions));
                }
            }

            return places;
        }, this.executor);
    }

    /**
     * Finds the place that an absolute path names outside the storage folder.
     */
    private @Nullable Path findOutside(@NotNull String path) {
        if (!LocalPathUtils.isAbsolute(path)) {
            return null;
        }

        Path parsed = LocalPathUtils.parse(path);
        Path storage = this.permissions.getOwnFolder();

        return parsed.startsWith(storage) && !parsed.equals(storage) ? null : parsed;
    }
}
