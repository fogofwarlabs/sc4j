package org.fogofwarlabs.sc4j.engine.client.command;

import org.fogofwarlabs.sc4j.base.work.DirectWorkService;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.client.SkirmishSessionScenario;
import org.fogofwarlabs.sc4j.engine.client.input.*;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.command.*;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.lockstep.InMemoryLockstepNetwork;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepSession;
import org.fogofwarlabs.sc4j.engine.lockstep.TurnSchedule;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.ReplayPlayer;
import org.fogofwarlabs.sc4j.engine.session.SessionFactory;
import org.fogofwarlabs.sc4j.engine.session.SessionRoster;
import org.fogofwarlabs.sc4j.engine.simulation.LocalInputs;
import org.fogofwarlabs.sc4j.engine.simulation.TickInputs;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Checks that {@link StandardCommandIssuer} turns key and pointer input into actions and that local, network and mod-owned sessions apply the
 * translated commands.
 */
final class StandardCommandIssuerTest {
    private static final int CAPACITY = 4;

    private static final int MAP_EDGE = 100;
    private static final float POINTER_X = 40;
    private static final float POINTER_Y = 30;
    private static final float HUD_Y = 150;

    private static final int SCOUT_X = 400;
    private static final int SCOUT_Y = 144;
    private static final int TARGET_X = 600;
    private static final int TARGET_Y = 400;
    private static final int TICKS = 4;

    private static final int COMMAND_ID = 0;
    private static final int LATENCY_TURNS = 2;
    private static final int REPLAY_END_TICK = 10;

    /**
     * Records what each action issues, in order.
     */
    private static final class RecordingAction implements CommandAction {
        private final @NotNull String name;
        private final boolean targeted;
        private final @NotNull List<String> issued;

        private RecordingAction(@NotNull String name, boolean targeted, @NotNull List<String> issued) {
            this.name     = name;
            this.targeted = targeted;
            this.issued   = issued;
        }

        @Override
        public boolean isTargeted() {
            return this.targeted;
        }

        @Override
        public boolean issue(@NotNull CommandIssuer issuer, @Nullable CommandTarget target, boolean queued) {
            this.issued.add(this.name + (target != null ? " " + target.getX() + "," + target.getY() : "") + (queued ? " queued" : "") + " x" +
                            issuer.getSelection().getSize());

            return true;
        }
    }

    /**
     * Fails on every submitted command.
     */
    private static final class FailingSink implements CommandSink {
        @Override
        public <C> void submit(@NotNull Player player, @NotNull CommandType<C> type, @NotNull C command) {
            Assertions.fail("no command expected");
        }
    }

    private static @NotNull InputEvent createKey(@NotNull Key key) {
        return InputEvent.createKey(InputEvent.Type.KEY_PRESSED, key, 0);
    }

    private static @NotNull InputEvent createPress(@NotNull PointerButton button, float y, int modifiers) {
        return InputEvent.createButtonPressed(button, modifiers, POINTER_X, y, false);
    }

