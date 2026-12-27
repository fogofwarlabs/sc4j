package org.fogofwarlabs.sc4j.engine.state.snapshot;

import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

/**
 * Tests that the state snapshot reader reads back what the writer wrote, including raw float bits, byte ranges, reserved values and kept
 * constant arrays, and refuses lengths, ranges, counts, presences and constant arrays that do not fit.
 */
final class StateSnapshotReaderTest {
    private static final short @NotNull [] SHORTS = {0, -1, Short.MIN_VALUE, Short.MAX_VALUE, 0x1234};
    private static final byte @NotNull [] BYTES = {1, -1, Byte.MIN_VALUE, Byte.MAX_VALUE};
    /**
     * The raw bits of floats that read back only as raw bits: both zeros, the canonical NaN, a quiet NaN with another payload, a negative
     * signaling NaN with a payload, an infinity and a subnormal value.
     */
    private static final int @NotNull [] FLOAT_BITS = {0x00000000, 0x80000000, 0x7fc00000, 0x7fc12345, 0xff812345, 0xff800000, 0x00000001};

    private static final @NotNull String PART_NAME = "optional table";

    /**
     * The fewest bytes of one item of the counted lists of the tests: two {@code int} values.
     */
    private static final int ITEM_SIZE = 2 * Integer.BYTES;
    private static final int ITEM_COUNT = 3;

    private static @NotNull StateSnapshotReader createReader(@NotNull StateSnapshotWriter writer) {
        return new StateSnapshotReader(new ContentRegistry(), List.of(), writer.getBuffer(), writer.getLength());
    }

    @Test
    void read_shorts_should_read_the_written_values() throws IOException {
        StateSnapshotWriter writer = new StateSnapshotWriter();

        writer.writeShorts(SHORTS);
        writer.writeShorts(new short[0]);

        StateSnapshotReader reader = createReader(writer);
        short[] values = new short[SHORTS.length];

        reader.readShorts(values);
        reader.readShorts(new short[0]);

        Assertions.assertArrayEquals(SHORTS, values);
        Assertions.assertTrue(reader.isFinished());
    }

    @Test
    void read_float_and_read_floats_should_read_the_written_raw_bits() throws IOException {
        StateSnapshotWriter writer = new StateSnapshotWriter();
        float[] floats = new float[FLOAT_BITS.length];

        for (int index = 0; index < FLOAT_BITS.length; index++) {
            floats[index] = Float.intBitsToFloat(FLOAT_BITS[index]);

            writer.writeFloat(floats[index]);
        }

        writer.writeFloats(floats);

        StateSnapshotReader reader = createReader(writer);
        float[] values = new float[floats.length];

        for (int bits : FLOAT_BITS) {
            Assertions.assertEquals(bits, Float.floatToRawIntBits(reader.readFloat()));
        }

        reader.readFloats(values);

        for (int index = 0; index < FLOAT_BITS.length; index++) {
            Assertions.assertEquals(FLOAT_BITS[index], Float.floatToRawIntBits(values[index]));
        }

        Assertions.assertTrue(reader.isFinished());
    }

    @Test
    void write_float_should_write_the_raw_bits_as_an_int() throws IOException {
        StateSnapshotWriter writer = new StateSnapshotWriter();

        writer.writeFloat(Float.intBitsToFloat(FLOAT_BITS[4]));
        writer.writeFloats(new float[]{-0.0F});

        StateSnapshotReader reader = createReader(writer);

        Assertions.assertEquals(FLOAT_BITS[4], reader.readInt());
        Assertions.assertArrayEquals(new int[]{FLOAT_BITS[1]}, reader.readIntArray());
        Assertions.assertThrows(IOException.class, () -> createReader(writer).readFloats(new float[2]));
    }

    @Test
    void read_shorts_should_refuse_an_array_of_another_length() {
        StateSnapshotWriter writer = new StateSnapshotWriter();

        writer.writeShorts(SHORTS);

        StateSnapshotReader reader = createReader(writer);

        Assertions.assertThrows(IOException.class, () -> reader.readShorts(new short[SHORTS.length + 1]));
    }

