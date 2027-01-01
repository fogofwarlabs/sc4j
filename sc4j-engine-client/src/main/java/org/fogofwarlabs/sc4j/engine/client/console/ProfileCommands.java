package org.fogofwarlabs.sc4j.engine.client.console;

import org.fogofwarlabs.sc4j.engine.profile.Profile;
import org.fogofwarlabs.sc4j.engine.profile.ProfileReport;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the slash command of a client's frame profile ({@link Profile}): {@code /perf} shows the last report.
 */
public final class ProfileCommands {
    private static final @NotNull String NO_REPORT = "No report yet.";

    private static @NotNull String describeReport(@NotNull Profile profile) {
        ProfileReport report = profile.findLastReport();

        return report == null ? NO_REPORT : String.join(ConsoleReplyPager.LINE_FEED, report.formatLines());
    }


    private final @NotNull Profile profile;

    /**
     * Creates a {@link ProfileCommands} instance.
     *
     * @param profile the profile whose reports the command shows
     */
    public ProfileCommands(@NotNull Profile profile) {
        this.profile = profile;
    }


    /**
     * Registers the profile command.
     *
     * @param registry the registry of the client's commands
     */
    public void register(@NotNull ConsoleCommandRegistry registry) {
        long seconds = this.profile.getReportInterval().toSeconds();

        registry.register(ConsoleCommand.of("/perf", "", "show the last frame time report")
                                        .describe("Shows the last report of the frame times: one every " + seconds + " seconds while a game " +
                                                  "or a replay runs, and one of the whole game when it ends. Times are the average, the " +
                                                  ProfileReport.REPORTED_PERCENTILE + "th percentile and the largest time of a frame in " +
                                                  "milliseconds.")
                                        .whenEmpty("show the last report", arguments -> describeReport(this.profile))
                                        .section("Report lines:")
                                        .item("first", "the covered time, the frames and those whose work took longer than the budget")
                                        .item("total", "the time of the whole frame")
                                        .item("sections", "the parts of a frame, each under the part it runs in")
                                        .item("counts", "the ticks run, the updates that fell behind, the time waited for a tick and other counts")
                                        .item("gc", "the garbage collections and their time")
                                        .item("worst", "the longest frame and the parts that took most of it")
                                        .item("notes", "one line from each source, such as the game's network session or the timeline costs, if any")
                                        .availability("any time; reports are made while a game or a replay runs.")
                                        .example("/perf"));
    }
}