    @Test
    void handle_input_should_run_bound_actions_and_issue_targeted_ones_at_the_pointed_target() {
        List<String> issued = new ArrayList<>();
        KeyBindingTable<CommandAction> bindings = new KeyBindingTable<>();
        OrderedSelection selection = new OrderedSelection(CAPACITY);
        CommandIssuer issuer = new StandardCommandIssuer(new Player(0), new FailingSink(), selection, bindings,
                                                         (x, y) -> y < MAP_EDGE ? CommandTarget.at((int) x, (int) y) : null);
        RecordingAction stop = new RecordingAction("stop", false, issued);
        RecordingAction attack = new RecordingAction("attack", true, issued);

        bindings.bind(Key.S, 0, stop, false);
        bindings.bind(Key.A, 0, attack, false);
        issuer.setDefaultAction(new RecordingAction("move", true, issued));

        Assertions.assertFalse(issuer.handleInput(createKey(Key.S)), "nothing selected");

        selection.select(new Unit(1));
        selection.add(new Unit(2));

        Assertions.assertTrue(issuer.handleInput(createKey(Key.S)));
        Assertions.assertTrue(issuer.handleInput(createKey(Key.A)));
        Assertions.assertSame(attack, issuer.getPendingAction());
        Assertions.assertFalse(issuer.handleInput(createPress(PointerButton.LEFT, HUD_Y, 0)), "the HUD is no target");
        Assertions.assertTrue(issuer.handleInput(createPress(PointerButton.LEFT, POINTER_Y, KeyModifier.SHIFT.getMask())));
        Assertions.assertNull(issuer.getPendingAction());
        Assertions.assertTrue(issuer.handleInput(createPress(PointerButton.RIGHT, POINTER_Y, 0)));

        issuer.handleInput(createKey(Key.A));

        Assertions.assertTrue(issuer.handleInput(createPress(PointerButton.RIGHT, POINTER_Y, 0)), "a right press cancels");

        issuer.handleInput(createKey(Key.A));

        Assertions.assertTrue(issuer.handleInput(createKey(Key.ESCAPE)), "Escape cancels");
        Assertions.assertFalse(issuer.handleInput(createKey(Key.ESCAPE)), "nothing left to cancel");
        Assertions.assertEquals(List.of("stop x2", "attack 40,30 queued x2", "move 40,30 x2"), issued);
    }

    @Test
    void shared_targeting_mode_keeps_an_action_that_refuses_its_target_pending() {
        List<String> issued = new ArrayList<>();
        OrderedSelection selection = new OrderedSelection(CAPACITY);
        TargetingMode targeting = new TargetingMode();
        Unit shown = new Unit(1);
        CommandIssuer issuer = new StandardCommandIssuer(new Player(0), new FailingSink(), selection, new KeyBindingTable<>(),
                                                         (x, y) -> CommandTarget.at((int) x, (int) y, x < MAP_EDGE ? shown : null),
                                                         targeting);
        CommandAction place = new CommandAction() {
            @Override
            public boolean isTargeted() {
                return true;
            }

            @Override
            public boolean issue(@NotNull CommandIssuer owner, @Nullable CommandTarget target, boolean queued) {
                Assertions.assertSame(this, owner.getPendingAction(), "the action is still pending while it is issued");
                Assertions.assertNotNull(target);

                issued.add(target.getX() + "," + target.getY() + (target.getUnit() != null ? " unit" : ""));

                return target.getUnit() == null;
            }
        };

        selection.select(new Unit(2));
        targeting.start(place);

        Assertions.assertSame(place, issuer.getPendingAction(), "the interface started the action in the shared mode");
        Assertions.assertTrue(issuer.handleInput(createPress(PointerButton.LEFT, POINTER_Y, 0)), "the refused press is taken");
        Assertions.assertSame(place, targeting.getAction(), "a refused target keeps the action waiting");

        selection.clear();

        Assertions.assertTrue(issuer.handleInput(InputEvent.createButtonPressed(PointerButton.LEFT, 0, MAP_EDGE, POINTER_Y, false)),
                              "a pending action is issued after the selection emptied");
        Assertions.assertFalse(targeting.isActive());
        Assertions.assertFalse(targeting.cancel(), "nothing left to cancel");
        Assertions.assertEquals(List.of("40,30 unit", "100,30"), issued);
    }