    @Test
    void read_byte_array_should_read_an_array_of_the_written_length() throws IOException {
        StateSnapshotWriter writer = new StateSnapshotWriter();

        writer.writeBytes(BYTES);
        writer.writeBytes(new byte[0]);

        StateSnapshotReader reader = createReader(writer);

        Assertions.assertArrayEquals(BYTES, reader.readByteArray());
        Assertions.assertArrayEquals(new byte[0], reader.readByteArray());
        Assertions.assertTrue(reader.isFinished());
    }

    @Test
    void read_constant_bytes_should_read_the_written_bytes_or_the_kept_array() throws IOException {
        StateSnapshotWriter inline = new StateSnapshotWriter();
        SnapshotConstants constants = new SnapshotConstants();
        StateSnapshotWriter kept = new StateSnapshotWriter(constants);

        inline.writeConstantBytes(BYTES);
        kept.writeInt(BYTES.length);
        kept.writeConstantBytes(BYTES);

        StateSnapshotReader inlineReader = createReader(inline);
        StateSnapshotReader keptReader = new StateSnapshotReader(new ContentRegistry(), List.of(), kept.getBuffer(), 0, kept.getLength(), constants);

        Assertions.assertArrayEquals(BYTES, inlineReader.readConstantBytes());
        Assertions.assertTrue(inlineReader.isFinished());
        Assertions.assertEquals(BYTES.length, keptReader.readInt());
        Assertions.assertSame(BYTES, keptReader.readConstantBytes());
        Assertions.assertTrue(keptReader.isFinished());
    }

    @Test
    void read_constant_bytes_should_refuse_an_array_the_table_does_not_keep() {
        StateSnapshotWriter kept = new StateSnapshotWriter(new SnapshotConstants());

        kept.writeConstantBytes(BYTES);

        StateSnapshotReader reader = new StateSnapshotReader(new ContentRegistry(), List.of(), kept.getBuffer(), 0, kept.getLength(),
                                                             new SnapshotConstants());

        Assertions.assertThrows(IOException.class, reader::readConstantBytes);
    }

    @Test
    void read_byte_array_should_refuse_a_length_that_the_unread_bytes_do_not_hold() {
        StateSnapshotWriter largeLength = new StateSnapshotWriter();
        StateSnapshotWriter negativeLength = new StateSnapshotWriter();
        StateSnapshotWriter cutValues = new StateSnapshotWriter();

        largeLength.writeInt(Integer.MAX_VALUE);
        negativeLength.writeInt(-1);
        cutValues.writeInt(BYTES.length);
        cutValues.writeBoolean(true);

        Assertions.assertThrows(IOException.class, () -> createReader(largeLength).readByteArray());
        Assertions.assertThrows(IOException.class, () -> createReader(negativeLength).readByteArray());
        Assertions.assertThrows(IOException.class, () -> createReader(cutValues).readByteArray());
    }

    @Test
    void read_byte_range_should_read_the_written_range_into_the_target_range() throws IOException {
        StateSnapshotWriter writer = new StateSnapshotWriter();

        writer.writeByteRange(BYTES, 1, BYTES.length - 1);
        writer.writeByteRange(BYTES, 0, 0);

        StateSnapshotReader reader = createReader(writer);
        byte[] values = new byte[BYTES.length];

        reader.readByteRange(values, 1, BYTES.length - 1);
        reader.readByteRange(values, 0, 0);

        Assertions.assertEquals(BYTES.length - 1, writer.getLength(), "a byte range holds no length");
        Assertions.assertArrayEquals(new byte[]{0, BYTES[1], BYTES[2], BYTES[3]}, values);
        Assertions.assertTrue(reader.isFinished());
    }

