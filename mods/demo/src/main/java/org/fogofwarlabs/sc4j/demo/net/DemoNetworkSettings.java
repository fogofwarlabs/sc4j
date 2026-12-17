package org.fogofwarlabs.sc4j.demo.net;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.demo.rules.DemoRules;
import org.fogofwarlabs.sc4j.engine.lockstep.TurnSchedule;
import org.fogofwarlabs.sc4j.engine.net.transport.TransportTimeouts;
import org.fogofwarlabs.sc4j.engine.rollback.SnapshotIntervalSetting;
import org.fogofwarlabs.sc4j.net.DatagramLink;
import org.fogofwarlabs.sc4j.net.DelayedDatagramLink;
import org.fogofwarlabs.sc4j.net.LinkConditions;
import org.fogofwarlabs.sc4j.net.NetworkClock;
import org.fogofwarlabs.sc4j.net.udp.LanNetwork;
import org.jetbrains.annotations.NotNull;

import java.net.InetSocketAddress;
import java.util.List;

/**
 * Holds where the demo's network games run: every socket on the loopback address {@value #LOOPBACK}, the UDP port of a hosted room's network
 * (its lobby, game and room discovery share one socket), and the turn timing of the games: a host chooses the turn rate of its room from
 * {@link #TURN_RATES}, by default {@value #DEFAULT_TURN_RATE} turns per second, and a turn spans the {@value #TICKS_PER_SECOND} ticks of one
 * second at speed 1 divided by the turn rate. A guest's network takes any free port. The settings may add latency, jitter and loss to the
 * game's link ({@link #withLink}), change the transport's timing ({@link #withTimeouts}) and set how a tick-stamped game
 * takes the ticks between two snapshots, for example a fixed interval ({@link #withSnapshotIntervalSetting}).
 */
public final class DemoNetworkSettings {
    /**
     * The address every socket of the demo's network games binds to and every machine reaches the others at.
     */
    public static final @NotNull String LOOPBACK = "127.0.0.1";

    private static final int MILLISECONDS_PER_SECOND = 1000;

    /**
     * The ticks of one second at speed 1 of the demo's tick rate, as the turn rates count them.
     */
    public static final int TICKS_PER_SECOND = MILLISECONDS_PER_SECOND / DemoRules.TICK_MILLISECONDS;
    /**
     * The turn rates a host chooses from, in turns per second; each divides {@value #TICKS_PER_SECOND}.
     */
    public static final @NotNull List<@NotNull Integer> TURN_RATES = List.of(5, 10, 20);
    /**
     * The turn rate of a room whose host chose none, in turns per second.
     */
    public static final int DEFAULT_TURN_RATE = 10;
    /**
     * The input delay in turns: the turns between the submission of a command and its execution.
     */
    public static final int LATENCY_TURNS = 2;

    /**
     * The members a room takes: the two players.
     */
    public static final int ROOM_CAPACITY = 2;

    /**
     * The port that means any free port.
     */
    public static final int ANY_PORT = 0;
    /**
     * The settings of the client: the engine's default port of a local network.
     */
    public static final @NotNull DemoNetworkSettings DEFAULTS = new DemoNetworkSettings(LanNetwork.DEFAULT_PORT);
    /**
     * The settings of runs that tell their ports by other means, such as the headless task and the tests: any free port for a host's
     * network.
     */
    public static final @NotNull DemoNetworkSettings ANY_PORTS = new DemoNetworkSettings(ANY_PORT);

    /**
     * Creates the turn timing of a turn rate: the ticks of a turn and the latency in turns.
     *
     * @param turnsPerSecond the turn rate, one of {@link #TURN_RATES}
     * @return the created {@link TurnSchedule} instance
     * @throws IllegalArgumentException if the turn rate is not one of {@link #TURN_RATES}
     */
    public static @NotNull TurnSchedule createSchedule(int turnsPerSecond) {
        if (!TURN_RATES.contains(turnsPerSecond)) {
            throw Exceptions.newIllegalArgumentException("Invalid turn rate {0}; the rates are {1}.", turnsPerSecond, TURN_RATES);
        }

        return new TurnSchedule(TICKS_PER_SECOND / turnsPerSecond, LATENCY_TURNS);
    }


    private final int hostPort;

    private final @NotNull LinkConditions linkConditions;

    private final @NotNull TransportTimeouts timeouts;

