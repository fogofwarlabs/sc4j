package org.fogofwarlabs.sc4j.beaconlink.chat;

import org.fogofwarlabs.sc4j.beaconlink.api.LinkParticipant;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkPlayer;
import org.fogofwarlabs.sc4j.beaconlink.api.community.*;
import org.fogofwarlabs.sc4j.net.discovery.FoundRoom;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Consumer;

/**
 * Runs the Beacon.Link channel chat over a {@link CommunitySession}. The chat is in one channel, or in up to
 * {@value CommunitySession#MAXIMUM_CHANNELS} channels when it keeps channels. It turns channel lines, members, whispers and the typed slash
 * commands ({@link ChatCommand}) into log entries ({@link ChatEntry}), orders a channel's members for the member list, lists the known channels
 * and manages friends and blocked players. The blocked players are the community session's ignore list, shared by the account's sessions:
 * their lines and whispers are hidden and their rooms are not listed. The input says lines in the current channel or whispers to a player
 * ({@link #findWhisperTarget}).
 * <p>
 * An entry names its channel ({@link ChatEntry#findChannel()}): lines, member notices and the enter and leave notices name their channel,
 * whispers name none, and the other entries, the notices after a sent whisper included, name the current channel.
 * <p>
 * A client keeps one chat per session. The chat keeps listening while the player is in a room or a game and keeps the last {@value #HISTORY}
 * entries, which a log can take first when it is added ({@link #addLog}). Several logs can take the entries at once. The chat holds no
 * drawing state.
 */
public final class ChannelChat implements CommunityListener {
    /**
     * The most members a default channel takes before the next numbered channel is chosen.
     */
    public static final int DEFAULT_CHANNEL_CAPACITY = 64;
    /**
     * The first number of the default channels ({@code <base>-1}, {@code <base>-2}, ...).
     */
    private static final int FIRST_CHANNEL_NUMBER = 1;
    /**
     * The most default channels the chat tries before it takes the last one.
     */
    private static final int MAXIMUM_CHANNEL_NUMBER = 99;
    private static final @NotNull String CHANNEL_NUMBER_SEPARATOR = "-";

    /**
     * The channel every mod's players meet in.
     */
    public static final @NotNull String SHARED_CHANNEL = "SC4J";

    /**
     * The most log entries the chat keeps for the next visit of the chat screen.
     */
    public static final int HISTORY = 100;

    /**
     * The separators of the words, the listed names and a name before its text in the log entries.
     */
    static final @NotNull String WORD_SEPARATOR = " ";
    static final @NotNull String LIST_SEPARATOR = ", ";
    static final @NotNull String NAME_SEPARATOR = ": ";

    /**
     * Returns the default channel of a channel base name: the first numbered channel ({@code <base>-1}, {@code <base>-2}, ...) with fewer
     * members than {@link #DEFAULT_CHANNEL_CAPACITY} among the known channels, or {@code <base>-99} when every one of them is full.
     *
     * @param base     the base name, for example the mod's name
     * @param channels the known channels ({@link CommunitySession#listChannels()})
     * @return the channel name
     */
    public static @NotNull String findDefaultChannel(@NotNull String base, @NotNull List<@NotNull ChannelSummary> channels) {
        String name = base + CHANNEL_NUMBER_SEPARATOR + FIRST_CHANNEL_NUMBER;

        for (int number = FIRST_CHANNEL_NUMBER; number <= MAXIMUM_CHANNEL_NUMBER; number++) {
            name = base + CHANNEL_NUMBER_SEPARATOR + number;

            if (countMembers(name, channels) < DEFAULT_CHANNEL_CAPACITY) {
                return name;
            }
        }

        return name;
    }

    private static int countMembers(@NotNull String name, @NotNull List<@NotNull ChannelSummary> channels) {
        ChannelSummary channel = findChannel(name, channels);

        return channel == null ? 0 : channel.getMemberCount();
    }

    private static @Nullable ChannelSummary findChannel(@NotNull String name, @NotNull List<@NotNull ChannelSummary> channels) {
        for (ChannelSummary channel : channels) {
            if (channel.getName().equalsIgnoreCase(name)) {
                return channel;
            }
        }

        return null;
    }

