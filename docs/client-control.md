# Client control

**English** | [한국어](client-control.ko.md)

An external program, such as a test tool, a bot or a map checker, controls the client of a mod through WebSocket and JSON: it advances the game by ticks, sends input, captures screenshots and runs script code. What the mod does for it: [mod author guide, section 2.13.1](mod-guide.md#2131-control-a-client-from-an-external-program).

The control port uses the message format and a part of the methods of the [Chrome DevTools Protocol](https://chromedevtools.github.io/devtools-protocol/). A mod can add domains and script functions; the documentation of the mod describes them.

## 1. Terms

| Term | Meaning |
|---|---|
| tick | one step of the game simulation |
| advance | the ticks that a `Game.advance` request, `control.advance`, `control.press` or `control.click` runs |
| shown game | the game that the client shows: a local game, a replay or a network game |
| held | the shown game runs no tick until an advance or `Game.resume` |
| leave | to close the shown game and show something else, for example the main menu |
| client time | the time that the client uses for its animations, its menus and the pace of the ticks (section 5) |
| host time | the time of the computer |
| domain | the part of a method or event name before the dot, for example `Game` |

## 2. Start a run

1. Start the runtime of the SC4J install with the mod and `--control`:

   ```
   <install>\runtime\bin\sc4j-runtime.bat --mod <install>\mods\my-mod.jar --control 0 --hidden
   ```

   On Linux and macOS the start script is `<install>/runtime/bin/sc4j-runtime`.
2. Read the standard output of the runtime until the line `SC4J control: ws://127.0.0.1:<port>/<id>`.
3. Connect a WebSocket to this address.

Result: the client runs, and each game is held before its first tick.

| Option | Effect |
|---|---|
| `--control <port>` | opens the control port on `127.0.0.1`; `0` uses a free port. Not with `--input-script`, `--task` or `--tool` |
| `--hidden` | shows no window and plays no sound. Screenshots and input work as with a window |
| `--replay <file>` | opens a replay in place of the main menu, if the mod plays replays |
| `--join <host:port>` | joins the room at this address in place of the main menu, if the mod supports it |
| `--allow <permission>` | allows the mod a permission for this run. In a run without the launcher every other permission that the user did not always allow is refused |
| `-- <arguments>` | arguments of the mod |

All options: [mod author guide, section 4.4](mod-guide.md#44-runtime-command-line).

- The address line is printed once, after the client opened its first scene and the script machine is ready. `<id>` is different in each run.
- The standard output also contains log lines before and after the address line; warnings and errors go to the standard error. The program must read both streams until the client ends; a full pipe blocks the client.
- A program that did not start the client itself and knows the port reads the address from `http://127.0.0.1:<port>/json/version`, in the property `webSocketDebuggerUrl`. The port opens before the first scene; requests sent before the first frame are handled in the first frame.
- The client ends on `Game.quit`, when its window is closed or when the mod ends it. It does not end when a connection closes.
- A program can also start Java without the start script. The file `<install>/runtime/bin/sc4j-runtime.launch` contains the Java arguments in UTF-8, one per line:
  1. Create the folder `<install>/runtime/.cache/tmp` if it does not exist. Java uses it for temporary files (`java.io.tmpdir`) and does not create it; the start scripts do.
  2. Replace `${APP_HOME}` in each line with the absolute path of `<install>/runtime`.
  3. Start `<install>/java/bin/java`, or a JDK 25 if the install has no folder `java`, with the lines as arguments, followed by the options of the runtime. `java @sc4j-runtime.launch` does not work, because Java does not replace `${APP_HOME}`.

  The started process is then the client. `sc4j-runtime.bat` runs the client in a child process, so the client continues to run if only the process of the script is ended.

| Exit code | Meaning |
|---|---|
| 0 | normal end |
| 1 | the run failed, for example because the port is in use (`The control port 9222 cannot be opened: ...`) |
| 2 | error of the command line or the settings |
| 3 | the mod could not be loaded |

## 3. Requests and responses

A request is a text message with a JSON object. `id` is a whole number that the program chooses and `method` is the name of a method. `params` can be absent if no parameter is required.

```json
{"id": 1, "method": "Game.advance", "params": {"ticks": 100}}
```

The response has the same `id` and either `result` or `error`:

```json
{"id": 1, "result": {"ticksRun": 100, "tick": 100, "stoppedBy": "ticks"}}
{"id": 1, "error": {"code": -32602, "message": "'ticks' must be a whole number of 1 or more."}}
```

An event has no `id`:

```json
{"method": "Game.ended", "params": {"reason": "finished", "message": "The replay is finished.", "tick": 5000, "details": {}}}
```

- Requests start in the order in which they arrive. Responses can arrive in another order, for example the response to `Game.getState` before the response to an earlier `Game.advance`. Match a response to its request by `id`.
- A program can send a request before the response to the previous one. A `Game.hold` sent during an advance cancels the advance.
- There is no time limit for a request. A request that is pending when the client ends gets an error or no response before the connection closes.
- Unknown parameters are ignored. A parameter with the value `null` counts as absent, except `tickTimeLimit` (section 6.1).
- A message that is no JSON object, has no number as `id` or has no text as `method` gets no response.
- A message to the client can have at most 16 MiB. A longer or binary message closes the connection.

## 4. Order within a frame

The client handles requests only at the start of a frame. In each frame it

1. handles the requests in the order of their arrival and sends their responses, except those of `Game.advance`, `Page.captureScreenshot` and `Runtime.evaluate` with `awaitPromise`;
2. sets the client time;
3. updates the scene, which runs the ticks of the game and handles the input of this frame;
4. draws the frame;
5. sends the responses to `Game.advance` requests that stopped in this frame and to `Page.captureScreenshot`.

- An advance runs at most one tick per frame. Its frames are not drawn, except the last one, also if a screenshot is pending. The frame of the last tick is therefore drawn before the response to `Game.advance`; a minimized window draws no frame.
- While an advance waits for the other participants of a network game (section 5.1), one frame is drawn about every 100 ms of host time.
- A `Game.getState` sent together with `Game.advance` can be handled before the first tick of the advance. Wait for the response to `Game.advance` to read the state after its ticks.
- Input that is sent while the game is held arrives in the next frame. A command to the game that results from it runs in a tick, so advance the game to see its effect.

## 5. States and client time

`Game.getState` returns one of these states:

| `state` | Meaning | `Game.advance` |
|---|---|---|
| `loading` | no game is shown, for example in a menu, while a game loads or after a game was left | is pending until a game is shown, then runs its ticks |
| `held` | the shown game is held | runs its ticks |
| `running` | an advance runs, or the game follows the host time after `Game.resume` | error |
| `ended` | the shown game ended, or no game is shown and the last one had an end other than `left` (section 7), for example because it could not start | returns at once with `ticksRun` 0 and `stoppedBy` `ended` |

- Each game is held before its first tick, unless `Game.resume` was called while no game was shown. After an end the next game is held again.
- To wait in the state `loading` for a game that a menu starts, send `Game.advance`: its response arrives after the game was shown and the ticks ran.
- The state stays `ended` until the next game is shown, also in the menus after the ended game was left. To wait for the next game, repeat `Game.getState` until the state is `held`.
- While the end of a game is shown, the client time does not change. After `Game.resume` it follows the host time again, for example for the animations of a result screen.

| Situation | Client time | Keyboard and mouse input of the window |
|---|---|---|
| no game is shown | follows the host time | accepted |
| the game is held, or its end is shown | does not change | ignored |
| an advance runs | increases with each tick by the length of the tick | ignored |
| the game runs after `Game.resume` | follows the host time | accepted |

- When a held game is shown, the client time is set to the next multiple of 10 minutes.
- The ticks of a held game do not depend on the host time. The same start (map, settings, random seed) and the same requests at the same ticks give the same state hashes. `timeLimit` and `tickTimeLimit` are measured in host time; the tick at which they stop an advance can differ between runs. In a network game the commands of the other participants and the ticks at which they run can also differ.

### 5.1 Network games

Each participant of a network game is its own client. A program that controls several participants starts each client with its own control port and connects to each of them.

- A network game is held and advanced as a local one. Each client holds only itself.
- A held client receives and answers the messages of the other participants. It sends no commands for new ticks, so the other participants run only the ticks that they can run without them and then wait.
- If the commands for the next tick did not arrive yet, the advance does not stop. It waits for them without a limit, and the client time does not change meanwhile. Set `timeLimit` to end the wait: the result then has `stoppedBy` `timeLimit`, and `ticksRun` contains the ticks that ran before.
- During this wait the client can show its waiting dialog, and `Page.captureScreenshot` is answered with the next drawn frame.
- To drop a participant that does not answer, send `Game.advance` without `timeLimit`, or with one that is longer than the wait after which the game permits the drop. While the advance waits, click the button of the waiting dialog with `Input.dispatchMouseEvent` (section 6.3). `Game.departed` then reports the participant with the `kind` `dropped`, and the advance runs its remaining ticks.
- The wait for a participant is measured only while an advance waits or the game runs after `Game.resume`. While the game is held, the wait ends, and the next advance measures it from zero. Short advances with a `timeLimit` therefore do not add up to the wait that the drop requires.
- The mod defines the waiting dialog and its times. In the dialog of the engine a participant appears after 2 seconds. A connected participant can be dropped after 20 seconds, a disconnected one as soon as it appears; a disconnected one is dropped without a click after 60 seconds.
- If the other participants drop this client, its game ends with the reason `dropped` (section 7), and a running advance stops with `ended`. A held client can detect this only during its next advance.
- Send `Game.advance` with the same number of ticks to all controlled clients before you wait for a response. If only one client is advanced, it waits for the others.
- An advance runs no tick after the game of its client ended, for example because its player lost. The other participants then wait for this client. Send it `Game.quit`.
- A participant without a control port follows its host time. It waits while another participant is held, and its user can drop that participant when the game permits it.
- In a game that runs ticks before all commands arrived (rollback), the last ticks are predictions. The client corrects them when the commands arrive, also while it is held, so the state and the state hash of a tick can change. The condition of an advance and the listeners of `control.on("tick", ...)` see the predicted state, and a corrected tick is reported again.

### 5.2 Saved states

`Game.saveState` keeps the state of the held game in the memory of the client. `Game.loadState` brings the same game back to it, any number of times and in any order of the states. A saved state is no saved game: it is not written to a file and is freed when its game is left. Each state uses memory until `Game.freeState` frees it.

| After `Game.loadState` | |
|---|---|
| as at the save | the number of ticks, both state hashes, the commands that wait for the next ticks, the selection, the control groups, a command that waits for its target, the camera and the other values that the mod includes |
| dropped | the ticks that ran after the save, in a recorded replay too: a replay contains the ticks before the save and those that run after the load. Sounds and effects that did not start yet, and a drag of the mouse that is not finished |
| unchanged | the client time and the animations that follow it, such as the cursor, `desyncCount`, sounds that play, pressed keys and buttons, open menus, the listeners of `control.on` and the variables of script code |

- The same requests after a load give the same state hashes as the first time.
- A state can be saved and loaded while the game is `held`. An ended game cannot go back; save the state before the ticks that can end it.
- A replay, a network game with rollback and a game with a part that has no snapshot save no state ([mod author guide, section 2.8.3](mod-guide.md#283-state-snapshots-of-a-mods-parts)).
- In a network game without rollback, save and load on every client: hold all clients at the same tick and call `Game.saveState` on each. To go back, hold all clients at the same tick again, advance the clients that are behind first, and call `Game.loadState` with the state of the same tick on each before one of them is advanced. Commands that were on the way at the save run again on every client, and commands that were sent after it run on none.
- If only some clients load, or if they load at different ticks, the game is out of step: the clients report `Game.desynced` or wait for each other. If a participant left or was dropped after the save, the state cannot be loaded.

## 6. Methods

Parameters without "required" are optional. A method without a listed result returns an empty object.

### 6.1 `Game`

| Method | Parameters | Result |
|---|---|---|
| `Game.getState` | - | `state` (section 5); `tick`; `kind`: `local`, `replay` or `network`, absent while no game is shown; `desyncCount`: the number of events `Game.desynced` of the shown network game, absent for other games; `end`: the end as in the event `Game.ended`, absent if there is none; `engineVersion`, `modId`, `modVersion` |
| `Game.getStateHash` | - | `tick`; `stateHash` and `sharedStateHash`, each 16 hexadecimal digits in lower case, see below. Error if no game is shown |
| `Game.advance` | `ticks` (required), `until`, `timeLimit`, `tickTimeLimit` | `ticksRun`, `tick`, `stoppedBy`, `end`, `exceptionDetails` |
| `Game.hold` | - | `tick`. Holds the game and cancels an advance of any connection. If no game is shown, the next one is held. No effect after the end of a game |
| `Game.resume` | - | The game follows the host time; cancels an advance. If no game is shown, the next one is not held. After the end of a game only the client time follows the host time again |
| `Game.saveState` | - | `id`: the number of the saved state (section 5.2); `tick` |
| `Game.loadState` | `id` (required) | `tick`. Brings the held game back to the saved state |
| `Game.freeState` | `id` (required) | Frees the saved state |
| `Game.quit` | - | The client ends after the current frame; cancels an advance |

`tick` is the number of ticks that the shown game ran, or the last game while none is shown; `0` before the first game. It also counts the ticks that the game ran while it was paused by its own rules; a game time that the mod shows or provides can leave them out.

The two state hashes of `Game.getStateHash`:

| Hash | Content | Use |
|---|---|---|
| `stateHash` | the whole state of the game, including the machine state: the state that belongs to this client only, for example a selection that the mod keeps in the game | compare runs of the same client |
| `sharedStateHash` | the state of the game without the machine state | compare the clients of a network game after the same tick |

Equal states have equal hashes. If the game holds no machine state, the two hashes of a client are equal. How a mod declares machine state: [mod author guide, section 3.1.2](mod-guide.md#312-state-scopes).

Parameters of `Game.advance`:

| Parameter | Type and unit | Default |
|---|---|---|
| `ticks` | whole number of ticks, 1 to 2147483647 | required |
| `until` | JavaScript expression as text. It is evaluated after each tick, and the advance stops when its value is true. The value must not be a promise | no condition |
| `timeLimit` | milliseconds of host time, above 0. It is measured from the first frame after the request, includes the time until a game is shown and the waits of a network game (section 5.1), and is checked between two ticks | no limit |
| `tickTimeLimit` | milliseconds of host time that one tick can run, above 0; `null` for no limit | 10000 |

| `stoppedBy` | Reason |
|---|---|
| `ticks` | all ticks ran |
| `until` | the condition was true |
| `ended` | the game ended; `end` contains the end as in the event `Game.ended` |
| `timeLimit` | the time limit elapsed |
| `error` | the condition threw an error or its value was a promise; `exceptionDetails` describes the error |
| `blocked` | the game did not run a requested tick, for example while a menu pauses it. A network game waits instead (section 5.1) |
| `cancelled` | `Game.hold`, `Game.resume` or `Game.quit` stopped the advance |

- If several reasons apply after a tick, the order is `ended`, `error`, `until`, `ticks`. The condition is not evaluated before the first tick and not after a tick that ended the game.
- Only one advance can run or be pending. Another one is an error, also from another connection or from script code.
- An expression in `until` that does not compile is an error, and no tick runs.

A tick that exceeds `tickTimeLimit` is ended:

- The game ends with the reason `stalled` (section 7) and runs no further tick. If the scene of the mod keeps the client open, the advance stops with `ended`, and the state of the unfinished tick can still be read, for example with the script functions of the mod. The standard scenes of the engine do not keep the client open: `Game.ended` is sent, the advance fails with `The client closed.`, and the client ends.
- The limit applies to the ticks of the advance. A tick after `Game.resume` and the ticks of `control.press` and `control.click` have the default limit.
- A limit that no tick exceeds does not change the game or its state hashes.
- A tick is ended only in a loop of the mod that checks for the request to end it. If a tick still runs after the limit elapsed a second time, the client sends the event `Game.stopIgnored` (section 7). It handles no further request until the tick ends; a program that does not want to wait ends the process of the client.
- The mod can exclude a tick in which a debugger paused. `Game.stopIgnored` is not sent for such a tick.
- There is no limit for the listeners that run after a tick and for the work of a game while it loads.

### 6.2 `Page`

| Method | Parameters | Result |
|---|---|---|
| `Page.captureScreenshot` | `format`: only `png`, the default | `data`: the PNG file as Base64; `width`, `height` in pixels; `tick`: the ticks that the game had run when the frame was drawn |

- The screenshot shows the next drawn frame. During an advance it shows the frame after the last tick, or an earlier one while the advance waits for the other participants of a network game (section 5.1). For a screenshot of each tick, advance the game by single ticks.
- The parameters `clip` and `quality` of the Chrome DevTools Protocol are errors.
- A minimized window cannot be captured. A client with `--hidden` can.

### 6.3 `Input`

Positions are in pixels of the framebuffer, which is the size of a screenshot. The origin is the upper left corner. A position can be outside the picture.

`Input.dispatchMouseEvent` moves the pointer to the position and then handles the event:

| Parameter | Value | Default |
|---|---|---|
| `type` | `mousePressed`, `mouseReleased`, `mouseMoved` or `mouseWheel` | required |
| `x`, `y` | position in pixels | required |
| `button` | `left`, `middle`, `right`, `back` or `forward`; only for `mousePressed` and `mouseReleased` | required for these |
| `modifiers` | sum of 1 (Alt), 2 (Control), 4 (Windows or Command key) and 8 (Shift); only for `mousePressed` and `mouseReleased` | 0 |
| `deltaX`, `deltaY` | distance of the wheel in pixels, 100 for one notch, positive to the right and downwards; only for `mouseWheel` | 0 |

`Input.dispatchKeyEvent`:

| Parameter | Value | Default |
|---|---|---|
| `type` | `keyDown`, `rawKeyDown`, `keyUp` or `char` | required |
| `code`, `key` | the key (section 6.4). `key` is used if `code` is absent or unknown | one of them required, except for `char` |
| `text` | the text that the event types. `keyDown` types it after the press; without `text` no character is typed. `rawKeyDown` and `keyUp` ignore it | required for `char` |
| `modifiers` | as for the mouse event | 0 |
| `autoRepeat` | `true` for the repetition of a key that is down | `false` |

`Input.insertText` types a text without key presses. `text` is required; control characters, for example a line break, are omitted.

- A key or button stays down until its release, or until the last connection closes. A press of a key that is already down is a repetition.
- `modifiers` sets only the modifiers that the event reports. It does not press a modifier key.
- Two presses of the left, middle or right button are a double press if their interval in client time and their distance are within the limits of the client, by default 500 ms and 4 pixels. The client time does not change while the game is held, so two presses without an advance between them are a double press.
- Other parameters of the Chrome DevTools Protocol, for example `clickCount`, have no effect.

### 6.4 Key names

A key is named by the `KeyboardEvent.code` of a web browser. The names are case-sensitive.

| Group | Names |
|---|---|
| Letters and digits | `KeyA` to `KeyZ`, `Digit0` to `Digit9` |
| Function keys | `F1` to `F25` |
| Punctuation | `Space`, `Quote`, `Comma`, `Minus`, `Period`, `Slash`, `Semicolon`, `Equal`, `BracketLeft`, `Backslash`, `BracketRight`, `Backquote`, `World1`, `IntlBackslash` |
| Editing and navigation | `Escape`, `Enter`, `Tab`, `Backspace`, `Insert`, `Delete`, `ArrowLeft`, `ArrowRight`, `ArrowUp`, `ArrowDown`, `PageUp`, `PageDown`, `Home`, `End` |
| Locks and system | `CapsLock`, `ScrollLock`, `NumLock`, `PrintScreen`, `Pause`, `ContextMenu` |
| Keypad | `Numpad0` to `Numpad9`, `NumpadDecimal`, `NumpadDivide`, `NumpadMultiply`, `NumpadSubtract`, `NumpadAdd`, `NumpadEnter`, `NumpadEqual` |
| Modifiers | `ShiftLeft`, `ShiftRight`, `ControlLeft`, `ControlRight`, `AltLeft`, `AltRight`, `MetaLeft`, `MetaRight` |

A key can also be named by the character that it types without modifiers on a US keyboard, for example `q`, `1` or a space; a letter can have either case. `Shift`, `Control`, `Alt` and `Meta` name the left key.

### 6.5 `Runtime` and `Debugger`

These methods work as in the Chrome DevTools Protocol. Every other method of the two domains is an error (`-32601`).

| Domain | Methods |
|---|---|
| `Runtime` | `enable`, `disable`, `evaluate`, `callFunctionOn`, `getProperties`, `releaseObject`, `releaseObjectGroup`, `compileScript`, `getIsolateId` |
| `Debugger` | `enable`, `disable`, `getScriptSource`, `getPossibleBreakpoints` (its list is always empty), `setBreakpointByUrl`, `removeBreakpoint`, `setBreakpointsActive`, `setPauseOnExceptions`, `pause`, `resume`, `stepOver`, `stepInto`, `stepOut`, `evaluateOnCallFrame` |

`Runtime.evaluate` runs script code (section 9):

| Parameter | Value | Default |
|---|---|---|
| `expression` | the code as text | required |
| `awaitPromise` | `true` sends the response when the promise that the code returns is settled, with the value of the promise | `false` |
| `returnByValue` | `true` returns the value as JSON. A value that JSON cannot represent is an error | `false` |

- The result has `result` with `type` and, for a value, `value`. If the code throws an error or exceeds a limit, the response is still a `result`, with `exceptionDetails`; `exceptionDetails.exception.description` contains the error with its stack.
- While a breakpoint pauses script code, no other script code runs and requests of `Game`, `Page`, `Input` and the domains of a mod are not handled.

## 7. Events

`<domain>.enable` sends the events of the domain to the connection that called it, `<domain>.disable` ends this. The methods of a domain work without `enable`.

| Event | Required call | Parameters |
|---|---|---|
| `Game.ended` | `Game.enable` | `reason`, `message`, `tick`, `details` |
| `Game.desynced` | `Game.enable` | `tick`, `player`, `message`, `count` |
| `Game.departed` | `Game.enable` | `tick`, `player`, `kind`, `reason` |
| `Game.stopIgnored` | `Game.enable` | `tick`: the number of ticks that the game ran before the running one; `millis`: the time that the tick has run |
| `Page.screenshotTaken` | `Page.enable` | `name`, `data` (PNG file as Base64), `width`, `height`, `tick`; for a screenshot of `control.screenshot` |
| `Runtime.consoleAPICalled` | `Runtime.enable` | output of `console.log` and the other console functions, as in the Chrome DevTools Protocol |
| `Runtime.exceptionThrown` | `Runtime.enable` | an error in a listener of `control.on`, as in the Chrome DevTools Protocol |
| `Runtime.executionContextCreated`, `Runtime.executionContextsCleared` | `Runtime.enable` | as in the Chrome DevTools Protocol |
| `Debugger.scriptParsed`, `Debugger.paused`, `Debugger.resumed` | `Debugger.enable` | as in the Chrome DevTools Protocol |

Parameters of `Game.ended`:

| Parameter | Value |
|---|---|
| `reason` | `outcome`: the game is decided; `finished`: a replay reached its end; `error`: the game failed or could not start; `stalled`: a tick exceeded its time limit (section 6.1); `dropped`: the other participants removed this client from an undecided network game; `left`: the game was left before another end; or a reason that the mod defines |
| `message` | a readable description; can be empty |
| `tick` | the number of ticks that the game ran; `0` for a game that could not start |
| `details` | an object with texts, numbers and booleans. A decided game with a local player has `result`: `victory`, `defeat` or `draw`. A game with the reason `stalled` has `millis`: the time limit. The mod can add values |

`Game.ended` is sent once per game, and again when a replay that went back before its end ends again. It is sent before the response to the advance that it stopped. The outcome of a network game is sent when the game is left, when the other participants drop this client, or earlier if the mod ends the game when it is decided.

Parameters of `Game.desynced` and `Game.departed`, the events of a network game:

| Event | Parameter | Value |
|---|---|---|
| `Game.desynced` | `tick` | the number of ticks that the game of this client ran when it found the difference |
| `Game.desynced` | `message` | a readable description with the tick whose states differ and the hashes |
| `Game.desynced` | `count` | the number of these events in this game, this one included; the same value as `desyncCount` of `Game.getState` |
| `Game.departed` | `tick` | the number of ticks that the game ran before the departure |
| `Game.departed` | `kind` | `left`: the participant left the game; `dropped`: the other participants removed it |
| `Game.departed` | `reason` | a number: `0` for none, `1` for leaving the game, other values defined by the mod. The participant sends it when it leaves; for a dropped participant the mod can set a value of its own |
| both | `player` | the number of the player, `0` for the first, whose state differs or who departed; absent if the participant is no player or is not known |

- `Game.desynced` is sent for each difference that the client detects, not only for the first, and only for ticks whose commands are complete. The game continues unless the mod ends it.
- `Game.departed` is sent once per participant, but not for the client itself.
- Both are sent before the response to the advance during which they occurred, and before its condition is evaluated. What happens while a client is held can be reported only during its next advance.

`Game.stopIgnored` is sent at most once per tick, while the tick runs. `control.on` does not receive it, because its listeners do not run during a tick.

## 8. Errors

| Code | Message | Cause |
|---|---|---|
| -32602 | `'ticks' must be ...` | a parameter is missing or has a wrong type or value |
| -32601 | `'Game.start' wasn't found` | unknown method |
| -32000 | `Another advance is not done yet.` | an advance runs or is pending |
| -32000 | `The game is not held.` | `Game.advance` after `Game.resume`, also before a game is shown; `Game.saveState` or `Game.loadState` while the game is not held |
| -32000 | `No game is shown.` | `Game.getStateHash`, `Game.saveState` or `Game.loadState` without a game |
| -32000 | `The game ended.` | `Game.saveState` or `Game.loadState` after the end of the game |
| -32000 | `There is no saved state 3.`, `The saved state 3 was freed or its game was left.` | `Game.loadState` or `Game.freeState` with an unknown `id` or after the state was freed |
| -32000 | `... cannot save a state.`, `The part ... cannot write or read its state in this game.` | `Game.saveState` in a game that cannot save a state (section 5.2) |
| -32000 | `A participant left the game after the state was saved.` | `Game.loadState` after a departure |
| -32000 | `The window is minimized.` | `Page.captureScreenshot` with a minimized window |
| -32000 | `The picture was not captured: ...` | the frame could not be read or encoded |
| -32000 | `No script machine is attached.` | `until` without the script runtime (section 9.3) |
| -32000 | `The operation failed: ...` | an unexpected error of the client; the log contains the details |
| -32000 | `The client closed.`, `The inspector stopped.` | the client ended before the request was complete |

- Other messages with -32000 come from the script code, for example the syntax error of `until`, from the domains `Runtime` and `Debugger`, or from the domains of a mod.
- An advance that is refused with an error runs no tick. An advance that ends with `The client closed.` can have run ticks.

## 9. Script code

`Runtime.evaluate` runs JavaScript in a script machine inside the client. Script code can run after each tick without a request per tick. It is separate from the game: saved games, replays and state hashes do not contain it. The script machine has no timers (`setTimeout`), modules, files or network. It can access the client only through `control` and the functions of the mod.

### 9.1 The object `control`

These functions return their value directly:

| Function | Result |
|---|---|
| `control.getState()` | the result of `Game.getState` |
| `control.getTick()` | the number of ticks, as `getState().tick` |
| `control.getStateHash()` | the state hash as text (section 6.1); throws an error if no game is shown |
| `control.getSharedStateHash()` | the shared state hash as text (section 6.1); throws an error if no game is shown |
| `control.on(event, listener)` | adds a listener and returns a function that removes it |

These functions return a promise:

| Function | Effect and value of the promise |
|---|---|
| `control.advance(ticks, options)` | as `Game.advance`. `options` is a function, the condition, or `{until, timeLimit, tickTimeLimit}` with the function `until`. Value: the result of `Game.advance`. An error of the condition rejects the promise |
| `control.hold()`, `control.resume()`, `control.quit()` | as the methods of `Game`; `hold` returns `{tick}` |
| `control.saveState()` | as `Game.saveState`. Value: the saved state `{id, tick}` |
| `control.loadState(state)`, `control.freeState(state)` | as the methods of `Game`, with a value of `saveState`; `loadState` returns `{tick}` |
| `control.press(key, {modifiers, ticks})` | presses a key and releases it after `ticks` ticks, by default 2 |
| `control.click(x, y, {button, modifiers, ticks})` | moves the pointer, presses a button, by default `"left"`, and releases it after `ticks` ticks, by default 2 |
| `control.pressKey(key, {modifiers})`, `control.releaseKey(key, {modifiers})` | a single key event |
| `control.pressButton(x, y, {button, modifiers})`, `control.releaseButton(x, y, {button, modifiers})` | a single button event |
| `control.movePointer(x, y)` | moves the pointer |
| `control.scroll(x, y, deltaX, deltaY)` | moves the pointer and scrolls; units as in section 6.3 |
| `control.typeText(text)` | as `Input.insertText` |
| `control.screenshot(name)` | captures a screenshot and sends it as the event `Page.screenshotTaken`. Value: `{width, height, tick}`, without the picture |

- `press` and `click` advance a held game by their ticks; the value is the result of this advance. If no game is held, they count frames of the client in place of ticks, and the value is `undefined`. The promise is rejected if an advance runs or is pending, including the advance of another `press` or `click`, and with `The press was cancelled.` if `hold`, `resume` or `quit` cancels the operation.
- `press` and `pressKey` type the character of the key unless `modifiers` contains `"control"` or `"alt"`; `"shift"` changes a letter to upper case.
- Keys are named as in section 6.4, buttons as in section 6.3. `modifiers` is an array of `"shift"`, `"control"`, `"alt"`, `"meta"` (the Windows or Command key), `"capsLock"` and `"numLock"`.
- Operations start at the start of a frame in the order of their calls, never while script code runs.
- An invalid argument rejects the promise with a `TypeError` or `RangeError`.

| Event of `control.on` | Arguments of the listener | Time |
|---|---|---|
| `"tick"` | the number of ticks | after each tick, before the condition of an advance, also after `resume`. A tick that a replay repeats, that a network game corrects or that runs again after `loadState` is reported again |
| `"ended"` | the parameters of `Game.ended` | as `Game.ended` |
| `"desynced"` | the parameters of `Game.desynced` | for each difference, before the condition of an advance |
| `"departed"` | the parameters of `Game.departed` | once per participant, before the condition of an advance |
| event of the mod | defined by the mod | defined by the mod |

The TypeScript declarations of `control` are in the file `org/fogofwarlabs/sc4j/engine/app/control/control.d.ts` of the engine jar.

### 9.2 Rules for script code

```js
(async () => {
    let ticks = 0;
    control.on("tick", tick => { ticks = tick; });
    await control.click(400, 300);
    const result = await control.advance(1000, () => ticks >= 500);
    await control.screenshot("tick-500");
    return result;
})()
```

- Send code that calls an async function with `awaitPromise: true`, and with `returnByValue: true` to receive the value as JSON. Without `awaitPromise` an error of the function is not reported.
- To run a file with `await` outside of a function, send `(async () => {`, the file, a line break and `})()` as one text. Without a line break before the file, the line numbers in errors are those of the file.
- Names declared with `var` and `function` are visible to later evaluations and to `until`, also in the next game, until code exceeds a limit. Names declared with `let`, `const` and `class` are visible only in their own evaluation. Properties of `globalThis` stay until the client ends.
- `console.log`, `console.info`, `console.debug`, `console.warn`, `console.error`, `console.assert` and `console.trace` send at most 10,000 characters per call to the connections that called `Runtime.enable`. The output is not in the log of the client.

### 9.3 Limits

| Limit | Default | Effect when exceeded |
|---|---|---|
| steps of one call (an evaluation, an event, a condition) | 5,000,000 | the call ends with an error |
| memory of the script machine | 64 MiB | the call ends with an error |

- The mod can set other limits.
- If a listener exceeds a limit, all listeners of this event are removed, and a line in the console output reports it.
- If code after an `await` exceeds a limit, all pending requests with `awaitPromise` get this error.
- If the script runtime is not available, the client logs a warning. The methods of `Game`, `Page` and `Input` work, `until` is an error, and `Runtime.evaluate` returns `exceptionDetails`.

## 10. Connections

- Several programs can be connected at the same time. All of them control the same client and use the same script machine. Chrome and Edge DevTools can connect too, with the address in the property `devtoolsFrontendUrl` of `http://127.0.0.1:<port>/json/list`.
- When a connection closes, the advance that it requested stops and the game stays held. Its pending requests get no response.
- When the last connection closes, the operations of script code stop too, and the client releases all keys and buttons that were pressed through the port. The client continues to run, and a program can connect again to the same address.
- Read the messages of the connection continuously. If a program reads too slowly, the oldest lines of the console output are dropped above 5,000 queued lines and replaced by one line with their number. Above 10,000 other queued messages the client closes the connection.

## 11. Security

- The port listens only on `127.0.0.1`, so only programs on the same computer can connect. It has no password: any program of the computer that connects can run script code in the client and use the domains of the mod. Open the port only for a run that a program controls.
- The port refuses a web page of another host (`Origin`) and a request with another host name (`Host`) with the HTTP status 403. A program that sends the header `Origin` must send `http://127.0.0.1` or `http://localhost`; without the header it can connect.

## 12. Not available

- Methods to start or leave a game, to load a map or to choose a menu entry. Use the command line, the input of section 6.3 or the domains and script functions of the mod.
- The content of the game, for example units or resources. A mod can provide it with its own domains and script functions.
- Recording of sound and video.

## 13. Examples

### 13.1 Play a replay

The program plays a replay to its end without a window, prints the state hash of the last tick and saves a screenshot. It requires Node 22 or later and no packages. The mod must play replays (`--replay`).

```
node play-replay.mjs <install>\runtime\bin\sc4j-runtime.bat <install>\mods\my-mod.jar my-replay.sc4r
```

```js
import {spawn} from "node:child_process";
import {writeFile} from "node:fs/promises";
import {createInterface} from "node:readline";

const ADDRESS_PREFIX = "SC4J control: ";

function startClient(commandLine) {
    const child = spawn(commandLine, {shell: true, stdio: ["ignore", "pipe", "inherit"]});
    const exitCode = new Promise((resolve, reject) => {
        child.once("error", reject);
        child.once("exit", resolve);
    });
    const address = new Promise((resolve, reject) => {
        createInterface({input: child.stdout}).on("line", line => {
            if (line.startsWith(ADDRESS_PREFIX)) {
                resolve(line.slice(ADDRESS_PREFIX.length));
            }
        });
        exitCode.then(code => reject(new Error(`The client ended with exit code ${code}.`)), reject);
    });

    return {address, exitCode};
}

async function connect(address, onEvent) {
    const socket = new WebSocket(address);
    const requests = new Map();
    let lastId = 0;

    await new Promise((resolve, reject) => {
        socket.onopen = resolve;
        socket.onerror = () => reject(new Error(`No connection to ${address}.`));
    });

    socket.onmessage = event => {
        const message = JSON.parse(event.data);

        if (message.id === undefined) {
            onEvent(message.method, message.params);
            return;
        }

        const request = requests.get(message.id);
        requests.delete(message.id);

        if (message.error) {
            request.reject(new Error(`${request.method}: ${message.error.message} (${message.error.code})`));
        } else {
            request.resolve(message.result);
        }
    };
    socket.onclose = () => {
        for (const request of requests.values()) {
            request.reject(new Error(`${request.method}: the connection closed.`));
        }
        requests.clear();
    };

    return (method, params = {}) => new Promise((resolve, reject) => {
        if (socket.readyState !== WebSocket.OPEN) {
            reject(new Error(`${method}: the connection is closed.`));
            return;
        }

        const id = ++lastId;
        requests.set(id, {method, resolve, reject});
        socket.send(JSON.stringify({id, method, params}));
    });
}

const [runtime, mod, replay] = process.argv.slice(2);
const client = startClient(`"${runtime}" --mod "${mod}" --replay "${replay}" --control 0 --hidden`);
const call = await connect(await client.address, (method, params) => console.log(method, params));

try {
    await call("Game.enable");

    let result;

    do {
        result = await call("Game.advance", {ticks: 1000, timeLimit: 60000});
        console.log(`tick ${result.tick}`);
    } while (result.stoppedBy === "ticks");

    if (result.stoppedBy !== "ended" || result.end.reason !== "finished") {
        throw new Error(`Stopped by ${result.stoppedBy} at tick ${result.tick}: ${result.end?.message ?? ""}`);
    }

    const {tick, stateHash} = await call("Game.getStateHash");
    const picture = await call("Page.captureScreenshot");

    console.log(`state hash of tick ${tick}: ${stateHash}`);
    await writeFile("last-tick.png", Buffer.from(picture.data, "base64"));
} finally {
    await call("Game.quit").catch(error => console.error(error.message));
}

console.log(`exit code ${await client.exitCode}`);
```

- `startClient` reads the standard output until the end of the client. The standard error goes to that of the program. The command line is one text for the shell, since Node starts a `.bat` file only through a shell.
- `finally` ends the client also after an error; the client would otherwise continue to run without a connection.
- `timeLimit` stops an advance that runs for longer than 60 seconds, or that is pending since the replay shows no game. The program treats this as an error.
- If the mod requires a permission, add `--allow` to the command line (section 2).

### 13.2 Two clients in one network game

The program starts two clients, runs their network game in steps of 100 ticks and compares the shared state hashes after each step. It uses `startClient` and `connect` of section 13.1.

```js
const TICKS = 100;
const TIME_LIMIT = 30000;

const [runtime, mod] = process.argv.slice(2);
const clients = ["host", "guest"].map(name => startClient(`"${runtime}" --mod "${mod}" --storage "${name}" --control 0 --hidden`));
const calls = await Promise.all(clients.map(async client => connect(await client.address, (method, params) => console.log(method, params))));
const callAll = (method, params) => Promise.all(calls.map(call => call(method, params)));

try {
    await callAll("Game.enable");
    await startNetworkGame(calls);

    for (let tick = TICKS; tick <= 1000; tick += TICKS) {
        const results = await callAll("Game.advance", {ticks: TICKS, timeLimit: TIME_LIMIT});
        const [first, second] = await callAll("Game.getStateHash");

        console.log(results.map(result => result.stoppedBy), first.tick, first.sharedStateHash === second.sharedStateHash);
    }
} finally {
    await Promise.allSettled(calls.map(call => call("Game.quit")));
}
```

- `startNetworkGame` is a function of the program that opens a room with the first client, joins it with the second one and starts the game, with the input of section 6.3 or with the domains and script functions of the mod. If the mod uses the scenes of the engine, a client also joins a room on start with `--join <host:port>` (section 2).
- `--storage` gives each client its own folder for replays and saved games.
- The hashes of a rollback game can differ at the last ticks (section 5.1).
