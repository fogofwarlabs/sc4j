package org.fogofwarlabs.sc4j.engine.resource.pack;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.resource.*;
import org.fogofwarlabs.sc4j.engine.resource.audio.EncodedSound;
import org.fogofwarlabs.sc4j.engine.resource.audio.SoundEncoding;
import org.fogofwarlabs.sc4j.engine.resource.audio.WaveCodec;
import org.fogofwarlabs.sc4j.engine.resource.graphics.*;
import org.fogofwarlabs.sc4j.engine.resource.text.FontFace;
import org.fogofwarlabs.sc4j.engine.resource.text.FontGlyph;
import org.fogofwarlabs.sc4j.engine.resource.text.StringTable;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.awt.image.BufferedImage;
import java.awt.image.IndexColorModel;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Tests the resources of the engine standard data pack: sprite sheet layers, palette pictures included, tilesets with their tile shape and
 * tile codes, fonts from glyph sheets, pictures with their mask, anchor and borders, the other engine types, zip packs, a resource type a mod
 * adds, the listed resources and the failures of broken packs.
 */
final class PackAssetsTest {
    private static final @NotNull String MANIFEST = """
                                                    {"format": 1, "spriteSheets": {"knight": "units/knight.json", "smoke": "fx/smoke.json"},
                                                     "sounds": {"click": "sound/click.wav"}, "palettes": {"gray": "palette.json"}, "stringTables": {"en": "text/en.json"},
                                                     "files": {"dialogs/menu": "dialogs/menu.json"}, "notes": {"first": "notes/first.txt"}}
                                                    """;
    private static final @NotNull String KNIGHT_DEFINITION = """
                                                             {"layers": [{"role": "color", "image": "knight.png"},
                                                                         {"role": "team_mask", "image": "knight_team.png"},
                                                                         {"role": "shadow", "image": "knight_shadow.png", "channel": "alpha"}],
                                                              "frameWidth": 2, "frameHeight": 2, "columns": 2, "rows": 1, "anchor": {"x": 1, "y": 1}, "kind": "unit"}
                                                             """;
    private static final @NotNull String SMOKE_DEFINITION = """
                                                            {"layers": [{"role": "color", "image": "smoke.png"}],
                                                             "frameWidth": 2, "frameHeight": 2, "columns": 2, "rows": 1, "anchor": {"x": 1, "y": 1}}
                                                            """;
    private static final @NotNull String SPARK_DEFINITION = """
                                                            {"layers": [{"role": "color", "image": "spark.png"}, {"role": "glow", "image": "spark.png"}],
                                                             "trimmed": true,
                                                             "frameWidth": 2, "frameHeight": 2, "columns": 2, "rows": 1, "anchor": {"x": 1, "y": 1}}
                                                            """;
    private static final @NotNull String CHANNEL_DEFINITION = """
                                                              {"layers": [{"role": "color", "image": "mixed.png"}, {"role": "team_mask", "image": "mixed.png"},
                                                                          {"role": "shadow", "image": "mixed.png"}, {"role": "glow", "image": "mixed.png"}],
                                                               "frameWidth": 2, "frameHeight": 2, "columns": 2, "rows": 1, "anchor": {"x": 1, "y": 1}}
                                                              """;

    private static final @NotNull ResourceType<String> NOTE = new ResourceType<>("note", String.class);

    private static final int FRAME_SIZE = 2;
    private static final int COLUMNS = 2;
    private static final int OPAQUE = 0xFF000000;
    private static final int MASK_VALUE = 200;
    private static final int SHADOW_ALPHA = 115;
    private static final int SPARK_RGB = 0xFF8000;
    private static final int MIXED_ARGB = 0x80C83214;
    private static final int MIXED_RED = 0xC8;

    private static final int SAMPLE_RATE = 8000;
    private static final short @NotNull [] SAMPLES = {0, 1000, -1000, Short.MAX_VALUE};

    private static final int TILE_SIZE = 4;
    private static final int TILE_COLUMNS = 2;
    private static final int TILE_ROWS = 2;

    private static final int GLYPH_CELL = 4;
    private static final int GLYPH_ALPHA = 0xC0;
    private static final int SPACE_ADVANCE = 3;

