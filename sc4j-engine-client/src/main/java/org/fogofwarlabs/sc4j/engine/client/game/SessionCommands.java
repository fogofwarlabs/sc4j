package org.fogofwarlabs.sc4j.engine.client.game;

import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommand;
import org.fogofwarlabs.sc4j.engine.client.console.ConsoleCommandRegistry;
import org.fogofwarlabs.sc4j.engine.session.SimulationPacer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

/**
 * Holds the engine session slash commands of a game or a replay, which the scene that runs the session registers: {@code /speed} (show the
 * speed, or set one of the pacer's speed steps), {@code /pause} and {@code /resume}, and {@code /leave}. A session whose ticks this machine
 * alone does not pace (a network game) gets {@code /leave} only.
 */
public final class SessionCommands {
    /**
     * Pauses or resumes a session: the pacer of a game, the player of a replay.
     */
    @FunctionalInterface
    public interface Pause {
        /**
         * Pauses or resumes the session.
         *
         * @param paused whether the session pauses
         */
        void setPaused(boolean paused);
    }

    private static @NotNull String setSpeed(@NotNull SimulationPacer pacer, @NotNull String @NotNull [] arguments) {
        int chosen;

        try {
            chosen = arguments.length == 1 ? Integer.parseInt(arguments[0]) : 0;
        } catch (NumberFormatException exception) {
            chosen = 0;
        }

        if (!pacer.getSpeedSteps().contains(chosen)) {
            return "Use /speed with one of " + pacer.getSpeedSteps() + ".";
        }

        pacer.setSpeed(chosen);

        return describeSpeed(pacer);
    }

    private static @NotNull String describeSpeed(@NotNull SimulationPacer pacer) {
        return "Speed x" + pacer.getSpeed() + ".";
    }

    private static @NotNull String setPaused(@NotNull Pause pause, boolean paused) {
        pause.setPaused(paused);

        return paused ? "Paused." : "Resumed.";
    }


    private final @NotNull SimulationPacer pacer;
    private final @Nullable Pause pause;
    private final @NotNull Supplier<@NotNull String> leave;

    /**
     * Creates a {@link SessionCommands} instance.
     *
     * @param pacer the pacer of the session, whose speed steps {@code /speed} offers
     * @param pause pauses and resumes the session, or {@code null} for a session this machine does not pace alone (no speed and no pause)
     * @param leave leaves the session and returns the reply line, for example {@code Left the game.}
     */
    public SessionCommands(@NotNull SimulationPacer pacer, @Nullable Pause pause, @NotNull Supplier<@NotNull String> leave) {
        this.pacer = pacer;
        this.pause = pause;
        this.leave = leave;
    }


    /**
     * Registers the session commands.
     *
     * @param registry the registry of the client's commands
     */
    public void register(@NotNull ConsoleCommandRegistry registry) {
        SimulationPacer pacer = this.pacer;
        Pause pause = this.pause;

        registry.register(ConsoleCommand.of("/leave", "", "leave and return to the menu")
                                        .whenEmpty("leave", arguments -> this.leave.get())
                                        .availability("in a game or a replay."));

        if (pause == null) {
            return;
        }

        registry.register(ConsoleCommand.of("/speed", "[<speed>]", "show or set the speed")
                                        .describe("Sets how many ticks run in the time of one at normal speed, one of " + pacer.getSpeedSteps() + ".")
                                        .whenEmpty("show the speed", arguments -> describeSpeed(pacer))
                                        .otherwise("<speed>", "set the speed", arguments -> setSpeed(pacer, arguments))
                                        .availability("in a local game or a replay.")
                                        .example("/speed 4"));
        registry.register(ConsoleCommand.of("/pause", "", "pause")
                                        .whenEmpty("pause", arguments -> setPaused(pause, true))
                                        .availability("in a local game or a replay."));
        registry.register(ConsoleCommand.of("/resume", "", "resume after a pause")
                                        .whenEmpty("resume", arguments -> setPaused(pause, false))
                                        .availability("in a local game or a replay."));
    }
}