    /**
     * Returns the length of a text as the community's limits count it ({@link ChatChannel#MAXIMUM_TEXT_LENGTH},
     * {@link CommunitySession#MAXIMUM_AWAY_TEXT_LENGTH}): its UTF-8 bytes.
     *
     * @param text the text
     * @return the number of UTF-8 bytes
     */
    public static int getTextLength(@NotNull String text) {
        return text.getBytes(StandardCharsets.UTF_8).length;
    }

    /**
     * @param text a line or whisper text
     * @return {@code true} if the text is longer than {@link ChatChannel#MAXIMUM_TEXT_LENGTH}, {@code false} otherwise
     */
    static boolean isTextTooLong(@NotNull String text) {
        return getTextLength(text) > ChatChannel.MAXIMUM_TEXT_LENGTH;
    }


    private final @NotNull CommunitySession community;
    private final @NotNull ChatLanguage language;

    private final @NotNull String channelBase;
    private final boolean keepChannels;

    private final @NotNull ChatPlayers players;

    private final @NotNull ChatChannels channels;
    private final @NotNull ChatHistory history;
    private final @NotNull ChatWhispers whispers;

    private final @NotNull FriendList friends;
    private final @NotNull BlockList blocks;

    private boolean saying;

    /**
     * Creates a {@link ChannelChat} instance that keeps the player in one channel: joining another channel leaves the current one;
     * {@link #open()} joins its channel.
     *
     * @param community   the community session, whose ignore list holds the blocked players
     * @param locale      the locale of the texts
     * @param channelBase the base name of the default channels
     */
    public ChannelChat(@NotNull CommunitySession community, @NotNull Locale locale, @NotNull String channelBase) {
        this(community, locale, channelBase, false);
    }

    /**
     * Creates a {@link ChannelChat} instance; {@link #open()} joins its channel.
     *
     * @param community    the community session, whose ignore list holds the blocked players
     * @param locale       the locale of the texts
     * @param channelBase  the base name of the default channels
     * @param keepChannels whether joining a channel keeps the channels the chat is in, up to {@value CommunitySession#MAXIMUM_CHANNELS}, instead of leaving the current one
     */
    public ChannelChat(@NotNull CommunitySession community, @NotNull Locale locale, @NotNull String channelBase, boolean keepChannels) {
        this.community = community;
        this.language  = new ChatLanguage(locale);

        this.channelBase  = channelBase;
        this.keepChannels = keepChannels;

        this.players = new ChatPlayers(community, this.language);

        this.channels = new ChatChannels();
        this.history  = new ChatHistory(this.channels, this.players);
        this.whispers = new ChatWhispers(community, this.language, this.players, this.history);

        this.friends = new FriendList(community, this.language, this.players, this.history);
        this.blocks  = new BlockList(community, this.language, this.players, this.whispers, this.history);

        this.saying = false;
    }

    /**
     * @return the locale of the chat's texts
     */
    public @NotNull Locale getLocale() {
        return this.language.getLocale();
    }

    /**
     * Changes the locale of the chat's texts: the texts the chat writes from now on use it; the lines written before stay as they are.
     *
     * @param locale the locale
     */
    public void setLocale(@NotNull Locale locale) {
        this.language.setLocale(locale);
    }

    /**
     * @return the current channel: the one the input says lines in, or {@code null} after {@code /leave} left the last channel
     */
    public @Nullable ChatChannel findChannel() {
        return this.channels.findCurrent();
    }

    /**
     * @return the channels the chat is in, in the order it entered them; the current channel is one of them
     */
    public @NotNull List<@NotNull ChatChannel> getChannels() {
        return this.channels.getEntered();
    }

    /**
     * Returns the current channel's members in the member list's order ({@link #getMembers(ChatChannel)}).
     *
     * @return the members, empty without a channel
     */
    public @NotNull List<@NotNull PlayerPresence> getMembers() {
        ChatChannel current = this.channels.findCurrent();

        return current == null ? List.of() : this.getMembers(current);
    }

    /**
     * Returns a channel's members in the member list's order: this player first, then friends, then players of this mod who can play with this
     * player, then the others, each group by tagged name.
     *
     * @param chatChannel the channel
     * @return the members
     */
    public @NotNull List<@NotNull PlayerPresence> getMembers(@NotNull ChatChannel chatChannel) {
        return this.players.sortMembers(chatChannel);
    }

    /**
     * @param member a member
     * @return {@code true} if the member is one of this player's friends, {@code false} otherwise
     */
    public boolean isFriend(@NotNull PlayerPresence member) {
        return this.friends.isFriend(member);
    }

