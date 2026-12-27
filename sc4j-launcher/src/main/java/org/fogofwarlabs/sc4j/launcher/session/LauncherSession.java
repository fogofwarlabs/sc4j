package org.fogofwarlabs.sc4j.launcher.session;

import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.beaconlink.api.*;
import org.fogofwarlabs.sc4j.beaconlink.api.community.ChatChannel;
import org.fogofwarlabs.sc4j.beaconlink.api.community.CommunitySession;
import org.fogofwarlabs.sc4j.beaconlink.api.community.PlayerPresence;
import org.fogofwarlabs.sc4j.beaconlink.api.community.PlayerStatus;
import org.fogofwarlabs.sc4j.beaconlink.chat.ChannelChat;
import org.fogofwarlabs.sc4j.beaconlink.client.BeaconLinkClient;
import org.fogofwarlabs.sc4j.beaconlink.client.ClientBeaconLink;
import org.fogofwarlabs.sc4j.beaconlink.client.ClientSetup;
import org.fogofwarlabs.sc4j.beaconlink.peer.account.Account;
import org.fogofwarlabs.sc4j.beaconlink.peer.account.AccountLock;
import org.fogofwarlabs.sc4j.beaconlink.peer.bootstrap.KnownNodes;
import org.fogofwarlabs.sc4j.beaconlink.protocol.ProtocolClock;
import org.fogofwarlabs.sc4j.beaconlink.protocol.file.ConfiguredNode;
import org.fogofwarlabs.sc4j.install.BeaconLinkFiles;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.install.runtime.RuntimeProgram;
import org.fogofwarlabs.sc4j.net.nat.firewall.FirewallState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/**
 * Runs the Beacon.Link session of the logged-in account in the launcher: one connection of the account, beside the account's runs and
 * other devices, that shows the account "in the launcher" ({@link ParticipantIdentity#ofLauncher}) to its friends.
 * <p>
 * Its chat is the engine's channel chat ({@link ChannelChat}), which runs from {@link #openChat} on: it joins the shared channel
 * {@value ChannelChat#SHARED_CHANNEL} once the session is connected, keeps up to {@value CommunitySession#MAXIMUM_CHANNELS} channels and lists
 * the channels of the launcher users. A failed connection is opened again after ten seconds, and the chat joins again the channels it was in.
 * <p>
 * Whispers are recorded from the community's whisper events: those the launcher sends, with their outcome, and those the account receives.
 * The chat's own whisper entries are not kept; its notices after a whisper are.
 * <p>
 * The session is a {@link ClientBeaconLink} without an embedded peer. It runs single-threaded in a durable task of the blocking lane of a
 * work scope of its own, which its close closes: the task holds a shared {@link AccountLock} on the account, opens the session, then polls it, runs the commands the launcher
 * queues and, when the shown state changed, hands new immutable views to the publisher (the JavaFX thread in the launcher), which installs them
 * and calls the change listener. {@link #close()} or the close of the work scope ends the task; the time between connection tries is read from
 * the session's clock.
 */
public final class LauncherSession implements LauncherSessionView {
    /**
     * The most chat entries the session keeps: the chat's history for each channel it can be in.
     */
    public static final int MAXIMUM_CHAT_ENTRIES = ChannelChat.HISTORY * CommunitySession.MAXIMUM_CHANNELS;
    /**
     * The time from a connection try to the next while the session runs no connection, in milliseconds of the session's clock.
     */
    static final long RECONNECT_MILLIS = 10_000L;

    private static final @NotNull Logger LOGGER = Logger.of(LauncherSession.class);
    private static final @NotNull String WORK_SCOPE_NAME = "launcher-session";
    private static final @NotNull String TASK_LABEL = "sc4j-launcher-session";
    private static final long POLL_MILLIS = 20L;
    private static final @NotNull SemanticVersion DEVELOPMENT_VERSION = SemanticVersion.parse("0.0.0-development");

