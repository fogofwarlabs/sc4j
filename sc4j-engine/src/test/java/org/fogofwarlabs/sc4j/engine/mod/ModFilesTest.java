package org.fogofwarlabs.sc4j.engine.mod;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.base.permission.PermissionDeniedException;
import org.fogofwarlabs.sc4j.base.permission.PermissionPrompt;
import org.fogofwarlabs.sc4j.base.permission.PermissionStore;
import org.fogofwarlabs.sc4j.base.prompt.FileChoice;
import org.fogofwarlabs.sc4j.base.prompt.FileChoiceKind;
import org.fogofwarlabs.sc4j.base.prompt.UserPrompt;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Tests the files of a mod: the folders of its storage, places outside by absolute path, and the file windows, whose pick is the permission to use
 * it.
 */
final class ModFilesTest {
    private static final @NotNull String CONTENTS = "contents";
    private static final @NotNull FileChoice MAP_CHOICE = new FileChoice.Builder().addExtension("map").build();

    /**
     * Picks the given places in every file window and refuses every other question.
     */
    private static final class PickingPrompt implements UserPrompt {
        private final @NotNull List<@NotNull FileChoiceKind> kinds;

        private @NotNull CompletableFuture<@NotNull List<@NotNull Permission>> pick;

        private PickingPrompt() {
            this.kinds = new ArrayList<>();
            this.pick  = CompletableFuture.completedFuture(List.of());
        }

        private void setPick(@NotNull Permission @NotNull ... permissions) {
            this.pick = CompletableFuture.completedFuture(List.of(permissions));
        }

        @Override
        public @NotNull CompletableFuture<@NotNull List<@NotNull Permission>> ask(@NotNull List<@NotNull Permission> permissions) {
            return CompletableFuture.completedFuture(List.of());
        }

        @Override
        public @NotNull CompletableFuture<@NotNull List<@NotNull Permission>> choose(@NotNull FileChoiceKind kind, @NotNull FileChoice choice) {
            this.kinds.add(kind);

            return this.pick;
        }

        @Override
        public @NotNull CompletableFuture<@NotNull Boolean> openWebsite(@NotNull String address) {
            return CompletableFuture.completedFuture(false);
        }
    }

    @TempDir
    Path directory;

    private @NotNull Path outside;
    private @NotNull Path storage;
    private @NotNull PickingPrompt prompt;
    private @NotNull ModFiles files;

    @BeforeEach
    void createFiles() throws IOException {
        InstallLayout install = InstallLayout.of(this.directory.resolve("install"));

        this.outside = Files.createDirectories(this.directory.resolve("outside"));
        this.storage = Files.createDirectories(install.getModLayout("game").getStorageDirectory());
        this.prompt  = new PickingPrompt();

        PermissionStore store = new PermissionStore(this.storage, install.createProtectedPlaces(), PermissionPrompt.unavailable(), Runnable::run);

        this.files = new ModFiles(store, this.prompt, Runnable::run);
    }

    private @NotNull Path writeOutside(@NotNull String name) throws IOException {
        return Files.writeString(this.outside.resolve(name), CONTENTS);
    }


    @Test
    void the_folders_of_the_storage_should_need_no_permission() throws IOException {
        for (LocalFolder folder : List.of(this.files.getMapsFolder(), this.files.getReplaysFolder(), this.files.getSavesFolder(),
                                          this.files.getCacheFolder(), this.files.getStorageFolder())) {
            LocalFile file = folder.getFile("file.txt");

            file.writeText(CONTENTS);

            Assertions.assertTrue(Path.of(file.getLocation()).startsWith(this.storage), file.getLocation());
            Assertions.assertEquals(CONTENTS, file.readText());
        }
    }