    @Test
    void read_byte_range_should_refuse_a_range_that_the_unread_bytes_do_not_hold() {
        StateSnapshotWriter writer = new StateSnapshotWriter();

        writer.writeByteRange(BYTES, 0, BYTES.length);

        Assertions.assertThrows(IOException.class, () -> createReader(writer).readByteRange(new byte[BYTES.length + 1], 0, BYTES.length + 1));
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> createReader(writer).readByteRange(new byte[BYTES.length], 1, BYTES.length));
    }

    @Test
    void read_int_should_read_a_reserved_int_as_it_was_set() throws IOException {
        StateSnapshotWriter writer = new StateSnapshotWriter();
        int position = writer.reserveInt();

        writer.writeBoolean(true);
        writer.setReservedInt(position, ITEM_COUNT);

        StateSnapshotReader reader = createReader(writer);

        Assertions.assertEquals(ITEM_COUNT, reader.readInt());
        Assertions.assertTrue(reader.readBoolean());
        Assertions.assertTrue(reader.isFinished());
        Assertions.assertThrows(IllegalArgumentException.class, () -> writer.setReservedInt(writer.getLength() - 1, ITEM_COUNT), "no reserved value");
    }

    @Test
    void read_count_should_read_a_count_that_the_unread_bytes_hold() throws IOException {
        StateSnapshotWriter writer = new StateSnapshotWriter();

        writer.writeInt(ITEM_COUNT);

        for (int item = 0; item < ITEM_COUNT; item++) {
            writer.writeInt(item);
            writer.writeInt(-item);
        }

        writer.writeInt(0);

        StateSnapshotReader reader = createReader(writer);

        Assertions.assertEquals(ITEM_COUNT, reader.readCount(ITEM_SIZE));

        for (int item = 0; item < ITEM_COUNT; item++) {
            Assertions.assertEquals(item, reader.readInt());
            Assertions.assertEquals(-item, reader.readInt());
        }

        Assertions.assertEquals(0, reader.readCount(ITEM_SIZE));
        Assertions.assertTrue(reader.isFinished());
    }

    @Test
    void read_count_should_refuse_a_count_that_the_unread_bytes_do_not_hold() {
        StateSnapshotWriter largeCount = new StateSnapshotWriter();
        StateSnapshotWriter negativeCount = new StateSnapshotWriter();
        StateSnapshotWriter cutItems = new StateSnapshotWriter();

        largeCount.writeInt(Integer.MAX_VALUE);
        negativeCount.writeInt(-1);
        cutItems.writeInt(ITEM_COUNT);

        for (int item = 0; item < ITEM_COUNT - 1; item++) {
            cutItems.writeInt(item);
            cutItems.writeInt(-item);
        }

        Assertions.assertThrows(IOException.class, () -> createReader(largeCount).readCount(ITEM_SIZE));
        Assertions.assertThrows(IOException.class, () -> createReader(negativeCount).readCount(ITEM_SIZE));
        Assertions.assertThrows(IOException.class, () -> createReader(cutItems).readCount(ITEM_SIZE));
        Assertions.assertThrows(IllegalArgumentException.class, () -> createReader(negativeCount).readCount(0));
    }

    @Test
    void read_presence_should_accept_a_part_that_the_game_and_the_snapshot_agree_on() throws IOException {
        StateSnapshotWriter writer = new StateSnapshotWriter();

        Assertions.assertTrue(writer.writePresence(BYTES));
        Assertions.assertFalse(writer.writePresence(null));

        StateSnapshotReader reader = createReader(writer);

        Assertions.assertTrue(reader.readPresence(SHORTS, PART_NAME));
        Assertions.assertFalse(reader.readPresence(null, PART_NAME));
        Assertions.assertTrue(reader.isFinished());
    }

    @Test
    void read_presence_should_refuse_a_part_that_only_the_game_or_only_the_snapshot_has() {
        StateSnapshotWriter writtenPart = new StateSnapshotWriter();
        StateSnapshotWriter missingPart = new StateSnapshotWriter();

        writtenPart.writePresence(BYTES);
        missingPart.writePresence(null);

        IOException snapshotOnly = Assertions.assertThrows(IOException.class, () -> createReader(writtenPart).readPresence(null, PART_NAME));
        IOException gameOnly = Assertions.assertThrows(IOException.class, () -> createReader(missingPart).readPresence(BYTES, PART_NAME));

        Assertions.assertTrue(snapshotOnly.getMessage().contains(PART_NAME), snapshotOnly.getMessage());
        Assertions.assertTrue(gameOnly.getMessage().contains(PART_NAME), gameOnly.getMessage());
    }
}