    /**
     * Creates and starts a {@link LauncherSession} instance for an account of an install, with the user's node list once saved, else the
     * shipped seed list, and the install's shared peers file, without an embedded peer. It also checks the firewall for the Java program the
     * launcher starts runs with ({@link RuntimeFirewall}).
     *
     * @param install         the install
     * @param account         the account
     * @param launcherVersion the launcher's version, shown in the session's presence
     * @param publisher       runs the publication of new views: the JavaFX thread
     * @param parent          the scope the session's work scope opens in
     * @return the started {@link LauncherSession} instance
     * @throws IllegalStateException if the parent scope is closed
     */
    public static @NotNull LauncherSession open(@NotNull InstallLayout install, @NotNull Account account, @NotNull String launcherVersion,
                                                @NotNull Executor publisher, @NotNull WorkScope parent) {
        WorkScope work = parent.openChild(WORK_SCOPE_NAME);
        BeaconLinkFiles beaconLinkFiles = install.getBeaconLinkFiles();
        List<ConfiguredNode> configuredNodes;

        try {
            configuredNodes = KnownNodes.readConfiguredNodes(beaconLinkFiles.getNodesFile(), beaconLinkFiles.getSeedsFile());
        } catch (IOException exception) {
            LOGGER.warning("BEACON.LINK: the launcher session of {0} starts without configured nodes: {1}", account.getTaggedName(),
                           exception.getMessage());

            configuredNodes = List.of();
        }

        ClientSetup setup = ClientSetup.of(account, configuredNodes, beaconLinkFiles.getPeersFile());
        RuntimeFirewall firewall = RuntimeFirewall.create(
                RuntimeProgram.getCurrentJavaProgram(),
                work.getBlocking()
        );

        try {
            return start(account, ClientBeaconLink.createWithoutPeer(setup, createIdentity(launcherVersion), work), firewall, publisher,
                         ProtocolClock.SYSTEM, work);
        } catch (RuntimeException exception) {
            work.close();

            throw exception;
        }
    }

    /**
     * Creates a {@link LauncherSession} instance for an account and starts it in a durable task of the blocking lane of the session's work
     * scope; the session shows {@link SessionState#CONNECTING} until the task published its first views.
     *
     * @param account   the account
     * @param link      the account's Beacon.Link, whose sessions run no embedded peer; the session closes it
     * @param firewall  the firewall check of the Java program the launcher starts runs with, which the session starts
     * @param publisher runs the publication of new views: the JavaFX thread in the launcher
     * @param clock     the clock of the time between connection tries
     * @param work      the session's work scope, which runs its task, its Beacon.Link and its firewall check; the session closes it
     * @return the started {@link LauncherSession} instance
     * @throws IllegalStateException if the work scope is closed
     */
    public static @NotNull LauncherSession start(@NotNull Account account, @NotNull ClientBeaconLink link, @NotNull RuntimeFirewall firewall,
                                                 @NotNull Executor publisher, @NotNull ProtocolClock clock, @NotNull WorkScope work) {
        LauncherSession session = new LauncherSession(account, link, firewall, publisher, clock, work);

        try {
            work.getBlocking().executeDurable(TASK_LABEL, session::run);
        } catch (IllegalStateException exception) {
            link.close();

            throw exception;
        }

        firewall.check();

        return session;
    }

    /**
     * Creates the participant identity the launcher's sessions show ({@link ParticipantIdentity#ofLauncher}), with the launcher's version, or
     * {@code 0.0.0-development} for a development build without one.
     *
     * @param launcherVersion the launcher's version
     * @return the created {@link ParticipantIdentity} instance
     */
    public static @NotNull ParticipantIdentity createIdentity(@NotNull String launcherVersion) {
        SemanticVersion version;

        try {
            version = SemanticVersion.parse(launcherVersion);
        } catch (IllegalArgumentException exception) {
            version = DEVELOPMENT_VERSION;
        }

        return ParticipantIdentity.ofLauncher(version);
    }

