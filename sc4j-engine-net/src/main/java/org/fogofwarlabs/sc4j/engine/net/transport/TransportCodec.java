package org.fogofwarlabs.sc4j.engine.net.transport;

import org.fogofwarlabs.sc4j.engine.lockstep.DepartureKind;
import org.fogofwarlabs.sc4j.engine.lockstep.DepartureReason;
import org.fogofwarlabs.sc4j.engine.lockstep.DropReport;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.BitSet;

/**
 * Writes and reads the datagrams of a {@link DatagramLockstepTransport} (the wire format is documented there): the header of every message,
 * the drop report's body and the peer numbers of the participants. Every message is written into the codec's one send buffer, so sending
 * allocates nothing.
 */
final class TransportCodec {
    static final int HEADER_LENGTH = 10;
    static final int TURN_HEADER_LENGTH = HEADER_LENGTH + 10;
    static final int DROP_REPORT_LENGTH = HEADER_LENGTH + 21;
    static final int INPUTS_HEADER_LENGTH = HEADER_LENGTH + 30;
    static final int INPUT_LENGTH_BYTES = Short.BYTES;

    static final int MAXIMUM_WIRE_NUMBER = 0xFFFF;
    /**
     * The echo time of an inputs datagram whose sender received none from the receiver yet.
     */
    static final int NO_ECHO = -1;

    /**
     * The wire code of a drop report's departure of a dropped participant.
     */
    private static final int DROPPED_CODE = 0;
    /**
     * The wire code of a drop report's departure of a participant that left.
     */
    private static final int LEFT_CODE = 1;

    /**
     * Names the messages of the transport by their type byte.
     */
    enum MessageType {
        TURN(1),
        ACKNOWLEDGEMENT(2),
        DEPARTURE(3),
        DEPARTURE_ACKNOWLEDGEMENT(4),
        DROP_REPORT(5),
        INPUTS(6);

        private static @Nullable MessageType find(int code) {
            for (MessageType type : values()) {
                if (type.code == code) {
                    return type;
                }
            }

            return null;
        }


        private final int code;

        MessageType(int code) {
            this.code = code;
        }
    }

    private final int sessionId;

    private final int @NotNull [] numbers;
    private final int @NotNull [] indexByNumber;
    private final int localIndex;

    private final @NotNull ByteBuffer sendBuffer;

    /**
     * Creates a {@link TransportCodec} instance.
     *
     * @param sessionId             the session id
     * @param numbers               the peer number of every participant by index, each at most {@value #MAXIMUM_WIRE_NUMBER}
     * @param localIndex            the index of the local participant, the sender of every datagram
     * @param maximumDatagramLength the longest datagram of the link
     */
    TransportCodec(int sessionId, int @NotNull [] numbers, int localIndex, int maximumDatagramLength) {
        int highest = 0;

        for (int number : numbers) {
            highest = Math.max(highest, number);
        }

        this.sessionId = sessionId;

        this.numbers       = numbers.clone();
        this.indexByNumber = new int[highest + 1];
        this.localIndex    = localIndex;

        this.sendBuffer = ByteBuffer.allocate(maximumDatagramLength);

        Arrays.fill(this.indexByNumber, -1);

        for (int index = 0; index < numbers.length; index++) {
            this.indexByNumber[numbers[index]] = index;
        }
    }

    /**
     * @param index the index of a participant
     * @return the participant's peer number
     */
    int getNumber(int index) {
        return this.numbers[index];
    }

    /**
     * @param number a peer number of the wire
     * @return the index of the participant with the number, or {@code -1} if none has it
     */
    int findIndex(int number) {
        return number < this.indexByNumber.length ? this.indexByNumber[number] : -1;
    }


    /**
     * Starts a datagram in the send buffer: its header with the local participant as the sender.
     *
     * @param type the message type
     * @return the send buffer after the header
     */
    @NotNull ByteBuffer begin(@NotNull MessageType type) {
        return this.sendBuffer.clear().putShort((short) DatagramLockstepTransport.MAGIC).put((byte) DatagramLockstepTransport.PROTOCOL_VERSION)
                              .put((byte) type.code).putInt(this.sessionId).putShort((short) this.numbers[this.localIndex]);
    }

    /**
     * Reads the header of a datagram up to the sender's peer number.
     *
     * @param datagram the datagram, from its position
     * @return the message type, or {@code null} if the datagram is not a message of the session
     */
    @Nullable MessageType readType(@NotNull ByteBuffer datagram) {
        if (datagram.remaining() < HEADER_LENGTH || Short.toUnsignedInt(datagram.getShort()) != DatagramLockstepTransport.MAGIC ||
            Byte.toUnsignedInt(datagram.get()) != DatagramLockstepTransport.PROTOCOL_VERSION) {
            return null;
        }

        MessageType type = MessageType.find(Byte.toUnsignedInt(datagram.get()));

        return datagram.getInt() == this.sessionId ? type : null;
    }

    /**
     * Writes a drop report datagram.
     *
     * @param dropped the index of the dropped participant
     * @param report  the report
     * @return the datagram, ready to send
     */
    @NotNull ByteBuffer writeDropReport(int dropped, @NotNull DropReport report) {
        BitSet departed = report.getDepartedSet();
        ByteBuffer datagram = this.begin(MessageType.DROP_REPORT);
        boolean left = report.getKind() == DepartureKind.LEFT;

        datagram.putShort((short) this.numbers[dropped]).putInt(report.getHeldTurns()).putInt(report.getDropCount()).putInt(report.getLastTurns())
                .put((byte) (left ? LEFT_CODE : DROPPED_CODE)).putInt(report.getReason().getCode()).putShort((short) departed.cardinality());

        for (int index = departed.nextSetBit(0); index >= 0; index = departed.nextSetBit(index + 1)) {
            datagram.putShort((short) this.numbers[index]);
        }

        return datagram.flip();
    }

    /**
     * Reads a drop report after the header and the sender.
     *
     * @param datagram the datagram, after the sender's peer number
     * @param report   the report that takes the values
     * @return the index of the dropped participant, or {@code -1} if the report names an unknown participant or an unknown departure
     */
    int readDropReport(@NotNull ByteBuffer datagram, @NotNull DropReport report) {
        int dropped = this.findIndex(Short.toUnsignedInt(datagram.getShort()));
        int held = datagram.getInt();
        int dropCount = datagram.getInt();
        int lastTurns = datagram.getInt();
        int kindCode = Byte.toUnsignedInt(datagram.get());
        DepartureReason reason = DepartureReason.of(datagram.getInt());
        int departedCount = Short.toUnsignedInt(datagram.getShort());

        if (kindCode != DROPPED_CODE && kindCode != LEFT_CODE) {
            return -1;
        }

        report.set(held, dropCount, lastTurns, kindCode == LEFT_CODE ? DepartureKind.LEFT : DepartureKind.DROPPED, reason);

        for (int count = 0; count < departedCount; count++) {
            int departed = this.findIndex(Short.toUnsignedInt(datagram.getShort()));

            if (departed < 0) {
                return -1;
            }

            report.getDepartedSet().set(departed);
        }

        return dropped;
    }
}
