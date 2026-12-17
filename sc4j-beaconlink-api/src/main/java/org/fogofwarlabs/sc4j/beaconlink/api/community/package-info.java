/**
 * Defines the community part of Beacon.Link that a mod (or the engine's own screens) sees: presences of players with the mod each runs
 * ({@link org.fogofwarlabs.sc4j.beaconlink.api.community.PlayerPresence}), chat channels shared by every mod
 * ({@link org.fogofwarlabs.sc4j.beaconlink.api.community.ChatChannel}, {@link org.fogofwarlabs.sc4j.beaconlink.api.community.ChatLine},
 * {@link org.fogofwarlabs.sc4j.beaconlink.api.community.ChannelSummary}), whispers sealed end to end
 * ({@link org.fogofwarlabs.sc4j.beaconlink.api.community.Whisper}), friends and an ignore list kept off the network, all from
 * {@link org.fogofwarlabs.sc4j.beaconlink.api.community.CommunitySession}, which a session gives
 * ({@link org.fogofwarlabs.sc4j.beaconlink.api.BeaconLinkSession#getCommunity()}). Events come to
 * {@link org.fogofwarlabs.sc4j.beaconlink.api.community.CommunityListener}s on the session's thread. Players are objects
 * ({@link org.fogofwarlabs.sc4j.beaconlink.api.LinkPlayer}, the account's key, whichever device it uses), shown as {@code Name#tag}.
 * <p>
 * The channel chat over a community session is in the {@code sc4j-beaconlink-chat} module ({@code org.fogofwarlabs.sc4j.beaconlink.chat}).
 */
package org.fogofwarlabs.sc4j.beaconlink.api.community;
