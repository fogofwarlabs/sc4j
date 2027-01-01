package org.fogofwarlabs.sc4j.engine.net.lobby;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.game.GameOptions;
import org.fogofwarlabs.sc4j.engine.game.GameSetupCodec;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.game.Team;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.lockstep.TurnSchedule;
import org.fogofwarlabs.sc4j.engine.net.transport.PeerRoute;
import org.fogofwarlabs.sc4j.engine.session.InputMode;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.net.AddressCodec;
import org.fogofwarlabs.sc4j.net.AuthenticatedDatagramLink;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.*;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.IntFunction;

/**
 * Writes and reads the lobby messages of a room ({@link LobbyHost}, {@link LobbyGuest}): every message is framed on the stream, big-endian,
 * and starts with its type (one byte); maps, factions and options are in the wire forms of the {@link GameSetupCodec}, addresses in the
 * network's ({@link AddressCodec}), peers as their numbers (two bytes).
 *
 * @param <A> the type of the network's addresses
 */
final class LobbyCodec<A> {
    /**
     * The largest peer number, which the messages encode in two bytes.
     */
    static final int MAXIMUM_PEER_NUMBER = 0xFFFE;
    private static final int NO_MEMBER = 0xFFFF;
    private static final int NO_TEAM = 0xFFFF;

    /**
     * The most slots of a room, which the room message counts in one byte.
     */
    static final int MAXIMUM_SLOT_COUNT = 0xFF;

    private static final int MAXIMUM_RULE_VALUE = 0xFFFF;
    private static final int TURN_BASED_RULES = 0;
    private static final int TICK_STAMPED_RULES = 1;

    /**
     * Names the lobby messages by their type byte.
     */
    enum MessageType {
        GREETING(1),
        WELCOME(2),
        REFUSAL(3),
        ROOM(4),
        CHANGE(5),
        MAP_STATE(6),
        CHAT(7),
        CHAT_LINE(8),
        KICK(9),
        PARTICIPANTS(10),
        REACHED(11),
        START(12);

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

    /**
     * Writes the body of one message.
     */
    @FunctionalInterface
    interface MessageWriter {
        void write(@NotNull DataOutputStream output) throws IOException;
    }

    /**
     * Checks whether every value of session rules fits two bytes of the room message.
     *
     * @param rules the rules
     * @return {@code true} if the rules fit, {@code false} otherwise
     */
    static boolean fitsWire(@NotNull SessionRules rules) {
        TurnSchedule schedule = rules.findTurnSchedule();

        return schedule != null ? schedule.getTicksPerTurn() <= MAXIMUM_RULE_VALUE && schedule.getLatencyTurns() <= MAXIMUM_RULE_VALUE
                                : rules.getMaximumDelay() <= MAXIMUM_RULE_VALUE && rules.getMaximumRollbackTicks() <= MAXIMUM_RULE_VALUE &&
                                  rules.getHashInterval() <= MAXIMUM_RULE_VALUE;
    }

    /**
     * Writes session rules: their kind (one byte), then the turn timing of a turn-based game (two bytes each), or the maximum delay (two
     * bytes), the allowed modes (one byte, a flag per mode), the rollback depth and the hash interval (two bytes each) of a tick-stamped game.
     *
     * @param rules  the rules, which fit the wire ({@link #fitsWire})
     * @param output the output
     * @throws IOException if the output fails
     */
    static void writeRules(@NotNull SessionRules rules, @NotNull DataOutput output) throws IOException {
        TurnSchedule schedule = rules.findTurnSchedule();

        if (schedule != null) {
            output.writeByte(TURN_BASED_RULES);
            output.writeShort(schedule.getTicksPerTurn());
            output.writeShort(schedule.getLatencyTurns());

            return;
        }

        int modes = 0;

        for (InputMode mode : rules.getAllowedModes()) {
            modes |= 1 << mode.ordinal();
        }

        output.writeByte(TICK_STAMPED_RULES);
        output.writeShort(rules.getMaximumDelay());
        output.writeByte(modes);
        output.writeShort(rules.getMaximumRollbackTicks());
        output.writeShort(rules.getHashInterval());
    }

