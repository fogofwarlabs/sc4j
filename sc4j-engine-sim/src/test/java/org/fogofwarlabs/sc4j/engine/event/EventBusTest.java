package org.fogofwarlabs.sc4j.engine.event;

import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests the registration and dispatch of simulation events: the registration order, the calls after a cancel, enabling and removing listeners,
 * the state hash of the subscriptions and the closed registration.
 */
final class EventBusTest {
    private static final int WIDE_LISTENER_COUNT = 130;

    /**
     * A post-event of the tests that carries one value.
     */
    private static final class ValueEvent extends PostEvent {
        private static final @NotNull EventType<ValueEvent> TYPE = EventType.post("test.value-changed", ValueEvent.class, ValueEvent::new);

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
    }

    /**
     * A second post-event of the tests.
     */
    private static final class OtherEvent extends PostEvent {
        private static final @NotNull EventType<OtherEvent> TYPE = EventType.post("test.other-happened", OtherEvent.class, OtherEvent::new);
    }

    /**
     * A pre-event of the tests with a value and a cancellation without a reason.
     */
    private static final class AmountEvent extends PreEvent {
        private static final @NotNull EventType<AmountEvent> TYPE = EventType.pre("test.amount-changing", AmountEvent.class, AmountEvent::new);

        private int amount;
        private boolean cancelled;

        private AmountEvent() {
            this.amount    = 0;
            this.cancelled = false;
        }

        int getAmount() {
            return this.amount;
        }

        void setAmount(int amount) {
            this.checkDispatching();

            this.amount = amount;
        }

        boolean isCancelled() {
            return this.cancelled;
        }

        void setCancelled(boolean cancelled) {
            this.checkDispatching();

            this.cancelled = cancelled;
        }

        void reset(int amount) {
            this.checkFilling();

            this.amount    = amount;
            this.cancelled = false;
        }
    }

    /**
     * Records the values it hears.
     */
    private static final class Recorder {
        private final @NotNull List<@NotNull String> heard;
        private final @NotNull String name;

        private Recorder(@NotNull List<@NotNull String> heard, @NotNull String name) {
            this.heard = heard;
            this.name  = name;
        }

        void onValue(@NotNull ValueEvent event) {
            this.heard.add(this.name + " " + event.getValue());
        }
    }

    private static void publishValue(@NotNull EventChannel<ValueEvent> channel, int value) {
        ValueEvent event = channel.prepare();

        event.setValue(value);
        channel.publish(event);
    }

    private static @NotNull AmountEvent publishAmount(@NotNull EventChannel<AmountEvent> channel, int amount) {
        AmountEvent event = channel.prepare();

        event.reset(amount);
        channel.publish(event);

        return event;
    }

    private static long hash(@NotNull EventBus events) {
        StateHash hash = new StateHash();

        events.contributeStateHash(hash, StateScope.SHARED);

        return hash.getValue();
    }

    @Test
    void publish_should_call_the_listeners_in_registration_order() {
        EventBus events = new EventBus();
        List<String> heard = new ArrayList<>();

        events.addListener(ValueEvent.TYPE, event -> heard.add("first " + event.getValue()));
        events.addListener(List.of(OtherEvent.TYPE, ValueEvent.TYPE), event -> heard.add("bridge " + event.getClass().getSimpleName()));
        events.addListener(ValueEvent.TYPE, event -> heard.add("last " + event.getValue()));

        publishValue(events.getChannel(ValueEvent.TYPE), 7);

        Assertions.assertEquals(List.of("first 7", "bridge ValueEvent", "last 7"), heard);
    }

    @Test
    void publish_should_keep_the_order_of_listeners_beyond_one_word_of_bits() {
        EventBus events = new EventBus();
        List<String> heard = new ArrayList<>();
        List<Subscription> subscriptions = new ArrayList<>();
        List<String> expected = new ArrayList<>();

        for (int index = 0; index < WIDE_LISTENER_COUNT; index++) {
            subscriptions.add(events.addListener(ValueEvent.TYPE, new Recorder(heard, Integer.toString(index))::onValue));
        }

        events.closeRegistration();

        for (int index = 0; index < WIDE_LISTENER_COUNT; index++) {
            if (index % 3 == 0) {
                subscriptions.get(index).setEnabled(false);
            } else {
                expected.add(index + " 1");
            }
        }

        publishValue(events.getChannel(ValueEvent.TYPE), 1);

        Assertions.assertEquals(expected, heard);
    }

