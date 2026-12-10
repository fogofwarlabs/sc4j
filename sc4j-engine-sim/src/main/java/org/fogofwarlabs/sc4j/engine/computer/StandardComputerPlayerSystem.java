package org.fogofwarlabs.sc4j.engine.computer;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.ControllerKind;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.PlayerSlot;
import org.fogofwarlabs.sc4j.engine.game.tick.PhaseSchedule;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Runs one controller per computer slot of the setup. Implements {@link ComputerPlayerSystem}. On attach it creates, with a
 * {@link ComputerControllerFactory}, the controller of every slot whose controller kind is {@link ControllerKind#COMPUTER}. In the ticks that
 * advance the game, at the decision interval ({@link #getSchedule()}), it runs every controller once in ascending slot index order.
 * <p>
 * The state hash and the snapshot hold the controllers that are {@link StateHashContributor}s and {@link SnapshotContributor}s, in the order
 * they run. The system can snapshot only if every controller can ({@link SnapshotContributor#isSnapshotReady}).
 * <p>
 * The system draws no random value itself and allocates nothing per tick.
 */
public final class StandardComputerPlayerSystem implements ComputerPlayerSystem, StateHashContributor, SnapshotContributor, TickPhase {
    private final @NotNull ComputerControllerFactory factory;
    private final @NotNull PhaseSchedule schedule;

    private @NotNull ComputerController @NotNull [] controllers;
    private @Nullable ComputerController @NotNull [] controllersByPlayer;

    /**
     * Creates a {@link StandardComputerPlayerSystem} instance whose controllers decide in every tick that advances the game.
     *
     * @param factory creates the controller of each computer slot when the system is attached
     */
    public StandardComputerPlayerSystem(@NotNull ComputerControllerFactory factory) {
        this(factory, 1);
    }

    /**
     * Creates a {@link StandardComputerPlayerSystem} instance whose controllers decide in the ticks that advance the game whose game time is a
     * multiple of an interval.
     *
     * @param factory          creates the controller of each computer slot when the system is attached
     * @param decisionInterval the number of ticks from one decision to the next, at least {@code 1}
     * @throws IllegalArgumentException if the interval is below {@code 1}
     */
    public StandardComputerPlayerSystem(@NotNull ComputerControllerFactory factory, int decisionInterval) {
        this.factory  = factory;
        this.schedule = PhaseSchedule.RUNNING.withPeriod(decisionInterval, 0);

        this.controllers         = new ComputerController[0];
        this.controllersByPlayer = new ComputerController[0];
    }

    /**
     * @return the ticks the controllers decide in: the ticks that advance the game, at the decision interval
     */
    @Override
    public @NotNull PhaseSchedule getSchedule() {
        return this.schedule;
    }

    /**
     * @return a copy of the controllers of the computer slots, in ascending slot index order
     */
    public @NotNull List<@NotNull ComputerController> getControllers() {
        return List.of(this.controllers);
    }

    /**
     * Finds the controller of a player.
     *
     * @param player the player
     * @return the controller that plays the player, or {@code null} if no computer plays it
     */
    @Override
    public @Nullable ComputerController getController(@NotNull Player player) {
        int index = player.getIndex();

        return index < this.controllersByPlayer.length ? this.controllersByPlayer[index] : null;
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * Creates the controller of every computer slot of the setup, in ascending slot index order.
     *
     * @param game the game
     * @throws IllegalStateException if the factory returns a controller of another player
     */
    @Override
    public void attach(@NotNull Game game) {
        List<ComputerController> created = new ArrayList<>();
        ComputerController[] byPlayer = new ComputerController[game.getPlayerCount()];

        for (Player player : game.getPlayers()) {
            PlayerSlot slot = game.findSlot(player);

            if (slot == null || slot.getControllerKind() != ControllerKind.COMPUTER) {
                continue;
            }

            ComputerController controller = this.factory.create(game, player);

            if (controller.getPlayer() != player) {
                throw Exceptions.newIllegalStateException("The computer controller of {0} plays {1}.", player, controller.getPlayer());
            }

            created.add(controller);
            byPlayer[player.getIndex()] = controller;
        }

        this.controllers         = created.toArray(new ComputerController[0]);
        this.controllersByPlayer = byPlayer;
    }

    /**
     * Runs this phase of the current tick.
     * <p>
     * Runs every controller once, in ascending slot index order.
     *
     * @param game the game
     */
    @Override
    public void run(@NotNull Game game) {
        ComputerController[] current = this.controllers;

        for (int index = 0; index < current.length; index++) {
            current[index].update(game);
        }
    }

    /**
     * Mixes this part of the simulation state into the hash: every controller that is a {@link StateHashContributor}, in the order they run.
     *
     * @param hash the hash being computed
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash) {
        for (ComputerController controller : this.controllers) {
            if (controller instanceof StateHashContributor contributor) {
                contributor.contributeStateHash(hash);
            }
        }
    }

    /**
     * Tests whether this part can write and read its state in its game.
     * <p>
     * Every controller must be ready for a snapshot ({@link SnapshotContributor#isSnapshotReady}).
     *
     * @return {@code true} if this part can write and read its state, {@code false} otherwise
     */
    @Override
    public boolean canSnapshot() {
        for (ComputerController controller : this.controllers) {
            if (!SnapshotContributor.isSnapshotReady(controller)) {
                return false;
            }
        }

        return true;
    }

    /**
     * Writes this part of the simulation state: the number of controllers, then every controller that is a {@link SnapshotContributor}, in the
     * order they run.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInt(this.controllers.length);

        for (ComputerController controller : this.controllers) {
            if (controller instanceof SnapshotContributor contributor) {
                contributor.writeSnapshot(writer);
            }
        }
    }

    /**
     * Reads this part of the simulation state back, replacing the current values.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or holds another number of controllers
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        reader.readLength(this.controllers.length);

        for (ComputerController controller : this.controllers) {
            if (controller instanceof SnapshotContributor contributor) {
                contributor.readSnapshot(reader);
            }
        }
    }
}
