package org.fogofwarlabs.sc4j.net.nat.test;

import org.fogofwarlabs.sc4j.net.nat.mapping.MappingProtocol;
import org.fogofwarlabs.sc4j.net.nat.mapping.PortMappingConfiguration;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.Closeable;
import java.io.IOException;
import java.net.*;
import java.nio.ByteBuffer;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

/**
 * Emulates a router's PCP (version 2) and NAT-PMP server on one 127.0.0.1 UDP socket, answered on a daemon thread: {@code ANNOUNCE} and
 * {@code MAP} of PCP, the external address and UDP mapping requests of NAT-PMP. Requests are told apart by their first byte, the version. Each
 * protocol can map, answer with the other protocol's "unsupported version" or stay silent; mapping requests can be refused with a result
 * code, granted another external port and a shorter lifetime. A mapping keeps its external port while it is renewed, and a request with
 * lifetime {@code 0} deletes it. The socket also takes SSDP searches and never answers them.
 * <p>
 * The gateway records the requested lifetime of each mapping request once: a datagram whose sender and bytes equal that sender's previous
 * datagram, and that arrives within {@value #ANSWER_MILLIS} milliseconds of it, is a resend of one exchange, answered again but not
 * recorded. Each recorded request wakes the threads that wait for the requests ({@link #awaitRequestedLifetimes}).
 */
public final class GatewayScenario implements Closeable {
    /**
     * The answer time of the configurations the gateway creates ({@link #createConfiguration()}), in milliseconds.
     */
    public static final long ANSWER_MILLIS = 400L;
    /**
     * The answer times of {@link #WAIT_MILLIS}: far more than the searches, mappings, renewals and releases of a port mapper take one after
     * another.
     */
    private static final int WAIT_ANSWERS = 50;
    /**
     * The longest wait for a port mapper's exchanges with the gateway, in milliseconds: {@value #WAIT_ANSWERS} answer times.
     */
    public static final long WAIT_MILLIS = ANSWER_MILLIS * WAIT_ANSWERS;

    private static final @NotNull InetAddress LOOPBACK = InetAddress.ofLiteral("127.0.0.1");
    private static final @NotNull String THREAD_NAME = "gateway-scenario";
    private static final int RECEIVE_TIMEOUT_MILLIS = 50;
    private static final int BUFFER_LENGTH = 1100;

    private static final int PCP_VERSION = 2;
    private static final int NAT_PMP_VERSION = 0;
    private static final int OLD_PCP_VERSION = 1;
    private static final int RESPONSE_BIT = 0x80;
    private static final int OPCODE_MASK = 0x7f;
    private static final int PCP_ANNOUNCE = 0;
    private static final int PCP_MAP = 1;
    private static final int NAT_PMP_EXTERNAL_ADDRESS = 0;
    private static final int NAT_PMP_MAP_UDP = 1;
    private static final int UNSUPPORTED_VERSION = 1;

    private static final int PCP_HEADER_LENGTH = 24;
    private static final int PCP_MAP_LENGTH = 36;
    private static final int PCP_NONCE_LENGTH = 12;
    private static final int PCP_INTERNAL_PORT_OFFSET = PCP_HEADER_LENGTH + 16;
    private static final int PCP_SUGGESTED_PORT_OFFSET = PCP_HEADER_LENGTH + 18;
    private static final int PCP_ADDRESS_LENGTH = 16;
    private static final int PCP_IPV4_MARK_OFFSET = 10;
    private static final int PCP_IPV4_OFFSET = 12;
    private static final int PCP_RESERVED_LENGTH = 3;

    private static final int NAT_PMP_UNSUPPORTED_LENGTH = 8;
    private static final int NAT_PMP_EXTERNAL_ADDRESS_LENGTH = 12;
    private static final int NAT_PMP_MAP_LENGTH = 12;
    private static final int NAT_PMP_MAP_ANSWER_LENGTH = 16;
    private static final int NAT_PMP_INTERNAL_PORT_OFFSET = 4;
    private static final int NAT_PMP_SUGGESTED_PORT_OFFSET = 6;
    private static final int NAT_PMP_LIFETIME_OFFSET = 8;

    private static final int LIFETIME_OFFSET = 4;
    private static final int SEARCH_FIRST_BYTE = 'M';
    private static final int PORT_MASK = 0xffff;
    private static final int BYTE_MASK = 0xff;
    private static final int EPOCH_SECONDS = 1000;