    @Test
    void of_player_supplier_should_issue_for_the_player_the_supplier_gives_at_each_use() {
        List<Player> submitters = new ArrayList<>();
        AtomicReference<Player> shown = new AtomicReference<>();
        OrderedSelection selection = new OrderedSelection(CAPACITY);
        SurrenderCommandType surrender = new SurrenderCommandType(COMMAND_ID);
        CommandSink sink = new CommandSink() {
            @Override
            public <C> void submit(@NotNull Player player, @NotNull CommandType<C> type, @NotNull C command) {
                submitters.add(player);
            }
        };
        CommandIssuer issuer = StandardCommandIssuer.ofPlayerSupplier(shown::get, sink, selection, new KeyBindingTable<>(), (x, y) -> null,
                                                                      new TargetingMode());
        CommandIssuer observer = new StandardCommandIssuer(null, null, selection, new KeyBindingTable<>(), (x, y) -> null, new TargetingMode());
        CommandAction submit = new CommandAction() {
            @Override
            public boolean isTargeted() {
                return false;
            }

            @Override
            public boolean issue(@NotNull CommandIssuer owner, @Nullable CommandTarget target, boolean queued) {
                owner.submit(surrender, SurrenderCommand.INSTANCE);

                return true;
            }
        };
        Player first = new Player(0);
        Player second = new Player(1);

        selection.select(new Unit(1));

        Assertions.assertNull(observer.getPlayer(), "an observer's issuer of a fixed player");
        Assertions.assertNull(issuer.getPlayer());
        Assertions.assertFalse(issuer.run(submit, false), "the supplier gives no player: an observer runs nothing");

        shown.set(first);

        Assertions.assertSame(first, issuer.getPlayer());
        Assertions.assertTrue(issuer.run(submit, false));

        shown.set(second);

        Assertions.assertTrue(issuer.run(submit, false));
        Assertions.assertEquals(List.of(first, second), submitters);
    }

    @Test
    void get_default_action_should_return_the_set_action() {
        CommandIssuer issuer = new StandardCommandIssuer(new Player(0), new FailingSink(), new OrderedSelection(CAPACITY), new KeyBindingTable<>(),
                                                         (x, y) -> null);
        RecordingAction move = new RecordingAction("move", true, new ArrayList<>());

        Assertions.assertNull(issuer.getDefaultAction());

        issuer.setDefaultAction(move);

        Assertions.assertSame(move, issuer.getDefaultAction());
    }

    @Test
    void listeners_hear_the_submitted_commands_and_the_refused_actions_in_the_order_they_were_added() {
        List<String> heard = new ArrayList<>();
        OrderedSelection selection = new OrderedSelection(CAPACITY);
        SurrenderCommandType surrender = new SurrenderCommandType(COMMAND_ID);
        CommandSink sink = new CommandSink() {
            @Override
            public <C> void submit(@NotNull Player player, @NotNull CommandType<C> type, @NotNull C command) {
                heard.add("sink");
            }
        };
        CommandIssuer issuer = new StandardCommandIssuer(new Player(0), sink, selection, new KeyBindingTable<>(), (x, y) -> null);
        CommandIssuer observer = new StandardCommandIssuer(null, null, selection, new KeyBindingTable<>(), (x, y) -> null);
        CommandAction submit = new CommandAction() {
            @Override
            public boolean isTargeted() {
                return false;
            }

            @Override
            public boolean issue(@NotNull CommandIssuer owner, @Nullable CommandTarget target, boolean queued) {
                owner.submit(surrender, SurrenderCommand.INSTANCE);

                return true;
            }
        };
        CommandAction refused = new CommandAction() {
            @Override
            public boolean isTargeted() {
                return false;
            }

            @Override
            public boolean issue(@NotNull CommandIssuer owner, @Nullable CommandTarget target, boolean queued) {
                return Assertions.fail("a refused action issues nothing");
            }

            @Override
            public @Nullable ActionVerdict findRefusal(@NotNull CommandIssuer owner) {
                return ActionVerdict.BUSY;
            }
        };
        CommandIssuer.Listener first = new CommandIssuer.Listener() {
            @Override
            public <C> void onCommandSubmitted(@NotNull CommandType<C> type, @NotNull C command) {
                heard.add("first submitted " + (type == surrender && command == SurrenderCommand.INSTANCE));
            }

            @Override
            public void onCommandRefused(@NotNull ActionVerdict refusal) {
                heard.add("first refused " + refusal.getReason());
            }
        };
        CommandIssuer.Listener second = new CommandIssuer.Listener() {
            @Override
            public void onCommandRefused(@NotNull ActionVerdict refusal) {
                heard.add("second refused " + refusal.getReason());
            }
        };

        issuer.addListener(first);
        issuer.addListener(second);
        observer.addListener(first);
        selection.select(new Unit(1));

        Assertions.assertTrue(issuer.run(submit, false));
        Assertions.assertTrue(issuer.run(refused, false));
        Assertions.assertFalse(observer.run(submit, false), "an observer submits nothing");
        Assertions.assertTrue(issuer.removeListener(first));
        Assertions.assertFalse(issuer.removeListener(first), "a removed listener is held no more");
        Assertions.assertTrue(issuer.run(refused, false));
        Assertions.assertEquals(List.of("sink", "first submitted true", "first refused BUSY", "second refused BUSY", "second refused BUSY"), heard);
    }

