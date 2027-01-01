package org.fogofwarlabs.sc4j.launcher.ui.session;

import org.fogofwarlabs.sc4j.beaconlink.api.community.ChatChannel;
import org.fogofwarlabs.sc4j.beaconlink.api.community.CommunitySession;
import org.fogofwarlabs.sc4j.launcher.session.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Implements {@link LauncherSessionView} by hand: shows the friends, whispers, channels and chat entries a test sets while connected, and
 * records the commands it is given and whether it was closed.
 */
public final class RecordingLauncherSession implements LauncherSessionView {
    private final @NotNull FriendCode friendCode;

    private final @NotNull List<@NotNull String> commands;
    private boolean closed;

    private @NotNull SelfView self;

    private @NotNull List<@NotNull FriendView> friends;
    private @NotNull List<@NotNull WhisperView> whispers;

    private @NotNull List<@NotNull ChannelView> channels;
    private @NotNull List<@NotNull ChannelView> knownChannels;
    private @NotNull List<@NotNull ChatEntryView> chatEntries;

    private @Nullable Runnable listener;

    /**
     * Creates a {@link RecordingLauncherSession} instance without friends, whispers or channels.
     *
     * @param friendCode the account's friend code
     * @param self       the account's own state
     */
    public RecordingLauncherSession(@NotNull FriendCode friendCode, @NotNull SelfView self) {
        this.friendCode = friendCode;

        this.commands = new ArrayList<>();
        this.closed   = false;

        this.self = self;

        this.friends  = List.of();
        this.whispers = List.of();

        this.channels      = List.of();
        this.knownChannels = List.of();
        this.chatEntries   = List.of();

        this.listener = null;
    }

    /**
     * @return {@code true} if the session was closed, {@code false} otherwise
     */
    public boolean isClosed() {
        return this.closed;
    }

    /**
     * @return the commands given so far, each as one line of text
     */
    public @NotNull List<@NotNull String> getCommands() {
        return this.commands;
    }

    /**
     * @return the account's own state and status
     */
    @Override
    public @NotNull SelfView getSelf() {
        return this.self;
    }

    /**
     * Sets the account's own state and calls the change listener.
     *
     * @param self the account's own state
     */
    public void setSelf(@NotNull SelfView self) {
        this.self = self;
        this.publish();
    }

    /**
     * @return the account's friend code, which another player adds the account by
     */
    @Override
    public @NotNull FriendCode getFriendCode() {
        return this.friendCode;
    }

    /**
     * @return the account's friends in the order they are shown: the friends online first, then by name; empty while the session runs no connection
     */
    @Override
    public @NotNull List<@NotNull FriendView> getFriends() {
        return this.isConnected() ? this.friends : List.of();
    }

    /**
     * Sets the friends shown while connected and calls the change listener.
     *
     * @param friends the friends
     */
    public void setFriends(@NotNull List<@NotNull FriendView> friends) {
        this.friends = List.copyOf(friends);
        this.publish();
    }

    /**
     * @return the whispers the account received and sent while logged in, the oldest first; the oldest give way after a hundred
     */
    @Override
    public @NotNull List<@NotNull WhisperView> getWhispers() {
        return this.isConnected() ? this.whispers : List.of();
    }

    /**
     * Sets the whispers shown while connected and calls the change listener.
     *
     * @param whispers the whispers, the oldest first
     */
    public void setWhispers(@NotNull List<@NotNull WhisperView> whispers) {
        this.whispers = List.copyOf(whispers);
        this.publish();
    }

    /**
     * @return the channels the account's chat is in, in the order it joined them, with their members; empty until the chat opened and while the session runs no connection
     */
    @Override
    public @NotNull List<@NotNull ChannelView> getChannels() {
        return this.isConnected() ? this.channels : List.of();
    }

    /**
     * @return the channels the session knows of among the launcher users and the channels the chat is in, the most members first, without members; empty until the chat opened
     */
    @Override
    public @NotNull List<@NotNull ChannelView> getKnownChannels() {
        return this.isConnected() ? this.knownChannels : List.of();
    }

    /**
     * Returns the entries of the account's chat: the lines, notices and command answers of every channel it is in, without whispers
     * ({@link #getWhispers()}). The oldest give way after {@value LauncherSession#MAXIMUM_CHAT_ENTRIES}.
     *
     * @return the entries of the account's chat, the oldest first
     */
    @Override
    public @NotNull List<@NotNull ChatEntryView> getChatEntries() {
        return this.isConnected() ? this.chatEntries : List.of();
    }

    /**
     * Sets the chat shown while connected and calls the change listener.
     *
     * @param channels      the channels the chat is in, with their members
     * @param knownChannels the channels the session knows of
     * @param chatEntries   the chat entries, the oldest first
     */
    public void setChat(@NotNull List<@NotNull ChannelView> channels, @NotNull List<@NotNull ChannelView> knownChannels,
                        @NotNull List<@NotNull ChatEntryView> chatEntries) {
        this.channels      = List.copyOf(channels);
        this.knownChannels = List.copyOf(knownChannels);
        this.chatEntries   = List.copyOf(chatEntries);
        this.publish();
    }