    /**
     * Lists how the gateway answers PCP requests.
     */
    public enum PcpAnswer {
        /**
         * Answers {@code ANNOUNCE} and {@code MAP} in version 2.
         */
        MAPPING,
        /**
         * Answers as a NAT-PMP-only server: version 0, result "unsupported version".
         */
        NAT_PMP_ONLY,
        /**
         * Answers {@code UNSUPP_VERSION} in version 1, a version the client does not speak.
         */
        OLD_VERSION,
        /**
         * Does not answer.
         */
        SILENT
    }

    /**
     * Lists how the gateway answers NAT-PMP requests.
     */
    public enum NatPmpAnswer {
        /**
         * Answers the external address and UDP mapping requests.
         */
        MAPPING,
        /**
         * Answers as a PCP-only server: version 2, result {@code UNSUPP_VERSION}.
         */
        PCP_ONLY,
        /**
         * Does not answer.
         */
        SILENT
    }

    /**
     * Opens a gateway on a free 127.0.0.1 port that answers both protocols with mappings at an external address.
     *
     * @param externalAddress the external IPv4 address the gateway reports
     * @return the opened gateway
     * @throws IOException if the socket cannot be bound
     */
    public static @NotNull GatewayScenario open(@NotNull InetAddress externalAddress) throws IOException {
        GatewayScenario gateway = new GatewayScenario(externalAddress);

        gateway.thread.start();

        return gateway;
    }


    private final @NotNull DatagramSocket socket;
    private final @NotNull Thread thread;

    private final @NotNull Map<@NotNull Integer, @NotNull Integer> externalPorts;
    private final @NotNull Map<@NotNull MappingProtocol, @NotNull List<@NotNull Integer>> lifetimes;
    private final @NotNull Map<@NotNull SocketAddress, byte @NotNull []> previousDatagrams;
    private final @NotNull Map<@NotNull SocketAddress, @NotNull Long> previousArrivalNanos;
    private int resentCount;

    private volatile @NotNull InetAddress externalAddress;
    private volatile @NotNull PcpAnswer pcpAnswer;
    private volatile @NotNull NatPmpAnswer natPmpAnswer;
    private volatile int resultCode;
    private volatile int portOffset;
    private volatile int maximumLifetimeSeconds;

    private volatile int datagramCount;

    private volatile boolean closed;

    private GatewayScenario(@NotNull InetAddress externalAddress) throws IOException {
        this.socket = new DatagramSocket(new InetSocketAddress(LOOPBACK, 0));
        this.thread = Thread.ofPlatform().name(THREAD_NAME).daemon().unstarted(this::run);

        this.externalPorts        = new HashMap<>();
        this.lifetimes            = new EnumMap<>(MappingProtocol.class);
        this.previousDatagrams    = new HashMap<>();
        this.previousArrivalNanos = new HashMap<>();
        this.resentCount          = 0;

        this.externalAddress        = externalAddress;
        this.pcpAnswer              = PcpAnswer.MAPPING;
        this.natPmpAnswer           = NatPmpAnswer.MAPPING;
        this.resultCode             = 0;
        this.portOffset             = 0;
        this.maximumLifetimeSeconds = Integer.MAX_VALUE;

        this.datagramCount = 0;

        this.closed = false;

        this.socket.setSoTimeout(RECEIVE_TIMEOUT_MILLIS);
    }

    /**
     * @return the gateway's address: 127.0.0.1 and its port
     */
    public @NotNull InetSocketAddress getAddress() {
        return (InetSocketAddress) this.socket.getLocalSocketAddress();
    }

    /**
     * Sets the external address the gateway reports.
     *
     * @param externalAddress the external IPv4 address
     */
    public void setExternalAddress(@NotNull InetAddress externalAddress) {
        this.externalAddress = externalAddress;
    }

    /**
     * Sets how the gateway answers PCP requests.
     *
     * @param pcpAnswer the answer
     */
    public void setPcpAnswer(@NotNull PcpAnswer pcpAnswer) {
        this.pcpAnswer = pcpAnswer;
    }