    /**
     * Reads session rules as {@link #writeRules} wrote them.
     *
     * @param input the input
     * @return the rules
     * @throws IOException if the input ends early or holds no rules
     */
    static @NotNull SessionRules readRules(@NotNull DataInput input) throws IOException {
        int kind = input.readUnsignedByte();

        try {
            if (kind == TURN_BASED_RULES) {
                return SessionRules.turnBased(new TurnSchedule(input.readUnsignedShort(), input.readUnsignedShort()));
            }

            if (kind != TICK_STAMPED_RULES) {
                throw Exceptions.newIOException("Unknown session rules {0} in the room.", kind);
            }

            int maximumDelay = input.readUnsignedShort();
            int modes = input.readUnsignedByte();
            int maximumRollbackTicks = input.readUnsignedShort();
            int hashInterval = input.readUnsignedShort();
            Set<InputMode> allowed = EnumSet.noneOf(InputMode.class);

            for (InputMode mode : InputMode.values()) {
                if ((modes & 1 << mode.ordinal()) != 0) {
                    allowed.add(mode);
                }
            }

            return SessionRules.tickStamped(maximumDelay, allowed, maximumRollbackTicks, hashInterval);
        } catch (IllegalArgumentException exception) {
            throw Exceptions.newIOException(exception, "Invalid session rules {0} in the room.", kind);
        }
    }

    /**
     * Writes a team: its number (two bytes), {@code 0xFFFF} for {@link Team#NONE}.
     *
     * @param team   the team, whose number is at most {@link RoomSlot#MAXIMUM_VALUE}
     * @param output the output
     * @throws IOException if the output fails
     */
    static void writeTeam(@NotNull Team team, @NotNull DataOutput output) throws IOException {
        output.writeShort(team == Team.NONE ? NO_TEAM : team.getNumber());
    }

    /**
     * Reads a team as {@link #writeTeam} wrote it.
     *
     * @param input the input
     * @return the team
     * @throws IOException if the input ends early
     */
    static @NotNull Team readTeam(@NotNull DataInput input) throws IOException {
        int number = input.readUnsignedShort();

        return number == NO_TEAM ? Team.NONE : Team.of(number);
    }


    private final @NotNull GameSetupCodec setupCodec;
    private final @NotNull AddressCodec<A> addressCodec;

    LobbyCodec(@NotNull GameSetupCodec setupCodec, @NotNull AddressCodec<A> addressCodec) {
        this.setupCodec   = setupCodec;
        this.addressCodec = addressCodec;
    }

    @NotNull GameSetupCodec getSetupCodec() {
        return this.setupCodec;
    }

    /**
     * Creates a message: its type, then its body.
     */
    byte @NotNull [] createMessage(@NotNull MessageType type, @NotNull MessageWriter writer) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream output = new DataOutputStream(bytes);

        output.writeByte(type.code);
        writer.write(output);

        return bytes.toByteArray();
    }

    /**
     * Reads the type of a message.
     *
     * @return the type, or {@code null} for a type this codec does not know
     */
    @Nullable MessageType readType(@NotNull DataInput input) throws IOException {
        return MessageType.find(input.readUnsignedByte());
    }

    /**
     * Writes a greeting's body: the lobby protocol version (two bytes), the guest's session identity in its wire form, its name (modified
     * UTF-8) and the digest of the password it gives (a one-byte length and the bytes).
     */
    void writeGreeting(@NotNull SessionIdentity identity, @NotNull String name, byte @NotNull [] passwordDigest, @NotNull DataOutput output) throws IOException {
        output.writeShort(JoinCheck.PROTOCOL_VERSION);
        identity.write(output);
        output.writeUTF(name);
        output.writeByte(passwordDigest.length);
        output.write(passwordDigest);
    }

    /**
     * Reads the password digest of a greeting after the guest's name.
     */
    byte @NotNull [] readPasswordDigest(@NotNull DataInput input) throws IOException {
        byte[] digest = new byte[input.readUnsignedByte()];

        input.readFully(digest);

        return digest;
    }

    /**
     * Writes the room key of a start: its length (one byte, {@code 0} for none) and its bytes.
     */
    void writeRoomKey(byte @Nullable [] roomKey, @NotNull DataOutput output) throws IOException {
        if (roomKey == null) {
            output.writeByte(0);
        } else {
            output.writeByte(roomKey.length);
            output.write(roomKey);
        }
    }

