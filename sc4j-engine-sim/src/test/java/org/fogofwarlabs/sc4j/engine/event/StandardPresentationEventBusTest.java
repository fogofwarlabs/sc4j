package org.fogofwarlabs.sc4j.engine.event;

import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.game.tick.PhaseSchedule;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests that a {@link StandardPresentationEventBus} delivers the post-events of the shown simulation once across rollbacks, retracts the ones a
 * rollback took back or changed, delivers confirmed events after the confirmation, keeps the subscription tick rule and resyncs its subscribers
 * after jumps of the shown course.
 */
final class StandardPresentationEventBusTest {
    private static final long SEED = 0x5eed_2026L;
    private static final int FIRST_VALUE = 5;
    private static final int SECOND_VALUE = 7;
    private static final int CHANGED_VALUE = 6;
    private static final int SETUP_VALUE = 3;
    private static final int WARM_UP_TICKS = 2000;
    private static final int MEASURED_TICKS = 20000;
    private static final int STEADY_EVENTS = 4;
    private static final int SCRIPT_TICKS = WARM_UP_TICKS + MEASURED_TICKS;

    private static final @NotNull SystemKey<ScriptSystem> SCRIPT = SystemKey.of("test.script", ScriptSystem.class);

    /**
     * A post-event of the tests that carries one value.
     */
    private static final class ValueEvent extends PostEvent {
        private static final @NotNull EventType<ValueEvent> TYPE = EventType.post("test.value", ValueEvent.class, ValueEvent::new, ValueEvent::copy);

        private static void copy(@NotNull ValueEvent source, @NotNull ValueEvent target) {
            target.setValue(source.getValue());
        }

        private int value;

        private ValueEvent() {
            this.value = 0;
        }

        int getValue() {
            return this.value;
        }

        void setValue(int value) {
            this.checkFilling();

            this.value = value;
        }

        @Override
        public boolean equals(@Nullable Object other) {
            return other instanceof ValueEvent event && event.value == this.value;
        }

        @Override
        public int hashCode() {
            return this.value;
        }
    }

    /**
     * Publishes the values the test's script holds for the tick that runs, in setup ticks those of the setup.
     */
    private static final class ScriptSystem implements GameSystem, TickPhase {
        private final @NotNull Script script;

        private @Nullable EventChannel<ValueEvent> channel;
        private boolean started;

        private ScriptSystem(@NotNull Script script) {
            this.script = script;

            this.channel = null;
            this.started = false;
        }

        @Override
        public void attach(@NotNull Game game) {
            this.channel = game.getEvents().getChannel(ValueEvent.TYPE);
        }

        @Override
        public @NotNull PhaseSchedule getSchedule() {
            return PhaseSchedule.RUNNING_AND_SETUP;
        }

        @Override
        public void run(@NotNull Game game) {
            EventChannel<ValueEvent> found = this.channel;
            int[] values = this.started ? this.script.ticks[game.getClock().getTick()] : this.script.setup;

            if (found == null || values == null || !found.isListened()) {
                return;
            }

            for (int value : values) {
                ValueEvent event = found.prepare();

                event.setValue(value);
                found.publish(event);
            }
        }
    }

    /**
     * Holds the values a scripted game publishes in each tick.
     */
    private static final class Script {
        private final int @Nullable [] @NotNull [] ticks;

        private int @Nullable [] setup;

        private Script() {
            this.ticks = new int[SCRIPT_TICKS][];

            this.setup = null;
        }
    }

    /**
     * Logs what a presentation listener hears.
     */
    private static final class LoggingListener implements PresentationListener<ValueEvent> {
        private final @NotNull List<@NotNull String> log;

        private LoggingListener() {
            this.log = new ArrayList<>();
        }

        @NotNull List<@NotNull String> getLog() {
            return this.log;
        }

        @Override
        public void onEvent(@NotNull ValueEvent event) {
            this.log.add("event " + event.getValue());
        }

        @Override
        public void onRetracted(@NotNull ValueEvent event) {
            this.log.add("retracted " + event.getValue());
        }