    /**
     * @param member a member
     * @return {@code true} if the member is this player, {@code false} otherwise
     */
    public boolean isSelf(@NotNull PlayerPresence member) {
        return this.players.isSelf(member);
    }

    /**
     * @return {@code true} if this player shows away, {@code false} otherwise
     */
    public boolean isAway() {
        return this.community.getSelf().getStatus() == PlayerStatus.AWAY;
    }

    /**
     * @param player a player
     * @return {@code true} if the account blocks (ignores) the player, {@code false} otherwise
     */
    public boolean isBlocked(@NotNull LinkPlayer player) {
        return this.blocks.isBlocked(player);
    }

    /**
     * @return the player the input whispers to, or {@code null} while it says lines in the channel
     */
    public @Nullable LinkPlayer findWhisperTarget() {
        return this.whispers.findTarget();
    }

    /**
     * Sets the player the input whispers to.
     *
     * @param player the player, or {@code null} to say lines in the channel again
     */
    public void setWhisperTarget(@Nullable LinkPlayer player) {
        this.whispers.setTarget(player);
    }

    /**
     * Returns the text shown before the input: the whisper target while the input whispers, else the current channel.
     *
     * @return the prefix, empty without a channel
     */
    public @NotNull String getInputPrefix() {
        LinkPlayer target = this.whispers.findTarget();
        ChatChannel current = this.channels.findCurrent();

        if (target != null) {
            return CommunityText.WHISPER_TO.format(this.getLocale(), this.players.getTaggedName(target));
        }

        return current == null ? "" : CommunityText.INPUT_CHANNEL.format(this.getLocale(), current.getName());
    }

    /**
     * Returns the start of a whisper to a player, as the input takes it.
     *
     * @param player the player
     * @return the whisper command with the player's tagged name and a space
     */
    public @NotNull String createWhisperStart(@NotNull LinkPlayer player) {
        return this.whispers.createStart(player);
    }

    /**
     * Returns a player's tagged name: from the presence the session holds, else the last one the chat saw, else an unknown name with the
     * player's tag.
     *
     * @param player the player
     * @return the tagged name
     */
    public @NotNull String getTaggedName(@NotNull LinkPlayer player) {
        return this.players.getTaggedName(player);
    }

    /**
     * Returns a player's mod as the member list shows it: the mod id and version, with the mark of another version.
     *
     * @param player the player
     * @return the mod text
     */
    public @NotNull String describeMod(@NotNull PlayerPresence player) {
        return this.players.describeMod(player);
    }

    /**
     * Returns a player's status text, with the channel of a player in a channel.
     *
     * @param player the player
     * @return the status text
     */
    public @NotNull String describeStatus(@NotNull PlayerPresence player) {
        return this.players.describeStatus(player);
    }

    /**
     * Returns a player's status word.
     *
     * @param player the player's presence, or {@code null} for a player who is offline
     * @return the status word
     */
    public @NotNull String getStatusText(@Nullable PlayerPresence player) {
        return this.players.getStatusText(player);
    }

    /**
     * Lists the channels for the channel list: the channels the session knows of ({@link CommunitySession#listChannels()}), then the current
     * channel and the shared channel when the session knows of neither.
     *
     * @return the channels
     */
    public @NotNull List<@NotNull ChannelSummary> listChannels() {
        List<ChannelSummary> summaries = new ArrayList<>(this.community.listChannels());
        ChatChannel current = this.channels.findCurrent();

        if (current != null && findChannel(current.getName(), summaries) == null) {
            summaries.add(new ChannelSummary(current.getName(), current.getMembers().size()));
        }

        if (findChannel(SHARED_CHANNEL, summaries) == null) {
            summaries.add(new ChannelSummary(SHARED_CHANNEL, 0));
        }

        return summaries;
    }

    /**
     * @return the friends, in the order they were added
     */
    public @NotNull List<@NotNull LinkPlayer> getFriends() {
        return this.friends.getFriends();
    }

    /**
     * Finds the presence of a player the session sees.
     *
     * @param player the player
     * @return the presence, or {@code null} if the player is offline or the session holds none
     */
    public @Nullable PlayerPresence findPresence(@NotNull LinkPlayer player) {
        return this.community.findPresence(player);
    }

