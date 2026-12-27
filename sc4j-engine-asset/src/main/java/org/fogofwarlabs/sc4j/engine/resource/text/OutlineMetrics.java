package org.fogofwarlabs.sc4j.engine.resource.text;

import org.fogofwarlabs.sc4j.base.binary.BigEndianUtils;
import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Holds the line metrics of an {@link OutlineFont} in font units: the units per em, the {@code hhea} ascender, descender and line gap, and the
 * {@code OS/2} Windows ascent and descent. The ascender is above the baseline and positive; the descender is below it and negative; the Windows
 * descent is below it and positive.
 */
public final class OutlineMetrics {
    /**
     * The units per em of a font file without a {@code head} table.
     */
    public static final int DEFAULT_UNITS_PER_EM = 1000;

    /**
     * The tag of a font collection file and the offset of its first font.
     */
    private static final @NotNull String COLLECTION_TAG = "ttcf";
    private static final int COLLECTION_FIRST_FONT_OFFSET = 12;

    /**
     * The table directory: table count, records, record size, tag length and table offset field.
     */
    private static final int TABLE_COUNT_OFFSET = 4;
    private static final int TABLE_RECORDS_OFFSET = 12;
    private static final int TABLE_RECORD_SIZE = 16;
    private static final int TABLE_TAG_LENGTH = 4;
    private static final int TABLE_OFFSET_FIELD = 8;

    /**
     * The {@code head} field units per em, the {@code hhea} fields ascender, descender and line gap, and the {@code OS/2} fields
     * {@code usWinAscent} and {@code usWinDescent}.
     */
    private static final int HEAD_UNITS_PER_EM_OFFSET = 18;
    private static final int HHEA_ASCENDER_OFFSET = 4;
    private static final int HHEA_DESCENDER_OFFSET = 6;
    private static final int HHEA_LINE_GAP_OFFSET = 8;
    private static final int OS2_WIN_ASCENT_OFFSET = 74;
    private static final int OS2_WIN_DESCENT_OFFSET = 76;

    private static final int UNSIGNED_16_SIZE = 2;

    /**
     * Reads the line metrics of a TrueType or OpenType font file, or of the first font of a collection file. Without a {@code head} table the
     * units per em are {@value #DEFAULT_UNITS_PER_EM}; without an {@code OS/2} table the Windows ascent and descent are the {@code hhea}
     * ascender and the negated descender.
     *
     * @param font the font file
     * @return the read metrics
     * @throws IOException if the file has no {@code hhea} table, a table lies outside the file or the units per em are below {@code 1}
     */
    public static @NotNull OutlineMetrics read(byte @NotNull [] font) throws IOException {
        int directory = 0;

        if (font.length >= COLLECTION_FIRST_FONT_OFFSET + Integer.BYTES && hasTag(font, 0, COLLECTION_TAG)) {
            directory = (int) BigEndianUtils.readUnsigned32(font, COLLECTION_FIRST_FONT_OFFSET);
        }

        int hhea = findTable(font, directory, "hhea");

        if (hhea < 0) {
            throw Exceptions.newIOException("The font file has no hhea table.");
        }

        int ascender = (short) readUnsigned16(font, hhea + HHEA_ASCENDER_OFFSET);
        int descender = (short) readUnsigned16(font, hhea + HHEA_DESCENDER_OFFSET);
        int lineGap = (short) readUnsigned16(font, hhea + HHEA_LINE_GAP_OFFSET);
        int head = findTable(font, directory, "head");
        int unitsPerEm = head < 0 ? DEFAULT_UNITS_PER_EM : readUnsigned16(font, head + HEAD_UNITS_PER_EM_OFFSET);

        if (unitsPerEm < 1) {
            throw Exceptions.newIOException("The units per em of the font file must be positive: {0}", unitsPerEm);
        }

        int os2 = findTable(font, directory, "OS/2");
        int windowsAscent = os2 < 0 ? ascender : readUnsigned16(font, os2 + OS2_WIN_ASCENT_OFFSET);
        int windowsDescent = os2 < 0 ? -descender : readUnsigned16(font, os2 + OS2_WIN_DESCENT_OFFSET);

        return new OutlineMetrics(unitsPerEm, ascender, descender, lineGap, windowsAscent, windowsDescent);
    }

