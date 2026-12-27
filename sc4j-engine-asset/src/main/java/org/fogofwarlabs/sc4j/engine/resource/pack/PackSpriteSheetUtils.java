package org.fogofwarlabs.sc4j.engine.resource.pack;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.json.JsonObjectReader;
import org.fogofwarlabs.sc4j.engine.resource.ResourceFiles;
import org.fogofwarlabs.sc4j.engine.resource.graphics.*;
import org.fogofwarlabs.sc4j.engine.resource.graphics.build.AtlasPacker;
import org.fogofwarlabs.sc4j.engine.resource.graphics.build.SpriteSheetBuilder;
import org.jetbrains.annotations.NotNull;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.color.ColorSpace;
import java.awt.image.*;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.*;
import java.util.List;

/**
 * Reads a sprite sheet definition of a pack and its PNG layers into a {@link SpriteSheet}: a grid of {@code columns} by {@code rows} cells
 * of {@code frameWidth} by {@code frameHeight} pixels, frame {@code row * columns + column}, with one anchor for every frame.
 * <p>
 * Each layer names its role by the role names of the pack ({@link PackAssets#addLayerRole}) and its PNG picture of the whole grid. A colour
 * or data role reads the picture as RGBA; a scalar role reads one channel ({@code "channel"}, by default red for every scalar role, grey for a
 * greyscale PNG) as 8-bit values, a palette PNG through its palette colours and transparency. Every picture is the layer of the whole atlas and
 * every frame is its grid cell, unless the definition asks to cut every frame to its visible box ({@code "trimmed": true},
 * {@link SpriteSheetBuilder}).
 */
final class PackSpriteSheetUtils {
    /**
     * The field of a picture.
     */
    static final @NotNull String IMAGE_FIELD = "image";
    /**
     * The field of the team mask picture of a picture definition.
     */
    static final @NotNull String TEAM_MASK_FIELD = "teamMask";
    /**
     * The field of the layer list.
     */
    static final @NotNull String LAYERS_FIELD = "layers";
    /**
     * The field of the role name of a layer.
     */
    static final @NotNull String ROLE_FIELD = "role";
    /**
     * The field of the channel a scalar layer reads.
     */
    static final @NotNull String CHANNEL_FIELD = "channel";
    /**
     * The field that asks to cut every frame to its visible box.
     */
    static final @NotNull String TRIMMED_FIELD = "trimmed";
    /**
     * The field of the frame width.
     */
    static final @NotNull String FRAME_WIDTH_FIELD = "frameWidth";
    /**
     * The field of the frame height.
     */
    static final @NotNull String FRAME_HEIGHT_FIELD = "frameHeight";
    /**
     * The field of the number of grid columns.
     */
    static final @NotNull String COLUMNS_FIELD = "columns";
    /**
     * The field of the number of grid rows.
     */
    static final @NotNull String ROWS_FIELD = "rows";
    /**
     * The field of the anchor object.
     */
    static final @NotNull String ANCHOR_FIELD = "anchor";
    /**
     * The field of the horizontal anchor position.
     */
    static final @NotNull String ANCHOR_X_FIELD = "x";
    /**
     * The field of the vertical anchor position.
     */
    static final @NotNull String ANCHOR_Y_FIELD = "y";

    /**
     * The channels a scalar layer reads, by their names in a definition.
     */
    private static final @NotNull List<@NotNull Channel> STORED_CHANNELS = List.of(Channel.RED, Channel.GREEN, Channel.BLUE, Channel.ALPHA);

    private static final int ALPHA_SHIFT = 24;
    private static final int RED_SHIFT = 16;
    private static final int GREEN_SHIFT = 8;
    private static final int BLUE_SHIFT = 0;
    private static final int CHANNEL_MASK = 0xFF;
    private static final int RGB_MASK = 0xFFFFFF;

    /**
     * The value of the alpha channel of a picture without alpha.
     */
    private static final byte OPAQUE_VALUE = (byte) 0xFF;

    /**
     * The sample sizes of a greyscale picture whose samples are read as they are stored, the high byte of a wider one.
     */
    private static final int GREY_SAMPLE_SIZE = 8;
    private static final int WIDE_GREY_SAMPLE_SIZE = 16;

    /**
     * The largest atlas width and height of a trimmed sheet.
     */
    private static final int MAXIMUM_EXTENT = 16384;
    /**
     * The free pixels between the frames of a trimmed sheet: one for each of two neighbours, which holds the edge colour of its frame.
     */
    private static final int FRAME_PADDING = 2;