        @Override
        public void onResync() {
            this.log.add("resync");
        }
    }

    /**
     * Runs the ticks of one scripted game.
     */
    private static final class ScriptedGame {
        private final @NotNull Script script;
        private final @NotNull Game game;
        private final @NotNull Simulation simulation;

        private ScriptedGame() {
            this.script = new Script();

            Script values = this.script;
            GameDefinition definition = new GameDefinition.Builder().useSystem(SCRIPT, context -> new ScriptSystem(values))
                                                                    .addTickPhase(SCRIPT)
                                                                    .build();
            GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                    .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                    .setSeed(SEED)
                    .build();

            this.game       = Game.create(definition, setup);
            this.simulation = new Simulation(this.game);
        }

        private void set(int tick, int @NotNull ... values) {
            this.script.ticks[tick] = values;
        }

        private void setSetup(int @NotNull ... values) {
            this.script.setup = values;
        }

        private int getTick() {
            return this.simulation.getTick();
        }

        private void runTick() {
            this.game.getSystem(SCRIPT).started = true;
            this.simulation.tick();
        }

        private void runSetupTick() {
            this.simulation.setupTick();
        }

        private void play() {
            this.simulation.getEffects().play();
        }

        private @NotNull StateSnapshotBuffer capture() {
            StateSnapshotBuffer snapshot = new StateSnapshotBuffer();

            snapshot.capture(this.game, true);

            return snapshot;
        }

        private void restore(@NotNull StateSnapshotBuffer snapshot) throws IOException {
            this.simulation.restore(snapshot, false);
        }
    }

    @Test
    void predicted_event_is_delivered_once_when_a_rerun_publishes_it_again() throws IOException {
        ScriptedGame shown = new ScriptedGame();
        StandardPresentationEventBus bus = new StandardPresentationEventBus();
        LoggingListener listener = new LoggingListener();

        bus.attach(shown.simulation);
        bus.addListener(ValueEvent.TYPE, listener, Delivery.PREDICTED);
        shown.set(0, FIRST_VALUE);

        StateSnapshotBuffer before = shown.capture();

        shown.runTick();
        shown.play();
        shown.restore(before);
        shown.runTick();
        shown.play();

        Assertions.assertEquals(List.of("event " + FIRST_VALUE), listener.getLog());
    }

    @Test
    void changed_event_is_retracted_and_delivered_with_its_new_values() throws IOException {
        ScriptedGame shown = new ScriptedGame();
        StandardPresentationEventBus bus = new StandardPresentationEventBus();
        LoggingListener listener = new LoggingListener();

        bus.attach(shown.simulation);
        bus.addListener(ValueEvent.TYPE, listener, Delivery.PREDICTED);
        shown.set(0, FIRST_VALUE, SECOND_VALUE);

        StateSnapshotBuffer before = shown.capture();

        shown.runTick();
        shown.play();
        shown.set(0, CHANGED_VALUE, SECOND_VALUE);
        shown.restore(before);
        shown.runTick();
        shown.play();

        Assertions.assertEquals(List.of("event " + FIRST_VALUE, "event " + SECOND_VALUE, "retracted " + FIRST_VALUE, "event " + CHANGED_VALUE),
                                listener.getLog(), "the unchanged event stays, the changed one is retracted and comes anew");
    }

    @Test
    void vanished_event_is_retracted() throws IOException {
        ScriptedGame shown = new ScriptedGame();
        StandardPresentationEventBus bus = new StandardPresentationEventBus();
        LoggingListener listener = new LoggingListener();

        bus.attach(shown.simulation);
        bus.addListener(ValueEvent.TYPE, listener, Delivery.PREDICTED);
        shown.set(0, FIRST_VALUE, FIRST_VALUE);

        StateSnapshotBuffer before = shown.capture();

        shown.runTick();
        shown.play();
        shown.set(0, FIRST_VALUE);
        shown.restore(before);
        shown.runTick();
        shown.play();

        Assertions.assertEquals(List.of("event " + FIRST_VALUE, "event " + FIRST_VALUE, "retracted " + FIRST_VALUE), listener.getLog(),
                                "the second equal event of the tick is the one that vanished");
    }

