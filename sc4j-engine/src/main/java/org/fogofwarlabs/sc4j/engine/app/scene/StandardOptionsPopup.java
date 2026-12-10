package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.app.AppText;
import org.fogofwarlabs.sc4j.engine.app.AppTexts;
import org.fogofwarlabs.sc4j.engine.app.form.ChoiceFieldView;
import org.fogofwarlabs.sc4j.engine.app.form.SettingsFormBinding;
import org.fogofwarlabs.sc4j.engine.client.ui.ComboBox;
import org.fogofwarlabs.sc4j.engine.client.ui.LayerController;
import org.fogofwarlabs.sc4j.engine.client.ui.UiLayer;
import org.fogofwarlabs.sc4j.engine.mod.ModRun;
import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.manifest.settings.SettingKey;
import org.fogofwarlabs.sc4j.manifest.settings.form.SettingsForm;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Shows the engine default options as a popup built in code: the sound volume, the music volume and the interface size of the run's engine
 * settings ({@link EngineSettings}), each a list of its choices, the view ({@link ChoiceFieldView}) of a settings form over the settings
 * ({@link SettingsForm}, {@link SettingsFormBinding}). OK applies the form (the client applies the values at once) and saves the run's settings;
 * Cancel leaves them as they were. A value the lists do not offer shows no selection and stays.
 */
public final class StandardOptionsPopup {
    /**
     * The volumes in percent the options offer.
     */
    public static final @NotNull List<@NotNull Integer> VOLUMES = List.of(0, 25, 50, 75, 100);
    /**
     * The interface sizes in percent of the operating system's scale the options offer.
     */
    public static final @NotNull List<@NotNull Integer> INTERFACE_SIZES = List.of(100, 125, 150, 175, 200);

    private static final @NotNull Logger LOGGER = Logger.of(StandardOptionsPopup.class);

    private static final int SOUND_LIST_ID = MenuLayerUtils.FIRST_LIST_ID;
    private static final int MUSIC_LIST_ID = SOUND_LIST_ID + 1;
    private static final int INTERFACE_SIZE_LIST_ID = MUSIC_LIST_ID + 1;

    private static final int OK_ID = MenuLayerUtils.FIRST_BUTTON_ID;
    private static final int CANCEL_ID = OK_ID + 1;

    private static final @NotNull List<@NotNull SettingKey<?>> SHOWN_SETTINGS = List.of(
            EngineSettings.SOUND_VOLUME, EngineSettings.MUSIC_VOLUME, EngineSettings.UI_SCALE
    );

    /**
     * Opens the options over the client's current scene.
     *
     * @param standard the shared services of the default scenes
     * @return the open popup's layer
     */
    public static @NotNull UiLayer open(@NotNull StandardClient standard) {
        AppTexts texts = standard.getTexts();
        ModRun run = standard.getClient().getRun();
        SettingsFormBinding binding = new SettingsFormBinding(SettingsForm.create(run.getContext().getSettings(), SHOWN_SETTINGS));
        List<String> volumes = describe(VOLUMES, texts);
        List<String> sizes = describe(INTERFACE_SIZES, texts);
        UiLayer popup = MenuLayerUtils.create("options", standard.getLook().getTheme(), true, texts.get(AppText.OPTIONS_TITLE),
                                              List.of(texts.get(AppText.OPTIONS_SOUND), texts.get(AppText.OPTIONS_MUSIC),
                                                      texts.get(AppText.OPTIONS_INTERFACE_SIZE)),
                                              List.of(texts.get(AppText.OK), texts.get(AppText.CANCEL)));
        LayerController controller = popup.getController();

        binding.attachChoice(controller, controller.get(SOUND_LIST_ID, ComboBox.class), EngineSettings.SOUND_VOLUME, VOLUMES, volumes);
        binding.attachChoice(controller, controller.get(MUSIC_LIST_ID, ComboBox.class), EngineSettings.MUSIC_VOLUME, VOLUMES, volumes);
        binding.attachChoice(controller, controller.get(INTERFACE_SIZE_LIST_ID, ComboBox.class), EngineSettings.UI_SCALE, INTERFACE_SIZES, sizes);

        controller.bind(OK_ID).onActivated(button -> {
            apply(binding, run);
            standard.closePopup(popup);
        });
        controller.bind(CANCEL_ID).onActivated(button -> standard.closePopup(popup));

        standard.openPopup(popup);

        return popup;
    }

    private static @NotNull List<@NotNull String> describe(@NotNull List<@NotNull Integer> percents, @NotNull AppTexts texts) {
        List<String> names = new ArrayList<>(percents.size());

        for (int percent : percents) {
            names.add(percent == 0 ? texts.get(AppText.OPTIONS_OFF) : texts.format(AppText.OPTIONS_PERCENT, percent));
        }

        return names;
    }

    private static void apply(@NotNull SettingsFormBinding binding, @NotNull ModRun run) {
        binding.apply(run.getContext().getSettings());

        try {
            run.saveSettings();
        } catch (IOException exception) {
            LOGGER.warning("OPTIONS NOT STORED: {0}", exception.getMessage());
        }
    }

    private StandardOptionsPopup() {
    }
}