    @Test
    void publish_should_call_every_listener_of_a_cancelled_pre_event() {
        EventBus events = new EventBus();
        List<String> heard = new ArrayList<>();

        events.addListener(AmountEvent.TYPE, event -> {
            event.setCancelled(true);
            heard.add("cancels");
        });
        events.addListener(AmountEvent.TYPE, event -> {
            if (event.isCancelled()) {
                heard.add("skips");

                return;
            }

            event.setAmount(0);
        });
        events.addListener(AmountEvent.TYPE, event -> {
            heard.add("sees " + event.isCancelled());
            event.setCancelled(false);
            event.setAmount(event.getAmount() * 2);
        });

        AmountEvent event = publishAmount(events.getChannel(AmountEvent.TYPE), 5);

        Assertions.assertEquals(List.of("cancels", "skips", "sees true"), heard);
        Assertions.assertFalse(event.isCancelled(), "a later listener may take the cancel back");
        Assertions.assertEquals(10, event.getAmount());
    }

    @Test
    void publish_should_start_a_reused_pre_event_without_the_cancellation_of_its_last_publish() {
        EventBus events = new EventBus();
        EventChannel<AmountEvent> channel = events.getChannel(AmountEvent.TYPE);

        events.addListener(AmountEvent.TYPE, event -> {
            if (event.getAmount() == 1) {
                event.setCancelled(true);
            }
        });

        AmountEvent first = publishAmount(channel, 1);

        Assertions.assertTrue(first.isCancelled());

        AmountEvent second = publishAmount(channel, 2);

        Assertions.assertSame(first, second, "the channel reuses the event of its depth");
        Assertions.assertFalse(second.isCancelled(), "the fill method clears the cancellation");
        Assertions.assertEquals(2, second.getAmount());
    }

    @Test
    void is_listened_should_follow_the_enabled_listeners() {
        EventBus events = new EventBus();

        Assertions.assertFalse(events.getChannel(OtherEvent.TYPE).isListened());

        Subscription subscription = events.addListener(ValueEvent.TYPE, event -> {
        }, false);
        EventChannel<ValueEvent> channel = events.getChannel(ValueEvent.TYPE);

        Assertions.assertFalse(channel.isListened());
        Assertions.assertFalse(subscription.isEnabled());

        subscription.setEnabled(true);

        Assertions.assertTrue(channel.isListened());
        Assertions.assertTrue(subscription.isEnabled());

        subscription.close();

        Assertions.assertFalse(channel.isListened());
        Assertions.assertFalse(subscription.isEnabled());
    }

    @Test
    void set_enabled_during_a_dispatch_should_apply_from_the_next_publish() {
        EventBus events = new EventBus();
        List<String> heard = new ArrayList<>();
        List<Subscription> later = new ArrayList<>();

        events.addListener(ValueEvent.TYPE, event -> {
            heard.add("switch " + event.getValue());
            later.get(0).setEnabled(false);
            later.get(1).setEnabled(true);
        });
        later.add(events.addListener(ValueEvent.TYPE, event -> heard.add("enabled " + event.getValue())));
        later.add(events.addListener(ValueEvent.TYPE, event -> heard.add("disabled " + event.getValue()), false));

        EventChannel<ValueEvent> channel = events.getChannel(ValueEvent.TYPE);

        publishValue(channel, 1);
        publishValue(channel, 2);

        Assertions.assertEquals(List.of("switch 1", "enabled 1", "switch 2", "disabled 2"), heard);
    }

    @Test
    void remove_listener_should_remove_only_the_registered_object() {
        EventBus events = new EventBus();
        List<String> heard = new ArrayList<>();
        Recorder recorder = new Recorder(heard, "recorder");
        GameEventListener<ValueEvent> listener = recorder::onValue;
        EventChannel<ValueEvent> channel = events.getChannel(ValueEvent.TYPE);

        events.addListener(ValueEvent.TYPE, listener);
        events.removeListener(ValueEvent.TYPE, recorder::onValue);
        events.removeListener(OtherEvent.TYPE, event -> {
        });
        publishValue(channel, 1);

        events.removeListener(ValueEvent.TYPE, listener);
        publishValue(channel, 2);

        Assertions.assertEquals(List.of("recorder 1"), heard);
        Assertions.assertFalse(channel.isListened());
    }

