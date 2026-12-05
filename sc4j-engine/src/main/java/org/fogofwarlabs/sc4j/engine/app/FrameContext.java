package org.fogofwarlabs.sc4j.engine.app;

import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.manifest.settings.SettingKey;
import org.jetbrains.annotations.NotNull;

/**
 * Names what a client's current scene shows ({@link ClientScene#getFrameContext}), which chooses the frame limit of the run's engine settings
 * that the client's main loop keeps to ({@link ClientDisplay#getFrameLimit(FrameContext)}): a menu or a game.
 */
public enum FrameContext {
    /**
     * A menu, a lobby or another screen around the games: the frame limit {@link EngineSettings#MENU_FRAME_LIMIT}.
     */
    MENU(EngineSettings.MENU_FRAME_LIMIT),
    /**
     * A running game or replay: the frame limit {@link EngineSettings#GAME_FRAME_LIMIT}.
     */
    GAME(EngineSettings.GAME_FRAME_LIMIT);

    private final @NotNull SettingKey<Integer> frameLimitKey;

    /**
     * Creates a {@link FrameContext} instance.
     *
     * @param frameLimitKey the engine setting of the frame limit
     */
    FrameContext(@NotNull SettingKey<Integer> frameLimitKey) {
        this.frameLimitKey = frameLimitKey;
    }

    /**
     * @return the key of the engine setting that holds the frame limit of the context
     */
    public @NotNull SettingKey<Integer> getFrameLimitKey() {
        return this.frameLimitKey;
    }
}
