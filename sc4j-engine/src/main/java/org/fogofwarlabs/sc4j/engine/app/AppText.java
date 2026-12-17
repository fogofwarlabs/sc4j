package org.fogofwarlabs.sc4j.engine.app;

import org.fogofwarlabs.sc4j.base.text.TranslatedText;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;

/**
 * Names the texts of the engine's application scenes by their text key: the list of stored games, the menus, the skirmish setup, the
 * options, the outcome, the game and replay screens, the notifications and the labels of the default command card. The texts are in the
 * application catalog of this package ({@code app.properties} in English, one file per other language); a text with {@code {0}}, {@code {1}},
 * ... takes its values ({@link AppTexts#format}). A scene reads the texts of the run's locale from {@link AppTexts}.
 */
public enum AppText implements TranslatedText {
    /**
     * The end of a message line, around the line: {@code {0}.}.
     */
    MESSAGE,
    /**
     * The name of a player without a name: {@code Player {0}}, the slot index plus one.
     */
    PLAYER,
    /**
     * A number of players: {@code {0} players}.
     */
    PLAYER_COUNT,
    /**
     * The separator between the two players of a two-player game in a list.
     */
    VERSUS,
    /**
     * The separator between the entries of a list.
     */
    LIST_SEPARATOR,
    /**
     * The label of a button that goes back.
     */
    BACK,
    /**
     * The label of a button that accepts.
     */
    OK,
    /**
     * The label of a button that cancels.
     */
    CANCEL,

    /**
     * The title of the replay list.
     */
    FILES_REPLAYS,
    /**
     * The title of the list of saved games.
     */
    FILES_SAVES,
    /**
     * The header of the map column.
     */
    FILES_MAP,
    /**
     * The header of the players column.
     */
    FILES_PLAYERS,
    /**
     * The header of the game time column.
     */
    FILES_LENGTH,
    /**
     * The header of the date column.
     */
    FILES_DATE,
    /**
     * The header of the file column.
     */
    FILES_FILE,
    /**
     * The label of the open button.
     */
    FILES_OPEN,
    /**
     * The line of an empty list.
     */
    FILES_EMPTY,
    /**
     * The number of listed files: {@code {0} stored.}.
     */
    FILES_COUNT,

    /**
     * The label of the main menu's button that sets up a game against computer players.
     */
    MENU_START,
    /**
     * The label of the main menu's replays button.
     */
    MENU_REPLAYS,
    /**
     * The label of the main menu's network button.
     */
    MENU_NETWORK,
    /**
     * The label of an options button.
     */
    MENU_OPTIONS,
    /**
     * The label of the main menu's quit button.
     */
    MENU_QUIT,

    /**
     * The title of the game setup.
     */
    SETUP_TITLE,
    /**
     * The label of the map list.
     */
    SETUP_MAP,
    /**
     * The label of a playing slot's row: {@code Player {0}}, the row number.
     */
    SETUP_SLOT,
    /**
     * The player of the slot the person at this machine plays.
     */
    SETUP_YOU,
    /**
     * The player of a slot a computer player plays.
     */
    SETUP_COMPUTER,
    /**
     * The label of the start button.
     */
    SETUP_START,
    /**
     * The description of a game: {@code {0}: {1}}, the map's name and the factions.
     */
    SETUP_DESCRIPTION,
    /**
     * The separator between the factions of a game's description.
     */
    SETUP_AGAINST,

    /**
     * The title of the game menu.
     */
    GAME_MENU_TITLE,
    /**
     * The label of the game menu's resume button.
     */
    GAME_MENU_RESUME,
    /**
     * The label of the game menu's leave button.
     */
    GAME_MENU_LEAVE,

