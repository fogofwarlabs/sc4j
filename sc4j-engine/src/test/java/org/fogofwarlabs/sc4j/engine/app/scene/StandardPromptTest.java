package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.engine.app.ClientLaunchScenario;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests that the prompts of the default scenes take the keyboard from the current scene, hand over the answer on Enter and close without one
 * on Escape.
 */
final class StandardPromptTest {
    /**
     * Checks a prompt over the game setup of an offscreen client.
     */
    @FunctionalInterface
    private interface PromptCheck {
        void run(@NotNull SceneClient client, @NotNull StandardClient standard) throws IOException;
    }

    @Test
    void open_input_should_hand_over_the_typed_text_on_enter(@TempDir @NotNull Path storage) throws IOException, ModException {
        check(storage, (client, standard) -> {
            List<String> answers = new ArrayList<>();
            UiLayer popup = StandardPrompt.openInput(standard, "Join", "Password", 8, answers::add);

            client.runFrame(1, ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);
            type(client, "secret");
            press(client, Key.ENTER);

            Assertions.assertEquals(List.of("secret"), answers);
            Assertions.assertFalse(client.getLayers().contains(popup));
        });
    }

    @Test
    void open_input_should_close_without_an_answer_on_escape(@TempDir @NotNull Path storage) throws IOException, ModException {
        check(storage, (client, standard) -> {
            List<String> answers = new ArrayList<>();
            UiLayer popup = StandardPrompt.openInput(standard, "Join", "Password", 8, answers::add);

            type(client, "secret");
            press(client, Key.ESCAPE);

            Assertions.assertEquals(List.of(), answers);
            Assertions.assertFalse(client.getLayers().contains(popup));
        });
    }

    @Test
    void open_question_should_confirm_on_enter_only(@TempDir @NotNull Path storage) throws IOException, ModException {
        check(storage, (client, standard) -> {
            List<String> confirmations = new ArrayList<>();
            UiLayer declined = StandardPrompt.openQuestion(standard, "Leave", "Leave the room?", () -> confirmations.add("first"));

            client.runFrame(1, ClientLaunchScenario.WIDTH, ClientLaunchScenario.HEIGHT);
            press(client, Key.ESCAPE);

            UiLayer confirmed = StandardPrompt.openQuestion(standard, "Leave", "Leave the room?", () -> confirmations.add("second"));

            press(client, Key.ENTER);

            Assertions.assertEquals(List.of("second"), confirmations);
            Assertions.assertFalse(client.getLayers().contains(declined));
            Assertions.assertFalse(client.getLayers().contains(confirmed));
        });
    }

    private static void check(@NotNull Path storage, @NotNull PromptCheck check) throws IOException, ModException {
        try (StandardClientScenario scenario = new StandardClientScenario(storage)) {
            SceneClient client = scenario.getClient();
            SkirmishSetupScene scene = new SkirmishSetupScene(scenario.getStandard());

            scenario.start(scene);
            check.run(client, scenario.getStandard());

            Assertions.assertSame(scene, client.getScenes().findScene());
            Assertions.assertNull(client.getScenes().findPendingScene());
            Assertions.assertFalse(client.isQuitRequested());
        }
    }

    private static void type(@NotNull SceneClient client, @NotNull String text) {
        text.codePoints().forEach(codePoint -> client.handleInput(InputEvent.createCharacterTyped(codePoint)));
    }

    private static void press(@NotNull SceneClient client, @NotNull Key key) {
        client.handleInput(InputEvent.createKey(InputEvent.Type.KEY_PRESSED, key, 0));
    }
}
