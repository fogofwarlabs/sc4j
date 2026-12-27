package org.fogofwarlabs.sc4j.engine.trigger;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.combat.StandardCombatSystem;
import org.fogofwarlabs.sc4j.engine.content.definition.PlayerProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.map.RectangleRegion;
import org.fogofwarlabs.sc4j.engine.map.WorldRegion;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.engine.production.StandardProductionSystem;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.fogofwarlabs.sc4j.engine.trigger.action.*;
import org.fogofwarlabs.sc4j.engine.trigger.condition.ConstantCondition;
import org.fogofwarlabs.sc4j.engine.trigger.condition.ElapsedTimeCondition;
import org.fogofwarlabs.sc4j.engine.trigger.condition.TimerCondition;
import org.fogofwarlabs.sc4j.engine.trigger.condition.UnitCountCondition;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests the {@link StandardTriggerSystem} with the engine conditions and actions in an engine-only game.
 */
final class StandardTriggerSystemTest {
    private static final int UNIT_LIMIT = 16;
    private static final int HOLDING_AMOUNT = 2;
    private static final int TICKS_PER_SECOND = 4;

    private static final int FLAGS_FIELD = 0;
    private static final int CURSOR_FIELD = 1;
    private static final int FIELD_COUNT = 2;

    private static final int WAITING_FLAG = 1;
    private static final int REPEATING_FLAG = 2;
    private static final int DONE_FLAG = 4;
    private static final int RUNNING_FLAG = 8;

    private static final int MEMORY_PLAYERS = 2;
    private static final int MEMORY_TRIGGERS = 2;
    private static final int WAITS_OFFSET = MEMORY_TRIGGERS * MEMORY_PLAYERS * FIELD_COUNT;

    private static final int FAST_TICK_MILLISECONDS = 40;
    private static final int SLOW_TICK_MILLISECONDS = 20;
    private static final int WAIT_MILLISECONDS = 100;

    private static final int REGION_EDGE = 99;
    private static final int REGION_CENTER = 49;
    private static final int MOVED_CENTER = 300;

    /**
     * A condition of a mod with its own field: it holds when its amount is the holding amount.
     */
    private static final class HoldingCondition implements TriggerCondition {
        private final int amount;

        private HoldingCondition(int amount) {
            this.amount = amount;
        }

        @Override
        public boolean test(@NotNull TriggerContext context) {
            return this.amount == HOLDING_AMOUNT;
        }
    }

    /**
     * An action of a mod with its own field: it logs its text with the player of the running trigger.
     */
    private static final class EventAction implements TriggerAction {
        private final @NotNull List<@NotNull String> events;
        private final @NotNull String text;

        private EventAction(@NotNull List<@NotNull String> events, @NotNull String text) {
            this.events = events;
            this.text   = text;
        }

        @Override
        public boolean execute(@NotNull TriggerContext context, @NotNull RunningTrigger trigger) {
            this.events.add("mod " + trigger.getPlayer().getIndex() + " " + this.text);

            return true;
        }
    }

    /**
     * A condition the test switches: it holds while it is set.
     */
    private static final class SwitchCondition implements TriggerCondition {
        private boolean set;

        private SwitchCondition(boolean set) {
            this.set = set;
        }

        @Override
        public boolean test(@NotNull TriggerContext context) {
            return this.set;
        }
    }

    /**
     * Timers that live in the game's own state, outside the trigger system.
     */
    private static final class MemoryTimers implements TriggerTimers {
        private final int @NotNull [] memory;

        private MemoryTimers(int count) {
            this.memory = new int[count];
        }

        @Override
        public int getCount() {
            return this.memory.length;
        }

        @Override
        public int get(int timer) {
            return this.memory[timer];
        }

        @Override
        public void set(int timer, int time) {
            this.memory[timer] = Math.max(0, time);
        }

        @Override
        public boolean isPaused(int timer) {
            return false;
        }

        @Override
        public void setPaused(int timer, boolean paused) {
            throw Exceptions.newUnsupportedOperationException("These timers cannot be paused.");
        }


        @Override
        public void countDown(int ticks) {
            for (int timer = 0; timer < this.memory.length; timer++) {
                this.memory[timer] = Math.max(0, this.memory[timer] - ticks);
            }
        }
    }

    /**
     * Timers of the trigger system whose times are mixed into the state hash but not written in the snapshot.
     */
    private static final class HashedTimers implements TriggerTimers, StateHashContributor {
        private final int @NotNull [] times;

        private HashedTimers(int count) {
            this.times = new int[count];
        }

        @Override
        public int getCount() {
            return this.times.length;
        }

        @Override
        public int get(int timer) {
            return this.times[timer];
        }

        @Override
        public void set(int timer, int time) {
            this.times[timer] = Math.max(0, time);
        }

        @Override
        public boolean isPaused(int timer) {
            return false;
        }

        @Override
        public void setPaused(int timer, boolean paused) {
            throw Exceptions.newUnsupportedOperationException("These timers cannot be paused.");
        }


        @Override
        public void countDown(int ticks) {
            for (int timer = 0; timer < this.times.length; timer++) {
                this.times[timer] = Math.max(0, this.times[timer] - ticks);
            }
        }

