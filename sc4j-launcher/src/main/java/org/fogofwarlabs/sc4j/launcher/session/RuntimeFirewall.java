package org.fogofwarlabs.sc4j.launcher.session;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.work.WorkLane;
import org.fogofwarlabs.sc4j.net.nat.firewall.FirewallState;
import org.fogofwarlabs.sc4j.net.nat.firewall.InboundFirewall;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Checks what the computer's firewall does with connections that other computers start to the Java program the launcher starts games with,
 * and asks the user to allow them ({@link InboundFirewall}). The launcher's own executable is checked by its Beacon.Link session; a Java
 * program that is the launcher's own executable, as in a development install, is not checked again here.
 * <p>
 * The checks and the allow request run as tasks of a work lane; {@link #getState()} tells the last result.
 */
public final class RuntimeFirewall {
    /**
     * A {@link RuntimeFirewall} that checks nothing: its state is {@link FirewallState#NOT_NEEDED}.
     */
    public static final @NotNull RuntimeFirewall UNCHECKED = new RuntimeFirewall(null);

    private static final @NotNull Logger LOGGER = Logger.of(RuntimeFirewall.class);
    private static final @NotNull String CHECK_LABEL = "sc4j-launcher-firewall";

    /**
     * The firewall, the Java program it checks and the lane that runs the checks and the allow request.
     */
    private static final class Target {
        private final @NotNull InboundFirewall firewall;
        private final @NotNull Path program;
        private final @NotNull WorkLane lane;

        /**
         * Creates a {@link Target} instance.
         *
         * @param firewall the firewall
         * @param program  the Java program that is checked, an absolute normalized path
         * @param lane     the lane that runs the checks and the allow request
         */
        private Target(@NotNull InboundFirewall firewall, @NotNull Path program, @NotNull WorkLane lane) {
            this.firewall = firewall;
            this.program  = program;
            this.lane     = lane;
        }

        /**
         * @return the firewall
         */
        private @NotNull InboundFirewall getFirewall() {
            return this.firewall;
        }

        /**
         * @return the Java program that is checked
         */
        private @NotNull Path getProgram() {
            return this.program;
        }

        /**
         * @return the lane that runs the checks and the allow request
         */
        private @NotNull WorkLane getLane() {
            return this.lane;
        }
    }

    /**
     * Creates a {@link RuntimeFirewall} instance for a Java program with the operating system's firewall
     * ({@link InboundFirewall#createDefault(WorkLane)}).
     *
     * @param program the Java program the launcher starts games with, an absolute path
     * @param lane    the lane that runs the checks and the allow request and reads the output of the firewall's commands
     * @return the created {@link RuntimeFirewall} instance, or {@link #UNCHECKED} when the program is the launcher's own executable
     */
    public static @NotNull RuntimeFirewall create(@NotNull Path program, @NotNull WorkLane lane) {
        return create(InboundFirewall.createDefault(lane), program, InboundFirewall.findCurrentProgram(), lane);
    }

    /**
     * Creates a {@link RuntimeFirewall} instance for a Java program.
     *
     * @param firewall       the firewall
     * @param program        the Java program the launcher starts games with, an absolute path
     * @param currentProgram the launcher's own executable, or {@code null} if it is not known
     * @param lane           the lane that runs the checks and the allow request
     * @return the created {@link RuntimeFirewall} instance, or {@link #UNCHECKED} when the program is the launcher's own executable
     */
    static @NotNull RuntimeFirewall create(@NotNull InboundFirewall firewall, @NotNull Path program, @Nullable Path currentProgram,
                                           @NotNull WorkLane lane) {
        Path normalized = program.toAbsolutePath().normalize();

        if (currentProgram != null && normalized.equals(currentProgram.toAbsolutePath().normalize())) {
            return UNCHECKED;
        }

        return new RuntimeFirewall(new Target(firewall, normalized, lane));
    }

    /**
     * Returns the worse of two states, from the worst: {@link FirewallState#BLOCKED}, then {@link FirewallState#NO_RULE},
     * {@link FirewallState#UNKNOWN}, {@link FirewallState#CHECKING}, {@link FirewallState#ALLOWED} and {@link FirewallState#NOT_NEEDED}.
     *
     * @param first  the first state
     * @param second the second state
     * @return the worse state
     */
    public static @NotNull FirewallState combine(@NotNull FirewallState first, @NotNull FirewallState second) {
        return getRank(first) >= getRank(second) ? first : second;
    }

    private static int getRank(@NotNull FirewallState state) {
        return switch (state) {
            case NOT_NEEDED -> 0;
            case ALLOWED -> 1;
            case CHECKING -> 2;
            case UNKNOWN -> 3;
            case NO_RULE -> 4;
            case BLOCKED -> 5;
        };
    }


    private final @Nullable Target target;

    private final @NotNull AtomicReference<@NotNull FirewallState> state;

    private RuntimeFirewall(@Nullable Target target) {
        this.target = target;

        this.state = new AtomicReference<>(target == null ? FirewallState.NOT_NEEDED : FirewallState.CHECKING);
    }

    /**
     * @return the Java program that is checked, or {@code null} for {@link #UNCHECKED}
     */
    public @Nullable Path getProgram() {
        Target checked = this.target;

        return checked == null ? null : checked.getProgram();
    }

    /**
     * @return the last result: {@link FirewallState#CHECKING} until the first check ended and while an allow request runs
     */
    public @NotNull FirewallState getState() {
        return this.state.get();
    }

    /**
     * Checks the firewall as a task of the lane.
     *
     * @throws IllegalStateException if the scope of the lane is closed
     */
    public void check() {
        Target checked = this.target;

        if (checked != null) {
            checked.getLane().execute(CHECK_LABEL, () -> this.readState(checked));
        }
    }

    /**
     * Asks the user, as a task of the lane, to allow connections that other computers start to the Java program
     * ({@link InboundFirewall#requestAllow}), then checks the firewall again. Does nothing unless the firewall has no rule for the program or
     * blocks it.
     *
     * @throws IllegalStateException if the scope of the lane is closed; the state stays the one before the request
     */
    public void requestAllow() {
        Target checked = this.target;
        FirewallState current = this.state.get();

        if (checked == null || current != FirewallState.NO_RULE && current != FirewallState.BLOCKED ||
            !this.state.compareAndSet(current, FirewallState.CHECKING)) {
            return;
        }

        LOGGER.info("LAUNCHER: firewall allow requested for {0}", checked.getProgram());

        try {
            checked.getLane().execute(CHECK_LABEL, () -> {
                checked.getFirewall().requestAllow(List.of(checked.getProgram()));
                this.readState(checked);
            });
        } catch (IllegalStateException exception) {
            this.state.compareAndSet(FirewallState.CHECKING, current);

            throw exception;
        }
    }

    private void readState(@NotNull Target checked) {
        Path checkedProgram = checked.getProgram();
        FirewallState read = checked.getFirewall().check(checkedProgram);

        switch (read) {
            case ALLOWED -> LOGGER.info("LAUNCHER: firewall allows {0}", checkedProgram);
            case NO_RULE -> LOGGER.info("LAUNCHER: firewall has no inbound rule for {0}", checkedProgram);
            case BLOCKED -> LOGGER.info("LAUNCHER: firewall blocks {0}", checkedProgram);
            case UNKNOWN -> LOGGER.info("LAUNCHER: firewall rules for {0} not read", checkedProgram);
            default -> LOGGER.debug("LAUNCHER: firewall needs no check for {0}", checkedProgram);
        }

        this.state.set(read);
    }
}