    @Test
    void get_file_should_take_a_relative_path_in_the_storage_and_an_absolute_path_of_any_place() throws IOException {
        Path other = this.writeOutside("other.map");

        this.files.getFile("notes/first.txt").writeText(CONTENTS);

        Assertions.assertEquals(CONTENTS, this.files.getFile(this.storage.resolve("notes/first.txt").toString()).readText());
        Assertions.assertEquals(1, this.files.getFolder("notes").getFiles().size());
        Assertions.assertThrows(IllegalArgumentException.class, () -> this.files.getFile("../../other.map"));
        Assertions.assertThrows(PermissionDeniedException.class, () -> this.files.getFile(other.toString()).readText());
        Assertions.assertThrows(PermissionDeniedException.class, () -> this.files.getFolder(this.outside.toString()).getFiles());
    }

    @Test
    void choose_file_should_give_the_picked_file_to_read() throws IOException {
        Path picked = this.writeOutside("picked.map");

        this.writeOutside("other.map");
        this.prompt.setPick(Permission.ofReadFile(picked.toString()));

        LocalFile file = this.files.chooseFile(MAP_CHOICE).join();

        Assertions.assertNotNull(file);
        Assertions.assertEquals(CONTENTS, file.readText());
        Assertions.assertThrows(PermissionDeniedException.class, () -> file.writeText(""));
        Assertions.assertThrows(PermissionDeniedException.class, () -> this.files.getFile(this.outside.resolve("other.map").toString()).readText());
        Assertions.assertEquals(List.of(FileChoiceKind.FILE), this.prompt.kinds);
    }

    @Test
    void choose_files_should_give_every_picked_file() throws IOException {
        this.prompt.setPick(Permission.ofReadFile(this.writeOutside("first.map").toString()),
                            Permission.ofReadFile(this.writeOutside("second.map").toString()));

        List<LocalFile> chosen = this.files.chooseFiles(MAP_CHOICE).join();

        Assertions.assertEquals(List.of("first.map", "second.map"), chosen.stream().map(LocalFile::getName).toList());
        Assertions.assertEquals(CONTENTS, chosen.getLast().readText());
    }

    @Test
    void choose_folder_should_give_the_folder_with_what_is_in_it() throws IOException {
        this.writeOutside("first.map");
        this.prompt.setPick(Permission.ofReadFolder(this.outside.toString()));

        LocalFolder folder = this.files.chooseFolder(MAP_CHOICE).join();

        Assertions.assertNotNull(folder);
        Assertions.assertEquals(CONTENTS, folder.getFile("first.map").readText());
    }

    @Test
    void choose_save_file_should_give_a_file_to_write() throws IOException {
        Path picked = this.outside.resolve("new.map");

        this.prompt.setPick(Permission.ofWriteFile(picked.toString()));

        LocalFile file = this.files.chooseSaveFile(MAP_CHOICE).join();

        Assertions.assertNotNull(file);
        file.writeText(CONTENTS);
        Assertions.assertEquals(CONTENTS, Files.readString(picked));
        Assertions.assertThrows(IllegalArgumentException.class, () -> this.files.chooseSaveFile(new FileChoice.Builder().build()));
    }

    @Test
    void a_cancelled_or_failed_window_should_pick_nothing() {
        Assertions.assertNull(this.files.chooseFile(MAP_CHOICE).join());
        Assertions.assertNull(this.files.chooseFolder(MAP_CHOICE).join());
        Assertions.assertEquals(List.of(), this.files.chooseFiles(MAP_CHOICE).join());

        this.prompt.pick = CompletableFuture.failedFuture(Exceptions.newIllegalStateException("There is no window."));

        Assertions.assertNull(this.files.chooseSaveFile(MAP_CHOICE).join());
        Assertions.assertEquals(List.of(), this.files.chooseFiles(MAP_CHOICE).join());
    }

    @Test
    void a_picked_place_of_sc4j_should_count_as_not_picked() throws IOException {
        Path picked = this.writeOutside("picked.map");
        Path own = this.directory.resolve("install/settings.json");

        this.prompt.setPick(Permission.ofReadFile(own.toString()), Permission.ofReadFile(picked.toString()));

        Assertions.assertEquals(List.of("picked.map"), this.files.chooseFiles(MAP_CHOICE).join().stream().map(LocalFile::getName).toList());
    }
}
