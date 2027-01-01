package org.fogofwarlabs.sc4j.engine.mod.host;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.base.permission.*;
import org.fogofwarlabs.sc4j.base.system.OperatingSystemUtils;
import org.fogofwarlabs.sc4j.engine.mod.Mod;
import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.ModRegistration;
import org.fogofwarlabs.sc4j.engine.mod.test.TestModHost;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.fogofwarlabs.sc4j.manifest.ModManifest;
import org.fogofwarlabs.sc4j.manifest.ModManifestReader;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValuesException;
import org.fogofwarlabs.sc4j.manifest.version.EngineVersion;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * Tests the permissions a mod runs with: nobody to ask by default, those of the options, which must fit the mod and protect the install, and the
 * question for the links of the storage folder before the mod loads.
 */
final class ModHostPermissionsTest {
    private static final @NotNull String MANIFEST = """
                                                    {"format": 1, "id": "reader", "name": {"en": "Reader"}, "version": "1.0.0", "engine": "%s",
                                                     "entry": "org.example.ReaderMod"}
                                                    """.formatted(EngineVersion.CURRENT);
    private static final @NotNull String CONTENTS = "contents";

    /**
     * Uses files while the host loads it.
     */
    private static final class ReaderMod implements Mod {
        /**
         * Uses files of a context.
         */
        @FunctionalInterface
        private interface Reading {
            void read(@NotNull ModContext context) throws IOException;
        }

        private final @NotNull Reading reading;

        private ReaderMod(@NotNull Reading reading) {
            this.reading = reading;
        }

        @Override
        public void load(@NotNull ModContext context, @NotNull ModRegistration registration) throws ModException {
            try {
                this.reading.read(context);
            } catch (IOException exception) {
                throw ModException.create(exception, "The files cannot be read: {0}", exception.getMessage());
            }
        }

        @Override
        public void close() {
        }
    }

    private static @NotNull String read(@NotNull LocalFile file) throws IOException {
        try {
            return file.readText();
        } catch (PermissionDeniedException exception) {
            return "denied";
        }
    }

    @TempDir
    Path directory;

    private @NotNull InstallLayout install;
    private @NotNull Path storage;
    private @NotNull Path outside;
    private @NotNull List<@NotNull Path> links;

    @BeforeEach
    void createFolders() throws IOException {
        this.install = InstallLayout.of(this.directory.resolve("install"));
        this.storage = Files.createDirectories(this.install.getModLayout("reader").getStorageDirectory());
        this.outside = Files.createDirectories(this.directory.resolve("outside"));
        this.links   = new ArrayList<>();

        Files.writeString(this.outside.resolve("file.txt"), CONTENTS);
    }

    /**
     * Deletes the links, because the removal of the test folder leaves a junction whose folder is gone.
     */
    @AfterEach
    void deleteLinks() throws IOException {
        for (Path link : this.links) {
            Files.delete(link);
        }
    }

    /**
     * Links a folder: with a junction on Windows, which needs no privilege, else with a symbolic link.
     */
    private void createFolderLink(@NotNull Path link, @NotNull Path target) throws IOException, InterruptedException {
        if (OperatingSystemUtils.isCurrentSystemWindows()) {
            new ProcessBuilder("cmd", "/c", "mklink", "/J", link.toString(), target.toString()).redirectOutput(ProcessBuilder.Redirect.DISCARD)
                                                                                               .start()
                                                                                               .waitFor();
        } else {
            Files.createSymbolicLink(link, target);
        }

        this.links.add(link);
    }

    private @NotNull PermissionStore createStore(@NotNull Path ownFolder, @NotNull PermissionPrompt prompt) {
        return new PermissionStore(ownFolder, this.install.createProtectedPlaces(), prompt, Runnable::run);
    }

