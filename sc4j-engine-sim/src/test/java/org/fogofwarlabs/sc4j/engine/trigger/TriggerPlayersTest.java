package org.fogofwarlabs.sc4j.engine.trigger;

import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.map.RectangleRegion;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.trigger.action.*;
import org.fogofwarlabs.sc4j.engine.trigger.condition.OpponentsDefeatedCondition;
import org.fogofwarlabs.sc4j.engine.trigger.condition.ResourceAmountCondition;
import org.fogofwarlabs.sc4j.engine.trigger.condition.UnitCountCondition;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests that the engine conditions and actions work on every player their selector names, do nothing for a slot without a player, and that a slot
 * that only watches takes no part in the triggers and the outcome.
 */
final class TriggerPlayersTest {
    private static final int MAP_TILES = 24;
    private static final int OBSERVER_PLAYER = 3;

    private static @NotNull TriggerUnitFilter createFilter(@NotNull PlayerSelector player) {
        return new TriggerUnitFilter(player, null, null, null);
    }


    private final @NotNull SkirmishScenario scenario;
    private final @NotNull List<@NotNull String> messages;

    TriggerPlayersTest() {
        this.scenario = new SkirmishScenario();
        this.messages = new ArrayList<>();
    }

    @Test
    void conditions_should_take_the_sum_of_the_selected_players() {
        Game game = this.createGame(List.of());
        EconomySystem economy = game.getSystem(EconomySystem.KEY);
        ResourceKind gold = this.scenario.getGold();
        TriggerContext context = new TriggerTestContext(game, game.getPlayer(0));

        for (int index = 0; index < OBSERVER_PLAYER; index++) {
            SkirmishScenario.spawnUnit(game, game.getPlayer(index), this.scenario.getSpearman(), (index + 1) * 64, 64);
            economy.setAmount(game.getPlayer(index), gold, (index + 1) * 100);
        }

        Assertions.assertTrue(new UnitCountCondition(createFilter(PlayerSelector.ALL), Comparison.EXACTLY, 3).test(context));
        Assertions.assertTrue(new UnitCountCondition(createFilter(PlayerSelector.ENEMIES), Comparison.EXACTLY, 1).test(context));
        Assertions.assertTrue(new ResourceAmountCondition(PlayerSelector.ALL, gold, Comparison.EXACTLY, 600).test(context));
        Assertions.assertTrue(new ResourceAmountCondition(PlayerSelector.ofTeam(Team.of(1)), gold, Comparison.EXACTLY, 300).test(context));

        economy.setAmount(game.getPlayer(0), gold, Integer.MAX_VALUE);

        Assertions.assertTrue(new ResourceAmountCondition(PlayerSelector.ALL, gold, Comparison.EXACTLY, Integer.MAX_VALUE).test(context));
    }

    @Test
    void conditions_on_a_slot_without_a_player_should_not_hold() {
        TriggerContext context = new TriggerTestContext(this.createGame(List.of()), null);
        PlayerSelector nobody = PlayerSelector.ofSlot(6);

        Assertions.assertFalse(new UnitCountCondition(createFilter(nobody), Comparison.AT_MOST, 0).test(context));
        Assertions.assertFalse(new ResourceAmountCondition(nobody, this.scenario.getGold(), Comparison.AT_MOST, 0).test(context));
        Assertions.assertFalse(new OpponentsDefeatedCondition(nobody).test(context));
    }

    @Test
    void actions_should_work_on_each_selected_player() {
        RectangleRegion camp = new RectangleRegion("camp", 0, 0, 511, 511);
        Trigger trigger = new Trigger.Builder()
                .addPlayer(0)
                .addAction(new DisplayTextAction(PlayerSelector.ALL, "ready"))
                .addAction(new CreateUnitsAction(PlayerSelector.ofTeam(Team.of(1)), this.scenario.getSpearman(), camp, 2))
                .addAction(new SetResourceAction(PlayerSelector.ALL, this.scenario.getGold(), ValueOperation.SET, 40))
                .addAction(new SetResourceAction(PlayerSelector.CURRENT, this.scenario.getGold(), ValueOperation.ADD, 2))
                .addAction(new SetResourceAction(PlayerSelector.ENEMIES, this.scenario.getGold(), ValueOperation.SUBTRACT, 100))
                .addAction(new OutcomeAction(PlayerSelector.ENEMIES, PlayerOutcome.DEFEAT))
                .addAction(new OutcomeAction(PlayerSelector.ofTeam(Team.of(1)), PlayerOutcome.VICTORY))
                .build();
        Game game = this.createGame(List.of(trigger));
        EconomySystem economy = game.getSystem(EconomySystem.KEY);
        GameOutcome outcome = game.getOutcome();

        new Simulation(game).tick();

        Assertions.assertEquals(List.of("0 ready", "1 ready", "2 ready"), this.messages);
        Assertions.assertEquals(2, createFilter(PlayerSelector.CURRENT).count(new TriggerTestContext(game, game.getPlayer(0))));
        Assertions.assertEquals(2, createFilter(PlayerSelector.CURRENT).count(new TriggerTestContext(game, game.getPlayer(1))));
        Assertions.assertEquals(42, economy.getAmount(game.getPlayer(0), this.scenario.getGold()));
        Assertions.assertEquals(40, economy.getAmount(game.getPlayer(1), this.scenario.getGold()));
        Assertions.assertEquals(0, economy.getAmount(game.getPlayer(2), this.scenario.getGold()), "an amount never goes below zero");
        Assertions.assertSame(PlayerOutcome.VICTORY, outcome.getOutcome(game.getPlayer(0)));
        Assertions.assertSame(PlayerOutcome.VICTORY, outcome.getOutcome(game.getPlayer(1)));
        Assertions.assertSame(PlayerOutcome.DEFEAT, outcome.getOutcome(game.getPlayer(2)));
    }

