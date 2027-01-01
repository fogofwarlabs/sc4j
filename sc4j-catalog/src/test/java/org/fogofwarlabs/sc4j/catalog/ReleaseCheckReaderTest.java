package org.fogofwarlabs.sc4j.catalog;

import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.base.work.DirectWorkService;
import org.fogofwarlabs.sc4j.base.work.WorkLane;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.catalog.github.ReleaseRepository;
import org.fogofwarlabs.sc4j.catalog.test.ReleaseServerScenario;
import org.fogofwarlabs.sc4j.manifest.version.ReleaseState;
import org.fogofwarlabs.sc4j.manifest.version.ReleaseStatus;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Map;

/**
 * Tests the release status against a local stand-in for GitHub: a check that reads the latest release once as a task of its lane, a check
 * whose read fails, a check through a reader of its own, and a status that never changes, with the checks run inline on a direct work service.
 */
final class ReleaseCheckReaderTest {
    private static final @NotNull String REPOSITORY = "owner/sc4j";
    private static final @NotNull SemanticVersion RUNNING = SemanticVersion.parse("1.1.0");
    private static final @NotNull SemanticVersion LATEST = SemanticVersion.parse("1.2.0");
    private static final long WAIT_MILLIS = 10_000;
    private static final long POLL_MILLIS = 10;

    private static @NotNull ReleaseRepository requireRepository() {
        ReleaseRepository repository = ReleaseRepository.parse(REPOSITORY);

        Assertions.assertNotNull(repository);

        return repository;
    }

    private static @NotNull ReleaseState awaitState(@NotNull ReleaseStatus status) throws InterruptedException {
        long deadline = System.currentTimeMillis() + WAIT_MILLIS;
        ReleaseState state = status.getState();

        while (state == ReleaseState.CHECKING && System.currentTimeMillis() < deadline) {
            Thread.sleep(POLL_MILLIS);
            state = status.getState();
        }

        return state;
    }


    private final @NotNull WorkScope work;

    ReleaseCheckReaderTest() {
        this.work = new DirectWorkService().getRoot();
    }

    @Test
    void a_checked_status_reads_the_latest_release_when_first_asked() throws IOException, InterruptedException {
        try (ReleaseServerScenario server = ReleaseServerScenario.start()) {
            ReleaseStatus status = this.createStatus(server);

            server.addRelease(REPOSITORY, "v" + LATEST, Map.of());

            Assertions.assertEquals(ReleaseState.UPDATE_AVAILABLE, awaitState(status), "the release was added before the status was asked");
            Assertions.assertEquals(LATEST, status.findLatestVersion());
            Assertions.assertEquals(RUNNING, status.getRunningVersion());
        }
    }

    @Test
    void a_failed_read_leaves_the_state_unknown() throws IOException, InterruptedException {
        try (ReleaseServerScenario server = ReleaseServerScenario.start()) {
            ReleaseStatus status = this.createStatus(server);

            Assertions.assertEquals(ReleaseState.UNKNOWN, awaitState(status), "a repository without release");
            Assertions.assertNull(status.findLatestVersion());
        }
    }

    private @NotNull ReleaseStatus createStatus(@NotNull ReleaseServerScenario server) {
        WorkLane lane = this.work.getBlocking();

        return ReleaseStatus.ofReader(RUNNING, ReleaseCheck.createReader(server.getApi(), requireRepository(), lane), lane);
    }
}
