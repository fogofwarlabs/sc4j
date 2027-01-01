package org.fogofwarlabs.sc4j.engine.profile;

import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.base.log.LogSink;
import org.fogofwarlabs.sc4j.base.log.Logging;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Tests that a {@link ProfileReport} formats its block for the log as a table of the times grouped by the sections of the whole frame and
 * labeled lines within the line width.
 */
final class ProfileReportTest {
    private static final long MICROSECOND = 1_000L;
    private static final long MILLISECOND = 1_000_000L;

    private static final int FRAMES = 20;
    private static final int SPIKE_FRAME = 10;
    private static final long FRAME_MICROSECONDS = 3_400L;
    private static final long SPIKE_FRAME_MICROSECONDS = 207_300L;
    private static final long BUDGET_MICROSECONDS = 3_300L;

    private static final int WIDE_SECTIONS = 24;
    private static final int NOTE_WORDS = 60;

    private static final @NotNull String GARBAGE_COLLECTIONS = ", gc \\d+ \\(\\d+ ms\\)";
    private static final @NotNull String NETWORK_NOTE = "tick 233, confirmed 233, rollback 2, 0 rollbacks (0 resimulated ticks), " +
                                                        "0 mispredictions, 2 held";
    private static final @NotNull String TIMELINE_NOTE = "snapshot every 1 ticks, capture 58 us x 233, restore 120 us x 2, " +
                                                         "simulation 160 us x 235, parts units 21 us, sprites 12 us, images 9 us, " +
                                                         "bullets 3 us, orders 2 us, fog 2 us, paths 1 us, triggers 1 us";

    private static final @NotNull List<@NotNull String> TABLE = List.of(
            "  ms       avg p95   max          avg p95  max           avg p95  max         avg p95  max                avg p95 max",
            "  total   13.6 3.4 207.3   events 0.2 0.0  3.0   present 0.4 0.1  6.2   pace  2.6 2.6  3.0",
            "  update   6.9 0.3 132.3   ticks  2.5 0.2 46.1   capture 0.7 0.0 13.7",
            "  draw     4.2 0.5  74.6   world  1.4 0.2 24.9   terrain 0.2 0.1  2.3   scene 0.8 0.1 14.1   scene finish 0.5 0.0 8.5",
            "  overlay  0.0 0.0   0.4   hud    0.0 0.0  0.1   console 2.6 0.3 46.8",
            "  counts    draw calls 341 (max 18), ticks run 21 (max 2), behind 0, waiting ms 40 (max 40), rollbacks 0,",
            "            resimulated ticks 0",
            "  worst     207.3 ms: update 86.2, console 46.8, ticks 32.4",
            "  graphics  hd textures 956 MB",
            "  network   " + NETWORK_NOTE
    );

    /**
     * Describes fixed texts under a fixed name.
     */
    private static final class FixedSource implements ProfileSource {
        private final @NotNull String name;
        private final @Nullable String description;
        private final @Nullable String sessionDescription;

        private FixedSource(@NotNull String name, @Nullable String description, @Nullable String sessionDescription) {
            this.name               = name;
            this.description        = description;
            this.sessionDescription = sessionDescription;
        }

        /**
         * @return the name of the source in the reports
         */
        @Override
        public @NotNull String getName() {
            return this.name;
        }


        /**
         * @return the fixed description of a report interval
         */
        @Override
        public @Nullable String describe() {
            return this.description;
        }

        /**
         * @return the fixed description of a session
         */
        @Override
        public @Nullable String describeSession() {
            return this.sessionDescription;
        }
    }

    /**
     * Keeps the INFO lines written while it is attached to the logging.
     */
    private static final class InfoLines implements LogSink, AutoCloseable {
        private static @NotNull InfoLines attach() {
            InfoLines lines = new InfoLines();

            Logging.addSink(lines);

            return lines;
        }

        private final @NotNull List<@NotNull String> lines;

        private InfoLines() {
            this.lines = Collections.synchronizedList(new ArrayList<>());
        }

        /**
         * Keeps an INFO line.
         *
         * @param level the message level
         * @param line  the formatted line without its terminator
         */
        @Override
        public void write(@NotNull LogLevel level, @NotNull String line) {
            if (level == LogLevel.INFO) {
                this.lines.add(line);
            }
        }

        private boolean contains(@NotNull String message) {
            synchronized (this.lines) {
                return this.lines.stream().anyMatch(line -> line.endsWith(message));
            }
        }

