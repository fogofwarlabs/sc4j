package org.fogofwarlabs.sc4j.engine.app.control;

import org.fogofwarlabs.sc4j.base.work.DirectWorkService;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.session.*;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests which events of the window pass the filter while a game is held and while it runs.
 */
final class WindowInputFilterTest {
    private static final int TICK_MILLIS = 10;

    private static @NotNull InputEvent createKey(InputEvent.@NotNull Type type, @NotNull Key key) {
        return InputEvent.createKey(type, key, 0);
    }

    private static @NotNull GameSession createSession() {
        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .build();
        Game game = Game.create(new GameDefinition.Builder().build(), setup);
        CommandRegistry<CommandType<?>> commands = new CommandRegistry<>(0);

        commands.freeze();

        return SessionFactory.createLocal(new DirectWorkService().getRoot(), game, commands, game.getPlayers().getFirst());
    }

    @Test
    void accept_should_pass_only_input_that_starts_while_the_client_time_follows_the_host_time() {
        GameStage stage = new GameStage();
        SimulationControl simulation = new SimulationControl(stage);
        WindowInputFilter filter = new WindowInputFilter(simulation);

        try (GameSession session = createSession()) {
            Assertions.assertTrue(filter.isOpen());
            Assertions.assertTrue(filter.accept(createKey(InputEvent.Type.KEY_PRESSED, Key.Q)), "no game is held");
            Assertions.assertTrue(filter.accept(InputEvent.createButtonPressed(PointerButton.LEFT, 0, 1, 1, false)));

            stage.show(session, new SimulationPacer(TickRate.ofMillis(TICK_MILLIS)));

            Assertions.assertFalse(filter.isOpen());
            Assertions.assertFalse(filter.accept(createKey(InputEvent.Type.KEY_PRESSED, Key.W)));
            Assertions.assertFalse(filter.accept(InputEvent.createCharacterTyped('w')));
            Assertions.assertTrue(filter.accept(createKey(InputEvent.Type.KEY_RELEASED, Key.Q)), "its press passed");
            Assertions.assertTrue(filter.accept(InputEvent.createButtonReleased(PointerButton.LEFT, 0, 1, 1)), "its press passed");

            simulation.resume();

            Assertions.assertTrue(filter.isOpen());
            Assertions.assertFalse(filter.accept(createKey(InputEvent.Type.KEY_RELEASED, Key.W)), "its press was dropped");
            Assertions.assertTrue(filter.accept(InputEvent.createCharacterTyped('w')));

            stage.leave();
        }
    }
}