    /**
     * Finds a player the session sees: a member of a joined channel or a friend, by tagged name ({@code Name#tag}, case ignored), or by name
     * alone when one player has it.
     *
     * @param name the tagged name or the name
     * @return the player's presence, or {@code null} if none or several match
     */
    public @Nullable PlayerPresence findPlayer(@NotNull String name) {
        return this.players.findPlayer(name);
    }


    /**
     * Enters a named channel and starts listening to the community; the channel's recent lines come first in the log, as backlog
     * ({@link ChatEntry#isBacklog()}). A refused name leaves the chat as it was.
     *
     * @param name the channel name
     * @throws IllegalArgumentException if the name is empty, too long or has a control character
     * @throws IllegalStateException    if the session takes part in {@value CommunitySession#MAXIMUM_CHANNELS} channels
     */
    public void open(@NotNull String name) {
        ChatChannel joined = this.community.joinChannel(name);

        this.community.addListener(this);
        this.enter(joined);
    }

    /**
     * Enters the channels the session is already in, or the default channel of the base name, and starts listening to the community; the
     * channels' recent lines come first in the log, as backlog. A chat that keeps channels enters every joined channel, the last one current; else it
     * enters the last joined one.
     */
    public void open() {
        List<ChatChannel> joined = new ArrayList<>();

        for (ChatChannel candidate : this.community.getChannels()) {
            if (candidate.isJoined()) {
                joined.add(candidate);
            }
        }

        if (joined.isEmpty()) {
            joined.add(this.community.joinChannel(findDefaultChannel(this.channelBase, this.community.listChannels())));
        } else if (!this.keepChannels) {
            joined = List.of(joined.getLast());
        }

        this.community.addListener(this);

        for (ChatChannel entered : joined) {
            this.enter(entered);
        }
    }

    /**
     * Shows the player available again after a room or a game; an away player stays away.
     */
    public void showAvailable() {
        PlayerStatus status = this.community.getSelf().getStatus();

        if (status == PlayerStatus.IN_ROOM || status == PlayerStatus.IN_GAME) {
            this.community.setStatus(PlayerStatus.AVAILABLE);
        }
    }

    /**
     * Sets whether this player shows away or available, as the status choice sets it, and notes the change in the log; the same status changes
     * nothing. The away text stays.
     *
     * @param away {@code true} to show away, {@code false} to show available
     */
    public void setAway(boolean away) {
        if (away == this.isAway()) {
            return;
        }

        this.community.setStatus(away ? PlayerStatus.AWAY : PlayerStatus.AVAILABLE);
        this.addAwayInfo(away);
    }

    /**
     * Runs {@code /away}: without a text it shows this player away or available again; with a text it shows the player away with that text
     * (others see it in their member lists and when they whisper to the player), also while already away.
     *
     * @param text the typed text after the command, empty for none
     */
    private void toggleAway(@NotNull String text) {
        if (text.isEmpty()) {
            this.setAway(!this.isAway());

            return;
        }

        this.community.setAwayText(text);
        this.community.setStatus(PlayerStatus.AWAY);
        this.addAwayInfo(true);
    }

    private void addAwayInfo(boolean away) {
        String text = this.community.getSelf().getAwayText();

        this.history.addInfo(!away ? CommunityText.AWAY_OFF.get(this.getLocale())
                                   : text.isEmpty() ? CommunityText.AWAY_ON.get(this.getLocale())
                                                    : CommunityText.STATUS_AWAY_TEXT.format(this.getLocale(), text));
    }

    /**
     * Adds a log that takes the new entries, beside the logs added before.
     *
     * @param log           the log, which takes the entries in order
     * @param replayHistory whether the log takes the recent entries, at most {@value #HISTORY}, first
     */
    public void addLog(@NotNull Consumer<@NotNull ChatEntry> log, boolean replayHistory) {
        this.history.addLog(log, replayHistory);
    }

    /**
     * Removes a log; the other logs keep taking the entries.
     *
     * @param log the log, as it was added
     */
    public void removeLog(@NotNull Consumer<@NotNull ChatEntry> log) {
        this.history.removeLog(log);
    }

    /**
     * Takes a typed whisper start out of the input's text: a whisper command, the name of a player the chat finds ({@link #findPlayer}) and a
     * space make that player the whisper target ({@link #findWhisperTarget}).
     *
     * @param typed the input's text
     * @return the text after the whisper start, or the text unchanged if it does not start with one
     */
    public @NotNull String takeWhisperStart(@NotNull String typed) {
        return this.whispers.takeStart(typed);
    }

