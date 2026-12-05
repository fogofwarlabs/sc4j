package org.fogofwarlabs.sc4j.engine.mod;

import org.jetbrains.annotations.NotNull;

/**
 * Runs a mod without window, audio and input: a named job of the simulation for tests, research and servers, started with the runtime's
 * {@code --task <name>}. Its own arguments are the mod's arguments of the run ({@link ModContext#getArguments()}). The engine offers default
 * tasks for every mod that registers its games ({@link ModRegistration#registerGames}); a mod registers more of its own
 * ({@link ModRegistration#registerHeadlessTask}).
 */
public interface HeadlessTask {
    /**
     * @return the name of the task on the command line, such as {@code simulate}: lower case letters, digits and single hyphens
     */
    @NotNull String getName();

    /**
     * Runs the task until it is done.
     *
     * @param run     the mod's run: context, identity, game definition, games, resources, formats and services
     * @param request what the run is asked to start: a replay to play or a game to join
     * @throws ModException if the task refuses its arguments or the launch request, or fails
     */
    void run(@NotNull ModRun run, @NotNull LaunchRequest request) throws ModException;
}
