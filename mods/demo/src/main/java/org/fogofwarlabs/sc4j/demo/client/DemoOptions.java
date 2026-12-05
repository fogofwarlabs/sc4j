package org.fogofwarlabs.sc4j.demo.client;

import org.fogofwarlabs.sc4j.engine.client.camera.ContinuousScrollRate;
import org.fogofwarlabs.sc4j.engine.mod.ModRun;
import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.manifest.settings.IntegerSetting;
import org.fogofwarlabs.sc4j.manifest.settings.SettingKey;
import org.fogofwarlabs.sc4j.manifest.settings.SettingsSchema;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * Holds the options the demo's options screen changes: the sound volume, the music volume and the interface size, which are engine settings
 * of the run that the client applies itself ({@link EngineSettings}), and the demo's own in-game options ({@link #SCHEMA}): the game speed a
 * local game starts at and the camera's scroll speed. Every value is typed; {@link #save} keeps them in the demo's own settings and options
 * files, never shared with another mod. The game scenes read the game and scroll speed when a game starts.
 */
public final class DemoOptions {
    /**
     * The sound volumes in percent the options offer.
     */
    public static final @NotNull List<@NotNull Integer> SOUND_VOLUMES = List.of(0, 25, 50, 75, 100);
    /**
     * The music volumes in percent the options offer.
     */
    public static final @NotNull List<@NotNull Integer> MUSIC_VOLUMES = List.of(0, 25, 50, 75, 100);
    /**
     * The scroll speeds in percent of the engine's default the options offer.
     */
    public static final @NotNull List<@NotNull Integer> SCROLL_SPEEDS = List.of(50, 100, 150, 200);
    /**
     * The interface sizes in percent of the operating system's scale the options offer.
     */
    public static final @NotNull List<@NotNull Integer> INTERFACE_SIZES = List.of(100, 125, 150, 175, 200);

    private static final int DEFAULT_GAME_SPEED = 1;
    private static final int SLOWEST_GAME_SPEED = 1;
    private static final int FASTEST_GAME_SPEED = 8;

    private static final int DEFAULT_SCROLL_SPEED = 100;
    private static final int SLOWEST_SCROLL_SPEED = 50;
    private static final int FASTEST_SCROLL_SPEED = 200;
    private static final float PERCENT = 100;

    private static final @NotNull IntegerSetting GAME_SPEED_SETTING = new IntegerSetting("gameSpeed", texts("Game speed", "게임 속도"),
                                                                                         null, false, DEFAULT_GAME_SPEED, null,
                                                                                         SLOWEST_GAME_SPEED, FASTEST_GAME_SPEED);
    private static final @NotNull IntegerSetting SCROLL_SPEED_SETTING = new IntegerSetting("scrollSpeed", texts("Scroll speed (%)", "스크롤 속도(%)"),
                                                                                           null, false, DEFAULT_SCROLL_SPEED, null,
                                                                                           SLOWEST_SCROLL_SPEED, FASTEST_SCROLL_SPEED);

    /**
     * The key of the game speed a local game starts at, one of {@link DemoGameScene#SPEEDS}.
     */
    public static final @NotNull SettingKey<Integer> GAME_SPEED = GAME_SPEED_SETTING.getKey();
    /**
     * The key of the camera's scroll speed in percent of the engine's default, one of {@link #SCROLL_SPEEDS}.
     */
    public static final @NotNull SettingKey<Integer> SCROLL_SPEED = SCROLL_SPEED_SETTING.getKey();
    /**
     * The demo's in-game options, which it registers with the engine.
     */
    public static final @NotNull SettingsSchema SCHEMA = SettingsSchema.of(List.of(GAME_SPEED_SETTING, SCROLL_SPEED_SETTING));

    private static @NotNull LocalizedText texts(@NotNull String english, @NotNull String korean) {
        return LocalizedText.of(Map.of(LocalizedText.FALLBACK_LANGUAGE, english, "ko", korean));
    }


    private final @NotNull ModRun run;

    /**
     * Creates a {@link DemoOptions} instance over the settings and options of a run.
     *
     * @param run the demo's run
     */
    public DemoOptions(@NotNull ModRun run) {
        this.run = run;
    }

    /**
     * @return the sound volume in percent
     */
    public int getSoundVolume() {
        return this.getSettings().get(EngineSettings.SOUND_VOLUME);
    }

    /**
     * Sets the sound volume; the client applies it at once.
     *
     * @param soundVolume the sound volume in percent
     */
    public void setSoundVolume(int soundVolume) {
        this.getSettings().set(EngineSettings.SOUND_VOLUME, soundVolume);
    }

    /**
     * @return the music volume in percent
     */
    public int getMusicVolume() {
        return this.getSettings().get(EngineSettings.MUSIC_VOLUME);
    }

    /**
     * Sets the music volume; the client applies it at once.
     *
     * @param musicVolume the music volume in percent
     */
    public void setMusicVolume(int musicVolume) {
        this.getSettings().set(EngineSettings.MUSIC_VOLUME, musicVolume);
    }

    /**
     * @return the game speed a local game starts at, one of {@link DemoGameScene#SPEEDS}
     */
    public int getGameSpeed() {
        return this.run.getOptions().get(GAME_SPEED);
    }

    /**
     * Sets the game speed a local game starts at.
     *
     * @param gameSpeed the game speed, one of {@link DemoGameScene#SPEEDS}
     */
    public void setGameSpeed(int gameSpeed) {
        this.run.getOptions().set(GAME_SPEED, gameSpeed);
    }

    /**
     * @return the camera's scroll speed in percent of the engine's default
     */
    public int getScrollSpeed() {
        return this.run.getOptions().get(SCROLL_SPEED);
    }

    /**
     * Sets the camera's scroll speed.
     *
     * @param scrollSpeed the scroll speed in percent of the engine's default, one of {@link #SCROLL_SPEEDS}
     */
    public void setScrollSpeed(int scrollSpeed) {
        this.run.getOptions().set(SCROLL_SPEED, scrollSpeed);
    }

    /**
     * @return the interface size in percent of the operating system's scale
     */
    public int getInterfaceSize() {
        return this.getSettings().get(EngineSettings.UI_SCALE);
    }

    /**
     * Sets the interface size; the client applies it from the next frame.
     *
     * @param interfaceSize the interface size in percent of the operating system's scale
     */
    public void setInterfaceSize(int interfaceSize) {
        this.getSettings().set(EngineSettings.UI_SCALE, interfaceSize);
    }

    /**
     * @return the run's engine settings, which hold the sound volume, the music volume and the interface size
     */
    public @NotNull SettingValues getSettings() {
        return this.run.getContext().getSettings();
    }

    /**
     * @return the demo's own in-game options of the run ({@link #SCHEMA}), which hold the game speed and the scroll speed
     */
    public @NotNull SettingValues getGameOptions() {
        return this.run.getOptions();
    }


    /**
     * Saves the options with the run's settings in the demo's own files.
     *
     * @throws IOException if a file cannot be written
     */
    public void save() throws IOException {
        this.run.saveSettings();
    }

    /**
     * Applies the scroll speed to the scroll rate of a game screen's camera.
     *
     * @param rate the scroll rate
     */
    public void applyTo(@NotNull ContinuousScrollRate rate) {
        rate.setKeySpeed(ContinuousScrollRate.DEFAULT_KEY_SPEED * this.getScrollSpeed() / PERCENT);
        rate.setEdgeSpeed(ContinuousScrollRate.DEFAULT_EDGE_SPEED * this.getScrollSpeed() / PERCENT);
    }
}
