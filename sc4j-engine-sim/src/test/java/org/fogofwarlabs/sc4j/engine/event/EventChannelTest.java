package org.fogofwarlabs.sc4j.engine.event;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests the publish of a channel: the reused event objects of nested dispatches, the depth limit, the depth after a failing listener and the
 * fill and dispatch locks of the events.
 */
final class EventChannelTest {
    /**
     * A post-event of the tests that carries one value.
     */
    private static final class DepthEvent extends PostEvent {
        private static final @NotNull EventType<DepthEvent> TYPE = EventType.post("test.depth-reached", DepthEvent.class, DepthEvent::new);

        private int value;

        private DepthEvent() {
            this.value = 0;
        }

        int getValue() {
            return this.value;
        }

        void setValue(int value) {
            this.checkFilling();

            this.value = value;
        }
    }

    /**
     * A pre-event of the tests with one value its listeners set.
     */
    private static final class ValueEvent extends PreEvent {
        private static final @NotNull EventType<ValueEvent> TYPE = EventType.pre("test.value-checking", ValueEvent.class, ValueEvent::new);

        private int value;

        private ValueEvent() {
            this.value = 0;
        }

        int getValue() {
            return this.value;
        }

        void setValue(int value) {
            this.checkDispatching();

            this.value = value;
        }
    }

    private static void publish(@NotNull EventChannel<DepthEvent> channel, int value) {
        DepthEvent event = channel.prepare();

        event.setValue(value);
        channel.publish(event);
    }

    @Test
    void prepare_should_give_each_nested_dispatch_its_own_event() {
        EventBus events = new EventBus();
        EventChannel<DepthEvent> channel = events.getChannel(DepthEvent.TYPE);
        List<Integer> seen = new ArrayList<>();

        events.addListener(DepthEvent.TYPE, event -> {
            if (event.getValue() < 3) {
                publish(channel, event.getValue() + 1);
            }

            seen.add(event.getValue());
        });

        DepthEvent outer = channel.prepare();

        outer.setValue(1);
        channel.publish(outer);

        Assertions.assertEquals(List.of(3, 2, 1), seen, "a nested publish leaves the outer event as it is");
        Assertions.assertSame(outer, channel.prepare(), "the outermost depth reuses its event");
    }

    @Test
    void prepare_should_fail_beyond_the_maximum_depth_and_the_depth_should_go_back() {
        EventBus events = new EventBus();
        EventChannel<DepthEvent> channel = events.getChannel(DepthEvent.TYPE);
        int[] deepest = {0};

        events.addListener(DepthEvent.TYPE, event -> {
            deepest[0] = Math.max(deepest[0], event.getValue());

            publish(channel, event.getValue() + 1);
        });

        DepthEvent outer = channel.prepare();

        outer.setValue(1);

        Assertions.assertThrows(IllegalStateException.class, () -> channel.publish(outer));
        Assertions.assertEquals(EventChannel.MAXIMUM_DEPTH, deepest[0]);
        Assertions.assertSame(outer, channel.prepare(), "the failed dispatches leave the channel at the outermost depth");
        Assertions.assertFalse(outer.isDispatching());
    }

    @Test
    void a_failing_listener_should_leave_the_channel_at_its_depth() {
        EventBus events = new EventBus();
        EventChannel<DepthEvent> channel = events.getChannel(DepthEvent.TYPE);
        List<Integer> seen = new ArrayList<>();

        events.addListener(DepthEvent.TYPE, event -> {
            if (event.getValue() == 1) {
                throw Exceptions.newIllegalArgumentException("The listener fails.");
            }

            seen.add(event.getValue());
        });

        DepthEvent first = channel.prepare();

        first.setValue(1);

        Assertions.assertThrows(IllegalArgumentException.class, () -> channel.publish(first));

        publish(channel, 2);

        Assertions.assertEquals(List.of(2), seen);
        Assertions.assertSame(first, channel.prepare());
    }

    @Test
    void a_post_event_should_refuse_its_fill_methods_once_it_is_published() {
        EventBus events = new EventBus();
        EventChannel<DepthEvent> channel = events.getChannel(DepthEvent.TYPE);
        List<DepthEvent> kept = new ArrayList<>();

        events.addListener(DepthEvent.TYPE, event -> {
            Assertions.assertTrue(event.isDispatching());
            Assertions.assertThrows(IllegalStateException.class, () -> event.setValue(0), "a listener cannot change a post-event");

            kept.add(event);
        });

        publish(channel, 4);

        Assertions.assertThrows(IllegalStateException.class, () -> kept.get(0).setValue(0));
        Assertions.assertEquals(4, kept.get(0).getValue());
    }

    @Test
    void a_pre_event_should_refuse_its_setters_outside_its_dispatch() {
        EventBus events = new EventBus();
        EventChannel<ValueEvent> channel = events.getChannel(ValueEvent.TYPE);

        events.addListener(ValueEvent.TYPE, event -> event.setValue(2));

        ValueEvent event = channel.prepare();

        Assertions.assertTrue(event.isFilling());
        Assertions.assertThrows(IllegalStateException.class, () -> event.setValue(1));

        channel.publish(event);

        Assertions.assertEquals(2, event.getValue());
        Assertions.assertThrows(IllegalStateException.class, () -> event.setValue(1));
    }

    @Test
    void publish_should_refuse_an_event_that_is_not_prepared_at_the_current_depth() {
        EventBus events = new EventBus();
        EventChannel<DepthEvent> channel = events.getChannel(DepthEvent.TYPE);
        DepthEvent event = channel.prepare();

        channel.publish(event);

        Assertions.assertThrows(IllegalStateException.class, () -> channel.publish(event), "a published event is prepared again first");
        Assertions.assertThrows(IllegalArgumentException.class, () -> channel.publish(new DepthEvent()));
    }
}
