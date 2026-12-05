package org.fogofwarlabs.sc4j.net.udp;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.net.AddressCodec;
import org.jetbrains.annotations.NotNull;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;

/**
 * Writes and reads socket addresses: the length of the IP address (one byte, {@value #IPV4_LENGTH} or {@value #IPV6_LENGTH}), its bytes and
 * the port (two bytes, big-endian). An unresolved address has no wire form.
 */
public final class SocketAddressCodec implements AddressCodec<InetSocketAddress> {
    /**
     * The shared instance.
     */
    public static final @NotNull SocketAddressCodec INSTANCE = new SocketAddressCodec();

    /**
     * The bytes of an IPv4 address.
     */
    public static final int IPV4_LENGTH = 4;
    /**
     * The bytes of an IPv6 address.
     */
    public static final int IPV6_LENGTH = 16;

    private SocketAddressCodec() {
    }

    /**
     * Writes an address.
     *
     * @param address the address
     * @param output  the output
     * @throws IOException if the output fails or the address is unresolved
     */
    @Override
    public void write(@NotNull InetSocketAddress address, @NotNull DataOutput output) throws IOException {
        InetAddress ip = address.getAddress();

        if (ip == null) {
            throw Exceptions.newIOException("The address {0} is unresolved.", address);
        }

        byte[] bytes = ip.getAddress();

        output.writeByte(bytes.length);
        output.write(bytes);
        output.writeShort(address.getPort());
    }

    /**
     * Reads an address as {@link #write} wrote it.
     *
     * @param input the input
     * @return the address
     * @throws IOException if the input fails or holds no address of the wire form
     */
    @Override
    public @NotNull InetSocketAddress read(@NotNull DataInput input) throws IOException {
        int length = input.readUnsignedByte();

        if (length != IPV4_LENGTH && length != IPV6_LENGTH) {
            throw Exceptions.newIOException("Invalid IP address length: {0}", length);
        }

        byte[] bytes = new byte[length];

        input.readFully(bytes);

        return new InetSocketAddress(InetAddress.getByAddress(bytes), input.readUnsignedShort());
    }
}