    private static @NotNull SessionFailure toSessionFailure(@NotNull LinkFailure failure) {
        return switch (failure) {
            case NO_NODES_CONFIGURED -> SessionFailure.NO_NODES;
            case NO_NODE_ANSWERED -> SessionFailure.NO_ANSWER;
            case ALL_NODES_REFUSED, ROOM_REFUSED -> SessionFailure.REFUSED;
            case TOO_MANY_CONNECTIONS -> SessionFailure.TOO_MANY_DEVICES;
            case SIGNED_OUT -> SessionFailure.SIGNED_OUT;
        };
    }

    private static @NotNull FriendState toFriendState(@NotNull PlayerPresence presence) {
        return switch (presence.getStatus()) {
            case AVAILABLE -> presence.isInLauncher() ? FriendState.IN_LAUNCHER : FriendState.ONLINE;
            case AWAY -> FriendState.AWAY;
            case IN_ROOM -> FriendState.IN_ROOM;
            case IN_GAME -> FriendState.IN_GAME;
        };
    }


    private final @NotNull Account account;
    private final @NotNull ClientBeaconLink link;
    private final @NotNull RuntimeFirewall firewall;
    private final @NotNull Executor publisher;
    private final @NotNull ProtocolClock clock;
    private final @NotNull WorkScope work;

    private final @NotNull FriendCode friendCode;

    private final @NotNull BlockingQueue<@NotNull Runnable> commands;
    private final @NotNull CountDownLatch stopped;

    private final @NotNull Map<@NotNull FriendCode, @NotNull String> names;
    private final @NotNull WhisperLog whispers;
    private final @NotNull SessionChat chat;

    private @Nullable BeaconLinkClient connection;
    private @Nullable CommunitySession community;
    private long connectMillis;

    private @NotNull SelfStatus status;
    private @NotNull String awayText;

    private @NotNull SelfView lastSelf;
    private @NotNull List<@NotNull FriendView> lastFriends;
    private @NotNull List<@NotNull WhisperView> lastWhispers;
    private @NotNull List<@NotNull ChannelView> lastChannels;
    private @NotNull List<@NotNull ChannelView> lastKnownChannels;
    private @NotNull List<@NotNull ChatEntryView> lastChatEntries;

    private volatile @NotNull SelfView self;
    private volatile @NotNull List<@NotNull FriendView> friends;
    private volatile @NotNull List<@NotNull WhisperView> whisperViews;
    private volatile @NotNull List<@NotNull ChannelView> channels;
    private volatile @NotNull List<@NotNull ChannelView> knownChannels;
    private volatile @NotNull List<@NotNull ChatEntryView> chatEntryViews;

    private volatile @Nullable Runnable listener;

    private volatile boolean closed;

    private LauncherSession(@NotNull Account account, @NotNull ClientBeaconLink link, @NotNull RuntimeFirewall firewall,
                            @NotNull Executor publisher, @NotNull ProtocolClock clock, @NotNull WorkScope work) {
        this.account   = account;
        this.link      = link;
        this.firewall  = firewall;
        this.publisher = publisher;
        this.clock     = clock;
        this.work      = work;

        this.friendCode = FriendCode.of(account.getKey().getBytes());

        this.commands = new LinkedBlockingQueue<>();
        this.stopped  = new CountDownLatch(1);

        this.names    = new HashMap<>();
        this.whispers = new WhisperLog(this.names);
        this.chat     = new SessionChat();

        this.connection    = null;
        this.community     = null;
        this.connectMillis = 0L;

        this.status   = SelfStatus.ONLINE;
        this.awayText = "";

        this.lastSelf          = new SelfView(SessionState.CONNECTING, SelfStatus.ONLINE, "", 0,
                                              null, LinkConnectivity.UNKNOWN, FirewallState.CHECKING);
        this.lastFriends       = List.of();
        this.lastWhispers      = List.of();
        this.lastChannels      = List.of();
        this.lastKnownChannels = List.of();
        this.lastChatEntries   = List.of();

        this.self           = this.lastSelf;
        this.friends        = this.lastFriends;
        this.whisperViews   = this.lastWhispers;
        this.channels       = this.lastChannels;
        this.knownChannels  = this.lastKnownChannels;
        this.chatEntryViews = this.lastChatEntries;

        this.listener = null;

        this.closed = false;
    }

