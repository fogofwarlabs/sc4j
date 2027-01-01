package org.fogofwarlabs.sc4j.engine.net.room;

import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.net.game.PeerMessage;
import org.fogofwarlabs.sc4j.engine.net.game.PeerMessages;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomChatLine;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomMember;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Carries the chat of a running network game over the game's messages ({@link PeerMessages}) on the channel {@value #CHANNEL}: a line goes to
 * every other machine or to the member of a name, and arrives with its writer and its text ({@link RoomChatLine}). A line is cut to
 * {@value #MAXIMUM_TEXT_LENGTH} code points; after this machine left the game a line goes nowhere.
 */
public final class GameChat {
    /**
     * The channel of the chat lines.
     */
    public static final int CHANNEL = PeerMessages.FIRST_GAME_CHANNEL;
    /**
     * The longest text of a chat line, in code points.
     */
    public static final int MAXIMUM_TEXT_LENGTH = 120;

    private static @NotNull String cut(@NotNull String text) {
        if (text.codePointCount(0, text.length()) <= MAXIMUM_TEXT_LENGTH) {
            return text;
        }

        return text.substring(0, text.offsetByCodePoints(0, MAXIMUM_TEXT_LENGTH));
    }


    private final @NotNull PeerMessages<?> messages;
    private final @NotNull List<@NotNull RoomMember> members;

    /**
     * Creates a {@link GameChat} instance.
     *
     * @param messages the messages of the game
     * @param room     the room as the game started, with the members' names
     */
    public GameChat(@NotNull PeerMessages<?> messages, @NotNull RoomState room) {
        this.messages = messages;
        this.members  = room.getMembers();
    }

    /**
     * Finds the name of a participant in the room.
     *
     * @param peer the participant
     * @return the member's name, or the participant itself as text if the room has no member of its number
     */
    public @NotNull String findName(@NotNull LockstepPeer peer) {
        for (RoomMember member : this.members) {
            if (member.getPeer().getNumber() == peer.getNumber()) {
                return member.getName();
            }
        }

        return peer.toString();
    }

    /**
     * Finds the other participant of a member's name, ignoring case.
     *
     * @param name the member's name
     * @return the participant, or {@code null} if no other member has the name
     */
    public @Nullable LockstepPeer findPeer(@NotNull String name) {
        for (LockstepPeer peer : this.messages.getPeers()) {
            if (peer != this.messages.getLocalPeer() && this.findName(peer).equalsIgnoreCase(name)) {
                return peer;
            }
        }

        return null;
    }

    /**
     * Sends a line to every other machine.
     *
     * @param text the text
     * @return the line of this machine as the others read it
     */
    public @NotNull RoomChatLine send(@NotNull String text) {
        RoomChatLine line = this.createLine(this.messages.getLocalPeer(), cut(text));

        if (!this.messages.isLeft()) {
            this.messages.sendToAll(CHANNEL, line.getText().getBytes(StandardCharsets.UTF_8));
        }

        return line;
    }

    /**
     * Sends a line to the member of a name.
     *
     * @param name the member's name, in any case
     * @param text the text
     * @return the line of this machine as the member reads it, or {@code null} if no other member has the name
     */
    public @Nullable RoomChatLine sendTo(@NotNull String name, @NotNull String text) {
        LockstepPeer recipient = this.findPeer(name);

        if (recipient == null) {
            return null;
        }

        RoomChatLine line = this.createLine(this.messages.getLocalPeer(), cut(text));

        if (!this.messages.isLeft()) {
            this.messages.send(CHANNEL, line.getText().getBytes(StandardCharsets.UTF_8), List.of(recipient));
        }

        return line;
    }

    /**
     * Takes the next received line.
     *
     * @return the line with its writer and its text, or {@code null} if none arrived
     */
    public @Nullable RoomChatLine receive() {
        PeerMessage message = this.messages.receive(CHANNEL);

        if (message == null) {
            return null;
        }

        return this.createLine(message.getSender(), new String(message.getBytes(), StandardCharsets.UTF_8));
    }

    private @NotNull RoomChatLine createLine(@NotNull LockstepPeer writer, @NotNull String text) {
        return new RoomChatLine(writer, this.findName(writer), text);
    }
}