    @Test
    void set_enabled_should_fail_once_the_subscription_is_closed() {
        EventBus events = new EventBus();
        Subscription subscription = events.addListener(ValueEvent.TYPE, event -> {
        });

        subscription.close();
        subscription.close();

        Assertions.assertThrows(IllegalStateException.class, () -> subscription.setEnabled(true));
        Assertions.assertFalse(events.getChannel(ValueEvent.TYPE).isListened());
    }

    @Test
    void close_should_end_every_registration_of_a_bridge() {
        EventBus events = new EventBus();
        Subscription subscription = events.addListener(List.of(ValueEvent.TYPE, OtherEvent.TYPE), event -> {
        });

        Assertions.assertTrue(events.getChannel(ValueEvent.TYPE).isListened());
        Assertions.assertTrue(events.getChannel(OtherEvent.TYPE).isListened());

        subscription.close();

        Assertions.assertFalse(events.getChannel(ValueEvent.TYPE).isListened());
        Assertions.assertFalse(events.getChannel(OtherEvent.TYPE).isListened());
    }

    @Test
    void a_bridge_should_still_control_its_other_types_after_one_type_is_removed() {
        EventBus events = new EventBus();
        GameEventListener<PostEvent> listener = event -> {
        };
        Subscription subscription = events.addListener(List.of(ValueEvent.TYPE, OtherEvent.TYPE), listener);
        EventChannel<ValueEvent> value = events.getChannel(ValueEvent.TYPE);
        EventChannel<OtherEvent> other = events.getChannel(OtherEvent.TYPE);

        events.closeRegistration();
        events.removeListener(ValueEvent.TYPE, listener);

        Assertions.assertFalse(value.isListened());
        Assertions.assertTrue(subscription.isEnabled());

        subscription.setEnabled(false);

        Assertions.assertFalse(other.isListened());
        Assertions.assertFalse(subscription.isEnabled());

        subscription.setEnabled(true);

        Assertions.assertTrue(other.isListened());
        Assertions.assertFalse(value.isListened(), "the removed type stays removed");

        subscription.close();

        Assertions.assertFalse(other.isListened());
        Assertions.assertThrows(IllegalStateException.class, () -> subscription.setEnabled(true));
    }

    @Test
    void add_listener_should_fail_once_the_registration_is_closed() {
        EventBus events = new EventBus();

        events.closeRegistration();

        Assertions.assertFalse(events.isRegistering());
        Assertions.assertThrows(IllegalStateException.class, () -> events.addListener(ValueEvent.TYPE, event -> {
        }));
        Assertions.assertThrows(IllegalStateException.class, () -> events.addListener(List.of(ValueEvent.TYPE), event -> {
        }));
        Assertions.assertNotNull(events.getChannel(ValueEvent.TYPE), "a publishing system still gets its channel");
    }

    @Test
    void contribute_state_hash_should_mix_nothing_while_every_registration_is_in_its_creation_state() {
        EventBus events = new EventBus();
        long empty = new StateHash().getValue();
        Subscription first = events.addListener(ValueEvent.TYPE, event -> {
        });
        Subscription second = events.addListener(OtherEvent.TYPE, event -> {
        }, false);

        first.setEnabled(false);
        first.setEnabled(true);
        second.setEnabled(true);
        events.closeRegistration();

        Assertions.assertEquals(empty, hash(events), "changes while the game is created set the creation state");

        second.setEnabled(false);

        long disabled = hash(events);

        second.close();

        long removed = hash(events);

        Assertions.assertNotEquals(empty, disabled);
        Assertions.assertNotEquals(empty, removed);
        Assertions.assertNotEquals(disabled, removed);
    }

    @Test
    void contribute_state_hash_should_mix_nothing_once_a_subscription_is_back_in_its_creation_state() {
        EventBus events = new EventBus();
        long empty = new StateHash().getValue();
        Subscription subscription = events.addListener(ValueEvent.TYPE, event -> {
        });

        events.closeRegistration();
        subscription.setEnabled(false);
        subscription.setEnabled(true);

        Assertions.assertEquals(empty, hash(events));
    }
}
