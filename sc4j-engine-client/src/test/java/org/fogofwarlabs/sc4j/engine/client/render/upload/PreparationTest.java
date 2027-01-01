package org.fogofwarlabs.sc4j.engine.client.render.upload;

import org.fogofwarlabs.sc4j.base.work.DirectWorkService;
import org.fogofwarlabs.sc4j.engine.client.render.TextureArray;
import org.fogofwarlabs.sc4j.engine.client.render.TextureSampling;
import org.fogofwarlabs.sc4j.engine.resource.graphics.*;
import org.fogofwarlabs.sc4j.engine.resource.texel.ByteContent;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.fogofwarlabs.sc4j.engine.resource.text.FontFace;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.util.List;
import java.util.Objects;

/**
 * Tests that the engine's standard preparations upload sprite sheets, tilesets, font atlases and pictures with the texels of their resources.
 */
final class PreparationTest {
    private static final int MAXIMUM_ARRAY_LAYERS = 2048;
    private static final int SPLIT_ARRAY_LAYERS = 2;

    private static final int GRAY = 0xFF808080;
    private static final int ORANGE = 0x80FF8000;
    private static final int TEAM_COLOR = 0x2040E0FF;
    private static final byte FULL_MASK = (byte) 255;
    private static final byte NO_MASK = 0;

    private static final int TILE_SIZE = 2;
    private static final int TILE_COUNT = 5;
    private static final int RGBA_BYTES = 4;

    private static final int ALPHA_SHIFT = 24;
    private static final int RED_SHIFT = 16;
    private static final int GREEN_SHIFT = 8;

    private static @NotNull Picture createPicture(boolean masked) {
        int[] colors = {GRAY, ORANGE};
        PixelStorage mask = masked ? PixelStorage.ofAlpha(colors.length, 1, new byte[]{FULL_MASK, NO_MASK}) : null;

        return new Picture(PixelStorage.ofRgba(colors.length, 1, colors), mask, 0, 0, 0, 0, 0, 0);
    }

    private static byte @NotNull [] readBytes(@NotNull ByteContent content) {
        MemorySegment segment = Objects.requireNonNull(content.findSegment(), "resident test data");

        return segment.toArray(ValueLayout.JAVA_BYTE);
    }

    private static <T extends GpuResource> @NotNull T upload(@NotNull RecordingGraphicsDevice device,
                                                             @NotNull GpuPreparation<T> preparation) throws IOException {
        try (DirectWorkService work = new DirectWorkService();
             UploadService uploads = UploadService.open(device, work.getRoot(), UploadSettings.createDefault())) {
            PendingUpload<T> upload = uploads.submit(preparation, UploadPriority.NEEDED);

            uploads.commitNow(upload, () -> {
            });

            return upload.await();
        }
    }

    @Test
    void sheet_preparation_should_upload_the_asked_roles_the_sheet_has() throws IOException {
        RecordingGraphicsDevice device = new RecordingGraphicsDevice(false, MAXIMUM_ARRAY_LAYERS);
        Picture picture = createPicture(true);
        SpriteSheet sheet = picture.getSheet();
        SheetPreparation preparation = new SheetPreparation(sheet, RoleSet.of(LayerRoles.COLOR, LayerRoles.TEAM_MASK, LayerRoles.SHADOW),
                                                            SheetTextureOptions.of(TextureSampling.NEAREST));
        long colorBytes = picture.getColor().getLevel(0).getByteSize();
        long maskBytes = Objects.requireNonNull(picture.findTeamMask()).getLevel(0).getByteSize();

        Assertions.assertEquals(colorBytes + maskBytes, preparation.getEstimatedBytes());

        try (SheetTextures textures = upload(device, preparation)) {
            Assertions.assertEquals(RoleSet.of(LayerRoles.COLOR, LayerRoles.TEAM_MASK), textures.getRoles());
            Assertions.assertNull(textures.findTexture(LayerRoles.SHADOW));
            Assertions.assertSame(sheet.getLayout(), textures.getLayout());
            Assertions.assertEquals(colorBytes + maskBytes, textures.getDeviceBytes());
            Assertions.assertEquals(2, device.getTextures().size());

            RecordingGraphicsDevice.RecordingTexture color = (RecordingGraphicsDevice.RecordingTexture) textures.getTexture(LayerRoles.COLOR);

            Assertions.assertArrayEquals(readBytes(picture.getColor().getLevel(0)), color.findLevel(0));
        }

        Assertions.assertTrue(device.getTextures().getFirst().isClosed());
    }

