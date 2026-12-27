package org.fogofwarlabs.sc4j.manifest.settings;

import org.fogofwarlabs.sc4j.manifest.ModManifest;
import org.fogofwarlabs.sc4j.manifest.text.LocalizedText;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Defines the engine's own settings, which every mod has: the interface scale, the vertical sync, the window mode and size, the frame limits
 * of games and of menus, the double-press interval of the pointer buttons, the speed a local game starts at, the camera's scroll speed, the
 * volumes and the local network address of hosted rooms. They are saved per mod with the mod's run settings
 * ({@link ModManifest#getRunSettings()}). The launcher form shows only those the manifest lists ({@code engineSettings},
 * {@link ModManifest#getLauncherSettings()}), none by default. A mod may not declare a setting of the same key, but may give them defaults of
 * its own ({@code engineDefaults}, {@link ModManifest#getEngineSettings()}). The settings, the options of the vertical sync and the window mode,
 * no frame limit and a silent volume have labels in English, Korean and Chinese.
 */
public final class EngineSettings {
    private static final @NotNull String ENGLISH = "en";
    private static final @NotNull String KOREAN = "ko";
    private static final @NotNull String CHINESE = "zh";

    private static final int DEFAULT_UI_SCALE = 100;
    private static final int MINIMUM_UI_SCALE = 100;
    private static final int MAXIMUM_UI_SCALE = 200;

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

    private static final int NORMAL_GAME_SPEED = 1;
    private static final int MAXIMUM_GAME_SPEED = 16;

    private static final int DEFAULT_SCROLL_SPEED = 100;
    private static final int MINIMUM_SCROLL_SPEED = 25;
    private static final int MAXIMUM_SCROLL_SPEED = 400;

    private static final int SILENT_VOLUME = 0;
    private static final int FULL_VOLUME = 100;
    private static final int DEFAULT_MUSIC_VOLUME = 50;

    private static final @NotNull String EVERY_INTERFACE = "";
    /**
     * One number of an IPv4 address literal, {@code 0} to {@code 255}.
     */
    private static final @NotNull String ADDRESS_NUMBER = "(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)";
    /**
     * An IPv4 address literal, or empty for every interface.
     */
    private static final @NotNull Pattern LAN_BIND_ADDRESS_PATTERN = Pattern.compile("|(" + ADDRESS_NUMBER + "\\.){3}" + ADDRESS_NUMBER);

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
    private static final @NotNull LocalizedText GAME_SPEED_TEXT = texts("Game speed", "게임 속도", "游戏速度");
    private static final @NotNull LocalizedText SCROLL_SPEED_TEXT = texts("Scroll speed (%)", "스크롤 속도(%)", "滚动速度(%)");
    private static final @NotNull LocalizedText SOUND_VOLUME_TEXT = texts("Sound volume (%)", "소리 크기(%)", "音效音量(%)");
    private static final @NotNull LocalizedText MUSIC_VOLUME_TEXT = texts("Music volume (%)", "음악 크기(%)", "音乐音量(%)");
    private static final @NotNull LocalizedText LAN_BIND_ADDRESS_TEXT = texts("Local network address", "로컬 네트워크 주소", "局域网地址");

    private static final @NotNull LocalizedText OFF_TEXT = texts("Off", "끔", "关");
    private static final @NotNull LocalizedText ON_TEXT = texts("On", "켬", "开");
    private static final @NotNull LocalizedText ADAPTIVE_TEXT = texts("Adaptive", "적응형", "自适应");
    private static final @NotNull LocalizedText WINDOWED_TEXT = texts("Windowed", "창", "窗口");
    private static final @NotNull LocalizedText BORDERLESS_TEXT = texts("Borderless", "테두리 없는 창", "无边框窗口");
    private static final @NotNull LocalizedText FULLSCREEN_TEXT = texts("Fullscreen", "전체 화면", "全屏");
    private static final @NotNull LocalizedText NO_LIMIT_TEXT = texts("None", "없음", "无");

    private static final @NotNull IntegerSetting UI_SCALE_SETTING = new IntegerSetting("uiScale", UI_SCALE_TEXT, null, false, DEFAULT_UI_SCALE, null,
                                                                                       MINIMUM_UI_SCALE, MAXIMUM_UI_SCALE);
    private static final @NotNull EnumSetting<VsyncMode> VSYNC_SETTING = new EnumSetting<>("vsync", VSYNC_TEXT, null, false, VsyncMode.OFF, null,
                                                                                           VsyncMode.class)
            .withOptionLabels(Map.of(VsyncMode.OFF, OFF_TEXT, VsyncMode.ON, ON_TEXT, VsyncMode.ADAPTIVE, ADAPTIVE_TEXT));
    private static final @NotNull EnumSetting<DisplayMode> WINDOW_MODE_SETTING = new EnumSetting<>("windowMode", WINDOW_MODE_TEXT, null, false,
                                                                                                   DisplayMode.WINDOWED, null, DisplayMode.class)
            .withOptionLabels(Map.of(DisplayMode.WINDOWED, WINDOWED_TEXT, DisplayMode.BORDERLESS, BORDERLESS_TEXT,
                                     DisplayMode.FULLSCREEN, FULLSCREEN_TEXT));
    private static final @NotNull IntegerSetting WINDOW_WIDTH_SETTING = new IntegerSetting("windowWidth", WINDOW_WIDTH_TEXT, null,
                                                                                           false, DEFAULT_WINDOW_WIDTH, null,
                                                                                           MINIMUM_WINDOW_WIDTH, MAXIMUM_WINDOW_LENGTH);
    private static final @NotNull IntegerSetting WINDOW_HEIGHT_SETTING = new IntegerSetting("windowHeight", WINDOW_HEIGHT_TEXT, null,
                                                                                            false, DEFAULT_WINDOW_HEIGHT, null,
                                                                                            MINIMUM_WINDOW_HEIGHT, MAXIMUM_WINDOW_LENGTH);
    private static final @NotNull IntegerSetting GAME_FRAME_LIMIT_SETTING = new IntegerSetting("gameFrameLimit", GAME_FRAME_LIMIT_TEXT, null,
                                                                                               false, NO_FRAME_LIMIT, null,
                                                                                               NO_FRAME_LIMIT, MAXIMUM_FRAME_LIMIT)
            .withValueLabels(Map.of(NO_FRAME_LIMIT, NO_LIMIT_TEXT));
    private static final @NotNull IntegerSetting MENU_FRAME_LIMIT_SETTING = new IntegerSetting("menuFrameLimit", MENU_FRAME_LIMIT_TEXT, null,
                                                                                               false, NO_FRAME_LIMIT, null,
                                                                                               NO_FRAME_LIMIT, MAXIMUM_FRAME_LIMIT)
            .withValueLabels(Map.of(NO_FRAME_LIMIT, NO_LIMIT_TEXT));
    private static final @NotNull IntegerSetting DOUBLE_PRESS_INTERVAL_SETTING = new IntegerSetting("doublePressInterval", DOUBLE_PRESS_INTERVAL_TEXT,
                                                                                                    null, false, DEFAULT_DOUBLE_PRESS_INTERVAL, null,
                                                                                                    MINIMUM_DOUBLE_PRESS_INTERVAL,
                                                                                                    MAXIMUM_DOUBLE_PRESS_INTERVAL);
    private static final @NotNull IntegerSetting GAME_SPEED_SETTING = new IntegerSetting("gameSpeed", GAME_SPEED_TEXT, null,
                                                                                         false, NORMAL_GAME_SPEED, null,
                                                                                         NORMAL_GAME_SPEED, MAXIMUM_GAME_SPEED);
    private static final @NotNull IntegerSetting SCROLL_SPEED_SETTING = new IntegerSetting("scrollSpeed", SCROLL_SPEED_TEXT, null,
                                                                                           false, DEFAULT_SCROLL_SPEED, null,
                                                                                           MINIMUM_SCROLL_SPEED, MAXIMUM_SCROLL_SPEED);
    private static final @NotNull IntegerSetting SOUND_VOLUME_SETTING = new IntegerSetting("soundVolume", SOUND_VOLUME_TEXT, null,
                                                                                           false, FULL_VOLUME, null,
                                                                                           SILENT_VOLUME, FULL_VOLUME)
            .withValueLabels(Map.of(SILENT_VOLUME, OFF_TEXT));
    private static final @NotNull IntegerSetting MUSIC_VOLUME_SETTING = new IntegerSetting("musicVolume", MUSIC_VOLUME_TEXT, null,
                                                                                           false, DEFAULT_MUSIC_VOLUME, null,
                                                                                           SILENT_VOLUME, FULL_VOLUME)
            .withValueLabels(Map.of(SILENT_VOLUME, OFF_TEXT));
    private static final @NotNull StringSetting LAN_BIND_ADDRESS_SETTING = new StringSetting("lanBindAddress", LAN_BIND_ADDRESS_TEXT, null,
                                                                                             false, EVERY_INTERFACE, null,
                                                                                             LAN_BIND_ADDRESS_PATTERN);

    /**
     * The key of the interface scale in percent of the operating system's scale.
     */
    public static final @NotNull SettingKey<Integer> UI_SCALE = UI_SCALE_SETTING.getKey();
    /**
     * The key of how presented frames wait for the display, saved as {@code off}, {@code on} or {@code adaptive}.
     */
    public static final @NotNull SettingKey<VsyncMode> VSYNC = VSYNC_SETTING.getKey();
    /**
     * The key of how the window occupies the screen, saved as {@code windowed}, {@code borderless} or {@code fullscreen}.
     */
    public static final @NotNull SettingKey<DisplayMode> WINDOW_MODE = WINDOW_MODE_SETTING.getKey();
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
     * The key of the interval in milliseconds within which a second press of a pointer button close to the first is a double press.
     */
    public static final @NotNull SettingKey<Integer> DOUBLE_PRESS_INTERVAL = DOUBLE_PRESS_INTERVAL_SETTING.getKey();
    /**
     * The key of the speed multiplier a local game starts at: how many ticks run in the time of one tick at normal speed.
     */
    public static final @NotNull SettingKey<Integer> GAME_SPEED = GAME_SPEED_SETTING.getKey();
    /**
     * The key of the camera's scroll speed by keys and screen edges in percent of the engine's default.
     */
    public static final @NotNull SettingKey<Integer> SCROLL_SPEED = SCROLL_SPEED_SETTING.getKey();
    /**
     * The key of the volume of every sound in percent.
     */
    public static final @NotNull SettingKey<Integer> SOUND_VOLUME = SOUND_VOLUME_SETTING.getKey();
    /**
     * The key of the volume of the music in percent, under the sound volume.
     */
    public static final @NotNull SettingKey<Integer> MUSIC_VOLUME = MUSIC_VOLUME_SETTING.getKey();
    /**
     * The key of the IPv4 address of this machine that a room hosted on the local network binds, empty for every interface (the default).
     */
    public static final @NotNull SettingKey<String> LAN_BIND_ADDRESS = LAN_BIND_ADDRESS_SETTING.getKey();

    /**
     * The options of the setting {@link #VSYNC}, in form order.
     */
    public static final @NotNull List<@NotNull VsyncMode> VSYNC_OPTIONS = VSYNC_SETTING.getOptions();
    /**
     * The options of the setting {@link #WINDOW_MODE}, in form order.
     */
    public static final @NotNull List<@NotNull DisplayMode> WINDOW_MODE_OPTIONS = WINDOW_MODE_SETTING.getOptions();

    /**
     * The engine's settings in form order.
     */
    public static final @NotNull SettingsSchema SCHEMA = SettingsSchema.of(List.of(UI_SCALE_SETTING, VSYNC_SETTING, WINDOW_MODE_SETTING,
                                                                                   WINDOW_WIDTH_SETTING, WINDOW_HEIGHT_SETTING,
                                                                                   GAME_FRAME_LIMIT_SETTING, MENU_FRAME_LIMIT_SETTING,
                                                                                   DOUBLE_PRESS_INTERVAL_SETTING,
                                                                                   GAME_SPEED_SETTING, SCROLL_SPEED_SETTING,
                                                                                   SOUND_VOLUME_SETTING, MUSIC_VOLUME_SETTING,
                                                                                   LAN_BIND_ADDRESS_SETTING));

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
