package org.fogofwarlabs.sc4j.launcher.app;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

/**
 * Tests when the launcher looks for updates: the automatic look is due again a period after the last one.
 */
final class LauncherControllerTest {
    @Test
    void is_update_check_due_should_wait_the_period_after_the_last_check() {
        Instant start = Instant.parse("2026-11-21T10:00:00Z");

        Assertions.assertTrue(LauncherController.isUpdateCheckDue(null, start), "the first check");
        Assertions.assertFalse(LauncherController.isUpdateCheckDue(start, start.plus(Duration.ofMinutes(29))), "within the period");
        Assertions.assertTrue(LauncherController.isUpdateCheckDue(start, start.plus(Duration.ofMinutes(30))), "after the period");
        Assertions.assertTrue(LauncherController.isUpdateCheckDue(start, start.plus(Duration.ofDays(1))), "after a long sleep");
    }
}
