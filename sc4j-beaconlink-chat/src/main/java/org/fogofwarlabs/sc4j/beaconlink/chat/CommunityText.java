package org.fogofwarlabs.sc4j.beaconlink.chat;

import org.fogofwarlabs.sc4j.base.text.TextCatalog;
import org.fogofwarlabs.sc4j.base.text.TranslatedText;
import org.fogofwarlabs.sc4j.beaconlink.api.ChannelFailure;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;
import java.util.MissingResourceException;

/**
 * Names the texts of the Beacon.Link community screens by their text key: the notice of a run without an account, player states, the
 * channel chat's notices, errors, input prefix and {@code /help}, the block actions, the room filter's choices and the notice of a join that
 * cannot connect. The texts are in the community catalog of this package ({@code community.properties} in English, one file per other
 * language: Korean, Simplified Chinese); a text with {@code {0}}, {@code {1}}, ... takes its values through {@link #format}.
 */
public enum CommunityText implements TranslatedText {
    /**
     * The placeholder of an unknown name or value, also shown for an empty list.
     */
    UNKNOWN,
    /**
     * The notice of a run without a Beacon.Link account.
     */
    NEEDS_ACCOUNT,

    /**
     * The status of an available player.
     */
    STATUS_AVAILABLE,
    /**
     * The status of an away player without an away text.
     */
    STATUS_AWAY,
    /**
     * The status of an away player with an away text.
     */
    STATUS_AWAY_TEXT,
    /**
     * The status of a player in a room.
     */
    STATUS_IN_ROOM,
    /**
     * The status of a player in a game.
     */
    STATUS_IN_GAME,
    /**
     * The status of an offline player.
     */
    STATUS_OFFLINE,
    /**
     * The mark of a player or room of another version of the mod.
     */
    OTHER_VERSION,

    /**
     * The filter choice that passes every value.
     */
    ANY,
    /**
     * The label of the room filter's latency choice.
     */
    LATENCY,
    /**
     * The room filter's choice of a good latency.
     */
    LATENCY_GOOD,
    /**
     * The room filter's choice of a fair latency.
     */
    LATENCY_FAIR,
    /**
     * The label of the room filter's largest capacity choice.
     */
    MAXIMUM_PLAYERS,
    /**
     * The label of the rooms of other versions of the mod.
     */
    OTHER_VERSIONS,
    /**
     * The label of the room filter's closed rooms choice.
     */
    CLOSED_GAMES,
    /**
     * The choice that lists the closed rooms.
     */
    SHOW,
    /**
     * The choice that hides the closed rooms.
     */
    HIDE,
    /**
     * The notice of an empty room list.
     */
    NO_GAMES,
    /**
     * The notice of a join whose channel to the host found no path
     * ({@link ChannelFailure#PAIR_CANNOT_CONNECT}).
     */
    CANNOT_CONNECT,

