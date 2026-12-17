package org.fogofwarlabs.sc4j.launcher.ui;

import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import org.fogofwarlabs.sc4j.launcher.i18n.UiLanguage;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

/**
 * Tests that panel headers keep one height whatever their controls and their state, with the controls centered in them.
 */
final class PanelHeaderTest {
    private static final double SCENE_WIDTH = 600;
    private static final double SCENE_HEIGHT = 800;
    private static final double BODY_CONTENT_HEIGHT = 80;
    private static final double SQUEEZED_HEIGHT = 120;
    private static final double TOLERANCE = 0.5;

    private static final @NotNull String HEADER_SELECTOR = ".panel-header";

    @BeforeAll
    static void startToolkit() {
        LauncherFxScenario.startToolkit();
    }

    private static @NotNull VBox createBody() {
        Region content = new Region();

        content.setPrefHeight(BODY_CONTENT_HEIGHT);

        return PanelUtils.createPanelBody(content);
    }

    private static @NotNull List<@NotNull Double> layOut(@NotNull VBox root) {
        root.applyCss();
        root.layout();

        return root.lookupAll(HEADER_SELECTOR).stream().map(header -> header.getLayoutBounds().getHeight()).toList();
    }

    private static void assertCentered(@NotNull Node header, @NotNull Node control) {
        Bounds bounds = header.sceneToLocal(control.localToScene(control.getLayoutBounds()));
        Region region = (Region) header;
        double contentTop = region.snappedTopInset();
        double contentBottom = region.getHeight() - region.snappedBottomInset();

        Assertions.assertEquals((contentTop + contentBottom) / 2, bounds.getCenterY(), TOLERANCE, "the control is centered in the header");
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "ko", "zh"})
    void every_header_should_keep_one_height_whatever_its_controls(@NotNull String languageCode) throws Exception {
        UiLanguage language = LauncherFxScenario.requireLanguage(languageCode);

        LauncherFxScenario.run(() -> {
            Label count = LabelUtils.createLabel("3 nodes", "text-caption");
            Button button = ButtonUtils.createSmallButton("Nodes", ButtonRole.SECONDARY);
            VBox titleOnly = PanelUtils.createPanel("TITLE", createBody());
            VBox withLabel = PanelUtils.createPanel("LABEL", createBody(), count);
            VBox withButton = PanelUtils.createPanel("BUTTON", createBody(), button);
            VBox root = new VBox(titleOnly, withLabel, withButton);

            ThemeUtils.apply(new Scene(root, SCENE_WIDTH, SCENE_HEIGHT), language);

            List<Double> heights = layOut(root);
            double height = heights.getFirst();

            Assertions.assertTrue(height > 0);
            Assertions.assertEquals(List.of(height, height, height), heights, "title only, label and button headers have one height");
            assertCentered(withLabel.lookup(HEADER_SELECTOR), count);
            assertCentered(withButton.lookup(HEADER_SELECTOR), button);

            // The button's states and texts do not change the header's height.
            for (int toggle = 0; toggle < 4; toggle++) {
                button.setText(toggle % 2 == 0 ? "Hide nodes" : "Nodes");
                button.arm();
                button.requestFocus();

                Assertions.assertEquals(List.of(height, height, height), layOut(root), "the header keeps its height on toggle " + toggle);

                button.disarm();
            }

            button.setDisable(true);

            Assertions.assertEquals(List.of(height, height, height), layOut(root), "a disabled button keeps the height");

            button.setVisible(false);
            button.setManaged(false);

            Assertions.assertEquals(List.of(height, height, height), layOut(root), "a hidden button keeps the height");

            // Panels squeezed below their bodies' height keep their headers.
            root.resize(SCENE_WIDTH, SQUEEZED_HEIGHT);

            Assertions.assertEquals(List.of(height, height, height), layOut(root), "squeezed panels keep the header height");

            return null;
        });
    }
}
