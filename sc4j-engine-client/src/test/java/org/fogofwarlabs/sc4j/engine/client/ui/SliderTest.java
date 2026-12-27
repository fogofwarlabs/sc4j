package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests that a slider holds its value on the stops of its range and steps, and that presses, drags, keys and the wheel move it by stops and
 * report the user's changes.
 */
final class SliderTest {
    private static final int SLIDER_ID = 1;
    private static final float WIDTH = 100;
    private static final float HEIGHT = 10;

    private static @NotNull UiLayer host(@NotNull Slider slider, int @NotNull [] changes) {
        UiLayer layer = new UiLayer("slider", Theme.EMPTY, false);

        layer.setBounds(0, 0, WIDTH, WIDTH);
        slider.setId(SLIDER_ID);
        slider.setBounds(0, 0, WIDTH, HEIGHT);
        layer.add(slider);
        layer.getController().bind(slider).onChanged(changed -> changes[0]++);

        return layer;
    }

    @Test
    void set_value_should_move_the_value_to_the_nearest_stop() {
        Slider slider = new Slider();

        slider.setRange(0, 10);
        slider.setStep(4);

        Assertions.assertEquals(4, slider.getStopCount(), "the stops 0, 4, 8 and the maximum 10");

        slider.setValue(5);

        Assertions.assertEquals(4, slider.getValue());

        slider.setValue(7);

        Assertions.assertEquals(8, slider.getValue());

        slider.setValue(9);

        Assertions.assertEquals(8, slider.getValue(), "a tie goes to the lower stop");

        slider.setValue(11);

        Assertions.assertEquals(10, slider.getValue());

        slider.setValue(-3);

        Assertions.assertEquals(0, slider.getValue());

        slider.setValue(8);
        slider.setStep(5);

        Assertions.assertEquals(10, slider.getValue(), "a new step moves the value to its nearest stop");
    }

    @Test
    void keys_and_the_wheel_step_the_value_by_one_stop_and_report_the_changes() {
        Slider slider = new Slider();
        int[] changes = new int[1];
        UiLayer layer = host(slider, changes);

        slider.setRange(0, 100);
        slider.setStep(25);
        layer.setFocused(slider);
        layer.handleKey(UiKey.RIGHT);

        Assertions.assertEquals(25, slider.getValue());

        layer.handleKey(UiKey.END);

        Assertions.assertEquals(100, slider.getValue());

        layer.handleKey(UiKey.RIGHT);
        layer.handleKey(UiKey.HOME);
        layer.handleKey(UiKey.LEFT);

        Assertions.assertEquals(0, slider.getValue());
        Assertions.assertEquals(3, changes[0], "the keys that did not move the value report nothing");
        Assertions.assertFalse(layer.handleKey(UiKey.UP), "Up and Down are left to the layer");

        layer.handleWheel(2);

        Assertions.assertEquals(50, slider.getValue());
        Assertions.assertEquals(4, changes[0]);
    }

    @Test
    void a_press_on_the_track_moves_one_stop_and_a_press_on_the_thumb_drags_it() {
        Slider slider = new Slider();
        int[] changes = new int[1];
        UiLayer layer = host(slider, changes);

        slider.setRange(0, 100);
        slider.setStep(25);
        slider.setValue(50);

        Assertions.assertEquals(46, slider.getThumbOffset(), "the stop 2 of 4 on a travel of 100 less the thumb of 8");

        layer.pressAt(90, 5);

        Widget released = layer.release(90, 5);

        Assertions.assertEquals(75, slider.getValue(), "a press after the thumb moves one stop");
        Assertions.assertNotNull(released, "a changed value reports the release");

        layer.pressAt(72, 5);
        layer.drag(10, 5);
        layer.release(10, 5);

        Assertions.assertEquals(0, slider.getValue(), "the dragged thumb follows the pointer");
        Assertions.assertEquals(2, changes[0]);
    }
}
