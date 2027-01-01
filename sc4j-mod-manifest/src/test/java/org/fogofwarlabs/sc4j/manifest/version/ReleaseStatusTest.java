package org.fogofwarlabs.sc4j.manifest.version;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.base.work.DirectWorkService;
import org.fogofwarlabs.sc4j.base.work.WorkLane;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Tests the release status over readers of a test, with the check run inline on a direct work service.
 */
final class ReleaseStatusTest {
    private static final @NotNull SemanticVersion RUNNING = SemanticVersion.parse("1.1.0");
    private static final @NotNull SemanticVersion LATEST = SemanticVersion.parse("1.2.0");

    private final @NotNull WorkLane lane;

    ReleaseStatusTest() {
        this.lane = new DirectWorkService().getRoot().getBlocking();
    }

    @Test
    void of_reader_should_read_once_when_first_asked_and_compare_the_versions() {
        AtomicInteger reads = new AtomicInteger();
        ReleaseStatus newer = ReleaseStatus.ofReader(RUNNING, () -> {
            reads.incrementAndGet();

            return LATEST;
        }, this.lane);
        ReleaseStatus same = ReleaseStatus.ofReader(LATEST, () -> LATEST, this.lane);

        Assertions.assertEquals(0, reads.get());

        newer.getState();

        Assertions.assertEquals(ReleaseState.UPDATE_AVAILABLE, newer.getState());
        Assertions.assertEquals(LATEST, newer.findLatestVersion());
        Assertions.assertEquals(RUNNING, newer.getRunningVersion());
        Assertions.assertEquals(1, reads.get());

        same.getState();

        Assertions.assertEquals(ReleaseState.UP_TO_DATE, same.getState());
    }

    @Test
    void of_reader_should_leave_the_state_unknown_when_the_read_fails() {
        ReleaseStatus status = ReleaseStatus.ofReader(RUNNING, () -> {
            throw Exceptions.newIOException("no answer");
        }, this.lane);

        status.getState();

        Assertions.assertEquals(ReleaseState.UNKNOWN, status.getState());
        Assertions.assertNull(status.findLatestVersion());
    }

    @Test
    void of_should_keep_its_state_and_refuse_a_state_that_does_not_go_with_its_version() {
        ReleaseStatus status = ReleaseStatus.of(RUNNING, ReleaseState.UP_TO_DATE, RUNNING);

        Assertions.assertEquals(ReleaseState.UP_TO_DATE, status.getState());
        Assertions.assertEquals(RUNNING, status.findLatestVersion());
        Assertions.assertEquals(ReleaseState.UNKNOWN, ReleaseStatus.of(RUNNING, ReleaseState.UNKNOWN, null).getState());
        Assertions.assertThrows(IllegalArgumentException.class, () -> ReleaseStatus.of(RUNNING, ReleaseState.CHECKING, null));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ReleaseStatus.of(RUNNING, ReleaseState.UPDATE_AVAILABLE, null));
        Assertions.assertThrows(IllegalArgumentException.class, () -> ReleaseStatus.of(RUNNING, ReleaseState.UNKNOWN, LATEST));
    }
}