    /**
     * Reads the room key of a start.
     *
     * @throws IOException if the key is neither absent nor {@value AuthenticatedDatagramLink#KEY_LENGTH} bytes long
     */
    byte @Nullable [] readRoomKey(@NotNull DataInput input) throws IOException {
        int length = input.readUnsignedByte();

        if (length == 0) {
            return null;
        }

        if (length != AuthenticatedDatagramLink.KEY_LENGTH) {
            throw Exceptions.newIOException("Invalid room key length: {0}", length);
        }

        byte[] roomKey = new byte[length];

        input.readFully(roomKey);

        return roomKey;
    }

    /**
     * Writes a room: the map, the capacity (one byte), the session rules, the game options, the slot count (one byte) and per slot its index
     * (two bytes), its state (one byte, {@link SlotState#getCode()}), its member's peer number (two bytes, {@code 0xFFFF} for none), its team
     * ({@link #writeTeam}) and colour index (two bytes each), its faction and its slot options, then the member count (one byte) and per member
     * its peer number (two bytes), its name (modified UTF-8), its ready flag (one byte), its map state (one byte, {@link LobbyMapState#getCode()})
     * and its map progress (one byte).
     */
    void writeRoom(@NotNull RoomState room, @NotNull DataOutput output) throws IOException {
        this.setupCodec.writeMap(room.getMap(), output);
        output.writeByte(room.getCapacity());
        writeRules(room.getRules(), output);
        this.setupCodec.writeOptions(room.getOptions(), output);
        output.writeByte(room.getSlots().size());

        for (RoomSlot slot : room.getSlots()) {
            LockstepPeer member = slot.findMember();

            output.writeShort(slot.getIndex());
            output.writeByte(slot.getState().getCode());
            output.writeShort(member == null ? NO_MEMBER : member.getNumber());
            writeTeam(slot.getTeam(), output);
            output.writeShort(slot.getColorIndex());
            this.setupCodec.writeFaction(slot.findFaction(), output);
            this.setupCodec.writeOptions(slot.getOptions(), output);
        }

        output.writeByte(room.getMembers().size());

        for (RoomMember member : room.getMembers()) {
            output.writeShort(member.getPeer().getNumber());
            output.writeUTF(member.getName());
            output.writeBoolean(member.isReady());
            output.writeByte(member.getMapState().getCode());
            output.writeByte(member.getMapProgress());
        }
    }

    /**
     * Reads a room as {@link #writeRoom} wrote it.
     *
     * @param input the input
     * @param peers the participants by number, which give every number one participant
     * @return the room
     * @throws IOException if the input ends early or holds no room
     */
    @NotNull RoomState readRoom(@NotNull DataInput input, @NotNull IntFunction<@NotNull LockstepPeer> peers) throws IOException {
        MapReference map = this.setupCodec.readMap(input);
        int capacity = input.readUnsignedByte();
        SessionRules rules = readRules(input);
        GameOptions options = this.setupCodec.readOptions(input);
        int slotCount = input.readUnsignedByte();
        List<RoomSlot> slots = new ArrayList<>(slotCount);

        try {
            for (int index = 0; index < slotCount; index++) {
                int slotIndex = input.readUnsignedShort();
                SlotState state = SlotState.find(input.readUnsignedByte());
                int member = input.readUnsignedShort();
                Team team = readTeam(input);
                int colorIndex = input.readUnsignedShort();
                Faction faction = this.setupCodec.readFaction(input);
                GameOptions slotOptions = this.setupCodec.readOptions(input);

                if (state == null) {
                    throw Exceptions.newIOException("Invalid state of the slot {0}.", slotIndex);
                }

                slots.add(new RoomSlot(slotIndex, state, member == NO_MEMBER ? null : peers.apply(member), team, colorIndex, faction, slotOptions));
            }

            int memberCount = input.readUnsignedByte();
            List<RoomMember> members = new ArrayList<>(memberCount);

            for (int index = 0; index < memberCount; index++) {
                LockstepPeer peer = peers.apply(input.readUnsignedShort());
                String name = input.readUTF();
                boolean ready = input.readBoolean();
                int mapStateCode = input.readUnsignedByte();
                LobbyMapState mapState = LobbyMapState.find(mapStateCode);
                int mapProgress = input.readUnsignedByte();

                if (mapState == null) {
                    throw Exceptions.newIOException("Invalid map state of {0}: {1}", name, mapStateCode);
                }

                members.add(new RoomMember(peer, name, ready, mapState, mapProgress));
            }

            return new RoomState(map, slots, members, capacity, options, rules);
        } catch (IllegalArgumentException exception) {
            throw Exceptions.newIOException(exception, "Invalid room on the map {0}", map.getName());
        }
    }

