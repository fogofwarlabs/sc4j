package org.fogofwarlabs.sc4j.launcher.session;

import org.fogofwarlabs.sc4j.beaconlink.api.LinkPlayer;
import org.fogofwarlabs.sc4j.beaconlink.api.community.ChannelSummary;
import org.fogofwarlabs.sc4j.beaconlink.api.community.ChatChannel;
import org.fogofwarlabs.sc4j.beaconlink.api.community.CommunitySession;
import org.fogofwarlabs.sc4j.beaconlink.chat.ChannelChat;
import org.fogofwarlabs.sc4j.beaconlink.chat.ChatEntry;
import org.fogofwarlabs.sc4j.beaconlink.chat.ChatEntryKind;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Runs the channel chat of a launcher session ({@link ChannelChat}) on the session's thread: it opens once the chat was asked for and the
 * session is connected, in the shared channel {@value ChannelChat#SHARED_CHANNEL} or, after a failed connection, in the channels it was in,
 * and keeps the chat's entries without whispers; the oldest give way after {@value LauncherSession#MAXIMUM_CHAT_ENTRIES}.
 */
final class SessionChat {
    private static @Nullable ChatChannel findChannel(@NotNull ChannelChat chat, @NotNull String name) {
        for (ChatChannel joined : chat.getChannels()) {
            if (joined.getName().equals(name)) {
                return joined;
            }
        }

        return null;
    }


    private final @NotNull List<@NotNull ChatEntryView> entries;

    private @Nullable Locale locale;
    private @Nullable ChannelChat chat;
    private @NotNull List<@NotNull String> rejoinedChannels;

    /**
     * Creates a {@link SessionChat} instance; the chat opens after {@link #open}.
     */
    SessionChat() {
        this.entries = new ArrayList<>();

        this.locale           = null;
        this.chat             = null;
        this.rejoinedChannels = List.of();
    }

    /**
     * @return the open chat, or {@code null} until it opened and while the session runs no connection
     */
    @Nullable ChannelChat findChat() {
        return this.chat;
    }

    /**
     * @return the chat's entries, the oldest first; the list changes as entries arrive
     */
    @NotNull List<@NotNull ChatEntryView> getEntries() {
        return this.entries;
    }

    /**
     * Asks for the chat, which opens once the session is connected; later calls do nothing.
     *
     * @param chatLocale the locale of the chat's notices and command answers
     */
    void open(@NotNull Locale chatLocale) {
        if (this.locale == null) {
            this.locale = chatLocale;
        }
    }

    /**
     * Changes the locale of the chat's notices and command answers from now on, also of a chat that opens later; does nothing before
     * {@link #open}.
     *
     * @param chatLocale the locale
     */
    void setLocale(@NotNull Locale chatLocale) {
        ChannelChat opened = this.chat;

        if (this.locale == null) {
            return;
        }

        this.locale = chatLocale;

        if (opened != null) {
            opened.setLocale(chatLocale);
        }
    }

    /**
     * Opens the chat when it was asked for and is not open: in the channels it was in before the connection failed, else in the shared
     * channel.
     *
     * @param community the community of the connected session
     */
    void openWhenConnected(@NotNull CommunitySession community) {
        Locale chatLocale = this.locale;

        if (this.chat != null || chatLocale == null) {
            return;
        }

        ChannelChat created = new ChannelChat(community, chatLocale, ChannelChat.SHARED_CHANNEL, true);
        List<String> channels = this.rejoinedChannels.isEmpty() ? List.of(ChannelChat.SHARED_CHANNEL) : this.rejoinedChannels;

        created.addLog(this::addEntry, false);
        created.open(channels.getFirst());

        for (String name : channels.subList(1, channels.size())) {
            created.join(name);
        }

        this.chat = created;
    }

    /**
     * Joins a channel; does nothing while the chat is not open.
     *
     * @param name the channel name
     */
    void join(@NotNull String name) {
        ChannelChat opened = this.chat;

        if (opened != null) {
            opened.join(name);
        }
    }

    /**
     * Leaves a channel the chat is in; does nothing while the chat is not open.
     *
     * @param channel the channel's name, as the chat joined it
     */
    void leave(@NotNull String channel) {
        ChannelChat opened = this.chat;
        ChatChannel joined = opened == null ? null : findChannel(opened, channel);

        if (joined != null) {
            opened.leave(joined);
        }
    }

    /**
     * Runs a line typed in a channel the chat is in; does nothing while the chat is not open.
     *
     * @param channel the channel's name, as the chat joined it
     * @param text    the typed text
     */
    void submit(@NotNull String channel, @NotNull String text) {
        ChannelChat opened = this.chat;
        ChatChannel joined = opened == null ? null : findChannel(opened, channel);

        if (joined != null) {
            opened.submit(joined, text);
        }
    }

    /**
     * Creates the views of the channels the session knows of among the launcher users and the channels the chat is in, without members.
     *
     * @return the views, the most members first; empty while the chat is not open
     */
    @NotNull List<@NotNull ChannelView> createKnownChannels() {
        ChannelChat opened = this.chat;

        if (opened == null) {
            return List.of();
        }

        List<ChannelView> created = new ArrayList<>();

        for (ChannelSummary summary : opened.listChannels()) {
            created.add(new ChannelView(summary.getName(), summary.getMemberCount(), List.of()));
        }

        return List.copyOf(created);
    }

    /**
     * Closes the chat after the session's connection failed; the chat opens again in the channels it was in once the session is connected.
     */
    void suspend() {
        ChannelChat opened = this.chat;

        if (opened != null) {
            this.rejoinedChannels = opened.getChannels().stream().map(ChatChannel::getName).toList();

            opened.close();
        }

        this.chat = null;
    }

    private void addEntry(@NotNull ChatEntry entry) {
        ChatChannel channel = entry.findChannel();
        LinkPlayer player = entry.findPlayer();

        if (entry.getKind() == ChatEntryKind.WHISPER) {
            return;
        }

        if (this.entries.size() >= LauncherSession.MAXIMUM_CHAT_ENTRIES) {
            this.entries.removeFirst();
        }

        this.entries.add(new ChatEntryView(entry.getKind(), entry.getPrefix(), entry.getText(), channel == null ? null : channel.getName(),
                                           player == null ? null : FriendCode.of(player.getKey()), entry.findPlayerName(), entry.isBacklog()));
    }


    /**
     * Closes the chat when it is open.
     */
    void close() {
        ChannelChat opened = this.chat;

        if (opened != null) {
            opened.close();
        }
    }
}