    private static void writePack(@NotNull Path folder) throws IOException {
        Files.createDirectories(folder.resolve("units"));
        Files.createDirectories(folder.resolve("fx"));
        Files.createDirectories(folder.resolve("sound"));
        Files.createDirectories(folder.resolve("text"));
        Files.createDirectories(folder.resolve("dialogs"));
        Files.createDirectories(folder.resolve("notes"));

        Files.writeString(folder.resolve(PackManifest.FILE_NAME), MANIFEST, StandardCharsets.UTF_8);
        Files.writeString(folder.resolve("units/knight.json"), KNIGHT_DEFINITION, StandardCharsets.UTF_8);
        Files.writeString(folder.resolve("fx/smoke.json"), SMOKE_DEFINITION, StandardCharsets.UTF_8);
        Files.writeString(folder.resolve("palette.json"), "[\"#102030\", \"#80FFFFFF\"]", StandardCharsets.UTF_8);
        Files.writeString(folder.resolve("text/en.json"), "[\"Start\", \"Quit\"]", StandardCharsets.UTF_8);
        Files.writeString(folder.resolve("dialogs/menu.json"), "{\"width\": 10}", StandardCharsets.UTF_8);
        Files.writeString(folder.resolve("notes/first.txt"), "a note\n", StandardCharsets.UTF_8);

        writePicture(folder.resolve("units/knight.png"), FRAME_SIZE * COLUMNS, 0);
        writePicture(folder.resolve("fx/smoke.png"), FRAME_SIZE * COLUMNS, 0);
        writePicture(folder.resolve("units/knight_shadow.png"), FRAME_SIZE * COLUMNS, SHADOW_ALPHA);
        writeMask(folder.resolve("units/knight_team.png"));
        writeSound(folder.resolve("sound/click.wav"));
    }

    private static void writeTilesetPack(@NotNull Path folder, @NotNull String shape, @NotNull String grassTiles) throws IOException {
        Files.createDirectories(folder.resolve("tiles"));
        Files.createDirectories(folder.resolve("fonts"));

        Files.writeString(folder.resolve(PackManifest.FILE_NAME), """
                                                                  {"format": 1, "tilesets": {"meadow": "tiles/meadow.json"}, "fonts": {"body": "fonts/body.json"}}
                                                                  """, StandardCharsets.UTF_8);
        Files.writeString(folder.resolve("tiles/meadow.json"), """
                                                               {"image": "meadow.png", "tileWidth": %d, "tileHeight": %d, "shape": "%s", "tiles": {".": %s, "#": [3]}}
                                                               """.formatted(TILE_SIZE, TILE_SIZE, shape, grassTiles), StandardCharsets.UTF_8);
        Files.writeString(folder.resolve("fonts/body.json"), """
                                                             {"image": "body.png", "cellWidth": %d, "cellHeight": %d, "characters": " A", "lineHeight": %d, "spaceAdvance": %d}
                                                             """.formatted(GLYPH_CELL, GLYPH_CELL, GLYPH_CELL + 1, SPACE_ADVANCE), StandardCharsets.UTF_8);

        BufferedImage tiles = new BufferedImage(TILE_SIZE * TILE_COLUMNS, TILE_SIZE * TILE_ROWS, BufferedImage.TYPE_INT_ARGB);

        for (int y = 0; y < tiles.getHeight(); y++) {
            for (int x = 0; x < tiles.getWidth(); x++) {
                tiles.setRGB(x, y, OPAQUE | y / TILE_SIZE * TILE_COLUMNS + x / TILE_SIZE);
            }
        }

        ImageIO.write(tiles, "png", folder.resolve("tiles/meadow.png").toFile());

        BufferedImage glyphs = new BufferedImage(GLYPH_CELL * 2, GLYPH_CELL, BufferedImage.TYPE_INT_ARGB);

        for (int y = 1; y <= 3; y++) {
            glyphs.setRGB(GLYPH_CELL + 1, y, GLYPH_ALPHA << Integer.SIZE - Byte.SIZE);
            glyphs.setRGB(GLYPH_CELL + 2, y, GLYPH_ALPHA << Integer.SIZE - Byte.SIZE);
        }

        ImageIO.write(glyphs, "png", folder.resolve("fonts/body.png").toFile());
    }

    private static void writePicture(@NotNull Path file, int width, int shadowAlpha) throws IOException {
        BufferedImage picture = new BufferedImage(width, FRAME_SIZE, BufferedImage.TYPE_INT_ARGB);

        for (int x = 0; x < width; x++) {
            for (int y = 0; y < FRAME_SIZE; y++) {
                picture.setRGB(x, y, shadowAlpha != 0 ? shadowAlpha << Integer.SIZE - Byte.SIZE : OPAQUE | x / FRAME_SIZE);
            }
        }

        ImageIO.write(picture, "png", file.toFile());
    }

    private static void writeMask(@NotNull Path file) throws IOException {
        BufferedImage mask = new BufferedImage(FRAME_SIZE * COLUMNS, FRAME_SIZE, BufferedImage.TYPE_BYTE_GRAY);

        for (int x = FRAME_SIZE; x < mask.getWidth(); x++) {
            for (int y = 0; y < FRAME_SIZE; y++) {
                mask.getRaster().setSample(x, y, 0, MASK_VALUE);
            }
        }

        ImageIO.write(mask, "png", file.toFile());
    }

    private static void writePaletteShadow(@NotNull Path file) throws IOException {
        byte[] black = new byte[2];
        IndexColorModel palette = new IndexColorModel(Byte.SIZE, 2, black, black, black, new byte[]{0, (byte) SHADOW_ALPHA});
        BufferedImage shadow = new BufferedImage(FRAME_SIZE * COLUMNS, FRAME_SIZE, BufferedImage.TYPE_BYTE_INDEXED, palette);

        for (int x = FRAME_SIZE; x < shadow.getWidth(); x++) {
            for (int y = 0; y < FRAME_SIZE; y++) {
                shadow.getRaster().setSample(x, y, 0, 1);
            }
        }

        ImageIO.write(shadow, "png", file.toFile());
    }

