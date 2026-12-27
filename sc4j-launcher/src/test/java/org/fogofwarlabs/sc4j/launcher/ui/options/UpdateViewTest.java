package org.fogofwarlabs.sc4j.launcher.ui.options;

import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.work.DirectWorkService;
import org.fogofwarlabs.sc4j.base.work.WorkService;
import org.fogofwarlabs.sc4j.beaconlink.protocol.file.ConfiguredNode;
import org.fogofwarlabs.sc4j.install.InstallLayout;
import org.fogofwarlabs.sc4j.launcher.i18n.LauncherTexts;
import org.fogofwarlabs.sc4j.launcher.i18n.UiLanguage;
import org.fogofwarlabs.sc4j.launcher.node.LauncherNodeRunner;
import org.fogofwarlabs.sc4j.launcher.nodelist.NodePingResult;
import org.fogofwarlabs.sc4j.launcher.translation.LauncherTranslation;
import org.fogofwarlabs.sc4j.launcher.ui.LauncherFxScenario;
import org.fogofwarlabs.sc4j.launcher.ui.LauncherShell;
import org.fogofwarlabs.sc4j.launcher.ui.ThemeUtils;
import org.fogofwarlabs.sc4j.launcher.ui.Tone;
import org.fogofwarlabs.sc4j.translate.service.TranslationPresetUtils;
import org.fogofwarlabs.sc4j.translate.service.model.TranslationDevice;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Tests the update part of the Settings screen offscreen: Check now, the Version field with its result and Update, and the update source
 * field.
 */
final class UpdateViewTest {
    private static final @NotNull String VERSION = "1.1.0";
    private static final @NotNull String NEWER_VERSION = "1.2.0";
    private static final @NotNull String SOURCE = "owner/sc4j";
    private static final @NotNull String PROBLEM = "timeout";

    private static final double SCENE_WIDTH = 1280;
    private static final double SCENE_HEIGHT = 800;
    private static final double CENTER_TOLERANCE = 1;

    /**
     * Ignores every change of the Settings screen.
     */
    private static final class NoActions implements OptionsScreen.Actions {
        /**
         * Called when the user chooses another UI language.
         *
         * @param language the chosen language, or {@code null} to follow the operating system
         */
        @Override
        public void onLanguageChanged(@Nullable UiLanguage language) {
        }

        /**
         * Called when the user mutes the chat notification sound or turns it on again.
         *
         * @param muted whether the chat notification sound is muted
         */
        @Override
        public void onChatSoundMutedChanged(boolean muted) {
        }

        /**
         * Called when the user turns the high-performance GPU of games on or off.
         *
         * @param highPerformanceGpu whether games run on the high-performance GPU
         */
        @Override
        public void onHighPerformanceGpuChanged(boolean highPerformanceGpu) {
        }

        /**
         * Called when the user changes the node list; the launcher saves it.
         *
         * @param nodes the new node list
         * @return the reason the list could not be saved, or {@code null} when it was saved
         */
        @Override
        public @Nullable String onNodesChanged(@NotNull List<@NotNull ConfiguredNode> nodes) {
            return null;
        }

        /**
         * Called when the user pings the listed nodes; the launcher pings them away from the user interface thread and delivers the results
         * on it.
         *
         * @param nodes   the nodes to ping
         * @param results receives one result per node, in the order of the nodes, on the user interface thread
         */
        @Override
        public void onPingNodes(@NotNull List<@NotNull ConfiguredNode> nodes, @NotNull Consumer<@NotNull List<@NotNull NodePingResult>> results) {
        }

        /**
         * Called when the user chooses the model the chat is translated with, and when the chosen model is deleted.
         *
         * @param presetId the id of the chosen preset, or {@code null} for Off
         */
        @Override
        public void onTranslationPresetChanged(@Nullable String presetId) {
        }

