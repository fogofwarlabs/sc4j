package org.fogofwarlabs.sc4j.engine.profile;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

/**
 * Tests that a {@link Profile} measures its sections and counters per frame and reports the report intervals and sessions.
 */
final class ProfileTest {
    private static final long MILLISECOND = 1_000_000L;

    private static final @NotNull String LOOP_NAME = "test";
    private static final @NotNull Duration LONG_INTERVAL = Duration.ofSeconds(100);

    private static final int FRAME_COUNT = 100;
    private static final int SPIKE_EVERY = 20;
    private static final int SPIKE_COUNT = FRAME_COUNT / SPIKE_EVERY;
    private static final long NORMAL_MILLISECONDS = 1;
    private static final long SPIKE_MILLISECONDS = 20;
    private static final long WINDOW_MILLISECONDS = (FRAME_COUNT - SPIKE_COUNT) * NORMAL_MILLISECONDS + SPIKE_COUNT * SPIKE_MILLISECONDS;
    private static final long AVERAGE_NANOSECONDS = WINDOW_MILLISECONDS * MILLISECOND / FRAME_COUNT;
    private static final long BUCKET_PERCENT = 13;

    private static final long BUDGET_MILLISECONDS = 10;

    /**
     * A clock that moves only when the test advances it.
     */
    private static final class ManualClock implements LongSupplier {
        private long nanoseconds;

        private ManualClock() {
            this.nanoseconds = 0L;
        }

        /**
         * @return the clock time in nanoseconds
         */
        @Override
        public long getAsLong() {
            return this.nanoseconds;
        }

        private void advanceMilliseconds(long milliseconds) {
            this.nanoseconds += milliseconds * MILLISECOND;
        }
    }

    /**
     * Counts the sampled frames for the interval reports and describes a fixed text for the session.
     */
    private static final class NoteSource implements ProfileSource {
        private int samples;

        private NoteSource() {
            this.samples = 0;
        }

        /**
         * @return the name of the source in the reports
         */
        @Override
        public @NotNull String getName() {
            return "note";
        }


        /**
         * Counts the frame.
         *
         * @param profile the profile whose frame ends
         */
        @Override
        public void sample(@NotNull Profile profile) {
            this.samples++;
        }

        /**
         * @return the text with the number of sampled frames
         */
        @Override
        public @Nullable String describe() {
            return "sampled " + this.samples;
        }

        /**
         * @return the fixed description of a session
         */
        @Override
        public @Nullable String describeSession() {
            return "session note";
        }
    }

    private static void runFrame(@NotNull Profile profile, @NotNull ManualClock clock, @NotNull ProfileSection section, long milliseconds) {
        profile.beginFrame();
        section.begin();
        clock.advanceMilliseconds(milliseconds);
        section.end();
        profile.endFrame();
    }

    @Test
    void a_report_interval_gives_the_average_percentile_and_largest_time_of_a_section() {
        ManualClock clock = new ManualClock();
        Profile profile = new Profile(LOOP_NAME, Duration.ofMillis(WINDOW_MILLISECONDS), clock);
        ProfileSection work = profile.addSection("work");

        profile.startSession();

        for (int frame = 1; frame <= FRAME_COUNT; frame++) {
            runFrame(profile, clock, work, frame % SPIKE_EVERY == 0 ? SPIKE_MILLISECONDS : NORMAL_MILLISECONDS);
        }

        ProfileReport report = profile.getLastReport();

        Assertions.assertNotNull(report, "the interval is over after the last frame");
        Assertions.assertFalse(report.isSession());
        Assertions.assertEquals(FRAME_COUNT, report.getFrames());

        SectionStatistics statistics = report.findSection("work");

        Assertions.assertNotNull(statistics);
        Assertions.assertEquals(AVERAGE_NANOSECONDS, statistics.getAverageNanoseconds());
        Assertions.assertEquals(SPIKE_MILLISECONDS * MILLISECOND, statistics.getMaximumNanoseconds());

        long percentile = statistics.getPercentileNanoseconds(ProfileReport.REPORTED_PERCENTILE);

        Assertions.assertTrue(percentile >= NORMAL_MILLISECONDS * MILLISECOND, "p95 " + percentile);
        Assertions.assertTrue(percentile <= NORMAL_MILLISECONDS * MILLISECOND * (100 + BUCKET_PERCENT) / 100, "p95 within one bucket: " + percentile);
        Assertions.assertEquals(SPIKE_MILLISECONDS * MILLISECOND, statistics.getPercentileNanoseconds(100));
        Assertions.assertEquals(SPIKE_MILLISECONDS * MILLISECOND, report.getWorstFrameNanoseconds());
    }

