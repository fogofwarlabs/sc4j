package org.fogofwarlabs.sc4j.engine.app;

import org.fogofwarlabs.sc4j.base.text.TranslatedText;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;

/**
 * Names the texts of the engine's application scenes by their text key: the list of stored games, the menus, the skirmish setup, the options, the
 * outcome, the game and replay screens, the notifications, the labels of the default command card, the prompts, and the local network, Beacon.Link
 * and room scenes. The texts are in the application catalog of this package ({@code app.properties} in English, one file per other language); a text
 * with {@code {0}}, {@code {1}}, ... takes its values ({@link AppTexts#format}). A scene reads the texts of the run's locale from {@link AppTexts}.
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
     * The map cell of a file of another version or content of the mod: {@code {0} (other version)}.
     */
    FILES_OTHER_VERSION,
    /**
     * The line of a chosen file of another version or content of the mod, which does not open: {@code Made by another version.}.
     */
    FILES_OTHER_VERSION_REFUSED,

    /**
     * The label of the main menu's button that sets up a game against computer players.
     */
    MENU_START,
    /**
     * The label of the main menu's replays button.
     */
    MENU_REPLAYS,
    /**
     * The label of the main menu's local network button.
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
     * The label of a playing slot's faction list.
     */
    SETUP_FACTION,
    /**
     * The player of the slot the person at this machine plays.
     */
    SETUP_YOU,
    /**
     * The player of a slot a computer player plays.
     */
    SETUP_COMPUTER,
    /**
     * The player of a closed slot: the game has no player in it.
     */
    SETUP_CLOSED,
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
     * The label of the game speed a local game starts at.
     */
    OPTIONS_GAME_SPEED,
    /**
     * The label of the camera's scroll speed.
     */
    OPTIONS_SCROLL_SPEED,
    /**
     * A percentage: {@code {0}%}.
     */
    OPTIONS_PERCENT,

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
     * The step of the loading scene that loads a game.
     */
    LOADING_GAME,
    /**
     * The step of the loading scene that loads a replay.
     */
    LOADING_REPLAY,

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
     * The name of the replay view that shows every unit, on the replay panel's player button.
     */
    REPLAY_EVERYONE,
    /**
     * A game speed, in the status line and the options: {@code x{0}}.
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
     * The label of the load button.
     */
    ORDER_LOAD,
    /**
     * The label of the unload button.
     */
    ORDER_UNLOAD,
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
    ORDER_BUILDING,
    /**
     * What a unit that loads or boards does.
     */
    ORDER_LOADING,
    /**
     * What a container that unloads does.
     */
    ORDER_UNLOADING,

    /**
     * The label of a button that answers a question with yes.
     */
    YES,
    /**
     * The label of a button that answers a question with no.
     */
    NO,

    /**
     * The label of the main menu's button that loads a saved game.
     */
    MENU_LOAD,
    /**
     * The label of the game menu's save button.
     */
    GAME_MENU_SAVE,
    /**
     * The message of a saved game: {@code Game saved: {0}}, the file name.
     */
    GAME_SAVED,
    /**
     * The message of a game that was not saved.
     */
    GAME_NOT_SAVED,

    /**
     * The status of a network game whose machines are not all ready to play.
     */
    STATUS_WAITING,

    /**
     * The title of the scene of the games on a local network.
     */
    LAN_TITLE,
    /**
     * The label of the local player's name.
     */
    LAN_NAME,
    /**
     * The label of the address to join.
     */
    LAN_ADDRESS,
    /**
     * The header of the room column.
     */
    LAN_ROOM,
    /**
     * The label of the button that hosts a room.
     */
    LAN_HOST,
    /**
     * The label of the button that joins a room.
     */
    LAN_JOIN,
    /**
     * The label of the button that searches the rooms again.
     */
    LAN_REFRESH,
    /**
     * The status of a join without a chosen room or address.
     */
    LAN_NO_ROOM,
    /**
     * The status of a room list that cannot be opened: {@code {0}} is the reason.
     */
    LAN_NO_ROOM_LIST,
    /**
     * The status of a room search that could ask no address.
     */
    LAN_SEARCH_FAILED,
    /**
     * The status of a room that cannot be hosted: {@code {0}} is the reason.
     */
    LAN_HOST_FAILED,
    /**
     * The status of a room that cannot be joined: {@code {0}} is the reason.
     */
    LAN_JOIN_FAILED,

    /**
     * The title of the scene of a network room.
     */
    ROOM_TITLE,
    /**
     * The header of the player column.
     */
    ROOM_PLAYER,
    /**
     * The header of the slot column.
     */
    ROOM_SLOT,
    /**
     * The header of the status column.
     */
    ROOM_STATUS,
    /**
     * A member who is ready, and the label of the button that toggles it.
     */
    ROOM_READY,
    /**
     * A member who is not ready.
     */
    ROOM_NOT_READY,
    /**
     * A member who receives the map: {@code {0}} is the percent received.
     */
    ROOM_MAP_PROGRESS,
    /**
     * A member who misses the map.
     */
    ROOM_NO_MAP,
    /**
     * The label of the chat input.
     */
    ROOM_CHAT,
    /**
     * A chat line: {@code {0}} is the member's name, {@code {1}} the text.
     */
    ROOM_CHAT_LINE,
    /**
     * The label of the button that sends the chat input.
     */
    ROOM_SEND,
    /**
     * The label of the button that leaves the room.
     */
    ROOM_LEAVE,
    /**
     * The status of a member who joins the room.
     */
    ROOM_JOINING,
    /**
     * The status of a host whose members are not all ready.
     */
    ROOM_WAITING_PLAYERS,
    /**
     * The status of a host whose game can start.
     */
    ROOM_EVERYONE_READY,
    /**
     * The status of a member who waits for the host's start.
     */
    ROOM_WAITING_HOST,
    /**
     * The status of a room that closed.
     */
    ROOM_CLOSED,
    /**
     * The status of a room whose network failed: {@code {0}} is the reason.
     */
    ROOM_FAILED,
    /**
     * The status of a room whose game started.
     */
    ROOM_STARTED,

    /**
     * The label of the main menu's Beacon.Link button.
     */
    MENU_BEACON_LINK,
    /**
     * The title of the scene of the Beacon.Link rooms.
     */
    LINK_TITLE,
    /**
     * The node line of a run without Beacon.Link.
     */
    LINK_UNAVAILABLE,
    /**
     * The node line of a Beacon.Link session that cannot be opened: {@code {0}} is the reason.
     */
    LINK_NO_SESSION,
    /**
     * The node line while no node registered the session.
     */
    LINK_CONNECTING,
    /**
     * The node line of a registered session: {@code {0}} is the number of registered nodes, {@code {1}} the number of nodes.
     */
    LINK_CONNECTED,
    /**
     * The note of a network on which direct connections will likely fail.
     */
    LINK_RESTRICTED,
    /**
     * The label of the room filter's search text.
     */
    LINK_SEARCH,
    /**
     * The label and the column header of a room's turn rate.
     */
    LINK_TURN_RATE,
    /**
     * The state of a room that can be joined.
     */
    LINK_OPEN,
    /**
     * The state of a room that asks for a password, and the choice of a private room.
     */
    LINK_PRIVATE,
    /**
     * The choice of a public room.
     */
    LINK_PUBLIC,
    /**
     * The state of a full room.
     */
    LINK_FULL,
    /**
     * The state of a room whose game started.
     */
    LINK_STARTED,
    /**
     * The title of the popup that hosts a room.
     */
    LINK_HOST_TITLE,
    /**
     * The label of the room name.
     */
    LINK_ROOM_NAME,
    /**
     * The label of the choice of a public or private room.
     */
    LINK_ACCESS,
    /**
     * The label of a room's password.
     */
    LINK_PASSWORD,
    /**
     * The status of a room to host without a name.
     */
    LINK_NO_NAME,
    /**
     * The status of a private room to host without a password.
     */
    LINK_NO_PASSWORD,
    /**
     * The status of a chosen room that cannot be joined.
     */
    LINK_ROOM_CLOSED,
    /**
     * The status of a launch room that a search did not find.
     */
    LINK_ROOM_GONE;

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
