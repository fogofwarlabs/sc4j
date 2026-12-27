package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.engine.app.AppText;
import org.fogofwarlabs.sc4j.engine.app.AppTexts;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.ui.Button;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Tests the engine default main menu: its music each time it shows, the click and hover sounds of its buttons and of the scenes and popups it
 * opens, buttons that act once after the menu showed again, and its texts in the run's current locale.
 */
final class StandardMenuSceneTest {
    @Test
    void main_menu_plays_music_and_button_sounds_and_acts_once_when_shown_again(@TempDir @NotNull Path storage) throws IOException, ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            StandardMenuScene menu = scenario.addMenu();
            GameSceneScenario.RecordingLook look = scenario.getLook();
            UiLayer layer = menu.getLayer();

            scenario.getClient().start(started -> menu);
            scenario.runFrame(0);

            Assertions.assertEquals(List.of(ClientMusic.MENU), look.getMusic());

            float[] options = GameSceneScenario.findWidget(layer, layer.getController().get(StandardMenuScene.OPTIONS_ID, Widget.class));

            scenario.getClient().handleInput(InputEvent.createPointerMoved(options[0], options[1]));

            Assertions.assertEquals(List.of(ClientSound.HOVER), look.getSounds(), "an enabled button under the pointer plays the hover sound");

            look.getSounds().clear();
            scenario.click(layer, StandardMenuScene.START_ID);
            scenario.runFrame(1);

            SkirmishSetupScene setup = Assertions.assertInstanceOf(SkirmishSetupScene.class, scenario.getScene());

            Assertions.assertEquals(1, Collections.frequency(look.getSounds(), ClientSound.CLICK));

            look.getSounds().clear();
            scenario.click(setup.getLayer(), SkirmishSetupScene.BACK_ID);
            scenario.runFrame(2);

            Assertions.assertSame(menu, scenario.getScene());
            Assertions.assertEquals(1, Collections.frequency(look.getSounds(), ClientSound.CLICK), "the setup's buttons play the click sound");
            Assertions.assertEquals(List.of(ClientMusic.MENU, ClientMusic.MENU), look.getMusic(), "the menu plays its music each time it shows");

            look.getSounds().clear();
            scenario.click(layer, StandardMenuScene.OPTIONS_ID);
            scenario.runFrame(3);

            List<UiLayer> popups = scenario.getClient().getLayers().getLayers();

            Assertions.assertEquals(1, popups.size(), "the menu shown again opens one options popup");
            Assertions.assertEquals(1, Collections.frequency(look.getSounds(), ClientSound.CLICK));
            Assertions.assertEquals(1, Collections.frequency(look.getSounds(), ClientSound.OPEN));

            look.getSounds().clear();
            scenario.click(popups.getFirst(), StandardOptionsPopup.CANCEL_ID);

            Assertions.assertEquals(1, Collections.frequency(look.getSounds(), ClientSound.CLICK), "the popup's buttons play the click sound");
        }
    }

    @Test
    void main_menu_shows_its_texts_in_the_new_locale_when_the_run_locale_changes(@TempDir @NotNull Path storage) throws IOException, ModException {
        try (GameSceneScenario scenario = new GameSceneScenario(storage)) {
            StandardMenuScene menu = scenario.addMenu();
            ModContext context = scenario.getClient().getRun().getContext();

            scenario.getClient().start(started -> menu);
            scenario.runFrame(0);

            Assertions.assertEquals(new AppTexts(Locale.ENGLISH).get(AppText.MENU_START), readStart(menu));

            context.setLocale(Locale.KOREAN);
            scenario.runFrame(1);

            Assertions.assertEquals(new AppTexts(Locale.KOREAN).get(AppText.MENU_START), readStart(menu));
            Assertions.assertEquals(Locale.KOREAN, scenario.getStandard().getTexts().getLocale(), "the scenes' texts follow the run's locale");

            scenario.click(menu.getLayer(), StandardMenuScene.START_ID);
            scenario.runFrame(2);

            Assertions.assertInstanceOf(SkirmishSetupScene.class, scenario.getScene(), "the menu built again keeps its buttons' actions");
        }
    }

    private static @NotNull String readStart(@NotNull StandardMenuScene menu) {
        return menu.getLayer().getController().get(StandardMenuScene.START_ID, Button.class).getText();
    }
}
