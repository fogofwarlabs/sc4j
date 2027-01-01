package org.fogofwarlabs.sc4j.install;

import org.fogofwarlabs.sc4j.base.permission.ProtectedPlaces;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Tests the install folders, the owner layouts, the layout of a mod, the places closed to mods and finding the install from a program's class location.
 */
final class InstallLayoutTest {
    @Test
    void install_layout_places_every_folder_below_the_install(@TempDir @NotNull Path directory) {
        InstallLayout install = InstallLayout.of(directory);
        Path userData = directory.resolve("userdata");

        Assertions.assertEquals(directory.resolve("launcher"), install.getLauncherDirectory());
        Assertions.assertEquals(directory.resolve("runtime"), install.getRuntimeDirectory());
        Assertions.assertEquals(directory.resolve("java"), install.getJavaDirectory());
        Assertions.assertEquals(directory.resolve("mods"), install.getModsDirectory());
        Assertions.assertEquals(userData, install.getUserDataDirectory());
        Assertions.assertEquals(userData.resolve("shared-settings.json"), install.getSharedSettingsFile());
        Assertions.assertEquals(directory.resolve("runtime").resolve("bin").resolve("sc4j-runtime.bat"),
                                install.getRuntimeScript("sc4j-runtime.bat"));
    }

    @Test
    void owner_layouts_place_their_files_where_the_install_keeps_them(@TempDir @NotNull Path directory) {
        InstallLayout install = InstallLayout.of(directory);
        Path userData = directory.resolve("userdata");
        LauncherFiles launcher = install.getLauncherFiles();
        BeaconLinkFiles beaconLink = install.getBeaconLinkFiles();
        TranslationFiles translation = install.getTranslationFiles();

        Assertions.assertEquals(userData.resolve("launcher.json"), launcher.getSettingsFile());
        Assertions.assertEquals(userData.resolve("mod-sources.json"), launcher.getModSourcesFile());
        Assertions.assertEquals(userData.resolve("permissions.json"), launcher.getPermissionsFile());
        Assertions.assertEquals(userData.resolve("run"), launcher.getRunDirectory());
        Assertions.assertEquals(directory.resolve(".cache").resolve("update"), launcher.getUpdateDirectory());

        Assertions.assertEquals(directory.resolve("launcher").resolve("seeds.json"), beaconLink.getSeedsFile());
        Assertions.assertEquals(userData.resolve("beaconlink"), beaconLink.getDirectory());
        Assertions.assertEquals(userData.resolve("beaconlink").resolve("nodes.json"), beaconLink.getNodesFile());
        Assertions.assertEquals(userData.resolve("beaconlink").resolve("peers.json"), beaconLink.getPeersFile());
        Assertions.assertEquals(userData.resolve("beaconlink").resolve("node.json"), beaconLink.getNodeSettingsFile());
        Assertions.assertEquals(userData.resolve("beaconlink").resolve("peer.key"), beaconLink.getPeerKeyFile());
        Assertions.assertEquals(userData.resolve("beaconlink").resolve("node.lock"), beaconLink.getNodeLockFile());

        Assertions.assertEquals(userData.resolve("translation").resolve("presets").resolve("nllb"), translation.getPresetDirectory("nllb"));
        Assertions.assertEquals(userData.resolve("translation").resolve("cache"), translation.getCacheDirectory());
    }