    @Test
    void confirmed_event_is_delivered_once_its_tick_is_confirmed_with_its_last_values() throws IOException {
        ScriptedGame shown = new ScriptedGame();
        StandardPresentationEventBus bus = new StandardPresentationEventBus();
        LoggingListener listener = new LoggingListener();

        bus.attach(shown.simulation);
        bus.addListener(ValueEvent.TYPE, listener, Delivery.CONFIRMED);
        shown.set(0, FIRST_VALUE);

        StateSnapshotBuffer before = shown.capture();

        shown.runTick();
        shown.play();

        Assertions.assertEquals(List.of(), listener.getLog(), "the tick is not confirmed");

        shown.set(0, CHANGED_VALUE);
        shown.restore(before);
        shown.runTick();
        shown.play();
        shown.simulation.confirm(shown.getTick());
        shown.play();

        Assertions.assertEquals(List.of("event " + CHANGED_VALUE), listener.getLog(), "only the confirmed content comes");
    }

    @Test
    void confirmed_event_is_delivered_through_the_confirmed_effects_of_a_replay() {
        ScriptedGame shown = new ScriptedGame();
        StandardPresentationEventBus bus = new StandardPresentationEventBus();
        LoggingListener confirmed = new LoggingListener();
        LoggingListener predicted = new LoggingListener();

        bus.attach(shown.simulation);
        bus.addListener(ValueEvent.TYPE, confirmed, Delivery.CONFIRMED);
        bus.addListener(ValueEvent.TYPE, predicted, Delivery.PREDICTED);
        shown.set(0, FIRST_VALUE);
        shown.runTick();
        shown.play();

        Assertions.assertEquals(List.of(), confirmed.getLog());

        shown.simulation.confirmEffects(shown.getTick());
        shown.play();

        Assertions.assertEquals(List.of("event " + FIRST_VALUE), confirmed.getLog());
        Assertions.assertEquals(List.of("event " + FIRST_VALUE), predicted.getLog(), "each delivery receives the event once");
    }

    @Test
    void subscription_receives_and_retracts_only_the_events_from_its_subscription_tick_on() throws IOException {
        ScriptedGame shown = new ScriptedGame();
        StandardPresentationEventBus bus = new StandardPresentationEventBus();
        LoggingListener early = new LoggingListener();
        LoggingListener late = new LoggingListener();

        bus.attach(shown.simulation);
        bus.addListener(ValueEvent.TYPE, early, Delivery.PREDICTED);
        shown.set(0, FIRST_VALUE);
        shown.set(1, SECOND_VALUE);

        StateSnapshotBuffer before = shown.capture();

        shown.runTick();
        shown.runTick();
        bus.addListener(ValueEvent.TYPE, late, Delivery.PREDICTED);
        shown.play();

        Assertions.assertEquals(List.of("event " + FIRST_VALUE, "event " + SECOND_VALUE), early.getLog());
        Assertions.assertEquals(List.of(), late.getLog(), "the events of ticks before the subscription tick do not come");

        shown.set(1, CHANGED_VALUE);
        shown.restore(before);
        shown.runTick();
        shown.runTick();
        shown.play();

        Assertions.assertEquals(List.of("event " + FIRST_VALUE, "event " + SECOND_VALUE, "retracted " + SECOND_VALUE, "event " + CHANGED_VALUE),
                                early.getLog());
        Assertions.assertEquals(List.of(), late.getLog(), "neither the rerun events nor the retraction of an event it never received come");

        shown.set(2, FIRST_VALUE);
        shown.runTick();
        shown.play();

        Assertions.assertEquals(List.of("event " + FIRST_VALUE), late.getLog(), "the events from the subscription tick on come");
    }