    @Test
    void the_self_time_of_a_section_leaves_out_the_sections_inside_it_and_the_time_added_to_its_children() {
        ManualClock clock = new ManualClock();
        Profile profile = new Profile(LOOP_NAME, LONG_INTERVAL, clock);
        ProfileSection outer = profile.addSection("outer");
        ProfileSection inner = profile.addSection("inner", outer);
        ProfileSection added = profile.addSection("added", outer);

        profile.startSession();
        profile.beginFrame();
        outer.begin();
        clock.advanceMilliseconds(2);
        inner.begin();
        clock.advanceMilliseconds(3);
        inner.end();
        clock.advanceMilliseconds(1);
        outer.end();
        added.add(MILLISECOND);
        profile.endFrame();

        ProfileReport report = profile.endSession();

        Assertions.assertNotNull(report);
        Assertions.assertTrue(report.isSession());
        Assertions.assertEquals(6 * MILLISECOND, report.findSection("outer").getAverageNanoseconds());
        Assertions.assertEquals(2 * MILLISECOND, report.findSection("outer").getAverageSelfNanoseconds());
        Assertions.assertEquals(3 * MILLISECOND, report.findSection("inner").getAverageSelfNanoseconds());
        Assertions.assertEquals(MILLISECOND, report.findSection("added").getAverageNanoseconds());
        Assertions.assertEquals(List.of(outer, inner, added), profile.getSections(), "children follow their parent");
        Assertions.assertEquals(3 * MILLISECOND, report.getWorstFrameSections().get(inner));
    }

    @Test
    void a_frame_is_over_the_budget_when_its_time_less_the_idle_section_is_above_the_budget() {
        ManualClock clock = new ManualClock();
        Profile profile = new Profile(LOOP_NAME, LONG_INTERVAL, clock);
        ProfileSection work = profile.addSection("work");
        ProfileSection pace = profile.addSection("pace");

        profile.setBudget(BUDGET_MILLISECONDS * MILLISECOND);
        profile.setIdleSection(pace);
        profile.startSession();

        profile.beginFrame();
        work.begin();
        clock.advanceMilliseconds(BUDGET_MILLISECONDS - 2);
        work.end();
        pace.begin();
        clock.advanceMilliseconds(BUDGET_MILLISECONDS);
        pace.end();
        profile.endFrame();

        runFrame(profile, clock, work, BUDGET_MILLISECONDS + 2);

        ProfileReport report = profile.endSession();

        Assertions.assertNotNull(report);
        Assertions.assertEquals(2, report.getFrames());
        Assertions.assertEquals(1, report.getFramesOverBudget(), "only the frame whose work took longer than the budget");
        Assertions.assertEquals(BUDGET_MILLISECONDS * MILLISECOND, report.getBudgetNanoseconds());
    }

    @Test
    void the_tick_budget_applies_without_a_budget() {
        ManualClock clock = new ManualClock();
        Profile profile = new Profile(LOOP_NAME, LONG_INTERVAL, clock);
        ProfileSection work = profile.addSection("work");

        profile.setTickBudget(BUDGET_MILLISECONDS * MILLISECOND);
        profile.startSession();

        runFrame(profile, clock, work, BUDGET_MILLISECONDS + 1);

        Assertions.assertEquals(1, profile.endSession().getFramesOverBudget());
    }

    @Test
    void frames_outside_a_session_make_no_report_but_move_the_recent_averages() {
        ManualClock clock = new ManualClock();
        Profile profile = new Profile(LOOP_NAME, Duration.ofMillis(1), clock);
        ProfileSection work = profile.addSection("work");

        for (int frame = 0; frame < FRAME_COUNT; frame++) {
            runFrame(profile, clock, work, NORMAL_MILLISECONDS);
        }

        Assertions.assertNull(profile.getLastReport());
        Assertions.assertNull(profile.endSession(), "no session runs");
        Assertions.assertTrue(work.getRecentNanoseconds() > NORMAL_MILLISECONDS * MILLISECOND / 2, "moving average " + work.getRecentNanoseconds());
        Assertions.assertTrue(profile.getRecentFrameNanoseconds() > 0);
    }

    @Test
    void a_pass_that_presented_nothing_goes_on_in_the_open_frame_and_a_cancelled_frame_does_not_count() {
        ManualClock clock = new ManualClock();
        Profile profile = new Profile(LOOP_NAME, LONG_INTERVAL, clock);
        ProfileSection work = profile.addSection("work");

        profile.startSession();
        profile.beginFrame();
        work.begin();
        clock.advanceMilliseconds(NORMAL_MILLISECONDS);
        work.end();
        runFrame(profile, clock, work, NORMAL_MILLISECONDS);

        profile.beginFrame();
        clock.advanceMilliseconds(SPIKE_MILLISECONDS);
        profile.cancelFrame();

        ProfileReport report = profile.endSession();

        Assertions.assertNotNull(report);
        Assertions.assertEquals(1, report.getFrames());
        Assertions.assertEquals(2 * NORMAL_MILLISECONDS * MILLISECOND, report.findSection("work").getAverageNanoseconds());
    }