        /**
         * Detaches the sink from the logging.
         */
        @Override
        public void close() {
            Logging.removeSink(this);
        }
    }

    private static void addTime(@NotNull ProfileSection section, boolean spike, long microseconds, long spikeMicroseconds) {
        section.add((spike ? spikeMicroseconds : microseconds) * MICROSECOND);
    }

    private static @NotNull List<@NotNull String> splitLines(@NotNull ProfileReport report) {
        return List.of(report.format().split(System.lineSeparator()));
    }

    @Test
    void format_should_group_the_times_by_frame_section_and_label_the_counters_the_worst_frame_and_the_notes() {
        long[] now = {0L};
        long interval = ((FRAMES - 1) * FRAME_MICROSECONDS + SPIKE_FRAME_MICROSECONDS) * MICROSECOND;
        Profile profile = new Profile("client", Duration.ofNanos(interval), () -> now[0]);

        ProfileSection events = profile.addSection("events");
        ProfileSection update = profile.addSection("update");
        ProfileSection draw = profile.addSection("draw");
        ProfileSection present = profile.addSection("present");
        ProfileSection pace = profile.addSection("pace");
        ProfileSection ticks = profile.addSection("ticks", update);
        ProfileSection capture = profile.addSection("capture", ticks);
        ProfileSection world = profile.addSection("world", draw);
        ProfileSection terrain = profile.addSection("terrain", world);
        ProfileSection scene = profile.addSection("scene", world);
        ProfileSection sceneFinish = profile.addSection("scene finish", world);
        ProfileSection overlay = profile.addSection("overlay", draw);
        ProfileSection hud = profile.addSection("hud", draw);
        ProfileSection console = profile.addSection("console", draw);

        ProfileCounter drawCalls = profile.addCounter("draw calls");
        ProfileCounter ticksRun = profile.addCounter("ticks run");

        profile.addCounter("behind");

        ProfileCounter waiting = profile.addCounter("waiting ms");

        profile.addCounter("rollbacks");
        profile.addCounter("resimulated ticks");
        profile.addSource(new FixedSource("graphics", "hd textures 956 MB", "hd textures 956 MB"));
        profile.addSource(new FixedSource("network", NETWORK_NOTE, NETWORK_NOTE));
        profile.addSource(new FixedSource("timeline", null, TIMELINE_NOTE));
        profile.setBudget(BUDGET_MICROSECONDS * MICROSECOND);
        profile.setIdleSection(pace);

        ProfileReport report;
        ProfileReport session;

        try (InfoLines logged = InfoLines.attach()) {
            profile.startSession();

            for (int frame = 0; frame < FRAMES; frame++) {
                boolean spike = frame == SPIKE_FRAME;

                profile.beginFrame();

                addTime(events, spike, 40, 3_000);
                addTime(update, spike, 300, 132_300);
                addTime(ticks, spike, 200, 46_100);
                addTime(capture, spike, 10, 13_700);
                addTime(draw, spike, 500, 74_600);
                addTime(world, spike, 200, 24_900);
                addTime(terrain, spike, 100, 2_300);
                addTime(scene, spike, 100, 14_100);
                addTime(sceneFinish, spike, 40, 8_500);
                addTime(overlay, spike, 20, 400);
                addTime(hud, spike, 10, 100);
                addTime(console, spike, 300, 46_800);
                addTime(present, spike, 100, 6_200);
                addTime(pace, spike, 2_600, 3_000);
                drawCalls.add(spike ? 18 : 17);
                ticksRun.add(spike ? 2 : 1);
                waiting.add(spike ? 40 : 0);

                now[0] += (spike ? SPIKE_FRAME_MICROSECONDS : FRAME_MICROSECONDS) * MICROSECOND;

                profile.endFrame();
            }

            report  = profile.findLastReport();
            session = profile.endSession();

            Assertions.assertNotNull(report, "the interval is over after the last frame");
            Assertions.assertNotNull(session);
            Assertions.assertTrue(logged.contains("PROFILE: " + report.format()), "the interval's block is one log message");
            Assertions.assertTrue(logged.contains("SESSION PROFILE: " + session.format()), "the session's block is one log message");
        }

        List<String> lines = splitLines(report);
        List<String> sessionLines = splitLines(session);
        List<String> sessionTable = new ArrayList<>(TABLE);

        sessionTable.add("  timeline  snapshot every 1 ticks, capture 58 us x 233, restore 120 us x 2, simulation 160 us x 235, parts units 21 us,");
        sessionTable.add("            sprites 12 us, images 9 us, bullets 3 us, orders 2 us, fog 2 us, paths 1 us, triggers 1 us");

        Assertions.assertTrue(lines.getFirst().matches("client 0\\.3 s, 20 frames, budget 3\\.3 ms, 1 over" + GARBAGE_COLLECTIONS), lines.getFirst());
        Assertions.assertEquals(TABLE, lines.subList(1, lines.size()));
        Assertions.assertTrue(sessionLines.getFirst().matches("client session 0\\.3 s, 20 frames, budget 3\\.3 ms, 1 over" + GARBAGE_COLLECTIONS),
                              sessionLines.getFirst());
        Assertions.assertEquals(sessionTable, sessionLines.subList(1, sessionLines.size()));
    }

