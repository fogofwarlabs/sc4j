package org.fogofwarlabs.sc4j.engine.resource.text;

import org.fogofwarlabs.sc4j.engine.resource.test.TestFontUtils;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Tests the line metrics read from the tables of a TrueType font file.
 */
final class OutlineMetricsTest {
    /**
     * The table directory: table count, records, record size and table offset field; the {@code head} field units per em.
     */
    private static final int TABLE_COUNT_OFFSET = 4;
    private static final int TABLE_RECORDS_OFFSET = 12;
    private static final int TABLE_RECORD_SIZE = 16;
    private static final int TABLE_OFFSET_FIELD = 8;
    private static final int HEAD_UNITS_PER_EM_OFFSET = 18;

    private static final byte @NotNull [] HEAD_TAG = "head".getBytes(StandardCharsets.US_ASCII);

    /**
     * Sets the units per em in the {@code head} table of a font file.
     *
     * @param font       the font file, changed
     * @param unitsPerEm the units per em
     */
    private static void setUnitsPerEm(byte @NotNull [] font, int unitsPerEm) {
        ByteBuffer buffer = ByteBuffer.wrap(font);
        int count = Short.toUnsignedInt(buffer.getShort(TABLE_COUNT_OFFSET));

        for (int index = 0; index < count; index++) {
            int record = TABLE_RECORDS_OFFSET + index * TABLE_RECORD_SIZE;

            if (Arrays.equals(font, record, record + HEAD_TAG.length, HEAD_TAG, 0, HEAD_TAG.length)) {
                buffer.putShort(buffer.getInt(record + TABLE_OFFSET_FIELD) + HEAD_UNITS_PER_EM_OFFSET, (short) unitsPerEm);

                return;
            }
        }

        Assertions.fail("The test font has no head table.");
    }


    @Test
    void read_should_read_head_hhea_and_os2_metrics() throws IOException {
        OutlineMetrics metrics = OutlineMetrics.read(TestFontUtils.createFont());

        Assertions.assertEquals(TestFontUtils.UNITS_PER_EM, metrics.getUnitsPerEm());
        Assertions.assertEquals(TestFontUtils.ASCENDER, metrics.getAscender());
        Assertions.assertEquals(TestFontUtils.DESCENDER, metrics.getDescender());
        Assertions.assertEquals(TestFontUtils.LINE_GAP, metrics.getLineGap());
        Assertions.assertEquals(TestFontUtils.WINDOWS_ASCENT, metrics.getWindowsAscent());
        Assertions.assertEquals(TestFontUtils.WINDOWS_DESCENT, metrics.getWindowsDescent());
    }

    @Test
    void read_should_reject_a_file_cut_inside_its_tables() {
        byte[] font = TestFontUtils.createFont();

        Assertions.assertThrows(IOException.class, () -> OutlineMetrics.read(Arrays.copyOf(font, 40)));
        Assertions.assertThrows(IOException.class, () -> OutlineMetrics.read(new byte[]{0, 1, 0, 0}));
    }

    @Test
    void read_should_reject_a_file_without_units_per_em() {
        byte[] font = TestFontUtils.createFont();

        setUnitsPerEm(font, 0);

        Assertions.assertThrows(IOException.class, () -> OutlineMetrics.read(font));
    }

    @Test
    void constructor_should_reject_units_per_em_below_one() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> new OutlineMetrics(0, 1, -1, 0, 1, 1));
    }
}
