package org.fogofwarlabs.sc4j.catalog;

import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.base.work.DirectWorkService;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.catalog.github.ReleaseRepository;
import org.fogofwarlabs.sc4j.catalog.test.ReleaseServerScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Tests the release status against a local stand-in for GitHub: a check that reads the latest release once as a task of its lane, a check
 * whose read fails, a check through a reader of its own, and a status that never changes, with the checks run inline on a direct work service.
 */
final class ReleaseStatusTest {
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

    ReleaseStatusTest() {
        this.work = new DirectWorkService().getRoot();
    }

    @Test
    void a_checked_status_reads_the_latest_release_when_first_asked() throws IOException, InterruptedException {
        try (ReleaseServerScenario server = ReleaseServerScenario.start()) {
            ReleaseStatus status = ReleaseStatus.ofRepository(RUNNING, server.getApi(), requireRepository(), this.work.getBlocking());

            server.addRelease(REPOSITORY, "v" + LATEST, Map.of());

            Assertions.assertEquals(ReleaseState.UPDATE_AVAILABLE, awaitState(status), "the release was added before the status was asked");
            Assertions.assertEquals(LATEST, status.getLatestVersion());
            Assertions.assertEquals(RUNNING, status.getRunningVersion());
        }
    }

    @Test
    void a_failed_read_leaves_the_state_unknown() throws IOException, InterruptedException {
        try (ReleaseServerScenario server = ReleaseServerScenario.start()) {
            ReleaseStatus status = ReleaseStatus.ofRepository(RUNNING, server.getApi(), requireRepository(), this.work.getBlocking());

            Assertions.assertEquals(ReleaseState.UNKNOWN, awaitState(status), "a repository without release");
            Assertions.assertNull(status.getLatestVersion());
        }
    }

    @Test
    void a_status_of_a_reader_reads_once_and_compares_the_latest_version_with_the_running_one() throws InterruptedException {
        AtomicInteger reads = new AtomicInteger();
        ReleaseStatus newer = ReleaseStatus.ofReader(RUNNING, () -> {
            reads.incrementAndGet();

            return LATEST;
        }, this.work.getBlocking());
        ReleaseStatus same = ReleaseStatus.ofReader(LATEST, () -> LATEST, this.work.getBlocking());

        Assertions.assertEquals(ReleaseState.UPDATE_AVAILABLE, awaitState(newer));
        Assertions.assertEquals(LATEST, newer.getLatestVersion());
        Assertions.assertEquals(1, reads.get(), "the status reads once");
        Assertions.assertEquals(ReleaseState.UP_TO_DATE, awaitState(same));
    }

    @Test
    void a_fixed_status_keeps_its_state_and_refuses_a_state_that_does_not_go_with_its_version() {
        ReleaseStatus status = ReleaseStatus.of(RUNNING, ReleaseState.UP_TO_DATE, RUNNING);

        Assertions.assertEquals(ReleaseState.UP_TO_DATE, status.getState());
        Assertions.assertEquals(RUNNING, status.getLatestVersion());
        Assertions.assertEquals(ReleaseState.UNKNOWN, ReleaseStatus.of(RUNNING, ReleaseState.UNKNOWN, null).getState());
        Assertions.assertThrows(IllegalArgumentException.class, () -> ReleaseStatus.of(RUNNING, ReleaseState.CHECKING, null));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ReleaseStatus.of(RUNNING, ReleaseState.UPDATE_AVAILABLE, null));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ReleaseStatus.of(RUNNING, ReleaseState.UNKNOWN, LATEST));
    }
}