    /**
     * Blocks a player: the player's lines and whispers are hidden and the player's rooms are not listed, in every session of the account (the
     * community session's ignore list).
     *
     * @param player the player; this player is never blocked
     */
    public void block(@NotNull LinkPlayer player) {
        this.blocks.block(player);
    }

    /**
     * Stops blocking a player, in every session of the account.
     *
     * @param player the player
     */
    public void unblock(@NotNull LinkPlayer player) {
        this.blocks.unblock(player);
    }

    /**
     * Adds a friend by tagged name ({@code Name#tag}) or by a name one player the session sees has; an unknown name or the friend limit is
     * logged as an error.
     *
     * @param name the tagged name or the name
     * @return {@code true} if the player is a friend now, {@code false} otherwise
     */
    public boolean addFriend(@NotNull String name) {
        return this.friends.add(name);
    }

    /**
     * Removes a friend.
     *
     * @param player the friend
     */
    public void removeFriend(@NotNull LinkPlayer player) {
        this.friends.remove(player);
    }

    /**
     * Filters out the rooms of blocked players.
     *
     * @param rooms the found rooms
     * @return the rooms whose host is not blocked, in their order
     */
    public @NotNull List<@NotNull FoundRoom<LinkParticipant>> listUnblockedRooms(@NotNull List<@NotNull FoundRoom<LinkParticipant>> rooms) {
        return this.blocks.listUnblockedRooms(rooms);
    }

    /**
     * Runs a typed line in a channel the chat is in: makes the channel the current one, as {@link #selectChannel} does, and runs the line
     * ({@link #submit(String)}). A channel the chat is not in logs an error.
     *
     * @param chatChannel the channel
     * @param typed       the typed text
     */
    public void submit(@NotNull ChatChannel chatChannel, @NotNull String typed) {
        if (!this.channels.contains(chatChannel)) {
            this.history.addError(CommunityText.NO_CHANNEL.get(this.getLocale()));

            return;
        }

        this.channels.setCurrent(chatChannel);
        this.whispers.setTarget(null);
        this.submit(typed);
    }

    /**
     * Runs a typed line: a slash command ({@link ChatCommand}), or a line said in the channel or whispered to the whisper target
     * ({@link #findWhisperTarget}).
     *
     * @param typed the typed text
     */
    public void submit(@NotNull String typed) {
        String text = typed.strip();
        LinkPlayer target = this.whispers.findTarget();

        if (text.isEmpty()) {
            return;
        }

        if (!ChatCommand.isCommand(text)) {
            if (target != null) {
                this.whispers.send(target, text);
            } else {
                this.say(text, false);
            }

            return;
        }

        int space = text.indexOf(' ');
        String rest = space < 0 ? "" : text.substring(space + 1).strip();
        ChatCommand command = ChatCommand.find(text);

        if (command == null) {
            this.history.addError(CommunityText.UNKNOWN_COMMAND.format(this.getLocale(), ChatCommand.getName(text)));

            return;
        }

        switch (command) {
            case JOIN -> this.join(rest);
            case LEAVE -> this.leave();
            case WHISPER -> this.whispers.whisper(rest);
            case REPLY -> this.whispers.reply(rest);
            case EMOTE -> this.say(rest, true);
            case WHO -> this.listMembers();
            case WHOIS -> this.describe(rest);
            case IGNORE -> this.blocks.setIgnored(rest, true);
            case UNIGNORE -> this.blocks.setIgnored(rest, false);
            case FRIENDS -> this.friends.run(rest);
            case AWAY -> this.toggleAway(rest);
            case HELP -> this.showHelp();
        }
    }

    private void say(@NotNull String text, boolean emote) {
        ChatChannel current = this.channels.findCurrent();

        if (text.isEmpty()) {
            // Only an emote can be empty: a typed line without a command is never empty.
            this.history.addError(CommunityText.USAGE.format(this.getLocale(), CommunityText.HELP_EMOTE.get(this.getLocale())));

            return;
        }

        if (current == null) {
            this.history.addError(CommunityText.NO_CHANNEL.get(this.getLocale()));

            return;
        }

        if (isTextTooLong(text)) {
            this.history.addError(CommunityText.TOO_LONG.get(this.getLocale()));

            return;
        }

        // The channel hands the session's own line back to the listener, which logs it.
        this.saying = true;

        try {
            boolean sent = emote ? current.emote(text) : current.say(text);

            if (!sent) {
                this.history.addError(CommunityText.TOO_FAST.get(this.getLocale()));
            }
        } finally {
            this.saying = false;
        }
    }

