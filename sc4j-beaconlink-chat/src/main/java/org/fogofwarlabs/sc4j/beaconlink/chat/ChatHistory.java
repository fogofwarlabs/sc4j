package org.fogofwarlabs.sc4j.beaconlink.chat;

import org.fogofwarlabs.sc4j.beaconlink.api.LinkPlayer;
import org.fogofwarlabs.sc4j.beaconlink.api.community.ChatChannel;
import org.fogofwarlabs.sc4j.beaconlink.api.community.ChatLine;
import org.fogofwarlabs.sc4j.beaconlink.api.community.ChatLineKind;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Keeps the recent log entries of a {@link ChannelChat}, at most {@value ChannelChat#HISTORY}, and hands every new entry to the logs. It makes
 * the entries of channel lines and channel notices, and the infos and errors, which belong to the current channel.
 */
final class ChatHistory {
    private final @NotNull ChatChannels channels;
    private final @NotNull ChatPlayers players;

    /**
     * The recent log entries, oldest first, and the logs that take the new ones.
     */
    private final @NotNull List<@NotNull ChatEntry> entries;
    private final @NotNull List<@NotNull Consumer<@NotNull ChatEntry>> logs;

    /**
     * Creates a {@link ChatHistory} instance without entries or logs.
     *
     * @param channels the channels of the chat, whose current one the infos and errors belong to
     * @param players  the players of the chat, which name the players of the channel notices
     */
    ChatHistory(@NotNull ChatChannels channels, @NotNull ChatPlayers players) {
        this.channels = channels;
        this.players  = players;

        this.entries = new ArrayList<>();
        this.logs    = new ArrayList<>();
    }

    /**
     * Adds a log that takes the new entries, beside the logs added before.
     *
     * @param log           the log, which takes the entries in order
     * @param replayHistory whether the log takes the recent entries first
     */
    void addLog(@NotNull Consumer<@NotNull ChatEntry> log, boolean replayHistory) {
        this.logs.add(log);

        if (replayHistory) {
            for (ChatEntry entry : this.entries) {
                log.accept(entry);
            }
        }
    }

    /**
     * Removes a log; the other logs keep taking the entries.
     *
     * @param log the log, as it was added
     */
    void removeLog(@NotNull Consumer<@NotNull ChatEntry> log) {
        this.logs.remove(log);
    }


    /**
     * Adds the entry of a channel's line: an emote, or a line said with its author's prefix.
     *
     * @param chatChannel the channel
     * @param line        the line
     * @param backlog     whether the line was said before the chat entered the channel ({@link ChatEntry#isBacklog()})
     */
    void addLine(@NotNull ChatChannel chatChannel, @NotNull ChatLine line, boolean backlog) {
        String name = line.getTaggedAuthorName();
        ChatEntry entry;

        if (line.getKind() == ChatLineKind.EMOTE) {
            entry = new ChatEntry(ChatEntryKind.EMOTE, "", name + ChannelChat.WORD_SEPARATOR + line.getText(), chatChannel, line.getAuthor(), name);
        } else {
            entry = new ChatEntry(ChatEntryKind.SAY, name + ChannelChat.NAME_SEPARATOR, line.getText(), chatChannel, line.getAuthor(), name);
        }

        this.add(backlog ? entry.toBacklog() : entry);
    }

    /**
     * Adds a notice of a channel.
     *
     * @param chatChannel the channel
     * @param text        the notice
     * @param player      the player the notice names, or {@code null} for none
     */
    void addChannelInfo(@NotNull ChatChannel chatChannel, @NotNull String text, @Nullable LinkPlayer player) {
        this.add(new ChatEntry(ChatEntryKind.INFO, "", text, chatChannel, player, player == null ? null : this.players.getTaggedName(player)));
    }

    /**
     * Adds an info of the current channel that names no player.
     *
     * @param text the info
     */
    void addInfo(@NotNull String text) {
        this.add(new ChatEntry(ChatEntryKind.INFO, "", text, this.channels.findCurrent(), null, null));
    }

    /**
     * Adds an error of the current channel that names no player.
     *
     * @param text the error
     */
    void addError(@NotNull String text) {
        this.addError(text, null, null);
    }

    /**
     * Adds an error of the current channel.
     *
     * @param text       the error
     * @param player     the player the error names, or {@code null} for none
     * @param playerName the player's tagged name, or {@code null} without a player
     */
    void addError(@NotNull String text, @Nullable LinkPlayer player, @Nullable String playerName) {
        this.add(new ChatEntry(ChatEntryKind.ERROR, "", text, this.channels.findCurrent(), player, playerName));
    }

    /**
     * Keeps an entry, the oldest going once {@value ChannelChat#HISTORY} are kept, and hands it to the logs.
     *
     * @param entry the entry
     */
    void add(@NotNull ChatEntry entry) {
        this.entries.add(entry);

        while (this.entries.size() > ChannelChat.HISTORY) {
            this.entries.removeFirst();
        }

        for (Consumer<ChatEntry> log : List.copyOf(this.logs)) {
            log.accept(entry);
        }
    }
}
