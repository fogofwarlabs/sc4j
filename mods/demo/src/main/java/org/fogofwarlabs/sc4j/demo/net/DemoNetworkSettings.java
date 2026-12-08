package org.fogofwarlabs.sc4j.demo.net;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.demo.rules.DemoRules;
import org.fogofwarlabs.sc4j.engine.lockstep.TurnSchedule;
import org.fogofwarlabs.sc4j.engine.net.transport.TransportTimeouts;
import org.fogofwarlabs.sc4j.engine.timeline.Timeline;
import org.fogofwarlabs.sc4j.net.DatagramLink;
import org.fogofwarlabs.sc4j.net.DelayedDatagramLink;
import org.fogofwarlabs.sc4j.net.NetworkClock;
import org.fogofwarlabs.sc4j.net.udp.LanNetwork;
import org.jetbrains.annotations.NotNull;

import java.net.InetSocketAddress;
import java.util.List;

/**
 * Holds where the demo's network games run: every socket on the loopback address {@value #LOOPBACK} (the demo plays network games on one
 * machine only, so nothing reaches the real network and no firewall asks), the UDP port of a hosted room's network (its lobby, game and room
 * discovery share one socket), and the turn timing of the games: a host chooses the turn rate of its room from {@link #TURN_RATES}, by default
 * {@value #DEFAULT_TURN_RATE} turns per second, and a turn spans the ticks of one second at speed 1 ({@value #TICKS_PER_SECOND}) shared by
 * the turns of a second. A joiner's network takes any free port. For trying a game under bad network conditions, the settings may add
 * latency, jitter and loss to the game's link ({@link #withLink}) and change the transport's timing ({@link #withTimeouts}), and a machine may
 * capture the snapshots of a tick-stamped game less often ({@link #withSnapshotInterval}).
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
     * The turns a local command travels before it runs.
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
     * The settings of runs that tell their ports by other means, such as the headless runner and the tests: any free port for a host's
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

    private final long linkLatencyMillis;
    private final long linkJitterMillis;
    private final int linkLossPercent;

    private final @NotNull TransportTimeouts timeouts;

    private final int snapshotInterval;

    /**
     * Creates a {@link DemoNetworkSettings} instance of a plain game link with a snapshot before every tick of a tick-stamped game that runs
     * before it is confirmed.
     *
     * @param hostPort the UDP port of a hosted room's network, where the room queries and the joiners go; {@link #ANY_PORT} for any free port
     */
    public DemoNetworkSettings(int hostPort) {
        this(hostPort, 0L, 0L, 0, TransportTimeouts.DEFAULTS, Timeline.DEFAULT_SNAPSHOT_INTERVAL);
    }

    private DemoNetworkSettings(int hostPort, long linkLatencyMillis, long linkJitterMillis, int linkLossPercent,
                                @NotNull TransportTimeouts timeouts, int snapshotInterval) {
        this.hostPort = hostPort;

        this.linkLatencyMillis = linkLatencyMillis;
        this.linkJitterMillis  = linkJitterMillis;
        this.linkLossPercent   = linkLossPercent;

        this.timeouts = timeouts;

        this.snapshotInterval = snapshotInterval;
    }

    /**
     * Creates the settings of this port whose game link adds latency, jitter and loss ({@link DelayedDatagramLink}).
     *
     * @param latencyMillis the time every game datagram is held, {@code 0} or more
     * @param jitterMillis  the most time a game datagram is held on top of the latency, {@code 0} or more
     * @param lossPercent   the share of game datagrams lost, {@code 0} to {@code 100}
     * @return the created {@link DemoNetworkSettings} instance
     */
    public @NotNull DemoNetworkSettings withLink(long latencyMillis, long jitterMillis, int lossPercent) {
        return new DemoNetworkSettings(this.hostPort, latencyMillis, jitterMillis, lossPercent, this.timeouts, this.snapshotInterval);
    }

    /**
     * Creates these settings with another timing of the games' transport, for example other waiting times.
     *
     * @param timeouts the resend time and the waiting times
     * @return the created {@link DemoNetworkSettings} instance
     */
    public @NotNull DemoNetworkSettings withTimeouts(@NotNull TransportTimeouts timeouts) {
        return new DemoNetworkSettings(this.hostPort, this.linkLatencyMillis, this.linkJitterMillis, this.linkLossPercent, timeouts,
                                       this.snapshotInterval);
    }

    /**
     * Creates these settings with another snapshot interval of this machine's tick-stamped games.
     *
     * @param snapshotInterval the ticks between two snapshots, at least {@code 1}
     * @return the created {@link DemoNetworkSettings} instance
     * @throws IllegalArgumentException if the interval is below {@code 1}
     */
    public @NotNull DemoNetworkSettings withSnapshotInterval(int snapshotInterval) {
        if (snapshotInterval < 1) {
            throw Exceptions.newIllegalArgumentException("Invalid snapshot interval: {0}", snapshotInterval);
        }

        return new DemoNetworkSettings(this.hostPort, this.linkLatencyMillis, this.linkJitterMillis, this.linkLossPercent, this.timeouts,
                                       snapshotInterval);
    }

    /**
     * @return the address of a hosted room's network: where a host binds and where the room queries go
     */
    public @NotNull InetSocketAddress getHostAddress() {
        return new InetSocketAddress(LOOPBACK, this.hostPort);
    }

    /**
     * @return the address a joiner's network binds to: any free port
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
     * Wraps a game link with the latency, jitter and loss of the settings, if they add any.
     *
     * @param <A>   the type of the network's addresses
     * @param link  the game link
     * @param clock the clock of the held datagrams
     * @param seed  the seed of the jitter and loss choices
     * @return the game link: the link itself for a plain link
     */
    public <A> @NotNull DatagramLink<A> createGameLink(@NotNull DatagramLink<A> link, @NotNull NetworkClock clock, long seed) {
        if (this.linkLatencyMillis == 0L && this.linkJitterMillis == 0L && this.linkLossPercent == 0) {
            return link;
        }

        return new DelayedDatagramLink<>(link, clock, seed, this.linkLatencyMillis, this.linkJitterMillis, this.linkLossPercent);
    }

    /**
     * @return the resend time and the waiting times of the games' transport, the engine defaults ({@link TransportTimeouts#DEFAULTS}) unless set
     */
    public @NotNull TransportTimeouts getTimeouts() {
        return this.timeouts;
    }

    /**
     * @return the ticks between two snapshots of this machine's tick-stamped games, {@link Timeline#DEFAULT_SNAPSHOT_INTERVAL} unless set
     */
    public int getSnapshotInterval() {
        return this.snapshotInterval;
    }
}
