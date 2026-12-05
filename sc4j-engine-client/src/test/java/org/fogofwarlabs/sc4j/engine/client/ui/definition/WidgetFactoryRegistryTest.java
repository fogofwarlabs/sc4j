package org.fogofwarlabs.sc4j.engine.client.ui.definition;

import org.fogofwarlabs.sc4j.engine.client.ui.Button;
import org.fogofwarlabs.sc4j.engine.client.ui.Label;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.engine.resource.RawFile;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Checks that a control kind a data module declares without a widget factory reads from dialog files, builds its widget once the client binds
 * a factory, fails clearly without one, and that the factory reads the builder's context.
 */
final class WidgetFactoryRegistryTest {
    /**
     * The caption a data-declared banner control shows.
     */
    private static final @NotNull ControlProperty<String> CAPTION = ControlProperty.ofText("caption");
    /**
     * A data-declared banner control kind: name and properties only.
     */
    private static final @NotNull ControlKind BANNER = new ControlKind("banner", List.of(CAPTION));

    private static final @NotNull String DIALOG = "{\"width\": 64, \"height\": 32, \"controls\": [" +
                                                  "{\"name\": \"banner\", \"kind\": \"banner\", \"x\": 0, \"y\": 0, \"width\": 64, \"height\": 32," +
                                                  " \"properties\": {\"caption\": \"Ready\"}}]}";

    /**
     * The client object a factory reads through the builder's context.
     */
    private static final class GameClient {
        private final @NotNull String prefix;

        private GameClient(@NotNull String prefix) {
            this.prefix = prefix;
        }
    }

    private static @NotNull DialogDefinition read(@NotNull ControlKindRegistry kinds) throws IOException {
        return DialogFormatRegistry.createStandard().read(new RawFile("dialogs/test.json", DIALOG.getBytes(StandardCharsets.UTF_8)), "test", kinds);
    }

    @Test
    void a_data_declared_kind_builds_the_widget_of_the_factory_bound_later_with_the_builder_context() throws IOException {
        ControlKindRegistry kinds = new ControlKindRegistry();
        WidgetFactoryRegistry factories = new WidgetFactoryRegistry();

        kinds.register(BANNER);

        DialogDefinition definition = read(kinds);

        factories.bind(BANNER, (control, builder) -> new Label(builder.requireContext(GameClient.class).prefix + control.get(CAPTION, "")));

        UiLayer layer = new DialogBuilder(new GameClient("> "), factories, null).build(definition, Theme.EMPTY, false);

        Assertions.assertNull(BANNER.getFactory());
        Assertions.assertEquals("> Ready", layer.getController().get("banner", Label.class).getText());
    }

    @Test
    void build_widget_should_fail_when_no_factory_is_bound_to_the_kind() {
        ControlDefinition definition = ControlDefinition.builder(BANNER).build();
        DialogBuilder builder = new DialogBuilder();

        IllegalStateException failure = Assertions.assertThrows(IllegalStateException.class, () -> builder.buildWidget(definition));

        Assertions.assertTrue(failure.getMessage().contains("banner"), failure.getMessage());
        Assertions.assertNull(builder.getFactories().find(BANNER));
    }

    @Test
    void bind_should_replace_the_declared_factory_and_reject_a_second_binding() throws IOException {
        WidgetFactoryRegistry factories = new WidgetFactoryRegistry();
        DialogBuilder builder = new DialogBuilder(null, factories, null);
        ControlDefinition definition = ControlDefinition.builder(ControlKinds.LABEL).build();

        Assertions.assertInstanceOf(Label.class, builder.buildWidget(definition));

        factories.bind(ControlKinds.LABEL, (control, current) -> new Button(""));

        Assertions.assertInstanceOf(Button.class, builder.buildWidget(definition));
        Assertions.assertThrows(IllegalArgumentException.class, () -> factories.bind(ControlKinds.LABEL, (control, current) -> new Label("")));
    }

    @Test
    void require_context_should_fail_when_the_builder_has_no_context_of_the_type() {
        DialogBuilder builder = new DialogBuilder(new GameClient(""), new WidgetFactoryRegistry(), null);

        Assertions.assertNotNull(builder.findContext(GameClient.class));
        Assertions.assertNull(builder.findContext(String.class));
        Assertions.assertThrows(IllegalStateException.class, () -> builder.requireContext(String.class));
        Assertions.assertThrows(IllegalStateException.class, () -> new DialogBuilder().requireContext(GameClient.class));
    }
}