    /**
     * Sets how the gateway answers NAT-PMP requests.
     *
     * @param natPmpAnswer the answer
     */
    public void setNatPmpAnswer(@NotNull NatPmpAnswer natPmpAnswer) {
        this.natPmpAnswer = natPmpAnswer;
    }

    /**
     * Sets the result code of the answers to mapping requests of both protocols.
     *
     * @param resultCode the result code, {@code 0} for success
     */
    public void setResultCode(int resultCode) {
        this.resultCode = resultCode;
    }

    /**
     * Sets how far a new mapping's external port lies from the suggested port.
     *
     * @param portOffset the offset, {@code 0} to grant the suggested port
     */
    public void setPortOffset(int portOffset) {
        this.portOffset = portOffset;
    }

    /**
     * Sets the longest lifetime the gateway grants.
     *
     * @param maximumLifetimeSeconds the lifetime in seconds
     */
    public void setMaximumLifetimeSeconds(int maximumLifetimeSeconds) {
        this.maximumLifetimeSeconds = maximumLifetimeSeconds;
    }

    /**
     * @return the number of datagrams the gateway received, searches and resends included
     */
    public int getDatagramCount() {
        return this.datagramCount;
    }

    /**
     * Lists the requested lifetimes of the mapping requests of a protocol, in the order they arrived, without resends: a release asks for
     * {@code 0}.
     *
     * @param protocol {@link MappingProtocol#PCP} or {@link MappingProtocol#NAT_PMP}
     * @return the lifetimes in seconds
     */
    public @NotNull List<@NotNull Integer> getRequestedLifetimes(@NotNull MappingProtocol protocol) {
        synchronized (this.lifetimes) {
            return List.copyOf(this.lifetimes.getOrDefault(protocol, List.of()));
        }
    }

    /**
     * Describes the recorded mapping requests, for failure messages: the requested lifetimes of each protocol and the number of resent
     * datagrams.
     *
     * @return the description, such as {@code PCP [3600, 0], NAT-PMP [], 1 resent}
     */
    public @NotNull String describeRequests() {
        StringJoiner described = new StringJoiner(", ");

        synchronized (this.lifetimes) {
            for (MappingProtocol protocol : List.of(MappingProtocol.PCP, MappingProtocol.NAT_PMP)) {
                described.add(protocol.getName() + " " + this.lifetimes.getOrDefault(protocol, List.of()));
            }

            described.add(this.resentCount + " resent");
        }

        return described.toString();
    }

    /**
     * Waits until the requested lifetimes of a protocol meet a condition, checking them again at each mapping request the gateway records.
     *
     * @param protocol  {@link MappingProtocol#PCP} or {@link MappingProtocol#NAT_PMP}
     * @param condition the condition on the lifetimes ({@link #getRequestedLifetimes})
     * @param millis    the longest wait in milliseconds
     * @return {@code true} if the lifetimes met the condition in time, {@code false} otherwise
     * @throws InterruptedException if the wait is interrupted
     */
    public boolean awaitRequestedLifetimes(@NotNull MappingProtocol protocol, @NotNull Predicate<@NotNull List<@NotNull Integer>> condition,
                                           long millis) throws InterruptedException {
        long deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(millis);

        synchronized (this.lifetimes) {
            while (!condition.test(this.getRequestedLifetimes(protocol))) {
                long remainingMillis = TimeUnit.NANOSECONDS.toMillis(deadlineNanos - System.nanoTime());

                if (remainingMillis <= 0L) {
                    return false;
                }

                this.lifetimes.wait(remainingMillis);
            }
        }

        return true;
    }

    /**
     * Creates a {@link PortMappingConfiguration.Builder} instance that asks this gateway only, with short answer times: PCP and NAT-PMP at its
     * address, and SSDP searches to its socket, which never answers them.
     *
     * @return the created {@link PortMappingConfiguration.Builder} instance
     */
    public @NotNull PortMappingConfiguration.Builder createConfiguration() {
        return new PortMappingConfiguration.Builder().setGateways(List.of(this.getAddress()))
                                                     .setSearchAddress(this.getAddress())
                                                     .setAnswerMillis(ANSWER_MILLIS);
    }


