package org.fogofwarlabs.sc4j.engine.simulation;

import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.permission.PermissionDeniedException;
import org.fogofwarlabs.sc4j.base.permission.PermissionStore;
import org.fogofwarlabs.sc4j.base.work.NoWaitSection;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.game.tick.PhaseSchedule;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Tests that nothing in a tick of a {@link Simulation} waits for an answer of the user and that the thread may wait again after it.
 */
final class SimulationNoWaitTest {
    @Test
    void a_file_outside_the_mod_folder_is_refused_at_once_in_a_tick(@TempDir @NotNull Path folder) {
        List<String> seen = new ArrayList<>();
        PermissionStore store = new PermissionStore(folder.resolve("mod"), permissions -> {
            seen.add("asked");

            return new CompletableFuture<>();
        }, Runnable::run);
        LocalFile outside = LocalFile.of(folder.resolve("other").resolve("names.txt"), store);
        Simulation simulation = createSimulation(game -> {
            Assertions.assertThrows(PermissionDeniedException.class, outside::readText);

            seen.add("refused");
        });

        simulation.setupTick();
        simulation.tick();
        simulation.tickUnrecorded();

        Assertions.assertEquals(List.of("refused", "refused", "refused"), seen);
    }

    @Test
    void inputs_and_listeners_belong_to_the_tick_and_the_thread_may_wait_after_it() {
        List<Boolean> seen = new ArrayList<>();
        Simulation simulation = createSimulation(game -> seen.add(NoWaitSection.isActive()));

        simulation.setInputs(new TickInputs() {
            @Override
            public void prepare(@NotNull Game game, int tick) {
                seen.add(NoWaitSection.isActive());
            }

            @Override
            public void submitInputs(@NotNull Game game, int tick, @NotNull CommandSink sink) {
                seen.add(NoWaitSection.isActive());
            }
        });
        simulation.addTickListener((game, tick) -> seen.add(NoWaitSection.isActive()));
        simulation.tick();

        Assertions.assertEquals(List.of(true, true, true, true), seen);
        Assertions.assertFalse(NoWaitSection.isActive());
    }

    @Test
    void the_thread_may_wait_after_a_failed_tick() {
        Simulation simulation = createSimulation(game -> {
            throw new IllegalStateException("The phase fails.");
        });

        Assertions.assertThrows(IllegalStateException.class, simulation::tick);
        Assertions.assertFalse(NoWaitSection.isActive());
    }

    private static @NotNull Simulation createSimulation(@NotNull TickPhase phase) {
        GameDefinition.Builder definition = new GameDefinition.Builder().addTickPhase(new TickPhase() {
            @Override
            public @NotNull PhaseSchedule getSchedule() {
                return PhaseSchedule.RUNNING_AND_SETUP;
            }

            @Override
            public void run(@NotNull Game game) {
                phase.run(game);
            }
        });

        return new Simulation(Game.create(definition.build(), new GameSetup.Builder(new MapReference("empty", 0L, new byte[0])).build()));
    }
}
