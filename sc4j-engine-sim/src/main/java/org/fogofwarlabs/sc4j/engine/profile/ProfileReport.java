package org.fogofwarlabs.sc4j.engine.profile;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * Holds what a {@link Profile} measured over one report interval or one whole session: the frames and those over the budget, the statistics of
 * the whole frame, of each section that took time and of each counter, the worst frame with the sections that took most of it, the garbage
 * collections and the descriptions of the profile's sources. It is immutable.
 * <p>
 * Its text gives each time as the average, the {@value #REPORTED_PERCENTILE}th percentile and the largest time per frame in milliseconds: the
 * lines for a console ({@link #formatLines()}) as {@code update 2.0/3.1/8.0}, the block for the log ({@link #format()}) as a table with a
 * column for each of the three.
 */
public final class ProfileReport {
    /**
     * The percentile the text gives for each time.
     */
    public static final int REPORTED_PERCENTILE = 95;
    /**
     * The most characters of a line of the block for the log ({@link #format()}) after its first line.
     */
    public static final int LINE_WIDTH = 120;

    private static final int WORST_FRAME_SECTIONS = 3;
    private static final double NANOSECONDS_PER_MILLISECOND = 1_000_000.0;
    private static final double NANOSECONDS_PER_SECOND = 1_000_000_000.0;

    private static final @NotNull String INDENT = "  ";
    private static final @NotNull String LABEL_GAP = "  ";
    private static final @NotNull String COLUMN_GAP = "   ";
    private static final @NotNull String ITEM_SEPARATOR = ", ";

    private static final @NotNull String TIME_UNIT = "ms";
    private static final @NotNull String AVERAGE_HEADER = "avg";
    private static final @NotNull String PERCENTILE_HEADER = "p" + REPORTED_PERCENTILE;
    private static final @NotNull String MAXIMUM_HEADER = "max";

    private static final @NotNull String COUNTERS_LABEL = "counts";
    private static final @NotNull String WORST_FRAME_LABEL = "worst";

    /**
     * Holds the texts of one cell of the time table: a name with the average, the {@value #REPORTED_PERCENTILE}th percentile and the largest
     * time, or the header of a column.
     */
    private static final class TimeCell {
        private final @NotNull String name;
        private final @NotNull String average;
        private final @NotNull String percentile;
        private final @NotNull String maximum;

        private TimeCell(@NotNull String name, @NotNull String average, @NotNull String percentile, @NotNull String maximum) {
            this.name       = name;
            this.average    = average;
            this.percentile = percentile;
            this.maximum    = maximum;
        }

        private TimeCell(@NotNull SectionStatistics statistics) {
            this(statistics.getName(),
                 formatMilliseconds(statistics.getAverageNanoseconds()),
                 formatMilliseconds(statistics.getPercentileNanoseconds(REPORTED_PERCENTILE)),
                 formatMilliseconds(statistics.getMaximumNanoseconds()));
        }
    }

    /**
     * Holds the widths of one column of the time table and lays out its cells: the name left-aligned, each time right-aligned.
     */
    private static final class TimeColumn {
        private int nameWidth;
        private int averageWidth;
        private int percentileWidth;
        private int maximumWidth;

        private TimeColumn() {
            this.nameWidth       = 0;
            this.averageWidth    = 0;
            this.percentileWidth = 0;
            this.maximumWidth    = 0;
        }

        /**
         * Widens the column to hold a cell.
         */
        private void fit(@NotNull TimeCell cell) {
            this.nameWidth       = Math.max(this.nameWidth, cell.name.length());
            this.averageWidth    = Math.max(this.averageWidth, cell.average.length());
            this.percentileWidth = Math.max(this.percentileWidth, cell.percentile.length());
            this.maximumWidth    = Math.max(this.maximumWidth, cell.maximum.length());
        }

        /**
         * Appends a cell in the widths of the column.
         */
        private void append(@NotNull StringBuilder line, @NotNull TimeCell cell) {
            line.append(cell.name).append(" ".repeat(this.nameWidth - cell.name.length()));

            appendRightAligned(line, cell.average, this.averageWidth);
            appendRightAligned(line, cell.percentile, this.percentileWidth);
            appendRightAligned(line, cell.maximum, this.maximumWidth);
        }
    }

    /**
     * Formats a time in milliseconds with one decimal.
     *
     * @param nanoseconds the time in nanoseconds
     * @return the formatted milliseconds without unit
     */
    static @NotNull String formatMilliseconds(long nanoseconds) {
        return String.format(Locale.ROOT, "%.1f", nanoseconds / NANOSECONDS_PER_MILLISECOND);
    }

    /**
     * Formats the average, the {@value #REPORTED_PERCENTILE}th percentile and the largest time of a section in milliseconds.
     *
     * @param statistics the statistics of the section
     * @return the times separated by {@code /}, without unit
     */
    static @NotNull String formatTimes(@NotNull SectionStatistics statistics) {
        return formatMilliseconds(statistics.getAverageNanoseconds()) + "/" +
               formatMilliseconds(statistics.getPercentileNanoseconds(REPORTED_PERCENTILE)) + "/" +
               formatMilliseconds(statistics.getMaximumNanoseconds());
    }

    private static int findDepth(@Nullable ProfileSection section) {
        int depth = 0;

        for (ProfileSection parent = section == null ? null : section.getParent(); parent != null; parent = parent.getParent()) {
            depth++;
        }

        return depth;
    }

    /**
     * Finds the section of the whole frame that holds a section.
     *
     * @param section the section, or {@code null} for none
     * @return the section of the whole frame, the section itself for a section of the whole frame, {@code null} for none
     */
    private static @Nullable ProfileSection findRoot(@Nullable ProfileSection section) {
        ProfileSection root = section;

        while (root != null && root.getParent() != null) {
            root = root.getParent();
        }

        return root;
    }

    private static void appendRightAligned(@NotNull StringBuilder line, @NotNull String text, int width) {
        line.append(' ').append(" ".repeat(width - text.length())).append(text);
    }

    /**
     * Arranges the groups of cells of the time table in rows of at most a number of columns. A group goes on in the current row if it fits
     * whole in the rest of it, else it starts a new row; a group longer than a row goes on in the next rows.
     */
    private static @NotNull List<@NotNull List<@NotNull TimeCell>> arrangeTimeRows(@NotNull List<@NotNull List<@NotNull TimeCell>> groups,
                                                                                   int columns) {
        List<List<TimeCell>> rows = new ArrayList<>();
        List<TimeCell> row = new ArrayList<>();

        for (List<TimeCell> group : groups) {
            if (!row.isEmpty() && row.size() + group.size() > columns) {
                rows.add(row);

                row = new ArrayList<>();
            }

            for (TimeCell cell : group) {
                if (row.size() == columns) {
                    rows.add(row);

                    row = new ArrayList<>();
                }

                row.add(cell);
            }
        }

        if (!row.isEmpty()) {
            rows.add(row);
        }

        return rows;
    }

    /**
     * Lays out the rows of the time table as lines: a line with the header of each column, then a line per row.
     */
    private static @NotNull List<@NotNull String> layOutTimeTable(@NotNull List<@NotNull List<@NotNull TimeCell>> rows) {
        List<TimeCell> header = new ArrayList<>();
        List<TimeColumn> widths = new ArrayList<>();
        List<String> lines = new ArrayList<>();

        for (List<TimeCell> row : rows) {
            while (header.size() < row.size()) {
                TimeCell cell = new TimeCell(header.isEmpty() ? TIME_UNIT : "", AVERAGE_HEADER, PERCENTILE_HEADER, MAXIMUM_HEADER);
                TimeColumn column = new TimeColumn();

                column.fit(cell);
                header.add(cell);
                widths.add(column);
            }

            for (int column = 0; column < row.size(); column++) {
                widths.get(column).fit(row.get(column));
            }
        }

        lines.add(formatTimeRow(header, widths));

        for (List<TimeCell> row : rows) {
            lines.add(formatTimeRow(row, widths));
        }

        return lines;
    }

    private static @NotNull String formatTimeRow(@NotNull List<@NotNull TimeCell> cells, @NotNull List<@NotNull TimeColumn> widths) {
        StringBuilder line = new StringBuilder(INDENT);

        for (int column = 0; column < cells.size(); column++) {
            if (column > 0) {
                line.append(COLUMN_GAP);
            }

            widths.get(column).append(line, cells.get(column));
        }

        return line.toString();
    }

    /**
     * Adds lines under a label: the first text after the label, each further text and each part of a text longer than the line width
     * ({@link #wrapText}) in a line of its own under the first.
     */
    private static void addLabeledLines(@NotNull List<@NotNull String> lines,
                                        @NotNull String label, int labelWidth,
                                        @NotNull List<@NotNull String> texts) {
        String prefix = INDENT + label + " ".repeat(labelWidth - label.length()) + LABEL_GAP;
        String continuation = " ".repeat(prefix.length());
        int first = lines.size();

        for (String text : texts) {
            for (String part : wrapText(text, LINE_WIDTH - prefix.length())) {
                lines.add(((lines.size() == first ? prefix : continuation) + part).stripTrailing());
            }
        }
    }

    /**
     * Breaks a text into parts of at most a width: after the last item separator {@code ", "} that fits, else at the last space that fits, else
     * at the first space. A part without such a break stays longer than the width.
     */
    private static @NotNull List<@NotNull String> wrapText(@NotNull String text, int width) {
        List<String> parts = new ArrayList<>();
        String rest = text;

        while (rest.length() > width) {
            int separator = rest.lastIndexOf(ITEM_SEPARATOR, width - 1);
            int end;
            int next;

            if (separator > 0) {
                end  = separator + 1;
                next = separator + ITEM_SEPARATOR.length();
            } else {
                int space = rest.lastIndexOf(' ', width);

                if (space <= 0) {
                    space = rest.indexOf(' ', Math.max(width, 1));
                }

                if (space < 0) {
                    break;
                }

                end  = space;
                next = space + 1;
            }

            parts.add(rest.substring(0, end));
            rest = rest.substring(next);
        }

        parts.add(rest);

        return parts;
    }


    private final @NotNull String loopName;
    private final boolean session;

    private final long nanoseconds;
    private final int frames;
    private final int framesOverBudget;
    private final long budgetNanoseconds;

    private final @NotNull SectionStatistics total;
    private final @NotNull List<@NotNull SectionStatistics> sections;
    private final @NotNull List<@NotNull CounterStatistics> counters;

    private final long worstFrameNanoseconds;
    private final @NotNull Map<@NotNull ProfileSection, @NotNull Long> worstFrameSections;

    private final long garbageCollections;
    private final long garbageCollectionMilliseconds;

    private final @NotNull List<@NotNull ProfileNote> notes;

    /**
     * Creates a {@link ProfileReport} instance.
     *
     * @param loopName                      the name of the profiled loop
     * @param session                       {@code true} for the report of a whole session, {@code false} for one report interval
     * @param nanoseconds                   the time the report covers in nanoseconds
     * @param frames                        the frames the report covers
     * @param framesOverBudget              the frames whose work took longer than the budget
     * @param budgetNanoseconds             the budget of a frame's work in nanoseconds at the end, {@code 0} without budget
     * @param total                         the statistics of the whole frame
     * @param sections                      the statistics of the sections that took time, in the profile's order, copied
     * @param counters                      the statistics of the counters, copied
     * @param worstFrameNanoseconds         the time of the longest frame in nanoseconds
     * @param worstFrameSections            the self times of the sections in the longest frame, copied without order
     * @param garbageCollections            the garbage collections in the covered time
     * @param garbageCollectionMilliseconds the time of the garbage collections in milliseconds
     * @param notes                         the descriptions of the profile's sources, copied
     */
    ProfileReport(@NotNull String loopName, boolean session,
                  long nanoseconds, int frames, int framesOverBudget, long budgetNanoseconds,
                  @NotNull SectionStatistics total, @NotNull List<@NotNull SectionStatistics> sections,
                  @NotNull List<@NotNull CounterStatistics> counters,
                  long worstFrameNanoseconds, @NotNull Map<@NotNull ProfileSection, @NotNull Long> worstFrameSections,
                  long garbageCollections, long garbageCollectionMilliseconds,
                  @NotNull List<@NotNull ProfileNote> notes) {
        this.loopName = loopName;
        this.session  = session;

        this.nanoseconds       = nanoseconds;
        this.frames            = frames;
        this.framesOverBudget  = framesOverBudget;
        this.budgetNanoseconds = budgetNanoseconds;

        this.total    = total;
        this.sections = List.copyOf(sections);
        this.counters = List.copyOf(counters);

        this.worstFrameNanoseconds = worstFrameNanoseconds;
        this.worstFrameSections    = Map.copyOf(worstFrameSections);

        this.garbageCollections            = garbageCollections;
        this.garbageCollectionMilliseconds = garbageCollectionMilliseconds;

        this.notes = List.copyOf(notes);
    }

    /**
     * @return the name of the profiled loop, such as {@code "client"}
     */
    public @NotNull String getLoopName() {
        return this.loopName;
    }

    /**
     * @return {@code true} if the report covers a whole session, {@code false} otherwise
     */
    public boolean isSession() {
        return this.session;
    }

    /**
     * @return the time the report covers in seconds
     */
    public double getSeconds() {
        return this.nanoseconds / NANOSECONDS_PER_SECOND;
    }

    /**
     * @return the frames the report covers
     */
    public int getFrames() {
        return this.frames;
    }

    /**
     * @return the frames whose work, their time less the idle section's ({@link Profile#setIdleSection}), took longer than the budget
     */
    public int getFramesOverBudget() {
        return this.framesOverBudget;
    }

    /**
     * @return the budget of a frame's work in nanoseconds at the end of the report, {@code 0} without budget
     */
    public long getBudgetNanoseconds() {
        return this.budgetNanoseconds;
    }

    /**
     * @return the statistics of the whole frame
     */
    public @NotNull SectionStatistics getTotal() {
        return this.total;
    }

    /**
     * @return the statistics of the sections that took time, parents before their children
     */
    public @NotNull List<@NotNull SectionStatistics> getSections() {
        return this.sections;
    }

    /**
     * Finds the statistics of a section.
     *
     * @param name the name of the section
     * @return the statistics, or {@code null} if no section of the name took time
     */
    public @Nullable SectionStatistics findSection(@NotNull String name) {
        for (SectionStatistics statistics : this.sections) {
            if (statistics.getName().equals(name)) {
                return statistics;
            }
        }

        return null;
    }

    /**
     * @return the statistics of the counters in the profile's order
     */
    public @NotNull List<@NotNull CounterStatistics> getCounters() {
        return this.counters;
    }

    /**
     * Finds the statistics of a counter.
     *
     * @param name the name of the counter
     * @return the statistics, or {@code null} if the profile has no counter of the name
     */
    public @Nullable CounterStatistics findCounter(@NotNull String name) {
        for (CounterStatistics statistics : this.counters) {
            if (statistics.getCounter().getName().equals(name)) {
                return statistics;
            }
        }

        return null;
    }

    /**
     * @return the time of the longest frame in nanoseconds, {@code 0} without frames
     */
    public long getWorstFrameNanoseconds() {
        return this.worstFrameNanoseconds;
    }

    /**
     * @return the self times in nanoseconds of the sections that took time in the longest frame
     */
    public @NotNull Map<@NotNull ProfileSection, @NotNull Long> getWorstFrameSections() {
        return this.worstFrameSections;
    }

    /**
     * @return the garbage collections in the covered time
     */
    public long getGarbageCollections() {
        return this.garbageCollections;
    }

    /**
     * @return the time of the garbage collections in the covered time in milliseconds
     */
    public long getGarbageCollectionMilliseconds() {
        return this.garbageCollectionMilliseconds;
    }

    /**
     * @return the descriptions of the profile's sources ({@link ProfileSource#describe()}, {@link ProfileSource#describeSession()} for a whole session) in the profile's order
     */
    public @NotNull List<@NotNull ProfileNote> getNotes() {
        return this.notes;
    }


    /**
     * Formats the report as lines for a console: the covered time and frames with the budget, the whole frame, one line per section indented
     * under its parent, the counters, the garbage collections, the worst frame and the description of each source after the source's name,
     * its further lines indented.
     *
     * @return the lines
     */
    public @NotNull List<@NotNull String> formatLines() {
        List<String> lines = new ArrayList<>();

        lines.add(this.formatHeader());
        lines.add("total " + formatTimes(this.total) + " ms");

        for (SectionStatistics statistics : this.sections) {
            lines.add(INDENT.repeat(findDepth(statistics.getSection())) + statistics);
        }

        if (!this.counters.isEmpty()) {
            lines.add(this.formatCounters());
        }

        lines.add(this.formatGarbageCollections());

        if (this.frames > 0) {
            lines.add(WORST_FRAME_LABEL + " " + this.formatWorstFrame());
        }

        for (ProfileNote note : this.notes) {
            List<String> noteLines = note.getLines();

            lines.add(note.getName() + " " + noteLines.getFirst());

            for (String line : noteLines.subList(1, noteLines.size())) {
                lines.add(INDENT + line);
            }
        }

        return lines;
    }

    /**
     * Formats the report as a block of lines for the log, joined by the line separator ({@link System#lineSeparator()}). The first line holds
     * the covered time and frames with the budget and the garbage collections. A table follows with the average, the
     * {@value #REPORTED_PERCENTILE}th percentile and the largest time in milliseconds of the whole frame and of each section, in as many columns
     * as fit in {@value #LINE_WIDTH} characters: first the whole frame and the sections of the whole frame without a measured section inside
     * them, then each other section of the whole frame with the sections inside it in the profile's order, starting a new row unless it fits
     * whole in the rest of the current row. Then one labeled line each for the counters and the worst frame and the lines of the description of
     * each source, labeled with the source's name; a line longer than {@value #LINE_WIDTH} characters goes on in the next line after an item
     * separator {@code ", "} or a space.
     *
     * @return the lines joined by the line separator
     */
    public @NotNull String format() {
        List<String> lines = new ArrayList<>();
        int labelWidth = this.counters.isEmpty() ? 0 : COUNTERS_LABEL.length();

        if (this.frames > 0) {
            labelWidth = Math.max(labelWidth, WORST_FRAME_LABEL.length());
        }

        for (ProfileNote note : this.notes) {
            labelWidth = Math.max(labelWidth, note.getName().length());
        }

        lines.add(this.formatHeader() + ITEM_SEPARATOR + this.formatGarbageCollections());

        this.addTimeTable(lines);

        if (!this.counters.isEmpty()) {
            addLabeledLines(lines, COUNTERS_LABEL, labelWidth, List.of(this.formatCounters()));
        }

        if (this.frames > 0) {
            addLabeledLines(lines, WORST_FRAME_LABEL, labelWidth, List.of(this.formatWorstFrame()));
        }

        for (ProfileNote note : this.notes) {
            addLabeledLines(lines, note.getName(), labelWidth, note.getLines());
        }

        return String.join(System.lineSeparator(), lines);
    }

    private void addTimeTable(@NotNull List<@NotNull String> lines) {
        List<List<TimeCell>> groups = this.groupTimeCells();
        List<String> table = layOutTimeTable(arrangeTimeRows(groups, 1 + this.sections.size()));

        for (int columns = this.sections.size(); columns > 0 && table.getFirst().length() > LINE_WIDTH; columns--) {
            table = layOutTimeTable(arrangeTimeRows(groups, columns));
        }

        lines.addAll(table);
    }

    /**
     * Groups the cells of the time table: the whole frame with the sections of the whole frame that have no measured section inside them, then
     * each other section of the whole frame with the measured sections inside it, in the profile's order.
     */
    private @NotNull List<@NotNull List<@NotNull TimeCell>> groupTimeCells() {
        Map<ProfileSection, List<SectionStatistics>> branches = new LinkedHashMap<>();
        List<TimeCell> frame = new ArrayList<>();
        List<List<TimeCell>> groups = new ArrayList<>();

        for (SectionStatistics statistics : this.sections) {
            branches.computeIfAbsent(findRoot(statistics.getSection()), root -> new ArrayList<>()).add(statistics);
        }

        frame.add(new TimeCell(this.total));
        groups.add(frame);

        for (Map.Entry<ProfileSection, List<SectionStatistics>> branch : branches.entrySet()) {
            List<TimeCell> cells = new ArrayList<>();

            for (SectionStatistics statistics : branch.getValue()) {
                cells.add(new TimeCell(statistics));
            }

            if (cells.size() == 1 && branch.getValue().getFirst().getSection() == branch.getKey()) {
                frame.add(cells.getFirst());
            } else {
                groups.add(cells);
            }
        }

        return groups;
    }

    private @NotNull String formatHeader() {
        String budget = this.budgetNanoseconds > 0
                        ? "budget " + formatMilliseconds(this.budgetNanoseconds) + " ms, " + this.framesOverBudget + " over"
                        : "no budget";

        return String.format(Locale.ROOT, "%s%s %.1f s, %d frames, %s",
                             this.loopName, this.session ? " session" : "", this.getSeconds(), this.frames, budget);
    }

    private @NotNull String formatCounters() {
        List<String> shown = new ArrayList<>();

        for (CounterStatistics statistics : this.counters) {
            shown.add(String.valueOf(statistics));
        }

        return String.join(ITEM_SEPARATOR, shown);
    }

    private @NotNull String formatGarbageCollections() {
        return "gc " + this.garbageCollections + " (" + this.garbageCollectionMilliseconds + " ms)";
    }

    private @NotNull String formatWorstFrame() {
        List<Map.Entry<ProfileSection, Long>> entries = new ArrayList<>(this.worstFrameSections.entrySet());
        StringBuilder line = new StringBuilder(formatMilliseconds(this.worstFrameNanoseconds) + " ms");

        entries.sort(Map.Entry.<ProfileSection, Long>comparingByValue().reversed());

        for (int index = 0; index < Math.min(entries.size(), WORST_FRAME_SECTIONS); index++) {
            Map.Entry<ProfileSection, Long> entry = entries.get(index);

            line.append(index == 0 ? ": " : ITEM_SEPARATOR).append(entry.getKey().getName()).append(' ').append(formatMilliseconds(entry.getValue()));
        }

        return line.toString();
    }

    /**
     * @return the report as the block for the log ({@link #format()})
     */
    @Override
    public @NotNull String toString() {
        return this.format();
    }
}
