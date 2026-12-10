package org.fogofwarlabs.sc4j.engine.state.snapshot;

import org.fogofwarlabs.sc4j.engine.column.ValueCodec;
import org.fogofwarlabs.sc4j.engine.content.type.TypeResolver;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;

import java.io.IOException;
import java.util.List;
import java.util.function.Consumer;

/**
 * Writes values with a value codec into state snapshot bytes and reads them back, for the tests of the engine value codecs.
 */
public final class ValueCodecScenario {
    /**
     * Writes a value, reads it back and checks that the read takes every written byte and gives a value with the same state hash.
     *
     * @param <V>   the value type
     * @param codec the codec of the value
     * @param types the content the type references name
     * @param value the value
     * @return the read value
     * @throws IOException if the codec refuses the bytes it wrote
     */
    public static <V> @NotNull V roundTrip(@NotNull ValueCodec<V> codec, @NotNull TypeResolver types, @NotNull V value) throws IOException {
        StateSnapshotWriter writer = new StateSnapshotWriter();

        writer.reset(types);
        codec.writeValue(writer, value);

        StateSnapshotReader reader = new StateSnapshotReader(types, List.of(), writer.getBuffer(), writer.getLength());
        V read = codec.readValue(reader);

        Assertions.assertTrue(reader.isFinished(), "the read takes every written byte");
        Assertions.assertEquals(computeHash(codec, value), computeHash(codec, read), "the read value has the state hash of the written one");

        return read;
    }

    /**
     * Reads a value from bytes that a test writes directly.
     *
     * @param <V>    the value type
     * @param codec  the codec of the value
     * @param types  the content the type references name
     * @param values writes the bytes
     * @return the read value
     * @throws IOException if the codec refuses the bytes
     */
    public static <V> @NotNull V read(@NotNull ValueCodec<V> codec, @NotNull TypeResolver types,
                                      @NotNull Consumer<@NotNull StateSnapshotWriter> values) throws IOException {
        StateSnapshotWriter writer = new StateSnapshotWriter();

        writer.reset(types);
        values.accept(writer);

        return codec.readValue(new StateSnapshotReader(types, List.of(), writer.getBuffer(), writer.getLength()));
    }

    private static <V> long computeHash(@NotNull ValueCodec<V> codec, @NotNull V value) {
        StateHash hash = new StateHash();

        codec.contributeStateHash(hash, value);

        return hash.getValue();
    }

    private ValueCodecScenario() {
    }
}
