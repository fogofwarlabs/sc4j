/**
 * The state of the game that the client shows.
 *
 * - `"loading"`: no game is shown, for example in a menu or while a game loads. The next game is held before its first tick unless
 *   `control.resume` was called.
 * - `"held"`: the game is held and runs no tick.
 * - `"running"`: an advance runs, or the game is not held and follows the host time.
 * - `"ended"`: the game ended, or it could not start.
 */
type GameStateName = "loading" | "held" | "running" | "ended";

/**
 * The end of a game.
 */
interface GameEnd {
    /**
     * The reason of the end.
     *
     * - `"outcome"`: the game is decided.
     * - `"finished"`: a replay reached its end.
     * - `"error"`: the game failed or could not start.
     * - `"stalled"`: a tick exceeded its time limit and was ended. The state of the game is that of the unfinished tick.
     * - `"dropped"`: the other participants removed this client from an undecided network game.
     * - `"left"`: the game was left before another end.
     * - Another string: a reason that the mod defines.
     */
    reason: string;
    /** A readable description of the end. It can be empty. */
    message: string;
    /** The number of ticks the game ran, `0` for a game that could not start. */
    tick: number;
    /**
     * Named values of the end. The engine sets `result` to `"victory"`, `"defeat"` or `"draw"` for a decided game with a local player, and
     * `millis` to the time limit of the tick for the reason `"stalled"`. The mod can add other values.
     */
    details: Record<string, string | number | boolean>;
}

/**
 * A difference between the states of two participants of a network game.
 */
interface GameDesync {
    /** The number of ticks the game of this client had run when it found the difference. */
    tick: number;
    /** The number of the player whose state differs, `0` for the first. Absent if the participant is no player or is not known. */
    player?: number;
    /** A readable description with the tick whose states differ and the hashes. */
    message: string;
    /** The number of differences that were found in this game, this one included. */
    count: number;
}

/**
 * The departure of another participant of a network game.
 */
interface GameDeparture {
    /** The number of ticks the game ran before the departure. */
    tick: number;
    /** The number of the player who departed, `0` for the first. Absent if the participant is no player or is not known. */
    player?: number;
    /** `"left"` if the participant left the game, `"dropped"` if the other participants removed it. */
    kind: "left" | "dropped";
    /**
     * A number: `0` for none, `1` for leaving the game, other values defined by the mod. The participant sends it when it leaves; for a dropped
     * participant the mod can set a value of its own.
     */
    reason: number;
}

/**
 * The state of the client.
 */
interface GameState {
    /** The state of the game. */
    state: GameStateName;
    /** The number of ticks the shown game ran, or the number of the last game while none is shown. `0` before the first game. */
    tick: number;
    /** The kind of the shown game: a game on this computer, a replay or a network game. Absent while no game is shown. */
    kind?: "local" | "replay" | "network";
    /** The number of differences between participants that were found in the shown network game. Absent for other games. */
    desyncCount?: number;
    /** The end of the shown game, or of the last game while none is shown. Absent if there is none. */
    end?: GameEnd;
    /** The API version of the engine, for example `"0.5"`. */
    engineVersion: string;
    /** The id of the mod. */
    modId: string;
    /** The version of the mod, for example `"1.2.3"`. */
    modVersion: string;
}

/**
 * The result of an advance.
 */
interface AdvanceResult {
    /** The number of ticks that the advance ran. */
    ticksRun: number;
    /** The number of ticks that the game ran since its start. */
    tick: number;
    /**
     * The reason the advance stopped.
     *
     * - `"ticks"`: all ticks ran.
     * - `"until"`: the condition was true.
     * - `"ended"`: the game ended. `end` describes the end.
     * - `"timeLimit"`: the time limit elapsed.
     * - `"blocked"`: the game did not run a requested tick, for example while a menu pauses it. A network game waits instead.
     * - `"cancelled"`: `hold`, `resume` or `quit` stopped the advance.
     */
    stoppedBy: "ticks" | "until" | "ended" | "timeLimit" | "blocked" | "cancelled";
    /** The end of the game. Present if `stoppedBy` is `"ended"`. */
    end?: GameEnd;
}

/**
 * The options of an advance.
 */
