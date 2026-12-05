package org.fogofwarlabs.sc4j.engine.mod.task;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.ModGames;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Writes what the engine's default tasks and a mod's own headless tasks report: the per-tick state hashes, one hexadecimal number per line,
 * and the outcome of a game, {@code ticks <n>} and a line of {@code <player index>=<outcome>}, so that two runs can be compared file by file.
 */
public final class TaskOutputUtils {
    private static final @NotNull String TICKS_PREFIX = "ticks ";
    private static final char LINE_END = '\n';
    private static final char OUTCOME_SEPARATOR = ' ';
    private static final char OUTCOME_ASSIGNMENT = '=';

    /**
     * Finds a map of the mod by name, the mod's first map without a name.
     *
     * @param task  the name of the task, for the messages
     * @param games the mod's games
     * @param name  the map name, or {@code null} for the first map
     * @return the map
     * @throws ModException if the mod has no map, or none of the name
     */
    public static @NotNull MapReference requireMap(@NotNull String task, @NotNull ModGames games, @Nullable String name) throws ModException {
        List<MapReference> maps = games.getMaps();
        List<String> names = new ArrayList<>(maps.size());

        for (MapReference map : maps) {
            if (name == null || map.getName().equals(name)) {
                return map;
            }

            names.add(map.getName());
        }

        throw ModException.create("The task {0} finds no map {1}; the maps are {2}.", task, name, names);
    }

    /**
     * Describes the outcome of every player of a game on one line ({@link Game#getOutcome()}).
     *
     * @param game the game
     * @return the outcomes, such as {@code 0=VICTORY 1=DEFEAT}
     */
    public static @NotNull String describeOutcome(@NotNull Game game) {
        StringBuilder outcomes = new StringBuilder();

        for (int index = 0; index < game.getPlayerCount(); index++) {
            if (index > 0) {
                outcomes.append(OUTCOME_SEPARATOR);
            }

            outcomes.append(index).append(OUTCOME_ASSIGNMENT).append(game.getOutcome().getOutcome(game.getPlayer(index)));
        }

        return outcomes.toString();
    }

    /**
     * Writes the per-tick state hashes, when a file is named.
     *
     * @param file       the file, or {@code null} for none
     * @param tickHashes the hash after each tick, in tick order
     * @throws IOException if the file cannot be written
     */
    public static void writeTickHashes(@Nullable Path file, @NotNull List<@NotNull Long> tickHashes) throws IOException {
        if (file == null) {
            return;
        }

        StringBuilder text = new StringBuilder();

        for (long hash : tickHashes) {
            text.append(Long.toHexString(hash)).append(LINE_END);
        }

        Files.writeString(file, text, StandardCharsets.UTF_8);
    }

    /**
     * Writes the ticks and the outcome of a game, when a file is named.
     *
     * @param file the file, or {@code null} for none
     * @param game the game
     * @throws IOException if the file cannot be written
     */
    public static void writeOutcome(@Nullable Path file, @NotNull Game game) throws IOException {
        if (file == null) {
            return;
        }

        Files.writeString(file, TICKS_PREFIX + game.getClock().getTick() + LINE_END + describeOutcome(game) + LINE_END, StandardCharsets.UTF_8);
    }

    /**
     * Writes a file, its folders created when missing.
     *
     * @param file     the file
     * @param contents the contents
     * @throws IOException if the file cannot be written
     */
    public static void writeFile(@NotNull Path file, byte @NotNull [] contents) throws IOException {
        Path folder = file.toAbsolutePath().getParent();

        if (folder != null) {
            Files.createDirectories(folder);
        }

        Files.write(file, contents);
    }


    private TaskOutputUtils() {
    }
}
