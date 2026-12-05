package org.fogofwarlabs.sc4j.manifest.settings;

import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Map;

/**
 * Defines the engine's own settings, which every mod has: the interface scale, the vertical sync, the window mode and size, the frame limits
 * of games and of menus, the double-press interval of the pointer buttons and the volumes. Their schema ({@link #SCHEMA}) follows the settings a
 * mod declares in its manifest ({@link org.fogofwarlabs.sc4j.manifest.ModManifest#getRunSettings()}), so they are saved with the mod's other
 * pre-run settings, per mod. The launcher's form shows only those the mod lists in its manifest ({@code engineSettings},
 * {@link org.fogofwarlabs.sc4j.manifest.ModManifest#getLauncherSettings()}), none by default. The engine's client reads them at the start of a
 * run and applies their changes while it runs; a mod's options screen may change them like its own options. A mod may not declare a setting of
 * the same key; it may give them defaults of its own in its manifest ({@code engineDefaults},
 * {@link org.fogofwarlabs.sc4j.manifest.ModManifest#getEngineSettings()}).
 */
public final class EngineSettings {
    private static final @NotNull String ENGLISH = "en";
    private static final @NotNull String KOREAN = "ko";
    private static final @NotNull String CHINESE = "zh";

    private static final int DEFAULT_UI_SCALE = 100;
    private static final int MINIMUM_UI_SCALE = 100;
    private static final int MAXIMUM_UI_SCALE = 200;

    private static final @NotNull String VSYNC_OFF = "off";
    private static final @NotNull String VSYNC_ON = "on";
    private static final @NotNull String VSYNC_ADAPTIVE = "adaptive";

    private static final @NotNull String WINDOWED = "windowed";
    private static final @NotNull String BORDERLESS = "borderless";
    private static final @NotNull String FULLSCREEN = "fullscreen";

    private static final int DEFAULT_WINDOW_WIDTH = 1280;
    private static final int MINIMUM_WINDOW_WIDTH = 640;
    private static final int DEFAULT_WINDOW_HEIGHT = 720;
    private static final int MINIMUM_WINDOW_HEIGHT = 360;
    private static final int MAXIMUM_WINDOW_LENGTH = 16384;

    private static final int NO_FRAME_LIMIT = 0;
    private static final int MAXIMUM_FRAME_LIMIT = 1000;

    private static final int DEFAULT_DOUBLE_PRESS_INTERVAL = 500;
    private static final int MINIMUM_DOUBLE_PRESS_INTERVAL = 100;
    private static final int MAXIMUM_DOUBLE_PRESS_INTERVAL = 2000;

    private static final int SILENT_VOLUME = 0;
    private static final int FULL_VOLUME = 100;
    private static final int DEFAULT_MUSIC_VOLUME = 50;

    private static final @NotNull LocalizedText UI_SCALE_TEXT = texts("Interface size (%)", "인터페이스 크기(%)", "界面大小(%)");
    private static final @NotNull LocalizedText VSYNC_TEXT = texts("Vertical sync", "수직 동기화", "垂直同步");
    private static final @NotNull LocalizedText WINDOW_MODE_TEXT = texts("Window mode", "창 모드", "窗口模式");
    private static final @NotNull LocalizedText WINDOW_WIDTH_TEXT = texts("Window width", "창 너비", "窗口宽度");
    private static final @NotNull LocalizedText WINDOW_HEIGHT_TEXT = texts("Window height", "창 높이", "窗口高度");
    private static final @NotNull LocalizedText GAME_FRAME_LIMIT_TEXT = texts("Frame limit in games (0: none)", "게임 프레임 제한(0: 없음)",
                                                                              "游戏帧数限制(0: 无)");
    private static final @NotNull LocalizedText MENU_FRAME_LIMIT_TEXT = texts("Frame limit in menus (0: none)", "메뉴 프레임 제한(0: 없음)",
                                                                              "菜单帧数限制(0: 无)");
    private static final @NotNull LocalizedText DOUBLE_PRESS_INTERVAL_TEXT = texts("Double-click time (ms)", "더블 클릭 간격(ms)", "双击间隔(毫秒)");
    private static final @NotNull LocalizedText SOUND_VOLUME_TEXT = texts("Sound volume (%)", "소리 크기(%)", "音效音量(%)");
    private static final @NotNull LocalizedText MUSIC_VOLUME_TEXT = texts("Music volume (%)", "음악 크기(%)", "音乐音量(%)");

