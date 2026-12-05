package org.fogofwarlabs.sc4j.engine.trigger;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.game.tick.PhaseSchedule;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.trigger.action.DisplayTextAction;
import org.fogofwarlabs.sc4j.engine.trigger.action.OutcomeAction;
import org.fogofwarlabs.sc4j.engine.trigger.action.SetTimerAction;
import org.fogofwarlabs.sc4j.engine.trigger.condition.ConstantCondition;
import org.fogofwarlabs.sc4j.engine.trigger.condition.ElapsedTimeCondition;
import org.fogofwarlabs.sc4j.engine.trigger.condition.TimerCondition;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests an engine-only trigger system without a mod: its tick phase also runs in paused ticks, the players' triggers run in the system's
 * order, conditions are tested in list order up to the first that fails, an action that does not finish holds its trigger until a later
 * run resumes it, and its context without timers and messages runs the engine conditions and actions that do not use them while the timer
 * and message ones fail.
 */
final class TriggerSystemTest {
    /**
     * The context of the test system: the game and the current player, without timers and messages.
     */
    private static final class ScriptContext implements TriggerContext {
        private @Nullable Game game;
        private @Nullable Player currentPlayer;

        private ScriptContext() {
            this.game          = null;
            this.currentPlayer = null;
        }

        @Override
        public @NotNull Game getGame() {
            Game current = this.game;

            if (current == null) {
                throw Exceptions.newIllegalStateException("The context is not attached.");
            }

            return current;
        }

        @Override
        public @Nullable Player getCurrentPlayer() {
            return this.currentPlayer;
        }
    }

    /**
     * Runs the triggers of every player in player order, each player's in the order of the system's list; a trigger whose next action is its
     * first tests its conditions first, and a trigger that finished its actions does not run again.
     */
    private static final class ScriptSystem implements TriggerSystem, TickPhase {
        private final @NotNull ScriptContext context;
        private final @NotNull List<@NotNull Trigger> triggers;
        private final @NotNull List<@NotNull RunningTrigger> running;

        private ScriptSystem(@NotNull List<@NotNull Trigger> triggers) {
            this.context  = new ScriptContext();
            this.triggers = triggers;
            this.running  = new ArrayList<>();
        }

        @Override
        public @NotNull PhaseSchedule getSchedule() {
            return PhaseSchedule.RUNNING_AND_PAUSED;
        }

        @Override
        public void attach(@NotNull Game game) {
            this.context.game = game;

            for (Trigger trigger : this.triggers) {
                for (int slotIndex : trigger.getPlayerSlots()) {
                    this.running.add(new StandardRunningTrigger(trigger, game.getPlayer(slotIndex)));
                }
            }
        }

        @Override
        public void run(@NotNull Game game) {
            for (int playerIndex = 0; playerIndex < game.getPlayerCount(); playerIndex++) {
                this.context.currentPlayer = game.getPlayer(playerIndex);

                for (RunningTrigger trigger : this.running) {
                    if (trigger.getPlayer().getIndex() == playerIndex) {
                        this.runTrigger(trigger);
                    }
                }
            }

            this.context.currentPlayer = null;
        }

        private void runTrigger(@NotNull RunningTrigger running) {
            TriggerRecords records = running.getTrigger().getRecords();

            if (running.isDone()) {
                return;
            }

            if (running.getActionIndex() == 0) {
                for (int index = 0; index < records.getConditionCount(); index++) {
                    if (!records.getCondition(index).test(this.context)) {
                        return;
                    }
                }
            }

            while (running.getActionIndex() < records.getActionCount()) {
                if (!records.getAction(running.getActionIndex()).execute(this.context, running)) {
                    return;
                }

                running.setActionIndex(running.getActionIndex() + 1);
            }

            running.setDone(true);
        }
    }

    @Test
    void trigger_system_runs_in_paused_ticks_and_resumes_a_waiting_action() {
        List<String> log = new ArrayList<>();
        Trigger trigger = new Trigger.Builder().addPlayer(1)
                                               .addCondition(ConstantCondition.ALWAYS)
                                               .addAction(createLog(log, 1))
                                               .addAction(createWait(2))
                                               .addAction(TriggerSystemTest::unpause)
                                               .addAction(createLog(log, 2))
                                               .build();
        Game game = createGame(List.of(trigger));
        Simulation simulation = new Simulation(game);

        game.getClock().setPaused(true);

        for (int tick = 0; tick < 4; tick++) {
            simulation.tick();
        }

        Assertions.assertEquals(List.of("player 1 action 1 tick 0", "player 1 action 2 tick 0"), log);
        Assertions.assertFalse(game.getClock().isPaused());
        Assertions.assertEquals(1, game.getClock().getGameTime());
    }

    @Test
    void trigger_system_tests_conditions_in_list_order_up_to_the_first_that_fails() {
        List<String> log = new ArrayList<>();
        Trigger blocked = new Trigger.Builder().addPlayer(0)
                                               .addCondition(createNever(log))
                                               .addCondition(createTickAtLeast(log, 0))
                                               .addAction(createLog(log, 9))
                                               .build();
        Trigger later = new Trigger.Builder().addPlayer(0).addCondition(createTickAtLeast(log, 2)).addAction(createLog(log, 3)).build();
        Trigger second = new Trigger.Builder().addPlayer(1).addCondition(ConstantCondition.ALWAYS).addAction(createLog(log, 4)).build();
        Game game = createGame(List.of(second, blocked, later));
        Simulation simulation = new Simulation(game);

        for (int tick = 0; tick < 2; tick++) {
            simulation.tick();
        }

        Assertions.assertEquals(List.of("never", "tick test 2", "player 1 action 4 tick 1",
                                        "never", "tick test 2", "player 0 action 3 tick 2"), log);
        Assertions.assertSame(game.getSystem(TriggerSystem.KEY), game.getSystem(TriggerSystem.KEY));
    }

