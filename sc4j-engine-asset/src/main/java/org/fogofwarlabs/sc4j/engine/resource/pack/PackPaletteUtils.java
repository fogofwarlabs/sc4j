package org.fogofwarlabs.sc4j.engine.resource.pack;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.json.JsonObjectReader;
import org.fogofwarlabs.sc4j.engine.resource.ResourceFiles;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Palette;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.List;

/**
 * Reads a palette file of a pack, a JSON array of {@code "#RRGGBB"} or {@code "#AARRGGBB"} strings, into a {@link Palette}, and the colours of
 * other pack files in the same notation ({@link #parseColor}).
 */
public final class PackPaletteUtils {
    /**
     * The prefix of a palette colour.
     */
    private static final @NotNull String COLOR_PREFIX = "#";
    /**
     * The number of hexadecimal digits of an opaque {@code RRGGBB} colour.
     */
    private static final int OPAQUE_COLOR_DIGITS = 6;
    /**
     * The number of hexadecimal digits of an {@code AARRGGBB} colour.
     */
    private static final int ALPHA_COLOR_DIGITS = 8;
    /**
     * The alpha bits of an opaque colour.
     */
    private static final int OPAQUE_ALPHA = 0xFF000000;
    /**
     * The radix of the colour digits.
     */
    private static final int HEXADECIMAL_RADIX = 16;

    /**
     * Reads a palette.
     *
     * @param source the pack files
     * @param path   the pack path of the palette file
     * @return the palette
     * @throws IOException if the file cannot be read, is not an array of colours or has no or too many colours
     */
    static @NotNull Palette read(@NotNull ResourceFiles source, @NotNull String path) throws IOException {
        List<?> entries = JsonObjectReader.parseArray(source.read(path), path);
        int[] colors = new int[entries.size()];

        if (colors.length < 1 || colors.length > Palette.MAXIMUM_SIZE) {
            throw Exceptions.newIOException("{0}: a palette has 1..{1} colours: {2}", path, Palette.MAXIMUM_SIZE, colors.length);
        }

        for (int index = 0; index < colors.length; index++) {
            String location = path + "[" + index + "]";

            colors[index] = parseColor(JsonObjectReader.toText(entries.get(index), location), location);
        }

        return new Palette(colors);
    }

    /**
     * Parses a colour of a pack file.
     *
     * @param color    the colour, {@code "#RRGGBB"} for an opaque one or {@code "#AARRGGBB"}
     * @param location the location of the colour, for diagnostics
     * @return the colour, packed {@code 0xAARRGGBB}
     * @throws IOException if the text is not a colour
     */
    public static int parseColor(@NotNull String color, @NotNull String location) throws IOException {
        int digits = color.length() - COLOR_PREFIX.length();

        if (!color.startsWith(COLOR_PREFIX) || digits != OPAQUE_COLOR_DIGITS && digits != ALPHA_COLOR_DIGITS) {
            throw Exceptions.newIOException("{0}: expected #RRGGBB or #AARRGGBB, found {1}.", location, color);
        }

        int value;

        try {
            value = Integer.parseUnsignedInt(color.substring(COLOR_PREFIX.length()), HEXADECIMAL_RADIX);
        } catch (NumberFormatException exception) {
            throw Exceptions.newIOException(exception, "{0}: expected #RRGGBB or #AARRGGBB, found {1}.", location, color);
        }

        return digits == OPAQUE_COLOR_DIGITS ? value | OPAQUE_ALPHA : value;
    }


    private PackPaletteUtils() {
    }
}
