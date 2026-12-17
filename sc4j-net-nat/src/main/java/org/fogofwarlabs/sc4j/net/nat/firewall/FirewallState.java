package org.fogofwarlabs.sc4j.net.nat.firewall;

/**
 * Lists what the computer's firewall does with connections that other computers start to a program.
 */
public enum FirewallState {
    /**
     * The firewall's rules are being read, or an allow request runs.
     */
    CHECKING,
    /**
     * No check is needed: the operating system has no firewall that this check reads, or the firewall is off on every active network profile.
     */
    NOT_NEEDED,
    /**
     * Every active network profile with the firewall on allows the program, by an inbound rule or by its default inbound action, and no rule
     * blocks it.
     */
    ALLOWED,
    /**
     * An active network profile with the firewall on has no inbound rule that allows the program and does not allow it by default, so the
     * firewall drops what other computers start.
     */
    NO_RULE,
    /**
     * An inbound rule blocks the program on an active network profile; a block rule wins over an allow rule.
     */
    BLOCKED,
    /**
     * The firewall's rules could not be read.
     */
    UNKNOWN
}