    private final @NotNull SnapshotIntervalSetting snapshotIntervalSetting;

    /**
     * Creates a {@link DemoNetworkSettings} instance of a plain game link with the snapshot interval of a tick-stamped game chosen by its
     * session ({@link SnapshotIntervalSetting#adaptive()}).
     *
     * @param hostPort the UDP port of a hosted room's network, where the room queries and the guests go; {@link #ANY_PORT} for any free port
     */
    public DemoNetworkSettings(int hostPort) {
        this(hostPort, LinkConditions.NONE, TransportTimeouts.DEFAULTS, SnapshotIntervalSetting.adaptive());
    }

    private DemoNetworkSettings(int hostPort, @NotNull LinkConditions linkConditions, @NotNull TransportTimeouts timeouts,
                                @NotNull SnapshotIntervalSetting snapshotIntervalSetting) {
        this.hostPort = hostPort;

        this.linkConditions = linkConditions;

        this.timeouts = timeouts;

        this.snapshotIntervalSetting = snapshotIntervalSetting;
    }

    /**
     * @return the address of a hosted room's network: where a host binds and where the room queries go
     */
    public @NotNull InetSocketAddress getHostAddress() {
        return new InetSocketAddress(LOOPBACK, this.hostPort);
    }

    /**
     * @return the address a guest's network binds to: any free port
     */
    public @NotNull InetSocketAddress getJoinAddress() {
        return new InetSocketAddress(LOOPBACK, ANY_PORT);
    }

    /**
     * @return the turn timing of the games at the default turn rate
     */
    public @NotNull TurnSchedule getSchedule() {
        return createSchedule(DEFAULT_TURN_RATE);
    }

    /**
     * @return the resend time and the waiting times of the games' transport, the engine defaults ({@link TransportTimeouts#DEFAULTS}) unless set
     */
    public @NotNull TransportTimeouts getTimeouts() {
        return this.timeouts;
    }

    /**
     * @return how this machine's tick-stamped games take the ticks between two snapshots, {@link SnapshotIntervalSetting#adaptive()} unless set
     */
    public @NotNull SnapshotIntervalSetting getSnapshotIntervalSetting() {
        return this.snapshotIntervalSetting;
    }


    /**
     * Creates these settings with a game link that adds latency, jitter and loss ({@link DelayedDatagramLink}).
     *
     * @param linkConditions the latency, jitter and loss of every sent game datagram
     * @return the created {@link DemoNetworkSettings} instance
     */
    public @NotNull DemoNetworkSettings withLink(@NotNull LinkConditions linkConditions) {
        return new DemoNetworkSettings(this.hostPort, linkConditions, this.timeouts, this.snapshotIntervalSetting);
    }

    /**
     * Creates these settings with another timing of the games' transport, for example other waiting times.
     *
     * @param timeouts the resend time and the waiting times
     * @return the created {@link DemoNetworkSettings} instance
     */
    public @NotNull DemoNetworkSettings withTimeouts(@NotNull TransportTimeouts timeouts) {
        return new DemoNetworkSettings(this.hostPort, this.linkConditions, timeouts, this.snapshotIntervalSetting);
    }

    /**
     * Creates these settings with another way of this machine's tick-stamped games to take the ticks between two snapshots.
     *
     * @param snapshotIntervalSetting how the games take the ticks between two snapshots
     * @return the created {@link DemoNetworkSettings} instance
     */
    public @NotNull DemoNetworkSettings withSnapshotIntervalSetting(@NotNull SnapshotIntervalSetting snapshotIntervalSetting) {
        return new DemoNetworkSettings(this.hostPort, this.linkConditions, this.timeouts, snapshotIntervalSetting);
    }

    /**
     * Wraps a game link with the latency, jitter and loss of the settings, if they add any.
     *
     * @param <A>   the type of the network's addresses
     * @param link  the game link
     * @param clock the clock of the held datagrams
     * @param seed  the seed of the jitter and loss choices
     * @return the game link: the link itself for a plain link
     */
    public <A> @NotNull DatagramLink<A> createGameLink(@NotNull DatagramLink<A> link, @NotNull NetworkClock clock, long seed) {
        if (!this.linkConditions.isDelayed() && this.linkConditions.getLossPercent() == 0) {
            return link;
        }

        return new DelayedDatagramLink<>(link, clock, seed, this.linkConditions);
    }
}
