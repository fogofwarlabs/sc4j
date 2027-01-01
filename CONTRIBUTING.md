# Contributing to SC4J

**English** | [한국어](CONTRIBUTING.ko.md)

Run the commands as in the [README](README.md#quick-start).

## Setup

- JDK 25; Gradle 9.1.0 through the wrapper.
- IntelliJ IDEA: open the repository root, import the Gradle build, and set the project SDK and the Gradle JVM (Settings, Build Tools, Gradle) to JDK 25.

## Repository layout

| Path | Contents |
|---|---|
| `sc4j-base` | exceptions, logging, work service, binary, JSON and text helpers, files and permissions, session identity |
| `sc4j-install` | install layout, files of each owner (mod, launcher, Beacon.Link, translation), installation records |
| `sc4j-mod-manifest` | mod manifest `sc4j-mod.json`, settings, versions, release status |
| `sc4j-mod-check` | the check of a mod's class files before any of them loads: what the JDK, the engine and the marks open to mods |
| `sc4j-engine-core` | fixed-point math, players |
| `sc4j-engine-asset` | resource models, typed resource provider, standard data pack resources |
| `sc4j-engine-sim` | game, units, state hash and snapshots, terrain, map grid, content, default systems, orders, commands, computer players, triggers, pack content, maps, lockstep and rollback, replays, saved games |
| `sc4j-net` | network layer without the simulation: datagram links and ports, local network, rooms, sockets of a mod's own, room key tag, reliable stream, payload transfer, room directory |
| `sc4j-net-nat` | port mapping (PCP, NAT-PMP, UPnP), the check of the inbound firewall rules and the request to allow a program |
| `sc4j-engine-net` | network game layer: lockstep transport, room and lobby, headless network game |
| `sc4j-engine-client` | platform contracts, headless platform, host, scenes, input, render API, projections, UI toolkit, HUD, console, camera, world view, audio, video |
| `sc4j-engine-client-lwjgl` | desktop platform: GLFW, OpenGL, OpenAL, Ogg Vorbis |
| `sc4j-engine-client-ffmpeg` | FFmpeg video decoder |
| `sc4j-engine-script` | script host: QuickJS built to WebAssembly, run on wasmtime |
| `sc4j-engine` | the mod API and the client application that mods compile against |
| `sc4j-runtime` | runs one mod jar, in a window or headless |
| `sc4j-launcher` | the launcher (JavaFX) |
| `sc4j-runtime-link` | the runtime process contract (`RuntimeArguments`, `RuntimeExitCode`) and the local channel between the launcher and its runtimes: token, frames, named services |
| `sc4j-translate` | the translation contract that mods see: translator, request with its context (text kind, description, glossary), translation, status |
| `sc4j-translate-service` | chat translation: model presets and their download, the Index-Translate-2B preset (llama.cpp through llama-java, GPU or CPU), the NLLB presets (SentencePiece, CTranslate2), the fastText language identifier, the service and its cache |
| `sc4j-translate-link` | the translation service on the launcher link: the launcher's service for its runtimes, the runtime's translator that sends to it |
| `sc4j-catalog` | published data: GitHub releases, the check for a newer release, the mod catalog; used by the launcher and the runtime |
| `sc4j-beaconlink-protocol`, `-peer`, `-node`, `sc4j-beaconlink` | Beacon.Link wire protocol, peer library, headless node, client |
| `sc4j-beaconlink-api`, `sc4j-beaconlink-chat` | Beacon.Link and community interfaces; channel chat and community texts (no simulation) |
| [`build-logic/`](build-logic/) | build conventions and the mod Gradle plugin |
| [`mods/example/`](mods/example/) | the example mod on the engine's default client |
| [`mods/example-client/`](mods/example-client/) | the example mod with its own client |
| [`tools/`](tools/) | `api-check` (API listings, marks of members that reach outside), `layer-check` (package layers), `determinism-check` (a mod's games compared across runtime processes), `windows-manifest` (UTF-8 code page of the Windows programs) |
| [`docs/`](docs/README.md) | guides and references |
| [`licenses/`](licenses/) | third-party licence texts |

## Build and test

| Command | Runs |
|---|---|
| `.\gradlew.bat build` | compile, unit tests (`test`) and `check`: API listings, the marks for mods (`checkOutside`), package layers (`layerCheck`), determinism checks, the example mod's games across runtime processes (`determinismCheck`), mod name check |
| `.\gradlew.bat :sc4j-engine-sim:test` | the tests of one module |
| `.\gradlew.bat :mods:example:test --tests org.fogofwarlabs.sc4j.example.ExampleModTest` | one test class |
| `.\gradlew.bat :sc4j-runtime:distributionTest` | builds and unpacks the user package and starts its runtime headless |
| `.\gradlew.bat :sc4j-beaconlink:simulationTest` | Beacon.Link simulations on the in-memory network, up to about a thousand peers (seconds to minutes each) |
| `.\gradlew.bat :sc4j-engine-script:wasmtimeTest :sc4j-engine-script:precompiledTest :sc4j-engine:wasmtimeTest` | the script host tests and the script tests of the client control on wasmtime |

The OpenGL and GLFW checks of `sc4j-engine-client-lwjgl` open a hidden window while the Gradle property `sc4j.render.smoke` is `true` (the default in `gradle.properties`). `-Psc4j.render.smoke=false` turns them off; on macOS they are always off.

The script host tests need the extracted wasmtime 50.0.3 C API release archive of this platform. The Gradle property `sc4j.wasmtime.dir` or the environment variable `SC4J_WASMTIME_DIR` names its folder. `test` and `check` do not run these tests, and they fail without the folder.

Without the wasmtime folder, the runtime of this build gets no wasmtime library in `lib/natives` and the mod plugin stages no script natives, so scripts do not run.

The QuickJS builds `quickjs.wasm` and `quickjs-debug.wasm` are checked in. `:sc4j-engine-script:updateQuickJsWasm` rebuilds them from `sc4j-engine-script/src/main/c`, and `:sc4j-engine-script:checkQuickJsWasm` checks that a build gives the same bytes. Both need wasi-sdk 34, named by the Gradle property `sc4j.wasiSdk.dir` or the environment variable `WASI_SDK_PATH`.

## Code style

Follow the surrounding code and these rules.

- Four spaces, no tabs. Lines up to about 150 columns; break long argument lists by meaning.
- `throws` starts on the line of the closing `)`.
- Braces on every `if`, `else`, `for`, `while` and `do` body.
- Blank lines separate groups of fields and statements. Simple assignments in a row align their `=`.
- Member order: constants, static fields, nested types, static initializers, static methods, instance fields, constructors, instance methods.
- Keep a file's line endings.
- Full words (`index`, `packetLength`); IDs are `Id` (`getId`).
- Methods start with a verb: `get`, `find`, `read`; `set`; `is`, `has`, `can`; `create`, `of`, `from`, `parse`. Opposites match (`readPacket`, `writePacket`).
- Meaningful numbers are `static final` constants or enums; plain `0`, `1` and `-1` may stay.
- Implementation classes are `final` unless meant to be extended. Helpers are `final` `*Utils` classes with a private constructor.
- No `record` types; data classes have explicit getters.
- Instance fields are set in the constructor and read through `this.`.
- Local variables have explicit types (no `var`).
- Every reference field, parameter and return value is `@NotNull` or `@Nullable` (JetBrains annotations).
- New exceptions come from `org.fogofwarlabs.sc4j.base.exception.Exceptions` with indexed placeholders: `throw Exceptions.newIllegalStateException("Invalid frame index: {0}", index);`
- Every public class and every public API method and constructor has Javadoc; `javadoc` runs without warnings.
- Javadoc and comments are in English. Summaries start with a third-person verb (`Creates`, `Returns`). Use `{@code}` and `{@link}`, not Markdown.
- Javadoc tags come in the order `@param`, `@return`, `@throws`, one line each. Descriptions start in lower case without a final period; `@throws` says `if ...`.
- Comments say what non-obvious code does, not the history of a change.
- Engine modules name no mod. The mods in `mods/` name no other game.
- Simulation code is deterministic ([determinism](docs/mod-guide.md#31-determinism-shared-and-local-state) in the mod author guide).
- A public member that reaches files, the network, other programs or native code is marked `@OpenToMods` or `@ClosedToMods` ([API policy](docs/api-policy.md#22-elements-closed-to-mods)).
- Test classes are `<Subject>Test`. Test methods have `snake_case` names that say what they check.

## Commits and pull requests

- One topic per commit.
- The subject is a short imperative English sentence with identifiers in backticks (``Fix `ReplayReader` for empty files``). A body, when needed, lists the parts as `* ` lines.
- A version change is ``Bump version to `X.Y.Z` ``.
- Pull requests go into `develop` and are squash-merged; the pull request title is the commit subject.
- `.\gradlew.bat build` passes before a pull request. Name the tests you ran.
- An API change commits its regenerated `.api` files and states its version effect in the commit message ([API policy](docs/api-policy.md#6-updating-the-listings)).
- Behavior changes come with tests.
- Commit no build output, local paths or game data.
- New assets need a licence that allows redistribution in a mod. Put the licence files and a notice next to them and add an entry to [NOTICE](NOTICE).
- CI runs the tests, the determinism check and the mod name check on Windows, Linux and macOS, on Linux also the API checks, the checks of the marks and the package layers, the Javadoc, the simulation determinism check and the mod plugin tests, and checks the QuickJS build on Windows and Linux for every pull request into `main` or `develop`. A merge needs the check `test` to pass.

## Releases

- `develop` holds the version `X.Y.Z-SNAPSHOT`. Each push to `develop` publishes a snapshot to the Central Portal.
- A release sets `version=X.Y.Z` in `gradle.properties` on `develop` and opens a pull request from `develop` into `main` titled ``Release version `X.Y.Z` ``, merged with a merge commit.
- Each push to `main` publishes the release to Maven Central and creates the tag and GitHub release `vX.Y.Z` with the user package of each platform and its `.sha256` file.
- After the release workflow, upload `SC4J-X.Y.Z-windows-x64.zip` to the GitHub release `vX.Y.Z` a second time as `SC4J-X.Y.Z.zip` by hand; the workflow does not upload it.
- `main` takes only a release version whose tag does not exist yet.

## Licence of contributions

Unless you state otherwise, a contribution is licensed under the [Apache License 2.0](LICENSE) (section 5).