    @Test
    void local_session_applies_the_translated_commands_at_the_next_tick() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameSession session = skirmish.getSession();
        GameView view = skirmish.getView();
        Player local = session.getLocalPlayer();
        CommandSink sink = session.getCommandSink();

        skirmish.runTicks(TICKS);

        Unit scout = view.findUnitAt(SCOUT_X, SCOUT_Y);

        Assertions.assertEquals(GameSession.Kind.LOCAL, session.getKind());
        Assertions.assertNotNull(local);
        Assertions.assertInstanceOf(LocalInputs.class, sink);
        Assertions.assertNotNull(scout);

        OrderedSelection selection = new OrderedSelection(CAPACITY);
        OrderAction move = new OrderAction(session.getGame(), skirmish.getOrders(), skirmish.getScenario().getMove(), true);
        CommandIssuer issuer = new StandardCommandIssuer(local, sink, selection, new KeyBindingTable<>(),
                                                         (x, y) -> CommandTarget.at(TARGET_X, TARGET_Y));

        selection.select(scout);
        move.issue(issuer, CommandTarget.at(TARGET_X, TARGET_Y), false);

        Assertions.assertEquals(1, ((LocalInputs) sink).getQueuedCount());
        Assertions.assertNotSame(skirmish.getScenario().getMove(), view.getUnitView(scout).getOrderType(), "nothing changes before the tick");

        session.runTick();

