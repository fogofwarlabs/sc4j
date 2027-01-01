package org.fogofwarlabs.sc4j.engine.status;

import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.Stat;
import org.fogofwarlabs.sc4j.engine.content.type.StatusType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.event.EventListenerFactory;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rules.modifier.StatQuery;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests that the {@link StandardStatusSystem} applies, combines, counts down and ends the statuses of units, runs the behavior of each status
 * kind, announces applies and ends, and keeps the statuses in the state hash and the snapshot.
 */
final class StandardStatusSystemTest {
    private static final int UNIT_LIMIT = 4;
    private static final int UNIT_X = 40;
    private static final int UNIT_Y = 60;
    private static final int BASE_ARMOR = 2;

    private final @NotNull UnitType soldier;
    private final @NotNull UnitType tank;
    private final @NotNull StatusType slow;
    private final @NotNull StatusType burning;
    private final @NotNull StatusType unregistered;

    private final @NotNull List<@NotNull String> calls;

    StandardStatusSystemTest() {
        this.soldier      = new UnitType(ContentId.of("test", "soldier"));
        this.tank         = new UnitType(ContentId.of("test", "tank"));
        this.slow         = new StatusType(ContentId.of("test", "slow"));
        this.burning      = new StatusType(ContentId.of("test", "burning"));
        this.unregistered = new StatusType(ContentId.of("test", "unregistered"));

        this.calls = new ArrayList<>();
    }

    @Test
    void apply_should_hold_the_status_until_its_time_runs_out() {
        Game game = this.createGame();
        StatusSystem statuses = game.getSystem(StatusSystem.KEY);
        Simulation simulation = new Simulation(game);
        Player source = game.getPlayer(1);
        Unit unit = this.spawn(game);

        statuses.apply(unit, this.burning, 3, 3, source);

        Assertions.assertTrue(statuses.isActive(unit, this.burning));
        Assertions.assertFalse(statuses.isActive(unit, this.slow));
        Assertions.assertEquals(3, statuses.getStrength(unit, this.burning));
        Assertions.assertEquals(3, statuses.getRemainingTime(unit, this.burning));
        Assertions.assertSame(source, statuses.findSource(unit, this.burning));

        simulation.tick();
        simulation.tick();

        Assertions.assertEquals(1, statuses.getRemainingTime(unit, this.burning));

        simulation.tick();
        simulation.tick();

        Assertions.assertFalse(statuses.isActive(unit, this.burning));
        Assertions.assertEquals(0, statuses.getStrength(unit, this.burning));
        Assertions.assertNull(statuses.findSource(unit, this.burning));
        Assertions.assertEquals(List.of("start test:burning", "applied test:burning 3 3 by 1 after 0 0",
                                        "update test:burning 3", "update test:burning 2", "update test:burning 1",
                                        "end test:burning", "ended test:burning"), this.calls);
    }

    @Test
    void apply_should_keep_the_larger_strength_and_the_longer_time_of_an_active_status() {
        Game game = this.createGame();
        StatusSystem statuses = game.getSystem(StatusSystem.KEY);
        Unit unit = this.spawn(game);

        statuses.apply(unit, this.slow, 5, 10, game.getPlayer(1));
        statuses.apply(unit, this.slow, 3, 20, null);

        Assertions.assertEquals(5, statuses.getStrength(unit, this.slow));
        Assertions.assertEquals(20, statuses.getRemainingTime(unit, this.slow));
        Assertions.assertNull(statuses.findSource(unit, this.slow));

        statuses.apply(unit, this.slow, 8, 4, game.getPlayer(0));

        Assertions.assertEquals(8, statuses.getStrength(unit, this.slow));
        Assertions.assertEquals(20, statuses.getRemainingTime(unit, this.slow));
        Assertions.assertSame(game.getPlayer(0), statuses.findSource(unit, this.slow));
        Assertions.assertEquals(List.of("applied test:slow 5 10 by 1 after 0 0", "applied test:slow 3 20 by none after 5 10",
                                        "applied test:slow 8 4 by 0 after 5 20"), this.calls);
    }

