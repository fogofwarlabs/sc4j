package org.fogofwarlabs.sc4j.launcher.app;

import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.catalog.ReleaseCodecUtils;
import org.fogofwarlabs.sc4j.catalog.github.ReleaseClient;
import org.fogofwarlabs.sc4j.catalog.github.ReleaseException;
import org.fogofwarlabs.sc4j.catalog.github.ReleaseProblem;
import org.fogofwarlabs.sc4j.catalog.github.ReleaseRepository;
import org.fogofwarlabs.sc4j.catalog.test.ReleaseServerScenario;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.launcher.settings.LauncherSettings;
import org.fogofwarlabs.sc4j.launcher.update.LauncherRelease;
import org.fogofwarlabs.sc4j.launcher.update.LauncherReleaseService;
import org.fogofwarlabs.sc4j.launcher.update.LauncherUpdater;
import org.fogofwarlabs.sc4j.launcher.update.PackagePlatform;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;

/**
 * Tests the launcher's looks for a newer launcher version: the Update dialog of a newer version opens by itself once per version and run,
 * once logged in, while no game runs and not for a skipped version, and a look hands the runtimes the latest version it read.
 */
final class LauncherUpdatesTest {
    private static final @NotNull String UPDATE_REPOSITORY = "owner/sc4j";
    private static final @NotNull String MISSING_REPOSITORY = "owner/missing";
    private static final @NotNull SemanticVersion LATEST = SemanticVersion.parse("1.2.0");

    @Test
    void is_offered_should_open_the_dialog_once_for_a_newer_version_that_is_not_skipped(@TempDir @NotNull Path directory) throws Exception {
        try (ReleaseServerScenario server = ReleaseServerScenario.start()) {
            LauncherUpdater updater = new LauncherUpdater(InstallLayout.of(directory), new ReleaseClient(server.getApi()), PackagePlatform.LINUX_X64);
            ReleaseRepository repository = ReleaseRepository.parse(UPDATE_REPOSITORY);
            SemanticVersion olderSkipped = SemanticVersion.parseTag("1.1.5");

            Assertions.assertNotNull(repository);
            Assertions.assertNotNull(olderSkipped);

            server.addCheckedRelease(UPDATE_REPOSITORY, "v1.2.0", Map.of("SC4J-1.2.0-linux-x64.zip", new byte[]{1}));

            LauncherRelease newer = updater.findUpdate(repository, SemanticVersion.parseTag("1.1.0"));

            Assertions.assertNotNull(newer);

            LauncherSettings skipped = LauncherSettings.DEFAULT.withSkippedVersion(newer.getVersion());

            Assertions.assertTrue(LauncherUpdates.isOffered(newer, LauncherSettings.DEFAULT, true, false, null), "newer");
            Assertions.assertFalse(LauncherUpdates.isOffered(updater.findUpdate(repository, SemanticVersion.parseTag("1.2.0")),
                                                             LauncherSettings.DEFAULT, true, false, null), "same");
            Assertions.assertFalse(LauncherUpdates.isOffered(newer, skipped, true, false, null), "skipped");
            Assertions.assertTrue(LauncherUpdates.isOffered(newer, LauncherSettings.DEFAULT.withSkippedVersion(olderSkipped), true, false, null),
                                  "a release after the skipped one");
            Assertions.assertFalse(LauncherUpdates.isOffered(newer, LauncherSettings.DEFAULT, true, true, null), "running game");
            Assertions.assertFalse(LauncherUpdates.isOffered(newer, LauncherSettings.DEFAULT, false, false, null), "login step");
            Assertions.assertFalse(LauncherUpdates.isOffered(newer, LauncherSettings.DEFAULT, true, false, SemanticVersion.parseTag("v1.2.0")),
                                   "once per version");
            Assertions.assertTrue(LauncherUpdates.isOffered(newer, LauncherSettings.DEFAULT, true, false, olderSkipped),
                                  "a release after the one offered");
        }
    }

    @Test
    void look_should_hand_the_release_service_the_read_version_also_without_a_platform_package(@TempDir @NotNull Path directory) throws Exception {
        try (ReleaseServerScenario server = ReleaseServerScenario.start()) {
            LauncherUpdater updater = new LauncherUpdater(InstallLayout.of(directory), new ReleaseClient(server.getApi()), PackagePlatform.LINUX_X64);
            LauncherReleaseService releaseService = new LauncherReleaseService();
            ReleaseRepository repository = ReleaseRepository.parse(UPDATE_REPOSITORY);
            ReleaseRepository missing = ReleaseRepository.parse(MISSING_REPOSITORY);
            SemanticVersion running = SemanticVersion.parseTag("1.1.0");

            Assertions.assertNotNull(repository);
            Assertions.assertNotNull(missing);
            Assertions.assertTrue(releaseService.handle(ReleaseCodecUtils.encodeRequest()).isCompletedExceptionally(), "no look yet");

            server.addCheckedRelease(UPDATE_REPOSITORY, "v1.2.0", Map.of("SC4J-1.2.0-windows-x64.zip", new byte[]{1}));
            releaseService.startLook();

            ReleaseException withoutPackage = Assertions.assertThrows(ReleaseException.class,
                                                                      () -> LauncherUpdates.look(updater, releaseService, repository, running));

            Assertions.assertEquals(ReleaseProblem.PLATFORM_MISSING, withoutPackage.getProblem());
            Assertions.assertEquals(LATEST,
                                    ReleaseCodecUtils.decodeLatestVersion(releaseService.handle(ReleaseCodecUtils.encodeRequest()).getNow(null)),
                                    "the runs get the version the look read");

            releaseService.startLook();

            Assertions.assertThrows(ReleaseException.class, () -> LauncherUpdates.look(updater, releaseService, missing, running));
            Assertions.assertArrayEquals(new byte[0], releaseService.handle(ReleaseCodecUtils.encodeRequest()).getNow(null),
                                         "a look that could not read the release answers no version");
        }
    }
}
