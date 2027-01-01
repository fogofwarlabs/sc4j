package org.fogofwarlabs.sc4j.engine.client.display;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.resource.ResourceKey;
import org.fogofwarlabs.sc4j.engine.resource.ResourceNotFoundException;
import org.fogofwarlabs.sc4j.engine.resource.ResourceProvider;
import org.fogofwarlabs.sc4j.engine.resource.ResourceTypes;
import org.fogofwarlabs.sc4j.engine.resource.graphics.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Names, loads and picks the detail versions of a font, picture, sprite sheet or tileset: the same resource at a whole multiple of its size.
 * The detail of resource {@code <key>} at multiple {@code n} is {@code <key>-<n>x}, for the multiples {@value #MINIMUM_MULTIPLE} up to
 * {@value #MAXIMUM_MULTIPLE}. A drawer draws from the smallest detail whose multiple is at least the physical pixels per resource pixel, or
 * from the largest one if none is that large ({@link DetailSet}). At about one physical pixel per resource pixel or less it draws the resource
 * itself.
 * <p>
 * Everything a detail places is {@code n} times the resource's: the size, anchor and borders of a picture; the frame box and anchor of a
 * sprite sheet; the tile size of a tileset. A detail has the same layers (team colour mask, shadow), number of frames and tiles as its resource.
 * <p>
 * The multiple of a detail sheet is its colour texels per projected pixel ({@link SpriteSheet#getTexelsPerPixel}) over those of the sheet. A
 * detail sheet is drawn by its own layout, so its frames may be cut and packed in another way than the sheet's.
 */
public final class DetailUtils {
    /**
     * The smallest multiple of a detail.
     */
    public static final int MINIMUM_MULTIPLE = 2;
    /**
     * The largest multiple of a detail that a drawer looks for.
     */
    public static final int MAXIMUM_MULTIPLE = 4;

    private static final @NotNull String KEY_SEPARATOR = "-";
    private static final @NotNull String KEY_SUFFIX = "x";
    /**
     * The tolerance of the pixels per resource pixel when a detail is picked, and of the multiple of a detail sheet.
     */
    private static final float TOLERANCE = 0.05f;

    /**
     * Loads one resource of a provider.
     *
     * @param <T> the type of the resource
     */
    @FunctionalInterface
    private interface Loader<T> {
        @NotNull T load(@NotNull ResourceKey key) throws IOException;
    }

    /**
     * Converts a loaded detail to the detail that is drawn.
     *
     * @param <T> the type of the resource
     */
    @FunctionalInterface
    private interface Converter<T> {
        @NotNull T convert(@NotNull T resource, @NotNull T detail, int multiple);
    }

    /**
     * Finds what a detail does not place at its multiple of the resource.
     *
     * @param <T> the type of the resource
     */
    @FunctionalInterface
    private interface Check<T> {
        @Nullable String findMismatch(@NotNull T resource, @NotNull T detail, int multiple);
    }

    /**
     * Creates the key of a detail of a resource.
     *
     * @param key      the key of the resource
     * @param multiple the multiple of the detail
     * @return the created key {@code <key>-<multiple>x}
     */
    public static @NotNull ResourceKey createKey(@NotNull ResourceKey key, int multiple) {
        return ResourceKey.of(key.getName() + KEY_SEPARATOR + multiple + KEY_SUFFIX);
    }

    /**
     * Finds the detail a resource is drawn from.
     *
     * @param multiples     the multiples of the resource's details, smallest first
     * @param pixelsPerUnit the physical pixels per resource pixel of the drawing
     * @return the index of the detail in the multiples, or {@code -1} for the resource itself
     */
    public static int findDetail(int @NotNull [] multiples, float pixelsPerUnit) {
        if (multiples.length == 0 || pixelsPerUnit <= 1 + TOLERANCE) {
            return -1;
        }

        for (int index = 0; index < multiples.length; index++) {
            if (multiples[index] >= pixelsPerUnit - TOLERANCE) {
                return index;
            }
        }

        return multiples.length - 1;
    }

    /**
     * Loads a picture of a provider with its detail pictures.
     *
     * @param resources the provider
     * @param key       the key of the picture
     * @return the picture with its details
     * @throws ResourceNotFoundException if the provider has no picture under the key
     * @throws IOException               if the picture or a detail cannot be read
     * @throws IllegalArgumentException  if a detail's size, anchor, borders or team colour mask does not match the picture at its multiple
     */
    public static @NotNull DetailSet<Picture> loadPictures(@NotNull ResourceProvider resources, @NotNull ResourceKey key) throws IOException {
        return load(key, pictureKey -> resources.load(ResourceTypes.PICTURE, pictureKey), (picture, detail, multiple) -> detail,
                    DetailUtils::findPictureMismatch);
    }

    /**
     * Loads a sprite sheet of a provider with its detail sheets.
     * <p>
     * A detail sheet with as many colour texels per projected pixel as the sheet, such as a sheet of a pack, is measured in its own pixels: its
     * units per pixel are multiplied by the detail's multiple ({@link SpriteLayout#withUnitsPerPixel}).
     *
     * @param resources the provider
     * @param key       the key of the sprite sheet
     * @return the sprite sheet with its details
     * @throws ResourceNotFoundException if the provider has no sprite sheet under the key
     * @throws IOException               if the sheet or a detail cannot be read
     * @throws IllegalArgumentException  if a detail has no colour layer, or its layers, texels per pixel, frame box, anchor or frame count do not match the sheet at its multiple
     */
    public static @NotNull DetailSet<SpriteSheet> loadSpriteSheets(@NotNull ResourceProvider resources, @NotNull ResourceKey key) throws IOException {
        return load(key, sheetKey -> resources.load(ResourceTypes.SPRITE_SHEET, sheetKey), DetailUtils::convertSpriteSheet,
                    DetailUtils::findSpriteSheetMismatch);
    }

    /**
     * Loads the tile pictures of a tileset of a provider with their detail pictures.
     *
     * @param resources the provider
     * @param key       the key of the tileset
     * @return the tile pictures with their details
     * @throws ResourceNotFoundException if the provider has no tileset under the key
     * @throws IOException               if the tile pictures or a detail cannot be read
     * @throws IllegalArgumentException  if a detail's tile size, tile count, shape or pixel format does not match the tileset at its multiple
     */
    public static @NotNull DetailSet<TileGraphics> loadTileGraphics(@NotNull ResourceProvider resources, @NotNull ResourceKey key) throws IOException {
        return load(key, tilesetKey -> resources.load(ResourceTypes.TILE_GRAPHICS, tilesetKey), (tiles, detail, multiple) -> detail,
                    DetailUtils::findTileGraphicsMismatch);
    }

    private static <T> @NotNull DetailSet<T> load(@NotNull ResourceKey key, @NotNull Loader<T> loader, @NotNull Converter<T> converter,
                                                  @NotNull Check<T> check) throws IOException {
        T resource = loader.load(key);
        List<T> details = new ArrayList<>();
        int[] multiples = new int[MAXIMUM_MULTIPLE - MINIMUM_MULTIPLE + 1];

        for (int multiple = MINIMUM_MULTIPLE; multiple <= MAXIMUM_MULTIPLE; multiple++) {
            ResourceKey detailKey = createKey(key, multiple);
            T detail;

            try {
                detail = loader.load(detailKey);
            } catch (ResourceNotFoundException exception) {
                // The provider has no detail of this multiple.
                continue;
            }

            detail = converter.convert(resource, detail, multiple);

            String mismatch = check.findMismatch(resource, detail, multiple);

            if (mismatch != null) {
                throw Exceptions.newIllegalArgumentException("The detail {0} is not {1} at {2} times: {3}", detailKey.getName(), key.getName(),
                                                             multiple, mismatch);
            }

            multiples[details.size()] = multiple;
            details.add(detail);
        }

        return new DetailSet<>(resource, details, Arrays.copyOf(multiples, details.size()));
    }

    private static @Nullable String findPictureMismatch(@NotNull Picture picture, @NotNull Picture detail, int multiple) {
        if (detail.getWidth() != picture.getWidth() * multiple || detail.getHeight() != picture.getHeight() * multiple) {
            return "size " + detail.getWidth() + "x" + detail.getHeight() + " of " + picture.getWidth() + "x" + picture.getHeight();
        }

        if (detail.getAnchorX() != picture.getAnchorX() * multiple || detail.getAnchorY() != picture.getAnchorY() * multiple) {
            return "anchor";
        }

        if (detail.getBorderLeft() != picture.getBorderLeft() * multiple || detail.getBorderTop() != picture.getBorderTop() * multiple ||
            detail.getBorderRight() != picture.getBorderRight() * multiple || detail.getBorderBottom() != picture.getBorderBottom() * multiple) {
            return "borders";
        }

        return (detail.findTeamMask() == null) != (picture.findTeamMask() == null) ? "team colour mask" : null;
    }

    /**
     * Gives the units per pixel of its multiple to a detail sheet that has as many colour texels per projected pixel as the sheet.
     */
    private static @NotNull SpriteSheet convertSpriteSheet(@NotNull SpriteSheet sheet, @NotNull SpriteSheet detail, int multiple) {
        if (!hasSameLayers(sheet, detail) || !isMultiple(sheet, detail, 1)) {
            return detail;
        }

        SpriteLayout layout = detail.getLayout();

        return new SpriteSheet(layout.withUnitsPerPixel(layout.getUnitsPerPixel() * multiple), detail.getLayers());
    }

    private static boolean isMultiple(@NotNull SpriteSheet sheet, @NotNull SpriteSheet detail, int multiple) {
        double ratio = detail.getTexelsPerPixel(LayerRoles.COLOR) / sheet.getTexelsPerPixel(LayerRoles.COLOR);

        return Math.abs(ratio - multiple) <= TOLERANCE;
    }

    private static @Nullable String findSpriteSheetMismatch(@NotNull SpriteSheet sheet, @NotNull SpriteSheet detail, int multiple) {
        SpriteLayout layout = sheet.getLayout();
        SpriteLayout detailLayout = detail.getLayout();
        int units = layout.getUnitsPerPixel();
        int detailUnits = detailLayout.getUnitsPerPixel();

        if (!hasSameLayers(sheet, detail)) {
            return "layers";
        }

        if (!isMultiple(sheet, detail, multiple)) {
            return "texels per pixel " + detail.getTexelsPerPixel(LayerRoles.COLOR) + " of " + sheet.getTexelsPerPixel(LayerRoles.COLOR);
        }

        if (detailLayout.getBoxWidth() * units != layout.getBoxWidth() * detailUnits ||
            detailLayout.getBoxHeight() * units != layout.getBoxHeight() * detailUnits) {
            return "frame box " + detailLayout.getBoxWidth() + "x" + detailLayout.getBoxHeight() + " of " +
                   layout.getBoxWidth() + "x" + layout.getBoxHeight();
        }

        if (detailLayout.getAnchorX() * units != layout.getAnchorX() * detailUnits ||
            detailLayout.getAnchorY() * units != layout.getAnchorY() * detailUnits) {
            return "anchor";
        }

        return detailLayout.getFrameCount() != layout.getFrameCount()
               ? "frame count " + detailLayout.getFrameCount() + " of " + layout.getFrameCount()
               : null;
    }

    /**
     * Checks whether two sheets have layers of the same roles, with colour layers of the same texel format.
     */
    private static boolean hasSameLayers(@NotNull SpriteSheet sheet, @NotNull SpriteSheet detail) {
        if (detail.getLayers().size() != sheet.getLayers().size()) {
            return false;
        }

        for (SheetLayer layer : sheet.getLayers()) {
            SheetLayer detailLayer = detail.findLayer(layer.getRole());

            if (detailLayer == null ||
                layer.getRole() == LayerRoles.COLOR && detailLayer.getStorage().getTexelFormat() != layer.getStorage().getTexelFormat()) {
                return false;
            }
        }

        return true;
    }

    private static @Nullable String findTileGraphicsMismatch(@NotNull TileGraphics tiles, @NotNull TileGraphics detail, int multiple) {
        if (detail.getTileWidth() != tiles.getTileWidth() * multiple || detail.getTileHeight() != tiles.getTileHeight() * multiple) {
            return "tile size " + detail.getTileWidth() + "x" + detail.getTileHeight() + " of " + tiles.getTileWidth() + "x" + tiles.getTileHeight();
        }

        if (detail.getTileCount() != tiles.getTileCount() || detail.getShape() != tiles.getShape() ||
            detail.getPixels().getPixelFormat() != tiles.getPixels().getPixelFormat()) {
            return "tiles";
        }

        return null;
    }

    private DetailUtils() {
    }
}
