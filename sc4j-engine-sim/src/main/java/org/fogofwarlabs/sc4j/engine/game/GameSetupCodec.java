package org.fogofwarlabs.sc4j.engine.game;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.pool.PoolCapacities;
import org.fogofwarlabs.sc4j.engine.pool.PoolCapacityKey;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.List;

/**
 * Writes and reads a {@link GameSetup} in the engine's wire form: the map reference, the player slots and the player count, the seed, the
 * options and the pool capacities. Factions are written by their content id, options by their position in the codec's options, which every
 * machine of a mod builds in the same order; option values are {@link Integer}, {@link Long}, {@link Boolean} or {@link String} objects. The map
 * reference and the faction also have their own wire forms ({@link #writeMap}, {@link #writeFaction}).
 * <p>
 * Wire format ({@link DataOutput}, big-endian): the map name (modified UTF-8), the map size (eight bytes), the map digest (its length in four
 * bytes, then its bytes), the number of slots (one byte) and per player its slot index (four bytes), controller kind ({@link ControllerKind}
 * position, one byte), team number ({@link Team#getNumber()}) and colour index (four bytes each) and its faction ({@link #writeFaction}); the
 * player count (four bytes); the seed (eight bytes); the option count (two bytes) and per option its position (two bytes), its value kind (one
 * byte: {@code 1} integer, {@code 2} long, {@code 3} boolean, {@code 4} string) and its value; then the number of pool capacities the setup
 * sets (two bytes) and per pool capacity its position in the codec's pool capacity keys (two bytes) and its value (four bytes).
 */
public final class GameSetupCodec {
    private static final int MAXIMUM_DIGEST_LENGTH = 1 << 24;
    private static final int MAXIMUM_PLAYERS = 0xFF;
    private static final int MAXIMUM_OPTIONS = 0xFFFF;
    private static final int MAXIMUM_POOL_CAPACITIES = 0xFFFF;

    /**
     * The wire form of no faction: an empty content id.
     */
    private static final @NotNull String NO_FACTION = "";

    private static final int INTEGER_VALUE = 1;
    private static final int LONG_VALUE = 2;
    private static final int BOOLEAN_VALUE = 3;
    private static final int STRING_VALUE = 4;

    private final @NotNull List<@NotNull Faction> factions;
    private final @NotNull List<@NotNull GameOption<?>> options;
    private final @NotNull List<@NotNull PoolCapacityKey> poolCapacityKeys;

    /**
     * Creates a {@link GameSetupCodec} instance for setups that replace no pool capacity.
     *
     * @param factions the factions a player slot may name; copied
     * @param options  the options a setup may set, in the mod's order; copied
     */
    public GameSetupCodec(@NotNull List<@NotNull Faction> factions, @NotNull List<@NotNull GameOption<?>> options) {
        this(factions, options, List.of());
    }

    /**
     * Creates a {@link GameSetupCodec} instance.
     *
     * @param factions         the factions a player slot may name; copied
     * @param options          the options a setup may set, in the mod's order; copied
     * @param poolCapacityKeys the pool capacities a setup may set, in the mod's order ({@link GameDefinition#getPoolCapacityKeys()}); copied
     */
    public GameSetupCodec(@NotNull List<@NotNull Faction> factions, @NotNull List<@NotNull GameOption<?>> options,
                          @NotNull List<@NotNull PoolCapacityKey> poolCapacityKeys) {
        this.factions         = List.copyOf(factions);
        this.options          = List.copyOf(options);
        this.poolCapacityKeys = List.copyOf(poolCapacityKeys);
    }

    /**
     * Writes a map reference in the wire form: the map name (modified UTF-8), the map size (eight bytes), then the digest's length (four bytes)
     * and bytes.
     *
     * @param map    the map reference
     * @param output the output
     * @throws IOException              if the output cannot be written
     * @throws IllegalArgumentException if the digest is longer than the wire form takes
     */
    public void writeMap(@NotNull MapReference map, @NotNull DataOutput output) throws IOException {
        byte[] digest = map.getDigest();

        if (digest.length > MAXIMUM_DIGEST_LENGTH) {
            throw Exceptions.newIllegalArgumentException("The map {0} has a digest of {1} bytes.", map.getName(), digest.length);
        }

        output.writeUTF(map.getName());
        output.writeLong(map.getSize());
        output.writeInt(digest.length);
        output.write(digest);
    }