interface AdvanceOptions {
    /** A condition that is called after each tick. The advance stops if it returns a true value. It must not return a promise. */
    until?: () => unknown;
    /**
     * The maximum host time of the advance in milliseconds, above `0`. It is checked between two ticks. The default is no limit. In a network game
     * it also ends the wait for the commands of another participant, for example of a held client.
     */
    timeLimit?: number;
    /**
     * The maximum host time of one tick in milliseconds, above `0`, or `null` for no limit. The default is 10000. A tick that exceeds it ends the
     * game with the reason `"stalled"`, if the running loop of the mod checks for the request to end the tick.
     */
    tickTimeLimit?: number | null;
}

/**
 * A state of a game that `control.saveState` keeps in the memory of the client. It is not written to a file and is freed when its game is left.
 */
interface SavedState {
    /** The id of the state, the parameter of `Game.loadState` and `Game.freeState`. */
    readonly id: number;
    /** The number of ticks the game had run. */
    readonly tick: number;
}

/**
 * A picture that `control.screenshot` sent.
 */
interface ScreenshotResult {
    /** The width of the picture in pixels. */
    width: number;
    /** The height of the picture in pixels. */
    height: number;
    /** The number of ticks the game had run when the frame was drawn. */
    tick: number;
}

/**
 * A key: a `KeyboardEvent.code` of a web browser, for example `"KeyQ"`, `"Digit1"`, `"Enter"`, `"F5"`, `"ArrowLeft"` or `"ShiftLeft"`, or the
 * character that the key types without modifiers on a US keyboard, for example `"q"`, `"1"` or `" "`. A letter can have either case.
 * `"Shift"`, `"Control"`, `"Alt"` and `"Meta"` select the left key.
 */
type ControlKey = string;

/** A pointer button. `"back"` and `"forward"` are the side buttons. */
type ControlButton = "left" | "middle" | "right" | "back" | "forward";

/** A modifier key that an event reports as held, or a lock that it reports as on. `"meta"` is the Windows or Command key. */
type ControlModifier = "shift" | "control" | "alt" | "meta" | "capsLock" | "numLock";

/**
 * Controls the client.
 *
 * A function that returns a promise adds an operation. The client starts the operations at the start of a frame, in the order they were added,
 * and never while script code runs. The functions that return no promise read the current state, so they do not include operations that are not
 * done. If all connections to the client close, pending operations are cancelled and a running advance stops.
 *
 * Each function that returns a promise rejects it with a `TypeError` or `RangeError` if an argument is invalid, and with an `Error` if the client
 * closes before the operation is done. Other causes are listed at the functions.
 *
 * Positions are in pixels of the framebuffer, which is the size of a screenshot. The origin is the upper left corner. A position can be outside the
 * picture.
 */
