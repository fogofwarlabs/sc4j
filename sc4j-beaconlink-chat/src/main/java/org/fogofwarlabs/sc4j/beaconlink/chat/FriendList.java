package org.fogofwarlabs.sc4j.beaconlink.chat;

import org.fogofwarlabs.sc4j.beaconlink.api.LinkPlayer;
import org.fogofwarlabs.sc4j.beaconlink.api.community.CommunitySession;
import org.fogofwarlabs.sc4j.beaconlink.api.community.PlayerPresence;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Manages the friends of a {@link ChannelChat} on the community session's friend list: adding and removing a friend with its log notice, and
 * the {@code /friends} command.
 */
final class FriendList {
    private static final @NotNull String ADD_ACTION = "add";
    private static final @NotNull String REMOVE_ACTION = "remove";
    private static final @NotNull String LIST_ACTION = "list";

    private final @NotNull CommunitySession community;
    private final @NotNull ChatLanguage language;

    private final @NotNull ChatPlayers players;
    private final @NotNull ChatHistory history;

    /**
     * Creates a {@link FriendList} instance.
     *
     * @param community the community session, which holds the friends
     * @param language  the language of the texts
     * @param players   the players of the chat
     * @param history   the log of the chat
     */
    FriendList(@NotNull CommunitySession community, @NotNull ChatLanguage language, @NotNull ChatPlayers players, @NotNull ChatHistory history) {
        this.community = community;
        this.language  = language;

        this.players = players;
        this.history = history;
    }

    /**
     * @return the friends, in the order they were added
     */
    @NotNull List<@NotNull LinkPlayer> getFriends() {
        return this.community.getFriends();
    }

    /**
     * @param member a member
     * @return {@code true} if the member is one of this player's friends, {@code false} otherwise
     */
    boolean isFriend(@NotNull PlayerPresence member) {
        return this.community.getFriends().contains(member.getPlayer());
    }


    /**
     * Adds a friend by tagged name ({@code Name#tag}) or by a name one player the session sees has; an unknown name or the friend limit is
     * logged as an error.
     *
     * @param name the tagged name or the name
     * @return {@code true} if the player is a friend now, {@code false} otherwise
     */
    boolean add(@NotNull String name) {
        String stripped = name.strip();
        PlayerPresence player = this.players.findPlayer(stripped);

        if (player == null || this.players.isSelf(player)) {
            this.history.addError(CommunityText.UNKNOWN_PLAYER.format(this.getLocale(), stripped));

            return false;
        }

        if (this.community.getFriends().contains(player.getPlayer())) {
            return true;
        }

        try {
            this.community.addFriend(player.getPlayer());
        } catch (IllegalStateException exception) {
            this.history.addError(CommunityText.LIMIT.get(this.getLocale()));

            return false;
        }

        this.players.rememberName(player.getPlayer(), player.getTaggedName());
        this.history.addInfo(CommunityText.FRIEND_ADDED.format(this.getLocale(), player.getTaggedName()));

        return true;
    }

    /**
     * Removes a friend.
     *
     * @param player the friend
     */
    void remove(@NotNull LinkPlayer player) {
        String name = this.players.getTaggedName(player);

        this.community.removeFriend(player);
        this.history.addInfo(CommunityText.FRIEND_REMOVED.format(this.getLocale(), name));
    }

    /**
     * Runs {@code /friends}: lists the friends without an action or with {@code list}, else adds or removes the named player.
     *
     * @param arguments the typed text after the command
     */
    void run(@NotNull String arguments) {
        int space = arguments.indexOf(' ');
        String action = (space < 0 ? arguments : arguments.substring(0, space)).toLowerCase(Locale.ROOT);
        String name = space < 0 ? "" : arguments.substring(space + 1).strip();

        if (action.isEmpty() || action.equals(LIST_ACTION)) {
            this.list();

            return;
        }

        boolean adding = action.equals(ADD_ACTION);

        if (!adding && !action.equals(REMOVE_ACTION) || name.isEmpty()) {
            this.history.addError(CommunityText.USAGE.format(this.getLocale(), CommunityText.HELP_FRIENDS.get(this.getLocale())));

            return;
        }

        if (adding) {
            this.add(name);

            return;
        }

        PlayerPresence player = this.players.findPlayer(name);

        if (player == null || this.players.isSelf(player)) {
            this.history.addError(CommunityText.UNKNOWN_PLAYER.format(this.getLocale(), name));

            return;
        }

        this.remove(player.getPlayer());
    }

    private void list() {
        List<String> names = new ArrayList<>();

        for (LinkPlayer friend : this.community.getFriends()) {
            names.add(this.players.getTaggedName(friend));
        }

        this.history.addInfo(CommunityText.FRIENDS.format(this.getLocale(), names.isEmpty() ? CommunityText.UNKNOWN.get(this.getLocale())
                                                                                            : String.join(ChannelChat.LIST_SEPARATOR, names)));
    }

    private @NotNull Locale getLocale() {
        return this.language.getLocale();
    }
}
