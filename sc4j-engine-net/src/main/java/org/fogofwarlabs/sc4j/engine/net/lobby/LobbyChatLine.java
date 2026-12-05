package org.fogofwarlabs.sc4j.engine.net.lobby;

import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.jetbrains.annotations.NotNull;

/**
 * Holds one chat line of a room: the member that wrote it, its name at the time and the text. The host relays every member's line to every
 * member.
 */
public final class LobbyChatLine {
    /**
     * The longest text of a chat line, in characters.
     */
    public static final int MAXIMUM_TEXT_LENGTH = 255;

    private final @NotNull LockstepPeer peer;
    private final @NotNull String name;
    private final @NotNull String text;

    /**
     * Creates a {@link LobbyChatLine} instance.
     *
     * @param peer the participant of the member that wrote the line
     * @param name the member's name
     * @param text the text
     */
    public LobbyChatLine(@NotNull LockstepPeer peer, @NotNull String name, @NotNull String text) {
        this.peer = peer;
        this.name = name;
        this.text = text;
    }

    /**
     * @return the participant of the member that wrote the line
     */
    public @NotNull LockstepPeer getPeer() {
        return this.peer;
    }

    /**
     * @return the member's name
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the text
     */
    public @NotNull String getText() {
        return this.text;
    }


    /**
     * @return the name and the text, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return this.name + ": " + this.text;
    }
}