    /**
     * Writes a pack with a trimmed sheet of one opaque pixel per frame.
     */
    private static void writeSparkPack(@NotNull Path folder, int @NotNull ... frameColors) throws IOException {
        BufferedImage spark = new BufferedImage(FRAME_SIZE * COLUMNS, FRAME_SIZE, BufferedImage.TYPE_INT_ARGB);

        for (int frame = 0; frame < frameColors.length; frame++) {
            spark.setRGB(frame * FRAME_SIZE + 1, 1, OPAQUE | frameColors[frame]);
        }

        Files.writeString(folder.resolve(PackManifest.FILE_NAME), "{\"format\": 1, \"spriteSheets\": {\"spark\": \"spark.json\"}}",
                          StandardCharsets.UTF_8);
        Files.writeString(folder.resolve("spark.json"), SPARK_DEFINITION, StandardCharsets.UTF_8);
        ImageIO.write(spark, "png", folder.resolve("spark.png").toFile());
    }

    private static void writeSound(@NotNull Path file) throws IOException {
        byte[] bytes = new byte[SAMPLES.length * 2];

        for (int index = 0; index < SAMPLES.length; index++) {
            bytes[index * 2]     = (byte) SAMPLES[index];
            bytes[index * 2 + 1] = (byte) (SAMPLES[index] >> Byte.SIZE);
        }

        AudioFormat format = new AudioFormat(SAMPLE_RATE, Short.SIZE, 1, true, false);

        try (AudioInputStream input = new AudioInputStream(new ByteArrayInputStream(bytes), format, SAMPLES.length);
             OutputStream output = Files.newOutputStream(file)) {
            AudioSystem.write(input, AudioFileFormat.Type.WAVE, output);
        }
    }

    @Test
    void load_should_read_red_for_every_scalar_role_without_a_channel(@TempDir @NotNull Path folder) throws IOException {
        LayerRole glow = new LayerRole("glow", RoleKind.SCALAR);
        BufferedImage mixed = new BufferedImage(FRAME_SIZE * COLUMNS, FRAME_SIZE, BufferedImage.TYPE_INT_ARGB);

        mixed.setRGB(1, 1, MIXED_ARGB);

        Files.writeString(folder.resolve(PackManifest.FILE_NAME), "{\"format\": 1, \"spriteSheets\": {\"mixed\": \"mixed.json\"}}",
                          StandardCharsets.UTF_8);
        Files.writeString(folder.resolve("mixed.json"), CHANNEL_DEFINITION, StandardCharsets.UTF_8);
        ImageIO.write(mixed, "png", folder.resolve("mixed.png").toFile());

        try (PackAssets pack = PackAssets.open(LocalFolder.of(folder))) {
            pack.addLayerRole(glow);

            SpriteSheet sheet = pack.load(ResourceTypes.SPRITE_SHEET, ResourceKey.of("mixed"));

            for (LayerRole role : List.of(LayerRoles.TEAM_MASK, LayerRoles.SHADOW, glow)) {
                PixelStorage storage = (PixelStorage) sheet.getLayer(role).getStorage();

                Assertions.assertEquals(MIXED_RED, storage.getValue(1, 1), role.getName());
            }
        }
    }

    @Test
    void load_should_read_sprite_sheet_colour_mask_and_shadow_frames(@TempDir @NotNull Path folder) throws IOException {
        writePack(folder);

        try (PackAssets pack = PackAssets.open(LocalFolder.of(folder))) {
            SpriteSheet sheet = pack.load(ResourceTypes.SPRITE_SHEET, ResourceKey.of("knight"));
            PixelStorage color = (PixelStorage) sheet.getLayer(LayerRoles.COLOR).getStorage();
            PixelStorage teamMask = (PixelStorage) sheet.getLayer(LayerRoles.TEAM_MASK).getStorage();
            PixelStorage shadow = (PixelStorage) sheet.getLayer(LayerRoles.SHADOW).getStorage();
            SpriteFrame secondFrame = sheet.getLayout().getFrame(1);

            Assertions.assertEquals(COLUMNS, sheet.getLayout().getFrameCount());
            Assertions.assertEquals(1, sheet.getLayout().getAnchorX());
            Assertions.assertEquals(FRAME_SIZE, secondFrame.getAtlasX());
            Assertions.assertEquals(0, secondFrame.getAtlasY());
            Assertions.assertEquals(PixelFormat.ALPHA_8, teamMask.getPixelFormat());
            Assertions.assertEquals(OPAQUE | 1, color.getValue(secondFrame.getAtlasX(), 0));
            Assertions.assertEquals(MASK_VALUE, teamMask.getValue(secondFrame.getAtlasX(), 0));
            Assertions.assertEquals(0, teamMask.getValue(0, 0));
            Assertions.assertEquals(SHADOW_ALPHA, shadow.getValue(secondFrame.getAtlasX() + 1, 0));
            Assertions.assertFalse(pack.load(ResourceTypes.SPRITE_SHEET, ResourceKey.of("smoke")).hasLayer(LayerRoles.TEAM_MASK));
            Assertions.assertEquals(List.of(ResourceKey.of("knight"), ResourceKey.of("smoke")), pack.getKeys(ResourceTypes.SPRITE_SHEET));
            Assertions.assertEquals("fx/smoke.json", pack.findPath(ResourceTypes.SPRITE_SHEET, ResourceKey.of("smoke")));
        }
    }