    /**
     * The notice of a player who came into the channel.
     */
    JOINED,
    /**
     * The notice of a player who left the channel.
     */
    LEFT,
    /**
     * The notice of the channel the player entered.
     */
    CHANNEL,
    /**
     * The notice of the channel the player left.
     */
    CHANNEL_LEFT,
    /**
     * The error of a line or command that needs a channel while the player is in none.
     */
    NO_CHANNEL,
    /**
     * The prefix of an incoming whisper.
     */
    WHISPER_FROM,
    /**
     * The prefix of a sent whisper and of the input while it whispers.
     */
    WHISPER_TO,
    /**
     * The error of a whisper to a player who is not online.
     */
    NOT_ONLINE,
    /**
     * The error of a name that names no player the chat finds.
     */
    UNKNOWN_PLAYER,
    /**
     * The error of an unknown slash command.
     */
    UNKNOWN_COMMAND,
    /**
     * The error of {@code /r} without an incoming whisper.
     */
    NO_REPLY,
    /**
     * The error of a line longer than a channel line takes.
     */
    TOO_LONG,
    /**
     * The error of a line over the chat rate.
     */
    TOO_FAST,
    /**
     * The error of a reached channel or friend limit.
     */
    LIMIT,
    /**
     * The error of a refused channel name.
     */
    INVALID_NAME,
    /**
     * The notice of going away without an away text.
     */
    AWAY_ON,
    /**
     * The notice of coming back from away.
     */
    AWAY_OFF,
    /**
     * The notice that a whispered player is away without an away text.
     */
    IS_AWAY,
    /**
     * The notice that a whispered player is away, with the player's away text.
     */
    IS_AWAY_TEXT,
    /**
     * The notice of an ignored player.
     */
    IGNORED,
    /**
     * The notice of a player removed from the ignore list.
     */
    UNIGNORED,
    /**
     * The notice of an added friend.
     */
    FRIEND_ADDED,
    /**
     * The notice of a removed friend.
     */
    FRIEND_REMOVED,
    /**
     * The answer of {@code /friends list}.
     */
    FRIENDS,
    /**
     * The answer of {@code /who}: the channel, its member count and its members.
     */
    USERS,
    /**
     * The answer of {@code /whois}: the tagged name, the mod and the status.
     */
    USER_INFO,
    /**
     * The error of a command without its arguments, with the command's help line.
     */
    USAGE,
    /**
     * The prefix of the input while it says lines in a channel.
     */
    INPUT_CHANNEL,
    /**
     * The action that blocks a player.
     */
    BLOCK,
    /**
     * The action that stops blocking a player.
     */
    UNBLOCK,
    /**
     * The notice of a blocked player.
     */
    BLOCKED,
    /**
     * The notice of a player removed from the block list.
     */
    UNBLOCKED,

    /**
     * The title of {@code /help}.
     */
    HELP_TITLE,
    /**
     * The help line of {@code /join}.
     */
    HELP_JOIN,
    /**
     * The help line of {@code /leave}.
     */
    HELP_LEAVE,
    /**
     * The help line of {@code /w}.
     */
    HELP_WHISPER,
    /**
     * The help line of {@code /r}.
     */
    HELP_REPLY,
    /**
     * The help line of {@code /me}.
     */
    HELP_EMOTE,
    /**
     * The help line of {@code /who}.
     */
    HELP_WHO,
    /**
     * The help line of {@code /whois}.
     */
    HELP_WHOIS,
    /**
     * The help line of {@code /ignore}.
     */
    HELP_IGNORE,
    /**
     * The help line of {@code /unignore}.
     */
    HELP_UNIGNORE,
    /**
     * The help line of {@code /friends}.
     */
    HELP_FRIENDS,
    /**
     * The help line of {@code /away}.
     */
    HELP_AWAY,
    /**
     * The help line of {@code /help}.
     */
    HELP_HELP;

    private static final @NotNull TextCatalog CATALOG = new TextCatalog("org.fogofwarlabs.sc4j.beaconlink.chat.community",
                                                                        CommunityText.class.getClassLoader());
    private static final @NotNull String KEY_PREFIX = "community.";

    private final @NotNull String translationKey;

    CommunityText() {
        this.translationKey = KEY_PREFIX + this.name().toLowerCase(Locale.ROOT);
    }

    /**
     * @return the key of the text in the community catalog, {@code community.} and the lowercase name
     */
    @Override
    public @NotNull String getTranslationKey() {
        return this.translationKey;
    }


    /**
     * Returns the text of a locale from the community catalog.
     *
     * @param locale the locale of the texts
     * @return the text of the locale's language, the English text for a language the catalog does not have
     * @throws MissingResourceException if the catalog lacks the text
     */
    public @NotNull String get(@NotNull Locale locale) {
        return CATALOG.get(this, locale);
    }

    /**
     * Returns the text of a locale with its values.
     *
     * @param locale the locale of the texts
     * @param values the values of the text's {@code {0}}, {@code {1}}, ... placeholders in order
     * @return the formatted text
     * @throws MissingResourceException if the catalog lacks the text
     */
    public @NotNull String format(@NotNull Locale locale, @NotNull Object @NotNull ... values) {
        return CATALOG.format(this, locale, values);
    }
}
