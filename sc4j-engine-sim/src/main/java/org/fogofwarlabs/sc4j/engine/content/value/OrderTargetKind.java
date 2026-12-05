package org.fogofwarlabs.sc4j.engine.content.value;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.property.PropertyReadContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Names what an order type is aimed at: the target kind of the order types ({@code OrderProperties.TARGET_KIND}). The order validator refuses a
 * target without what the kind needs, and the order system keeps of a target only what the kind takes. A data file writes the kind by its name.
 */
public enum OrderTargetKind {
    /**
     * The order takes no target, such as stop or hold position: a given target is dropped and the order aims at the unit's own position.
     */
    NONE("none"),
    /**
     * The order needs a point, such as patrol or a build site: a unit target stands for its position, and the target unit is dropped.
     */
    POINT("point"),
    /**
     * The order needs a unit, such as attack one target or gather from a container: the point is the unit's position unless the target names
     * one.
     */
    UNIT("unit"),
    /**
     * The order needs a point or a unit and keeps both, such as move, which follows a target unit and goes to a point without one.
     */
    POINT_OR_UNIT("point-or-unit");

    /**
     * Finds a target kind by the name a data file names it by.
     *
     * @param name the name, such as {@code "point-or-unit"}
     * @return the target kind, or {@code null} if no kind has the name
     */
    public static @Nullable OrderTargetKind find(@NotNull String name) {
        for (OrderTargetKind kind : values()) {
            if (kind.name.equals(name)) {
                return kind;
            }
        }

        return null;
    }

    /**
     * Reads a target kind from a data file: its name.
     *
     * @param value    the parsed JSON value
     * @param location the location of the value, for diagnostics
     * @param context  resolves content ids, unused
     * @return the target kind
     * @throws IOException if the value is not the name of a target kind
     */
    public static @NotNull OrderTargetKind readJson(@NotNull Object value, @NotNull String location, @NotNull PropertyReadContext context) throws IOException {
        OrderTargetKind kind = value instanceof String name ? find(name) : null;

        if (kind == null) {
            throw Exceptions.newIOException("{0}: expected \"none\", \"point\", \"unit\" or \"point-or-unit\", found {1}.", location, value);
        }

        return kind;
    }


    private final @NotNull String name;

    OrderTargetKind(@NotNull String name) {
        this.name = name;
    }

    /**
     * @return the name a data file names the kind by, such as {@code "point-or-unit"}
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return {@code true} if an order of the kind keeps the point of its target, {@code false} if it aims at the unit's own position
     */
    public boolean takesPoint() {
        return this != NONE;
    }

    /**
     * @return {@code true} if an order of the kind keeps the unit of its target, {@code false} if it drops it
     */
    public boolean takesUnit() {
        return this == UNIT || this == POINT_OR_UNIT;
    }
}
