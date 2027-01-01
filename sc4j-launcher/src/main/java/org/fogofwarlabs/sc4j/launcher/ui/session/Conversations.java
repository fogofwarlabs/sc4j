package org.fogofwarlabs.sc4j.launcher.ui.session;

import org.fogofwarlabs.sc4j.beaconlink.chat.ChatEntryKind;
import org.fogofwarlabs.sc4j.launcher.session.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * Keeps the logged-in account's conversations for the Chat screen: one whisper conversation per player whispered with, the newest first, and
 * what the user has read of each whisper conversation and of each channel. Showing a conversation reads it. The unread counts of the Chat
 * screen and the dot of its navigation entry ({@link #hasUnread()}) both come from here. It lives as long as the account stays logged in.
 */
public final class Conversations {
    /**
     * Holds one whisper conversation: the player whispered with, the player's name and tag, and the player's view as a friend.
     */
    public static final class Conversation {
        private final @NotNull FriendCode code;
        private final @NotNull String taggedName;
        private final @Nullable FriendView friend;

        /**
         * Creates a {@link Conversation} instance.
         *
         * @param code       the friend code of the player whispered with
         * @param taggedName the player's name and tag
         * @param friend     the player's view as a friend, or {@code null} for a player who is no friend
         */
        public Conversation(@NotNull FriendCode code, @NotNull String taggedName, @Nullable FriendView friend) {
            this.code       = code;
            this.taggedName = taggedName;
            this.friend     = friend;
        }

        /**
         * @return the friend code of the player whispered with
         */
        public @NotNull FriendCode getCode() {
            return this.code;
        }

        /**
         * @return the player's name and tag
         */
        public @NotNull String getTaggedName() {
            return this.taggedName;
        }


        /**
         * Indicates whether some other object is "equal to" this one: a conversation with the same player, shown the same way.
         *
         * @param other the reference object with which to compare
         * @return {@code true} if this object is the same as the other argument, {@code false} otherwise
         */
        @Override
        public boolean equals(@Nullable Object other) {
            return other instanceof Conversation conversation && this.code.equals(conversation.code) &&
                   this.taggedName.equals(conversation.taggedName) && Objects.equals(this.friend, conversation.friend);
        }

        /**
         * Returns a hash code value for the object.
         *
         * @return a hash code value for this object
         */
        @Override
        public int hashCode() {
            return Objects.hash(this.code, this.taggedName, this.friend);
        }
    }

    /**
     * Tells whether an entry is a line another player said or emoted in a channel.
     *
     * @param entry the entry
     * @param self  the account's own friend code
     * @return {@code true} if the entry is another player's line in a channel, {@code false} otherwise
     */
    static boolean isOtherLine(@NotNull ChatEntryView entry, @NotNull FriendCode self) {
        FriendCode author = entry.findPlayer();

        return entry.findChannel() != null && (entry.getKind() == ChatEntryKind.SAY || entry.getKind() == ChatEntryKind.EMOTE) && author != null &&
               !author.equals(self);
    }

    /**
     * Tells whether an entry is a line another player said or emoted in a channel after the chat entered it: a line that is no backlog.
     *
     * @param entry the entry
     * @param self  the account's own friend code
     * @return {@code true} if the entry is another player's line in a channel and no backlog, {@code false} otherwise
     */
    static boolean isNewOtherLine(@NotNull ChatEntryView entry, @NotNull FriendCode self) {
        return !entry.isBacklog() && isOtherLine(entry, self);
    }

    private static @Nullable WhisperView findNewestIncoming(@NotNull List<@NotNull WhisperView> whispers) {
        for (int index = whispers.size() - 1; index >= 0; index--) {
            if (whispers.get(index).isIncoming()) {
                return whispers.get(index);
            }
        }

        return null;
    }


    private final @NotNull LauncherSessionView session;

    private final @NotNull Map<@NotNull FriendCode, @NotNull WhisperView> lastReadWhispers;
    private final @NotNull Map<@NotNull String, @NotNull ChatEntryView> lastReadLines;

    private @Nullable Runnable readListener;

    /**
     * Creates a {@link Conversations} instance with nothing read.
     *
     * @param session the logged-in account's session
     */
    public Conversations(@NotNull LauncherSessionView session) {
        this.session = session;

        this.lastReadWhispers = new HashMap<>();
        this.lastReadLines    = new HashMap<>();

        this.readListener = null;
    }

    /**
     * Sets the listener called after what the user has read of a conversation changed.
     *
     * @param listener the listener, or {@code null} for none
     */
    public void setOnRead(@Nullable Runnable listener) {
        this.readListener = listener;
    }

    /**
     * Lists the whisper conversations, one per player whispered with, the one of the newest whisper first; the conversation a view was opened
     * on comes first while it has no whispers.
     *
     * @param opened the conversation a view was opened on, or {@code null} for none
     * @return the conversations
     */
    public @NotNull List<@NotNull Conversation> list(@Nullable Conversation opened) {
        List<WhisperView> whispers = this.session.getWhispers();
        Map<FriendCode, Conversation> conversations = new LinkedHashMap<>();

        if (opened != null && whispers.stream().noneMatch(whisper -> whisper.getOtherCode().equals(opened.code))) {
            conversations.put(opened.code, this.create(opened.code, opened.taggedName));
        }

        for (WhisperView whisper : whispers.reversed()) {
            conversations.computeIfAbsent(whisper.getOtherCode(), code -> this.create(code, whisper.getOtherTaggedName()));
        }

        return List.copyOf(conversations.values());
    }

    /**
     * Creates the conversation with a player, with the player's view as a friend if the player is one.
     *
     * @param code       the player's friend code
     * @param taggedName the player's name and tag
     * @return the created {@link Conversation} instance
     */
    public @NotNull Conversation create(@NotNull FriendCode code, @NotNull String taggedName) {
        FriendView friend = this.session.getFriends().stream().filter(candidate -> candidate.getCode().equals(code)).findFirst().orElse(null);

        return new Conversation(code, taggedName, friend);
    }

    /**
     * Lists a player's whispers both ways, the oldest first.
     *
     * @param player the player's friend code
     * @return the whispers
     */
    public @NotNull List<@NotNull WhisperView> listWhispers(@NotNull FriendCode player) {
        return this.session.getWhispers().stream().filter(whisper -> whisper.getOtherCode().equals(player)).toList();
    }

    /**
     * Counts the whispers a player sent after the newest one the user has read.
     *
     * @param player the player's friend code
     * @return the number of unread whispers
     */
    public int countUnread(@NotNull FriendCode player) {
        List<WhisperView> whispers = this.session.getWhispers();
        WhisperView read = this.lastReadWhispers.get(player);
        int unread = 0;

        // If the session dropped the read whisper, every kept whisper counts as unread.
        for (int index = read == null ? 0 : whispers.lastIndexOf(read) + 1; index < whispers.size(); index++) {
            WhisperView whisper = whispers.get(index);

            if (whisper.isIncoming() && whisper.getOtherCode().equals(player)) {
                unread++;
            }
        }

        return unread;
    }

    /**
     * Marks a player's whispers as read and calls the read listener if that changes what is read.
     *
     * @param player the player's friend code
     */
    public void read(@NotNull FriendCode player) {
        WhisperView newest = findNewestIncoming(this.listWhispers(player));

        if (newest != null && !newest.equals(this.lastReadWhispers.put(player, newest))) {
            this.notifyRead();
        }
    }

    /**
     * Counts the lines other players said in a channel after the newest line the user has read there; backlog lines, said before the chat
     * entered the channel, do not count.
     *
     * @param channel the channel's name, as the chat joined it
     * @return the number of unread lines
     */
    public int countUnreadLines(@NotNull String channel) {
        List<ChatEntryView> entries = this.session.getChatEntries();
        ChatEntryView read = this.lastReadLines.get(channel);
        int unread = 0;

        for (int index = read == null ? 0 : entries.lastIndexOf(read) + 1; index < entries.size(); index++) {
            if (channel.equals(entries.get(index).findChannel()) && isNewOtherLine(entries.get(index), this.session.getFriendCode())) {
                unread++;
            }
        }

        return unread;
    }

    /**
     * Marks the lines of a channel as read and calls the read listener if that changes what is read.
     *
     * @param channel the channel's name, as the chat joined it
     */
    public void readLines(@NotNull String channel) {
        List<ChatEntryView> entries = this.session.getChatEntries();

        for (int index = entries.size() - 1; index >= 0; index--) {
            if (channel.equals(entries.get(index).findChannel())) {
                if (this.lastReadLines.put(channel, entries.get(index)) != entries.get(index)) {
                    this.notifyRead();
                }

                return;
            }
        }
    }

    /**
     * Tells whether any channel the chat is in has unread lines or any whisper conversation unread whispers.
     *
     * @return {@code true} if something is unread, {@code false} otherwise
     */
    public boolean hasUnread() {
        for (ChannelView channel : this.session.getChannels()) {
            if (this.countUnreadLines(channel.getName()) > 0) {
                return true;
            }
        }

        for (Conversation conversation : this.list(null)) {
            if (this.countUnread(conversation.getCode()) > 0) {
                return true;
            }
        }

        return false;
    }

    private void notifyRead() {
        Runnable listener = this.readListener;

        if (listener != null) {
            listener.run();
        }
    }
}