declare const control: {
    /**
     * Returns the state of the client.
     */
    getState(): GameState;

    /**
     * Returns the number of ticks the game ran, the same value as `getState().tick`.
     */
    getTick(): number;

    /**
     * Returns the state hash of the shown game: 16 hexadecimal digits in lower case. Equal game states have equal hashes. The hash includes the
     * machine state, which belongs to this client only, for example a selection that the mod keeps in the game. Use it to compare runs of the
     * same client.
     *
     * @throws Error if no game is shown
     */
    getStateHash(): string;

    /**
     * Returns the shared state hash of the shown game: 16 hexadecimal digits in lower case. It is the state hash without the machine state. Use it
     * to compare the clients of a network game after the same tick. In a rollback game the hashes of the last ticks can differ until the last
     * commands arrived.
     *
     * @throws Error if no game is shown
     */
    getSharedStateHash(): string;

    /**
     * Holds the game between two ticks. A running advance stops with `"cancelled"`, and pending operations that were added before are cancelled.
     * If no game is shown, the next one is held before its first tick. Does nothing after the end of the game.
     *
     * @returns the number of ticks the game ran. The promise is settled at the start of a frame.
     */
    hold(): Promise<{ tick: number }>;

    /**
     * Ends the hold: the game runs its ticks and the client time follows the host time. A running advance stops with `"cancelled"`, and pending
     * operations that were added before are cancelled. If no game is shown, the next one is not held. In the state `"ended"` only the client time
     * follows the host time again, and the next game is held.
     *
     * @returns a promise that is resolved at the start of a frame
     */
    resume(): Promise<void>;

    /**
     * Runs ticks of the held game. If no game is shown, the advance starts when one is shown. After the end of a game the advance runs no tick and
     * stops with `"ended"`.
     *
     * @param ticks   the maximum number of ticks, a whole number from 1 to 2147483647
     * @param options the condition that stops the advance, or an object with the condition and the time limits
     * @returns the result. The promise is resolved at the end of the frame that shows the last tick. It is rejected if the condition throws an error
     *          or returns a promise, if the game is not held, or if another advance runs or is pending, including the advance of a press
     *          or a click.
     */
    advance(ticks: number, options?: (() => unknown) | AdvanceOptions): Promise<AdvanceResult>;

    /**
     * Saves the state of the held game in the memory of the client. `loadState` brings the game back to it, as often as needed. The state is freed by
     * `freeState` or when the game is left.
     *
     * In a network game each client must call it after the same tick.
     *
     * @returns the state. The promise is settled at the start of a frame. It is rejected if the game is not held, if it ended and if its state cannot
     *          be saved: a replay, a network game with rollback, a failed game and a game with a part that has no snapshot.
     */
    saveState(): Promise<SavedState>;

    /**
     * Brings the held game back to a saved state. The number of ticks, the state hashes, the commands that wait and the values that the mod includes,
     * for example the selection and the camera, are those of the state. A replay that is recorded contains only the ticks before the state and those
     * that run after it. The client time, the number of differences between participants, the listeners and the variables of the script code do not
     * change. Sounds that play continue.
     *
     * In a network game all clients must be held at the same tick, and each must load the state of the same tick before one of them runs the next
     * tick. Otherwise the clients wait for each other or report differences.
     *
     * @param state the state, which can be loaded again
     * @returns the number of ticks the game ran. The promise is settled at the start of a frame, and the next frame shows the state. It is rejected
     *          with the game unchanged if the game is not held, if it ended, if the state was freed or its game was left, and if another participant
     *          departed after the save.
     */
    loadState(state: SavedState): Promise<{ tick: number }>;

    /**
     * Frees a saved state.
     *
     * @param state the state
     * @returns a promise that is settled at the start of a frame. It is rejected if the state was freed before or its game was left.
     */
    freeState(state: SavedState): Promise<void>;

    /**
     * Ends the client after the current frame. A running advance stops with `"cancelled"`.
     *
     * @returns a promise that is resolved at the start of a frame
     */
    quit(): Promise<void>;

    /**
     * Moves the pointer.
     *
     * @param x the column in pixels
     * @param y the row in pixels
     * @returns a promise that is resolved at the start of the frame that receives the event
     */
    movePointer(x: number, y: number): Promise<void>;

    /**
     * Moves the pointer and presses a button. The button stays down until `releaseButton` is called or all connections are closed. Two presses within
     * the double-press interval and distance of the client are a double press.
     *
     * @param x       the column in pixels
     * @param y       the row in pixels
     * @param options `button`: the button, by default `"left"`; `modifiers`: the modifiers of the event, by default none
     * @returns a promise that is resolved at the start of the frame that receives the event
     */
    pressButton(x: number, y: number, options?: { button?: ControlButton; modifiers?: ControlModifier[] }): Promise<void>;

    /**
     * Moves the pointer and releases a button.
     *
     * @param x       the column in pixels
     * @param y       the row in pixels
     * @param options `button`: the button, by default `"left"`; `modifiers`: the modifiers of the event, by default none
     * @returns a promise that is resolved at the start of the frame that receives the event
     */
    releaseButton(x: number, y: number, options?: { button?: ControlButton; modifiers?: ControlModifier[] }): Promise<void>;

    /**
     * Moves the pointer and scrolls the wheel. One notch of the wheel is 100 pixels.
     *
     * @param x      the column in pixels
     * @param y      the row in pixels
     * @param deltaX the horizontal distance in pixels, positive to the right
     * @param deltaY the vertical distance in pixels, positive downwards
     * @returns a promise that is resolved at the start of the frame that receives the event
     */
    scroll(x: number, y: number, deltaX: number, deltaY: number): Promise<void>;

    /**
     * Presses a key. The key stays down until `releaseKey` is called or all connections are closed. A key that is down already is repeated. The key
     * types its character unless `modifiers` contains `"control"` or `"alt"`; `"shift"` changes a letter to upper case.
     *
     * @param key     the key
     * @param options `modifiers`: the modifiers of the event, by default none
     * @returns a promise that is resolved at the start of the frame that receives the event
     */
    pressKey(key: ControlKey, options?: { modifiers?: ControlModifier[] }): Promise<void>;

    /**
     * Releases a key.
     *
     * @param key     the key
     * @param options `modifiers`: the modifiers of the event, by default none
     * @returns a promise that is resolved at the start of the frame that receives the event
     */
    releaseKey(key: ControlKey, options?: { modifiers?: ControlModifier[] }): Promise<void>;

    /**
     * Types a text without key presses. Control characters, for example a line break, are omitted.
     *
     * @param text the text
     * @returns a promise that is resolved at the start of the frame that receives the characters
     */
    typeText(text: string): Promise<void>;

    /**
     * Presses a key and releases it after a number of ticks. If a game is held, the call advances it by these ticks. If no game is held, frames of
     * the client are counted instead of ticks. The key types its character as with `pressKey`.
     *
     * @param key     the key
     * @param options `modifiers`: the modifiers of both events, by default none; `ticks`: the number of ticks, a whole number of 1 or more, by
     *                default 2
     * @returns the result of the advance, or `undefined` if no game was held. If the advance stops earlier, for example at the end of the game, the
     *          key is released at that point. The promise is settled at the end of the frame of the release. It is rejected if an advance runs
     *          or is pending, including the advance of another press or click, and if `hold`, `resume` or `quit` cancels the press.
     */
    press(key: ControlKey, options?: { modifiers?: ControlModifier[]; ticks?: number }): Promise<AdvanceResult | undefined>;

    /**
     * Moves the pointer, presses a button and releases it after a number of ticks. If a game is held, the call advances it by these ticks. If no
     * game is held, frames of the client are counted instead of ticks.
     *
     * @param x       the column in pixels
     * @param y       the row in pixels
     * @param options `button`: the button, by default `"left"`; `modifiers`: the modifiers of both events, by default none; `ticks`: the number of
     *                ticks, a whole number of 1 or more, by default 2
     * @returns the result as for `press`, with the same rejections
     */
    click(x: number, y: number,
          options?: { button?: ControlButton; modifiers?: ControlModifier[]; ticks?: number }): Promise<AdvanceResult | undefined>;

    /**
     * Captures the next drawn frame as a PNG picture and sends it as the event `Page.screenshotTaken` with the parameters `name`, `data` (the PNG
     * file as Base64), `width`, `height` and `tick`. Each connection that called `Page.enable` receives the event. During an advance the picture
     * shows the frame after the last tick.
     *
     * @param name the name of the picture in the event
     * @returns the size and the tick of the picture. The promise is resolved after the event was sent. It is rejected if the window is minimized or
     *          the picture cannot be captured.
     */
    screenshot(name: string): Promise<ScreenshotResult>;

    /**
     * Calls a function after each tick, before the condition of an advance is tested. A tick that a replay repeats, that a network
     * game corrects or that runs again after `loadState` is reported again.
     *
     * @param listener the function. It receives the number of ticks the game ran, this one included.
     * @returns a function that removes the listener
     */
    on(event: "tick", listener: (tick: number) => unknown): () => void;

    /**
     * Calls a function once for each game that ends, and again when a replay that went back before its end ends again. Each
     * connection that called `Game.enable` receives the same values as the event `Game.ended`.
     *
     * @param listener the function. It receives the end.
     * @returns a function that removes the listener
     */
    on(event: "ended", listener: (end: GameEnd) => unknown): () => void;

    /**
     * Calls a function for each difference between the states of two participants that the client finds in a network game, before the condition of
     * an advance is tested. Each connection that called `Game.enable` receives the same values as the event `Game.desynced`.
     *
     * @param listener the function. It receives the difference.
     * @returns a function that removes the listener
     */
    on(event: "desynced", listener: (desync: GameDesync) => unknown): () => void;

    /**
     * Calls a function once for each other participant that departs from a network game, before the condition of an advance is tested. Each
     * connection that called `Game.enable` receives the same values as the event `Game.departed`.
     *
     * @param listener the function. It receives the departure.
     * @returns a function that removes the listener
     */
    on(event: "departed", listener: (departure: GameDeparture) => unknown): () => void;

    /**
     * Calls a function for each event of the name that the mod sends to the script code.
     *
     * @param listener the function. It receives the values of the event.
     * @returns a function that removes the listener
     */
    on(event: string, listener: (...values: any[]) => unknown): () => void;
};