    @Test
    void mod_layout_places_every_file_of_the_mod_below_the_user_data(@TempDir @NotNull Path directory) {
        ModLayout layout = InstallLayout.of(directory).getModLayout("my-mod");
        Path userData = directory.resolve("userdata");
        Path storage = userData.resolve("mods").resolve("my-mod");

        Assertions.assertEquals(storage.resolve("settings.json"), layout.getSettingsFile());
        Assertions.assertEquals(userData.resolve("logs").resolve("my-mod"), layout.getLogDirectory());
        Assertions.assertEquals(storage, layout.getStorageDirectory());
        Assertions.assertEquals(storage.resolve("options.json"), layout.getOptionsFile());
        Assertions.assertEquals(storage.resolve("maps"), layout.getMapsDirectory());
        Assertions.assertEquals(storage.resolve("replays"), layout.getReplaysDirectory());
        Assertions.assertEquals(storage.resolve("saves"), layout.getSavesDirectory());
        Assertions.assertEquals(storage.resolve("cache"), layout.getCacheDirectory());

        Assertions.assertThrows(IllegalArgumentException.class, () -> InstallLayout.of(directory).getModLayout("../other"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> InstallLayout.of(directory).getModLayout(""));
    }

    @Test
    void mod_layout_resolves_paths_and_declared_folders_inside_the_storage_folder(@TempDir @NotNull Path directory) {
        ModLayout layout = InstallLayout.of(directory).getModLayout("my-mod");
        Path storage = layout.getStorageDirectory();

        Assertions.assertEquals(storage.resolve("replays").resolve("last.sc4r"), layout.resolve("replays/last.sc4r"));
        Assertions.assertEquals(storage, layout.resolve("."));
        Assertions.assertEquals(storage.resolve("replays").resolve("auto"), layout.resolveFolder("replays/auto"));

        Assertions.assertThrows(IllegalArgumentException.class, () -> layout.resolve("../other"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> layout.resolve(directory.toString()));
        Assertions.assertThrows(IllegalArgumentException.class, () -> layout.resolveFolder("."));
    }

    @Test
    void protected_places_cover_the_install_except_the_storage_of_the_mods(@TempDir @NotNull Path directory) throws IOException {
        InstallLayout install = InstallLayout.of(Files.createDirectories(directory.resolve("sc4j")));
        Path storage = install.getModLayout("my-mod").getStorageDirectory();
        Path game = Files.createDirectories(directory.resolve("game"));
        ProtectedPlaces places = install.createProtectedPlaces();

        Files.createDirectories(storage.resolve("maps"));

        Assertions.assertTrue(places.isProtected(install.getRoot()));
        Assertions.assertTrue(places.isProtected(directory), "a folder that holds the install");
        Assertions.assertTrue(places.isProtected(install.getModsDirectory().resolve("my-mod.jar")));
        Assertions.assertTrue(places.isProtected(install.getLauncherFiles().getPermissionsFile()));
        Assertions.assertTrue(places.isProtected(storage.getParent()), "the folder of every storage");

        Assertions.assertFalse(places.isProtected(storage.resolve("maps")));
        Assertions.assertFalse(places.isProtected(game));
        Assertions.assertFalse(places.isProtected(directory.resolve("missing").resolve("file")));
    }

    @Test
    void from_code_location_should_find_installs_and_the_development_install(@TempDir @NotNull Path directory) {
        Path installedJar = directory.resolve("runtime").resolve("lib").resolve("sc4j-runtime-0.1.0.jar");
        Path classFolder = directory.resolve("sc4j-runtime").resolve("build").resolve("classes").resolve("java").resolve("main");
        InstallLayout installed = InstallLayout.fromCodeLocation(installedJar, InstallLayout.RUNTIME_FOLDER);
        InstallLayout development = InstallLayout.fromCodeLocation(classFolder, InstallLayout.RUNTIME_FOLDER);

        Assertions.assertEquals(directory, installed == null ? null : installed.getRoot());
        Assertions.assertEquals(directory.resolve("build").resolve("dev-install"), development == null ? null : development.getRoot());

        Assertions.assertNull(InstallLayout.fromCodeLocation(directory.resolve("lib").resolve("sc4j-runtime.jar"), InstallLayout.RUNTIME_FOLDER));
        Assertions.assertNull(InstallLayout.fromCodeLocation(installedJar, InstallLayout.LAUNCHER_FOLDER));
        Assertions.assertNull(InstallLayout.fromCodeLocation(directory.resolve("other"), InstallLayout.RUNTIME_FOLDER));
    }
}
