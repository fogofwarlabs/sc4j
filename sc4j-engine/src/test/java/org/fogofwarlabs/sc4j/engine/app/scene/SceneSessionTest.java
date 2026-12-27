package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.engine.app.ClientLaunchScenario;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.render.image.ImageCanvas;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.host.ModHost;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.SessionFactory;
import org.fogofwarlabs.sc4j.engine.session.SimulationPacer;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * Tests that a {@link SceneSession} measures the session it holds and closes the sessions it owns, but not a shared session.
 */
final class SceneSessionTest {
    private static final int TICK_MILLISECONDS = 10;

    private static @NotNull GameSession createSession(@NotNull WorkScope parent) {
        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .build();
        Game game = Game.create(new GameDefinition.Builder().build(), setup);
        CommandRegistry<CommandType<?>> commands = new CommandRegistry<>(0);

        commands.freeze();

        return SessionFactory.createLocal(parent, game, commands, game.getPlayers().getFirst());
    }

    @Test
    void open_should_close_the_owned_session_it_replaces(@TempDir @NotNull Path storage) throws IOException, ModException {
        ImageCanvas canvas = new ImageCanvas(ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);
        SimulationPacer pacer = new SimulationPacer(TickRate.ofMilliseconds(TICK_MILLISECONDS));

        try (ModHost host = ClientLaunchScenario.openHost(storage, List.of());
             SceneClient client = ClientLaunchScenario.createClient(host, canvas)) {
            SceneSession held = new SceneSession(client);
            GameSession first = createSession(client.getWork());
            GameSession second = createSession(client.getWork());

            held.open(first, pacer);
            held.open(first, pacer);

            Assertions.assertFalse(first.getWork().isClosed(), "a session opened again stays open");
            Assertions.assertTrue(held.getProfile().isMeasuring());
            Assertions.assertTrue(client.getProfile().isSessionRunning());

            held.open(second, pacer);

            Assertions.assertTrue(first.getWork().isClosed(), "the replaced owned session is closed");
            Assertions.assertSame(second, held.getSession());

            held.close();

            Assertions.assertTrue(second.getWork().isClosed());
            Assertions.assertFalse(held.getProfile().isMeasuring());
            Assertions.assertFalse(client.getProfile().isSessionRunning());
        }
    }

    @Test
    void open_shared_should_leave_the_shared_session_open(@TempDir @NotNull Path storage) throws IOException, ModException {
        ImageCanvas canvas = new ImageCanvas(ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);
        SimulationPacer pacer = new SimulationPacer(TickRate.ofMilliseconds(TICK_MILLISECONDS));

        try (ModHost host = ClientLaunchScenario.openHost(storage, List.of());
             SceneClient client = ClientLaunchScenario.createClient(host, canvas);
             GameSession shared = createSession(client.getWork())) {
            SceneSession held = new SceneSession(client);
            GameSession owned = createSession(client.getWork());

            held.open(owned, pacer);
            held.openShared(shared, pacer);

            Assertions.assertTrue(owned.getWork().isClosed(), "the owned session the shared one replaced is closed");
            Assertions.assertSame(shared, held.getSession());

            held.close();

            Assertions.assertFalse(shared.getWork().isClosed(), "the owner of the shared session closes it");
        }
    }
}