    @Test
    void trigger_context_without_timers_and_messages_runs_engine_conditions_and_actions_without_them() {
        List<String> log = new ArrayList<>();
        Trigger trigger = new Trigger.Builder().addPlayer(1)
                                               .addCondition(new ElapsedTimeCondition(Comparison.AT_LEAST, 1))
                                               .addAction(createLog(log, 1))
                                               .addAction(new OutcomeAction(PlayerSelector.CURRENT, PlayerOutcome.VICTORY))
                                               .build();
        Game game = createGame(List.of(trigger));
        Simulation simulation = new Simulation(game);

        for (int tick = 0; tick < 3; tick++) {
            simulation.tick();
        }

        Assertions.assertEquals(List.of("player 1 action 1 tick 1"), log);
        Assertions.assertEquals(PlayerOutcome.VICTORY, game.getOutcome().getOutcome(game.getPlayer(1)));
    }

    @Test
    void trigger_context_without_timers_and_messages_fails_engine_timer_and_message_conditions_and_actions() {
        ScriptContext context = new ScriptContext();
        Game game = createGame(List.of());
        RunningTrigger running = new StandardRunningTrigger(new Trigger.Builder().addPlayer(0).build(), game.getPlayer(0));
        TimerCondition timerCondition = new TimerCondition(0, Comparison.EXACTLY, 0);
        SetTimerAction setTimer = new SetTimerAction(0, 1);
        DisplayTextAction displayText = new DisplayTextAction(PlayerSelector.CURRENT, "text");

        context.game          = game;
        context.currentPlayer = game.getPlayer(0);

        Assertions.assertNull(context.findTimers());
        Assertions.assertNull(context.findMessages());

        IllegalStateException timerFailure = Assertions.assertThrows(IllegalStateException.class, () -> timerCondition.test(context));
        IllegalStateException setFailure = Assertions.assertThrows(IllegalStateException.class, () -> setTimer.execute(context, running));
        IllegalStateException messageFailure = Assertions.assertThrows(IllegalStateException.class, () -> displayText.execute(context, running));

        Assertions.assertTrue(timerFailure.getMessage().contains("has no timers"), timerFailure.getMessage());
        Assertions.assertTrue(setFailure.getMessage().contains("has no timers"), setFailure.getMessage());
        Assertions.assertTrue(messageFailure.getMessage().contains("has no messages"), messageFailure.getMessage());
    }

    @Test
    void get_system_should_fail_without_a_registered_trigger_system() {
        Game game = Game.create(new GameDefinition.Builder().build(), createSetup());

        Assertions.assertFalse(game.hasSystem(TriggerSystem.KEY));
        Assertions.assertThrows(IllegalStateException.class, () -> game.getSystem(TriggerSystem.KEY));
    }

    /**
     * Creates a condition that logs its test and never holds.
     */
    private static @NotNull TriggerCondition createNever(@NotNull List<@NotNull String> log) {
        return context -> {
            log.add("never");

            return false;
        };
    }

    /**
     * Creates a condition that logs its test and holds from a game time on.
     */
    private static @NotNull TriggerCondition createTickAtLeast(@NotNull List<@NotNull String> log, int tick) {
        return context -> {
            log.add("tick test " + tick);

            return context.getGame().getClock().getGameTime() >= tick;
        };
    }

    /**
     * Creates an action that logs the current player, its number and the game time.
     */
    private static @NotNull TriggerAction createLog(@NotNull List<@NotNull String> log, int number) {
        return (context, running) -> {
            Player player = context.getCurrentPlayer();

            log.add("player " + (player != null ? player.getIndex() : -1) + " action " + number + " tick " +
                    context.getGame().getClock().getGameTime());

            return true;
        };
    }

    /**
     * Creates an action that holds its trigger for a number of runs and then finishes.
     */
    private static @NotNull TriggerAction createWait(int runs) {
        return (context, running) -> {
            TriggerWait wait = running.getWait();

            if (!running.isWaiting()) {
                wait.start(runs);
                running.setWaiting(true);
            }

            if (wait.isRunning()) {
                wait.countDown(1);

                return false;
            }

            running.setWaiting(false);

            return true;
        };
    }

    private static boolean unpause(@NotNull TriggerContext context, @NotNull RunningTrigger running) {
        context.getGame().getClock().setPaused(false);

        return true;
    }

    private static @NotNull Game createGame(@NotNull List<@NotNull Trigger> triggers) {
        GameDefinition definition = new GameDefinition.Builder().useSystem(TriggerSystem.KEY, context -> new ScriptSystem(triggers))
                                                                .addTickPhase(TriggerSystem.KEY)
                                                                .build();

        return Game.create(definition, createSetup());
    }

    private static @NotNull GameSetup createSetup() {
        return new GameSetup.Builder(new MapReference("empty", new byte[0])).addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, 0, 0, null))
                                                                            .addPlayer(new PlayerSlot(1, ControllerKind.COMPUTER, 1, 1, null))
                                                                            .build();
    }
}
