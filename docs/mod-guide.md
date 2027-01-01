# SC4J mod author guide

**English** | [한국어](mod-guide.ko.md)

A mod is a game for the SC4J engine: one jar with the manifest `sc4j-mod.json`. Chapter 1 builds a first mod, chapter 2 shows how to do each task, chapter 3 explains the concepts and chapter 4 holds the reference tables. Each how-to names the example classes ([`mods/example/`](../mods/example/)) that implement it; [`mods/example-client/`](../mods/example-client/) is a mod with a client of its own.

## 1. Getting started

### 1.1 Requirements and the SC4J install

- JDK 25.
- An SC4J install: the user package, or the development install of this repository.
- Mods go into `mods/` of an install.
- `.\gradlew.bat devInstall` in this repository makes the development install `build/dev-install/`.

The folders of an install are listed in [section 4.6](#46-mod-storage-folders).

### 1.2 Create the mod from the template

1. Open the [mod template](https://github.com/fogofwarlabs/sc4j-mod-template) on GitHub and choose "Use this template", or clone it.
2. In `gradle.properties`, set `sc4jVersion` to the SC4J version you build against and `sc4j.install` to your install folder.

Result: a Gradle project with the files of [section 1.3](#13-the-mods-files), ready to build. A mod project can live in any folder.

The template's `MyMod` and `FirstScene` follow the API of the template's `sc4jVersion`; section 1.3 shows them for the API this guide describes.

### 1.3 The mod's files

| File | Content |
|---|---|
| `settings.gradle` | plugin repository and version, project name |
| `build.gradle` | the mod plugin |
| `gradle.properties` | `version=0.1.0` (mod version), `sc4jVersion` (SC4J version of the plugin and the engine), `sc4j.install=<install>` (install folder, a Windows path with forward slashes) |
| `src/main/resources/sc4j-mod.json` | manifest ([section 4.1](#41-manifest-fields)) |
| `src/main/java/com/example/mymod/` | `MyMod` (entry class) and `FirstScene` (first screen) |

The mod plugin `org.fogofwarlabs.sc4j.mod` is on Maven Central with the engine, in the same version. `settings.gradle`:

```groovy
pluginManagement {
    repositories {
        mavenCentral()
    }
    plugins {
        id 'org.fogofwarlabs.sc4j.mod' version "${sc4jVersion}"
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
    }
}

rootProject.name = 'my-mod'
```

`build.gradle`:

```groovy
plugins {
    id 'org.fogofwarlabs.sc4j.mod'
}
```

`build.gradle` may also name the version itself (`id 'org.fogofwarlabs.sc4j.mod' version '<sc4j version>'`) when `settings.gradle` does not.

A mod id is lower-case letters and digits in groups joined by single hyphens (`my-mod`), unique among mods. The manifest:

```json
{
  "format": 1,
  "id": "my-mod",
  "name": {"en": "My Mod"},
  "entry": "com.example.mymod.MyMod"
}
```

The mod plugin adds `version` and `engine` ([section 4.1](#41-manifest-fields)).

The entry class registers a task that logs one line, and the client whose first screen a window run opens:

```java
package com.example.mymod;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.mod.LaunchRequest;
import org.fogofwarlabs.sc4j.engine.mod.Mod;
import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.engine.mod.ModRegistration;
import org.fogofwarlabs.sc4j.engine.mod.ModRun;
import org.fogofwarlabs.sc4j.engine.mod.ModTask;

public final class MyMod implements Mod {
    @Override
    public void load(ModContext context, ModRegistration registration) {
        Logger log = context.getLogger();

        registration.registerTask(new ModTask() {
            @Override
            public String getName() {
                return "hello";
            }

            @Override
            public void run(ModRun run, LaunchRequest request) {
                log.info("MOD: headless run of {0}", run.getIdentity());
            }
        });
        registration.registerClient(FirstScene::new);
    }

    @Override
    public void close() {
    }
}
```

The screen fills the window with one colour (`0xAARRGGBB`) and ends the run on Escape:

```java
package com.example.mymod;

import org.fogofwarlabs.sc4j.engine.app.ClientScene;
import org.fogofwarlabs.sc4j.engine.app.SceneClient;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.Key;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;

final class FirstScene implements ClientScene {
    private static final int BACKGROUND = 0xFF204060;

    private final SceneClient client;

    FirstScene(SceneClient client) {
        this.client = client;
    }

    @Override
    public void open(SceneClient context) {
    }

    @Override
    public void update(long time) {
    }

    @Override
    public void draw(Canvas surface) {
        surface.fillRectangle(0, 0, surface.getWidth(), surface.getHeight(), BACKGROUND);
    }

    @Override
    public boolean handleInput(InputEvent event) {
        if (event.getType() == InputEvent.Type.KEY_PRESSED && event.getKey() == Key.ESCAPE) {
            this.client.requestQuit();

            return true;
        }

        return false;
    }

    @Override
    public void close() {
    }
}
```

### 1.4 Build and install

In the mod's folder:

```powershell
.\gradlew.bat installMod
```

Result: `build\libs\my-mod.jar` is built and copied into `<install>\mods\` (the install of the Gradle property `sc4j.install`). `.\gradlew.bat jar` only builds the jar.

To install a jar by hand, put it into `<install>/mods/`.

### 1.5 Run headless

```text
<install>\runtime\bin\sc4j-runtime.bat --mod <install>\mods\my-mod.jar --task hello
```

Result: the run ends with exit code 0, and the last log lines are:

```text
... INFO  [main] ModHost - IDENTITY: my-mod 0.1.0 (engine 0.5, content ..., data ...)
... INFO  [main] MyMod - MOD: headless run of my-mod 0.1.0 (engine 0.5, content ..., data ...)
... INFO  [main] RuntimeSession - RUNTIME END: exit code 0 (SUCCESS)
```

- The start scripts use the install's Java runtime `<install>/java` when it exists, else the JDK of `JAVA_HOME`, else `java` on the `PATH` (JDK 25).
- Mod arguments follow `--` ([section 4.4](#44-runtime-command-line)).
- A run without the launcher has nobody to ask: what needs a permission is refused unless `--allow` grants it ([section 2.17.7](#2177-run-without-the-launcher)).

### 1.6 Run from the launcher

```text
<install>\launcher\bin\sc4j-launcher.bat --list
```

Result: the mods and their status ([section 4.5](#45-launcher-status)):

```text
Mods in <install>\mods
READY   my-mod               my-mod.jar
```

`<install>\launcher\bin\sc4j-launcher.bat` opens the launcher. Starting "My Mod" shows `FirstScene`.

### 1.7 Make it a game

1. Content: a data pack with unit types ([section 2.1](#21-add-units-and-data)).
2. Rules: the engine's standard ruleset ([section 2.2](#22-add-rules-and-systems)).
3. Orders and commands ([section 2.3](#23-add-commands-and-orders)).
4. A map, copied into the storage at the first run ([section 2.4](#24-maps-and-first-run-content)).
5. Winning: the victory rule and triggers ([section 2.2.10](#2210-triggers)).
6. Screens, tasks and tools ([section 2.5](#25-client-screens), [section 2.14](#214-tasks-and-tools)).
7. A determinism check ([section 3.1](#31-determinism-shared-and-local-state)).

## 2. How-to

### 2.1 Add units and data

Goal: unit types, weapons and other content of the mod, read from a standard data pack ([section 3.3](#33-content-packs)).

1. Put the pack into `src/main/resources/<id>/pack/`: `pack.json` (resources) and `content.json` (content).
2. In `load`, open the pack, read its content into the mod's content registry, register the content and register the pack as resource provider.
3. Declare the unit types in `content.json` ([section 2.1.1](#211-declare-units-in-contentjson)).

```java
PackAssets assets;
PackContent pack;

try {
    assets = PackAssets.openResources(MyMod.class.getClassLoader(), "my-mod/pack");
    pack = PackContentReader.read(assets, registration.getContent());
} catch (IOException exception) {
    throw ModException.create(exception, "The pack cannot be read: {0}", exception.getMessage());
}

pack.register(registration.getContent());
registration.registerResourceProvider(assets);
```

Result: the content's types are registered for every game of the mod, and the client loads the pack's pictures, sounds and fonts. `PackAssets` is `Closeable`; the mod closes it in `close()`.

Example: [pack](../mods/example/src/main/resources/example/pack/), [`ExampleContent`](../mods/example/src/main/java/org/fogofwarlabs/sc4j/example/content/ExampleContent.java).

#### 2.1.1 Declare units in content.json

- A building has `"tags": ["structure"]`, a `footprint` in cells (`{"width": 2, "height": 2}`) and a `collision` box in world units (`{"left": 31, "up": 31, "right": 31, "down": 31}`).
- A faction's `townHall` is placed at each of its players' start locations, its `startUnits` beside it.
- Fighters get `weapons` (weapon ids, each a mount), `targetAcquisitionRange`, `buildTime` (ticks) and `"idleOrder": "guard"`.
- A weapon's `targets` filter names the movement layers it hits (`{"layers": ["ground"]}`).
- A `cost` needs `resourceKinds` and a start amount (`StandardRulesetSettings.Builder.setStartResources`, set before the map's units are placed).
- A `capacityUsed` (`{"supply": 2}`) needs a `capacityKinds` section and a unit with `capacityProvided`.
- `requirements` such as `"north-soldier": [{"actor": "north-barracks"}]` let a building train a unit; `{"completed": "north-hall"}` needs a completed unit of that type.
- A `sightRange` is in world units.
- A `detector` detects cloaked units within its `detectionRange` (world units), its sight range without one.
- In a game with a cargo system, a unit with a `cargoCapacity` carries units whose `cargoSize` fits in its free space; both are `0` without a value.
- A unit type's `transformations` list the types its units turn into in place (`[{"target": "north-tower", "time": 120, "cost": {"ore": 50}}]`, `time` and `cost` optional); a game with a transformation system starts them.

Part of the example's `content.json`:

```json
{
  "format": 1,
  "resourceKinds": {
    "ore": {"gatherAmount": 8, "gatherTime": 24}
  },
  "capacityKinds": {
    "food": {"perFaction": true}
  },
  "weapons": {
    "sword": {"damage": 7, "cooldown": 22, "maximumRange": 20, "targets": {"layers": ["ground"]}}
  },
  "factions": {
    "north": {"worker": "north-worker", "townHall": "north-hall", "capacityProvider": "north-house", "resourceKinds": ["ore"],
              "startUnits": ["north-worker", "north-worker", "north-worker", "north-worker"]}
  },
  "units": {
    "north-hall": {"faction": "north", "hitPoints": 600, "armor": 1, "sightRange": 256, "cost": {"ore": 400}, "buildTime": 600,
                   "capacityProvided": {"food": 10}, "collision": {"left": 47, "up": 47, "right": 47, "down": 47},
                   "footprint": {"width": 3, "height": 3}, "tags": ["structure", "resource-depot"], "trains": ["north-worker"]},
    "north-soldier": {"faction": "north", "motionProfile": "walk", "hitPoints": 70, "armor": 1, "sightRange": 224, "targetAcquisitionRange": 160,
                      "weapons": ["sword"], "cost": {"ore": 50}, "buildTime": 150, "capacityUsed": {"food": 2},
                      "collision": {"left": 7, "up": 7, "right": 7, "down": 7}, "idleOrder": "guard"}
  },
  "requirements": {
    "north-worker": [{"actor": "north-hall"}],
    "north-barracks": [{"actor": "north-worker"}, {"completed": "north-hall"}],
    "north-soldier": [{"actor": "north-barracks"}]
  }
}
```

#### 2.1.2 General fields

- `unitTags` (`UnitTag`): any number of tags per unit type (`tags`).
  - The engine registers `worker`, `structure`, `resource-depot`, `resource-container` and `detector`, which its systems read.
  - A structure on a layer with collision is an obstacle: units path around it, nobody pushes it, nothing is placed over it.
- `movementLayers` (`MovementLayer`): each unit type moves on one layer (`movementLayer`, `ground` by default).
  - A layer says whether its units path around terrain and structures (`pathing`) and collide (`collision`).
  - The engine registers `ground` and `air` (no pathing, no collision); a mod adds its own, such as a naval layer.
- `weapons` of a unit type: a list of mounts, a weapon id or `{"weapon": "bow", "targets": {...}}`.
  - Each mount has its own cooldown, and a unit attacks with the first mount whose filters select the target.
  - A weapon's `targets` filter (`TargetFilter`) names `layers`, required `tags` and `excludedTags`.
  - A filter may also name `anyTags` (at least one of them), `relations` (`own`, `ally`, `neutral`, `enemy` of the attacker's owner; enemies only when none is listed) and `positions` (the weapon may target a ground position).
  - `splash` is a list of rings (`[{"radius": 6, "percent": 100}, ...]`).
  - `splashTargets` names the units the splash reaches, a constant: the `enemies` of the attacker (the default) or `all` units.
- Per-game values: `weapons`, `targets`, `splash` and the upgrade `cost` and `time` are value properties (`ValueProperty` with a `ValueCodec`).
  - A game changes them in its own tables (`table.set(UnitProperties.WEAPONS, type, mounts)`); they are hashed and snapshotted, and the systems see the change.
  - A mod declares its own value properties the same way.
- `capacityKinds` (`CapacityKind`: supply, power, population ...), optionally counted per faction (`perFaction`); unit types provide and use amounts of them (`capacityProvided`, `capacityUsed`).
- Harvest: rates on the resource kind (`gatherAmount`, `gatherTime`); a worker type may carry other amounts (`gatherAmounts`); a resource depot may accept only some kinds (`acceptedResources`).
- Upgrades cost a `LevelCurve` per level: `"cost": {"gold": {"first": 100, "increment": 50}}`, `"time": {"first": 1000, "increment": 300}`.
  - A curve is a number, a linear `first`/`increment` object or an array with one value per level.
  - What a level changes is a stat modifier ([section 2.2.11](#2211-mechanics-of-your-own)), not a field of the upgrade.
- `idleOrder`: one order per unit type for every owner; a controller that idles its units otherwise issues its own orders.

A bare id that the pack's namespace does not have names the engine's (`"structure"`, `"ground"`).

Value objects without a column (weapon mounts, filters, splash, level curves) are constant properties (`ConstantProperty`): every game of the content has the same value.

Abilities and energy ([section 2.2.12](#2212-abilities-and-energy)):

- A unit type lists the order types it uses as abilities (`abilities`) and has `maximumEnergy` and `startEnergy` (whole points) and `energyRegeneration` (per tick, in 1/256 points).
- An ability order type has `energyCost` (whole points), `cooldown` (ticks), `castRange` (world units) and a `targets` filter (`TargetFilter`, relations as for weapons; the default without relations selects enemies).

#### 2.1.3 Kinds and properties of your own

- A mod uses the engine's API: `registry.addKind(Portrait.KIND)`, `registry.addProperty(UnitType.KIND, PORTRAIT)`, `registry.addPlayerProperty(UnitType.KIND, RANK)`.
- Its pack sections and fields are then read like the engine's.
- A type's initial values are a `TypeDefinition`: `new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.HIT_POINTS, 40).build()`, `registry.register(type, definition)`.

#### 2.1.4 Resource types of your own

- A mod with a format of its own declares a type and a `ResourceLoader` and adds them to the pack, `pack.addType(PORTRAIT_ANIMATION, "portraitAnimations", PortraitLoader::read)`, then loads it like an engine type.
- A mod with its own storage implements `ResourceProvider` over its own files (`ResourceFiles`) with the same loaders.
- `load` and `contains` run on several threads at once, for example in upload preparations, so a provider is thread-safe.
- A mod adds its types and roles to the pack right after opening it; `addType` and `addLayerRole` fail after the first read.
- `ResourceFiles.open(path)` opens a file for reads from any offset (`ResourceInput.getSize()`, `openChannel(offset)`, `readAllBytes()`), from any thread. By default it reads the whole file; files that can seek override it.
- The pack sources seek in folder files and in zip or jar entries stored without compression (STORED). A compressed entry is read from its start, so a build stores a big file that is read in parts uncompressed.
- Files the engine does not read, such as dialog definitions, are raw files (`ResourceTypes.FILE`) that the client reads itself.
- A `RawFile` gives its contents as a copy (`getContents()`) or as read-only views without a copy (`getContentBuffer()`, `openStream()`). `JsonReader.parse` and `JsonObjectReader.parse` read JSON from the buffer. A provider that read a file into an array of its own returns `RawFile.ofOwnedContents(location, bytes)`.
- An optional resource is checked with `provider.contains(type, key)`: by default it loads the resource and answers `false` on `ResourceNotFoundException`; other read failures still throw. `PackAssets` answers from its manifest without loading.
- A sprite sheet is a layout and layers: `SpriteLayout` holds the frame box, the anchor and the frames (`SpriteFrame`, a rectangle relative to the box and its place in the atlas), and each `SheetLayer` is a role (`LayerRole`) with its texels (`LayerStorage`).
- The engine roles are `LayerRoles.COLOR`, `TEAM_MASK` and `SHADOW`; a mod declares its own, `new LayerRole("glow", RoleKind.SCALAR)`, and adds it to the pack before the first load, `pack.addLayerRole(GLOW)`.
- Texels are uncompressed (`PixelStorage`: palette indices, 8-bit values or RGBA colours) or block-compressed (`BlockStorage`); each level is a `ByteContent`, resident or a range of a file read at each use (`ByteContent.ofResource`). `ContentReadContext.openShared(files, path)` opens a file once per context, so a loader that parses the file shares it with the reads of its levels.
- A loader that cuts frames from whole pictures builds the sheet with `SpriteSheetBuilder`: it cuts frames to their visible box if asked, stores equal frames once and packs them with an `AtlasPacker`.
- Per-frame values of the mod are `FrameProperty` values of the layout (`SpriteLayout.Builder.setValue`, `layout.getValues(property)`).

### 2.2 Add rules and systems

Goal: the systems, tick phases and numbers that every game of the mod runs with.

1. Define a complete game with the engine's standard ruleset ([section 2.2.1](#221-start-from-the-standard-ruleset)).
2. Set the tick rate, the maps and the numbers of the systems ([section 2.2.2](#222-the-game-definition), [section 2.2.3](#223-system-settings)).
3. Replace or add systems by key ([section 2.2.4](#224-systems-roles-and-phases)).

```java
ResourceKind gold = pack.require(ResourceKind.KIND, ContentId.of("my-mod", "gold"));
StandardRuleset ruleset = new StandardRuleset(new StandardRulesetSettings.Builder(StandardOrders.find(registration.getContent(), "my-mod"))
        .setRequirements(pack.getRequirements())
        .setStartResources(ResourceCost.of(gold, 50))
        .build());

ruleset.define(registration.getGameDefinition());
registration.getGameDefinition()
        .useSystem(CombatSystem.KEY, context -> new StandardCombatSystem.Builder().setMinimumDamage(FixedPointUtils.ONE / 2).build());
```

Result: every game of the mod runs the standard systems and tick phases, with the mod's combat system in the position of the standard one. The mod's games use `ruleset.getCommands().getRegistry()` as their commands.

Example: [`ExampleRules`](../mods/example/src/main/java/org/fogofwarlabs/sc4j/example/rules/ExampleRules.java).

#### 2.2.1 Start from the standard ruleset

- `StandardRuleset.define(builder)` registers the engine's standard systems in their canonical order: spatial index, path finding, movement, collision, visibility, economy, requirements, combat, projectiles, rally points, production, research, construction, harvest, orders, trigger variables, triggers, computer players, animations.
- It also registers the tick phases (computer players, orders, construction, production, research, movement, collision, projectiles, visibility, triggers, animations), the pool capacities, the engine behaviors of the standard orders the content declares and an initializer of the start resources.
- `StandardRulesetSettings` gives what several parts share: pools, motion model, requirements, build reach, arrival and group arrival, resource search range, computer settings and decision interval, trigger interval and timers, extra triggers and trigger variables, how a map's triggers and variables are found, start resources.
- It also takes the mod's own behaviors (`addBehaviors`) and commands (`StandardCommands.Builder.addCommand`, ids from `StandardCommands.FIRST_MOD_ID`, 32).
- The mod replaces any part after the call by key: `useSystem(CombatSystem.KEY, ...)` keeps the position, and phases name keys.

#### 2.2.2 The game definition

`ModRegistration.getGameDefinition()` is a `GameDefinition.Builder`. It holds:

- The tick duration a game starts at: `setTickRate(TickRate.ofTicksPerSecond(...))`, `TickRate.ofMicroseconds(...)` or `ofMillis(...)`, an exact period, so 60 or 30 ticks per second stay exact; default `TickRate.DEFAULT`.
  - The game's clock keeps the current tick rate, `game.getClock().getTickRate()`.
  - A command changes it with `setTickRate` at the tick it runs at on every machine; it is part of the state hash and the snapshot.
  - Clients show game time by the nominal tick rate.
- The entity kinds and their pool capacities: `setPoolCapacity(Unit.KIND, 400)`, `setPoolCapacity(StandardOrderSystem.QUEUED_ORDERS, 800)` ([section 3.4](#34-the-game-model-entities-and-pools)).
- One system per slot with `useSystem(KEY, factory)`: an engine `Standard*` class ([section 2.2.1](#221-start-from-the-standard-ruleset) lists them) or any class of the same interface.
- Event listeners (`addEventListeners`) and tick phases in order (`addTickPhase`).
- The maps the games are played on (`setMaps(MapSource)`, for example a `MapCatalog`).
- How a map is put into a new game (`setMapPopulator`, default `StandardMapPopulator`).
- The unit bounds every system shares (`setUnitBounds(game -> ...)`): created once the game's systems exist, default `TableUnitBounds` over the unit table, read with `game.getUnitBounds()`.

Systems and maps:

- A factory runs per game. It sees the game's map (`SystemContext.findMap()`), and a system reads it in `attach` (`game.getMap()`, `game.findMap()`).
- A `MapSource` gets the whole setup (`require(GameSetup)`), so a game can build its map from the setup's options.
- A game whose map needs its own systems sets no maps and attaches the map while the game is created: `game.attachMap(map)` in a system's `attach`, or in an initializer whose own world initialization builds the terrain and map objects the map needs.
  - The game then has its terrain with the definition's layers, its terrain listeners and its map populator (after the last initializer).
  - The systems attached and the initializers run before the attach see no map.
- A system reaches another by its key (`game.getSystem(MovementSystem.KEY)`).

Default systems:

- A system the mod leaves out has the default of its key (`SystemKey.hasDefault()`): requirements (`StandardRequirementSystem` without declared requirements), `UnlimitedEconomy`, `ScanningSpatialIndex`, `OmniscientVisibility`, `StraightLinePathfinding`, `NoCollision`, `NoOrders`, `InstantHitProjectiles`, `NoProduction`, `NoResearch`, `NoConstruction`, `NoRallyPoints`.
- The game creates and attaches a default when it is asked for the key the first time. So every system takes the ones it uses with `getSystem` in its `attach` and never checks whether they exist.
- A key of the mod's own gets a default the same way, `SystemKey.of("weather", WeatherSystem.class, NoWeather::new)`. A default keeps no state, declares no columns and holds no resources.
- Movement, combat, harvest, trigger variables, triggers, computer players, animations and the optional systems have no default: a system that needs one of them fails its `attach` without it, and one that only uses it when it is there asks `findSystem`.

Units that are placed, see, find paths and move need the spatial index, path finding, movement, collision and visibility, with the phases orders, movement, collision, visibility. They read the topology and terrain of the game's map and the game's unit bounds; none of them is given a terrain or a grid:

```java
registration.getGameDefinition()
        .useSystem(MovementSystem.KEY, context -> new StandardMovementSystem(new MotionModel.Builder(64).build()))
        .addTickPhase(MovementSystem.KEY);
```

#### 2.2.3 System settings

The defaults are neutral; the mod sets its values:

- `new MotionModel.Builder(directionCount)` for movement and projectiles: directions per turn, braking before a turn.
  - An object brakes to a halt at its destination, or stops there at once with `MovementControl.INSTANT_STOP`.
  - Other speed rules, such as a speed the animations give, belong to a game's own motion algorithm, which also marks `MovementFlag.BRAKING`; the engine model only clears it.
- `new StandardProductionSystem.Builder(capacity)`: without a share, full refunds.
- `new StandardConstructionSystem.Builder()`: without shares, full refunds, and buildings start at full hit points.
- `new StandardComputerPlayerSystem(factory, interval)`: the ticks between two decisions; without one, every tick.
- `StandardCombatSystem.Builder`: without minimum damage a hit may deal nothing.

A system's own numbers (minimum damage, flight time, queue capacity, refunds, construction start, harvest reach, free-position distance) are set by registering the system again after `StandardRuleset.define`, as the sample of [section 2.2](#22-add-rules-and-systems) does.

#### 2.2.4 Systems, roles and phases

Everything one engine part asks of another is on the system interface, so a mod's own system serves the engine behaviors, commands, computer players and client.

Combat and projectiles:

- Combat has a targeting role (`Targeting`: `canAttack`, `isInRange`, `findTargetMount`, `findTarget`) and a weapon role (`WeaponFire`: `getMounts`, `getRemainingCooldown` and `setRemainingCooldown` per mount, `fireWeapon(unit, mount, target)`).
  - A mount is a `WeaponMount` object of the unit type's `weapons`, compared by identity; an animation that names a mount index takes it from `getMounts(unit)`.
  - `canAttack` does not look at relations: an attack order may target any unit the weapon selects, own units included.
  - `findTarget` (guard, attack-move, hold position) takes only units the owner sees, with a mount that selects the relation (enemies unless a filter lists relations), between the weapon's minimum range and the acquisition range.
  - The engine default right click (`StandardSmartAction`) attacks enemy units only and moves on others.
  - The attack and attack-move behaviors pursue a target out of range with a `TargetPursuit`; a behavior created with another pursuit closes in by its rule.
  - `dealDamage(target, amount, credit)` takes a `DamageCredit` (or `null`), the same credit the removal events carry.
- Projectiles: `launch` returns the `Projectile` or `null`; `launch(weapon, source, x, y)` flies at a point (optional, `UnsupportedOperationException`); `remove(projectile)` ends one without a hit; `findWeapon`, `findSourceUnit`, `findSourcePlayer`, `findTargetUnit` read one in flight.
- Units in the game off the map (`Unit.isInWorld()` false) neither attack, launch nor are targets.
- A player sees a unit when any part of its ground is in sight: the map cell of its position or any map cell its bounds overlap (`isUnitVisible`).

Economy and harvest:

- Economy holds each player's amounts (`setAmount`, `spend`, `refund`) and capacities; `setCapacityLimit(player, kind, faction, limit)` caps a capacity, and the provided capacity counts up to it (`getCapacityProvided`, `hasCapacityFor`). Every change of an amount publishes `ResourceAmountChangedEvent`; `spend` and `refund` change every amount of the cost before the first event.
- Harvest holds the kinds and amounts that containers hold and workers carry, and finds containers and depots (`findResourceContainer(kind, x, y, range, filter)` with a `UnitFilter`, `findDropOff`, `isInReach`, `findGatherTarget`). Units off the map take no part.
  - Its changes are the map fill `setResources` and the trip steps of the worker behaviors: `setCarried`, `setGatherTarget`, `gather`, `deliver(worker, dropOff)`; `gather` and `deliver` publish `ResourcesGatheredEvent` and `ResourcesDeliveredEvent`.
  - A game whose workers gather by orders of its own throws `UnsupportedOperationException` from the trip steps and registers its own gather and return behaviors after the standard ruleset's.
  - `StandardHarvestSystem` lets two harvesting workers pass each other.

Construction:

- Construction is an ordinary order: `isNearSite`, `checkConstruction`, `orderConstruction(request, worker, type, x, y, orderType, queued)`, whose target carries the building type as operand (`findConstructionType`, `setConstructionType`). The order checks the site as the worker's owner knows it when it is given; with `queued` it waits after the worker's orders.
  - A game whose commands build by different orders passes each command's order with `PlayerActions.build(request, worker, type, x, y, orderType, queued)`; `null` or the form without order takes the order the system chooses.
  - The standard system gives the build orders of its settings (`setBuildOrder`, `addBuildOrder`) and refuses any other.
  - `BuildBehavior` checks the site again, as the owner knows it, when the order starts and places the building through the system's steps: `placeBuilding`, `attachBuilder`, `detachBuilder`. Only `placeBuilding` counts units the owner does not see.
  - A site refused when the order starts or when the building is placed ends the order with `OrderRefusedEvent`, which carries the site's verdict.
  - `setConstructionRemainingTime(building, time)` changes the time left; `ConstructionAdvancingEvent` sets how far a tick advances a building (`setAmount`, cancel = no progress).
  - Events: `ConstructionStartedEvent`, `ConstructionCompletedEvent`, `ConstructionCancelledEvent`.
  - Its `PlacementRules`: footprint, `checkSite` with an `ActionVerdict` (`ALLOWED`, `NOT_BUILDABLE`, `BLOCKED` or a game's own refusal), placement blockers, the site step of searches. Units off the map block no site.
- A site check names its builder (`checkSite(builder, type, x, y, viewer)`, `checkCell(builder, ...)`).
  - A builder that goes to the site or becomes the building, such as a worker, does not block it; one that stays, such as a building, does.
  - `SiteCheckingEvent` adds a game's own refusals to a site the standard rules find placeable (`setRefusal(verdict)`); previews ask it too, so its listeners change nothing.
  - The standard construction system checks with the rules the game supplies (`StandardConstructionSystem.Builder.setPlacementRulesFactory(game -> ...)`, `StandardPlacementRules` by default).
  - A game's own refusal is an `ActionVerdict.ofSiteRefusal(name)` constant with the reason `ActionVerdict.Reason.INVALID_SITE` (`findSiteRefusalName()`); the client shows the text the game's `ContentNames.findSiteRefusalText(refusal)` gives for it.

Rally points, production and research:

- A rally point is a point or a unit (`RallyPoints.setRallyTarget(producer, target)`, `findRallyTarget(producer)`, `PlayerActions.setRallyTarget`, `SetRallyPointCommandType.create(game, producer, target)`).
  - Made units get the rally order on the target unit, and a target that left the game leaves the point where it was last set.
  - The client shows a rally point on a unit only while the producer's owner sees the unit, else where the owner last saw it.
- Production and research:
  - A queue holds `QueueEntry` objects, read front to back with `getQueueEntries(producer)` (`getProducer`, `getSlot`, `getType`, `getTarget`). An entry is valid until its queue changes, with the standard system as long as it is queued.
  - `enqueue(request, producer, type, target)` adds an entry with the `OrderTarget` it is made for (`OrderTarget.NONE` for none), `cancelTraining(request, entry)` removes one and `moveQueueEntry(entry, slot)` moves one (optional, `UnsupportedOperationException`).
  - `isOffered(producer, type)` returns whether a producer offers a unit type: owner, queue, `TRAINS` and a requirement that can be met. The command card and the rally action read it.
  - `setQueueRemainingTime(producer, time)` and `setResearchRemainingTime(producer, time)` change the time left of the started entry and the research.
  - `ProductionAdvancingEvent` and `ResearchAdvancingEvent` set how far a tick advances them (`setAmount`, cancel = no progress).
  - Events: `QueueEntryAddedEvent`, `QueueEntryClearedEvent` with its `ClearCause` (`PRODUCED`, `CANCELLED` or a game's own), `QueueEntryMovedEvent`, `UnitProducedEvent`, `ResearchCompletedEvent`, and `ProductionWaitStartedEvent` (producer and verdict) once when a front entry starts to wait, such as for supply.
  - The standard production places a made unit at a free position around its producer. Producers off the map hold their queue and research.

Cargo:

- Cargo is optional: a game that carries units registers a cargo system (`builder.useSystem(CargoSystem.KEY, context -> new StandardCargoSystem.Builder().build())`); others find none (`game.findSystem(CargoSystem.KEY)`).
  - It holds the passengers of each container: `getCapacity`, `getLoad`, `getPassengerCount`, `getPassengers` (boarding order).
  - `checkLoad(unit, container)` returns an `ActionVerdict` (`NO_ROOM` for a full container); `load(unit, container)` puts the unit inside (`UnitLifecycle.enterContainer`).
  - `unload(unit)` sets one passenger down around its container, `unloadAll(container, x, y)` all of them around a point; each exit takes the collision system's free position around the container.
  - `UnitLoadingEvent` adds a game's own refusals to a load the standard rules allow (`setRefusal(verdict)`); previews ask it too, so its listeners change nothing. Boarding and leaving are the lifecycle's `UnitEnteredContainerEvent` and `UnitExitedContainerEvent`.
  - The standard system reads the capacity and size as the `CARGO_CAPACITY` and `CARGO_SIZE` stats of the types' `cargoCapacity` and `cargoSize`, keeps 8 passenger slots per container (`Builder.setSlotCount`), loads only complete units of the container's owner on the map and gives a passenger its idle order before `UnitEnteredContainerEvent`, so a listener may give it another.
  - Removing a container removes its passengers; a container that sets them down first does so in a `UnitRemovingEvent` listener.
  - With a cargo system the standard ruleset gives the `load` order (the unit takes its target in, or boards it) and the `unload` order (all passengers at a point) their behaviors.
  - With a cargo system the default command card shows load (`L`) and unload (`U`) for units with cargo capacity, and the selection panel shows the passengers of the local player's selected container (`UnitFacets.CARGO`).

Queries and checks:

- The interfaces carry the read-only queries the client and computer players read: queue length and capacity, remaining and total time of a queue entry, a research and a construction, waiting for capacity, costs, cooldowns, kill counts, maximum hit points.
- They carry the checks they share with the systems: `checkTraining`, `checkWaiting`, `checkResearch`, `checkUpgrade`, `checkConstruction` and `checkRallyPoint` return an `ActionVerdict` (allowed, or why not: owner, completion, requirement, resource, capacity, full queue, busy, target, site), and the actions apply the same check.

Status effects and transformation:

- Status effects (optional, `StatusSystem`): a unit holds a status of a kind for a time, with a strength and the player that applied it.
  - A status kind is a `StatusType` the mod declares as a constant and registers in its content (`content.register(new StatusType(ContentId.of("my-mod", "slow")))`); data files cannot declare one.
  - `apply(unit, status, strength, time, source)`, `remove`, `isActive`, `getStrength`/`setStrength`, `getRemainingTime`/`setRemainingTime` (`0` ends the status), `findSource`. The time counts down once per tick, also inside a container and after a type change. A unit that left the game keeps its statuses as they are: they stop, do not end, and the changing calls do nothing.
  - `StandardStatusSystem`: an apply to an active status keeps the larger strength and the longer time and takes the source of the apply; a `StatusAppliedEvent` listener changes that with the setters (the event has the apply's values and the previous ones).
  - A `StatusBehavior` per kind (`StandardStatusSystem.Builder.setBehavior(kind, behavior)`) is called when an apply makes the status active (`start`), each tick while it is active (`update`, before the count down) and when it ends (`end`); a kind without behavior only keeps its values.
  - A game registers the system and its phase: `useSystem(StatusSystem.KEY, context -> new StandardStatusSystem.Builder().setBehavior(burning, new BurningBehavior()).build())` and `addTickPhaseAfter(OrderSystem.KEY, StatusSystem.KEY)`; others find it with `game.findSystem(StatusSystem.KEY)`.
  - Stat effects stay with the mod: a `StatModifier` reads the status of `query.getUnit()`, and a listener of `StatusAppliedEvent` and `StatusEndedEvent` calls `MovementSystem.recalculateSpeed` for a speed stat.
- Transformation is an optional system: a game that uses it registers `TransformationSystem.KEY` (`new StandardTransformationSystem()`, listed as a tick phase); the standard ruleset does not, and without it the player actions answer `UNSUPPORTED`.
  - `checkTransformation(unit, type)`, `startTransformation(unit, type)` (spends the cost), `cancelTransformation(unit)` (back to the previous type, refund), `isTransforming`, `findRunningTransformation`, `getRemainingTime` and `setRemainingTime`.
  - `StandardTransformationSystem` checks the owner, completion, the type's `transformations`, the requirement (`BUILD_UNIT` of the target with the unit as actor; `checkRequirement` in a subclass asks something else) and the cost; `new StandardTransformationSystem(refundPercent)` sets the refund share.
  - The standard commands transform and cancel over the network (`commands.getTransformCommand()`, `getCancelTransformationCommand()`).
  - A unit that becomes a structure checks its site, where it does not block itself, and takes the target type at the start; any other unit takes it at the end. A game whose structures line up differently overrides `findSitePosition` (the unit's position by default), and one whose collision boxes do not lie around the center of the footprint `findUnitPosition` (the center of the site by default).
  - A transforming unit stays complete; it loses its orders (`releaseOrders` in a subclass keeps some, such as the queued ones) and stops where it is. A unit without order when its transformation completes or is cancelled gets the idle order of its type.
  - `TransformationStartingEvent` adds a game's own refusals (`setRefusal(verdict)`); previews ask it too, so its listeners change nothing. Events: `TransformationStartedEvent`, `TransformationCompletedEvent`, `TransformationCancelledEvent`.

Phases:

- A system interface that runs per tick is a `TickPhase` (orders, production, research, construction, movement, collision, projectiles, visibility, triggers, computer players), only by its standard implementation.
  - The interfaces do not force a phase: `addTickPhase(KEY)` lists a system whose instance is a `TickPhase` (checked when a game is created), and a game that runs these steps inside its own sequence implements the interface alone.
  - A system with several points of the tick offers each as a phase on its interface, which a selector picks (`addTickPhase(KEY, selector)`).
  - `addTickPhaseBefore(anchor, ...)` puts a phase right before the first phase of a listed system, `addTickPhaseAfter(anchor, ...)` after its last phase and the phases put after it before, for example a mod phase between two phases of `StandardRuleset`.
- A `PhaseSchedule` names the tick kinds (running, paused, setup) and a period: `PhaseSchedule.RUNNING.withPeriod(8, 0)` runs in the ticks whose game time is a multiple of 8, which is how the computer players' decision interval and the trigger interval work.
- Setup ticks (`Simulation.setupTick()`, before the first tick) run the phases whose schedule names them, such as `PhaseSchedule.RUNNING_AND_SETUP`.
  - A tick listener is called for each one (`TickListener.onSetupTick(game)`, by default without effect). The effects it submits with the tick `TickEffects.SETUP_TICK` play at the next play step.

Motion:

- A game changes motion with the methods of `MovementSystem`; the motion state (`MotionState`) is internal to the engine.
- `MovementSystem` changes motion at once with `translate(unit, dx, dy)` (position, destination and waypoint together), `place(unit, x, y)` (position only), `setHeading(unit, direction)` and `setSpeed(unit, speed)`; a system that cannot throws `UnsupportedOperationException`.
  - `place` keeps the destination, the speed and the heading; `stop(unit)` afterwards keeps the unit at the new position.
- `MovementSystem.setImmovable(unit, true)` stops a unit where it is and makes it hold its position (`isImmovable`): the standard collision does not push it and the standard placement counts it as a blocker; a destination or `setImmovable(unit, false)` ends it.
- `PathfindingSystem.hasRoom(unit, x, y)` and `isClear(unit, fromX, fromY, toX, toY)` answer for the unit's size and movement layer; `StraightLinePathfinding` answers `true`.
- A unit in the game off the map (`Unit.isInWorld()` is `false`) runs no order behavior and is no path obstacle.
- A projectile system with its own motion model returns `null` from `ProjectileSystem.findMotionState()` (the default). The engine then neither moves nor shows its projectiles, and the game draws them itself.

Systems with resources:

- A system that holds resources outside the game, such as a script machine, implements `AutoCloseable`.
- When `Game.create` fails, it closes every system whose `attach` was called in reverse attach order and adds a failure while closing to the thrown one as suppressed.
- Whoever creates a game closes it after its last tick (`Game.close()`), which closes these systems in reverse attach order. The engine's scenes, network games and playbacks close the games they create; a mod closes the games it creates itself.

#### 2.2.5 Events

- A system publishes what happens as events on the game's event bus (`game.getEvents()`): a post event says what happened, a pre event asks before it happens.
- A system adds its listeners in its `attach` (`game.getEvents().addListener(UnitRemovedEvent.TYPE, this::onUnitRemoved)`); other listeners come from `GameDefinition.Builder.addEventListeners((context, events) -> ...)`, after the systems.
- Listeners run in registration order; a pre event calls every listener, also after one cancelled it, so a listener that cares checks `isCancelled()` and a later listener may change the answer.
- A system interface says which events an implementation publishes at the points where its rules have them; a Standard system's class description names those it publishes.
- Engine events of the simulation: the unit lifecycle (below), `UnitBlockingEvent` (`setBlocking`, also asked by searches and previews), `UnitConcealingEvent` (`setConcealed`, `setDetectingPlayers`), `PlayerOutcomeDecidedEvent`, `PlayerRelationChangedEvent`, `PlayerDepartedEvent`, `QueueEntryMovedEvent`, `QueueEntryClearedEvent`, `TriggerMessageSentEvent` and the combat events:
  - `WeaponRangingEvent` (`setRange`, also asked by range previews), `WeaponFiringEvent` (cancel = no shot, no cooldown), `WeaponFiredEvent` (after the launch, with the projectile or `null` for a hit at once), `WeaponHittingEvent` (cancel = miss);
  - `UnitDamagingEvent` (`setDamage`, every damage with its credit and damage kind or `null`), `UnitDamagedEvent` (damage, absorbed damage, previous hit points, lethal; before a lethal hit removes the unit);
  - `ProjectileLaunchedEvent` and `ProjectileEndedEvent` (hit or vanished, with its last position), both with the credit of source unit, source player and weapon.
- Orders, movement, collision and paths: `OrderIssuingEvent` (`setOrderType`, `setTarget`, `setQueued`, `setRefusal`), `OrderIssuedEvent`, `OrderStartedEvent`, `OrderRefusedEvent`, `UnitSteppingEvent` (`setPosition`, cancel = the unit stays), `UnitPushingEvent` (`setPush` with a `PushKind`: `UNIT`, `OTHER_UNIT`, `BOTH`, `NONE`) and `PathFailedEvent`.
- Production, research, construction, cargo, statuses and transformation: the events named in [section 2.2.4](#224-systems-roles-and-phases).
- A post event that the client may present has a copier and compares by value: `EventType.post(name, Event.class, Event::new, Event::copy)`, with `copy(source, target)` filling the target from the source's getters and `equals`/`hashCode` over the event's values (`PostEvent.combineHash`). Every engine post event has both; a type without a copier is not presentable.

Example: [`ProductionPause`](../mods/example/src/main/java/org/fogofwarlabs/sc4j/example/rules/ProductionPause.java) cancels the `ProductionAdvancingEvent` of a paused producer and resumes a producer at its `UnitOwnerChangedEvent`.

#### 2.2.6 Unit lifecycle

`game.getUnitLifecycle()` is the only way a unit enters or leaves the game:

- `spawn(owner, type, x, y)`, or with a `UnitPlacement`, such as the collision system, for the free position nearest to the point.
- `complete(unit)`, `beginConstruction(unit)`.
- `restartConstruction(unit)`: a complete unit under construction again, such as a unit that morphs into a building. It leaves the completed counts and provided capacity until it is completed again; the standard construction system builds it for its type's build time.
- `remove(unit, RemovalCause)`: `DEATH`, `CANCELLED`, `DEPLETED`, `REMOVED`, or a cause of the mod's own; `remove(unit, cause, credit)` also names who is credited (`DamageCredit`: attacking unit, its owner, weapon).
- `transfer(unit, newOwner)`: `null` for an owner the game has no player for, such as a neutral or raw owner slot; the unit then counts towards no player.
- `setType(unit, type)`: `null` moves the unit to no type, for a game whose own type value of a unit leaves the content; the listeners receive `UnitTypeChangedEvent`, whose previous type may be `null`.

Dying units:

- A unit that dies stays `DYING` for its type's `dyingTime` (or the dying time of `remove(unit, cause, ticks)`) to play its death.
- Every listener has received `UnitRemovedEvent` and no gameplay iteration or reference sees the unit, while the animation system plays `AnimationKind.DEATH` and the client draws it (`GameView.getDyingUnits()`).
- The slot is freed at the end of the tick its release time is reached, or by `release(unit)`; `UnitReleasedEvent` announces it just before, as it does for a unit removed without dying time.
- A unit removed with `removeUntilReleased(unit, cause)` has no release time and stays dying until the game calls `release(unit)`, for example when the death animation it runs ends.

Listeners and counts:

- A game whose own sequence allocates units in two steps (with the allocator its pool layout gets) announces each one with `announceSpawn(unit, owner, type)` (`null` owner for an owner the game has no player for), then completes it or begins its construction; the listeners and the player actions see it like a spawned unit.
- The lifecycle publishes each step: `UnitSpawnedEvent`, `UnitCompletedEvent`, `UnitConstructionRestartedEvent`, `UnitOwnerChangedEvent` (previous owner, may be `null`), `UnitTypeChangedEvent`, `UnitRemovedEvent` (cause, credit) and `UnitReleasedEvent`.
- Before a removal it asks `UnitRemovingEvent`; a cancelled removal keeps the unit in the game as the listeners left it, and no `UnitRemovedEvent` follows.
- Systems keep their own per-unit state from these events, for example the capacity a unit uses and provides, its entry in the spatial index, its idle order and its production queue.
- The lifecycle keeps the unit counts of the players (`PlayerProperties.UNIT_COUNT`, `COMPLETED_UNIT_COUNT`), unless the game keeps them under its own rules (`GameDefinition.Builder.setCountingUnits(false)`) and writes the two columns itself.
- Triggers, map placement and production spawn through the lifecycle, so a mod that replaces a default system keeps spawning, removal, counts and victory.

#### 2.2.7 Players and outcome

- `game.getRelations()` (`PlayerRelations`) says how players treat each other: `isAlly`, `isEnemy`, `sharesVision`, and `getAllies`/`getEnemies`/`getVisionRecipients` as `PlayerSet`s.
- The game sets them from the setup (one team: allies sharing vision; other teams and slots without team: enemies; neutral and observer slots: neutral), and triggers or the mod's rules change them with `setRelation` and `setSharedVision`.
- Each change of a pair is announced with `PlayerRelationChangedEvent` (the player, the other player, the relation and the shared vision after it); the setup's relations are not.
- Combat, visibility, triggers and computer players read them; no system keeps a copy.
- `game.getOutcome()` (`GameOutcome`) holds each player's `PlayerOutcome`, `decide(player, outcome)` and `isGameOver()`; each decision is announced with `PlayerOutcomeDecidedEvent`.
  - The game is over when every participant is decided: the slots a person or a computer plays (`ControllerKind.isPlaying()`), not a neutral or an observer slot.
- When the participant who plays a player leaves a network game, the game publishes `PlayerDepartedEvent` at the tick every machine agreed on, also in a replay; the engine decides nothing, a listener of the game does (such as `decide(player, PlayerOutcome.DEFEAT)`).
  - A listener that needs the game is added by an initializer (`GameDefinition.Builder.addInitializer`, `game.getEvents().addListener(...)`), as [`ExampleRules`](../mods/example/src/main/java/org/fogofwarlabs/sc4j/example/rules/ExampleRules.java) defeats a leaver.

#### 2.2.8 Animations and effects

Visual state:

- Every entity of an animated kind has the visual component (`VisualState`, columns the animation system declares): the visual type it shows, its frame and its running animation, hashed and snapshotted with the pool.
- The engine default `StandardAnimationSystem` is built with `new StandardAnimationSystem.Builder().addBinding(new UnitVisualBinding()).addBinding(new ProjectileVisualBinding()).setServices(services).build()` and runs as its own tick phase (`addTickPhase(AnimationSystem.KEY)`, usually last).
- A `VisualBinding` names a kind and fills one `VisualSelection` per entity and tick (`bind(entity, selection)`): the visual it shows, the animation it plays and whether that animation starts again (`setRestarted(true)`).
  - Units show their type's `visual` and play `death` while dying, `construct` under construction, `attack` while their order target is in range, `walk` while they move and `idle` otherwise.
  - `new UnitVisualBinding(attackTime)` plays `attack` only for that many ticks after each weapon shot of the unit and `idle` between shots; the default (`UnitVisualBinding.NO_ATTACK_TIME`) plays it while the target is in range.
  - `UnitVisualBinding` is a class a game extends: it overrides `getAttackTime(unit)` (such as one time per unit type), `findVisualType(unit)` or `selectAnimation(unit)` to change one rule and keep the others.
  - Projectiles show the `visual` of their motion profile.
  - A binding that keeps values of its own declares their columns (`VisualBinding.declareColumns(registrar)`).
- A binding chooses per kind whether the visual columns reset when a slot is allocated or keep their values until the game initializes the slot (`VisualBinding.getColumnReset()`), and whether a visual type change keeps the animation (`isAnimationKeptOnVisualChange()`).
- The client draws each entity from `UnitView.findVisualType()`/`findAnimationKind()`/`getVisualFrame()` (`UnitSpriteLayer` over `VisualSprites.open(resources, definition, pool, MaterialSelector.STANDARD)`); it picks only the facing row.
  - An animation of a set can have its own sprite sheet and facing rows (`AnimationSet.Builder.setAnimation(kind, program, start, sheet, facings)`, an `AnimationClip`); `VisualSprites.findSprite(visual, kind)` gives the sprite of that sheet, or the visual's sprite.
  - A game picks the shown frame itself by overriding `UnitSpriteLayer.selectFrame(unitView, sprite, projection)`, such as by progress over the frames and start ticks of one pass of an animation (`AnimationClip.findTimeline()`, a `ClipTimeline`), and the frame of a remembered unit by overriding `selectSightingFrame(sighting, sprite, projection)`.
- A sprite's anchor goes on the projected world position of its entity; the anchor and the frame offsets are pixels of the picture.

Interpreters:

- The programs run on the system's interpreter (`AnimationInterpreter`), the engine `AnimationRunner` unless `StandardAnimationSystem.Builder.setInterpreter(factory)` gives a game's own.
- `VisualState` is the contract an interpreter runs on:
  - public reads and writes of every animation value (program, set, kind, position, wait, call depth and entries, running);
  - raw values for a game's own program identity and byte offsets (`getRawProgram`/`setRawProgram`, the set and kind alike);
  - a start that keeps the call stack (`startKeepingCallStack`);
  - a start of raw values that keeps or clears the call stack by a flag (`startRaw(entity, set, kind, program, position, keepCallStack)`);
  - a visual type change that keeps the animation (`setVisualTypeKeepingAnimation`).
- A game's own interpreter reuses the parts of the engine runner that do not depend on the programs: the wait countdown of an update (`VisualState.countDown(entity)`) and the contexts of nested updates (`ContextStack`).
- A pool outside a game (a system's private pool) has the visual component too: the pool is created with the column keys (`VisualColumns.getKeys()`).
  - `new VisualState(pool, content, columns)` shares the visual types and animations of the game content.
  - `new VisualState(pool, TypeRegistry.of("visual type", types), AnimationLibrary.EMPTY, columns)` uses visual types no content holds.
- Gameplay operations take no instruction limit: the runner owns the budget of an update (`StandardAnimationSystem.Builder.setInstructionLimit`, `AnimationSystem.getInstructionLimit()`), and a nested update an instruction starts shares it.

Effects:

- Instructions act on the animated entity through the context (`context.getAnimated()`, an `Animated`: entity, visual type, frame, `showFrame`; `context.getCallStack()`).
- They reach the rest of the game through effect services they look up by interface (`context.require(SoundEffects.class)`).
- The engine services are `SoundEffects`, `MovementEffects` and `WeaponEffects` (`FireWeapon` takes a weapon mount index of the unit), with the defaults `StandardSoundEffects`, `StandardMovementEffects(motionModel)` and `StandardWeaponEffects`.
- `StandardWeaponEffects` fires the mount of the index in `getMounts(unit)` through the combat system (`fireWeapon(unit, mount, target)`, which checks its cooldown and range).
- Overlays and other child visuals are entities of a game's own kind, with its own instruction and service.
- A game adds an effect by declaring its own `AnimationService` interface, registering an implementation in `new AnimationServices.Builder().add(TorchEffects.class, torches)` and calling it from its own instruction; no engine interface changes.

Sounds:

- Sounds play on the client through the tick effect journal: `simulation.addTickListener(new SoundEffectListener(simulation.getEffects(), player))`.
- The listener takes the `SoundEffects` a game registers as its system, one object per game (`useSystem(SoundEffects.KEY, context -> new StandardSoundEffects(valueTaker))`), or else the sound service of its animation system.
  - A game whose own animation interpreter raises its sounds registers them as its system, takes them with `game.getSystem(SoundEffects.KEY)` and uses the same listener.
  - A game that registers them both ways registers one object (its animation system's factory passes `context.require(SoundEffects.KEY)` to its services); the listener refuses two different ones.
- A client that adds the listener after the game's setup ticks ran calls its `onSetupTick(game)` once to submit the sounds those ticks left held.
- A client that runs ticks without presenting them, such as a muted seek or a fast forward, switches the journal off for them (`simulation.getEffects().setPresenting(false)`).
  - Their effects are neither queued nor played, so presenting resumes without a burst of them, and a rollback that runs such a tick again skips them as duplicates.
  - `dropQueued()` drops the queued effects that did not play yet.
- The journal keeps the effects a tick submits and plays them after the driver's ticks at its play step, `simulation.getEffects().play()`, which `GameScreen.update` calls at each frame and a client without the game screen calls after its session's update.
- The play step may come after later ticks, so an effect takes the values it shows when it is submitted; a sound's source entity may by then be freed and its slot taken by another entity.
- A tick that runs again plays no sound twice, and two equal sounds one source raises in one tick both play. The sounds without a source (`findSource(index)` is `null`, such as a sound a game plays at a map position) count as one source.
- The `SoundPlayer` gets each sound as a `SoundEffect` (`play(effect)`): the entity that made it (`null` for a sound without a source), its sound type, its position and the values the game took when it raised the sound (`effect.findValues(Voice.class)`, `requireValues`). A game's playback rules, such as a limit per source or a voice chosen from the state at raise time, run there.
- `play` returns the sound's `SoundPlayback` if it can be stopped (the engine client's `PlayingSound`, which `SoundChannels.play` returns), `null` otherwise.
- When the new run of a tick no longer raises a sound that played, the listener stops its playback (`SoundPlayback.stop()`) if at least a quarter second of it is left; `new SoundEffectListener(journal, player, minimumStoppedRemainderNanos)` sets another minimum.
- `new StandardSoundEffects(valueTaker)` takes those values with a `SoundValueTaker` when an animation raises the sound (`takeValues(game, animated, sound)`); a game's own `SoundEffects` gives them through `findValues(index)`, which is `null` by default.

Presentation events:

- The client receives the post events of the shown simulation from a presentation bus (`PresentationEventBus`, default `StandardPresentationEventBus`), not on the game's event bus: `scene.getPresentationEvents().addListener(UnitCompletedEvent.TYPE, listener, Delivery.PREDICTED)` returns a `Subscription` that only closes.
- A `PresentationListener` has `onEvent(event)`, `onRetracted(event)` and `onResync()`; the events come at the journal's play step (`TickEffects.play()`), in publish order, read-only and with the values of their tick.
- `Delivery.PREDICTED` delivers an event right after its tick ran. When the tick runs again, an event it publishes again with the same values stays, and one it does not is retracted (`onRetracted`, before the new ones of that tick).
- `Delivery.CONFIRMED` delivers an event once its tick is confirmed (`Simulation.confirm`, `confirmEffects` in a replay), with the values of the tick's last run, and never retracts it.
- A subscription receives only the events from its subscription tick on, and only their retractions: the setup tick for a game not started, the current tick while a replay runs confirmed ticks again, else the frontier.
- `onResync()` comes after ticks that ran without presenting (a seek), after a restore to a confirmed tick and after the bus moved to another simulation; the listener then reads the current state again instead of waiting for missed events.
- A delivered event keeps its values while a rollback can still retract it, and `onRetracted` gets the same object. Once its tick is confirmed the bus reuses the object for a later event of its type, so a listener that keys what it shows by the event object drops that key when the object comes again.
- The default session scene attaches its bus to the shown session's simulation at each opened screen and passes it to the screen's parts (`GameScreen.Builder.setPresentationEvents(bus)`, read with `PartContext.findPresentationEvents()`); the subscriptions stay when it shows another session. A client of its own creates a `StandardPresentationEventBus`, attaches it (`attach(simulation)`) on the thread that plays the effects and detaches it at the end.
- `ProjectileSpriteLayer` takes the bus (`new ProjectileSpriteLayer(canvas, view, bus, sprites, impacts)`): a launch adds a flight, an end plays the impact, and closing the layer closes its subscriptions.
- Example: the example client's `WatchScene` names the winner from the confirmed `PlayerOutcomeDecidedEvent`s of its scene's bus.

#### 2.2.9 New games

- `GameSetup`: map `MapReference`, `PlayerSlot`s with slot, controller kind, team, colour, faction, and the seed.
- A team is a `Team` value: `Team.of(number)`, or `Team.NONE` for a slot that plays for itself; `team.isAlliedWith(other)` holds for the same team other than `NONE`. The teams a slot can choose are the game's own rules (`RoomRules.allows`).
- The player count, the size of the per-player tables, is the highest slot plus one, or a fixed `setPlayerCount` for rules with fixed slots.
- `Game.create(definition, setup)` resolves the map, creates and attaches the systems, runs the initializers (start resources, available units) and then the map populator.
- The map populator places the map's content settings, its preplaced units (resource containers with their resources) and each faction's town hall and start units at the start locations, all through the unit lifecycle.

Example: [`ExampleGames`](../mods/example/src/main/java/org/fogofwarlabs/sc4j/example/game/ExampleGames.java).

#### 2.2.10 Triggers

- The standard ruleset's trigger system runs the triggers of the game's map (`StandardMapData`) after the settings' own (`addTriggers`).
- It decides in the game's outcome; `game.getOutcome().isGameOver()` and `game.getOutcome().getOutcome(player)` (`VICTORY`, `DEFEAT`, `DRAW`) end the loops.
- A `Trigger` holds its players (some slots, or every participant with `forAllPlayers`), `TriggerCondition` and `TriggerAction` objects with their own typed fields, and whether it repeats.
- Engine conditions (`engine.trigger.condition`): `ConstantCondition`, `ElapsedTimeCondition`, `UnitCountCondition` (a `TriggerUnitFilter` of players, unit type, tag and `WorldRegion`; with a region: whether units are in it), `OpponentsDefeatedCondition`, `TimerCondition`, `ResourceAmountCondition`, `VariableCondition`.
- Engine actions (`engine.trigger.action`): `OutcomeAction` (victory, defeat or draw in `GameOutcome`; JSON `victory`, `defeat`, `draw`), `DisplayTextAction`, `SetTimerAction`, `PauseTimerAction`, `WaitAction`, `RepeatTriggerAction`, `SetVariableAction`, `SetResourceAction` (`EconomySystem`), `CreateUnitsAction`, `RemoveUnitsAction` (with a `RemovalCause`; JSON `remove-units`, `kill-units`), `GiveUnitsAction` (all through `UnitLifecycle`), `OrderUnitsAction` (`OrderSystem.assignOrder`, aimed at the center of a region or at nothing), `MoveRegionAction` and `SetRelationAction` (`PlayerRelations`).
- An action on the units of a filter extends `UnitAction`, the engine's and a mod's alike: it implements `apply(context, unit)`, which `UnitAction` calls for each unit in pool order up to the limit, also when units leave the game meanwhile.
- `Comparison` compares a value with an amount in a condition, `ValueOperation` (`SET`, `ADD`, `SUBTRACT`) changes a value by an amount in an action.

Players:

- A `PlayerSelector` names the players of a condition or action: `CURRENT` (whose triggers run), `ALL` (the participants), `ALLIES` and `ENEMIES` (by the current relations), `NEUTRAL`, `ofSlot(index)`, `ofTeam(team)`.
- A mod names others by implementing `selects(context, player)`: `PlayerSelector leader = (context, player) -> player == ranking.findLeader(context.getGame())`.
- Every condition and action works on each selected player: counts and amounts are summed, an outcome, a message, units or a resource amount go to each. A receiver, such as the target of `GiveUnitsAction`, is the first selected player.
- A condition whose selector names no player of the game does not hold.

Variables:

- A `TriggerVariable` is an `int` the triggers keep, such as a wave counter or a switch: a name, a `TriggerVariableScope` (`GAME`: one value, `PLAYER`: one value per player) and a start value.
- `game.getSystem(TriggerVariables.KEY)` holds the values, hashed and snapshotted; any system, command or HUD reads them there: `get(variable)`, `get(player, variable)`, and `set` for the simulation.
- The standard ruleset takes the variables of `StandardRulesetSettings.Builder.addVariables`, then those of the map (`setMapVariables`, by default `StandardMapData.getVariables()`).

Context and timers:

- A condition reads a `TriggerContext`: game and current player, plus the optional services `findTimers` (`TriggerTimers`), `findMessages` (`TriggerMessages`) and `findRegions` (`TriggerRegions`), which return `null` by default.
- A game's own trigger system implements only `getGame` and `findCurrentPlayer`; the engine timer and message conditions and actions (`requireTimers`, `requireMessages`) fail on a context without them.
- The standard trigger system has `setTimerCount` standard timers (`StandardTriggerTimers`, in ticks) or the game's own `TriggerTimers` (`setTimers`, for example timers in the game's own memory, hashed and snapshotted with it), and `setInterval`.
- Timers count in their own time unit, such as game seconds: they convert the ticks of `countDown(ticks)` and give the elapsed time in that unit (`getElapsedTime(game)`, game ticks by default), which `ElapsedTimeCondition` compares; `TimerCondition` and `SetTimerAction` use the same unit.
- A paused timer (`setPaused`, `PauseTimerAction`) keeps its time until it is resumed; setting it does not resume it.
- Waits count in the game's wait unit (`setWaitUnit`, a `TriggerWaitUnit` that converts the ticks of the interval, ticks by default).
  - The system counts every wait down once per update by `TriggerContext.getWaitCountdown()`, and `WaitAction` waits in that unit.
  - A wait of `TriggerWait.WITHOUT_EXPIRY` runs until the game ends it.

Records and running triggers:

- The conditions and actions of a trigger are its `TriggerRecords`, read on every run: a fixed list (`addCondition`, `addAction`) or records the game changes while it runs (`Trigger.Builder.setRecords`).
- The execution state of a trigger for a player (whether its actions run, action index, wait, repeating, done) is a `RunningTrigger`, an interface.
- The standard system tests the conditions only while the actions do not run (`isRunningActions()`), so a trigger whose action does not finish resumes at it, also at the first action, without its conditions.
- The standard system creates `StandardRunningTrigger`s, hashed and snapshotted, or the game's own over that state in its memory (`StandardTriggerSystem.Builder.setRunningTriggerFactory((trigger, triggerIndex, player) -> ...)`), which it reads and writes on every run, so memory writes take effect at once.
- A game that walks its triggers itself passes its own running triggers to the engine actions.
- The wait of a running trigger is a `TriggerWait` (`getWait()`): its own in `StandardRunningTrigger`, or, in the game's own running triggers, one that an owner wider than the trigger shares, such as all triggers of a player.
  - `canStartWait()` returns whether a wait action can start a wait now, so the owner's wait blocks the wait actions of its other triggers.
  - The system counts a shared wait down once (it takes each wait once at attach, by identity).
- A game's own condition or action is a class implementing the interface; its map format reads and writes it by name: `JsonTriggerTypes.createStandardBuilder().addCondition("daytime", fields -> new DaytimeCondition(fields.getInt("hour", 0)), writer)`, where the writer writes the fields of a `DaytimeCondition` and declines other conditions, then `new JsonMapLoader(schema, types, sections)`.
  - A game's own player selector joins the map format the same way (`addPlayerSelector`), and every condition and action takes it.
  - Readers and writers reach the data of the map, such as a mod section, with `fields.findMapData(key)` and `requireMapData(key)`.

Regions:

- Areas are `WorldRegion`s (`RectangleRegion` by default, in world units). A region is part of its map, which every game of the map shares, and never changes.
- A game moves a region in its own state, the context's optional `findRegions` (`TriggerRegions`):
  - `resolve(region)` gives the region with the game's current bounds;
  - `move(region, centerX, centerY)` centers it at a point;
  - a `RegionChangeListener` (`addChangeListener`) is called for each move and each restore that moved a region.
- The standard trigger system moves the regions of `setMovableRegions` (`StandardTriggerRegions`: the region's shape at an offset, hashed and snapshotted) or uses the game's own `TriggerRegions` (`setRegions`).
- The standard ruleset passes the map's locations, or those of `StandardRulesetSettings.Builder.setMapRegions` for a map format of the mod's own.
- `MoveRegionAction` centers a region on the first unit a `TriggerUnitFilter` names (JSON `move-location`).
- The engine conditions and actions read every region through `TriggerContext.resolveRegion` on every run, so a moved region selects and creates units at its new place.

#### 2.2.11 Mechanics of your own

- Values changed by upgrades or effects: a `Stat<S>` of a subject kind registered after the engine stats (`ContentRegistry.register(new Stat<>(ContentId.of("my-mod", "..."), UnitType.KIND))`) with `StatModifier`s (`ContentRegistry.addModifier`, for example `new UpgradeLevelModifier<>(armorUpgrade, 1, soldier)`).
  - A modifier reads a `StatQuery`: game, player, subject, unit type, unit; `query.getGame()` reaches any game state, such as a system's.
  - A query may name no subject (`set(player, null, unitType, unit)`), such as a weapon factor of a unit type whatever its weapon: the modifiers of every subject apply to it, those of listed subjects do not.
  - A mod's own modifier reads the subject with `findSubject()` and decides whether it applies to a query without subject; `getSubject()` throws for one.
  - The content's `ContentRules` (`ContentDefinition.getRules()`) holds the modifiers and the damage layers; systems apply it (`rules.apply(stat, query, value)`).
- Requirements: a `RequirementAction<T>` is an open key with the content kind of its types and an optional built-in condition (the engine declares `BUILD_UNIT`, `RESEARCH_UPGRADE`, `RESEARCH_TECH`, `USE_TECH`, `ISSUE_ORDER`).
  - A `RequirementCondition` tests a `RequirementContext` (player, acting unit, type, content).
  - `DeclarativeRequirements.Builder.require(action, type, Requirement.allOf(...))`.
- Per-type and per-player values: a `TypeProperty` added to a kind (`ContentRegistry.addProperty`, `addPlayerProperty`), or a whole kind of the mod's own (`addKind`).
- Per-unit values: a column the mod's system declares for `Unit.KIND` (package `engine.column`, references in `EntityRefColumn`s), or a field of an own `Unit` subclass set with `setEntityFactory`.
- A whole entity kind of the mod's own (`addEntityKind`) with its columns and systems; systems read the used slots in allocation order with `EntityPool.findFirstUsed`/`findNextUsed`.
- Damage layers before hit points (shields, armour plates): a `DamageLayer` added per unit type with `ContentRegistry.addDamageLayer`, shared by every game and given the game at each call. The standard combat system asks layers in chain order, and the HUD shows a bar per layer.
- Terrain kinds: a `MovementLayer` of the mod's own (`content.register(naval)`, `MovementLayerProperties.PATHING`, `COLLISION`) whose units pass the walk cells the map names in its legend (`"passable": ["my-mod:naval"]`). The path finding keeps one clearance per layer with pathing, so a naval unit paths over water only.
- Movement: a subclass of `StandardMovementSystem` (its motion step over `MotionModel` and `MotionStep`), a `UnitSteppingEvent` listener that moves or cancels the prospective step, or an own movement system.

#### 2.2.12 Abilities and energy

An ability is an order type that a unit type lists in `abilities`; its values are order type properties (`OrderProperties.ENERGY_COST`, `COOLDOWN`, `CAST_RANGE`, `TARGETS`). Both systems are optional and the standard ruleset registers neither.

```java
registration.getGameDefinition()
        .useSystem(EnergySystem.KEY, context -> new StandardEnergySystem())
        .useSystem(AbilitySystem.KEY, context -> new StandardAbilitySystem.Builder().setEffect(heal, new HealEffect()).build())
        .addTickPhaseAfter(ProductionSystem.KEY, EnergySystem.KEY);
settings.addBehaviors((game, behaviors) -> behaviors.register(heal, new CastBehavior(game.getSystem(AbilitySystem.KEY))));
```

- `EnergySystem` holds the energy of the units in the engine's fixed-point format (`FixedPointUtils.ONE` is one point): `getEnergy`, `getMaximumEnergy`, `setEnergy` (clamped to the maximum) and `spend` (`false` when the unit has less). It publishes no events.
  - The maximum is the type's `maximumEnergy` after the owner's `Stat.MAXIMUM_ENERGY` modifiers, such as a `TechResearchedModifier`.
  - `StandardEnergySystem` gives a spawned unit its type's `startEnergy`; its tick phase adds `energyRegeneration` to complete units, also inside containers, and lowers energy above the maximum, such as after a type change.
- `AbilitySystem` answers `check(caster, ability, target)` and `cast(caster, ability, target)` with an `ActionVerdict`, plus `isInRange`, `getCooldown` and `setCooldown`.
  - Refusals: `NOT_OWNED`, `UNSUPPORTED` (the type does not list the ability), `NOT_COMPLETE`, `NOT_ENOUGH_ENERGY`, `COOLING_DOWN`, `INVALID_TARGET`, then the effect's own check.
  - A `cast` spends the cost, starts the cooldown, applies the ability's `AbilityEffect` and publishes `AbilityCastEvent`; there is no pre event. An ability without effect only pays and starts its cooldown, and a listener of the event may act on it.
  - `AbilityEffect.check(cast)` and `apply(cast)` read an `AbilityCast`: caster, ability, target, target point and `affects(unit)` (the ability's `targets` filter seen from the caster's owner).
  - The range is the gap between the unit bounds for a unit target and the distance to a point target; an ability of target kind `none` is aimed at the caster and always in range.
  - The standard system keeps one cooldown per listed ability; a unit whose type changes keeps the cooldowns of the abilities both types list.
- `CastBehavior` moves the unit into range, uses the ability there and ends the order; it ends the order when the check refuses. An ability of target kind `none` is used at once.
- An issued ability order passes the `ISSUE_ORDER` requirement like any order; a game that refuses it earlier, such as out of energy, asks `check` in its client and computer players or in an `OrderIssuingEvent` listener.

### 2.3 Add commands and orders

Goal: the orders units carry out and the commands players send.

1. Declare the order types in `content.json` or create them in code ([section 2.3.1](#231-orders)).
2. Give each order type its behavior, through the standard ruleset or the order system.
3. Send commands through the game session's `CommandSink` ([section 2.3.3](#233-commands)).

```java
StandardCommands commands = ruleset.getCommands();
TrainUnitCommandType train = commands.getTrainCommand();

sink.submit(player, train, train.create(game, building, type));
```

Result: the command travels with the tick inputs, runs at the same tick on every machine and trains the unit through the player actions.

Example: [`ExampleOrders`](../mods/example/src/main/java/org/fogofwarlabs/sc4j/example/order/ExampleOrders.java) and the example's own command [`SetTickRateCommandType`](../mods/example/src/main/java/org/fogofwarlabs/sc4j/example/order/SetTickRateCommandType.java).

#### 2.3.1 Orders

- The standard order types (`idle`, `guard`, `move`, `stop`, `attack`, `attack-move`, `patrol`, `hold-position`, `gather`, `return-resources`, `build`, `load`, `unload`) are declared in the `orders` section of `content.json` with their `targetKind` (`none`, `point`, `unit`, `point-or-unit`), or created and registered with `StandardOrders.create("my-mod").register(content)`. `StandardOrders.find(schema)` finds the declared ones; only `move` is required. The ruleset gives them their engine behaviors.
- The enum `StandardOrder` names the engine orders: `orders.getType(StandardOrder.MOVE)`, or `findType(order)`, which gives `null` for an order the content does not declare.
- An `OrderType` is content with `interruptible`, `queueable` (both default `true`) and a `targetKind` (`OrderTargetKind`: `NONE`, `POINT`, `UNIT`, `POINT_OR_UNIT`, the default), and as an ability `energyCost`, `cooldown`, `castRange` and `targets` ([section 2.2.12](#2212-abilities-and-energy)).
- Its `OrderBehavior` (`MoveBehavior`, `AttackBehavior`, `GatherBehavior`, `BuildBehavior`, ...) is registered per game, by the ruleset or with `new StandardOrderSystem((game, behaviors) -> behaviors.register(move, new MoveBehavior(16)))` (arrival distance 16 world units).
- An order is aimed at an `OrderTarget`: `NONE`, `ofPoint`, `ofUnit`, `of(x, y, unit)`; a `MutableOrderTarget` is kept for hot paths, and `OrderContext.getScratchTarget()` in behaviors.
- A target may carry a content operand, such as the building type of a build order (`of(x, y, unit, operand)`, `ofOperand`, `MutableOrderTarget.setOperand`, read with `findOperand()` or `findOperand(UnitType.KIND)`; `IssueOrderCommandType` carries it).
  - The standard order system keeps the operand with the current and each queued order.
  - A behavior reads it with `OrderSystem.findOrderOperand(unit)` (`null` from a system that keeps none).
- `OrderSystem.issue(request, unit, type, target, queued)` runs the system's `OrderValidator` (default `StandardOrderValidator`: target kind, queueable, interruptible, the `ISSUE_ORDER` requirement) and returns the `ActionVerdict`: `QUEUE_FULL` for a queued order, a preview too, when no queued order is left.
- Commands and computer players reach it through `PlayerActions.issueOrder`, which checks the owner first.
- The standard order system asks `OrderIssuingEvent` for an order the validator allowed and gives the order as the listeners left it, without a second check; a preview asks no listener.
- It announces a given order with `OrderIssuedEvent` (issued or assigned; a replacing order once it started) and an order not given with `OrderRefusedEvent` (validator, listener or `QUEUE_FULL`); a behavior that finds its current order cannot be carried out announces it the same way before the order ends.
- `OrderStartedEvent` is published for each order that became current, before its start: a replacing order, a queued order when its turn comes, or the idle order.
- `OrderSystem.getQueuedOrders(unit)` reads the orders after the current one, first to last, as read-only `QueuedOrder`s (`getType`, `getTargetX`, `getTargetY`, `findTargetUnit`, `findOperand`).
- A behavior or system moves a unit to its next order unchecked with `assignOrder(unit, type, target)` and appends an order unchecked with `assignOrder(unit, type, target, true)`.
- `checkAssignment(unit, type, target, queued)` answers the same without giving the order (the standard system: `QUEUE_FULL` for a queued order when no queued order is left).
- A game's own order system implements the form with `queued`, which the form without it calls (an override of the form without it gives the same result), and overrides `checkAssignment` when it refuses an assigned order.
- A game adds an order type with its behavior through `StandardRulesetSettings.Builder.addBehaviors` and validates its own rules with `new StandardOrderSystem(behaviors, MyValidator::new)`.

#### 2.3.2 Player actions

`game.getPlayerActions()` (`PlayerActions`) is what a player does: `issueOrder`, `issueGroupOrder`, `assignOrder`, `train`, `research`, `upgrade`, `build`, `cancelTraining`, `cancelConstruction`, `cancelResearch`, `transform`, `cancelTransformation`, `setRallyPoint`, `surrender`, each returning the `ActionVerdict` of what it did, and the `check*` methods without action.

Requests:

- Each action takes an `ActionRequest`: the player, the command type that carries the action (`ActionRequest.ofCommand(player, commandType)`, as the engine command types pass it) or none (`actions.getRequest(player)`, one per player, for a computer player and the game's own rules), and whether it is a preview (`request.getPreview()`).
- A check runs as a preview, and an action with a preview request only checks.
- A client checks a command before it submits it with the preview of the command's request (`ActionRequest.ofCommand(player, commandType).getPreview()`), as the engine client actions do, so the check gets the verdict the command gets when it executes.
- The player actions check that the player owns the acting unit, and the system checks the rest. The order validator receives the request, so a game tells commands, computer players and previews apart.

Production actions:

- `train`, `research`, `upgrade`, `cancelTraining`, `cancelConstruction`, `cancelResearch`, `transform` and `cancelTransformation` pass the request on to the production, research, construction and transformation systems, as `build` does, for example to `ProductionSystem.enqueue(request, producer, type, target)`; the `check*` methods pass its preview. `getTransformationOffers(unit)` lists the transformations of the unit's type.
- A game whose production rules depend on the command, such as its own command checks or separate commands that cancel a tech and an upgrade, overrides the methods of the systems that take the request.

Group orders:

- `issueGroupOrder(request, units, type, target, queued, resolver, state, verdicts)` orders each unit on its own: an `OrderResolver` picks the order each unit takes (`null` leaves it out), the order system gives it (`OrderSystem.issue(group, unit, type)`), and a reused `GroupVerdicts` holds each unit's order and verdict.
- While the units are ordered, a `GroupOrder` holds the request, the units, the requested type (before the resolver chose each unit's order), the target, the queueing and the state the caller keeps for the group (any object of its own, or `null`; `findState(MyGroupState.class)`, `requireState`).
- The resolver and the order system receive it with each unit. It is emptied and reused when the call returns, so keep no reference to it.
- A game's own order system overrides `issue(group, unit, type)` to give each unit its order in the group's form, for example a destination in the group's formation computed once into its state, an order of an attached unit, a producer's rally point or a mark on each commanded unit; the default gives the order as `issue(request, unit, type, target, queued)` does.

Trusted orders:

- `assignOrder(request, unit, type, target)` is the trusted path for an order the game's own rules chose, such as a computer player's: it checks the owner, skips the validator and refuses a request that a command carries.
- With `queued` (`assignOrder(request, unit, type, target, queued)`) the order is appended after the unit's orders by the order system's queue rules, `QUEUE_FULL` when no queued order is left, for a computer player that queues the orders it chose.
- A preview gets the order system's check of the order (`OrderSystem.checkAssignment(unit, type, target, queued)`).

#### 2.3.3 Commands

- Every player action is a command of a `CommandRegistry` of `CommandType`s with fixed ids, sent through a `CommandSink` and applied by the game's `Simulation` from its `TickInputs` before the tick phases.
- `StandardCommands` holds the engine ones at ids 0 to 10: `IssueOrderCommandType`, `TrainUnitCommandType`, `ConstructBuildingCommandType`, `CancelProductionCommandType`, `SetRallyPointCommandType`, `ResearchTechCommandType`, `ResearchUpgradeCommandType`, `CancelResearchCommandType`, `SurrenderCommandType`, `TransformUnitCommandType`, `CancelTransformationCommandType`. They act through the player actions, and the systems of the ruleset run them.
- The mod's own command types get ids from `StandardCommands.FIRST_MOD_ID` (32; the ids 11 to 31 are kept for the engine) (`StandardCommands.Builder.addCommand`).
- A command names units by `EntityRef` (`EntityPool.createRef`, `resolve`: a reference to a freed or reused slot resolves to nothing; commands, columns, hashes and snapshots carry it as one 64-bit value) and content by its index in the definition.
- Replays and network turns carry commands: change ids or encoding only with a new mod version.
- A received or recorded command is decoded before any tick runs it (`CommandRegistry.readCommand`): `read` refuses a malformed payload with an `IOException` and the session refuses the turn, so it never executes.
- `execute` ignores a well-formed command that names what the game no longer has; a command that throws from `execute` fails the game.

### 2.4 Maps and first-run content

Goal: maps for the mod's games, available in the storage from the first run.

1. Write the map as a JSON file ([section 2.4.3](#243-map-format)).
2. Ship it under `src/main/resources/<id>/seed/maps/` and copy it into the storage in `load` ([section 2.4.5](#245-first-run-content)).
3. Read the maps of the storage into a `MapCatalog` and set it as the definition's maps.

Result: the map is in `userdata/mods/<id>/maps/` and every game of the mod can be played on it.

Example: [`ExampleMaps`](../mods/example/src/main/java/org/fogofwarlabs/sc4j/example/map/ExampleMaps.java), [`crossing.json`](../mods/example/src/main/resources/example/maps/crossing.json).

#### 2.4.1 Map model and grids

- A `MapModel` holds the map's name, its grid topology (`getTopology()`, the tile grid of its terrain), its terrain, start locations, preplaced units, content settings and typed extensions (`DataKey<T>`: `map.get(StandardMapData.KEY)`); a mod keeps its own map data under its own key.
- A preplaced resource container names a kind and an amount, `0` for an emptied one (`new PreplacedUnit(type, slot, x, y, kind, 0)`); one without kind holds what the game's harvest system gives its type.
- A loaded map is shared by every game of it and does not change.
- A `GridTopology` lays cells over the world plane: `SquareGridTopology` (square cells) or `IsometricGridTopology` (diamond cells, for example 64 by 32 world units).
- It gives the cell of a world position, cell centers and corners, neighbours and rings of cells (`getRingColumn`, `getRingCount(worldDistance)`); `CellRange` finds the cells under a world rectangle.
- Positions are world units everywhere in the simulation, and every cell conversion goes through the topology, so square and isometric maps run on the same systems.

#### 2.4.2 Terrain

- A `TerrainGrid` has the tile grid and a finer walk grid (`subdivide(walkDivisions)`) of the same world plane, and layers over them (`TerrainLayer`).
  - Buildability per tile.
  - Elevation per walk cell: a higher level hides the lower ones from sight.
  - Passability per walk cell for each `MovementLayer` the map names (ground over land, naval over water). A layer without pathing (the air) ignores the terrain.
- Building the map model seals its terrain. A game changes its own copy while it runs (`Game.getTerrain()`, `GameTerrain.setBuildable`/`setPassable`/`setElevation`, hashed and snapshotted), and every system reads that copy.
- A map names its neutral slots (`MapModel.Builder.addNeutralSlot`, `getNeutralSlots()`), which a setup gives neutral players.
- Layers have keys (`TerrainLayerKey`: grid and largest value). The engine layers are `BUILDABILITY`, `ELEVATION`, `TILE`, `FINAL_TILE` and one passability per movement layer.
  - `TILE` holds what the map format fills: the tile codes of the rows on an engine map, or a game's final tiles.
  - `FINAL_TILE` holds the final tiles of an engine map that stores them (`terrain.tiles`); the terrain of another map does not have the layer.
  - A mod adds its own layers (`GameDefinition.Builder.addTerrainLayer`, such as creep).
- A game changes a cell, a rectangle, a cell set or a whole layer (`set`, `fill`, `setCells`, `fillLayer`).
- A `TerrainChangeListener` (a system of the game, or `addListener` for the presentation) is called for each change with its layer and cell rectangle; the standard pathfinding (walk clearance) and visibility recompute only these rectangles.
- The hash and the snapshot cover only the changed chunks of 256 cells, so a restore costs what changed.
- A layer may live in storage the game supplies (`GameDefinition.Builder.setTerrainStorage(key, (context, grid) -> storage)`, a `TerrainStorage` with `read(cell)`/`write(cell, value)`, such as game memory that the game's own code writes as well).
  - The layer reads and writes the storage. The game reports the writes of its own code (`GameTerrain.reportChange(key, firstColumn, firstRow, lastColumn, lastRow)`), so that the listeners, the hash and the snapshot cover them.
  - A storage that is game state of its own (`isGameState()`) is left out of the terrain's hash and snapshot.
- The engine layers have the same key on every map, so a game puts them into its storage as well: `TerrainLayerKey.ELEVATION` and the passability of a movement layer, `TerrainLayerKey.ofPassability(layer)` (one key per movement layer content id, for every map whose terrain has the movement layer).
- The client draws the game's terrain (`GameView.getTerrain()`): `TilesetLayer` the final tiles of a tile layer, `GroundLayer` the colours of the elevations and the ground passability (`TerrainColors.getColorLayers`).
  - A final tile is the index of the cell's picture in the tileset (`TileGraphics`), variant and boundary tile included. The map or the game places it; `TilesetLayer(canvas, view, graphics, tiles, pool)` draws the tiles of the layer `tiles` as they are. A tile past the last picture stays undrawn.
  - A game on the engine map format passes `TerrainLayerKey.FINAL_TILE`, which holds the final tiles of the map file; `TILE` holds the legend codes there. A game with its own map format passes the layer its map reader writes the final tiles into.
  - `BoundaryTileSelector` selects the final tiles from the grounds on the cell corners; `StandardBoundaryTileSelector` is the corner rule over a `TilesetLegend` (legend order, the lowest ground first). An editor or a map generator writes the tiles into the terrain it builds (`selector.selectTiles(grounds, terrain.addLayer(TerrainLayerKey.FINAL_TILE))`), and `JsonMapWriter` stores them in the map file. A game that changes its grounds writes them with `GameTerrain.set`.
  - Where the cells show as rectangles, a picture fills the cell's rectangle. Where they show as diamonds (diamond cells, or square cells in an `IsometricProjection`), a `TileShape.DIAMOND` picture is drawn into the box of the diamond and a `TileShape.SQUARE` picture is transformed to fill the diamond, its top-left corner on the diamond's top corner.
  - A game colours its terrain its own way by overriding `TerrainColors.getColor` and `getColorLayers`, set with `GameScreen.Builder.setTerrainColors`.
- Both draw through a `TerrainTileCache`, so a change in game shows at the next frame.

#### 2.4.3 Map format

- One JSON file (`"format": "sc4j-map"`, version 1): name, tileset, `grid` (`shape` `square` or `isometric`, `cellWidth`, `cellHeight`, `columns`, `rows`, `walkDivisions`), terrain rows of one-character codes with a legend (`passable` movement layers, `buildable`, `elevation`), neutral slot, start locations, units, resource containers, locations, trigger variables, victory rule, triggers (condition, action and player selector types by name).
- Fields: the Javadoc of [`JsonMapLoader`](../sc4j-engine-sim/src/main/java/org/fogofwarlabs/sc4j/engine/map/format/json/JsonMapLoader.java).
- A field that nothing reads is an error in every object of the file, so a misspelled name is reported with its place.
- `terrain.tiles` (optional) stores the final tile of every cell beside the codes: one string per grid row with one number per column, spaces between them.
  - The rules read only the codes and their legend; the numbers only choose the pictures.
  - A number is the index of the picture in the map's tileset, `row * columns + column` in the picture of a pack's tileset. To change a cell by hand, change its number.
  - The writer aligns the columns and puts each row on a line of its own, unless all rows fit one line. Square and isometric grids use the same form: the string is the grid row, the number the column.

```json
"terrain": {
  "legend": {".": {"passable": ["sc4j:ground"], "buildable": true}, "~": {}},
  "rows": [
    "..~~",
    "...~"
  ],
  "tiles": [
    "  0  14 100 101",
    "  1   0 108 100"
  ]
}
```

- A map names unit types and resource kinds by content id (`"type": "my-mod:gold-mine"`).
- A map may also replace initial table values: `content` (kind, type id, property name, value) and `playerContent` (per slot).
- The victory rule is `"victory": "annihilation"` (a player without units loses) or `"elimination"` (a player without buildings loses).
- Read maps with `new JsonMapLoader(schema).load(file)` (the built `ContentDefinition`, or the mod's `ContentRegistry` once its types are registered) into a `MapCatalog`, which gives each map its `MapReference` (name, size and digest), and set it as the definition's maps (`setMaps(catalog)`).
- The victory rule and triggers run in the standard ruleset's trigger system, victory rule first, or in `new StandardTriggerSystem.Builder().addTriggers(data.getTriggers()).build()` with the map's `StandardMapData` (`context.findMap()` in the factory).
- The map builds its trigger objects by type name from the loader's `JsonTriggerTypes` (`JsonTriggerTypes.STANDARD` lists the types and fields).
  - A `create-units` action names its `unitType` and `location`.
  - A `move-location` action names its `destination` and the unit filter of the unit it centers on.
  - A `set-relation` action names its `otherPlayer` and `relation` (`ally`, `neutral`, `enemy`).
  - An `order-units` action names its `order` (the content id of an order type) and, for an order aimed at a place, its `destination`.
  - `set-variable`, `set-resource` and `set-timer` take an `operation`: `set` (the default), `add` or `subtract`.
  - A player (`player`, `otherPlayer`, `targetPlayer`) is a slot index, a name (`"current"`, the default, `"all"`, `"allies"`, `"enemies"`, `"neutral"`) or an object with a `type` and its fields (`{"type": "team", "team": 1}`).
- `variables` declares the numbers the triggers keep: `name`, `scope` (`game`, the default, or `player`) and `value`, the start value. Conditions and actions name them.

```json
"variables": [{"name": "wave"}, {"name": "kills", "scope": "player"}],
"triggers": [
  {"players": [0], "repeating": true,
   "conditions": [{"type": "timer", "timer": 1, "comparison": "exactly", "amount": 0}],
   "actions": [
     {"type": "set-variable", "variable": "wave", "operation": "add", "amount": 1},
     {"type": "order-units", "player": "enemies", "order": "my-mod:attack-move", "destination": "gate"},
     {"type": "set-timer", "timer": 1, "amount": 1200}
   ]}
]
```

- A mod adds its own top-level fields as sections: `new JsonMapSections.Builder().addSection("decorations", reader, writer).build()`, passed to `JsonMapLoader` and `JsonMapWriter`.
  - The reader runs after the engine fields and before the triggers, whose readers may use its data: it stores its data with `MapModel.Builder.set(DataKey, value)` and may change the terrain, such as the passability under a decoration (`TerrainGrid.setPassable`, `setBuildable`).
  - The writer returns the section's JSON value from the map, or `null` to leave it out.
- Write maps with `new JsonMapWriter(types, sections).write(map, file)` into a `LocalFile`; `JsonMapLoader` reads the file back into an equal map. Victory rules are written as triggers; content settings are not written.
  - The written legend is the legend the map was read with (`StandardMapData.getLegend()`); the sections change the terrain again when the file is read.

#### 2.4.4 Projection

The client shows the world plane with `SquareProjection` (as it is; an isometric map's diamonds show as diamonds) or `IsometricProjection` (a square map turned into diamonds; its cell size is the map topology's cell width) and outlines cells by the topology's corners.

Example: [`ExampleWorld`](../mods/example-client/src/main/java/org/fogofwarlabs/sc4j/exampleclient/client/ExampleWorld.java) of the example client; the default client's [`StandardGameWorld`](../sc4j-engine/src/main/java/org/fogofwarlabs/sc4j/engine/app/scene/StandardGameWorld.java).

#### 2.4.5 First-run content

A new install's storage is empty. A mod that keeps maps in the storage ships them under `<id>/seed/` and copies each listed file in `load`, only when the storage has no file of that path:

```java
private static void copySeeds(ModContext context) throws IOException {
    for (String path : List.of("maps/first-field.json")) {
        try (InputStream input = MyMod.class.getClassLoader().getResourceAsStream("my-mod/seed/" + path)) {
            if (input == null) {
                throw new IOException("The mod jar has no seed file " + path);
            }

            context.getFiles().getFile(path).writeNew(input.readAllBytes());
        }
    }
}
```

`load` calls it and turns an `IOException` into a `ModException` (`ModException.create(exception, "...")`).

- Changed maps are never overwritten; deleted ones come back.
- Then the mod reads every `*.json` of `maps/` in file name order and skips invalid maps with a warning.
- A new map gets a unique `name`, goes under `src/main/resources/<id>/seed/maps/` and into the list (`"maps/second-field.json"`).
- A changed seed does not replace an existing copy: delete the copy or run with another `--storage`.
- The example reads its maps from the jar and keeps received maps in its map folders (`FolderLobbyMaps`).

### 2.5 Client screens

Goal: the screens of the mod's window run.

1. Register the first screen with `registration.registerClient(factory)`.
2. Write each screen as a `ClientScene` and switch between them with `client.getScenes()`.
3. Put dialogs, popups and the HUD on `client.getLayers()`.

Example code: `FirstScene` in [section 1.3](#13-the-mods-files).

Result: a window run opens the first screen; `client.requestQuit()` ends the run.

A mod with games may take the engine default client instead ([section 2.5.13](#2513-the-engine-default-client)).

Example: an own client in the [example client package](../mods/example-client/src/main/java/org/fogofwarlabs/sc4j/exampleclient/client/) (`ExampleClientFactory`, `TitleScene`, `WatchScene`).

#### 2.5.1 Client shell and scenes

- The engine's `ClientShell` opens window, audio and input on the client platform at the size and display mode of the engine settings, creates the first scene with the mod's `ClientFactory` and runs frames on a `SceneClient` (`getRun()`, `getLaunchRequest()`, `getPlatform()`, `getDisplay()`, `Canvas`, `AudioMixer`, cursor surface).
- A screen is a `ClientScene` (`open`, `update`, `draw`, `handleInput`, `close`).
- Switch with `client.getScenes().replace(...)` (the `SceneSwitcher`), put popups, dialogs and overlays on `client.getLayers()` (the `UiLayerStack`), end with `client.requestQuit()`, which never asks.
- A scene covers the current scene for a while, for example a loading screen, with `client.getScenes().cover(scene)` and takes it off with `uncover()`.
  - The covering scene is current: it is updated and drawn, receives the input and supplies the frame context, the renderer and the text input.
  - The covered scene stays open with the running pointer drag (`findCoveredScene()`).
  - The switches made meanwhile (`switchTo`, `replace`, `clearPendingScene`) change the covered scene, which is current again after `uncover()`.
  - A covering scene that passes input on calls `findCoveredScene().handleInput(event)`.
- When the user closes the window, the client calls the scene's `handleCloseRequest()`. By default the client ends; a scene that returns `true` keeps it open, asks the player itself and then calls `client.requestQuit()`. Every close request calls it again.
- A scene that renders with its own render passes returns a `FrameRenderer` from `findFrameRenderer()`: it renders into the window's target (`client.getGraphicsDevice()`) before the canvas drawing, and the client draws no background under it.
- A scene that loads for longer than a frame calls `client.presentFrame()` between its steps to show its progress; streamed sounds such as the music keep playing.
- A scene loads before it shows in `prepare(LoadingService)`: it queues `LoadingTask`s, which the engine loading scene (`StandardLoadingScene`) advances once a frame and shows with their progress (`getQueueProgress()`) before it hands over. `open` takes what the tasks loaded and loads it itself when the scene was not prepared. The default queues nothing; a game with its own loading scene may leave it unused.
- A mod's own loading scene extends `LoadingScene` and draws it. Covering an open scene (`cover`), for example after its graphics changed, it prepares that scene until it queues no more tasks and then takes itself off; a scene therefore queues only what it still has to load. `findLoadedScene`, `advanceLoading`, `finishLoading` and `cancelLoading` are the steps a subclass can change.
- A scene with a draw throttle of its own calls `client.skipFrame()` in its update: that frame is neither drawn nor presented nor paced, and the next frame polls the window events and runs at once (the last frame is always drawn).
- Work that ended on another thread comes back to the frame thread through `client.getFrameLane()`, a `WorkLane`: its tasks run in the update of a frame, before the scenes, also while the window is minimized. `client.getFrameLane(scope)` drops the waiting tasks once the scope closes. The frame thread never waits for a task of it.
- `client.captureFrame(file)` saves the next drawn frame as a PNG file. The file is written on another thread, and the future gives it once it is saved:

```java
LocalFolder screenshots = client.getRun().getContext().getFiles().getStorageFolder().getFolder("screenshots");

client.captureFrame(screenshots.getFreeFile("screenshot.png")).whenCompleteAsync((file, failure) ->
        this.showMessage(failure == null ? "Saved " + file.getName() + "." : "The screenshot was not saved."), client.getFrameLane());
```

- The window input pairs presses with `client.getDoublePresses()` and stamps them with `client.readInputTime()` (`setInputClock` sets another clock, for example the platform's tick clock).
- Two presses of a button within `setTimeLimit` milliseconds and `setDistanceLimit` pixels of each other across and down are a double press; `client.getDoublePresses().setDistanceLimit(0)` needs the same pixel.
- Client-wide input handlers (`client.addInputHandler(handler)`, `removeInputHandler`, an `InputHandler`) receive every input event before the layers and the scene, in the order they were added, with the pointer in logical units, and stay across scene switches until they are removed.
  - A handler that returns `true` ends the event's route. One that returns `false` only follows the input, for example for client-wide hotkeys or the key states a game records.
- Frame listeners (`client.addFrameListener(listener)`, `removeFrameListener`, a `FrameListener` with `onFrame(time)`) run every frame in the order they were added, after the scene switch and the mixer and music updates and before the scene update, and stay across scene switches until they are removed.

#### 2.5.2 Display and audio

- The mixer's master gain is the sound volume times a fade a scene sets (`setAudioFade(fade)`, `0` to `1`, `1` by default, kept across scene switches), so a scene fades its sound out and in without changing the setting, for example by the factor of a `MasterFade` while the window is in the background.
- A bus of the mod's own follows a volume setting the mod declares, an `integer` in percent (`client.bindVolume(bus, SettingKey.of("voiceVolume", Integer.class))`, `unbindVolume(bus)`), at once and whenever the setting changes.
- A bus also follows a volume of another value set, for example the run's in-game options, with an optional on/off switch setting that silences it while off: `client.bindVolume(bus, new SettingVolume(run.getOptions(), volumeKey, enabledKey))`, or any `VolumeSource`. A `SettingVolume` gives `0` while the switch is off, else the volume in percent, full without a value.
- The client stops following the volumes when it closes.
- `ClientDisplay` gives the window (`getWindow()`) and changes display mode, windowed size, vertical sync and the frame limits of menus and games (`setDisplayMode`, `setWindowSize`, `setVsync`, `setFrameLimit(FrameContext, limit)`).
- These, the interface scale, the volumes and the double-press interval are engine settings, applied as soon as they change ([section 2.11.4](#2114-engine-settings)).
- The frame limit in effect is the one of the current scene's `getFrameContext()` (`MENU` by default, `GAME` for a game or replay scene).
- A mod or a scene overrides the display mode, the vertical sync and the frame limit without changing the saved settings (`setDisplayModeOverride`, `setVsyncOverride`, `setFrameLimitOverride`; `null` lifts them; `getAppliedDisplayMode`, `getAppliedVsync`, `getAppliedFrameLimit`).

#### 2.5.3 Frame profile

- The client measures its frames in one `Profile` (package `engine.profile`, `SceneClient.getProfile()`): the engine sections `events`, `update` (with the pacer's `ticks` and a rollback timeline's `capture`, `restore` and `resimulation`), `draw`, `present` and `pace`.
- A mod adds its own sections once at its start under the engine ones (`profile.addSection("world", client.getDrawSection())`) and wraps their work in `begin()`/`end()` in a `finally` block; a `ProfileSource` adds times or a state measured elsewhere.
- While a game runs (`startSession()` to `endSession()`), the profile logs a `PROFILE` block every 10 s and a `SESSION PROFILE` block at the end: a table of the times per frame in ms (average, 95th percentile, largest), then the counters, the worst frame and the lines of each `ProfileSource`'s description under its name (`getName()`; a description may hold several lines).
- `/perf` shows the last report.
- A `SessionProfile(profile, parent)` measures one game session: `start(session, pacer)` attaches the pacer's `PacerProfile`, a `SessionProfileSource` for a network session and a `TimelineProfileSource` for a session that runs on a timeline (`SessionStatus.findTimelineCosts()`), and starts a session of the profile unless one runs; `end()` logs the session's report and detaches them.
- A headless loop, such as the `network-test` task, measures its game in a `Profile` of its own: it calls `beginFrame()`/`endFrame()` around each pass and runs its ticks through `getPacerProfile().runTick(...)`.

#### 2.5.4 UI toolkit: widgets and layers

Widgets:

- The toolkit is built in code first. One widget base: `Widget` (id, name, bounds, shown, enabled, hover, press, focus, text, alignment, hotkey, default and cancel flags) and `Container` with a `Layout` (`GridLayout`, `LinearLayout`, or own bounds).
- Controls: `Panel`, `Label`, `Button` (press-activated, selected, latched, unavailable, icon), `CheckBox`, `ListBox`, `TableBox`, `ComboBox`, `TextInput`, `ScrollBar`, `Slider`, `TabBar`, `TabPane`, `ScrollPane`, `KeyCaptureField`, over the models of `ui.model`.
- `ListBox` (texts) and `TableBox` (columns, optional header) are `ListWidget`s and share one contract: `onChanged` when a press or a key changes the selected row, `onActivated` when a double press hits the row that is already selected. Empty space and the header do neither, and Enter stays with the default widget. A widget reads `UiLayer.isDoublePress()` beside `getModifiers()` while it handles input.
- `Slider` holds a whole number between a minimum and a maximum in steps (`setRange`, `setStep`). `TabBar` selects one of its tabs, and `TabPane` shows the page of the selected tab under its bar (`addTab`). `ScrollPane` scrolls its content (`getContent`, `setContentHeight`, `setStep`), keeps the clips its children set within its bounds, and scrolls a focused widget of its content into view. `KeyCaptureField` waits after a press or Enter and takes the next key press with its modifiers as its key (`findCapturedKey`); Escape stops the wait, Backspace clears the key.
- Their looks are style keys like those of the other controls: `Slider.SKIN`, `Slider.THUMB_WIDTH`, `Slider.TRACK_HEIGHT`, `TabBar.SKIN`, `TabBar.STYLE`, `TabPane.BAR_HEIGHT`, `ScrollPane.BAR_WIDTH`, `KeyCaptureField.SKIN`, `KeyCaptureField.TEXT_INSET`.
- Widgets have only this code API; they know no dialog file.
- Building in code: `UiLayer layer = new UiLayer("menu", theme, false)`, add widgets with `setBounds`, `setId`/`setName`, `setText`, `setDefault`/`setCancel`/`setHotkey`, then bind their handlers (engine: `GameFileListScene`, `WaitingDialog`, and the default scenes through `MenuLayerBuilder`).

Layers:

- A `UiLayer` is the root of a widget tree (a dialog, a popup, the HUD): pointer, focus, Tab, Enter, Escape, hotkeys; placement `FIXED`, `CENTERED` or `FILL`.
- The `UiLayerStack` is the one place of layering and modality and holds the `PointerCapture` of drags: modal layers take all input; the client draws the layers over the scene and routes input to them first.
- A drag may keep the pointer in a rectangle (`PointerDrag.findClip()`, none by default). While the capture holds such a drag, the `SceneClient` sets the rectangle as the window's pointer clip. A clip set on the window before or during the drag stays in force: the drag's rectangle is cut to it (the window's clip holds alone where the two do not overlap), and it comes back when the drag ends. The engine's selection box keeps the pointer in the world view and the engine minimap's drag in the map area.
- A layer may live in a coordinate space of its own (`layer.setSpace(space)`, a `UiSpace` such as `ScaledUiSpace` of a fixed-size compose target the scene's renderer scales into the window, `setPlacement(left, top, scaleX, scaleY)`).
  - The stack places it in the space's size, maps the pointer into the space and keeps it in its order and modality.
  - The scene's renderer draws it into its target with `client.getLayers().draw(canvas, space)`.
- A game that runs a layer's input by procedures of its own extends `UiLayer` and overrides `handleInput(event)` (and `handleHeldMove(event)`, below).
  - It receives the events that the stack routes to the layer, the pointer in the layer's space.
  - The layer presses, drags and releases its widgets itself with the protected `pressAt(x, y)`, `press(widget, x, y)`, `drag(x, y)` and `release(x, y)`; `cancelPress()` ends a press from anywhere.

Presses and hover:

- A left press goes to the topmost shown widget under the pointer that is solid (`isSolid()`) or takes presses while enabled, when that widget is enabled and takes presses (`findWidgetAt(x, y)`; an open list first). So a solid widget, also one that is disabled or takes no presses, keeps the press from the widgets under it.
- A held press always ends at its widget: the release reaches it wherever it lies (`onReleased(x, y, inside)`, `inside` when a press there would go to the widget, tested while the widget still holds the press), and only a release on it activates it.
- A press the layer drops without a release is a cancel (`onPressCancelled()` of the widget): `cancelPress()`, a new press of the layer or a left press elsewhere on its stack after a lost release, the widget hidden or removed, the layer leaving its stack, a HUD closing.
- A layer hovers what `findHoverAt(x, y)` finds (by default the widget a press would take; a game's layer may hover disabled widgets), and with `setHoveringWhilePressed(true)` its hover follows the pointer while a press is held.
- While a layer holds a press, its move routing decides where pointer moves go (`setMoveRouting`):
  - `PRESS_HOLDER` (the default) gives them to the press holder;
  - `HOVER_UNDER_POINTER` keeps the press, its drags and its release with the holder while the hover goes on to the layer under the pointer.
  - The holder takes those moves in `handleHeldMove(event)`, which a layer with input procedures of its own overrides.

#### 2.5.5 Text input and file drops

- Text input, dropped files and dropped folders reach the scene through the `SceneClient`, so a game hooks no host window.
- The client takes the window's input method (IME) compositions and routes them like keys: to the top layer that takes text (`UiLayer.isTakingText()`: its focused widget is a text input, `Widget.isTextInput()`), else to a scene that takes text (`ClientScene.isTakingText()`).
- It turns the input method on only while one of them takes text and cancels a composition that nothing shows.
- The events are `COMPOSITION_CHANGED` (`findComposition()`: the text being composed and its cursor), `COMPOSITION_COMMITTED` (`getText()`) and `COMPOSITION_CANCELLED`; a widget takes them in `handleCompositionChanged`, `handleCompositionCommitted` and `handleCompositionCancelled`.
- `TextInput` and the `Console` show the composition at the cursor and insert the committed text.
- Both edit through the model `TextEditModel` (`ui.model`): Left, Right, Home and End move the cursor and with Shift extend the selection, and Ctrl+A, X, C, V, Z and Ctrl+Shift+Z select all, cut, copy, paste, undo and redo (`TextEditOperation`).
- In a `TextInput` a press places the cursor, a drag selects and a double press selects a word; a text wider than the field scrolls to the cursor (`getScroll()`). A skin of its own reads `getSelectionStart()` and `getSelectionEnd()`.
- The clipboard comes from the layer (`UiLayer.getClipboard()`): the stack of the `SceneClient` gives each layer it opens the clipboard of the window. Tests pass a `TextClipboard` of their own to `new UiLayerStack(clipboard)` or `layer.setClipboard(clipboard)`.
- A drop (`FILES_DROPPED` at the pointer: `getFiles()` as `LocalFile`s, `getFolders()` as `LocalFolder`s) goes where a press would go: the widget under the pointer (`handleFilesDropped(files, folders)`), else the scene. The mod may read what the user dropped for the rest of the run.
- Key events carry the character their key types on the player's keyboard layout (`getKeyCharacter()`).
- Tests drive compositions with the headless window's `HeadlessTextInputMethod` (`compose`, `commit`, `cancel`).

#### 2.5.6 Behavior and options forms

Behavior:

- Each layer has a `LayerController` (`layer.getController()`), the same for layers built in code and from files.
- `bind(widget)`, `bind(id)`, `bind(name)` (typed: `bind(id, ComboBox.class)`) or `bindAll()` return a binding with `onActivated`, `onChanged` (a value the user changed: check box, list, table, combo box, scroll bar, slider, tab bar, scroll pane, text input, key capture field) and `onHovered` handlers; `onCancelled` receives Escape without a cancel widget. A layer without either leaves Escape to the layers below, unless it is modal.
- `get(id, Button.class)` and `get(name, Button.class)` give typed access.
- A widget binding ends when the widget leaves the layer.
- `replaceWidget` is the replaced tree leaving and the replacement's tree joining: the widget bindings of the replaced tree end, while id and name bindings hold for the replacement.
- A widget is called when it joins and leaves a layer (`onAttached(layer)`, parents first; `onDetached(layer)`, children first), so a widget that binds handlers of its own binds them in `onAttached` and works again each time it is hosted again.

Options forms:

- `SettingsForm` (`manifest.settings.form`) is the headless form model of a settings schema that the launcher's pre-run form and in-game options share: one validated `FormField` per setting, created from saved values or from typed values (`SettingsForm.create(values)`, or `create(values, keys)` for some settings), applied back with `applyTo(values)` (the changed settings only).
- `SettingsFormPanel` (`engine.app.form`) shows it in the toolkit: a row per setting with its label and the view of a `FieldViewRegistry`, and a problem row.
  - `createStandard()`: a text input for the text-typed settings, a check box, a combo box of the options' labels, a list with an input, a row per key binding with the action's label and a `KeyCaptureField`.
  - `register(SettingType, FieldViewFactory)` and `register(SettingKey<?>, FieldViewFactory)` for a game's own view; a factory gets the field, the display language and the change callback; `findView(key)`.
  - The problem row shows `SettingDefinition.describeProblem(problem, language)`, the same text as the launcher's form.
- A view binds when the panel joins a layer, passes each edit to its field, and `readValue()` reads what a widget shows; `ChoiceFieldView.ofValues` shows offered values in a combo box of a dialog file.
- A dialog with widgets of its own holds its form in a `SettingsFormBinding`: `attachChoice(controller, box, key, values, names)` shows a field in a combo box of the dialog, `attachSlider(controller, slider, key)` a field of whole numbers in a slider of the dialog (`attachSlider(controller, slider, key, values)` over offered values, a `SliderFieldView`), and `apply(values)` reads every view and applies the form.
- The default options popup (`StandardOptionsPopup`) shows a `SettingsFormPanel` of the mod's in-game options (`ModRun.getOptions()`) in schema order, then one of the engine settings the manifest lists in `engineSettings`, the same as the launcher's form (none by default), in a `ScrollPane`; the box of its panels is `StandardOptionsPopup.FORM_STYLE`, none by default.
- A game that needs tabs or another layout writes its own window in code with these widgets and a `SettingsFormBinding`.

#### 2.5.7 Dialog files and control kinds

Dialog files:

- Dialog files are an option over the same widgets. The pack lists them as raw files (`files`, for example `dialogs/<id>`).
- A `DialogFormatRegistry` (`createStandard()`: the engine's `JsonDialogFormat`, `.json`) reads one in the format its file name suffix chooses (the longest suffix wins) or by format name.
- It resolves control kinds through a `ControlKindRegistry` (`createStandard()`: `ControlKinds.PANEL`, `LABEL`, `BUTTON`, `CHECK_BOX`, `OPTION_BUTTON`, `LIST_BOX`, `COMBO_BOX`, `TEXT_INPUT`, `SCROLL_BAR`).
- `new DialogBuilder([pictures])` or `new DialogBuilder(context, factories, pictures)`, then `.build(definition, theme, modal)` or `fill(layer, definition)`, sets the widgets up through their code API.
- A JSON control has `kind`, bounds, optional `id`, `name`, `text`, `align`, `properties` and `children`.
- `properties` are typed (`ControlProperties`): `hotkey` "s", `default`, `cancel`, `hidden`, `disabled` on every kind; `selected` on buttons, `group` on option buttons, `maximumLength` on text inputs, `image` on panels. A property its kind does not declare is an error.

Control kinds of a game:

- Declare its properties as `ControlProperty` constants (`ofBoolean`, `ofInt`, `ofText`, `ofCharacter`, or `of(name, type, codec)`), then `new ControlKind("animation", List.of(SEQUENCE), (definition, builder) -> new AnimationWidget(definition.get(SEQUENCE, "")))` and `kinds.register(kind)`.
- The factory reads the kind's own properties; the builder applies the rest.
- A control that carries a text and children without being a `TextWidget` or a `Container`, for example a game's own composite control, gets a factory class that takes them itself: `appliesText()` (text, alignment, hotkey, default and cancel flags) and `buildsChildren()` (it builds the children, for example with `builder.buildWidget(child)`).
- A factory whose widgets follow a shown or enabled flag of their own returns `true` from `appliesState()`, and the builder leaves the `hidden` and `disabled` properties to it.
- A control kind without widgets, for a data module that reads dialog files, is declared as a constant with name and properties only (`new ControlKind("animation", List.of(SEQUENCE))`).
  - The client binds its factory at start in a `WidgetFactoryRegistry` (`factories.bind(kind, factory)`, which also replaces the factory of an engine kind) and passes it with its context to `new DialogBuilder(context, factories, pictures)`.
  - A factory reads the context with `builder.requireContext(GameClient.class)` (`findContext` for an optional one).
  - Building a control whose kind has no factory fails with `IllegalStateException`.
- A dialog format of a game implements `DialogFormat` (`getName`, `getFileSuffix`, `read(file, name, kinds)`), builds `ControlDefinition`s with `new ControlDefinition.Builder(kind)` (`setId`, `setName`, `setBounds`, `setText`, `set(property, value)`, `addChild`; `toBuilder()` for overlays) and is registered with `formats.register(format)`.

#### 2.5.8 Themes and the HUD

Look:

- Look is data: a `Theme` holds values by `StyleKey` (font, colours, sizes, boxes, `ButtonStyle`s and the `WidgetSkin` of each widget class); keys a theme does not set give the plain engine look.
- A skin draws thin frames and lines with `FieldSkinUtils.drawFrame` and `drawLine`: they lie on whole pixels and stay at least one pixel thick when the surface is scaled down. `Canvas.drawRectangle` draws the exact rectangle.
- A game's own look is its theme and skins, never a widget subclass.
- `ThemeTable` chooses a theme per faction.
- Content pictures live in an `IconCatalog` (`IconKind`, `HudIcons`); a faction's theme holds its faction's icons, for example its capacity icons.
- List rows take the theme's `Widget.ROW_HEIGHT` (else the font's line height), the queue region the theme's `HudStyles.QUEUE_PANEL_WIDTH`.
- A `Tooltip` draws its lines in a box next to an anchor (`draw(canvas, theme, left, top, bottom)`): above it, below it when it does not fit above, kept on the canvas. Its looks are `Tooltip.STYLE`, `Tooltip.PADDING`, `Tooltip.GAP` and `Tooltip.MAXIMUM_WIDTH` (wider lines wrap; none by default). `addLine(text, color)` adds a text or a `StyledText`; a line feed starts a new line, and `Font.getLineHeight(text)` gives each line's height. A subclass can override `drawRow`. The code that draws tooltips decides when and how many show.
- A `StyledText` is a line with spans in colours of their own (`new StyledText.Builder().append(name, color).append(text).build()`, `StyledText.of(text)`). `draw(canvas, font, x, y, color)` draws the rest in the line colour and every span at its alpha; colour codes work inside each part.

HUD roles:

- The HUD has roles, each a contract (`HudPart` with `getWidget()`): `ResourceDisplay`, `MinimapDisplay` (also the target picker of the map), `SelectionDisplay`, `CommandDisplay`, `QueueDisplay`, `ReplayControls` and `MessageDisplay` (message lines and a status line), plus the console plate.
- The engine widgets fill them by default: `ResourceBar`, `Minimap`, `SelectionPanel`, `CommandCard`, `ProductionQueuePanel`, `ReplayPanel`, `MessagePanel` over a `Console`, `ConsolePlate`.
- A game puts a widget of its own in a role (`hud.setMinimapDisplay(part)`, `setResourceDisplay`, `setSelectionDisplay`, `setCommandDisplay`, `setQueueDisplay`, `setReplayControls`, `setMessageDisplay`, `setConsolePlate`; a role may stay empty) or extends `HudLayer` for a HUD of its own.
- The `HudLayout` places whatever fills the roles (`StandardHudLayout` by default). The HUD draws the roles in a fixed order, closes a part it replaces and closes every part when it closes.
- `StandardHudLayout` covers the top bar only for a resource display and the console only for a console part (plate, minimap, selection, commands, queue region part). A game's own layout places the selection display and the queue region side by side with `StandardHudLayout.placeSelection(hud, left, top, width, height, gap)`.
- The queue region holds the queue display while the HUD has no replay controls; `StandardHudLayout` places the replay controls over it.

HUD areas:

- A part that the game's own renderer draws holds a `HudArea` as its widget: the HUD places, finds and routes it like the other widgets and keeps the presses on it from the world, but draws nothing there.
- The game's renderer draws the part at the area's bounds (`getLeft`, `getTop`, `getWidth`, `getHeight`, `isShown`) after the screen's layout step (`screen.layOut(width, height)`) and takes the pointer events on it in its own input route.
- The area takes the pointer where its hit shape takes it: `new HudArea(shape)` with a `HudHitShape`, `contains(area, x, y)` for a point relative to the area, which may lie outside its bounds; `HudHitShape.RECTANGLE` by default.
  - Only there does the pointer count as over the HUD, so art with transparent parts or art that reaches above its strip hits by its shape.
- A part that acts on presses gives its area a `HudPressHandler` (`new HudArea(shape, handler)`), which receives the left presses on the area (`onPressed`, `onDragged`, `onReleased(area, x, y, inside)`, `onPressCancelled`; a `true` return reports an activation to the HUD's `LayerController`).
- `new HudArea(shape, handler, false)` is not solid: it takes only the left presses its handler runs and leaves the other buttons to the rest of the input route.
  - The engine's cursor resolver and target picker still count its points as over the HUD; a game whose other buttons reach the world under the area picks through a target picker of its own.
  - A solid area over it keeps the presses from it.
- A game that opens a modal layer over its screen first cancels the HUD's press (`hud.cancelPress()`), since the release then goes to the modal layer.

HUD widgets:

- HUD widgets (`ResourceBar`, `Minimap`, `SelectionPanel`, `CommandCard`, `ProductionQueuePanel`, `ReplayPanel`, `WaitingDialog`) read the `HudStyles` keys; their buttons are toolkit buttons, and the panels that rebuild buttons bind them through their layer's `LayerController`.
- The content drawing of `SelectionPanel`, `ResourceBar` and `Minimap` is a `WidgetSkin` under their `SKIN` key, so a game draws its own portraits or minimap terrain in its theme.
- Command card hotkeys come from `CommandHotkeys` (`setHotkey(type, hotkey)` for unit types, techs and upgrades, `setRallyHotkey`, `setCancelHotkey`, from the game's key bindings).
- Minimap ping counts and their frame interval are constructor values.
- The engine `Minimap` follows the terrain's changes. A game draws over its map area, after the units and pings, with a `MinimapOverlay` (`minimap.addOverlay(overlay)`, `removeOverlay`); `worldToMinimapX`, `worldToMinimapY` and `outlineOnMinimap` convert world positions. A `Minimap.SKIN` of the game's own calls `minimap.drawOverlays(canvas, theme)` where the overlays belong.
- The engine `CommandCard` draws the icons in the team colour of the issuer's player.
- A ping is of a kind (`MinimapDisplay.addPing(x, y, kind)`; the engine's `MinimapPingKind.ALERT`, or a game's own `MinimapPingKind.of(name, color)` constant, compared by identity) or in a player's colour (`addPing(x, y, player)`). The engine `Minimap` draws a kind in its colour, and a game's own minimap display shows each kind its own way.

#### 2.5.9 Command buttons and hotkeys

Command buttons:

- `new CommandButton.Builder(label, action)` with `setDescription(styledText)` (a `StyledText` line the button's tooltip shows under the cost), `setHotkey(hotkey)`, `setIcon(lookup)`, `setCell(column, row)` and `setEnabled(false)`, then `build()`.
- The `CommandDisplay` shows its buttons in a grid (`setGrid(columns, rows)`): a button with a cell shows there, so a card may have gaps, and the others take the free cells row by row.
- `setButtons` refuses buttons that do not fit (two in one cell, a cell outside the grid, more buttons than cells), and a grid they no longer all fit drops them all.
- `CommandDisplay.findCells(buttons, columns, rows)` gives the cell of each button by this rule (row times the columns plus the column), or `null` if they do not fit, for a game's own `CommandDisplay`.
- A disabled button shows unavailable, binds no hotkey and does not run.

Hotkeys:

- A `Hotkey` is a physical key (`Hotkey.of(Key.Q, modifiers)`, the same key on every layout) or a character (`Hotkey.ofCharacter('q', modifiers)`, the key that types it on the player's layout, in either case).
- `isKeyOf(event)` matches a key event and `KeyBindingTable.bind(hotkey, action, repeatable)` binds it.
- A mod's key binding settings map onto hotkeys with `KeyStrokeUtils` (`engine.app`): `toHotkey(stroke)` turns a named key into its `Key` and a character key stroke into a character hotkey, `toKeyStroke(hotkey)` goes back, and `findHotkey(bindings, action)` reads the hotkey of an action.
- The game screen's command keys compare Control, Alt and Super only (`StandardCommandIssuer.COMPARED_MODIFIERS`), so Shift queues the command of a hotkey.
- The engine card source shows a button without hotkey when an earlier button of the card binds the same key as those keys compare it (a character as the key that types it on a US layout).
- Slash commands and key bindings: `ConsoleCommandRegistry`, `KeyBindingTable`.
- `ConsoleCommandRegistry.register(command)` adds a command or replaces one of the same name; `unregister(command)` removes that command only (`false` once another replaced it), so one registry can outlive the screens whose commands come and go.
- The engine `Console` bundles two models without drawing: a `MessageLog` (the latest message lines and their ages) and a `CommandLine` (the typed line in its `TextEditModel`, `getEditor()`; submit on Enter). It draws them, runs a submitted slash line in its registry and passes any other line to its chat handler.
- `new Console(registry, chat, maximumLines, clipboard)` receives the clipboard of the typed line, in a scene `client.getLayers().getClipboard()`; the constructor with a `MessageLog` also receives the maximum length of the line in code points.
- A message line may be a `StyledText`, such as a chat line with its writer in the team colour: `Console.addLine`, `MessageLog.addLine`, `MessageDisplay.addMessage`, `SessionScene.addMessage` and `ChatLogBox.addLine` take one or a plain `String`.

#### 2.5.10 Showing a game

Sessions:

- `SessionFactory.createLocal`, `createReplay` and `createNetwork` create a headless `GameSession`, also around a game's own `SimulationDriver`. The session of a network game has the `NetworkEvents` of its `NetworkSession`, or those that `createNetwork` received together with a game's own driver (`findNetworkEvents()`). The session of a replay has its `ReplayPlayer` (`findReplayPlayer()`).
  - A replay whose own driver contains the `ReplayPlayer` passes both: `createReplay(parent, driver, player, commands)`. The engine then detects the end and the seeks of the replay.
  - Each takes the parent of the session's work scope first (the client's scope, or the mod run's scope without a client); each session gets a child scope of its own.
  - Each takes the game's command registry after the game or driver (`GameSource.getCommands()`), and the session keeps it, so a client reaches the command types of the game it shows (`GameSession.getCommands()`).
- A session is paced by `SimulationPacer`, which follows the current tick rate of a game's clock after `setGameClock(game.getClock())` (the engine's game and replay scenes do so) or runs at the rate of `setTickRate`.
- A game's own schedule sets its `OwedTimePolicy` (`ONE_TICK` by default, `withinLagLimit` keeps owed time), `setUnpaced`, `setMaximumTicksPerUpdate` and `reset`.
- Draw from a `GameView` of the game; send commands to the session's `CommandSink`.
- In a client with a control port ([section 2.13.1](#2131-control-a-client-from-an-external-program)) the pacer of a held game is held: its `update` runs a tick only for an advance and does not use the elapsed time.
- Every client has a `GameStage` (`SceneClient.getStage()`), on which the scenes show their games. A `ShownSession` calls its `show`, `leave` and `end` for its session.
- A game whose session or pacer can change while it is shown calls `open(session, pacer)`, or `openShared` for a session that another owner closes, in each frame. A call without a change does nothing; another session or pacer of the same driver continues the shown game. One `ShownSession` can hold all games of a client one after another.
- A scene without a `ShownSession` calls these methods itself: `show(session, pacer)` before the first update of the pacer, `leave()` before the session closes, and `end(end)` for an end that the stage cannot detect from the session, such as a network failure. A game that failed before it was shown also calls `end(end)`.
- `getTick()` and `findEnd()` of the stage return the number of ticks and the end of the shown game. A `GameStageListener` (`addListener`) is called when a game is shown or left, after each tick, at the end of each game, and for each desync (`onDesynced`) and each departure of another participant (`onDeparted`) of a network game.
- If the other participants of a network game dropped this client, the stage ends the game with `SimulationEnd.DROPPED_REASON`, or with the outcome if the game is decided. The scene decides what it shows then.
- `SceneClient.getTickWatch()` returns the `TickWatch`, which logs a tick that runs for 5 seconds with the stack of its thread as `SIM STALL`. A `TickWatch.Listener` (`addListener`) is called on the thread of the watch: `onTickStalled` for such a tick, and `onStopIgnored` for a tick that did not end after its time limit ([section 2.13.1](#2131-control-a-client-from-an-external-program)).
- A game that clips or moves the pointer of the window itself calls `SceneClient.canClipPointer()` first. The result is `false` for a hidden window and in a client with a control port.

Camera:

- The `Camera` keeps its view in one `ViewTransform` (`getTransform()`, world to screen and back); `CameraScroll` scrolls it (`ContinuousScrollRate`; stepped and scripted moves in `camera.scripted`), with `ViewJumps` and `CameraCommands`. `ViewJumps` and the `/camera` command move the view through a `CameraControl`: the `Camera` itself, or a control of the game that limits or refuses the move.
- A stepped rate (`ScrollRate.isStepped()`) moves one step per interface tick. The game screen counts those ticks on the real time of the frames with a `SimulationPacer` at the game's nominal tick rate (`screen.getInterfacePacer()`, `setTickRate` for another rate); a game that counts them itself calls `screen.update(millis, interfaceTicks)`. A camera driver receives one `updateTick` per tick before `update(millis, ...)`.
- A HUD that covers part of the screen gives the camera view insets (`setViewInsets(left, top, right, bottom)`): the free part of the screen stays inside the map's bounds and `centerOn` centers it, while `getViewWidth` and `getViewHeight` stay the whole screen.
- `getShownX`, `getShownY`, `getShownWidth` and `getShownHeight` give the free part in projected units (world units with the square projection; the minimap outlines it).
- On an axis on which the map is shorter than the free part, the free part is centered over the map (`MapAlignment.CENTER`, the default) or starts at the map's left or top edge (`camera.setMapAlignment(MapAlignment.START)`).
- `camera.setMargins(left, top, right, bottom)` lets the free part show room beyond the map's projected bounds, in projected pixels (screen pixels at zoom 1); the center of the free part still stays over the map. There are none by default.
- `camera.setZoom(zoom, anchorX, anchorY)` zooms about a point of the screen area, for example the pointer of a wheel zoom: the projected point under it stays there as far as the bounds allow. `setZoom(zoom)` zooms about the center of the free part.
- The game screen sets the view insets at each frame from the edges its HUD covers, so a game on the `GameScreen` sets them on the HUD (`HudLayer.setViewInsets(left, top, right, bottom)`, in its `HudLayout`; none by default).
- `screen.layOut(width, height)` runs the screen's layout without drawing, for a game whose own renderer draws the world and the HUD; `drawContent` runs it before it draws.

World view:

- `world.layer`: a `WorldView` of `WorldLayer`s drawn through the camera's transform: `GroundLayer`, `UnitLayer` and `ProjectileLayer` without art; `TilesetLayer` and `UnitSpriteLayer` with the pack's art (detail versions `<id>-2x` to `<id>-4x` on scaled displays, `DetailUtils`).
- The terrain layers follow the game's terrain from their first draw until they are closed (`TerrainTileCache`, also for a mod's own terrain layer).
- A layer with timed visuals, for example a colour cycle or an indicator that fades, overrides `update(FrameTime)`. `WorldView.update` runs the layers in order, and the game screen calls it at its parts step.
- `FrameTime` is one object the screen fills every frame (`GameScreen.getFrameTime()`): the real milliseconds, the interface ticks due, the game ticks the shown game ran in the frame, `isPaused()` and `hasJumped()`. A visual that follows the game moves while the game runs, stops while it is paused or its ticks stay 0, and starts over after a jump. The scene that paces the game sets `GameScreen.setPaused`; a replay seek calls `reportTimeJump()`, and a game time that went back counts as a jump.
- `world.sprite` (`VisualSprite`, `VisualSprites`, `ImpactSprite`, `SpriteDrawer`) and `world.pick` (`WorldPicker`, `SelectionBox`).
- Sprites are drawn with materials (`render.material`): `StandardMaterials.COLOR`, `teamColor(TeamColorRule.LERP)` (or `MULTIPLY`, `ADD`), `shadowed(body)` (the sheet's shadow layer) and `silhouetteShadowed(body)` (the body's outline in the shadow colour).
- `MaterialSelector.STANDARD` picks a material by the sheet's layers. Where the canvas does not draw a material (`Canvas.supportsMaterial`) or a layer it needs is missing, its fallback is drawn.
- A `MaterialSlot(role, required, defaultArgb)` that is not required lets a sheet without that layer draw the material; the pass then reads `defaultArgb` in place of the layer.
- `SpriteDrawer(canvas, stages)` draws the sheets of a pool at world positions: every `DrawStage.SHADOW` pass before every `DrawStage.BODY` pass (`flushStages()`); `attach(pool)` flushes it before the pool commits.
- `draw` returns `false` while the sheet is not resident or when its colour layer is indexed and the draw has no palette; the engine layers then draw the unit's shape.
- `VisualSprites` samples its sheets with `TextureSampling.LINEAR`; `VisualSprites.open(..., options)` and `trackSheets(pool, sheets, options)` take other `SheetTextureOptions`, such as `SheetTextureOptions.of(TextureSampling.PICTURE)` for pixel art.
- `VisualSprites` owns the pool entries of its sheets: its owner closes it (`close()`) when the sprites are no longer drawn, after the layers that draw them.
- `world.particle`: particles of the client, outside the game's state, hashes and snapshots. A `ParticleSystem` (default `StandardParticleSystem(budget, seed)`, one per world view) keeps the emitters, lets at most its budget of particles live, moves them on the frame time and draws them; `ParticleLayer(canvas, particles)` puts it into a world view's layer list, usually before the fog layer. A game that does not create one has no particles.
- `ParticleStyle.Builder` sets how particles are let out (`setBurst`, `setRate`, `setDistanceRate` for trails, `setDuration`, `setShape`), how they start (`setLife`, `setSpeed`, `setAngle`, `setSize` and others), how they change (`setColors(ColorRamp)`, `setGrowthCurve(LifeCurve)`, `addForce`, `addDeathBurst(style, count)` and others) and how they look (`setSheet(ParticleSheet)`, `setBlendMode`, for example `BlendMode.ADDITIVE` for fire and sparks, `setStretch` for streaks, `setDrawOrder`). Without a sheet a particle is a soft white dot (`ParticleSheet.SOFT_DOT`).
- A game adds its own `EmitterShape` (engine `PointShape`, `CircleShape`, `RectangleShape`) and `ParticleForce` (engine `AccelerationForce` for gravity or buoyancy, `DragForce` toward the system's wind, `setWind`). Another model implements `ParticleSystem`; its emitters can keep their particles in a `ParticleBuffer` and run the engine shapes and forces on it. A `StandardParticleEmitter` subclass can override `draw`.
- `createEmitter(style, seed)` gives an emitter the game keeps and moves (`setPosition`, `setRate`, `emit(count)`, `setTint`, `setOpacity`, `stop`); `play(style, x, y, height)` plays a style once at a point and the system drops the emitter when its particles died. A presentation listener plays a style where a post event happened and removes the returned emitter in `onRetracted` (`removeEmitter`).
- `ImpactParticles(view, bus, particles, definition, styles)` is such a listener for projectile impacts that the viewed player sees: where a projectile ends, it plays the style that the function `styles` gives for its motion profile (`null` = no particles). A subclass overrides `play(event)`, for example for another style when the projectile did not hit (`event.isHit()`). Closing it closes its subscription.
- A pack defines styles in its `particles` section ([section 3.3.1](#331-pack-parts-and-resources)).
- The default system holds the particles while the game is paused or ran no tick for its hold time, and clears them, with the played emitters, after a jump. The hold time is 150 ms; a game whose ticks come further apart sets a longer one (`setHoldMillis`).
- `FogLayer` covers the tiles the viewed player has not explored and those out of sight, by default with one sharp texel per tile; `setTexelsPerCell`, `setSmoothingPasses`, `setFadeMillis` and `setSampling(TextureSampling.LINEAR)` make it soft.
- A game's own field, for example smog over the map, uses `CellFieldTexture`, the base of the fog: a value per cell that fades to its target, is smoothed over the neighbouring cells and turns into texels through a `TexelPainter` (`TexelPainter.gradient(colors)`). `FogLayer.writeSight` writes a player's sight into a field, `VisibleCellRange.writeCellTransform` gives the transform from cell coordinates to the world, and `draw(Affine2)` draws the field on square and isometric grids. A `TexelPainter` returns texels packed `0xAARRGGBB`; `gradient` takes drawing colours packed `0xRRGGBBAA`. A subclass can replace the smoothing pass (`smooth`) and the sampling of the texels (`sample`).

Game view:

- `GameView` reads the game through its system interfaces and spatial index (`StandardGameView.Builder(game)`: local player, resource kinds, team colours, facets).
- The local player (`findLocalPlayer()`) is the player who commands, fixed for the session. The viewed player (`findViewedPlayer()`) is whose sight the view shows: the fog, the minimap, the unit layers, the selectable units, the resource bar and the sighting memory follow it. It starts as the local player; `setViewedPlayer(player)` changes it, and `null` shows every unit without fog. A `GameView` of a game's own shows its local player only unless it implements both methods.
- `getPlayerView(player)` gives faction, team, colour and controller; `getRelations()` gives allies and enemies; `findPlacementRules()` gives the construction rules, or `null`.
- Placement rules and facets are optional: a game with construction and unit state of its own implements `GameView` and `UnitView` itself, with or without them. Without rules the client shows no footprint and the build command takes the picked target.
- A `UnitView` has the core of every unit (type, owner, position, bounds, order, heading as the simulation's `Direction`, motion, visual) and facets found with `find(UnitFacets.COMBAT)`, `PRODUCTION`, `RESEARCH`, `CONSTRUCTION`, `RALLY_POINT`, `RESOURCES`, `CARGO` while the unit has them.
- `UnitView.getQueuedOrders()` reads the orders after the current one (none by default); the placement layer shows the sites of the queued construction orders of the selected units.
- The production facet reads the queue as entries (`ProductionView.getQueueEntries()`); the queue panel cancels the pressed entry (`CancelAction.cancelEntry`).
- A game adds its own `ViewFacet` or replaces an engine facet's factory with `setFacet(facet, factory)`.
  - The engine factories are public (`StandardCombatView::create`, `StandardProductionView`, `StandardResearchView`, `StandardConstructionView`, `StandardRallyPointView`, `StandardResourceView`, `StandardCargoView`), so a game's factory reuses or wraps them.
- `getUnits()` gives the units in the game and `getDyingUnits()` the dying ones. The unit layers draw both in one depth order (`UnitDrawOrder`), a dying unit at the frame of its death animation; selection, picking and targets never see a dying unit.

Client actions:

- Rules stay in the simulation: the actions (`OrderAction`, `TrainAction`, `ConstructAction`, `ResearchAction`, `RallyAction`, `CancelAction`) refuse with the `ActionVerdict` of `PlayerActions.check*`.
- `OrderAction` checks each unit's order with its target (`checkOrder(request, unit, type, target, queued)`), and before a target is known (the command card, a refusal) with the unit at its own position as the target.
- `StandardCommandCardSource` (`Builder`) offers what the selected unit's type lists (`PlayerActions.getConstructionOffers`, `getTrainingOffers`, `getResearchOffers`, `getUpgradeOffers`, from `UnitProperties.BUILDS`, `TRAINS`, `RESEARCHES`, `UPGRADES`) and the game's requirements make attainable for it (`RequirementResult.isAttainable`, `ProductionSystem.isOffered`).
  - `new StandardCommandCardSource.Builder(game, orderCommand, names)` needs the order command only; `setCancellation`, `setProduction` and the other setters add the commands of the mod's stream, and a card without a cancel command has no cancel button (`findCancelAction`).
- Command card pages are optional. A `CommandDisplay` holds its open `CommandPage` (`getPage()`, `CommandPage.ROOT` at first, `openPage(page)`, `closePage()`); a display without pages stays on the root page.
  - `new OpenPageAction(display, page)` opens a page from a button or key; `new OpenPageAction(display, CommandPage.ROOT)` is a back button.
  - The screen asks the source for the buttons of the open page (`createButtons(player, selection, capacity, page)`).
  - The screen closes the page when the selection changes, when an action started from it no longer waits for its target, and on Escape while no action waits.
- `ConstructAction` and `CancelAction` check with the preview of the player action their command executes (`PlayerActions.build`, `cancelTraining`, `cancelConstruction`, `cancelResearch`): a site the order would be refused at is refused, and a cancel button shows only when the cancel is allowed.
- The placement footprint shows `PlacementRules.checkSite` and `checkCell` per cell of the site grid (squares or isometric diamonds) as the local player knows the site.
- `HudTexts.describe(verdict, names)` gives a refusal's line.

#### 2.5.11 The game screen

`GameScreen` is the default in-game screen and the composition root of its parts, built with `new GameScreen.Builder(session, view, canvas, layers, font, projection, names, locale)` and then `build()`. Builder options:

- `setTerrainColors`, `setTerrainLayer`, `setUnitLayer`, `setDamagedUnitBarsShown`.
- `setCamera(camera)` for a camera the game created with its session, which the screen moves and lays out but does not own and leaves as it is when it closes.
- `setPointer(pointer)` for a `ScreenPointer` of the game's own (a negative column while there is no pointer) whose position the edge scroll, the engine cursor resolver and the placement footprint follow, for example the system cursor by the game's own focus and window rules or a fixed pointer. By default it is the input route's last moved position (`screen.getPointer()`).
- `setSightingMemory(builder)` for a memory of the units the viewed player saw (`SightingMemory`, below). Without it the screen keeps none, and neither does a game without `VisibilitySystem`.

Viewed player:

- The screen reads the view's viewed player at each update. `screen.setPlayerNames(player -> name)` gives the name the resource bar shows for it; by default the name is empty.
- With a sighting memory set, the screen keeps one `SightingMemory` for the viewed player (`screen.findSightingMemory()`) and updates it after each game tick. A new viewed player starts a new memory; a view of every unit keeps none. A command on a remembered unit out of sight targets the position where it was seen.
- The engine unit layers (`UnitLayer`, `UnitSpriteLayer`) draw, under the units, each remembered unit that left the game or is out of sight, as it looked when seen, in the owner's colour; the fog layer dims it. A layer of the game's own receives the memory with `WorldLayer.setSightingMemory(memory)`.
- The screen's memory is a local snapshot part of the game (`game.getLocalParts()`): a restore brings back the memory of that tick, or starts it again when the snapshot holds none of the viewed player. The simulation never reads it.
- `SightingMemory` (package `visibility`) belongs to the simulation and to one player; `new SightingMemory.Builder().build(game, player)` makes one outside the screen. Such a memory is in the snapshots only if a system registers it in `attach` (`game.addStateContributor`) or a client adds it to `game.getLocalParts()`. `update(visibility)` adds or refreshes the units the player sees and drops each remembered unit when any part of its seen ground is in sight again or its time ran out. `setUnitFilter(filter)` chooses the remembered units (by default those of a `UnitTag.STRUCTURE` type), `setDuration(ticks)` how long they stay (by default without end). A `Sighting` keeps the type, owner, position, bounds and look when seen.

Parts:

- Each part is a contract with an engine default that a game swaps by a factory. The factory receives a `GameScreen.PartContext`: the screen's context, its target picker and input steps, and the parts made before, in the order camera driver, selection, issuer, placement layer, world view, HUD, waiting dialog, notices, input route; asking for a later part throws.
- `setCameraDriver` (`CameraDriver`, default `StandardCameraDriver`: keys and edges over the screen's `Camera`).
- `setSelection` (`ScreenSelection`, default `StandardScreenSelection`): an `EditableSelection`, which the engine selection panel shows and asks for the player's changes, a `SelectionDrag`, which the engine selection layer outlines, and the `TargetPicker` the cursor asks (`getPicker()`).
  - `screen.setSelectionCapacity(n)` limits the engine selection.
  - `new StandardScreenSelection(view, camera, capture, rules, capacity, filterFactory)` takes the game's `SelectionRules`, capacity and `SelectionFilter.Factory`. The defaults are `StandardSelectionRules`, no capacity limit and the engine `SelectionFilter`.
  - The selection box creates its filter through the factory, again when the capacity changed. A game that chooses the units of a box in its own way extends `SelectionFilter` and overrides `filterBox`.
  - `EditableSelection` takes `select`, `add`, `remove` and `clear`; the defaults of `add` and `clear` request a `select`.
  - The selection and control group lists take any `Collection<? extends Unit>`, so a game passes lists of its own unit class.
  - `Selection.addListener(listener)` and `removeListener`: a `Selection.Listener` is called on each change.
- `setIssuer` (`CommandIssuer`, default `StandardCommandIssuer` with the screen as its `TargetPicker`); the engine command card and the actions work through the contract.
  - A game whose issuing player changes while the screen runs gives the issuer a player supplier, `StandardCommandIssuer.ofPlayerSupplier(() -> player, sink, selection, bindings, picker, targeting)`, which it asks at each use.
  - `issuer.addListener(listener)` and `removeListener`: a `CommandIssuer.Listener` is called for the submitted commands (`onCommandSubmitted`) and the refused actions (`onCommandRefused`), for example to mark orders.
- `setPlacement` (`PlacementLayer`, default the engine layer that also shows the queued sites of the selection); the screen moves, shows and hides it and picks the site from it.
- `setWorldView` (`WorldView`; the context's `getPlacement()` is there to include).
  - `GameScreen.createStandardWorldLayers(context, terrainLayer, unitLayer, damagedUnitBarsShown)` gives the engine layers as a new list (terrain, units, selection, rally points, placement, fog), so a game inserts, replaces or removes layers and wraps the list in a `WorldView`. The fog layer of the list holds a texture from its first drawing; a game that builds its own world view closes it.
  - World layers and the placement layer take the theme through `WorldLayer.setTheme`.
- `setHud` (a game's own `HudLayer`).
- `setWaitingDialog` (`WaitingDialog`, made only for a network session; default the engine dialog in the screen's font). `setWaitingDialogShown(false)` makes a screen without the dialog, for a game that shows the wait itself.
- `setNotices` (`ScreenNotices`, default `StandardScreenNotices`, which calls the `HudListener`s of `screen.addListener` for HUD presses, selections and refused actions). For a producer that starts waiting, listen to `ProductionWaitStartedEvent` on the presentation bus.
- `setInput` (`ScreenInput`; the context's `getIssuerStep()` and `getHudStep()` are the screen's steps for a route of the game's own).

Update:

- The screen's update runs in steps that a game calls itself in an order of its own or takes over:
  1. `playEffects()`: the journal's play step.
  2. `updateParts(millis)` or `updateParts(millis, interfaceTicks)`: selection, camera driver, world layers, minimap, viewed player, command card, notices, messages, theme.
  3. `updatePlacement()`: the footprint of a building that waits for its site.
  4. `updateCursor()`: passes the cursor context of the `CursorResolver` and the order type of the waiting action to the `CursorPresenter` set with `screen.setCursor(presenter)`.
- `update(millis)` and `update(millis, interfaceTicks)` run them in that order.
- The engine `CursorController` shows the still pictures of a `CursorSet` on the window's pointer. A game with another cursor, for example an animated sheet drawn into the frame, implements `CursorPresenter.show(context, orderType)` and draws the cursor itself.
- The screen keeps its waiting dialog on the client's layer stack while the session waits.

#### 2.5.12 Platform and drawing

- `ClientPlatform` chooses every device: `createHost()` (windows with input, cursor, input method and `getGraphicsDevice()`), `openAudio()`, `getSoundCodecs()` (WAV everywhere, also Ogg Vorbis on `LwjglPlatform`), `getVideoDecoder()` (WebM and Matroska with VP8, VP9 or AV1 video and Vorbis, Opus or FLAC audio on `LwjglPlatform`), `getOutlineFontReader()` and the optional `getExtras()` (`PlatformExtras.findPointerSpeed()`, `findTickClock()`, `findGammaControl(window)`). `HostTickClock.readElapsedTicks()` tells how far the tick counter ran on since the last shared reading.
- The application selects it: `LwjglPlatform` with `FfmpegVideoDecoder` on the desktop (its OpenGL context version is a constructor option, 3.3 by default), `HeadlessPlatform` in tests and tools.
- The runtime sets the platform with `ModHostOptions.Builder.setClientPlatform`; a windowed launch without a platform fails.
- `Canvas` draws the interface: textures, `drawDistanceField` glyphs of a `GlyphAtlas`, shapes; into the window or a `RenderTarget` (`begin(target, width, height)`).
- Canvas state: the transform (`translate`, `scale`, `rotate`, `transform(Affine2)`), `setOpacity`, `setBlendMode`/`getBlendMode` (`BlendMode.ADDITIVE` among the presets) and `setClip`. `save()` returns a `CanvasState`; closing it, usually by `try`, restores all four. Every drawing starts with the identity transform, full opacity, `ALPHA_COVERAGE` and no clip of its own. A clip passes through the transform as the rectangle around it.
- `uploadTexture(width, height, colors, sampling)` takes the `TextureSampling`; `PictureRenderer` takes it when created. `TextureSampling.LINEAR` smooths enlarged pictures and is what the engine's own look uses, `PICTURE` keeps their pixels sharp.
- `getPixelScaleX()` and `getPixelScaleY()` give the framebuffer pixels per drawing unit, whatever the transform.
- Outline fonts: `ClientPlatform.getOutlineFontReader().read(bytes)` reads an `OutlineFont` (TrueType; `stb_truetype` on the desktop, the JDK's `AwtOutlineFont` headless) with `OutlineMetrics`, advances, bounds, kerning, `renderCoverage` and `renderDistanceField`; a `GlyphRendering` (`CoverageRendering` with an overridable `transfer`, `DistanceFieldRendering`) makes the `GlyphImage`.
- `ChainFont` (package `engine.client.text`) is the `Font` of outline fonts: `new ChainFont.Builder().addSource(font, size).addSource(fallback, size).build()`; each character comes from the first source with its glyph, else the first source's missing glyph; a subclass overrides `selectSource` for another order. The first source gives the baseline (`getBaseline()`) and line height; glyphs are made when first drawn and kept for one canvas pixel scale; the chain does not close its outline fonts.
- The engine default look (`StandardLook`) draws with a `ChainFont` of the JDK's `Dialog` font, which falls back to the system's fonts; a game that fixes its look puts its own font in its pack.
- `PlatformFonts` (package `base.system`) reads installed fonts by file name: `PlatformFonts.ofSystem().findFont(List.of("arial.ttf"))` returns the contents of the first name found in the operating system's font folders, or `null`; `hasFont(names)` only asks. It needs no permission.
- A renderer's own drawing uses the `GraphicsDevice`: `createTexture` (`TexelFormat`, `TextureSampling`), `createTextureArray`, `createTextureBuffer`, `createRenderTarget` (colour targets by index), `createShaderProgram` (a `ShaderSource` in a language of `GraphicsCapabilities.getShaderLanguages()`, for example `ShaderLanguage.GLSL_330`; typed uniforms `getIntUniform`, `getFloatUniform`, `getVector2Uniform`, `getVector4Uniform`), `createVertexBuffer` (`VertexLayout`).
- Then `beginPass(target)`: viewport, scissor, `BlendMode`, `ColorMask`, `clear`, `setProgram`, `setTexture`, `draw`, `copyToTexture`, `end`.
- `createLayout(TextureSpec)` decides how the device stores a spec (size, `TexelFormat`, levels, layers, `Swizzle`): a format the device takes natively (`GraphicsCapabilities.isNative`) as given, a block format otherwise decoded (`BC1`, `BC2`, `BC3`, `BC7` to `RGBA8`, `BC4` to `R8`, `BC5` to `RG8`). `createTexture(layout, sampling)` and `createTextureArray(layout, sampling)` take the layout.
- `writeLevel` and `writeLayerLevel` take texels in the stored format (`TextureLayout.convert` gives them); `write` and `writeLayer` take the requested format and convert. The device makes no levels: each level is written as given, and `TextureSampling.withMipFilter` samples between them.
- `insertFence()` gives a `GpuFence` that is signaled once the commands before it completed; `getMemory()` gives the bytes of the textures, texture arrays and buffers made through the device or its shared contexts, the same on both.
- A loader thread uploads through `createSharedContext()`. No OpenGL call is needed.
- `SceneClient.getUploads()` gives the client's `UploadService`. An upload has two steps: a `GpuPreparation` reads and stages its data in the background (`prepare(PrepareContext)`, no GPU), and the `GpuPrepared` it returns creates the GPU objects (`commit(device)`).
- `submit(preparation, UploadPriority.NEEDED)` gives a `PendingUpload` (`getState`, `findResult`, `await`, `raise`, `cancel`). A commit thread on a shared context commits and fences them; without one the client commits them at the start of each frame within `UploadSettings.getFrameCommitBudget()`.
- `commitNow(upload, beforeCommit)` commits one upload on the render thread at once; `commitIfPrepared(upload, beforeCommit)` only when its preparation finished, without waiting. `beforeCommit` flushes the caller's drawing first.
- The engine's preparations are `SheetPreparation(sheet, roles, SheetTextureOptions)` (gives `SheetTextures`, a texture per role), `TileArrayPreparation` (`TileTextures`, split over several arrays where the device holds fewer layers), `FontAtlasPreparation` and `PicturePreparation` (an `UploadedTexture`). A mod writes its own `GpuPreparation` the same way.
- `new Residency(uploads)` keeps resources resident in pools: `createPool(name, policy)` with `ResidencyPolicies.residentAtOpen()` or `budgeted(byteLimit, currentFrameProtected)`, or a `ResidencyPolicy` of the mod.
- `pool.trackSheet(sheetSource, options)` gives a `ResidentSheet` handle; a `SheetSource` loads the sheet in the preparation, `SheetSource.of(sheet)` wraps a loaded one. `pool.track(gpuSource)` gives a `ResidentResource` for other resources.
- `handle.acquire(roles)` gives the `SheetTextures`, uploading what is missing; `MissAction.WAIT` waits for it, `MissAction.DEFER` gives `null` until it is committed. `setMissAction` sets the pool's default, which `acquire(roles, action)` overrides.
- `pool.setBeforeCommit(flush)` flushes the drawing before the pool commits or evicts; `residency.beginFrame()` and `endFrame()` frame the drawing; `pool.awaitResident()` and `getProgress()` serve a loading screen.
- `Canvas.drawSprite(SpriteDraw)` draws a frame of `SheetTextures` with a material: source region, destination size, rotation, flip, tint, team colour, a `PaletteTexture` for an indexed colour layer, and the shadow colour and offset.
- The default `drawSprite` draws the colour layer with `drawTexture`; the OpenGL and software canvases draw every `StandardPass`. `SpritePlacement` places the quad the same way for a renderer of its own.
- `PictureRenderer(canvas, resources, pool, sampling)` draws pictures as sprites of their sheets in the pool; `getTexture(picture, teamColor)` gives a picture's texture in a team colour.
- `Canvas.drawTextureLayer(array, layer, ...)` draws a layer of a `TextureArray`; the OpenGL and software canvases draw it, the default throws. `TilesetLayer(canvas, view, graphics, tiles, pool)` draws each tile as a layer of the `TileTextures` in the pool.
- `TextureAtlas(device, pageSpec, sampling, spacing)` places rectangles on page textures it creates as they fill (`allocate`); a released place (`release`) is taken again by the next rectangle of its size. `GlyphAtlas` places its glyphs this way.
- `BitmapFont(device, face, ...)` and `BitmapFont.load(device, provider, key, colors)` upload each face at once on the current thread through `FontAtlasPreparation.upload(device, face, sampling)`. `FontAtlasPreparation` makes one `R8` texture of coverage, which samples as white with the coverage as alpha; `INDEXED_8` pixels other than `0` are fully covered.
- `HostWindow.setVsync(VsyncMode)`, `setWindowedSize` and `present()`: the shell calls them through `ClientDisplay`.
- Audio streams play on `StreamVoice`s; `MusicPlayer.fadeOut` runs on `update`. `VideoStream.readAudio(time)` gives the next audio of a video as a `SoundClip` (`null` if none is due), which `AudioStream.queue(clip, gain)` plays.
- A pack sound (`ResourceTypes.SOUND`) is an `EncodedSound`: the file with its `SoundEncoding`, sample rate, channels and length, not decoded. `SoundCodecs` decode it whole (`decode`, a `SoundClip`) or in parts (`open`, a `SoundStream`). A mod adds a format with its own `SoundEncoding` and `SoundCodec`.
- `SoundBank(mixer, codecs)` decodes and uploads a sound on its first `load` and shares the buffer among equal sounds, such as two loads of one pack sound; channels borrow it (`owned` false) and the bank releases it (`release`, `close`).
- `PlayingSound` changes its gain, pan and looping while it holds its channel, and `fadeTo(gain, millis)` fades its gain linearly.
- Buses form a tree under the master bus (`AudioBus.createChild()`); a sound plays at the gains of every bus above it, and `AudioBus.fadeTo` fades a bus. The fades run on `AudioMixer.update(time)`, which `SceneClient` calls each frame.
- `AudioMixer.createStreamingSound(bus, stream, decoder)` plays a long sound without decoding it whole: the decoder, for example the background lane of `client.getWork()`, decodes the next part while one plays.
- `client.getMusic()` is a `MusicPlaylist`: `play(resources, tracks)` streams a list of pack sounds and fades from the list before over `getFadeMillis()`; an empty list fades out. The tracks of a list play in turn; a subclass picks the next one (`selectNextTrack`). The example mod's look plays its menu track this way.
- `AudioMixer.createMusicChannel(bus, decoder)` gives a `MusicChannel` for one track at a time, which a `MusicPlayer` controls. `play(stream, loop)` of both streams a track that `SoundCodecs.open` opened; `play(buffer, loop)` plays a short loop from a buffer. The channel owns the track. `isPlaying()` returns `false` at the end of a track that does not loop, and the mod chooses the next one.
- `MusicPlayer.setVolumeSource(volume)` makes the player follow a `VolumeSource` (for example a `SettingVolume` of the run's options), with its ducking and fades multiplied in. A silent volume stops the track; the mod starts a track again from a listener of the volume, added after the player.
- The platform packages for mods are `engine.client.platform`, `engine.client.render`, `engine.client.audio` and the interfaces of `engine.client.host` (`HostWindow`: `createInput`, `isKeyDown`, `setPointerMode`, `setPointerClip` with a `PointerClip` that the pointer stays in while the window is focused, `createCursorSurface`, focus, clipboard, `getTextInputMethod`; `SystemPointerSpeed`, `HostTickClock`). The packages under `engine.client.lwjgl` are internal ([section 4.7](#47-api-and-versions)).

#### 2.5.13 The engine default client

A mod that registers its games and no client gets the engine default client (`StandardClientFactory`, package `engine.app.scene`). A mod that keeps it with a look of its own registers it itself: `registration.registerClient(new StandardClientFactory(lookFactory))`.

- The look is a `ClientLook`: font, theme, shown names, team colours, the game screen's world (`createWorld`, by default `StandardGameWorld`, shapes without pictures) and command card, sounds (`play(ClientSound)`), music (`playMusic(ClientMusic)`) and the pictures behind the loading and outcome scenes (`drawLoadingPicture`, `drawOutcomePicture`). The defaults play and draw nothing.
- `StandardLook.Builder` makes the engine look with the mod's names (`setNames`), command card keys (`setHotkeys`) and team colours (`setTeamColors`).
- `StandardClient` holds what the scenes share: the client, the games, the look, the engine texts, player names, setup descriptions, replay recording (`createRecording`), saves (`storeSave`), network rooms and button sounds. The stored replays and saves are those of the run (`run.getReplays()`, `run.getSaves()`, [section 2.8.1](#281-replay-and-save-formats)).

Scenes:

- Main menu (`StandardMenuScene`): skirmish, load, local network, replays, options, quit.
- Skirmish setup (`SkirmishSetupScene`): the map and, for each playing slot of the mod's setup, who plays it (you, computer or nobody) and its faction; a line describes the setup.
- Loading (`StandardLoadingScene`): the map name and the players as text over the look's loading picture, and the progress of the next scene's tasks as a bar. The game and replay scenes create their game or read their replay there; the network game scene opens after it and then reports this machine ready.
- Game (`StandardGameScene`): a local game against the computer players with the production queue panel. The game menu pauses the game and has Save; `/speed`, `/pause`, `/resume` and `/leave` are its commands. The game records its replay in the run's first replay format.
- Outcome (`StandardOutcomeScene`): victory, defeat or draw, the game time and the stored replay's name over the look's outcome picture; Continue returns to the main menu.
- A double press on a row of the save, replay and room lists opens or joins it, as the list's main button does.
- Saves: Load lists the saved games (`GameFileListScene.createSaveList`) and goes on with one in a `StandardGameScene` ([section 2.8.1](#281-replay-and-save-formats)).
- Replays: the main menu lists the stored replays, newest recording first, and `StandardReplayScene` plays one back after the loading scene. It starts with every unit shown; the replay panel's player button steps through the players' sights and back, and the new game of a seek back keeps the same player's sight.
  - Its commands are `ReplayCommands`, shaped like `SessionCommands`: `/seek <time>`, `/view [all|next|<player>]` (`GameView.setViewedPlayer`) and `/follow [off]`, which keeps the first selected unit in the center through a `CameraFollow` (`update()` each frame) until the unit leaves the game.
  - A mod with a replay screen of its own registers the same commands: `new ReplayCommands(player, view, selection, follow).register(registry)`, again with each screen of a new game.
  - The players they view are `ReplayCommands.findViewablePlayers(game)` (the human and computer slots in slot order); a replay panel's player button calls `viewNextPlayer()`, the same step as `/view next`.
- Options (`StandardOptionsPopup`): the mod's in-game options, then the engine settings its manifest lists in `engineSettings`; sound and music volume, interface size, display mode, vertical sync, frame limit, game speed and scroll speed show as lists of choices ([section 2.11.4](#2114-engine-settings)).
- Local network (`LanScene`, `RoomScene`): host a room on a map, join a listed room or a typed address or host name, choose a faction, ready, start, room chat. The game plays in `NetworkGameScene`, with chat and `/whisper` ([section 2.9.4](#294-rooms-and-lobbies)). A run with `--join <host:port>` opens the room.
- Beacon.Link (`LinkScene`): the room list of the internet with a filter (search, latency, players, closed rooms), host a public or private room with a password, join a listed room. The room itself is the same `RoomScene`; the session of the room list goes on during it. A run with `--join beaconlink:<room id>` joins the room once a search that reaches a node finds it. Chat, friends and presence stay in the launcher.
- Notifications (`StandardNotifications`): unit ready, construction done, under attack and a producer that starts waiting, with the look's sounds, and the messages triggers send to the player (`TriggerMessageSentEvent`), as they are and without a sound.

Own client:

- A mod with scenes of its own creates a `StandardClient` with its look, sets its own main menu (`setMenu`) and opens engine scenes from its scenes, such as `StandardOptionsPopup.open`, `GameFileListScene.createReplayList` and `StandardReplayScene`.
- `SessionScene` (under the game, network and replay scenes) builds each screen with the look's world and the scroll speed setting; a subclass changes the screen's parts by overriding `configureScreen(builder)`, which runs before the build. The screen keeps a sighting memory of the structures by default; `builder.setSightingMemory(null)` there turns it off.
  - Its console and command registry live as long as the scene, so the message lines and `/perf` stay when it shows another session, such as the new game of a restarted replay.
  - The commands of each screen, of its session (`SessionCommands`) and of the scene (`registerCommands(registry)`, called for each screen) join the registry when the screen opens and leave it (`unregister`) when the screen closes.
- `LocalGameScene` is the shared part of a local game scene: a new game from a setup or one loaded from a save, pacing at the game speed, the replay recording, the pause of the game menu. The scene closes the game it created or loaded. A subclass creates the session (`createSession(context, game)`, with or without a local player) and shows what follows the decided game (`onDecided(game, replay)`).
- `ClientLook.createWorld` gives the game screen the mod's own world; `drawLoadingPicture`, `drawOutcomePicture` and `playMusic` give pictures and music to the engine scenes.

Example: the default client in [`ExampleMod`](../mods/example/src/main/java/org/fogofwarlabs/sc4j/example/ExampleMod.java) and [`ExampleLookFactory`](../mods/example/src/main/java/org/fogofwarlabs/sc4j/example/client/ExampleLookFactory.java); an own client in the [example client package](../mods/example-client/src/main/java/org/fogofwarlabs/sc4j/exampleclient/client/) ([`ExampleClientFactory`](../mods/example-client/src/main/java/org/fogofwarlabs/sc4j/exampleclient/client/ExampleClientFactory.java), [`TitleScene`](../mods/example-client/src/main/java/org/fogofwarlabs/sc4j/exampleclient/client/TitleScene.java), [`WatchScene`](../mods/example-client/src/main/java/org/fogofwarlabs/sc4j/exampleclient/client/WatchScene.java) over `LocalGameScene`, [`ExampleLook`](../mods/example-client/src/main/java/org/fogofwarlabs/sc4j/exampleclient/client/ExampleLook.java), [`ExampleWorld`](../mods/example-client/src/main/java/org/fogofwarlabs/sc4j/exampleclient/client/ExampleWorld.java)).

### 2.6 Computer players

Goal: players that the computer runs on every machine.

1. Give the slots of computer players `ControllerKind.COMPUTER` in the game setup.
2. Use the default controller, or replace its strategies with `StandardComputerController.createFactory(settings, economy, build, research, army)`.
3. Register the computer player system with its decision interval: `new StandardComputerPlayerSystem(factory, 8)` (the standard ruleset does so).

Result: `ControllerKind.COMPUTER` slots run on every machine of a network game, and their actions are validated like a player's commands.

- A `ComputerController` acts in its system's tick phase through `game.getPlayerActions()` with its player's request (`ComputerContext.getRequest()`) and sends no commands. An order it chooses outside the rules of the commands takes `PlayerActions.assignOrder` ([section 2.3.2](#232-player-actions)).
- The default controller refreshes a `ComputerContext`: the player's unit counts, its base, what it knows (`isKnown` through `VisibilitySystem.isUnitVisible`, or everything with `ComputerSettings.Builder.setOmniscient(true)`).
- It runs four strategies in order; units off the map are left out:
  - `EconomyStrategy`: idle workers gather, workers are trained.
  - `BuildStrategy`: capacity provider and production buildings, built by any own unit that offers the type (`getConstructionOffers`) and may build it; a refused site tries the next site, then the next builder. Without a builder, an own unit whose type lists a transformation into the type transforms in place (`PlayerActions.transform`).
  - `ResearchStrategy`: the first tech or upgrade level it may research.
  - `ArmyStrategy`: fighters are trained; waves attack-move to the nearest known enemy building or unit, else to an enemy start location it does not see, else to the nearest unexplored cell.
- A strategy with state between decisions implements `StateHashContributor` and `SnapshotContributor`.

### 2.7 Scripts

Goal: JavaScript that runs in the game, with the same results on every machine.

1. Open one `ScriptRuntime` in `load` and close it in `close` ([section 2.7.1](#271-runtime-and-machines)).
2. Create a script machine per game in a system of the game, which closes it with the game ([section 2.2.4](#224-systems-roles-and-phases)), and give it host functions ([section 2.7.2](#272-calls-and-values)).
3. Add the machine to the game's state ([section 2.7.4](#274-script-state)).

```java
ScriptRuntime runtime = ScriptRuntime.open(context.getWork());
ScriptMachine machine = runtime.createMachine(new ScriptMachineSettings.Builder(seed).build());

machine.defineFunction("log", 1, call -> {
    log.info("SCRIPT: {0}", call.getString(0));

    return null;
});
machine.run("main.js", "log('hello');");
```

Result: the script runs on the machine's own thread and calls the host function; the caller waits for the call.

`sc4j-engine-script` runs JavaScript in the game: QuickJS built to WebAssembly and run by wasmtime. It is part of the mod API through `sc4j-engine`. A script machine knows no game; the mod gives its scripts host functions and host objects.

#### 2.7.1 Runtime and machines

- `ScriptRuntime.open(work)` loads the wasmtime library and the precompiled QuickJS build from the folder that the system property `org.fogofwarlabs.sc4j.wasmtime.librarypath` names: `lib/natives` of an install, set by its start script, or `build/sc4j-run/script-natives`, which the mod plugin stages and sets for `run` and the mod's tests.
- The machines' threads belong to the given work scope, such as the run's (`ModContext.getWork()`).
- A tool or a test opens and closes a runtime around its work.
- A closed runtime creates no machine. Its open machines keep running, and the compiled code is freed when the last of them closes.
- The machines of one runtime share the compiled code, and a runtime is thread-safe.
- `runtime.createMachine(new ScriptMachineSettings.Builder(seed).build())` creates a `ScriptMachine`.
- A machine is heavy: a thread with a stack of 304 MiB, which Windows commits at its start, and two stores whose memory grows with the script heap. Create one machine per game or per isolated mod, never one per unit or player.
- The settings:
  - the memory limit (`setMemoryLimit`, 64 MiB by default, at most 192 MiB);
  - the clock of `Date` (`setClock`, a `ScriptClock` derived from the game, such as its tick, never the computer's clock);
  - the random generator of `Math.random()` (`setRandom`);
  - a recovery point before every call (`setRecoveryPointPerCall`);
  - the debug build (`setDebuggable`).
- Machines that must agree, such as those of the participants of one game, use the same settings.

#### 2.7.2 Calls and values

Calls:

- `evaluate(fileName, source)` runs global code and returns its completion value; `run(fileName, source)` runs it and drops the value (a script file that ends with a function); `call(name, arguments...)` runs a global function.
- `defineFunction(name, argumentCount, call -> ...)` gives scripts a host function, which reads its arguments from the `ScriptCall` (`getInt`, `getDouble`, `getBoolean`, `getString`, `findPlainValue`, `getObject`). A set of functions is defined as a script API ([section 2.7.6](#276-script-api)).
- A host function that throws a `ScriptException` or a `ScriptRefusalException` throws an error in the script. Any other exception traps the call.
- Every call runs on the machine's own thread and the caller waits; a host function may call the machine again, and nothing else calls it while a call runs.
- An error of a script is a `ScriptException` with its error name, error message and script stack.
- `checkSyntax(fileName, source)` compiles code without running it and returns its `ScriptSyntaxProblem` (file name, error name, message, line, column), `null` if it compiles.

Values follow one rule in both directions, also inside arrays and objects:

- A Java `null` is `undefined` (only as a whole value, never inside a list or map), `ScriptNull.INSTANCE` is `null`, a `Boolean` a boolean, a `String` a string, a `List` an array and a `Map` with `String` keys a plain object of its entries in their order.
- A number reaches the host as an `Integer` when it is integral in the range of an `int` and not `-0`, else as a `Double`.
- The host may also pass a `Long` (exact up to 2^53), `Short`, `Byte`, `Float`, `int[]` or `double[]`.
- A result of `evaluate` or `call` that is no plain value, such as a function, a `Map` object or an object with a getter, fails the call with a `TypeError` after the code ran.
- `ScriptPlainValueUtils.encode(value)` turns a value into bytes and `decode(bytes)` turns them back, such as for a network command or a saved game; bytes that are not one value throw an `IllegalStateException`.

#### 2.7.3 Handles and budgets

Handles:

- A script never holds a Java reference. `machine.createHandles(codec)` creates a `ScriptHandles<T>` pool.
- A host function gives a script `pool.addObject(object)`, a positive number, and finds the object again with `call.getObject(index, pool)`.
- A handle names a slot and its generation, so a handle of a removed object finds nothing after its slot is reused.
- The pool belongs to the machine: its snapshots and its state hash hold the slots, and its `ScriptHandleCodec` writes and reads the objects.

Budgets:

- `machine.setBudget(ScriptBudget.of(stepLimit, softFuelLimit, hardFuelLimit))` limits every call from outside, its nested host calls and pending jobs included (`ScriptBudget.UNLIMITED` by default; `withStepLimit`, `withFuelLimits`).
- A call that reaches its step limit or uses up its soft fuel limit ends cleanly (`ScriptBudgetException`).
- One that uses up its hard fuel limit traps (`ScriptTrapException`), which returns the machine to its recovery point (`markRecoveryPoint`, or one per call) or leaves it unusable until a restore.
- A call that runs out of memory ends with a `ScriptMemoryException`.
- Steps count the interrupt polls of QuickJS and depend only on the code that runs; fuel counts the Wasm instructions and also depends on the history of the heap.
- `getLastCallUsage()` and `getRunningCallUsage()` give both with the budget of the call (`computeStepShare`, `computeFuelShare`).

#### 2.7.4 Script state

- The same calls give the same results, memory and fuel on every machine with the same settings, on every platform.
- A script machine is a `SnapshotContributor` and `StateHashContributor`: the system that holds it registers it with the game in `attach` with the scope of the machine (`Game.addStateContributor(name, machine, scope)`), and a saved game, a replay seek or a rollback restores it with the game.
  - A `StateScope.SHARED` machine is in both state hashes, a `StateScope.MACHINE` one, such as a machine that runs for the local player only, in the full state hash only, and a `StateScope.LOCAL` one in neither hash nor the snapshot.
- Give it the game's random generator (`setRandom(random)`): each `Math.random()` takes two draws from it, and a draw that the generator refuses, such as one outside a tick, traps the call.
- Without one the machine draws from its own engine `PcgRandom`, seeded from the settings' seed and kept in the machine's own state.
- A script machine kept outside a game captures and restores its state in memory with a `ScriptSnapshot` (`capture(machine)`, `restore(machine)`).
- A different QuickJS build or wasmtime version changes the simulation ([API policy 4](api-policy.md#4-determinism-replays-and-saved-games)).

#### 2.7.5 Debugging and DevTools

- The debug build of a script machine (`ScriptMachineSettings.Builder.setDebuggable(true)`) has other memory, fuel and state hashes than the release build.
- `machine.findDebugger()` gives its `ScriptDebugger`: breakpoints, stepping, pauses with frames, scopes and values (`ScriptDebugValue`).
- `ScriptInspector` (`org.fogofwarlabs.sc4j.engine.script.inspector`) gives Chrome and Edge DevTools a console and a debugger on a debuggable machine through the `Runtime` and `Debugger` domains of the Chrome DevTools Protocol.
- The mod creates one with the run's work scope (`new ScriptInspector(name, context.getWork())`) and starts it on a port with `start(port)`, which throws an `IOException` if the port cannot be used. It needs no permission. Start it only when the user asks for it, such as with a launch option, since any program that connects to the port can run code in the script machine and call the added domains.
- It listens on `127.0.0.1` only until the run ends (port `0` uses a free port; the log and `findFrontendUrl()` give the `devtools://` address, `findSocketUrl()` the `ws://` address of the protocol for other programs) and accepts only loopback hosts and no origin, `devtools://` or `http://127.0.0.1`/`http://localhost` with a valid port.
- The mod attaches one target at a time (`attach(ScriptInspectorTarget)`, `detach(target)`):
  - its name and its debugger;
  - the sources of its script files (DevTools lists them and sets breakpoints in them);
  - optionally its execution contexts (`ScriptInspectorContext`: the scope and rules of console code, which also distinguishes an inspection, such as the typing preview of the console, from other code; by default one context of the globals. In a context whose scope is not the global object, `typeof` of a name that does not exist throws a `ReferenceError`);
  - the files of the mod's own code (`isHostFile`), which stay out of error stacks and whose `toString` and `get`/`is`/`has` methods describe host objects.
- Console requests wait until the mod calls `runRequests()` on its thread between the machine's calls, or run within a pause of the debugger; `sendConsoleMessage` and `sendException` send the machine's log lines and uncaught errors.
- A console request that is pending for more than five seconds fails; `setRequestTimeout(duration)` sets the limit, `null` removes it.
- The methods of `Runtime` and `Debugger` that the inspector answers are listed in [client control, section 6.5](client-control.md#65-runtime-and-debugger); any other method of the two domains is an error with the code -32601.
- `Runtime.evaluate` and `Runtime.callFunctionOn` with `awaitPromise` send their response when the promise settles, without a time limit. If a call of the machine aborts code after an `await`, for example because it exceeded its budget, call `failAwaited(target, exception)`: the pending requests fail with that error. With `returnByValue`, a value that JSON cannot hold is an error.
- If a client reads its connection too slowly, the oldest log lines are dropped above 5,000 queued lines and replaced by one line with their number. Responses, errors and domain events are not dropped; the connection is closed above 10,000 queued ones.
- `addDomain(ScriptInspectorDomain)` adds a domain of the mod to the protocol. A client calls its methods as `<domain>.<method>`:
  - `handleRequest` gets each request (`ScriptInspectorRequest`) on the thread of `runRequests()`, also while no target is attached, but never within a pause of the debugger;
  - `getText`, `getInt`, `getDouble` and `getBoolean` read the parameters, also with a default value for an absent number or boolean; a wrong parameter answers the request with an error that names it;
  - `reply(result)`, `fail(message)` or `failUnknownMethod()` sends the response, during the call or later and from any thread; `isConnected()` returns whether the connection of the request is open;
  - `sendEvent(domain, event, parameters)` sends an event to the connections that called `<domain>.enable`.
- Expose a machine only where console code cannot make participants differ (single-player games, replays), and use the debug build only while the inspector may attach.

#### 2.7.6 Script API

A `ScriptApiDefinition` holds the host functions of a mod in objects and installs them on a script machine:

```java
ScriptApiDefinition definition = new ScriptApiDefinition();
ScriptNamespace unit = definition.createNamespace("game").createNamespace("unit");

unit.defineFunction("getHealth", 1, call -> {
    Unit found = findUnit(call.getInt(0));

    if (found == null) {
        throw ScriptRefusalException.newRangeError("No unit has the id {0}.", call.getInt(0)).setProperty("code", "noUnit");
    }

    return found.getHealth();
});
unit.defineFunction("getPosition", 1, call -> readPosition(call.getInt(0)));

definition.addPrelude("game.js", """
                                 (function () {
                                     const {getPosition} = game.unit;

                                     game.unit.getPosition = id => Object.freeze(getPosition(id));
                                 })();
                                 """);
definition.install(machine);
machine.run("main.js", "game.unit.getHealth(5);");
```

- `createNamespace(name)` creates a `ScriptNamespace`: a global object of the scripts. `defineFunction` adds a function to it and `createNamespace` an inner object. `createHostNamespace(name)` creates an object that only the preludes can use.
- `addPrelude(fileName, source)` adds script code of the mod that runs once on each machine. `addPrelude(fileName, owner, resourceName)` reads the code from a resource beside a class.
- While the preludes run, the global object `host` has every namespace as a property (`host.game`), and the preludes can replace members and add new ones. Afterwards `host` is removed, and the namespaces of the scripts and their inner objects are frozen; their members are not enumerable.
- `install(machine)` runs under the budget of the machine. It throws a `ScriptException` if a prelude fails or the scripts already have a global of the name of a namespace. Install the definition before the scripts run.
- A definition can be installed on several machines. Its functions must therefore not hold state of one machine; `call.getMachine()` returns the machine of the call.
- `getFunctionSignatures()` and `getPreludes()` return the content in the order of its definition, for example to compute a check value for saved games.
- `isHostFile(fileName)` returns whether a file belongs to the definition. Pass it to `ScriptDebugger.setSkippedFiles`, and use it for `ScriptInspectorTarget.isHostFile`.

Exceptions of a function:

| Exception | Effect in the script |
|---|---|
| `ScriptException` | An error of its type with its message (`newError`, `newTypeError`, `newRangeError`). Use it for a call that the function itself refuses, for example because of an invalid argument. |
| `ScriptRefusalException` | An error of its type with its message and the properties set with `setProperty`. It is unchecked, so code that the function calls can throw it. |
| Another `RuntimeException` | In a namespace of the scripts: an `Error` with the path of the function and the message, for example `game.unit.getHealth failed: ...`. It is logged once for each function and machine. In a host namespace: the call traps. |
| An `Error` of Java | The call traps. |

A result that scripts do not accept also traps the call, in both kinds of namespaces.

#### 2.7.7 Script console

- A `ScriptConsole` (`org.fogofwarlabs.sc4j.engine.script.console`) is a separate script machine that runs the code sent over the connection of a `ScriptInspector`, for example test code of an external program.
- `ScriptConsole.open(name, work, inspector, apis)` starts the script runtime and becomes the target of the inspector, whose server must run. Without the wasmtime library it throws an `IOException`.
- The console is not part of a game: saved games, replays, snapshots and state hashes do not contain it. It stays open until `close()`, also when the game changes.
- A `ScriptConsoleApi` defines functions for the script code. Its `define(definition)` calls the methods of `ScriptConsoleDefinition`:
  - `createNamespace(name)`, `createHostNamespace(name)` and `addPrelude(...)`: the script API of the console, with the rules of [section 2.7.6](#276-script-api). A function runs while the thread of the mod is blocked, so it may read the state of the mod;
  - `definePromiseFunction(namespace, name, argumentCount, operation)`: a function of a namespace that returns a promise. The operation receives the call (`ScriptConsoleCall`, whose `getArguments()` gives the arguments) and a `ScriptConsolePromise`. It only stores the request; the mod completes it later and calls `resolve(value)` or `reject(message)` of the promise;
  - `setBudget` and `setMemoryLimit`: the limits, for example `ScriptBudget.ofSteps(steps)`; by default 5,000,000 steps per call and 64 MiB.
- The preludes can also use the object `sc4j`. The names `host`, `console` and `sc4j` cannot be names of a namespace.

```java
ScriptConsoleApi clockApi = definition -> {
    ScriptNamespace clockNamespace = definition.createNamespace("clock");

    clockNamespace.defineFunction("readTime", 0, call -> clock.getTime());
    definition.definePromiseFunction(clockNamespace, "wait", 1, (call, promise) -> clock.addWait(call.getArguments().getInt(0), promise));
    definition.addPrelude("clock.js", "clock.onStrike = listener => sc4j.on('strike', listener);");
};
```

- Events: a prelude adds a listener with `sc4j.on(event, listener)`, which returns a function that removes it, and the mod calls `console.sendEvent(event, values...)`. An event without a listener runs no script code; check `isListened(event)` before computing expensive values.
- Conditions: `console.createCondition(expression)` compiles an expression that `test()` evaluates; a prelude adds a function with `sc4j.addCondition(function)` and passes the returned id to a promise function, whose operation finds the condition with `call.findCondition(index)`.
- One thread of the mod opens and closes the console, calls `runRequests()`, sends the events, tests the conditions and settles the promises. The functions themselves cannot send an event or settle a promise.
- `console.log` and the other console functions send log lines to the connection only, not to the log file.
- An error of a listener reaches the connection as an exception, and the other listeners run. When a listener exceeds a limit, the console removes all listeners of that event and reports the removal in a log line.
- When code after an `await` exceeds a limit, all pending requests with `awaitPromise` fail with that error.
- Names declared with `var` and `function` are visible to later code and to conditions until code exceeds a limit. Names declared with `let`, `const` and `class` are visible only in their own evaluation. Properties of `globalThis` stay until the console closes.
- Set `awaitPromise` when code calls an async function; without it an error of the function is not reported. A file with an `await` outside of a function is sent as `(async () => {`, the file, a new line and `})()`, also with `awaitPromise`; without a line break before the file the line numbers of errors stay those of the file.

### 2.8 Replays and saved games

Goal: the mod's games are recorded as replays, saved and loaded again.

1. Register a replay format and a save format in `load` ([section 2.8.1](#281-replay-and-save-formats)).
2. Record each game in the run's first replay format and store it in the replays of the run (`run.getReplays()`).
3. Play replays back with a `ReplayPlayer` ([section 2.8.2](#282-playing-a-replay)).
4. Give every part of the game with state between ticks a snapshot form ([section 2.8.3](#283-state-snapshots-of-a-mods-parts)).

```java
GameSetupCodec setupCodec = new GameSetupCodec(factions, List.of());
CommandRegistry<CommandType<?>> commands = ruleset.getCommands().getRegistry();

registration.registerReplayFormat(files -> new EngineReplayFormat(files.getIdentity(), commands, setupCodec));
registration.registerSaveFormat(files -> new EngineSaveFormat(files.getIdentity(), setupCodec));
```

Result: the run records and plays replays in the engine format (`.sc4r`) and saves games in the engine save format; the files go to `replays/` and `saves/` of the storage.

Example: [`ExampleMod`](../mods/example/src/main/java/org/fogofwarlabs/sc4j/example/ExampleMod.java) (the engine formats); the default client lists replays and saves with `GameFileListScene` ([section 2.5.13](#2513-the-engine-default-client)).

#### 2.8.1 Replay and save formats

- `EngineReplayFormat` (`.sc4r`, magic `SC4R`) records the setup, a start snapshot for a game resumed from a saved game, and every command with a state hash checkpoint every n ticks (`createRecorder(game, interval)`, set on the game's `Simulation`).
- `read`, `restoreStart` and `createInputs` play it back and count mismatches.
- `EngineSaveFormat` (magic `SC4S`) stores a game's state.
- Both load only with an equal identity.
- Own formats implement `GameFileFormat` (`engine.file`), created from the run's `GameFileContext` (`registerReplayFormat(context -> ...)`: the identity, the game definition and the mod's resource provider).

Recording:

- A replay format also records: `createRecording(start, checkpointInterval)` gives a `GameRecording`, set as the simulation's recorder, or returned by `NetworkGameFactory.createRecorder(start)` for a network game.
- The `GameFileStart` holds what a replay or a saved game is written of: the game between two ticks, the session's members in order with their names and players, the network session's rules, the time and the mod's own data by `DataKey`.
  - `GameFileStart.of(game)` for a game without session, `NetworkGameStart.createFileStart(game)` for a network game; `with(key, value)` adds the mod's data, and `findMember(player)` gives the member of a player.
  - The app sets the time of the recording or the save (`Builder.setRecordingMillis(epochMillis)`, `withRecordingMillis(epochMillis)`; `GameFileSummary.NO_RECORDING_TIME` for none). The default local game scene sets the current time, a network game the host's start time (`NetworkGameStart.getStartMillis()`), so that every machine writes the same replay, and the `simulate` task none.
- `GameFileSummary` holds, beside the map, tick and players, the session's members (`getMembers()`: name and slot, none for an observer) and the recording time (`getRecordingMillis()`); the engine replay format writes both, a format of its own passes them to the summary's constructor.
- `readSummary` of the engine formats also reads a file of another mod version or content: `GameFileSummary.findMismatch()` names the differing part (`null` for the run's own identity); `read` still refuses it (`SessionIdentityException`), and `GameFileListScene` shows it grey, marked as another version.
- The recorder also receives the session's commands the game does not run, such as a chat line, through `Simulation.recordSessionCommand` and `TickRecorder.recordSessionCommand`.
- A network session puts a player's departure into the player's input at the tick it takes effect: a command of `DepartureCommandType` (`DepartureCommand`, no payload) that runs and is recorded like the player's commands and announces `PlayerDepartedEvent`.
  - No participant can send it: its id, `DepartureCommandType.ID`, is the one no `CommandRegistry` holds.
  - An observer's departure reaches the recorder as a session command without player.
  - How the member left and its reason stay with the session (`PeerDeparture`, `PeerDepartureListener`); they may differ between machines.
- The mod records in its first replay format, `run.getReplays().findWritingFormat()`, `null` if it registered none.

The replays and the saved games of the run:

- `run.getReplays()` and `run.getSaves()` are a `GameFileLibrary` (`engine.file`) each: the folder (`replays/`, `saves/`) and the mod's formats of the kind, the first of which writes new files. A mod with a folder of its own creates one, `new GameFileLibrary(folder, formats)`.
  - `list()` gives the files of the folder the formats read as `GameFileEntry`s, newest recording first (`getRecordingTime()`: the time in the file, else the file's time).
  - `findEntry(file)` reads the entry of a file anywhere else, such as one the user picked or dropped; `null` if no format recognizes it.
  - `store(contents)` stores a game under a name of its recording time (`createName`, `game-yyyyMMdd-HHmmss`, with a number when the name is taken); `store(contents, baseName)` takes a chosen name and replaces the file of that name. Both give the written file.
  - `rename(entry, baseName)` renames a stored game; copying and deleting are done on the file, `entry.getFile().delete()`.
  - `readPlayback(file)` and `readSave(file)` read a file, in the folder or anywhere else, through the format that recognizes it.
- An `AutomaticReplay` stores the replay of a running game by itself, every write to the same file: `new AutomaticReplay(run.getReplays(), recording::write)`, or over one `LocalFile` such as the replay of the last game.
  - `storeAtEnd()` stores it once at the end; `storeStalled()` stores the commands so far while a tick stalls, called in `TickWatch.Listener.onTickStalled` (`SceneClient.getTickWatch()`).
  - `findStored()` gives the file, `null` before the first write. A new game takes a new instance.

Saving:

- A save format saves and loads games: `writeSave(start)` writes the file of the game of a `GameFileStart` between two ticks, `readSave(contents)` returns a `SavedGame` whose `createGame(games)` creates the game of its setup with the saved state. The caller closes that game.
- The mod saves in its first save format. `writeSave` runs between two ticks; storing the contents may run on another thread:

```java
GameFileLibrary saves    = run.getSaves();
GameFileStart   start    = GameFileStart.of(game).withRecordingMillis(System.currentTimeMillis());
byte[]          contents = saves.writeSave(start);

run.getContext().getWork().getBlocking().submit("store save", () -> saves.store(contents));
```

- The engine save format keeps the members and the time of the start (`EngineSave.getMembers()`, `getSavingMillis()`), so a loaded game of a session knows its players.

#### 2.8.2 Playing a replay

Player:

- `ReplayPlayer` plays, pauses, changes speed and seeks a replay without a client.
- Its snapshot interval chooses whether a seek may go back:
  - A forward-only player (`ReplayPlayer.FORWARD_ONLY`) runs the simulation directly, records every tick it runs (a live game can record its replay this way) and seeks forward only.
  - So does a player of a game that cannot snapshot (`Game.canSnapshot`) created over one simulation; one created with the factory of its starts seeks back by a restart.
  - A live game, a headless run and anything else that plays forward only take the forward-only player.
  - An interval of 1 or more plays a game that can snapshot through a `Timeline`, whose ticks run unrecorded and which captures a snapshot every interval (`new ReplayPlayer(game, inputs, endTick)` seeks back with `DEFAULT_SNAPSHOT_INTERVAL`).
- The inputs may decide the end (`ReplayEnd`), and the pause runs no tick or ticks held paused (`ReplayPlayer.PauseMode`).

Playback from a format:

- A replay format plays back with `readPlayback(contents)`, a `GamePlayback` with the setup, `restoreStart`, `createInputs` and `createPlayer(games, snapshotInterval)` over a `GameFactory` such as the mod's playback games.
- `createPlayer` passes the interval it is asked for on to the player; `play-replay` asks for `ReplayPlayer.FORWARD_ONLY`.
- By default each game is created from its own setup (`createSetup()`), brought to the replay's start and played with the replay's inputs to its end tick.
- A game whose playback drives itself overrides `createStart(games)`:
  - it adds its tick listeners to its simulation before it runs its setup ticks (`TickListener.onSetupTick`), since a listener added to the returned simulation receives none of them;
  - it returns a `ReplayStart` with the simulation and inputs that also decide the end, and needs neither `restoreStart` nor `createInputs`.
- One playback plays any number of games.
- A game that `createStart` or `createPlayer` created is closed with its start; a mod that creates a game for a playback itself closes it.

Seeking back:

- A seek back of a game that cannot snapshot restarts the playback on a new game from the setup and plays forward to the target.
- A `ReplayPlayer.Listener` is called for the restart (`onRestarted`, to move the view to the new game and to swap the host's own runtime that its factory created with the new start) and for every tick of a seek (`onSeekProgress`).
- A start whose game holds resources outside the simulation, such as an open stream of its inputs, carries the action that releases them (`new ReplayStart(simulation, inputs, end, closeAction)`).
  - The player closes a replaced start after the listeners' `onRestarted`, and its last start in `ReplayPlayer.close()`, which its owner calls.
- A player's timeline keeps at most `ReplayPlayer.DEFAULT_SNAPSHOT_BYTE_LIMIT` (256 MiB) of snapshots (`Timeline.setSnapshotByteLimit`, `TimelineCosts.getSnapshotBytes`).
  - Past it, it thins the older ones and keeps the start snapshot and the newest one, so a seek far back runs more ticks.
- A seek to a failed tick or an earlier one ends the failure (`Simulation.isFailed`) and plays on from there; the same inputs fail the same tick again.
- The seek-back mode (`setSeekBackMode`, `ReplayPlayer.SeekBackMode`) decides the ticks that ran held paused:
  - `REPEAT_HELD_TICKS` (the default) runs them held again;
  - `DROP_HELD_TICKS` drops them, so the new course runs only the replay's recorded ticks: a restart starts a fresh course, and a game that can snapshot restores at or before the target or the first held tick, whichever comes first, and drops the course after it.

Seeks over several updates:

- `ReplayPlayer.seek` runs a seek at once.
- `requestSeek` restores or restarts at once (the nearest snapshot at or before the target, `Timeline.findSnapshotTick`) and runs the ticks over the next updates, each for at most the seek budget (`setSeekBudget`, `DEFAULT_SEEK_BUDGET` 50 ms, at least one tick), so a client never blocks (`isSeeking`, `getSeekTarget`, `cancelSeek`).
- A seek and a restart present none of the ticks they run (`TickEffects.setPresenting`), so their sounds do not play; the ticks after the target play their effects again.
- `ReplayPlayer.update(elapsed, tickGate)` asks the gate (a `BooleanSupplier`) before each tick, the ticks of a requested seek included, and stops at the first tick it refuses, so a host keeps to its own budget.

#### 2.8.3 State snapshots of a mod's parts

- A saved game, a replay seek and a timeline restore read a game back from a state snapshot (`StateSnapshot`).
- Every part of a mod's game with state between ticks implements `SnapshotContributor` beside `StateHashContributor`.
  - It writes its values in a fixed order through `StateSnapshotWriter` (`writeInt`, `writeLong`, `writeFloat`, `writeBoolean`, the arrays `writeInts`, `writeLongs`, `writeFloats`, `writeShorts`, `writeBooleans`, `writeBytes`, the references `writeType`, `writePlayer`).
  - It reads them back in the same order through `StateSnapshotReader`.
  - A `float` is written, read and hashed as its raw bits (`writeFloat`, `readFloat`, `StateHash.mixFloat`), so every NaN payload and both zeros come back as they were.
- Per-entity state lives in the columns a system declares (`declareColumns`) or a mod adds (`GameDefinition.Builder.addColumn`); the pools hash and snapshot them.
- A system registers its other state in `attach` with `Game.addStateContributor(name, part, scope)`, and the game hashes, writes and reads the registered parts in registration order.
  - The contracts of the part say where the game puts it ([section 3.1.2](#312-state-scopes)): a `StateHashContributor` into the state hashes, a `SnapshotContributor` into the snapshot, a `LocalSnapshotContributor` into the local section; a `LocalStateRebuilder` is called after a restore.
  - The scope says which hashes hold it; a `StateScope.LOCAL` part is in neither hash nor the shared part of the snapshot.
  - The name is the one the state hash breakdowns show; it is unique in the game and is none of the game's own part names (`clock`, `random`, `content`, `relations`, `outcome`, `events`, `terrain`, `lifecycle`) and does not start with `content ` or `pool `.
  - A part is registered once, and only while the systems attach; the state hashes are computed only after that.
  - A system that replaces another under the same key attaches at its place, so its parts keep that place.
- A part that keeps state without a snapshot form in some games answers `false` from `canSnapshot()` there.
  - `Game.canSnapshot()` asks every registered snapshot part, and a composite asks its parts through `SnapshotContributor.isSnapshotReady(part)`; a registered part of the state hash that is no `SnapshotContributor` cannot snapshot either.
  - A game that cannot snapshot runs forward only, as every capture and restore refuses it.
- An array is read into the part's own array of the same length (`readInts`, `readLongs`, `readFloats`, `readShorts`, `readBooleans`, `readBytes`) or into a new one whose length the snapshot decides (`readIntArray`, `readByteArray`).
  - The reader checks that length against the bytes not read yet, so a broken length fails with an `IOException` before any array is created.
- A list or array of another type whose size the snapshot decides reads its size with `readCount(minimumItemSize)`, the fewest bytes one item takes, before it creates anything of that size (the engine value codecs `SplashProfile.CODEC`, `LevelCost.CODEC`, `WeaponMount.LIST_CODEC` and `TargetFilter.CODEC` do).
- A part that a game may lack (one that depends on the map or the setup) writes whether it exists in front of its values, `if (writer.writePresence(part)) { part.writeSnapshot(writer); }`, and reads it with `if (reader.readPresence(part, "part name")) { part.readSnapshot(reader); }`.
  - The reader refuses a snapshot that holds the part where the game lacks it, or the other way round, with an `IOException` that names the part.
- A value whose existence the snapshot decides, such as an optional field of a value, writes it with `writePresence` too and reads it with `readBoolean()`.
- A part writes another part inside its own values with `StateSnapshotWriter.writePart(contributor)`.
- A contributor that tracks its changes returns a revision from `getSnapshotRevision()` that changes with every change of its written values and every `readSnapshot`, and never comes back with other values (the default `SnapshotContributor.UNTRACKED_REVISION` tracks nothing).
  - A capture with a reference capture of the same game (`StateSnapshotBuffer.capture(game, hashed, reference, listener)`; a timeline takes its newest snapshot) copies the bytes of a part whose revision is unchanged instead of letting it write them again.
  - A `SnapshotPartListener` is called with each part's start, its bytes and whether it was copied.

The local section of a snapshot is in [section 3.1.3](#313-per-machine-state-under-rollback).

Values beside the game:

- A `SimulationState` (`SimulationControl.saveState()`, [saved states](client-control.md#52-saved-states) of the client control) holds the snapshot of a held game and the values beside it, such as the waiting commands and the camera.
- A class that keeps such values implements `StatePart` and is added with `Simulation.addStatePart`. `saveValues()` returns the action that sets the values back.
  - The `GameScreen` adds its camera, selection and command page. A mod adds the other parts it uses, such as `ControlGroups` and `ViewJumps`.
  - A recorder or an input source of the simulation that implements `StatePart` is included without being added. Every `GameRecording` implements it. A game whose recorder does not implement it saves no state.
  - A value measured in client time is saved relative to it, because the client time does not go back (`DoublePressDetector.savePresses`).

### 2.9 Network games and Beacon.Link rooms

Goal: a game that several machines play together, on the local network or over Beacon.Link.

1. Open a `RoomNetwork`: `run.createLanRooms()` for the local network or `new LinkRoomNetwork(beaconLink)` for Beacon.Link ([section 2.9.4](#294-rooms-and-lobbies)). It needs no permission of the user.
2. Host a room, or join one of its list, with a `RoomSessionFactory`, which gives a `RoomSession`.
3. Drive the game with the session: poll it every frame and start it once the room is ready ([section 2.9.5](#295-the-network-game-driver)).
4. Show the session in the client with `SessionFactory.createNetwork`.

```java
ModGames            games    = run.requireGames();
NetworkGameSettings settings = new NetworkGameSettings(run.getGameDefinition().getTickRate());
RoomSessionFactory  factory  = new RoomSessionFactory(client.getWork(), NetworkClock.SYSTEM, run.getIdentity(), games, settings,
                                                      run.getReplays().findWritingFormat());

ModRoomRules   rules = games.createRoomRules(settings);
RoomState      room  = rules.createRoom(map, settings.createTurnBasedRules(settings.getDefaultTurnRate()));
LanRoomNetwork rooms = run.createLanRooms();

RoomSession<NetworkAddress> session = factory.host(rooms, rules, room, "Host", "", "My room");
```

Result: other machines of the local network find the room, join it and play the game in lockstep; `session.poll()` runs the network every frame, and `session.start(seed)` starts the game once `session.isReadyToStart()`.

The engine room parts do these steps for a mod's games ([section 2.9.4](#294-rooms-and-lobbies)): [`RoomSession`](../sc4j-engine-net/src/main/java/org/fogofwarlabs/sc4j/engine/net/room/RoomSession.java), [`GameChat`](../sc4j-engine-net/src/main/java/org/fogofwarlabs/sc4j/engine/net/room/GameChat.java), [`NetworkGameSettings`](../sc4j-engine-net/src/main/java/org/fogofwarlabs/sc4j/engine/net/room/NetworkGameSettings.java), [`ModRoomRules`](../sc4j-engine/src/main/java/org/fogofwarlabs/sc4j/engine/mod/room/ModRoomRules.java), and [`ModGames.createRoomRules`](../sc4j-engine/src/main/java/org/fogofwarlabs/sc4j/engine/mod/ModGames.java) with `NetworkGameSettings.createTurnRateData`.

Example: [`ExampleGames`](../mods/example/src/main/java/org/fogofwarlabs/sc4j/example/game/ExampleGames.java) keeps the default room rules; [`ExampleNetworkGameTest`](../mods/example/src/test/java/org/fogofwarlabs/sc4j/example/game/ExampleNetworkGameTest.java) plays a room's game over UDP.

#### 2.9.1 Modules

- `sc4j-net` is the network layer without the simulation (package `org.fogofwarlabs.sc4j.net`: links, ports, `udp`, `reliable`, `transfer`, `discovery`).
- `sc4j-engine-net` is the game layer over it (`engine.net.transport`, `engine.net.lobby`, `engine.net.room`, `engine.net.game`) and runs lockstep games: every machine runs the simulation and exchanges commands in turns.
- `sc4j-beaconlink-api` holds the Beacon.Link and community interfaces (`beaconlink.api`, `beaconlink.api.community`), `sc4j-beaconlink-chat` the channel chat (`beaconlink.chat`).
- A mod gets these through `sc4j-engine`.
- The modules behind them (the Beacon.Link client, port mapping and the firewall check of `sc4j-net-nat`) are closed to mods. A socket of the mod's own comes from `NetworkAccess` ([section 2.17.5](#2175-sockets-of-the-mods-own)).

#### 2.9.2 Networks, ports and authentication

- `GameNetwork<A>`: one datagram link shared by port (`DatagramPorts`), the wire form of its addresses (`AddressCodec`) and the reachability of its peers (`PeerReachability`).
- `LanNetwork` is one UDP socket (a host on port 6120, `LanNetwork.DEFAULT_PORT`), whose addresses are `NetworkAddress`es (`NetworkAddress.parse("192.168.0.7", 6120)`, an IP address, never a host name); `LinkNetwork` is a Beacon.Link session.
- Every datagram of a `LanNetwork` starts with a mark of the engine's local network, and one without it is dropped. So it talks to no other program and needs no permission.
- Ports: 1 lobby, 2 game, 3 transfer, 4 room discovery, 5 game messages; 16 to 255 (`GameNetwork.FIRST_MOD_PORT`) are the mod's.

Game datagrams on the local network:

- `GameNetwork.isAuthenticated()` is `false` for `LanNetwork` and `true` for `LinkNetwork` (its channels are encrypted).
- On a network without its own authentication the host draws a 32-byte room key at the start and sends it with the start. Every game datagram then ends with a 16-byte tag made with that key and its port (`AuthenticatedDatagramLink(link, key, port)`); a datagram without a valid tag is dropped.
- `NetworkGameStart.createTransport` adds the game port's tag and `createAuthenticatedLink(link, port)` a port's tag to another link of the game; `isAuthenticatedByRoomKey()` returns whether the game uses tags.
- The tag keeps out machines that did not take part in the lobby; the lobby itself is not encrypted.

#### 2.9.3 Reliable streams

- `ReliableStream`, `ReliablePort`, `MessageFraming`: ordered, acknowledged messages over any link (the lobby uses them); `RoundTripEstimator` sets the resend timeout.
- A stream fails after 10 s without a datagram of its remote end (`ReliableStream.TIMEOUT_MILLIS`).
- A stream created with `ReliableStream.NO_TIMEOUT` (`new ReliableStream(link, remote, clock, timeoutMillis)`, `new ReliablePort(link, clock, accepting, timeoutMillis)`) never fails, and its owner decides when the remote end is gone.
- Every datagram carries the stream ids of both ends, so the datagrams of an old stream between the same two addresses never reach a new one. A new stream from a remote end replaces its open stream at a port that accepts streams, and a port answers the datagrams of a closed or unknown stream with a close.

#### 2.9.4 Rooms and lobbies

Room directories:

- `RoomDirectory<A>` (package `discovery`): `publish(RoomDescription, password)` returns a `PublishedRoom`, `search()` a `RoomSearch<A>` (`getRooms()` own identity, `getOtherRooms()` other versions with `FoundRoom.findJoinRefusal()`, `isComplete()`), `join(room, password)` a `RoomJoin<A>`; the owner calls `poll()`.
- `LanRoomDirectory(network, clock, identity)` queries the loopback and every broadcast address at port 6120 itself (or the targets given); `LinkRoomDirectory(linkNetwork)` is the same over Beacon.Link. A `RoomNetwork` opens both for its rooms.
  - A withdrawn LAN room disappears from the running searches at once (`RoomSearch.isWithdrawn(room)`).
- `RoomJoin.direct(address, password)` joins a typed address.
- `PublishedRoom.isCheckingPassword()` (`false` by default) returns whether the network checks the guests' password itself, as Beacon.Link does; the host's lobby then does not check it again.
- `RoomList<A>(directory, clock, searchIntervalMillis)` keeps the list of a room screen: `update()` carries out the searches, one per interval, and returns `true` when one was completed, and `refresh()` starts one at once. Show `getRooms()` after every `update()`, since a withdrawn room is dropped at once.
- `RoomDescription`: room, host and map name, members, capacity, started, private, up to 64 bytes of mod data.

Room state:

- `RoomState` (package `lobby`) is the draft of the `GameSetup`, the same on every member: map, `RoomSlot`s (`SlotState` `OPEN`, `CLOSED`, `HUMAN`, `COMPUTER`; team, colour, faction, slot options), `RoomMember`s (a member without slot observes), capacity, `GameOptions`, `SessionRules`.
  - Its copies take one part changed: `withSlot`, `withSlots`, `withCapacity`, `withMap`, `withOptions`, `withRules`, `withMember`, `withJoined`, `withoutMember`.
- `RoomChange.takeSlot`, `observe`, `ready`, `faction`, `team`, `color`, `slotOption(slot, option, value)` and `slotOptions(slot, values)` (the slot's own `GameOptions`, merged into the ones it has; the setup codec writes them, `RoomRules.createSetup` reads them).
- Host only: `slotState`, `swapSlots(first, second)` (the two slots exchange what holds them and each keeps its team, colour and faction; a moved member is not ready), `map`, `option`, `options`, `rules`.
- `RoomRules` (default `StandardRoomRules`; a mod extends it) decides:
  - `allows`;
  - `resolve`: the room the host keeps for an allowed change, for example a team request placed in the slot the host picks, or a swap; by default the room the change itself gives, `null` for none;
  - a join and a leave too (`RoomChange.join()`, `RoomChange.leave()`, which only the host makes): a refused join ends with `JoinRefusal.ROOM_FULL`, a leave is never refused, and a room whose rules refuse its host does not open (`IllegalArgumentException`);
  - `isReadyToStart`, `createSetup(room, seed)`;
  - the published map name (`describeMap`, by default the name of the room's `MapReference`; a room list shows it) and the published mod data (`describe`).
- A mod's options (turn rate, game speed) go through the room, never through a network's room data.
- `RoomMember.getMapProgress()` (0 to 100) is how much of the room's map a member received: a guest reports it while it downloads (`MapExchange.getProgress()`) and every member sees it in the room.

Lobbies:

- `LobbyHost(network, clock, identity, setupCodec, maps, rules, room, name, password)` and `LobbyGuest(network, join, clock, identity, setupCodec, maps, name)`: both `GameLobby<A>` on the network's lobby port and the engine default `GameStartSource<A>`.
- `request(RoomChange)`, `sendChat(text)`, `getChat()`, host `kick(peer)`, `publish(directory, roomName)` (keeps the description current, withdraws at the start), `isReadyToStart()`, `start(seed)` (`NetworkGameStart`).
- `addListener(LobbyListener)`, `removeListener`: a listener is called for the announced rooms (`onRoomChanged(previous, current)`), the members that join and leave, a member's map state and progress, the chat lines, the lobby's state and the start, inside the lobby's own calls.
- `NetworkGameStart.withRoom(room)` gives the start with another room, for example the room a game's own rules seat at the start; the session id, room key, setup and routes stay.
- `JoinCheck` refuses another protocol, identity, a started or full room and a wrong password (`JoinRefusal`).
- `findFailure()` (`LobbyFailure`: `REFUSED`, `HOST_UNREACHABLE`, `MEMBER_UNREACHABLE`, `CONNECTION_LOST`, `KICKED`) says why a join ended.
- A guest connects unreachable members again at most once per `LobbyGuest.MEMBER_RETRY_MILLIS` and leaves with `MEMBER_UNREACHABLE` only when an earlier member stays unreachable for `LobbyGuest.MEMBER_TIMEOUT_MILLIS`.
- A room the host announces without the guest ends its lobby with `CONNECTION_LOST`.

Room sessions (package `engine.net.room`):

- `RoomNetwork<A>` (package `net.discovery`) finds, hosts and joins rooms, the same way on the local network (`LanRoomNetwork`) and on Beacon.Link (`LinkRoomNetwork`).
  - `update()`, `getRooms()` and `refresh()` work as those of `RoomList`, and `isSearchFailed()` returns whether the last search could ask nobody.
  - `getState()` is a `RoomNetworkState` (`CONNECTING`, `READY`, `FAILED`, `CLOSED`), and `describeFailure(locale)` says why it reaches nobody.
  - An open room keeps its connection after the room network closed, and on Beacon.Link the session, too.
- `RoomSessionFactory` hosts a room (`host(rooms, rules, room, hostName, password, roomName)`: a `LobbyHost` that is published in the room list) or joins one (`join(rooms, found, password, name)` from the list, `join(rooms, RoomJoin.direct(address, password), name)` at a typed address: a `LobbyGuest`) and gives a `RoomSession`. Both also take a `GameNetwork` of the mod's own.
- A `RoomSession` is the `NetworkGame` over the lobby with the parts of its `NetworkGameFactory`, by default a `StandardNetworkGameFactory`: the links, timeouts and snapshot interval of the `NetworkGameSettings` and the recording of the started game in the replay format given to its `RoomSessionFactory`, or none (`findRecording()`; `StandardClient.createRoomSessionFactory` passes the run's first replay format).
  - `RoomGames.createNetworkGameFactory(settings, clock, format)` gives each room's factory; a mod overrides it, for example with a subclass of `StandardNetworkGameFactory`.
  - `reportReady()` reports the ready stage of the start barrier: the first tick waits for every machine, and a machine that does not report within the settings' ready drop time (`NetworkGameSettings.getReadyDropMillis()`, by default the transport's drop time of a disconnected participant; `withReadyDropMillis`) is removed.
  - `runDueTicks(elapsedMillis)` runs the due ticks, `isDecided()` returns whether the outcome is final, `close()` closes the lobby and the network.
- `GameChat` (`RoomSession.createChat()`) sends a line to every other machine (`send`) or to the member of a name (`sendTo`), at most 120 code points. `send` and `sendTo` return the line as the others read it, `receive()` the next line that arrived, or `null`; a `RoomChatLine` holds the writer, the name and the text.
- `NetworkGameSettings(tickRate)` gives the turn rates (`getTurnRates()`, `getDefaultTurnRate()`), the turn-based rules (`createTurnBasedRules(turnRate)`), link conditions, timeouts and the snapshot interval. `createTurnRateData()` publishes the turn rate as one byte of room mod data, and `readTurnRate(description)` reads it.
- `ModRoomRules` (package `engine.mod.room`) are the room rules of a mod's games: the room slots from the playing slots of `ModGames.createSetup`, the members' factions, the map's neutral players, and the mod data from a `RoomModData` hook (`setModData`).
- `ModGames.createRoomRules(settings)` gives the rules of the mod's rooms, which the default client and the `network-game` task use: by default `ModRoomRules` with `settings.createTurnRateData()`. A mod overrides it for rules of its own, such as a subclass with its own limits.

Maps in the lobby:

- `MapExchange` streams a missing map over the transfer port from the host's `LobbyMaps.openMap(map)` source into the receiver of the joiner's `LobbyMaps.createReceiver(map)`, so neither side holds the map in memory unless its source or receiver does.
  - A request of the map that is missing after a download that timed out, was refused, cancelled by the host or closed downloads it again, up to 3 downloads in all.
  - Other kinds of files, such as a saved game, use the same exchange under a `LobbyFileKind` (`LobbyFileKind.of("my-mod:saved-game")`, compared by identity): `setStore(kind, store)` on every machine, then `offer(kind, file)` at the host and `request(host, kind, file)`, `getState(kind)`, `getProgress(kind)` at a guest. The methods without a kind are those of `LobbyFileKind.MAP`.
- A `MapReceiver` is a transfer sink:
  - the bytes it holds are the bytes the download resumes after;
  - closed without `keep()`, a `FileMapReceiver` leaves them for the next download of the map and a `MemoryMapReceiver` drops them;
  - the lobby empties it with `truncate()` first when the bytes are known to be bad, such as contents that fail the size or the digest;
  - `getMaximumLength()` is the largest map it takes (a larger one fails before any byte is written, `TransferFailure.TOO_LARGE`);
  - `keep()` keeps the complete map once its size and digest are checked.
- `FileMapReceiver.open(file, maximumLength, keeper)` holds a map of any size in a `LocalFile`, `MemoryMapReceiver(maximumLength, keeper)` in memory.
- The default `FolderLobbyMaps` over `context.createMapFolders()`:
  - finds maps by size and digest in `maps/` (`findFile(map)`; a file of another size is not read; each file's digest is kept while its size and modification time stay);
  - sends them from their files;
  - receives into a partial file in `maps/downloads/` (`map-<digest>.part`), from which the next download of the map resumes; a partial file that no run holds and that did not change for an hour is deleted;
  - saves a complete map that passes its `MapFileCheck` in `maps/downloads/`;
  - takes maps up to 256 MiB (`FolderLobbyMaps.DEFAULT_MAXIMUM_MAP_LENGTH`); `new FolderLobbyMaps(folders, extension, maximumMapLength, check)` sets another limit and check.
- `MeshCheck` (members connect each other and report whom they reach; the host starts once every pair does) is public for a mod's own lobby.
  - `setPeers(named)` connects each peer on its own, keeps a peer whose connect the network refuses out of its peers (`getRefusedPeers()`, unreachable until a later call connects it) and connects a named peer whose connection failed or was closed again.

#### 2.9.5 The network game driver

- `NetworkGame<A>(work, source, clock, GameSource)` and `NetworkGame<A>(work, source, clock, GameSource, NetworkGameFactory)` (package `game`): the headless driver over a `GameStartSource<A>` (`getStartSource()`), by default a lobby. Its session's work scope is a child of the given scope.
- `poll()` runs network, start source, transport, messages and start barrier in order.
- At the start it creates transport, messages and start barrier, and it creates game, simulation and session in the first poll at which the factory gives the game (`NetworkGameFactory.createGame(start, games)`, by default at once from the setup).
  - A game that passes stages before it loads, or loads off the polling thread, returns `null` until then, and `isStarted()`, `runTick()` and `update()` wait for it.
- `start(seed)` at a host lobby; `runTick()`, `update()`.
- `leave()` (`DepartureReason.LEAVE`), `leave(reason)`: the other machines take the reason with the departure; before the game exists it leaves through the transport, so the others take a departure, not a drop, and no game is created.
- `isFinished()`, `finish()` (answers until the departure is acknowledged, at most 2 s).
- A network that fails at the leave or after it, such as a closed one, ends the departure at once (`leave` and `poll()` do not throw, `isFinished()` is `true`).
- The `GameSource` gives `createGame(setup)` and `getCommands()`.
- `close()` closes the network, the source, the session and the game.
- The factory optionally gives the time the game is created, the game and message links, the timeouts, the session's extension points, the recorder and its own transport, simulation, inputs wrapper, session and wait policy.
- `getEvents()` returns the `NetworkEvents`, the same object as `GameSession.findNetworkEvents()`. Its listeners (`addDesyncListener`, `addDepartureListener`) are called for each desync that the session detects and each departure that it takes.
- While the pacer of the game is held (`SimulationPacer.setHeld`), for example by a client with a control port, `runDueTicks` runs no new tick and sends no new turn. It still receives and answers the messages of the other machines, so the connection stays open, and the other machines wait. The waiting times of the other participants start again after the hold.
- After the start `findMessages()` and `findStartBarrier()` give the game's `PeerMessages` and `StartBarrier`.
  - A participant the session dropped is removed from the messages; one that left departs from them by its own leave after its last messages (or is removed 2 s after the session took its departure); `leave()` leaves them too.
- The frame profile of a client, or of a headless loop through a `SessionProfile`, reports the session's statistics (`NetworkSession.getStatistics()`) through a `SessionProfileSource` (package `profile`): tick, confirmed tick, input mode and delay, rollbacks, resimulated ticks, mispredictions and held ticks.

#### 2.9.6 Peer messages and start barrier

- `PeerMessages<A>` (package `game`): reliable byte messages between the participants of a running game on the message port (`GameNetwork.MESSAGE_PORT`), over a `ReliableStream` without timeout to every other participant of the start's routes.
- `PeerMessages.open(network, clock, start)` opens the port with the room key tag; `new PeerMessages(link, clock, routes, localPeer)` runs over a link the caller wraps.
- `send(channel, bytes, recipients)`, `sendToAll(channel, bytes)`, `receive(channel)` (a `PeerMessage` with its sender, channel and bytes, kept until taken), `poll()`, `leave()`, `isDeparted(peer)`, `removePeer(peer)`, `close()`.
- Channels below 16 (`PeerMessages.FIRST_GAME_CHANNEL`) are the engine's, a message holds at most 65535 bytes, and the messages never drop a participant themselves.
- `StartBarrier(messages, clock)` (package `game`): named stages the participants pass together before the first tick, for example a ready step.
  - `report(stage)`, `poll()` after the messages' poll, `isPassed(stage)` once every participant that did not depart reported it, `getAwaitedPeers(stage)`, `getWaitingMillis(stage)` (since this machine reported it).
  - It never drops a participant: a game with a time limit removes the overdue ones (`PeerMessages.removePeer`; `RoomSession` does after the settings' ready drop time).

#### 2.9.7 Sessions, rollback and waiting

Sessions:

- `DatagramLockstepTransport` (`ResendDelivery` turn-based, `RedundantDelivery` tick-stamped) and `NetworkSession` (`LockstepSession`, `RollbackSession`) carry the inputs; `SessionFactory.createNetwork` runs the game.
- A `RollbackSession` follows the game's current tick rate: its delay policy sees it at every tick (`DelayContext.getTickRate()`, `isTickRateChanged()`).

Snapshots and rollback:

- Each machine chooses how often its timeline captures a snapshot (`NetworkGameFactory.getSnapshotIntervalSetting()`, `RollbackSession.setSnapshotIntervalSetting`: `SnapshotIntervalSetting.fixed(ticks)`, or by default `SnapshotIntervalSetting.adaptive()`, chosen from the measured costs).
- A rollback restores the nearest earlier snapshot and runs up to the rollback depth plus the interval less one tick, and the delay policy sees the interval in `TimelineCosts`.
- A machine may also check every rollback against the captured state hash (`RollbackSession.setRestoreChecked`, `Timeline.setRestoreChecked`, off by default), at the cost of a state hash per capture and per restore.
- The engine default delay policy (`AdaptiveDelayPolicy`, from `NetworkGameFactory.createDelayPolicy()`, one instance per session):
  - predicts at most its rollback target and turns the one-way ticks beyond it into delay (`setRollbackTarget`, by default the rules' rollback depth);
  - may predict more during the opening of the game (`setOpening(openingTarget, openingMillis)`, none by default);
  - switches to delay mode after 3 evaluations in a row (`setDelayEvaluations`) in which its rollback work per tick is above the budget (`setBudgetPercent`, 50 % of a tick's time) or a frame with a rollback is above the frame limit (`RollbackCostModel.setFramePercent`), and back after 3 (`setRecoveryEvaluations`) at or below the recovery share (`setRecoveryPercent`, 30 %) and within the frame limit. It compares only after a warm-up of 32 captures and 96 ticks (`setWarmUp`). Both switches are logged at INFO; `isOverBudget()` returns whether it is in delay mode.
- The session's `TimelineCosts` (`RollbackSession.findTimelineCosts()`) hold the measured times and, per part of the shared state, its bytes, its capture time and how often it was written or copied (`getPartCosts()`, `SnapshotPartCost`).
- The report of a whole session (`SESSION PROFILE`, `TimelineProfileSource`) names the 8 parts whose captures take longest.
- The timeline holds snapshot buffers only for the snapshots of the rules' rollback depth plus one spare; the costs count them (`getBufferCount()`, `getBufferBytes()`) and give the bytes of the last capture (`getCaptureBytes()`).

Waiting and drops:

- Departures, waiting and drops come from the lockstep core's `TurnBarrier`, the same in `InMemoryLockstepNetwork`.
- A transport's waiting state (`LockstepTransport.findWaitingState()`, a `WaitingState`; the engine default `WaitingPeers`) gives:
  - the awaited and overdue participants and the countdown;
  - each participant's `ConnectionState` (from the network's reachability);
  - per overdue participant the time until a person may drop it and until it is dropped by itself (`getDropRequestCountdownMillis`, `getDropCountdownMillis`, `WaitingState.NO_COUNTDOWN` for none; `canRequestDrop`);
  - the drop on a person's request (`requestDrop`, `dropWaitingPeers()`).
- Its `WaitPolicy` may hold the countdown while a participant is overdue (`WaitPolicy.NEVER_HOLDS` by default).
- `WaitingPeers` waits by `WaitingTimes`, counted from the time a participant was first awaited and by its current connection state: when it is overdue, from when a person may drop it and when it is dropped by itself (`WaitingTimes.NEVER` for never).
- The engine default (`WaitingTimes.STANDARD`, in `TransportTimeouts.DEFAULTS`):

| Connection state | Overdue after | A person may drop it after | Dropped by itself after |
|---|---|---|---|
| connected but silent | 2 s | 20 s | never |
| reconnecting (`CONNECTING`) | 2 s | at once | 90 s |
| disconnected | 2 s | at once | 60 s |

- The countdown (`getCountdownMillis`) is the least next time of the overdue participants: the drop request countdown while it runs, else the drop countdown, else 0.
- The engine `WaitingDialog` shows a row with seconds per overdue participant and enables its drop button only while a person may drop one.
- A game with its own rule sets its times through `NetworkGameFactory.getTimeouts()` (`new TransportTimeouts(resendMillis, waitingTimes)`; `new WaitingTimes(overdue, dropRequest, drop)` for one rule in every state, `withDropTimes(state, dropRequest, drop)` per state); a hold policy works on top.
- `leave(DepartureReason)` sends a reason code with the departure (`DepartureReason.NONE`, `LEAVE` or a game's own `DepartureReason.of(code)`).

Sessions over an existing simulation:

- `SessionInputsWrapper`, `LockstepSession(simulation, wrapper, ...)`, `RollbackSession(simulation, wrapper, ...)`: a game whose simulation exists before its session (setup ticks, tick listeners, a recorder) or whose tick has phases of its own around the command point creates the session over that simulation, created without inputs (`new Simulation(game)`).
- The session wraps its inputs once with the wrapper (`SessionInputsWrapper.wrap`; `SessionInputsWrapper.NONE` runs them as they are). At every run of a tick the wrapped inputs call the session's `prepare` first and its `submitInputs` once, before the end of the command point, with any sink; a tick whose inputs were not submitted is refused.
- The session records each confirmed tick with its own commands, so a wrapper that runs them at other ticks keeps its own recording.
- A game that cannot snapshot (`Game.canSnapshot()`) runs in `InputMode.DELAY` only: every choice of the delay policy is clamped to it, and the session refuses rules that do not allow it.

Session logs:

- A `RollbackSession` logs its delay and mode at the start, every change of them and the DELAY clamp of a game that cannot snapshot, and both sessions log every departure, at INFO.
- Mispredictions and rollbacks stay at DEBUG and are counted in `SessionStatistics` (`NetworkSession.getStatistics()`), which a game logs at its own pace.

Turns:

- `LockstepTransport.receiveTurns()` may reuse its list and turns until the next receive; `sendTurn` copies the bytes.
- `TurnExchange.exchange(turnsInTransit)` runs one turn step; `sendMissingTurns(turnsInTransit)` tops the local turns in transit up without receiving, for a step that waits or a frame without a turn step. After going back to saved turns, it throws an `IllegalStateException` until the turns that were sent before have arrived.

#### 2.9.8 Replacing a layer

Every layer has an engine default and a replace point:

- Start: a `GameStartSource<A>` that produces a `NetworkGameStart` (public constructor) instead of a lobby.
- Transport: `NetworkGameFactory.createTransport(start, network, clock)` (default the start's `DatagramLockstepTransport` with the factory's wait policy); a transport with its own wait rule implements `WaitingState`.
- Game: `createGame(start, games)` (when this machine's game is created).
- Simulation and inputs: `createSimulation(game)` and `getInputsWrapper()`.
- Session: `createSession(simulation, start, transport, commands, events)` (default `NetworkGameStart.createNetworkSession` with the factory's rules, policy, prediction and snapshot interval); a game's own session implements `NetworkSession` and returns the received `NetworkEvents` (`getEvents()`).
- Client: a game that runs its own network passes a `SessionStatus` to `SessionFactory.createNetwork(parent, driver, commands, localPlayer, outgoing, status, events)`, so `GameScreen` and `WaitingDialog` show its wait. The session of an observer has neither a local player nor a sink: both arguments are `null`.
  - It creates the `NetworkEvents` and calls `onDesynced` for each desync that it detects and `onDeparted` once for each participant that departs. Without a `SessionStatus` it does not report the departure of its own participant.
  - The engine detects a drop of the own participant from `SessionStatus.getDepartures()`. A game without a `SessionStatus` ends the shown game itself (`GameStage.end`) with `SimulationEnd.DROPPED_REASON`.
  - It updates its `SimulationDriver` and its network in each frame, also while the pacer is held, so that the connection stays open. While the pacer is held it ends its wait for the other participants (`WaitingState.clear()`), so that their waiting times start again after the hold.
  - A driver that can run a tick again implements `SimulationDriver.getPresentTick()`, which returns the number of ticks that the game ran without counting a repeated one.

#### 2.9.9 Transfers

- `TransferService.open(network, clock)`: payloads (maps, replays) with resume and digest check.
- `offer(key, source)`, or `offer(key, payload, source)` for a known size and digest without reading the source up front.
- `request(peer, key, sink)`.
- A payload larger than the sink's `getMaximumLength()` fails before any byte is written (`TransferFailure.TOO_LARGE`).
- `FileTransferSource.open(file)` and `FileTransferSink.open(file, maximumLength)` take a `LocalFile`; a sink locks its file against other sinks until it is closed.

#### 2.9.10 Beacon.Link rooms

- Beacon.Link (`ModRun.getServices().findBeaconLink()`) gives Internet rooms and the community ([section 2.10](#210-beaconlink-community)).
- Failures (`JoinRefusal`, `ChannelFailure`, `LinkFailure`) have translation keys (`getTranslationKey()`).

Session:

- `ModServices.findBeaconLink()` is `null` unless the command line names a seed source (`--seeds <file>`, `--seed <host:port>`, `--peers <file>`).
- `--account <dir>` names the account, else the run uses the guest account `Guest` (`BeaconLink.GUEST_NAME`). The launcher passes all of them.
- `BeaconLink.open()` returns a `BeaconLinkSession`, one connection of the account (`getParticipant()`: `LinkParticipant`, player and connection number).
- Calls only start work; the session's thread calls `poll()` in its loop and `close()` at the end.
- `isRegistered()` is `true` while a node is registered, so rooms are listed, hosted and joined.
- `findFailure()` (`LinkFailure`) says why no node is reachable; `getNodes()` gives each node's state.
- `getConnectivity()` (`LinkConnectivity`) says whether direct connections to other players are likely to work: `RESTRICTED` when the nodes observed the session at different ports ([protocol](beaconlink/protocol.md#registration-and-observed-address)).

Rooms:

- Host: `publishRoom(description, password)` (empty password: public) returns a `HostedRoom` (a `PublishedRoom`): `getState()` (`PUBLISHING`, `PUBLISHED`, `WITHDRAWN`, `FAILED`), `update(description)`, `acceptChannel()` per checked joiner, `withdraw()`.
  - Room, host and map name at most 48 UTF-8 bytes each; a search's `RoomDescription.getHostName()` is the host's name.
- Search: `searchRooms()` returns a `LinkRoomSearch` (a `RoomSearch<LinkParticipant>` with `findFailure()`).
  - A `FoundRoom` gives host, description, `isJoinable()`, `isPrivate()`, `findIdentity()` (mod id and version, may be `null`), `getLatencyEstimate()` (`LatencyEstimate.getLatencyClass()`: `GOOD` up to 100 ms, `FAIR` up to 200 ms, `POOR`, `UNKNOWN`).
- Join: `joinRoom(room, password)` opens a `ParticipantChannel`: `CONNECTING`, then `OPEN`, or `CLOSED` with a `ChannelFailure`; `JOIN_REFUSED` carries the `JoinRefusal`.

Play:

- `new LinkNetwork(session)` is the session's `GameNetwork` (datagrams by participant over the `LinkOverlay`, at most 1023 bytes per port, unreliable), with the same ports as on the local network.
- `LinkRoomDirectory` passes the checked joiners to its `LinkAdmission` (`new LinkRoomDirectory(network, admission)`: a member cap, data the game assigns each member).
  - `findRefusal(room, channel)` returns `null` to admit the joiner into the overlay, or a `JoinRefusal` such as `ROOM_FULL`, with which the join ends (`LinkRoomJoin.findRefusal()`, `LobbyGuest.findRefusal()`).
  - The channel of an admitted joiner that the overlay cannot take is closed too, and `LinkAdmission.onAdmissionFailed` is called.
- Its join is a `LinkRoomJoin` with the channel's state and failure (`getState()`, `findFailure()`).
- A peer is `CONNECTING` while its channel reopens and `DISCONNECTED` while it is lost (`LinkOverlay.isLost`: a channel to it closed before it opened, for example after its program ended).
- `LobbyHost`, `LobbyGuest` and `NetworkGame` run as on the local network.

Example: the `network-game` task over Beacon.Link ([section 2.9.11](#2911-testing-network-code)); the default client shows a Beacon.Link room list next to the local network one.

#### 2.9.11 Testing network code

- Test network code on 127.0.0.1 only.
- Headless tests run the transports of every participant in one process over a `SimulatedLockstepNetwork` (participants, input exchange, timeouts and a seed).
  - Each direction between two participants has its own `LinkConditions` (one-way latency, jitter and loss; `setConditions`, and `disconnect` or `LinkConditions.BROKEN` for a participant that vanished).
  - `advance(millis)` moves its clock and polls the transports, and lost datagrams go through the transport's resends and redundant inputs.
  - The jitter and loss come from the seed, so a run repeats.
- `InMemoryDatagramNetwork(clock, seed)` gives the same links to any protocol over datagram endpoints, and `DelayedDatagramLink` applies one `LinkConditions` to every datagram a link sends.
- The engine task `network-game` ([`NetworkGameTask`](../sc4j-engine/src/main/java/org/fogofwarlabs/sc4j/engine/mod/task/NetworkGameTask.java)) plays a mod's network game of two runtimes: `--host <file>` with the runtime's `--join`, and `--beaconlink-host`, `--beaconlink-join` with `--seed <host:port>`.
- The mod plugin task `runBeaconLinkNode` runs a node on `127.0.0.1:7455`; runs with `--seed 127.0.0.1:7455` reach it ([section 4.2](#42-mod-plugin-tasks-and-settings)).
- [`tools/determinism-check`](../tools/determinism-check/) runs it, `simulate` and `play-replay` in separate JVMs and compares their tick hashes, outcomes and replays (the root task `determinismCheck` on the example).

### 2.10 Beacon.Link community

Goal: presence, chat channels, whispers and friends for the players of a Beacon.Link session.

1. Open a Beacon.Link session ([section 2.9.10](#2910-beaconlink-rooms)).
2. Take its community with `getCommunity()` and add a listener.
3. Join a channel and say a line.

```java
CommunitySession community = session.getCommunity();

community.addListener(listener);
community.joinChannel("my-mod").say("Hello");
```

Result: the line reaches the channel's members; the listener receives their lines inside the session's `poll()`.

The default client leaves community channels, whispers and friends to the launcher, whose chat uses this API ([`SessionChat`](../sc4j-launcher/src/main/java/org/fogofwarlabs/sc4j/launcher/session/SessionChat.java)).

`BeaconLinkSession.getCommunity()` returns the `CommunitySession`:

- Presence: `getSelf()`, `setStatus(PlayerStatus)` (`AVAILABLE`, `AWAY`, `IN_ROOM`, `IN_GAME`), `setAwayText` (at most 32 UTF-8 bytes), `setAppearOffline`.
  - `findPresence(player)` gives a `PlayerPresence` merged over the player's connections: name and tag, status, mod id and version, `canPlayTogether()`, channels (`getChannels()`, empty for none), away text, latency estimate, device count.
- Chat: `joinChannel(name)` (at most 4 at once, shared by all mods) returns a `ChatChannel`: `say`, `emote` (at most 255 UTF-8 bytes; one line per second after a burst of five), `getLines()`, `getMembers()`, `leave()`; `listChannels()`.
  - A joined channel starts without content; `isLoaded()` turns `true` once a home node answered with the members and recent lines it held. What comes in before belongs to that first content, what comes in later is new.
- Whispers: `whisper(player, text)`; the outcome (`DELIVERED`, `NOT_ONLINE`) goes to the listeners.
- Friends and ignored players: `addFriend`, `removeFriend` (at most 16 friends), `ignore`, `unignore`, `isIgnored`.
  - The account owns the list; ignored players' lines and whispers are dropped, and the mod hides their rooms.
- Listeners: `addListener(CommunityListener)`: `onChatLine`, `onMembersChanged`, `onWhisper`, `onWhisperResult`, called inside `poll()`.

Other parts:

- `BeaconLinkSession.signOutOtherDevices()` ends the account's other connections.
- `ChannelChat` (`beaconlink.chat`, `sc4j-beaconlink-chat`) runs the channel chat. Its log takes a channel's first content without join notices and with its lines as backlog (`ChatEntry.isBacklog()`), and never announces the session's own player.
- `CommunityText` names the community texts by text key (`community.*`, `getTranslationKey()`) and reads them from its catalog (`community.properties`, `_ko`, `_zh`; English for other languages).
- Community screens use the room filter `RoomFilter` (`engine.app.lobby`, `sc4j-engine`), the widgets `ChatLogBox` and `TableBox` (`engine.client.ui`, `sc4j-engine-client`) and the list of recent items `RecentItems` (`base.file`, `sc4j-base`: `RecentItems.read(file)`, newest first, 10 by default), for example of the maps a player hosted.
- Wire: [protocol reference](beaconlink/protocol.md); running a node: [operator guide](beaconlink/operator.md).

### 2.11 Expose settings

Goal: settings the player sets in the launcher before the run, and options the mod's screens change during it.

1. Declare pre-run settings in the manifest's `settings` ([section 2.11.1](#2111-pre-run-settings)).
2. Read them in `load` by typed key.
3. Register in-game options in code with `registerOptions` ([section 2.11.3](#2113-in-game-options)).

```json
"settings": [
  {"key": "dataFolder", "type": "directory", "required": true, "label": {"en": "Data folder"}, "check": {"contains": ["game.info"]}}
]
```

```java
LocalFolder    dataFolder  = context.getFiles().getFolder(context.getSettings().get(SettingKey.of("dataFolder", String.class)));
IntegerSetting cameraShake = new IntegerSetting("cameraShake", LocalizedText.of(Map.of("en", "Camera shake (%)")), null, false, 100, null, 0, 100);

registration.registerOptions(SettingsSchema.of(List.of(cameraShake)));
```

Result: the launcher shows a folder picker for the data folder and keeps the mod at `WARNING` until it is set; the run asks the user once whether the mod may read the folder and then reads it, and the camera shake is kept in `options.json` of the storage (`ModRun.getOptions()`).

Example: the example's [`sc4j-mod.json`](../mods/example/src/main/resources/sc4j-mod.json) declares no settings of its own and lists eight engine settings in `engineSettings`; the launcher and the default client's [`StandardOptionsPopup`](../sc4j-engine/src/main/java/org/fogofwarlabs/sc4j/engine/app/scene/StandardOptionsPopup.java) show them in a `SettingsForm`.

#### 2.11.1 Pre-run settings

- Entries with `key`, `type` (`directory`, `file`, `choice`, `integer`, `string`, `boolean`), `label`, `description`, `required`, `default`, `message` and type fields (`SettingsSchema` of `SettingDefinition<T>`).
- Labels are texts by language like `label`: a `choice` may label its options (`"optionLabels": {"low": {"en": "Low", "ko": "낮음"}}`, `getOptionLabel(option)`), an `integer` some values (`"valueLabels": {"0": {"en": "None", "ko": "없음"}}`, `findValueLabel(value)`).
  - The launcher's form and the engine's options window show an option or a value by its label, else as it is.
  - A problem of a value shows the setting's `message`, else the message of its `ProblemCode` (`getMessage()`, English, Korean and Chinese) with the setting's label and what its checks expect (`SettingDefinition.describeProblem(problem, language)`).
- The launcher shows and validates the mod's settings and saves `userdata/mods/<id>/settings.json`, without the values equal to their defaults.
  - A shared setting keeps its value, and a setting the form does not show keeps its saved value (`SettingValueStore.write(schema, values)`).
  - So a setting follows its default, also a mod's `engineDefaults`.
- The run reads them by typed key: `ModContext.getSettings().get(SettingKey.of("scoreLimit", Integer.class))`. The value of a `directory` or `file` setting is the path as text (`String.class`).
- A `choice` with `"localeDefault": true` names locales in its options (`enUS`, `ko-KR`) and defaults to the option of the user's locale (`koKR` for Korean in Korea), else to `default`.
  - The mod host resolves the run's settings, in-game options and launch options for the run's locale (`ModContext.getLocale()`), the launcher its form and the settings check of its mod list for its display language (`SettingsSchema.withLocale(locale)`).
  - A value equal to that default is not saved, so the setting follows the user's locale until the user picks another option, and the mod declares no option of its own for it.
- Missing required settings make the mod `WARNING`. A game and a task do not start without them; a tool does ([section 2.14.2](#2142-tools)).

#### 2.11.2 Directory settings

Directory settings have a folder picker and three optional fields:

- `check.contains`: relative paths the folder must hold all of; `check.containsAny`: relative paths it must hold at least one of (for example the program of each platform's build). Else `message` is shown.
- `detect`: uninstall entry names (`uninstallEntries`) and folder names below the program folders (`programFolders`).
  - While the setting is empty, the launcher and the runtime look there read-only and save the first folder that passes `check`.
  - The launcher checks that the folder is there; it does not look at a folder of another computer (`\\server\share`), since that would connect to it. The run checks only the text.
  - The program folders are those of Windows; on macOS `/Applications` and `~/Applications`.
  - On Linux and macOS also `drive_c/Program Files (x86)` and `drive_c/Program Files` of the Wine prefixes at their default places (`WINEPREFIX`, `~/.wine`, Steam Proton `steamapps/compatdata/<app>/pfx`, Lutris `~/Games/<game>`, Bottles, CrossOver).
  - Uninstall entries are read on Windows only.
- `shared`: a name under which mods share one value, saved in `userdata/shared-settings.json`.

The mod reads the path with `ModContext.getSettings().get(SettingKey.of(key, String.class))` and opens the folder with `ModContext.getFiles().getFolder(path)`. The setting is no permission: the user is asked when the mod first uses the folder ([section 2.17.4](#2174-permissions)).

#### 2.11.3 In-game options

- Settings of the same model that the mod's options screen changes, registered in code with `registerOptions(SettingsSchema)` (every required option with a default) and kept in `userdata/mods/<id>/options.json` (`ModRun.getOptions()`).
- A value equal to its default is not saved.
- Options declared in code may also take the types a manifest cannot declare, so a game keeps its whole client settings file in the options:
  - `EnumSetting`: a constant of an enumeration, saved in lower case; `withOptionLabels(labels)` gives the constants labels.
  - `DecimalSetting`: a number with optional bounds.
  - `KeyBindingSetting`: `KeyBindings` of the game's actions, each a `KeyStroke` such as `control+S`, whose key name is the engine `Key` constant and whose modifier mask has the bits of `KeyModifier`, or the key of a character such as `'a'` or `shift+'?'` (`KeyStroke.ofCharacter`), for games whose bindings name typed characters. A setting created with `sharingStrokes` binds one key to several actions, for example the command cards of different units. `withActionLabels(labels)` gives the actions labels.
  - `ListSetting`: a list of an element setting's values, key `SettingKey.ofList(name, elementType)`.
  - `PairSetting`: two integers as one text with the setting's separator, such as a size `640x480` or a position `12,34`, with optional bounds of either integer; the value is an `IntegerPair`.
  - `DecimalPairSetting`: the same with two decimal numbers, such as a scale `1.5x2.25` or a position `3850,3800.5`; the value is a `DecimalPair`.

#### 2.11.4 Engine settings

- The engine's settings follow the mod's settings in every mod (`EngineSettings`: `uiScale`, `vsync`, `windowMode`, `windowWidth`, `windowHeight`, `gameFrameLimit`, `menuFrameLimit`, `doublePressInterval`, `gameSpeed`, `scrollSpeed`, `soundVolume`, `musicVolume`, `lanBindAddress`; `ModManifest.getRunSettings()`).
  - `lanBindAddress` is the IPv4 address of this machine a hosted local network room binds, empty for every interface (`LanScene`); a mod lists it in `engineSettings` to show it in the launcher.
- `vsync` and `windowMode` are `EnumSetting`s of `VsyncMode` and `DisplayMode` (`manifest.settings`), saved as `off`, `on`, `adaptive` and `windowed`, `borderless`, `fullscreen`; their options, no frame limit and a silent volume have labels.
- A manifest may not use their keys.
- The launcher and the engine default options popup show the engine settings the manifest lists in `engineSettings` (`ModManifest.getLauncherSettings()`, `getShownEngineSettings()`), and the mod's `engineDefaults` replace their defaults ([section 4.1](#41-manifest-fields)).
- The run reads them by typed key: `get(EngineSettings.UI_SCALE)`.
- A screen may also change the engine settings (`SettingValues.set`); the client applies them at once.
- The engine saves what changed (settings file, options file) after each client frame and when the run ends (`ModRun.saveChangedSettings()`, `hasUnsavedSettings()`), so a mod only sets values; `ModRun.saveSettings()` writes both files at once.

#### 2.11.5 Launch options

- A mod declares the launch options of its client with `ModRegistration.registerLaunchOptions(SettingsSchema)` (typed settings, for example a screenshot file or a frame count).
- A client run then takes the mod arguments after `--` as those options: `--<key> <value>`, a `boolean` option as a flag, a list option once per element, a `PairSetting` or `DecimalPairSetting` as its text such as `--window 640x480` (`SettingArgumentsUtils.parse` and `toArguments`). There are no positional arguments.
- `registerLaunchOptions(schema, aliases)` adds aliases, short or alternative names that start with `-` and stand for an option (`Map.of("-h", "help")`; checked with `SettingArgumentsUtils.checkAliases`).
- The runtime checks the arguments with `ModHost.readLaunchOptions` (unknown options or invalid values end the run with exit code 2), and the launch request carries them (`LaunchRequest.getOptions()`).
- A mod without launch options reads `ModContext.getArguments()` itself, a `ProgramArguments` ([section 2.14.3](#2143-arguments)).

### 2.12 Translation

Goal: texts shown to the user in the user's language, and texts other players write translated for this user.

1. Keep the mod's own texts in text catalogs, one per language, and read them through a `TextTable` for the run's current locale.
2. Send texts that players write, such as chat lines, to the run's translator.
3. To change the language while the run lasts, call `ModContext.setLocale(locale)`; listeners added with `addLocaleListener` rebuild what shows the old texts.

```java
TranslationContext chat    = new TranslationContext.Builder().setTextKind("chat line").build();
TranslationRequest request = new TranslationRequest.Builder(text, context.getLocale()).setContext(chat).build();

context.getTranslator().translate(request).thenAcceptAsync(translation -> this.show(translation.getTranslatedText()), client.getFrameLane());
```

Result: with a translation model installed in the launcher the line arrives translated, on the frame thread; without one the request answers `UNAVAILABLE` and the line stays as it is.

- The future completes on a worker thread, so what it does to the client goes through `SceneClient.getFrameLane()` (`thenAcceptAsync(..., lane)`, [section 2.5.1](#251-client-shell-and-scenes)).

A text table:

```java
enum MenuText implements TranslatedText {
    START_GAME("menu.start"), QUIT("menu.quit");

    private final String translationKey;

    MenuText(String translationKey) {
        this.translationKey = translationKey;
    }

    @Override
    public String getTranslationKey() {
        return this.translationKey;
    }
}

TextCatalog         catalog = new TextCatalog("mymod.texts.menu", MyMod.class.getClassLoader());
TextTable<MenuText> texts   = new TextTable<>(catalog, MenuText.class, context::getLocale);

String label = texts.get(MenuText.START_GAME);
```

- The catalog `mymod.texts.menu` is the resource `mymod/texts/menu.properties` in English with one file per other language (`menu_ko.properties`), in UTF-8, with `{0}`, `{1}` for values (`texts.format(text, values)`).
- The table checks at its creation that the catalog has every text of the enum. It reads the texts again when the locale changed; any other read allocates nothing.
- `TextCatalog.find(key, locale)` returns `null` for a key the catalog does not have, for texts that only some keys have.

The engine's texts and models:

- Engine HUD texts are text keys (`HudText`, catalog `hud.properties` with `hud_ko.properties`), read once per locale through the `TextCatalog` (`base.text`) into `HudTexts`, which `GameScreen` creates for the locale its builder gets and hands to its widgets.
- A change of the locale reaches the engine parts:
  - `StandardClient.getTexts()` (`AppTexts` of the context) reads the current locale at each read;
  - `SessionScene` sets the screen's locale (`GameScreen.setLocale`, which sets `HudTexts.setLocale`) and shows the command card of the new locale again;
  - `StandardMenuScene` builds its menu again; the other default scenes and popups read the texts when they open;
  - a mod's own `GameScreen` calls `setLocale` from its listener;
  - the `StandardLook` font makes the glyphs of any language when first drawn.
- A game whose language is fixed for a run does not call `setLocale`; nothing changes for it.
- Content names come from the game's `ContentNames` ([`ExampleNames`](../mods/example/src/main/java/org/fogofwarlabs/sc4j/example/client/ExampleNames.java) reads them from a text catalog, [`names.properties`](../mods/example/src/main/resources/example/texts/names.properties)).
- `ModContext.getTranslator()` translates texts shown to the player with the translation model the user installed in the launcher, else the model the command line names (`--translation-preset`); without one every request answers `UNAVAILABLE`.
- Translations are for display only.
- A request may carry a `TranslationContext`: the kind of text, a description and a glossary per target language (`setTextKind`, `setDescription`, `addGlossaryEntry`), which models such as Index-Translate-2B use and NLLB ignores; build it once and reuse it.

### 2.13 Write tests

Goal: tests that boot the mod through the engine, run its games and drive its client.

1. Add the engine's test fixtures to the mod's tests.
2. Boot the mod with `TestModHost` and run a task or an offscreen client; run a tool with `TestModHost.runTool`.
3. Check determinism outside the test's process with two runtime runs and the replay.

```groovy
dependencies {
    testImplementation testFixtures('org.fogofwarlabs.sc4j:sc4j-engine:<version>')
}
```

```java
ModHost host = TestModHost.open(TestModHost.readManifest(MyMod.class), new MyMod(), folder);
```

Result: the mod is booted through the engine's `ModHost` (no jar, no fakes) with its install in a scratch folder; `host.launch(...)` or an offscreen client run against it.

- A test's own code and a mod instance booted by it are not checked ([section 2.17.1](#2171-what-a-mod-may-use)); `checkMod` checks the jar.
- The storage folder works as in a run. Nobody can be asked in a test, so a place outside it is refused, except a path among the arguments given to `open` or `runTool`, which counts as typed by the user. `setPermissions(store)` of the options gives the run a `PermissionStore` of the test, with grants of its own.

Example: [`ExampleModTest`](../mods/example/src/test/java/org/fogofwarlabs/sc4j/example/ExampleModTest.java), [`ExampleClientScenario`](../mods/example-client/src/test/java/org/fogofwarlabs/sc4j/exampleclient/client/ExampleClientScenario.java) (an offscreen client).

In the test's process:

- `TestModHost.open(manifest, mod, folder, arguments...)` boots a mod instance.
- `TestModHost.runTool(manifest, mod, folder, toolId, arguments...)` runs a tool of the mod as the runtime does, without loading the mod instance, and returns the exit status.
- `ModHost.open(JarModSource.read(jar), TestModHost.createOptions(folder).build())` boots the built jar in its own class loader as the runtime does.
- Offscreen tests: create a `SceneClient` over an `ImageCanvas` with a silent audio device from `host.getRun()` (the headless platform), start it with `host.findClient()`, send input with `client.handleInput` and run `client.runFrame`.
- `ImageIO.write(canvas.getImage(), "png", file)` saves a picture in the test.

Input scripts:

- The runtime's `--input-script <file>` feeds a client run window input from a text file, one step per line: `wait N`, `pause MS`, `key NAME [shift+ctrl+alt]`, `keydown`, `keyup`, `keyrepeat`, `type TEXT`, `move X,Y`, `click X,Y [left|right|middle]`, `press`, `release`, `scroll N`, `shot FILE`, `exit`. With `--hidden` the client shows no window and plays no sound.
- Points are fractions of the framebuffer, and `#` starts a comment.
- `key` also types the character of the key if the key has one and no `control` or `alt` is given. The modifiers are `shift`, `control` (or `ctrl`), `alt`, `super`, `caps_lock` and `num_lock`, in either case.
- `wait N` holds the following steps until the client has drawn `N` more frames; a frame skipped with `skipFrame` does not count.
- `shot FILE` saves the next drawn frame; the following steps run once the file is written.
- The events take the window input's route, keys held by the script count as down for `SceneClient.isKeyDown`, and a malformed script ends the run with exit code 2.
- In a test, `SceneClient.runInputScript(InputScript.parse(lines))` runs a script on an offscreen client.
- For input that depends on the state of the running game, use `--control` ([section 2.13.1](#2131-control-a-client-from-an-external-program)).

Outside the test's process:

- Install the jar into a scratch install, run `--task simulate` twice (`--record` once) and `--task play-replay` on the replay, and compare the tick hashes.
- `--task network-test` checks a network game in one process, and `--task network-game` plays one machine of a network game per runtime.
- [`tools/determinism-check`](../tools/determinism-check/) does all of this in separate JVMs.

The published test fixtures are listed in the [API policy](api-policy.md#1-what-the-api-is).

#### 2.13.1 Control a client from an external program

Goal: an external program, such as a test tool, starts the mod's client, advances its games by ticks, sends input, captures screenshots and runs script code.

The runtime option `--control <port>` opens the port for the program. [Client control](client-control.md) describes the port for the author of the program: start, methods, events, errors, script code and an example. This section contains the part of the mod.

1. Show each game with a `ShownSession`. The engine's game and replay scenes do so; a scene without one calls the `GameStage` itself ([section 2.5.10](#2510-showing-a-game)).
2. Optional: define script functions for the program with `addConsoleApi`, and add methods to the protocol with `addDomain`.

```java
ClientFactory factory = client -> {
    ClientControl control = client.findControl();

    if (control != null) {
        control.addConsoleApi(clockApi);
        control.addDomain(new ClockDomain(clock));
    }

    return new MenuScene(client);
};
```

Result: with `--control` each game of the mod is held before its first tick, and the program can call the functions and methods of the mod.

- `SceneClient.findControl()` returns the `ClientControl` of a client with a control port, `null` without one.
- `addConsoleApi(api)` adds the functions of a [`ScriptConsoleApi`](#277-script-console) to the script code. It can be called only while the `ClientFactory` creates the first scene.
  - All APIs and the object `control` of the engine are in one script machine. The names of the global objects and the file names of the preludes must be unique among them, `control` and `control.js` are used by the engine, and a limit that one API sets applies to all.
  - The client does not start if a name is used twice or a prelude fails. If the script runtime is not available, the client starts without script functions, and the domains work.
  - To let other code of the mod, for example its extensions, add functions, collect their `ScriptConsoleApi` objects before the first scene is created and call `addConsoleApi` for each. The preludes run in the order of these calls, and a prelude can add functions to an object of an earlier API through `host` ([section 2.7.6](#276-script-api)).
- `sendScriptEvent(event, values...)` calls the listeners that the script code added with `control.on(event, listener)`. All events share one set of names, in which the engine uses `tick`, `ended`, `desynced` and `departed`. The values are numbers, texts, booleans, `null` and other plain values of `ScriptMachine`. A function of the script code must not call this method.
- `addDomain(domain)` adds the methods of a `ScriptInspectorDomain` ([section 2.7.5](#275-debugging-and-devtools)), and `sendEvent(domain, event, parameters)` sends an event to the connections that enabled the domain. The names `Game`, `Page`, `Input`, `Runtime` and `Debugger` are used by the engine. A domain can be added at any time, also by an extension of the mod, and stays until the client ends; a name that is in use is an `IllegalArgumentException`.
- Call the methods of `ClientControl` on the client thread. Requests to a domain and script code run on it too, at the start of a frame; the listeners and conditions of script code also run after a tick. Only the response to a request can be sent from another thread.
- `getSimulationControl()` returns the `SimulationControl`, which holds and advances the shown game; its `getState()` returns whether no game is shown, or the game is held, advances, runs or has ended.
- `SessionScene.endGame(end)` or `ShownSession.end(end)` reports an end that the engine does not detect. `SimulationEnd.ofFailure(exception)` creates the end for an error, with the reason `stalled` if the exception is or was caused by a `StalledTickException`; a `SimulationEnd.Builder` creates an end with a reason and details of the mod, and `end.toBuilder()` adds details to an existing end.
- `SimulationControl.setMaximumFrameTime(millis)` limits the client time that one frame of an advance adds; the length of a longer tick is added in several frames. By default there is no limit.
- The control ends a tick that exceeds its time limit, by default 10 seconds, only where the game allows it. A loop whose length depends on the data of a map tests `game.getTickRunner().isStopRequested()` in each iteration and throws a `StalledTickException` (`StalledTickException.create(tickRunner)`) if the result is `true`; a subclass can contain values that describe the loop. The game then ends with `SimulationEnd.STALLED_REASON`. The exception leaves the update of the scene and ends the client unless the scene catches it. To keep the state of the game readable, the scene catches the exception that `game.getTickRunner().findFailure()` returns and rethrows every other one. Setup ticks are not ended.
- `TickRunner.refuseStop()` excludes the running tick from the limit and from the reports of the `TickWatch`. A mod with its own `ScriptInspector` calls it in `ScriptInspectorTarget.onPaused()`, because the time of a debugger pause is part of the time of the tick.
- A game with untimed ticks (`SimulationPacer.setUntimedTicks`) implements `UntimedTicks.getClientMicroseconds()` to define the client time that an advance adds for such a tick; the default is 0.
- Use the client time (`SceneClient.getTime()`), not the clock of the computer, for everything the client shows. It does not change while a game is held. `SceneClient.isTimeHeld()` returns whether it is held; without a control the result is always `false`.
- Document the functions, methods and events of the mod for the authors of programs.

### 2.14 Tasks and tools

Goal: work of the mod beside its client, started from the command line.

| | Task | Tool |
|---|---|---|
| What it is | a job on the loaded game | a program without the game |
| Class | `ModTask` | `ModTool` |
| Declared | in `load` with `registerTask` | in the manifest's `tools` |
| Started with | `sc4j-runtime --mod <jar> --task <name>` | `SC4J.bat tool <mod id> <tool id>` |
| Gets | `ModRun`, `LaunchRequest` | `ModContext` |
| Without a required setting | does not start | starts |

#### 2.14.1 Tasks

Goal: a job that uses the mod's games, content or formats, for example a simulation.

1. Implement a `ModTask` with a name.
2. Register it in `load` with `registerTask`.

```java
registration.registerTask(new ModTask() {
    @Override
    public String getName() {
        return "list-maps";
    }

    @Override
    public void run(ModRun run, LaunchRequest request) throws ModException {
        for (MapReference map : run.requireGames().getMaps()) {
            run.getContext().getLogger().info("MAP: {0}", map.getName());
        }
    }
});
```

Result: `sc4j-runtime --mod <jar> --task list-maps` loads the mod, runs the task and closes the mod.

Example: the engine's default tasks ([section 4.3](#43-default-tasks)), such as [`NetworkGameTask`](../sc4j-engine/src/main/java/org/fogofwarlabs/sc4j/engine/mod/task/NetworkGameTask.java); the example mod registers none of its own.

- A task has no window, audio or input.
- Its arguments are the mod arguments after `--`, read with `run.getContext().getArguments()` ([section 2.14.3](#2143-arguments)).
- `registerGames` gives every mod the engine's default tasks ([section 4.3](#43-default-tasks)).
  - A mod that registers its games (`registerGames(definition -> new MyGames(...))`, a `ModGames`: maps, a setup of computer players, a game of a setup, its end and outcome, setup codec, commands, lobby maps) has the engine's default tasks (`engine.mod.task`); a task of its own with the same name replaces one.
  - A mod whose maps, lobby and network games are its own registers only what playback needs (`registerPlaybackGames(definition -> setup -> ...)`, a `ModPlaybackGames`: a game of a setup) and has `play-replay` alone.

#### 2.14.2 Tools

Goal: a program that works on files or data of the mod, for example a check, a converter or an export.

1. Declare the tool with its class in the manifest's `tools` ([section 4.1](#41-manifest-fields)).
2. Write the class: public, in the mod jar, with a public constructor without arguments, implementing `ModTool`.

```json
"tools": [
  {"id": "check", "entry": "com.example.mymod.CheckTool", "description": {"en": "Checks the data."}}
]
```

```java
public final class CheckTool implements ModTool {
    @Override
    public int run(ModContext context) throws ModException {
        if (!context.getArguments().isEmpty()) {
            throw ModException.create("Tool check takes no arguments: {0}", context.getArguments());
        }

        try (PackAssets assets = PackAssets.openResources(CheckTool.class.getClassLoader(), "my-mod/pack")) {
            PackContent pack = PackContentReader.read(assets, new ContentRegistry());

            System.out.println("Unit types: " + pack.getTypes(UnitType.KIND).size());
        } catch (IOException exception) {
            throw ModException.create(exception, "The pack cannot be read: {0}", exception.getMessage());
        }

        return 0;
    }
}
```

Result: `SC4J.bat tool my-mod check` runs the tool and exits with its return value.

Example: the `maps` tool of the example, [`MapsTool`](../mods/example/src/main/java/org/fogofwarlabs/sc4j/example/tool/MapsTool.java).

The command:

- `SC4J.bat tool <mod id> <tool id> [arguments]` (Linux and macOS `SC4J`, Windows console `SC4J-cli.exe`) starts the runtime with `--tool <tool id> -- <arguments>` in the caller's current folder.
- `tool` lists the tools of the installed mods with their descriptions, `tool <mod id>` those of one mod.

The run:

- The runtime creates the tool's class and calls `run(ModContext)`. It does not create the mod's entry class: `Mod.load` is not called, and there is no `ModRun`, so no games, formats, options or identity. Work that needs them is a task ([section 2.14.1](#2141-tasks)).
- `ModContext` gives a tool what it gives `load` ([section 3.2](#32-mod-lifecycle)): arguments, settings, files and map folders, network, permissions, logger, locale, translator and work scope, and also the starter of new runs.
- The classes and resources of the mod jar and of the mods it requires are there as in a game run.
- A tool opens what it needs and closes it before it returns. Code that `load` and a tool both need goes into a class that each of them opens for itself.
- A tool starts without a value for a required setting; `getSettings().hasValue(key)` is `false` then. A tool that needs the value checks it and throws a `ModException`.
- Settings a tool changes are not saved.
- The return value is the exit status, `0` for success.

Permissions:

- The mod check and the permissions are those of a game run ([section 2.17](#217-files-network-and-permissions)).
- A tool runs without the launcher's windows: what it may do beyond its storage folder and the paths among its arguments comes from what the user always allowed the mod and from `--allow` right after `tool` (`SC4J.bat tool --allow network my-mod upload`, [section 2.17.7](#2177-run-without-the-launcher)).

A tool that starts the game:

```java
StartedRuntime game = context.getRuntimeStarter().start(List.of("--map", "maps/built.json"));

return game.waitFor();
```

- `RuntimeStarter.start(modArguments)` starts the mod's client in a process of its own with the arguments after `--`, for example to show a map the tool built. `StartedRuntime` waits for its end (`waitFor()`, `waitFor(duration)`) or stops it (`stop()`).
- The new run has the storage folder, the console and the permissions of the tool's run. A path in the arguments is only a text there, so hand over files of the storage folder or places the tool may use already.
- The new run is a game run: it does not start without a required setting.
- Only the run of a tool can start another one; anywhere else `start` throws an `UnsupportedOperationException`.

#### 2.14.3 Arguments

```java
@Override
public int run(ModContext context) throws ModException {
    ProgramOptions options = context.getArguments().parseOptions("pack", Set.of("--source", "--output", "--level"), Set.of("--quiet"));
    LocalFolder    source  = options.findFolder("--source");
    LocalFile      output  = options.findSaveFile("--output");

    if (source == null || output == null) {
        throw ModException.create("Tool pack needs --source <folder> and --output <file>");
    }

    int level = options.readInt("--level", 6, 0, 9);

    try {
        new MyPacker(level, options.has("--quiet")).pack(source, output);
    } catch (IOException exception) {
        throw ModException.create(exception, "Cannot write {0}", output);
    }

    return 0;
}
```

- `ModContext.getArguments()` holds the arguments of the run, of a tool as of a game, as `ProgramArguments`: `getTexts()`, or `parseOptions(name, valueOptions, flags)` for `--option value` and flags in any order, which throws a `ModException` for an unknown, repeated or incomplete option.
- A path the user typed is the permission for the run, to read (`getFile`, `getFolder`, `findFile`, `findFolder`) or to write (`getSaveFile`, `getSaveFolder`, `findSaveFile`, `findSaveFolder`). Relative paths start at the folder the program was started in.
- `getFile(text)` and its siblings take only an argument, or the value of an argument `--key=value`; another text is an `IllegalArgumentException`. Other paths go through `ModContext.getFiles()`.

### 2.15 A mod inside this repository

Goal: a mod that builds against the engine projects of this repository, like the example mods.

1. Put the mod under `mods/` with a `build.gradle` that applies the mod plugin, as [`mods/example/build.gradle`](../mods/example/build.gradle) does.
2. Build the development install with `.\gradlew.bat devInstall`.

Result: the engine dependency is the engine projects, and the install is `build/dev-install/`.

- The example mods use the same plugin as a mod of its own repository.
- Checks: `checkOtherGameNames` of every mod under `mods/` (names no other game) and the root `determinismCheck` on the example ([`tools/determinism-check`](../tools/determinism-check/): local, network, Beacon.Link, rollback and replay runs in separate JVMs give the same tick hashes, [section 3.1](#31-determinism-shared-and-local-state)). `checkMod` checks each mod jar as in a mod's own repository ([section 2.17.1](#2171-what-a-mod-may-use)).
- Tests run the jar through `TestModHost` (`ExampleModTest`) and the own client offscreen (`ExampleClientScenario`).
- `checkSimulationDeterminism` checks the engine's simulation packages by the rules of [section 3.1.1](#311-rules-for-simulation-code).

### 2.16 Release and list in the catalog

Goal: players install the mod from the launcher.

1. Publish a GitHub release of the mod's repository with the jar and its checksum. The jar has to pass `checkMod` ([section 2.17.1](#2171-what-a-mod-may-use)); the launcher refuses one that does not.
2. Add the mod to the catalog [`fogofwarlabs/sc4j-mods`](https://github.com/fogofwarlabs/sc4j-mods).

| Release asset | Content |
|---|---|
| `<id>.jar` | the mod jar |
| `<id>.jar.sha256` | the SHA-256 checksum of the jar |

The catalog's `mods.json` (`"format": 1`) has one entry per mod:

| Field | Required | Value |
|---|---|---|
| `name` | yes | per language, like the manifest's `name`: `{"en": "My Mod", "ko": "내 모드"}` |
| `repository` | yes | the GitHub repository, `owner/name` |
| `description` | no | per language, like `name` |

```json
{"format": 1, "mods": [{"name": {"en": "My Mod"}, "repository": "owner/my-mod", "description": {"en": "A small game."}}]}
```

Result: the launcher lists the mod in the user's language and installs the latest release.

A mod asks for a newer SC4J release with `ModServices.findReleaseStatus()` ([section 3.2](#32-mod-lifecycle)); the catalog reader itself is closed to mods.

### 2.17 Files, network and permissions

Goal: read and write files, open sockets and websites from a mod.

1. Keep the mod's own files in its storage folder with `context.getFiles()`: nobody is asked.
2. For another place, let the user pick it in a file window, or name its path: the user is asked once.
3. Handle a refusal like a missing file: `PermissionDeniedException` is an `IOException`.
4. Run `.\gradlew.bat checkMod`: it finds what a mod may not use.

```java
LocalFile notes = context.getFiles().getStorageFolder().getFile("notes/latest.txt");

notes.writeText("Second mission done");

String text = notes.exists() ? notes.readText() : "";
```

Result: the file `userdata/mods/<id>/notes/latest.txt`, written without a question.

A mod reaches files, folders and the network only through the engine. The engine asks the user in a window of the launcher before a mod gets anything outside its own folder.

#### 2.17.1 What a mod may use

The mod check reads the class files of the mod jar and of the mods it requires, and refuses every class, method and field that is not open to mods. It runs in `checkMod` during the build, in the launcher, and in the runtime before a class of the mod is loaded. No setting turns it off.

- Open: the engine modules `sc4j-base`, `sc4j-mod-manifest`, `sc4j-engine-core`, `sc4j-engine-asset`, `sc4j-engine-sim`, `sc4j-engine-net`, `sc4j-engine-client`, `sc4j-engine-script`, `sc4j-engine`, `sc4j-net`, `sc4j-beaconlink-api`, `sc4j-beaconlink-chat` and `sc4j-translate`, without the packages `engine.mod.host` and `engine.script.wasmtime`.
- Open from the JDK: `java.lang`, `java.math`, `java.text`, `java.time`, `java.util` with its concurrency, streams, regular expressions and zip streams, streams and buffers (`java.io`, `java.nio`), `java.lang.foreign` memory of an `Arena`, digests, signatures and ciphers, drawing into a `BufferedImage` with `java.awt`, and `javax.imageio` over streams.
- Closed: the other modules of SC4J and the libraries of the runtime (LWJGL, FFmpeg and others).
- A single member of an open class can be closed, for example because it takes a `java.nio.file.Path`. Such a member is there for the engine, tools and tests.
- Libraries in the mod jar are checked like the mod's own classes.

| Refused | Use instead |
|---|---|
| `java.nio.file`, `java.io.File`, `FileInputStream`, `FileOutputStream`, `FileReader`, `FileWriter`, `RandomAccessFile`, file channels | `LocalFile` and `LocalFolder` ([section 2.17.2](#2172-files)) |
| `PrintStream`, `PrintWriter` and `Formatter` with a file name | the same classes over `LocalFile.openOutput()` |
| `ZipFile`, `JarFile` | `ZipInputStream`, `JarInputStream` over `LocalFile.openInput()` |
| `java.net` sockets and connections, `InetAddress`, `java.net.http`, network channels | rooms ([section 2.9](#29-network-games-and-beaconlink-rooms)), `NetworkAccess` ([section 2.17.5](#2175-sockets-of-the-mods-own)) |
| `ProcessBuilder`, `Process`, `ProcessHandle`, `Runtime.exec` | `RuntimeStarter` in a tool ([section 2.14.2](#2142-tools)) |
| `System.load`, `System.loadLibrary`, `Linker`, `SymbolLookup`, `MemorySegment.reinterpret` | nothing: a mod has no native code |
| `Class.forName`, `java.lang.reflect`, method handles by name, class loaders of the mod's own | an interface, a constructor reference or `ServiceLoader` |
| `System.getenv`, `System.getProperties`, `System.setProperty` | settings and launch options ([section 2.11](#211-expose-settings)), `System.getProperty` |
| `ObjectInputStream`, `Properties.loadFromXML` | `DataInputStream`, `Properties.load` |
| `java.util.logging` file and socket handlers | `ModContext.getLogger()` |
| `java.awt` windows, clipboard, `Desktop`, `Robot` | the client platform ([section 2.5.12](#2512-platform-and-drawing)), `ModContext.openWebsite` |

`checkMod` lists every refused name with the class that uses it and what to use instead:

```text
code.refused (java.nio.file.Files): Use LocalFile and LocalFolder. In: com.example.mymod.SaveFile
```

- The full list is written to `build/reports/sc4j/mod-check.txt`. `check`, `run` and `installMod` run the check first.
- `code.missing` names something the engine version does not have, `code.unreadable` a class file the check cannot read, `archive.entry` an entry of the jar that is not accepted.
- In the launcher such a mod has the status `ERROR` with "The mod uses code that is not allowed." or "The mod does not fit this engine version.".

#### 2.17.2 Files

`ModContext.getFiles()` (`ModFiles`) gives the mod's files:

- `getStorageFolder()` is the mod's own folder `userdata/mods/<id>/`; `getMapsFolder()`, `getReplaysFolder()`, `getSavesFolder()` and `getCacheFolder()` are folders in it. They need no permission.
- `getFile(path)` and `getFolder(path)` take a path relative to the storage folder, which cannot leave it, or an absolute path of any place, which needs a permission when it is used.

`LocalFile` and `LocalFolder` (package `base.file`):

- They name a place; creating one touches no disk and asks nothing.
- `LocalFile` reads (`readAllBytes`, `readText`, `openInput`, `openChannel`) and writes (`write`, `writeText`, `writeNew`, `openOutput`, `openAppend`). `write` and `writeText` replace the whole file or leave it as it was, and create the missing folders. `writeNew` writes only a file that does not exist yet and returns whether it did.
- `copyTo`, `moveTo` and `delete` need no stream. `getLocation()` is the absolute path as text, for a saved setting or a message.
- `LocalFolder` gives what is in it: `getFile(path)`, `getFolder(path)`, `getFiles()`, `getFolders()`, `getAllFiles()` with the subfolders, and `getFreeFile(name)`, which adds `-2`, `-3` and so on to a name that is taken.
- `getFile(path)` of a folder throws an `IllegalArgumentException` for a text that leads out of the folder. For a text from a saved file, a network message or the user, `findFile(path)` and `findFolder(path)` return `null` instead, and also when nothing is there.
- `exists()` is `false` for a file that may not be read.
- A file that came from a folder uses the permission of that folder, so one answer covers all its files.

Read and write large files on `ModContext.getWork().getBlocking()`, not on the frame thread.

#### 2.17.3 File windows

The file windows of the launcher let the user pick a place. The pick is the permission for the run; no question follows.

```java
FileChoice choice = new FileChoice.Builder().addExtension("json").setFileName("my-map.json").build();

context.getFiles().chooseSaveFile(choice).thenAcceptAsync(file -> {
    if (file == null) {
        return;
    }

    try {
        file.write(contents);
    } catch (IOException exception) {
        context.getLogger().exception(LogLevel.WARNING, exception, "The map was not written to {0}", file);
    }
}, context.getWork().getBlocking());
```

- `chooseFile(choice)`, `chooseFiles(choice)` and `chooseFolder(choice)` pick files or a folder to read, `chooseSaveFile(choice)` a file to write.
- The future gives `null` (an empty list for `chooseFiles`) when the user cancelled or the run has no window. It completes on a worker thread; use `thenAcceptAsync` with `SceneClient.getFrameLane()` for what the screen shows.
- `FileChoice.Builder` sets the extensions without a dot (none: every file), the folder the window opens in (`setStartFolder`) and the name of a file to save (`setFileName`, at most 120 characters). The launcher writes the window's title and the names of the file types.
- `chooseSaveFile` needs at least one extension. The window adds the first one to a name without any of them and asks before it replaces a file.
- Files and folders the user drops on the window are permitted to read in the same way ([section 2.5.5](#255-text-input-and-file-drops)).

#### 2.17.4 Permissions

A `Permission` (package `base.permission`) names what the user can allow:

| Permission | Allows |
|---|---|
| `Permission.ofReadFolder(path)` | reading a folder with everything in it |
| `Permission.ofWriteFolder(path)` | reading, writing and deleting in a folder with everything in it |
| `Permission.ofReadFile(path)` | reading one file |
| `Permission.ofWriteFile(path)` | reading, writing and deleting one file |
| `Permission.ofNetwork()` | sockets of the mod's own ([section 2.17.5](#2175-sockets-of-the-mods-own)) |

A mod needs no call for them: a file, folder or socket asks by itself when it is first used, and the calling thread waits for the answer. Ask ahead where it fits the player better, for example in a menu:

```java
LocalFolder folder     = context.getFiles().getFolder(path);
Permission  permission = Permission.ofReadFolder(folder.getLocation());

context.getPermissions().request(permission).thenAcceptAsync(status -> {
    if (status == PermissionStatus.GRANTED) {
        this.openImport(folder);
    } else {
        this.showImportRefused();
    }
}, client.getFrameLane());
```

- `request(permissions...)` asks for all undecided ones in one window and never waits. The status is `GRANTED` when every one is granted, else `DENIED`; `getStatus(permission)` returns the status of one (`GRANTED`, `DENIED`, `UNDECIDED`) without asking.
- The frame thread and a tick never wait for an answer. An undecided place used there throws a `PermissionDeniedException` at once, so ask ahead or use the file on a worker thread.

The window:

- It belongs to the launcher, not to the mod: its title is the mod's name, with the id and the repository, and it names each place or the network. A mod gives no text for it.
- "Always allow" keeps the answer for later runs of the mod; "Permissions" on the mod's page in the launcher lists such permissions and removes them. Without it the answer is valid until the run ends.
- Enter, Escape and closing the window deny, and a refusal is valid until the run ends: a mod cannot ask again. A place the user picks afterwards in a file window is allowed.
- Updating the mod keeps its permissions. Removing the mod, or installing it from another repository, removes them.
- SC4J's own files (its programs, the mod jars, accounts) and a folder that contains them are always refused. The storage folder of another mod is asked for like any other place.
- A mod loaded by another one with `requires` uses the permissions of the running mod.

Handling a refusal:

- `PermissionDeniedException` is an `IOException`, so code that handles a missing file handles a refusal too. `getPermission()` returns the missing permission.
- Offer the feature without the file or the network, and say in the mod's own screen what does not work.
- Test it with `.\gradlew.bat run '-Psc4j.allowAll=false'`, which refuses everything undecided ([section 2.17.7](#2177-run-without-the-launcher)).

#### 2.17.5 Sockets of the mod's own

Rooms on the local network and on Beacon.Link, their chat and `PeerMessages` need no permission ([section 2.9](#29-network-games-and-beaconlink-rooms)). For a protocol the engine does not speak, `ModContext.getNetwork()` (`NetworkAccess`, package `net.access`) opens UDP sockets with `Permission.ofNetwork()`:

```java
NetworkAccess    network  = context.getNetwork();
EndpointSettings settings = new EndpointSettings.Builder(NetworkAddress.ofEveryInterface(NetworkAddress.ANY_PORT)).build();

try (UdpDatagramEndpoint endpoint = network.openEndpoint(settings)) {
    NetworkAddress server = network.findAddresses("example.org", 7000).getFirst();
    ByteBuffer     answer = ByteBuffer.allocate(settings.getMaximumDatagramLength());

    endpoint.send(ByteBuffer.wrap(request), server);

    if (endpoint.waitForDatagram(Duration.ofSeconds(2)) && server.equals(endpoint.receive(answer))) {
        this.readAnswer(answer.flip());
    }
}
```

- `findAddresses(host, port)` looks a name up and `waitForDatagram(timeout)` waits, so run them on `ModContext.getWork().getBlocking()`. `receive(buffer)` never waits and returns `null` when nothing arrived.
- `EndpointSettings.Builder` sets the local address, the longest datagram (`setMaximumDatagramLength`, 1200 by default, at most 65507), a port shared with other programs (`setPortShared`) and the reach of multicast (`setMulticastHops`, `setMulticastLoopback`).
- `join(group, interface)` and `leave(group, interface)` receive a multicast group on one of `getInterfaces()`. `getComputerName()` is this machine's name on its network.
- `NetworkAddress` is an IP address with a port: `parse(ip, port)`, `ofLoopback(port)`, `ofEveryInterface(port)`. It never looks a name up.
- The mod closes its endpoints, at the latest in `Mod.close()`.
- TCP connections and HTTP are not open to mods.

#### 2.17.6 Websites

`ModContext.openWebsite(address)` opens an `http` or `https` address in the user's browser. The launcher shows the whole address and asks each time; the future gives whether it was opened, `false` in a run without a window. A mod gets nothing back from the website.

#### 2.17.7 Run without the launcher

The windows belong to the launcher. In a run without one, what the user allowed for always still counts, and everything undecided is refused and logged. `--allow` in front of `--` allows more, once per permission:

```powershell
sc4j-runtime --mod my-mod.jar --allow network --allow read-folder=C:\Data
SC4J.bat tool --allow write-folder=C:\Export my-mod export
```

| Option | Allows |
|---|---|
| `--allow network` | sockets of the mod's own |
| `--allow read-file=<file>`, `--allow write-file=<file>` | one file |
| `--allow read-folder=<folder>`, `--allow write-folder=<folder>` | a folder with everything in it |
| `--allow all` | everything the mod asks for; the log names each one (`ALLOWED without asking: ...`) |

- `--allow all` still refuses SC4J's own files, and the mod check stays. File windows and websites count as cancelled.
- The Gradle task `run` passes `--allow all`, so nothing is refused while a mod is developed. Read the log for what a player would be asked.
- `.\gradlew.bat run '-Psc4j.allowAll=false'`, or `sc4jMod { allowAll = false }` in `build.gradle`, runs the mod without it, to test refusals. `--args='--allow read-folder=C:\Data'` allows only what it names.
- A path among the mod's or the tool's arguments is a permission of its own ([section 2.14.3](#2143-arguments)).

## 3. Concepts

### 3.1 Determinism: shared and local state

The same commands must give the same simulation results on every machine. Network games, replays and saved games depend on it.

#### 3.1.1 Rules for simulation code

Mod simulation code (systems, behaviors, controllers) follows these rules:

- No `Math.random`, clock (`System.currentTimeMillis`, `System.nanoTime`, `java.time`) or `java.util` random generator (`Random`, `SecureRandom`, `SplittableRandom`, `ThreadLocalRandom`); use the game's seeded random generator.
- No hash-ordered collection (`HashMap`, `HashSet`, `Hashtable`, `IdentityHashMap`, `WeakHashMap`, `ConcurrentHashMap`) whose order the simulation sees, and no identity hash code; use lists, arrays, `LinkedHashMap` or the entity pools.
- No `float` or `double`: integers or engine fixed-point values.
- The game changes only through commands and tick phases, never from scenes, input handlers or other threads.
- Fixed order: systems and phases by registration, controllers by list, commands by submission.
- Tick listeners write nothing the state hash or the snapshot covers: they read the game and take only the output of a tick that a system holds for them, such as the tick's sounds.

The client may use anything.

Check it the way the root `determinismCheck` ([`tools/determinism-check`](../tools/determinism-check/)) does: two `simulate` runs and `play-replay` of the replay give the same `Game.computeSharedStateHash` after every tick (`--tick-hashes`, [section 2.13](#213-write-tests)).

#### 3.1.2 State scopes

A game whose ticks never read or write state of the machine they run on needs none of this section.

For tick code that reads or writes per-machine state, such as what this machine shows for its own player, the engine has these kinds:

- A machine part differs between machines, and a restore brings it back.
- A local part is this machine's own and stays out of the game's state.

| Kind | Declared with | Shared state hash | Full state hash | Snapshot |
| --- | --- | --- | --- | --- |
| Shared pool, column or system | the default (`StateScope.SHARED`) | in | in | shared part |
| Machine pool | `setPoolScope(kind, StateScope.MACHINE)` | out | in | shared part |
| Machine column | `ColumnKey.withScope(StateScope.MACHINE)` | out | in | shared part |
| Machine part of a system | `Game.addStateContributor(name, part, StateScope.MACHINE)` | out | in | shared part |
| Local pool | `setPoolScope(kind, StateScope.LOCAL)` | out | out | out, rebuilt after a restore (`LocalStateRebuilder`) |
| Local column | `ColumnKey.withScope(StateScope.LOCAL)` | out | out | out, rebuilt after a restore (`LocalStateRebuilder`) |
| Local values of a system | `LocalSnapshotContributor` | out | out | local section |
| Other local values of a system | `LocalStateRebuilder` | out | out | out, rebuilt after a restore |
| Machine inputs of a tick | `MachineInputSource`, `Game.getMachineInputs()` | out | out | out, recorded per tick and applied again at every run |
| Client writes between ticks | `Game.getLocalActions().run(action)`, `LocalAction` | out | out | the journal's position in the local section |

Local pools:

- A kind whose entities are this machine's own, such as the effects of the local presentation, has a local pool (`setPoolScope(kind, StateScope.LOCAL)`, `GameDefinition.getPoolScope`, `Game.getPoolScope`).
- Machines whose local pools differ stay in sync.
- Entities of one class that are partly shared and partly local are two kinds, a shared one and a local one.

Column scopes:

- A column of a pool has the later of its pool's scope and its key's scope, in the order `SHARED`, `MACHINE`, `LOCAL`.
- A link column (`EntityLinkColumn`: a reference column, or an entity index column `EntityIndexColumn.key(name, targetKind, none, reset)` whose `int` values name slots of the target pool) may refer only to a pool of the same scope as its own or an earlier one; `Game.create` rejects the definition with an `IllegalArgumentException`.
- A value that the simulation writes per shared entity by the machine it runs on and that a restore on this machine brings back, such as a mark of this machine's interface on a shared unit or the index of an entity of a machine pool, is a machine column of the shared pool.
  - Its key has the machine scope (`ColumnKey.ofInt(name, 0, reset).withScope(StateScope.MACHINE)`, `ColumnKey.getScope`).
- A value of this machine's own per shared entity that no restore brings back, such as a mark of the local view on a shared unit, is a local column of the shared pool (`withScope(StateScope.LOCAL)`).

Local values of systems:

- A system keeps local values of its own in the local section by implementing `LocalSnapshotContributor` (`writeLocalSnapshot`, `readLocalSnapshot`) and registering it (`Game.addStateContributor`); the parts are written in registration order.
- A part that exists only while the game runs, such as a part of a screen, is added by name to `Game.getLocalParts()` (`add(name, part)`, `remove(part)`) and written after the registered parts with its name and length. A restore reads it into the added part of the same name, skips a part no longer added and leaves a part added after the capture as it is.
- `LocalStateRebuilder` then rebuilds only the local state outside the local section.

#### 3.1.3 Per-machine state under rollback

Rebuilding local state:

- A local entity may refer to a shared one, but a restore brings the shared pools back with their generations, so once the ticks run again such a reference may name another entity that the new run put in the same slot.
- The system that owns the local state implements `LocalStateRebuilder`, registers it (`Game.addStateContributor`) and clears or rebuilds its local entities and local columns in `rebuildLocalState()`.
- The game calls it after every restore of a snapshot (a timeline restore, a saved game, a replay start), once the values are read and before `TickListener.onRestore` of the tick listeners.
- The rebuild writes only local state: a restore that checks the state hash (a saved game, a replay start, a seek back of a `ReplayPlayer`, a timeline that checks its restores) fails with an `IllegalStateException` when the state hash is no longer the captured one.

The local section of a snapshot:

- After the shared values a snapshot holds the local section: the registered `LocalSnapshotContributor`s, the position of the local action journal and the added local parts (`Game.writeLocalSnapshot`); no state hash covers it.
- `StateSnapshotBuffer.capture(game, hashed)` captures both parts and `restore(game, checked)` reads both.
- `restoreShared(game, checked)` reads only the shared part, keeps this machine's local state and rebuilds the rest (`LocalStateRebuilder`).
- A snapshot that goes to another machine leaves the local section out (`StateSnapshot.withoutLocalSection()`) and is restored with `StateSnapshot.restoreShared(game)`.
- The engine replay's start snapshot of a resumed game is one; a saved game keeps the local section.
- The wire form (`StateSnapshot.write`) holds the tick, the state hash, the length and the values of the shared part, then the length and the values of the local section (`getSize`, `getLocalSize`).

Machine inputs and local actions:

- A value the client supplies before every tick and the tick code reads, such as a camera, a pointer or key states, comes from a system that implements `MachineInputSource` (`writeMachineInputs`, `readMachineInputs`).
  - A part that is no system is added with `Game.getMachineInputs().addSource` before the first regular tick.
- The game's `MachineInputRecord` records the values at the first run of each tick and applies them at every run again (`Simulation.isRerun()`, a tick below the frontier `Simulation.getFrontierTick()`); the live values at a restore enter the next first run.
- Every call of a driver that restores, `Timeline.resimulate` (one that stops at its budget too) and `Timeline.rewind`, ends with `Simulation.applyLiveInputs()`.
  - So the client reads and writes its live values between the calls, and the next restore or tick keeps what the client wrote as the live values.
- A client write between ticks to local state that the tick code also writes, such as a mark of this machine's view, goes through `Game.getLocalActions().run(action)` (`LocalAction`, `LocalActionJournal`).
  - Between ticks the journal applies and keeps it; inside a tick or a replay of the journal it only applies it; after a restore it applies the kept actions again before their ticks.

Drivers and effects:

- A driver that reads the game before a tick's run calls `Simulation.prepareTick()` first (the timeline does).
- `Simulation.confirm(ticks)` drops what no restore reaches, `confirmEffects(ticks)` confirms only the effects (a replay player that seeks back), and `Simulation.dropCourse()` drops the course after a rewind (`Timeline.truncate` calls it).
- `TickEffects.submitConfirmed(tick, source, kind, effect)` holds an effect, such as an outcome screen, until its tick is confirmed.
- `submit(tick, source, kind, effect, matchWindow)` lets a later submit of the same source and kind within the window take a vanished long effect, such as a music track, over during the re-simulation, also at a tick past the frontier, so it neither stops nor starts again (`getTakenOverCount()`).
- One that no submit took over is cancelled once the re-simulation passed both the frontier and the window.

#### 3.1.4 Shared state hash

- `Game.computeSharedStateHash()` and `Simulation.computeSharedTickHash()` leave the machine parts out ([section 3.1.2](#312-state-scopes) lists them); `Game.hasMachineState()` returns whether a game has any.
- The network sessions exchange that hash and the replays record and check it, so machines whose machine parts differ stay in sync.
- `Game.computeStateHash()`, the periodic hashes (`Simulation.setHashListener`), the snapshots and their checks keep the full hash.

### 3.2 Mod lifecycle

A mod is one jar with the manifest `sc4j-mod.json` at its root (id, name, version, engine API version, entry class). The runtime of an SC4J install provides the engine and its libraries.

Run and identity:

- One mod runs per run, in its own class loader.
- The mod id names the mod's storage and log folders ([section 4.6](#46-mod-storage-folders)).
- The mod identity (`ModIdentity`, the engine's `SessionIdentity` of a mod run) is the engine API version, the mod id and version, the digest of the jar's content and the digest of the identity data the mod adds.
- Machines play together, and replays play back, only with equal identities.
- A mod that reads external data adds its version or digest with `ModRegistration.addIdentityData`.

Required mods:

- A mod can build on other mods: it names them in the manifest's `requires` ([section 4.1](#41-manifest-fields)) and compiles against their jars without bundling them.
- The runtime loads each required jar for the mod; the jars stay separate and the mod uses their classes.
- The required mods share the run of the mod: its storage folder and its permissions ([section 2.17.4](#2174-permissions)). The mod check covers their jars too.

The mod host:

- The engine's mod host (`ModHost`) creates the entry class (public no-argument constructor), calls `Mod.load(ModContext, ModRegistration)`, runs what was registered, and calls `Mod.close()`.
- For a tool it creates the tool's class instead and calls `ModTool.run(ModContext)`; the entry class is not created ([section 2.14.2](#2142-tools)).
- The runtime boots a mod jar through it; tests and tools boot a mod instance through it in their own process.

`load` and `close` ([`ExampleMod`](../mods/example/src/main/java/org/fogofwarlabs/sc4j/example/ExampleMod.java)):

- `load(ModContext, ModRegistration)`: open and check what the mod needs, then register. A `ModException` refuses the run; release what was opened before throwing.
- `ModContext` gives:
  - the manifest (`getManifest()`) and the settings (`getSettings()`, `SettingValues`);
  - the mod's files (`getFiles()`, `ModFiles`: storage, maps, replays, saves, cache and any other place, [section 2.17.2](#2172-files)) and its map folders (`createMapFolders()`);
  - sockets of the mod's own (`getNetwork()`), the permissions (`getPermissions()`) and websites (`openWebsite(address)`), all in [section 2.17](#217-files-network-and-permissions);
  - the current locale (`getLocale()`: the launcher's language, else the system's, until the mod changes it with `setLocale`; `addLocaleListener` for changes);
  - the mod arguments (`getArguments()`, `ProgramArguments`), the logger (`getLogger()`), the translator (`getTranslator()`, [section 2.12](#212-translation)) and the starter of new runs for tools (`getRuntimeStarter()`, [section 2.14.2](#2142-tools));
  - the run's work scope (`getWork()`): the threads, executors and loops of the run, closed after `Mod.close()`, or after the tool; the client's and each game session's scopes are its children.
- Read resources through the mod's class loader.
- The registration closes when `load` returns. Keep what the run needs in the objects you register; the run reaches the context through `ModRun.getContext()`.
- `close()`: release in reverse order; called only when `load` returned.

| Registration | What | Example |
|---|---|---|
| `getGameDefinition()` | game definition ([section 2.2](#22-add-rules-and-systems)) | `ExampleRules.define` |
| `getContent()` | content registry ([section 3.3](#33-content-packs)) | `ExampleContent.register` |
| `registerResourceProvider` | client resources | the pack |
| `registerReplayFormat`, `registerSaveFormat` | replay and save formats ([section 2.8](#28-replays-and-saved-games)) | engine formats |
| `registerGames` | the mod's games for the engine's default tasks ([section 2.14.1](#2141-tasks)) | `ExampleGames` |
| `registerPlaybackGames` | only the games of the mod's replays, for `play-replay` ([section 2.14.1](#2141-tasks)) | - |
| `registerTask` | an own `--task` ([section 2.14.1](#2141-tasks)) | - |
| `registerClient` | the client's first screen ([section 2.5](#25-client-screens)) | `StandardClientFactory` with `ExampleLookFactory`; the example client: `ExampleClientFactory` |
| `registerOptions` | in-game options ([section 2.11.3](#2113-in-game-options)) | - |
| `registerLaunchOptions` | launch options of the client ([section 2.11.5](#2115-launch-options)) | - |
| `addIdentityData` | identity data | - |

What the run gives:

- `ModRun` is what the run is given: the context, identity, game definition, games (`findGames()`, `requireGames()`, `findPlaybackGames()`, `requirePlaybackGames()`), resource provider, replays and saved games (`getReplays()`, `getSaves()`, [section 2.8](#28-replays-and-saved-games)), options, local network rooms (`createLanRooms()`) and services (`getServices()`: `findBeaconLink()`, `findReleaseStatus()`).
- `LaunchRequest` is what to start: the task (`findTask()`), the requested replay (`findReplay()`, a `ReplayRequest` with the file and the mod's format it is in) or game to join (`findJoin()`, a `JoinTarget`: an address `host:port` or a Beacon.Link room `beaconlink:<room id>`), and the values of the client's launch options (`getOptions()`).

Release status:

- The runtime offers the mod the status of the engine's check for a newer SC4J release (`ModRun.getServices().findReleaseStatus()`, a `ReleaseStatus` of `manifest.version`; `null` in tests).
- The state is `CHECKING`, `UP_TO_DATE`, `UPDATE_AVAILABLE`, or `UNKNOWN` when the read failed (`getState()`, `findLatestVersion()`, `getRunningVersion()`). A menu may ask it on every frame: the latest release is read once, on a thread of its own, when the mod first asks.
- A run that a launcher started uses the launcher's own result and reads the release itself only when the launcher has none.
- A test gives a fixed status with `new ModHostOptions.Builder(install).setReleaseStatus(ReleaseStatus.of(running, state, latest))`.

Native libraries:

- Before any native backend loads, the runtime sets up where they load their libraries from (LWJGL, JavaCPP for FFmpeg and CTranslate2, llama.cpp, wasmtime for scripts): `lib/natives` of the runtime folder, with their caches in its `.cache`.
- The mod plugin stages the natives of the script host for `run` and the mod's tests ([section 2.7.1](#271-runtime-and-machines)).
- A property that is already set (by the start script, a Gradle task or the command line) keeps its value.
- A mod sets no native library property and loads no native library ([section 2.17.1](#2171-what-a-mod-may-use)).

### 3.3 Content packs

A standard data pack holds JSON definitions, PNG pictures and WAV or Ogg Vorbis sounds under one jar folder. [Section 2.1](#21-add-units-and-data) shows how a mod loads one.

#### 3.3.1 Pack parts and resources

- A pack has four parts:
  - `PackSource` reads its files (a `LocalFolder`, a zip archive as a `LocalFile`, or class loader resources);
  - `PackAssets` is the resource provider over them (`PackAssets.openResources(loader, root)`, `PackAssets.open(folder)`, `PackAssets.open(zipFile)`);
  - `PackContentReader` reads its content file through the content schema;
  - `PackAnimationReader` (inside the content reader) reads its animations.
- The resource formats (`pack.json`, sprite sheets, tilesets, fonts, pictures, files) are the Javadoc of package `org.fogofwarlabs.sc4j.engine.resource.pack` ([package-info](../sc4j-engine-asset/src/main/java/org/fogofwarlabs/sc4j/engine/resource/pack/package-info.java)).
- The content and animation format is that of package `org.fogofwarlabs.sc4j.engine.pack` ([package-info](../sc4j-engine-sim/src/main/java/org/fogofwarlabs/sc4j/engine/pack/package-info.java)).
- The client reads every picture, sound, font and file through the registered `ResourceProvider`: `provider.load(ResourceTypes.SPRITE_SHEET, ResourceKey.of("soldier"))`.
- A `ResourceType<T>` is an open key with the model class of its resources; the engine types (`ResourceTypes`: sprite sheet, palette, tile graphics, tileset legend, picture, sound, string table, font, raw file) load the models of `sc4j-engine-asset`.
- In `pack.json` each type reads one section (`spriteSheets`, `tilesets`, `pictures`, `sounds`, `fonts`, `files`, ...) from resource ids to pack paths.
- Every picture of a sprite sheet, tileset, font or picture is a PNG or JPEG file (`PictureCodecs.STANDARD`); other formats are refused. A JPEG picture has no transparency.
- A sprite sheet definition lists its layers by role (`"layers": [{"role": "color", "image": "soldier.png"}, {"role": "team_mask", "image": "soldier_team.png"}]`); a scalar role reads one channel (`"channel"`: `red`, `green`, `blue` or `alpha`; a palette PNG through its palette colours and transparency), and `"trimmed": true` cuts every frame to its visible pixels.
  - `TextureSampling.LINEAR`, the default of `VisualSprites`, blends the pixels at a cell's edge with the neighbouring cell. Leave one transparent pixel at the cell edges, use `"trimmed": true` (every frame then gets a transparent border of its edge colours) or draw with `TextureSampling.PICTURE`.
  - Without `"channel"` every scalar role reads red, `shadow` and the mod's own roles too. A shadow picture that is black with transparency names `"channel": "alpha"`.
  - A detail sheet `<id>-<n>x` has the sheet's layers and grid with the frame size and anchor `n` times the sheet's. It is drawn at the sheet's size: `DetailUtils.loadSpriteSheets` gives its layout `n` times the units per pixel, and a detail sheet whose colour texels per pixel (`SpriteSheet.getTexelsPerPixel(LayerRoles.COLOR)`) are not `n` times the sheet's is refused.
- Particle styles are a resource type of the client, `ParticleStyle.RESOURCE_TYPE`. A mod adds it right after opening its pack, before the pack is read: `pack.addType(ParticleStyle.RESOURCE_TYPE, ParticleStyleLoader.SECTION, new ParticleStyleLoader())`.
  - `pack.json` lists them in the section `particles` (`"particles": {"sparks": "effects/sparks.json"}`), and `pack.load(ParticleStyle.RESOURCE_TYPE, ResourceKey.of("sparks"))` reads one. Keep the loaded style: every load creates a new one.
  - A definition has the values of `ParticleStyle.Builder` by name (`{"burst": 12, "life": [0.2, 0.5], "speed": [40, 120], "colors": [[0, "#FFF0A0"], [100, "#00401000"]], "blendMode": "additive"}`); an absent field keeps the builder's value. The fields are in the Javadoc of `ParticleStyleLoader`.
  - A `ParticleStyleLoader` subclass reads a game's own shapes and forces by type names of its own (`readShape`, `readForce`). A loader for another format reads its pictures with `PackPictureUtils.read` and its colours with `PackPaletteUtils.parseColor`.

#### 3.3.2 The content file

- `content.json` has one section per content kind (`units`, `weapons`, `motionProfiles`, `upgrades`, `techs`, `orders`, `sounds`, `visuals`, `factions`, `resourceKinds`, ... and the mod's own kinds), the animation sections `animationKinds` and `animationSets`, and `requirements`.
- A section maps each type name to its property values, by property name (`"hitPoints": 40`), or is an array of names for types with default values.
- `PackContentReader.read(pack, schema)` reads it through the content schema, usually the mod's `ContentRegistry`, into a `PackContent`.
- `PackContent.register` adds its types and its animation library.

#### 3.3.3 Animations

- An animation set is declared in `animationSets` and takes its animations from a sprite sheet of the pack (`"guard": {"spriteSheet": "soldier"}`, by default the sheet of its own name).
  - A set whose animations have sheets of their own lists them (`"guard": {"spriteSheets": ["guard-walk", "guard-attack"]}`): each animation is drawn from the sheet it is written in, with the sheet's `rows` as its facing rows, and a kind is written in one sheet only.
- An animation named `idle`, `walk`, `attack`, `construct` or `death` is the animation of the engine kind of that name; `animationKinds` lists the kinds a pack adds (`["collapse"]`).
- A visual type (`visuals`) names its sprite sheet (`spriteSheet`, by default its own name), the facing rows of the sheet (`facings`, default `1`) and its set (`"animationSet": "soldier"`).
- A unit type names its visual (`"visual": "soldier"`), and so does the motion profile of a projectile.
- An animation plays sound types by content id (`{"sound": "hit"}`), so they are declared in `sounds` like any other type.
- One instruction is one object with one keyword: `frame` (a column of the sheet; the client picks the facing row from the heading), `wait`, `waitRandom`, `jump`, `randomJump` with `chance`, `call`, `return`, `end`, `sound`, `attack` (the index of a weapon mount of the unit) and `move` (world units).
- A mod adds instruction keywords with `PackContentReader.read(pack, schema, instructionTypes)`.

#### 3.3.4 Kinds, properties and tables

Kinds and properties:

- A content kind is an open key, `ContentKind<T>` (the engine kinds are `UnitType.KIND`, `WeaponType.KIND`, ...).
- Each field of a kind is a `TypeProperty` declared once with its JSON name, default and column: `IntProperty`, `BooleanProperty`, `ReferenceProperty` (a type of another kind), `CostProperty` (an amount per resource kind), `AmountsProperty` (an amount per type of another kind), `TypeSetProperty` (a set of types of another kind, such as tags), `FootprintProperty`, `CollisionShapeProperty`, `ReferenceListProperty` and `ConstantProperty` (constant values without a column).
- The registry gives a property its position in its kind as its index, through which a table finds its column without a search; a property belongs to one kind and has the same position in every content.
- The engine registers its properties (`UnitProperties`, `WeaponProperties`, `MotionProperties`, ..., `PlayerProperties` for per-player values).
- A mod registers its own the same way ([section 2.1.3](#213-kinds-and-properties-of-your-own)).

Tables:

- Each game has a `TypeTable` and a `PlayerTable` per kind (`game.getContent().getTable(UnitType.KIND)`, `getPlayerTable(UnitType.KIND)`).
- Code that reads a few values names the property and the type (`units.get(UnitProperties.HIT_POINTS, type)`, `players.get(PlayerProperties.UNIT_COUNT, player, type)`).
- A system that reads many resolves the column once when attached (`IntColumn hitPoints = units.getColumn(UnitProperties.HIT_POINTS)`) and reads it by index.

#### 3.3.5 Content ids and indices

Content ids:

- Every content element (unit type, weapon, faction, resource kind, order, stat, sound, visual, animation kind, program and set) has a `ContentId`, `namespace:name`, usually `my-mod:name` (lower-case letters, digits, `_`, `-`, `.`, and `/` in the name).
- Data files, maps, saved games and diagnostics name elements by it.
- `pack.json` declares the pack's `namespace`, and the files of the pack write bare names inside it.
- Declare identities with `new UnitType(ContentId.of("my-mod", "worker"))`; the engine's own (the engine stats) use the namespace `sc4j`.

Indices:

- An identity has no index of its own. The registry it is registered in (`ContentRegistry`, frozen into the `ContentDefinition`) gives it the index of its registration position, so the same identity may sit at different indices in two definitions.
- Per-game tables and systems resolve the index once (`TypeTable.indexOf`, `ContentDefinition.getTypes(UnitType.KIND).indexOf`) and then use arrays; commands carry these indices, and state snapshots write them.
- Animation kinds, programs and sets are content of the `AnimationLibrary` of the content (`ContentRegistry.setAnimations`, which `PackContent.register` calls with the library of the content file; the engine animation kinds come first in every library).
- A visual type names its set by content id.

### 3.4 The game model: entities and pools

#### 3.4.1 Entity kinds and pools

- Every game has one pool per registered `EntityKind`, an open key: `Unit.KIND` and `Projectile.KIND` are pre-registered, and a mod adds its own with `addEntityKind`, for example the images of an overlay hierarchy.
- Each kind has:
  - a pool capacity (`setPoolCapacity(kind, n)`): its slot count, not a capacity kind of the content such as supply; a setup may replace it with `GameSetup.Builder.setPoolCapacities`;
  - a slot policy (`setSlotPolicy`);
  - a factory: a mod whose units need fields of their own sets `setEntityFactory(Unit.KIND, MyUnit::new)`, and the engine systems see its units as units.
- Every system reads a pool (`game.getPool(kind)`); only the owner of a kind allocates and frees, through the allocator it claims once (`game.claimAllocator(kind)`; the unit lifecycle owns the units, the projectile system the projectiles).
- A unit in the game is put elsewhere with `MovementSystem.place(unit, x, y)`, which moves its spatial index entry and exact position with it.
- A `Unit` holds its identity (slot and generation), owner, type (with its index in the content, `getTypeIndex()`), position and lifecycle state (`getLifecycleState()`: `SPAWNED`, `UNDER_CONSTRUCTION`, `COMPLETE`, `DYING`, `REMOVED`); they change only through the unit lifecycle ([section 2.2.6](#226-unit-lifecycle)).
- The scopes of pools and columns are in [section 3.1.2](#312-state-scopes).

#### 3.4.2 Columns and references

- Everything a system keeps per entity is a column the system declares (`GameSystem.declareColumns(ColumnRegistrar)`): the motion state of the movement system (speeds, headings as `Direction`s, `MovementFlags`, destination; internal to the engine), the orders of the order system (`OrderSystem.findOrderType(unit)`, `findOrderTargetUnit(unit)`), the hit points of the combat system (`CombatSystem.getHitPoints(unit)`), the paths, the spatial index nodes, production and harvest.
- A reference to another entity is an `EntityRefColumn` (`EntityRefColumn.key(name, Unit.KIND, reset)`): stored as one 64-bit value (slot index and generation, 32 bits each, `EntityRef.encode`), hashed and snapshotted with the pool, read as `null` once the entity is freed.
- A mod's own per-entity state is a column it declares the same way in its own system, or one it adds with `GameDefinition.Builder.addColumn(kind, key)`.

#### 3.4.3 Pool layouts and growth

Pool layouts:

- A game whose memory rules fix the slot order of a kind sets a pool layout (`setPoolLayout(kind, PoolLayout)`).
- The layout creates the factory and the slot policy of each game (`createFactory`, `createPolicy`, given the game's `SystemContext`), so its entities may point to a system of their game and its policy may keep the free list it is given and write its raw links; `onPoolCreated` receives the allocator.
- The entities of the kind stay its entities for the lifecycle, the player actions and the visual state.
- The three calls of one game receive the same `SystemContext`, so the layout passes the per-game pool state (policy, allocator, lists) to a system of its game that it takes from the context.

Growth:

- A layout may also make the pool zero-based (`getIndexBase()`: entity indices `0` up to the capacity minus one) and growable (`createGrowth(context)`, per game, for example `PoolGrowth.ofStep(step, maximum)`, `PoolGrowth.ON_REQUEST` or a growth that reads a system of its game).
- The pool grows when an allocation finds no free slot, by one growth with `EntityAllocator.grow()` for an allocation in two steps, or at once to a capacity the game computes with `grow(capacity)`.
- The slot policy links the added slots (`SlotPolicy.append`, which may make them the head of the free list).
- The capacity is hashed and snapshotted, and a restore takes the capacity of the snapshot.
- A part of the game that sizes arrays of its own by the capacity adds a listener (`EntityPool.addCapacityListener`), which is called for each growth and each restore that changed the capacity.
- The state of a growable kind lives in its columns and entity fields.

Links and free lists:

- Link fields that the game's own memory writes reach (the next and previous entity of an intrusive list the game's memory keeps) live in columns its systems declare.
  - The per-game policy keeps them from `SlotPolicy.onColumnsCreated(columns)` and reads and writes them in its calls, and the pool hashes, snapshots and grows them.
  - A pool outside a game (a system's private pool, a test) declares such columns with the column keys of its `EntityAllocator`.
- The free list and its links belong to the policy (link contract on `SlotPolicy`).
  - Of the free list the pool reads only the first index and the next index of a free slot a caller names (`findFirstFree`, `findNextFree`), and writes it only through the policy's calls, `EntityAllocator.clear()` and `restoreFree`.
  - Commit, free, retire and release leave the free-list links of their slot to the policy, so a policy may keep another list of its own (an active list) in the links of the allocated slots, and the hash and snapshot take every link as it is.
- An allocated slot that the game's memory writes link into the free list is refused when it becomes the first free slot (`AllocatedSlotRule.REFUSE`, the default).
- A policy that returns `REUSE` from `SlotPolicy.getAllocatedSlotRule()` lets the allocation hand it out again in its place among the used slots, with an advanced generation and reset `ON_ALLOCATE` columns.
- A retired slot at the head of the free list is refused under either rule.

#### 3.4.4 Stand-in entities

- A temporary stand-in entity (a unit to ask a type question or to preview a placement) is no game state.
- A kind whose entities keep their state in columns asks for a scratch slot (`setScratchSlot(kind, true)`, `GameDefinition.hasScratchSlot`, `EntityPool.hasScratchSlot`; a pool outside a game passes `scratchSlot` to its `EntityAllocator`): a stand-in under index `0` of the one-based pool. `Game.create` rejects a pool layout that makes such a pool zero-based.
- The game takes it with `EntityPool.acquireScratch()`, fills its columns and fields, asks its question and gives it back with `releaseScratch(entity)`, usually in a `finally`; a second acquire before the release fails with an `IllegalStateException`.
- The pool never allocates, lists, references or counts it, the state hash leaves it out and the snapshot holds nothing of it. Its column entries are reset to their defaults when it is released, when the pool is cleared and after a restore; a capture while it is held fails with an `IllegalStateException`.
- Its entity fields keep what an earlier use wrote, also across a restore; write every entity field that a question reads after `acquireScratch()`.
- A kind without a scratch slot keeps its stand-in outside the pool: the game creates it with the kind's factory under an index that no slot has or gets and keeps it. It uses no column.

### 3.5 One application model

The engine owns the process: a mod registers parts, never a loop or a `main`. It reaches files, the network and other programs only through the engine ([section 2.17](#217-files-network-and-permissions)).

| Run | What runs |
|---|---|
| window (no `--task`) | `ClientShell` on the client platform: window and devices from the engine settings, the mod's `ClientFactory` scene on a `SceneClient`, frames on `ClientHost.run` under the settings' vertical sync and frame limit |
| `--task <name>` | the mod's `ModTask` of that name, else the engine's default task of a mod with games |
| `--tool <id>` | the `ModTool` the manifest names under that id, without loading the mod |

- A mod without a client runs only tasks and tools.
- A mod without games has only its own tasks.

## 4. Reference

### 4.1 Manifest fields

`sc4j-mod.json` sits at the jar root ([example](../mods/example/src/main/resources/sc4j-mod.json)) and is read without loading a class (`ModManifestReader`). A problem makes the mod `ERROR` in the launcher ([section 4.5](#45-launcher-status)).

| Field | Required | Value |
|---|---|---|
| `format` | yes | `1` |
| `id` | yes | mod id |
| `name` | yes | per language: `{"en": "My Mod", "ko": "...", "zh": "..."}`; the launcher shows `en`, `ko` or `zh` (Simplified Chinese), English when the display language is missing |
| `version` | written by the mod plugin | mod version: the Gradle project's `version`; part of the identity |
| `engine` | written by the mod plugin | engine API version `MAJOR.MINOR` of the plugin's SC4J version; runs when the majors are equal and, at major 0, the minors are equal, or from 1.0 on the mod's minor is not higher ([API policy 3.1](api-policy.md#31-the-sc4j-version-and-the-engine-api-version)) |
| `entry` | yes | fully qualified entry class |
| `requires` | no | mods this mod builds on: `[{"id": "base-game", "version": "0.3.0"}]`; each must be installed once in a version with the same major, at major 0 also the same minor, and not lower; the runtime loads each required jar in its own class loader below the mod's, so the mod uses its classes without bundling them (the required mod's entry is not created), and the required jars are part of the run's identity |
| `description`, `authors`, `website`, `license` | no | launcher mod details; `website` is an `http` or `https` address; `license` holds the notation your asset licences ask for |
| `notices` | no | short legal notices per language like `name`: `[{"en": "Example Game is a trademark of Example Company.", "ko": "..."}]`; the About box lists them under the mod name, in the display language or English |
| `images` | no | `icon`, `banner`, `screenshots`: PNG paths in the jar; the icon square (512 x 512), the banner about 7:1 (1740 x 256: the launcher shows it 128 high, scaled to cover the card and cropped), the screenshots 16:9 ([branding](branding/README.md#mod-art)) |
| `settings` | no | pre-run settings ([section 2.11.1](#2111-pre-run-settings)) |
| `engineDefaults` | no | the mod's defaults of engine settings: `{"gameFrameLimit": 300, "menuFrameLimit": 100, "musicVolume": 70}`; each key an engine setting, each value one that passes the setting's checks; the launcher's form and the run use them while the player saved no value (`ModManifest.getEngineSettings()`) |
| `engineSettings` | no | the engine settings the launcher's form shows after the mod's settings and the engine default options popup after the mod's in-game options, in listed order: `["musicVolume", "uiScale"]`; each key an engine setting, listed once; none by default; the run keeps every engine setting (`ModManifest.getLauncherSettings()`, `getShownEngineSettings()`) |
| `tools` | no | command line tools: `[{"id": "check", "entry": "com.example.mymod.CheckTool", "description": {"en": "Checks the data."}}]`; `id` (required) like the mod id and unique in the mod; `entry` (required) the fully qualified class of the tool, a concrete `ModTool` in the mod jar with a public constructor without arguments; `description` per language like `name` ([section 2.14.2](#2142-tools)) |
| `folders` | no | storage folders the mod page offers to open, in listed order: `[{"id": "maps", "path": "maps", "label": {"en": "Open maps folder", "ko": "..."}}]`; `id` like a setting key and unique in the mod, `path` relative to `userdata/mods/<id>/` with `/` (no absolute path, drive, `..` or empty path), `label` per language like `name`; a missing folder is created when it is opened |

### 4.2 Mod plugin tasks and settings

- The mod plugin `org.fogofwarlabs.sc4j.mod` is on Maven Central with the engine, in the same version ([section 1.3](#13-the-mods-files) shows `settings.gradle`).
- The mod id is the `id` of `src/main/resources/sc4j-mod.json`; the mod version is the project version (`version` in `gradle.properties` or `build.gradle`).
- A missing manifest, `id` or project version fails the build.
- The plugin writes `version` and `engine` into the manifest of the jar. A source manifest with either field, or without a `format` that the plugin's engine reads, fails the build.

| Task or setting | Effect |
|---|---|
| compile | every source set of the mod, in whichever project of the build owns it, against the SC4J mod API of the plugin's version: the engine modules the runtime provides; not packed |
| `processResources` | writes `version` and `engine` into `sc4j-mod.json` |
| `jar` | `build/libs/<id>.jar`, reproducible (no timestamps, fixed order, duplicates fail), `LICENSE` and `NOTICE` in `META-INF/`; fails when `sc4j-mod.json` names another id, other versions, a missing entry class or a missing class of a tool, or a licence file is missing |
| `checkMod` | checks that the jar and the mods it requires use only what is open to mods, with the report `build/reports/sc4j/mod-check.txt` ([section 2.17.1](#2171-what-a-mod-may-use)); `check`, `run` and `installMod` depend on it |
| `run` | runs the jar in the plugin's engine runtime with the install's user data (or `build/sc4j-run`) and `--allow all`, unless `sc4jMod.allowAll` is `false` or `--args` holds an `--allow` ([section 2.17.7](#2177-run-without-the-launcher)); `--args='--task simulate'` passes runtime options, `--debug-jvm` waits for a debugger |
| `installMod` | copies the jar into `<install>/mods/` (Gradle property `sc4j.install`, or `sc4jMod.install`) |
| `prepareRun` | stages the native libraries of the engine runtime for `run` in `build/sc4j-run/natives` |
| `prepareScriptNatives` | stages the script host natives for `run` and the mod's tests in `build/sc4j-run/script-natives` |
| `runBeaconLinkNode` | runs a Beacon.Link node of the plugin's engine on `127.0.0.1:7455` with its state in `build/sc4j-run/beaconlink-node`, for tests of Beacon.Link rooms ([section 2.9.11](#2911-testing-network-code)); `--args` passes node options, a `--state` or `--bind` there replaces the default |
| `<source set>Javadoc` | the Javadoc of each source set of `sc4jMod.sourceSets` other than `main` (`modJavadoc` for `mod`), unless its project has that task; `check` runs it |
| `sc4jMod` | `id` (optional, must equal the manifest `id`; needed when a build task writes the manifest), `sourceSets` (more source sets in the jar), `install`, `allowAll` (`run` with `--allow all`, `true` by default; Gradle property `sc4j.allowAll`), `licenses` (files of `META-INF/`, by default `LICENSE` and `NOTICE` of the root project) |

- `jar`, `run`, `runBeaconLinkNode` and `installMod` form the group `sc4j`.
- The JVM of `run` and of the runtime prints warnings that LWJGL calls `sun.misc.Unsafe`; they do not stop the run.
- `tasks.named('jar') { from(...) }` adds files.
- A run-time library goes into the jar, and `checkMod` checks its classes too. The libraries of the runtime (LWJGL, FFmpeg, ...) are closed to mods. Check the licence of a library ([section 4.8](#48-asset-licences)).

### 4.3 Default tasks

A mod that registers its games has these tasks; a mod that registers only its playback games has `play-replay` alone ([section 2.14.1](#2141-tasks)).

| Task | Arguments | Does |
|---|---|---|
| `simulate` | `--map`, `--seed`, `--ticks`, `--tick-hashes <file>`, `--outcome <file>`, `--record <file>` | a game of computer players until it ends or reaches the ticks |
| `play-replay` | runtime `--replay`; `--tick-hashes`, `--outcome` | plays a replay back through its format (`readPlayback`) with the forward-only player the replay creates (`createPlayer(games, ReplayPlayer.FORWARD_ONLY)`); fails on a differing checkpoint |
| `network-test` | `--map`, `--seed`, `--ticks`, `--rollback`, `--tick-hashes` | host (`LobbyHost`) and guest (`LobbyGuest`) as two `NetworkGame`s in one process over two loopback local networks (`NetworkTestTask.play` on any `GameNetwork`); fails when their hashes differ |
| `network-game` | `--map`, `--seed`, `--ticks`, `--host <file>` or the runtime's `--join`, `--beaconlink-host`, `--beaconlink-join`, `--rollback`, `--jitter <ms>`, `--tick-hashes`, `--outcome` | one machine of a network game of two runtimes (`NetworkGameTask`): the computer players of the mod's room rules (`ModGames.createRoomRules`) play until the game is decided or reaches the ticks; both machines write the same replay |

### 4.4 Runtime command line

`sc4j-runtime --mod <jar> [options] [-- <mod arguments>]` (`--help` prints the usage).

| Option | Value |
|---|---|
| `--mod <jar>` | the mod jar to run (required) |
| `--install <dir>` | the SC4J install folder (default: found from the runtime location) |
| `--settings <json>` | the settings value file (default: `<install>/userdata/mods/<id>/settings.json`) |
| `--setting <key>=<value>` | a value of one of the mod's settings for this run (repeatable). It overrides the settings value file and is not saved; a relative path starts at the working folder, and the mod may read a folder or file named here without a permission request |
| `--storage <dir>` | the mod's storage folder (default: `<install>/userdata/mods/<id>`) |
| `--log <dir>` | the log folder (default: `<install>/userdata/logs/<id>`) |
| `--account <dir>` | the Beacon.Link account folder (default: a guest account for this run only) |
| `--seeds <file>` | a Beacon.Link node list to contact first |
| `--seed <host:port>` | a Beacon.Link node to contact first (repeatable) |
| `--peers <file>` | the Beacon.Link peers file shared with the computer's other programs (default: none kept) |
| `--no-port-mapping` | do not ask the router to open the Beacon.Link port |
| `--launcher-link <file>` | the socket of the launcher that started the run |
| `--translation-preset <id>` | the installed translation preset used without the launcher |
| `--translation-device automatic\|cpu` | the device of that preset's model (default: `automatic`) |
| `--language <tag>` | the user's language, such as `en` or `ko` (default: the system's) |
| `--allow <permission>` | allow the mod for this run (repeatable): `network`, `read-file=<file>`, `write-file=<file>`, `read-folder=<dir>`, `write-folder=<dir>` or `all` ([section 2.17.7](#2177-run-without-the-launcher)) |
| `--started-by-mod` | a mod started the run (set by `RuntimeStarter`): the paths after `--` are no permissions |
| `--task <name>` | run a task of the mod ([section 2.14.1](#2141-tasks)) or a default task ([section 4.3](#43-default-tasks)) |
| `--replay <file>` | play a replay (passed to the client or the task) |
| `--join <host:port>\|beaconlink:<room id>` | join a game (passed to the client or the task) |
| `--input-script <file>` | feed the client's input from an input script ([section 2.13](#213-write-tests)). Not with `--control`, `--task` or `--tool` |
| `--control <port>` | open a port on `127.0.0.1` through which an external program controls the client; `0` uses a free port. Not with `--input-script`, `--task` or `--tool` ([client control](client-control.md)) |
| `--hidden` | run the client without showing its window and without sound. Not with `--task` or `--tool` |
| `--tool <id>` | run a tool of the mod with the arguments after `--`, without loading the mod ([section 2.14.2](#2142-tools)). Not with `--replay` or `--join` either |
| `-- <arguments>` | mod arguments (`ModContext.getArguments()`), or the tool's arguments; a path in them is a permission |

- Beacon.Link is offered only with `--seeds`, `--seed` or `--peers`.
- The launcher starts the runtime with the mod's settings, storage and log folders and its own display language (`--language`), and shows the run's permission, file and website windows over the launcher link.
- The command line and the exit codes are one contract of the module `sc4j-runtime-link` (`RuntimeArguments`, `RuntimeExitCode`), which the launcher writes and the runtime reads.
- On Windows the runtime receives every character of its arguments, also outside the ANSI code page of the system. If an argument has such a character, `*` and `?` in the arguments are not expanded to file names. Exceptions with a JDK whose code page is not UTF-8: arguments in a Java argument file (`java @file`), and the text of `--args` on a Gradle command line. Set those arguments of the task `run` in `build.gradle`: `tasks.named('run') { args '--setting', 'title=지도' }`.

| Exit code | Meaning |
|---|---|
| 0 | normal end |
| 1 | run failure |
| 2 | command line or settings error |
| 3 | mod load or validation failure |

A tool that runs to its end sets its own exit code.

### 4.5 Launcher status

The launcher shows a status per installed mod (`--list` prints it on the command line, [section 1.6](#16-run-from-the-launcher)).

| Status | Reasons |
|---|---|
| `READY` | none: the mod can be started |
| `WARNING` | the saved pre-run settings need a fix: a required value is missing, a value fails its checks, or the settings file cannot be read |
| `ERROR` | a broken jar or manifest, code that is not open to mods ([section 2.17.1](#2171-what-a-mod-may-use)), an unsupported engine version, a missing image, an id that another installed mod has, or a `requires` mod that is missing, installed more than once or in a version that does not satisfy the requirement |

### 4.6 Mod storage folders

An install holds `launcher/`, `runtime/`, `mods/` and, once used, `userdata/`.

| Path | Content |
|---|---|
| `mods/<mod>.jar` | the installed mod jars |
| `userdata/mods/<id>/` | the mod's storage (`ModFiles`, `--storage`) |
| `userdata/mods/<id>/settings.json` | pre-run settings |
| `userdata/mods/<id>/options.json` | in-game options |
| `userdata/mods/<id>/maps/` | maps; received maps in `maps/downloads/` |
| `userdata/mods/<id>/replays/` | replays |
| `userdata/mods/<id>/saves/` | saved games |
| `userdata/mods/<id>/cache/` | the mod's cache |
| `userdata/logs/<id>/` | the log folder, with `sc4j.log` |
| `userdata/shared-settings.json` | values of `shared` settings |
| `userdata/permissions.json` | the permissions the user allowed the mods for always |

### 4.7 API and versions

- The API is the public and protected classes and members of the engine modules listed in the [API policy](api-policy.md#1-what-the-api-is), recorded in `api/*.api`. The Javadoc of each class is its contract.
- A mod may use the part of it that is open to mods; the mod check refuses the rest ([section 2.17.1](#2171-what-a-mod-may-use), [API policy 2.2](api-policy.md#22-elements-closed-to-mods)).
- Elements marked `@ApiStatus.Internal`, such as the packages under `engine.client.lwjgl`, are not API ([API policy 2.1](api-policy.md#21-internal-elements)); [section 2.5.12](#2512-platform-and-drawing) names the platform packages to use instead.
- The SC4J version is a semantic version; its `MAJOR.MINOR` is the engine API version (`EngineVersion.CURRENT`), which the mod plugin writes into the manifest's `engine` field.
- A major may break mods, a minor only adds; at 0.x anything may change, visible as `.api` diffs.
- Changed simulation results raise at least the minor version; replays and saved games do not cross engine versions ([API policy 4](api-policy.md#4-determinism-replays-and-saved-games)).

### 4.8 Asset licences

- Use your own work or material licensed for redistribution in a mod (CC0, or a licence whose terms you meet).
- Put the licence files and a notice into the jar, and the required notation into the manifest's `license` and `description`.
- Example: the example mods hold no third-party files; their icons and banners are drawn from [`docs/branding/example-mod/`](branding/example-mod/) and [`docs/branding/example-client-mod/`](branding/example-client-mod/).
- Never put files of another game's installation into a jar or repository; read them at run time through a directory setting ([section 2.11.2](#2112-directory-settings)).

### 4.9 Moving from 0.4.0 to 0.5.0

A mod built for 0.4.0 is built again for 0.5.0: set `sc4jVersion`, fix what the compiler and `checkMod` report, and rebuild the mods it requires first.

A method that may return `null` is named `find…`, and one that never does `get…`: where the compiler misses a `get…` that is not in the tables, the same method is there as `find…`. This also holds for the methods that a mod implements, for example `TriggerContext.findCurrentPlayer()`.

Files, network and the run:

| 0.4.0 | 0.5.0 |
|---|---|
| `java.nio.file.Path`, `Files` in the mod's code and in engine calls | `LocalFile`, `LocalFolder` (`base.file`) |
| `install.ModFiles` with `Path` | `engine.mod.ModFiles` with `LocalFile` and `LocalFolder` |
| `ModFiles.getStorageDirectory()`, `getMapsDirectory()`, `getReplaysDirectory()`, `getSavesDirectory()`, `getCacheDirectory()` | `getStorageFolder()`, `getMapsFolder()`, `getReplaysFolder()`, `getSavesFolder()`, `getCacheFolder()` |
| `ModFiles.resolve(path)`, `resolveFolder(path)` | `getFile(path)`, `getFolder(path)` |
| `ModFiles.getSettingsFile()`, `getOptionsFile()`, `getLogDirectory()` | no access to these files; `ModContext.getSettings()` and `getLogger()` |
| `Files.createTempDirectory(prefix)` in the mod's code | a folder in `ModFiles.getCacheFolder()` |
| `AtomicFileUtils.write(path, bytes)`, `TaskOutputUtils.writeFile(path, bytes)` | `LocalFile.write(bytes)` |
| `SettingKey.of(key, Path.class)` for a `directory` or `file` setting | `SettingKey.of(key, String.class)`, then `ModFiles.getFolder(path)` or `getFile(path)` |
| `ModContext.getArguments()` as `List<String>` | `ProgramArguments` (`getTexts()`) |
| `HeadlessTask`, `ModRegistration.registerHeadlessTask(task)` | `ModTask`, `registerTask(task)` |
| `ModRegistration.registerTool(id, tool)` | the class of the tool as `entry` in the manifest's `tools` ([section 4.1](#41-manifest-fields)) |
| `ModTool.run(ModRun, List<String>)` | `ModTool.run(ModContext)`, with the arguments in `ModContext.getArguments()` |
| a tool that uses `ModRun` or what `load` opened | the tool opens and closes what it needs itself; work on the loaded game is a `ModTask` ([section 2.14](#214-tasks-and-tools)) |
| a tool's run refused without a required setting | the tool runs and checks `SettingValues.hasValue(key)` |
| settings changed by a tool saved | not saved |
| `TaskArguments` | `ProgramArguments.parseOptions`, `ProgramOptions` |
| `TaskArguments.findPath(option)` | `ProgramOptions.findFile(option)` for a file to read, `findSaveFile(option)` for a file to write |
| `RuntimeStarter.createCommand(arguments)` | `RuntimeStarter.start(arguments)`, `StartedRuntime` |
| `InputEvent.getFiles()` with `Path`, `Widget.handleFilesDropped(files)` | `getFiles()` and `getFolders()`, `handleFilesDropped(files, folders)` |
| `InetSocketAddress` | `NetworkAddress` (`net`) |
| `UdpDatagramEndpoint.open(address)` | `ModContext.getNetwork().openEndpoint(settings)` |
| `SocketAddressCodec` | `NetworkAddressCodec` |
| `LanNetwork` and `LanRoomDirectory` opened by the mod for its rooms | `ModRun.createLanRooms()` (`LanRoomNetwork`) |
| `LanRoomDirectory.findBroadcastTargets(port)`, `getQueryTargets()` | `NetworkAccess.getInterfaces()`, `LocalInterface.getBroadcastAddresses()` |
| `catalog.ReleaseStatus`, `ReleaseState` | `manifest.version.ReleaseStatus`, `ReleaseState` |
| `PlatformFonts.findFont(names)` as `Path`, `getFolders()` | `findFont(names)` as the bytes of the font, `hasFont(names)` |
| `engine.map.storage.RecentMaps` | `base.file.RecentItems` |
| a `directory` or `file` setting checked on disk before `load` | the mod handles a missing place itself |
| `ModHost.runTool(id, arguments)` in tests | `TestModHost.runTool(manifest, mod, folder, id, arguments...)` |
| `ModHost.readLaunchOptions(arguments)` in tests | `readLaunchOptions()`, with the arguments given to `TestModHost.open` |
| `ModHostOptions.Builder.setFiles(files)` | `setModLayout(layout)` |

Games, replays and saved games:

| 0.4.0 | 0.5.0 |
|---|---|
| `RecordingStart` | `GameFileStart` |
| `NetworkGameStart.createRecordingStart(game)` | `createFileStart(game)` |
| `GameFileFormat.writeSave(game)`, `EngineSaveFormat.createSave(game)` | the same with a `GameFileStart` |
| `ModRun.getReplayFormats()`, `writeReplay(...)`, `findRecordingFormat()` | `ModRun.getReplays()` (`GameFileLibrary`): `getFormats()`, `store(contents, name)`, `findWritingFormat()` |
| `ModRun.getSaveFormats()`, `writeSave(...)`, `readSave(file)` | `ModRun.getSaves()` (`GameFileLibrary`) |
| `engine.app.ReplayLibrary`, `GameFileListUtils` | `engine.file.GameFileLibrary`, `AutomaticReplay` |
| `StandardClient.getReplays()`, `storeReplay(recording)` | `ModRun.getReplays()`, `AutomaticReplay` |
| `engine.app.GameFileEntry`, `getPath()` | `engine.file.GameFileEntry`, `getFile()` |
| `StartDataKey`, `MapDataKey` | `engine.content.type.DataKey` |
| a game the mod created and forgot | `Game.close()` once it is no longer used |
| `SystemRegistry.useDefault(key, factory)` | `SystemKey.of(name, type, factory)` |
| `StandardOrders.getMove()` and the other getters | `getType(StandardOrder.MOVE)`, `findType(order)` |
| `StandardCommands.FIRST_MOD_ID` 9 | 32; command ids of the mod start there |
| `DeclarativeRequirementSystem` | `StandardRequirementSystem` |
| a `VisibilitySystem` of the mod's own | also implements `isCloaked(unit)` |
| a `ColumnRegistrar` of the mod's own | also implements `getPlayerCount()` |
| `JsonTriggerFields` | `JsonTriggerFieldReader` |
| `ScriptErrorType.findType(name)` | `find(name)` |

Network games and the client:

| 0.4.0 | 0.5.0 |
|---|---|
| `LobbyChatLine` | `RoomChatLine` |
| `BeaconLinkSession.getObservedAddress()` to check the registration | `isRegistered()` |
| `GameChat.createLocalLine(text)`, `receive()` as `String`, `sendTo` as `boolean` | the `RoomChatLine` that `send`, `sendTo` and `receive` return |
| `getRoundTripMillis(peer)`, `UNKNOWN_ROUND_TRIP`, `ParticipantChannel.getDelayMillis()`, `UNKNOWN_DELAY` | `getLatencyEstimate(peer)`, `getLatencyEstimate()` |
| a video clip in another format, such as MP4 | a WebM or Matroska clip |
| a `HostWindow` of the mod's own | also implements `cancelCloseRequest()` and `setYielding(yielding)` |
| `StandardCommandCardSource.Builder` with a cancel command | `setCancellation(command)` |
| `LinkScene.getNetwork()` | `findRoomNetwork()` |
| `SessionKind`, `SessionRules.getKind()` | `InputExchange`, `getInputExchange()` |
| `DesyncListener.onDesync`, `PeerDepartureListener.onDeparture` | `onDesynced`, `onDeparted` |
| `NetworkGame.addDesyncListener`, `addDepartureListener` and their `remove…` | the same methods of `NetworkGame.getEvents()` (`NetworkEvents`) |
| a `DesyncListener` and a `PeerDepartureListener` in `LockstepSession`, `RollbackSession`, `NetworkGameStart` and `NetworkGameFactory.createSession` | one `NetworkEvents` |
| `SessionFactory.createNetwork` with the game's own driver | also receives the `NetworkEvents` |
| a `NetworkSession` of the mod's own | also implements `getEvents()`, which returns the received `NetworkEvents` |
| `RoomRules` of the mod's own | also decide the join of the host when the room opens |
| `TransferService.update()` | `poll()` |
| a `WaitingState` of the mod's own | also implements `clear()` |
| `SceneSession`, `SceneSession.getSession()`, `endProfile()` | `ShownSession`, `findSession()`, `leave()` |
| `SimulationWatchdog`, `setStallListener(listener)` | `SceneClient.getTickWatch()`, `addListener(listener)` (`TickWatch.Listener`) |
| `engine.client.world.layer.TerrainLayer` | `GroundLayer` |
| `new CameraCommands(camera, scroll)` | also receives the `CameraControl` that the camera commands move |
| `AudioMixer.createMusicChannel(bus)` | `createMusicChannel(bus, decoder)`; the `decoder` is the `Executor` that decodes streamed tracks, for example `client.getWork().getBackground()` |
| `VideoStream.readAudio(time)` as `byte[]` | the `SoundClip` that `readAudio` returns |
| `Console.getLines()`, `MessageLog.getLines()`, `getLine(index)` as `String` | the `StyledText` that they return; `MessageLog.getTexts()` for the plain texts |
| a `MessageDisplay` of the mod's own | implements `addMessage(StyledText)` |
| `new Console(registry, chat, …)`, `new CommandLine(receiver)` | also receive a `TextClipboard`; `CommandLine` and a `Console` with a `MessageLog` also the maximum length of the line |
| `CommandLine.getText()`, `getComposition()`, `Console.getComposition()` | `CommandLine.getEditor()` (`TextEditModel`) |

Names:

| 0.4.0 | 0.5.0 |
|---|---|
| the static `builder(…)` of `CommandButton`, `ControlDefinition`, `ModHostOptions`, `SpriteLayout`, `StyledText`, `TextColorTable`, `TextStyle`, `Theme`, `UploadSettings`, `WindowSettings` and `WorkSettings` | the constructor of the `Builder` with the same arguments, for example `new TextStyle.Builder(style)` |
| names with `Milliseconds` or `MILLISECONDS`, for example `TickRate.ofMilliseconds(…)`, `FrameTime.getMilliseconds()` | the same with `Millis` or `MILLIS`: `ofMillis(…)`, `getMillis()` |
| names with `Nanoseconds` or `NANOSECONDS`, for example `Profile.getBudgetNanoseconds()` | the same with `Nanos` or `NANOS`: `getBudgetNanos()` |
| `Widget.onPressCanceled()`, `HudArea.onPressCanceled()`, `HudPressHandler.onPressCanceled(area)` | `onPressCancelled` |
| `Widget.handleCompositionCanceled()`, `TextCompositionListener.onCompositionCanceled()` | `handleCompositionCancelled()`, `onCompositionCancelled()` |
| `InputEvent.Type.COMPOSITION_CANCELED`, `InputEvent.createCompositionCanceled()` | `COMPOSITION_CANCELLED`, `createCompositionCancelled()` |
| `TransferState.CANCELED`, `TransferFailure.CANCELED_BY_PEER` | `CANCELLED`, `CANCELLED_BY_PEER` |
| `DesyncMonitor.getMismatchCount()` | `getDesyncCount()` |