    /**
     * @return the account's own state and status
     */
    @Override
    public @NotNull SelfView getSelf() {
        return this.self;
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
        return this.friends;
    }

    /**
     * @return the whispers the account received and sent while logged in, the oldest first; the oldest give way after a hundred
     */
    @Override
    public @NotNull List<@NotNull WhisperView> getWhispers() {
        return this.whisperViews;
    }

    /**
     * @return the channels the account's chat is in, in the order it joined them, with their members; empty until the chat opened and while the session runs no connection
     */
    @Override
    public @NotNull List<@NotNull ChannelView> getChannels() {
        return this.channels;
    }

    /**
     * @return the channels the session knows of among the launcher users and the channels the chat is in, the most members first, without members; empty until the chat opened
     */
    @Override
    public @NotNull List<@NotNull ChannelView> getKnownChannels() {
        return this.knownChannels;
    }

    /**
     * Returns the entries of the account's chat: the lines, notices and command answers of every channel it is in, without whispers
     * ({@link #getWhispers()}). The oldest give way after {@value #MAXIMUM_CHAT_ENTRIES}.
     *
     * @return the entries of the account's chat, the oldest first
     */
    @Override
    public @NotNull List<@NotNull ChatEntryView> getChatEntries() {
        return this.chatEntryViews;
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
        this.commands.add(() -> {
            CommunitySession opened = this.community;

            this.status   = status;
            this.awayText = status == SelfStatus.AWAY ? awayText : "";

            if (opened != null) {
                opened.setStatus(status == SelfStatus.AWAY ? PlayerStatus.AWAY : PlayerStatus.AVAILABLE);
                opened.setAwayText(this.awayText);
            }
        });
    }

    /**
     * Adds a friend: the session follows the player's presence, and every process of the account keeps the friend.
     *
     * @param friend the player's friend code
     */
    @Override
    public void addFriend(@NotNull FriendCode friend) {
        this.runOnCommunity(opened -> {
            LinkPlayer player = LinkPlayer.of(friend.getKey());

            if (!opened.getFriends().contains(player)) {
                opened.addFriend(player);
            }
        });
    }

    /**
     * Removes a friend, for every process of the account.
     *
     * @param friend the friend's code
     */
    @Override
    public void removeFriend(@NotNull FriendCode friend) {
        this.runOnCommunity(opened -> opened.removeFriend(LinkPlayer.of(friend.getKey())));
    }

    /**
     * Ignores a player or stops ignoring it, for every process of the account: an ignored player's whispers are not shown.
     *
     * @param player  the player's friend code
     * @param ignored whether the account ignores the player
     */
    @Override
    public void setIgnored(@NotNull FriendCode player, boolean ignored) {
        this.runOnCommunity(opened -> {
            if (ignored) {
                opened.ignore(LinkPlayer.of(player.getKey()));
            } else {
                opened.unignore(LinkPlayer.of(player.getKey()));
            }
        });
    }

    /**
     * Whispers to a player whose presence the session holds; the whisper shows in the whispers, with its outcome when it is known.
     *
     * @param player the player's friend code
     * @param text   the text, at most {@value ChatChannel#MAXIMUM_TEXT_LENGTH} UTF-8 bytes
     */
    @Override
    public void whisper(@NotNull FriendCode player, @NotNull String text) {
        this.runOnCommunity(opened -> this.whispers.addSent(player, text, opened.whisper(LinkPlayer.of(player.getKey()), text)));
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
        this.commands.add(() -> this.chat.open(locale));
    }