    /**
     * Returns the offset of a table of the table directory at an offset.
     *
     * @param font      the font file
     * @param directory the offset of the table directory
     * @param tag       the four-character table tag
     * @return the table offset, or {@code -1} if the directory has no such table
     * @throws IOException if the directory lies outside the file
     */
    private static int findTable(byte @NotNull [] font, int directory, @NotNull String tag) throws IOException {
        int count = readUnsigned16(font, directory + TABLE_COUNT_OFFSET);

        for (int index = 0; index < count; index++) {
            int record = directory + TABLE_RECORDS_OFFSET + index * TABLE_RECORD_SIZE;

            if (record + TABLE_RECORD_SIZE > font.length) {
                throw Exceptions.newIOException("The table directory of the font file ends after {0} bytes.", font.length);
            }

            if (hasTag(font, record, tag)) {
                return (int) BigEndianUtils.readUnsigned32(font, record + TABLE_OFFSET_FIELD);
            }
        }

        return -1;
    }

    private static boolean hasTag(byte @NotNull [] font, int offset, @NotNull String tag) {
        for (int character = 0; character < TABLE_TAG_LENGTH; character++) {
            if (font[offset + character] != tag.charAt(character)) {
                return false;
            }
        }

        return true;
    }

    private static int readUnsigned16(byte @NotNull [] font, int offset) throws IOException {
        if (offset < 0 || offset + UNSIGNED_16_SIZE > font.length) {
            throw Exceptions.newIOException("The font file ends before offset {0}.", offset);
        }

        return BigEndianUtils.readUnsigned16(font, offset);
    }


    private final int unitsPerEm;

    private final int ascender;
    private final int descender;
    private final int lineGap;

    private final int windowsAscent;
    private final int windowsDescent;

    /**
     * Creates an {@link OutlineMetrics} instance.
     *
     * @param unitsPerEm     the font units per em, at least {@code 1}
     * @param ascender       the {@code hhea} ascender above the baseline
     * @param descender      the {@code hhea} descender, negative below the baseline
     * @param lineGap        the {@code hhea} line gap
     * @param windowsAscent  the {@code OS/2} Windows ascent above the baseline
     * @param windowsDescent the {@code OS/2} Windows descent, positive below the baseline
     * @throws IllegalArgumentException if the units per em are below {@code 1}
     */
    public OutlineMetrics(int unitsPerEm, int ascender, int descender, int lineGap, int windowsAscent, int windowsDescent) {
        if (unitsPerEm < 1) {
            throw Exceptions.newIllegalArgumentException("The units per em must be positive: {0}", unitsPerEm);
        }

        this.unitsPerEm = unitsPerEm;

        this.ascender  = ascender;
        this.descender = descender;
        this.lineGap   = lineGap;

        this.windowsAscent  = windowsAscent;
        this.windowsDescent = windowsDescent;
    }

    /**
     * @return the font units per em
     */
    public int getUnitsPerEm() {
        return this.unitsPerEm;
    }

    /**
     * @return the {@code hhea} ascender above the baseline in font units
     */
    public int getAscender() {
        return this.ascender;
    }

    /**
     * @return the {@code hhea} descender in font units, negative below the baseline
     */
    public int getDescender() {
        return this.descender;
    }

    /**
     * @return the {@code hhea} line gap in font units
     */
    public int getLineGap() {
        return this.lineGap;
    }

    /**
     * @return the {@code OS/2} Windows ascent above the baseline in font units
     */
    public int getWindowsAscent() {
        return this.windowsAscent;
    }

    /**
     * @return the {@code OS/2} Windows descent in font units, positive below the baseline
     */
    public int getWindowsDescent() {
        return this.windowsDescent;
    }
}
