package org.fogofwarlabs.sc4j.engine.game;

import org.fogofwarlabs.sc4j.engine.event.EventChannel;
import org.fogofwarlabs.sc4j.engine.event.EventType;
import org.fogofwarlabs.sc4j.engine.event.PostEvent;
import org.fogofwarlabs.sc4j.engine.event.Subscription;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshot;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests the event bus of a game: the listener order of systems, event listener factories and initializers, the closed registration of a created
 * game, and the subscription states in the state hash and the snapshot.
 */
final class GameEventsTest {
    private static final long SEED = 0x5eed_2026L;
    private static final int TICK_COUNT = 8;
    private static final int NEVER = -1;
    private static final int DISABLE_TICK = 2;
    private static final int ENABLE_TICK = 5;

    private static final @NotNull SystemKey<TickingSystem> TICKING = SystemKey.of("test.ticking", TickingSystem.class);
    private static final @NotNull SystemKey<RecordingSystem> FIRST_RECORDING = SystemKey.of("test.first-recording", RecordingSystem.class);
    private static final @NotNull SystemKey<RecordingSystem> SECOND_RECORDING = SystemKey.of("test.second-recording", RecordingSystem.class);

    /**
     * A post-event of the tests that a tick publishes.
     */
    private static final class TickedEvent extends PostEvent {
        private static final @NotNull EventType<TickedEvent> TYPE = EventType.post("test.ticked", TickedEvent.class, TickedEvent::new);

        private int tick;

        private TickedEvent() {
            this.tick = 0;
        }

        int getTick() {
            return this.tick;
        }

        void setTick(int tick) {
            this.checkFilling();

            this.tick = tick;
        }
    }

    /**
     * Publishes a ticked event each tick and listens to it, disabling its own subscription at one tick and enabling it at another.
     */
    private static final class TickingSystem implements GameSystem, TickPhase {
        private final int disableTick;
        private final int enableTick;

        private @Nullable EventChannel<TickedEvent> ticked;
        private @Nullable Subscription subscription;
        private int heardCount;

        private TickingSystem(int disableTick, int enableTick) {
            this.disableTick = disableTick;
            this.enableTick  = enableTick;

            this.ticked       = null;
            this.subscription = null;
            this.heardCount   = 0;
        }

        @NotNull EventChannel<TickedEvent> getTicked() {
            EventChannel<TickedEvent> channel = this.ticked;

            Assertions.assertNotNull(channel);

            return channel;
        }

        @NotNull Subscription getSubscription() {
            Subscription attached = this.subscription;

            Assertions.assertNotNull(attached);

            return attached;
        }

        int getHeardCount() {
            return this.heardCount;
        }

        @Override
        public void attach(@NotNull Game game) {
            this.ticked       = game.getEvents().getChannel(TickedEvent.TYPE);
            this.subscription = game.getEvents().addListener(TickedEvent.TYPE, this::onTicked);
        }

        @Override
        public void run(@NotNull Game game) {
            int tick = game.getClock().getTick();

            if (tick == this.disableTick) {
                this.getSubscription().setEnabled(false);
            }

            if (tick == this.enableTick) {
                this.getSubscription().setEnabled(true);
            }

            EventChannel<TickedEvent> channel = this.getTicked();

            if (channel.isListened()) {
                TickedEvent event = channel.prepare();

                event.setTick(tick);
                channel.publish(event);
            }
        }

        private void onTicked(@NotNull TickedEvent event) {
            this.heardCount++;
        }
    }

    /**
     * Records its name for each ticked event it hears.
     */
    private static final class RecordingSystem implements GameSystem {
        private final @NotNull List<@NotNull String> heard;
        private final @NotNull String name;

        private RecordingSystem(@NotNull List<@NotNull String> heard, @NotNull String name) {
            this.heard = heard;
            this.name  = name;
        }

        @Override
        public void attach(@NotNull Game game) {
            game.getEvents().addListener(TickedEvent.TYPE, event -> this.heard.add(this.name + " " + event.getTick()));
        }
    }

    private static @NotNull Game createTickingGame(int disableTick, int enableTick) {
        GameDefinition definition = new GameDefinition.Builder().useSystem(TICKING, context -> new TickingSystem(disableTick, enableTick))
                                                                .addTickPhase(TICKING)
                                                                .build();

        return Game.create(definition, createSetup());
    }

