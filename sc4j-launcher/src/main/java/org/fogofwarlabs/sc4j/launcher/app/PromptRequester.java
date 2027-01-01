package org.fogofwarlabs.sc4j.launcher.app;

import org.fogofwarlabs.sc4j.launcher.launch.RuntimeRun;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Names the mod that asks, as the launcher knows it from the run it started. The runtime's question carries no name.
 */
public final class PromptRequester {
    /**
     * Creates a {@link PromptRequester} instance of a run.
     *
     * @param run the launcher's run, or {@code null} for none
     * @return the created {@link PromptRequester} instance, or {@code null} if no run is running
     */
    static @Nullable PromptRequester of(@Nullable RuntimeRun run) {
        return run == null || !run.isRunning() ? null : new PromptRequester(run.getModId(), run.getModName(), run.getModOrigin());
    }


    private final @NotNull String modId;
    private final @NotNull String modName;
    private final @NotNull String origin;

    /**
     * Creates a {@link PromptRequester} instance.
     *
     * @param modId   the mod id
     * @param modName the name of the mod's manifest
     * @param origin  the repository the mod was installed from, or the jar name of a mod put in by hand
     */
    public PromptRequester(@NotNull String modId, @NotNull String modName, @NotNull String origin) {
        this.modId   = modId;
        this.modName = modName;
        this.origin  = origin;
    }

    /**
     * @return the mod id, under which what is allowed for always is kept
     */
    public @NotNull String getModId() {
        return this.modId;
    }

    /**
     * @return the name of the mod's manifest
     */
    public @NotNull String getModName() {
        return this.modName;
    }

    /**
     * @return the repository the mod was installed from, or the jar name of a mod put in by hand
     */
    public @NotNull String getOrigin() {
        return this.origin;
    }
}
