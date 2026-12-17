package org.fogofwarlabs.sc4j.beaconlink.protocol.message;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.beaconlink.protocol.wire.WireReader;
import org.fogofwarlabs.sc4j.beaconlink.protocol.wire.WireWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Reads, writes and measures the home nodes a signed record names: the nodes a player is registered at, through which other players reach
 * it (a room's host for a join, a player for a whisper). On the wire: the count (one byte, at most {@value #MAXIMUM_COUNT}) and the entries,
 * each a {@link NodeEndpoint}.
 */
public final class HomeNodeListUtils {
    /**
     * The largest number of home nodes of one record.
     */
    public static final int MAXIMUM_COUNT = 3;
    /**
     * The largest length of a list's wire form: the count and the longest entries (IPv6 addresses).
     */
    public static final int MAXIMUM_ENCODED_LENGTH = 1 + MAXIMUM_COUNT * NodeEndpoint.MAXIMUM_ENCODED_LENGTH;

    /**
     * Copies and checks a list of home nodes.
     *
     * @param homeNodes the home nodes
     * @return an unmodifiable copy of the list
     * @throws IllegalArgumentException if the list has more than {@value #MAXIMUM_COUNT} entries
     */
    public static @NotNull List<@NotNull NodeEndpoint> copy(@NotNull List<@NotNull NodeEndpoint> homeNodes) {
        if (homeNodes.size() > MAXIMUM_COUNT) {
            throw Exceptions.newIllegalArgumentException("A record names {0} home nodes, more than {1}.", homeNodes.size(), MAXIMUM_COUNT);
        }

        return List.copyOf(homeNodes);
    }

    /**
     * Reads a list: the count and the entries.
     *
     * @param reader the reader
     * @return the home nodes, or {@code null} if the reader failed or the count is too large
     */
    public static @Nullable List<@NotNull NodeEndpoint> read(@NotNull WireReader reader) {
        int count = reader.readUnsigned8();

        if (count > MAXIMUM_COUNT) {
            reader.fail();

            return null;
        }

        List<NodeEndpoint> homeNodes = new ArrayList<>(count);

        for (int index = 0; index < count; index++) {
            NodeEndpoint homeNode = NodeEndpoint.read(reader);

            if (homeNode == null) {
                reader.fail();

                return null;
            }

            homeNodes.add(homeNode);
        }

        return reader.isFailed() ? null : List.copyOf(homeNodes);
    }

    /**
     * Writes a list: the count and the entries.
     *
     * @param writer    the writer
     * @param homeNodes the home nodes, at most {@value #MAXIMUM_COUNT}
     */
    public static void write(@NotNull WireWriter writer, @NotNull List<@NotNull NodeEndpoint> homeNodes) {
        writer.writeUnsigned8(homeNodes.size());

        for (NodeEndpoint homeNode : homeNodes) {
            homeNode.write(writer);
        }
    }


    private HomeNodeListUtils() {
    }
}