    private static long @NotNull [] runTicks(@NotNull Simulation simulation, int count) {
        long[] hashes = new long[count];

        for (int index = 0; index < count; index++) {
            simulation.tick();

            hashes[index] = simulation.getGame().computeStateHash();
        }

        return hashes;
    }

    private static @NotNull GameSetup createSetup() {
        return new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .setSeed(SEED)
                .build();
    }

    @Test
    void listeners_should_be_called_in_system_order_then_factory_order_then_initializer_order() {
        List<String> heard = new ArrayList<>();
        GameDefinition definition = new GameDefinition.Builder()
                .useSystem(SECOND_RECORDING, context -> new RecordingSystem(heard, "second system"))
                .useSystem(TICKING, context -> new TickingSystem(NEVER, NEVER))
                .useSystem(FIRST_RECORDING, context -> new RecordingSystem(heard, "first system"))
                .addInitializer(game -> game.getEvents().addListener(TickedEvent.TYPE, event -> heard.add("initializer " + event.getTick())))
                .addEventListeners((context, events) -> events.addListener(TickedEvent.TYPE, event -> heard.add("factory " + event.getTick())))
                .addTickPhase(TICKING)
                .build();
        Game game = Game.create(definition, createSetup());

        new Simulation(game).tick();

        Assertions.assertEquals(List.of("second system 0", "first system 0", "factory 0", "initializer 0"), heard);
        Assertions.assertEquals(1, game.getSystem(TICKING).getHeardCount());
    }

    @Test
    void add_listener_should_fail_once_the_game_is_created() {
        Game game = createTickingGame(NEVER, NEVER);

        Assertions.assertFalse(game.getEvents().isRegistering());
        Assertions.assertThrows(IllegalStateException.class, () -> game.getEvents().addListener(TickedEvent.TYPE, event -> {
        }));
    }

    @Test
    void a_subscription_should_change_the_state_hash_only_while_it_differs_from_its_creation_state() {
        Game toggled = createTickingGame(DISABLE_TICK, ENABLE_TICK);
        Game steady = createTickingGame(NEVER, NEVER);
        long[] toggledHashes = runTicks(new Simulation(toggled), TICK_COUNT);
        long[] steadyHashes = runTicks(new Simulation(steady), TICK_COUNT);

        for (int index = 0; index < TICK_COUNT; index++) {
            boolean disabled = index >= DISABLE_TICK && index < ENABLE_TICK;

            Assertions.assertEquals(!disabled, toggledHashes[index] == steadyHashes[index], "tick " + index);
        }

        Assertions.assertEquals(TICK_COUNT - (ENABLE_TICK - DISABLE_TICK), toggled.getSystem(TICKING).getHeardCount());
        Assertions.assertEquals(TICK_COUNT, steady.getSystem(TICKING).getHeardCount());
    }

    @Test
    void a_listener_registration_alone_should_leave_the_state_hash_as_it_is() {
        Game listened = createTickingGame(NEVER, NEVER);
        Game plain = Game.create(new GameDefinition.Builder().build(), createSetup());

        Assertions.assertEquals(plain.computeStateHash(), listened.computeStateHash());
        Assertions.assertEquals(plain.computeSharedStateHash(), listened.computeSharedStateHash());
    }

    @Test
    void a_restore_should_bring_back_the_subscription_states() throws IOException {
        Game game = createTickingGame(DISABLE_TICK, ENABLE_TICK);
        Simulation simulation = new Simulation(game);
        TickingSystem system = game.getSystem(TICKING);
        StateSnapshot created = StateSnapshot.capture(game);

        runTicks(simulation, ENABLE_TICK - 1);

        StateSnapshot disabled = StateSnapshot.capture(game);
        long disabledHash = game.computeStateHash();

        runTicks(simulation, TICK_COUNT - ENABLE_TICK + 1);

        Assertions.assertTrue(system.getSubscription().isEnabled());

        disabled.restore(game);

        Assertions.assertFalse(system.getSubscription().isEnabled());
        Assertions.assertFalse(system.getTicked().isListened());
        Assertions.assertEquals(disabledHash, game.computeStateHash());

        created.restore(game);

        Assertions.assertTrue(system.getSubscription().isEnabled());
        Assertions.assertTrue(system.getTicked().isListened());
    }
}
