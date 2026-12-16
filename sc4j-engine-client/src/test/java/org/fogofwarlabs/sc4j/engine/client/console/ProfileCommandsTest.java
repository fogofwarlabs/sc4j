package org.fogofwarlabs.sc4j.engine.client.console;

import org.fogofwarlabs.sc4j.engine.profile.Profile;
import org.fogofwarlabs.sc4j.engine.profile.ProfileReport;
import org.fogofwarlabs.sc4j.engine.profile.ProfileSection;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

/**
 * Tests that {@code /perf} shows the last report of a client's frame profile and explains itself in its help.
 */
final class ProfileCommandsTest {
    private static final int PAGE_LINES = 40;
    private static final long FRAME_NANOSECONDS = 4_000_000L;
    private static final @NotNull Duration REPORT_INTERVAL = Duration.ofSeconds(10);

    @Test
    void perf_shows_the_last_report_once_a_session_made_one() {
        long[] now = {0L};
        Profile profile = new Profile("client", REPORT_INTERVAL, () -> now[0]);
        ProfileSection draw = profile.addSection("draw");
        ConsoleCommandRegistry registry = new ConsoleCommandRegistry(PAGE_LINES);

        new ProfileCommands(profile).register(registry);

        Assertions.assertEquals(List.of("No report yet."), registry.runPaged("/perf"));

        profile.startSession();
        profile.beginFrame();
        draw.begin();
        now[0] += FRAME_NANOSECONDS;
        draw.end();
        profile.endFrame();

        ProfileReport report = profile.endSession();

        Assertions.assertNotNull(report);
        Assertions.assertEquals(report.formatLines(), registry.runPaged("/perf"));
    }

    @Test
    void the_help_of_perf_explains_the_report_lines() {
        ConsoleCommandRegistry registry = new ConsoleCommandRegistry(PAGE_LINES);

        new ProfileCommands(new Profile("client", REPORT_INTERVAL)).register(registry);

        String help = String.join(" ", registry.runPaged("/help perf"));

        Assertions.assertTrue(help.contains("one every " + REPORT_INTERVAL.toSeconds() + " seconds"), help);
        Assertions.assertTrue(help.contains("Report lines:"), help);
        Assertions.assertTrue(help.contains("/perf"), help);
    }
}
