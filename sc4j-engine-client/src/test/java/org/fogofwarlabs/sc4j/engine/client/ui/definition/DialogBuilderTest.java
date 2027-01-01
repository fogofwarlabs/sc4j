package org.fogofwarlabs.sc4j.engine.client.ui.definition;

import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.ui.*;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.resource.RawFile;
import org.fogofwarlabs.sc4j.engine.resource.ResourceKey;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Checks that {@link DialogBuilder} builds widgets from dialog definitions with engine kinds, custom kinds and custom factories.
 */
final class DialogBuilderTest {
    private static final float ROW_HEIGHT = 12;

    /**
     * The sequence an animation control plays.
     */
    private static final @NotNull ControlProperty<String> SEQUENCE = ControlProperty.ofText("sequence");
    /**
     * A custom animation control kind.
     */
    private static final @NotNull ControlKind ANIMATION = new ControlKind("animation", List.of(SEQUENCE), DialogBuilderTest::createAnimation);

    private static final @NotNull String MENU = "{\"width\": 320, \"height\": 200, \"controls\": [" +
                                                "{\"id\": 1, \"kind\": \"panel\", \"x\": 10, \"y\": 10, \"width\": 300, \"height\": 180," +
                                                " \"children\": [" +
                                                "{\"id\": 2, \"name\": \"start\", \"kind\": \"button\", \"x\": 20, \"y\": 30, \"width\": 100," +
                                                " \"height\": 32, \"text\": \"Start\", \"align\": \"right\"," +
                                                " \"properties\": {\"default\": true, \"cancel\": true, \"hotkey\": \"s\", \"selected\": true}}," +
                                                "{\"id\": 3, \"kind\": \"option-button\", \"x\": 20, \"y\": 70, \"width\": 100, \"height\": 16," +
                                                " \"properties\": {\"group\": \"speed\", \"hidden\": true}}," +
                                                "{\"id\": 4, \"kind\": \"text-input\", \"x\": 20, \"y\": 90, \"width\": 100, \"height\": 16," +
                                                " \"text\": \"ab\", \"properties\": {\"maximumLength\": 3, \"disabled\": true}}," +
                                                "{\"id\": 5, \"kind\": \"list-box\", \"x\": 20, \"y\": 110, \"width\": 100, \"height\": 48}]}]}";
    private static final @NotNull String INTRO = "{\"width\": 64, \"height\": 64, \"controls\": [" +
                                                 "{\"name\": \"intro\", \"kind\": \"animation\", \"x\": 0, \"y\": 0, \"width\": 64, \"height\": 64," +
                                                 " \"properties\": {\"sequence\": \"portal\", \"hotkey\": \"p\"}}]}";

    /**
     * A custom text widget of the animation kind.
     */
    private static final class AnimationWidget extends TextWidget {
        private final @NotNull String sequence;

        private AnimationWidget(@NotNull String sequence) {
            super("");

            this.sequence = sequence;
        }

        @Override
        public boolean isPressable() {
            return true;
        }