    /**
     * Joins a channel and makes it the current one; a chat that does not keep channels leaves the previous current one. A channel the chat
     * is in already is only selected ({@link #selectChannel}). A refused name or the channel limit is logged as an error.
     *
     * @param name the channel name
     */
    public void join(@NotNull String name) {
        if (name.isEmpty()) {
            this.history.addError(CommunityText.USAGE.format(this.getLocale(), CommunityText.HELP_JOIN.get(this.getLocale())));

            return;
        }

        ChatChannel previous = this.channels.findCurrent();
        ChatChannel joined;

        try {
            joined = this.community.joinChannel(name);
        } catch (IllegalArgumentException exception) {
            this.history.addError(CommunityText.INVALID_NAME.get(this.getLocale()));

            return;
        } catch (IllegalStateException exception) {
            this.history.addError(CommunityText.LIMIT.get(this.getLocale()));

            return;
        }

        if (this.channels.contains(joined)) {
            this.selectChannel(joined.getName());

            return;
        }

        if (!this.keepChannels && previous != null) {
            previous.leave();
            this.channels.remove(previous);
        }

        this.enter(joined);
    }

    /**
     * Makes a channel the chat is in the current one and lets the input say lines there.
     *
     * @param name the channel's name, as the session joined it
     * @return {@code true} if the chat is in the channel, {@code false} otherwise
     */
    public boolean selectChannel(@NotNull String name) {
        ChatChannel selected = this.channels.find(name);

        if (selected == null) {
            return false;
        }

        this.channels.setCurrent(selected);
        this.whispers.setTarget(null);

        return true;
    }

    /**
     * Leaves the current channel ({@code /leave}); without a channel it logs an error.
     */
    public void leave() {
        ChatChannel current = this.channels.findCurrent();

        if (current == null) {
            this.history.addError(CommunityText.NO_CHANNEL.get(this.getLocale()));

            return;
        }

        this.leave(current);
    }

    /**
     * Leaves a channel the chat is in; when it is the current one, the channel entered last of the others becomes the current one. A channel
     * the chat is not in logs an error.
     *
     * @param chatChannel the channel
     */
    public void leave(@NotNull ChatChannel chatChannel) {
        if (!this.channels.contains(chatChannel)) {
            this.history.addError(CommunityText.NO_CHANNEL.get(this.getLocale()));

            return;
        }

        chatChannel.leave();
        this.channels.remove(chatChannel);

        this.history.addChannelInfo(chatChannel, CommunityText.CHANNEL_LEFT.format(this.getLocale(), chatChannel.getName()), null);
    }

    /**
     * Makes a channel the current one: announces it, logs its recent lines as backlog and takes its members without notices.
     *
     * @param joined the joined channel
     */
    private void enter(@NotNull ChatChannel joined) {
        this.channels.enter(joined);
        this.history.addChannelInfo(joined, CommunityText.CHANNEL.format(this.getLocale(), joined.getName()), null);

        for (ChatLine line : joined.getLines()) {
            this.addLine(joined, line, true);
        }

        this.takeMembers(joined, false);
    }

    /**
     * Takes the members a channel has now as the ones the chat knows; does nothing for a channel the chat is not in.
     *
     * @param chatChannel the channel
     * @param announced   whether the players who came or left since the last call are logged; this player never is
     */
    private void takeMembers(@NotNull ChatChannel chatChannel, boolean announced) {
        Map<LinkPlayer, String> known = this.channels.findMemberNames(chatChannel);

        if (known == null) {
            return;
        }

        LinkPlayer self = this.community.getSelf().getPlayer();
        Map<LinkPlayer, String> previous = new LinkedHashMap<>(known);

        known.clear();

        for (PlayerPresence member : chatChannel.getMembers()) {
            LinkPlayer player = member.getPlayer();

            this.players.rememberName(player, member.getTaggedName());

            if (player.equals(self)) {
                continue;
            }

            known.put(player, member.getTaggedName());

            if (previous.remove(player) == null && announced) {
                this.history.addChannelInfo(chatChannel, CommunityText.JOINED.format(this.getLocale(), member.getTaggedName()), player);
            }
        }

        if (!announced) {
            return;
        }

        for (Map.Entry<LinkPlayer, String> left : previous.entrySet()) {
            this.history.addChannelInfo(chatChannel, CommunityText.LEFT.format(this.getLocale(), left.getValue()), left.getKey());
        }
    }