        /**
         * Called when the user chooses the device the translation model runs on.
         *
         * @param device the chosen device
         */
        @Override
        public void onTranslationDeviceChanged(@NotNull TranslationDevice device) {
        }

        /**
         * Called when the user opens a web address, such as the licence of a translation preset.
         *
         * @param address the {@code http} or {@code https} address
         */
        @Override
        public void onOpenWebsite(@NotNull String address) {
        }
    }

    private static @NotNull Bounds getSceneBounds(@NotNull Node node) {
        return node.localToScene(node.getLayoutBounds());
    }

    private static @NotNull Label findLabel(@NotNull Node root, @NotNull String text) {
        for (Node node : root.lookupAll(".label")) {
            if (node instanceof Label label && text.equals(label.getText())) {
                return label;
            }
        }

        throw Exceptions.newAssertionError("No label {0}", text);
    }

    @BeforeAll
    static void startToolkit() {
        LauncherFxScenario.startToolkit();
    }

    private static @NotNull UpdateView createView(@NotNull LauncherTexts texts, @NotNull List<@NotNull String> checked) {
        return new UpdateView(texts, VERSION, SOURCE, new UpdateView.Actions() {
            /**
             * Called when the user checks for a newer version.
             *
             * @param source the update source as typed
             */
            @Override
            public void onCheck(@NotNull String source) {
                checked.add(source);
            }

            /**
             * Called when the user updates to the newer version.
             */
            @Override
            public void onUpdate() {
            }
        });
    }

    private static void layOut(@NotNull GridPane root) {
        root.applyCss();
        root.layout();
    }

    private @NotNull WorkService service;

    @BeforeEach
    void createService() {
        this.service = new DirectWorkService();
    }

    @AfterEach
    void closeService() {
        this.service.close();
    }

    private @NotNull GridPane createRoot(@NotNull LauncherTexts texts, @NotNull UpdateView view, @NotNull Path directory) {
        InstallLayout install = InstallLayout.of(directory);
        LauncherShell shell = new LauncherShell(texts, install, 1, section -> {
        }, () -> {
        }, () -> {
        });
        LauncherTranslation translation = new LauncherTranslation(install.getTranslationFiles(), TranslationPresetUtils.getPresets(),
                                                                  this.service.getRoot());
        LauncherNodeRunner runner = new LauncherNodeRunner(install, this.service.getRoot());

        return new OptionsScreen(shell, texts, null, false, true, false, view, List.of(), null, runner, translation,
                                 this.service.getRoot().getBlocking(), new NoActions()).getRoot();
    }

    @Test
    void check_should_wait_for_its_result_and_update_should_show_only_when_available(@TempDir @NotNull Path directory) throws Exception {
        LauncherTexts texts = LauncherTexts.of(UiLanguage.ENGLISH);
        List<String> checked = new ArrayList<>();

        LauncherFxScenario.run(() -> {
            UpdateView view = createView(texts, checked);
            GridPane root = this.createRoot(texts, view, directory);
            Button check = view.getCheckButton();
            String failed = texts.format("update.failed", PROBLEM);
            Button update;

            ThemeUtils.apply(new Scene(root, SCENE_WIDTH, SCENE_HEIGHT), UiLanguage.ENGLISH);
            layOut(root);

            Assertions.assertEquals(texts.get("update.check"), check.getText());
            Assertions.assertTrue(check.getStyleClass().contains("small"), "Check now is a small header button");
            Assertions.assertTrue(check.getParent().getStyleClass().contains("panel-header"), "Check now is in the panel header");
            Assertions.assertEquals(texts.get("settings.launcher"), ((Label) check.getParent().lookup(".panel-title")).getText());

            check.fire();
            view.showChecking();

            Assertions.assertEquals(List.of(SOURCE), checked);
            Assertions.assertTrue(check.isDisabled());
            Assertions.assertTrue(LauncherFxScenario.isShown(findLabel(root, texts.format("update.status", texts.get("update.checking")))));

            view.showStatus(texts.format("update.available", NEWER_VERSION), Tone.ACCENT, true);
            update = LauncherFxScenario.findButton(view.getVersionField(), texts.get("update.start"));

            Assertions.assertFalse(check.isDisabled());
            Assertions.assertTrue(LauncherFxScenario.isShown(update));

            view.showStatus(texts.get("update.current"), Tone.SUCCESS, false);

            Assertions.assertFalse(LauncherFxScenario.isShown(update));
            Assertions.assertTrue(findLabel(root, texts.format("update.status", texts.get("update.current"))).getStyleClass()
                                                                                                             .contains("text-success"));

            view.showStatus(failed, Tone.DANGER, false);

            Assertions.assertFalse(LauncherFxScenario.isShown(update));
            Assertions.assertTrue(findLabel(root, texts.format("update.status", failed)).getStyleClass().contains("text-danger"));

            return null;
        });
    }