    @Test
    void status_applied_listeners_change_how_applies_combine() {
        Game game = this.createGame((context, events) -> events.addListener(StatusAppliedEvent.TYPE, event -> {
            StatusSystem statuses = context.require(StatusSystem.KEY);

            statuses.setStrength(event.getUnit(), event.getStatus(), event.getPreviousStrength() + event.getStrength());
            statuses.setRemainingTime(event.getUnit(), event.getStatus(), event.getTime());
        }));
        StatusSystem statuses = game.getSystem(StatusSystem.KEY);
        Unit unit = this.spawn(game);

        statuses.apply(unit, this.slow, 5, 10, null);
        statuses.apply(unit, this.slow, 3, 4, null);

        Assertions.assertEquals(8, statuses.getStrength(unit, this.slow));
        Assertions.assertEquals(4, statuses.getRemainingTime(unit, this.slow));
    }

    @Test
    void remove_and_a_zero_remaining_time_should_end_an_active_status_only() {
        Game game = this.createGame();
        StatusSystem statuses = game.getSystem(StatusSystem.KEY);
        Unit unit = this.spawn(game);

        statuses.remove(unit, this.burning);
        statuses.setRemainingTime(unit, this.burning, 0);
        statuses.setRemainingTime(unit, this.burning, 5);
        statuses.setStrength(unit, this.burning, 5);

        Assertions.assertFalse(statuses.isActive(unit, this.burning));
        Assertions.assertEquals(0, statuses.getStrength(unit, this.burning));
        Assertions.assertEquals(List.of(), this.calls);

        statuses.apply(unit, this.burning, 1, 5, null);
        statuses.setStrength(unit, this.burning, 7);
        statuses.setRemainingTime(unit, this.burning, 9);

        Assertions.assertEquals(7, statuses.getStrength(unit, this.burning));
        Assertions.assertEquals(9, statuses.getRemainingTime(unit, this.burning));

        statuses.remove(unit, this.burning);
        statuses.apply(unit, this.burning, 1, 5, null);
        statuses.setRemainingTime(unit, this.burning, 0);

        Assertions.assertFalse(statuses.isActive(unit, this.burning));
        Assertions.assertEquals(List.of("start test:burning", "applied test:burning 1 5 by none after 0 0", "end test:burning",
                                        "ended test:burning", "start test:burning", "applied test:burning 1 5 by none after 0 0",
                                        "end test:burning", "ended test:burning"), this.calls);
    }

    @Test
    void statuses_count_down_inside_a_container_and_after_a_type_change() {
        Game game = this.createGame();
        StatusSystem statuses = game.getSystem(StatusSystem.KEY);
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        Simulation simulation = new Simulation(game);
        Unit container = this.spawn(game);
        Unit unit = this.spawn(game);

        statuses.apply(unit, this.slow, 2, 5, null);
        lifecycle.enterContainer(unit, container);
        lifecycle.setType(unit, this.tank);
        simulation.tick();
        simulation.tick();

        Assertions.assertTrue(statuses.isActive(unit, this.slow));
        Assertions.assertEquals(2, statuses.getStrength(unit, this.slow));
        Assertions.assertEquals(3, statuses.getRemainingTime(unit, this.slow));
    }

    @Test
    void a_unit_that_leaves_the_game_keeps_its_statuses_without_end() {
        Game game = this.createGame();
        StatusSystem statuses = game.getSystem(StatusSystem.KEY);
        Simulation simulation = new Simulation(game);
        Unit unit = this.spawn(game);

        statuses.apply(unit, this.burning, 1, 2, null);
        game.getUnitLifecycle().remove(unit, RemovalCause.REMOVED, 10);
        simulation.tick();
        simulation.tick();
        simulation.tick();

        Assertions.assertEquals(2, statuses.getRemainingTime(unit, this.burning));
        Assertions.assertEquals(List.of("start test:burning", "applied test:burning 1 2 by none after 0 0"), this.calls);
    }