        Assertions.assertEquals(0, ((LocalInputs) sink).getQueuedCount());
        Assertions.assertSame(skirmish.getScenario().getMove(), view.getUnitView(scout).getOrderType());
    }

    @Test
    void replay_session_gives_the_issuer_no_local_player_and_no_sink() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        ReplayPlayer player = new ReplayPlayer(skirmish.getSession().getGame(), TickInputs.NONE, REPLAY_END_TICK);
        GameSession replay = SessionFactory.createReplay(new DirectWorkService().getRoot(), player, skirmish.getCommands());

        Assertions.assertEquals(GameSession.Kind.REPLAY, replay.getKind());
        Assertions.assertSame(skirmish.getCommands(), replay.getCommands());
        Assertions.assertNull(replay.getLocalPlayer());
        Assertions.assertNull(replay.getCommandSink());

        replay.runTick();

        Assertions.assertEquals(1, skirmish.getView().getGameTime());
    }

    @Test
    void network_session_runs_the_translated_commands_after_the_latency() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        Game game = skirmish.getSession().getGame();
        GameView view = skirmish.getView();
        CommandRegistry<CommandType<?>> commands = skirmish.getCommands();
        LockstepPeer peer = new LockstepPeer(0);
        InMemoryLockstepNetwork network = new InMemoryLockstepNetwork(List.of(peer));
        Player local = game.getPlayer(SkirmishSessionScenario.LOCAL_SLOT);
        SessionRoster roster = SessionRoster.of(List.of(peer), List.of(local), peer);
        LockstepSession lockstep = new LockstepSession(game, network.getTransport(peer), commands, roster, new TurnSchedule(1, LATENCY_TURNS),
                                                       null, null);
        GameSession session = SessionFactory.createNetwork(new DirectWorkService().getRoot(), lockstep, commands, local);
        CommandSink sink = session.getCommandSink();

        for (int tick = 0; tick < TICKS; tick++) {
            Assertions.assertTrue(session.runTick());
        }

        Unit scout = view.findUnitAt(SCOUT_X, SCOUT_Y);
        OrderedSelection selection = new OrderedSelection(CAPACITY);
        OrderAction move = new OrderAction(game, skirmish.getOrders(), skirmish.getScenario().getMove(), true);

        Assertions.assertEquals(GameSession.Kind.NETWORK, session.getKind());
        Assertions.assertSame(lockstep, session.getNetworkStatus());
        Assertions.assertSame(lockstep.getOutgoingSink(), sink);
        Assertions.assertNotNull(sink);
        Assertions.assertNotNull(scout);

        selection.select(scout);
        move.issue(new StandardCommandIssuer(local, sink, selection, new KeyBindingTable<>(), (x, y) -> CommandTarget.at(TARGET_X, TARGET_Y)),
                   CommandTarget.at(TARGET_X, TARGET_Y), false);

        for (int tick = 0; tick < LATENCY_TURNS; tick++) {
            session.runTick();
        }

        Assertions.assertNotSame(skirmish.getScenario().getMove(), view.getUnitView(scout).getOrderType(), "the turn is in transit");

        session.runTick();

        Assertions.assertSame(skirmish.getScenario().getMove(), view.getUnitView(scout).getOrderType());
    }

    @Test
    void session_of_the_mods_own_command_path_applies_translated_commands_only_through_its_inputs() throws IOException {
        SkirmishSessionScenario skirmish = new SkirmishSessionScenario();
        GameView view = skirmish.getView();
        Game game = skirmish.getSession().getGame();
        Player local = game.getPlayer(SkirmishSessionScenario.LOCAL_SLOT);
        LocalInputs turns = new LocalInputs();
        LocalInputs outgoing = new LocalInputs();
        GameSession session = SessionFactory.createLocal(new DirectWorkService().getRoot(), game, skirmish.getCommands(), local, outgoing, turns);
        Unit scout = view.findUnitAt(SCOUT_X, SCOUT_Y);
        OrderedSelection selection = new OrderedSelection(CAPACITY);
        OrderAction move = new OrderAction(game, skirmish.getOrders(), skirmish.getScenario().getMove(), true);

        Assertions.assertEquals(GameSession.Kind.LOCAL, session.getKind());
        Assertions.assertSame(local, session.getLocalPlayer());
        Assertions.assertSame(outgoing, session.getCommandSink());
        Assertions.assertSame(turns, session.getSimulation().getInputs());
        Assertions.assertNotNull(scout);

        selection.select(scout);
        move.issue(new StandardCommandIssuer(local, outgoing, selection, new KeyBindingTable<>(), (x, y) -> CommandTarget.at(TARGET_X, TARGET_Y)),
                   CommandTarget.at(TARGET_X, TARGET_Y), false);
        session.runTick();

        Assertions.assertEquals(1, outgoing.getQueuedCount(), "the simulation asks only the session's inputs");
        Assertions.assertNotSame(skirmish.getScenario().getMove(), view.getUnitView(scout).getOrderType());

        move.issue(new StandardCommandIssuer(local, turns, selection, new KeyBindingTable<>(), (x, y) -> CommandTarget.at(TARGET_X, TARGET_Y)),
                   CommandTarget.at(TARGET_X, TARGET_Y), false);
        session.runTick();

        Assertions.assertEquals(0, turns.getQueuedCount());
        Assertions.assertSame(skirmish.getScenario().getMove(), view.getUnitView(scout).getOrderType());
    }
}