    private void run() {
        byte[] buffer = new byte[BUFFER_LENGTH];

        while (!this.closed) {
            DatagramPacket packet = new DatagramPacket(buffer, buffer.length);

            try {
                this.socket.receive(packet);
            } catch (SocketTimeoutException exception) {
                continue;
            } catch (IOException exception) {
                return;
            }

            this.datagramCount++;

            long arrivalNanos = System.nanoTime();
            byte[] request = Arrays.copyOf(buffer, packet.getLength());
            byte[] answer = this.answer(ByteBuffer.wrap(request), this.isResent(packet.getSocketAddress(), request, arrivalNanos));

            if (answer == null) {
                continue;
            }

            try {
                this.socket.send(new DatagramPacket(answer, answer.length, packet.getSocketAddress()));
            } catch (IOException exception) {
                return;
            }
        }
    }

    /**
     * Tells whether a datagram resends its sender's previous datagram in the same exchange, and remembers it and its arrival time as that
     * sender's previous datagram.
     *
     * @param sender       the sender's address
     * @param datagram     the datagram
     * @param arrivalNanos the arrival time of the datagram, from {@link System#nanoTime()}
     * @return {@code true} if the datagram equals the sender's previous datagram and arrived within {@value #ANSWER_MILLIS} milliseconds of
     *         it, {@code false} otherwise
     */
    private boolean isResent(@NotNull SocketAddress sender, byte @NotNull [] datagram, long arrivalNanos) {
        synchronized (this.lifetimes) {
            byte[] previous = this.previousDatagrams.put(sender, datagram);
            Long previousNanos = this.previousArrivalNanos.put(sender, arrivalNanos);
            boolean resent = Arrays.equals(previous, datagram) && previousNanos != null
                             && arrivalNanos - previousNanos <= TimeUnit.MILLISECONDS.toNanos(ANSWER_MILLIS);

            if (resent) {
                this.resentCount++;
            }

            return resent;
        }
    }

    private byte @Nullable [] answer(@NotNull ByteBuffer request, boolean resent) {
        if (request.limit() < 2 || request.get(0) == SEARCH_FIRST_BYTE) {
            return null;
        }

        int version = request.get(0) & BYTE_MASK;
        int opcode = request.get(1) & OPCODE_MASK;

        if (version == PCP_VERSION && request.limit() >= PCP_HEADER_LENGTH) {
            return switch (this.pcpAnswer) {
                case MAPPING -> this.answerPcp(request, opcode, resent);
                case NAT_PMP_ONLY -> ByteBuffer.allocate(NAT_PMP_UNSUPPORTED_LENGTH).put((byte) NAT_PMP_VERSION).put((byte) (RESPONSE_BIT | opcode))
                                               .putShort((short) UNSUPPORTED_VERSION).putInt(EPOCH_SECONDS).array();
                case OLD_VERSION -> this.createPcpHeader(OLD_PCP_VERSION, opcode, UNSUPPORTED_VERSION, 0).array();
                case SILENT -> null;
            };
        }

        if (version == NAT_PMP_VERSION) {
            return switch (this.natPmpAnswer) {
                case MAPPING -> this.answerNatPmp(request, opcode, resent);
                case PCP_ONLY -> this.createPcpHeader(PCP_VERSION, opcode, UNSUPPORTED_VERSION, 0).array();
                case SILENT -> null;
            };
        }

        return null;
    }

    private @NotNull ByteBuffer createPcpHeader(int version, int opcode, int result, int lifetimeSeconds) {
        ByteBuffer answer = ByteBuffer.allocate(opcode == PCP_MAP ? PCP_HEADER_LENGTH + PCP_MAP_LENGTH : PCP_HEADER_LENGTH);

        answer.put((byte) version).put((byte) (RESPONSE_BIT | opcode)).put((byte) 0).put((byte) result);
        answer.putInt(lifetimeSeconds).putInt(EPOCH_SECONDS);
        answer.position(PCP_HEADER_LENGTH);

        return answer;
    }

