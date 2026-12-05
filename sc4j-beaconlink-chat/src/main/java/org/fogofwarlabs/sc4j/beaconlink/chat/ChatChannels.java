package org.fogofwarlabs.sc4j.beaconlink.chat;

import org.fogofwarlabs.sc4j.beaconlink.api.LinkPlayer;
import org.fogofwarlabs.sc4j.beaconlink.api.community.ChatChannel;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * Holds the channels a {@link ChannelChat} is in, in the order it entered them, the current one among them, and the tagged names of each
 * channel's members by player, from which the join and departure notices are told.
 */
final class ChatChannels {
    private @Nullable ChatChannel current;

    private final @NotNull List<@NotNull ChatChannel> entered;
    private final @NotNull Map<@NotNull ChatChannel, @NotNull Map<@NotNull LinkPlayer, @NotNull String>> memberNames;

    /**
     * Creates a {@link ChatChannels} instance in no channel.
     */
    ChatChannels() {
        this.current = null;

        this.entered     = new ArrayList<>();
        this.memberNames = new HashMap<>();
    }

    /**
     * @return the current channel, or {@code null} without one
     */
    @Nullable ChatChannel getCurrent() {
        return this.current;
    }

    /**
     * Sets the current channel.
     *
     * @param chatChannel the channel, one the chat is in
     */
    void setCurrent(@NotNull ChatChannel chatChannel) {
        this.current = chatChannel;
    }

    /**
     * @return a copy of the channels the chat is in, in the order it entered them
     */
    @NotNull List<@NotNull ChatChannel> getEntered() {
        return List.copyOf(this.entered);
    }

    /**
     * Returns the tagged names of a channel's members by player, as the chat last saw them.
     *
     * @param chatChannel the channel
     * @return the names, which the caller may change, or {@code null} if the chat is not in the channel
     */
    @Nullable Map<@NotNull LinkPlayer, @NotNull String> getMemberNames(@NotNull ChatChannel chatChannel) {
        return this.memberNames.get(chatChannel);
    }

    /**
     * @param chatChannel a channel
     * @return {@code true} if the chat is in the channel, {@code false} otherwise
     */
    boolean contains(@NotNull ChatChannel chatChannel) {
        return this.entered.contains(chatChannel);
    }

    /**
     * Finds a channel the chat is in by its name.
     *
     * @param name the channel's name, as the session joined it
     * @return the channel, or {@code null} if the chat is not in it
     */
    @Nullable ChatChannel find(@NotNull String name) {
        for (ChatChannel candidate : this.entered) {
            if (candidate.getName().equals(name)) {
                return candidate;
            }
        }

        return null;
    }

    /**
     * Enters a channel and makes it the current one; its member names start empty.
     *
     * @param joined the joined channel
     * @return the channel's member names, for the caller to fill
     */
    @NotNull Map<@NotNull LinkPlayer, @NotNull String> enter(@NotNull ChatChannel joined) {
        Map<LinkPlayer, String> names = new LinkedHashMap<>();

        this.current = joined;

        if (!this.entered.contains(joined)) {
            this.entered.add(joined);
        }

        this.memberNames.put(joined, names);

        return names;
    }

    /**
     * Removes a channel; when it is the current one, the channel entered last of the others becomes the current one.
     *
     * @param chatChannel the channel
     */
    void remove(@NotNull ChatChannel chatChannel) {
        this.entered.remove(chatChannel);
        this.memberNames.remove(chatChannel);

        if (this.current == chatChannel) {
            this.current = this.entered.isEmpty() ? null : this.entered.getLast();
        }
    }
}
