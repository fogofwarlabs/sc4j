package org.fogofwarlabs.sc4j.launcher.ui;

import javafx.event.Event;
import javafx.event.EventType;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.VBox;
import javafx.scene.text.Text;
import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.launcher.app.PromptRequester;
import org.fogofwarlabs.sc4j.launcher.app.RunPrompt;
import org.fogofwarlabs.sc4j.launcher.i18n.LauncherTexts;
import org.fogofwarlabs.sc4j.launcher.i18n.UiLanguage;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests the window that asks for permissions ({@link PermissionDialog}, {@link QuestionDialog}) in a scene that is never shown: who asks and
 * for what, the answers of its buttons, and the time in which buttons and keys do nothing.
 */
final class PermissionDialogTest {
    private static final double SCENE_WIDTH = 800;
    private static final double SCENE_HEIGHT = 600;
    private static final @NotNull LauncherTexts TEXTS = LauncherTexts.of(UiLanguage.ENGLISH);

    /**
     * Holds a dialog in a scene with the answers it gave.
     */
    private static final class OpenDialog {
        private final @NotNull List<@NotNull String> answers;
        private final @NotNull PermissionDialog dialog;
        private final @NotNull VBox root;

        private OpenDialog(@NotNull String modName, @NotNull List<@NotNull Permission> permissions) {
            PromptRequester requester = new PromptRequester("example", modName, "owner/example");

            this.answers = new ArrayList<>();
            this.dialog  = new PermissionDialog(TEXTS, new RunPrompt.Permissions(requester, permissions),
                                                (allowed, always) -> this.answers.add(allowed + " " + always));
            this.root    = this.dialog.getDialog().getRoot();

            ThemeUtils.apply(new Scene(this.root, SCENE_WIDTH, SCENE_HEIGHT), UiLanguage.ENGLISH);
            this.root.applyCss();
            this.root.layout();
        }

        private void press(@NotNull KeyCode key) {
            this.fire(KeyEvent.KEY_PRESSED, key);
        }

        private void release(@NotNull KeyCode key) {
            this.fire(KeyEvent.KEY_RELEASED, key);
        }

        private void fire(@NotNull EventType<KeyEvent> type, @NotNull KeyCode key) {
            Event.fireEvent(this.findButton("prompt.deny"), new KeyEvent(type, "", "", key, false, false, false, false));
        }

        private @NotNull Button findButton(@NotNull String key) {
            return LauncherFxScenario.findButton(this.root, TEXTS.get(key));
        }

        private @NotNull List<@NotNull CheckBox> findChoices() {
            return this.root.lookupAll(".check-box").stream().map(CheckBox.class::cast).toList();
        }

        private boolean shows(@NotNull String text) {
            return this.root.lookupAll(".label").stream().anyMatch(node -> node instanceof Label label && label.getText().equals(text)) ||
                   this.root.lookupAll(".text-mono").stream().anyMatch(node -> isText(node, text));
        }
    }

    @BeforeAll
    static void startToolkit() {
        LauncherFxScenario.startToolkit();
    }

    private static boolean isText(@NotNull Node node, @NotNull String text) {
        return node instanceof Text shown && shown.getText().equals(text);
    }

    private static @NotNull OpenDialog open(@NotNull String modName, @NotNull Permission @NotNull ... permissions) throws Exception {
        return LauncherFxScenario.run(() -> new OpenDialog(modName, List.of(permissions)));
    }

    private static void start(@NotNull OpenDialog open) throws Exception {
        LauncherFxScenario.run(() -> {
            open.dialog.getDialog().start();

            return null;
        });
        LauncherFxScenario.await(open.dialog.getDialog()::isReady, "the buttons work");
    }

    @Test
    void dialog_should_show_who_asks_and_the_whole_path(@TempDir @NotNull Path directory) throws Exception {
        String folder = directory.resolve("a very long folder name").resolve("game").toString();
        OpenDialog open = open("Exam\u202Eple", Permission.ofReadFolder(folder));

        LauncherFxScenario.run(() -> {
            Assertions.assertTrue(open.shows("Exam\\u202Eple"));
            Assertions.assertTrue(open.shows("example | owner/example"));
            Assertions.assertTrue(open.shows(TEXTS.get("permission.read_folder")));
            Assertions.assertTrue(open.shows(folder));
            Assertions.assertTrue(open.shows(TEXTS.get("prompt.shared")));
            Assertions.assertEquals(1, open.findChoices().size(), "only the box for always");

            return null;
        });
    }

    @Test
    void dialog_should_not_speak_of_reading_when_only_the_network_is_asked_for() throws Exception {
        OpenDialog open = open("Example", Permission.ofNetwork());

        LauncherFxScenario.run(() -> {
            Assertions.assertTrue(open.shows(TEXTS.get("permission.network")));
            Assertions.assertTrue(open.shows(TEXTS.get("permission.network.detail")));
            Assertions.assertFalse(open.shows(TEXTS.get("prompt.shared")));

            return null;
        });
    }

    @Test
    void buttons_and_keys_should_do_nothing_until_the_delay_is_over_and_a_held_key_is_released() throws Exception {
        OpenDialog open = open("Example", Permission.ofNetwork());

        LauncherFxScenario.run(() -> {
            open.findButton("prompt.allow").fire();
            open.findButton("prompt.deny").fire();
            open.press(KeyCode.ESCAPE);
            open.press(KeyCode.SPACE);

            Assertions.assertFalse(open.dialog.getDialog().isReady());

            return null;
        });
        start(open);
        LauncherFxScenario.run(() -> {
            // The keys are still held: neither their repeats nor their release answers.
            open.press(KeyCode.ESCAPE);
            open.press(KeyCode.SPACE);
            open.release(KeyCode.SPACE);

            Assertions.assertEquals(List.of(), open.answers);

            open.release(KeyCode.ESCAPE);
            open.press(KeyCode.ESCAPE);

            Assertions.assertEquals(List.of("[] false"), open.answers);

            return null;
        });
    }

    @Test
    void enter_should_refuse() throws Exception {
        OpenDialog open = open("Example", Permission.ofNetwork());

        start(open);
        LauncherFxScenario.run(() -> {
            Assertions.assertSame(open.findButton("prompt.deny"), open.root.getScene().getFocusOwner());

            open.press(KeyCode.ENTER);
            open.release(KeyCode.ENTER);

            Assertions.assertEquals(List.of("[] false"), open.answers);

            return null;
        });
    }

    @Test
    void allow_should_answer_with_the_chosen_permissions(@TempDir @NotNull Path directory) throws Exception {
        Permission game = Permission.ofReadFolder(directory.toString());
        OpenDialog open = open("Example", game, Permission.ofNetwork());

        start(open);
        LauncherFxScenario.run(() -> {
            List<CheckBox> choices = open.findChoices();

            Assertions.assertEquals(3, choices.size(), "one for each permission and one for always");

            open.findButton("prompt.allow").fire();
            choices.get(1).fire();
            choices.get(2).fire();
            open.findButton("prompt.allow").fire();
            open.findButton("prompt.deny").fire();

            Assertions.assertEquals(List.of("[" + game + ", " + Permission.ofNetwork() + "] false", "[" + game + "] true", "[] false"),
                                    open.answers);

            return null;
        });
    }
}