    private static final @NotNull IntegerSetting UI_SCALE_SETTING = new IntegerSetting("uiScale", UI_SCALE_TEXT, null, false, DEFAULT_UI_SCALE, null,
                                                                                       MINIMUM_UI_SCALE, MAXIMUM_UI_SCALE);
    private static final @NotNull ChoiceSetting VSYNC_SETTING = new ChoiceSetting("vsync", VSYNC_TEXT, null, false, VSYNC_OFF, null,
                                                                                  List.of(VSYNC_OFF, VSYNC_ON, VSYNC_ADAPTIVE), false);
    private static final @NotNull ChoiceSetting WINDOW_MODE_SETTING = new ChoiceSetting("windowMode", WINDOW_MODE_TEXT, null, false, WINDOWED, null,
                                                                                        List.of(WINDOWED, BORDERLESS, FULLSCREEN), false);
    private static final @NotNull IntegerSetting WINDOW_WIDTH_SETTING = new IntegerSetting("windowWidth", WINDOW_WIDTH_TEXT, null,
                                                                                           false, DEFAULT_WINDOW_WIDTH, null,
                                                                                           MINIMUM_WINDOW_WIDTH, MAXIMUM_WINDOW_LENGTH);
    private static final @NotNull IntegerSetting WINDOW_HEIGHT_SETTING = new IntegerSetting("windowHeight", WINDOW_HEIGHT_TEXT, null,
                                                                                            false, DEFAULT_WINDOW_HEIGHT, null,
                                                                                            MINIMUM_WINDOW_HEIGHT, MAXIMUM_WINDOW_LENGTH);
    private static final @NotNull IntegerSetting GAME_FRAME_LIMIT_SETTING = new IntegerSetting("gameFrameLimit", GAME_FRAME_LIMIT_TEXT, null,
                                                                                               false, NO_FRAME_LIMIT, null,
                                                                                               NO_FRAME_LIMIT, MAXIMUM_FRAME_LIMIT);
    private static final @NotNull IntegerSetting MENU_FRAME_LIMIT_SETTING = new IntegerSetting("menuFrameLimit", MENU_FRAME_LIMIT_TEXT, null,
                                                                                               false, NO_FRAME_LIMIT, null,
                                                                                               NO_FRAME_LIMIT, MAXIMUM_FRAME_LIMIT);
    private static final @NotNull IntegerSetting DOUBLE_PRESS_INTERVAL_SETTING = new IntegerSetting("doublePressInterval", DOUBLE_PRESS_INTERVAL_TEXT,
                                                                                                    null, false, DEFAULT_DOUBLE_PRESS_INTERVAL, null,
                                                                                                    MINIMUM_DOUBLE_PRESS_INTERVAL,
                                                                                                    MAXIMUM_DOUBLE_PRESS_INTERVAL);
    private static final @NotNull IntegerSetting SOUND_VOLUME_SETTING = new IntegerSetting("soundVolume", SOUND_VOLUME_TEXT, null,
                                                                                           false, FULL_VOLUME, null,
                                                                                           SILENT_VOLUME, FULL_VOLUME);
    private static final @NotNull IntegerSetting MUSIC_VOLUME_SETTING = new IntegerSetting("musicVolume", MUSIC_VOLUME_TEXT, null,
                                                                                           false, DEFAULT_MUSIC_VOLUME, null,
                                                                                           SILENT_VOLUME, FULL_VOLUME);