        @Override
        public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
            for (int time : this.times) {
                hash.mix(time);
            }
        }
    }

    /**
     * Timers in game seconds of {@value #TICKS_PER_SECOND} ticks, keeping the ticks of the running second.
     */
    private static final class SecondTimers implements TriggerTimers {
        private final int @NotNull [] seconds;
        private int secondTicks;

        private SecondTimers(int count) {
            this.seconds     = new int[count];
            this.secondTicks = 0;
        }

        @Override
        public int getCount() {
            return this.seconds.length;
        }

        @Override
        public int get(int timer) {
            return this.seconds[timer];
        }

        @Override
        public void set(int timer, int time) {
            this.seconds[timer] = Math.max(0, time);
        }

        @Override
        public int getElapsedTime(@NotNull Game game) {
            return game.getClock().getGameTime() / TICKS_PER_SECOND;
        }

        @Override
        public boolean isPaused(int timer) {
            return false;
        }

        @Override
        public void setPaused(int timer, boolean paused) {
            throw Exceptions.newUnsupportedOperationException("These timers cannot be paused.");
        }


        @Override
        public void countDown(int ticks) {
            this.secondTicks += ticks;

            int passed = this.secondTicks / TICKS_PER_SECOND;

            this.secondTicks %= TICKS_PER_SECOND;

            for (int timer = 0; timer < this.seconds.length; timer++) {
                this.seconds[timer] = Math.max(0, this.seconds[timer] - passed);
            }
        }
    }

    /**
     * The wait of one player in the game's own memory, shared by every running trigger of the player. It counts its countdowns.
     */
    private static final class PlayerWait implements TriggerWait {
        private final int @NotNull [] memory;
        private final int offset;

        private int countDownCount;

        private PlayerWait(int @NotNull [] memory, int offset) {
            this.memory = memory;
            this.offset = offset;

            this.countDownCount = 0;
        }

        @Override
        public boolean isRunning() {
            return this.memory[this.offset] > 0;
        }

        @Override
        public int getRemaining() {
            return this.memory[this.offset];
        }

        @Override
        public void start(int time) {
            this.memory[this.offset] = Math.max(0, time);
        }

        @Override
        public void end() {
            this.memory[this.offset] = 0;
        }


        @Override
        public void countDown(int time) {
            int remaining = this.memory[this.offset];

            this.countDownCount++;

            if (remaining != WITHOUT_EXPIRY) {
                this.memory[this.offset] = Math.max(0, remaining - time);
            }
        }
    }

    /**
     * The execution state of one trigger for one player in the game's own memory: flags and action cursor in two consecutive values, and the
     * wait of its player.
     */
    private static final class MemoryRunningTrigger implements RunningTrigger {
        private final @NotNull Trigger trigger;
        private final @NotNull Player player;

        private final int @NotNull [] memory;
        private final int offset;
        private final @NotNull TriggerWait wait;

        private MemoryRunningTrigger(@NotNull Trigger trigger, @NotNull Player player,
                                     int @NotNull [] memory, int offset, @NotNull TriggerWait wait) {
            this.trigger = trigger;
            this.player  = player;

            this.memory = memory;
            this.offset = offset;
            this.wait   = wait;
        }

        @Override
        public @NotNull Trigger getTrigger() {
            return this.trigger;
        }

        @Override
        public @NotNull Player getPlayer() {
            return this.player;
        }

        @Override
        public boolean isRunningActions() {
            return this.hasFlag(RUNNING_FLAG);
        }

        @Override
        public void setRunningActions(boolean runningActions) {
            this.setFlag(RUNNING_FLAG, runningActions);
        }

        @Override
        public int getActionIndex() {
            return this.memory[this.offset + CURSOR_FIELD];
        }

        @Override
        public void setActionIndex(int actionIndex) {
            this.memory[this.offset + CURSOR_FIELD] = actionIndex;
        }

        @Override
        public boolean isWaiting() {
            return this.hasFlag(WAITING_FLAG);
        }

        @Override
        public void setWaiting(boolean waiting) {
            this.setFlag(WAITING_FLAG, waiting);
        }

        @Override
        public @NotNull TriggerWait getWait() {
            return this.wait;
        }

        @Override
        public boolean isRepeating() {
            return this.hasFlag(REPEATING_FLAG);
        }

        @Override
        public void setRepeating(boolean repeating) {
            this.setFlag(REPEATING_FLAG, repeating);
        }

        @Override
        public boolean isDone() {
            return this.hasFlag(DONE_FLAG);
        }

        @Override
        public void setDone(boolean done) {
            this.setFlag(DONE_FLAG, done);
        }

        private boolean hasFlag(int flag) {
            return (this.memory[this.offset + FLAGS_FIELD] & flag) != 0;
        }

        private void setFlag(int flag, boolean set) {
            int flags = this.memory[this.offset + FLAGS_FIELD];

            this.memory[this.offset + FLAGS_FIELD] = set ? flags | flag : flags & ~flag;
        }
    }

    /**
     * One condition and one action that the game rewrites while it runs.
     */
    private static final class GameRecords implements TriggerRecords {
        private @NotNull TriggerCondition condition;
        private @NotNull TriggerAction action;

        private GameRecords(@NotNull TriggerCondition condition, @NotNull TriggerAction action) {
            this.condition = condition;
            this.action    = action;
        }

        @Override
        public int getConditionCount() {
            return 1;
        }

        @Override
        public @NotNull TriggerCondition getCondition(int index) {
            return this.condition;
        }

        @Override
        public int getActionCount() {
            return 1;
        }

        @Override
        public @NotNull TriggerAction getAction(int index) {
            return this.action;
        }
    }

    private final @NotNull UnitType tower;
    private final @NotNull UnitType soldier;

    private final @NotNull List<@NotNull String> events;
    private int tickMilliseconds;

    StandardTriggerSystemTest() {
        this.tower   = new UnitType(ContentId.of("test", "tower"));
        this.soldier = new UnitType(ContentId.of("test", "soldier"));

        this.events           = new ArrayList<>();
        this.tickMilliseconds = FAST_TICK_MILLISECONDS;
    }

    @Test
    void annihilated_players_lose_and_the_last_player_wins() {
        Game game = this.createGame(StandardTriggerUtils.createAnnihilation());
        StandardTriggerSystem triggers = (StandardTriggerSystem) game.getSystem(TriggerSystem.KEY);
        GameOutcome outcome = game.getOutcome();
        Unit soldier = this.createUnit(game, 1, this.soldier, 50, 50);

        this.createUnit(game, 0, this.tower, 10, 10);
        this.runTicks(game, 3);

        Assertions.assertEquals(PlayerOutcome.PLAYING, outcome.getOutcome(game.getPlayer(0)));
        Assertions.assertFalse(outcome.isGameOver());
        Assertions.assertEquals(4, triggers.getRunningTriggers().size());

        game.getSystem(CombatSystem.KEY).dealDamage(soldier, Integer.MAX_VALUE, null);
        this.runTicks(game, 2);

        Assertions.assertEquals(PlayerOutcome.DEFEAT, outcome.getOutcome(game.getPlayer(1)));
        Assertions.assertEquals(PlayerOutcome.VICTORY, outcome.getOutcome(game.getPlayer(0)));
        Assertions.assertEquals(PlayerOutcome.PLAYING, outcome.getOutcome(game.getPlayer(2)));
        Assertions.assertTrue(outcome.isGameOver());
        Assertions.assertEquals(List.of("outcome 1 DEFEAT", "outcome 0 VICTORY"), this.events);
    }

    @Test
    void eliminated_players_lose_without_buildings() {
        Game game = this.createGame(StandardTriggerUtils.createElimination());

        this.createUnit(game, 0, this.tower, 10, 10);
        this.createUnit(game, 1, this.soldier, 50, 50);
        this.runTicks(game, 1);

        Assertions.assertEquals(PlayerOutcome.DEFEAT, game.getOutcome().getOutcome(game.getPlayer(1)));
    }

    @Test
    void timers_waits_and_messages_run_in_order() {
        Trigger timed = new Trigger.Builder().addPlayer(0)
                                             .addCondition(new ElapsedTimeCondition(Comparison.AT_LEAST, 2))
                                             .addAction(new SetTimerAction(1, ValueOperation.SET, 5))
                                             .addAction(new DisplayTextAction(PlayerSelector.CURRENT, "started"))
                                             .addAction(new WaitAction(3))
                                             .addAction(new DisplayTextAction(PlayerSelector.CURRENT, "waited"))
                                             .build();
        Trigger onTimer = new Trigger.Builder().addPlayer(0)
                                               .setRepeating(true)
                                               .addCondition(new ElapsedTimeCondition(Comparison.AT_LEAST, 3))
                                               .addCondition(new TimerCondition(1, Comparison.EXACTLY, 0))
                                               .addAction(new DisplayTextAction(PlayerSelector.CURRENT, "timer"))
                                               .build();
        Game game = this.createGame(List.of(timed, onTimer));
        StandardTriggerSystem triggers = (StandardTriggerSystem) game.getSystem(TriggerSystem.KEY);

        this.runTicks(game, 2);

        Assertions.assertEquals(List.of("message 0 started"), this.events);
        Assertions.assertEquals(5, triggers.getTimers().get(1));

        this.runTicks(game, 3);

        Assertions.assertEquals(List.of("message 0 started", "message 0 waited"), this.events);

        this.runTicks(game, 4);

        Assertions.assertEquals(List.of("message 0 started", "message 0 waited", "message 0 timer", "message 0 timer", "message 0 timer"),
                                this.events);
        Assertions.assertTrue(triggers.getRunningTriggers().get(0).isDone());
        Assertions.assertFalse(triggers.getRunningTriggers().get(1).isDone());
        Assertions.assertEquals(StandardTriggerSystem.DEFAULT_TIMER_COUNT, triggers.getTimers().getCount());
        Assertions.assertThrows(IndexOutOfBoundsException.class, () -> triggers.getTimers().get(StandardTriggerSystem.DEFAULT_TIMER_COUNT));
    }

    @Test
    void repeat_trigger_action_makes_a_trigger_fire_again() {
        Trigger once = new Trigger.Builder().addPlayer(0).addAction(new DisplayTextAction(PlayerSelector.CURRENT, "once")).build();
        Trigger repeated = new Trigger.Builder().addPlayer(1)
                                                .addAction(RepeatTriggerAction.INSTANCE)
                                                .addAction(new DisplayTextAction(PlayerSelector.CURRENT, "again"))
                                                .build();
        Game game = this.createGame(List.of(once, repeated));
        StandardTriggerSystem triggers = (StandardTriggerSystem) game.getSystem(TriggerSystem.KEY);

        this.runTicks(game, 3);

        Assertions.assertEquals(List.of("message 0 once", "message 1 again", "message 1 again", "message 1 again"), this.events);
        Assertions.assertTrue(triggers.getRunningTriggers().get(0).isDone());
        Assertions.assertTrue(triggers.getRunningTriggers().get(1).isRepeating());
        Assertions.assertFalse(triggers.getRunningTriggers().get(1).isDone());
    }

    @Test
    void unit_actions_create_give_and_remove_units_in_an_area() {
        RectangleRegion area = new RectangleRegion("camp", 0, 0, 99, 99);
        TriggerUnitFilter soldiers = new TriggerUnitFilter(PlayerSelector.CURRENT, this.soldier, null, area);
        Trigger create = new Trigger.Builder().addPlayer(0)
                                              .addAction(new CreateUnitsAction(PlayerSelector.CURRENT, this.soldier, area, 3))
                                              .addAction(new GiveUnitsAction(soldiers, PlayerSelector.ofSlot(1), 1))
                                              .addAction(new RemoveUnitsAction(soldiers, RemovalCause.REMOVED, UnitAction.ALL_UNITS))
                                              .build();
        Trigger count = new Trigger.Builder().addPlayer(1)
                                             .addCondition(new UnitCountCondition(soldiers, Comparison.EXACTLY, 1))
                                             .addAction(new DisplayTextAction(PlayerSelector.CURRENT, "given"))
                                             .build();
        Game game = this.createGame(List.of(create, count));
        Player first = game.getPlayer(0);
        Player second = game.getPlayer(1);

        this.runTicks(game, 1);

        Assertions.assertEquals(0, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.UNIT_COUNT, first, this.soldier));
        Assertions.assertEquals(1, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.UNIT_COUNT, second, this.soldier));
        Assertions.assertEquals(List.of("message 1 given"), this.events);
        Assertions.assertTrue(area.contains(50, 50));
        Assertions.assertFalse(area.contains(100, 50));
    }

    @Test
    void a_region_the_game_moves_selects_and_creates_units_at_its_new_place_in_that_game_only() {
        RectangleRegion area = new RectangleRegion("camp", 0, 0, REGION_EDGE, REGION_EDGE);
        TriggerUnitFilter soldiers = new TriggerUnitFilter(PlayerSelector.CURRENT, this.soldier, null, area);
        TriggerUnitFilter towers = new TriggerUnitFilter(PlayerSelector.CURRENT, this.tower, null, null);
        Trigger create = new Trigger.Builder().addPlayer(0)
                                              .addAction(new CreateUnitsAction(PlayerSelector.CURRENT, this.soldier, area, 2))
                                              .addAction(new MoveRegionAction(area, towers))
                                              .addAction(new CreateUnitsAction(PlayerSelector.CURRENT, this.soldier, area, 1))
                                              .build();
        Trigger count = new Trigger.Builder().addPlayer(0)
                                             .addCondition(new UnitCountCondition(soldiers, Comparison.EXACTLY, 1))
                                             .addAction(new DisplayTextAction(PlayerSelector.CURRENT, "counted"))
                                             .build();
        StandardTriggerSystem.Builder builder = new StandardTriggerSystem.Builder().setMovableRegions(List.of(area))
                                                                                   .addTriggers(List.of(create, count));
        Game game = this.createGame(builder);
        Game other = this.createGame(builder);
        TriggerRegions regions = ((StandardTriggerSystem) game.getSystem(TriggerSystem.KEY)).getRegions();

        this.createUnit(game, 0, this.tower, MOVED_CENTER, MOVED_CENTER);
        regions.addChangeListener((region, current) -> this.events.add("moved " + region + " " + current.getCenterX() + " " + current.getCenterY()));
        this.runTicks(game, 1);

        WorldRegion moved = regions.resolve(area);
        WorldRegion unmoved = ((StandardTriggerSystem) other.getSystem(TriggerSystem.KEY)).getRegions().resolve(area);

        Assertions.assertEquals(List.of("moved camp " + MOVED_CENTER + " " + MOVED_CENTER, "message 0 counted"), this.events);
        Assertions.assertEquals(3, game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.UNIT_COUNT, game.getPlayer(0), this.soldier));
        Assertions.assertTrue(moved.contains(MOVED_CENTER, MOVED_CENTER));
        Assertions.assertFalse(moved.contains(REGION_CENTER, REGION_CENTER));
        Assertions.assertEquals(REGION_CENTER, unmoved.getCenterX(), "another game of the same map keeps the region where the map has it");
        Assertions.assertEquals(REGION_CENTER, area.getCenterX(), "the map's region never changes");
    }

    @Test
    void a_moved_region_is_hashed_and_snapshotted_and_a_restore_tells_the_listeners() throws IOException {
        RectangleRegion area = new RectangleRegion("camp", 0, 0, REGION_EDGE, REGION_EDGE);
        TriggerUnitFilter towers = new TriggerUnitFilter(PlayerSelector.CURRENT, this.tower, null, null);
        Trigger move = new Trigger.Builder().addPlayer(0).addAction(new MoveRegionAction(area, towers)).build();
        Game game = this.createGame(new StandardTriggerSystem.Builder().setMovableRegions(List.of(area)).addTrigger(move));
        TriggerRegions regions = ((StandardTriggerSystem) game.getSystem(TriggerSystem.KEY)).getRegions();
        StateSnapshotBuffer snapshot = new StateSnapshotBuffer();

        this.createUnit(game, 0, this.tower, MOVED_CENTER, MOVED_CENTER);
        snapshot.capture(game, true);
        this.runTicks(game, 1);

        Assertions.assertEquals(MOVED_CENTER, regions.resolve(area).getCenterX());
        Assertions.assertNotEquals(snapshot.getStateHash(), game.computeStateHash(), "the moved bounds are part of the state hash");

        regions.addChangeListener((region, current) -> this.events.add("moved " + region + " " + current.getCenterX() + " " + current.getCenterY()));
        snapshot.restore(game, false);
        snapshot.restore(game, false);

        Assertions.assertEquals(List.of("moved camp " + REGION_CENTER + " " + REGION_CENTER), this.events, "told once, when the bounds changed");
        Assertions.assertEquals(REGION_CENTER, regions.resolve(area).getCenterX());
        Assertions.assertThrows(IllegalArgumentException.class, () -> regions.move(new RectangleRegion("other", 0, 0, 1, 1), 0, 0));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new StandardTriggerRegions(List.of(area, area)));
    }

    @Test
    void mod_conditions_and_actions_run_with_their_own_fields() {
        Trigger holding = new Trigger.Builder().addPlayer(0)
                                               .addCondition(new HoldingCondition(HOLDING_AMOUNT))
                                               .addAction(new EventAction(this.events, "held"))
                                               .build();
        Trigger failing = new Trigger.Builder().addPlayer(1)
                                               .addCondition(new HoldingCondition(HOLDING_AMOUNT + 1))
                                               .addAction(new EventAction(this.events, "failed"))
                                               .build();
        Game game = this.createGame(List.of(holding, failing));

        this.runTicks(game, 2);

        Assertions.assertEquals(List.of("mod 0 held"), this.events);
    }

    @Test
    void a_game_supplies_its_own_timers() {
        MemoryTimers timers = new MemoryTimers(2);
        Trigger timed = new Trigger.Builder().addPlayer(0).addAction(new SetTimerAction(1, ValueOperation.SET, 5)).build();
        Game game = this.createGame(new StandardTriggerSystem.Builder().addTrigger(timed).setTimers(timers));
        StandardTriggerSystem triggers = (StandardTriggerSystem) game.getSystem(TriggerSystem.KEY);

        this.runTicks(game, 1);

        Assertions.assertSame(timers, triggers.getTimers());
        Assertions.assertEquals(5, timers.get(1));

        this.runTicks(game, 2);

        Assertions.assertEquals(3, timers.get(1));
    }

    @Test
    void a_paused_timer_is_hashed_and_snapshotted() throws IOException {
        Game game = this.createGame(List.of());
        TriggerTimers timers = ((StandardTriggerSystem) game.getSystem(TriggerSystem.KEY)).getTimers();
        StateSnapshotBuffer snapshot = new StateSnapshotBuffer();

        timers.set(1, 5);

        long hash = game.computeStateHash();

        timers.setPaused(1, true);

        Assertions.assertNotEquals(hash, game.computeStateHash());

        snapshot.capture(game, true);
        timers.setPaused(1, false);
        snapshot.restore(game, false);
        this.runTicks(game, 3);

        Assertions.assertTrue(timers.isPaused(1));
        Assertions.assertEquals(5, timers.get(1));
    }

    @Test
    void timers_that_hash_state_they_do_not_write_keep_the_game_from_snapshots() {
        Game saved = this.createGame(new StandardTriggerSystem.Builder().setTimers(new MemoryTimers(1)));
        Game unsaved = this.createGame(new StandardTriggerSystem.Builder().setTimers(new HashedTimers(1)));

        Assertions.assertTrue(((StandardTriggerSystem) saved.getSystem(TriggerSystem.KEY)).canSnapshot());
        Assertions.assertTrue(saved.canSnapshot());
        Assertions.assertFalse(((StandardTriggerSystem) unsaved.getSystem(TriggerSystem.KEY)).canSnapshot());
        Assertions.assertFalse(unsaved.canSnapshot());
    }

    @Test
    void timers_in_game_seconds_count_seconds_and_give_the_elapsed_time_in_seconds() {
        SecondTimers timers = new SecondTimers(1);
        Trigger timed = new Trigger.Builder().addPlayer(0).addAction(new SetTimerAction(0, ValueOperation.SET, 2)).build();
        Trigger late = new Trigger.Builder().addPlayer(0)
                                            .addCondition(new ElapsedTimeCondition(Comparison.AT_LEAST, 2))
                                            .addAction(new DisplayTextAction(PlayerSelector.CURRENT, "two seconds"))
                                            .build();
        Game game = this.createGame(new StandardTriggerSystem.Builder().addTrigger(timed).addTrigger(late).setTimers(timers));

        this.runTicks(game, TICKS_PER_SECOND + 1);

        Assertions.assertEquals(1, timers.get(0), "a second of ticks counts the timer down by one");
        Assertions.assertEquals(List.of(), this.events);

        this.runTicks(game, TICKS_PER_SECOND);

        Assertions.assertEquals(0, timers.get(0));
        Assertions.assertEquals(List.of("message 0 two seconds"), this.events);
    }

    @Test
    void records_the_game_changes_take_effect_on_the_next_run() {
        GameRecords records = new GameRecords(ConstantCondition.NEVER, new DisplayTextAction(PlayerSelector.CURRENT, "fired"));
        Trigger rewritten = new Trigger.Builder().addPlayer(0).setRepeating(true).setRecords(records).build();
        Game game = this.createGame(List.of(rewritten));

        this.runTicks(game, 2);

        Assertions.assertEquals(List.of(), this.events);

        records.condition = ConstantCondition.ALWAYS;
        this.runTicks(game, 1);
        records.action = new DisplayTextAction(PlayerSelector.CURRENT, "changed");
        this.runTicks(game, 1);

        Assertions.assertEquals(List.of("message 0 fired", "message 0 changed"), this.events);
        Assertions.assertThrows(IllegalStateException.class,
                                () -> new Trigger.Builder().setRecords(records).addCondition(ConstantCondition.ALWAYS).build());
    }

    @Test
    void a_game_keeps_the_execution_state_of_its_triggers_in_its_own_memory() {
        Trigger waiting = new Trigger.Builder().addPlayer(0)
                                               .addAction(new DisplayTextAction(PlayerSelector.CURRENT, "first"))
                                               .addAction(new WaitAction(2))
                                               .addAction(new DisplayTextAction(PlayerSelector.CURRENT, "second"))
                                               .build();
        Trigger repeated = new Trigger.Builder().addPlayer(1)
                                                .addAction(RepeatTriggerAction.INSTANCE)
                                                .addAction(new DisplayTextAction(PlayerSelector.CURRENT, "again"))
                                                .build();
        int[] memory = new int[WAITS_OFFSET + MEMORY_PLAYERS];
        int repeatedOffset = (MEMORY_PLAYERS + 1) * FIELD_COUNT;
        Game game = this.createGame(new StandardTriggerSystem.Builder().addTrigger(waiting)
                                                                       .addTrigger(repeated)
                                                                       .setRunningTriggerFactory(createMemoryFactory(memory)));
        StandardTriggerSystem triggers = (StandardTriggerSystem) game.getSystem(TriggerSystem.KEY);

        this.runTicks(game, 1);

        Assertions.assertInstanceOf(MemoryRunningTrigger.class, triggers.getRunningTriggers().get(0));
        Assertions.assertEquals(RUNNING_FLAG | WAITING_FLAG, memory[FLAGS_FIELD], "the wait action waits in the game's memory");
        Assertions.assertEquals(1, memory[CURSOR_FIELD]);
        Assertions.assertEquals(2, memory[WAITS_OFFSET], "the wait of the player");
        Assertions.assertEquals(REPEATING_FLAG, memory[repeatedOffset + FLAGS_FIELD], "the repeat action sets the game's flag");

        this.runTicks(game, 2);

        Assertions.assertEquals(DONE_FLAG, memory[FLAGS_FIELD]);
        Assertions.assertEquals(0, memory[CURSOR_FIELD]);
        Assertions.assertEquals(List.of("message 0 first", "message 1 again", "message 1 again", "message 0 second", "message 1 again"), this.events);

        long hash = game.computeStateHash();

        memory[FLAGS_FIELD]  = RUNNING_FLAG;
        memory[CURSOR_FIELD] = 2;

        Assertions.assertEquals(hash, game.computeStateHash(), "the game's own state covers its running triggers");

        this.events.clear();
        this.runTicks(game, 1);

        Assertions.assertEquals(List.of("message 0 second", "message 1 again"), this.events, "the run resumes at the cursor the game wrote");
        Assertions.assertEquals(DONE_FLAG, memory[FLAGS_FIELD]);
    }

    @Test
    void waits_count_down_in_the_wait_unit_of_the_game() {
        Trigger timed = new Trigger.Builder().addPlayer(0)
                                             .addAction(new WaitAction(WAIT_MILLISECONDS))
                                             .addAction(new DisplayTextAction(PlayerSelector.CURRENT, "waited"))
                                             .build();
        Trigger held = new Trigger.Builder().addPlayer(0)
                                            .addAction(new WaitAction(TriggerWait.WITHOUT_EXPIRY))
                                            .addAction(new DisplayTextAction(PlayerSelector.CURRENT, "released"))
                                            .build();
        TriggerWaitUnit milliseconds = (game, ticks) -> ticks * this.tickMilliseconds;
        Game game = this.createGame(new StandardTriggerSystem.Builder().addTrigger(timed).addTrigger(held).setWaitUnit(milliseconds));
        StandardTriggerSystem triggers = (StandardTriggerSystem) game.getSystem(TriggerSystem.KEY);
        TriggerWait timedWait = triggers.getRunningTriggers().get(0).getWait();
        TriggerWait heldWait = triggers.getRunningTriggers().get(1).getWait();

        this.runTicks(game, 2);

        Assertions.assertEquals(WAIT_MILLISECONDS - FAST_TICK_MILLISECONDS, timedWait.getRemaining(), "one tick of 40 ms counted down");
        Assertions.assertEquals(TriggerWait.WITHOUT_EXPIRY, heldWait.getRemaining());

        this.tickMilliseconds = SLOW_TICK_MILLISECONDS;
        this.runTicks(game, 2);

        Assertions.assertEquals(WAIT_MILLISECONDS - FAST_TICK_MILLISECONDS - 2 * SLOW_TICK_MILLISECONDS, timedWait.getRemaining(),
                                "the game's unit changed with its speed and nothing converted the wait");
        Assertions.assertEquals(List.of(), this.events);

        this.runTicks(game, 1);

        Assertions.assertEquals(List.of("message 0 waited"), this.events);
        Assertions.assertTrue(heldWait.isRunning(), "a wait without expiry does not count down");
        Assertions.assertEquals(TriggerWait.WITHOUT_EXPIRY, heldWait.getRemaining());

        heldWait.end();
        this.runTicks(game, 1);

        Assertions.assertEquals(List.of("message 0 waited", "message 0 released"), this.events, "the game ended the wait");
    }

    @Test
    void a_wait_of_a_player_blocks_the_wait_actions_of_the_other_triggers_of_the_player() {
        List<Trigger> waiting = List.of(new Trigger.Builder().addPlayer(0)
                                                             .addAction(new DisplayTextAction(PlayerSelector.CURRENT, "first started"))
                                                             .addAction(new WaitAction(3))
                                                             .addAction(new DisplayTextAction(PlayerSelector.CURRENT, "first waited"))
                                                             .build(),
                                        new Trigger.Builder().addPlayer(0)
                                                             .addAction(new DisplayTextAction(PlayerSelector.CURRENT, "second started"))
                                                             .addAction(new WaitAction(2))
                                                             .addAction(new DisplayTextAction(PlayerSelector.CURRENT, "second waited"))
                                                             .build());
        int[] memory = new int[WAITS_OFFSET + MEMORY_PLAYERS];
        Game game = this.createGame(new StandardTriggerSystem.Builder().addTriggers(waiting).setRunningTriggerFactory(createMemoryFactory(memory)));
        StandardTriggerSystem triggers = (StandardTriggerSystem) game.getSystem(TriggerSystem.KEY);
        RunningTrigger first = triggers.getRunningTriggers().get(0);
        RunningTrigger second = triggers.getRunningTriggers().get(1);
        PlayerWait wait = Assertions.assertInstanceOf(PlayerWait.class, first.getWait());

        this.runTicks(game, 1);

        Assertions.assertSame(wait, second.getWait(), "both triggers of the player share its wait");
        Assertions.assertTrue(first.isWaiting(), "the first trigger waits for the wait it started");
        Assertions.assertFalse(second.isWaiting(), "the second trigger started no wait");
        Assertions.assertFalse(second.canStartWait(), "the wait of the player blocks the second trigger");
        Assertions.assertEquals(3, second.getWait().getRemaining(), "the second trigger reads the wait of the player");

        this.runTicks(game, 2);

        Assertions.assertEquals(List.of("message 0 first started", "message 0 second started"), this.events);
        Assertions.assertEquals(3, wait.countDownCount, "the shared wait counts down once per update");

        this.runTicks(game, 1);

        Assertions.assertEquals(List.of("message 0 first started", "message 0 second started", "message 0 first waited"), this.events);
        Assertions.assertTrue(second.isWaiting(), "the second trigger started its wait once the first ended");
        Assertions.assertEquals(2, memory[WAITS_OFFSET]);

        this.runTicks(game, 2);

        Assertions.assertEquals(List.of("message 0 first started", "message 0 second started", "message 0 first waited", "message 0 second waited"),
                                this.events);

        this.events.clear();
        this.runTicks(this.createGame(waiting), 3);

        Assertions.assertEquals(List.of("message 0 first started", "message 0 second started", "message 0 second waited"), this.events,
                                "the standard running triggers wait each on their own");
    }

    @Test
    void a_wait_blocked_at_the_first_action_resumes_without_testing_the_conditions_again() {
        SwitchCondition condition = new SwitchCondition(true);
        Trigger first = new Trigger.Builder().addPlayer(0)
                                             .addAction(new WaitAction(3))
                                             .addAction(new DisplayTextAction(PlayerSelector.CURRENT, "first waited"))
                                             .build();
        Trigger blocked = new Trigger.Builder().addPlayer(0)
                                               .addCondition(condition)
                                               .addAction(new WaitAction(2))
                                               .addAction(new DisplayTextAction(PlayerSelector.CURRENT, "blocked waited"))
                                               .build();
        int[] memory = new int[WAITS_OFFSET + MEMORY_PLAYERS];
        Game game = this.createGame(new StandardTriggerSystem.Builder().addTrigger(first)
                                                                       .addTrigger(blocked)
                                                                       .setRunningTriggerFactory(createMemoryFactory(memory)));
        RunningTrigger running = ((StandardTriggerSystem) game.getSystem(TriggerSystem.KEY)).getRunningTriggers().get(1);

        this.runTicks(game, 1);

        Assertions.assertTrue(running.isRunningActions(), "the conditions held and the actions run");
        Assertions.assertFalse(running.isWaiting(), "the wait of the player blocks the first action");
        Assertions.assertEquals(0, running.getActionIndex());

        condition.set = false;
        this.runTicks(game, 3);

        Assertions.assertEquals(List.of("message 0 first waited"), this.events);
        Assertions.assertTrue(running.isWaiting(), "the blocked action started its wait once the player's ended");

        this.runTicks(game, 2);

        Assertions.assertEquals(List.of("message 0 first waited", "message 0 blocked waited"), this.events);
        Assertions.assertFalse(running.isRunningActions());
        Assertions.assertTrue(running.isDone());
    }

    /**
     * Creates the running triggers of the game's own memory: the flags and the cursor of each trigger and player, and one wait per player that
     * the player's running triggers share.
     */
    private static @NotNull RunningTriggerFactory createMemoryFactory(int @NotNull [] memory) {
        List<PlayerWait> waits = new ArrayList<>();

        for (int player = 0; player < MEMORY_PLAYERS; player++) {
            waits.add(new PlayerWait(memory, WAITS_OFFSET + player));
        }

        return (trigger, triggerIndex, player) -> {
            int offset = (triggerIndex * MEMORY_PLAYERS + player.getIndex()) * FIELD_COUNT;

            memory[offset + FLAGS_FIELD] = trigger.isRepeating() ? REPEATING_FLAG : 0;

            return new MemoryRunningTrigger(trigger, player, memory, offset, waits.get(player.getIndex()));
        };
    }

    private void runTicks(@NotNull Game game, int count) {
        Simulation simulation = new Simulation(game);

        for (int tick = 0; tick < count; tick++) {
            simulation.tick();
        }
    }

    private @NotNull Unit createUnit(@NotNull Game game, int player, @NotNull UnitType type, int x, int y) {
        Unit unit = SkirmishScenario.spawnUnit(game, game.getPlayer(player), type, x, y);

        Assertions.assertNotNull(unit);

        return unit;
    }

    private void recordMessage(@NotNull TriggerMessageSentEvent event) {
        this.events.add("message " + event.getPlayer().getIndex() + " " + event.getText());
    }

    private void recordOutcome(@NotNull PlayerOutcomeDecidedEvent event) {
        this.events.add("outcome " + event.getPlayer().getIndex() + " " + event.getOutcome());
    }

    private @NotNull Game createGame(@NotNull List<@NotNull Trigger> triggers) {
        return this.createGame(new StandardTriggerSystem.Builder().addTriggers(triggers));
    }

    private @NotNull Game createGame(StandardTriggerSystem.@NotNull Builder triggers) {
        GameDefinition.Builder builder = new GameDefinition.Builder()
                .setPoolCapacity(Unit.KIND, UNIT_LIMIT)
                .useSystem(CombatSystem.KEY, context -> new StandardCombatSystem())
                .useSystem(ProductionSystem.KEY, context -> new StandardProductionSystem.Builder(SkirmishScenario.QUEUE_CAPACITY).build())
                .useSystem(TriggerSystem.KEY, context -> triggers.build())
                .addEventListeners((context, events) -> {
                    events.addListener(TriggerMessageSentEvent.TYPE, this::recordMessage);
                    events.addListener(PlayerOutcomeDecidedEvent.TYPE, this::recordOutcome);
                })
                .addTickPhase(TriggerSystem.KEY);

        builder.getContent().register(this.tower, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.HIT_POINTS, 100)
                                                                                             .add(UnitProperties.TAGS, UnitTag.STRUCTURE)
                                                                                             .build());
        builder.getContent().register(this.soldier, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.HIT_POINTS, 10).build());

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.COMPUTER, Team.NONE, 0, null))
                .addPlayer(new PlayerSlot(1, ControllerKind.COMPUTER, Team.NONE, 1, null))
                .addPlayer(new PlayerSlot(2, ControllerKind.NEUTRAL, Team.NONE, 2, null))
                .build();

        return Game.create(builder.build(), setup);
    }
}
