package org.fogofwarlabs.sc4j.demo.client;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.app.form.ChoiceFieldView;
import org.fogofwarlabs.sc4j.engine.app.form.SettingsFormBinding;
import org.fogofwarlabs.sc4j.engine.client.ui.ComboBox;
import org.fogofwarlabs.sc4j.engine.client.ui.LayerController;
import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.manifest.settings.SettingKey;
import org.fogofwarlabs.sc4j.manifest.settings.form.SettingsForm;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Shows the demo's options ({@link DemoOptions}) in the {@value #DIALOG} popup from the main menu or the game menu: the sound volume, the music
 * volume, the game speed a local game starts at, the scroll speed and the interface size, each a list of its choices. The lists are the views
 * ({@link ChoiceFieldView}) of settings forms over the run's engine settings and the demo's options ({@link SettingsForm},
 * {@link SettingsFormBinding}). OK applies the forms (the client applies the engine settings among them at once), tells the owner (for example
 * a running game's camera) and saves them in the demo's settings and options files; Cancel leaves them as they were.
 */
public final class OptionsPopup {
    /**
     * The pack id of the options dialog.
     */
    public static final @NotNull String DIALOG = "options";
    /**
     * The id of the sound volume list.
     */
    public static final int SOUND_ID = 10;
    /**
     * The id of the game speed list.
     */
    public static final int GAME_SPEED_ID = 11;
    /**
     * The id of the scroll speed list.
     */
    public static final int SCROLL_SPEED_ID = 12;
    /**
     * The id of the interface size list.
     */
    public static final int INTERFACE_SIZE_ID = 13;
    /**
     * The id of the music volume list.
     */
    public static final int MUSIC_ID = 14;
    /**
     * The shown names of the scroll speeds, in the order of {@link DemoOptions#SCROLL_SPEEDS}.
     */
    public static final @NotNull List<@NotNull String> SCROLL_SPEED_NAMES = List.of("Slow", "Normal", "Fast", "Fastest");

    private static final @NotNull Logger LOGGER = Logger.of(OptionsPopup.class);
    private static final @NotNull String OFF = "Off";
    private static final @NotNull String PERCENT_SIGN = "%";
    private static final @NotNull String SPEED_PREFIX = "x";

    private static final @NotNull List<@NotNull SettingKey<?>> SHOWN_SETTINGS = List.of(
            EngineSettings.SOUND_VOLUME, EngineSettings.MUSIC_VOLUME, EngineSettings.UI_SCALE
    );

    /**
     * Opens the options over the client's current scene.
     *
     * @param demo      the demo's shared services
     * @param onApplied called after OK applied the chosen options, for example to set a running game's scroll speed
     * @return the open popup
     * @throws IOException if the dialog cannot be read
     */
    public static @NotNull DemoPopup open(@NotNull DemoClient demo, @NotNull Runnable onApplied) throws IOException {
        DemoOptions options = demo.getOptions();
        DemoPopup popup = DemoPopup.open(demo, DIALOG);
        OptionsPopup owner = new OptionsPopup(options, onApplied);
        SettingsFormBinding settings = owner.settings;
        SettingsFormBinding gameOptions = owner.gameOptions;
        LayerController controller = popup.getController();

        settings.attachChoice(controller, controller.get(SOUND_ID, ComboBox.class), EngineSettings.SOUND_VOLUME, DemoOptions.SOUND_VOLUMES,
                              describe(DemoOptions.SOUND_VOLUMES, OFF, "", PERCENT_SIGN));
        settings.attachChoice(controller, controller.get(MUSIC_ID, ComboBox.class), EngineSettings.MUSIC_VOLUME, DemoOptions.MUSIC_VOLUMES,
                              describe(DemoOptions.MUSIC_VOLUMES, OFF, "", PERCENT_SIGN));
        gameOptions.attachChoice(controller, controller.get(GAME_SPEED_ID, ComboBox.class), DemoOptions.GAME_SPEED, DemoGameScene.SPEEDS,
                                 describe(DemoGameScene.SPEEDS, null, SPEED_PREFIX, ""));
        gameOptions.attachChoice(controller, controller.get(SCROLL_SPEED_ID, ComboBox.class), DemoOptions.SCROLL_SPEED, DemoOptions.SCROLL_SPEEDS,
                                 SCROLL_SPEED_NAMES);
        settings.attachChoice(controller, controller.get(INTERFACE_SIZE_ID, ComboBox.class), EngineSettings.UI_SCALE, DemoOptions.INTERFACE_SIZES,
                              describe(DemoOptions.INTERFACE_SIZES, null, "", PERCENT_SIGN));

        controller.bind(DemoPopup.OK_ID).onActivated(button -> owner.accept(popup));
        controller.bind(DemoPopup.CANCEL_ID).onActivated(button -> popup.close());

        return popup;
    }

    private static @NotNull List<@NotNull String> describe(@NotNull List<@NotNull Integer> values, @Nullable String zeroName,
                                                           @NotNull String prefix, @NotNull String suffix) {
        List<String> names = new ArrayList<>(values.size());

        for (int value : values) {
            names.add(value == 0 && zeroName != null ? zeroName : prefix + value + suffix);
        }

        return names;
    }


    private final @NotNull DemoOptions options;
    private final @NotNull Runnable onApplied;

    private final @NotNull SettingsFormBinding settings;
    private final @NotNull SettingsFormBinding gameOptions;

    private OptionsPopup(@NotNull DemoOptions options, @NotNull Runnable onApplied) {
        this.options   = options;
        this.onApplied = onApplied;

        this.settings    = new SettingsFormBinding(SettingsForm.create(options.getSettings(), SHOWN_SETTINGS));
        this.gameOptions = new SettingsFormBinding(SettingsForm.create(options.getGameOptions()));
    }

    /**
     * Applies and stores the chosen options, tells the owner and closes the popup: the handler of OK.
     */
    private void accept(@NotNull DemoPopup popup) {
        this.apply();
        this.onApplied.run();
        popup.close();
    }

    /**
     * Reads the chosen options from the lists, applies the forms to the run's values and saves them.
     */
    private void apply() {
        this.settings.apply(this.options.getSettings());
        this.gameOptions.apply(this.options.getGameOptions());

        try {
            this.options.save();
        } catch (IOException exception) {
            LOGGER.warning("OPTIONS NOT STORED: {0}", exception.getMessage());
        }
    }
}
