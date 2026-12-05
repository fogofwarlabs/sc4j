package org.fogofwarlabs.sc4j.engine.content.value;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.json.JsonObjectReader;
import org.fogofwarlabs.sc4j.engine.content.property.PropertyReadContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Describes where a unit type stands on the grid of a map: a block of cells of the map's grid topology, centred on the unit's position. A
 * placed unit, such as a structure, needs every cell of its footprint to be buildable. The empty footprint ({@link #NONE}) is a unit type that
 * is not placed on the grid. A data file writes {@code {"width": 2, "height": 2}}.
 */
public final class Footprint {
    /**
     * The footprint of a unit type that is not placed on the grid.
     */
    public static final @NotNull Footprint NONE = new Footprint(0, 0);

    private static final @NotNull String WIDTH_FIELD = "width";
    private static final @NotNull String HEIGHT_FIELD = "height";
    /**
     * The number of fields of a footprint in a data file.
     */
    private static final int FIELD_COUNT = 2;

    /**
     * The odd multiplier of the hash code.
     */
    private static final int HASH_MULTIPLIER = 31;

    /**
     * Creates a {@link Footprint} instance.
     *
     * @param width  the number of columns of cells, at least {@code 0}
     * @param height the number of rows of cells, at least {@code 0}
     * @return the created {@link Footprint} instance, or {@link #NONE} for a footprint without cells
     * @throws IllegalArgumentException if a size is negative, or one of them is {@code 0} and the other is not
     */
    public static @NotNull Footprint of(int width, int height) {
        if (width < 0 || height < 0 || (width == 0) != (height == 0)) {
            throw Exceptions.newIllegalArgumentException("Invalid footprint: {0} x {1}", width, height);
        }

        return width == 0 ? NONE : new Footprint(width, height);
    }

    /**
     * Reads a footprint from a data file: an object with the fields {@code width} and {@code height}.
     *
     * @param value    the parsed JSON value
     * @param location the location of the value, for diagnostics
     * @param context  resolves content ids, unused
     * @return the footprint
     * @throws IOException if the value is not such an object or the sizes are invalid
     */
    public static @NotNull Footprint readJson(@NotNull Object value, @NotNull String location, @NotNull PropertyReadContext context) throws IOException {
        JsonObjectReader object = JsonObjectReader.of(value, location);
        int width = object.getInt(WIDTH_FIELD);
        int height = object.getInt(HEIGHT_FIELD);

        if (object.getNames().size() != FIELD_COUNT || width < 0 || height < 0 || (width == 0) != (height == 0)) {
            throw Exceptions.newIOException("{0}: expected a footprint of width and height, found {1}.", location, value);
        }

        return of(width, height);
    }


    private final int width;
    private final int height;

    private Footprint(int width, int height) {
        this.width  = width;
        this.height = height;
    }

    /**
     * @return the number of columns of cells
     */
    public int getWidth() {
        return this.width;
    }

    /**
     * @return the number of rows of cells
     */
    public int getHeight() {
        return this.height;
    }

    /**
     * @return {@code true} if the footprint has no cell, {@code false} otherwise
     */
    public boolean isEmpty() {
        return this.width == 0;
    }


    /**
     * @param object the other object
     * @return {@code true} if the other object is a footprint of the same size, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object object) {
        return object instanceof Footprint other && other.width == this.width && other.height == this.height;
    }

    /**
     * @return the hash code of the size
     */
    @Override
    public int hashCode() {
        return HASH_MULTIPLIER * this.width + this.height;
    }

    /**
     * @return the size, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return this.width + "x" + this.height;
    }
}