    /**
     * Reads a map reference in the wire form.
     *
     * @param input the input
     * @return the created {@link MapReference} instance
     * @throws IOException if the input ends early, the map size is negative or the digest length is invalid
     */
    public @NotNull MapReference readMap(@NotNull DataInput input) throws IOException {
        String mapName = input.readUTF();
        long mapSize = input.readLong();

        if (mapSize < 0L) {
            throw Exceptions.newIOException("Invalid map size of the map {0}: {1}", mapName, mapSize);
        }

        int digestLength = input.readInt();

        if (digestLength < 0 || digestLength > MAXIMUM_DIGEST_LENGTH) {
            throw Exceptions.newIOException("Invalid map digest length of the map {0}: {1}", mapName, digestLength);
        }

        byte[] digest = new byte[digestLength];

        input.readFully(digest);

        return new MapReference(mapName, mapSize, digest);
    }

    /**
     * Writes a faction in the wire form: its content id (modified UTF-8), empty for none.
     *
     * @param faction the faction, or {@code null} for none
     * @param output  the output
     * @throws IOException              if the output cannot be written
     * @throws IllegalArgumentException if the codec does not know the faction
     */
    public void writeFaction(@Nullable Faction faction, @NotNull DataOutput output) throws IOException {
        if (faction != null && !this.factions.contains(faction)) {
            throw Exceptions.newIllegalArgumentException("The setup codec does not know the faction {0}.", faction);
        }

        output.writeUTF(faction != null ? faction.getId().toString() : NO_FACTION);
    }

    /**
     * Reads a faction in the wire form.
     *
     * @param input the input
     * @return the faction, or {@code null} for none
     * @throws IOException if the input ends early or names no faction of the codec
     */
    public @Nullable Faction readFaction(@NotNull DataInput input) throws IOException {
        String id = input.readUTF();

        if (id.equals(NO_FACTION)) {
            return null;
        }

        for (Faction faction : this.factions) {
            if (faction.getId().toString().equals(id)) {
                return faction;
            }
        }

        throw Exceptions.newIOException("Unknown faction: {0}", id);
    }

    /**
     * Writes a setup in the wire form.
     *
     * @param setup  the setup
     * @param output the output
     * @throws IOException              if the output cannot be written
     * @throws IllegalArgumentException if the setup has more players, options or pool capacities than the wire form takes, or names a faction, an option, an option value or a pool capacity the codec cannot write
     */
    public void write(@NotNull GameSetup setup, @NotNull DataOutput output) throws IOException {
        List<PlayerSlot> players = setup.getPlayers();
        GameOptions options = setup.getOptions();
        PoolCapacities poolCapacities = setup.getPoolCapacities();

        if (players.size() > MAXIMUM_PLAYERS) {
            throw Exceptions.newIllegalArgumentException("The setup has {0} players.", players.size());
        }

        if (poolCapacities.getCount() > MAXIMUM_POOL_CAPACITIES) {
            throw Exceptions.newIllegalArgumentException("The setup has {0} pool capacities.", poolCapacities.getCount());
        }

        for (PlayerSlot player : players) {
            Faction faction = player.findFaction();

            if (faction != null && !this.factions.contains(faction)) {
                throw Exceptions.newIllegalArgumentException("The setup codec does not know the faction {0}.", faction);
            }
        }

        for (int index = 0; index < poolCapacities.getCount(); index++) {
            int position = this.poolCapacityKeys.indexOf(poolCapacities.getKey(index));

            if (position < 0 || position > MAXIMUM_POOL_CAPACITIES) {
                throw Exceptions.newIllegalArgumentException("The setup codec does not know the pool capacity {0}.", poolCapacities.getKey(index));
            }
        }

        this.writeMap(setup.getMap(), output);
        output.writeByte(players.size());

        for (PlayerSlot player : players) {
            output.writeInt(player.getSlotIndex());
            output.writeByte(player.getControllerKind().ordinal());
            output.writeInt(player.getTeam().getNumber());
            output.writeInt(player.getColorIndex());
            this.writeFaction(player.findFaction(), output);
        }

        output.writeInt(setup.getPlayerCount());
        output.writeLong(setup.getSeed());
        this.writeOptions(options, output);
        output.writeShort(poolCapacities.getCount());

        for (int index = 0; index < poolCapacities.getCount(); index++) {
            output.writeShort(this.poolCapacityKeys.indexOf(poolCapacities.getKey(index)));
            output.writeInt(poolCapacities.getValue(index));
        }
    }

