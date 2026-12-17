# SC4J engine API policy

**English** | [한국어](api-policy.ko.md)

What the engine API is, how its version changes and what stays compatible. Summary for mod authors: [mod author guide, section 4.7](mod-guide.md#47-api-and-versions).

## 1. What the API is

The API is every `public` or `protected` class, interface, constructor, method and field (constant values included) of the main classes of the modules in section 1.1, without the internal elements of section 2, and the published test fixtures of section 1.2.

The Javadoc of an API element is part of its contract. Every API element has Javadoc, and `javadoc` runs without warnings; the build fails on a javadoc warning.

### 1.1 Modules

| Module | Contents | Listing |
|---|---|---|
| `sc4j-base` | exceptions, logging, binary, file, JSON and text helpers, versions, session identity, work services and threads, the frozen slot table of registries | `sc4j-base/api/sc4j-base.api` |
| `sc4j-install` | install layout, files of a mod, of the launcher, of Beacon.Link and of translation, development install, installation records | `sc4j-install/api/sc4j-install.api` |
| `sc4j-mod-manifest` | mod manifest `sc4j-mod.json`, validation, typed settings (`SettingDefinition<T>`, `SettingKey<T>`, `SettingsSchema`, `SettingValues`) and the engine settings, engine API version | `sc4j-mod-manifest/api/sc4j-mod-manifest.api` |
| `sc4j-engine-core` | fixed-point and integer math, players and player sets | `sc4j-engine-core/api/sc4j-engine-core.api` |
| `sc4j-engine-asset` | resource models (graphics, audio, text), typed resource provider (`ResourceType<T>`, `ResourceLoader<T>`, `ResourceProvider`), standard data pack resources (`PackSource`, `PackManifest`, `PackAssets`) | `sc4j-engine-asset/api/sc4j-engine-asset.api` |
| `sc4j-engine-sim` | game, units and their lifecycle, player relations and game outcome, entity pools and columns, state hash and snapshots, terrain, map grid, default systems, content identities, ids and registries, content tables, animation programs, orders, commands, computer players, triggers, pack content and animation reader, maps, lockstep, network sessions, rollback and timeline, replays, saved games | `sc4j-engine-sim/api/sc4j-engine-sim.api` |
| `sc4j-net` | network layer without the simulation: datagram links and ports, game network contract, local network, room key tag, reliable stream, payload transfer, room directory | `sc4j-net/api/sc4j-net.api` |
| `sc4j-net-nat` | port mapping (PCP, NAT-PMP, UPnP) and the inbound firewall check | `sc4j-net-nat/api/sc4j-net-nat.api` |
| `sc4j-runtime-link` | runtime command line and exit codes, launcher link between the launcher and its runtimes | `sc4j-runtime-link/api/sc4j-runtime-link.api` |
| `sc4j-beaconlink-api` | Beacon.Link interfaces (sessions, rooms, channels, overlay network and room directory) and community interfaces | `sc4j-beaconlink-api/api/sc4j-beaconlink-api.api` |
| `sc4j-beaconlink-chat` | channel chat presenter and community texts by text key (`CommunityText`) with their catalog | `sc4j-beaconlink-chat/api/sc4j-beaconlink-chat.api` |
| `sc4j-engine-net` | network game layer: lockstep transport, room model and lobby, headless network game | `sc4j-engine-net/api/sc4j-engine-net.api` |
| `sc4j-engine-client` | client platform contracts and the headless platform, host, scenes, input, render API, projections, text, UI toolkit (widgets, layers, themes, dialog definitions), HUD, command card, console, cursors, camera, world view, audio, video | `sc4j-engine-client/api/sc4j-engine-client.api` |
| `sc4j-engine-client-lwjgl` | desktop client platform `LwjglPlatform` (GLFW, OpenGL, OpenAL, Ogg Vorbis, Windows extras); its implementations are internal | `sc4j-engine-client-lwjgl/api/sc4j-engine-client-lwjgl.api` |
| `sc4j-engine-client-ffmpeg` | FFmpeg video decoder `FfmpegVideoDecoder` | `sc4j-engine-client-ffmpeg/api/sc4j-engine-client-ffmpeg.api` |
| `sc4j-engine-script` | script host (QuickJS built to WebAssembly) and its inspector; its wasmtime binding is internal | `sc4j-engine-script/api/sc4j-engine-script.api` |
| `sc4j-engine` | mod API (`engine.mod`), mod host (`engine.mod.host`), default headless tasks (`engine.mod.task`), mod identity (`engine.mod.identity`), client shell and stored game lists (`engine.app`), settings forms (`engine.app.form`), engine default client and scenes (`engine.app.scene`), lobby parts without widgets (`engine.app.lobby`) | `sc4j-engine/api/sc4j-engine.api` |
| `sc4j-catalog` | GitHub releases, release versions, the check for a newer release, the mod catalog | `sc4j-catalog/api/sc4j-catalog.api` |
| `sc4j-translate` | translation contract of `ModContext.getTranslator()`: translator, request, context and glossary entry, translation, status, priority | `sc4j-translate/api/sc4j-translate.api` |

A mod compiles against every module of this table except `sc4j-net-nat`, `sc4j-runtime-link`, `sc4j-engine-client-lwjgl` and `sc4j-engine-client-ffmpeg`: the mod plugin adds `sc4j-engine` and `sc4j-catalog`, which expose the rest ([mod author guide, section 4.2](mod-guide.md#42-mod-plugin-tasks-and-settings)).

The runtime loads the packages of every module of this table only from itself, so a mod jar cannot replace or extend their classes (`ModClassLoader`).

### 1.2 Published test fixtures

A mod's tests use them with `testImplementation testFixtures('org.fogofwarlabs.sc4j:<module>:<version>')`. The listing of a module's test fixtures is `<module>/api/<module>-test-fixtures.api`.

| Module | Test fixtures |
|---|---|
| `sc4j-base` | `DirectWorkService`, `ThreadCreationCheck` |
| `sc4j-install` | `FakeInstallationRecords` |
| `sc4j-mod-manifest` | `TestJarUtils` |
| `sc4j-net` | `LossyDatagramEndpoint`, `ManualNetworkClock` |
| `sc4j-net-nat` | `GatewayScenario` |
| `sc4j-beaconlink-api` | `RecordingBeaconLink`, `RecordingCommunitySession` |
| `sc4j-beaconlink-protocol` | `ManualProtocolClock` |
| `sc4j-beaconlink` | `ClientScenario` and the loopback NAT emulator (`LoopbackNat`, `LoopbackHosts`, `NatEndpoint`, `NatType`) |
| `sc4j-engine` | `TestModHost` |

Of `sc4j-beaconlink-protocol` and `sc4j-beaconlink` only the test fixtures are API. Other modules publish no test fixtures.

### 1.3 Listings

A listing is the `javap -protected -constants` output of the compiled classes, one block per class, with classes and members sorted.

| Property | Rule |
|---|---|
| Listed classes | a `public` or `protected` class whose enclosing classes are all `public` or `protected`, and not internal (section 2) |
| Order | declaration order does not change the listing |
| Bridge methods | appear in the listing |
| Annotations | do not appear; a nullability change is a contract change that only review catches (section 3.2) |

## 2. Internal elements

An internal element is public for the engine's modules and the runtime but is not API: it may change or disappear in any version. It carries the JetBrains annotation `@ApiStatus.Internal`, and the `package-info` of an internal package says that it is internal.

| Package | Role | What mods use instead |
|---|---|---|
| `org.fogofwarlabs.sc4j.engine.client.lwjgl.gl` | OpenGL graphics device | `engine.client.render`: `HostWindow.getGraphicsDevice()` creates canvases, textures, render targets, shader programs, vertex buffers and passes |
| `org.fogofwarlabs.sc4j.engine.client.lwjgl.openal` | OpenAL audio device | `engine.client.audio`: `ClientPlatform.openAudio()` |
| `org.fogofwarlabs.sc4j.engine.client.lwjgl.glfw` | GLFW host, windows, input, cursors, gamma control, Windows input method | the `engine.client.host` interfaces (`ClientPlatform.createHost()`, `HostWindow`, `WindowInput`) and value types |
| `org.fogofwarlabs.sc4j.engine.client.lwjgl.stb` | Ogg Vorbis decoder | `ClientPlatform.getSoundDecoder()` |
| `org.fogofwarlabs.sc4j.engine.client.lwjgl.windows` | Windows extras | `PlatformExtras.findTickClock()`, `PlatformExtras.findPointerSpeed()` |
| `org.fogofwarlabs.sc4j.engine.script.wasmtime` | wasmtime binding over the Java FFM API | the script host of `engine.script` |

| Annotated element | Covers | Listing |
|---|---|---|
| `package-info` | the classes of that package, not its subpackages | left out |
| class | the class and its nested classes | left out |
| constructor or method | that member | stays in the listing |

`apiDump` and `apiCheck` read the annotation from the compiled classes, so adding or removing it changes the listing. The table above and the package's `package-info` change in the same commit. The build does not stop a mod from using an internal element.

## 3. Versions

### 3.1 The SC4J version and the engine API version

The SC4J version (`version` in `gradle.properties`, `Sc4jVersion.CURRENT` in `sc4j-base`) is a semantic version `MAJOR.MINOR.PATCH`. Section 3.2 says which part a change raises.

The engine API version (`EngineVersion.CURRENT` in `sc4j-mod-manifest`) is `MAJOR.MINOR` of the SC4J version: `1.2.3` and `1.2.0-SNAPSHOT` both give `1.2`. The mod plugin writes it into the `engine` field of a mod's `sc4j-mod.json`.

The launcher and the mod host run a mod only when the engine API version of the runtime supports the mod's `engine` (`EngineVersion.supports`):

| Runtime | Runs mods built for |
|---|---|
| `0.N` | `0.N` only |
| `M.N`, `M` at least 1 | `M.0` to `M.N` |

### 3.2 What changes which number

| Change | Part of the SC4J version to raise |
|---|---|
| A listing line removed or changed incompatibly: a class, member or constructor removed or renamed; a parameter, return or field type changed; access narrowed; `final`, `abstract` or `static` changed where mod code can tell; an abstract method added to a type mods implement or extend; a checked exception added; a constant value changed | major |
| A documented contract changed without a listing change: return or accepted values, throw conditions, threading or lifecycle rules, nullability narrowed for input or widened for output | major |
| A simulation result changed for the same inputs (section 4) | at least minor |
| Additions only: class, member, constructor, default method, enum constant (where mods do not switch over it exhaustively), a compatible contract widening | minor |
| A deprecation (section 3.3) | minor |
| No listing or contract change (implementation, performance, internal elements) | patch |

A changed listing line shows as one line removed and one added. Decide by this table, not by the diff shape.

### 3.3 Deprecation

A minor release adds `@Deprecated` and a Javadoc `@deprecated` tag that names the replacement. `forRemoval = true` marks an element that a later major release removes. A deprecated element stays for at least one minor release and is removed only in a major release.

### 3.4 Before 1.0

The SC4J version is 0.x and the engine API version `0.MINOR`. At 0.x nothing is stable: an incompatible change may happen without a version change and shows as an `.api` diff. Section 3.1 applies; sections 3.2 and 3.3 apply in full from 1.0.

## 4. Determinism, replays and saved games

A change of simulation results breaks network games and replays even without an API change, so it raises at least the minor version.

The session identity (`SessionIdentity`; of a mod's run `ModIdentity`) has these parts: engine API version, mod id, mod version, digest of the mod's content, digest of the identity data the mod adds. Machines with different identities refuse each other in a lobby and in a Beacon.Link room.

| File | Extension | Magic | Loads when |
|---|---|---|---|
| Engine replay | `.sc4r` | `SC4R` | the identity is equal |
| Engine saved game | `.sc4s` | `SC4S` | the identity is equal |

Replays and saved games are not compatible across engine API versions.

The script host (`sc4j-engine-script`) is part of the simulation. The steps, fuel, memory and state hash of a script machine depend on:

- the QuickJS build `quickjs.wasm` and `quickjs-debug.wasm`: the quickjs-ng sources, `quickjs-ng.patch`, `sc4j-host.c` (and `sc4j-debugger.c` for the debug build), wasi-sdk 34, the compiler and linker options;
- the wasmtime version, pinned at 50.0.3.

A change of either raises at least the minor version.

## 5. Wire and file formats

Each format has its own version number. Before 1.0 every number is 1, and a format may change without a new number; older layouts are neither read nor migrated. Ends with different numbers refuse each other, and a reader refuses a file with another number.

| Format | Version | Where |
|---|---|---|
| Lockstep transport over datagrams: turns, resends, departures, drop agreement | 1 | `DatagramLockstepTransport.PROTOCOL_VERSION` (`sc4j-engine-net`) |
| LAN room directory | 1 | `LanRoomDirectory.PROTOCOL_VERSION` (`sc4j-net`) |
| Payload transfer | 1 | `TransferWire.VERSION` (`sc4j-net`, package `net.transfer`) |
| Network lobby, room key of the game datagrams | 1 | `JoinCheck.PROTOCOL_VERSION` (`sc4j-engine-net`; wire format in `LobbyHost`, tag in `AuthenticatedDatagramLink`) |
| Game messages (message and leave records, channels) and start barrier reports (channel 1, stage name) | 1 | shares `JoinCheck.PROTOCOL_VERSION` (`sc4j-engine-net`; wire format in `PeerMessages` and `StartBarrier`) |
| Beacon.Link protocol: envelope, messages, records, channel signals and datagrams | 1 | `Envelope.PROTOCOL_VERSION` (`sc4j-beaconlink-protocol`, [protocol reference](beaconlink/protocol.md)) |
| Beacon.Link files: node list, learned peers, key file, account, friends and ignored players | 1 | `NodeListFile.FORMAT`, `PeerStore.FORMAT`, `IdentityKeyFileUtils.VERSION`, `AccountStore`, `PlayerListStore.FORMAT` ([protocol reference, "Files"](beaconlink/protocol.md#files)) |
| Beacon.Link account backup (`.sc4jaccount`) | 1 | `AccountBackup.VERSION` (`sc4j-beaconlink-peer`) |
| Mod manifest (`sc4j-mod.json`) | 1 | `ModManifestReader.FORMAT` (`sc4j-mod-manifest`) |
| Settings value files (`settings.json`, `shared-settings.json`) | 1 | `SettingValuesFile.FORMAT` (`sc4j-mod-manifest`) |
| Mod catalog | 1 | `ModIndex.FORMAT` (`sc4j-catalog`) |
| Engine replay | 1 | `EngineReplayFormat` (`sc4j-engine-sim`) |
| Engine saved game | 1 | `EngineSaveFormat` (`sc4j-engine-sim`) |
| JSON map | 1 | `JsonMapLoader.VERSION` (`sc4j-engine-sim`) |
| Standard pack manifest (`pack.json`) | 1 | `PackManifest.FORMAT` (`sc4j-engine-asset`, package `engine.resource.pack`) |
| Standard pack content (`content.json`) | 1 | `PackContentReader.FORMAT` (`sc4j-engine-sim`, package `engine.pack`) |
| Session identity wire form | no own number; versioned by the formats that carry it | `SessionIdentity` (`sc4j-base`) |

## 6. Updating the listings

| Task | What it does |
|---|---|
| `apiDump` | writes `api/<module>.api` from the main classes |
| `testFixturesApiDump` | writes `api/<module>-test-fixtures.api` from the test fixture classes |
| `apiCheck` | fails when the main classes differ from `api/<module>.api` (a missing file is an empty listing) and prints the removed (`-`) and added (`+`) lines per class |
| `testFixturesApiCheck` | the same for the test fixtures and `api/<module>-test-fixtures.api` |

`check`, and so `build`, runs `apiCheck` on every module of section 1.1, and `testFixturesApiCheck` and `testFixturesJavadoc` on every module of section 1.2.

1. Make the change with its Javadoc.
2. Run `gradlew apiDump testFixturesApiDump`, or `gradlew :<module>:apiDump` (`:<module>:testFixturesApiDump`).
3. Review the `.api` diff against section 3.2 and note the version effect in the commit message.
4. Commit the `.api` files with the change. After merging two API changes, run `apiDump` again on the merged state.

An `apiCheck` failure that the change did not intend means the change touched the API by accident: undo that part.