    private byte @Nullable [] answerPcp(@NotNull ByteBuffer request, int opcode, boolean resent) {
        if (opcode == PCP_ANNOUNCE) {
            return this.createPcpHeader(PCP_VERSION, PCP_ANNOUNCE, 0, 0).array();
        }

        if (opcode != PCP_MAP || request.limit() < PCP_HEADER_LENGTH + PCP_MAP_LENGTH) {
            return null;
        }

        int lifetime = request.getInt(LIFETIME_OFFSET);
        int internalPort = request.getShort(PCP_INTERNAL_PORT_OFFSET) & PORT_MASK;
        int suggestedPort = request.getShort(PCP_SUGGESTED_PORT_OFFSET) & PORT_MASK;
        int result = this.resultCode;
        int assignedPort = result == 0 ? this.assign(MappingProtocol.PCP, internalPort, suggestedPort, lifetime, resent) : 0;
        ByteBuffer answer = this.createPcpHeader(PCP_VERSION, PCP_MAP, result, Math.min(lifetime, this.maximumLifetimeSeconds));
        byte[] address = new byte[PCP_ADDRESS_LENGTH];

        address[PCP_IPV4_MARK_OFFSET]     = (byte) BYTE_MASK;
        address[PCP_IPV4_MARK_OFFSET + 1] = (byte) BYTE_MASK;
        System.arraycopy(this.externalAddress.getAddress(), 0, address, PCP_IPV4_OFFSET, Integer.BYTES);

        answer.put(request.array(), PCP_HEADER_LENGTH, PCP_NONCE_LENGTH);
        answer.put(request.get(PCP_HEADER_LENGTH + PCP_NONCE_LENGTH)).put(new byte[PCP_RESERVED_LENGTH]);
        answer.putShort((short) internalPort).putShort((short) assignedPort).put(address);

        return answer.array();
    }

    private byte @Nullable [] answerNatPmp(@NotNull ByteBuffer request, int opcode, boolean resent) {
        if (opcode == NAT_PMP_EXTERNAL_ADDRESS) {
            return ByteBuffer.allocate(NAT_PMP_EXTERNAL_ADDRESS_LENGTH).put((byte) NAT_PMP_VERSION).put((byte) RESPONSE_BIT).putShort((short) 0)
                             .putInt(EPOCH_SECONDS).put(this.externalAddress.getAddress()).array();
        }

        if (opcode != NAT_PMP_MAP_UDP || request.limit() < NAT_PMP_MAP_LENGTH) {
            return null;
        }

        int internalPort = request.getShort(NAT_PMP_INTERNAL_PORT_OFFSET) & PORT_MASK;
        int suggestedPort = request.getShort(NAT_PMP_SUGGESTED_PORT_OFFSET) & PORT_MASK;
        int lifetime = request.getInt(NAT_PMP_LIFETIME_OFFSET);
        int result = this.resultCode;
        int assignedPort = result == 0 ? this.assign(MappingProtocol.NAT_PMP, internalPort, suggestedPort, lifetime, resent) : 0;

        return ByteBuffer.allocate(NAT_PMP_MAP_ANSWER_LENGTH).put((byte) NAT_PMP_VERSION).put((byte) (RESPONSE_BIT | NAT_PMP_MAP_UDP))
                         .putShort((short) result).putInt(EPOCH_SECONDS).putShort((short) internalPort).putShort((short) assignedPort)
                         .putInt(Math.min(lifetime, this.maximumLifetimeSeconds)).array();
    }

    /**
     * Records a mapping request that is not a resend, wakes the threads that wait for the requests, and grants its external port: the port of
     * the mapping the internal port holds, else the suggested port (the internal port for none) moved by the port offset; lifetime {@code 0}
     * deletes the mapping.
     *
     * @param protocol      the protocol of the request
     * @param internalPort  the requested internal port
     * @param suggestedPort the suggested external port, {@code 0} for none
     * @param lifetime      the requested lifetime in seconds
     * @param resent        whether the request resends the sender's previous one
     * @return the granted external port
     */
    private int assign(@NotNull MappingProtocol protocol, int internalPort, int suggestedPort, int lifetime, boolean resent) {
        synchronized (this.lifetimes) {
            if (!resent) {
                this.lifetimes.computeIfAbsent(protocol, key -> new ArrayList<>()).add(lifetime);
                this.lifetimes.notifyAll();
            }

            if (lifetime == 0) {
                this.externalPorts.remove(internalPort);

                return suggestedPort;
            }

            return this.externalPorts.computeIfAbsent(internalPort, key -> (suggestedPort == 0 ? internalPort : suggestedPort) + this.portOffset);
        }
    }


    /**
     * Stops the gateway's thread and closes its socket.
     */
    @Override
    public void close() {
        this.closed = true;
        this.socket.close();

        try {
            this.thread.join();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }
}
