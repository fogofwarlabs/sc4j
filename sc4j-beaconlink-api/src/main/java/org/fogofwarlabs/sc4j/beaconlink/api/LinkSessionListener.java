package org.fogofwarlabs.sc4j.beaconlink.api;

import org.fogofwarlabs.sc4j.net.nat.firewall.FirewallState;
import org.jetbrains.annotations.NotNull;

/**
 * Receives what happens to a Beacon.Link session: the changes of what the firewall does with connections other machines start to the
 * process's executable. The session calls its listeners on the owner's thread, inside {@link BeaconLinkSession#poll()}. Every method does
 * nothing by default.
 */
public interface LinkSessionListener {
    /**
     * Called when the firewall state of the process's executable changed ({@link BeaconLinkSession#getFirewallState()}), for example when the
     * session's firewall check ended or an allow request was answered.
     *
     * @param previous the state before the change
     * @param current  the state now
     */
    default void onFirewallStateChanged(@NotNull FirewallState previous, @NotNull FirewallState current) {
    }
}