        @Override
        protected void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
        }
    }

    /**
     * A widget with a text and part widgets that is neither a text widget nor a container.
     */
    private static final class PartedWidget extends Widget {
        private final @NotNull String text;
        private final @NotNull List<@NotNull Widget> parts;

        private PartedWidget(@NotNull String text, @NotNull List<@NotNull Widget> parts) {
            this.text  = text;
            this.parts = parts;
        }

        @Override
        protected void drawWidget(@NotNull Canvas canvas, @NotNull Theme theme, float x, float y) {
        }
    }

    /**
     * Creates a {@link PartedWidget} and applies its text and parts itself.
     */
    private static final class PartedWidgetFactory implements WidgetFactory {
        @Override
        public @NotNull Widget createWidget(@NotNull ControlDefinition definition, @NotNull DialogBuilder builder) throws IOException {
            List<Widget> parts = new ArrayList<>();

            for (ControlDefinition child : definition.getChildren()) {
                parts.add(builder.buildWidget(child));
            }

            return new PartedWidget(Objects.requireNonNullElse(definition.findText(), ""), parts);
        }

        @Override
        public boolean appliesText() {
            return true;
        }

        @Override
        public boolean buildsChildren() {
            return true;
        }
    }

    /**
     * Creates a shown and disabled label and sets its state itself.
     */
    private static final class FlaggedWidgetFactory implements WidgetFactory {
        @Override
        public @NotNull Widget createWidget(@NotNull ControlDefinition definition, @NotNull DialogBuilder builder) {
            Label label = new Label("");

            label.setVisible(true);
            label.setEnabled(false);

            return label;
        }

        @Override
        public boolean appliesState() {
            return true;
        }
    }

    private static @NotNull Widget createAnimation(@NotNull ControlDefinition definition, @NotNull DialogBuilder builder) {
        return new AnimationWidget(definition.get(SEQUENCE, ""));
    }

    private static @NotNull DialogDefinition read(@NotNull String text, @NotNull ControlKindRegistry kinds) throws IOException {
        return DialogFormatRegistry.createStandard().read(new RawFile("dialogs/test.json", text.getBytes(StandardCharsets.UTF_8)), "test", kinds);
    }

    @Test
    void build_should_set_widgets_up_through_their_code_api() throws IOException {
        Theme theme = new Theme.Builder().set(Widget.ROW_HEIGHT, ROW_HEIGHT).build();
        UiLayer layer = new DialogBuilder().build(read(MENU, ControlKindRegistry.createStandard()), theme, true);
        Button start = layer.getController().get("start", Button.class);
        CheckBox option = layer.getController().get(3, CheckBox.class);
        TextInput input = layer.getController().get(4, TextInput.class);

        Assertions.assertEquals(320, layer.getWidth());
        Assertions.assertTrue(layer.isModal());
        Assertions.assertInstanceOf(Container.class, layer.findWidget(1));
        Assertions.assertSame(layer.findWidget(1), start.findParent());
        Assertions.assertEquals(2, start.getId());
        Assertions.assertEquals("Start", start.getText());
        Assertions.assertEquals(TextAlignment.RIGHT, start.getTextAlignment());
        Assertions.assertEquals(100, start.getWidth());
        Assertions.assertEquals(Key.S, start.findHotkey());
        Assertions.assertTrue(start.isDefault());
        Assertions.assertTrue(start.isCancel());
        Assertions.assertTrue(start.isSelected());
        Assertions.assertTrue(option.isOption());
        Assertions.assertEquals("speed", option.findGroup());
        Assertions.assertFalse(option.isVisible());
        Assertions.assertEquals("ab", input.getText());
        Assertions.assertFalse(input.isEnabled());
        Assertions.assertTrue(input.handleCharacter('c'));
        Assertions.assertTrue(input.handleCharacter('d'));
        Assertions.assertEquals("abc", input.getText(), "the maximum length holds");
        Assertions.assertEquals(ROW_HEIGHT, layer.getController().get(5, ListBox.class).getRowHeight());
    }

    @Test
    void handlers_bind_to_built_widgets_by_id_and_name() throws IOException {
        UiLayer layer = new DialogBuilder().build(read(MENU, ControlKindRegistry.createStandard()), Theme.EMPTY, false);
        List<String> calls = new ArrayList<>();

        layer.getController().bind("start").onActivated(widget -> calls.add("name"));
        layer.getController().bind(2, Button.class).onActivated(button -> calls.add("id " + button.getText()));

        layer.handleCharacter('s');

        Assertions.assertEquals(List.of("name", "id Start"), calls);
    }

    @Test
    void a_game_kind_reads_its_own_properties_without_engine_changes() throws IOException {
        ControlKindRegistry kinds = ControlKindRegistry.createStandard();

        Assertions.assertThrows(IOException.class, () -> read(INTRO, kinds), "the engine does not know the kind");

        kinds.register(ANIMATION);

        UiLayer layer = new DialogBuilder().build(read(INTRO, kinds), Theme.EMPTY, false);
        AnimationWidget intro = layer.getController().get("intro", AnimationWidget.class);

        Assertions.assertEquals("portal", intro.sequence);
        Assertions.assertEquals(Key.P, intro.findHotkey(), "a game's text widget takes the common properties");
        Assertions.assertThrows(IllegalArgumentException.class, () -> kinds.register(ANIMATION));
        Assertions.assertThrows(IOException.class, () -> read(INTRO.replace("sequence", "selected"), kinds), "the kind declares no selected");
    }

    @Test
    void a_game_factory_takes_the_text_and_the_children_of_a_control_that_is_no_text_widget_nor_container() throws IOException {
        ControlKind parted = new ControlKind("parted", List.of());
        ControlDefinition part = new ControlDefinition.Builder(ControlKinds.LABEL).setName("hot-box").setText("box").build();
        ControlDefinition definition = new ControlDefinition.Builder(parted).setName("native").setText("Play").set(ControlProperties.HOTKEY, Key.P)
                                                                            .addChild(part).build();
        WidgetFactoryRegistry factories = new WidgetFactoryRegistry();
        WidgetFactoryRegistry plainFactories = new WidgetFactoryRegistry();

        factories.bind(parted, new PartedWidgetFactory());
        plainFactories.bind(parted, (control, builder) -> new PartedWidget("", List.of()));

        PartedWidget built = (PartedWidget) new DialogBuilder(null, factories, null).buildWidget(definition);

        Assertions.assertEquals("native", built.findName());
        Assertions.assertEquals("Play", built.text);
        Assertions.assertEquals(List.of("hot-box"), built.parts.stream().map(Widget::findName).toList());
        Assertions.assertEquals("box", ((Label) built.parts.getFirst()).getText());
        Assertions.assertNull(built.parts.getFirst().findParent(), "the builder adds no child of its own");

        Assertions.assertThrows(IllegalArgumentException.class, () -> new DialogBuilder(null, plainFactories, null).buildWidget(definition),
                                "a factory that leaves the text to the builder needs a text widget");
    }

    @Test
    void a_game_factory_keeps_the_shown_and_enabled_state_of_its_widget() throws IOException {
        ControlKind flagged = new ControlKind("flagged", List.of());
        ControlDefinition hidden = new ControlDefinition.Builder(flagged).set(ControlProperties.HIDDEN, true).build();
        ControlDefinition shown = new ControlDefinition.Builder(ControlKinds.LABEL).set(ControlProperties.DISABLED, true).build();
        WidgetFactoryRegistry factories = new WidgetFactoryRegistry();

        factories.bind(flagged, new FlaggedWidgetFactory());

        DialogBuilder builder = new DialogBuilder(null, factories, null);
        Widget flaggedWidget = builder.buildWidget(hidden);
        Widget plainWidget = builder.buildWidget(shown);

        Assertions.assertTrue(flaggedWidget.isVisible(), "the factory's own flag stays over the hidden property");
        Assertions.assertFalse(flaggedWidget.isEnabled());
        Assertions.assertTrue(plainWidget.isVisible());
        Assertions.assertFalse(plainWidget.isEnabled(), "the builder applies the properties for a factory that leaves the state to it");
    }

    @Test
    void definitions_hold_only_declared_properties_and_build_children_into_containers() {
        ControlDefinition.Builder label = new ControlDefinition.Builder(ControlKinds.LABEL);
        ControlDefinition child = new ControlDefinition.Builder(ControlKinds.LABEL).build();
        ControlDefinition parentLabel = new ControlDefinition.Builder(ControlKinds.LABEL).setId(7).addChild(child).build();
        ControlDefinition picture = new ControlDefinition.Builder(ControlKinds.PANEL).set(ControlProperties.IMAGE, ResourceKey.of("frame")).build();
        ControlDefinition panelHotkey = new ControlDefinition.Builder(ControlKinds.PANEL).set(ControlProperties.HOTKEY, Key.P).build();
        DialogBuilder builder = new DialogBuilder();

        Assertions.assertThrows(IllegalArgumentException.class, () -> label.set(ControlProperties.SELECTED, true));
        Assertions.assertThrows(IllegalArgumentException.class, () -> label.setBounds(0, 0, -1, 0).build());
        Assertions.assertThrows(IllegalArgumentException.class, () -> new ControlKind("twice", List.of(ControlProperties.HOTKEY)));
        Assertions.assertThrows(IllegalArgumentException.class, () -> builder.buildWidget(parentLabel), "a label holds no children");
        Assertions.assertThrows(IOException.class, () -> builder.buildWidget(picture), "the builder has no pictures");
        Assertions.assertThrows(IllegalArgumentException.class, () -> builder.buildWidget(panelHotkey), "a panel shows no text and takes no hotkey");
        Assertions.assertInstanceOf(Label.class, Assertions.assertDoesNotThrow(() -> builder.buildWidget(child)));
    }
}