    private void listMembers() {
        ChatChannel current = this.channels.findCurrent();

        if (current == null) {
            this.history.addError(CommunityText.NO_CHANNEL.get(this.getLocale()));

            return;
        }

        List<String> names = new ArrayList<>();

        for (PlayerPresence member : this.getMembers()) {
            names.add(member.getTaggedName());
        }

        this.history.addInfo(CommunityText.USERS.format(this.getLocale(), current.getName(), names.size(), String.join(LIST_SEPARATOR, names)));
    }

    private void describe(@NotNull String name) {
        if (name.isEmpty()) {
            this.history.addError(CommunityText.USAGE.format(this.getLocale(), CommunityText.HELP_WHOIS.get(this.getLocale())));

            return;
        }

        PlayerPresence player = this.players.findPlayer(name);

        if (player == null) {
            this.history.addError(CommunityText.UNKNOWN_PLAYER.format(this.getLocale(), name));

            return;
        }

        this.history.addInfo(CommunityText.USER_INFO.format(this.getLocale(), player.getTaggedName(), this.players.describeMod(player),
                                                            this.players.describeStatus(player)));
    }

    private void showHelp() {
        this.history.addInfo(CommunityText.HELP_TITLE.get(this.getLocale()));

        for (ChatCommand command : ChatCommand.values()) {
            this.history.addInfo(command.getHelp().get(this.getLocale()));
        }
    }

    private void addLine(@NotNull ChatChannel chatChannel, @NotNull ChatLine line, boolean backlog) {
        if (!this.community.isIgnored(line.getAuthor())) {
            this.history.addLine(chatChannel, line, backlog);
        }
    }


    /**
     * Called when a joined channel got a line, the session's own lines included; lines of ignored players are not handed out. The lines of
     * the channel's first content come before the channel is loaded ({@link ChatChannel#isLoaded()}).
     * <p>
     * Logs the lines of the channels the chat is in, the ones of the first content as backlog, not a line this chat says meanwhile; a blocked
     * player's lines are hidden.
     *
     * @param chatChannel the channel
     * @param line        the line
     */
    @Override
    public void onChatLine(@NotNull ChatChannel chatChannel, @NotNull ChatLine line) {
        if (this.channels.contains(chatChannel)) {
            this.addLine(chatChannel, line, !chatChannel.isLoaded() && !this.saying);
        }
    }

    /**
     * Called when a player came into a joined channel, left it, or its presence changed (status, mod, name). The members of the channel's
     * first content come before the channel is loaded ({@link ChatChannel#isLoaded()}).
     * <p>
     * Logs the other players who came into or left the channels the chat is in, and takes the members of the first content without notices.
     *
     * @param chatChannel the channel
     */
    @Override
    public void onMembersChanged(@NotNull ChatChannel chatChannel) {
        this.takeMembers(chatChannel, chatChannel.isLoaded());
    }

    /**
     * Called when a whisper arrived; whispers of ignored players are not handed out.
     * <p>
     * Logs the whisper and makes its sender the target of {@code /r}; a blocked player's whisper is hidden.
     *
     * @param whisper the whisper
     */
    @Override
    public void onWhisper(@NotNull Whisper whisper) {
        this.whispers.onWhisper(whisper);
    }

    /**
     * Called when the outcome of a sent whisper is known.
     * <p>
     * Logs a delivered whisper, followed by the target's away notice while the target shows away, or an error if the target is offline. The
     * away notice names no player; it and the offline error belong to the current channel.
     *
     * @param whisper the sent whisper
     * @param result  the outcome
     */
    @Override
    public void onWhisperResult(@NotNull Whisper whisper, @NotNull WhisperResult result) {
        this.whispers.onWhisperResult(whisper, result);
    }


    /**
     * Stops listening to the community when the network closes; the player stays in the channel until the network leaves it.
     */
    public void close() {
        this.community.removeListener(this);
    }
}