    @Test
    void a_description_of_several_lines_keeps_each_line_under_the_name_of_its_source() {
        long[] now = {0L};
        Profile profile = new Profile("client", Duration.ofSeconds(100), () -> now[0]);
        ProfileSection update = profile.addSection("update");

        profile.addSource(new FixedSource("peers", null, "local 1, packets in 10 out 12\nplayer 2 queued 0\nplayer 3 queued 1"));
        profile.startSession();
        profile.beginFrame();
        update.add(MILLISECOND);

        now[0] += MILLISECOND;

        profile.endFrame();

        ProfileReport report = profile.endSession();

        Assertions.assertNotNull(report);

        List<String> lines = splitLines(report);
        List<String> consoleLines = report.formatLines();

        Assertions.assertEquals(List.of("  peers  local 1, packets in 10 out 12",
                                        "         player 2 queued 0",
                                        "         player 3 queued 1"), lines.subList(lines.size() - 3, lines.size()));
        Assertions.assertEquals(List.of("peers local 1, packets in 10 out 12",
                                        "  player 2 queued 0",
                                        "  player 3 queued 1"), consoleLines.subList(consoleLines.size() - 3, consoleLines.size()));
    }

    @Test
    void format_should_keep_the_lines_after_the_first_within_the_line_width() {
        long[] now = {0L};
        Profile profile = new Profile("client", Duration.ofSeconds(100), () -> now[0]);
        List<ProfileSection> sections = new ArrayList<>();
        String note = String.join(" ", Collections.nCopies(NOTE_WORDS, "word"));

        for (int index = 0; index < WIDE_SECTIONS; index++) {
            sections.add(profile.addSection(String.format(Locale.ROOT, "section %02d", index)));
        }

        profile.addSource(new FixedSource("note", null, note));
        profile.startSession();
        profile.beginFrame();

        for (int index = 0; index < sections.size(); index++) {
            sections.get(index).add((index + 1) * MILLISECOND);
        }

        now[0] += sections.size() * (sections.size() + 1) / 2 * MILLISECOND;

        profile.endFrame();

        ProfileReport report = profile.endSession();

        Assertions.assertNotNull(report);

        List<String> lines = splitLines(report);

        for (String line : lines.subList(1, lines.size())) {
            Assertions.assertTrue(line.length() <= ProfileReport.LINE_WIDTH, line);
            Assertions.assertEquals(line.stripTrailing(), line, "no trailing spaces");
        }

        int worstLine = 1;

        while (!lines.get(worstLine).startsWith("  worst ")) {
            worstLine++;
        }

        List<String> table = lines.subList(1, worstLine);
        List<String> noteLines = lines.subList(worstLine + 1, lines.size());

        for (ProfileSection section : sections) {
            Assertions.assertEquals(1, table.stream().filter(line -> line.contains(section.getName() + " ")).count(), section.getName());
        }

        Assertions.assertTrue(table.getFirst().indexOf("avg") < table.getFirst().lastIndexOf("avg"), "the table has more than one column");
        Assertions.assertTrue(noteLines.getFirst().startsWith("  note   "), noteLines.getFirst());

        List<String> noteParts = new ArrayList<>();

        // The labels take the width of the longest label, worst, and two spaces on each side.
        for (String line : noteLines) {
            noteParts.add(line.substring("  worst  ".length()));
        }

        Assertions.assertTrue(noteParts.size() > 1, "the note goes on in the next line");
        Assertions.assertEquals(note, String.join(" ", noteParts));
    }
}
