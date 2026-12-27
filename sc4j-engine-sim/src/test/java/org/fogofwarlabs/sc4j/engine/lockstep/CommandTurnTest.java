package org.fogofwarlabs.sc4j.engine.lockstep;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.command.*;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.session.DepartureCommand;
import org.fogofwarlabs.sc4j.engine.session.DepartureCommandType;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests the engine turn format: writing, decoding, refusal of invalid turns and of departures, reuse and command comparison.
 */
final class CommandTurnTest {
    private static final int NOTE_ID = 1;
    private static final int CHECKED_NOTE_ID = 0;

    private static final int FRAME = 48;
    private static final long HASH = 0x0123_4567_89AB_CDEFL;

    /**
     * A test command type: a note with an int value.
     */
    private static final class NoteType implements CommandType<Integer> {
        @Override
        public int getId() {
            return NOTE_ID;
        }

        @Override
        public @NotNull Integer read(@NotNull CommandInput input) throws IOException {
            return input.readInt();
        }

        @Override
        public void write(@NotNull Integer command, @NotNull CommandOutput output) {
            output.writeInt(command);
        }

        @Override
        public void execute(@NotNull Game game, @NotNull Player player, @NotNull Integer command) {
        }
    }

    /**
     * A test command type whose read refuses a negative note when it builds the command.
     */
    private static final class CheckedNoteType implements CommandType<Integer> {
        @Override
        public int getId() {
            return CHECKED_NOTE_ID;
        }

        @Override
        public @NotNull Integer read(@NotNull CommandInput input) throws IOException {
            int note = input.readInt();

            if (note < 0) {
                throw Exceptions.newIllegalArgumentException("Invalid note: {0}", note);
            }

            return note;
        }

        @Override
        public void write(@NotNull Integer command, @NotNull CommandOutput output) {
            output.writeInt(command);
        }

        @Override
        public void execute(@NotNull Game game, @NotNull Player player, @NotNull Integer command) {
            throw Exceptions.newIllegalStateException("A refused command executes.");
        }
    }

    /**
     * Logs the submitted notes with their player.
     */
    private static final class LogSink implements CommandSink {
        private final @NotNull List<String> log;

        private LogSink() {
            this.log = new ArrayList<>();
        }

        @Override
        public <C> void submit(@NotNull Player player, @NotNull CommandType<C> type, @NotNull C command) {
            this.log.add(player.getIndex() + ":" + command);
        }
    }

    private final @NotNull NoteType notes;
    private final @NotNull CommandRegistry<CommandType<?>> registry;

    private final @NotNull Player player;
    private final @NotNull LockstepPeer peer;

    CommandTurnTest() {
        this.notes    = new NoteType();
        this.registry = new CommandRegistry<>(NOTE_ID + 1);

        this.player = new Player(2);
        this.peer   = new LockstepPeer(5);

        this.registry.register(this.notes);
        this.registry.freeze();
    }

    @Test
    void read_should_decode_the_commands_and_the_state_hash_a_writer_wrote() throws IOException {
        CommandTurnWriter writer = new CommandTurnWriter(this.player);
        LogSink sink = new LogSink();

        writer.submit(this.player, this.notes, 7);
        writer.submit(this.player, this.notes, -3);
        writer.setStateHash(FRAME, HASH);

        CommandTurn tick = CommandTurn.read(new PeerTurn(this.peer, writer.takeTurn()), this.player, this.registry);
        CommandTurn empty = CommandTurn.read(new PeerTurn(this.peer, writer.takeTurn()), this.player, this.registry);

        tick.submitTo(sink);

        Assertions.assertEquals(List.of("2:7", "2:-3"), sink.log);
        Assertions.assertTrue(tick.hasStateHash());
        Assertions.assertEquals(FRAME, tick.getHashTick());
        Assertions.assertEquals(HASH, tick.getStateHash());
        Assertions.assertEquals(0, empty.getCommandCount());
        Assertions.assertEquals(0, writer.getQueuedCount());
    }

    @Test
    void read_should_refuse_unknown_ids_observer_commands_and_truncated_turns() {
        CommandTurnWriter writer = new CommandTurnWriter(this.player);

        writer.submit(this.player, this.notes, 1);

        byte[] turn = writer.takeTurn();
        byte[] unknown = turn.clone();
        byte[] truncated = new byte[turn.length - 1];

        // The type id of the first command follows the flags byte and the command count.
        unknown[1 + Short.BYTES] = 0;
        System.arraycopy(turn, 0, truncated, 0, truncated.length);

        Assertions.assertThrows(IOException.class, () -> CommandTurn.read(new PeerTurn(this.peer, unknown), this.player, this.registry));
        Assertions.assertThrows(IOException.class, () -> CommandTurn.read(new PeerTurn(this.peer, turn), null, this.registry));
        Assertions.assertThrows(IOException.class, () -> CommandTurn.read(new PeerTurn(this.peer, truncated), this.player, this.registry));
    }