    @Test
    void version_field_should_show_the_result_after_the_version(@TempDir @NotNull Path directory) throws Exception {
        LauncherTexts texts = LauncherTexts.of(UiLanguage.ENGLISH);

        LauncherFxScenario.run(() -> {
            UpdateView view = createView(texts, new ArrayList<>());
            GridPane root = this.createRoot(texts, view, directory);
            String available = texts.format("update.status", texts.format("update.available", NEWER_VERSION));
            Bounds version;
            Bounds result;
            Bounds update;
            Bounds languageBox;
            Bounds source;
            double fieldHeight;

            ThemeUtils.apply(new Scene(root, SCENE_WIDTH, SCENE_HEIGHT), UiLanguage.ENGLISH);
            view.showStatus(texts.get("update.current"), Tone.SUCCESS, false);
            layOut(root);

            version     = getSceneBounds(findLabel(view.getVersionField(), VERSION));
            result      = getSceneBounds(findLabel(view.getVersionField(), texts.format("update.status", texts.get("update.current"))));
            fieldHeight = view.getVersionField().getHeight();

            Assertions.assertEquals(texts.get("update.version"), ((Label) view.getVersionField().getChildrenUnmodifiable().getFirst()).getText());
            Assertions.assertEquals(version.getCenterY(), result.getCenterY(), CENTER_TOLERANCE, "the result is in the version's line");
            Assertions.assertTrue(version.getMaxX() < result.getMinX(), "the result follows the version");

            view.showStatus(texts.format("update.available", NEWER_VERSION), Tone.ACCENT, true);
            layOut(root);
            result = getSceneBounds(findLabel(view.getVersionField(), available));
            update = getSceneBounds(LauncherFxScenario.findButton(view.getVersionField(), texts.get("update.start")));

            Assertions.assertEquals(result.getCenterY(), update.getCenterY(), CENTER_TOLERANCE, "Update is in the version's line");
            Assertions.assertTrue(result.getMaxX() < update.getMinX(), "Update follows the result");
            Assertions.assertEquals(fieldHeight, view.getVersionField().getHeight(), CENTER_TOLERANCE, "Update keeps the field's height");

            languageBox = getSceneBounds(root.lookup(".combo-box"));
            source      = getSceneBounds(view.getSourceField().lookup(".text-field"));

            Assertions.assertInstanceOf(TextField.class, view.getSourceField().lookup(".text-field"));
            Assertions.assertEquals(languageBox.getMinX(), source.getMinX(), CENTER_TOLERANCE, "the source field lines up with the language box");
            Assertions.assertTrue(languageBox.getMaxY() < source.getMinY(), "the source field is below the language box");
            Assertions.assertEquals(getSceneBounds(findLabel(root, texts.get("settings.language"))).getMinX(),
                                    getSceneBounds(findLabel(view.getSourceField(), texts.get("update.source"))).getMinX(), CENTER_TOLERANCE,
                                    "the source label lines up with the language label");

            return null;
        });
    }
}
