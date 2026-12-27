package org.fogofwarlabs.sc4j.beaconlink.api.community;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkPlayer;
import org.fogofwarlabs.sc4j.beaconlink.api.ParticipantIdentity;
import org.fogofwarlabs.sc4j.net.LatencyEstimate;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Holds what a player's presence tells: the player, its display name (shown with the player's tag, {@code Name#abcd12}), the mod it runs
 * (id and version) and whether that is this run's session identity (the two can play together), its status and away text, the channels it
 * chats in, the estimated round trip time to the player and the number of the player's live connections (devices) it was merged from.
 */
public final class PlayerPresence {
    private final @NotNull LinkPlayer player;
    private final @NotNull String name;

    private final @NotNull String modId;
    private final @NotNull String modVersion;
    private final boolean playableTogether;

    private final @NotNull PlayerStatus status;
    private final @NotNull String awayText;

    private final @NotNull List<@NotNull String> channels;

    private final @NotNull LatencyEstimate latency;
    private final int deviceCount;

    /**
     * Creates a {@link PlayerPresence} instance of one device without an away text.
     *
     * @param player           the player
     * @param name             the player's display name
     * @param modId            the id of the mod the player runs
     * @param modVersion       the version of the mod the player runs
     * @param playableTogether whether the player runs this run's session identity, so that the two can play together
     * @param status           the player's status
     * @param channels         the names of the channels the player chats in, in the order it joined them, empty for none
     * @param latency          the estimated round trip time to the player
     */
    public PlayerPresence(@NotNull LinkPlayer player, @NotNull String name, @NotNull String modId, @NotNull String modVersion,
                          boolean playableTogether, @NotNull PlayerStatus status, @NotNull List<@NotNull String> channels,
                          @NotNull LatencyEstimate latency) {
        this(player, name, modId, modVersion, playableTogether, status, "", channels, latency, 1);
    }

    /**
     * Creates a {@link PlayerPresence} instance.
     *
     * @param player           the player
     * @param name             the player's display name
     * @param modId            the id of the mod the player runs
     * @param modVersion       the version of the mod the player runs
     * @param playableTogether whether the player runs this run's session identity, so that the two can play together
     * @param status           the player's status
     * @param awayText         the text the player shows while away, empty for none
     * @param channels         the names of the channels the player chats in, in the order it joined them, empty for none
     * @param latency          the estimated round trip time to the player
     * @param deviceCount      the number of the player's live connections, at least {@code 1}
     * @throws IllegalArgumentException if the device count is below {@code 1}
     */
    public PlayerPresence(@NotNull LinkPlayer player, @NotNull String name, @NotNull String modId, @NotNull String modVersion,
                          boolean playableTogether, @NotNull PlayerStatus status, @NotNull String awayText,
                          @NotNull List<@NotNull String> channels, @NotNull LatencyEstimate latency, int deviceCount) {
        if (deviceCount < 1) {
            throw Exceptions.newIllegalArgumentException("A presence has at least one device, not {0}.", deviceCount);
        }

        this.player = player;
        this.name   = name;

        this.modId            = modId;
        this.modVersion       = modVersion;
        this.playableTogether = playableTogether;

        this.status   = status;
        this.awayText = awayText;

        this.channels = List.copyOf(channels);

        this.latency     = latency;
        this.deviceCount = deviceCount;
    }

    /**
     * @return the player
     */
    public @NotNull LinkPlayer getPlayer() {
        return this.player;
    }

    /**
     * @return the player's display name, which other players may share
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the player's display name with its tag, {@code Name#abcd12}, which tells players of equal names apart
     */
    public @NotNull String getTaggedName() {
        return this.player.formatTaggedName(this.name);
    }

    /**
     * @return the id of the mod the player runs, or the launcher's id while the player is in the launcher ({@link #isInLauncher()})
     */
    public @NotNull String getModId() {
        return this.modId;
    }

    /**
     * @return {@code true} if the player shows this presence from the launcher rather than from a mod, {@code false} otherwise
     */
    public boolean isInLauncher() {
        return ParticipantIdentity.isLauncherId(this.modId);
    }

    /**
     * @return the version of the mod the player runs, or of the launcher
     */
    public @NotNull String getModVersion() {
        return this.modVersion;
    }

    /**
     * Tests whether the player runs this run's session identity (engine API version, mod id and version, mod contents and identity data), so
     * that the two can play together.
     *
     * @return {@code true} if the player runs this run's session identity, {@code false} otherwise
     */
    public boolean canPlayTogether() {
        return this.playableTogether;
    }

    /**
     * @return the player's status
     */
    public @NotNull PlayerStatus getStatus() {
        return this.status;
    }

    /**
     * @return the text the player shows while away, empty for none
     */
    public @NotNull String getAwayText() {
        return this.awayText;
    }

    /**
     * @return the names of the channels the player chats in, in the order it joined them, empty for none, unmodifiable
     */
    public @NotNull List<@NotNull String> getChannels() {
        return this.channels;
    }

    /**
     * Estimates the round trip time to the player from the network coordinates of both sides.
     *
     * @return the estimated round trip time, or {@link LatencyEstimate#UNKNOWN} while either side has not settled and for this session's presence
     */
    public @NotNull LatencyEstimate getLatencyEstimate() {
        return this.latency;
    }

    /**
     * @return the number of the player's live connections (the launcher, games, other computers) the presence was merged from
     */
    public int getDeviceCount() {
        return this.deviceCount;
    }


    /**
     * @return the tagged name, the mod and the status, for logs
     */
    @Override
    public @NotNull String toString() {
        return this.getTaggedName() + " (" + this.modId + " " + this.modVersion + ") " + this.status;
    }
}