    /**
     * The title of the options.
     */
    OPTIONS_TITLE,
    /**
     * The label of the sound volume.
     */
    OPTIONS_SOUND,
    /**
     * The label of the music volume.
     */
    OPTIONS_MUSIC,
    /**
     * The label of the interface size.
     */
    OPTIONS_INTERFACE_SIZE,
    /**
     * The label of the display mode.
     */
    OPTIONS_DISPLAY_MODE,
    /**
     * The label of the vertical sync.
     */
    OPTIONS_VSYNC,
    /**
     * The label of the frame limit.
     */
    OPTIONS_FRAME_LIMIT,
    /**
     * A switched off choice, for example a volume of zero.
     */
    OPTIONS_OFF,
    /**
     * A switched on choice.
     */
    OPTIONS_ON,
    /**
     * A percentage: {@code {0}%}.
     */
    OPTIONS_PERCENT,
    /**
     * The display mode of a window.
     */
    OPTIONS_WINDOWED,
    /**
     * The display mode of a window without border over the whole screen.
     */
    OPTIONS_BORDERLESS,
    /**
     * The display mode of the whole screen.
     */
    OPTIONS_FULLSCREEN,
    /**
     * The vertical sync that waits only for a frame in time.
     */
    OPTIONS_ADAPTIVE,
    /**
     * No frame limit.
     */
    OPTIONS_NO_LIMIT,

    /**
     * The title of a won game.
     */
    OUTCOME_VICTORY,
    /**
     * The title of a lost game.
     */
    OUTCOME_DEFEAT,
    /**
     * The title of a drawn game.
     */
    OUTCOME_DRAW,
    /**
     * The length of a game: {@code Game time {0}}.
     */
    OUTCOME_TIME,
    /**
     * The stored replay: {@code Replay: {0}}, the file name.
     */
    OUTCOME_REPLAY,
    /**
     * The line of a game whose replay was not stored.
     */
    OUTCOME_NO_REPLAY,
    /**
     * The label of the outcome's continue button.
     */
    OUTCOME_CONTINUE,

    /**
     * The first message of a replay: {@code Replay of {0}.}, the game's description.
     */
    REPLAY_OF,
    /**
     * The status of a replay.
     */
    REPLAY_STATUS,
    /**
     * The status of a replay whose playback missed checkpoints: {@code Replay  {0} checkpoints missed}.
     */
    REPLAY_MISSED,
    /**
     * The game speed in the status line: {@code x{0}}.
     */
    STATUS_SPEED,
    /**
     * The pause in the status line.
     */
    STATUS_PAUSED,

    /**
     * The notification of a unit that became ready: {@code {0} ready.}.
     */
    NOTICE_READY,
    /**
     * The notification of a building whose construction completed: {@code {0} built.}.
     */
    NOTICE_BUILT,
    /**
     * The notification of a unit under attack.
     */
    NOTICE_UNDER_ATTACK,

    /**
     * The label of the move button.
     */
    ORDER_MOVE,
    /**
     * The label of the stop button.
     */
    ORDER_STOP,
    /**
     * The label of the attack button.
     */
    ORDER_ATTACK,
    /**
     * The label of the patrol button.
     */
    ORDER_PATROL,
    /**
     * The label of the hold position button.
     */
    ORDER_HOLD,
    /**
     * The label of the gather button.
     */
    ORDER_GATHER,
    /**
     * What a moving unit does.
     */
    ORDER_MOVING,
    /**
     * What an attacking unit does.
     */
    ORDER_ATTACKING,
    /**
     * What an attack-moving unit does.
     */
    ORDER_ADVANCING,
    /**
     * What a patrolling unit does.
     */
    ORDER_PATROLLING,
    /**
     * What a unit that holds its position does.
     */
    ORDER_HOLDING,
    /**
     * What a gathering worker does.
     */
    ORDER_GATHERING,
    /**
     * What a worker that returns its resources does.
     */
    ORDER_RETURNING,
    /**
     * What a building worker does.
     */
    ORDER_BUILDING;

    private static final @NotNull String KEY_PREFIX = "app.";


    private final @NotNull String translationKey;

    AppText() {
        this.translationKey = KEY_PREFIX + this.name().toLowerCase(Locale.ROOT);
    }

    /**
     * @return the key of the text in the application catalog, {@code app.} and the lowercase name
     */
    @Override
    public @NotNull String getTranslationKey() {
        return this.translationKey;
    }
}