    @Test
    void apply_remove_and_setters_should_change_nothing_on_a_unit_that_left_the_game() {
        Game game = this.createGame();
        StatusSystem statuses = game.getSystem(StatusSystem.KEY);
        UnitLifecycle lifecycle = game.getUnitLifecycle();
        Unit removed = this.spawn(game);
        Unit holder = this.spawn(game);

        statuses.apply(holder, this.burning, 2, 6, null);
        lifecycle.remove(removed, RemovalCause.REMOVED, 10);
        lifecycle.remove(holder, RemovalCause.REMOVED, 10);
        this.calls.clear();

        statuses.apply(removed, this.burning, 1, 5, game.getPlayer(1));
        statuses.remove(holder, this.burning);
        statuses.setRemainingTime(holder, this.burning, 0);
        statuses.setRemainingTime(holder, this.burning, 3);
        statuses.setStrength(holder, this.burning, 9);

        Assertions.assertFalse(statuses.isActive(removed, this.burning));
        Assertions.assertNull(statuses.findSource(removed, this.burning));
        Assertions.assertEquals(2, statuses.getStrength(holder, this.burning));
        Assertions.assertEquals(6, statuses.getRemainingTime(holder, this.burning));
        Assertions.assertEquals(List.of(), this.calls);
    }

    @Test
    void a_behavior_that_removes_another_unit_keeps_the_later_units_counting_down() {
        List<Unit> victims = new ArrayList<>();
        StatusBehavior removing = new StatusBehavior() {
            @Override
            public void update(@NotNull Game game, @NotNull Unit unit, @NotNull StatusType status) {
                for (Unit victim : victims) {
                    game.getUnitLifecycle().remove(victim, RemovalCause.REMOVED, 0);
                }

                victims.clear();
            }
        };
        Game game = this.createGame(new StandardStatusSystem.Builder().setBehavior(this.burning, removing), (context, events) -> {
        });
        StatusSystem statuses = game.getSystem(StatusSystem.KEY);
        Unit first = this.spawn(game);
        Unit second = this.spawn(game);
        Unit third = this.spawn(game);

        statuses.apply(first, this.burning, 1, 5, null);
        statuses.apply(second, this.slow, 1, 5, null);
        statuses.apply(third, this.slow, 1, 5, null);
        victims.add(second);
        new Simulation(game).tick();

        Assertions.assertFalse(second.isInGame());
        Assertions.assertEquals(4, statuses.getRemainingTime(first, this.burning));
        Assertions.assertEquals(4, statuses.getRemainingTime(third, this.slow));
    }

    @Test
    void a_behavior_that_ends_its_status_stops_the_count_down() {
        StatusBehavior ending = new StatusBehavior() {
            @Override
            public void update(@NotNull Game game, @NotNull Unit unit, @NotNull StatusType status) {
                game.getSystem(StatusSystem.KEY).remove(unit, status);
            }
        };
        Game game = this.createGame(new StandardStatusSystem.Builder().setBehavior(this.burning, ending), (context, events) -> {
        });
        StatusSystem statuses = game.getSystem(StatusSystem.KEY);
        Unit unit = this.spawn(game);

        statuses.apply(unit, this.burning, 1, 5, null);
        new Simulation(game).tick();

        Assertions.assertFalse(statuses.isActive(unit, this.burning));
    }

    @Test
    void stat_modifiers_read_the_status_of_the_queried_unit() {
        Game game = this.createGame();
        StatusSystem statuses = game.getSystem(StatusSystem.KEY);
        Player owner = game.getPlayer(0);
        Unit unit = this.spawn(game);
        StatQuery<UnitType> query = new StatQuery<UnitType>(game).set(owner, this.soldier, this.soldier, unit);

        Assertions.assertEquals(BASE_ARMOR, game.getContent().getDefinition().getRules().apply(Stat.ARMOR, query, BASE_ARMOR));

        statuses.apply(unit, this.slow, 3, 5, null);

        Assertions.assertEquals(BASE_ARMOR + 3, game.getContent().getDefinition().getRules().apply(Stat.ARMOR, query, BASE_ARMOR));
    }

    @Test
    void statuses_are_part_of_the_state_hash_and_the_snapshot() throws IOException {
        Game game = this.createGame();
        StatusSystem statuses = game.getSystem(StatusSystem.KEY);
        Unit unit = this.spawn(game);
        StateSnapshot before = StateSnapshot.capture(game);
        long beforeHash = game.computeStateHash();

        statuses.apply(unit, this.slow, 4, 6, game.getPlayer(1));

        StateSnapshot applied = StateSnapshot.capture(game);

        Assertions.assertNotEquals(beforeHash, game.computeStateHash());

        before.restore(game);

        Assertions.assertFalse(statuses.isActive(unit, this.slow));
        Assertions.assertEquals(beforeHash, game.computeStateHash());

        applied.restore(game);

        Assertions.assertEquals(4, statuses.getStrength(unit, this.slow));
        Assertions.assertEquals(6, statuses.getRemainingTime(unit, this.slow));
        Assertions.assertSame(game.getPlayer(1), statuses.findSource(unit, this.slow));
    }

