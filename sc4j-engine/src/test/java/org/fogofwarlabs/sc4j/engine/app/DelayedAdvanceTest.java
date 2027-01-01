package org.fogofwarlabs.sc4j.engine.app;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.mod.LaunchRequest;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.engine.script.inspector.DevToolsClientScenario;
import org.fogofwarlabs.sc4j.engine.session.*;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.SimulationDriver;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Tests how the frame loop waits and which frames are drawn while an advance is delayed by the other participants of a network game.
 */
final class DelayedAdvanceTest {
    private static final int TICK_MILLIS = 10;
    private static final long DELAY_MILLIS = 20L;
    private static final long LIMIT_SECONDS = 20L;

    /**
     * Shows a network game without local player whose ticks run while {@link #available} is {@code true}. The scene skips the drawing of each frame.
     */
    private static final class NetworkScene implements ClientScene, SimulationDriver {
        private final @NotNull Simulation simulation;
        private final @NotNull SimulationPacer pacer;

        private @Nullable SceneClient client;
        private @Nullable GameSession session;
        private boolean available;
        private int drawCount;

        private NetworkScene() {
            GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0])).build();

            this.simulation = new Simulation(Game.create(new GameDefinition.Builder().build(), setup));
            this.pacer      = new SimulationPacer(TickRate.ofMillis(TICK_MILLIS));

            this.client    = null;
            this.session   = null;
            this.available = false;
            this.drawCount = 0;
        }

        @Override
        public @NotNull Simulation getSimulation() {
            return this.simulation;
        }

        @Override
        public boolean runTick() {
            if (this.available) {
                this.simulation.tick();
            }

            return this.available;
        }

        @Override
        public void open(@NotNull SceneClient context) {
            CommandRegistry<CommandType<?>> commands = new CommandRegistry<>(0);

            commands.freeze();

            GameSession opened = SessionFactory.createNetwork(context.getWork(), this, commands, null, null, null, new NetworkEvents());

            this.client  = context;
            this.session = opened;

            context.getStage().show(opened, this.pacer);
        }

        @Override
        public void update(long time) {
            this.pacer.update(0, Objects.requireNonNull(this.session)::runTick);

            Objects.requireNonNull(this.client).skipFrame();
        }

        @Override
        public void draw(@NotNull Canvas surface) {
            this.drawCount++;
        }

        @Override
        public void close() {
            Objects.requireNonNull(this.session).close();
        }
    }

    @Test
    void the_frame_loop_waits_a_short_time_once_a_tick_is_delayed(@TempDir @NotNull Path storage) throws Exception {
        ImageCanvas canvas = new ImageCanvas(ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);
        LaunchRequest request = new LaunchRequest.Builder().setControlPort(0).build();
        NetworkScene scene = new NetworkScene();

        try (ModHost host = ClientLaunchScenario.openHost(storage, List.of());
             SceneClient client = ClientLaunchScenario.createClient(host, request, canvas)) {
            client.start(started -> scene);

            SimulationControl control = Objects.requireNonNull(client.findControl()).getSimulationControl();
            FrameDriver driver = client.getDriver();
            int port = URI.create(Objects.requireNonNull(client.findControl()).getSocketUrl()).getPort();

            try (DevToolsClientScenario program = DevToolsClientScenario.connect(port, () -> {
            })) {
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(LIMIT_SECONDS);

                program.post("Game.advance", Map.of("ticks", 1));

                while (!control.isTickDelayed()) {
                    Assertions.assertTrue(System.nanoTime() < deadline, "the advance starts");

                    client.runFrame(TICK_MILLIS, ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);
                }

                Assertions.assertEquals(FrameDriver.Wait.NONE, driver.getWait(false), "the tick is delayed since this frame");

                Thread.sleep(DELAY_MILLIS);
                client.runFrame(TICK_MILLIS, ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);

                Assertions.assertEquals(FrameDriver.Wait.SHORT, driver.getWait(false));
                Assertions.assertEquals(FrameDriver.Wait.SHORT, driver.getWait(true));

                scene.available = true;

                client.runFrame(TICK_MILLIS, ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);

                Assertions.assertEquals(FrameDriver.Wait.NONE, driver.getWait(false), "the program can send its next request");
                Assertions.assertEquals(1, client.getStage().getTick());
            }
        }
    }

    @Test
    void skipped_frames_are_drawn_and_a_picture_is_answered_while_a_tick_is_delayed(@TempDir @NotNull Path storage) throws Exception {
        ImageCanvas canvas = new ImageCanvas(ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);
        LaunchRequest request = new LaunchRequest.Builder().setControlPort(0).build();
        NetworkScene scene = new NetworkScene();
        AtomicLong time = new AtomicLong();

        try (ModHost host = ClientLaunchScenario.openHost(storage, List.of());
             SceneClient client = ClientLaunchScenario.createClient(host, request, canvas)) {
            client.start(started -> scene);

            SimulationControl control = Objects.requireNonNull(client.findControl()).getSimulationControl();
            int port = URI.create(Objects.requireNonNull(client.findControl()).getSocketUrl()).getPort();

            try (DevToolsClientScenario program = DevToolsClientScenario.connect(port, () -> {
                try {
                    client.runFrame(time.addAndGet(TICK_MILLIS), ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);
                } catch (IOException exception) {
                    throw Exceptions.newUncheckedIOException(exception);
                }
            })) {
                long advance = program.post("Game.advance", Map.of("ticks", 1));

                while (!control.isTickDelayed()) {
                    Assertions.assertFalse(program.isAnswered(advance));
                }

                int drawCount = scene.drawCount;
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(LIMIT_SECONDS);

                while (scene.drawCount == drawCount) {
                    Assertions.assertTrue(System.nanoTime() < deadline, "a frame is drawn without a request for a picture");
                    Assertions.assertFalse(program.isAnswered(advance));
                }

                Assertions.assertEquals(0L, program.call("Page.captureScreenshot", Map.of()).get("tick"));
                Assertions.assertTrue(control.isTickDelayed());
                Assertions.assertFalse(program.isAnswered(advance));

                scene.available = true;

                Assertions.assertEquals("ticks", DevToolsClientScenario.asObject(program.awaitAnswer(advance).get("result")).get("stoppedBy"));
            }
        }
    }
}