    /**
     * The signature that starts every PNG file.
     */
    private static final byte @NotNull [] PNG_SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};

    /**
     * Reads a sprite sheet.
     *
     * @param source         the pack files
     * @param definitionPath the pack path of the sprite sheet definition
     * @param roles          the layer roles of the pack by their names
     * @return the sprite sheet
     * @throws IOException if a file cannot be read, a picture is not a PNG of the grid's size, a layer names an unknown or repeated role or a field is invalid
     */
    static @NotNull SpriteSheet read(@NotNull ResourceFiles source, @NotNull String definitionPath,
                                     @NotNull Map<@NotNull String, @NotNull LayerRole> roles) throws IOException {
        JsonObjectReader definition = JsonObjectReader.parse(source.read(definitionPath), definitionPath);
        int frameWidth = definition.getInt(FRAME_WIDTH_FIELD);
        int frameHeight = definition.getInt(FRAME_HEIGHT_FIELD);
        int columns = definition.getInt(COLUMNS_FIELD);
        int rows = definition.getInt(ROWS_FIELD);
        JsonObjectReader anchor = definition.getObject(ANCHOR_FIELD);
        List<?> layerList = definition.getArray(LAYERS_FIELD);

        if (frameWidth < 1 || frameHeight < 1 || columns < 1 || rows < 1) {
            throw Exceptions.newIOException("{0}: the frame grid must not be empty: {1}x{2} frames of {3}x{4}",
                                            definitionPath, columns, rows, frameWidth, frameHeight);
        }

        if (layerList.isEmpty()) {
            throw Exceptions.newIOException("{0}: a sprite sheet has at least one layer.", definition.getLocation(LAYERS_FIELD));
        }

        int sheetWidth = columns * frameWidth;
        int sheetHeight = rows * frameHeight;
        List<SheetLayer> layers = new ArrayList<>(layerList.size());

        for (int index = 0; index < layerList.size(); index++) {
            String location = JsonObjectReader.getElementLocation(definition.getLocation(LAYERS_FIELD), index);
            JsonObjectReader layer = JsonObjectReader.of(layerList.get(index), location);
            String roleName = layer.getText(ROLE_FIELD);
            LayerRole role = roles.get(roleName);

            if (role == null) {
                throw Exceptions.newIOException("{0}: unknown layer role {1}.", layer.getLocation(ROLE_FIELD), roleName);
            }

            for (SheetLayer previous : layers) {
                if (previous.getRole() == role) {
                    throw Exceptions.newIOException("{0}: the layer role {1} is given twice.", layer.getLocation(ROLE_FIELD), roleName);
                }
            }

            BufferedImage image = readPicture(source, definitionPath, layer.getText(IMAGE_FIELD), sheetWidth, sheetHeight);

            layers.add(SheetLayer.of(role, readStorage(layer, role, image)));
        }

        int anchorX = anchor.getInt(ANCHOR_X_FIELD);
        int anchorY = anchor.getInt(ANCHOR_Y_FIELD);

        if (definition.getBoolean(TRIMMED_FIELD, false)) {
            return buildTrimmed(layers, frameWidth, frameHeight, columns, rows, anchorX, anchorY);
        }

        SpriteLayout.Builder layout = SpriteLayout.builder(frameWidth, frameHeight, sheetWidth, sheetHeight).setAnchor(anchorX, anchorY);

        for (int frameIndex = 0; frameIndex < columns * rows; frameIndex++) {
            layout.addFrame(new SpriteFrame(0, 0, frameWidth, frameHeight, frameIndex % columns * frameWidth, frameIndex / columns * frameHeight));
        }

        return new SpriteSheet(layout.build(), layers);
    }

    private static @NotNull PixelStorage readStorage(@NotNull JsonObjectReader layer, @NotNull LayerRole role,
                                                     @NotNull BufferedImage image) throws IOException {
        String channelName = layer.findText(CHANNEL_FIELD);

        if (role.getKind() != RoleKind.SCALAR) {
            if (channelName != null) {
                throw Exceptions.newIOException("{0}: only a scalar layer reads one channel.", layer.getLocation(CHANNEL_FIELD));
            }

            return PixelStorage.ofRgba(image.getWidth(), image.getHeight(), readArgbPixels(image));
        }

        Channel channel = Channel.RED;

        if (channelName != null) {
            channel = null;

            for (Channel candidate : STORED_CHANNELS) {
                if (candidate.name().toLowerCase(Locale.ROOT).equals(channelName)) {
                    channel = candidate;
                }
            }

            if (channel == null) {
                throw Exceptions.newIOException("{0}: unknown channel {1}; expected red, green, blue or alpha.", layer.getLocation(CHANNEL_FIELD),
                                                channelName);
            }
        }

        return PixelStorage.ofAlpha(image.getWidth(), image.getHeight(), readChannel(image, channel));
    }

    private static @NotNull SpriteSheet buildTrimmed(@NotNull List<@NotNull SheetLayer> layers,
                                                     int frameWidth, int frameHeight, int columns, int rows,
                                                     int anchorX, int anchorY) {
        SpriteSheetBuilder builder = SpriteSheetBuilder.create(frameWidth, frameHeight, anchorX, anchorY)
                                                       .setPacker(new AtlasPacker(MAXIMUM_EXTENT, MAXIMUM_EXTENT, 1, FRAME_PADDING))
                                                       .setTrimmed(true);
        int[] values = new int[frameWidth * frameHeight];

        for (int frameIndex = 0; frameIndex < columns * rows; frameIndex++) {
            int cellX = frameIndex % columns * frameWidth;
            int cellY = frameIndex / columns * frameHeight;
            Map<LayerRole, PixelStorage> frame = new IdentityHashMap<>();

            for (SheetLayer layer : layers) {
                PixelStorage storage = (PixelStorage) layer.getStorage();

                storage.copyValues(cellX, cellY, frameWidth, frameHeight, values, 0);
                frame.put(layer.getRole(), storage.getPixelFormat().isByteStored() ? PixelStorage.ofAlpha(frameWidth, frameHeight, toBytes(values))
                                                                                   : PixelStorage.ofRgba(frameWidth, frameHeight, values));
            }

            builder.addFrame(frame);
        }

        SpriteSheet sheet = builder.build();

        for (SheetLayer layer : sheet.getLayers()) {
            if (layer.getRole().getKind() == RoleKind.COLOR) {
                PixelStorage storage = extendEdgeColors(sheet.getLayout(), (PixelStorage) layer.getStorage());

                sheet = sheet.withLayer(SheetLayer.of(layer.getRole(), storage));
            }
        }

        return sheet;
    }

    /**
     * Copies the colours at the edges of every frame into the pixels around it with alpha {@code 0}, so that a linear sample at the edge blends
     * the alpha and keeps the colour.
     */
    private static @NotNull PixelStorage extendEdgeColors(@NotNull SpriteLayout layout, @NotNull PixelStorage storage) {
        int atlasWidth = storage.getWidth();
        int atlasHeight = storage.getHeight();
        int[] colors = new int[atlasWidth * atlasHeight];

        storage.copyValues(0, 0, atlasWidth, atlasHeight, colors, 0);

        for (int frameIndex = 0; frameIndex < layout.getFrameCount(); frameIndex++) {
            SpriteFrame frame = layout.getFrame(frameIndex);
            int width = frame.getWidth();
            int height = frame.getHeight();

            if (width == 0 || height == 0) {
                continue;
            }

            for (int row = -1; row <= height; row++) {
                int targetRow = (frame.getAtlasY() + row) * atlasWidth + frame.getAtlasX();
                int sourceRow = (frame.getAtlasY() + Math.clamp(row, 0, height - 1)) * atlasWidth + frame.getAtlasX();
                int step = row < 0 || row == height ? 1 : width + 1;

                for (int column = -1; column <= width; column += step) {
                    colors[targetRow + column] = colors[sourceRow + Math.clamp(column, 0, width - 1)] & RGB_MASK;
                }
            }
        }

        return PixelStorage.ofRgba(atlasWidth, atlasHeight, colors);
    }

    private static byte @NotNull [] toBytes(int @NotNull [] values) {
        byte[] bytes = new byte[values.length];

        for (int index = 0; index < values.length; index++) {
            bytes[index] = (byte) values[index];
        }

        return bytes;
    }

    /**
     * Reads one channel of every pixel of a picture, row-major. A greyscale picture of 8- or 16-bit samples without alpha gives its grey as
     * stored (the high byte of a 16-bit sample) for red, green and blue, and an opaque alpha; every other picture, a palette picture with its
     * transparency included, reads through its ARGB colours ({@link #readArgbPixels}).
     *
     * @param picture the picture
     * @param channel the channel, {@link Channel#RED}, {@link Channel#GREEN}, {@link Channel#BLUE} or {@link Channel#ALPHA}
     * @return the values, {@code width * height} of them
     * @throws IllegalArgumentException if the channel is a constant
     */
    static byte @NotNull [] readChannel(@NotNull BufferedImage picture, @NotNull Channel channel) {
        Raster raster = picture.getRaster();
        byte[] values = new byte[picture.getWidth() * picture.getHeight()];

        if (isStoredGrey(picture)) {
            if (channel == Channel.ALPHA) {
                Arrays.fill(values, OPAQUE_VALUE);

                return values;
            }

            int[] samples = raster.getSamples(0, 0, picture.getWidth(), picture.getHeight(), 0, (int[]) null);
            int shift = raster.getSampleModel().getSampleSize(0) - GREY_SAMPLE_SIZE;

            for (int index = 0; index < values.length; index++) {
                values[index] = (byte) (samples[index] >>> shift);
            }

            return values;
        }

        int[] pixels = readArgbPixels(picture);
        int shift = switch (channel) {
            case RED -> RED_SHIFT;
            case GREEN -> GREEN_SHIFT;
            case BLUE -> BLUE_SHIFT;
            case ALPHA -> ALPHA_SHIFT;
            case ZERO, ONE -> throw Exceptions.newIllegalArgumentException("A constant is no stored channel: {0}", channel);
        };

        for (int index = 0; index < values.length; index++) {
            values[index] = (byte) (pixels[index] >>> shift & CHANNEL_MASK);
        }

        return values;
    }

    /**
     * Checks whether a picture is greyscale with one band of 8- or 16-bit samples and no palette.
     *
     * @param picture the picture
     * @return {@code true} if its samples are its grey values, {@code false} otherwise
     */
    private static boolean isStoredGrey(@NotNull BufferedImage picture) {
        ColorModel colorModel = picture.getColorModel();
        Raster raster = picture.getRaster();
        int sampleSize = raster.getSampleModel().getSampleSize(0);

        return raster.getNumBands() == 1 && !(colorModel instanceof IndexColorModel) && colorModel.getColorSpace().getType() == ColorSpace.TYPE_GRAY &&
               (sampleSize == GREY_SAMPLE_SIZE || sampleSize == WIDE_GREY_SAMPLE_SIZE);
    }

    /**
     * Returns the pixels of a picture as non-premultiplied ARGB values, row-major: the picture drawn once into an ARGB picture of its size.
     *
     * @param picture the picture
     * @return the pixels, {@code width * height} values
     */
    static int @NotNull [] readArgbPixels(@NotNull BufferedImage picture) {
        BufferedImage argb = new BufferedImage(picture.getWidth(), picture.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = argb.createGraphics();

        try {
            graphics.setComposite(AlphaComposite.Src);
            graphics.drawImage(picture, 0, 0, null);
        } finally {
            graphics.dispose();
        }

        return ((DataBufferInt) argb.getRaster().getDataBuffer()).getData();
    }

    private static @NotNull BufferedImage readPicture(@NotNull ResourceFiles source, @NotNull String definitionPath,
                                                      @NotNull String picture, int width, int height) throws IOException {
        String path = PackSource.resolveSibling(definitionPath, picture);
        BufferedImage image = readImage(source, definitionPath, path);

        if (image.getWidth() != width || image.getHeight() != height) {
            throw Exceptions.newIOException("{0}: the picture {1} is {2}x{3}, the frame grid needs {4}x{5}.",
                                            definitionPath, path, image.getWidth(), image.getHeight(), width, height);
        }

        return image;
    }

    /**
     * Reads a PNG picture of a pack. Pictures of other formats are refused.
     *
     * @param source         the pack files
     * @param definitionPath the pack path of the file that names the picture, for diagnostics
     * @param path           the pack path of the picture
     * @return the picture
     * @throws IOException if the file cannot be read or is not a readable PNG
     */
    static @NotNull BufferedImage readImage(@NotNull ResourceFiles source, @NotNull String definitionPath, @NotNull String path) throws IOException {
        byte[] contents = source.read(path);
        boolean png = Arrays.equals(contents, 0, Math.min(contents.length, PNG_SIGNATURE.length), PNG_SIGNATURE, 0, PNG_SIGNATURE.length);
        BufferedImage image = png ? ImageIO.read(new ByteArrayInputStream(contents)) : null;

        if (image == null) {
            throw Exceptions.newIOException("{0}: the picture {1} is not a readable PNG.", definitionPath, path);
        }

        return image;
    }


    private PackSpriteSheetUtils() {
    }
}