    @Test
    void tile_array_preparation_should_split_the_tiles_over_arrays_of_the_device_layers() throws IOException {
        RecordingGraphicsDevice device = new RecordingGraphicsDevice(false, SPLIT_ARRAY_LAYERS);
        byte[] indices = new byte[TILE_SIZE * TILE_SIZE * TILE_COUNT];

        for (int index = 0; index < indices.length; index++) {
            indices[index] = (byte) index;
        }

        PixelStorage strip = PixelStorage.ofIndexed(TILE_SIZE, TILE_SIZE * TILE_COUNT, indices);
        TileGraphics graphics = new TileGraphics(TILE_SIZE, TILE_SIZE, TileShape.SQUARE, strip);
        int tileBytes = TILE_SIZE * TILE_SIZE;

        try (TileTextures tiles = upload(device, new TileArrayPreparation(graphics, TextureSampling.NEAREST))) {
            Assertions.assertEquals(TILE_COUNT, tiles.getTileCount());
            Assertions.assertEquals(SPLIT_ARRAY_LAYERS, tiles.getLayersPerArray());
            Assertions.assertEquals(3, tiles.getArrays().size());
            Assertions.assertEquals(1, tiles.getArrays().getLast().getLayerCount());
            Assertions.assertEquals(TexelFormat.R8, tiles.getArrays().getFirst().getFormat());
            Assertions.assertEquals((long) indices.length, tiles.getDeviceBytes());

            TextureArray last = tiles.getTileArray(TILE_COUNT - 1);
            RecordingGraphicsDevice.RecordingArray middle = (RecordingGraphicsDevice.RecordingArray) tiles.getTileArray(3);
            byte[] expected = new byte[tileBytes];

            System.arraycopy(indices, 3 * tileBytes, expected, 0, tileBytes);

            Assertions.assertSame(tiles.getArrays().getLast(), last);
            Assertions.assertEquals(0, tiles.getTileLayer(TILE_COUNT - 1));
            Assertions.assertEquals(1, tiles.getTileLayer(3));
            Assertions.assertArrayEquals(expected, middle.findLayer(1));
            Assertions.assertThrows(IndexOutOfBoundsException.class, () -> tiles.getTileArray(TILE_COUNT));
        }

        Assertions.assertTrue(device.getArrays().getFirst().isClosed());
    }

    @Test
    void tile_array_preparation_should_fail_on_a_device_without_array_layers() {
        RecordingGraphicsDevice device = new RecordingGraphicsDevice(false, 0);
        PixelStorage strip = PixelStorage.ofIndexed(TILE_SIZE, TILE_SIZE * TILE_COUNT, new byte[TILE_SIZE * TILE_SIZE * TILE_COUNT]);
        TileGraphics graphics = new TileGraphics(TILE_SIZE, TILE_SIZE, TileShape.SQUARE, strip);

        Assertions.assertThrows(IOException.class, () -> upload(device, new TileArrayPreparation(graphics, TextureSampling.NEAREST)));
        Assertions.assertTrue(device.getArrays().isEmpty());
    }

    @Test
    void font_atlas_preparation_should_upload_coverage_and_cover_shades_other_than_zero_fully() throws IOException {
        RecordingGraphicsDevice device = new RecordingGraphicsDevice(false, MAXIMUM_ARRAY_LAYERS);
        byte[] pixels = {0, 1, 2, -1};
        byte[] covered = {0, -1, -1, -1};
        FontFace coverage = new FontFace(1, PixelStorage.ofAlpha(2, 2, pixels), List.of());
        FontFace shades = new FontFace(1, PixelStorage.ofIndexed(2, 2, pixels), List.of());

        try (UploadedTexture atlas = upload(device, new FontAtlasPreparation(coverage, TextureSampling.NEAREST));
             UploadedTexture shaded = FontAtlasPreparation.upload(device, shades, TextureSampling.NEAREST)) {
            Assertions.assertEquals(TexelFormat.R8, atlas.getTexture().getFormat());
            Assertions.assertEquals(FontAtlasPreparation.COVERAGE_SWIZZLE, atlas.getTexture().getLayout().getSpec().getSwizzle());
            Assertions.assertEquals(FontAtlasPreparation.COVERAGE_SWIZZLE, shaded.getTexture().getLayout().getSpec().getSwizzle());
            Assertions.assertArrayEquals(pixels, ((RecordingGraphicsDevice.RecordingTexture) atlas.getTexture()).findLevel(0));
            Assertions.assertArrayEquals(covered, ((RecordingGraphicsDevice.RecordingTexture) shaded.getTexture()).findLevel(0));
            Assertions.assertArrayEquals(new byte[]{0, 1, 2, -1}, readBytes(shades.getPixels().getLevel(0)), "the glyph image stays as it is");
            Assertions.assertEquals(pixels.length, atlas.getDeviceBytes());
        }
    }

    @Test
    void picture_preparation_should_upload_the_colours_or_compose_them_in_the_team_colour() throws IOException {
        RecordingGraphicsDevice device = new RecordingGraphicsDevice(false, MAXIMUM_ARRAY_LAYERS);
        Picture plain = createPicture(false);
        Picture masked = createPicture(true);
        int[] composed = new int[2];

        TeamColorComposer.composeArgb(masked.getSheet(), 0, TEAM_COLOR, composed, 0);

        byte[] expected = new byte[composed.length * RGBA_BYTES];

        for (int index = 0; index < composed.length; index++) {
            expected[index * RGBA_BYTES]     = (byte) (composed[index] >>> RED_SHIFT);
            expected[index * RGBA_BYTES + 1] = (byte) (composed[index] >>> GREEN_SHIFT);
            expected[index * RGBA_BYTES + 2] = (byte) composed[index];
            expected[index * RGBA_BYTES + 3] = (byte) (composed[index] >>> ALPHA_SHIFT);
        }

        try (UploadedTexture plainTexture = upload(device, new PicturePreparation(plain, TEAM_COLOR, TextureSampling.PICTURE));
             UploadedTexture maskedTexture = upload(device, new PicturePreparation(masked, TEAM_COLOR, TextureSampling.PICTURE))) {
            RecordingGraphicsDevice.RecordingTexture plainLevels = (RecordingGraphicsDevice.RecordingTexture) plainTexture.getTexture();
            RecordingGraphicsDevice.RecordingTexture maskedLevels = (RecordingGraphicsDevice.RecordingTexture) maskedTexture.getTexture();

            Assertions.assertEquals(TexelFormat.RGBA8, plainLevels.getFormat());
            Assertions.assertArrayEquals(readBytes(plain.getColor().getLevel(0)), plainLevels.findLevel(0));
            Assertions.assertArrayEquals(expected, maskedLevels.findLevel(0));
        }
    }
}
