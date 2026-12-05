package org.fogofwarlabs.sc4j.engine.content.value;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.json.JsonObjectReader;
import org.fogofwarlabs.sc4j.engine.content.property.PropertyReadContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Describes the space a unit takes in the world: a box around the unit's position, given by its extent in world units to the left, up, right
 * and down. The bounds of a unit, its collisions and the range of its weapons are measured from it. The empty shape ({@link #POINT}) is the
 * position alone. A data file writes {@code {"left": 6, "up": 6, "right": 6, "down": 6}}.
 */
public final class CollisionShape {
    /**
     * The shape of a unit that takes only its position.
     */
    public static final @NotNull CollisionShape POINT = new CollisionShape(0, 0, 0, 0);

    private static final @NotNull String LEFT_FIELD = "left";
    private static final @NotNull String UP_FIELD = "up";
    private static final @NotNull String RIGHT_FIELD = "right";
    private static final @NotNull String DOWN_FIELD = "down";
    /**
     * The number of fields of a shape in a data file.
     */
    private static final int FIELD_COUNT = 4;

    /**
     * The odd multiplier of the hash code.
     */
    private static final int HASH_MULTIPLIER = 31;

    /**
     * Creates a {@link CollisionShape} instance of a box.
     *
     * @param left  the extent left of the position, at least {@code 0}
     * @param up    the extent above the position, at least {@code 0}
     * @param right the extent right of the position, at least {@code 0}
     * @param down  the extent below the position, at least {@code 0}
     * @return the created {@link CollisionShape} instance
     * @throws IllegalArgumentException if an extent is negative
     */
    public static @NotNull CollisionShape box(int left, int up, int right, int down) {
        if (left < 0 || up < 0 || right < 0 || down < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid collision box: {0}, {1}, {2}, {3}", left, up, right, down);
        }

        return new CollisionShape(left, up, right, down);
    }

    /**
     * Creates a {@link CollisionShape} instance of a box with the same extent on every side.
     *
     * @param extent the extent on every side of the position, at least {@code 0}
     * @return the created {@link CollisionShape} instance
     * @throws IllegalArgumentException if the extent is negative
     */
    public static @NotNull CollisionShape box(int extent) {
        return box(extent, extent, extent, extent);
    }

    /**
     * Reads a shape from a data file: an object with the fields {@code left}, {@code up}, {@code right} and {@code down}.
     *
     * @param value    the parsed JSON value
     * @param location the location of the value, for diagnostics
     * @param context  resolves content ids, unused
     * @return the shape
     * @throws IOException if the value is not such an object or an extent is negative
     */
    public static @NotNull CollisionShape readJson(@NotNull Object value, @NotNull String location, @NotNull PropertyReadContext context) throws IOException {
        JsonObjectReader object = JsonObjectReader.of(value, location);
        int left = object.getInt(LEFT_FIELD);
        int up = object.getInt(UP_FIELD);
        int right = object.getInt(RIGHT_FIELD);
        int down = object.getInt(DOWN_FIELD);

        if (object.getNames().size() != FIELD_COUNT || left < 0 || up < 0 || right < 0 || down < 0) {
            throw Exceptions.newIOException("{0}: expected a collision box of left, up, right and down, found {1}.", location, value);
        }

        return new CollisionShape(left, up, right, down);
    }


    private final int left;
    private final int up;
    private final int right;
    private final int down;

    private CollisionShape(int left, int up, int right, int down) {
        this.left  = left;
        this.up    = up;
        this.right = right;
        this.down  = down;
    }

    /**
     * @return the extent left of the position
     */
    public int getLeft() {
        return this.left;
    }

    /**
     * @return the extent above the position
     */
    public int getUp() {
        return this.up;
    }

    /**
     * @return the extent right of the position
     */
    public int getRight() {
        return this.right;
    }

    /**
     * @return the extent below the position
     */
    public int getDown() {
        return this.down;
    }


    /**
     * @param object the other object
     * @return {@code true} if the other object is a shape of the same extents, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object object) {
        return object instanceof CollisionShape other &&
               other.left == this.left && other.up == this.up && other.right == this.right && other.down == this.down;
    }

    /**
     * @return the hash code of the extents
     */
    @Override
    public int hashCode() {
        return ((this.left * HASH_MULTIPLIER + this.up) * HASH_MULTIPLIER + this.right) * HASH_MULTIPLIER + this.down;
    }

    /**
     * @return the extents, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return "box(" + this.left + ", " + this.up + ", " + this.right + ", " + this.down + ")";
    }
}
