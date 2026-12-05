package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests the attach hooks of widgets: a widget hears when its tree joins and leaves a layer, binds its own handlers again each time it is hosted
 * again, and a replace is the replaced tree leaving and the replacement's tree joining.
 */
final class WidgetTest {
    private static final float LAYER_SIZE = 100;
    private static final float BUTTON_SIZE = 20;
    private static final float INSIDE = BUTTON_SIZE / 2;

    /**
     * Binds its own activation in the controller of every layer it joins and notes what it hears.
     */
    private static final class SelfBindingButton extends Button {
        private final @NotNull String label;
        private final @NotNull List<@NotNull String> events;

        private SelfBindingButton(@NotNull String label, @NotNull List<@NotNull String> events) {
            super(label);

            this.label  = label;
            this.events = events;
        }

        @Override
        protected void onAttached(@NotNull UiLayer layer) {
            this.events.add(this.label + " attached to " + layer.getName());

            layer.getController().bind(this).onActivated(button -> this.events.add(this.label + " activated"));
        }

        @Override
        protected void onDetached(@NotNull UiLayer layer) {
            this.events.add(this.label + " detached from " + layer.getName());
        }
    }

    /**
     * Notes what it hears.
     */
    private static final class NotingPanel extends Panel {
        private final @NotNull String label;
        private final @NotNull List<@NotNull String> events;

        private NotingPanel(@NotNull String label, @NotNull List<@NotNull String> events) {
            this.label  = label;
            this.events = events;
        }

        @Override
        protected void onAttached(@NotNull UiLayer layer) {
            this.events.add(this.label + " attached to " + layer.getName());
        }

        @Override
        protected void onDetached(@NotNull UiLayer layer) {
            this.events.add(this.label + " detached from " + layer.getName());
        }
    }

    private static @NotNull UiLayer createLayer(@NotNull String name) {
        UiLayer layer = new UiLayer(name, Theme.EMPTY, false);

        layer.setBounds(0, 0, LAYER_SIZE, LAYER_SIZE);

        return layer;
    }

    private static void click(@NotNull UiLayer layer) {
        layer.pressAt(INSIDE, INSIDE);
        layer.release(INSIDE, INSIDE);
    }

    @Test
    void a_widget_that_binds_itself_on_attach_works_again_each_time_it_is_hosted_again() {
        List<String> events = new ArrayList<>();
        UiLayer dialog = createLayer("dialog");
        UiLayer other = createLayer("other");
        Panel region = new Panel();
        SelfBindingButton button = new SelfBindingButton("button", events);

        region.setBounds(0, 0, LAYER_SIZE, LAYER_SIZE);
        button.setBounds(0, 0, BUTTON_SIZE, BUTTON_SIZE);
        region.add(button);

        Assertions.assertEquals(List.of(), events, "a tree outside a layer joins none");

        dialog.add(region);
        click(dialog);
        dialog.remove(region);
        click(dialog);
        dialog.add(region);
        click(dialog);

        Assertions.assertEquals(List.of("button attached to dialog", "button activated", "button detached from dialog",
                                        "button attached to dialog", "button activated"), events,
                                "the binding ends with the removal and starts again once per hosting");

        events.clear();
        region.remove(button);
        other.add(button);
        click(other);

        Assertions.assertEquals(List.of("button detached from dialog", "button attached to other", "button activated"), events,
                                "a widget moved to another layer binds in that layer");
    }

    @Test
    void the_widgets_of_a_tree_hear_joining_parents_first_and_leaving_children_first() {
        List<String> events = new ArrayList<>();
        UiLayer layer = createLayer("layer");
        NotingPanel outer = new NotingPanel("outer", events);
        NotingPanel inner = new NotingPanel("inner", events);
        SelfBindingButton button = new SelfBindingButton("button", events);

        inner.add(button);
        outer.add(inner);

        layer.add(outer);
        layer.remove(outer);

        Assertions.assertEquals(List.of("outer attached to layer", "inner attached to layer", "button attached to layer",
                                        "button detached from layer", "inner detached from layer", "outer detached from layer"), events);
    }

    @Test
    void replace_widget_should_detach_the_replaced_tree_and_attach_the_replacement_tree() {
        List<String> events = new ArrayList<>();
        UiLayer layer = createLayer("layer");
        NotingPanel replaced = new NotingPanel("replaced", events);
        NotingPanel replacement = new NotingPanel("replacement", events);
        SelfBindingButton button = new SelfBindingButton("button", events);

        replaced.setBounds(0, 0, LAYER_SIZE, LAYER_SIZE);
        button.setBounds(0, 0, BUTTON_SIZE, BUTTON_SIZE);
        replaced.add(button);
        layer.add(replaced);
        layer.getController().bind(button).onActivated(widget -> events.add("bound by the replaced panel"));

        events.clear();
        layer.replaceWidget(replaced, replacement);
        click(layer);

        Assertions.assertSame(replacement, button.getParent());
        Assertions.assertEquals(List.of("button detached from layer", "replaced detached from layer",
                                        "replacement attached to layer", "button attached to layer", "button activated"), events,
                                "the moved child binds itself once again, and the bindings of the replaced tree end");
    }
}