    /**
     * Loads and closes a mod that uses files.
     */
    private void load(@Nullable PermissionStore permissions, ReaderMod.@NotNull Reading reading) throws IOException,
                                                                                                        ManifestException,
                                                                                                        ModException,
                                                                                                        SettingValuesException {
        ModManifest manifest = ModManifestReader.parse(MANIFEST.getBytes(StandardCharsets.UTF_8));
        ModHostOptions options = TestModHost.createOptions(this.install.getRoot()).setPermissions(permissions).build();

        ModHost.open(InstanceModSource.of(manifest, new ReaderMod(reading)), options).close();
    }


    @Test
    void a_run_without_permissions_should_have_only_its_own_files() throws Exception {
        Permission permission = Permission.ofReadFolder(this.outside.toString());

        this.load(null, context -> {
            context.getFiles().getMapsFolder().getFile("own.txt").writeText(CONTENTS);

            Assertions.assertEquals(PermissionStatus.DENIED, context.getPermissions().request(permission).join());
            Assertions.assertEquals("denied", read(context.getFiles().getFolder(this.outside.toString()).getFile("file.txt")));
        });

        Assertions.assertEquals(CONTENTS, Files.readString(this.storage.resolve("maps/own.txt")));
    }

    @Test
    void a_mod_should_use_what_the_permissions_of_the_options_allow() throws Exception {
        Permission permission = Permission.ofReadFolder(this.outside.toString());

        this.load(this.createStore(this.storage, CompletableFuture::completedFuture), context -> {
            Assertions.assertEquals(PermissionStatus.GRANTED, context.getPermissions().request(permission).join());
            Assertions.assertEquals(CONTENTS, read(context.getFiles().getFolder(this.outside.toString()).getFile("file.txt")));
        });
    }

    @Test
    void open_should_refuse_the_permissions_of_another_mod_and_those_without_protected_places() {
        PermissionStore foreign = this.createStore(this.outside, PermissionPrompt.unavailable());
        PermissionStore unprotected = new PermissionStore(this.storage, PermissionPrompt.unavailable(), Runnable::run);

        Assertions.assertThrows(ModException.class, () -> this.load(foreign, context -> Assertions.fail("the mod loads")));
        Assertions.assertThrows(ModException.class, () -> this.load(unprotected, context -> Assertions.fail("the mod loads")));
    }

    @Test
    void open_should_ask_for_the_links_of_the_storage_folder_in_one_window_before_the_mod_loads() throws Exception {
        List<Set<Permission>> questions = new ArrayList<>();
        PermissionStore store = this.createStore(this.storage, permissions -> {
            questions.add(Set.copyOf(permissions));

            return CompletableFuture.completedFuture(permissions);
        });
        Path games = Files.createDirectories(this.directory.resolve("games"));
        Path removed = Files.createDirectories(this.directory.resolve("removed"));

        this.createFolderLink(this.storage.resolve("maps"), this.outside);
        this.createFolderLink(this.storage.resolve("games"), games);
        this.createFolderLink(this.storage.resolve("inside"), Files.createDirectories(this.storage.resolve("own")));
        this.createFolderLink(this.storage.resolve("dangling"), removed);
        Files.delete(removed);

        this.load(store, context -> {
            Assertions.assertEquals(List.of(Set.of(Permission.ofWriteFolder(this.outside.toString()), Permission.ofWriteFolder(games.toString()))),
                                    questions);
            Assertions.assertEquals(CONTENTS, context.getFiles().getMapsFolder().getFile("file.txt").readText());
        });

        Assertions.assertEquals(1, questions.size());
    }

    @Test
    void a_link_to_the_install_should_stay_closed() throws Exception {
        this.createFolderLink(this.storage.resolve("up"), this.install.getRoot());

        this.load(this.createStore(this.storage, CompletableFuture::completedFuture), context -> {
            LocalFolder up = context.getFiles().getStorageFolder().getFolder("up");

            Assertions.assertThrows(PermissionDeniedException.class, up::getFiles);
        });
    }
}