    @Test
    void set_relation_should_set_the_relation_between_every_selected_pair() {
        Game game = this.createGame(List.of());
        PlayerRelations relations = game.getRelations();
        TriggerTestContext context = new TriggerTestContext(game, game.getPlayer(0));

        context.execute(new SetRelationAction(PlayerSelector.ofTeam(Team.of(1)), PlayerSelector.ALL, PlayerRelation.NEUTRAL));

        Assertions.assertSame(PlayerRelation.NEUTRAL, relations.getRelation(game.getPlayer(0), game.getPlayer(1)));
        Assertions.assertSame(PlayerRelation.NEUTRAL, relations.getRelation(game.getPlayer(0), game.getPlayer(2)));
        Assertions.assertSame(PlayerRelation.NEUTRAL, relations.getRelation(game.getPlayer(1), game.getPlayer(0)));
        Assertions.assertSame(PlayerRelation.NEUTRAL, relations.getRelation(game.getPlayer(1), game.getPlayer(2)));
        Assertions.assertSame(PlayerRelation.ENEMY, relations.getRelation(game.getPlayer(2), game.getPlayer(0)));
        Assertions.assertSame(PlayerRelation.ALLY, relations.getRelation(game.getPlayer(0), game.getPlayer(0)));
    }

    @Test
    void set_relation_should_reach_every_player_the_current_relations_name() {
        Game game = this.createGame(List.of());
        PlayerRelations relations = game.getRelations();

        new TriggerTestContext(game, game.getPlayer(0)).execute(new SetRelationAction(PlayerSelector.ofTeam(Team.of(1)), PlayerSelector.ENEMIES,
                                                                                      PlayerRelation.ALLY));

        Assertions.assertTrue(relations.isAlly(game.getPlayer(0), game.getPlayer(2)));
        Assertions.assertTrue(relations.isAlly(game.getPlayer(1), game.getPlayer(2)), "the enemies of the current player before the action");
    }

    @Test
    void timer_actions_should_pause_resume_and_change_a_timer() {
        TriggerTestContext context = new TriggerTestContext(this.createGame(List.of()), null);
        TriggerTimers timers = context.findTimers();

        context.execute(new SetTimerAction(1, ValueOperation.SET, 10));
        context.execute(new PauseTimerAction(1, true));
        timers.countDown(4);

        Assertions.assertEquals(10, timers.get(1));

        context.execute(new PauseTimerAction(1, false));
        context.execute(new SetTimerAction(1, ValueOperation.ADD, 5));
        timers.countDown(4);

        Assertions.assertEquals(11, timers.get(1));

        context.execute(new SetTimerAction(1, ValueOperation.SUBTRACT, 20));

        Assertions.assertEquals(0, timers.get(1));
    }

    @Test
    void a_slot_that_watches_should_run_no_triggers_and_keep_no_game_open() {
        Trigger everyone = new Trigger.Builder().forAllPlayers()
                                                .addAction(new DisplayTextAction(PlayerSelector.CURRENT, "ran"))
                                                .addAction(new OutcomeAction(PlayerSelector.CURRENT, PlayerOutcome.DRAW))
                                                .build();
        Game game = this.createGame(List.of(everyone));

        new Simulation(game).tick();

        Assertions.assertEquals(List.of("0 ran", "1 ran", "2 ran"), this.messages);
        Assertions.assertFalse(game.getOutcome().getParticipants().contains(game.getPlayer(OBSERVER_PLAYER)));
        Assertions.assertTrue(game.getOutcome().isGameOver());
    }

    private void recordMessage(@NotNull TriggerMessageSentEvent event) {
        this.messages.add(event.getPlayer().getIndex() + " " + event.getText());
    }

    private @NotNull Game createGame(@NotNull List<@NotNull Trigger> triggers) {
        GameDefinition definition = this.scenario.createDefinition(SkirmishScenario.createOpenMap(MAP_TILES, MAP_TILES), triggers)
                                                 .addEventListeners((context, events) -> events.addListener(TriggerMessageSentEvent.TYPE,
                                                                                                            this::recordMessage))
                                                 .build();

        return Game.create(definition, new GameSetup.Builder(new MapReference("open", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.of(1), 0, null))
                .addPlayer(new PlayerSlot(1, ControllerKind.COMPUTER, Team.of(1), 1, null))
                .addPlayer(new PlayerSlot(2, ControllerKind.COMPUTER, Team.of(2), 2, null))
                .addPlayer(new PlayerSlot(OBSERVER_PLAYER, ControllerKind.OBSERVER, Team.NONE, 3, null))
                .build());
    }
}