    @Test
    void load_should_read_a_scalar_layer_of_a_palette_picture_through_its_transparency(@TempDir @NotNull Path folder) throws IOException {
        writePack(folder);
        writePaletteShadow(folder.resolve("units/knight_shadow.png"));

        try (PackAssets pack = PackAssets.open(LocalFolder.of(folder))) {
            SpriteSheet sheet = pack.load(ResourceTypes.SPRITE_SHEET, ResourceKey.of("knight"));
            PixelStorage shadow = (PixelStorage) sheet.getLayer(LayerRoles.SHADOW).getStorage();

            Assertions.assertEquals(0, shadow.getValue(0, 0));
            Assertions.assertEquals(SHADOW_ALPHA, shadow.getValue(FRAME_SIZE, 0));
        }
    }

    @Test
    void open_should_read_a_zip_pack_like_its_folder(@TempDir @NotNull Path folder) throws IOException {
        Path packFolder = folder.resolve("pack");
        Path archive = folder.resolve("pack.zip");

        writePack(packFolder);

        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(archive)); Stream<Path> files = Files.walk(packFolder)) {
            for (Path file : files.filter(Files::isRegularFile).sorted().toList()) {
                zip.putNextEntry(new ZipEntry(packFolder.relativize(file).toString().replace('\\', '/')));
                zip.write(Files.readAllBytes(file));
                zip.closeEntry();
            }
        }

        try (PackAssets folderPack = PackAssets.open(LocalFolder.of(packFolder)); PackAssets zipPack = PackAssets.open(LocalFile.of(archive))) {
            SpriteSheet expected = folderPack.load(ResourceTypes.SPRITE_SHEET, ResourceKey.of("knight"));
            SpriteSheet actual = zipPack.load(ResourceTypes.SPRITE_SHEET, ResourceKey.of("knight"));
            LayerStorage expectedColor = expected.getLayer(LayerRoles.COLOR).getStorage();
            LayerStorage actualColor = actual.getLayer(LayerRoles.COLOR).getStorage();
            int[] expectedPixels = new int[expectedColor.getWidth() * expectedColor.getHeight()];
            int[] actualPixels = new int[actualColor.getWidth() * actualColor.getHeight()];

            expectedColor.readArgb(0, 0, 0, expectedColor.getWidth(), expectedColor.getHeight(), expectedPixels, 0);
            actualColor.readArgb(0, 0, 0, actualColor.getWidth(), actualColor.getHeight(), actualPixels, 0);

            Assertions.assertArrayEquals(expectedPixels, actualPixels);
        }
    }

    @Test
    void load_should_read_palettes_string_tables_sounds_and_files(@TempDir @NotNull Path folder) throws IOException {
        writePack(folder);

        try (PackAssets pack = PackAssets.open(LocalFolder.of(folder))) {
            Palette palette = pack.load(ResourceTypes.PALETTE, ResourceKey.of("gray"));
            StringTable strings = pack.load(ResourceTypes.STRING_TABLE, ResourceKey.of("en"));
            EncodedSound sound = pack.load(ResourceTypes.SOUND, ResourceKey.of("click"));
            RawFile dialog = pack.load(ResourceTypes.FILE, ResourceKey.of("dialogs/menu"));

            Assertions.assertEquals(2, palette.getSize());
            Assertions.assertEquals(0xFF102030, palette.getColor(0));
            Assertions.assertEquals(0x80FFFFFF, palette.getColor(1));
            Assertions.assertEquals(List.of("Start", "Quit"), strings.getStrings());
            Assertions.assertSame(SoundEncoding.WAVE, sound.getEncoding());
            Assertions.assertEquals(SAMPLE_RATE, sound.getSampleRate());
            Assertions.assertEquals(SAMPLES.length, sound.getFrameCount());
            Assertions.assertEquals(SAMPLES[2], new WaveCodec().decode(sound).getSample(2));
            Assertions.assertEquals(sound, pack.load(ResourceTypes.SOUND, ResourceKey.of("click")), "two loads give equal sounds");
            Assertions.assertEquals("{\"width\": 10}", dialog.getText());
            Assertions.assertTrue(dialog.getLocation().endsWith("dialogs/menu.json"), dialog.getLocation());
        }
    }

    @Test
    void add_type_should_load_a_mod_format_through_the_provider(@TempDir @NotNull Path folder) throws IOException {
        writePack(folder);

        try (PackAssets pack = PackAssets.open(LocalFolder.of(folder))) {
            ResourceProvider provider = pack;

            pack.addType(NOTE, "notes", (files, path) -> new String(files.read(path), StandardCharsets.UTF_8).strip());

            Assertions.assertThrows(IllegalArgumentException.class, () -> pack.addType(NOTE, "notes", (files, path) -> path));
            Assertions.assertThrows(IllegalArgumentException.class, () -> pack.addType(ResourceTypes.SOUND, "voices", PackSoundUtils::read));
            Assertions.assertEquals("a note", provider.load(NOTE, ResourceKey.of("first")));
            Assertions.assertEquals(List.of(ResourceKey.of("first")), pack.getKeys(NOTE));
            Assertions.assertThrows(ResourceNotFoundException.class, () -> provider.load(NOTE, ResourceKey.of("second")));
        }
    }

    @Test
    void add_type_and_role_should_fail_after_the_first_read(@TempDir @NotNull Path folder) throws IOException {
        writePack(folder);

        try (PackAssets pack = PackAssets.open(LocalFolder.of(folder))) {
            Assertions.assertFalse(pack.contains(NOTE, ResourceKey.of("first")), "not offered");
            Assertions.assertThrows(IllegalStateException.class, () -> pack.addType(NOTE, "notes", (files, path) -> path));
            Assertions.assertThrows(IllegalStateException.class, () -> pack.addLayerRole(new LayerRole("glow", RoleKind.SCALAR)));
        }
    }

    @Test
    void load_should_read_tile_graphics_shape_and_tile_codes(@TempDir @NotNull Path folder) throws IOException {
        writeTilesetPack(folder, "diamond", "[0, 2]");

        try (PackAssets pack = PackAssets.open(LocalFolder.of(folder))) {
            TileGraphics tiles = pack.load(ResourceTypes.TILE_GRAPHICS, ResourceKey.of("meadow"));
            TilesetLegend legend = pack.load(ResourceTypes.TILESET_LEGEND, ResourceKey.of("meadow"));

            Assertions.assertEquals(TILE_SIZE, tiles.getTileWidth());
            Assertions.assertEquals(TILE_SIZE, tiles.getTileHeight());
            Assertions.assertEquals(TileShape.DIAMOND, tiles.getShape());
            Assertions.assertEquals(TILE_COLUMNS * TILE_ROWS, tiles.getTileCount());

            for (int tileIndex = 0; tileIndex < tiles.getTileCount(); tileIndex++) {
                Assertions.assertEquals(OPAQUE | tileIndex, tiles.getPixels().getValue(1, tiles.getTileY(tileIndex) + 1));
            }

            Assertions.assertEquals(".#", legend.getCodes());
            Assertions.assertEquals(2, legend.getTile('.', 1));
            Assertions.assertEquals(3, legend.getTile('#', 0));
        }
    }

    @Test
    void load_should_reject_unknown_tile_shapes_and_missing_tiles(@TempDir @NotNull Path folder) throws IOException {
        writeTilesetPack(folder.resolve("shape"), "hexagon", "[0]");
        writeTilesetPack(folder.resolve("tile"), "square", "[4]");

        try (PackAssets pack = PackAssets.open(LocalFolder.of(folder.resolve("shape")))) {
            Assertions.assertThrows(IOException.class, () -> pack.load(ResourceTypes.TILE_GRAPHICS, ResourceKey.of("meadow")));
        }

        try (PackAssets pack = PackAssets.open(LocalFolder.of(folder.resolve("tile")))) {
            Assertions.assertEquals(TileShape.SQUARE, pack.load(ResourceTypes.TILE_GRAPHICS, ResourceKey.of("meadow")).getShape());
            Assertions.assertThrows(IOException.class, () -> pack.load(ResourceTypes.TILESET_LEGEND, ResourceKey.of("meadow")));
        }
    }

    @Test
    void load_should_read_trimmed_font_glyphs_from_the_glyph_sheet(@TempDir @NotNull Path folder) throws IOException {
        writeTilesetPack(folder, "square", "[0]");

        try (PackAssets pack = PackAssets.open(LocalFolder.of(folder))) {
            FontFace font = pack.load(ResourceTypes.FONT, ResourceKey.of("body"));
            FontGlyph letter = font.findGlyph('A');
            FontGlyph space = font.findGlyph(' ');

            Assertions.assertNotNull(letter);
            Assertions.assertNotNull(space);
            Assertions.assertNull(font.findGlyph('B'));
            Assertions.assertEquals(GLYPH_CELL + 1, font.getLineHeight());
            Assertions.assertEquals(GLYPH_CELL * 2, font.getImageWidth());
            Assertions.assertEquals(2, letter.getWidth());
            Assertions.assertEquals(3, letter.getHeight());
            Assertions.assertEquals(1, letter.getOffsetY());
            Assertions.assertEquals(GLYPH_CELL + 1, letter.getImageX());
            Assertions.assertEquals(1, letter.getImageY());
            Assertions.assertEquals(3, letter.getAdvance());
            Assertions.assertEquals(0, space.getWidth());
            Assertions.assertEquals(SPACE_ADVANCE, space.getAdvance());
            Assertions.assertEquals(GLYPH_ALPHA, font.getPixels().getValue(letter.getImageX(), letter.getImageY()));
        }

        Files.writeString(folder.resolve("fonts/body.json"), "{\"image\": \"body.png\", \"cellWidth\": 4, \"cellHeight\": 4, \"characters\": \"AA\"}",
                          StandardCharsets.UTF_8);

        try (PackAssets pack = PackAssets.open(LocalFolder.of(folder))) {
            Assertions.assertThrows(IOException.class, () -> pack.load(ResourceTypes.FONT, ResourceKey.of("body")));
        }
    }

    @Test
    void load_should_report_unlisted_and_unsupported_resources_as_not_found(@TempDir @NotNull Path folder) throws IOException {
        writePack(folder);

        try (PackAssets pack = PackAssets.open(LocalFolder.of(folder))) {
            ResourceKey missing = ResourceKey.of("missing");
            List<ResourceType<?>> types = List.of(ResourceTypes.SPRITE_SHEET, ResourceTypes.PALETTE, ResourceTypes.TILE_GRAPHICS,
                                                  ResourceTypes.TILESET_LEGEND, ResourceTypes.PICTURE, ResourceTypes.SOUND,
                                                  ResourceTypes.STRING_TABLE, ResourceTypes.FONT, ResourceTypes.FILE);

            for (ResourceType<?> type : types) {
                ResourceNotFoundException exception = Assertions.assertThrows(ResourceNotFoundException.class, () -> pack.load(type, missing),
                                                                              type.getName());

                Assertions.assertSame(type, exception.getType());
                Assertions.assertEquals(missing, exception.getKey());
            }

            Assertions.assertThrows(ResourceNotFoundException.class, () -> pack.load(NOTE, ResourceKey.of("knight")), "the pack has no notes");
            Assertions.assertEquals(List.of(), pack.getKeys(NOTE));
        }
    }

    @Test
    void contains_should_tell_the_listed_resources_from_the_manifest(@TempDir @NotNull Path folder) throws IOException {
        writePack(folder);

        try (PackAssets pack = PackAssets.open(LocalFolder.of(folder))) {
            Assertions.assertTrue(pack.contains(ResourceTypes.FILE, ResourceKey.of("dialogs/menu")));
            Assertions.assertFalse(pack.contains(ResourceTypes.FILE, ResourceKey.of("missing")));
            Assertions.assertFalse(pack.contains(NOTE, ResourceKey.of("knight")), "the pack has no notes");
        }
    }

    @Test
    void load_should_read_plain_pictures_and_definitions_with_mask_anchor_and_borders(@TempDir @NotNull Path folder) throws IOException {
        Files.createDirectories(folder.resolve("hud"));

        Files.writeString(folder.resolve(PackManifest.FILE_NAME), """
                                                                  {"format": 1, "pictures": {"screens/menu": "menu.png", "hud/panel": "hud/panel.json", "hud/broken": "hud/broken.json",
                                                                                             "hud/text": "hud/panel.txt"}}
                                                                  """, StandardCharsets.UTF_8);
        Files.writeString(folder.resolve("hud/panel.json"), """
                                                            {"image": "panel.png", "teamMask": "panel_team.png", "anchor": {"x": 1, "y": 0}, "borders": {"left": 1, "right": 2}}
                                                            """, StandardCharsets.UTF_8);
        Files.writeString(folder.resolve("hud/broken.json"), """
                                                             {"image": "panel.png", "borders": {"left": 3, "right": 2}}
                                                             """, StandardCharsets.UTF_8);

        writePicture(folder.resolve("menu.png"), FRAME_SIZE * COLUMNS, 0);
        writePicture(folder.resolve("hud/panel.png"), FRAME_SIZE * COLUMNS, 0);
        writeMask(folder.resolve("hud/panel_team.png"));

        try (PackAssets pack = PackAssets.open(LocalFolder.of(folder))) {
            Picture menu = pack.load(ResourceTypes.PICTURE, ResourceKey.of("screens/menu"));
            Picture panel = pack.load(ResourceTypes.PICTURE, ResourceKey.of("hud/panel"));
            PixelStorage teamMask = panel.findTeamMask();

            Assertions.assertEquals(FRAME_SIZE * COLUMNS, menu.getWidth());
            Assertions.assertEquals(FRAME_SIZE, menu.getHeight());
            Assertions.assertNull(menu.findTeamMask());
            Assertions.assertEquals(0, menu.getBorderLeft() + menu.getBorderRight() + menu.getAnchorX());
            Assertions.assertEquals(OPAQUE | 1, menu.getColor().getValue(FRAME_SIZE, 0));
            Assertions.assertNotNull(teamMask);
            Assertions.assertEquals(0, teamMask.getValue(0, 0));
            Assertions.assertEquals(MASK_VALUE, teamMask.getValue(FRAME_SIZE, 0));
            Assertions.assertEquals(1, panel.getAnchorX());
            Assertions.assertEquals(1, panel.getBorderLeft());
            Assertions.assertEquals(0, panel.getBorderTop());
            Assertions.assertEquals(2, panel.getBorderRight());
            Assertions.assertThrows(IOException.class, () -> pack.load(ResourceTypes.PICTURE, ResourceKey.of("hud/broken")),
                                    "the borders are wider than the picture");
            Assertions.assertThrows(IOException.class, () -> pack.load(ResourceTypes.PICTURE, ResourceKey.of("hud/text")),
                                    "neither a picture nor a definition");
        }
    }

    @Test
    void load_should_read_a_jpeg_picture(@TempDir @NotNull Path folder) throws IOException {
        BufferedImage picture = new BufferedImage(FRAME_SIZE * COLUMNS, FRAME_SIZE, BufferedImage.TYPE_INT_RGB);

        Files.writeString(folder.resolve(PackManifest.FILE_NAME), """
                                                                  {"format": 1, "pictures": {"photo": "photo.jpg", "scan": "scan.jpeg"}}
                                                                  """, StandardCharsets.UTF_8);
        Assertions.assertTrue(ImageIO.write(picture, "jpg", folder.resolve("photo.jpg").toFile()));
        Files.copy(folder.resolve("photo.jpg"), folder.resolve("scan.jpeg"));

        try (PackAssets pack = PackAssets.open(LocalFolder.of(folder))) {
            Assertions.assertEquals(FRAME_SIZE * COLUMNS, pack.load(ResourceTypes.PICTURE, ResourceKey.of("photo")).getWidth());
            Assertions.assertEquals(FRAME_SIZE, pack.load(ResourceTypes.PICTURE, ResourceKey.of("scan")).getHeight());
        }
    }

    @Test
    void open_should_reject_a_missing_or_invalid_manifest(@TempDir @NotNull Path folder) throws IOException {
        Assertions.assertThrows(IOException.class, () -> PackAssets.open(LocalFolder.of(folder)));

        for (String manifest : List.of("{\"format\": 2}", "{\"namespace\": \"test\"}", "{\"format\": 1, \"sounds\": {\"a b\": \"bang.wav\"}}",
                                       "{\"format\": 1, \"spriteSheets\": {\"a\": \"../a.json\"}}", "{\"format\": 1, \"sounds\": 3}",
                                       "{\"format\": 1, \"content\": \"/content.json\"}")) {
            Files.writeString(folder.resolve(PackManifest.FILE_NAME), manifest, StandardCharsets.UTF_8);

            Assertions.assertThrows(IOException.class, () -> PackAssets.open(LocalFolder.of(folder)), manifest);
        }

        Files.writeString(folder.resolve(PackManifest.FILE_NAME), "{\"format\": 1, \"namespace\": \"test\", \"content\": \"content.json\"}",
                          StandardCharsets.UTF_8);

        try (PackAssets pack = PackAssets.open(LocalFolder.of(folder))) {
            Assertions.assertEquals("test", pack.getManifest().findNamespace());
            Assertions.assertEquals("content.json", pack.getManifest().findContent());
        }
    }

    @Test
    void load_should_reject_sprite_sheet_and_tileset_pictures_of_an_unknown_format(@TempDir @NotNull Path folder) throws IOException {
        Path tilesetFolder = folder.resolve("tileset");
        BufferedImage picture = new BufferedImage(TILE_SIZE * TILE_COLUMNS, TILE_SIZE * TILE_ROWS, BufferedImage.TYPE_3BYTE_BGR);

        writePack(folder);
        writeTilesetPack(tilesetFolder, "square", "[0, 1]");

        Assertions.assertTrue(ImageIO.write(picture, "bmp", folder.resolve("fx/smoke.png").toFile()));
        Assertions.assertTrue(ImageIO.write(picture, "bmp", tilesetFolder.resolve("tiles/meadow.png").toFile()));

        try (PackAssets pack = PackAssets.open(LocalFolder.of(folder)); PackAssets tilesets = PackAssets.open(LocalFolder.of(tilesetFolder))) {
            Assertions.assertThrows(IOException.class, () -> pack.load(ResourceTypes.SPRITE_SHEET, ResourceKey.of("smoke")));
            Assertions.assertThrows(IOException.class, () -> tilesets.load(ResourceTypes.TILE_GRAPHICS, ResourceKey.of("meadow")));
            Assertions.assertNotNull(pack.load(ResourceTypes.SPRITE_SHEET, ResourceKey.of("knight")));
        }
    }

    @Test
    void load_should_reject_a_sprite_sheet_picture_of_another_size(@TempDir @NotNull Path folder) throws IOException {
        writePack(folder);
        writePicture(folder.resolve("fx/smoke.png"), 1, 0);

        try (PackAssets pack = PackAssets.open(LocalFolder.of(folder))) {
            Assertions.assertThrows(IOException.class, () -> pack.load(ResourceTypes.SPRITE_SHEET, ResourceKey.of("smoke")));
        }
    }

    @Test
    void load_should_read_layers_of_roles_the_mod_adds_and_reject_unknown_or_repeated_roles(@TempDir @NotNull Path folder) throws IOException {
        LayerRole glow = new LayerRole("glow", RoleKind.SCALAR);

        writeSparkPack(folder, SPARK_RGB, SPARK_RGB);

        try (PackAssets pack = PackAssets.open(LocalFolder.of(folder))) {
            Assertions.assertThrows(IOException.class, () -> pack.load(ResourceTypes.SPRITE_SHEET, ResourceKey.of("spark")), "unknown role glow");
        }

        try (PackAssets pack = PackAssets.open(LocalFolder.of(folder))) {
            pack.addLayerRole(glow);
            pack.addLayerRole(glow);

            Assertions.assertThrows(IllegalArgumentException.class, () -> pack.addLayerRole(new LayerRole("glow", RoleKind.COLOR)));
            Assertions.assertTrue(pack.load(ResourceTypes.SPRITE_SHEET, ResourceKey.of("spark")).hasLayer(glow));
        }

        for (String layers : List.of("[{\"role\": \"color\", \"image\": \"spark.png\"}, {\"role\": \"color\", \"image\": \"spark.png\"}]",
                                     "[{\"role\": \"color\", \"image\": \"spark.png\", \"channel\": \"red\"}]",
                                     "[{\"role\": \"shadow\", \"image\": \"spark.png\", \"channel\": \"pink\"}]", "[]")) {
            Files.writeString(folder.resolve("spark.json"), """
                                                            {"layers": %s, "frameWidth": 2, "frameHeight": 2, "columns": 2, "rows": 1, "anchor": {"x": 1, "y": 1}}
                                                            """.formatted(layers), StandardCharsets.UTF_8);

            try (PackAssets pack = PackAssets.open(LocalFolder.of(folder))) {
                Assertions.assertThrows(IOException.class, () -> pack.load(ResourceTypes.SPRITE_SHEET, ResourceKey.of("spark")), layers);
            }
        }
    }

    @Test
    void load_should_cut_trimmed_frames_to_their_visible_box_and_store_equal_frames_once(@TempDir @NotNull Path folder) throws IOException {
        writeSparkPack(folder, SPARK_RGB, SPARK_RGB);

        try (PackAssets pack = PackAssets.open(LocalFolder.of(folder))) {
            pack.addLayerRole(new LayerRole("glow", RoleKind.SCALAR));

            SpriteSheet sheet = pack.load(ResourceTypes.SPRITE_SHEET, ResourceKey.of("spark"));
            SpriteLayout layout = sheet.getLayout();
            SpriteFrame first = layout.getFrame(0);
            SpriteFrame second = layout.getFrame(1);
            PixelStorage color = (PixelStorage) sheet.getLayer(LayerRoles.COLOR).getStorage();

            Assertions.assertEquals(FRAME_SIZE, layout.getBoxWidth());
            Assertions.assertEquals(1, first.getX());
            Assertions.assertEquals(1, first.getY());
            Assertions.assertEquals(1, first.getWidth());
            Assertions.assertEquals(1, first.getHeight());
            Assertions.assertTrue(first.hasSamePixels(second), "equal frames share their atlas rectangle");
            Assertions.assertEquals(OPAQUE | SPARK_RGB, color.getValue(first.getAtlasX(), first.getAtlasY()));
        }
    }

    @Test
    void load_should_surround_trimmed_frames_with_their_own_edge_colours(@TempDir @NotNull Path folder) throws IOException {
        LayerRole glow = new LayerRole("glow", RoleKind.SCALAR);
        int[] frameColors = {SPARK_RGB, MIXED_ARGB & ~OPAQUE};

        writeSparkPack(folder, frameColors);

        try (PackAssets pack = PackAssets.open(LocalFolder.of(folder))) {
            pack.addLayerRole(glow);

            SpriteSheet sheet = pack.load(ResourceTypes.SPRITE_SHEET, ResourceKey.of("spark"));
            PixelStorage color = (PixelStorage) sheet.getLayer(LayerRoles.COLOR).getStorage();
            PixelStorage glowValues = (PixelStorage) sheet.getLayer(glow).getStorage();

            for (int index = 0; index < frameColors.length; index++) {
                SpriteFrame frame = sheet.getLayout().getFrame(index);

                for (int y = -1; y <= 1; y++) {
                    for (int x = -1; x <= 1; x++) {
                        boolean inside = x == 0 && y == 0;
                        int atlasX = frame.getAtlasX() + x;
                        int atlasY = frame.getAtlasY() + y;

                        Assertions.assertEquals(inside ? OPAQUE | frameColors[index] : frameColors[index], color.getValue(atlasX, atlasY));
                        Assertions.assertEquals(inside ? frameColors[index] >>> Short.SIZE : 0, glowValues.getValue(atlasX, atlasY));
                    }
                }
            }
        }
    }
}
