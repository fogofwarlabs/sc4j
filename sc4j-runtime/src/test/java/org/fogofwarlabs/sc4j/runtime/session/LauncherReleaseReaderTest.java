package org.fogofwarlabs.sc4j.runtime.session;

import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.base.work.WorkService;
import org.fogofwarlabs.sc4j.base.work.WorkSettings;
import org.fogofwarlabs.sc4j.catalog.ReleaseCodecUtils;
import org.fogofwarlabs.sc4j.catalog.github.ReleaseException;
import org.fogofwarlabs.sc4j.catalog.github.ReleaseProblem;
import org.fogofwarlabs.sc4j.manifest.version.ReleaseReader;
import org.fogofwarlabs.sc4j.runtime.link.LauncherLinkAddress;
import org.fogofwarlabs.sc4j.runtime.link.LauncherLinkClient;
import org.fogofwarlabs.sc4j.runtime.link.LauncherLinkServer;
import org.fogofwarlabs.sc4j.runtime.link.SocketTempDirFactory;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Tests the run's read of the latest release over a launcher link in the same process: the launcher's answer is the latest version and the
 * run reads nothing itself, a launcher without the release service hands the read to the fallback reader, and a look that could not read the
 * release or an answer that does not come in time fails the read.
 */
final class LauncherReleaseReaderTest {
    private static final @NotNull String VERSION = "0.1.0-TEST";
    private static final @NotNull String SOCKET_NAME = "t.sock";
    private static final @NotNull SemanticVersion LAUNCHER_LATEST = SemanticVersion.parse("1.2.0");
    private static final @NotNull SemanticVersion FALLBACK_LATEST = SemanticVersion.parse("1.1.0");
    private static final @NotNull Duration SHORT_TIMEOUT = Duration.ofMillis(200);

    private @NotNull WorkService service;

    @BeforeEach
    void createService() {
        this.service = WorkService.create(WorkSettings.createDefault());
    }

    @AfterEach
    void closeService() {
        this.service.close();
    }

    @Test
    void reader_takes_the_launchers_answer_and_reads_itself_only_when_the_launcher_fails_the_request(@TempDir(factory = SocketTempDirFactory.class) @NotNull Path directory) throws Exception {
        AtomicInteger fallbackReads = new AtomicInteger();
        ReleaseReader fallback = () -> {
            fallbackReads.incrementAndGet();

            return FALLBACK_LATEST;
        };

        try (LauncherLinkServer server = this.openServer(directory);
             LauncherLinkClient client = LauncherLinkClient.connect(server.getAddress(), VERSION, this.service.getRoot())) {
            LauncherReleaseReader reader = new LauncherReleaseReader(client, fallback);

            Assertions.assertEquals(FALLBACK_LATEST, reader.readLatestVersion(), "the launcher has no release service");
            Assertions.assertEquals(1, fallbackReads.get());

            server.register(ReleaseCodecUtils.SERVICE_NAME,
                            payload -> CompletableFuture.completedFuture(ReleaseCodecUtils.encodeLatestVersion(LAUNCHER_LATEST)));

            Assertions.assertEquals(LAUNCHER_LATEST, reader.readLatestVersion());
            Assertions.assertEquals(1, fallbackReads.get(), "the run reads nothing itself");
        }
    }

    @Test
    void reader_fails_after_a_look_that_could_not_read_the_release_and_without_an_answer_in_time(@TempDir(factory = SocketTempDirFactory.class) @NotNull Path directory) throws Exception {
        ReleaseReader fallback = () -> Assertions.fail("the launcher answers");
        AtomicInteger requests = new AtomicInteger();

        try (LauncherLinkServer server = this.openServer(directory);
             LauncherLinkClient client = LauncherLinkClient.connect(server.getAddress(), VERSION, this.service.getRoot())) {
            LauncherReleaseReader reader = new LauncherReleaseReader(client, fallback, SHORT_TIMEOUT);

            server.register(ReleaseCodecUtils.SERVICE_NAME, payload -> {
                if (requests.getAndIncrement() == 0) {
                    return CompletableFuture.completedFuture(ReleaseCodecUtils.encodeLatestVersion(null));
                }

                return new CompletableFuture<>();
            });

            ReleaseException unread = Assertions.assertThrows(ReleaseException.class, reader::readLatestVersion);
            ReleaseException late = Assertions.assertThrows(ReleaseException.class, reader::readLatestVersion);

            Assertions.assertEquals(ReleaseProblem.UNAVAILABLE, unread.getProblem(), "the look could not read the release");
            Assertions.assertEquals(ReleaseProblem.UNAVAILABLE, late.getProblem(), "the launcher does not answer in time");
            Assertions.assertEquals(2, requests.get());
        }
    }

    private @NotNull LauncherLinkServer openServer(@NotNull Path directory) throws Exception {
        return LauncherLinkServer.open(LauncherLinkAddress.create(directory.resolve(SOCKET_NAME)), VERSION, this.service.getRoot());
    }
}
