package org.fogofwarlabs.sc4j.engine.resource.test;

import org.jetbrains.annotations.NotNull;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Writes a small TrueType font for tests: a missing glyph, a space and two rectangles {@code A} and {@code B}, with a legacy {@code kern}
 * pair between them.
 * <p>
 * The font has {@value #UNITS_PER_EM} units per em. Every glyph but the space is one rectangle of the bounds the constants give, in font units
 * with y up; the missing glyph ({@code .notdef}) draws for every other character.
 */
public final class TestFontUtils {
    /**
     * The font's units per em, {@code hhea} ascender, descender and line gap, and {@code OS/2} Windows ascent and descent.
     */
    public static final int UNITS_PER_EM = 1000;
    public static final int ASCENDER = 800;
    public static final int DESCENDER = -200;
    public static final int LINE_GAP = 100;
    public static final int WINDOWS_ASCENT = 900;
    public static final int WINDOWS_DESCENT = 300;

    /**
     * The characters with glyphs of their own, and one without.
     */
    public static final int SPACE = ' ';
    public static final int LETTER_A = 'A';
    public static final int LETTER_B = 'B';
    public static final int MISSING = 'C';

    /**
     * The advance of the space.
     */
    public static final int SPACE_ADVANCE = 250;

    /**
     * The advance and bounds (left, bottom, right, top) of the rectangle {@code A}.
     */
    public static final int A_ADVANCE = 500;
    public static final int A_LEFT = 50;
    public static final int A_BOTTOM = 0;
    public static final int A_RIGHT = 450;
    public static final int A_TOP = 700;

    /**
     * The advance and bounds (left, bottom, right, top) of the rectangle {@code B}, which reaches below the baseline.
     */
    public static final int B_ADVANCE = 600;
    public static final int B_LEFT = 100;
    public static final int B_BOTTOM = -100;
    public static final int B_RIGHT = 500;
    public static final int B_TOP = 600;

    /**
     * The advance and bounds (left, bottom, right, top) of the missing glyph.
     */
    public static final int MISSING_ADVANCE = 400;
    public static final int MISSING_LEFT = 50;
    public static final int MISSING_BOTTOM = 0;
    public static final int MISSING_RIGHT = 350;
    public static final int MISSING_TOP = 600;

    /**
     * The {@code kern} value of {@code A} followed by {@code B}.
     */
    public static final int A_B_KERNING = -80;

    private static final @NotNull String FAMILY_NAME = "SC4J Test";

    private static final int SFNT_VERSION = 0x00010000;
    private static final int TABLE_DIRECTORY_SIZE = 12;
    private static final int TABLE_RECORD_SIZE = 16;
    private static final int HEAD_MAGIC = 0x5F0F3CF5;
    private static final int POST_VERSION = 0x00030000;
    private static final int WINDOWS_PLATFORM = 3;
    private static final int UNICODE_BMP_ENCODING = 1;
    private static final int ENGLISH_LANGUAGE = 0x409;
    private static final int ON_CURVE = 1;
    private static final int HORIZONTAL_KERNING = 1;
    private static final int REGULAR_WEIGHT = 400;
    private static final int MEDIUM_WIDTH = 5;
    private static final int REGULAR_SELECTION = 0x40;
    private static final int LONG_OFFSETS = 1;
    private static final int TWO_ZONES = 2;
    private static final int LEFT_TO_RIGHT_HINT = 2;
    private static final int RECTANGLE_POINTS = 4;
    private static final int WORD_ALIGNMENT = 4;

    /**
     * The byte sizes of the written tables and their parts.
     */
    private static final int GLYPH_HEADER_SIZE = 10;
    private static final int CMAP_HEADER_SIZE = 12;
    private static final int CMAP_SEGMENT_FORMAT = 4;
    private static final int CMAP_SEGMENT_HEADER_SIZE = 16;
    private static final int CMAP_SEGMENT_SIZE = 8;
    private static final int HEAD_SIZE = 54;
    private static final int HHEA_SIZE = 36;
    private static final int HMTX_METRIC_SIZE = 4;
    private static final int MAXP_SIZE = 32;
    private static final int KERN_HEADER_SIZE = 4;
    private static final int KERN_SUBTABLE_HEADER_SIZE = 14;
    private static final int KERN_PAIR_SIZE = 6;
    private static final int NAME_HEADER_SIZE = 6;
    private static final int NAME_RECORD_SIZE = 12;
    private static final int OS2_SIZE = 78;
    private static final int OS2_SELECTION_OFFSET = 62;
    private static final int POST_SIZE = 32;
    private static final int LOWEST_READABLE_PIXELS = 8;

    /**
     * The glyphs in index order: missing glyph, space, {@code A}, {@code B}.
     */
    private static final int GLYPH_COUNT = 4;
    private static final int SPACE_GLYPH = 1;
    private static final int A_GLYPH = 2;
    private static final int B_GLYPH = 3;

    /**
     * Writes the font file.
     *
     * @return the complete TrueType file
     */
    public static byte @NotNull [] createFont() {
        Map<String, byte[]> tables = new LinkedHashMap<>();
        int[] glyphOffsets = new int[GLYPH_COUNT + 1];
        byte[] glyphs = createGlyphs(glyphOffsets);

        tables.put("OS/2", createOs2());
        tables.put("cmap", createCmap());
        tables.put("glyf", glyphs);
        tables.put("head", createHead());
        tables.put("hhea", createHhea());
        tables.put("hmtx", createHmtx());
        tables.put("kern", createKern());
        tables.put("loca", createLoca(glyphOffsets));
        tables.put("maxp", createMaxp());
        tables.put("name", createName());
        tables.put("post", createPost());

        return writeFont(tables);
    }

    private static byte @NotNull [] writeFont(@NotNull Map<@NotNull String, byte @NotNull []> tables) {
        int searchRange = Integer.highestOneBit(tables.size()) * TABLE_RECORD_SIZE;
        int offset = TABLE_DIRECTORY_SIZE + tables.size() * TABLE_RECORD_SIZE;
        ByteBuffer directory = ByteBuffer.allocate(offset);
        ByteArrayOutputStream data = new ByteArrayOutputStream();

        directory.putInt(SFNT_VERSION);
        directory.putShort((short) tables.size());
        directory.putShort((short) searchRange);
        directory.putShort((short) Integer.numberOfTrailingZeros(Integer.highestOneBit(tables.size())));
        directory.putShort((short) (tables.size() * TABLE_RECORD_SIZE - searchRange));

        for (Map.Entry<String, byte[]> table : tables.entrySet()) {
            byte[] contents = pad(table.getValue());

            directory.put(table.getKey().getBytes(StandardCharsets.US_ASCII));
            directory.putInt(calculateChecksum(contents));
            directory.putInt(offset);
            directory.putInt(table.getValue().length);
            data.writeBytes(contents);

            offset += contents.length;
        }

        ByteArrayOutputStream font = new ByteArrayOutputStream();

        font.writeBytes(directory.array());
        font.writeBytes(data.toByteArray());

        return font.toByteArray();
    }

    private static byte @NotNull [] pad(byte @NotNull [] contents) {
        byte[] padded = new byte[(contents.length + WORD_ALIGNMENT - 1) / WORD_ALIGNMENT * WORD_ALIGNMENT];

        System.arraycopy(contents, 0, padded, 0, contents.length);

        return padded;
    }

    private static int calculateChecksum(byte @NotNull [] padded) {
        ByteBuffer words = ByteBuffer.wrap(padded);
        int sum = 0;

        while (words.hasRemaining()) {
            sum += words.getInt();
        }

        return sum;
    }

    private static byte @NotNull [] createGlyphs(int @NotNull [] offsets) {
        ByteArrayOutputStream glyphs = new ByteArrayOutputStream();

        offsets[0] = glyphs.size();
        glyphs.writeBytes(createRectangle(MISSING_LEFT, MISSING_BOTTOM, MISSING_RIGHT, MISSING_TOP));
        offsets[SPACE_GLYPH] = glyphs.size();
        offsets[A_GLYPH]     = glyphs.size();
        glyphs.writeBytes(createRectangle(A_LEFT, A_BOTTOM, A_RIGHT, A_TOP));
        offsets[B_GLYPH] = glyphs.size();
        glyphs.writeBytes(createRectangle(B_LEFT, B_BOTTOM, B_RIGHT, B_TOP));
        offsets[GLYPH_COUNT] = glyphs.size();

        return glyphs.toByteArray();
    }

    /**
     * Writes a simple glyph of one clockwise rectangle contour of four on-curve points, padded to whole words.
     */
    private static byte @NotNull [] createRectangle(int left, int bottom, int right, int top) {
        int size = GLYPH_HEADER_SIZE + Short.BYTES * 2 + RECTANGLE_POINTS + RECTANGLE_POINTS * Short.BYTES * 2;
        ByteBuffer glyph = ByteBuffer.allocate(pad(new byte[size]).length);

        glyph.putShort((short) 1);
        glyph.putShort((short) left);
        glyph.putShort((short) bottom);
        glyph.putShort((short) right);
        glyph.putShort((short) top);
        glyph.putShort((short) (RECTANGLE_POINTS - 1));
        glyph.putShort((short) 0);

        for (int point = 0; point < RECTANGLE_POINTS; point++) {
            glyph.put((byte) ON_CURVE);
        }

        // The x deltas then the y deltas of (left, bottom), (left, top), (right, top), (right, bottom).
        glyph.putShort((short) left);
        glyph.putShort((short) 0);
        glyph.putShort((short) (right - left));
        glyph.putShort((short) 0);
        glyph.putShort((short) bottom);
        glyph.putShort((short) (top - bottom));
        glyph.putShort((short) 0);
        glyph.putShort((short) (bottom - top));

        return glyph.array();
    }

    private static byte @NotNull [] createLoca(int @NotNull [] offsets) {
        ByteBuffer loca = ByteBuffer.allocate(offsets.length * Integer.BYTES);

        for (int offset : offsets) {
            loca.putInt(offset);
        }

        return loca.array();
    }

    private static byte @NotNull [] createCmap() {
        int[] starts = {SPACE, LETTER_A, 0xFFFF};
        int[] ends = {SPACE, LETTER_B, 0xFFFF};
        int[] deltas = {SPACE_GLYPH - SPACE, A_GLYPH - LETTER_A, 1};
        int segmentCount = starts.length;
        int subtableLength = CMAP_SEGMENT_HEADER_SIZE + segmentCount * CMAP_SEGMENT_SIZE;
        ByteBuffer cmap = ByteBuffer.allocate(CMAP_HEADER_SIZE + subtableLength);

        cmap.putShort((short) 0);
        cmap.putShort((short) 1);
        cmap.putShort((short) WINDOWS_PLATFORM);
        cmap.putShort((short) UNICODE_BMP_ENCODING);
        cmap.putInt(CMAP_HEADER_SIZE);

        cmap.putShort((short) CMAP_SEGMENT_FORMAT);
        cmap.putShort((short) subtableLength);
        cmap.putShort((short) 0);
        cmap.putShort((short) (segmentCount * 2));
        cmap.putShort((short) (Integer.highestOneBit(segmentCount) * 2));
        cmap.putShort((short) Integer.numberOfTrailingZeros(Integer.highestOneBit(segmentCount)));
        cmap.putShort((short) (segmentCount * 2 - Integer.highestOneBit(segmentCount) * 2));

        for (int end : ends) {
            cmap.putShort((short) end);
        }

        cmap.putShort((short) 0);

        for (int start : starts) {
            cmap.putShort((short) start);
        }

        for (int delta : deltas) {
            cmap.putShort((short) delta);
        }

        for (int segment = 0; segment < segmentCount; segment++) {
            cmap.putShort((short) 0);
        }

        return cmap.array();
    }

    private static byte @NotNull [] createHead() {
        ByteBuffer head = ByteBuffer.allocate(HEAD_SIZE);

        head.putInt(SFNT_VERSION);
        head.putInt(SFNT_VERSION);
        head.putInt(0);
        head.putInt(HEAD_MAGIC);
        head.putShort((short) 0);
        head.putShort((short) UNITS_PER_EM);
        head.putLong(0);
        head.putLong(0);
        head.putShort((short) Math.min(A_LEFT, B_LEFT));
        head.putShort((short) B_BOTTOM);
        head.putShort((short) B_RIGHT);
        head.putShort((short) A_TOP);
        head.putShort((short) 0);
        head.putShort((short) LOWEST_READABLE_PIXELS);
        head.putShort((short) LEFT_TO_RIGHT_HINT);
        head.putShort((short) LONG_OFFSETS);
        head.putShort((short) 0);

        return head.array();
    }

    private static byte @NotNull [] createHhea() {
        ByteBuffer hhea = ByteBuffer.allocate(HHEA_SIZE);

        hhea.putInt(SFNT_VERSION);
        hhea.putShort((short) ASCENDER);
        hhea.putShort((short) DESCENDER);
        hhea.putShort((short) LINE_GAP);
        hhea.putShort((short) B_ADVANCE);
        hhea.putShort((short) 0);
        hhea.putShort((short) 0);
        hhea.putShort((short) B_RIGHT);
        hhea.putShort((short) 1);
        hhea.putShort((short) 0);
        hhea.putShort((short) 0);
        hhea.putLong(0);
        hhea.putShort((short) 0);
        hhea.putShort((short) GLYPH_COUNT);

        return hhea.array();
    }

    private static byte @NotNull [] createHmtx() {
        ByteBuffer hmtx = ByteBuffer.allocate(GLYPH_COUNT * HMTX_METRIC_SIZE);

        hmtx.putShort((short) MISSING_ADVANCE);
        hmtx.putShort((short) MISSING_LEFT);
        hmtx.putShort((short) SPACE_ADVANCE);
        hmtx.putShort((short) 0);
        hmtx.putShort((short) A_ADVANCE);
        hmtx.putShort((short) A_LEFT);
        hmtx.putShort((short) B_ADVANCE);
        hmtx.putShort((short) B_LEFT);

        return hmtx.array();
    }

    private static byte @NotNull [] createMaxp() {
        ByteBuffer maxp = ByteBuffer.allocate(MAXP_SIZE);

        maxp.putInt(SFNT_VERSION);
        maxp.putShort((short) GLYPH_COUNT);
        maxp.putShort((short) RECTANGLE_POINTS);
        maxp.putShort((short) 1);
        maxp.putShort((short) 0);
        maxp.putShort((short) 0);
        maxp.putShort((short) TWO_ZONES);

        return maxp.array();
    }

    private static byte @NotNull [] createKern() {
        ByteBuffer kern = ByteBuffer.allocate(KERN_HEADER_SIZE + KERN_SUBTABLE_HEADER_SIZE + KERN_PAIR_SIZE);

        kern.putShort((short) 0);
        kern.putShort((short) 1);
        kern.putShort((short) 0);
        kern.putShort((short) (KERN_SUBTABLE_HEADER_SIZE + KERN_PAIR_SIZE));
        kern.putShort((short) HORIZONTAL_KERNING);
        kern.putShort((short) 1);
        kern.putShort((short) KERN_PAIR_SIZE);
        kern.putShort((short) 0);
        kern.putShort((short) 0);
        kern.putShort((short) A_GLYPH);
        kern.putShort((short) B_GLYPH);
        kern.putShort((short) A_B_KERNING);

        return kern.array();
    }

    private static byte @NotNull [] createName() {
        String[] names = {FAMILY_NAME, "Regular", FAMILY_NAME, "SC4JTest-Regular"};
        int[] nameIds = {1, 2, 4, 6};
        ByteArrayOutputStream strings = new ByteArrayOutputStream();
        ByteBuffer records = ByteBuffer.allocate(NAME_HEADER_SIZE + names.length * NAME_RECORD_SIZE);

        records.putShort((short) 0);
        records.putShort((short) names.length);
        records.putShort((short) (NAME_HEADER_SIZE + names.length * NAME_RECORD_SIZE));

        for (int index = 0; index < names.length; index++) {
            byte[] text = names[index].getBytes(StandardCharsets.UTF_16BE);

            records.putShort((short) WINDOWS_PLATFORM);
            records.putShort((short) UNICODE_BMP_ENCODING);
            records.putShort((short) ENGLISH_LANGUAGE);
            records.putShort((short) nameIds[index]);
            records.putShort((short) text.length);
            records.putShort((short) strings.size());
            strings.writeBytes(text);
        }

        ByteArrayOutputStream name = new ByteArrayOutputStream();

        name.writeBytes(records.array());
        name.writeBytes(strings.toByteArray());

        return name.toByteArray();
    }

    private static byte @NotNull [] createOs2() {
        ByteBuffer os2 = ByteBuffer.allocate(OS2_SIZE);

        os2.putShort((short) 0);
        os2.putShort((short) A_ADVANCE);
        os2.putShort((short) REGULAR_WEIGHT);
        os2.putShort((short) MEDIUM_WIDTH);
        os2.position(OS2_SELECTION_OFFSET);
        os2.putShort((short) REGULAR_SELECTION);
        os2.putShort((short) SPACE);
        os2.putShort((short) LETTER_B);
        os2.putShort((short) ASCENDER);
        os2.putShort((short) DESCENDER);
        os2.putShort((short) LINE_GAP);
        os2.putShort((short) WINDOWS_ASCENT);
        os2.putShort((short) WINDOWS_DESCENT);

        return os2.array();
    }

    private static byte @NotNull [] createPost() {
        ByteBuffer post = ByteBuffer.allocate(POST_SIZE);

        post.putInt(POST_VERSION);

        return post.array();
    }


    private TestFontUtils() {
    }
}