    @Test
    void end_should_end_the_sections_left_open_inside_and_reject_a_section_that_is_not_open() {
        ManualClock clock = new ManualClock();
        Profile profile = new Profile(LOOP_NAME, LONG_INTERVAL, clock);
        ProfileSection outer = profile.addSection("outer");
        ProfileSection inner = profile.addSection("inner", outer);

        profile.startSession();
        profile.beginFrame();
        outer.begin();
        inner.begin();
        clock.advanceMilliseconds(NORMAL_MILLISECONDS);
        outer.end();

        Assertions.assertThrows(IllegalStateException.class, inner::end, "the inner section ended with the outer one");

        profile.endFrame();

        ProfileReport report = profile.endSession();

        Assertions.assertNotNull(report);
        Assertions.assertEquals(NORMAL_MILLISECONDS * MILLISECOND, report.findSection("inner").getAverageNanoseconds());
        Assertions.assertEquals(0L, report.findSection("outer").getAverageSelfNanoseconds());
    }

    @Test
    void measure_and_run_frame_should_end_the_section_and_the_frame_when_the_work_fails() {
        ManualClock clock = new ManualClock();
        Profile profile = new Profile(LOOP_NAME, LONG_INTERVAL, clock);
        ProfileSection work = profile.addSection("work");
        Runnable failingWork = () -> {
            clock.advanceMilliseconds(NORMAL_MILLISECONDS);

            throw Exceptions.newIllegalStateException("The work fails.");
        };
        BooleanSupplier failingFrame = () -> {
            work.measure(failingWork);

            return true;
        };

        profile.startSession();

        Assertions.assertThrows(IllegalStateException.class, () -> profile.runFrame(failingFrame));
        Assertions.assertThrows(IllegalStateException.class, work::end, "the failed work ended its section");
        Assertions.assertTrue(profile.runFrame(() -> work.measure(() -> true)));

        ProfileReport report = profile.endSession();

        Assertions.assertNotNull(report);
        Assertions.assertEquals(2, report.getFrames(), "the failed frame ended and counts");
        Assertions.assertEquals(NORMAL_MILLISECONDS * MILLISECOND, report.getWorstFrameNanoseconds());
    }

    @Test
    void add_section_should_return_the_section_of_the_same_name_and_refuse_another_parent() {
        Profile profile = new Profile(LOOP_NAME, LONG_INTERVAL, new ManualClock());
        ProfileSection draw = profile.addSection("draw");
        ProfileSection world = profile.addSection("world", draw);

        Assertions.assertSame(world, profile.addSection("world", draw));
        Assertions.assertSame(world, profile.findSection("world"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> profile.addSection("world"));

        for (int index = profile.getSections().size(); index < Profile.MAXIMUM_SECTIONS; index++) {
            profile.addSection("section " + index);
        }

        Assertions.assertThrows(IllegalStateException.class, () -> profile.addSection("one too many"));
    }

    @Test
    void a_report_formats_the_times_counters_and_source_notes() {
        ManualClock clock = new ManualClock();
        Profile profile = new Profile(LOOP_NAME, LONG_INTERVAL, clock);
        ProfileSection update = profile.addSection("update");
        ProfileSection idle = profile.addSection("idle");
        ProfileCounter ticks = profile.addCounter("ticks run");
        NoteSource source = new NoteSource();

        profile.addSource(source);
        profile.startSession();

        for (int frame = 0; frame < 3; frame++) {
            profile.beginFrame();
            ticks.increment();
            runFrame(profile, clock, update, 2);
        }

        ProfileReport report = profile.endSession();

        Assertions.assertNotNull(report);
        Assertions.assertNull(report.findSection("idle"), "a section without time is left out");
        Assertions.assertNotNull(idle);
        Assertions.assertEquals(3, report.findCounter("ticks run").getTotal());
        Assertions.assertEquals(1, report.getNotes().size());
        Assertions.assertEquals("note", report.getNotes().getFirst().getName());
        Assertions.assertEquals("session note", report.getNotes().getFirst().getText());

        List<String> lines = List.of(report.format().split(System.lineSeparator()));

        Assertions.assertTrue(lines.getFirst().startsWith("test session 0.0 s, 3 frames, no budget, gc "), lines.getFirst());
        Assertions.assertEquals(List.of("  ms    avg p95 max          avg p95 max",
                                        "  total 2.0 2.0 2.0   update 2.0 2.0 2.0",
                                        "  counts  ticks run 3",
                                        "  worst   2.0 ms: update 2.0",
                                        "  note    session note"), lines.subList(1, lines.size()));
        Assertions.assertEquals("update 2.0/2.0/2.0", report.formatLines().get(2));
        Assertions.assertEquals("note session note", report.formatLines().getLast());
        Assertions.assertSame(report, profile.getLastReport());
        Assertions.assertEquals(3, source.samples, "the source is sampled at the end of every frame");
    }
}