    /**
     * Changes the locale of the chat's notices and command answers: the entries the chat adds from then on use it. Before {@link #openChat}
     * it does nothing.
     *
     * @param locale the locale
     */
    @Override
    public void setChatLocale(@NotNull Locale locale) {
        this.commands.add(() -> this.chat.setLocale(locale));
    }

    /**
     * Joins a channel; the chat keeps the channels it is in. A refused name or the channel limit shows as an error entry.
     *
     * @param name the channel name
     */
    @Override
    public void joinChannel(@NotNull String name) {
        this.runOnCommunity(opened -> this.chat.join(name));
    }

    /**
     * Leaves a channel the chat is in.
     *
     * @param channel the channel's name, as the chat joined it
     */
    @Override
    public void leaveChannel(@NotNull String channel) {
        this.runOnCommunity(opened -> this.chat.leave(channel));
    }

    /**
     * Runs a line typed in a channel the chat is in: a slash command ({@code /help} lists them) or a line said in the channel.
     *
     * @param channel the channel's name, as the chat joined it
     * @param text    the typed text
     */
    @Override
    public void submitChat(@NotNull String channel, @NotNull String text) {
        this.runOnCommunity(opened -> this.chat.submit(channel, text));
    }

    /**
     * Signs the account out on its other devices; this launcher stays logged in. Does nothing unless the session is
     * {@link SessionState#CONNECTED}.
     */
    @Override
    public void signOutOtherDevices() {
        this.commands.add(() -> {
            BeaconLinkSession opened = this.connection;

            if (opened != null && opened.getFailure() == null && opened.getObservedAddress() != null) {
                opened.signOutOtherDevices();
            }
        });
    }

    /**
     * Asks the user to allow connections that other computers start to the launcher and to the Java program it starts runs with, through
     * the operating system's approval: one request for each of them that the firewall has no rule for or blocks
     * ({@link SelfView#getFirewall()}).
     */
    @Override
    public void requestFirewallAllow() {
        this.commands.add(() -> {
            BeaconLinkClient opened = this.connection;

            if (opened != null) {
                opened.requestFirewallAllow();
            }

            this.firewall.requestAllow();
        });
    }

    private void runOnCommunity(@NotNull Consumer<@NotNull CommunitySession> command) {
        this.commands.add(() -> {
            CommunitySession opened = this.community;

            if (opened == null) {
                return;
            }

            try {
                command.accept(opened);
            } catch (IllegalArgumentException | IllegalStateException exception) {
                // A refused command (the account's own player, a full list) changes nothing.
                LOGGER.warning("BEACON.LINK: the launcher session refused a command: {0}", exception.getMessage());
            }
        });
    }


    private void run() {
        try {
            this.runLocked();
        } finally {
            this.stopped.countDown();
        }
    }

