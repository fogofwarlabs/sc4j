package org.fogofwarlabs.sc4j.net;

import org.jetbrains.annotations.NotNull;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;

/**
 * Writes and reads the addresses of a network in a wire form, for the messages that tell one machine where the others are (the participants
 * of a lobby and of a game start). The wire form carries its own length.
 *
 * @param <A> the type of the addresses
 */
public interface AddressCodec<A> {
    /**
     * Writes an address.
     *
     * @param address the address
     * @param output  the output
     * @throws IOException if the output fails
     */
    void write(@NotNull A address, @NotNull DataOutput output) throws IOException;

    /**
     * Reads an address as {@link #write} wrote it.
     *
     * @param input the input
     * @return the address
     * @throws IOException if the input fails or holds no address of the wire form
     */
    @NotNull A read(@NotNull DataInput input) throws IOException;
}