    /**
     * Sets the listener called after the session published new views.
     *
     * @param listener the listener, or {@code null} for none
     */
    @Override
    public void setOnChanged(@Nullable Runnable listener) {
        this.listener = listener;
    }

    /**
     * Sets the status other players see of the account in this launcher; the account's other connections keep their own.
     *
     * @param status   the status
     * @param awayText the away text, empty for none; ignored unless {@code status} is {@link SelfStatus#AWAY}
     */
    @Override
    public void setStatus(@NotNull SelfStatus status, @NotNull String awayText) {
        this.commands.add("status " + status + ":" + awayText);
        this.self = new SelfView(this.self.getState(), status, awayText, this.self.getDeviceCount(), this.self.findFailure(),
                                 this.self.getConnectivity(), this.self.getFirewall());
        this.publish();
    }

    /**
     * Adds a friend: the session follows the player's presence, and every process of the account keeps the friend.
     *
     * @param friend the player's friend code
     */
    @Override
    public void addFriend(@NotNull FriendCode friend) {
        this.commands.add("add " + friend.getText());
    }

    /**
     * Removes a friend, for every process of the account.
     *
     * @param friend the friend's code
     */
    @Override
    public void removeFriend(@NotNull FriendCode friend) {
        this.commands.add("remove " + friend.getText());
    }

    /**
     * Ignores a player or stops ignoring it, for every process of the account: an ignored player's whispers are not shown.
     *
     * @param player  the player's friend code
     * @param ignored whether the account ignores the player
     */
    @Override
    public void setIgnored(@NotNull FriendCode player, boolean ignored) {
        this.commands.add((ignored ? "ignore " : "unignore ") + player.getText());
    }

    /**
     * Whispers to a player whose presence the session holds; the whisper shows in the whispers, with its outcome when it is known.
     *
     * @param player the player's friend code
     * @param text   the text, at most {@value ChatChannel#MAXIMUM_TEXT_LENGTH} UTF-8 bytes
     */
    @Override
    public void whisper(@NotNull FriendCode player, @NotNull String text) {
        this.commands.add("whisper " + player.getText() + ":" + text);
    }

    /**
     * Runs the account's chat from now on: it joins the shared channel once the session is connected, keeps up to
     * {@value CommunitySession#MAXIMUM_CHANNELS} channels and, when the session connects again after its connection failed, joins again the
     * channels it was in. Later calls do nothing.
     *
     * @param locale the locale of the chat's notices and command answers
     */
    @Override
    public void openChat(@NotNull Locale locale) {
        this.commands.add("open chat " + locale.getLanguage());
    }

    /**
     * Records the change of the chat's locale.
     *
     * @param locale the locale
     */
    @Override
    public void setChatLocale(@NotNull Locale locale) {
        this.commands.add("chat locale " + locale.getLanguage());
    }

    /**
     * Joins a channel; the chat keeps the channels it is in. A refused name or the channel limit shows as an error entry.
     *
     * @param name the channel name
     */
    @Override
    public void joinChannel(@NotNull String name) {
        this.commands.add("join " + name);
    }

    /**
     * Leaves a channel the chat is in.
     *
     * @param channel the channel's name, as the chat joined it
     */
    @Override
    public void leaveChannel(@NotNull String channel) {
        this.commands.add("leave " + channel);
    }

    /**
     * Runs a line typed in a channel the chat is in: a slash command ({@code /help} lists them) or a line said in the channel.
     *
     * @param channel the channel's name, as the chat joined it
     * @param text    the typed text
     */
    @Override
    public void submitChat(@NotNull String channel, @NotNull String text) {
        this.commands.add("say " + channel + ":" + text);
    }

    /**
     * Signs the account out on its other devices; this launcher stays logged in. Does nothing unless the session is
     * {@link SessionState#CONNECTED}.
     */
    @Override
    public void signOutOtherDevices() {
        this.commands.add("sign out");
    }

    /**
     * Asks the user to allow connections that other computers start to the launcher, through the operating system's approval. Does nothing
     * unless the firewall has no rule for the launcher or blocks it ({@link SelfView#getFirewall()}).
     */
    @Override
    public void requestFirewallAllow() {
        this.commands.add("allow firewall");
    }

    /**
     * Ends the session: other players stop seeing the account in this launcher. The views do not change after it and the listener is no longer
     * called. The account's other connections stay open.
     */
    @Override
    public void close() {
        this.listener = null;
        this.closed   = true;
    }

    private boolean isConnected() {
        return this.self.getState() == SessionState.CONNECTED;
    }

    private void publish() {
        Runnable changed = this.listener;

        if (changed != null) {
            changed.run();
        }
    }
}
