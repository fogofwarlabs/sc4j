package org.fogofwarlabs.sc4j.engine.trigger;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Names how many values a trigger variable holds in a game.
 */
public enum TriggerVariableScope {
    /**
     * One value for the game.
     */
    GAME("game"),
    /**
     * One value for each player.
     */
    PLAYER("player");

    /**
     * Finds a scope by its name in the map format.
     *
     * @param mapName the name, such as {@code "player"}
     * @return the scope, or {@code null} if no scope has the name
     */
    public static @Nullable TriggerVariableScope find(@NotNull String mapName) {
        for (TriggerVariableScope scope : values()) {
            if (scope.mapName.equals(mapName)) {
                return scope;
            }
        }

        return null;
    }

    private final @NotNull String mapName;

    TriggerVariableScope(@NotNull String mapName) {
        this.mapName = mapName;
    }

    /**
     * @return the name of the scope in the map format, such as {@code "player"}
     */
    public @NotNull String getMapName() {
        return this.mapName;
    }
}
