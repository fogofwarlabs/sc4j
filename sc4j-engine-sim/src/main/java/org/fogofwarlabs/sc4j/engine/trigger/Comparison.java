package org.fogofwarlabs.sc4j.engine.trigger;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Compares a counted or measured value with the amount of an engine trigger condition.
 */
public enum Comparison {
    /**
     * The value is at least the amount.
     */
    AT_LEAST("at-least"),
    /**
     * The value is at most the amount.
     */
    AT_MOST("at-most"),
    /**
     * The value is the amount.
     */
    EXACTLY("exactly");

    /**
     * Finds a comparison by its name in the map format.
     *
     * @param mapName the name, such as {@code "at-least"}
     * @return the comparison, or {@code null} if no comparison has the name
     */
    public static @Nullable Comparison find(@NotNull String mapName) {
        for (Comparison comparison : values()) {
            if (comparison.mapName.equals(mapName)) {
                return comparison;
            }
        }

        return null;
    }

    private final @NotNull String mapName;

    Comparison(@NotNull String mapName) {
        this.mapName = mapName;
    }

    /**
     * @return the name of the comparison in the map format, such as {@code "at-least"}
     */
    public @NotNull String getMapName() {
        return this.mapName;
    }

    /**
     * Compares a value with an amount.
     *
     * @param value  the counted or measured value
     * @param amount the amount of the condition
     * @return {@code true} if the value matches the amount by this comparison, {@code false} otherwise
     */
    public boolean test(int value, int amount) {
        return switch (this) {
            case AT_LEAST -> value >= amount;
            case AT_MOST -> value <= amount;
            case EXACTLY -> value == amount;
        };
    }
}
