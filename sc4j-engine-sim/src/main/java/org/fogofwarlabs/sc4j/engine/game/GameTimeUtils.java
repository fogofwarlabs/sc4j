package org.fogofwarlabs.sc4j.engine.game;

import org.jetbrains.annotations.NotNull;

import java.util.Locale;

/**
 * Writes and reads game time: the time a number of ticks takes at normal speed, by the game's {@link TickRate}, as minutes and seconds
 * ({@code 3:58}), with hours in front from one hour on ({@code 1:02:05}). The game clocks, replay lists and replay viewers of the engine and the
 * mods show game time instead of ticks.
 */
public final class GameTimeUtils {
    private static final long MILLISECONDS_PER_SECOND = 1000;
    private static final long SECONDS_PER_MINUTE = 60;
    private static final long SECONDS_PER_HOUR = 3600;

    private static final char SEPARATOR = ':';
    private static final int MAXIMUM_PARTS = 3;

    /**
     * Writes the game time of a number of ticks.
     *
     * @param ticks    the ticks
     * @param tickRate the nominal duration of one tick
     * @return the game time, for example {@code "3:58"} or {@code "1:02:05"}
     */
    public static @NotNull String format(int ticks, @NotNull TickRate tickRate) {
        long seconds = tickRate.toMilliseconds(Math.max(0, ticks)) / MILLISECONDS_PER_SECOND;

        if (seconds >= SECONDS_PER_HOUR) {
            return String.format(Locale.ROOT, "%d:%02d:%02d",
                                 seconds / SECONDS_PER_HOUR, seconds % SECONDS_PER_HOUR / SECONDS_PER_MINUTE, seconds % SECONDS_PER_MINUTE);
        }

        return String.format(Locale.ROOT, "%d:%02d", seconds / SECONDS_PER_MINUTE, seconds % SECONDS_PER_MINUTE);
    }

    /**
     * Reads a game time as the first tick at or after it: seconds ({@code 90}), minutes and seconds ({@code 1:30}) or hours, minutes and
     * seconds ({@code 1:02:05}).
     *
     * @param text     the game time
     * @param tickRate the nominal duration of one tick
     * @return the tick, or {@code -1} if the text is no game time or lies past the last tick
     */
    public static int parse(@NotNull String text, @NotNull TickRate tickRate) {
        String[] parts = text.strip().split(String.valueOf(SEPARATOR), -1);
        long seconds = 0;

        if (parts.length > MAXIMUM_PARTS) {
            return -1;
        }

        for (int index = 0; index < parts.length; index++) {
            long part;

            try {
                part = Long.parseLong(parts[index]);
            } catch (NumberFormatException exception) {
                return -1;
            }

            // Every part after the first counts below sixty.
            if (part < 0 || index > 0 && part >= SECONDS_PER_MINUTE) {
                return -1;
            }

            seconds = seconds * SECONDS_PER_MINUTE + part;
        }

        long tick = Math.ceilDiv(seconds * MILLISECONDS_PER_SECOND, tickRate.getMilliseconds());

        return tick > Integer.MAX_VALUE ? -1 : (int) tick;
    }

    private GameTimeUtils() {
    }
}
