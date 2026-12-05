package org.fogofwarlabs.sc4j.install;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

/**
 * Tests the install folders, the owner layouts, the files of a mod and finding the install from a program's class location.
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
    void mod_files_place_every_file_of_the_mod_below_the_user_data(@TempDir @NotNull Path directory) {
        ModFiles files = InstallLayout.of(directory).getModFiles("my-mod");
        Path userData = directory.resolve("userdata");
        Path storage = userData.resolve("mods").resolve("my-mod");

        Assertions.assertEquals(storage.resolve("settings.json"), files.getSettingsFile());
        Assertions.assertEquals(userData.resolve("logs").resolve("my-mod"), files.getLogDirectory());
        Assertions.assertEquals(storage, files.getStorageDirectory());
        Assertions.assertEquals(storage.resolve("options.json"), files.getOptionsFile());
        Assertions.assertEquals(storage.resolve("maps"), files.getMapsDirectory());
        Assertions.assertEquals(storage.resolve("replays"), files.getReplaysDirectory());
        Assertions.assertEquals(storage.resolve("saves"), files.getSavesDirectory());
        Assertions.assertEquals(storage.resolve("cache"), files.getCacheDirectory());

        Assertions.assertThrows(IllegalArgumentException.class, () -> InstallLayout.of(directory).getModFiles("../other"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> InstallLayout.of(directory).getModFiles(""));
    }

    @Test
    void mod_files_resolve_paths_and_declared_folders_inside_the_storage_folder(@TempDir @NotNull Path directory) {
        ModFiles files = InstallLayout.of(directory).getModFiles("my-mod");
        Path storage = files.getStorageDirectory();

        Assertions.assertEquals(storage.resolve("replays").resolve("last.sc4r"), files.resolve("replays/last.sc4r"));
        Assertions.assertEquals(storage, files.resolve("."));
        Assertions.assertEquals(storage.resolve("replays").resolve("auto"), files.resolveFolder("replays/auto"));

        Assertions.assertThrows(IllegalArgumentException.class, () -> files.resolve("../other"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> files.resolve(directory.toString()));
        Assertions.assertThrows(IllegalArgumentException.class, () -> files.resolveFolder("."));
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
