package org.fogofwarlabs.sc4j.engine.trigger;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Changes a value by the amount of an engine trigger action. A result beyond the {@code int} range is the nearest value of the range.
 */
public enum ValueOperation {
    /**
     * The value becomes the amount.
     */
    SET("set"),
    /**
     * The value grows by the amount.
     */
    ADD("add"),
    /**
     * The value shrinks by the amount.
     */
    SUBTRACT("subtract");

    /**
     * Finds an operation by its name in the map format.
     *
     * @param mapName the name, such as {@code "add"}
     * @return the operation, or {@code null} if no operation has the name
     */
    public static @Nullable ValueOperation find(@NotNull String mapName) {
        for (ValueOperation operation : values()) {
            if (operation.mapName.equals(mapName)) {
                return operation;
            }
        }

        return null;
    }

    private final @NotNull String mapName;

    ValueOperation(@NotNull String mapName) {
        this.mapName = mapName;
    }

    /**
     * @return the name of the operation in the map format, such as {@code "add"}
     */
    public @NotNull String getMapName() {
        return this.mapName;
    }

    /**
     * Changes a value by an amount.
     *
     * @param value  the current value
     * @param amount the amount of the action
     * @return the changed value, held within the {@code int} range
     */
    public int apply(int value, int amount) {
        return switch (this) {
            case SET -> amount;
            case ADD -> Math.clamp((long) value + amount, Integer.MIN_VALUE, Integer.MAX_VALUE);
            case SUBTRACT -> Math.clamp((long) value - amount, Integer.MIN_VALUE, Integer.MAX_VALUE);
        };
    }
}