    @Test
    void invalid_status_kinds_and_times_should_be_refused() {
        Game game = this.createGame();
        StatusSystem statuses = game.getSystem(StatusSystem.KEY);
        Unit unit = this.spawn(game);

        Assertions.assertThrows(IllegalArgumentException.class, () -> statuses.isActive(unit, this.unregistered));
        Assertions.assertThrows(IllegalArgumentException.class, () -> statuses.apply(unit, this.unregistered, 1, 1, null));
        Assertions.assertThrows(IllegalArgumentException.class, () -> statuses.apply(unit, this.slow, 1, 0, null));
        Assertions.assertThrows(IllegalArgumentException.class, () -> statuses.setRemainingTime(unit, this.slow, -1));
        Assertions.assertThrows(IllegalArgumentException.class, () -> this.createGame(
                new StandardStatusSystem.Builder().setBehavior(this.unregistered, new StatusBehavior() {
                }), (context, events) -> {
                }
        ));
    }

    private @NotNull Unit spawn(@NotNull Game game) {
        Unit unit = game.getUnitLifecycle().spawn(game.getPlayer(0), this.soldier, UNIT_X, UNIT_Y);

        Assertions.assertNotNull(unit);

        return unit;
    }

    private @NotNull Game createGame() {
        return this.createGame((context, events) -> {
        });
    }

    private @NotNull Game createGame(@NotNull EventListenerFactory listeners) {
        StatusBehavior recording = new StatusBehavior() {
            @Override
            public void start(@NotNull Game game, @NotNull Unit unit, @NotNull StatusType status) {
                StandardStatusSystemTest.this.calls.add("start " + status);
            }

            @Override
            public void update(@NotNull Game game, @NotNull Unit unit, @NotNull StatusType status) {
                StandardStatusSystemTest.this.calls.add("update " + status + " " + game.getSystem(StatusSystem.KEY).getRemainingTime(unit, status));
            }

            @Override
            public void end(@NotNull Game game, @NotNull Unit unit, @NotNull StatusType status) {
                StandardStatusSystemTest.this.calls.add("end " + status);
            }
        };

        return this.createGame(new StandardStatusSystem.Builder().setBehavior(this.burning, recording), listeners);
    }

    private @NotNull Game createGame(@NotNull StandardStatusSystem.Builder statuses, @NotNull EventListenerFactory listeners) {
        GameDefinition.Builder builder = new GameDefinition.Builder()
                .setPoolCapacity(Unit.KIND, UNIT_LIMIT)
                .useSystem(StatusSystem.KEY, context -> statuses.build())
                .addTickPhase(StatusSystem.KEY)
                .addEventListeners((context, events) -> {
                    events.addListener(StatusAppliedEvent.TYPE, event -> this.calls.add(
                            "applied " + event.getStatus() + " " + event.getStrength() + " " + event.getTime() + " by " +
                            (event.findSource() != null ? Integer.toString(event.findSource().getIndex()) : "none") + " after " +
                            event.getPreviousStrength() + " " + event.getPreviousRemainingTime()
                    ));
                    events.addListener(StatusEndedEvent.TYPE, event -> this.calls.add("ended " + event.getStatus()));
                })
                .addEventListeners(listeners);

        builder.getContent().register(this.soldier);
        builder.getContent().register(this.tank);
        builder.getContent().register(this.slow);
        builder.getContent().register(this.burning);
        builder.getContent().addModifier(Stat.ARMOR, (query, value) -> {
            Unit unit = query.findUnit();

            return unit != null ? value + query.getGame().getSystem(StatusSystem.KEY).getStrength(unit, this.slow) : value;
        });

        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .addPlayer(new PlayerSlot(1, ControllerKind.HUMAN, Team.NONE, 1, null))
                .build();

        return Game.create(builder.build(), setup);
    }
}