    /**
     * Reads a setup in the wire form.
     *
     * @param input the input
     * @return the created {@link GameSetup} instance
     * @throws IOException if the input ends early or holds no setup of the wire form with the codec's factions and options
     */
    public @NotNull GameSetup read(@NotNull DataInput input) throws IOException {
        MapReference map = this.readMap(input);
        String mapName = map.getName();
        GameSetup.Builder builder = new GameSetup.Builder(map);
        int slotCount = input.readUnsignedByte();
        ControllerKind[] kinds = ControllerKind.values();

        try {
            for (int index = 0; index < slotCount; index++) {
                int slotIndex = input.readInt();
                int kind = input.readUnsignedByte();
                Team team = Team.of(input.readInt());
                int colorIndex = input.readInt();
                Faction faction = this.readFaction(input);

                if (kind >= kinds.length) {
                    throw Exceptions.newIOException("Invalid player slot {0} of the setup: kind {1}", slotIndex, kind);
                }

                builder.addPlayer(new PlayerSlot(slotIndex, kinds[kind], team, colorIndex, faction));
            }

            int playerCount = input.readInt();

            if (playerCount > 0) {
                builder.setPlayerCount(playerCount);
            }

            builder.setSeed(input.readLong());
            builder.setOptions(this.readOptions(input));
            builder.setPoolCapacities(this.readPoolCapacities(input));
        } catch (IllegalArgumentException exception) {
            throw Exceptions.newIOException(exception, "Invalid setup of the map {0}", mapName);
        }

        return builder.build();
    }

    private <T> void writeOption(@NotNull GameOptions options, @NotNull GameOption<T> option, @NotNull DataOutput output) throws IOException {
        int position = this.options.indexOf(option);
        Object value = options.get(option);

        if (position < 0 || position > MAXIMUM_OPTIONS) {
            throw Exceptions.newIllegalArgumentException("The setup codec does not know the option {0}.", option);
        }

        output.writeShort(position);

        switch (value) {
            case Integer number -> {
                output.writeByte(INTEGER_VALUE);
                output.writeInt(number);
            }
            case Long number -> {
                output.writeByte(LONG_VALUE);
                output.writeLong(number);
            }
            case Boolean flag -> {
                output.writeByte(BOOLEAN_VALUE);
                output.writeBoolean(flag);
            }
            case String text -> {
                output.writeByte(STRING_VALUE);
                output.writeUTF(text);
            }
            default -> throw Exceptions.newIllegalArgumentException("The value of the option {0} has no wire form.", option);
        }
    }

    /**
     * Writes option values in the wire form: the option count (two bytes) and per option its position (two bytes), its value kind (one byte)
     * and its value.
     *
     * @param options the option values
     * @param output  the output
     * @throws IOException              if the output cannot be written
     * @throws IllegalArgumentException if the options are more than the wire form takes, or the codec does not know an option or cannot write its value
     */
    public void writeOptions(@NotNull GameOptions options, @NotNull DataOutput output) throws IOException {
        if (options.getCount() > MAXIMUM_OPTIONS) {
            throw Exceptions.newIllegalArgumentException("The options have {0} values.", options.getCount());
        }

        output.writeShort(options.getCount());

        for (int index = 0; index < options.getCount(); index++) {
            this.writeOption(options, options.getOption(index), output);
        }
    }

    /**
     * Reads option values in the wire form.
     *
     * @param input the input
     * @return the created {@link GameOptions} instance
     * @throws IOException if the input ends early or names an option or a value kind the codec does not know
     */
    public @NotNull GameOptions readOptions(@NotNull DataInput input) throws IOException {
        GameOptions.Builder builder = new GameOptions.Builder();
        int count = input.readUnsignedShort();

        for (int index = 0; index < count; index++) {
            int position = input.readUnsignedShort();
            int kind = input.readUnsignedByte();

            if (position >= this.options.size()) {
                throw Exceptions.newIOException("Invalid option position of the setup: {0}", position);
            }

            GameOption<?> option = this.options.get(position);
            Object value = switch (kind) {
                case INTEGER_VALUE -> input.readInt();
                case LONG_VALUE -> input.readLong();
                case BOOLEAN_VALUE -> input.readBoolean();
                case STRING_VALUE -> input.readUTF();
                default -> throw Exceptions.newIOException("Invalid value kind {0} of the option {1}", kind, option);
            };

            this.setOption(builder, option, value);
        }

        return builder.build();
    }

    private @NotNull PoolCapacities readPoolCapacities(@NotNull DataInput input) throws IOException {
        PoolCapacities.Builder builder = new PoolCapacities.Builder();
        int count = input.readUnsignedShort();

        for (int index = 0; index < count; index++) {
            int position = input.readUnsignedShort();
            int value = input.readInt();

            if (position >= this.poolCapacityKeys.size()) {
                throw Exceptions.newIOException("Invalid pool capacity position of the setup: {0}", position);
            }

            builder.set(this.poolCapacityKeys.get(position), value);
        }

        return builder.build();
    }

    private <T> void setOption(@NotNull GameOptions.Builder builder, @NotNull GameOption<T> option, @NotNull Object value) throws IOException {
        if (!option.getType().isInstance(value)) {
            throw Exceptions.newIOException("The option {0} has a value of another type: {1}", option, value);
        }

        builder.set(option, option.getType().cast(value));
    }
}