    @Test
    void closed_subscription_receives_nothing_more() {
        ScriptedGame shown = new ScriptedGame();
        StandardPresentationEventBus bus = new StandardPresentationEventBus();
        LoggingListener listener = new LoggingListener();

        bus.attach(shown.simulation);

        Subscription subscription = bus.addListener(ValueEvent.TYPE, listener, Delivery.PREDICTED);

        shown.set(0, FIRST_VALUE);
        shown.runTick();
        subscription.close();
        shown.play();

        Assertions.assertFalse(subscription.isEnabled());
        Assertions.assertThrows(IllegalStateException.class, () -> subscription.setEnabled(true), "a presentation subscription only closes");
        Assertions.assertEquals(List.of(), listener.getLog());
        Assertions.assertFalse(shown.game.getEvents().getChannel(ValueEvent.TYPE).isListened(), "a type without subscriptions is not copied");
    }

    @Test
    void remove_listener_removes_every_subscription_of_the_listener() {
        ScriptedGame shown = new ScriptedGame();
        StandardPresentationEventBus bus = new StandardPresentationEventBus();
        LoggingListener listener = new LoggingListener();

        bus.attach(shown.simulation);

        Subscription first = bus.addListener(ValueEvent.TYPE, listener, Delivery.PREDICTED);
        Subscription second = bus.addListener(ValueEvent.TYPE, listener, Delivery.PREDICTED);

        bus.removeListener(ValueEvent.TYPE, listener);
        shown.set(0, FIRST_VALUE);
        shown.runTick();
        shown.play();

        Assertions.assertFalse(first.isEnabled());
        Assertions.assertFalse(second.isEnabled());
        Assertions.assertEquals(List.of(), listener.getLog());
    }

    @Test
    void play_step_on_another_thread_should_fail() throws InterruptedException {
        ScriptedGame shown = new ScriptedGame();
        StandardPresentationEventBus bus = new StandardPresentationEventBus();
        LoggingListener listener = new LoggingListener();
        List<Throwable> failures = new ArrayList<>();

        bus.attach(shown.simulation);
        bus.addListener(ValueEvent.TYPE, listener, Delivery.PREDICTED);
        shown.set(0, FIRST_VALUE);
        shown.runTick();

        Thread other = new Thread(() -> {
            try {
                shown.play();
            } catch (IllegalStateException exception) {
                failures.add(exception);
            }
        });

        other.start();
        other.join();

        Assertions.assertEquals(1, failures.size(), "the bus belongs to the thread that attached it");
        Assertions.assertEquals(List.of(), listener.getLog());
    }

    @Test
    void subscribers_resync_after_ticks_without_presentation_and_receive_none_of_their_events() {
        ScriptedGame shown = new ScriptedGame();
        StandardPresentationEventBus bus = new StandardPresentationEventBus();
        LoggingListener listener = new LoggingListener();

        bus.attach(shown.simulation);
        bus.addListener(ValueEvent.TYPE, listener, Delivery.PREDICTED);
        shown.set(0, FIRST_VALUE);
        shown.set(1, SECOND_VALUE);
        shown.simulation.getEffects().setPresenting(false);
        shown.runTick();
        shown.simulation.getEffects().setPresenting(true);
        shown.runTick();
        shown.play();

        Assertions.assertEquals(List.of("resync", "event " + SECOND_VALUE), listener.getLog());
    }

    @Test
    void subscribers_resync_after_a_restore_to_a_confirmed_tick_and_receive_its_events_again() throws IOException {
        ScriptedGame shown = new ScriptedGame();
        StandardPresentationEventBus bus = new StandardPresentationEventBus();
        LoggingListener listener = new LoggingListener();

        bus.attach(shown.simulation);
        bus.addListener(ValueEvent.TYPE, listener, Delivery.PREDICTED);
        shown.set(0, FIRST_VALUE);
        shown.set(1, SECOND_VALUE);

        StateSnapshotBuffer start = shown.capture();

        shown.runTick();
        shown.runTick();
        shown.simulation.confirmEffects(shown.getTick());
        shown.play();
        shown.restore(start);
        shown.runTick();
        shown.play();

        Assertions.assertEquals(List.of("event " + FIRST_VALUE, "event " + SECOND_VALUE, "resync", "event " + FIRST_VALUE), listener.getLog());
    }