    /**
     * The key of the interface scale in percent of the operating system's scale.
     */
    public static final @NotNull SettingKey<Integer> UI_SCALE = UI_SCALE_SETTING.getKey();
    /**
     * The key of how presented frames wait for the display: one of {@link #VSYNC_OPTIONS}.
     */
    public static final @NotNull SettingKey<String> VSYNC = VSYNC_SETTING.getKey();
    /**
     * The key of how the window occupies the screen: one of {@link #WINDOW_MODE_OPTIONS}.
     */
    public static final @NotNull SettingKey<String> WINDOW_MODE = WINDOW_MODE_SETTING.getKey();
    /**
     * The key of the width of the window in windowed mode, in logical units of its monitor.
     */
    public static final @NotNull SettingKey<Integer> WINDOW_WIDTH = WINDOW_WIDTH_SETTING.getKey();
    /**
     * The key of the height of the window in windowed mode, in logical units of its monitor.
     */
    public static final @NotNull SettingKey<Integer> WINDOW_HEIGHT = WINDOW_HEIGHT_SETTING.getKey();
    /**
     * The key of the most frames per second the client draws while a scene of a game or replay is current, {@code 0} for no limit beyond the
     * vertical sync.
     */
    public static final @NotNull SettingKey<Integer> GAME_FRAME_LIMIT = GAME_FRAME_LIMIT_SETTING.getKey();
    /**
     * The key of the most frames per second the client draws while a menu scene is current, {@code 0} for no limit beyond the vertical sync.
     */
    public static final @NotNull SettingKey<Integer> MENU_FRAME_LIMIT = MENU_FRAME_LIMIT_SETTING.getKey();
    /**
     * The key of the interval in milliseconds within which a second press of a pointer button at the same pixel is a double press.
     */
    public static final @NotNull SettingKey<Integer> DOUBLE_PRESS_INTERVAL = DOUBLE_PRESS_INTERVAL_SETTING.getKey();
    /**
     * The key of the volume of every sound in percent.
     */
    public static final @NotNull SettingKey<Integer> SOUND_VOLUME = SOUND_VOLUME_SETTING.getKey();
    /**
     * The key of the volume of the music in percent, under the sound volume.
     */
    public static final @NotNull SettingKey<Integer> MUSIC_VOLUME = MUSIC_VOLUME_SETTING.getKey();

    /**
     * The options of the setting {@link #VSYNC}, by name of the client's vertical sync modes.
     */
    public static final @NotNull List<@NotNull String> VSYNC_OPTIONS = VSYNC_SETTING.getOptions();
    /**
     * The options of the setting {@link #WINDOW_MODE}, by name of the client's display modes.
     */
    public static final @NotNull List<@NotNull String> WINDOW_MODE_OPTIONS = WINDOW_MODE_SETTING.getOptions();

    /**
     * The engine's settings in form order.
     */
    public static final @NotNull SettingsSchema SCHEMA = SettingsSchema.of(List.of(UI_SCALE_SETTING, VSYNC_SETTING, WINDOW_MODE_SETTING,
                                                                                   WINDOW_WIDTH_SETTING, WINDOW_HEIGHT_SETTING,
                                                                                   GAME_FRAME_LIMIT_SETTING, MENU_FRAME_LIMIT_SETTING,
                                                                                   DOUBLE_PRESS_INTERVAL_SETTING,
                                                                                   SOUND_VOLUME_SETTING, MUSIC_VOLUME_SETTING));

    /**
     * Checks whether a setting name is the name of an engine setting.
     *
     * @param name the setting name
     * @return {@code true} if an engine setting has the name, {@code false} otherwise
     */
    public static boolean isEngineSetting(@NotNull String name) {
        return SCHEMA.findDefinition(name) != null;
    }

    private static @NotNull LocalizedText texts(@NotNull String english, @NotNull String korean, @NotNull String chinese) {
        return LocalizedText.of(Map.of(ENGLISH, english, KOREAN, korean, CHINESE, chinese));
    }


    private EngineSettings() {
    }
}
