<h1 align="center">
  <img src="docs/branding/sc4j-logo.svg" alt="SC4J logo" width="160">
  <br>
  SC4J
</h1>

<p align="center">A real-time strategy engine in Java, with a mod runtime, a launcher and peer-to-peer online play.</p>

<p align="center">
  <a href="https://central.sonatype.com/artifact/org.fogofwarlabs.sc4j/sc4j-engine"><img src="https://img.shields.io/maven-central/v/org.fogofwarlabs.sc4j/sc4j-engine" alt="Maven Central"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-Apache--2.0-blue" alt="License: Apache-2.0"></a>
</p>

<p align="center"><b>English</b> | <a href="README.ko.md">한국어</a></p>

---

SC4J (Simulation Core for Java) is an engine for real-time strategy games. A game is a **mod**: one jar that the runtime loads and the launcher lists.

- Deterministic simulation with a state hash per tick, played over the network in lockstep or with rollback.
- Default systems for path finding, movement, collision, visibility, economy, harvest, combat, projectiles, production, orders, triggers and computer players; a mod can replace each one.
- Standard data pack (JSON, PNG, WAV) and one-file JSON maps.
- Client with scenes, input, an OpenGL renderer, square and isometric projections, a default in-game screen with HUD, audio and video.
- Replays and saved games, bound to the mod identity that wrote them.
- Rooms and games on the local network; Beacon.Link rooms, chat, whispers, friends and presence without a central server.
- Launcher that lists, installs and updates mods, asks for their settings, starts their runs and runs a Beacon.Link node while it is open.
- Mod runtime that runs one mod per session in its own class loader.
- Permissions: a mod reaches files outside its own folder and the network only after the user allows it in a window of the launcher; code that goes around the engine is refused before it loads.
- Engine API listed per module and checked by the build ([API policy](docs/api-policy.md)).

This repository holds the engine, the runtime, the launcher, Beacon.Link and two example mods: [`mods/example/`](mods/example/) (id `example`), a small game on the engine's default client, and [`mods/example-client/`](mods/example-client/) (id `example-client`), a mod with its own client. The examples are for mod authors and are not in the user package. The StarCraft: Remastered mod and SC:R Crossover have their own repositories: [sc4j-scr](https://github.com/fogofwarlabs/sc4j-scr), [sc4j-scr-crossover](https://github.com/fogofwarlabs/sc4j-scr-crossover).

## Install

Each GitHub release has one user package per platform: `SC4J-<version>-<platform>.zip`, with `<platform>` one of `windows-x64`, `linux-x64`, `linux-arm64` and `macos-arm64` (Apple silicon). It holds the launcher, the runtime and a Java runtime for that platform, and no mod. The game window needs OpenGL 3.3.

- **Windows**: unpack the zip and start `SC4J.exe` (or `SC4J.bat`).
- **Linux**: unpack the zip with `unzip`, which keeps the program modes, and start `./SC4J`. The launcher needs GTK 3.
- **macOS**: unpack the zip. The package has no developer signature, so remove the download quarantine first: `xattr -dr com.apple.quarantine <folder>`. Then open `SC4J.command` in Finder or start `./SC4J` in Terminal.

SC4J keeps its user files in `userdata/` of the install folder, created at the first start.

The launcher updates itself from the SC4J releases of its own platform. An update replaces the programs and removes mods that came with an older package; `userdata/` and the mods you installed stay.

The launcher installs a mod from the latest release of a GitHub repository (`owner/name`), typed in or chosen from the mod catalog [`fogofwarlabs/sc4j-mods`](https://github.com/fogofwarlabs/sc4j-mods).

Mods compile against `org.fogofwarlabs.sc4j:sc4j-engine` from Maven Central; the [mod template](https://github.com/fogofwarlabs/sc4j-mod-template) sets up the build.

## Quick start

Building from source needs JDK 25; the Gradle wrapper fetches Gradle. Run the commands in PowerShell from the repository root (`./gradlew` on Linux and macOS).

| Command | Result |
|---|---|
| `.\gradlew.bat build` | compiles, runs the unit tests and the checks |
| `.\gradlew.bat devInstall` | development install in `build/dev-install/` (launcher, runtime, `mods/example.jar`, `mods/example-client.jar`) |
| `.\gradlew.bat runDevLauncher` | opens the launcher of the development install |
| `.\gradlew.bat runDevInstall -Psc4j.mod=<id>` | runs `mods/<id>.jar` of the development install (default `example`) |
| `.\gradlew.bat distribution` | user package of this platform in `build/distributions/SC4J-<version>-<platform>.zip` |
| `.\gradlew.bat :sc4j-beaconlink-node:installDist` | headless Beacon.Link node in `sc4j-beaconlink-node/build/install/sc4j-beaconlink-node/` |

The launcher of the development install lists every jar in `build/dev-install/mods/`. A mod of another repository installs there with `installMod -Psc4j.install=<this repository>\build\dev-install`; `devInstall` keeps that jar.

## Documentation

| Document | Topic |
|---|---|
| [Mod author guide](docs/mod-guide.md) | making a mod |
| [Mod template](https://github.com/fogofwarlabs/sc4j-mod-template) | a mod to start from that builds, runs and installs |
| [Client control](docs/client-control.md) | controlling a mod's client from an external program |
| [Engine API policy](docs/api-policy.md) | API scope, versions, internal elements |
| [Beacon.Link protocol](docs/beaconlink/protocol.md) | wire protocol and files |
| [Beacon.Link operator guide](docs/beaconlink/operator.md) | running a node for other players |
| [Branding](docs/branding/README.md) | logos, banners, PNG export |
| [Contributing](CONTRIBUTING.md) | setup, repository layout, tests, code style, commits, releases |

## Licence

[Apache License 2.0](LICENSE). The libraries of the distributions (LWJGL, JavaCPP, FFmpeg, OpenJFX and others) have their own licences. [NOTICE](NOTICE) lists the third-party material of the repository and its distributions; the licence texts are in [`licenses/`](licenses/).