    @Test
    void subscription_stays_and_resyncs_when_the_bus_moves_to_another_simulation() {
        ScriptedGame first = new ScriptedGame();
        ScriptedGame second = new ScriptedGame();
        StandardPresentationEventBus bus = new StandardPresentationEventBus();
        LoggingListener listener = new LoggingListener();

        bus.attach(first.simulation);
        bus.addListener(ValueEvent.TYPE, listener, Delivery.PREDICTED);
        first.set(0, FIRST_VALUE);
        second.set(0, SECOND_VALUE);
        first.runTick();
        bus.attach(second.simulation);
        first.play();
        second.runTick();
        second.play();

        Assertions.assertSame(second.simulation, bus.findSimulation());
        Assertions.assertEquals(List.of("resync", "event " + SECOND_VALUE), listener.getLog(), "the left simulation delivers nothing");
        Assertions.assertFalse(first.game.getEvents().getChannel(ValueEvent.TYPE).isListened(), "the left game copies no event");
    }

    @Test
    void setup_tick_events_are_delivered() {
        ScriptedGame shown = new ScriptedGame();
        StandardPresentationEventBus bus = new StandardPresentationEventBus();
        LoggingListener listener = new LoggingListener();

        bus.attach(shown.simulation);
        bus.addListener(ValueEvent.TYPE, listener, Delivery.PREDICTED);
        shown.setSetup(SETUP_VALUE);
        shown.runSetupTick();
        shown.play();

        Assertions.assertEquals(List.of("event " + SETUP_VALUE), listener.getLog());
    }

    @Test
    void add_listener_should_reject_a_type_without_copier() {
        StandardPresentationEventBus bus = new StandardPresentationEventBus();
        EventType<ValueEvent> uncopied = EventType.post("test.uncopied", ValueEvent.class, ValueEvent::new);

        Assertions.assertThrows(IllegalArgumentException.class, () -> bus.addListener(uncopied, new LoggingListener(), Delivery.PREDICTED));
    }

    @Test
    void steady_presentation_allocates_nothing_per_tick() throws IOException {
        com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();

        Assumptions.assumeTrue(threads.isThreadAllocatedMemorySupported() && threads.isThreadAllocatedMemoryEnabled());

        ScriptedGame shown = new ScriptedGame();
        StandardPresentationEventBus bus = new StandardPresentationEventBus();
        int[] counts = new int[2];
        int[] values = new int[STEADY_EVENTS];

        for (int index = 0; index < values.length; index++) {
            values[index] = index;
        }

        bus.attach(shown.simulation);
        bus.addListener(ValueEvent.TYPE, event -> counts[0]++, Delivery.PREDICTED);
        bus.addListener(ValueEvent.TYPE, event -> counts[1]++, Delivery.CONFIRMED);

        for (int tick = 0; tick < SCRIPT_TICKS; tick++) {
            shown.set(tick, values);
        }

        runSteadyTicks(shown, WARM_UP_TICKS);

        long threadId = Thread.currentThread().threadId();
        long before = threads.getThreadAllocatedBytes(threadId);

        runSteadyTicks(shown, MEASURED_TICKS);

        long allocated = threads.getThreadAllocatedBytes(threadId) - before;

        Assertions.assertEquals((WARM_UP_TICKS + MEASURED_TICKS) * STEADY_EVENTS, counts[0]);
        Assertions.assertEquals((WARM_UP_TICKS + MEASURED_TICKS - 1) * STEADY_EVENTS, counts[1], "the last tick is not confirmed");
        // The compiler of the virtual machine allocates a few hundred bytes at any tick when it replaces code. An object per tick takes at least
        // 16 bytes in each of them.
        Assertions.assertTrue(allocated < MEASURED_TICKS, () -> allocated + " bytes allocated by " + MEASURED_TICKS + " presented ticks");
    }

    /**
     * Runs ticks, each confirmed one tick later, and plays their effects.
     */
    private static void runSteadyTicks(@NotNull ScriptedGame shown, int count) {
        for (int index = 0; index < count; index++) {
            shown.runTick();
            shown.simulation.confirm(shown.getTick() - 1);
            shown.play();
        }
    }
}
