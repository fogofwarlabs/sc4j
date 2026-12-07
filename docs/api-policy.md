# SC4J engine API policy

**English** | [한국어](api-policy.ko.md)

What the engine API is, how its version changes and what stays compatible. Summary for mod authors: [mod author guide, chapter 17](mod-guide.md#17-api-and-versions).

## 1. What the API is

Every `public` or `protected` class, interface, constructor, method and field (constant values included) of the main classes of these modules, except the internal elements of section 2:

| Module | Contents | Listing |
|---|---|---|
| `sc4j-base` | exceptions, logging, binary, file, JSON and text helpers, the frozen slot table of registries | `sc4j-base/api/sc4j-base.api` |
| `sc4j-install` | install layout, files of a mod, of the launcher, of Beacon.Link and of translation, development install, installation records | `sc4j-install/api/sc4j-install.api` |
| `sc4j-mod-manifest` | mod manifest `sc4j-mod.json`, validation, typed settings (`SettingDefinition<T>`, `SettingKey<T>`, `SettingsSchema`, `SettingValues`) and the engine settings, versions | `sc4j-mod-manifest/api/sc4j-mod-manifest.api` |
| `sc4j-engine-core` | fixed-point math, players and player sets, session identity | `sc4j-engine-core/api/sc4j-engine-core.api` |
| `sc4j-engine-asset` | resource models (graphics, audio, text), typed resource provider (`ResourceType<T>`, `ResourceLoader<T>`, `ResourceProvider`), standard data pack resources (`PackSource`, `PackManifest`, `PackAssets`) | `sc4j-engine-asset/api/sc4j-engine-asset.api` |
| `sc4j-engine-sim` | game, units and their lifecycle, player relations and game outcome, entity pools and columns, state hash and snapshots, terrain, map grid, default systems, content identities, ids and registries, content tables, animation programs, orders, commands, computer players, triggers, pack content and animation reader, maps, lockstep, network sessions, rollback and timeline, replays, saves | `sc4j-engine-sim/api/sc4j-engine-sim.api` |
| `sc4j-net` | network layer without the simulation: datagram links and ports, game network contract, local network, room key tag, reliable stream, payload transfer, room directory | `sc4j-net/api/sc4j-net.api` |
| `sc4j-beaconlink-api` | Beacon.Link interfaces (sessions, rooms, channels, overlay network and room directory) and community interfaces | `sc4j-beaconlink-api/api/sc4j-beaconlink-api.api` |
| `sc4j-beaconlink-chat` | channel chat presenter and community texts by translation key with their catalog | `sc4j-beaconlink-chat/api/sc4j-beaconlink-chat.api` |
| `sc4j-engine-net` | network game layer: lockstep transport, room model and lobby, headless network game | `sc4j-engine-net/api/sc4j-engine-net.api` |
| `sc4j-engine-client` | client platform contracts and the headless platform, host, scenes, input, render API, projections, text, UI toolkit (widgets, layers, themes, dialog definitions), HUD, command card, console, cursors, camera, world view, audio, video | `sc4j-engine-client/api/sc4j-engine-client.api` |
| `sc4j-engine-client-lwjgl` | the desktop client platform `LwjglPlatform` (GLFW, OpenGL, OpenAL, Ogg Vorbis, Windows extras); its implementations are internal | `sc4j-engine-client-lwjgl/api/sc4j-engine-client-lwjgl.api` |
| `sc4j-engine-client-ffmpeg` | the FFmpeg video decoder `FfmpegVideoDecoder` | `sc4j-engine-client-ffmpeg/api/sc4j-engine-client-ffmpeg.api` |
| `sc4j-engine-script` | the script host (QuickJS built to WebAssembly); its wasmtime binding is internal | `sc4j-engine-script/api/sc4j-engine-script.api` |
| `sc4j-engine` | mod API (`engine.mod`), mod host (`engine.mod.host`), default headless tasks (`engine.mod.task`), mod identity (`engine.mod.identity`), client shell and stored game lists (`engine.app`), engine default client and scenes (`engine.app.scene`), lobby parts without widgets (`engine.app.lobby`) | `sc4j-engine/api/sc4j-engine.api` |
| `sc4j-catalog` | what is published: GitHub releases, release versions, the check for a newer release, the mod catalog | `sc4j-catalog/api/sc4j-catalog.api` |
| `sc4j-translate` | the translation contract of `ModContext.getIssuer()`: translator, request, context and glossary entry, translation, status, priority | `sc4j-translate/api/sc4j-translate.api` |

The mod plugin compiles a mod against these modules, the mod API that the runtime provides ([mod author guide, chapter 7.1](mod-guide.md#71-the-mods-own-build)).

Published test fixtures are API too (`testImplementation testFixtures('org.fogofwarlabs.sc4j:<module>:<version>')`, listed in `<module>/api/<module>-test-fixtures.api`): `FakeInstallationRecords` (`sc4j-install`), `TestJarUtils` (`sc4j-mod-manifest`), `TestModHost` (`sc4j-engine`), `ManualNetworkClock` (`sc4j-net`), `GatewayScenario` (`sc4j-net-nat`), `RecordingBeaconLink` and `RecordingCommunitySession` (`sc4j-beaconlink-api`), `ManualProtocolClock` (`sc4j-beaconlink-protocol`), `ClientScenario` and the loopback NAT emulator (`sc4j-beaconlink`). Other modules publish no test fixtures.

A listing is the `javap -protected -constants` output of the module's compiled classes, one block per class, classes and members sorted. A class is listed when it and every enclosing class are `public` or `protected`. Declaration order does not change it; compiler bridge methods appear in it. Annotations do not, so a nullability change is a contract change that review must catch (section 3.2).

The Javadoc of an API element is part of its contract. Every API element has Javadoc; `javadoc` runs without warnings.

## 2. Internal elements

Public for the engine's modules and the runtime, but not API: they may change or disappear in any version. Each carries `@ApiStatus.Internal` (JetBrains), the listings leave them out, and their package-info says so.

| Element | Role; what mods use instead |
|---|---|
| `org.fogofwarlabs.sc4j.engine.client.lwjgl.gl` | OpenGL graphics device; mods use `engine.client.render` (`HostWindow.getGraphicsDevice()` creates canvases, textures, render targets, shader programs, vertex buffers and passes) |
| `org.fogofwarlabs.sc4j.engine.client.lwjgl.openal` | OpenAL audio device; mods use `engine.client.audio` (`ClientPlatform.openAudio()`) |
| `org.fogofwarlabs.sc4j.engine.client.lwjgl.glfw` | GLFW host, windows, input, cursors, gamma control and Windows input method; mods use the `engine.client.host` interfaces (`ClientPlatform.createHost()`, `HostWindow`, `WindowInput`) and value types |
| `org.fogofwarlabs.sc4j.engine.client.lwjgl.stb` | Ogg Vorbis decoder; mods use `ClientPlatform.getSoundDecoder()` |
| `org.fogofwarlabs.sc4j.engine.client.lwjgl.windows` | Windows extras; mods use `PlatformExtras.findTickClock()` and `PlatformExtras.findPointerSpeed()` |
| `org.fogofwarlabs.sc4j.engine.script.wasmtime` | wasmtime binding over the Java FFM API; mods use the script host of `engine.script` |

The annotation on a package-info covers that package (not subpackages); on a class, its nested classes. `apiDump` and `apiCheck` read it from the compiled classes, so adding or removing it changes the listing, this table and the package-info in one commit. The build does not stop a mod from using an internal element.

## 3. Versions

### 3.1 The SC4J version and the engine API version

The SC4J version (`version` in `gradle.properties`) is a semantic version `MAJOR.MINOR.PATCH`; section 3.2 says which part a change raises.

The engine API version `EngineVersion.CURRENT` (`sc4j-mod-manifest`) is `MAJOR.MINOR` of the SC4J version `Sc4jVersion.CURRENT` (`sc4j-base`), taken from the build: `0.1.0-SNAPSHOT` gives `0.1`. The mod plugin writes it into the `engine` field of a mod's `sc4j-mod.json`; the launcher and the runtime run a mod only when the majors are equal and, at major 0, the minors are equal, or from 1.0 on the mod's minor is not higher.

### 3.2 What changes which number

| Change | Part of the SC4J version to raise |
|---|---|
| A listing line removed or changed incompatibly: a class, member or constructor removed or renamed; a parameter, return or field type changed; access narrowed; `final`, `abstract` or `static` changed where mod code can tell; an abstract method added to a type mods implement or extend; a checked exception added; a constant value changed | major |
| A documented contract changed without a listing change: return or accepted values, throw conditions, threading or lifecycle rules, nullability narrowed for input or widened for output | major |
| A simulation result changed for the same inputs (section 4) | at least minor |
| Additions only: class, member, constructor, default method, enum constant (where mods do not switch over it exhaustively), a compatible contract widening | minor |
| A deprecation (section 3.3) | minor |
| No listing or contract change (implementation, performance, internal elements) | patch |

A changed listing line shows as one line removed and one added; decide by this table, not by the diff shape.

### 3.3 Deprecation

A minor release adds `@Deprecated` and a Javadoc `@deprecated` tag naming the replacement; `forRemoval = true` marks the removing release. A deprecated element stays at least one minor release and is removed only in a major release.

### 3.4 Before 1.0 is declared

The SC4J version is 0.x (engine API version `0.MINOR`). At 0.x nothing is stable: incompatible changes may happen without a version change, each visible as an `.api` diff. The rule of section 3.1 applies; sections 3.2 and 3.3 apply in full from 1.0.

## 4. Determinism, replays and saves

A change of simulation results breaks lockstep games and replays even without an API change, so it raises at least the minor version. The session identity (`SessionIdentity`, of a mod run `ModIdentity`) carries the engine API version, so peers of different engine versions refuse each other in a lobby and a room. Engine replays (`.sc4r`, magic `SC4R`) and saves (magic `SC4S`) load only with an equal identity: engine API version, mod id, mod version and content. Replays and saves are not compatible across engine versions.

The script host (`sc4j-engine-script`) is part of the simulation: the steps, fuel, memory and state hash of a script machine depend on its QuickJS build (`quickjs.wasm` and `quickjs-debug.wasm`: the QuickJS sources, `quickjs-ng.patch`, `sc4j-host.c`, the wasi-sdk version and the compiler and linker options) and on the wasmtime version (50.0.3), which is pinned and part of the contract. A change of either raises at least the minor version.

## 5. Wire and file formats

Each format has its own version. Before 1.0 every number is 1 and a format may change in place; older layouts are neither read nor migrated. Ends with different numbers refuse each other; a reader refuses a file of another number.

| Format | Version | Where |
|---|---|---|
| Lockstep transport over datagrams: turns, resends, departures, drop agreement | 1 | `DatagramLockstepTransport.PROTOCOL_VERSION` (`sc4j-engine-net`) |
| LAN room directory | 1 | `LanRoomDirectory.PROTOCOL_VERSION` (`sc4j-net`) |
| Network lobby, room key of the game datagrams | 1 | `JoinCheck.PROTOCOL_VERSION` (`sc4j-engine-net`, wire format in `LobbyHost`, tag in `AuthenticatedDatagramLink`) |
| Game messages (message and leave records, channels) and start barrier reports (channel 1, stage name) | 1 | shares `JoinCheck.PROTOCOL_VERSION` (`sc4j-engine-net`, wire format in `PeerMessages` and `StartBarrier`) |
| Beacon.Link protocol: envelope, messages, records, channel signals and datagrams | 1 | `Envelope.PROTOCOL_VERSION` (`sc4j-beaconlink-protocol`, [protocol reference](beaconlink/protocol.md)) |
| Beacon.Link files: node list, learned peers, key file, account, friends and ignored players | 1 | `NodeListFile.FORMAT`, `PeerStore.FORMAT`, `IdentityKeyFileUtils.VERSION`, `AccountStore`, `PlayerListStore.FORMAT` ([protocol reference, "Files"](beaconlink/protocol.md#files)) |
| Beacon.Link account backup (`.sc4jaccount`) | 1 | `AccountBackup.VERSION` (`sc4j-beaconlink-peer`) |
| Engine replay | 1 | `EngineReplayFormat` (`sc4j-engine-sim`) |
| Engine save | 1 | `EngineSaveFormat` (`sc4j-engine-sim`) |
| JSON map | 1 | `JsonMapLoader.VERSION` (`sc4j-engine-sim`) |
| Standard pack manifest (`pack.json`) | 1 | `PackManifest` (`sc4j-engine-asset`, package `engine.resource.pack`) |
| Standard pack content (`content.json`) | 1 | `PackContentReader` (`sc4j-engine-sim`, package `engine.pack`) |
| Session identity wire form | with the lobby, discovery and replay versions | `SessionIdentity` (`sc4j-base`) |

## 6. Updating the listings

`check` (and so `build`) runs `apiCheck` on every module of section 1 and `testFixturesApiCheck` on the published test fixtures; they fail when the compiled classes differ from the `.api` file and print the removed (`-`) and added (`+`) lines per class.

1. Make the change with its Javadoc.
2. Run `gradlew apiDump testFixturesApiDump`, or `gradlew :<module>:apiDump` (`:<module>:testFixturesApiDump`).
3. Review the `.api` diff against section 3.2; note the version effect in the commit message.
4. Commit the `.api` files with the change. After merging two API changes, run `apiDump` again on the merged state.

An unintended `apiCheck` failure means the change touched the API by accident: undo that part.
