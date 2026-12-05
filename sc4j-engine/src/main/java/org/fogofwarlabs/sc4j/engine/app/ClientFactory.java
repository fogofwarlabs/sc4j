package org.fogofwarlabs.sc4j.engine.app;

import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.jetbrains.annotations.NotNull;

/**
 * Creates a mod's client: the engine's {@link ClientShell} calls it once the window and the devices are open, and the {@link SceneClient}
 * opens the first scene it creates. The launch request ({@link SceneClient#getLaunchRequest()}) says whether the run plays a replay or joins a
 * game, so the mod may start with its replay viewer or its lobby instead of its menu. A mod registers it with
 * {@link org.fogofwarlabs.sc4j.engine.mod.ModRegistration#registerClient}.
 */
@FunctionalInterface
public interface ClientFactory {
    /**
     * Creates the first scene.
     *
     * @param client the client the scene runs on
     * @return the created {@link ClientScene} instance, not opened yet
     * @throws ModException if the mod refuses the launch request
     */
    @NotNull ClientScene createFirstScene(@NotNull SceneClient client) throws ModException;
}