    private void runLocked() {
        AccountLock use;

        try {
            use = AccountLock.acquire(this.account);
        } catch (IOException exception) {
            LOGGER.warning("BEACON.LINK: the launcher cannot use the account {0}: {1}", this.account.getTaggedName(), exception.getMessage());

            this.runWithoutConnection();
            this.link.close();

            return;
        }

        try {
            this.openConnection();

            while (this.isRunning()) {
                this.runCommands();
                this.reconnect();
                this.poll();
                this.openChatWhenConnected();
                this.publish();
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        } finally {
            BeaconLinkSession opened = this.connection;

            this.chat.close();

            if (opened != null) {
                opened.close();
            }

            this.link.close();
            use.close();
        }
    }

    /**
     * Keeps the views of a session that could not start until it is closed: the status the user sets is still shown.
     */
    private void runWithoutConnection() {
        try {
            while (this.isRunning()) {
                this.runCommands();
                this.publish();
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    private boolean isRunning() {
        return !this.closed && !this.work.isClosed();
    }

    private void openConnection() {
        this.connectMillis = this.clock.getEpochMillis();

        try {
            BeaconLinkClient opened = this.link.open();
            CommunitySession openedCommunity = opened.getCommunity();

            openedCommunity.addListener(this.whispers);

            this.connection = opened;
            this.community  = openedCommunity;

            LOGGER.info("BEACON.LINK: launcher session of {0} opened", this.account.getTaggedName());
        } catch (IOException | RuntimeException exception) {
            LOGGER.exception(LogLevel.WARNING, exception, "BEACON.LINK: the launcher session of {0} could not start.", this.account.getTaggedName());
        }
    }

    /**
     * Opens the connection again {@value #RECONNECT_MILLIS} ms after the last try while the session runs none.
     */
    private void reconnect() {
        if (this.connection == null && this.clock.getEpochMillis() - this.connectMillis >= RECONNECT_MILLIS) {
            this.openConnection();
        }
    }

    /**
     * Opens the chat once the session is connected, after {@link #openChat} ({@link SessionChat#openWhenConnected}).
     */
    private void openChatWhenConnected() {
        BeaconLinkSession opened = this.connection;
        CommunitySession openedCommunity = this.community;

        if (opened != null && openedCommunity != null && opened.getFailure() == null && opened.getObservedAddress() != null) {
            this.chat.openWhenConnected(openedCommunity);
        }
    }

    /**
     * Waits for a command at most one poll interval, then carries out the waiting commands in their order.
     */
    private void runCommands() throws InterruptedException {
        Runnable command = this.commands.poll(POLL_MILLIS, TimeUnit.MILLISECONDS);

        while (command != null) {
            command.run();
            command = this.commands.poll();
        }
    }

    private void poll() {
        BeaconLinkSession opened = this.connection;

        if (opened == null) {
            return;
        }

        try {
            opened.poll();
        } catch (IOException exception) {
            LOGGER.exception(LogLevel.WARNING, exception, "BEACON.LINK: the launcher session of {0} stopped.", this.account.getTaggedName());

            this.chat.suspend();
            opened.close();

            this.connection = null;
            this.community  = null;
        }
    }

    /**
     * Hands the current views to the publisher when they differ from the views handed last.
     */
    private void publish() {
        SelfView currentSelf = this.createSelf();
        List<FriendView> currentFriends = this.createFriends();
        List<WhisperView> currentWhispers = this.whispers.createViews();
        List<ChannelView> currentChannels = this.createChannels();
        List<ChannelView> currentKnownChannels = this.chat.createKnownChannels();
        List<ChatEntryView> currentChatEntries = this.chat.getEntries();

        if (currentSelf.equals(this.lastSelf) && currentFriends.equals(this.lastFriends) && currentWhispers.equals(this.lastWhispers) &&
            currentChannels.equals(this.lastChannels) && currentKnownChannels.equals(this.lastKnownChannels) &&
            currentChatEntries.equals(this.lastChatEntries)) {
            return;
        }

        List<WhisperView> publishedWhispers = List.copyOf(currentWhispers);
        List<ChatEntryView> publishedChatEntries = List.copyOf(currentChatEntries);

        this.lastSelf          = currentSelf;
        this.lastFriends       = currentFriends;
        this.lastWhispers      = publishedWhispers;
        this.lastChannels      = currentChannels;
        this.lastKnownChannels = currentKnownChannels;
        this.lastChatEntries   = publishedChatEntries;

        this.publisher.execute(() -> {
            if (this.closed) {
                return;
            }

            this.self           = currentSelf;
            this.friends        = currentFriends;
            this.whisperViews   = publishedWhispers;
            this.channels       = currentChannels;
            this.knownChannels  = currentKnownChannels;
            this.chatEntryViews = publishedChatEntries;

            Runnable changed = this.listener;

            if (changed != null) {
                changed.run();
            }
        });
    }

    private @NotNull SelfView createSelf() {
        BeaconLinkClient opened = this.connection;
        CommunitySession openedCommunity = this.community;
        FirewallState firewall = opened == null ? this.lastSelf.getFirewall()
                                                : RuntimeFirewall.combine(opened.getFirewallState(), this.firewall.getState());

        if (opened == null || openedCommunity == null) {
            return new SelfView(SessionState.OFFLINE, this.status, this.awayText, 0, SessionFailure.NOT_STARTED, LinkConnectivity.UNKNOWN, firewall);
        }

        LinkFailure failure = opened.getFailure();

        if (failure != null) {
            return new SelfView(SessionState.OFFLINE, this.status, this.awayText, 0, toSessionFailure(failure), LinkConnectivity.UNKNOWN, firewall);
        }

        if (opened.getObservedAddress() == null) {
            return new SelfView(SessionState.CONNECTING, this.status, this.awayText, 0, null, opened.getConnectivity(), firewall);
        }

        return new SelfView(SessionState.CONNECTED, this.status, this.awayText, openedCommunity.getSelf().getDeviceCount(), null,
                            opened.getConnectivity(), firewall);
    }

    private @NotNull List<@NotNull FriendView> createFriends() {
        CommunitySession openedCommunity = this.community;

        if (openedCommunity == null) {
            return List.of();
        }

        List<FriendView> created = new ArrayList<>();

        for (LinkPlayer player : openedCommunity.getFriends()) {
            FriendCode code = FriendCode.of(player.getKey());
            PlayerPresence presence = openedCommunity.getPresence(player);

            if (presence == null) {
                String name = this.names.getOrDefault(code, player.getTagText());

                created.add(new FriendView(code, name, FriendState.OFFLINE, null, "", 0, openedCommunity.isIgnored(player)));

                continue;
            }

            created.add(this.createPlayerView(openedCommunity, presence));
        }

        created.sort(Comparator.comparing((FriendView friend) -> friend.getState() == FriendState.OFFLINE)
                               .thenComparing(FriendView::getTaggedName, String.CASE_INSENSITIVE_ORDER));

        return List.copyOf(created);
    }

    private @NotNull List<@NotNull ChannelView> createChannels() {
        CommunitySession openedCommunity = this.community;
        ChannelChat openedChat = this.chat.getChat();

        if (openedCommunity == null || openedChat == null) {
            return List.of();
        }

        List<ChannelView> created = new ArrayList<>();

        for (ChatChannel joined : openedChat.getChannels()) {
            List<FriendView> members = new ArrayList<>();

            for (PlayerPresence member : openedChat.getMembers(joined)) {
                PlayerPresence merged = openedCommunity.getPresence(member.getPlayer());

                members.add(this.createPlayerView(openedCommunity, merged != null ? merged : member));
            }

            created.add(new ChannelView(joined.getName(), members.size(), members));
        }

        return List.copyOf(created);
    }

    /**
     * Creates the view of a player whose presence the session holds and records the player's name.
     */
    private @NotNull FriendView createPlayerView(@NotNull CommunitySession openedCommunity, @NotNull PlayerPresence presence) {
        FriendCode code = FriendCode.of(presence.getPlayer().getKey());
        String modId = presence.isInLauncher() ? null : presence.getModId();

        this.names.put(code, presence.getTaggedName());

        return new FriendView(code, presence.getTaggedName(), toFriendState(presence), modId, presence.getAwayText(), presence.getDeviceCount(),
                              openedCommunity.isIgnored(presence.getPlayer()));
    }


    /**
     * Ends the session: other players stop seeing the account in this launcher. The views do not change after it and the listener is no longer
     * called. The account's other connections stay open, and a running game goes on.
     * <p>
     * It waits for the session's task, which publishes a presence that expires within seconds, unregisters, merges the learned peers into the
     * shared peers file and releases the account, then closes the session's work scope. Closing a closed session does nothing.
     */
    @Override
    public synchronized void close() {
        if (this.closed) {
            return;
        }

        this.closed   = true;
        this.listener = null;

        // Wakes the task from its wait for a command.
        this.commands.add(() -> {
        });

        try {
            this.stopped.await();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }

        this.work.close();
    }
}