    /**
     * Writes a change: its code (one byte), then its body.
     */
    void writeChange(@NotNull RoomChange change, @NotNull DataOutput output) throws IOException {
        output.writeByte(change.getCode());
        change.writeBody(this.setupCodec, output);
    }

    /**
     * Reads a change as {@link #writeChange} wrote it.
     *
     * @return the change, or {@code null} for a code this codec does not know
     */
    @Nullable RoomChange readChange(@NotNull DataInput input) throws IOException {
        int code = input.readUnsignedByte();

        return switch (code) {
            case RoomChange.TAKE_SLOT_CODE -> new RoomChange.TakeSlot(input.readUnsignedShort());
            case RoomChange.OBSERVE_CODE -> new RoomChange.Observe();
            case RoomChange.READY_CODE -> new RoomChange.SetReady(input.readBoolean());
            case RoomChange.FACTION_CODE -> new RoomChange.SetFaction(input.readUnsignedShort(), this.setupCodec.readFaction(input));
            case RoomChange.TEAM_CODE -> new RoomChange.SetTeam(input.readUnsignedShort(), readTeam(input));
            case RoomChange.COLOR_CODE -> new RoomChange.SetColor(input.readUnsignedShort(), input.readUnsignedShort());
            case RoomChange.SLOT_STATE_CODE -> this.readSlotState(input);
            case RoomChange.MAP_CODE -> new RoomChange.SetMap(this.setupCodec.readMap(input));
            case RoomChange.OPTIONS_CODE -> new RoomChange.SetOptions(this.setupCodec.readOptions(input));
            case RoomChange.RULES_CODE -> new RoomChange.SetRules(readRules(input));
            case RoomChange.SWAP_SLOTS_CODE -> new RoomChange.SwapSlots(input.readUnsignedShort(), input.readUnsignedShort());
            case RoomChange.SLOT_OPTIONS_CODE -> new RoomChange.SetSlotOptions(input.readUnsignedShort(), this.setupCodec.readOptions(input));
            default -> null;
        };
    }

    private @Nullable RoomChange readSlotState(@NotNull DataInput input) throws IOException {
        int slotIndex = input.readUnsignedShort();
        SlotState state = SlotState.find(input.readUnsignedByte());

        return state == null ? null : new RoomChange.SetSlotState(slotIndex, state);
    }

    /**
     * Writes routes: the count (one byte), then per route its peer number (two bytes) and its address.
     */
    void writeRoutes(@NotNull List<@NotNull PeerRoute<A>> routes, @NotNull DataOutput output) throws IOException {
        output.writeByte(routes.size());

        for (PeerRoute<A> route : routes) {
            output.writeShort(route.getPeer().getNumber());
            this.addressCodec.write(route.getAddress(), output);
        }
    }

    /**
     * Reads routes as {@link #writeRoutes} wrote them.
     */
    @NotNull List<@NotNull PeerRoute<A>> readRoutes(@NotNull DataInput input, @NotNull IntFunction<@NotNull LockstepPeer> peers) throws IOException {
        int count = input.readUnsignedByte();
        List<PeerRoute<A>> routes = new ArrayList<>(count);

        for (int index = 0; index < count; index++) {
            LockstepPeer peer = peers.apply(input.readUnsignedShort());

            routes.add(new PeerRoute<>(peer, this.addressCodec.read(input)));
        }

        return routes;
    }

    /**
     * Writes addresses: the count (one byte) and the addresses.
     */
    void writeAddresses(@NotNull List<A> addresses, @NotNull DataOutput output) throws IOException {
        output.writeByte(addresses.size());

        for (A address : addresses) {
            this.addressCodec.write(address, output);
        }
    }

    /**
     * Reads addresses as {@link #writeAddresses} wrote them.
     */
    @NotNull List<A> readAddresses(@NotNull DataInput input) throws IOException {
        int count = input.readUnsignedByte();
        List<A> addresses = new ArrayList<>(count);

        for (int index = 0; index < count; index++) {
            addresses.add(this.addressCodec.read(input));
        }

        return addresses;
    }
}