    @Test
    void read_should_refuse_a_departure_a_participant_sent() {
        CommandTurnWriter writer = new CommandTurnWriter(this.player);

        writer.submit(this.player, this.notes, 1);

        byte[] turn = writer.takeTurn();

        // The type id of the first command follows the flags byte and the command count.
        turn[1 + Short.BYTES]     = (byte) DepartureCommandType.ID;
        turn[1 + Short.BYTES + 1] = (byte) (DepartureCommandType.ID >>> Byte.SIZE);

        Assertions.assertThrows(IOException.class, () -> CommandTurn.read(new PeerTurn(this.peer, turn), this.player, this.registry));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new CommandRegistry<>(CommandRegistry.MAXIMUM_ID_COUNT + 1),
                                "no registry holds the id of the departure");
    }

    @Test
    void read_should_refuse_a_command_its_type_fails_to_read_and_keep_none_of_the_turn() throws IOException {
        CommandRegistry<CommandType<?>> checked = new CommandRegistry<>(CHECKED_NOTE_ID + 1);
        CheckedNoteType type = new CheckedNoteType();
        CommandTurnWriter writer = new CommandTurnWriter(this.player);
        CommandTurn turn = new CommandTurn(this.peer, this.player);
        LogSink sink = new LogSink();

        checked.register(type);
        checked.freeze();
        writer.submit(this.player, type, 1);
        writer.submit(this.player, type, -1);

        byte[] malformed = writer.takeTurn();
        IOException refused = Assertions.assertThrows(IOException.class, () -> turn.read(malformed, checked));

        turn.submitTo(sink);

        Assertions.assertTrue(refused.getMessage().contains(this.peer.toString()), "the refusal names the sender");
        Assertions.assertEquals(0, turn.getCommandCount(), "a refused turn keeps no command");
        Assertions.assertEquals(List.of(), sink.log);
    }

    @Test
    void read_should_reuse_the_turn_and_compare_commands_without_the_state_hash() throws IOException {
        CommandTurnWriter writer = new CommandTurnWriter(this.player);
        CommandTurn turn = new CommandTurn(this.peer, this.player);
        CommandTurn copy = new CommandTurn(this.peer, this.player);
        LogSink sink = new LogSink();

        writer.submit(this.player, this.notes, 4);

        byte[] withoutHash = writer.takeTurn();

        writer.submit(this.player, this.notes, 4);
        writer.setStateHash(FRAME, HASH);

        byte[] withHash = writer.takeTurn();

        turn.read(withoutHash, this.registry);
        copy.copyFrom(turn);

        Assertions.assertTrue(turn.hasSameCommands(withHash), "the state hash does not count");
        Assertions.assertFalse(turn.hasSameCommands(writer.takeTurn()), "a turn without the command differs");

        turn.read(withHash, this.registry);
        turn.submitTo(sink);
        copy.submitTo(sink);

        Assertions.assertTrue(turn.hasStateHash());
        Assertions.assertTrue(turn.hasSameCommands(copy));
        Assertions.assertEquals(List.of("2:4", "2:4"), sink.log);

        turn.clear();

        Assertions.assertEquals(0, turn.getCommandCount());
        Assertions.assertFalse(turn.hasStateHash());
        Assertions.assertThrows(IllegalArgumentException.class, () -> turn.copyFrom(new CommandTurn(new LockstepPeer(1), this.player)));
    }

    @Test
    void submit_should_refuse_a_player_the_local_participant_does_not_play() {
        CommandTurnWriter writer = new CommandTurnWriter(this.player);
        CommandTurnWriter observer = new CommandTurnWriter(null);

        Assertions.assertThrows(IllegalArgumentException.class, () -> writer.submit(new Player(3), this.notes, 1));
        Assertions.assertThrows(IllegalArgumentException.class, () -> observer.submit(this.player, this.notes, 1));
    }

    @Test
    void submit_should_refuse_a_departure() {
        CommandTurnWriter writer = new CommandTurnWriter(this.player);

        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> writer.submit(this.player, DepartureCommandType.INSTANCE, DepartureCommand.INSTANCE));
        Assertions.assertEquals(0, writer.getQueuedCount());
    }
}
