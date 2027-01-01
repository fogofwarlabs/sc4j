# SC4J 모드 제작 가이드

[English](mod-guide.md) | **한국어**

모드는 SC4J 엔진용 게임으로, 매니페스트 `sc4j-mod.json`을 가진 jar 하나입니다. 1장은 첫 모드를 만들고, 2장은 사례별 방법을, 3장은 개념을, 4장은 참조 표를 담습니다. 사례마다 그것을 구현한 예제([`mods/example/`](../mods/example/)) 클래스를 알려 줍니다. [`mods/example-client/`](../mods/example-client/)는 자체 클라이언트를 가진 모드입니다.

## 1. 시작하기

### 1.1 준비물과 SC4J 설치본

- JDK 25.
- SC4J 설치본: 사용자 패키지나 이 저장소의 개발용 설치본.
- 모드는 설치본의 `mods/`에 둡니다.
- 이 저장소에서 `.\gradlew.bat devInstall`을 실행하면 개발용 설치본 `build/dev-install/`이 만들어집니다.

설치본의 폴더는 [4.6절](#46-모드-저장-폴더)에 있습니다.

### 1.2 템플릿으로 모드 만들기

1. GitHub에서 [모드 템플릿](https://github.com/fogofwarlabs/sc4j-mod-template)을 열고 "Use this template"을 고르거나 저장소를 복제합니다.
2. `gradle.properties`에서 `sc4jVersion`을 빌드에 쓸 SC4J 버전으로, `sc4j.install`을 설치본 폴더로 정합니다.

결과: [1.3절](#13-모드의-파일)의 파일을 가진, 바로 빌드할 수 있는 Gradle 프로젝트가 생깁니다. 모드 프로젝트는 어느 폴더에 있어도 됩니다.

템플릿의 `MyMod`와 `FirstScene`은 템플릿의 `sc4jVersion`의 API를 따릅니다. 1.3절은 이 가이드가 설명하는 API로 보여 줍니다.

### 1.3 모드의 파일

| 파일 | 내용 |
|---|---|
| `settings.gradle` | 플러그인 저장소와 버전, 프로젝트 이름 |
| `build.gradle` | 모드 플러그인 |
| `gradle.properties` | `version=0.1.0`(모드 버전), `sc4jVersion`(플러그인과 엔진의 SC4J 버전), `sc4j.install=<install>`(설치본 폴더, Windows 경로는 슬래시로) |
| `src/main/resources/sc4j-mod.json` | 매니페스트([4.1절](#41-매니페스트-필드)) |
| `src/main/java/com/example/mymod/` | `MyMod`(진입 클래스)와 `FirstScene`(첫 화면) |

모드 플러그인 `org.fogofwarlabs.sc4j.mod`는 엔진과 같은 버전으로 Maven Central에 있습니다. `settings.gradle`:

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

`settings.gradle`이 버전을 정하지 않으면 `build.gradle`이 직접 버전을 적어도 됩니다(`id 'org.fogofwarlabs.sc4j.mod' version '<sc4j version>'`).

모드 id는 소문자와 숫자로 된 묶음을 하이픈 하나로 이은 것이며(`my-mod`), 모드 사이에서 유일합니다. 매니페스트:

```json
{
  "format": 1,
  "id": "my-mod",
  "name": {"en": "My Mod"},
  "entry": "com.example.mymod.MyMod"
}
```

모드 플러그인이 `version`과 `engine`을 더합니다([4.1절](#41-매니페스트-필드)).

진입 클래스는 한 줄을 로그에 남기는 태스크와, 창 실행이 여는 첫 화면의 클라이언트를 등록합니다.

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

화면은 창을 한 색(`0xAARRGGBB`)으로 채우고 Escape에서 실행을 끝냅니다.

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

### 1.4 빌드와 설치

모드 폴더에서:

```powershell
.\gradlew.bat installMod
```

결과: `build\libs\my-mod.jar`가 빌드되어 `<install>\mods\`(Gradle 속성 `sc4j.install`의 설치본)에 복사됩니다. `.\gradlew.bat jar`는 jar만 빌드합니다.

jar를 손으로 설치하려면 `<install>/mods/`에 넣습니다.

### 1.5 헤드리스로 실행

```text
<install>\runtime\bin\sc4j-runtime.bat --mod <install>\mods\my-mod.jar --task hello
```

결과: 실행이 종료 코드 0으로 끝나고, 마지막 로그 줄은 다음과 같습니다.

```text
... INFO  [main] ModHost - IDENTITY: my-mod 0.1.0 (engine 0.5, content ..., data ...)
... INFO  [main] MyMod - MOD: headless run of my-mod 0.1.0 (engine 0.5, content ..., data ...)
... INFO  [main] RuntimeSession - RUNTIME END: exit code 0 (SUCCESS)
```

- 시작 스크립트는 설치본의 Java 런타임 `<install>/java`가 있으면 그것을, 없으면 `JAVA_HOME`의 JDK를, 그것도 없으면 `PATH`의 `java`를 씁니다(JDK 25).
- 모드 인자는 `--` 뒤에 씁니다([4.4절](#44-런타임-명령줄)).
- 런처 없이 실행하면 물어볼 곳이 없습니다. 권한이 필요한 일은 `--allow`로 허용하지 않으면 거부됩니다([2.17.7절](#2177-런처-없이-실행)).

### 1.6 런처에서 실행

```text
<install>\launcher\bin\sc4j-launcher.bat --list
```

결과: 모드와 그 상태가 출력됩니다([4.5절](#45-런처-상태)).

```text
Mods in <install>\mods
READY   my-mod               my-mod.jar
```

`<install>\launcher\bin\sc4j-launcher.bat`은 런처를 엽니다. "My Mod"를 시작하면 `FirstScene`이 보입니다.

### 1.7 게임으로 만들기

1. 콘텐츠: 유닛 타입을 가진 데이터 팩([2.1절](#21-유닛과-데이터-추가)).
2. 규칙: 엔진의 표준 규칙 세트([2.2절](#22-규칙과-시스템-추가)).
3. 명령과 커맨드([2.3절](#23-커맨드와-명령-추가)).
4. 첫 실행에 저장 폴더로 복사되는 맵([2.4절](#24-맵과-첫-실행-콘텐츠)).
5. 승리: 승리 규칙과 트리거([2.2.10절](#2210-트리거)).
6. 화면, 태스크, 도구([2.5절](#25-클라이언트-화면), [2.14절](#214-태스크와-도구)).
7. 결정성 검사([3.1절](#31-결정성-공유-상태와-로컬-상태)).

## 2. 사례별 방법

### 2.1 유닛과 데이터 추가

목표: 표준 데이터 팩([3.3절](#33-콘텐츠-팩))에서 읽은 모드의 유닛 타입, 무기, 그 밖의 콘텐츠.

1. 팩을 `src/main/resources/<id>/pack/`에 둡니다: `pack.json`(리소스)과 `content.json`(콘텐츠).
2. `load`에서 팩을 열고, 그 콘텐츠를 모드의 콘텐츠 레지스트리로 읽고, 콘텐츠를 등록하고, 팩을 리소스 제공자로 등록합니다.
3. 유닛 타입을 `content.json`에 선언합니다([2.1.1절](#211-contentjson에-유닛-선언)).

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

결과: 콘텐츠의 타입이 모드의 모든 게임에 등록되고, 클라이언트는 팩의 그림, 소리, 글꼴을 읽습니다. `PackAssets`는 `Closeable`이며 모드가 `close()`에서 닫습니다.

예제: [팩](../mods/example/src/main/resources/example/pack/), [`ExampleContent`](../mods/example/src/main/java/org/fogofwarlabs/sc4j/example/content/ExampleContent.java).

#### 2.1.1 content.json에 유닛 선언

- 건물은 `"tags": ["structure"]`, 셀 단위의 `footprint`(`{"width": 2, "height": 2}`), 월드 단위의 `collision` 상자(`{"left": 31, "up": 31, "right": 31, "down": 31}`)를 가집니다.
- 진영의 `townHall`은 그 진영 플레이어의 시작 위치마다 놓이고, `startUnits`는 그 옆에 놓입니다.
- 전투 유닛은 `weapons`(무기 id, 각각 마운트 하나), `targetAcquisitionRange`, `buildTime`(틱), `"idleOrder": "guard"`를 가집니다.
- 무기의 `targets` 필터는 맞히는 이동 계층을 정합니다(`{"layers": ["ground"]}`).
- `cost`에는 `resourceKinds`와 시작량이 필요합니다(`StandardRulesetSettings.Builder.setStartResources`, 맵의 유닛을 놓기 전에 정해집니다).
- `capacityUsed`(`{"supply": 2}`)에는 `capacityKinds` 절과 `capacityProvided`를 가진 유닛이 필요합니다.
- `"north-soldier": [{"actor": "north-barracks"}]` 같은 `requirements`로 건물이 유닛을 훈련할 수 있고, `{"completed": "north-hall"}`은 그 타입의 완성된 유닛을 요구합니다.
- `sightRange`는 월드 단위입니다.
- `detector`는 `detectionRange`(월드 단위) 안의 은폐 유닛을 탐지하며, 없으면 시야 범위 안을 탐지합니다.
- 적재 시스템이 있는 게임에서 `cargoCapacity`를 가진 유닛은 빈 공간에 `cargoSize`가 들어가는 유닛을 싣습니다. 값이 없으면 둘 다 `0`입니다.
- 유닛 타입의 `transformations`는 그 유닛이 제자리에서 바뀌는 타입 목록입니다(`[{"target": "north-tower", "time": 120, "cost": {"ore": 50}}]`, `time`과 `cost`는 생략 가능). 변형 시스템이 있는 게임이 시작합니다.

예제 `content.json`의 일부:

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

#### 2.1.2 일반 필드

- `unitTags`(`UnitTag`): 유닛 타입마다 태그를 몇 개든 둡니다(`tags`).
  - 엔진은 `worker`, `structure`, `resource-depot`, `resource-container`, `detector`를 등록하고 그 시스템이 이를 읽습니다.
  - 충돌이 있는 계층의 건물은 장애물입니다: 유닛은 그것을 돌아 길을 찾고, 아무도 밀지 않으며, 그 위에는 아무것도 놓이지 않습니다.
- `movementLayers`(`MovementLayer`): 유닛 타입마다 한 계층에서 움직입니다(`movementLayer`, 기본값 `ground`).
  - 계층은 그 유닛이 지형과 건물을 돌아 길을 찾는지(`pathing`)와 충돌하는지(`collision`)를 정합니다.
  - 엔진은 `ground`와 `air`(길 찾기 없음, 충돌 없음)를 등록하고, 모드는 해상 계층 같은 자기 계층을 더합니다.
- 유닛 타입의 `weapons`: 마운트 목록이며, 무기 id나 `{"weapon": "bow", "targets": {...}}`입니다.
  - 마운트마다 재사용 대기시간이 따로 있고, 유닛은 필터가 표적을 고르는 첫 마운트로 공격합니다.
  - 무기의 `targets` 필터(`TargetFilter`)는 `layers`, 필요한 `tags`, `excludedTags`를 정합니다.
  - 필터는 `anyTags`(그중 하나 이상), `relations`(공격자 소유자 기준 `own`, `ally`, `neutral`, `enemy`. 아무것도 없으면 적만), `positions`(무기가 지면 위치를 표적으로 삼을 수 있음)도 정할 수 있습니다.
  - `splash`는 고리 목록입니다(`[{"radius": 6, "percent": 100}, ...]`).
  - `splashTargets`는 스플래시가 닿는 유닛을 정하는 상수입니다: 공격자의 적 `enemies`(기본값) 또는 모든 유닛 `all`.
- 게임별 값: `weapons`, `targets`, `splash`, 업그레이드의 `cost`와 `time`은 값 속성(`ValueCodec`을 가진 `ValueProperty`)입니다.
  - 게임은 자기 테이블에서 이를 바꾸고(`table.set(UnitProperties.WEAPONS, type, mounts)`), 값은 해시와 스냅샷에 들어가며, 시스템은 바뀐 값을 봅니다.
  - 모드는 자기 값 속성을 같은 방법으로 선언합니다.
- `capacityKinds`(`CapacityKind`: 보급, 전력, 인구 ...)는 진영별로 셀 수 있습니다(`perFaction`). 유닛 타입은 그 양을 제공하고 씁니다(`capacityProvided`, `capacityUsed`).
- 채집: 비율은 자원 종류에 둡니다(`gatherAmount`, `gatherTime`). 일꾼 타입은 다른 양을 나를 수 있고(`gatherAmounts`), 자원 반납 건물은 일부 종류만 받을 수 있습니다(`acceptedResources`).
- 업그레이드는 레벨마다 `LevelCurve`만큼 듭니다: `"cost": {"gold": {"first": 100, "increment": 50}}`, `"time": {"first": 1000, "increment": 300}`.
  - 곡선은 수, 선형 `first`/`increment` 객체, 또는 레벨마다 값 하나인 배열입니다.
  - 레벨이 바꾸는 것은 업그레이드의 필드가 아니라 스탯 수정자입니다([2.2.11절](#2211-자기-메커니즘)).
- `idleOrder`: 유닛 타입마다 모든 소유자에게 같은 명령 하나입니다. 유닛을 다르게 쉬게 하는 컨트롤러는 자기 명령을 내립니다.

팩의 네임스페이스에 없는 맨 id는 엔진의 것을 가리킵니다(`"structure"`, `"ground"`).

열이 없는 값 객체(무기 마운트, 필터, 스플래시, 레벨 곡선)는 상수 속성(`ConstantProperty`)입니다. 콘텐츠의 모든 게임이 같은 값을 가집니다.

능력과 에너지([2.2.12절](#2212-능력과-에너지)):

- 유닛 타입은 능력으로 쓰는 명령 타입을 나열하고(`abilities`), `maximumEnergy`와 `startEnergy`(정수 포인트), `energyRegeneration`(틱당, 1/256 포인트 단위)를 가집니다.
- 능력 명령 타입은 `energyCost`(정수 포인트), `cooldown`(틱), `castRange`(월드 단위), `targets` 필터(`TargetFilter`, 관계는 무기와 같으며, 관계가 없는 기본값은 적을 고름)를 가집니다.

#### 2.1.3 자기 종류와 속성

- 모드는 엔진의 API를 씁니다: `registry.addKind(Portrait.KIND)`, `registry.addProperty(UnitType.KIND, PORTRAIT)`, `registry.addPlayerProperty(UnitType.KIND, RANK)`.
- 그러면 그 팩 절과 필드를 엔진의 것처럼 읽습니다.
- 타입의 초깃값은 `TypeDefinition`입니다: `new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.HIT_POINTS, 40).build()`, `registry.register(type, definition)`.

#### 2.1.4 자기 리소스 형식

- 자기 형식을 가진 모드는 타입과 `ResourceLoader`를 선언해 팩에 더하고(`pack.addType(PORTRAIT_ANIMATION, "portraitAnimations", PortraitLoader::read)`), 엔진 타입처럼 읽습니다.
- 자기 저장소를 가진 모드는 자기 파일(`ResourceFiles`) 위에 같은 로더로 `ResourceProvider`를 구현합니다.
- `load`와 `contains`는 여러 스레드에서 동시에 돌므로(예를 들어 업로드 준비에서) 공급자는 스레드 안전해야 합니다.
- 모드는 팩을 연 직후 자기 타입과 역할을 더합니다. 첫 읽기 뒤에는 `addType`과 `addLayerRole`이 실패합니다.
- `ResourceFiles.open(path)`는 파일을 어느 위치에서든, 어느 스레드에서든 읽도록 엽니다(`ResourceInput.getSize()`, `openChannel(offset)`, `readAllBytes()`). 기본 구현은 파일 전체를 읽습니다. 위치를 잡을 수 있는 파일은 이를 재정의합니다.
- 팩 소스는 폴더 파일과 압축하지 않고 저장한(STORED) zip, jar 항목에서 위치를 잡습니다. 압축된 항목은 처음부터 읽으므로, 일부만 읽는 큰 파일은 빌드에서 압축하지 않고 저장합니다.
- 대화상자 정의처럼 엔진이 읽지 않는 파일은 클라이언트가 직접 읽는 원본 파일(`ResourceTypes.FILE`)입니다.
- `RawFile`은 내용을 사본(`getContents()`)이나 복사 없는 읽기 전용 뷰(`getContentBuffer()`, `openStream()`)로 줍니다. `JsonReader.parse`와 `JsonObjectReader.parse`는 버퍼에서 JSON을 읽습니다. 파일을 자기 배열로 읽은 공급자는 `RawFile.ofOwnedContents(location, bytes)`를 돌려줍니다.
- 선택 리소스는 `provider.contains(type, key)`로 확인합니다. 기본 구현은 리소스를 읽고 `ResourceNotFoundException`이면 `false`를 답하며, 다른 읽기 실패는 그대로 던집니다. `PackAssets`는 읽지 않고 자기 매니페스트로 답합니다.
- 스프라이트 시트는 레이아웃과 레이어입니다: `SpriteLayout`은 프레임 상자, 앵커, 프레임(`SpriteFrame`, 상자 기준 사각형과 아틀라스 안 자리)을 가지고, 각 `SheetLayer`는 역할(`LayerRole`)과 그 텍셀(`LayerStorage`)입니다.
- 엔진 역할은 `LayerRoles.COLOR`, `TEAM_MASK`, `SHADOW`입니다. 모드는 자기 역할을 선언하고(`new LayerRole("glow", RoleKind.SCALAR)`) 첫 읽기 전에 팩에 더합니다(`pack.addLayerRole(GLOW)`).
- 텍셀은 압축하지 않은 것(`PixelStorage`: 팔레트 인덱스, 8비트 값, RGBA 색)이나 블록 압축(`BlockStorage`)입니다. 레벨마다 `ByteContent`이며, 메모리에 있거나 쓸 때마다 읽는 파일 범위입니다(`ByteContent.ofResource`). `ContentReadContext.openShared(files, path)`는 파일을 컨텍스트마다 한 번 열어, 파일을 파싱하는 로더와 레벨 읽기가 같은 파일을 함께 씁니다.
- 통 그림에서 프레임을 자르는 로더는 `SpriteSheetBuilder`로 시트를 만듭니다: 요청하면 프레임을 보이는 상자로 자르고, 같은 프레임은 한 번만 저장하고, `AtlasPacker`로 배치합니다.
- 모드의 프레임별 값은 레이아웃의 `FrameProperty` 값입니다(`SpriteLayout.Builder.setValue`, `layout.getValues(property)`).

### 2.2 규칙과 시스템 추가

목표: 모드의 모든 게임이 쓰는 시스템, 틱 단계, 수치.

1. 엔진의 표준 규칙 세트로 완전한 게임을 정의합니다([2.2.1절](#221-표준-규칙-세트에서-시작)).
2. 틱 속도, 맵, 시스템의 수치를 정합니다([2.2.2절](#222-게임-정의), [2.2.3절](#223-시스템-설정)).
3. 시스템을 키로 바꾸거나 더합니다([2.2.4절](#224-시스템-역할-단계)).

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

결과: 모드의 모든 게임이 표준 시스템과 틱 단계로 돌고, 표준 전투 시스템 자리에 모드의 전투 시스템이 들어갑니다. 모드의 게임은 `ruleset.getCommands().getRegistry()`를 커맨드로 씁니다.

예제: [`ExampleRules`](../mods/example/src/main/java/org/fogofwarlabs/sc4j/example/rules/ExampleRules.java).

#### 2.2.1 표준 규칙 세트에서 시작

- `StandardRuleset.define(builder)`는 엔진의 표준 시스템을 정해진 순서로 등록합니다: 공간 색인, 길 찾기, 이동, 충돌, 시야, 경제, 요구 조건, 전투, 투사체, 집결 지점, 생산, 연구, 건설, 채집, 명령, 트리거 변수, 트리거, 컴퓨터 플레이어, 애니메이션.
- 틱 단계(컴퓨터 플레이어, 명령, 건설, 생산, 연구, 이동, 충돌, 투사체, 시야, 트리거, 애니메이션), 풀 용량, 콘텐츠가 선언한 표준 명령의 엔진 행동, 시작 자원 초기화도 등록합니다.
- `StandardRulesetSettings`는 여러 부분이 함께 쓰는 것을 줍니다: 풀, 이동 모델, 요구 조건, 건설 거리, 도착과 집단 도착, 자원 탐색 범위, 컴퓨터 설정과 결정 간격, 트리거 간격과 타이머, 추가 트리거와 트리거 변수, 맵의 트리거와 변수를 찾는 방법, 시작 자원.
- 모드 자신의 행동(`addBehaviors`)과 커맨드(`StandardCommands.Builder.addCommand`, id는 `StandardCommands.FIRST_MOD_ID`인 32부터)도 받습니다.
- 모드는 호출 뒤에 어느 부분이든 키로 바꿉니다: `useSystem(CombatSystem.KEY, ...)`은 자리를 유지하고, 단계는 키를 가리킵니다.

#### 2.2.2 게임 정의

`ModRegistration.getGameDefinition()`은 `GameDefinition.Builder`이며 다음을 가집니다.

- 게임이 시작하는 틱 길이: `setTickRate(TickRate.ofTicksPerSecond(...))`, `TickRate.ofMicroseconds(...)`, `ofMillis(...)`. 정확한 주기이므로 초당 60틱이나 30틱이 정확히 유지됩니다. 기본값은 `TickRate.DEFAULT`입니다.
  - 게임의 시계가 현재 틱 속도를 가집니다(`game.getClock().getTickRate()`).
  - 커맨드는 `setTickRate`로 이를 바꾸며, 바뀌는 틱은 모든 기계에서 같습니다. 상태 해시와 스냅샷에 들어갑니다.
  - 클라이언트는 명목 틱 속도로 게임 시간을 보여 줍니다.
- 개체 종류와 그 풀 용량: `setPoolCapacity(Unit.KIND, 400)`, `setPoolCapacity(StandardOrderSystem.QUEUED_ORDERS, 800)`([3.4절](#34-게임-모델-개체와-풀)).
- `useSystem(KEY, factory)`로 자리마다 시스템 하나: 엔진의 `Standard*` 클래스([2.2.1절](#221-표준-규칙-세트에서-시작)의 목록)나 같은 인터페이스의 아무 클래스.
- 이벤트 리스너(`addEventListeners`)와 순서대로의 틱 단계(`addTickPhase`).
- 게임을 하는 맵(`setMaps(MapSource)`, 예를 들어 `MapCatalog`).
- 맵을 새 게임에 넣는 방법(`setMapPopulator`, 기본값 `StandardMapPopulator`).
- 모든 시스템이 함께 쓰는 유닛 경계(`setUnitBounds(game -> ...)`): 게임의 시스템이 생긴 뒤 한 번 만들어지며, 기본값은 유닛 테이블 위의 `TableUnitBounds`이고, `game.getUnitBounds()`로 읽습니다.

시스템과 맵:

- 팩토리는 게임마다 실행됩니다. 팩토리는 게임의 맵을 보고(`SystemContext.findMap()`), 시스템은 `attach`에서 맵을 읽습니다(`game.getMap()`, `game.findMap()`).
- `MapSource`는 설정 전체를 받으므로(`require(GameSetup)`) 게임은 설정의 옵션으로 맵을 만들 수 있습니다.
- 맵에 자기 시스템이 필요한 게임은 맵을 정하지 않고 게임을 만드는 동안 맵을 붙입니다: 시스템의 `attach`나, 맵에 필요한 지형과 맵 객체를 자기 월드 초기화로 만드는 초기화기에서 `game.attachMap(map)`.
  - 그러면 게임은 정의의 계층을 가진 지형, 지형 리스너, 맵 배치기(마지막 초기화기 뒤)를 가집니다.
  - 붙이기 전에 붙은 시스템과 실행된 초기화기는 맵을 보지 못합니다.
- 시스템은 다른 시스템을 키로 찾습니다(`game.getSystem(MovementSystem.KEY)`).

기본 시스템:

- 모드가 빼놓은 시스템은 키의 기본값을 씁니다(`SystemKey.hasDefault()`): 요구 조건(선언된 요구 조건이 없는 `StandardRequirementSystem`), `UnlimitedEconomy`, `ScanningSpatialIndex`, `OmniscientVisibility`, `StraightLinePathfinding`, `NoCollision`, `NoOrders`, `InstantHitProjectiles`, `NoProduction`, `NoResearch`, `NoConstruction`, `NoRallyPoints`.
- 게임은 그 키를 처음 물을 때 기본값을 만들고 붙입니다. 그래서 모든 시스템은 쓰는 시스템을 `attach`에서 `getSystem`으로 받고, 있는지 확인하지 않습니다.
- 모드 자신의 키도 같은 방식으로 기본값을 가집니다: `SystemKey.of("weather", WeatherSystem.class, NoWeather::new)`. 기본값은 상태를 두지 않고, 열을 선언하지 않고, 자원을 쥐지 않습니다.
- 이동, 전투, 채집, 트리거 변수, 트리거, 컴퓨터 플레이어, 애니메이션과 선택 시스템에는 기본값이 없습니다. 이 중 하나가 필요한 시스템은 그것 없이 `attach`에 실패하고, 있을 때만 쓰는 시스템은 `findSystem`으로 묻습니다.

놓이고, 보고, 길을 찾고, 움직이는 유닛에는 공간 색인, 길 찾기, 이동, 충돌, 시야와 명령, 이동, 충돌, 시야 단계가 필요합니다. 이 시스템들은 게임 맵의 토폴로지와 지형, 게임의 유닛 경계를 읽으며, 지형이나 격자를 따로 받지 않습니다.

```java
registration.getGameDefinition()
        .useSystem(MovementSystem.KEY, context -> new StandardMovementSystem(new MotionModel.Builder(64).build()))
        .addTickPhase(MovementSystem.KEY);
```

#### 2.2.3 시스템 설정

기본값은 중립적이며 모드가 자기 값을 정합니다.

- 이동과 투사체용 `new MotionModel.Builder(directionCount)`: 회전당 방향 수, 회전 전 감속.
  - 물체는 목적지에서 감속해 서거나, `MovementControl.INSTANT_STOP`이면 바로 섭니다.
  - 애니메이션이 주는 속도 같은 다른 속도 규칙은 게임 자신의 이동 알고리즘에 속하며, 그 알고리즘이 `MovementFlag.BRAKING`도 표시합니다. 엔진 모델은 이를 지우기만 합니다.
- `new StandardProductionSystem.Builder(capacity)`: 지분이 없으면 전액 환불.
- `new StandardConstructionSystem.Builder()`: 지분이 없으면 전액 환불이며, 건물은 최대 체력으로 시작합니다.
- `new StandardComputerPlayerSystem(factory, interval)`: 두 결정 사이의 틱 수. 없으면 매 틱.
- `StandardCombatSystem.Builder`: 최소 피해가 없으면 명중이 피해를 주지 않을 수 있습니다.

시스템 자신의 수치(최소 피해, 비행 시간, 대기열 용량, 환불, 건설 시작, 채집 거리, 빈 위치 거리)는 [2.2절](#22-규칙과-시스템-추가)의 예제처럼 `StandardRuleset.define` 뒤에 시스템을 다시 등록해 정합니다.

#### 2.2.4 시스템, 역할, 단계

엔진의 한 부분이 다른 부분에 묻는 것은 모두 시스템 인터페이스에 있으므로, 모드 자신의 시스템도 엔진의 행동, 커맨드, 컴퓨터 플레이어, 클라이언트에 쓰입니다.

전투와 투사체:

- 전투에는 표적 역할(`Targeting`: `canAttack`, `isInRange`, `findTargetMount`, `findTarget`)과 무기 역할(`WeaponFire`: `getMounts`, 마운트별 `getRemainingCooldown`과 `setRemainingCooldown`, `fireWeapon(unit, mount, target)`)이 있습니다.
  - 마운트는 유닛 종류 `weapons`의 `WeaponMount` 개체이고 동일성으로 비교합니다. 마운트 번호를 쓰는 애니메이션은 `getMounts(unit)`에서 꺼냅니다.
  - `canAttack`은 관계를 보지 않습니다. 공격 지시는 무기가 고르는 어느 유닛이든, 자기 유닛도 표적으로 삼을 수 있습니다.
  - `findTarget`(지키기, 공격 이동, 위치 고수)은 주인이 보는 유닛 중 관계를 고르는 마운트가 있는 유닛(필터가 관계를 적지 않으면 적)만, 무기의 최소 사거리와 표적 획득 거리 사이에서 잡습니다.
  - 엔진 기본 우클릭(`StandardSmartAction`)은 적 유닛만 공격하고 나머지에는 이동합니다.
  - 공격과 공격 이동 동작은 사거리 밖 표적을 `TargetPursuit`로 쫓습니다. 다른 추격으로 만든 동작은 그 규칙으로 다가갑니다.
  - `dealDamage(target, amount, credit)`는 `DamageCredit`(또는 `null`)을 받습니다. 제거 이벤트가 싣는 공적과 같습니다.
- 투사체: `launch`는 `Projectile` 또는 `null`을 돌려줍니다. `launch(weapon, source, x, y)`는 지점으로 날립니다(선택, `UnsupportedOperationException`). `remove(projectile)`는 명중 없이 끝냅니다. `findWeapon`, `findSourceUnit`, `findSourcePlayer`, `findTargetUnit`는 날고 있는 투사체를 읽습니다.
- 게임 안에 있지만 맵 밖에 있는 유닛(`Unit.isInWorld()`가 false)은 공격하지도, 투사체를 쏘지도, 표적이 되지도 않습니다.
- 플레이어는 유닛이 선 땅의 어느 부분이든 시야에 들면 그 유닛을 봅니다: 위치의 맵 칸이나 경계와 겹치는 맵 칸(`isUnitVisible`).

경제와 채집:

- 경제는 플레이어마다 자원 양(`setAmount`, `spend`, `refund`)과 용량을 가집니다. `setCapacityLimit(player, kind, faction, limit)`는 용량의 상한을 정하고, 제공 용량은 상한까지만 셉니다(`getCapacityProvided`, `hasCapacityFor`). 양이 바뀔 때마다 `ResourceAmountChangedEvent`를 냅니다. `spend`와 `refund`는 비용의 양을 모두 바꾼 뒤 첫 이벤트를 냅니다.
- 채집은 자원 컨테이너가 가진 것과 일꾼이 나르는 것의 종류와 양을 가지고, 컨테이너와 저장소를 찾습니다(`UnitFilter`를 받는 `findResourceContainer(kind, x, y, range, filter)`, `findDropOff`, `isInReach`, `findGatherTarget`). 맵 밖의 유닛은 채집에서 빠집니다.
  - 변경은 맵 채우기 `setResources`와 일꾼 행동의 단계 `setCarried`, `setGatherTarget`, `gather`, `deliver(worker, dropOff)`이며, `gather`와 `deliver`는 `ResourcesGatheredEvent`와 `ResourcesDeliveredEvent`를 냅니다.
  - 일꾼이 자기 명령으로 채집하는 게임은 단계에서 `UnsupportedOperationException`을 던지고, 표준 규칙 세트 뒤에 자기 채집과 반납 행동을 등록합니다.
  - `StandardHarvestSystem`은 채집하는 일꾼 둘이 서로 지나가게 합니다.

건설:

- 건설은 평범한 명령입니다: `isNearSite`, `checkConstruction`, 건물 타입을 피연산자로 가진 표적의 `orderConstruction(request, worker, type, x, y, orderType, queued)`(`findConstructionType`, `setConstructionType`). 명령은 받을 때 일꾼의 소유자가 아는 대로 부지를 검사하고, `queued`면 일꾼의 명령 뒤에서 기다립니다.
  - 커맨드가 다른 명령으로 짓는 게임은 `PlayerActions.build(request, worker, type, x, y, orderType, queued)`로 커맨드마다 명령을 넘깁니다. `null`이나 명령 없는 형태는 시스템이 고른 명령을 씁니다.
  - 표준 시스템은 설정의 건설 명령(`setBuildOrder`, `addBuildOrder`)을 주고 다른 것은 거부합니다.
  - `BuildBehavior`는 명령이 시작할 때 소유자가 아는 대로 부지를 다시 검사하고 시스템의 단계로 건물을 놓습니다: `placeBuilding`, `attachBuilder`, `detachBuilder`. 소유자가 보지 못하는 유닛은 `placeBuilding`만 셉니다.
  - 명령이 시작할 때나 건물을 놓을 때 거부된 부지는 부지의 판정을 담은 `OrderRefusedEvent`로 명령을 끝냅니다.
  - `setConstructionRemainingTime(building, time)`은 남은 시간을 바꾸고, `ConstructionAdvancingEvent`는 한 틱에 건물이 얼마나 나아가는지 정합니다(`setAmount`, 취소 = 진행 없음).
  - 이벤트: `ConstructionStartedEvent`, `ConstructionCompletedEvent`, `ConstructionCancelledEvent`.
  - 그 `PlacementRules`: 점유 영역, `ActionVerdict`(`ALLOWED`, `NOT_BUILDABLE`, `BLOCKED` 또는 게임 자신의 거부)를 주는 `checkSite`, 배치 방해물, 탐색의 부지 간격. 맵 밖 유닛은 부지를 막지 않습니다.
- 부지 검사는 건설자를 받습니다(`checkSite(builder, type, x, y, viewer)`, `checkCell(builder, ...)`).
  - 부지로 가거나 건물이 되는 건설자(일꾼 등)는 부지를 막지 않고, 그대로 남는 건설자(건물 등)는 막습니다.
  - `SiteCheckingEvent`는 표준 규칙이 놓을 수 있다고 본 부지에 게임 자신의 거부를 더합니다(`setRefusal(verdict)`). 미리 보기도 묻으므로 리스너는 아무것도 바꾸지 않습니다.
  - 표준 건설 시스템은 게임이 주는 규칙으로 검사합니다(`StandardConstructionSystem.Builder.setPlacementRulesFactory(game -> ...)`, 기본값 `StandardPlacementRules`).
  - 게임 자신의 거부는 이유가 `ActionVerdict.Reason.INVALID_SITE`인 `ActionVerdict.ofSiteRefusal(name)` 상수입니다(`findSiteRefusalName()`). 클라이언트는 게임의 `ContentNames.findSiteRefusalText(refusal)`이 주는 텍스트를 보여 줍니다.

집결 지점, 생산, 연구:

- 집결 지점은 점이나 유닛입니다(`RallyPoints.setRallyTarget(producer, target)`, `findRallyTarget(producer)`, `PlayerActions.setRallyTarget`, `SetRallyPointCommandType.create(game, producer, target)`).
  - 만들어진 유닛은 표적 유닛으로 가는 집결 명령을 받고, 게임을 떠난 표적은 마지막으로 정한 자리에 점을 남깁니다.
  - 클라이언트는 생산자의 소유자가 유닛을 보는 동안만 유닛 위의 집결 지점을 보여 주고, 아니면 소유자가 마지막으로 본 자리에 보여 줍니다.
- 생산과 연구:
  - 대기열은 `QueueEntry` 객체를 가지며 `getQueueEntries(producer)`로 앞에서 뒤로 읽습니다(`getProducer`, `getSlot`, `getType`, `getTarget`). 항목은 대기열이 바뀔 때까지, 표준 시스템에서는 대기열에 있는 동안 유효합니다.
  - `enqueue(request, producer, type, target)`는 만들 대상인 `OrderTarget`(없으면 `OrderTarget.NONE`)과 함께 항목을 더하고, `cancelTraining(request, entry)`는 항목을 빼고, `moveQueueEntry(entry, slot)`는 항목을 옮깁니다(선택, `UnsupportedOperationException`).
  - `isOffered(producer, type)`는 생산자가 유닛 타입을 제시하는지 알려 줍니다: 소유자, 대기열, `TRAINS`, 충족할 수 있는 요구 조건. 커맨드 카드와 집결 행동이 이것을 읽습니다.
  - `setQueueRemainingTime(producer, time)`과 `setResearchRemainingTime(producer, time)`은 시작한 항목과 연구의 남은 시간을 바꿉니다.
  - `ProductionAdvancingEvent`와 `ResearchAdvancingEvent`는 한 틱에 얼마나 나아가는지 정합니다(`setAmount`, 취소 = 진행 없음).
  - 이벤트: `QueueEntryAddedEvent`, `ClearCause`(`PRODUCED`, `CANCELLED` 또는 게임 자신의 것)를 가진 `QueueEntryClearedEvent`, `QueueEntryMovedEvent`, `UnitProducedEvent`, `ResearchCompletedEvent`, 그리고 맨 앞 항목이 인구 같은 것을 기다리기 시작할 때 한 번 나오는 `ProductionWaitStartedEvent`(생산자와 판정).
  - 표준 생산은 만든 유닛을 생산자 둘레의 빈 위치에 놓습니다. 맵 밖 생산자는 대기열과 연구를 멈춥니다.

적재:

- 적재는 선택 사항입니다: 유닛을 싣는 게임은 적재 시스템을 등록하고(`builder.useSystem(CargoSystem.KEY, context -> new StandardCargoSystem.Builder().build())`), 다른 게임에는 없습니다(`game.findSystem(CargoSystem.KEY)`).
  - 그릇마다 승객을 가집니다: `getCapacity`, `getLoad`, `getPassengerCount`, `getPassengers`(탄 순서).
  - `checkLoad(unit, container)`는 `ActionVerdict`(가득 찬 그릇은 `NO_ROOM`)를 돌려주고, `load(unit, container)`는 유닛을 안에 넣습니다(`UnitLifecycle.enterContainer`).
  - `unload(unit)`은 승객 하나를 그릇 둘레에, `unloadAll(container, x, y)`는 모두를 한 점 둘레에 내립니다. 나올 때마다 충돌 시스템이 그릇 둘레에서 찾은 빈 위치를 씁니다.
  - `UnitLoadingEvent`는 표준 규칙이 허용한 싣기에 게임 자신의 거부를 더합니다(`setRefusal(verdict)`). 미리보기도 묻기 때문에 리스너는 아무것도 바꾸지 않습니다. 타고 내리는 일은 수명의 `UnitEnteredContainerEvent`와 `UnitExitedContainerEvent`입니다.
  - 표준 시스템은 공간과 크기를 타입의 `cargoCapacity`와 `cargoSize`에 `CARGO_CAPACITY`와 `CARGO_SIZE` stat을 적용해 읽고, 그릇마다 승객 칸 8개를 두며(`Builder.setSlotCount`), 맵 위에 있는 그릇 소유자의 완성된 유닛만 싣고, 승객에게 `UnitEnteredContainerEvent` 전에 대기 명령을 주므로 리스너가 다른 명령을 줄 수 있습니다.
  - 그릇을 제거하면 승객도 제거됩니다. 먼저 내려 주는 그릇은 `UnitRemovingEvent` 리스너에서 내립니다.
  - 적재 시스템이 있으면 표준 규칙 세트가 `load` 명령(유닛이 표적을 싣거나 표적에 탐)과 `unload` 명령(한 점에 모든 승객)에 행동을 줍니다.
  - 적재 시스템이 있으면 기본 명령 카드가 적재 공간을 가진 유닛에 싣기(`L`)와 내리기(`U`)를 보이고, 선택 패널이 로컬 플레이어가 고른 그릇의 승객을 보입니다(`UnitFacets.CARGO`).

질의와 검사:

- 인터페이스는 클라이언트와 컴퓨터 플레이어가 읽는 읽기 전용 질의를 가집니다: 대기열 길이와 용량, 대기열 항목, 연구, 건설의 남은 시간과 전체 시간, 용량 대기, 비용, 재사용 대기시간, 처치 수, 최대 체력.
- 시스템과 함께 쓰는 검사도 가집니다: `checkTraining`, `checkWaiting`, `checkResearch`, `checkUpgrade`, `checkConstruction`, `checkRallyPoint`는 `ActionVerdict`(허용, 또는 소유자, 완성, 요구 조건, 자원, 용량, 가득 찬 대기열, 바쁨, 표적, 부지 같은 거부 이유)를 돌려주며, 행동도 같은 검사를 거칩니다.

상태 효과와 변형:

- 상태 효과(선택, `StatusSystem`): 유닛은 한 종류의 상태를 세기, 건 플레이어와 함께 일정 시간 가집니다.
  - 상태 종류는 모드가 상수로 선언하고 콘텐츠에 등록하는 `StatusType`입니다(`content.register(new StatusType(ContentId.of("my-mod", "slow")))`). 데이터 파일은 선언하지 못합니다.
  - `apply(unit, status, strength, time, source)`, `remove`, `isActive`, `getStrength`/`setStrength`, `getRemainingTime`/`setRemainingTime`(`0`은 상태를 끝냄), `findSource`. 시간은 틱마다 하나씩 줄고, 그릇 안에서도, 타입이 바뀐 뒤에도 줄어듭니다. 게임을 떠난 유닛의 상태는 그대로 멈추고 끝나지 않으며, 바꾸는 호출은 아무것도 하지 않습니다.
  - `StandardStatusSystem`: 걸린 상태에 다시 걸면 더 큰 세기와 더 긴 시간을 남기고 건 플레이어는 이번 것을 씁니다. `StatusAppliedEvent` 리스너가 setter로 이를 바꿉니다(이벤트는 이번 값과 이전 값을 가집니다).
  - 종류마다 `StatusBehavior`(`StandardStatusSystem.Builder.setBehavior(kind, behavior)`)는 걸기가 상태를 시작할 때(`start`), 걸린 동안 틱마다(`update`, 시간이 줄기 전), 끝날 때(`end`) 불립니다. 동작이 없는 종류는 값만 가집니다.
  - 게임은 시스템과 단계를 등록합니다: `useSystem(StatusSystem.KEY, context -> new StandardStatusSystem.Builder().setBehavior(burning, new BurningBehavior()).build())`와 `addTickPhaseAfter(OrderSystem.KEY, StatusSystem.KEY)`. 다른 쪽은 `game.findSystem(StatusSystem.KEY)`로 찾습니다.
  - stat 효과는 모드의 몫입니다: `StatModifier`가 `query.getUnit()`의 상태를 읽고, `StatusAppliedEvent`와 `StatusEndedEvent` 리스너가 속도 stat을 위해 `MovementSystem.recalculateSpeed`를 부릅니다.
- 변형은 선택 시스템입니다: 쓰는 게임이 `TransformationSystem.KEY`를 등록합니다(`new StandardTransformationSystem()`, 틱 단계로 나열). 표준 규칙 세트는 등록하지 않으며, 없으면 플레이어 행동이 `UNSUPPORTED`로 답합니다.
  - `checkTransformation(unit, type)`, `startTransformation(unit, type)`(비용을 냄), `cancelTransformation(unit)`(이전 타입으로, 환불), `isTransforming`, `findRunningTransformation`, `getRemainingTime`, `setRemainingTime`.
  - `StandardTransformationSystem`은 소유자, 완성, 타입의 `transformations`, 요구 조건(유닛을 행위자로 한 목표 타입의 `BUILD_UNIT`. 하위 클래스의 `checkRequirement`는 다른 것을 물을 수 있음), 비용을 검사합니다. `new StandardTransformationSystem(refundPercent)`가 환불 비율을 정합니다.
  - 표준 커맨드가 네트워크로 변형하고 취소합니다(`commands.getTransformCommand()`, `getCancelTransformationCommand()`).
  - 구조물이 되는 유닛은 자리를 검사하고(자기 자신은 막지 않음) 시작할 때 목표 타입이 됩니다. 다른 유닛은 끝날 때 바뀝니다. 구조물을 다르게 맞추는 게임은 `findSitePosition`(기본은 유닛 위치)을, 충돌 상자가 자리의 중심을 둘러싸지 않는 게임은 `findUnitPosition`(기본은 자리의 중심)을 재정의합니다.
  - 변형 중인 유닛은 완성 상태 그대로이고, 명령을 잃고(하위 클래스의 `releaseOrders`는 대기열의 명령 같은 일부를 남길 수 있음) 그 자리에 멈춥니다. 변형이 끝나거나 취소될 때 명령이 없는 유닛은 자기 타입의 대기 명령을 받습니다.
  - `TransformationStartingEvent`는 게임 자신의 거부를 더합니다(`setRefusal(verdict)`). 미리 보기도 묻기 때문에 리스너는 아무것도 바꾸지 않습니다. 이벤트: `TransformationStartedEvent`, `TransformationCompletedEvent`, `TransformationCancelledEvent`.

단계:

- 틱마다 도는 시스템 인터페이스는 표준 구현에서만 `TickPhase`입니다(명령, 생산, 연구, 건설, 이동, 충돌, 투사체, 시야, 트리거, 컴퓨터 플레이어).
  - 인터페이스는 단계를 강제하지 않습니다: `addTickPhase(KEY)`는 인스턴스가 `TickPhase`인 시스템을 나열하고(게임을 만들 때 검사), 이 과정을 자기 순서 안에서 돌리는 게임은 인터페이스만 구현합니다.
  - 틱의 여러 지점을 가진 시스템은 지점마다 인터페이스에 단계를 두고, 선택자가 고릅니다(`addTickPhase(KEY, selector)`).
  - `addTickPhaseBefore(anchor, ...)`는 나열된 시스템의 첫 단계 바로 앞에, `addTickPhaseAfter(anchor, ...)`는 그 시스템의 마지막 단계와 앞서 그 뒤에 넣은 단계들 뒤에 단계를 넣습니다. 예를 들어 `StandardRuleset`의 두 단계 사이에 모드 단계를 넣습니다.
- `PhaseSchedule`은 틱 종류(진행, 일시정지, 준비)와 주기를 정합니다: `PhaseSchedule.RUNNING.withPeriod(8, 0)`은 게임 시간이 8의 배수인 틱에 돌며, 컴퓨터 플레이어의 결정 간격과 트리거 간격이 이렇게 동작합니다.
- 준비 틱(`Simulation.setupTick()`, 첫 틱 전)은 일정이 준비 틱을 포함하는 단계를 돌립니다(`PhaseSchedule.RUNNING_AND_SETUP` 등).
  - 틱 리스너는 그때마다 불립니다(`TickListener.onSetupTick(game)`, 기본 구현은 아무것도 하지 않음). 이때 틱 `TickEffects.SETUP_TICK`으로 제출한 효과는 다음 재생 단계에서 재생됩니다.

이동:

- 게임은 `MovementSystem`의 메서드로 이동을 바꿉니다. 이동 상태(`MotionState`)는 엔진 내부입니다.
- `MovementSystem`은 `translate(unit, dx, dy)`(위치, 목적지, 경유점을 함께), `place(unit, x, y)`(위치만), `setHeading(unit, direction)`, `setSpeed(unit, speed)`로 이동을 바로 바꿉니다. 못 하는 시스템은 `UnsupportedOperationException`을 던집니다.
  - `place`는 목적지, 속도, 방향을 그대로 둡니다. 뒤이어 `stop(unit)`을 부르면 유닛이 새 위치에 섭니다.
- `MovementSystem.setImmovable(unit, true)`는 유닛을 그 자리에 세우고 자리를 지키게 합니다(`isImmovable`): 표준 충돌은 밀지 않고 표준 배치는 막는 유닛으로 셉니다. 목적지나 `setImmovable(unit, false)`가 이를 끝냅니다.
- `PathfindingSystem.hasRoom(unit, x, y)`와 `isClear(unit, fromX, fromY, toX, toY)`는 유닛의 크기와 이동 층으로 답합니다. `StraightLinePathfinding`은 `true`로 답합니다.
- 게임 안에 있지만 맵 밖에 있는 유닛(`Unit.isInWorld()`가 `false`)은 명령 행동을 돌리지 않고 경로 장애물이 아닙니다.
- 자기 이동 모델을 가진 투사체 시스템은 `ProjectileSystem.findMotionState()`에서 `null`(기본값)을 돌려줍니다. 그러면 엔진은 그 투사체를 움직이지도 보여 주지도 않으며, 게임이 직접 그립니다.

자원을 가진 시스템:

- 스크립트 머신처럼 게임 밖의 자원을 가진 시스템은 `AutoCloseable`을 구현합니다.
- `Game.create`가 실패하면 `attach`가 호출된 모든 시스템을 붙인 역순으로 닫고, 닫다가 난 실패는 던진 실패에 suppressed로 더합니다.
- 게임을 만든 쪽은 마지막 틱 뒤에 게임을 닫습니다(`Game.close()`). 이때 이런 시스템을 붙인 순서의 반대로 닫습니다. 엔진의 씬, 네트워크 게임, 재생은 자기가 만든 게임을 닫으며, 모드는 직접 만든 게임을 닫습니다.

#### 2.2.5 이벤트

- 시스템은 일어난 일을 게임의 이벤트 버스(`game.getEvents()`)에 이벤트로 냅니다: 사후 이벤트는 일어난 일을 알리고, 사전 이벤트는 일어나기 전에 묻습니다.
- 시스템은 `attach`에서 리스너를 더합니다(`game.getEvents().addListener(UnitRemovedEvent.TYPE, this::onUnitRemoved)`). 다른 리스너는 `GameDefinition.Builder.addEventListeners((context, events) -> ...)`에서 오며, 시스템 뒤에 붙습니다.
- 리스너는 등록 순서로 불립니다. 사전 이벤트는 한 리스너가 취소한 뒤에도 모든 리스너를 부르므로, 신경 쓰는 리스너는 `isCancelled()`를 확인하고 뒤 리스너가 답을 바꿀 수 있습니다.
- 시스템 인터페이스는 구현이 자기 규칙에 그 자리가 있을 때 내는 이벤트를 말하고, Standard 시스템의 클래스 설명은 그 시스템이 내는 이벤트를 말합니다.
- 시뮬레이션의 엔진 이벤트: 유닛 생명주기(아래), `UnitBlockingEvent`(`setBlocking`, 검색과 미리보기도 물음), `UnitConcealingEvent`(`setConcealed`, `setDetectingPlayers`), `PlayerOutcomeDecidedEvent`, `PlayerRelationChangedEvent`, `PlayerDepartedEvent`, `QueueEntryMovedEvent`, `QueueEntryClearedEvent`, `TriggerMessageSentEvent`와 전투 이벤트:
  - `WeaponRangingEvent`(`setRange`, 사거리 미리보기도 물음), `WeaponFiringEvent`(취소 = 발사 없음, 재사용 대기시간 없음), `WeaponFiredEvent`(투사체를 쏜 뒤, 그 투사체 또는 즉시 명중이면 `null`), `WeaponHittingEvent`(취소 = 빗나감);
  - `UnitDamagingEvent`(`setDamage`, 모든 피해, 공적과 피해 종류 또는 `null`), `UnitDamagedEvent`(피해, 흡수된 피해, 이전 체력, 치명 여부. 치명타가 유닛을 제거하기 전);
  - `ProjectileLaunchedEvent`, `ProjectileEndedEvent`(명중 또는 소멸, 마지막 위치 포함), 둘 다 발사 유닛, 발사 플레이어, 무기의 공적을 싣습니다.
- 명령, 이동, 충돌, 경로: `OrderIssuingEvent`(`setOrderType`, `setTarget`, `setQueued`, `setRefusal`), `OrderIssuedEvent`, `OrderStartedEvent`, `OrderRefusedEvent`, `UnitSteppingEvent`(`setPosition`, 취소 = 유닛이 그 자리에 있음), `UnitPushingEvent`(`PushKind`로 `setPush`: `UNIT`, `OTHER_UNIT`, `BOTH`, `NONE`), `PathFailedEvent`.
- 생산, 연구, 건설, 적재, 상태 효과, 변형: [2.2.4절](#224-시스템-역할-단계)에 적은 이벤트.
- 클라이언트가 표시할 수 있는 사후 이벤트는 복사기를 갖고 값으로 비교됩니다: `EventType.post(name, Event.class, Event::new, Event::copy)`이며, `copy(source, target)`는 원본의 getter로 대상을 채우고 `equals`/`hashCode`는 이벤트의 값을 씁니다(`PostEvent.combineHash`). 엔진의 사후 이벤트는 모두 둘 다 가지며, 복사기가 없는 타입은 표시할 수 없습니다.

예제: [`ProductionPause`](../mods/example/src/main/java/org/fogofwarlabs/sc4j/example/rules/ProductionPause.java)는 멈춘 생산자의 `ProductionAdvancingEvent`를 취소하고, `UnitOwnerChangedEvent`에서 생산자를 다시 돌립니다.

#### 2.2.6 유닛 생명주기

유닛이 게임에 들어오고 나가는 길은 `game.getUnitLifecycle()`뿐입니다.

- `spawn(owner, type, x, y)`, 또는 충돌 시스템처럼 점에 가장 가까운 빈 위치를 주는 `UnitPlacement`와 함께.
- `complete(unit)`, `beginConstruction(unit)`.
- `restartConstruction(unit)`: 건물로 변하는 유닛처럼, 완성된 유닛을 다시 건설 중으로 만듭니다. 다시 완성될 때까지 완성 수와 제공 용량에서 빠지며, 표준 건설 시스템이 그 타입의 건설 시간 동안 짓습니다.
- `remove(unit, RemovalCause)`: `DEATH`, `CANCELLED`, `DEPLETED`, `REMOVED`, 또는 모드 자신의 원인. `remove(unit, cause, credit)`은 공적도 밝힙니다(`DamageCredit`: 공격 유닛, 그 소유자, 무기).
- `transfer(unit, newOwner)`: 게임에 플레이어가 없는 소유자(중립이나 원본 소유자 슬롯)는 `null`이며, 그 유닛은 어느 플레이어에게도 세지 않습니다.
- `setType(unit, type)`: `null`이면 유닛이 타입을 잃습니다. 게임 자신의 유닛 타입 값이 콘텐츠를 벗어날 때 씁니다. 리스너는 `UnitTypeChangedEvent`를 받으며, 이전 타입은 `null`일 수 있습니다.

죽는 유닛:

- 죽은 유닛은 죽음을 재생하는 동안 타입의 `dyingTime`(또는 `remove(unit, cause, ticks)`의 죽는 시간)만큼 `DYING`으로 남습니다.
- 모든 리스너가 이미 `UnitRemovedEvent`를 받았고, 게임 규칙의 순회와 참조는 그 유닛을 보지 못합니다. 그동안 애니메이션 시스템은 `AnimationKind.DEATH`를 재생하고 클라이언트는 그립니다(`GameView.getDyingUnits()`).
- 슬롯은 해제 시각에 이른 틱의 끝이나 `release(unit)`에서 풀립니다. 바로 앞에 `UnitReleasedEvent`가 알리며, 죽는 시간 없이 제거한 유닛도 같습니다.
- `removeUntilReleased(unit, cause)`로 제거한 유닛은 해제 시각이 없으며, 예를 들어 그 유닛이 돌리는 죽음 애니메이션이 끝날 때 게임이 `release(unit)`을 부를 때까지 죽는 중으로 남습니다.

리스너와 수:

- 자기 순서에서 유닛을 두 단계로 할당하는 게임(풀 배치가 받는 할당기로)은 유닛마다 `announceSpawn(unit, owner, type)`으로 알린 뒤(게임에 플레이어가 없는 소유자는 `null`) 완성하거나 건설을 시작합니다. 리스너와 플레이어 행동은 생성된 유닛처럼 봅니다.
- 생명주기는 각 단계를 이벤트로 냅니다: `UnitSpawnedEvent`, `UnitCompletedEvent`, `UnitConstructionRestartedEvent`, `UnitOwnerChangedEvent`(이전 소유자, `null`일 수 있음), `UnitTypeChangedEvent`, `UnitRemovedEvent`(원인, 공적), `UnitReleasedEvent`.
- 제거 전에는 `UnitRemovingEvent`로 묻습니다. 취소된 제거는 리스너가 남긴 대로 유닛을 게임에 두며, `UnitRemovedEvent`는 따르지 않습니다.
- 시스템은 이 이벤트로 유닛별 상태를 직접 관리합니다. 예를 들어 유닛이 쓰고 제공하는 용량, 공간 색인의 항목, 대기 명령, 생산 대기열입니다.
- 생명주기가 플레이어의 유닛 수(`PlayerProperties.UNIT_COUNT`, `COMPLETED_UNIT_COUNT`)를 관리합니다. 게임이 자기 규칙으로 관리하면(`GameDefinition.Builder.setCountingUnits(false)`) 두 열을 직접 씁니다.
- 트리거, 맵 배치, 생산은 생명주기로 유닛을 만들므로, 기본 시스템을 바꾼 모드도 생성, 제거, 수, 승리를 유지합니다.

#### 2.2.7 플레이어와 결과

- `game.getRelations()`(`PlayerRelations`)는 플레이어끼리의 관계입니다: `isAlly`, `isEnemy`, `sharesVision`, 그리고 `PlayerSet`인 `getAllies`/`getEnemies`/`getVisionRecipients`.
- 게임은 설정에서 관계를 정하고(같은 팀: 시야를 나누는 동맹, 다른 팀과 팀 없는 슬롯: 적, 중립 슬롯과 관전 슬롯: 중립), 트리거나 모드의 규칙이 `setRelation`과 `setSharedVision`으로 바꿉니다.
- 한 쌍의 변경마다 `PlayerRelationChangedEvent`(플레이어, 다른 플레이어, 변경 뒤의 관계와 시야 공유)로 알리며, 설정의 관계는 알리지 않습니다.
- 전투, 시야, 트리거, 컴퓨터 플레이어가 관계를 읽으며, 사본을 가진 시스템은 없습니다.
- `game.getOutcome()`(`GameOutcome`)은 플레이어마다 `PlayerOutcome`, `decide(player, outcome)`, `isGameOver()`를 가지며, 각 결정은 `PlayerOutcomeDecidedEvent`로 알립니다.
  - 게임은 모든 참가자의 결과가 정해지면 끝납니다. 참가자는 사람이나 컴퓨터가 하는 슬롯(`ControllerKind.isPlaying()`)이며, 중립 슬롯과 관전 슬롯은 아닙니다.
- 플레이어를 맡은 참가자가 네트워크 게임을 떠나면 게임은 모든 기계가 합의한 틱에 `PlayerDepartedEvent`를 내며, 리플레이에서도 같습니다. 엔진은 아무것도 정하지 않으며 게임의 리스너가 정합니다(예: `decide(player, PlayerOutcome.DEFEAT)`).
  - 게임이 필요한 리스너는 초기화기에서 더합니다(`GameDefinition.Builder.addInitializer`, `game.getEvents().addListener(...)`). [`ExampleRules`](../mods/example/src/main/java/org/fogofwarlabs/sc4j/example/rules/ExampleRules.java)가 이렇게 떠난 플레이어를 패배시킵니다.

#### 2.2.8 애니메이션과 효과

시각 상태:

- 애니메이션이 있는 종류의 모든 개체는 시각 구성 요소(`VisualState`, 애니메이션 시스템이 선언하는 열)를 가집니다: 보여 주는 시각 타입, 프레임, 실행 중인 애니메이션. 풀과 함께 해시와 스냅샷에 들어갑니다.
- 엔진 기본 `StandardAnimationSystem`은 `new StandardAnimationSystem.Builder().addBinding(new UnitVisualBinding()).addBinding(new ProjectileVisualBinding()).setServices(services).build()`로 만들고 자기 틱 단계로 돕니다(`addTickPhase(AnimationSystem.KEY)`, 보통 마지막).
- `VisualBinding`은 종류 하나를 가리키며, 개체와 틱마다 `VisualSelection` 하나를 채웁니다(`bind(entity, selection)`): 보이는 시각, 재생하는 애니메이션, 그 애니메이션을 다시 시작할지(`setRestarted(true)`).
  - 유닛은 타입의 `visual`을 보이고, 죽는 동안 `death`, 건설 중 `construct`, 명령 표적이 사거리 안일 때 `attack`, 움직이는 동안 `walk`, 그 밖에는 `idle`을 재생합니다.
  - `new UnitVisualBinding(attackTime)`은 유닛의 무기 발사마다 그 틱 수 동안만 `attack`을, 발사 사이에는 `idle`을 재생합니다. 기본값(`UnitVisualBinding.NO_ATTACK_TIME`)은 표적이 사거리 안인 동안 재생합니다.
  - `UnitVisualBinding`은 게임이 확장하는 클래스입니다: `getAttackTime(unit)`(예: 유닛 타입마다 시간 하나), `findVisualType(unit)`, `selectAnimation(unit)`을 재정의해 규칙 하나를 바꾸고 나머지는 둡니다.
  - 투사체는 이동 프로필의 `visual`을 보입니다.
  - 자기 값을 두는 바인딩은 그 열을 선언합니다(`VisualBinding.declareColumns(registrar)`).
- 바인딩은 종류마다 슬롯을 할당할 때 시각 열을 초기화할지, 게임이 슬롯을 초기화할 때까지 값을 둘지 정하고(`VisualBinding.getColumnReset()`), 시각 타입이 바뀔 때 애니메이션을 유지할지 정합니다(`isAnimationKeptOnVisualChange()`).
- 클라이언트는 개체마다 `UnitView.findVisualType()`/`findAnimationKind()`/`getVisualFrame()`에서 그립니다(`VisualSprites.open(resources, definition, pool, MaterialSelector.STANDARD)` 위의 `UnitSpriteLayer`). 클라이언트가 고르는 것은 방향 행뿐입니다.
  - 세트의 애니메이션은 자기 스프라이트 시트와 방향 행을 가질 수 있습니다(`AnimationSet.Builder.setAnimation(kind, program, start, sheet, facings)`, `AnimationClip`). `VisualSprites.findSprite(visual, kind)`는 그 시트의 스프라이트를, 없으면 시각의 스프라이트를 줍니다.
  - 게임은 `UnitSpriteLayer.selectFrame(unitView, sprite, projection)`을 재정의해 보이는 프레임을 직접 고릅니다. 예: 애니메이션 한 번 흐름의 프레임과 시작 틱(`AnimationClip.findTimeline()`, `ClipTimeline`)에서 진행도로 고르기. 기억된 유닛의 프레임은 `selectSightingFrame(sighting, sprite, projection)`을 재정의해 고릅니다.
- 스프라이트의 기준점은 개체의 투영된 월드 위치에 놓입니다. 기준점과 프레임 오프셋은 그림의 픽셀입니다.

해석기:

- 프로그램은 시스템의 해석기(`AnimationInterpreter`)에서 돕니다. `StandardAnimationSystem.Builder.setInterpreter(factory)`가 게임 자신의 것을 주지 않으면 엔진 `AnimationRunner`입니다.
- `VisualState`는 해석기가 도는 계약입니다:
  - 모든 애니메이션 값(프로그램, 세트, 종류, 위치, 대기, 호출 깊이와 항목, 실행 여부)의 공개 읽기와 쓰기;
  - 게임 자신의 프로그램 식별과 바이트 오프셋을 위한 원본 값(`getRawProgram`/`setRawProgram`, 세트와 종류도 같음);
  - 호출 스택을 유지하는 시작(`startKeepingCallStack`);
  - 플래그로 호출 스택을 유지하거나 비우는 원본 값 시작(`startRaw(entity, set, kind, program, position, keepCallStack)`);
  - 애니메이션을 유지하는 시각 타입 변경(`setVisualTypeKeepingAnimation`).
- 게임 자신의 해석기는 프로그램에 기대지 않는 엔진 실행기의 부분을 다시 씁니다: 갱신의 대기 카운트다운(`VisualState.countDown(entity)`)과 중첩 갱신의 컨텍스트(`ContextStack`).
- 게임 밖의 풀(시스템의 개인 풀)도 시각 구성 요소를 가집니다: 풀을 열 키(`VisualColumns.getKeys()`)로 만듭니다.
  - `new VisualState(pool, content, columns)`는 게임 콘텐츠의 시각 타입과 애니메이션을 함께 씁니다.
  - `new VisualState(pool, TypeRegistry.of("visual type", types), AnimationLibrary.EMPTY, columns)`는 콘텐츠에 없는 시각 타입을 씁니다.
- 게임 동작은 명령어 한도를 받지 않습니다: 실행기가 갱신의 예산을 가지며(`StandardAnimationSystem.Builder.setInstructionLimit`, `AnimationSystem.getInstructionLimit()`), 명령어가 시작한 중첩 갱신은 그 예산을 함께 씁니다.

효과:

- 명령어는 컨텍스트로 애니메이션 개체에 작용합니다(`context.getAnimated()`, 개체, 시각 타입, 프레임, `showFrame`을 가진 `Animated`. `context.getCallStack()`).
- 게임의 나머지에는 인터페이스로 찾는 효과 서비스로 닿습니다(`context.require(SoundEffects.class)`).
- 엔진 서비스는 `SoundEffects`, `MovementEffects`, `WeaponEffects`(`FireWeapon`은 유닛의 무기 마운트 인덱스를 받음)이며, 기본값은 `StandardSoundEffects`, `StandardMovementEffects(motionModel)`, `StandardWeaponEffects`입니다.
- `StandardWeaponEffects`는 `getMounts(unit)`에서 그 번호의 마운트를 전투 시스템으로 발사합니다(재사용 대기시간과 사거리를 검사하는 `fireWeapon(unit, mount, target)`).
- 오버레이와 다른 자식 시각은 게임 자신의 종류의 개체이며, 자기 명령어와 서비스를 가집니다.
- 게임은 자기 `AnimationService` 인터페이스를 선언하고, `new AnimationServices.Builder().add(TorchEffects.class, torches)`로 구현을 등록하고, 자기 명령어에서 호출해 효과를 더합니다. 엔진 인터페이스는 바뀌지 않습니다.

소리:

- 소리는 틱 효과 저널을 거쳐 클라이언트에서 재생됩니다: `simulation.addTickListener(new SoundEffectListener(simulation.getEffects(), player))`.
- 리스너는 게임이 시스템으로 등록한 `SoundEffects`(게임마다 객체 하나, `useSystem(SoundEffects.KEY, context -> new StandardSoundEffects(valueTaker))`)를 받고, 없으면 애니메이션 시스템의 소리 서비스를 받습니다.
  - 게임 자신의 애니메이션 해석기가 소리를 내는 게임은 그것을 시스템으로 등록하고, `game.getSystem(SoundEffects.KEY)`로 받아 같은 리스너를 씁니다.
  - 두 방법으로 모두 등록하는 게임은 객체 하나를 등록합니다(애니메이션 시스템의 팩토리가 `context.require(SoundEffects.KEY)`를 서비스에 넘김). 리스너는 서로 다른 둘을 거부합니다.
- 게임의 준비 틱이 돈 뒤에 리스너를 더한 클라이언트는 그 틱들이 남긴 소리를 제출하도록 `onSetupTick(game)`을 한 번 부릅니다.
- 소리 없는 탐색이나 빨리 감기처럼 틱을 보여 주지 않고 돌리는 클라이언트는 그동안 저널을 끕니다(`simulation.getEffects().setPresenting(false)`).
  - 그 효과는 대기열에 들어가지도 재생되지도 않으므로 보여 주기를 다시 시작해도 효과가 한꺼번에 나오지 않고, 그런 틱을 다시 돌리는 롤백은 중복으로 건너뜁니다.
  - `dropQueued()`는 아직 재생되지 않은 대기 효과를 버립니다.
- 저널은 틱이 제출한 효과를 보관하고, 드라이버의 틱 뒤 재생 단계 `simulation.getEffects().play()`에서 재생합니다. `GameScreen.update`가 프레임마다 이를 부르고, 게임 화면이 없는 클라이언트는 세션 갱신 뒤에 부릅니다.
- 재생 단계는 뒤의 틱보다 늦게 올 수 있으므로, 효과는 보여 줄 값을 제출할 때 가져갑니다. 소리의 발원 개체는 그때 이미 풀려 그 슬롯을 다른 개체가 차지했을 수 있습니다.
- 다시 도는 틱은 소리를 두 번 재생하지 않으며, 한 발원이 한 틱에 낸 같은 소리 둘은 모두 재생됩니다. 발원이 없는 소리(`findSource(index)`가 `null`, 게임이 맵 위치에 재생하는 소리 등)는 발원 하나로 셉니다.
- `SoundPlayer`는 소리마다 `SoundEffect`를 받습니다(`play(effect)`): 소리를 낸 개체(발원이 없으면 `null`), 소리 타입, 위치, 소리를 낼 때 게임이 가져간 값(`effect.findValues(Voice.class)`, `requireValues`). 발원당 한도나 낼 때의 상태로 고른 목소리 같은 게임의 재생 규칙은 거기서 돕니다.
- `play`는 멈출 수 있으면 소리의 `SoundPlayback`(엔진 클라이언트의 `PlayingSound`, `SoundChannels.play`가 돌려줌)을, 아니면 `null`을 돌려줍니다.
- 틱을 다시 돌린 결과에 이미 재생한 소리가 없으면, 리스너는 0.25초 이상 남은 재생을 멈춥니다(`SoundPlayback.stop()`). `new SoundEffectListener(journal, player, minimumStoppedRemainderNanos)`로 다른 최소치를 정합니다.
- `new StandardSoundEffects(valueTaker)`는 애니메이션이 소리를 낼 때 `SoundValueTaker`로 값을 가져갑니다(`takeValues(game, animated, sound)`). 게임 자신의 `SoundEffects`는 `findValues(index)`로 값을 주며, 기본값은 `null`입니다.

표시 이벤트:

- 클라이언트는 보여 주는 시뮬레이션의 사후 이벤트를 게임의 이벤트 버스가 아니라 표시 버스(`PresentationEventBus`, 기본값 `StandardPresentationEventBus`)에서 받습니다: `scene.getPresentationEvents().addListener(UnitCompletedEvent.TYPE, listener, Delivery.PREDICTED)`는 닫기만 하는 `Subscription`을 돌려줍니다.
- `PresentationListener`는 `onEvent(event)`, `onRetracted(event)`, `onResync()`를 가지며, 이벤트는 저널의 재생 단계(`TickEffects.play()`)에서 발행 순서대로, 읽기 전용으로, 그 틱의 값으로 옵니다.
- `Delivery.PREDICTED`는 틱이 돈 바로 뒤에 이벤트를 전달합니다. 틱이 다시 돌 때 같은 값으로 다시 발행된 이벤트는 그대로 두고, 그렇지 않은 이벤트는 철회합니다(`onRetracted`, 그 틱의 새 이벤트보다 먼저).
- `Delivery.CONFIRMED`는 틱이 확정되면(`Simulation.confirm`, 리플레이의 `confirmEffects`) 그 틱의 마지막 실행 값으로 이벤트를 전달하고 철회하지 않습니다.
- 구독은 구독 틱부터의 이벤트와 그 철회만 받습니다: 시작하지 않은 게임은 준비 틱부터, 리플레이가 확정된 틱을 다시 도는 동안은 현재 틱부터, 그 밖에는 프런티어부터입니다.
- `onResync()`는 보여 주지 않고 돈 틱 뒤(탐색), 확정된 틱으로의 복원 뒤, 버스가 다른 시뮬레이션으로 옮긴 뒤에 옵니다. 리스너는 놓친 이벤트를 기다리지 않고 현재 상태를 다시 읽습니다.
- 전달된 이벤트는 롤백이 아직 철회할 수 있는 동안 값을 지키고, `onRetracted`는 같은 객체를 받습니다. 틱이 확정되면 버스는 그 객체를 같은 타입의 다음 이벤트에 다시 쓰므로, 이벤트 객체로 보여 주는 것을 찾는 리스너는 그 객체가 다시 오면 그 키를 버립니다.
- 기본 세션 씬은 화면을 열 때마다 보여 주는 세션의 시뮬레이션에 자기 버스를 붙이고 화면 부품에 넘기며(`GameScreen.Builder.setPresentationEvents(bus)`, 읽기는 `PartContext.findPresentationEvents()`), 다른 세션을 보여 줘도 구독은 남습니다. 자기 클라이언트는 `StandardPresentationEventBus`를 만들어 효과를 재생하는 스레드에서 붙이고(`attach(simulation)`) 끝에 뗍니다.
- `ProjectileSpriteLayer`는 버스를 받습니다(`new ProjectileSpriteLayer(canvas, view, bus, sprites, impacts)`): 발사는 비행을 더하고, 끝은 충돌 효과를 재생하며, 층을 닫으면 구독도 닫힙니다.
- 예제: 예제 클라이언트의 `WatchScene`은 씬 버스의 확정된 `PlayerOutcomeDecidedEvent`로 승자를 보여 줍니다.

#### 2.2.9 새 게임

- `GameSetup`: 맵 `MapReference`, 슬롯, 컨트롤러 종류, 팀, 색, 진영을 가진 `PlayerSlot`, 시드.
- 팀은 `Team` 값입니다: `Team.of(number)`, 혼자 하는 슬롯은 `Team.NONE`. `team.isAlliedWith(other)`는 `NONE`이 아닌 같은 팀일 때 참입니다. 슬롯이 고를 수 있는 팀은 게임 자신의 규칙입니다(`RoomRules.allows`).
- 플레이어 수(플레이어별 테이블의 크기)는 가장 큰 슬롯 더하기 1이며, 슬롯이 고정된 규칙은 `setPlayerCount`로 고정합니다.
- `Game.create(definition, setup)`은 맵을 찾고, 시스템을 만들어 붙이고, 초기화기(시작 자원, 사용 가능한 유닛)를 돌린 뒤 맵 배치기를 돌립니다.
- 맵 배치기는 맵의 콘텐츠 설정, 미리 놓인 유닛(자원을 가진 자원 용기), 진영마다의 본진 건물과 시작 유닛을 시작 위치에 놓으며, 모두 유닛 생명주기를 거칩니다.

예제: [`ExampleGames`](../mods/example/src/main/java/org/fogofwarlabs/sc4j/example/game/ExampleGames.java).

#### 2.2.10 트리거

- 표준 규칙 세트의 트리거 시스템은 설정 자신의 트리거(`addTriggers`) 뒤에 게임 맵의 트리거(`StandardMapData`)를 돌립니다.
- 게임의 결과에서 결정하며, `game.getOutcome().isGameOver()`와 `game.getOutcome().getOutcome(player)`(`VICTORY`, `DEFEAT`, `DRAW`)가 루프를 끝냅니다.
- `Trigger`는 플레이어(몇 슬롯, 또는 `forAllPlayers`로 모든 참가자), 자기 타입 필드를 가진 `TriggerCondition`과 `TriggerAction` 객체, 반복 여부를 가집니다.
- 엔진 조건(`engine.trigger.condition`): `ConstantCondition`, `ElapsedTimeCondition`, `UnitCountCondition`(플레이어, 유닛 타입, 태그, `WorldRegion`의 `TriggerUnitFilter`. 영역이 있으면 유닛이 그 안에 있는지 알려 줌), `OpponentsDefeatedCondition`, `TimerCondition`, `ResourceAmountCondition`, `VariableCondition`.
- 엔진 행동(`engine.trigger.action`): `OutcomeAction`(`GameOutcome`의 승리, 패배, 무승부. JSON `victory`, `defeat`, `draw`), `DisplayTextAction`, `SetTimerAction`, `PauseTimerAction`, `WaitAction`, `RepeatTriggerAction`, `SetVariableAction`, `SetResourceAction`(`EconomySystem`), `CreateUnitsAction`, `RemoveUnitsAction`(`RemovalCause`를 가짐. JSON `remove-units`, `kill-units`), `GiveUnitsAction`(모두 `UnitLifecycle`을 거침), `OrderUnitsAction`(`OrderSystem.assignOrder`. 영역의 중심을 겨누거나 대상이 없음), `MoveRegionAction`, `SetRelationAction`(`PlayerRelations`).
- 필터의 유닛에 하는 행동은 엔진의 것도 모드의 것도 `UnitAction`을 상속합니다: `apply(context, unit)`을 구현하면 `UnitAction`이 풀 순서로 제한까지 유닛마다 부르며, 그동안 유닛이 게임을 떠나도 이어집니다.
- 조건에서는 `Comparison`이 값을 양과 비교하고, 행동에서는 `ValueOperation`(`SET`, `ADD`, `SUBTRACT`)이 값을 양만큼 바꿉니다.

플레이어:

- `PlayerSelector`는 조건이나 행동의 플레이어를 고릅니다: `CURRENT`(트리거가 도는 플레이어), `ALL`(참가자 전원), `ALLIES`와 `ENEMIES`(현재 관계에 따름), `NEUTRAL`, `ofSlot(index)`, `ofTeam(team)`.
- 모드는 `selects(context, player)`를 구현해 다른 플레이어를 고릅니다: `PlayerSelector leader = (context, player) -> player == ranking.findLeader(context.getGame())`.
- 모든 조건과 행동은 고른 플레이어마다 일합니다: 수와 양은 합치고, 결과, 메시지, 유닛, 자원 양은 각자에게 갑니다. `GiveUnitsAction`의 대상처럼 받는 쪽은 고른 첫 플레이어입니다.
- 고른 플레이어가 게임에 없는 조건은 성립하지 않습니다.

변수:

- `TriggerVariable`은 웨이브 번호나 스위치처럼 트리거가 두는 `int`입니다: 이름, `TriggerVariableScope`(`GAME`: 값 하나, `PLAYER`: 플레이어마다 값 하나), 시작 값.
- `game.getSystem(TriggerVariables.KEY)`가 값을 가지며 해시와 스냅샷에 들어갑니다. 시스템, 커맨드, 화면이 여기서 읽습니다: `get(variable)`, `get(player, variable)`, 시뮬레이션에서는 `set`.
- 표준 규칙 세트는 `StandardRulesetSettings.Builder.addVariables`의 변수 다음에 맵의 변수(`setMapVariables`, 기본값은 `StandardMapData.getVariables()`)를 받습니다.

컨텍스트와 타이머:

- 조건은 `TriggerContext`를 읽습니다: 게임과 현재 플레이어, 그리고 기본값이 `null`인 선택 서비스 `findTimers`(`TriggerTimers`), `findMessages`(`TriggerMessages`), `findRegions`(`TriggerRegions`).
- 게임 자신의 트리거 시스템은 `getGame`과 `findCurrentPlayer`만 구현합니다. 엔진 타이머와 메시지의 조건과 행동(`requireTimers`, `requireMessages`)은 그것이 없는 컨텍스트에서 실패합니다.
- 표준 트리거 시스템은 `setTimerCount`개의 표준 타이머(`StandardTriggerTimers`, 틱 단위)나 게임 자신의 `TriggerTimers`(`setTimers`, 예를 들어 게임 자신의 메모리에 있어 함께 해시와 스냅샷에 들어가는 타이머)를 가지며, `setInterval`을 가집니다.
- 타이머는 게임 초 같은 자기 시간 단위로 셉니다: `countDown(ticks)`의 틱을 변환하고, 지난 시간을 그 단위로 줍니다(`getElapsedTime(game)`, 기본값은 게임 틱). `ElapsedTimeCondition`이 이를 비교하고, `TimerCondition`과 `SetTimerAction`도 같은 단위를 씁니다.
- 멈춘 타이머(`setPaused`, `PauseTimerAction`)는 다시 갈 때까지 시간을 유지하며, 시간을 정해도 다시 가지 않습니다.
- 대기는 게임의 대기 단위로 셉니다(`setWaitUnit`, 간격의 틱을 변환하는 `TriggerWaitUnit`, 기본값은 틱).
  - 시스템은 갱신마다 모든 대기를 `TriggerContext.getWaitCountdown()`만큼 한 번 줄이고, `WaitAction`은 그 단위로 기다립니다.
  - `TriggerWait.WITHOUT_EXPIRY`의 대기는 게임이 끝낼 때까지 이어집니다.

기록과 실행 중인 트리거:

- 트리거의 조건과 행동은 실행마다 읽는 `TriggerRecords`입니다: 고정 목록(`addCondition`, `addAction`)이나 게임이 실행 중에 바꾸는 기록(`Trigger.Builder.setRecords`).
- 플레이어별 트리거의 실행 상태(행동이 도는지, 행동 인덱스, 대기, 반복, 완료)는 인터페이스인 `RunningTrigger`입니다.
- 표준 시스템은 행동이 돌지 않는 동안만 조건을 검사하므로(`isRunningActions()`), 행동이 끝나지 않은 트리거는 첫 행동에서도 조건 없이 그 행동에서 다시 시작합니다.
- 표준 시스템은 해시와 스냅샷에 들어가는 `StandardRunningTrigger`를 만들거나, 그 상태를 자기 메모리에 둔 게임 자신의 것(`StandardTriggerSystem.Builder.setRunningTriggerFactory((trigger, triggerIndex, player) -> ...)`)을 실행마다 읽고 쓰므로, 메모리 쓰기가 바로 반영됩니다.
- 트리거를 직접 도는 게임은 자기 실행 중인 트리거를 엔진 행동에 넘깁니다.
- 실행 중인 트리거의 대기는 `TriggerWait`입니다(`getWait()`): `StandardRunningTrigger`에서는 자기 것이고, 게임 자신의 실행 중인 트리거에서는 한 플레이어의 모든 트리거처럼 트리거보다 넓은 소유자가 함께 쓰는 것일 수 있습니다.
  - `canStartWait()`은 대기 행동이 지금 대기를 시작할 수 있는지 알려 주므로, 소유자의 대기는 다른 트리거의 대기 행동을 막습니다.
  - 시스템은 함께 쓰는 대기를 한 번만 줄입니다(`attach`에서 각 대기를 동일성으로 한 번 받음).
- 게임 자신의 조건이나 행동은 인터페이스를 구현한 클래스이며, 맵 형식이 이름으로 읽고 씁니다: `JsonTriggerTypes.createStandardBuilder().addCondition("daytime", fields -> new DaytimeCondition(fields.getInt("hour", 0)), writer)`에서 writer는 `DaytimeCondition`의 필드를 쓰고 다른 조건은 거절합니다. 그다음 `new JsonMapLoader(schema, types, sections)`입니다.
  - 게임 자신의 플레이어 선택자도 같은 방법으로 맵 형식에 넣으며(`addPlayerSelector`), 모든 조건과 행동이 받습니다.
  - reader와 writer는 모드의 절 같은 맵의 데이터를 `fields.findMapData(key)`와 `requireMapData(key)`로 얻습니다.

영역:

- 영역은 `WorldRegion`입니다(기본값 `RectangleRegion`, 월드 단위). 영역은 맵의 일부로, 그 맵의 모든 게임이 함께 쓰며 바뀌지 않습니다.
- 게임은 영역을 자기 상태인 컨텍스트의 선택 `findRegions`(`TriggerRegions`)에서 옮깁니다:
  - `resolve(region)`은 게임의 현재 경계를 가진 영역을 줍니다;
  - `move(region, centerX, centerY)`는 영역의 중심을 한 점에 둡니다;
  - `RegionChangeListener`(`addChangeListener`)는 영역을 옮긴 이동과 복원마다 호출됩니다.
- 표준 트리거 시스템은 `setMovableRegions`의 영역(`StandardTriggerRegions`: 오프셋 위치의 영역 모양, 해시와 스냅샷에 들어감)을 옮기거나 게임 자신의 `TriggerRegions`(`setRegions`)를 씁니다.
- 표준 규칙 세트는 맵의 위치를 넘기며, 모드 자신의 맵 형식이면 `StandardRulesetSettings.Builder.setMapRegions`의 위치를 넘깁니다.
- `MoveRegionAction`은 `TriggerUnitFilter`가 고른 첫 유닛에 영역의 중심을 둡니다(JSON `move-location`).
- 엔진 조건과 행동은 실행마다 모든 영역을 `TriggerContext.resolveRegion`으로 읽으므로, 옮긴 영역은 새 자리에서 유닛을 고르고 만듭니다.

#### 2.2.11 자기 메커니즘

- 업그레이드나 효과가 바꾸는 값: 엔진 스탯 뒤에 등록한 주체 종류의 `Stat<S>`(`ContentRegistry.register(new Stat<>(ContentId.of("my-mod", "..."), UnitType.KIND))`)와 `StatModifier`(`ContentRegistry.addModifier`, 예를 들어 `new UpgradeLevelModifier<>(armorUpgrade, 1, soldier)`).
  - 수정자는 `StatQuery`를 읽습니다: 게임, 플레이어, 주체, 유닛 타입, 유닛. `query.getGame()`으로 시스템 상태 같은 모든 게임 상태에 닿습니다.
  - 질의는 주체 없이 정할 수 있습니다(`set(player, null, unitType, unit)`). 무기와 상관없는 유닛 타입의 무기 계수가 그 예이며, 모든 주체의 수정자가 적용되고 주체를 나열한 수정자는 적용되지 않습니다.
  - 모드 자신의 수정자는 `findSubject()`로 주체를 읽고, 주체 없는 질의에 적용될지 정합니다. 그런 질의에서 `getSubject()`는 예외를 던집니다.
  - 콘텐츠의 `ContentRules`(`ContentDefinition.getRules()`)가 수정자와 피해 계층을 가지며, 시스템이 적용합니다(`rules.apply(stat, query, value)`).
- 요구 조건: `RequirementAction<T>`는 그 타입의 콘텐츠 종류와 선택적 내장 조건을 가진 열린 키입니다(엔진은 `BUILD_UNIT`, `RESEARCH_UPGRADE`, `RESEARCH_TECH`, `USE_TECH`, `ISSUE_ORDER`를 선언).
  - `RequirementCondition`은 `RequirementContext`(플레이어, 행동하는 유닛, 타입, 콘텐츠)를 검사합니다.
  - `DeclarativeRequirements.Builder.require(action, type, Requirement.allOf(...))`.
- 타입별, 플레이어별 값: 종류에 더한 `TypeProperty`(`ContentRegistry.addProperty`, `addPlayerProperty`)나 모드 자신의 종류 전체(`addKind`).
- 유닛별 값: 모드의 시스템이 `Unit.KIND`에 선언한 열(패키지 `engine.column`, 참조는 `EntityRefColumn`), 또는 `setEntityFactory`로 정한 자기 `Unit` 하위 클래스의 필드.
- 열과 시스템을 가진 모드 자신의 개체 종류 전체(`addEntityKind`). 시스템은 사용 중인 슬롯을 할당 순서로 `EntityPool.findFirstUsed`/`findNextUsed`로 읽습니다.
- 체력 앞의 피해 계층(보호막, 장갑판): 유닛 타입마다 `ContentRegistry.addDamageLayer`로 더한 `DamageLayer`로, 모든 게임이 함께 쓰며 호출마다 게임을 받습니다. 표준 전투 시스템은 사슬 순서로 계층에 묻고, HUD는 계층마다 막대를 보여 줍니다.
- 지형 종류: 모드 자신의 `MovementLayer`(`content.register(naval)`, `MovementLayerProperties.PATHING`, `COLLISION`). 그 유닛은 맵이 범례에서 정한 걷기 셀을 지납니다(`"passable": ["my-mod:naval"]`). 길 찾기는 길 찾기가 있는 계층마다 여유 공간 하나를 두므로, 해상 유닛은 물 위로만 길을 찾습니다.
- 이동: `StandardMovementSystem`의 하위 클래스(`MotionModel`과 `MotionStep` 위의 이동 걸음), 예상 걸음을 옮기거나 취소하는 `UnitSteppingEvent` 리스너, 또는 자기 이동 시스템.

#### 2.2.12 능력과 에너지

능력은 유닛 타입이 `abilities`에 나열하는 명령 타입이며, 그 값은 명령 타입 속성입니다(`OrderProperties.ENERGY_COST`, `COOLDOWN`, `CAST_RANGE`, `TARGETS`). 두 시스템 모두 선택 사항이며 표준 룰셋은 어느 것도 등록하지 않습니다.

```java
registration.getGameDefinition()
        .useSystem(EnergySystem.KEY, context -> new StandardEnergySystem())
        .useSystem(AbilitySystem.KEY, context -> new StandardAbilitySystem.Builder().setEffect(heal, new HealEffect()).build())
        .addTickPhaseAfter(ProductionSystem.KEY, EnergySystem.KEY);
settings.addBehaviors((game, behaviors) -> behaviors.register(heal, new CastBehavior(game.getSystem(AbilitySystem.KEY))));
```

- `EnergySystem`은 유닛의 에너지를 엔진 고정소수점 형식으로 가집니다(`FixedPointUtils.ONE`이 1포인트): `getEnergy`, `getMaximumEnergy`, `setEnergy`(최대치로 제한), `spend`(유닛이 덜 가지면 `false`). 이벤트는 발행하지 않습니다.
  - 최대치는 타입의 `maximumEnergy`에 소유자의 `Stat.MAXIMUM_ENERGY` 수정자(`TechResearchedModifier` 등)를 적용한 값입니다.
  - `StandardEnergySystem`은 생성된 유닛에 타입의 `startEnergy`를 주고, 틱 단계에서 컨테이너 안을 포함한 완성 유닛에 `energyRegeneration`을 더하며, 타입이 바뀐 뒤처럼 최대치를 넘는 에너지를 낮춥니다.
- `AbilitySystem`은 `check(caster, ability, target)`와 `cast(caster, ability, target)`에 `ActionVerdict`로 답하고, `isInRange`, `getCooldown`, `setCooldown`을 가집니다.
  - 거절: `NOT_OWNED`, `UNSUPPORTED`(타입이 능력을 나열하지 않음), `NOT_COMPLETE`, `NOT_ENOUGH_ENERGY`, `COOLING_DOWN`, `INVALID_TARGET`, 그다음 효과 자신의 검사.
  - `cast`는 비용을 쓰고, 재사용 대기시간을 시작하고, 능력의 `AbilityEffect`를 적용한 뒤 `AbilityCastEvent`를 발행합니다. 사전 이벤트는 없습니다. 효과가 없는 능력은 비용과 대기시간만 치르며, 이벤트 리스너가 그에 따라 동작할 수 있습니다.
  - `AbilityEffect.check(cast)`와 `apply(cast)`는 `AbilityCast`를 읽습니다: 시전자, 능력, 대상, 대상 지점, `affects(unit)`(시전자 소유자 기준 능력의 `targets` 필터).
  - 사거리는 유닛 대상이면 유닛 경계 사이 간격, 지점 대상이면 지점까지의 거리입니다. 대상 종류가 `none`인 능력은 시전자를 겨누며 언제나 사거리 안입니다.
  - 표준 시스템은 나열된 능력마다 재사용 대기시간 하나를 가집니다. 타입이 바뀐 유닛은 두 타입이 모두 나열한 능력의 대기시간을 유지합니다.
- `CastBehavior`는 유닛을 사거리 안으로 옮겨 그 자리에서 능력을 쓰고 명령을 끝냅니다. 검사가 거절하면 명령을 끝냅니다. 대상 종류가 `none`인 능력은 바로 씁니다.
- 내려진 능력 명령은 다른 명령처럼 `ISSUE_ORDER` 요구 조건을 거칩니다. 에너지 부족처럼 더 일찍 거절하려는 게임은 클라이언트와 컴퓨터 플레이어에서, 또는 `OrderIssuingEvent` 리스너에서 `check`를 묻습니다.

### 2.3 커맨드와 명령 추가

목표: 유닛이 수행하는 명령과 플레이어가 보내는 커맨드.

1. 명령 타입을 `content.json`에 선언하거나 코드로 만듭니다([2.3.1절](#231-명령)).
2. 명령 타입마다 표준 규칙 세트나 명령 시스템으로 행동을 줍니다.
3. 게임 세션의 `CommandSink`로 커맨드를 보냅니다([2.3.3절](#233-커맨드)).

```java
StandardCommands commands = ruleset.getCommands();
TrainUnitCommandType train = commands.getTrainCommand();

sink.submit(player, train, train.create(game, building, type));
```

결과: 커맨드는 틱 입력과 함께 전달되어 모든 기계에서 같은 틱에 실행되고, 플레이어 행동을 거쳐 유닛을 훈련합니다.

예제: [`ExampleOrders`](../mods/example/src/main/java/org/fogofwarlabs/sc4j/example/order/ExampleOrders.java)와 예제 자신의 커맨드 [`SetTickRateCommandType`](../mods/example/src/main/java/org/fogofwarlabs/sc4j/example/order/SetTickRateCommandType.java).

#### 2.3.1 명령

- 표준 명령 타입(`idle`, `guard`, `move`, `stop`, `attack`, `attack-move`, `patrol`, `hold-position`, `gather`, `return-resources`, `build`, `load`, `unload`)은 `content.json`의 `orders` 절에 `targetKind`(`none`, `point`, `unit`, `point-or-unit`)와 함께 선언하거나, `StandardOrders.create("my-mod").register(content)`로 만들어 등록합니다. 선언된 타입은 `StandardOrders.find(schema)`가 찾으며, `move`만 꼭 있어야 합니다. 규칙 세트가 엔진 행동을 줍니다.
- 열거형 `StandardOrder`가 엔진 명령을 가리킵니다: `orders.getType(StandardOrder.MOVE)`, 또는 콘텐츠가 선언하지 않은 명령이면 `null`을 주는 `findType(order)`.
- `OrderType`은 `interruptible`, `queueable`(둘 다 기본값 `true`), `targetKind`(`OrderTargetKind`: `NONE`, `POINT`, `UNIT`, 기본값 `POINT_OR_UNIT`)를 가진 콘텐츠이며, 능력으로는 `energyCost`, `cooldown`, `castRange`, `targets`([2.2.12절](#2212-능력과-에너지))를 가집니다.
- 그 `OrderBehavior`(`MoveBehavior`, `AttackBehavior`, `GatherBehavior`, `BuildBehavior`, ...)는 게임마다 규칙 세트가 등록하거나 `new StandardOrderSystem((game, behaviors) -> behaviors.register(move, new MoveBehavior(16)))`로 등록합니다(도착 거리 16 월드 단위).
- 명령은 `OrderTarget`을 겨냥합니다: `NONE`, `ofPoint`, `ofUnit`, `of(x, y, unit)`. 자주 쓰는 경로에는 `MutableOrderTarget`을 두고, 행동에서는 `OrderContext.getScratchTarget()`을 씁니다.
- 표적은 건설 명령의 건물 타입 같은 콘텐츠 피연산자를 가질 수 있습니다(`of(x, y, unit, operand)`, `ofOperand`, `MutableOrderTarget.setOperand`. `findOperand()`나 `findOperand(UnitType.KIND)`로 읽고, `IssueOrderCommandType`이 싣습니다).
  - 표준 명령 시스템은 현재 명령과 대기 명령마다 피연산자를 가집니다.
  - 행동은 `OrderSystem.findOrderOperand(unit)`으로 읽습니다(가지지 않는 시스템은 `null`).
- `OrderSystem.issue(request, unit, type, target, queued)`는 시스템의 `OrderValidator`(기본값 `StandardOrderValidator`: 표적 종류, 대기 가능, 중단 가능, `ISSUE_ORDER` 요구 조건)를 돌리고 `ActionVerdict`를 돌려줍니다. 대기 명령이 더 남지 않으면 대기 명령(미리 보기 포함)은 `QUEUE_FULL`입니다.
- 커맨드와 컴퓨터 플레이어는 먼저 소유자를 검사하는 `PlayerActions.issueOrder`로 닿습니다.
- 표준 명령 시스템은 검증기가 허락한 명령을 `OrderIssuingEvent`로 묻고, 리스너가 남긴 대로 다시 검사하지 않고 줍니다. 미리 보기는 리스너에게 묻지 않습니다.
- 준 명령은 `OrderIssuedEvent`(내린 명령과 맡긴 명령. 바꾸는 명령은 시작한 뒤)로, 주지 않은 명령은 `OrderRefusedEvent`(검증기, 리스너, `QUEUE_FULL`)로 알립니다. 현재 명령을 수행할 수 없다고 판단한 행동도 명령을 끝내기 전에 같은 방식으로 알립니다.
- `OrderStartedEvent`는 현재 명령이 된 명령을 시작하기 전에 알립니다. 바꾸는 명령, 차례가 온 예약 명령, 대기 명령이 모두 해당합니다.
- `OrderSystem.getQueuedOrders(unit)`은 현재 명령 뒤의 명령을 처음부터 끝까지 읽기 전용 `QueuedOrder`(`getType`, `getTargetX`, `getTargetY`, `findTargetUnit`, `findOperand`)로 읽습니다.
- 행동이나 시스템은 검사 없이 `assignOrder(unit, type, target)`로 유닛을 다음 명령으로 옮기고, `assignOrder(unit, type, target, true)`로 명령을 뒤에 붙입니다.
- `checkAssignment(unit, type, target, queued)`는 명령을 주지 않고 같은 답을 합니다(표준 시스템: 대기 명령이 더 남지 않으면 대기 명령은 `QUEUE_FULL`).
- 게임 자신의 명령 시스템은 `queued`가 있는 형태를 구현하고(없는 형태가 이를 부르며, 없는 형태를 재정의해도 결과는 같아야 함), 주어진 명령을 거부할 때는 `checkAssignment`를 재정의합니다.
- 게임은 `StandardRulesetSettings.Builder.addBehaviors`로 명령 타입과 그 행동을 더하고, `new StandardOrderSystem(behaviors, MyValidator::new)`로 자기 규칙을 검증합니다.

#### 2.3.2 플레이어 행동

`game.getPlayerActions()`(`PlayerActions`)는 플레이어가 하는 일입니다: `issueOrder`, `issueGroupOrder`, `assignOrder`, `train`, `research`, `upgrade`, `build`, `cancelTraining`, `cancelConstruction`, `cancelResearch`, `transform`, `cancelTransformation`, `setRallyPoint`, `surrender`. 각각 한 일의 `ActionVerdict`를 돌려주며, 행동 없이 검사만 하는 `check*` 메서드도 있습니다.

요청:

- 모든 행동은 `ActionRequest`를 받습니다: 플레이어, 행동을 싣는 커맨드 타입(`ActionRequest.ofCommand(player, commandType)`, 엔진 커맨드 타입이 넘기는 것) 또는 커맨드 없음(`actions.getRequest(player)`, 플레이어마다 하나, 컴퓨터 플레이어와 게임 자신의 규칙용), 미리 보기인지(`request.getPreview()`).
- 검사는 미리 보기로 돌고, 미리 보기 요청을 받은 행동은 검사만 합니다.
- 클라이언트는 엔진 클라이언트 행동처럼 커맨드를 제출하기 전에 커맨드 요청의 미리 보기(`ActionRequest.ofCommand(player, commandType).getPreview()`)로 검사하므로, 검사는 커맨드가 실행될 때 받을 판정을 받습니다.
- 플레이어 행동은 플레이어가 행동하는 유닛의 소유자인지 검사하고, 나머지는 시스템이 검사합니다. 명령 검증기는 요청을 받으므로 게임은 커맨드, 컴퓨터 플레이어, 미리 보기를 구별합니다.

생산 행동:

- `train`, `research`, `upgrade`, `cancelTraining`, `cancelConstruction`, `cancelResearch`, `transform`, `cancelTransformation`은 `build`처럼 요청을 생산, 연구, 건설, 변형 시스템에 넘기며(예를 들어 `ProductionSystem.enqueue(request, producer, type, target)`), `check*` 메서드는 그 미리 보기를 넘깁니다. `getTransformationOffers(unit)`는 유닛 타입의 변형 목록입니다.
- 자기 커맨드 검사나 기술과 업그레이드를 따로 취소하는 커맨드처럼 생산 규칙이 커맨드에 따라 다른 게임은 시스템에서 요청을 받는 메서드를 재정의합니다.

집단 명령:

- `issueGroupOrder(request, units, type, target, queued, resolver, state, verdicts)`는 유닛마다 따로 명령합니다: `OrderResolver`가 유닛마다 받을 명령을 고르고(`null`이면 뺌), 명령 시스템이 주며(`OrderSystem.issue(group, unit, type)`), 다시 쓰는 `GroupVerdicts`가 유닛마다 명령과 판정을 가집니다.
- 유닛에 명령하는 동안 `GroupOrder`가 요청, 유닛, 요청된 타입(해석기가 유닛마다 고르기 전), 표적, 대기 여부, 호출자가 집단에 두는 상태(자기 객체나 `null`. `findState(MyGroupState.class)`, `requireState`)를 가집니다.
- 해석기와 명령 시스템은 유닛마다 이를 받습니다. 호출이 돌아오면 비워지고 다시 쓰이므로 참조를 남기지 않습니다.
- 게임 자신의 명령 시스템은 `issue(group, unit, type)`을 재정의해 유닛마다 집단 형태의 명령을 줍니다. 예를 들어 상태에 한 번 계산해 둔 집단 대형의 목적지, 붙은 유닛의 명령, 생산자의 집결 지점, 명령받은 유닛마다의 표시입니다. 기본 구현은 `issue(request, unit, type, target, queued)`처럼 명령을 줍니다.

신뢰된 명령:

- `assignOrder(request, unit, type, target)`는 컴퓨터 플레이어의 명령처럼 게임 자신의 규칙이 고른 명령을 위한 신뢰된 경로입니다: 소유자를 검사하고, 검증기를 건너뛰며, 커맨드가 싣는 요청은 거부합니다.
- `queued`가 있으면(`assignOrder(request, unit, type, target, queued)`) 명령 시스템의 대기열 규칙으로 유닛의 명령 뒤에 붙이며, 대기 명령이 더 남지 않으면 `QUEUE_FULL`입니다. 고른 명령을 대기시키는 컴퓨터 플레이어용입니다.
- 미리 보기는 명령 시스템의 명령 검사를 받습니다(`OrderSystem.checkAssignment(unit, type, target, queued)`).

#### 2.3.3 커맨드

- 모든 플레이어 행동은 고정 id를 가진 `CommandType`의 `CommandRegistry`에 속한 커맨드이며, `CommandSink`로 보내고, 게임의 `Simulation`이 틱 단계 전에 `TickInputs`에서 적용합니다.
- `StandardCommands`는 엔진 커맨드를 id 0부터 10까지 가집니다: `IssueOrderCommandType`, `TrainUnitCommandType`, `ConstructBuildingCommandType`, `CancelProductionCommandType`, `SetRallyPointCommandType`, `ResearchTechCommandType`, `ResearchUpgradeCommandType`, `CancelResearchCommandType`, `SurrenderCommandType`, `TransformUnitCommandType`, `CancelTransformationCommandType`. 플레이어 행동을 거치며, 규칙 세트의 시스템이 실행합니다.
- 모드 자신의 커맨드 타입은 `StandardCommands.FIRST_MOD_ID`(32. id 11부터 31까지는 엔진 몫)부터 id를 받습니다(`StandardCommands.Builder.addCommand`).
- 커맨드는 유닛을 `EntityRef`로(`EntityPool.createRef`, `resolve`: 풀렸거나 다시 쓰인 슬롯의 참조는 아무것도 가리키지 않으며, 커맨드, 열, 해시, 스냅샷은 64비트 값 하나로 싣습니다), 콘텐츠를 정의 안의 인덱스로 가리킵니다.
- 리플레이와 네트워크 턴이 커맨드를 실으므로, id나 인코딩은 새 모드 버전에서만 바꿉니다.
- 받거나 기록된 커맨드는 어느 틱이 실행하기 전에 디코딩됩니다(`CommandRegistry.readCommand`): `read`는 잘못된 페이로드를 `IOException`으로 거부하고 세션은 그 턴을 거부하므로 실행되지 않습니다.
- `execute`는 게임에 더는 없는 것을 가리키는 올바른 커맨드를 무시합니다. `execute`에서 예외를 던지는 커맨드는 게임을 실패시킵니다.

### 2.4 맵과 첫 실행 콘텐츠

목표: 첫 실행부터 저장 폴더에 있는, 모드의 게임에 쓸 맵.

1. 맵을 JSON 파일로 씁니다([2.4.3절](#243-맵-형식)).
2. `src/main/resources/<id>/seed/maps/`에 넣어 배포하고, `load`에서 저장 폴더로 복사합니다([2.4.5절](#245-첫-실행-콘텐츠)).
3. 저장 폴더의 맵을 `MapCatalog`로 읽어 정의의 맵으로 정합니다.

결과: 맵이 `userdata/mods/<id>/maps/`에 있고, 모드의 모든 게임을 그 맵에서 할 수 있습니다.

예제: [`ExampleMaps`](../mods/example/src/main/java/org/fogofwarlabs/sc4j/example/map/ExampleMaps.java), [`crossing.json`](../mods/example/src/main/resources/example/maps/crossing.json).

#### 2.4.1 맵 모델과 격자

- `MapModel`은 맵의 이름, 격자 토폴로지(`getTopology()`, 지형의 타일 격자), 지형, 시작 위치, 미리 놓인 유닛, 콘텐츠 설정, 타입이 있는 확장(`DataKey<T>`: `map.get(StandardMapData.KEY)`)을 가집니다. 모드는 자기 맵 데이터를 자기 키 아래에 둡니다.
- 미리 놓인 자원 용기는 종류와 양을 정하며, 비운 것은 `0`입니다(`new PreplacedUnit(type, slot, x, y, kind, 0)`). 종류가 없으면 게임의 채집 시스템이 그 타입에 주는 것을 가집니다.
- 읽은 맵은 그 맵의 모든 게임이 함께 쓰며 바뀌지 않습니다.
- `GridTopology`는 셀을 월드 평면에 놓습니다: `SquareGridTopology`(정사각 셀)나 `IsometricGridTopology`(마름모 셀, 예를 들어 64×32 월드 단위).
- 월드 위치의 셀, 셀 중심과 모서리, 이웃, 셀 고리(`getRingColumn`, `getRingCount(worldDistance)`)를 줍니다. `CellRange`는 월드 사각형 아래의 셀을 찾습니다.
- 시뮬레이션의 위치는 어디서나 월드 단위이고 모든 셀 변환은 토폴로지를 거치므로, 정사각 맵과 쿼터뷰 맵이 같은 시스템에서 돕니다.

#### 2.4.2 지형

- `TerrainGrid`는 같은 월드 평면의 타일 격자와 더 고운 걷기 격자(`subdivide(walkDivisions)`), 그 위의 계층(`TerrainLayer`)을 가집니다.
  - 타일마다 건설 가능 여부.
  - 걷기 셀마다 높이: 높은 층은 낮은 층에서 보이지 않습니다.
  - 맵이 정한 `MovementLayer`마다 걷기 셀의 통과 여부(땅 위의 지상, 물 위의 해상). 길 찾기가 없는 계층(공중)은 지형을 무시합니다.
- 맵 모델을 만들면 지형이 봉인됩니다. 게임은 실행 중에 자기 사본을 바꾸고(`Game.getTerrain()`, `GameTerrain.setBuildable`/`setPassable`/`setElevation`, 해시와 스냅샷에 들어감), 모든 시스템이 그 사본을 읽습니다.
- 맵은 중립 슬롯을 정하며(`MapModel.Builder.addNeutralSlot`, `getNeutralSlots()`), 설정은 거기에 중립 플레이어를 둡니다.
- 계층에는 키(`TerrainLayerKey`: 격자와 최댓값)가 있습니다. 엔진 계층은 `BUILDABILITY`, `ELEVATION`, `TILE`, `FINAL_TILE`과 이동 계층마다의 통과 여부입니다.
  - `TILE`은 맵 형식이 채운 값을 가집니다: 엔진 맵에서는 행의 타일 코드, 또는 게임의 최종 타일.
  - `FINAL_TILE`은 최종 타일을 저장한 엔진 맵(`terrain.tiles`)의 최종 타일을 가집니다. 다른 맵의 지형에는 이 계층이 없습니다.
  - 모드는 자기 계층을 더합니다(`GameDefinition.Builder.addTerrainLayer`, 크립 등).
- 게임은 셀, 사각형, 셀 집합, 계층 전체를 바꿉니다(`set`, `fill`, `setCells`, `fillLayer`).
- `TerrainChangeListener`(게임의 시스템, 또는 표시용 `addListener`)는 바뀔 때마다 계층과 셀 사각형을 받습니다. 표준 길 찾기(걷기 여유 공간)와 시야는 그 사각형만 다시 계산합니다.
- 해시와 스냅샷은 바뀐 256셀 묶음만 다루므로, 복원은 바뀐 만큼만 듭니다.
- 계층은 게임이 주는 저장소에 있을 수 있습니다(`GameDefinition.Builder.setTerrainStorage(key, (context, grid) -> storage)`, `read(cell)`/`write(cell, value)`를 가진 `TerrainStorage`, 예를 들어 게임 자신의 코드도 쓰는 게임 메모리).
  - 계층은 그 저장소를 읽고 씁니다. 게임은 자기 코드가 쓴 것을 알려(`GameTerrain.reportChange(key, firstColumn, firstRow, lastColumn, lastRow)`) 리스너, 해시, 스냅샷이 다루게 합니다.
  - 그 자체로 게임 상태인 저장소(`isGameState()`)는 지형의 해시와 스냅샷에서 빠집니다.
- 엔진 계층은 모든 맵에서 키가 같으므로, 게임은 이를 자기 저장소에도 둡니다: `TerrainLayerKey.ELEVATION`과 이동 계층의 통과 여부 `TerrainLayerKey.ofPassability(layer)`(이동 계층 콘텐츠 id마다 키 하나, 지형이 그 이동 계층을 가진 모든 맵에서).
- 클라이언트는 게임의 지형을 그립니다(`GameView.getTerrain()`): `TilesetLayer`는 타일 계층의 최종 타일을, `GroundLayer`는 높이와 지상 통과 여부의 색을 그립니다(`TerrainColors.getColorLayers`).
  - 최종 타일은 타일셋(`TileGraphics`)에서 셀 그림의 번호이고 변형과 경계 타일을 포함합니다. 맵이나 게임이 놓고, `TilesetLayer(canvas, view, graphics, tiles, pool)`은 계층 `tiles`의 타일을 그대로 그립니다. 마지막 그림을 넘는 타일은 그리지 않습니다.
  - 엔진 맵 형식을 쓰는 게임은 맵 파일의 최종 타일을 가진 `TerrainLayerKey.FINAL_TILE`을 넘깁니다. 이때 `TILE`은 범례 코드를 가집니다. 자기 맵 형식을 쓰는 게임은 맵 읽기가 최종 타일을 써 넣은 계층을 넘깁니다.
  - `BoundaryTileSelector`는 셀 꼭짓점의 땅으로 최종 타일을 고릅니다. `StandardBoundaryTileSelector`는 `TilesetLegend`에 대한 꼭짓점 규칙입니다(범례 순서, 가장 낮은 땅이 먼저). 편집기나 맵 생성기는 만드는 지형에 타일을 쓰고(`selector.selectTiles(grounds, terrain.addLayer(TerrainLayerKey.FINAL_TILE))`), `JsonMapWriter`가 맵 파일에 저장합니다. 땅을 바꾸는 게임은 `GameTerrain.set`으로 씁니다.
  - 셀이 사각형으로 보이는 곳에서는 그림이 셀의 사각형을 채웁니다. 마름모로 보이는 곳(마름모 셀, 또는 `IsometricProjection`의 사각 셀)에서는 `TileShape.DIAMOND` 그림은 마름모를 둘러싼 사각형에 그리고, `TileShape.SQUARE` 그림은 왼쪽 위 꼭짓점을 마름모의 위 꼭짓점에 두고 마름모를 채우도록 변환해 그립니다.
  - 게임은 `TerrainColors.getColor`와 `getColorLayers`를 덮어써 지형을 자기 방식으로 칠하고 `GameScreen.Builder.setTerrainColors`로 정합니다.
- 둘 다 `TerrainTileCache`로 그리므로 게임 중의 변경이 다음 프레임에 보입니다.

#### 2.4.3 맵 형식

- JSON 파일 하나(`"format": "sc4j-map"`, 버전 1): 이름, 타일셋, `grid`(`shape` `square`나 `isometric`, `cellWidth`, `cellHeight`, `columns`, `rows`, `walkDivisions`), 범례(`passable` 이동 계층, `buildable`, `elevation`)를 가진 한 글자 코드의 지형 행, 중립 슬롯, 시작 위치, 유닛, 자원 용기, 위치, 트리거 변수, 승리 규칙, 트리거(이름으로 정한 조건, 행동, 플레이어 선택자 타입).
- 필드: [`JsonMapLoader`](../sc4j-engine-sim/src/main/java/org/fogofwarlabs/sc4j/engine/map/format/json/JsonMapLoader.java)의 Javadoc.
- 아무도 읽지 않는 필드는 파일의 모든 객체에서 오류이므로, 잘못 쓴 이름은 그 위치와 함께 알려 줍니다.
- `terrain.tiles`(선택)는 코드 옆에 셀마다의 최종 타일을 저장합니다: 격자 행마다 문자열 하나, 열마다 숫자 하나이고 사이에 공백을 둡니다.
  - 규칙은 코드와 범례만 읽고, 숫자는 그림만 고릅니다.
  - 숫자는 맵의 타일셋에서 그림의 번호이며, 팩 타일셋의 그림에서는 `행 * 열 수 + 열`입니다. 손으로 셀을 바꾸려면 그 숫자를 바꿉니다.
  - writer는 열을 맞추고 행마다 한 줄을 씁니다. 모든 행이 한 줄에 들어가면 한 줄에 씁니다. 사각 격자와 쿼터뷰 격자가 같은 모양을 씁니다: 문자열이 격자의 행, 숫자가 열입니다.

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

- 맵은 유닛 타입과 자원 종류를 콘텐츠 id로 가리킵니다(`"type": "my-mod:gold-mine"`).
- 맵은 테이블 초깃값도 바꿀 수 있습니다: `content`(종류, 타입 id, 속성 이름, 값)와 `playerContent`(슬롯별).
- 승리 규칙은 `"victory": "annihilation"`(유닛이 없는 플레이어가 짐)이나 `"elimination"`(건물이 없는 플레이어가 짐)입니다.
- 맵을 `new JsonMapLoader(schema).load(file)`(만들어진 `ContentDefinition`, 또는 타입을 등록한 뒤의 모드 `ContentRegistry`)로 `MapCatalog`에 읽으면, 카탈로그가 맵마다 `MapReference`(이름, 크기, 다이제스트)를 줍니다. 이를 정의의 맵으로 정합니다(`setMaps(catalog)`).
- 승리 규칙과 트리거는 표준 규칙 세트의 트리거 시스템에서 승리 규칙부터 돌거나, 맵의 `StandardMapData`(팩토리의 `context.findMap()`)와 함께 `new StandardTriggerSystem.Builder().addTriggers(data.getTriggers()).build()`에서 돕니다.
- 맵은 로더의 `JsonTriggerTypes`에서 타입 이름으로 트리거 객체를 만듭니다(`JsonTriggerTypes.STANDARD`가 타입과 필드를 나열).
  - `create-units` 행동은 `unitType`과 `location`을 정합니다.
  - `move-location` 행동은 `destination`과 중심을 둘 유닛의 유닛 필터를 정합니다.
  - `set-relation` 행동은 `otherPlayer`와 `relation`(`ally`, `neutral`, `enemy`)을 정합니다.
  - `order-units` 행동은 `order`(명령 타입의 콘텐츠 id)를 정하고, 한 자리를 겨누는 명령이면 `destination`도 정합니다.
  - `set-variable`, `set-resource`, `set-timer`는 `operation`을 받습니다: `set`(기본값), `add`, `subtract`.
  - 플레이어(`player`, `otherPlayer`, `targetPlayer`)는 슬롯 번호, 이름(기본값인 `"current"`, `"all"`, `"allies"`, `"enemies"`, `"neutral"`), 또는 `type`과 그 필드를 가진 객체입니다(`{"type": "team", "team": 1}`).
- `variables`는 트리거가 두는 수를 선언합니다: `name`, `scope`(기본값 `game` 또는 `player`), 시작 값인 `value`. 조건과 행동이 이름으로 가리킵니다.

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

- 모드는 자기 최상위 필드를 절로 더합니다: `new JsonMapSections.Builder().addSection("decorations", reader, writer).build()`를 `JsonMapLoader`와 `JsonMapWriter`에 넘깁니다.
  - reader는 엔진 필드 뒤, 트리거 전에 돌며 트리거의 reader가 그 데이터를 쓸 수 있습니다: 데이터를 `MapModel.Builder.set(DataKey, value)`로 두고 지형을 바꿀 수 있습니다(장식 아래 통행 `TerrainGrid.setPassable`, `setBuildable`).
  - writer는 맵에서 절의 JSON 값을 돌려주고, 뺄 때는 `null`입니다.
- 맵은 `new JsonMapWriter(types, sections).write(map, file)`로 `LocalFile`에 씁니다. `JsonMapLoader`가 같은 맵으로 다시 읽습니다. 승리 규칙은 트리거로 쓰고 콘텐츠 설정은 쓰지 않습니다.
  - 쓰는 범례는 맵을 읽은 범례입니다(`StandardMapData.getLegend()`). 절은 파일을 읽을 때 지형을 다시 바꿉니다.

#### 2.4.4 투영

클라이언트는 월드 평면을 `SquareProjection`(그대로. 쿼터뷰 맵의 마름모는 마름모로 보임)이나 `IsometricProjection`(정사각 맵을 마름모로 돌림. 셀 크기는 맵 토폴로지의 셀 너비)으로 보여 주고, 토폴로지의 모서리로 셀 윤곽을 그립니다.

예제: 예제 클라이언트의 [`ExampleWorld`](../mods/example-client/src/main/java/org/fogofwarlabs/sc4j/exampleclient/client/ExampleWorld.java), 기본 클라이언트의 [`StandardGameWorld`](../sc4j-engine/src/main/java/org/fogofwarlabs/sc4j/engine/app/scene/StandardGameWorld.java).

#### 2.4.5 첫 실행 콘텐츠

새 설치본의 저장 폴더는 비어 있습니다. 맵을 저장 폴더에 두는 모드는 맵을 `<id>/seed/` 아래에 넣어 배포하고, `load`에서 목록의 파일마다 저장 폴더에 그 경로의 파일이 없을 때만 복사합니다.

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

`load`가 이를 부르고 `IOException`을 `ModException`으로 바꿉니다(`ModException.create(exception, "...")`).

- 바뀐 맵은 덮어쓰지 않고, 지운 맵은 다시 생깁니다.
- 그런 다음 모드는 `maps/`의 모든 `*.json`을 파일 이름 순서로 읽고, 잘못된 맵은 경고와 함께 건너뜁니다.
- 새 맵은 고유한 `name`을 받아 `src/main/resources/<id>/seed/maps/`와 목록(`"maps/second-field.json"`)에 들어갑니다.
- 바뀐 시드는 있는 사본을 대신하지 않습니다: 사본을 지우거나 다른 `--storage`로 실행합니다.
- 예제는 맵을 jar에서 읽고, 받은 맵은 맵 폴더에 둡니다(`FolderLobbyMaps`).

### 2.5 클라이언트 화면

목표: 모드의 창에서 화면이 돕니다.

1. `registration.registerClient(factory)`로 첫 화면을 등록합니다.
2. 화면마다 `ClientScene`으로 쓰고, `client.getScenes()`로 화면을 전환합니다.
3. 대화상자, 팝업, HUD는 `client.getLayers()`에 둡니다.

예제 코드: [1.3절](#13-모드의-파일)의 `FirstScene`.

결과: 창 실행이 첫 화면을 열고, `client.requestQuit()`가 실행을 끝냅니다.

게임이 있는 모드는 대신 엔진 기본 클라이언트를 쓸 수 있습니다([2.5.13절](#2513-엔진-기본-클라이언트)).

예제: [예제 클라이언트 패키지](../mods/example-client/src/main/java/org/fogofwarlabs/sc4j/exampleclient/client/)의 자체 클라이언트(`ExampleClientFactory`, `TitleScene`, `WatchScene`).

#### 2.5.1 클라이언트 셸과 씬

- 엔진의 `ClientShell`은 엔진 설정의 크기와 화면 모드로 클라이언트 플랫폼에서 창, 오디오, 입력을 열고, 모드의 `ClientFactory`로 첫 씬을 만들고, `SceneClient`에서 프레임을 돌립니다(`getRun()`, `getLaunchRequest()`, `getPlatform()`, `getDisplay()`, `Canvas`, `AudioMixer`, 커서 표면).
- 화면은 `ClientScene`입니다(`open`, `update`, `draw`, `handleInput`, `close`).
- `client.getScenes().replace(...)`(`SceneSwitcher`)로 전환하고, 팝업, 대화상자, 오버레이는 `client.getLayers()`(`UiLayerStack`)에 두며, 묻지 않고 끝내는 `client.requestQuit()`로 끝냅니다.
- 로딩 화면처럼 잠시 현재 씬을 덮는 씬은 `client.getScenes().cover(scene)`로 덮고 `uncover()`로 걷습니다.
  - 덮은 씬이 현재 씬입니다: 갱신되고, 그려지고, 입력을 받고, 프레임 컨텍스트, 렌더러, 텍스트 입력을 제공합니다.
  - 덮인 씬은 진행 중인 포인터 드래그와 함께 열린 채 남습니다(`findCoveredScene()`).
  - 그동안의 전환(`switchTo`, `replace`, `clearPendingScene`)은 덮인 씬을 바꾸며, 덮인 씬은 `uncover()` 뒤에 다시 현재 씬이 됩니다.
  - 입력을 넘기는 덮은 씬은 `findCoveredScene().handleInput(event)`를 호출합니다.
- 사용자가 창을 닫으면 클라이언트가 씬의 `handleCloseRequest()`를 호출합니다. 기본으로는 클라이언트가 끝납니다. `true`를 돌려주는 씬은 클라이언트를 열어 두고, 플레이어에게 직접 물은 뒤 `client.requestQuit()`를 부릅니다. 닫기 요청마다 다시 호출됩니다.
- 자기 렌더 패스로 그리는 씬은 `findFrameRenderer()`에서 `FrameRenderer`를 돌려줍니다: 캔버스 그리기 전에 창의 대상(`client.getGraphicsDevice()`)에 그리며, 클라이언트는 그 아래에 배경을 그리지 않습니다.
- 한 프레임보다 오래 읽는 씬은 단계 사이에 `client.presentFrame()`을 불러 진행을 보여 줍니다. 음악 같은 스트리밍 소리는 계속 재생됩니다.
- 씬은 보이기 전에 `prepare(LoadingService)`에서 읽습니다: `LoadingTask`를 넣으면 엔진 로딩 씬(`StandardLoadingScene`)이 매 프레임 한 번 진행시키고 진행(`getQueueProgress()`)을 보여 준 뒤 넘깁니다. `open`은 작업이 읽은 것을 쓰고, 준비되지 않은 씬이면 직접 읽습니다. 기본은 아무것도 넣지 않으며, 자기 로딩 씬을 가진 게임은 쓰지 않아도 됩니다.
- 모드의 로딩 씬은 `LoadingScene`을 상속해 화면을 그립니다. 그래픽이 바뀐 뒤처럼 열린 씬을 덮으면(`cover`) 그 씬이 작업을 더 넣지 않을 때까지 준비하고 스스로 걷힙니다. 그래서 씬은 아직 읽어야 할 것만 넣습니다. 하위 클래스는 `findLoadedScene`, `advanceLoading`, `finishLoading`, `cancelLoading` 단계를 바꿀 수 있습니다.
- 자기 그리기 조절이 있는 씬은 갱신에서 `client.skipFrame()`을 부릅니다: 그 프레임은 그리지도, 내보내지도, 속도를 맞추지도 않으며, 다음 프레임은 창 이벤트를 받고 바로 돕니다(마지막 프레임은 항상 그림).
- 다른 스레드에서 끝난 일은 `WorkLane`인 `client.getFrameLane()`으로 프레임 스레드에 돌아옵니다. 그 작업은 프레임의 갱신에서 씬보다 먼저 돌며, 창이 최소화된 동안에도 돕니다. `client.getFrameLane(scope)`은 스코프가 닫히면 기다리던 작업을 버립니다. 프레임 스레드는 이 작업을 기다리지 않습니다.
- `client.captureFrame(file)`은 다음에 그린 프레임을 PNG 파일로 저장합니다. 파일은 다른 스레드에서 쓰며, 저장이 끝나면 future가 그 파일을 줍니다:

```java
LocalFolder screenshots = client.getRun().getContext().getFiles().getStorageFolder().getFolder("screenshots");

client.captureFrame(screenshots.getFreeFile("screenshot.png")).whenCompleteAsync((file, failure) ->
        this.showMessage(failure == null ? "Saved " + file.getName() + "." : "The screenshot was not saved."), client.getFrameLane());
```

- 창 입력은 `client.getDoublePresses()`로 누름을 짝짓고 `client.readInputTime()`으로 시각을 찍습니다(`setInputClock`으로 플랫폼의 틱 시계 같은 다른 시계를 정함).
- 한 버튼을 `setTimeLimit` 밀리초 안에, 가로와 세로로 각각 `setDistanceLimit` 픽셀 안에서 두 번 누르면 두 번 누름(double press)입니다. `client.getDoublePresses().setDistanceLimit(0)`은 같은 픽셀을 요구합니다.
- 클라이언트 전체 입력 처리기(`client.addInputHandler(handler)`, `removeInputHandler`, `InputHandler`)는 더한 순서대로 레이어와 씬보다 먼저 모든 입력 이벤트를 논리 단위의 포인터로 받으며, 지울 때까지 씬 전환을 넘어 남습니다.
  - `true`를 돌려주는 처리기는 이벤트의 경로를 끝냅니다. `false`를 돌려주는 처리기는 입력을 따라가기만 합니다. 예를 들어 클라이언트 전체 단축키나 게임이 기록하는 키 상태에 씁니다.
- 프레임 리스너(`client.addFrameListener(listener)`, `removeFrameListener`, `onFrame(time)`을 가진 `FrameListener`)는 프레임마다 더한 순서대로, 씬 전환과 믹서, 음악 갱신 뒤, 씬 갱신 전에 돌며, 지울 때까지 씬 전환을 넘어 남습니다.

#### 2.5.2 화면 표시와 오디오

- 믹서의 마스터 이득은 소리 음량 곱하기 씬이 정한 페이드입니다(`setAudioFade(fade)`, `0`에서 `1`, 기본값 `1`, 씬 전환 뒤에도 유지). 그래서 씬은 예를 들어 창이 뒤에 있는 동안 `MasterFade`의 계수로 설정을 바꾸지 않고 소리를 줄였다 키웁니다.
- 모드 자신의 버스는 모드가 선언한 음량 설정(퍼센트 `integer`)을 바로, 그리고 설정이 바뀔 때마다 따릅니다(`client.bindVolume(bus, SettingKey.of("voiceVolume", Integer.class))`, `unbindVolume(bus)`).
- 버스는 실행의 게임 내 옵션 같은 다른 값 집합의 음량도, 끄는 동안 소리를 없애는 켜고 끄기 설정과 함께 따를 수 있습니다: `client.bindVolume(bus, new SettingVolume(run.getOptions(), volumeKey, enabledKey))`, 또는 아무 `VolumeSource`. `SettingVolume`은 스위치가 꺼진 동안 `0`, 아니면 퍼센트 음량, 값이 없으면 최대를 줍니다.
- 클라이언트는 닫힐 때 음량을 따르기를 멈춥니다.
- `ClientDisplay`는 창(`getWindow()`)을 주고 화면 모드, 창 크기, 수직 동기화, 메뉴와 게임의 프레임 한도를 바꿉니다(`setDisplayMode`, `setWindowSize`, `setVsync`, `setFrameLimit(FrameContext, limit)`).
- 이것들과 인터페이스 배율, 음량, 두 번 누름 간격은 엔진 설정이며 바뀌는 즉시 적용됩니다([2.11.4절](#2114-엔진-설정)).
- 적용되는 프레임 한도는 현재 씬의 `getFrameContext()`의 것입니다(기본값 `MENU`, 게임이나 리플레이 씬은 `GAME`).
- 모드나 씬은 저장된 설정을 바꾸지 않고 화면 모드, 수직 동기화, 프레임 한도를 덮어씁니다(`setDisplayModeOverride`, `setVsyncOverride`, `setFrameLimitOverride`. `null`이면 풂. `getAppliedDisplayMode`, `getAppliedVsync`, `getAppliedFrameLimit`).

#### 2.5.3 프레임 프로파일

- 클라이언트는 프레임을 `Profile` 하나로 잽니다(패키지 `engine.profile`, `SceneClient.getProfile()`): 엔진 구간 `events`, `update`(페이서의 `ticks`와 롤백 타임라인의 `capture`, `restore`, `resimulation` 포함), `draw`, `present`, `pace`.
- 모드는 시작할 때 엔진 구간 아래에 자기 구간을 한 번 더하고(`profile.addSection("world", client.getDrawSection())`), 그 일을 `finally` 블록 안의 `begin()`/`end()`로 감쌉니다. `ProfileSource`는 다른 곳에서 잰 시간이나 상태를 더합니다.
- 게임이 도는 동안(`startSession()`부터 `endSession()`까지) 프로파일은 10초마다 `PROFILE` 블록을, 끝에 `SESSION PROFILE` 블록을 로그에 남깁니다: 프레임당 시간 표(ms, 평균, 95번째 백분위, 최댓값), 그다음 카운터, 가장 나쁜 프레임, 각 `ProfileSource`의 설명 줄(이름 `getName()` 아래. 설명은 여러 줄일 수 있음).
- `/perf`는 마지막 보고서를 보여 줍니다.
- `SessionProfile(profile, parent)`는 게임 세션 하나를 잽니다: `start(session, pacer)`는 페이서의 `PacerProfile`, 네트워크 세션용 `SessionProfileSource`, 타임라인에서 도는 세션(`SessionStatus.findTimelineCosts()`)용 `TimelineProfileSource`를 붙이고, 진행 중인 세션이 없으면 프로파일의 세션을 시작합니다. `end()`는 세션의 보고서를 남기고 이들을 뗍니다.
- `network-test` 태스크 같은 헤드리스 루프는 자기 `Profile`로 게임을 잽니다: 한 번 돌 때마다 `beginFrame()`/`endFrame()`을 부르고, 틱은 `getPacerProfile().runTick(...)`으로 돌립니다.

#### 2.5.4 UI 툴킷: 위젯과 레이어

위젯:

- 툴킷은 먼저 코드로 만듭니다. 위젯 기반은 하나입니다: `Widget`(id, 이름, 경계, 표시, 사용 가능, 호버, 누름, 포커스, 텍스트, 정렬, 단축키, 기본과 취소 표시)과 `Layout`(`GridLayout`, `LinearLayout`, 또는 자체 경계)을 가진 `Container`.
- 컨트롤: `Panel`, `Label`, `Button`(누를 때 실행, 선택, 고정, 사용 불가, 아이콘), `CheckBox`, `ListBox`, `TableBox`, `ComboBox`, `TextInput`, `ScrollBar`, `Slider`, `TabBar`, `TabPane`, `ScrollPane`, `KeyCaptureField`. `ui.model`의 모델 위에서 동작합니다.
- `ListBox`(글)와 `TableBox`(열, 선택적 머리글)는 `ListWidget`이며 같은 규칙을 따릅니다: 누르기나 키가 선택한 행을 바꾸면 `onChanged`, 이미 선택된 행을 두 번 누르면 `onActivated`. 빈 곳과 머리글은 둘 다 일으키지 않고, Enter는 기본 위젯의 몫입니다. 위젯은 입력을 처리하는 동안 `getModifiers()`와 함께 `UiLayer.isDoublePress()`를 읽습니다.
- `Slider`는 최솟값과 최댓값 사이의 정수를 간격 단위로 가집니다(`setRange`, `setStep`). `TabBar`는 탭 하나를 고르고, `TabPane`은 막대 아래에 고른 탭의 페이지를 보여 줍니다(`addTab`). `ScrollPane`은 내용을 스크롤하고(`getContent`, `setContentHeight`, `setStep`) 자식이 거는 클립을 자기 경계 안에 두며, 포커스를 받은 내용 위젯이 보이게 스크롤합니다. `KeyCaptureField`는 누르기나 Enter 뒤에 기다리다가 다음 키 누름을 수정 키와 함께 자기 키로 받습니다(`findCapturedKey`). Escape는 기다림을 멈추고 Backspace는 키를 지웁니다.
- 모양은 다른 컨트롤처럼 스타일 키입니다: `Slider.SKIN`, `Slider.THUMB_WIDTH`, `Slider.TRACK_HEIGHT`, `TabBar.SKIN`, `TabBar.STYLE`, `TabPane.BAR_HEIGHT`, `ScrollPane.BAR_WIDTH`, `KeyCaptureField.SKIN`, `KeyCaptureField.TEXT_INSET`.
- 위젯에는 이 코드 API만 있으며 대화상자 파일을 모릅니다.
- 코드로 만들기: `UiLayer layer = new UiLayer("menu", theme, false)`, 위젯을 `setBounds`, `setId`/`setName`, `setText`, `setDefault`/`setCancel`/`setHotkey`로 정해 더한 뒤 처리기를 바인딩합니다(엔진: `GameFileListScene`, `WaitingDialog`, 그리고 `MenuLayerBuilder`를 쓰는 기본 씬).

레이어:

- `UiLayer`는 위젯 트리의 뿌리입니다(대화상자, 팝업, HUD): 포인터, 포커스, Tab, Enter, Escape, 단축키. 배치는 `FIXED`, `CENTERED`, `FILL`입니다.
- `UiLayerStack`은 겹침과 모달의 유일한 자리이며 드래그의 `PointerCapture`를 가집니다: 모달 레이어는 모든 입력을 받고, 클라이언트는 레이어를 씬 위에 그리고 입력을 먼저 레이어에 보냅니다.
- 드래그는 포인터를 사각형 안에 둘 수 있습니다(`PointerDrag.findClip()`, 기본은 없음). 캡처가 그런 드래그를 가진 동안 `SceneClient`는 그 사각형을 창의 포인터 클립으로 정합니다. 드래그 전이나 드래그 중에 창에 정한 클립은 계속 지켜집니다: 드래그의 사각형은 그 클립 안으로 잘리고(둘이 겹치지 않으면 창의 클립만 남습니다), 드래그가 끝나면 그 클립이 돌아옵니다. 엔진의 선택 상자는 포인터를 월드 화면 안에, 엔진 미니맵의 드래그는 맵 영역 안에 둡니다.
- 레이어는 자기 좌표 공간에 있을 수 있습니다(`layer.setSpace(space)`, 씬의 렌더러가 창에 늘려 그리는 고정 크기 합성 대상의 `ScaledUiSpace` 같은 `UiSpace`, `setPlacement(left, top, scaleX, scaleY)`).
  - 스택은 레이어를 그 공간의 크기에 놓고, 포인터를 공간으로 옮기고, 순서와 모달을 유지합니다.
  - 씬의 렌더러는 `client.getLayers().draw(canvas, space)`로 레이어를 자기 대상에 그립니다.
- 레이어의 입력을 자기 절차로 돌리는 게임은 `UiLayer`를 상속해 `handleInput(event)`(와 아래의 `handleHeldMove(event)`)를 재정의합니다.
  - 스택은 경로가 레이어에 주는 이벤트를 레이어 공간의 포인터로 넘깁니다.
  - 레이어는 protected `pressAt(x, y)`, `press(widget, x, y)`, `drag(x, y)`, `release(x, y)`로 위젯을 직접 누르고, 끌고, 놓습니다. `cancelPress()`는 어디서든 누름을 끝냅니다.

누름과 호버:

- 왼쪽 누름은 포인터 아래에서 보이는 가장 위의 위젯 중 단단하거나(`isSolid()`) 사용 가능할 때 누름을 받는 위젯에 가며, 그 위젯이 사용 가능하고 누름을 받을 때 갑니다(`findWidgetAt(x, y)`, 열린 목록이 먼저). 그래서 단단한 위젯은 사용 불가거나 누름을 받지 않아도 아래 위젯으로 가는 누름을 막습니다.
- 누름은 항상 그 위젯에서 끝납니다: 놓음은 어디서든 그 위젯에 닿고(`onReleased(x, y, inside)`, `inside`는 그 자리의 누름이 그 위젯에 갈 때이며 위젯이 아직 누름을 가진 동안 검사), 위젯 위에서 놓을 때만 실행됩니다.
- 레이어가 놓음 없이 버린 누름은 취소입니다(위젯의 `onPressCancelled()`): `cancelPress()`, 레이어의 새 누름이나 놓음을 잃은 뒤 스택의 다른 곳에서의 왼쪽 누름, 위젯 숨김이나 제거, 레이어가 스택을 떠남, HUD 닫힘.
- 레이어는 `findHoverAt(x, y)`가 찾은 것에 호버합니다(기본은 누름이 갈 위젯. 게임의 레이어는 사용 불가 위젯에 호버할 수 있음). `setHoveringWhilePressed(true)`이면 누름을 쥔 동안에도 호버가 포인터를 따릅니다.
- 레이어가 누름을 쥔 동안 포인터 이동의 행선은 이동 경로가 정합니다(`setMoveRouting`):
  - `PRESS_HOLDER`(기본값)는 누름을 쥔 위젯에 줍니다;
  - `HOVER_UNDER_POINTER`는 누름, 그 드래그, 놓음을 쥔 위젯에 두고 호버는 포인터 아래의 레이어로 넘깁니다.
  - 쥔 위젯은 그 이동을 `handleHeldMove(event)`에서 받으며, 자기 입력 절차를 가진 레이어가 이를 재정의합니다.

#### 2.5.5 텍스트 입력과 파일 놓기

- 텍스트 입력, 놓은 파일, 놓은 폴더는 `SceneClient`를 거쳐 씬에 닿으므로 게임은 호스트 창을 건드리지 않습니다.
- 클라이언트는 창의 입력기(IME) 조합을 받아 키처럼 보냅니다: 텍스트를 받는 맨 위 레이어(`UiLayer.isTakingText()`: 포커스된 위젯이 텍스트 입력, `Widget.isTextInput()`)로, 없으면 텍스트를 받는 씬(`ClientScene.isTakingText()`)으로.
- 입력기는 그중 하나가 텍스트를 받는 동안만 켜고, 아무도 보여 주지 않는 조합은 취소합니다.
- 이벤트는 `COMPOSITION_CHANGED`(`findComposition()`: 조합 중인 텍스트와 커서), `COMPOSITION_COMMITTED`(`getText()`), `COMPOSITION_CANCELLED`이며, 위젯은 `handleCompositionChanged`, `handleCompositionCommitted`, `handleCompositionCancelled`에서 받습니다.
- `TextInput`과 `Console`은 조합을 커서 자리에 보여 주고 확정된 텍스트를 넣습니다.
- 둘 다 `TextEditModel`(`ui.model`) 모델로 편집합니다: Left, Right, Home, End는 커서를 옮기고 Shift와 함께면 선택을 넓히며, Ctrl+A, X, C, V, Z와 Ctrl+Shift+Z는 전체 선택, 잘라내기, 복사, 붙여넣기, 실행 취소, 다시 실행입니다(`TextEditOperation`).
- `TextInput`에서는 누르면 커서가 놓이고, 드래그하면 선택되고, 더블 클릭하면 단어가 선택됩니다. 칸보다 넓은 텍스트는 커서를 따라 스크롤됩니다(`getScroll()`). 자기 스킨은 `getSelectionStart()`와 `getSelectionEnd()`를 읽습니다.
- 클립보드는 레이어에서 옵니다(`UiLayer.getClipboard()`): `SceneClient`의 스택은 여는 레이어마다 창의 클립보드를 줍니다. 테스트는 자기 `TextClipboard`를 `new UiLayerStack(clipboard)`나 `layer.setClipboard(clipboard)`에 넘깁니다.
- 놓기(포인터 위치의 `FILES_DROPPED`: `LocalFile`의 `getFiles()`, `LocalFolder`의 `getFolders()`)는 누름이 갈 곳으로 갑니다: 포인터 아래의 위젯(`handleFilesDropped(files, folders)`), 없으면 씬. 사용자가 놓은 것은 실행이 끝날 때까지 모드가 읽을 수 있습니다.
- 키 이벤트는 플레이어의 자판 배열에서 그 키가 입력하는 문자를 가집니다(`getKeyCharacter()`).
- 테스트는 헤드리스 창의 `HeadlessTextInputMethod`(`compose`, `commit`, `cancel`)로 조합을 만듭니다.

#### 2.5.6 동작과 옵션 폼

동작:

- 레이어마다 `LayerController`(`layer.getController()`)가 있으며, 코드로 만든 레이어와 파일로 만든 레이어에서 같습니다.
- `bind(widget)`, `bind(id)`, `bind(name)`(타입 지정: `bind(id, ComboBox.class)`), `bindAll()`은 `onActivated`, `onChanged`(사용자가 바꾼 값: 체크 상자, 목록, 표, 콤보 상자, 스크롤 막대, 슬라이더, 탭 막대, 스크롤 창, 텍스트 입력, 키 입력 칸), `onHovered` 처리기를 가진 바인딩을 돌려줍니다. `onCancelled`는 취소 위젯이 없을 때의 Escape를 받습니다. 둘 다 없는 레이어는 모달이 아니면 Escape를 아래 레이어에 넘깁니다.
- `get(id, Button.class)`와 `get(name, Button.class)`는 타입이 정해진 접근을 줍니다.
- 위젯 바인딩은 위젯이 레이어를 떠나면 끝납니다.
- `replaceWidget`은 바뀌는 트리가 떠나고 대신하는 트리가 들어오는 것입니다: 바뀌는 트리의 위젯 바인딩은 끝나고, id와 이름 바인딩은 대신하는 위젯에 남습니다.
- 위젯은 레이어에 들어오고 떠날 때 호출됩니다(`onAttached(layer)`는 부모 먼저, `onDetached(layer)`는 자식 먼저). 그래서 자기 처리기를 바인딩하는 위젯은 `onAttached`에서 바인딩하며, 다시 들어올 때마다 다시 동작합니다.

옵션 폼:

- `SettingsForm`(`manifest.settings.form`)은 런처의 실행 전 폼과 게임 내 옵션이 함께 쓰는 설정 스키마의 헤드리스 폼 모델입니다: 설정마다 검증된 `FormField` 하나를 두며, 저장된 값이나 타입이 있는 값으로 만들고(`SettingsForm.create(values)`, 일부 설정만이면 `create(values, keys)`), `applyTo(values)`로 바뀐 설정만 되돌려 넣습니다.
- `SettingsFormPanel`(`engine.app.form`)은 이를 툴킷으로 보여 줍니다: 설정마다 라벨과 `FieldViewRegistry`의 뷰를 가진 행, 그리고 문제 행.
  - `createStandard()`: 텍스트 타입 설정은 텍스트 입력, 체크 상자, 옵션 라벨의 콤보 상자, 입력이 있는 목록, 키 바인딩마다 행동 라벨과 `KeyCaptureField`가 있는 행.
  - 게임 자신의 뷰는 `register(SettingType, FieldViewFactory)`와 `register(SettingKey<?>, FieldViewFactory)`이며, 팩토리는 필드, 표시 언어, 변경 콜백을 받습니다. 찾기는 `findView(key)`.
  - 문제 행은 `SettingDefinition.describeProblem(problem, language)`를 보여 주며, 런처의 폼과 같은 글입니다.
- 뷰는 패널이 레이어에 들어올 때 바인딩하고, 편집마다 필드에 넘기며, `readValue()`는 위젯이 보여 주는 값을 읽습니다. `ChoiceFieldView.ofValues`는 제시한 값을 대화상자 파일의 콤보 상자에 보여 줍니다.
- 자기 위젯을 가진 대화상자는 폼을 `SettingsFormBinding`에 둡니다: `attachChoice(controller, box, key, values, names)`는 필드를 대화상자의 콤보 상자에, `attachSlider(controller, slider, key)`는 정수 필드를 대화상자의 슬라이더에 보여 주고(제시한 값 위라면 `attachSlider(controller, slider, key, values)`, `SliderFieldView`), `apply(values)`는 모든 뷰를 읽어 폼을 적용합니다.
- 기본 옵션 팝업(`StandardOptionsPopup`)은 모드의 게임 내 옵션(`ModRun.getOptions()`)을 스키마 순서로 보이는 `SettingsFormPanel`, 그 뒤에 매니페스트가 `engineSettings`에 나열한 엔진 설정을 런처의 폼과 같게(기본은 없음) 보이는 `SettingsFormPanel`을 `ScrollPane` 안에 둡니다. 패널의 상자는 `StandardOptionsPopup.FORM_STYLE`이며 기본은 없음.
- 탭이나 다른 배치가 필요한 게임은 이 위젯과 `SettingsFormBinding`으로 자기 창을 코드로 씁니다.

#### 2.5.7 대화상자 파일과 컨트롤 종류

대화상자 파일:

- 대화상자 파일은 같은 위젯 위의 선택 사항입니다. 팩은 이를 원본 파일로 나열합니다(`files`, 예를 들어 `dialogs/<id>`).
- `DialogFormatRegistry`(`createStandard()`: 엔진의 `JsonDialogFormat`, `.json`)는 파일 이름 접미사가 고른 형식(가장 긴 접미사가 이김)이나 형식 이름으로 파일을 읽습니다.
- 컨트롤 종류는 `ControlKindRegistry`로 찾습니다(`createStandard()`: `ControlKinds.PANEL`, `LABEL`, `BUTTON`, `CHECK_BOX`, `OPTION_BUTTON`, `LIST_BOX`, `COMBO_BOX`, `TEXT_INPUT`, `SCROLL_BAR`).
- `new DialogBuilder([pictures])`나 `new DialogBuilder(context, factories, pictures)` 뒤의 `.build(definition, theme, modal)`이나 `fill(layer, definition)`은 위젯을 그 코드 API로 정합니다.
- JSON 컨트롤은 `kind`, 경계, 선택 `id`, `name`, `text`, `align`, `properties`, `children`을 가집니다.
- `properties`는 타입이 있습니다(`ControlProperties`): 모든 종류에 `hotkey` "s", `default`, `cancel`, `hidden`, `disabled`, 버튼에 `selected`, 옵션 버튼에 `group`, 텍스트 입력에 `maximumLength`, 패널에 `image`. 종류가 선언하지 않은 속성은 오류입니다.

게임의 컨트롤 종류:

- 속성을 `ControlProperty` 상수로 선언한 뒤(`ofBoolean`, `ofInt`, `ofText`, `ofCharacter`, 또는 `of(name, type, codec)`), `new ControlKind("animation", List.of(SEQUENCE), (definition, builder) -> new AnimationWidget(definition.get(SEQUENCE, "")))`와 `kinds.register(kind)`.
- 팩토리는 종류 자신의 속성을 읽고, 빌더는 나머지를 적용합니다.
- 게임 자신의 복합 컨트롤처럼 `TextWidget`이나 `Container`가 아니면서 텍스트와 자식을 가진 컨트롤은 이를 직접 받는 팩토리 클래스를 씁니다: `appliesText()`(텍스트, 정렬, 단축키, 기본과 취소 표시)와 `buildsChildren()`(자식을 직접 만듦, 예를 들어 `builder.buildWidget(child)`).
- 위젯이 자기 표시나 사용 가능 표시를 따르는 팩토리는 `appliesState()`에서 `true`를 돌려주며, 빌더는 `hidden`과 `disabled` 속성을 팩토리에 맡깁니다.
- 대화상자 파일을 읽는 데이터 모듈용으로 위젯 없는 컨트롤 종류는 이름과 속성만 가진 상수로 선언합니다(`new ControlKind("animation", List.of(SEQUENCE))`).
  - 클라이언트는 시작할 때 `WidgetFactoryRegistry`에 팩토리를 묶고(`factories.bind(kind, factory)`, 엔진 종류의 팩토리도 바꿈) 컨텍스트와 함께 `new DialogBuilder(context, factories, pictures)`에 넘깁니다.
  - 팩토리는 `builder.requireContext(GameClient.class)`로 컨텍스트를 읽습니다(선택 컨텍스트는 `findContext`).
  - 팩토리가 없는 종류의 컨트롤을 만들면 `IllegalStateException`으로 실패합니다.
- 게임의 대화상자 형식은 `DialogFormat`(`getName`, `getFileSuffix`, `read(file, name, kinds)`)을 구현하고, `new ControlDefinition.Builder(kind)`로 `ControlDefinition`을 만들며(`setId`, `setName`, `setBounds`, `setText`, `set(property, value)`, `addChild`. 덮어쓰기에는 `toBuilder()`), `formats.register(format)`로 등록합니다.

#### 2.5.8 테마와 HUD

모습:

- 모습은 데이터입니다: `Theme`은 `StyleKey`별 값(글꼴, 색, 크기, 상자, `ButtonStyle`, 위젯 클래스마다의 `WidgetSkin`)을 가지며, 테마가 정하지 않은 키는 엔진의 수수한 모습을 줍니다.
- 스킨은 얇은 테두리와 선을 `FieldSkinUtils.drawFrame`과 `drawLine`으로 그립니다: 온전한 픽셀 위에 놓이고, 표면이 축소되어도 적어도 한 픽셀 두께를 유지합니다. `Canvas.drawRectangle`은 정확한 사각형을 그립니다.
- 게임 자신의 모습은 위젯 하위 클래스가 아니라 테마와 스킨입니다.
- `ThemeTable`은 진영마다 테마를 고릅니다.
- 콘텐츠 그림은 `IconCatalog`(`IconKind`, `HudIcons`)에 있으며, 진영의 테마는 용량 아이콘 같은 그 진영의 아이콘을 가집니다.
- 목록 행은 테마의 `Widget.ROW_HEIGHT`(없으면 글꼴의 줄 높이)를, 대기열 영역은 테마의 `HudStyles.QUEUE_PANEL_WIDTH`를 씁니다.
- `Tooltip`은 줄들을 앵커 옆 상자에 그립니다(`draw(canvas, theme, left, top, bottom)`): 위에, 위가 안 되면 아래에, 화면 안으로 밀어서. 모양은 `Tooltip.STYLE`, `Tooltip.PADDING`, `Tooltip.GAP`, `Tooltip.MAXIMUM_WIDTH`(더 넓은 줄은 줄 바꿈, 기본은 없음)입니다. `addLine(text, color)`는 글이나 `StyledText`를 더합니다. 줄 바꿈 문자는 새 줄을 시작하고, 각 줄의 높이는 `Font.getLineHeight(text)`가 정합니다. 하위 클래스는 `drawRow`를 재정의할 수 있습니다. 언제, 몇 개를 띄울지는 툴팁을 그리는 코드가 정합니다.
- `StyledText`는 자기 색을 가진 조각이 섞인 줄입니다(`new StyledText.Builder().append(name, color).append(text).build()`, `StyledText.of(text)`). `draw(canvas, font, x, y, color)`는 나머지 글을 줄 색으로, 모든 조각을 줄 색의 알파로 그립니다. 색 코드는 각 부분 안에서 동작합니다.

HUD 역할:

- HUD에는 역할이 있고, 각 역할은 계약입니다(`getWidget()`을 가진 `HudPart`): `ResourceDisplay`, `MinimapDisplay`(맵의 표적 선택기이기도 함), `SelectionDisplay`, `CommandDisplay`, `QueueDisplay`, `ReplayControls`, `MessageDisplay`(메시지 줄과 상태 줄), 그리고 콘솔 판.
- 기본으로 엔진 위젯이 채웁니다: `ResourceBar`, `Minimap`, `SelectionPanel`, `CommandCard`, `ProductionQueuePanel`, `ReplayPanel`, `Console` 위의 `MessagePanel`, `ConsolePlate`.
- 게임은 역할에 자기 위젯을 두거나(`hud.setMinimapDisplay(part)`, `setResourceDisplay`, `setSelectionDisplay`, `setCommandDisplay`, `setQueueDisplay`, `setReplayControls`, `setMessageDisplay`, `setConsolePlate`. 역할은 비워 둘 수 있음) 자기 HUD를 위해 `HudLayer`를 상속합니다.
- `HudLayout`은 역할을 채운 것을 무엇이든 놓습니다(기본값 `StandardHudLayout`). HUD는 역할을 정해진 순서로 그리고, 바꾼 부분을 닫고, 닫힐 때 모든 부분을 닫습니다.
- `StandardHudLayout`은 자원 표시가 있을 때만 위 막대를, 콘솔 부분(판, 미니맵, 선택, 명령, 대기열 영역 부분)이 있을 때만 콘솔을 가립니다. 게임 자신의 배치는 `StandardHudLayout.placeSelection(hud, left, top, width, height, gap)`으로 선택 표시와 대기열 영역을 나란히 놓습니다.
- 대기열 영역은 HUD에 리플레이 컨트롤이 없는 동안 대기열 표시를 담습니다. `StandardHudLayout`은 리플레이 컨트롤을 그 위에 놓습니다.

HUD 영역:

- 게임 자신의 렌더러가 그리는 부분은 위젯으로 `HudArea`를 가집니다: HUD는 이를 다른 위젯처럼 놓고, 찾고, 입력을 보내고, 그 위의 누름을 월드로 보내지 않지만, 거기에 아무것도 그리지 않습니다.
- 게임의 렌더러는 화면의 배치 단계(`screen.layOut(width, height)`) 뒤에 영역의 경계(`getLeft`, `getTop`, `getWidth`, `getHeight`, `isShown`)에 그 부분을 그리고, 그 위의 포인터 이벤트를 자기 입력 경로에서 받습니다.
- 영역은 히트 모양이 받는 곳에서 포인터를 받습니다: `HudHitShape`을 가진 `new HudArea(shape)`, 영역 기준 점의 `contains(area, x, y)`(경계 밖일 수 있음). 기본값은 `HudHitShape.RECTANGLE`입니다.
  - 포인터는 거기서만 HUD 위에 있다고 세므로, 투명한 부분이 있거나 띠 위로 솟은 그림은 모양대로 맞습니다.
- 누름에 반응하는 부분은 영역에 `HudPressHandler`를 줍니다(`new HudArea(shape, handler)`). 처리기는 영역 위의 왼쪽 누름을 받습니다(`onPressed`, `onDragged`, `onReleased(area, x, y, inside)`, `onPressCancelled`. `true`를 돌려주면 HUD의 `LayerController`에 실행을 알림).
- `new HudArea(shape, handler, false)`는 단단하지 않습니다: 처리기가 돌리는 왼쪽 누름만 받고 다른 버튼은 입력 경로의 나머지에 맡깁니다.
  - 엔진의 커서 결정기와 표적 선택기는 여전히 그 점을 HUD 위로 셉니다. 다른 버튼이 영역 아래의 월드에 닿는 게임은 자기 표적 선택기로 고릅니다.
  - 그 위의 단단한 영역은 누름을 막습니다.
- 화면 위에 모달 레이어를 여는 게임은 놓음이 모달 레이어로 가므로 먼저 HUD의 누름을 취소합니다(`hud.cancelPress()`).

HUD 위젯:

- HUD 위젯(`ResourceBar`, `Minimap`, `SelectionPanel`, `CommandCard`, `ProductionQueuePanel`, `ReplayPanel`, `WaitingDialog`)은 `HudStyles` 키를 읽습니다. 그 버튼은 툴킷 버튼이며, 버튼을 다시 만드는 패널은 레이어의 `LayerController`로 바인딩합니다.
- `SelectionPanel`, `ResourceBar`, `Minimap`의 내용 그리기는 그 `SKIN` 키 아래의 `WidgetSkin`이므로, 게임은 자기 초상화나 미니맵 지형을 테마에서 그립니다.
- 커맨드 카드 단축키는 `CommandHotkeys`에서 옵니다(유닛 타입, 기술, 업그레이드의 `setHotkey(type, hotkey)`, `setRallyHotkey`, `setCancelHotkey`, 게임의 키 바인딩에서).
- 미니맵 핑 수와 프레임 간격은 생성자 값입니다.
- 엔진 `Minimap`은 지형의 바뀜을 따라갑니다. 게임은 `MinimapOverlay`로 맵 영역의 유닛과 핑 위에 덧그립니다(`minimap.addOverlay(overlay)`, `removeOverlay`). `worldToMinimapX`, `worldToMinimapY`, `outlineOnMinimap`이 월드 위치를 바꿉니다. 게임 자신의 `Minimap.SKIN`은 덧그림이 들어갈 자리에서 `minimap.drawOverlays(canvas, theme)`를 부릅니다.
- 엔진 `CommandCard`는 아이콘을 명령 발행자 플레이어의 팀 색으로 그립니다.
- 핑은 종류(`MinimapDisplay.addPing(x, y, kind)`. 엔진의 `MinimapPingKind.ALERT`나 게임 자신의 `MinimapPingKind.of(name, color)` 상수, 동일성으로 비교)나 플레이어 색(`addPing(x, y, player)`)을 가집니다. 엔진 `Minimap`은 종류를 그 색으로 그리고, 게임 자신의 미니맵 표시는 종류마다 자기 방식으로 보여 줍니다.

#### 2.5.9 커맨드 버튼과 단축키

커맨드 버튼:

- `new CommandButton.Builder(label, action)`에 `setDescription(styledText)`(버튼 툴팁이 비용 아래에 보여 주는 `StyledText` 한 줄), `setHotkey(hotkey)`, `setIcon(lookup)`, `setCell(column, row)`, `setEnabled(false)`를 정한 뒤 `build()`.
- `CommandDisplay`는 버튼을 격자로 보여 줍니다(`setGrid(columns, rows)`): 셀을 가진 버튼은 그 자리에 보이므로 카드에 빈칸이 있을 수 있고, 나머지는 빈 셀을 행 순서로 차지합니다.
- `setButtons`는 맞지 않는 버튼(한 셀에 둘, 격자 밖의 셀, 셀보다 많은 버튼)을 거부하며, 모두 더는 맞지 않는 격자는 버튼을 모두 버립니다.
- `CommandDisplay.findCells(buttons, columns, rows)`는 이 규칙으로 버튼마다의 셀(행 곱하기 열 수 더하기 열)을 주고, 맞지 않으면 `null`을 줍니다. 게임 자신의 `CommandDisplay`에 씁니다.
- 사용 불가 버튼은 사용 불가로 보이며, 단축키를 묶지 않고 실행되지 않습니다.

단축키:

- `Hotkey`는 물리 키(`Hotkey.of(Key.Q, modifiers)`, 어느 배열에서나 같은 키)나 문자(`Hotkey.ofCharacter('q', modifiers)`, 플레이어의 배열에서 그 문자를 입력하는 키, 대소문자 무관)입니다.
- `isKeyOf(event)`는 키 이벤트와 맞추고, `KeyBindingTable.bind(hotkey, action, repeatable)`는 묶습니다.
- 모드의 키 바인딩 설정은 `KeyStrokeUtils`(`engine.app`)로 단축키에 대응합니다: `toHotkey(stroke)`는 이름 있는 키를 `Key`로, 문자 키 입력을 문자 단축키로 바꾸고, `toKeyStroke(hotkey)`는 거꾸로 바꾸며, `findHotkey(bindings, action)`는 행동의 단축키를 읽습니다.
- 게임 화면의 커맨드 키는 Control, Alt, Super만 비교하므로(`StandardCommandIssuer.COMPARED_MODIFIERS`) Shift는 단축키의 커맨드를 대기시킵니다.
- 엔진 카드 공급원은 카드의 앞 버튼이 그 키들의 비교로 같은 키를 묶었으면 버튼을 단축키 없이 보여 줍니다(문자는 US 배열에서 그 문자를 입력하는 키로 비교).
- 슬래시 명령과 키 바인딩: `ConsoleCommandRegistry`, `KeyBindingTable`.
- `ConsoleCommandRegistry.register(command)`는 명령을 더하거나 같은 이름의 명령을 바꿉니다. `unregister(command)`는 그 명령만 지웁니다(다른 명령이 바꾼 뒤에는 `false`). 그래서 레지스트리 하나가 명령이 오가는 화면들보다 오래 살 수 있습니다.
- 엔진 `Console`은 그리지 않는 모델 둘을 묶습니다: `MessageLog`(최근 메시지 줄과 그 나이)와 `CommandLine`(`TextEditModel`에 든 입력한 줄, `getEditor()`. Enter로 제출). `Console`은 둘을 그리고, 제출한 슬래시 줄은 레지스트리에서 돌리고, 나머지 줄은 채팅 처리기에 넘깁니다.
- `new Console(registry, chat, maximumLines, clipboard)`는 입력한 줄의 클립보드를 받습니다. 씬에서는 `client.getLayers().getClipboard()`입니다. `MessageLog`를 받는 생성자는 줄의 최대 길이(코드 포인트)도 받습니다.
- 메시지 줄은 쓴 사람을 팀 색으로 보여 주는 채팅 줄처럼 `StyledText`일 수 있습니다: `Console.addLine`, `MessageLog.addLine`, `MessageDisplay.addMessage`, `SessionScene.addMessage`, `ChatLogBox.addLine`은 `StyledText`나 그냥 `String`을 받습니다.

#### 2.5.10 게임 보여 주기

세션:

- `SessionFactory.createLocal`, `createReplay`, `createNetwork`는 게임 자신의 `SimulationDriver`를 감싸는 경우도 포함해 헤드리스 `GameSession`을 만듭니다. 네트워크 게임의 세션에는 그 `NetworkSession`의 `NetworkEvents`가 있거나, `createNetwork`가 게임 자신의 드라이버와 함께 받은 `NetworkEvents`가 있습니다(`findNetworkEvents()`). 리플레이의 세션에는 `ReplayPlayer`가 있습니다(`findReplayPlayer()`).
  - 자기 드라이버 안에 `ReplayPlayer`가 있는 리플레이는 둘 다 넘깁니다: `createReplay(parent, driver, player, commands)`. 그러면 엔진이 리플레이의 끝과 탐색을 알아냅니다.
  - 각각 먼저 세션 작업 범위의 부모(클라이언트의 범위, 클라이언트가 없으면 모드 실행의 범위)를 받으며, 세션마다 자기 자식 범위를 가집니다.
  - 각각 게임이나 드라이버 뒤에 게임의 커맨드 레지스트리(`GameSource.getCommands()`)를 받고 세션이 이를 가지므로, 클라이언트는 보여 주는 게임의 커맨드 타입에 닿습니다(`GameSession.getCommands()`).
- 세션의 속도는 `SimulationPacer`가 맞춥니다. `setGameClock(game.getClock())` 뒤에는 게임 시계의 현재 틱 속도를 따르고(엔진의 게임과 리플레이 씬이 그렇게 함), 아니면 `setTickRate`의 속도로 돕니다.
- 게임 자신의 일정은 `OwedTimePolicy`(기본값 `ONE_TICK`, `withinLagLimit`은 밀린 시간을 유지), `setUnpaced`, `setMaximumTicksPerUpdate`, `reset`을 정합니다.
- 게임의 `GameView`에서 그리고, 커맨드는 세션의 `CommandSink`로 보냅니다.
- 제어 포트가 있는 클라이언트([2.13.1절](#2131-외부-프로그램으로-클라이언트-제어하기))에서는 정지한 게임의 페이서도 정지합니다. `update`는 지난 시간과 관계없이 진행 요청의 틱만 실행합니다.
- 모든 클라이언트에는 씬이 게임을 표시하는 `GameStage`(`SceneClient.getStage()`)가 있습니다. `ShownSession`은 자기 세션에 대해 이 스테이지의 `show`, `leave`, `end`를 호출합니다.
- 표시하는 동안 세션이나 페이서가 바뀔 수 있는 게임은 프레임마다 `open(session, pacer)`을, 다른 소유자가 닫는 세션이면 `openShared`를 호출합니다. 바뀐 것이 없는 호출은 아무 일도 하지 않으며, 드라이버가 같은 다른 세션이나 페이서는 표시된 게임을 이어 갑니다. `ShownSession` 하나로 클라이언트의 모든 게임을 차례로 다룰 수 있습니다.
- `ShownSession`을 쓰지 않는 씬은 이 메서드를 직접 호출합니다. 페이서의 첫 갱신 전에 `show(session, pacer)`, 세션을 닫기 전에 `leave()`, 네트워크 실패처럼 스테이지가 세션에서 알아낼 수 없는 끝에는 `end(end)`를 호출합니다. 표시되기 전에 실패한 게임도 `end(end)`를 호출합니다.
- 스테이지의 `getTick()`과 `findEnd()`는 표시된 게임의 틱 수와 끝을 반환합니다. `GameStageListener`(`addListener`)는 게임이 표시되거나 스테이지에서 제거될 때, 틱마다, 게임이 끝날 때마다, 그리고 네트워크 게임의 디싱크(`onDesynced`)와 다른 참가자의 이탈(`onDeparted`)마다 호출됩니다.
- 네트워크 게임의 다른 참가자들이 이 클라이언트를 내보내면 스테이지는 게임을 `SimulationEnd.DROPPED_REASON`으로 끝내고, 승패가 정해졌으면 그 승패로 끝냅니다. 그 뒤에 무엇을 보여 줄지는 씬이 정합니다.
- `SceneClient.getTickWatch()`는 `TickWatch`를 반환합니다. `TickWatch`는 5초 동안 실행된 틱을 그 스레드의 스택과 함께 `SIM STALL`로 로그에 남깁니다. `TickWatch.Listener`(`addListener`)는 감시 스레드에서 호출됩니다. 그런 틱에는 `onTickStalled`가, 시간 제한 뒤에도 끝나지 않은 틱에는 `onStopIgnored`가 호출됩니다([2.13.1절](#2131-외부-프로그램으로-클라이언트-제어하기)).
- 창의 포인터를 직접 가두거나 옮기는 게임은 그 전에 `SceneClient.canClipPointer()`를 호출합니다. 숨긴 창과 제어 포트가 있는 클라이언트에서는 결과가 `false`입니다.

카메라:

- `Camera`는 뷰를 `ViewTransform` 하나에 둡니다(`getTransform()`, 월드에서 화면으로, 그리고 거꾸로). `CameraScroll`이 스크롤하며(`ContinuousScrollRate`. 단계식과 스크립트 이동은 `camera.scripted`), `ViewJumps`와 `CameraCommands`가 있습니다. `ViewJumps`와 `/camera` 명령은 `CameraControl`로 뷰를 옮깁니다: `Camera` 자신이거나, 이동을 제한하거나 거부하는 게임의 컨트롤입니다.
- 단계가 있는 속도(`ScrollRate.isStepped()`)는 인터페이스 틱마다 한 단계씩 움직입니다. 게임 화면은 게임의 명목 틱 속도를 가진 `SimulationPacer`로 프레임의 실제 시간에서 그 틱을 셉니다(`screen.getInterfacePacer()`, 다른 속도는 `setTickRate`). 직접 세는 게임은 `screen.update(millis, interfaceTicks)`를 부릅니다. 카메라 드라이버는 `update(millis, ...)` 전에 틱마다 `updateTick`을 한 번 받습니다.
- 화면 일부를 덮는 HUD는 카메라에 뷰 여백을 줍니다(`setViewInsets(left, top, right, bottom)`): 화면의 빈 부분은 맵 경계 안에 머물고 `centerOn`은 그 부분을 가운데에 두며, `getViewWidth`와 `getViewHeight`는 화면 전체로 남습니다.
- `getShownX`, `getShownY`, `getShownWidth`, `getShownHeight`는 빈 부분을 투영 단위로 줍니다(정사각 투영에서는 월드 단위. 미니맵이 그 윤곽을 그림).
- 맵이 빈 부분보다 짧은 축에서는 빈 부분을 맵 위 가운데에 두거나(`MapAlignment.CENTER`, 기본값) 맵의 왼쪽이나 위쪽 끝에서 시작합니다(`camera.setMapAlignment(MapAlignment.START)`).
- `camera.setMargins(left, top, right, bottom)`은 빈 부분이 맵의 투영 경계 밖 여백을 보이게 합니다. 단위는 투영 픽셀(줌 1의 화면 픽셀)이고, 빈 부분의 가운데는 그대로 맵 위에 머뭅니다. 기본값은 없음입니다.
- `camera.setZoom(zoom, anchorX, anchorY)`는 화면 영역의 한 점, 예를 들어 휠 줌의 포인터를 기준으로 줌합니다: 그 아래의 투영 점이 경계가 허락하는 만큼 그 자리에 남습니다. `setZoom(zoom)`은 빈 부분의 가운데를 기준으로 줌합니다.
- 게임 화면은 프레임마다 HUD가 덮는 가장자리로 뷰 여백을 정하므로, `GameScreen` 위의 게임은 HUD에 정합니다(`HudLayout`에서 `HudLayer.setViewInsets(left, top, right, bottom)`. 기본값 없음).
- `screen.layOut(width, height)`는 그리지 않고 화면의 배치를 돌립니다. 월드와 HUD를 자기 렌더러가 그리는 게임용이며, `drawContent`는 그리기 전에 이를 돌립니다.

월드 뷰:

- `world.layer`: 카메라의 변환으로 그리는 `WorldLayer`들의 `WorldView`. 그림 없는 `GroundLayer`, `UnitLayer`, `ProjectileLayer`, 팩의 그림을 쓰는 `TilesetLayer`와 `UnitSpriteLayer`(배율이 큰 화면에서는 세밀 버전 `<id>-2x`부터 `<id>-4x`, `DetailUtils`).
- 지형 레이어는 첫 그리기부터 닫힐 때까지 게임의 지형을 따라갑니다(`TerrainTileCache`, 모드 자신의 지형 레이어에도 씀).
- 색 순환이나 사라지는 표시처럼 시간이 있는 시각을 가진 레이어는 `update(FrameTime)`을 재정의합니다. `WorldView.update`가 레이어를 순서대로 돌리고, 게임 화면이 부분 단계에서 이를 부릅니다.
- `FrameTime`은 화면이 매 프레임 채우는 객체 하나입니다(`GameScreen.getFrameTime()`): 실제 밀리초, 도래한 인터페이스 틱, 이번 프레임에 보이는 게임이 돈 게임 틱, `isPaused()`, `hasJumped()`. 게임을 따르는 시각은 게임이 도는 동안 움직이고, 일시 정지나 게임 틱이 0인 동안 멈추며, 건너뜀 뒤에는 처음부터 시작합니다. 게임을 진행하는 씬이 `GameScreen.setPaused`를 정하고, 리플레이 탐색은 `reportTimeJump()`를 부르며, 게임 시간이 뒤로 가도 건너뜀입니다.
- `world.sprite`(`VisualSprite`, `VisualSprites`, `ImpactSprite`, `SpriteDrawer`)와 `world.pick`(`WorldPicker`, `SelectionBox`).
- 스프라이트는 머티리얼(`render.material`)로 그립니다: `StandardMaterials.COLOR`, `teamColor(TeamColorRule.LERP)`(또는 `MULTIPLY`, `ADD`), `shadowed(body)`(시트의 그림자 레이어), `silhouetteShadowed(body)`(몸체 윤곽을 그림자 색으로).
- `MaterialSelector.STANDARD`는 시트의 레이어로 머티리얼을 고릅니다. 캔버스가 그리지 않는 머티리얼(`Canvas.supportsMaterial`)이나 필요한 레이어가 없는 머티리얼은 대체 머티리얼로 그립니다.
- 필수가 아닌 `MaterialSlot(role, required, defaultArgb)`은 그 레이어가 없는 시트도 머티리얼로 그리게 합니다. 이때 패스는 레이어 대신 `defaultArgb`를 읽습니다.
- `SpriteDrawer(canvas, stages)`는 풀의 시트를 월드 위치에 그립니다: 모든 `DrawStage.SHADOW` 패스를 모든 `DrawStage.BODY` 패스보다 먼저 그리고(`flushStages()`), `attach(pool)`은 풀이 커밋하기 전에 비웁니다.
- 시트가 아직 상주하지 않거나, 색 레이어가 인덱스인데 팔레트가 없으면 `draw`는 `false`를 돌려주고, 엔진 레이어는 유닛의 도형을 그립니다.
- `VisualSprites`는 시트를 `TextureSampling.LINEAR`로 샘플링합니다. `VisualSprites.open(..., options)`과 `trackSheets(pool, sheets, options)`는 다른 `SheetTextureOptions`를 받습니다. 픽셀 아트라면 `SheetTextureOptions.of(TextureSampling.PICTURE)`입니다.
- `VisualSprites`는 자기 시트의 풀 항목을 가집니다. 소유자는 스프라이트를 더 그리지 않을 때, 그것을 그리는 레이어 뒤에 닫습니다(`close()`).
- `world.particle`: 클라이언트의 파티클이고 게임 상태, 해시, 스냅샷 밖에 있습니다. `ParticleSystem`(기본 `StandardParticleSystem(budget, seed)`, 월드 뷰마다 하나)이 방출기를 가지고, 예산만큼의 파티클만 살리며, 프레임 시간에 움직이고 그립니다. `ParticleLayer(canvas, particles)`가 이를 월드 뷰의 레이어 목록에 넣으며, 보통 안개 레이어 앞에 둡니다. 시스템을 만들지 않는 게임에는 파티클이 없습니다.
- `ParticleStyle.Builder`는 파티클을 내보내는 방법(`setBurst`, `setRate`, 궤적용 `setDistanceRate`, `setDuration`, `setShape`), 시작 값(`setLife`, `setSpeed`, `setAngle`, `setSize` 등), 수명 동안의 변화(`setColors(ColorRamp)`, `setGrowthCurve(LifeCurve)`, `addForce`, `addDeathBurst(style, count)` 등), 모습(`setSheet(ParticleSheet)`, 불꽃과 불티에는 `BlendMode.ADDITIVE` 같은 `setBlendMode`, 줄무늬용 `setStretch`, `setDrawOrder`)을 정합니다. 시트가 없으면 파티클은 부드러운 흰 점입니다(`ParticleSheet.SOFT_DOT`).
- 게임은 자기 `EmitterShape`(엔진 `PointShape`, `CircleShape`, `RectangleShape`)와 `ParticleForce`(중력이나 부력용 엔진 `AccelerationForce`, 시스템의 바람(`setWind`) 쪽으로 끄는 `DragForce`)를 더합니다. 다른 모델은 `ParticleSystem`을 구현하며, 그 방출기는 파티클을 `ParticleBuffer`에 두고 엔진의 모양과 힘을 그 위에서 돌릴 수 있습니다. `StandardParticleEmitter`의 하위 클래스는 `draw`를 재정의할 수 있습니다.
- `createEmitter(style, seed)`는 게임이 가지고 움직이는 방출기를 줍니다(`setPosition`, `setRate`, `emit(count)`, `setTint`, `setOpacity`, `stop`). `play(style, x, y, height)`는 한 지점에서 스타일을 한 번 재생하고, 파티클이 다 죽으면 시스템이 방출기를 버립니다. 표시 리스너는 사후 이벤트가 일어난 곳에서 스타일을 재생하고, `onRetracted`에서 돌려받은 방출기를 지웁니다(`removeEmitter`).
- `ImpactParticles(view, bus, particles, definition, styles)`는 보는 플레이어에게 보이는 투사체 충돌용 표시 리스너입니다: 투사체가 끝난 곳에서 함수 `styles`가 그 이동 프로필에 주는 스타일을 재생합니다(`null` = 파티클 없음). 하위 클래스는 `play(event)`를 재정의합니다. 예를 들어 투사체가 맞지 않았을 때(`event.isHit()`) 다른 스타일을 재생합니다. 닫으면 구독도 닫힙니다.
- 팩은 `particles` 절에 스타일을 정의합니다([3.3.1절](#331-팩의-부분과-리소스)).
- 기본 시스템은 게임이 일시 정지했거나 붙잡는 시간 동안 틱이 돌지 않으면 파티클을 붙잡습니다. 이 시간은 150 ms이고, 틱 간격이 더 긴 게임은 더 길게 정합니다(`setHoldMillis`). 건너뜀 뒤에는 재생한 방출기와 함께 파티클을 지웁니다.
- `FogLayer`는 보는 플레이어가 탐색하지 않은 타일과 시야 밖 타일을 덮습니다. 기본은 타일당 선명한 텍셀 하나이고, `setTexelsPerCell`, `setSmoothingPasses`, `setFadeMillis`, `setSampling(TextureSampling.LINEAR)`로 부드럽게 합니다.
- 게임의 다른 필드(예: 맵 위 스모그)는 안개의 바탕인 `CellFieldTexture`를 씁니다: 칸마다 값 하나가 목표로 서서히 옮겨 가고, 이웃 칸과 평활되며, `TexelPainter`(`TexelPainter.gradient(colors)`)로 텍셀이 됩니다. `FogLayer.writeSight`가 플레이어 시야를 필드에 넣고, `VisibleCellRange.writeCellTransform`이 칸 좌표에서 월드로 가는 변환을 주며, `draw(Affine2)`가 사각과 등각 격자에 필드를 그립니다. `TexelPainter`는 `0xAARRGGBB` 텍셀을 돌려주고, `gradient`는 `0xRRGGBBAA` 그리기 색을 받습니다. 하위 클래스는 평활 한 번(`smooth`)과 텍셀 샘플링(`sample`)을 바꿀 수 있습니다.

게임 뷰:

- `GameView`는 게임을 시스템 인터페이스와 공간 색인으로 읽습니다(`StandardGameView.Builder(game)`: 로컬 플레이어, 자원 종류, 팀 색, 패싯).
- 로컬 플레이어(`findLocalPlayer()`)는 명령하는 플레이어이며 세션 동안 바뀌지 않습니다. 시점 플레이어(`findViewedPlayer()`)는 뷰가 시야를 보여 주는 플레이어입니다: 안개, 미니맵, 유닛 레이어, 고를 수 있는 유닛, 자원 막대, 목격 기억이 그를 따릅니다. 처음에는 로컬 플레이어이고, `setViewedPlayer(player)`로 바꾸며, `null`이면 안개 없이 모든 유닛을 보여 줍니다. 게임 자신의 `GameView`는 두 메서드를 모두 구현하지 않으면 로컬 플레이어만 보여 줍니다.
- `getPlayerView(player)`는 진영, 팀, 색, 컨트롤러를, `getRelations()`는 동맹과 적을, `findPlacementRules()`는 건설 규칙이나 `null`을 줍니다.
- 배치 규칙과 패싯은 선택 사항입니다: 건설과 유닛 상태가 자기 것인 게임은 `GameView`와 `UnitView`를 직접 구현하며, 둘이 없어도 됩니다. 규칙이 없으면 클라이언트는 점유 영역을 보여 주지 않고 건설 커맨드는 고른 표적을 씁니다.
- `UnitView`는 모든 유닛의 핵심(타입, 소유자, 위치, 경계, 명령, 시뮬레이션의 `Direction`인 방향, 이동, 시각)과, 유닛이 가진 동안 `find(UnitFacets.COMBAT)`, `PRODUCTION`, `RESEARCH`, `CONSTRUCTION`, `RALLY_POINT`, `RESOURCES`, `CARGO`로 찾는 패싯을 가집니다.
- `UnitView.getQueuedOrders()`는 현재 명령 뒤의 명령을 읽습니다(기본은 없음). 배치 레이어는 선택한 유닛의 대기 중인 건설 명령의 부지를 보여 줍니다.
- 생산 패싯은 대기열을 항목으로 읽습니다(`ProductionView.getQueueEntries()`). 대기열 패널은 누른 항목을 취소합니다(`CancelAction.cancelEntry`).
- 게임은 자기 `ViewFacet`을 더하거나 `setFacet(facet, factory)`로 엔진 패싯의 팩토리를 바꿉니다.
  - 엔진 팩토리는 공개입니다(`StandardCombatView::create`, `StandardProductionView`, `StandardResearchView`, `StandardConstructionView`, `StandardRallyPointView`, `StandardResourceView`, `StandardCargoView`). 그래서 게임의 팩토리가 이를 다시 쓰거나 감쌉니다.
- `getUnits()`는 게임의 유닛을, `getDyingUnits()`는 죽는 유닛을 줍니다. 유닛 레이어는 둘을 한 깊이 순서로 그리며(`UnitDrawOrder`), 죽는 유닛은 죽음 애니메이션의 프레임으로 그립니다. 선택, 고르기, 표적은 죽는 유닛을 보지 못합니다.

클라이언트 행동:

- 규칙은 시뮬레이션에 남습니다: 행동(`OrderAction`, `TrainAction`, `ConstructAction`, `ResearchAction`, `RallyAction`, `CancelAction`)은 `PlayerActions.check*`의 `ActionVerdict`로 거부합니다.
- `OrderAction`은 유닛마다 명령을 표적과 함께 검사하고(`checkOrder(request, unit, type, target, queued)`), 표적을 알기 전(커맨드 카드, 거부)에는 자기 위치에 있는 그 유닛을 표적으로 검사합니다.
- `StandardCommandCardSource`(`Builder`)는 선택한 유닛의 타입이 나열하고(`PlayerActions.getConstructionOffers`, `getTrainingOffers`, `getResearchOffers`, `getUpgradeOffers`, `UnitProperties.BUILDS`, `TRAINS`, `RESEARCHES`, `UPGRADES`에서) 게임의 요구 조건이 그 유닛에 얻을 수 있게 하는 것(`RequirementResult.isAttainable`, `ProductionSystem.isOffered`)을 제시합니다.
  - `new StandardCommandCardSource.Builder(game, orderCommand, names)`에는 명령 커맨드만 필요합니다. `setCancellation`, `setProduction`과 다른 setter가 모드 스트림의 커맨드를 더하며, 취소 커맨드가 없는 카드에는 취소 버튼이 없습니다(`findCancelAction`).
- 커맨드 카드 페이지는 선택 사항입니다. `CommandDisplay`는 열린 `CommandPage`를 가지며(`getPage()`, 처음은 `CommandPage.ROOT`, `openPage(page)`, `closePage()`), 페이지가 없는 표시는 뿌리 페이지에 머뭅니다.
  - `new OpenPageAction(display, page)`는 버튼이나 키로 페이지를 엽니다. `new OpenPageAction(display, CommandPage.ROOT)`는 뒤로 버튼입니다.
  - 화면은 열린 페이지의 버튼을 소스에 묻습니다(`createButtons(player, selection, capacity, page)`).
  - 화면은 선택이 바뀔 때, 페이지에서 시작한 행동이 더는 표적을 기다리지 않을 때, 기다리는 행동이 없는 동안의 Escape에 페이지를 닫습니다.
- `ConstructAction`과 `CancelAction`은 커맨드가 실행하는 플레이어 행동의 미리 보기로 검사합니다(`PlayerActions.build`, `cancelTraining`, `cancelConstruction`, `cancelResearch`). 명령이 거부될 부지는 거부되고, 취소 버튼은 취소가 허용될 때만 보입니다.
- 배치 영역은 로컬 플레이어가 아는 부지대로 부지 격자의 셀(정사각이나 쿼터뷰 마름모)마다 `PlacementRules.checkSite`와 `checkCell`을 보여 줍니다.
- `HudTexts.describe(verdict, names)`는 거부의 문구를 줍니다.

#### 2.5.11 게임 화면

`GameScreen`은 기본 게임 내 화면이자 그 부분들의 구성 뿌리이며, `new GameScreen.Builder(session, view, canvas, layers, font, projection, names, locale)` 뒤에 `build()`로 만듭니다. 빌더 옵션:

- `setTerrainColors`, `setTerrainLayer`, `setUnitLayer`, `setDamagedUnitBarsShown`.
- `setCamera(camera)`: 게임이 세션과 함께 만든 카메라. 화면은 이를 움직이고 배치하지만 소유하지 않으며, 닫힐 때 그대로 둡니다.
- `setPointer(pointer)`: 게임 자신의 `ScreenPointer`(포인터가 없는 동안 음수 열). 가장자리 스크롤, 엔진 커서 결정기, 배치 영역이 그 위치를 따릅니다. 예를 들어 게임 자신의 포커스와 창 규칙에 따른 시스템 커서나 고정 포인터입니다. 기본값은 입력 경로의 마지막 이동 위치입니다(`screen.getPointer()`).
- `setSightingMemory(builder)`: 시점 플레이어가 본 유닛의 기억(`SightingMemory`, 아래). 없으면 화면은 기억을 두지 않고, `VisibilitySystem`이 없는 게임도 두지 않습니다.

시점 플레이어:

- 화면은 갱신마다 뷰의 시점 플레이어를 읽습니다. `screen.setPlayerNames(player -> name)`은 자원 막대가 그 플레이어에 보여 줄 이름을 줍니다. 기본 이름은 비어 있습니다.
- 목격 기억이 정해지면 화면은 시점 플레이어의 `SightingMemory` 하나를 두고(`screen.findSightingMemory()`) 게임 틱마다 그 뒤에 갱신합니다. 시점 플레이어가 바뀌면 새 기억을 시작하고, 모든 유닛을 보는 시점은 기억을 두지 않습니다. 시야 밖의 기억된 유닛에 내린 커맨드는 그 유닛을 본 위치를 표적으로 삼습니다.
- 엔진 유닛 레이어(`UnitLayer`, `UnitSpriteLayer`)는 게임을 떠났거나 시야 밖인 기억된 유닛을 유닛 아래에, 본 때의 모습과 주인의 색으로 그리며, 안개 레이어가 이를 어둡게 합니다. 게임 자신의 레이어는 `WorldLayer.setSightingMemory(memory)`로 기억을 받습니다.
- 화면의 기억은 게임의 로컬 스냅샷 부분입니다(`game.getLocalParts()`): 복원은 그 틱의 기억을 되돌리고, 스냅샷에 시점 플레이어의 기억이 없으면 다시 시작합니다. 시뮬레이션은 이를 읽지 않습니다.
- `SightingMemory`(패키지 `visibility`)는 시뮬레이션의 객체이며 한 플레이어의 것입니다. 화면 밖에서는 `new SightingMemory.Builder().build(game, player)`로 만듭니다. 이렇게 만든 기억은 시스템이 `attach`에서 등록하거나(`game.addStateContributor`) 클라이언트가 `game.getLocalParts()`에 더할 때만 스냅샷에 들어갑니다. `update(visibility)`는 플레이어가 보는 유닛을 더하거나 새로 고치고, 본 자리의 어느 부분이든 다시 시야에 든 기억이나 시간이 다한 기억을 지웁니다. `setUnitFilter(filter)`는 기억할 유닛을(기본은 `UnitTag.STRUCTURE` 타입의 유닛), `setDuration(ticks)`는 얼마나 기억할지를(기본은 끝없이) 정합니다. `Sighting`은 본 때의 타입, 주인, 위치, 경계와 모습을 가집니다.

부분:

- 각 부분은 엔진 기본값을 가진 계약이며, 게임은 팩토리로 바꿉니다. 팩토리는 `GameScreen.PartContext`를 받습니다: 화면의 컨텍스트, 표적 선택기와 입력 단계, 그리고 먼저 만든 부분들(순서: 카메라 드라이버, 선택, 발행기, 배치 레이어, 월드 뷰, HUD, 대기 창, 알림, 입력 경로). 뒤의 부분을 물으면 예외를 던집니다.
- `setCameraDriver`(`CameraDriver`, 기본값 `StandardCameraDriver`: 화면 `Camera` 위의 키와 가장자리).
- `setSelection`(`ScreenSelection`, 기본값 `StandardScreenSelection`): 엔진 선택 패널이 보여 주고 플레이어의 변경을 묻는 `EditableSelection`, 엔진 선택 레이어가 윤곽을 그리는 `SelectionDrag`, 커서가 묻는 `TargetPicker`(`getPicker()`).
  - `screen.setSelectionCapacity(n)`은 엔진 선택을 제한합니다.
  - `new StandardScreenSelection(view, camera, capture, rules, capacity, filterFactory)`는 게임의 `SelectionRules`, 칸 수, `SelectionFilter.Factory`를 받습니다. 기본값은 `StandardSelectionRules`, 제한 없는 칸 수, 엔진 `SelectionFilter`입니다.
  - 선택 상자는 팩토리로 필터를 만들고, 칸 수가 바뀌면 다시 만듭니다. 상자의 유닛을 자기 방식으로 고르는 게임은 `SelectionFilter`를 상속해 `filterBox`를 덮어씁니다.
  - `EditableSelection`은 `select`, `add`, `remove`, `clear`를 받습니다. `add`와 `clear`의 기본값은 `select`를 요청합니다.
  - 선택과 부대 지정 목록은 아무 `Collection<? extends Unit>`을 받으므로, 게임은 자기 유닛 클래스의 목록을 넘깁니다.
  - `Selection.addListener(listener)`와 `removeListener`: `Selection.Listener`는 선택이 바뀔 때마다 호출됩니다.
- `setIssuer`(`CommandIssuer`, 기본값은 화면을 `TargetPicker`로 쓰는 `StandardCommandIssuer`). 엔진 커맨드 카드와 행동은 이 계약으로 동작합니다.
  - 화면이 도는 동안 명령을 내리는 플레이어가 바뀌는 게임은 발행기에 플레이어 공급자를 줍니다: `StandardCommandIssuer.ofPlayerSupplier(() -> player, sink, selection, bindings, picker, targeting)`, 쓸 때마다 묻습니다.
  - `issuer.addListener(listener)`와 `removeListener`: `CommandIssuer.Listener`는 보낸 커맨드(`onCommandSubmitted`)와 거부된 행동(`onCommandRefused`)마다 호출됩니다. 예를 들어 명령 표시를 그릴 때 씁니다.
- `setPlacement`(`PlacementLayer`, 기본값은 선택의 대기 건설 자리도 보여 주는 엔진 레이어). 화면이 이를 옮기고 보이고 숨기며 자리를 여기서 고릅니다.
- `setWorldView`(`WorldView`. 컨텍스트의 `getPlacement()`를 넣을 수 있음).
  - `GameScreen.createStandardWorldLayers(context, terrainLayer, unitLayer, damagedUnitBarsShown)`는 엔진 레이어를 새 목록으로 줍니다(지형, 유닛, 선택, 집결 지점, 배치, 안개). 게임은 레이어를 끼우거나 바꾸거나 빼고 목록을 `WorldView`로 감쌉니다. 목록의 안개 레이어는 처음 그릴 때부터 텍스처를 가지므로 자기 월드 뷰를 만드는 게임이 닫습니다.
  - 월드 레이어와 배치 레이어는 `WorldLayer.setTheme`으로 테마를 받습니다.
- `setHud`(게임 자신의 `HudLayer`).
- `setWaitingDialog`(`WaitingDialog`, 네트워크 세션에서만 만듦. 기본값은 화면 글꼴의 엔진 창). 대기를 직접 보여 주는 게임은 `setWaitingDialogShown(false)`로 이 창이 없는 화면을 만듭니다.
- `setNotices`(`ScreenNotices`, 기본값은 HUD 누름, 선택, 거부된 행동마다 `screen.addListener`의 `HudListener`를 호출하는 `StandardScreenNotices`). 대기를 시작한 생산자는 표시 버스의 `ProductionWaitStartedEvent`로 받습니다.
- `setInput`(`ScreenInput`. 컨텍스트의 `getIssuerStep()`과 `getHudStep()`은 게임 자신의 경로를 위한 화면의 단계).

갱신:

- 화면의 갱신은 게임이 직접 자기 순서로 부르거나 넘겨받는 단계로 돕니다:
  1. `playEffects()`: 저널의 재생 단계.
  2. `updateParts(millis)`나 `updateParts(millis, interfaceTicks)`: 선택, 카메라 드라이버, 월드 레이어, 미니맵, 보는 플레이어, 커맨드 카드, 알림, 메시지, 테마.
  3. `updatePlacement()`: 부지를 기다리는 건물의 점유 영역.
  4. `updateCursor()`: `CursorResolver`의 커서 컨텍스트와 대기 중인 행동의 명령 타입을 `screen.setCursor(presenter)`로 정한 `CursorPresenter`에 넘깁니다.
- `update(millis)`와 `update(millis, interfaceTicks)`는 이를 그 순서로 돌립니다.
- 엔진 `CursorController`는 `CursorSet`의 정지 그림을 창의 포인터에 보여 줍니다. 프레임에 그리는 애니메이션 시트처럼 커서가 다른 게임은 `CursorPresenter.show(context, orderType)`을 구현하고 커서를 직접 그립니다.
- 화면은 세션이 기다리는 동안 대기 창을 클라이언트의 레이어 스택에 둡니다.

#### 2.5.12 플랫폼과 그리기

- `ClientPlatform`이 모든 장치를 고릅니다: `createHost()`(입력, 커서, 입력기, `getGraphicsDevice()`를 가진 창), `openAudio()`, `getSoundCodecs()`(어디서나 WAV, `LwjglPlatform`에서는 Ogg Vorbis도), `getVideoDecoder()`(`LwjglPlatform`에서는 VP8, VP9, AV1 영상과 Vorbis, Opus, FLAC 소리를 담은 WebM과 Matroska), `getOutlineFontReader()`, 선택적인 `getExtras()`(`PlatformExtras.findPointerSpeed()`, `findTickClock()`, `findGammaControl(window)`). `HostTickClock.readElapsedTicks()`는 함께 쓰는 마지막 읽기 뒤로 틱 카운터가 얼마나 갔는지 알려 줍니다.
- 애플리케이션이 플랫폼을 고릅니다: 데스크톱에서는 `FfmpegVideoDecoder`와 함께 `LwjglPlatform`(OpenGL 컨텍스트 버전은 생성자 옵션, 기본값 3.3), 테스트와 도구에서는 `HeadlessPlatform`.
- 런타임은 `ModHostOptions.Builder.setClientPlatform`으로 플랫폼을 정하며, 플랫폼 없는 창 실행은 실패합니다.
- `Canvas`는 인터페이스를 그립니다: 텍스처, `GlyphAtlas`의 `drawDistanceField` 글리프, 도형. 창이나 `RenderTarget`에 그립니다(`begin(target, width, height)`).
- 캔버스 상태: 변환(`translate`, `scale`, `rotate`, `transform(Affine2)`), `setOpacity`, `setBlendMode`/`getBlendMode`(프리셋에 `BlendMode.ADDITIVE`가 있음), `setClip`. `save()`는 `CanvasState`를 돌려주고, 보통 `try`로 이것을 닫으면 넷을 모두 되돌립니다. 그리기마다 항등 변환, 완전 불투명, `ALPHA_COVERAGE`, 자기 클립 없음으로 시작합니다. 클립은 변환을 거친 사각형을 감싸는 사각형입니다.
- `uploadTexture(width, height, colors, sampling)`은 `TextureSampling`을 받고, `PictureRenderer`는 만들 때 받습니다. `TextureSampling.LINEAR`는 확대한 그림을 부드럽게 하며 엔진 자체 룩이 쓰고, `PICTURE`는 픽셀을 선명하게 둡니다.
- `getPixelScaleX()`와 `getPixelScaleY()`는 변환과 관계없이 그리기 단위당 프레임버퍼 픽셀을 줍니다.
- 윤곽 글꼴: `ClientPlatform.getOutlineFontReader().read(bytes)`가 `OutlineFont`(TrueType. 데스크톱에서는 `stb_truetype`, 헤드리스에서는 JDK의 `AwtOutlineFont`)를 읽으며, 이 글꼴은 `OutlineMetrics`, 전진 폭, 경계, 커닝, `renderCoverage`, `renderDistanceField`를 줍니다. `GlyphRendering`(재정의할 수 있는 `transfer`를 가진 `CoverageRendering`, `DistanceFieldRendering`)이 `GlyphImage`를 만듭니다.
- `ChainFont`(패키지 `engine.client.text`)는 윤곽 글꼴의 `Font`입니다: `new ChainFont.Builder().addSource(font, size).addSource(fallback, size).build()`. 각 글자는 그 글리프가 있는 첫 소스에서, 없으면 첫 소스의 빠진 글리프로 그립니다. 다른 순서는 하위 클래스가 `selectSource`를 재정의합니다. 기준선(`getBaseline()`)과 줄 높이는 첫 소스가 정합니다. 글리프는 처음 그릴 때 만들어 캔버스 픽셀 배율 하나 동안 둡니다. 체인은 윤곽 글꼴을 닫지 않습니다.
- 엔진 기본 모습(`StandardLook`)은 JDK `Dialog` 글꼴의 `ChainFont`로 그리며, 이 글꼴은 시스템 글꼴로 대체됩니다. 모양을 고정할 게임은 자기 글꼴을 pack에 넣습니다.
- `PlatformFonts`(패키지 `base.system`)는 설치된 글꼴을 파일 이름으로 읽습니다: `PlatformFonts.ofSystem().findFont(List.of("arial.ttf"))`는 운영체제 글꼴 폴더에서 처음 찾은 이름의 내용을 돌려주며, 없으면 `null`입니다. `hasFont(names)`는 있는지만 묻습니다. 권한이 필요 없습니다.
- 렌더러 자신의 그리기는 `GraphicsDevice`를 씁니다: `createTexture`(`TexelFormat`, `TextureSampling`), `createTextureArray`, `createTextureBuffer`, `createRenderTarget`(인덱스별 색 대상), `createShaderProgram`(`GraphicsCapabilities.getShaderLanguages()`의 언어로 쓴 `ShaderSource`, 예를 들어 `ShaderLanguage.GLSL_330`. 타입이 있는 유니폼 `getIntUniform`, `getFloatUniform`, `getVector2Uniform`, `getVector4Uniform`), `createVertexBuffer`(`VertexLayout`).
- 그다음 `beginPass(target)`: 뷰포트, 시저, `BlendMode`, `ColorMask`, `clear`, `setProgram`, `setTexture`, `draw`, `copyToTexture`, `end`.
- `createLayout(TextureSpec)`은 장치가 스펙(크기, `TexelFormat`, 레벨, 레이어, `Swizzle`)을 어떻게 저장할지 정합니다: 장치가 그대로 받는 형식(`GraphicsCapabilities.isNative`)은 그대로, 아니면 블록 형식을 풀어서 저장합니다(`BC1`, `BC2`, `BC3`, `BC7`은 `RGBA8`, `BC4`는 `R8`, `BC5`는 `RG8`). `createTexture(layout, sampling)`과 `createTextureArray(layout, sampling)`은 레이아웃을 받습니다.
- `writeLevel`과 `writeLayerLevel`은 저장 형식의 텍셀을 받으며(`TextureLayout.convert`가 만들어 줍니다), `write`와 `writeLayer`는 요청 형식을 받아 변환합니다. 장치는 레벨을 만들지 않습니다: 각 레벨은 주어진 대로 쓰이며, `TextureSampling.withMipFilter`가 레벨 사이를 샘플링합니다.
- `insertFence()`는 앞선 명령이 끝나면 신호되는 `GpuFence`를 주고, `getMemory()`는 장치나 그 공유 컨텍스트로 만든 텍스처, 텍스처 배열, 버퍼의 바이트를 주며, 둘 모두에서 같습니다.
- 로더 스레드는 `createSharedContext()`로 올립니다. OpenGL 호출은 필요 없습니다.
- `SceneClient.getUploads()`는 클라이언트의 `UploadService`를 줍니다. 업로드는 두 단계입니다: `GpuPreparation`이 백그라운드에서 데이터를 읽고 스테이징하며(`prepare(PrepareContext)`, GPU 없음), 그것이 돌려준 `GpuPrepared`가 GPU 객체를 만듭니다(`commit(device)`).
- `submit(preparation, UploadPriority.NEEDED)`는 `PendingUpload`(`getState`, `findResult`, `await`, `raise`, `cancel`)를 줍니다. 공유 컨텍스트의 커밋 스레드가 커밋하고 펜스를 겁니다. 커밋 스레드가 없으면 클라이언트가 각 프레임 시작에 `UploadSettings.getFrameCommitBudget()` 안에서 커밋합니다.
- `commitNow(upload, beforeCommit)`는 업로드 하나를 렌더 스레드에서 곧바로 커밋하고, `commitIfPrepared(upload, beforeCommit)`는 준비가 끝났을 때만 기다리지 않고 커밋합니다. `beforeCommit`이 먼저 호출자의 그리기를 비웁니다.
- 엔진의 준비는 `SheetPreparation(sheet, roles, SheetTextureOptions)`(역할마다 텍스처 하나인 `SheetTextures`), `TileArrayPreparation`(`TileTextures`, 장치가 레이어를 적게 담으면 여러 배열로 나눔), `FontAtlasPreparation`과 `PicturePreparation`(`UploadedTexture`)입니다. 모드는 같은 방식으로 자기 `GpuPreparation`을 씁니다.
- `new Residency(uploads)`는 리소스를 풀에 상주시킵니다: `createPool(name, policy)`에 `ResidencyPolicies.residentAtOpen()`이나 `budgeted(byteLimit, currentFrameProtected)`, 또는 모드의 `ResidencyPolicy`를 줍니다.
- `pool.trackSheet(sheetSource, options)`는 `ResidentSheet` 핸들을 줍니다. `SheetSource`는 준비 안에서 시트를 읽고, `SheetSource.of(sheet)`는 읽어 둔 시트를 감쌉니다. 다른 리소스는 `pool.track(gpuSource)`가 `ResidentResource`를 줍니다.
- `handle.acquire(roles)`는 빠진 것을 올리며 `SheetTextures`를 줍니다. `MissAction.WAIT`은 기다리고, `MissAction.DEFER`는 커밋될 때까지 `null`을 줍니다. 풀의 기본값은 `setMissAction`으로 정하고, `acquire(roles, action)`이 이를 대신합니다.
- `pool.setBeforeCommit(flush)`는 풀이 커밋하거나 내보내기 전에 그리기를 비웁니다. `residency.beginFrame()`과 `endFrame()`이 그리기를 감싸고, `pool.awaitResident()`와 `getProgress()`는 로딩 화면에 씁니다.
- `Canvas.drawSprite(SpriteDraw)`는 `SheetTextures`의 프레임을 머티리얼로 그립니다: 원본 영역, 대상 크기, 회전, 뒤집기, 틴트, 팀 색, 인덱스 색 레이어의 `PaletteTexture`, 그림자 색과 오프셋.
- 기본 `drawSprite`는 색 레이어를 `drawTexture`로 그리고, OpenGL과 소프트웨어 캔버스는 모든 `StandardPass`를 그립니다. 자체 렌더러는 `SpritePlacement`로 같은 방식으로 사각형을 놓습니다.
- `PictureRenderer(canvas, resources, pool, sampling)`는 그림을 풀에 있는 시트의 스프라이트로 그리고, `getTexture(picture, teamColor)`는 팀 색의 그림 텍스처를 줍니다.
- `Canvas.drawTextureLayer(array, layer, ...)`는 `TextureArray`의 한 층을 그립니다. OpenGL과 소프트웨어 캔버스가 그리고, 기본 구현은 예외를 던집니다. `TilesetLayer(canvas, view, graphics, tiles, pool)`은 타일마다 풀에 있는 `TileTextures`의 한 층을 그립니다.
- `TextureAtlas(device, pageSpec, sampling, spacing)`는 차는 대로 만드는 페이지 텍스처에 사각형을 놓습니다(`allocate`). 놓은 자리를 풀면(`release`) 같은 크기의 다음 사각형이 그 자리를 다시 씁니다. `GlyphAtlas`가 이렇게 글리프를 놓습니다.
- `BitmapFont(device, face, ...)`와 `BitmapFont.load(device, provider, key, colors)`는 `FontAtlasPreparation.upload(device, face, sampling)`으로 면마다 지금 스레드에서 바로 올립니다. `FontAtlasPreparation`은 덮임을 담은 `R8` 텍스처 하나를 만들며, 샘플링하면 흰색에 덮임이 알파입니다. `INDEXED_8` 픽셀은 `0`이 아니면 다 덮입니다.
- `HostWindow.setVsync(VsyncMode)`, `setWindowedSize`, `present()`: 셸이 `ClientDisplay`를 거쳐 부릅니다.
- 오디오 스트림은 `StreamVoice`에서 재생되며, `MusicPlayer.fadeOut`은 `update`에서 돕니다. `VideoStream.readAudio(time)`는 비디오의 다음 오디오를 `SoundClip`으로 주고(나온 것이 없으면 `null`), `AudioStream.queue(clip, gain)`가 이를 재생합니다.
- 팩 소리(`ResourceTypes.SOUND`)는 `EncodedSound`입니다: 디코딩하지 않은 파일과 그 `SoundEncoding`, 샘플 레이트, 채널, 길이입니다. `SoundCodecs`가 이를 통째로(`decode`, `SoundClip`) 또는 조각으로(`open`, `SoundStream`) 디코딩합니다. 모드는 자기 `SoundEncoding`과 `SoundCodec`으로 형식을 더합니다.
- `SoundBank(mixer, codecs)`는 소리를 처음 `load`할 때 디코딩해 올리고, 같은 팩 소리를 두 번 읽은 것처럼 같은 소리끼리 버퍼를 나눠 씁니다. 채널은 이를 빌려 쓰고(`owned`가 false), 뱅크가 해제합니다(`release`, `close`).
- `PlayingSound`는 채널을 가진 동안 게인, 팬, 반복을 바꾸며, `fadeTo(gain, millis)`는 게인을 선형으로 페이드합니다.
- 버스는 마스터 버스 아래 트리를 이룹니다(`AudioBus.createChild()`). 소리는 위의 모든 버스 게인으로 재생되며, `AudioBus.fadeTo`는 버스를 페이드합니다. 페이드는 `SceneClient`가 프레임마다 부르는 `AudioMixer.update(time)`에서 돕니다.
- `AudioMixer.createStreamingSound(bus, stream, decoder)`는 긴 소리를 통째로 디코딩하지 않고 재생합니다: 디코더(예를 들어 `client.getWork()`의 백그라운드 레인)가 한 조각이 재생되는 동안 다음 조각을 디코딩합니다.
- `client.getMusic()`은 `MusicPlaylist`입니다: `play(resources, tracks)`는 팩 소리 목록을 스트리밍하며 `getFadeMillis()` 동안 앞 목록에서 페이드합니다. 빈 목록은 페이드 아웃합니다. 목록의 곡은 차례로 재생되며, 하위 클래스가 다음 곡을 고릅니다(`selectNextTrack`). 예제 모드의 룩은 이렇게 메뉴 곡을 재생합니다.
- `AudioMixer.createMusicChannel(bus, decoder)`는 한 번에 곡 하나를 재생하는 `MusicChannel`을 주며, `MusicPlayer`가 이를 제어합니다. 둘의 `play(stream, loop)`는 `SoundCodecs.open`이 연 곡을 스트리밍하고, `play(buffer, loop)`는 짧은 반복음을 버퍼에서 재생합니다. 곡은 채널이 소유합니다. 반복하지 않는 곡이 끝나면 `isPlaying()`이 `false`를 반환하고, 다음 곡은 모드가 고릅니다.
- `MusicPlayer.setVolumeSource(volume)`는 플레이어가 `VolumeSource`(예를 들어 실행 옵션의 `SettingVolume`)를 따르게 하며, 더킹과 페이드가 곱해집니다. 소리 없는 음량은 곡을 멈추며, 모드는 플레이어 뒤에 더한 음량 리스너에서 곡을 다시 시작합니다.
- 모드용 플랫폼 패키지는 `engine.client.platform`, `engine.client.render`, `engine.client.audio`와 `engine.client.host`의 인터페이스입니다(`HostWindow`: `createInput`, `isKeyDown`, `setPointerMode`, 창에 포커스가 있는 동안 포인터가 머무는 `PointerClip`을 받는 `setPointerClip`, `createCursorSurface`, 포커스, 클립보드, `getTextInputMethod`. `SystemPointerSpeed`, `HostTickClock`). `engine.client.lwjgl` 아래 패키지는 내부용입니다([4.7절](#47-api와-버전)).

#### 2.5.13 엔진 기본 클라이언트

게임을 등록하고 클라이언트를 등록하지 않은 모드는 엔진 기본 클라이언트(`StandardClientFactory`, 패키지 `engine.app.scene`)를 받습니다. 자기 모습으로 이를 쓰는 모드는 직접 등록합니다: `registration.registerClient(new StandardClientFactory(lookFactory))`.

- 모습은 `ClientLook`입니다: 글꼴, 테마, 보이는 이름, 팀 색, 게임 화면의 월드(`createWorld`, 기본은 그림 없이 도형으로 그리는 `StandardGameWorld`)와 명령 카드, 소리(`play(ClientSound)`), 음악(`playMusic(ClientMusic)`), 로딩 씬과 결과 씬 뒤의 그림(`drawLoadingPicture`, `drawOutcomePicture`). 기본값은 아무것도 재생하거나 그리지 않습니다.
- `StandardLook.Builder`는 모드의 이름(`setNames`), 명령 카드 키(`setHotkeys`), 팀 색(`setTeamColors`)으로 엔진 모습을 만듭니다.
- `StandardClient`는 씬들이 함께 쓰는 것을 가집니다: 클라이언트, 게임, 모습, 엔진 텍스트, 플레이어 이름, 설정 설명, 리플레이 기록(`createRecording`), 저장(`storeSave`), 네트워크 방, 버튼 소리. 저장된 리플레이와 저장 게임은 실행의 것입니다(`run.getReplays()`, `run.getSaves()`, [2.8.1절](#281-리플레이와-저장-형식)).

씬:

- 메인 메뉴(`StandardMenuScene`): 스커미시, 불러오기, 로컬 네트워크, 리플레이, 옵션, 끝내기.
- 스커미시 설정(`SkirmishSetupScene`): 맵과, 모드 설정의 플레이 슬롯마다 누가 하는지(나, 컴퓨터, 없음)와 진영. 한 줄이 설정을 설명합니다.
- 로딩(`StandardLoadingScene`): 모습의 로딩 그림 위에 맵 이름과 플레이어를 텍스트로, 다음 씬이 넣은 작업의 진행을 막대로 보여 줍니다. 게임과 리플레이 씬은 여기서 게임을 만들거나 리플레이를 읽고, 네트워크 게임 씬은 그 뒤에 열려 이 기계의 준비를 보고합니다.
- 게임(`StandardGameScene`): 생산 대기열 패널을 가진, 컴퓨터 플레이어와의 로컬 게임. 게임 메뉴는 게임을 멈추고 저장 버튼을 가집니다. `/speed`, `/pause`, `/resume`, `/leave`가 커맨드입니다. 게임은 실행의 첫 리플레이 형식으로 리플레이를 기록합니다.
- 결과(`StandardOutcomeScene`): 모습의 결과 그림 위에 승리, 패배, 무승부와 게임 시간, 저장된 리플레이 이름. 계속은 메인 메뉴로 돌아갑니다.
- 저장, 리플레이, 방 목록의 행을 두 번 누르면 목록의 주 버튼처럼 열거나 참가합니다.
- 저장: 불러오기는 저장 게임을 나열하고(`GameFileListScene.createSaveList`) 그 하나를 `StandardGameScene`에서 이어 합니다([2.8.1절](#281-리플레이와-저장-형식)).
- 리플레이: 메인 메뉴가 저장된 리플레이를 최근 녹화부터 나열하고, `StandardReplayScene`이 로딩 씬 뒤에 하나를 재생합니다. 모든 유닛을 보여 주며 시작하고, 리플레이 패널의 플레이어 버튼이 플레이어들의 시야를 차례로 거쳐 다시 돌아오며, 뒤로 탐색한 새 게임도 같은 플레이어의 시야를 유지합니다.
  - 명령은 `SessionCommands`와 같은 모양의 `ReplayCommands`입니다: `/seek <time>`, `/view [all|next|<player>]`(`GameView.setViewedPlayer`), 첫 선택 유닛을 `CameraFollow`(프레임마다 `update()`)로 화면 가운데에 두다가 유닛이 게임을 떠나면 멈추는 `/follow [off]`.
  - 자기 리플레이 화면을 가진 모드도 같은 명령을 등록합니다: `new ReplayCommands(player, view, selection, follow).register(registry)`. 새 게임의 화면마다 다시 등록합니다.
  - 보는 플레이어는 `ReplayCommands.findViewablePlayers(game)`(사람과 컴퓨터 슬롯, 슬롯 순서)입니다. 리플레이 패널의 플레이어 버튼은 `/view next`와 같은 단계인 `viewNextPlayer()`를 부릅니다.
- 옵션(`StandardOptionsPopup`): 모드의 게임 내 옵션, 그 뒤에 매니페스트가 `engineSettings`에 나열한 엔진 설정. 소리와 음악 음량, 인터페이스 크기, 화면 모드, 수직 동기화, 프레임 제한, 게임 속도, 스크롤 속도는 선택 목록으로 보입니다([2.11.4절](#2114-엔진-설정)).
- 로컬 네트워크(`LanScene`, `RoomScene`): 맵을 골라 방을 열고, 목록의 방이나 입력한 주소, 호스트 이름에 참가하고, 진영 선택, 준비, 시작, 방 채팅. 게임은 채팅과 `/whisper`를 가진 `NetworkGameScene`에서 합니다([2.9.4절](#294-방과-로비)). `--join <host:port>`로 시작한 실행은 그 방을 엽니다.
- Beacon.Link(`LinkScene`): 필터(검색, 지연 시간, 인원, 닫힌 방)가 있는 인터넷 방 목록, 비밀번호를 건 공개 또는 비공개 방 열기, 목록의 방 참가. 방 안은 같은 `RoomScene`이며, 그동안에도 방 목록의 세션이 이어집니다. `--join beaconlink:<방 id>`로 실행하면 노드에 닿은 검색이 그 방을 찾는 대로 참가합니다. 채팅, 친구, 접속 상태는 런처에 있습니다.
- 알림(`StandardNotifications`): 유닛 준비, 건설 완료, 공격받음, 대기를 시작한 생산자를 모습의 소리와 함께 알리고, 트리거가 플레이어에게 보낸 메시지(`TriggerMessageSentEvent`)를 소리 없이 그대로 보여 줍니다.

자체 클라이언트:

- 자기 씬을 가진 모드는 자기 모습으로 `StandardClient`를 만들고, 자기 메인 메뉴를 정하고(`setMenu`), 자기 씬에서 `StandardOptionsPopup.open`, `GameFileListScene.createReplayList`, `StandardReplayScene` 같은 엔진 씬을 엽니다.
- `SessionScene`(게임, 네트워크, 리플레이 씬의 바탕)은 모습의 월드와 스크롤 속도 설정으로 화면을 만듭니다. 하위 클래스는 빌드 전에 도는 `configureScreen(builder)`를 덮어써 화면의 부분을 바꿉니다. 화면은 기본으로 건물의 목격 기억을 두며, 거기서 `builder.setSightingMemory(null)`로 끕니다.
  - 콘솔과 명령 레지스트리는 씬과 같이 살므로, 재시작한 리플레이의 새 게임처럼 다른 세션을 보여도 메시지 줄과 `/perf`가 남습니다.
  - 화면의 명령, 세션의 명령(`SessionCommands`), 씬의 명령(화면마다 부르는 `registerCommands(registry)`)은 화면이 열릴 때 레지스트리에 들어가고 화면이 닫힐 때 나갑니다(`unregister`).
- `LocalGameScene`은 로컬 게임 씬의 공통 부분입니다: 설정에서 만든 새 게임이나 저장에서 불러온 게임, 게임 속도의 페이싱, 리플레이 기록, 게임 메뉴의 일시정지. 씬은 자기가 만들거나 불러온 게임을 닫습니다. 하위 클래스는 세션을 만들고(`createSession(context, game)`, 로컬 플레이어가 있거나 없음) 결정된 게임 다음에 보일 것을 보여 줍니다(`onDecided(game, replay)`).
- `ClientLook.createWorld`는 게임 화면에 모드 자신의 월드를 주고, `drawLoadingPicture`, `drawOutcomePicture`, `playMusic`은 엔진 씬에 그림과 음악을 줍니다.

예제: 기본 클라이언트는 [`ExampleMod`](../mods/example/src/main/java/org/fogofwarlabs/sc4j/example/ExampleMod.java)와 [`ExampleLookFactory`](../mods/example/src/main/java/org/fogofwarlabs/sc4j/example/client/ExampleLookFactory.java), 자체 클라이언트는 [예제 클라이언트 패키지](../mods/example-client/src/main/java/org/fogofwarlabs/sc4j/exampleclient/client/)([`ExampleClientFactory`](../mods/example-client/src/main/java/org/fogofwarlabs/sc4j/exampleclient/client/ExampleClientFactory.java), [`TitleScene`](../mods/example-client/src/main/java/org/fogofwarlabs/sc4j/exampleclient/client/TitleScene.java), `LocalGameScene` 위의 [`WatchScene`](../mods/example-client/src/main/java/org/fogofwarlabs/sc4j/exampleclient/client/WatchScene.java), [`ExampleLook`](../mods/example-client/src/main/java/org/fogofwarlabs/sc4j/exampleclient/client/ExampleLook.java), [`ExampleWorld`](../mods/example-client/src/main/java/org/fogofwarlabs/sc4j/exampleclient/client/ExampleWorld.java)).

### 2.6 컴퓨터 플레이어

목표: 모든 기계에서 컴퓨터가 움직이는 플레이어.

1. 게임 설정에서 컴퓨터 플레이어의 슬롯에 `ControllerKind.COMPUTER`를 줍니다.
2. 기본 컨트롤러를 쓰거나, `StandardComputerController.createFactory(settings, economy, build, research, army)`로 전략을 바꿉니다.
3. 컴퓨터 플레이어 시스템을 결정 간격과 함께 등록합니다: `new StandardComputerPlayerSystem(factory, 8)`(표준 규칙 세트가 그렇게 함).

결과: `ControllerKind.COMPUTER` 슬롯은 네트워크 게임의 모든 기계에서 돌고, 그 행동은 플레이어의 커맨드처럼 검증됩니다.

- `ComputerController`는 시스템의 틱 단계에서 플레이어의 요청(`ComputerContext.getRequest()`)으로 `game.getPlayerActions()`를 거쳐 행동하며 커맨드를 보내지 않습니다. 커맨드의 규칙 밖에서 고른 명령은 `PlayerActions.assignOrder`를 거칩니다([2.3.2절](#232-플레이어-행동)).
- 기본 컨트롤러는 `ComputerContext`를 새로 고칩니다: 플레이어의 유닛 수, 본진, 아는 것(`VisibilitySystem.isUnitVisible`을 거치는 `isKnown`, 또는 `ComputerSettings.Builder.setOmniscient(true)`면 전부).
- 네 전략을 순서대로 돌리며, 맵 밖 유닛은 빼놓습니다:
  - `EconomyStrategy`: 쉬는 일꾼이 채집하고, 일꾼을 훈련합니다.
  - `BuildStrategy`: 용량 제공 건물과 생산 건물. 그 타입을 내놓고(`getConstructionOffers`) 지을 수 있는 자기 유닛이면 누구든 짓습니다. 부지가 거부되면 다음 부지를, 그다음 건설자를 씁니다. 건설자가 없으면 그 타입으로 변형하는 자기 유닛이 제자리에서 변형합니다(`PlayerActions.transform`).
  - `ResearchStrategy`: 연구할 수 있는 첫 기술이나 업그레이드 레벨.
  - `ArmyStrategy`: 전투 유닛을 훈련하고, 웨이브가 가장 가까운 아는 적 건물이나 유닛으로, 없으면 보이지 않는 적 시작 위치로, 그것도 없으면 가장 가까운 탐색하지 않은 셀로 공격 이동합니다.
- 결정 사이에 상태를 가진 전략은 `StateHashContributor`와 `SnapshotContributor`를 구현합니다.

### 2.7 스크립트

목표: 모든 기계에서 같은 결과를 내며 게임 안에서 도는 JavaScript.

1. `load`에서 `ScriptRuntime` 하나를 열고 `close`에서 닫습니다([2.7.1절](#271-런타임과-머신)).
2. 게임마다 스크립트 머신을 게임의 시스템 안에 만들고(게임이 닫힐 때 시스템이 닫음, [2.2.4절](#224-시스템-역할-단계)) 호스트 함수를 줍니다([2.7.2절](#272-호출과-값)).
3. 머신을 게임의 상태에 더합니다([2.7.4절](#274-스크립트-상태)).

```java
ScriptRuntime runtime = ScriptRuntime.open(context.getWork());
ScriptMachine machine = runtime.createMachine(new ScriptMachineSettings.Builder(seed).build());

machine.defineFunction("log", 1, call -> {
    log.info("SCRIPT: {0}", call.getString(0));

    return null;
});
machine.run("main.js", "log('hello');");
```

결과: 스크립트는 머신 자신의 스레드에서 돌며 호스트 함수를 부르고, 호출자는 호출을 기다립니다.

`sc4j-engine-script`는 게임 안에서 JavaScript를 돌립니다: WebAssembly로 빌드한 QuickJS를 wasmtime이 돌립니다. `sc4j-engine`을 거쳐 모드 API에 속합니다. 스크립트 머신은 게임을 모르며, 모드가 스크립트에 호스트 함수와 호스트 객체를 줍니다.

#### 2.7.1 런타임과 머신

- `ScriptRuntime.open(work)`는 시스템 속성 `org.fogofwarlabs.sc4j.wasmtime.librarypath`가 가리키는 폴더에서 wasmtime 라이브러리와 미리 컴파일한 QuickJS 빌드를 읽습니다: 설치본의 `lib/natives`(시작 스크립트가 정함)나, 모드 플러그인이 준비해 `run`과 모드의 테스트에 정하는 `build/sc4j-run/script-natives`.
- 머신의 스레드는 실행의 범위(`ModContext.getWork()`) 같은 주어진 작업 범위에 속합니다.
- 도구나 테스트는 자기 일 앞뒤로 런타임을 열고 닫습니다.
- 닫힌 런타임은 머신을 만들지 않습니다. 열려 있는 머신은 계속 동작하며, 마지막 머신이 닫힐 때 컴파일한 코드를 해제합니다.
- 한 런타임의 머신은 컴파일한 코드를 함께 쓰며, 런타임은 스레드에 안전합니다.
- `runtime.createMachine(new ScriptMachineSettings.Builder(seed).build())`는 `ScriptMachine`을 만듭니다.
- 머신은 무겁습니다: Windows가 시작할 때 확정하는 304 MiB 스택의 스레드 하나와, 스크립트 힙과 함께 커지는 저장소 둘. 머신은 게임마다나 격리된 모드마다 하나 만들며, 유닛이나 플레이어마다 만들지 않습니다.
- 설정:
  - 메모리 한도(`setMemoryLimit`, 기본값 64 MiB, 최대 192 MiB);
  - `Date`의 시계(`setClock`, 게임의 틱 같은 게임에서 나온 `ScriptClock`. 컴퓨터의 시계는 쓰지 않음);
  - `Math.random()`의 난수 생성기(`setRandom`);
  - 호출마다의 복구 지점(`setRecoveryPointPerCall`);
  - 디버그 빌드(`setDebuggable`).
- 한 게임의 참가자들처럼 일치해야 하는 머신은 같은 설정을 씁니다.

#### 2.7.2 호출과 값

호출:

- `evaluate(fileName, source)`는 전역 코드를 돌리고 완료 값을 돌려주며, `run(fileName, source)`는 돌리고 값을 버리고(함수로 끝나는 스크립트 파일), `call(name, arguments...)`는 전역 함수를 돌립니다.
- `defineFunction(name, argumentCount, call -> ...)`는 스크립트에 호스트 함수를 주며, 함수는 `ScriptCall`에서 인자를 읽습니다(`getInt`, `getDouble`, `getBoolean`, `getString`, `findPlainValue`, `getObject`). 여러 함수는 스크립트 API로 정의합니다([2.7.6절](#276-스크립트-api)).
- 호스트 함수가 `ScriptException`이나 `ScriptRefusalException`을 던지면 스크립트에서 오류가 던져집니다. 그 밖의 예외는 호출을 트랩으로 만듭니다.
- 모든 호출은 머신 자신의 스레드에서 돌고 호출자는 기다립니다. 호스트 함수는 머신을 다시 부를 수 있고, 호출이 도는 동안 다른 것은 머신을 부르지 않습니다.
- 스크립트의 오류는 오류 이름, 오류 메시지, 스크립트 스택을 가진 `ScriptException`입니다.
- `checkSyntax(fileName, source)`는 코드를 돌리지 않고 컴파일하며, `ScriptSyntaxProblem`(파일 이름, 오류 이름, 메시지, 줄, 열)을 돌려주고 컴파일되면 `null`입니다.

값은 배열과 객체 안까지 두 방향 모두 한 규칙을 따릅니다:

- Java `null`은 `undefined`(값 전체일 때만, 목록이나 맵 안에서는 안 됨), `ScriptNull.INSTANCE`는 `null`, `Boolean`은 불리언, `String`은 문자열, `List`는 배열, `String` 키의 `Map`은 항목 순서대로의 일반 객체입니다.
- 수는 `int` 범위의 정수이고 `-0`이 아니면 `Integer`로, 아니면 `Double`로 호스트에 옵니다.
- 호스트는 `Long`(2^53까지 정확), `Short`, `Byte`, `Float`, `int[]`, `double[]`도 넘길 수 있습니다.
- 함수, `Map` 객체, 게터를 가진 객체처럼 일반 값이 아닌 `evaluate`나 `call`의 결과는 코드가 돈 뒤 `TypeError`로 호출을 실패시킵니다.
- `ScriptPlainValueUtils.encode(value)`는 값을 바이트로 바꾸고 `decode(bytes)`는 되돌립니다. 네트워크 명령이나 저장한 게임에 씁니다. 값 하나가 아닌 바이트는 `IllegalStateException`을 던집니다.

#### 2.7.3 핸들과 예산

핸들:

- 스크립트는 Java 참조를 갖지 않습니다. `machine.createHandles(codec)`는 `ScriptHandles<T>` 풀을 만듭니다.
- 호스트 함수는 스크립트에 양수인 `pool.addObject(object)`를 주고, `call.getObject(index, pool)`로 객체를 다시 찾습니다.
- 핸들은 슬롯과 그 세대를 가리키므로, 지운 객체의 핸들은 슬롯이 다시 쓰인 뒤 아무것도 찾지 못합니다.
- 풀은 머신에 속합니다: 머신의 스냅샷과 상태 해시가 슬롯을 가지며, `ScriptHandleCodec`이 객체를 쓰고 읽습니다.

예산:

- `machine.setBudget(ScriptBudget.of(stepLimit, softFuelLimit, hardFuelLimit))`는 밖에서 온 모든 호출을 중첩 호스트 호출과 대기 작업까지 포함해 제한합니다(기본값 `ScriptBudget.UNLIMITED`. `withStepLimit`, `withFuelLimits`).
- 단계 한도에 이르거나 부드러운 연료 한도를 다 쓴 호출은 깨끗이 끝납니다(`ScriptBudgetException`).
- 단단한 연료 한도를 다 쓴 호출은 트랩이 되어(`ScriptTrapException`) 머신을 복구 지점(`markRecoveryPoint`, 또는 호출마다 하나)으로 되돌리거나, 복원할 때까지 쓸 수 없게 둡니다.
- 메모리가 모자란 호출은 `ScriptMemoryException`으로 끝납니다.
- 단계는 QuickJS의 인터럽트 확인 수를 세며 도는 코드에만 달려 있고, 연료는 Wasm 명령어 수를 세며 힙의 이력에도 달려 있습니다.
- `getLastCallUsage()`와 `getRunningCallUsage()`는 둘을 호출의 예산과 함께 줍니다(`computeStepShare`, `computeFuelShare`).

#### 2.7.4 스크립트 상태

- 같은 설정의 모든 머신에서, 모든 플랫폼에서 같은 호출은 같은 결과, 메모리, 연료를 줍니다.
- 스크립트 머신은 `SnapshotContributor`이자 `StateHashContributor`입니다: 이를 가진 시스템이 `attach`에서 머신의 범위로 게임에 등록하며(`Game.addStateContributor(name, machine, scope)`), 저장 게임, 리플레이 탐색, 롤백이 게임과 함께 복원합니다.
  - `StateScope.SHARED` 머신은 두 상태 해시에, 로컬 플레이어만을 위해 도는 머신 같은 `StateScope.MACHINE` 머신은 전체 상태 해시에만 들어가고, `StateScope.LOCAL` 머신은 해시에도 스냅샷에도 들어가지 않습니다.
- 게임의 난수 생성기를 줍니다(`setRandom(random)`): `Math.random()`마다 두 번 뽑으며, 틱 밖처럼 생성기가 거부하는 뽑기는 호출을 트랩으로 만듭니다.
- 없으면 머신은 설정의 시드로 시작해 머신 자신의 상태에 두는 엔진 `PcgRandom`에서 뽑습니다.
- 게임 밖에 둔 스크립트 머신은 `ScriptSnapshot`(`capture(machine)`, `restore(machine)`)으로 상태를 메모리에 담고 되돌립니다.
- 다른 QuickJS 빌드나 wasmtime 버전은 시뮬레이션을 바꿉니다([API 정책 4](api-policy.ko.md#4-결정성-리플레이-저장-게임)).

#### 2.7.5 디버깅과 DevTools

- 스크립트 머신의 디버그 빌드(`ScriptMachineSettings.Builder.setDebuggable(true)`)는 메모리, 연료, 상태 해시가 릴리즈 빌드와 다릅니다.
- `machine.findDebugger()`는 그 `ScriptDebugger`를 줍니다: 중단점, 단계 실행, 프레임, 범위, 값(`ScriptDebugValue`)을 가진 일시 정지.
- `ScriptInspector`(`org.fogofwarlabs.sc4j.engine.script.inspector`)는 Chrome DevTools Protocol의 `Runtime`과 `Debugger` 도메인으로 디버그 가능한 머신에 Chrome과 Edge DevTools의 콘솔과 디버거를 줍니다.
- 모드가 실행의 작업 범위로 검사기를 만들고(`new ScriptInspector(name, context.getWork())`) `start(port)`로 포트에서 시작합니다. 포트를 쓸 수 없으면 `IOException`을 던집니다. 권한은 필요 없습니다. 포트에 연결한 프로그램은 스크립트 머신에서 코드를 실행하고 추가된 도메인을 호출할 수 있으므로, 시작 옵션처럼 사용자가 요청할 때만 시작하세요.
- 실행이 끝날 때까지 `127.0.0.1`에서만 연결을 받고(포트 `0`은 빈 포트를 씀. 로그와 `findFrontendUrl()`이 `devtools://` 주소를, `findSocketUrl()`이 다른 프로그램이 쓸 프로토콜의 `ws://` 주소를 줌), 루프백 호스트와, 출처 없음, `devtools://`, 올바른 포트의 `http://127.0.0.1`/`http://localhost` 출처만 받습니다.
- 모드는 한 번에 대상 하나를 붙입니다(`attach(ScriptInspectorTarget)`, `detach(target)`):
  - 대상의 이름과 디버거;
  - 스크립트 파일의 소스(DevTools가 나열하고 거기에 중단점을 둠);
  - 선택적으로 실행 컨텍스트(`ScriptInspectorContext`: 콘솔 코드의 범위와 규칙. 콘솔의 입력 미리 보기 같은 검사를 다른 코드와 구별함. 기본값은 전역의 컨텍스트 하나. 범위가 전역 객체가 아닌 컨텍스트에서는 존재하지 않는 이름의 `typeof`가 `ReferenceError`를 던짐);
  - 모드 자신의 코드 파일(`isHostFile`). 오류 스택에서 빠지며, 그 `toString`과 `get`/`is`/`has` 메서드가 호스트 객체를 설명합니다.
- 콘솔 요청은 모드가 자기 스레드에서 머신의 호출 사이에 `runRequests()`를 부를 때까지 기다리거나, 디버거의 일시 정지 안에서 돕니다. `sendConsoleMessage`와 `sendException`은 머신의 로그 줄과 잡히지 않은 오류를 보냅니다.
- 5초 넘게 대기한 콘솔 요청은 실패합니다. `setRequestTimeout(duration)`으로 제한을 정하고, `null`이면 제한이 없습니다.
- 검사기가 처리하는 `Runtime`과 `Debugger`의 메서드는 [클라이언트 제어 6.5절](client-control.ko.md#65-runtime과-debugger)에 있습니다. 두 도메인의 다른 메서드는 모두 코드 -32601의 오류입니다.
- `awaitPromise`를 준 `Runtime.evaluate`와 `Runtime.callFunctionOn`은 프로미스가 완료되면 응답하며 시간 제한이 없습니다. 예산 초과 등으로 `await` 뒤의 코드가 중단되면 `failAwaited(target, exception)`를 호출하세요. 대기 중인 요청이 그 오류로 실패합니다. `returnByValue`를 주었는데 JSON으로 나타낼 수 없는 값이면 오류로 응답합니다.
- 클라이언트가 연결을 너무 느리게 읽어 로그 줄이 5,000줄 넘게 쌓이면 오래된 줄부터 삭제되고, 삭제된 줄 수를 적은 줄 하나로 대체됩니다. 응답, 오류, 도메인 이벤트는 삭제되지 않으며, 10,000개 넘게 쌓이면 연결을 닫습니다.
- `addDomain(ScriptInspectorDomain)`은 모드의 도메인을 프로토콜에 더합니다. 클라이언트는 그 메서드를 `<도메인>.<메서드>`로 호출합니다:
  - `handleRequest`가 요청(`ScriptInspectorRequest`)을 하나씩 `runRequests()`의 스레드에서 받습니다. 붙은 대상이 없을 때도 받지만, 디버거의 일시 정지 안에서는 받지 않습니다;
  - `getText`, `getInt`, `getDouble`, `getBoolean`으로 매개변수를 읽습니다. 숫자와 불리언은 매개변수가 없을 때의 기본값을 지정할 수도 있습니다. 잘못된 매개변수가 있으면 그 이름이 있는 오류로 요청에 응답합니다;
  - `reply(result)`, `fail(message)`, `failUnknownMethod()`로 호출 안에서 응답하거나, 나중에 임의의 스레드에서 응답합니다. `isConnected()`는 요청의 연결이 열려 있는지를 반환합니다;
  - `sendEvent(domain, event, parameters)`는 `<도메인>.enable`을 호출한 연결에 이벤트를 보냅니다.
- 머신은 콘솔 코드가 참가자를 갈라놓을 수 없는 곳(싱글 플레이 게임, 리플레이)에서만 드러내고, 디버그 빌드는 검사기가 붙을 수 있는 동안만 씁니다.

#### 2.7.6 스크립트 API

`ScriptApiDefinition`은 모드의 호스트 함수를 객체로 묶어 담고 스크립트 머신에 설치합니다:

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

- `createNamespace(name)`은 스크립트의 전역 객체인 `ScriptNamespace`를 만듭니다. `defineFunction`은 거기에 함수를, `createNamespace`는 안쪽 객체를 더합니다. `createHostNamespace(name)`은 프렐류드만 쓸 수 있는 객체를 만듭니다.
- `addPrelude(fileName, source)`는 머신마다 한 번 실행되는 모드의 스크립트 코드(프렐류드)를 더합니다. `addPrelude(fileName, owner, resourceName)`은 클래스 옆의 리소스에서 코드를 읽습니다.
- 프렐류드가 실행되는 동안 전역 객체 `host`가 모든 네임스페이스를 속성으로 가지며(`host.game`), 프렐류드는 멤버를 바꾸거나 더할 수 있습니다. 그 뒤 `host`는 제거되고, 스크립트의 네임스페이스와 그 안쪽 객체는 동결됩니다. 멤버는 열거되지 않습니다.
- `install(machine)`은 머신의 예산 안에서 실행됩니다. 프렐류드가 실패하거나 스크립트에 네임스페이스와 같은 이름의 전역이 이미 있으면 `ScriptException`을 던집니다. 스크립트를 실행하기 전에 설치하세요.
- 정의 하나를 여러 머신에 설치할 수 있습니다. 그래서 함수가 특정 머신의 상태를 가지고 있으면 안 됩니다. `call.getMachine()`이 호출한 머신을 반환합니다.
- `getFunctionSignatures()`와 `getPreludes()`는 내용을 정의한 순서대로 반환합니다. 저장 게임의 확인값 계산 등에 씁니다.
- `isHostFile(fileName)`은 파일이 정의에 속하는지를 반환합니다. `ScriptDebugger.setSkippedFiles`에 넘기고 `ScriptInspectorTarget.isHostFile`에 쓰세요.

함수의 예외:

| 예외 | 스크립트에서의 결과 |
|---|---|
| `ScriptException` | 그 종류와 메시지의 오류(`newError`, `newTypeError`, `newRangeError`). 잘못된 인수 등으로 함수 자신이 호출을 거절할 때 씁니다. |
| `ScriptRefusalException` | 그 종류와 메시지, `setProperty`로 정한 속성을 가진 오류. 비검사 예외이므로 함수가 호출하는 코드에서도 던질 수 있습니다. |
| 그 밖의 `RuntimeException` | 스크립트의 네임스페이스에서는 함수의 경로와 메시지를 가진 `Error`(예: `game.unit.getHealth failed: ...`). 함수와 머신마다 한 번 로그에 남습니다. 호스트 네임스페이스에서는 호출이 트랩이 됩니다. |
| Java의 `Error` | 호출이 트랩이 됩니다. |

스크립트가 받을 수 없는 결과도 두 종류의 네임스페이스 모두에서 호출을 트랩으로 만듭니다.

#### 2.7.7 스크립트 콘솔

- `ScriptConsole`(`org.fogofwarlabs.sc4j.engine.script.console`)은 `ScriptInspector`의 연결로 받은 코드를 실행하는 별도의 스크립트 머신입니다. 외부 프로그램이 보내는 테스트 코드 등에 씁니다.
- `ScriptConsole.open(name, work, inspector, apis)`은 스크립트 런타임을 시작하고 검사기의 대상이 됩니다. 검사기의 서버가 돌고 있어야 합니다. wasmtime 라이브러리가 없으면 `IOException`을 던집니다.
- 콘솔은 게임의 일부가 아닙니다. 저장 게임, 리플레이, 스냅샷, 상태 해시에 들어가지 않으며, 게임이 바뀌어도 `close()`를 호출할 때까지 열려 있습니다.
- `ScriptConsoleApi`는 스크립트 코드가 쓸 함수를 정의합니다. `define(definition)`에서 `ScriptConsoleDefinition`의 메서드를 호출합니다:
  - `createNamespace(name)`, `createHostNamespace(name)`, `addPrelude(...)`: 콘솔의 스크립트 API. 규칙은 [2.7.6절](#276-스크립트-api)과 같습니다. 함수는 모드의 스레드가 막혀 있는 동안 실행되므로 모드의 상태를 읽어도 됩니다;
  - `definePromiseFunction(namespace, name, argumentCount, operation)`: 프로미스를 반환하는 네임스페이스의 함수. `operation`은 호출(`ScriptConsoleCall`. `getArguments()`가 인수를 줌)과 `ScriptConsolePromise`를 받아 요청을 저장하기만 합니다. 모드가 나중에 요청을 처리한 뒤 프로미스의 `resolve(value)`나 `reject(message)`를 호출합니다;
  - `setBudget`과 `setMemoryLimit`: 제한(예: `ScriptBudget.ofSteps(steps)`). 기본값은 호출마다 5,000,000스텝, 메모리 64 MiB입니다.
- 프렐류드는 객체 `sc4j`도 쓸 수 있습니다. `host`, `console`, `sc4j`는 네임스페이스의 이름으로 쓸 수 없습니다.

```java
ScriptConsoleApi clockApi = definition -> {
    ScriptNamespace clockNamespace = definition.createNamespace("clock");

    clockNamespace.defineFunction("readTime", 0, call -> clock.getTime());
    definition.definePromiseFunction(clockNamespace, "wait", 1, (call, promise) -> clock.addWait(call.getArguments().getInt(0), promise));
    definition.addPrelude("clock.js", "clock.onStrike = listener => sc4j.on('strike', listener);");
};
```

- 이벤트: 프렐류드가 `sc4j.on(event, listener)`로 리스너를 등록하고(반환된 함수를 호출하면 제거됨), 모드가 `console.sendEvent(event, values...)`를 호출합니다. 리스너가 없는 이벤트는 스크립트를 실행하지 않습니다. 값을 계산하는 비용이 크면 먼저 `isListened(event)`를 확인하세요.
- 조건: `console.createCondition(expression)`은 식을 컴파일하고, `test()`가 그 식을 계산합니다. 프렐류드는 `sc4j.addCondition(function)`으로 함수를 추가하고 반환된 번호를 프로미스 함수에 넘기며, 그 함수의 `operation`은 `call.findCondition(index)`로 조건을 찾습니다.
- 콘솔 열기와 닫기, `runRequests()` 호출, 이벤트 보내기, 조건 확인, 프로미스 완료는 모두 같은 스레드에서 해야 합니다. 콘솔의 함수 안에서는 이벤트를 보내거나 프로미스를 완료할 수 없습니다.
- `console.log` 등 콘솔 함수의 로그 줄은 연결로만 보내지며 로그 파일에는 없습니다.
- 리스너의 오류는 연결에 예외로 전달되고 다른 리스너는 실행됩니다. 리스너가 제한을 넘으면 콘솔은 그 이벤트의 리스너를 모두 제거하고 로그 줄로 보고합니다.
- `await` 뒤의 코드가 제한을 넘으면 `awaitPromise`로 대기 중인 모든 요청이 그 오류로 실패합니다.
- `var`와 `function`으로 선언한 이름은 코드가 제한을 넘기 전까지 이후의 코드와 조건에서 쓸 수 있습니다. `let`, `const`, `class`로 선언한 이름은 그 평가 안에서만 쓸 수 있습니다. `globalThis`의 속성은 콘솔을 닫을 때까지 유지됩니다.
- async 함수를 호출하는 코드에는 `awaitPromise`를 주세요. 주지 않으면 함수의 오류가 보고되지 않습니다. 함수 밖에서 `await`를 쓰는 파일은 `(async () => {`, 파일 내용, 줄바꿈, `})()`를 이어 붙여, 역시 `awaitPromise`와 함께 보냅니다. 파일 앞에 줄바꿈이 없어야 오류의 줄 번호가 파일과 맞습니다.

### 2.8 리플레이와 저장 게임

목표: 모드의 게임을 리플레이로 기록하고, 저장하고, 다시 불러옵니다.

1. `load`에서 리플레이 형식과 저장 형식을 등록합니다([2.8.1절](#281-리플레이와-저장-형식)).
2. 게임마다 실행의 첫 리플레이 형식으로 기록하고 실행의 리플레이(`run.getReplays()`)에 저장합니다.
3. `ReplayPlayer`로 리플레이를 재생합니다([2.8.2절](#282-리플레이-재생)).
4. 틱 사이에 상태를 가진 게임의 모든 부분에 스냅샷 형태를 줍니다([2.8.3절](#283-모드-부분의-상태-스냅샷)).

```java
GameSetupCodec setupCodec = new GameSetupCodec(factions, List.of());
CommandRegistry<CommandType<?>> commands = ruleset.getCommands().getRegistry();

registration.registerReplayFormat(files -> new EngineReplayFormat(files.getIdentity(), commands, setupCodec));
registration.registerSaveFormat(files -> new EngineSaveFormat(files.getIdentity(), setupCodec));
```

결과: 실행이 엔진 형식(`.sc4r`)으로 리플레이를 기록하고 재생하며, 엔진 저장 형식으로 게임을 저장합니다. 파일은 저장 폴더의 `replays/`와 `saves/`에 갑니다.

예제: [`ExampleMod`](../mods/example/src/main/java/org/fogofwarlabs/sc4j/example/ExampleMod.java)(엔진 형식). 기본 클라이언트는 `GameFileListScene`으로 리플레이와 저장 게임을 나열합니다([2.5.13절](#2513-엔진-기본-클라이언트)).

#### 2.8.1 리플레이와 저장 형식

- `EngineReplayFormat`(`.sc4r`, 매직 `SC4R`)은 설정, 저장 게임에서 이어 한 게임의 시작 스냅샷, 그리고 모든 커맨드를 n틱마다의 상태 해시 검사점과 함께 기록합니다(`createRecorder(game, interval)`, 게임의 `Simulation`에 정함).
- `read`, `restoreStart`, `createInputs`가 이를 재생하고 불일치를 셉니다.
- `EngineSaveFormat`(매직 `SC4S`)은 게임의 상태를 저장합니다.
- 둘 다 정체성이 같아야 읽힙니다.
- 자기 형식은 `GameFileFormat`(`engine.file`)을 구현하며, 실행의 `GameFileContext`(`registerReplayFormat(context -> ...)`: 정체성, 게임 정의, 모드의 리소스 제공자)에서 만듭니다.

기록:

- 리플레이 형식은 기록도 합니다: `createRecording(start, checkpointInterval)`이 `GameRecording`을 주며, 이를 시뮬레이션의 기록기로 정하거나 네트워크 게임이면 `NetworkGameFactory.createRecorder(start)`에서 돌려줍니다.
- `GameFileStart`는 리플레이나 저장 게임을 쓸 바탕을 가집니다: 두 틱 사이의 게임, 세션 구성원(순서대로, 이름과 플레이어와 함께), 네트워크 세션의 규칙, 시각, `DataKey`별 모드 자신의 데이터.
  - 세션 없는 게임은 `GameFileStart.of(game)`, 네트워크 게임은 `NetworkGameStart.createFileStart(game)`이며, `with(key, value)`로 모드의 데이터를 더하고, `findMember(player)`가 플레이어의 구성원을 줍니다.
  - 녹화나 저장 시각은 앱이 정합니다(`Builder.setRecordingMillis(epochMillis)`, `withRecordingMillis(epochMillis)`. 없으면 `GameFileSummary.NO_RECORDING_TIME`). 기본 로컬 게임 씬은 지금 시각을, 네트워크 게임은 호스트의 시작 시각(`NetworkGameStart.getStartMillis()`)을 정하므로 모든 기계가 같은 리플레이를 쓰며, `simulate` 태스크는 정하지 않습니다.
- `GameFileSummary`는 맵, 틱, 플레이어 말고도 세션 구성원(`getMembers()`: 이름과 슬롯, 관전자는 슬롯 없음)과 녹화 시각(`getRecordingMillis()`)을 가집니다. 엔진 리플레이 형식은 둘 다 쓰고, 자기 형식은 요약의 생성자에 넘깁니다.
- 엔진 형식의 `readSummary`는 다른 모드 버전이나 내용의 파일도 읽습니다: `GameFileSummary.findMismatch()`가 다른 부분을 말합니다(실행 자신의 정체성이면 `null`). `read`는 그래도 거부하고(`SessionIdentityException`), `GameFileListScene`은 그 파일을 회색으로, 다른 버전이라고 표시해 보여 줍니다.
- 기록기는 채팅 줄처럼 게임이 돌리지 않는 세션 커맨드도 `Simulation.recordSessionCommand`와 `TickRecorder.recordSessionCommand`로 받습니다.
- 네트워크 세션은 플레이어의 이탈을 그것이 적용되는 틱의 그 플레이어 입력에 넣습니다: 플레이어의 커맨드처럼 실행되고 기록되며 `PlayerDepartedEvent`를 알리는 `DepartureCommandType`의 커맨드(`DepartureCommand`, 페이로드 없음)입니다.
  - 참가자는 이 커맨드를 보낼 수 없습니다: 그 id `DepartureCommandType.ID`는 어떤 `CommandRegistry`에도 없습니다.
  - 관전자의 이탈은 플레이어 없는 세션 커맨드로 기록기에 닿습니다.
  - 구성원이 떠난 방식과 이유는 세션에 남습니다(`PeerDeparture`, `PeerDepartureListener`). 이것은 기계마다 다를 수 있습니다.
- 모드는 첫 리플레이 형식인 `run.getReplays().findWritingFormat()`으로 기록합니다. 등록한 형식이 없으면 `null`입니다.

실행의 리플레이와 저장 게임:

- `run.getReplays()`와 `run.getSaves()`는 각각 `GameFileLibrary`(`engine.file`)입니다: 폴더(`replays/`, `saves/`)와 그 종류의 모드 형식을 가지며, 첫 형식이 새 파일을 씁니다. 자기 폴더를 가진 모드는 직접 만듭니다: `new GameFileLibrary(folder, formats)`.
  - `list()`는 폴더에서 형식이 읽는 파일을 `GameFileEntry`로, 최근 녹화부터 줍니다(`getRecordingTime()`: 파일에 든 시각, 없으면 파일 시각).
  - `findEntry(file)`은 사용자가 고르거나 놓은 파일처럼 다른 곳에 있는 파일의 항목을 읽습니다. 알아보는 형식이 없으면 `null`입니다.
  - `store(contents)`는 게임을 녹화 시각의 이름(`createName`, `game-yyyyMMdd-HHmmss`, 이름이 있으면 번호를 붙임)으로 저장하고, `store(contents, baseName)`은 고른 이름으로 저장하며 그 이름의 파일을 바꿉니다. 둘 다 쓴 파일을 돌려줍니다.
  - `rename(entry, baseName)`은 저장된 게임의 이름을 바꿉니다. 복사와 삭제는 파일에 합니다: `entry.getFile().delete()`.
  - `readPlayback(file)`과 `readSave(file)`은 폴더 안이나 다른 곳의 파일을, 그것을 알아보는 형식으로 읽습니다.
- `AutomaticReplay`는 진행 중인 게임의 리플레이를 스스로 저장하며, 늘 같은 파일에 씁니다: `new AutomaticReplay(run.getReplays(), recording::write)`, 또는 마지막 게임의 리플레이 같은 `LocalFile` 하나.
  - `storeAtEnd()`는 끝에서 한 번 저장합니다. `storeStalled()`는 틱이 멈춘 동안 그때까지의 커맨드를 저장하며, `TickWatch.Listener.onTickStalled`(`SceneClient.getTickWatch()`)에서 호출합니다.
  - `findStored()`는 그 파일을 주며, 처음 쓰기 전에는 `null`입니다. 새 게임에는 새 인스턴스를 씁니다.

저장:

- 저장 형식은 게임을 저장하고 불러옵니다: `writeSave(start)`는 `GameFileStart`의 게임을 두 틱 사이에 파일로 쓰고, `readSave(contents)`는 `SavedGame`을 돌려주며 그 `createGame(games)`가 저장된 상태로 설정의 게임을 만듭니다. 그 게임은 부른 쪽이 닫습니다.
- 모드는 첫 저장 형식으로 저장합니다. `writeSave`는 두 틱 사이에 돌며, 내용을 저장하는 일은 다른 스레드에서 해도 됩니다:

```java
GameFileLibrary saves    = run.getSaves();
GameFileStart   start    = GameFileStart.of(game).withRecordingMillis(System.currentTimeMillis());
byte[]          contents = saves.writeSave(start);

run.getContext().getWork().getBlocking().submit("store save", () -> saves.store(contents));
```

- 엔진 저장 형식은 시작의 구성원과 시각을 둡니다(`EngineSave.getMembers()`, `getSavingMillis()`). 그래서 불러온 세션 게임도 자기 플레이어를 압니다.

#### 2.8.2 리플레이 재생

재생기:

- `ReplayPlayer`는 클라이언트 없이 리플레이를 재생하고, 일시 정지하고, 속도를 바꾸고, 탐색합니다.
- 스냅샷 간격이 탐색이 뒤로 갈 수 있는지 정합니다:
  - 앞으로만 가는 재생기(`ReplayPlayer.FORWARD_ONLY`)는 시뮬레이션을 직접 돌리고, 돌린 모든 틱을 기록하며(실시간 게임이 이렇게 리플레이를 기록할 수 있음), 앞으로만 탐색합니다.
  - 시뮬레이션 하나 위에 만든, 스냅샷할 수 없는 게임(`Game.canSnapshot`)의 재생기도 같습니다. 시작들의 팩토리로 만든 재생기는 다시 시작해서 뒤로 탐색합니다.
  - 실시간 게임, 헤드리스 실행, 그 밖에 앞으로만 재생하는 것은 앞으로만 가는 재생기를 씁니다.
  - 간격이 1 이상이면, 스냅샷할 수 있는 게임을 `Timeline`으로 재생합니다. 그 틱은 기록되지 않고, 간격마다 스냅샷을 담습니다(`new ReplayPlayer(game, inputs, endTick)`은 `DEFAULT_SNAPSHOT_INTERVAL`로 뒤로 탐색).
- 입력이 끝을 정할 수 있으며(`ReplayEnd`), 일시 정지는 틱을 돌리지 않거나 멈춘 채로 틱을 돌립니다(`ReplayPlayer.PauseMode`).

형식으로 재생:

- 리플레이 형식은 `readPlayback(contents)`로 재생합니다: 설정, `restoreStart`, `createInputs`, 그리고 모드의 재생 게임 같은 `GameFactory` 위의 `createPlayer(games, snapshotInterval)`를 가진 `GamePlayback`.
- `createPlayer`는 요청받은 간격을 재생기에 넘기며, `play-replay`는 `ReplayPlayer.FORWARD_ONLY`를 요청합니다.
- 기본으로 게임마다 자기 설정(`createSetup()`)으로 만들어 리플레이의 시작으로 가져간 뒤, 리플레이의 입력으로 끝 틱까지 재생합니다.
- 재생을 직접 이끄는 게임은 `createStart(games)`를 재정의합니다:
  - 돌려준 시뮬레이션에 더한 리스너는 준비 틱을 받지 못하므로, 준비 틱을 돌리기 전에 시뮬레이션에 틱 리스너를 더합니다(`TickListener.onSetupTick`);
  - 끝도 정하는 시뮬레이션과 입력을 가진 `ReplayStart`를 돌려주며, `restoreStart`와 `createInputs`는 필요 없습니다.
- 재생 하나로 게임을 몇 개든 재생합니다.
- `createStart`나 `createPlayer`가 만든 게임은 그 시작과 함께 닫힙니다. 재생할 게임을 직접 만든 모드는 직접 닫습니다.

뒤로 탐색:

- 스냅샷할 수 없는 게임의 뒤로 탐색은 설정으로 새 게임을 만들어 재생을 다시 시작하고 표적까지 앞으로 재생합니다.
- `ReplayPlayer.Listener`는 다시 시작(`onRestarted`: 뷰를 새 게임으로 옮기고, 팩토리가 만든 호스트 자신의 런타임을 새 시작으로 바꿈)과 탐색의 모든 틱(`onSeekProgress`)에 호출됩니다.
- 입력의 열린 스트림처럼 시뮬레이션 밖의 자원을 가진 게임의 시작은 그것을 푸는 동작을 가집니다(`new ReplayStart(simulation, inputs, end, closeAction)`).
  - 재생기는 바뀐 시작을 리스너의 `onRestarted` 뒤에 닫고, 마지막 시작은 소유자가 부르는 `ReplayPlayer.close()`에서 닫습니다.
- 재생기의 타임라인은 스냅샷을 최대 `ReplayPlayer.DEFAULT_SNAPSHOT_BYTE_LIMIT`(256 MiB)까지 가집니다(`Timeline.setSnapshotByteLimit`, `TimelineCosts.getSnapshotBytes`).
  - 넘으면 오래된 것을 솎아 내고 시작 스냅샷과 가장 새 스냅샷을 남기므로, 먼 과거로의 탐색은 더 많은 틱을 돌립니다.
- 실패한 틱이나 그 이전 틱으로 탐색하면 실패가 끝나고(`Simulation.isFailed`) 거기서 이어 재생합니다. 같은 입력은 같은 틱에서 다시 실패합니다.
- 뒤로 탐색 방식(`setSeekBackMode`, `ReplayPlayer.SeekBackMode`)은 멈춘 채로 돈 틱을 정합니다:
  - `REPEAT_HELD_TICKS`(기본값)는 다시 멈춘 채로 돌립니다;
  - `DROP_HELD_TICKS`는 버리므로 새 경로는 리플레이에 기록된 틱만 돕니다: 다시 시작은 새 경로를 시작하고, 스냅샷할 수 있는 게임은 표적과 첫 멈춘 틱 중 앞선 것 이전에서 복원하고 그 뒤의 경로를 버립니다.

여러 갱신에 걸친 탐색:

- `ReplayPlayer.seek`는 탐색을 바로 돌립니다.
- `requestSeek`는 바로 복원하거나 다시 시작하고(표적이나 그 앞의 가장 가까운 스냅샷, `Timeline.findSnapshotTick`), 틱은 다음 갱신들에서 각각 탐색 예산까지만 돌리므로(`setSeekBudget`, `DEFAULT_SEEK_BUDGET` 50 ms, 최소 한 틱) 클라이언트가 막히지 않습니다(`isSeeking`, `getSeekTarget`, `cancelSeek`).
- 탐색과 다시 시작은 돌린 틱을 보여 주지 않으므로(`TickEffects.setPresenting`) 그 소리는 재생되지 않습니다. 탐색한 틱 뒤의 틱은 다시 효과를 재생합니다.
- `ReplayPlayer.update(elapsed, tickGate)`는 요청된 탐색의 틱을 포함해 틱마다 먼저 관문(`BooleanSupplier`)에 묻고, 거부한 첫 틱에서 멈추므로, 호스트는 자기 예산을 지킵니다.

#### 2.8.3 모드 부분의 상태 스냅샷

- 저장 게임, 리플레이 탐색, 타임라인 복원은 상태 스냅샷(`StateSnapshot`)에서 게임을 다시 읽습니다.
- 틱 사이에 상태를 가진 모드 게임의 모든 부분은 `StateHashContributor` 옆에 `SnapshotContributor`를 구현합니다.
  - 값을 정해진 순서로 `StateSnapshotWriter`로 씁니다(`writeInt`, `writeLong`, `writeFloat`, `writeBoolean`, 배열 `writeInts`, `writeLongs`, `writeFloats`, `writeShorts`, `writeBooleans`, `writeBytes`, 참조 `writeType`, `writePlayer`).
  - 같은 순서로 `StateSnapshotReader`로 다시 읽습니다.
  - `float`는 원시 비트로 쓰고 읽고 해시하므로(`writeFloat`, `readFloat`, `StateHash.mixFloat`) 모든 NaN 페이로드와 두 0이 그대로 돌아옵니다.
- 개체별 상태는 시스템이 선언하는 열(`declareColumns`)이나 모드가 더하는 열(`GameDefinition.Builder.addColumn`)에 있으며, 풀이 이를 해시하고 스냅샷합니다.
- 시스템은 그 밖의 상태를 `attach`에서 `Game.addStateContributor(name, part, scope)`로 등록하고, 게임은 등록된 부분을 등록 순서로 해시하고 쓰고 읽습니다.
  - 부분의 계약이 게임이 그것을 두는 곳을 정합니다([3.1.2절](#312-상태-범위)): `StateHashContributor`는 상태 해시에, `SnapshotContributor`는 스냅샷에, `LocalSnapshotContributor`는 로컬 구역에 두고, `LocalStateRebuilder`는 복원 뒤에 호출합니다.
  - 범위는 어느 해시가 부분을 담는지 정합니다. `StateScope.LOCAL` 부분은 두 해시에도, 스냅샷의 공유 부분에도 들어가지 않습니다.
  - 이름은 상태 해시 분해가 보여 주는 이름입니다. 게임 안에서 하나뿐이고, 게임 자신의 부분 이름(`clock`, `random`, `content`, `relations`, `outcome`, `events`, `terrain`, `lifecycle`)이 아니며 `content `나 `pool `로 시작하지 않습니다.
  - 부분은 한 번만, 시스템이 붙는 동안에만 등록됩니다. 상태 해시는 그 뒤에만 계산됩니다.
  - 같은 키로 다른 시스템을 바꾸는 시스템은 그 자리에 붙으므로 그 부분들도 그 자리를 지킵니다.
- 어떤 게임에서 스냅샷 형태 없는 상태를 가진 부분은 거기서 `canSnapshot()`에 `false`를 답합니다.
  - `Game.canSnapshot()`은 등록된 모든 스냅샷 부분에 묻고, 복합 부분은 `SnapshotContributor.isSnapshotReady(part)`로 자기 부분에 묻습니다. `SnapshotContributor`가 아닌 등록된 상태 해시 부분도 스냅샷할 수 없게 합니다.
  - 스냅샷할 수 없는 게임은 모든 담기와 복원이 거부하므로 앞으로만 돕니다.
- 배열은 같은 길이의 부분 자신의 배열로 읽거나(`readInts`, `readLongs`, `readFloats`, `readShorts`, `readBooleans`, `readBytes`), 스냅샷이 길이를 정하는 새 배열로 읽습니다(`readIntArray`, `readByteArray`).
  - 읽기는 그 길이를 아직 읽지 않은 바이트와 비교하므로, 깨진 길이는 배열을 만들기 전에 `IOException`으로 실패합니다.
- 스냅샷이 크기를 정하는 다른 타입의 목록이나 배열은 그 크기의 무엇을 만들기 전에 `readCount(minimumItemSize)`(항목 하나의 최소 바이트)로 크기를 읽습니다(엔진 값 코덱 `SplashProfile.CODEC`, `LevelCost.CODEC`, `WeaponMount.LIST_CODEC`, `TargetFilter.CODEC`이 그렇게 함).
- 게임에 없을 수 있는 부분(맵이나 설정에 따른 부분)은 값 앞에 있는지를 쓰고, `if (writer.writePresence(part)) { part.writeSnapshot(writer); }`, `if (reader.readPresence(part, "part name")) { part.readSnapshot(reader); }`로 읽습니다.
  - 읽기는 게임에 그 부분이 없는데 스냅샷에 있거나 그 반대이면 부분 이름을 가진 `IOException`으로 거부합니다.
- 값의 선택 필드처럼 스냅샷이 있는지를 정하는 값도 `writePresence`로 쓰고 `readBoolean()`으로 읽습니다.
- 부분은 자기 값 안에 다른 부분을 `StateSnapshotWriter.writePart(contributor)`로 씁니다.
- 변경을 추적하는 기여자는 `getSnapshotRevision()`에서 리비전을 돌려줍니다. 리비전은 쓰는 값이 바뀔 때마다와 `readSnapshot`마다 바뀌며, 다른 값으로 돌아오지 않습니다(기본값 `SnapshotContributor.UNTRACKED_REVISION`은 아무것도 추적하지 않음).
  - 같은 게임의 기준 담기를 가진 담기(`StateSnapshotBuffer.capture(game, hashed, reference, listener)`. 타임라인은 가장 새 스냅샷을 씀)는 리비전이 그대로인 부분의 바이트를 다시 쓰게 하지 않고 복사합니다.
  - `SnapshotPartListener`는 부분마다 시작, 바이트, 복사 여부를 받습니다.

스냅샷의 로컬 구역은 [3.1.3절](#313-롤백에서-머신별-상태)에 있습니다.

게임 밖의 값:

- `SimulationState`(`SimulationControl.saveState()`, 클라이언트 제어의 [저장한 상태](client-control.ko.md#52-저장한-상태))는 정지한 게임의 스냅샷과, 기다리는 커맨드와 카메라 같은 게임 밖의 값을 담습니다.
- 그런 값을 가진 클래스는 `StatePart`를 구현하고 `Simulation.addStatePart`로 추가합니다. `saveValues()`는 값을 되돌리는 동작을 반환합니다.
  - `GameScreen`은 자기 카메라, 선택, 명령 페이지를 추가합니다. `ControlGroups`와 `ViewJumps`처럼 모드가 쓰는 그 밖의 부분은 모드가 추가합니다.
  - 시뮬레이션의 기록기나 입력이 `StatePart`를 구현하면 추가하지 않아도 포함됩니다. `GameRecording`은 모두 `StatePart`입니다. 기록기가 구현하지 않는 게임은 상태를 저장하지 않습니다.
  - 클라이언트 시간은 되돌아가지 않으므로, 클라이언트 시간으로 잰 값은 그 시간에 상대적인 값으로 저장합니다(`DoublePressDetector.savePresses`).

### 2.9 네트워크 게임과 Beacon.Link 방

목표: 로컬 네트워크나 Beacon.Link로 여러 기계가 함께 하는 게임.

1. `RoomNetwork`를 엽니다: 로컬 네트워크는 `run.createLanRooms()`, Beacon.Link는 `new LinkRoomNetwork(beaconLink)`([2.9.4절](#294-방과-로비)). 권한이 필요 없습니다.
2. `RoomSessionFactory`로 방을 열거나 목록의 방에 참가합니다. `RoomSession`이 나옵니다.
3. 세션으로 게임을 이끕니다: 프레임마다 폴링하고, 방이 준비되면 시작합니다([2.9.5절](#295-네트워크-게임-드라이버)).
4. `SessionFactory.createNetwork`로 클라이언트에 세션을 보여 줍니다.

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

결과: 로컬 네트워크의 다른 기계가 방을 찾아 참가하고 게임을 락스텝으로 합니다. `session.poll()`은 프레임마다 네트워크를 돌리고, `session.isReadyToStart()`가 되면 `session.start(seed)`가 게임을 시작합니다.

엔진 방 부품이 모드의 게임에 이 단계를 해 줍니다([2.9.4절](#294-방과-로비)): [`RoomSession`](../sc4j-engine-net/src/main/java/org/fogofwarlabs/sc4j/engine/net/room/RoomSession.java), [`GameChat`](../sc4j-engine-net/src/main/java/org/fogofwarlabs/sc4j/engine/net/room/GameChat.java), [`NetworkGameSettings`](../sc4j-engine-net/src/main/java/org/fogofwarlabs/sc4j/engine/net/room/NetworkGameSettings.java), [`ModRoomRules`](../sc4j-engine/src/main/java/org/fogofwarlabs/sc4j/engine/mod/room/ModRoomRules.java), 그리고 `NetworkGameSettings.createTurnRateData`를 쓰는 [`ModGames.createRoomRules`](../sc4j-engine/src/main/java/org/fogofwarlabs/sc4j/engine/mod/ModGames.java).

예제: [`ExampleGames`](../mods/example/src/main/java/org/fogofwarlabs/sc4j/example/game/ExampleGames.java)는 기본 방 규칙을 씁니다. [`ExampleNetworkGameTest`](../mods/example/src/test/java/org/fogofwarlabs/sc4j/example/game/ExampleNetworkGameTest.java)는 방의 게임을 UDP로 합니다.

#### 2.9.1 모듈

- `sc4j-net`은 시뮬레이션 없는 네트워크 계층입니다(패키지 `org.fogofwarlabs.sc4j.net`: 링크, 포트, `udp`, `reliable`, `transfer`, `discovery`).
- `sc4j-engine-net`은 그 위의 게임 계층이며(`engine.net.transport`, `engine.net.lobby`, `engine.net.room`, `engine.net.game`) 락스텝 게임을 돌립니다: 모든 기계가 시뮬레이션을 돌리고 턴마다 커맨드를 주고받습니다.
- `sc4j-beaconlink-api`는 Beacon.Link와 커뮤니티 인터페이스를(`beaconlink.api`, `beaconlink.api.community`), `sc4j-beaconlink-chat`은 채널 채팅(`beaconlink.chat`)을 가집니다.
- 모드는 `sc4j-engine`을 거쳐 이들을 받습니다.
- 그 뒤의 모듈(Beacon.Link 클라이언트, `sc4j-net-nat`의 포트 매핑과 방화벽 검사)은 모드에 닫혀 있습니다. 모드 자신의 소켓은 `NetworkAccess`가 줍니다([2.17.5절](#2175-모드-자신의-소켓)).

#### 2.9.2 네트워크, 포트, 인증

- `GameNetwork<A>`: 포트로 나눠 쓰는 데이터그램 링크 하나(`DatagramPorts`), 주소의 전송 형태(`AddressCodec`), 피어의 도달 가능성(`PeerReachability`).
- `LanNetwork`는 UDP 소켓 하나(호스트는 포트 6120, `LanNetwork.DEFAULT_PORT`)이고 주소는 `NetworkAddress`이며(`NetworkAddress.parse("192.168.0.7", 6120)`. IP 주소만 받고 호스트 이름은 받지 않음), `LinkNetwork`는 Beacon.Link 세션입니다.
- `LanNetwork`의 모든 데이터그램은 엔진 로컬 네트워크의 표시로 시작하며, 표시가 없는 것은 버려집니다. 그래서 다른 프로그램과 통신하지 않고 권한도 필요 없습니다.
- 포트: 1 로비, 2 게임, 3 전송, 4 방 찾기, 5 게임 메시지. 16부터 255까지(`GameNetwork.FIRST_MOD_PORT`)는 모드의 것입니다.

로컬 네트워크의 게임 데이터그램:

- `GameNetwork.isAuthenticated()`는 `LanNetwork`에서 `false`, `LinkNetwork`에서 `true`입니다(채널이 암호화됨).
- 자체 인증이 없는 네트워크에서는 호스트가 시작 때 32바이트 방 키를 뽑아 시작과 함께 보냅니다. 그 뒤 모든 게임 데이터그램 끝에 그 키와 포트로 만든 16바이트 태그가 붙으며(`AuthenticatedDatagramLink(link, key, port)`), 올바른 태그가 없는 데이터그램은 버려집니다.
- `NetworkGameStart.createTransport`는 게임 포트의 태그를 더하고, `createAuthenticatedLink(link, port)`는 게임의 다른 링크에 포트의 태그를 더합니다. `isAuthenticatedByRoomKey()`는 게임이 태그를 쓰는지 돌려줍니다.
- 태그는 로비에 참여하지 않은 기계를 막습니다. 로비 자체는 암호화되지 않습니다.

#### 2.9.3 신뢰 스트림

- `ReliableStream`, `ReliablePort`, `MessageFraming`: 어느 링크 위에서든 순서가 있고 확인되는 메시지(로비가 씀). `RoundTripEstimator`가 재전송 시간 제한을 정합니다.
- 스트림은 원격 끝의 데이터그램이 10초 동안 없으면 실패합니다(`ReliableStream.TIMEOUT_MILLIS`).
- `ReliableStream.NO_TIMEOUT`으로 만든 스트림(`new ReliableStream(link, remote, clock, timeoutMillis)`, `new ReliablePort(link, clock, accepting, timeoutMillis)`)은 실패하지 않으며, 원격 끝이 사라졌는지는 소유자가 정합니다.
- 모든 데이터그램은 두 끝의 스트림 id를 실으므로, 같은 두 주소 사이의 옛 스트림의 데이터그램은 새 스트림에 닿지 않습니다. 스트림을 받는 포트에서는 원격 끝의 새 스트림이 열린 스트림을 대신하며, 포트는 닫혔거나 모르는 스트림의 데이터그램에 닫기로 답합니다.

#### 2.9.4 방과 로비

방 디렉터리:

- `RoomDirectory<A>`(패키지 `discovery`): `publish(RoomDescription, password)`는 `PublishedRoom`을, `search()`는 `RoomSearch<A>`(`getRooms()`는 같은 정체성, `getOtherRooms()`는 `FoundRoom.findJoinRefusal()`을 가진 다른 버전, `isComplete()`)를, `join(room, password)`는 `RoomJoin<A>`를 돌려줍니다. 소유자가 `poll()`을 부릅니다.
- `LanRoomDirectory(network, clock, identity)`는 루프백과 모든 브로드캐스트 주소의 포트 6120에 직접 묻습니다(또는 주어진 대상에). `LinkRoomDirectory(linkNetwork)`는 Beacon.Link에서 같은 일을 합니다. `RoomNetwork`는 자기 방을 위해 이 둘을 엽니다.
  - 물러난 LAN 방은 진행 중인 검색에서 바로 사라집니다(`RoomSearch.isWithdrawn(room)`).
- `RoomJoin.direct(address, password)`는 입력한 주소로 참가합니다.
- `PublishedRoom.isCheckingPassword()`(기본값 `false`)는 Beacon.Link처럼 네트워크가 참가자의 비밀번호를 스스로 검사하는지 돌려줍니다. 그러면 호스트의 로비는 다시 검사하지 않습니다.
- `RoomList<A>(directory, clock, searchIntervalMillis)`는 방 화면의 목록을 유지합니다: `update()`는 간격마다 검색을 돌리고 검색이 끝났을 때 `true`를 돌려주며, `refresh()`는 바로 검색을 시작합니다. 물러난 방은 바로 빠지므로 `update()`마다 `getRooms()`를 보여 줍니다.
- `RoomDescription`: 방, 호스트, 맵 이름, 구성원, 수용 인원, 시작 여부, 비공개 여부, 최대 64바이트의 모드 데이터.

방 상태:

- `RoomState`(패키지 `lobby`)는 `GameSetup`의 초안이며 모든 구성원에게 같습니다: 맵, `RoomSlot`(`SlotState` `OPEN`, `CLOSED`, `HUMAN`, `COMPUTER`. 팀, 색, 진영, 슬롯 옵션), `RoomMember`(슬롯 없는 구성원은 관전), 수용 인원, `GameOptions`, `SessionRules`.
  - 사본은 한 부분만 바꿉니다: `withSlot`, `withSlots`, `withCapacity`, `withMap`, `withOptions`, `withRules`, `withMember`, `withJoined`, `withoutMember`.
- `RoomChange.takeSlot`, `observe`, `ready`, `faction`, `team`, `color`, `slotOption(slot, option, value)`와 `slotOptions(slot, values)`(슬롯 자신의 `GameOptions`. 이미 가진 것에 합쳐짐. 설정 코덱이 쓰고 `RoomRules.createSetup`이 읽음).
- 호스트만: `slotState`, `swapSlots(first, second)`(두 슬롯이 차지한 것을 맞바꾸고 각자 팀, 색, 진영은 유지. 옮겨진 구성원은 준비 상태가 아님), `map`, `option`, `options`, `rules`.
- `RoomRules`(기본값 `StandardRoomRules`. 모드가 상속함)가 정합니다:
  - `allows`;
  - `resolve`: 허용된 변경에 호스트가 둘 방. 예를 들어 호스트가 고른 슬롯에 놓는 팀 요청이나 맞바꾸기. 기본은 변경 그대로가 주는 방, 없으면 `null`;
  - 참가와 떠남도 정합니다(호스트만 만드는 `RoomChange.join()`, `RoomChange.leave()`): 거부된 참가는 `JoinRefusal.ROOM_FULL`로 끝나고, 떠남은 거부되지 않으며, 규칙이 호스트를 거부하는 방은 열리지 않습니다(`IllegalArgumentException`);
  - `isReadyToStart`, `createSetup(room, seed)`;
  - 공개하는 맵 이름(`describeMap`, 기본값은 방의 `MapReference` 이름. 방 목록이 보여 줌)과 공개하는 모드 데이터(`describe`).
- 모드의 옵션(턴 속도, 게임 속도)은 네트워크의 방 데이터가 아니라 방을 거칩니다.
- `RoomMember.getMapProgress()`(0부터 100)는 구성원이 방의 맵을 얼마나 받았는지입니다: 손님이 받는 동안 알리고(`MapExchange.getProgress()`) 모든 구성원이 방에서 봅니다.

로비:

- `LobbyHost(network, clock, identity, setupCodec, maps, rules, room, name, password)`와 `LobbyGuest(network, join, clock, identity, setupCodec, maps, name)`: 둘 다 네트워크의 로비 포트 위의 `GameLobby<A>`이자 엔진 기본 `GameStartSource<A>`입니다.
- `request(RoomChange)`, `sendChat(text)`, `getChat()`, 호스트의 `kick(peer)`, `publish(directory, roomName)`(설명을 최신으로 유지하고 시작 때 거둠), `isReadyToStart()`, `start(seed)`(`NetworkGameStart`).
- `addListener(LobbyListener)`, `removeListener`: 리스너는 알린 방(`onRoomChanged(previous, current)`), 들어오고 나간 구성원, 구성원의 맵 상태와 진행, 채팅 줄, 로비 상태, 시작에 로비 자신의 호출 안에서 호출됩니다.
- `NetworkGameStart.withRoom(room)`은 다른 방을 가진 시작을 줍니다. 예를 들어 게임 자신의 규칙이 시작 때 자리를 정한 방입니다. 세션 id, 방 키, 설정, 경로는 그대로입니다.
- `JoinCheck`는 다른 프로토콜, 다른 정체성, 시작했거나 가득 찬 방, 틀린 비밀번호를 거부합니다(`JoinRefusal`).
- `findFailure()`(`LobbyFailure`: `REFUSED`, `HOST_UNREACHABLE`, `MEMBER_UNREACHABLE`, `CONNECTION_LOST`, `KICKED`)는 참가가 끝난 이유를 알려 줍니다.
- 손님은 닿지 않는 구성원에 최대 `LobbyGuest.MEMBER_RETRY_MILLIS`마다 한 번 다시 연결하며, 앞선 구성원이 `LobbyGuest.MEMBER_TIMEOUT_MILLIS` 동안 닿지 않을 때만 `MEMBER_UNREACHABLE`로 떠납니다.
- 호스트가 손님 없이 알린 방은 그 손님의 로비를 `CONNECTION_LOST`로 끝냅니다.

방 세션(패키지 `engine.net.room`):

- `RoomNetwork<A>`(패키지 `net.discovery`)는 방을 찾고, 열고, 참가합니다. 로컬 네트워크(`LanRoomNetwork`)와 Beacon.Link(`LinkRoomNetwork`)에서 쓰는 법이 같습니다.
  - `update()`, `getRooms()`, `refresh()`는 `RoomList`의 것처럼 동작하며, `isSearchFailed()`는 마지막 검색이 물을 곳이 없었는지 돌려줍니다.
  - `getState()`는 `RoomNetworkState`(`CONNECTING`, `READY`, `FAILED`, `CLOSED`)이고, `describeFailure(locale)`는 아무에게도 닿지 않는 이유를 말합니다.
  - 열린 방은 방 네트워크가 닫힌 뒤에도 자기 연결을 유지하며, Beacon.Link에서는 세션도 유지합니다.
- `RoomSessionFactory`는 방을 열거나(`host(rooms, rules, room, hostName, password, roomName)`: 방 목록에 게시된 `LobbyHost`) 방에 참가하고(목록에서는 `join(rooms, found, password, name)`, 입력한 주소로는 `join(rooms, RoomJoin.direct(address, password), name)`: `LobbyGuest`) `RoomSession`을 줍니다. 둘 다 모드 자신의 `GameNetwork`도 받습니다.
- `RoomSession`은 로비 위의 `NetworkGame`이며 부품은 `NetworkGameFactory`, 기본은 `StandardNetworkGameFactory`에서 옵니다: 링크, 타임아웃, 스냅샷 간격은 `NetworkGameSettings`를 따르고, 시작된 게임을 `RoomSessionFactory`에 준 리플레이 형식으로 기록하거나 기록하지 않습니다(`findRecording()`; `StandardClient.createRoomSessionFactory`는 실행의 첫 리플레이 형식을 줍니다).
  - `RoomGames.createNetworkGameFactory(settings, clock, format)`가 방마다 팩토리를 줍니다. 모드는 예를 들어 `StandardNetworkGameFactory`의 하위 클래스로 이를 재정의합니다.
  - `reportReady()`는 시작 장벽의 준비 단계를 보고합니다: 첫 틱은 모든 기계를 기다리고, 설정의 준비 탈락 시간(`NetworkGameSettings.getReadyDropMillis()`, 기본은 연결이 끊긴 참가자의 전송 탈락 시간. `withReadyDropMillis`) 안에 보고하지 않은 기계는 빠집니다.
  - `runDueTicks(elapsedMillis)`는 때가 된 틱을 돌리고, `isDecided()`는 결과가 확정됐는지 알리며, `close()`는 로비와 네트워크를 닫습니다.
- `GameChat`(`RoomSession.createChat()`)은 다른 모든 기계(`send`)나 이름으로 고른 구성원(`sendTo`)에게 최대 120 코드 포인트의 줄을 보냅니다. `send`와 `sendTo`는 다른 이들이 읽는 모습의 줄을 돌려주고, `receive()`는 도착한 다음 줄이나 `null`을 돌려줍니다. `RoomChatLine`은 쓴 구성원, 이름, 글을 가집니다.
- `NetworkGameSettings(tickRate)`는 턴 속도(`getTurnRates()`, `getDefaultTurnRate()`), 턴 기반 규칙(`createTurnBasedRules(turnRate)`), 링크 조건, 타임아웃, 스냅샷 간격을 줍니다. `createTurnRateData()`는 턴 속도를 방 모드 데이터 1바이트로 게시하고, `readTurnRate(description)`는 그것을 읽습니다.
- `ModRoomRules`(패키지 `engine.mod.room`)는 모드 게임의 방 규칙입니다: `ModGames.createSetup`의 플레이 슬롯에서 온 방 슬롯, 구성원의 진영, 맵의 중립 플레이어, `RoomModData` 훅(`setModData`)에서 온 모드 데이터.
- `ModGames.createRoomRules(settings)`는 기본 클라이언트와 `network-game` 태스크가 쓰는 모드 방의 규칙을 줍니다: 기본은 `settings.createTurnRateData()`를 가진 `ModRoomRules`. 모드는 자기 한도를 가진 하위 클래스처럼 자기 규칙을 위해 이를 재정의합니다.

로비의 맵:

- `MapExchange`는 없는 맵을 전송 포트로 호스트의 `LobbyMaps.openMap(map)` 공급원에서 참가자의 `LobbyMaps.createReceiver(map)` 수신기로 흘려보내므로, 공급원이나 수신기가 그렇게 하지 않는 한 어느 쪽도 맵을 메모리에 두지 않습니다.
  - 내려받기가 시간 초과, 거절, 호스트의 취소, 닫힘으로 끝나 맵이 없으면, 그 맵을 다시 요청할 때 다시 내려받습니다. 모두 합쳐 3번까지입니다.
  - 저장 게임 같은 다른 종류의 파일은 `LobbyFileKind`(`LobbyFileKind.of("my-mod:saved-game")`, 동일성으로 비교) 아래에서 같은 교환을 씁니다: 모든 기기에서 `setStore(kind, store)`, 호스트에서 `offer(kind, file)`, 참가자에서 `request(host, kind, file)`, `getState(kind)`, `getProgress(kind)`. 종류 없는 메서드는 `LobbyFileKind.MAP`의 것입니다.
- `MapReceiver`는 전송 싱크입니다:
  - 가진 바이트는 다운로드가 이어서 받을 기준입니다;
  - `keep()` 없이 닫으면 `FileMapReceiver`는 그 맵의 다음 다운로드를 위해 남기고 `MemoryMapReceiver`는 버립니다;
  - 크기나 다이제스트가 맞지 않는 내용처럼 바이트가 나쁜 것을 알면 로비가 먼저 `truncate()`로 비웁니다;
  - `getMaximumLength()`는 받는 가장 큰 맵입니다(더 큰 것은 바이트를 쓰기 전에 실패, `TransferFailure.TOO_LARGE`);
  - `keep()`은 크기와 다이제스트를 검사한 완성된 맵을 보관합니다.
- `FileMapReceiver.open(file, maximumLength, keeper)`는 어떤 크기의 맵이든 `LocalFile`에, `MemoryMapReceiver(maximumLength, keeper)`는 메모리에 둡니다.
- `context.createMapFolders()` 위의 기본 `FolderLobbyMaps`는:
  - 크기와 다이제스트로 `maps/`에서 맵을 찾고(`findFile(map)`. 크기가 다른 파일은 읽지 않으며, 파일의 다이제스트는 크기와 수정 시각이 그대로인 동안 유지);
  - 파일에서 맵을 보내고;
  - `maps/downloads/`의 부분 파일(`map-<digest>.part`)로 받으며, 그 맵의 다음 다운로드가 거기서 이어 받습니다. 어느 실행도 쥐고 있지 않고 한 시간 동안 바뀌지 않은 부분 파일은 지웁니다;
  - `MapFileCheck`를 통과한 완성된 맵을 `maps/downloads/`에 저장하고;
  - 256 MiB까지의 맵을 받습니다(`FolderLobbyMaps.DEFAULT_MAXIMUM_MAP_LENGTH`). `new FolderLobbyMaps(folders, extension, maximumMapLength, check)`는 다른 한도와 검사를 정합니다.
- `MeshCheck`(구성원끼리 연결하고 누구에게 닿는지 알림. 모든 쌍이 닿으면 호스트가 시작)는 모드 자신의 로비를 위해 공개되어 있습니다.
  - `setPeers(named)`는 피어마다 따로 연결하고, 네트워크가 연결을 거부한 피어는 피어에서 빼며(`getRefusedPeers()`, 뒤의 호출이 연결할 때까지 닿지 않음), 연결이 실패했거나 닫힌 이름 있는 피어는 다시 연결합니다.

#### 2.9.5 네트워크 게임 드라이버

- `NetworkGame<A>(work, source, clock, GameSource)`와 `NetworkGame<A>(work, source, clock, GameSource, NetworkGameFactory)`(패키지 `game`): `GameStartSource<A>`(`getStartSource()`, 기본은 로비) 위의 헤드리스 드라이버. 세션의 작업 범위는 주어진 범위의 자식입니다.
- `poll()`은 네트워크, 시작 공급원, 전송, 메시지, 시작 장벽을 순서대로 돌립니다.
- 시작 때 전송, 메시지, 시작 장벽을 만들고, 팩토리가 게임을 주는 첫 폴링에서 게임, 시뮬레이션, 세션을 만듭니다(`NetworkGameFactory.createGame(start, games)`, 기본은 설정에서 바로).
  - 읽기 전에 단계를 거치거나 폴링 스레드 밖에서 읽는 게임은 그때까지 `null`을 돌려주며, `isStarted()`, `runTick()`, `update()`는 이를 기다립니다.
- 호스트 로비에서 `start(seed)`. `runTick()`, `update()`.
- `leave()`(`DepartureReason.LEAVE`), `leave(reason)`: 다른 기계는 이탈과 함께 이유를 받습니다. 게임이 생기기 전에는 전송으로 떠나므로 다른 기계는 탈락이 아니라 이탈을 받고, 게임은 만들어지지 않습니다.
- `isFinished()`, `finish()`(이탈이 확인될 때까지 답함, 최대 2초).
- 떠날 때나 그 뒤에 실패하는 네트워크(닫힌 네트워크 등)는 이탈을 바로 끝냅니다(`leave`와 `poll()`은 던지지 않고, `isFinished()`는 `true`).
- `GameSource`는 `createGame(setup)`과 `getCommands()`를 줍니다.
- `close()`는 네트워크, 공급원, 세션, 게임을 닫습니다.
- 팩토리는 선택적으로 게임을 만드는 시각, 게임과 메시지 링크, 시간 제한, 세션의 확장 지점, 기록기, 그리고 자기 전송, 시뮬레이션, 입력 래퍼, 세션, 대기 정책을 줍니다.
- `getEvents()`는 `NetworkEvents`를 반환하며, `GameSession.findNetworkEvents()`와 같은 객체입니다. 그 리스너(`addDesyncListener`, `addDepartureListener`)는 세션이 찾은 디싱크와 받은 이탈마다 호출됩니다.
- 제어 포트가 있는 클라이언트 등이 게임의 페이서를 정지한 동안(`SimulationPacer.setHeld`) `runDueTicks`는 새 틱을 실행하지 않고 새 턴을 보내지 않습니다. 다른 기계의 메시지는 계속 받고 응답하므로 연결은 유지되고, 다른 기계는 기다립니다. 다른 참가자를 기다리는 시간은 정지 뒤에 다시 시작합니다.
- 시작 뒤에는 `findMessages()`와 `findStartBarrier()`가 게임의 `PeerMessages`와 `StartBarrier`를 줍니다.
  - 세션이 탈락시킨 참가자는 메시지에서 빠지고, 떠난 참가자는 마지막 메시지 뒤에 자기 떠남으로 메시지에서 떠나며(또는 세션이 이탈을 받은 2초 뒤에 빠짐), `leave()`도 메시지를 떠납니다.
- 클라이언트의 프레임 프로파일이나 `SessionProfile`을 거친 헤드리스 루프는 `SessionProfileSource`(패키지 `profile`)로 세션의 통계(`NetworkSession.getStatistics()`)를 보고합니다: 틱, 확정 틱, 입력 방식과 지연, 롤백, 다시 시뮬레이션한 틱, 예측 실패, 멈춘 틱.

#### 2.9.6 피어 메시지와 시작 장벽

- `PeerMessages<A>`(패키지 `game`): 도는 게임의 참가자 사이에 메시지 포트(`GameNetwork.MESSAGE_PORT`)로 오가는 신뢰 바이트 메시지. 시작의 경로에 있는 다른 모든 참가자에게 시간 제한 없는 `ReliableStream`을 씁니다.
- `PeerMessages.open(network, clock, start)`는 방 키 태그로 포트를 열고, `new PeerMessages(link, clock, routes, localPeer)`는 호출자가 감싼 링크 위에서 돕니다.
- `send(channel, bytes, recipients)`, `sendToAll(channel, bytes)`, `receive(channel)`(보낸이, 채널, 바이트를 가진 `PeerMessage`, 가져갈 때까지 보관), `poll()`, `leave()`, `isDeparted(peer)`, `removePeer(peer)`, `close()`.
- 16(`PeerMessages.FIRST_GAME_CHANNEL`) 아래의 채널은 엔진의 것이고, 메시지는 최대 65535바이트이며, 메시지는 스스로 참가자를 탈락시키지 않습니다.
- `StartBarrier(messages, clock)`(패키지 `game`): 참가자가 첫 틱 전에 함께 지나는 이름 있는 단계. 예를 들어 준비 단계입니다.
  - `report(stage)`, 메시지 폴링 뒤의 `poll()`, 떠나지 않은 모든 참가자가 알리면 `isPassed(stage)`, `getAwaitedPeers(stage)`, `getWaitingMillis(stage)`(이 기계가 알린 뒤부터).
  - 장벽은 참가자를 탈락시키지 않습니다: 시간 한도를 가진 게임이 늦은 참가자를 뺍니다(`PeerMessages.removePeer`. `RoomSession`은 설정의 준비 탈락 시간 뒤에 뺌).

#### 2.9.7 세션, 롤백, 대기

세션:

- `DatagramLockstepTransport`(`ResendDelivery`는 턴 기반, `RedundantDelivery`는 틱 표시)와 `NetworkSession`(`LockstepSession`, `RollbackSession`)이 입력을 나르고, `SessionFactory.createNetwork`가 게임을 돌립니다.
- `RollbackSession`은 게임의 현재 틱 속도를 따릅니다: 지연 정책이 틱마다 이를 봅니다(`DelayContext.getTickRate()`, `isTickRateChanged()`).

스냅샷과 롤백:

- 기계마다 타임라인이 스냅샷을 담는 빈도를 고릅니다(`NetworkGameFactory.getSnapshotIntervalSetting()`, `RollbackSession.setSnapshotIntervalSetting`: `SnapshotIntervalSetting.fixed(ticks)`, 또는 잰 비용으로 고르는 기본값 `SnapshotIntervalSetting.adaptive()`).
- 롤백은 가장 가까운 앞 스냅샷을 복원하고 롤백 깊이 더하기 간격 빼기 한 틱까지 돌리며, 지연 정책은 `TimelineCosts`에서 간격을 봅니다.
- 기계는 모든 롤백을 담아 둔 상태 해시와 대조할 수도 있으며(`RollbackSession.setRestoreChecked`, `Timeline.setRestoreChecked`, 기본은 끔), 담기와 복원마다 상태 해시 하나가 듭니다.
- 엔진 기본 지연 정책(`AdaptiveDelayPolicy`, `NetworkGameFactory.createDelayPolicy()`에서, 세션마다 인스턴스 하나)은:
  - 최대 롤백 목표만큼 예측하고 그 너머의 단방향 틱은 지연으로 바꿉니다(`setRollbackTarget`, 기본값은 규칙의 롤백 깊이);
  - 게임 초반에는 더 예측할 수 있습니다(`setOpening(openingTarget, openingMillis)`, 기본값 없음);
  - 틱당 롤백 작업이 예산(`setBudgetPercent`, 틱 시간의 50 %)을 넘거나 롤백이 있는 프레임이 프레임 한도(`RollbackCostModel.setFramePercent`)를 넘는 평가가 연속 3번(`setDelayEvaluations`)이면 지연 방식으로 바꾸고, 회복 몫(`setRecoveryPercent`, 30 %) 이하이면서 프레임 한도 안인 평가가 연속 3번(`setRecoveryEvaluations`)이면 되돌립니다. 담기 32번과 96틱의 준비(`setWarmUp`) 뒤에만 비교합니다. 두 전환 모두 INFO로 기록하며, `isOverBudget()`이 방식을 알려 줍니다.
- 세션의 `TimelineCosts`(`RollbackSession.findTimelineCosts()`)는 잰 시간과, 공유 상태의 부분마다 바이트, 담기 시간, 쓰이거나 복사된 횟수를 가집니다(`getPartCosts()`, `SnapshotPartCost`).
- 세션 전체의 보고서(`SESSION PROFILE`, `TimelineProfileSource`)는 담기가 가장 오래 걸린 부분 8개를 적습니다.
- 타임라인은 규칙의 롤백 깊이 더하기 예비 하나의 스냅샷만큼만 스냅샷 버퍼를 가집니다. 비용이 이를 세고(`getBufferCount()`, `getBufferBytes()`) 마지막 담기의 바이트를 줍니다(`getCaptureBytes()`).

대기와 탈락:

- 이탈, 대기, 탈락은 락스텝 핵심부의 `TurnBarrier`에서 오며, `InMemoryLockstepNetwork`에서도 같습니다.
- 전송의 대기 상태(`LockstepTransport.findWaitingState()`, `WaitingState`. 엔진 기본값 `WaitingPeers`)는 다음을 줍니다:
  - 기다리는 참가자와 늦은 참가자, 카운트다운;
  - 참가자마다의 `ConnectionState`(네트워크의 도달 가능성에서);
  - 늦은 참가자마다 사람이 탈락시킬 수 있을 때까지와 스스로 탈락할 때까지의 시간(`getDropRequestCountdownMillis`, `getDropCountdownMillis`, 없으면 `WaitingState.NO_COUNTDOWN`. `canRequestDrop`);
  - 사람의 요청에 따른 탈락(`requestDrop`, `dropWaitingPeers()`).
- 그 `WaitPolicy`는 참가자가 늦은 동안 카운트다운을 멈출 수 있습니다(기본값 `WaitPolicy.NEVER_HOLDS`).
- `WaitingPeers`는 참가자를 처음 기다린 때부터, 그리고 현재 연결 상태에 따라 `WaitingTimes`로 기다립니다: 언제 늦은지, 언제부터 사람이 탈락시킬 수 있는지, 언제 스스로 탈락하는지(없으면 `WaitingTimes.NEVER`).
- 엔진 기본값(`WaitingTimes.STANDARD`, `TransportTimeouts.DEFAULTS`에 있음):

| 연결 상태 | 늦음 | 사람이 탈락시킬 수 있음 | 스스로 탈락 |
|---|---|---|---|
| 연결되었지만 말이 없음 | 2초 | 20초 | 없음 |
| 다시 연결 중(`CONNECTING`) | 2초 | 바로 | 90초 |
| 연결 끊김 | 2초 | 바로 | 60초 |

- 카운트다운(`getCountdownMillis`)은 늦은 참가자들의 다음 시각 중 가장 작은 것입니다: 탈락 요청 카운트다운이 도는 동안은 그것, 아니면 탈락 카운트다운, 그것도 아니면 0.
- 엔진 `WaitingDialog`는 늦은 참가자마다 초를 가진 행을 보여 주고, 사람이 탈락시킬 수 있는 동안만 탈락 버튼을 켭니다.
- 자기 규칙을 가진 게임은 `NetworkGameFactory.getTimeouts()`로 시간을 정합니다(`new TransportTimeouts(resendMillis, waitingTimes)`. 모든 상태에 한 규칙이면 `new WaitingTimes(overdue, dropRequest, drop)`, 상태마다면 `withDropTimes(state, dropRequest, drop)`). 멈춤 정책은 그 위에서 동작합니다.
- `leave(DepartureReason)`는 이탈과 함께 이유 코드를 보냅니다(`DepartureReason.NONE`, `LEAVE`, 또는 게임 자신의 `DepartureReason.of(code)`).

이미 있는 시뮬레이션 위의 세션:

- `SessionInputsWrapper`, `LockstepSession(simulation, wrapper, ...)`, `RollbackSession(simulation, wrapper, ...)`: 세션보다 시뮬레이션이 먼저 있는 게임(준비 틱, 틱 리스너, 기록기)이나 틱이 커맨드 지점 앞뒤로 자기 단계를 가진 게임은 입력 없이 만든 그 시뮬레이션(`new Simulation(game)`) 위에 세션을 만듭니다.
- 세션은 래퍼로 입력을 한 번 감쌉니다(`SessionInputsWrapper.wrap`. `SessionInputsWrapper.NONE`은 그대로 돌림). 틱이 돌 때마다 감싼 입력은 먼저 세션의 `prepare`를 부르고, 커맨드 지점이 끝나기 전에 어느 싱크로든 `submitInputs`를 한 번 부릅니다. 입력을 제출하지 않은 틱은 거부됩니다.
- 세션은 확정된 틱마다 자기 커맨드와 함께 기록하므로, 커맨드를 다른 틱에 돌리는 래퍼는 자기 기록을 가집니다.
- 스냅샷할 수 없는 게임(`Game.canSnapshot()`)은 `InputMode.DELAY`로만 돕니다: 지연 정책의 모든 선택이 거기에 맞춰지고, 세션은 이를 허용하지 않는 규칙을 거부합니다.

세션 로그:

- `RollbackSession`은 시작 때와 바뀔 때마다 지연과 방식, 그리고 스냅샷할 수 없는 게임의 DELAY 고정을 기록하며, 두 세션 모두 모든 이탈을 INFO로 기록합니다.
- 예측 실패와 롤백은 DEBUG에 머물며 `SessionStatistics`(`NetworkSession.getStatistics()`)에 세어지고, 게임이 자기 속도로 기록합니다.

턴:

- `LockstepTransport.receiveTurns()`는 다음 받기까지 목록과 턴을 다시 쓸 수 있으며, `sendTurn`은 바이트를 복사합니다.
- `TurnExchange.exchange(turnsInTransit)`는 턴 단계 하나를 돌리고, `sendMissingTurns(turnsInTransit)`는 받지 않고 전송 중인 로컬 턴을 채우며, 기다리는 단계나 턴 단계 없는 프레임에 씁니다. 저장한 턴으로 돌아간 뒤에는 그전에 보낸 턴이 모두 도착할 때까지 `IllegalStateException`을 던집니다.

#### 2.9.8 계층 바꾸기

모든 계층에는 엔진 기본값과 바꾸는 지점이 있습니다.

- 시작: 로비 대신 `NetworkGameStart`(public 생성자)를 만드는 `GameStartSource<A>`.
- 전송: `NetworkGameFactory.createTransport(start, network, clock)`(기본값은 팩토리의 대기 정책을 쓰는 시작의 `DatagramLockstepTransport`). 자기 대기 규칙을 가진 전송은 `WaitingState`를 구현합니다.
- 게임: `createGame(start, games)`(이 기계의 게임을 만들 때).
- 시뮬레이션과 입력: `createSimulation(game)`과 `getInputsWrapper()`.
- 세션: `createSession(simulation, start, transport, commands, events)`(기본값은 팩토리의 규칙, 정책, 예측, 스냅샷 간격을 쓰는 `NetworkGameStart.createNetworkSession`). 게임 자신의 세션은 `NetworkSession`을 구현하고 받은 `NetworkEvents`를 반환합니다(`getEvents()`).
- 클라이언트: 자기 네트워크를 돌리는 게임은 `SessionFactory.createNetwork(parent, driver, commands, localPlayer, outgoing, status, events)`에 `SessionStatus`를 넘기므로, `GameScreen`과 `WaitingDialog`가 그 대기를 보여 줍니다. 관전자의 세션에는 로컬 플레이어도 싱크도 없으므로 두 인수 모두 `null`입니다.
  - 이 게임은 `NetworkEvents`를 만들고, 찾은 디싱크마다 `onDesynced`를, 이탈한 참가자마다 한 번 `onDeparted`를 호출합니다. `SessionStatus`가 없으면 자기 참가자의 이탈은 알리지 않습니다.
  - 엔진은 자기 참가자가 내보내진 것을 `SessionStatus.getDepartures()`에서 알아냅니다. `SessionStatus`가 없는 게임은 표시된 게임을 직접 `SimulationEnd.DROPPED_REASON`으로 끝냅니다(`GameStage.end`).
  - 페이서가 정지한 동안에도 프레임마다 `SimulationDriver`와 네트워크를 갱신해 연결을 유지합니다. 페이서가 정지한 동안 다른 참가자에 대한 대기를 끝내(`WaitingState.clear()`) 기다리는 시간이 정지 뒤에 다시 시작하게 합니다.
  - 틱을 다시 실행할 수 있는 드라이버는 `SimulationDriver.getPresentTick()`을 구현합니다. 이 메서드는 다시 실행한 틱을 세지 않은 틱 수를 반환합니다.

#### 2.9.9 전송

- `TransferService.open(network, clock)`: 이어 받기와 다이제스트 검사를 가진 페이로드(맵, 리플레이).
- `offer(key, source)`, 또는 크기와 다이제스트를 알 때 공급원을 미리 읽지 않는 `offer(key, payload, source)`.
- `request(peer, key, sink)`.
- 싱크의 `getMaximumLength()`보다 큰 페이로드는 바이트를 쓰기 전에 실패합니다(`TransferFailure.TOO_LARGE`).
- `FileTransferSource.open(file)`과 `FileTransferSink.open(file, maximumLength)`는 `LocalFile`을 받습니다. 싱크는 닫힐 때까지 다른 싱크로부터 파일을 잠급니다.

#### 2.9.10 Beacon.Link 방

- Beacon.Link(`ModRun.getServices().findBeaconLink()`)는 인터넷 방과 커뮤니티를 줍니다([2.10절](#210-beaconlink-커뮤니티)).
- 실패(`JoinRefusal`, `ChannelFailure`, `LinkFailure`)는 번역 키를 가집니다(`getTranslationKey()`).

세션:

- `ModServices.findBeaconLink()`는 명령줄이 시드 공급원(`--seeds <file>`, `--seed <host:port>`, `--peers <file>`)을 정하지 않으면 `null`입니다.
- `--account <dir>`는 계정을 정하며, 없으면 실행은 손님 `Guest`(`BeaconLink.GUEST_NAME`)입니다. 런처는 이 모두를 넘깁니다.
- `BeaconLink.open()`은 계정의 연결 하나인 `BeaconLinkSession`을 돌려줍니다(`getParticipant()`: 플레이어와 연결 번호를 가진 `LinkParticipant`).
- 호출은 일을 시작만 합니다. 세션의 스레드가 루프에서 `poll()`을, 끝에 `close()`를 부릅니다.
- `isRegistered()`는 노드가 등록된 동안, 곧 방을 나열하고 열고 참가할 수 있는 동안 `true`입니다.
- `findFailure()`(`LinkFailure`)는 닿는 노드가 없는 이유를, `getNodes()`는 노드마다 상태를 줍니다.
- `getConnectivity()`(`LinkConnectivity`)는 다른 플레이어와의 직접 연결이 될 것 같은지 알려 줍니다: 노드들이 세션을 서로 다른 포트로 관찰했으면 `RESTRICTED`입니다([프로토콜](beaconlink/protocol.ko.md#등록과-관찰된-주소)).

방:

- 호스트: `publishRoom(description, password)`(빈 비밀번호는 공개)는 `HostedRoom`(`PublishedRoom`)을 돌려줍니다: `getState()`(`PUBLISHING`, `PUBLISHED`, `WITHDRAWN`, `FAILED`), `update(description)`, 검사를 통과한 참가자마다 `acceptChannel()`, `withdraw()`.
  - 방, 호스트, 맵 이름은 각각 최대 48 UTF-8 바이트이며, 검색의 `RoomDescription.getHostName()`은 호스트의 이름입니다.
- 검색: `searchRooms()`는 `LinkRoomSearch`(`findFailure()`를 가진 `RoomSearch<LinkParticipant>`)를 돌려줍니다.
  - `FoundRoom`은 호스트, 설명, `isJoinable()`, `isPrivate()`, `findIdentity()`(모드 id와 버전, `null`일 수 있음), `getLatencyEstimate()`(`LatencyEstimate.getLatencyClass()`: 100 ms까지 `GOOD`, 200 ms까지 `FAIR`, `POOR`, `UNKNOWN`)를 줍니다.
- 참가: `joinRoom(room, password)`는 `ParticipantChannel`을 엽니다: `CONNECTING`, 그다음 `OPEN`, 또는 `ChannelFailure`와 함께 `CLOSED`. `JOIN_REFUSED`는 `JoinRefusal`을 가집니다.

플레이:

- `new LinkNetwork(session)`은 세션의 `GameNetwork`이며(`LinkOverlay` 위의 참가자별 데이터그램, 포트당 최대 1023바이트, 신뢰하지 않음), 포트는 로컬 네트워크와 같습니다.
- `LinkRoomDirectory`는 검사를 통과한 참가자를 자기 `LinkAdmission`에 넘깁니다(`new LinkRoomDirectory(network, admission)`: 구성원 상한, 게임이 구성원마다 정하는 데이터).
  - `findRefusal(room, channel)`이 `null`을 돌려주면 참가자를 오버레이에 넣고, `ROOM_FULL` 같은 `JoinRefusal`을 돌려주면 그 참가는 그 이유로 끝납니다(`LinkRoomJoin.findRefusal()`, `LobbyGuest.findRefusal()`).
  - 받아들였지만 오버레이가 받을 수 없는 참가자의 채널도 닫히며, `LinkAdmission.onAdmissionFailed`가 호출됩니다.
- 그 참가는 채널의 상태와 실패(`getState()`, `findFailure()`)를 가진 `LinkRoomJoin`입니다.
- 피어는 채널을 다시 여는 동안 `CONNECTING`, 잃은 동안 `DISCONNECTED`입니다(`LinkOverlay.isLost`: 채널이 열리기 전에 닫힘, 예를 들어 그 프로그램이 끝난 뒤).
- `LobbyHost`, `LobbyGuest`, `NetworkGame`은 로컬 네트워크에서와 같이 돕니다.

예제: Beacon.Link 위의 `network-game` 태스크([2.9.11절](#2911-네트워크-코드-테스트)). 기본 클라이언트는 로컬 네트워크 목록 옆에 Beacon.Link 방 목록을 보여 줍니다.

#### 2.9.11 네트워크 코드 테스트

- 네트워크 코드는 127.0.0.1에서만 테스트합니다.
- 헤드리스 테스트는 모든 참가자의 전송을 한 프로세스 안의 `SimulatedLockstepNetwork`(참가자, 입력 교환 방식, 시간 제한, 시드) 위에서 돌립니다.
  - 두 참가자 사이의 방향마다 자기 `LinkConditions`(단방향 지연, 지터, 손실. `setConditions`, 사라진 참가자는 `disconnect`나 `LinkConditions.BROKEN`)를 가집니다.
  - `advance(millis)`는 시계를 옮기고 전송을 폴링하며, 잃은 데이터그램은 전송의 재전송과 중복 입력을 거칩니다.
  - 지터와 손실은 시드에서 오므로 실행이 반복됩니다.
- `InMemoryDatagramNetwork(clock, seed)`는 데이터그램 끝점 위의 어느 프로토콜에든 같은 링크를 주고, `DelayedDatagramLink`는 링크가 보내는 모든 데이터그램에 `LinkConditions` 하나를 적용합니다.
- 엔진 태스크 `network-game`([`NetworkGameTask`](../sc4j-engine/src/main/java/org/fogofwarlabs/sc4j/engine/mod/task/NetworkGameTask.java))은 런타임 둘로 모드의 네트워크 게임을 합니다: 런타임의 `--join`과 함께 `--host <file>`, `--seed <host:port>`와 함께 `--beaconlink-host`, `--beaconlink-join`.
- 모드 플러그인 태스크 `runBeaconLinkNode`는 `127.0.0.1:7455`에서 노드를 돌립니다. `--seed 127.0.0.1:7455`로 돌린 실행이 그 노드에 닿습니다([4.2절](#42-모드-플러그인-태스크와-설정)).
- [`tools/determinism-check`](../tools/determinism-check/)는 이것과 `simulate`, `play-replay`를 따로 된 JVM에서 돌리고 틱 해시, 결과, 리플레이를 비교합니다(예제에 대한 루트 태스크 `determinismCheck`).

### 2.10 Beacon.Link 커뮤니티

목표: Beacon.Link 세션 플레이어의 접속 상태, 채팅 채널, 귓속말, 친구.

1. Beacon.Link 세션을 엽니다([2.9.10절](#2910-beaconlink-방)).
2. `getCommunity()`로 커뮤니티를 받고 리스너를 더합니다.
3. 채널에 들어가 한 줄을 말합니다.

```java
CommunitySession community = session.getCommunity();

community.addListener(listener);
community.joinChannel("my-mod").say("Hello");
```

결과: 그 줄이 채널 구성원에게 닿고, 리스너는 세션의 `poll()` 안에서 그들의 줄을 받습니다.

기본 클라이언트는 커뮤니티 채널, 귓속말, 친구를 런처에 맡기며, 런처의 채팅이 이 API를 씁니다([`SessionChat`](../sc4j-launcher/src/main/java/org/fogofwarlabs/sc4j/launcher/session/SessionChat.java)).

`BeaconLinkSession.getCommunity()`는 `CommunitySession`을 돌려줍니다.

- 접속 상태: `getSelf()`, `setStatus(PlayerStatus)`(`AVAILABLE`, `AWAY`, `IN_ROOM`, `IN_GAME`), `setAwayText`(최대 32 UTF-8 바이트), `setAppearOffline`.
  - `findPresence(player)`는 플레이어의 연결들을 합친 `PlayerPresence`를 줍니다: 이름과 태그, 상태, 모드 id와 버전, `canPlayTogether()`, 채널들(`getChannels()`, 없으면 빈 목록), 자리 비움 문구, 지연 추정, 기기 수.
- 채팅: `joinChannel(name)`(동시에 최대 4개, 모든 모드가 함께 씀)은 `ChatChannel`을 돌려줍니다: `say`, `emote`(최대 255 UTF-8 바이트. 다섯 줄 연속 뒤에는 초당 한 줄), `getLines()`, `getMembers()`, `leave()`. `listChannels()`.
  - 참가한 채널은 내용 없이 시작합니다. 홈 노드가 자신이 가진 구성원과 최근 줄로 답하면 `isLoaded()`가 `true`가 됩니다. 그 전에 들어온 것은 이 첫 내용이고, 그 뒤에 들어온 것은 새것입니다.
- 귓속말: `whisper(player, text)`. 결과(`DELIVERED`, `NOT_ONLINE`)는 리스너에게 갑니다.
- 친구와 무시한 플레이어: `addFriend`, `removeFriend`(친구 최대 16명), `ignore`, `unignore`, `isIgnored`.
  - 목록은 계정이 가집니다. 무시한 플레이어의 줄과 귓속말은 버려지며, 모드는 그들의 방을 숨깁니다.
- 리스너: `addListener(CommunityListener)`: `onChatLine`, `onMembersChanged`, `onWhisper`, `onWhisperResult`. `poll()` 안에서 불립니다.

그 밖의 부분:

- `BeaconLinkSession.signOutOtherDevices()`는 계정의 다른 연결을 끝냅니다.
- `ChannelChat`(`beaconlink.chat`, `sc4j-beaconlink-chat`)이 채널 채팅을 돌립니다. 로그는 채널의 첫 내용을 참가 알림 없이 받고 그 줄들을 지난 줄(`ChatEntry.isBacklog()`)로 표시하며, 세션 자신의 플레이어는 알리지 않습니다.
- `CommunityText`는 커뮤니티 텍스트를 텍스트 키(`community.*`, `getTranslationKey()`)로 정하고 자기 카탈로그(`community.properties`, `_ko`, `_zh`. 다른 언어는 영어)에서 읽습니다.
- 커뮤니티 화면은 방 필터 `RoomFilter`(`engine.app.lobby`, `sc4j-engine`), 위젯 `ChatLogBox`와 `TableBox`(`engine.client.ui`, `sc4j-engine-client`), 최근 항목 목록 `RecentItems`(`base.file`, `sc4j-base`: `RecentItems.read(file)`, 새 것부터, 기본 10개. 예를 들어 플레이어가 연 맵)를 씁니다.
- 전송 형식: [프로토콜 참조](beaconlink/protocol.ko.md). 노드 실행: [운영자 가이드](beaconlink/operator.ko.md).

### 2.11 설정 노출

목표: 플레이어가 실행 전에 런처에서 정하는 설정과, 실행 중에 모드의 화면이 바꾸는 옵션.

1. 실행 전 설정을 매니페스트의 `settings`에 선언합니다([2.11.1절](#2111-실행-전-설정)).
2. `load`에서 타입이 있는 키로 읽습니다.
3. 게임 내 옵션을 코드에서 `registerOptions`로 등록합니다([2.11.3절](#2113-게임-내-옵션)).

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

결과: 런처는 데이터 폴더용 폴더 선택기를 보여 주고, 정할 때까지 모드를 `WARNING`으로 둡니다. 실행은 모드가 폴더를 읽어도 되는지 사용자에게 한 번 물은 뒤 읽고, 화면 흔들림은 저장 폴더의 `options.json`에 보관됩니다(`ModRun.getOptions()`).

예제: 예제의 [`sc4j-mod.json`](../mods/example/src/main/resources/sc4j-mod.json)은 자기 설정을 선언하지 않고 `engineSettings`에 엔진 설정 여덟을 나열합니다. 런처와 기본 클라이언트의 [`StandardOptionsPopup`](../sc4j-engine/src/main/java/org/fogofwarlabs/sc4j/engine/app/scene/StandardOptionsPopup.java)은 이를 `SettingsForm`으로 보여 줍니다.

#### 2.11.1 실행 전 설정

- 항목은 `key`, `type`(`directory`, `file`, `choice`, `integer`, `string`, `boolean`), `label`, `description`, `required`, `default`, `message`와 타입별 필드를 가집니다(`SettingDefinition<T>`의 `SettingsSchema`).
- 라벨은 `label`처럼 언어별 글입니다: `choice`는 옵션에(`"optionLabels": {"low": {"en": "Low", "ko": "낮음"}}`, `getOptionLabel(option)`), `integer`는 일부 값에(`"valueLabels": {"0": {"en": "None", "ko": "없음"}}`, `findValueLabel(value)`) 라벨을 붙일 수 있습니다.
  - 런처의 폼과 엔진의 옵션 창은 옵션이나 값을 라벨로, 없으면 그대로 보여 줍니다.
  - 값의 문제는 설정의 `message`, 없으면 `ProblemCode`의 메시지(`getMessage()`, 영어, 한국어, 중국어)에 설정 라벨과 검사가 기대하는 것을 넣어 보여 줍니다(`SettingDefinition.describeProblem(problem, language)`).
- 런처는 모드의 설정을 보여 주고 검증하며, 기본값과 같은 값을 빼고 `userdata/mods/<id>/settings.json`에 저장합니다.
  - 공유 설정은 자기 값을 유지하고, 폼이 보여 주지 않는 설정은 저장된 값을 유지합니다(`SettingValueStore.write(schema, values)`).
  - 그래서 설정은 기본값을 따르며, 모드의 `engineDefaults`도 따릅니다.
- 실행은 타입이 있는 키로 읽습니다: `ModContext.getSettings().get(SettingKey.of("scoreLimit", Integer.class))`. `directory`와 `file` 설정의 값은 글로 된 경로입니다(`String.class`).
- `"localeDefault": true`인 `choice`는 옵션에 로캘을 쓰고(`enUS`, `ko-KR`) 사용자의 로캘에 맞는 옵션(한국의 한국어는 `koKR`), 없으면 `default`를 기본값으로 씁니다.
  - 모드 호스트는 실행의 설정, 게임 내 옵션, 실행 옵션을 실행의 로캘(`ModContext.getLocale()`)로, 런처는 폼과 모드 목록의 설정 검사를 표시 언어로 정합니다(`SettingsSchema.withLocale(locale)`).
  - 그 기본값과 같은 값은 저장하지 않으므로, 사용자가 다른 옵션을 고르기 전까지 설정은 사용자의 로캘을 따르며, 모드는 이를 위해 따로 옵션을 선언하지 않습니다.
- 필수 설정이 빠지면 모드는 `WARNING`입니다. 게임과 태스크는 필수 설정 없이 시작하지 않고, 도구는 시작합니다([2.14.2절](#2142-도구)).

#### 2.11.2 디렉터리 설정

디렉터리 설정은 폴더 선택기와 선택 필드 셋을 가집니다.

- `check.contains`: 폴더가 모두 가져야 하는 상대 경로. `check.containsAny`: 하나 이상 가져야 하는 상대 경로(예를 들어 플랫폼마다의 빌드 프로그램). 아니면 `message`를 보여 줍니다.
- `detect`: 제거 항목 이름(`uninstallEntries`)과 프로그램 폴더 아래의 폴더 이름(`programFolders`).
  - 설정이 비어 있는 동안 런처와 런타임은 거기를 읽기만 하고, `check`를 통과한 첫 폴더를 저장합니다.
  - 폴더가 있는지는 런처가 검사합니다. 다른 컴퓨터의 폴더(`\\server\share`)는 보기만 해도 그 컴퓨터에 연결되므로 보지 않습니다. 실행은 글만 검사합니다.
  - 프로그램 폴더는 Windows의 것이며, macOS에서는 `/Applications`와 `~/Applications`입니다.
  - Linux와 macOS에서는 기본 위치의 Wine 접두사(`WINEPREFIX`, `~/.wine`, Steam Proton `steamapps/compatdata/<app>/pfx`, Lutris `~/Games/<game>`, Bottles, CrossOver)의 `drive_c/Program Files (x86)`와 `drive_c/Program Files`도 봅니다.
  - 제거 항목은 Windows에서만 읽습니다.
- `shared`: 여러 모드가 값 하나를 함께 쓰는 이름. `userdata/shared-settings.json`에 저장됩니다.

모드는 `ModContext.getSettings().get(SettingKey.of(key, String.class))`로 경로를 읽고 `ModContext.getFiles().getFolder(path)`로 폴더를 엽니다. 설정은 권한이 아닙니다. 모드가 폴더를 처음 쓸 때 사용자에게 묻습니다([2.17.4절](#2174-권한)).

#### 2.11.3 게임 내 옵션

- 모드의 옵션 화면이 바꾸는 같은 모델의 설정이며, 코드에서 `registerOptions(SettingsSchema)`로 등록하고(필수 옵션마다 기본값) `userdata/mods/<id>/options.json`에 보관합니다(`ModRun.getOptions()`).
- 기본값과 같은 값은 저장하지 않습니다.
- 코드로 선언한 옵션은 매니페스트가 선언할 수 없는 타입도 받으므로, 게임은 클라이언트 설정 파일 전체를 옵션에 둡니다:
  - `EnumSetting`: 열거형의 상수, 소문자로 저장. `withOptionLabels(labels)`로 상수에 라벨을 붙입니다.
  - `DecimalSetting`: 선택적 경계를 가진 수.
  - `KeyBindingSetting`: 게임 행동의 `KeyBindings`. 각각 `control+S` 같은 `KeyStroke`이며, 키 이름은 엔진 `Key` 상수이고 수정 키 마스크는 `KeyModifier`의 비트를 가집니다. 입력 문자를 정하는 바인딩을 쓰는 게임은 `'a'`나 `shift+'?'` 같은 문자의 키(`KeyStroke.ofCharacter`)를 씁니다. `sharingStrokes`로 만든 설정은 키 하나를 여러 행동에 묶습니다(예를 들어 서로 다른 유닛의 커맨드 카드). `withActionLabels(labels)`로 행동에 라벨을 붙입니다.
  - `ListSetting`: 원소 설정 값의 목록, 키는 `SettingKey.ofList(name, elementType)`.
  - `PairSetting`: 설정의 구분자를 가진 텍스트 하나로 쓴 정수 둘(크기 `640x480`이나 위치 `12,34`), 각 정수의 선택적 경계. 값은 `IntegerPair`입니다.
  - `DecimalPairSetting`: 소수 둘로 같은 것(배율 `1.5x2.25`나 위치 `3850,3800.5`). 값은 `DecimalPair`입니다.

#### 2.11.4 엔진 설정

- 엔진 설정은 모든 모드에서 모드의 설정 뒤에 옵니다(`EngineSettings`: `uiScale`, `vsync`, `windowMode`, `windowWidth`, `windowHeight`, `gameFrameLimit`, `menuFrameLimit`, `doublePressInterval`, `gameSpeed`, `scrollSpeed`, `soundVolume`, `musicVolume`, `lanBindAddress`. `ModManifest.getRunSettings()`).
  - `lanBindAddress`는 로컬 네트워크에서 연 방이 묶는 이 기기의 IPv4 주소이고, 비면 모든 인터페이스입니다(`LanScene`). 런처에 보이려면 mod가 `engineSettings`에 넣습니다.
- `vsync`와 `windowMode`는 `VsyncMode`와 `DisplayMode`(`manifest.settings`)의 `EnumSetting`이며, `off`, `on`, `adaptive`와 `windowed`, `borderless`, `fullscreen`으로 저장합니다. 그 옵션, 프레임 제한 없음, 소리 끔에는 라벨이 있습니다.
- 매니페스트는 그 키를 쓸 수 없습니다.
- 런처와 엔진 기본 옵션 팝업은 매니페스트가 `engineSettings`에 나열한 엔진 설정을 보여 주며(`ModManifest.getLauncherSettings()`, `getShownEngineSettings()`), 모드의 `engineDefaults`가 그 기본값을 대신합니다([4.1절](#41-매니페스트-필드)).
- 실행은 타입이 있는 키로 읽습니다: `get(EngineSettings.UI_SCALE)`.
- 화면은 엔진 설정도 바꿀 수 있으며(`SettingValues.set`), 클라이언트가 바로 적용합니다.
- 엔진은 클라이언트 프레임마다와 실행이 끝날 때 바뀐 것을 저장하므로(설정 파일, 옵션 파일. `ModRun.saveChangedSettings()`, `hasUnsavedSettings()`) 모드는 값만 정합니다. `ModRun.saveSettings()`는 두 파일을 바로 씁니다.

#### 2.11.5 실행 옵션

- 모드는 `ModRegistration.registerLaunchOptions(SettingsSchema)`로 클라이언트의 실행 옵션을 선언합니다(스크린샷 파일이나 프레임 수 같은 타입이 있는 설정).
- 그러면 클라이언트 실행은 `--` 뒤의 모드 인자를 그 옵션으로 읽습니다: `--<key> <value>`, `boolean` 옵션은 플래그, 목록 옵션은 원소마다 한 번, `PairSetting`과 `DecimalPairSetting`은 `--window 640x480` 같은 텍스트(`SettingArgumentsUtils.parse`, `toArguments`). 위치 인자는 없습니다.
- `registerLaunchOptions(schema, aliases)`는 `-`로 시작해 옵션을 대신하는 짧은 이름이나 다른 이름인 별칭을 더합니다(`Map.of("-h", "help")`. `SettingArgumentsUtils.checkAliases`로 검사).
- 런타임은 `ModHost.readLaunchOptions`로 인자를 검사하고(모르는 옵션이나 잘못된 값이면 종료 코드 2로 끝남), 실행 요청이 값을 가집니다(`LaunchRequest.getOptions()`).
- 실행 옵션이 없는 모드는 `ModContext.getArguments()`를 직접 읽습니다. `ProgramArguments`입니다([2.14.3절](#2143-인자)).

### 2.12 번역

목표: 사용자에게 보여 주는 텍스트를 사용자의 언어로, 다른 플레이어가 쓴 텍스트를 이 사용자를 위해 번역해서 보여 줍니다.

1. 모드 자신의 텍스트는 언어마다 텍스트 카탈로그에 두고 `TextTable`로 실행의 현재 로캘에 맞춰 읽습니다.
2. 채팅 줄처럼 플레이어가 쓴 텍스트는 실행의 번역기에 보냅니다.
3. 실행 중에 언어를 바꾸려면 `ModContext.setLocale(locale)`을 부릅니다. `addLocaleListener`로 더한 리스너가 옛 텍스트를 보여 주는 것을 다시 만듭니다.

```java
TranslationContext chat    = new TranslationContext.Builder().setTextKind("chat line").build();
TranslationRequest request = new TranslationRequest.Builder(text, context.getLocale()).setContext(chat).build();

context.getTranslator().translate(request).thenAcceptAsync(translation -> this.show(translation.getTranslatedText()), client.getFrameLane());
```

결과: 런처에 번역 모델이 설치되어 있으면 줄이 번역되어 프레임 스레드로 오고, 없으면 요청이 `UNAVAILABLE`로 답하고 줄은 그대로 남습니다.

- 퓨처는 작업 스레드에서 완료되므로, 클라이언트를 바꾸는 일은 `SceneClient.getFrameLane()`을 거칩니다(`thenAcceptAsync(..., lane)`, [2.5.1절](#251-클라이언트-셸과-씬)).

텍스트 표:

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

- 카탈로그 `mymod.texts.menu`는 영어 리소스 `mymod/texts/menu.properties`와 다른 언어마다의 파일(`menu_ko.properties`)입니다. UTF-8이며 값 자리는 `{0}`, `{1}`입니다(`texts.format(text, values)`).
- 표는 만들어질 때 카탈로그에 열거형의 모든 텍스트가 있는지 검사합니다. 로캘이 바뀌면 텍스트를 다시 읽고, 그 밖의 읽기는 아무것도 할당하지 않습니다.
- `TextCatalog.find(key, locale)`는 카탈로그에 없는 키에 `null`을 돌려줍니다. 일부 키에만 있는 텍스트에 씁니다.

엔진의 텍스트와 모델:

- 엔진 HUD 텍스트는 텍스트 키이며(`HudText`, 카탈로그 `hud.properties`와 `hud_ko.properties`), 로캘마다 한 번 `TextCatalog`(`base.text`)로 `HudTexts`에 읽힙니다. `GameScreen`이 빌더가 받은 로캘로 이를 만들어 위젯에 넘깁니다.
- 로캘 바뀜은 엔진 부품에 닿습니다:
  - `StandardClient.getTexts()`(컨텍스트의 `AppTexts`)는 읽을 때마다 현재 로캘을 읽습니다;
  - `SessionScene`은 화면의 로캘을 바꾸고(`GameScreen.setLocale`, 이것이 `HudTexts.setLocale`을 부름) 새 로캘의 명령 카드를 다시 보여 줍니다;
  - `StandardMenuScene`은 메뉴를 다시 만듭니다. 다른 기본 씬과 팝업은 열 때 텍스트를 읽습니다;
  - 모드 자신의 `GameScreen`은 리스너에서 `setLocale`을 부릅니다;
  - `StandardLook` 글꼴은 어느 언어의 글리프든 처음 그릴 때 만듭니다.
- 언어가 실행마다 고정인 게임은 `setLocale`을 부르지 않으며, 그 게임에는 바뀌는 것이 없습니다.
- 콘텐츠 이름은 게임의 `ContentNames`에서 옵니다([`ExampleNames`](../mods/example/src/main/java/org/fogofwarlabs/sc4j/example/client/ExampleNames.java)는 텍스트 카탈로그 [`names.properties`](../mods/example/src/main/resources/example/texts/names.properties)에서 읽음).
- `ModContext.getTranslator()`는 사용자가 런처에 설치한 번역 모델로, 없으면 명령줄이 정한 모델(`--translation-preset`)로 플레이어에게 보이는 텍스트를 번역합니다. 둘 다 없으면 모든 요청이 `UNAVAILABLE`로 답합니다.
- 번역은 표시용입니다.
- 요청은 `TranslationContext`를 가질 수 있습니다: 텍스트 종류, 설명, 대상 언어마다의 용어집(`setTextKind`, `setDescription`, `addGlossaryEntry`). Index-Translate-2B 같은 모델은 이를 쓰고 NLLB는 무시합니다. 한 번 만들어 다시 씁니다.

### 2.13 테스트 작성

목표: 엔진으로 모드를 띄우고, 게임을 돌리고, 클라이언트를 움직이는 테스트.

1. 모드의 테스트에 엔진의 테스트 픽스처를 더합니다.
2. `TestModHost`로 모드를 띄우고 태스크나 오프스크린 클라이언트를 돌립니다. 도구는 `TestModHost.runTool`로 돌립니다.
3. 테스트 프로세스 밖에서 런타임 실행 둘과 리플레이로 결정성을 검사합니다.

```groovy
dependencies {
    testImplementation testFixtures('org.fogofwarlabs.sc4j:sc4j-engine:<version>')
}
```

```java
ModHost host = TestModHost.open(TestModHost.readManifest(MyMod.class), new MyMod(), folder);
```

결과: 모드가 엔진의 `ModHost`로 떠오르며(jar 없음, 가짜 없음) 설치본은 임시 폴더에 있습니다. `host.launch(...)`와 오프스크린 클라이언트가 그 위에서 돕니다.

- 테스트 코드와 테스트가 띄운 모드 인스턴스는 검사하지 않습니다([2.17.1절](#2171-모드가-쓸-수-있는-것)). jar는 `checkMod`가 검사합니다.
- 저장 폴더는 실행에서와 같이 동작합니다. 테스트에서는 물을 사람이 없으므로 그 밖의 곳은 거부됩니다. 다만 `open`이나 `runTool`에 준 인자에 있는 경로는 사용자가 입력한 것으로 봅니다. 옵션의 `setPermissions(store)`는 테스트가 직접 허용한 `PermissionStore`를 실행에 줍니다.

예제: [`ExampleModTest`](../mods/example/src/test/java/org/fogofwarlabs/sc4j/example/ExampleModTest.java), [`ExampleClientScenario`](../mods/example-client/src/test/java/org/fogofwarlabs/sc4j/exampleclient/client/ExampleClientScenario.java)(오프스크린 클라이언트).

테스트 프로세스 안에서:

- `TestModHost.open(manifest, mod, folder, arguments...)`는 모드 인스턴스를 띄웁니다.
- `TestModHost.runTool(manifest, mod, folder, toolId, arguments...)`는 런타임처럼 모드 인스턴스를 불러오지 않고 모드의 도구를 돌리며, 종료 상태를 돌려줍니다.
- `ModHost.open(JarModSource.read(jar), TestModHost.createOptions(folder).build())`는 빌드한 jar를 런타임처럼 자체 클래스 로더에서 띄웁니다.
- 오프스크린 테스트: `host.getRun()`에서 소리 없는 오디오 장치를 가진 `ImageCanvas` 위의 `SceneClient`를 만들고(헤드리스 플랫폼), `host.findClient()`로 시작하고, `client.handleInput`으로 입력을 보내고, `client.runFrame`을 돌립니다.
- `ImageIO.write(canvas.getImage(), "png", file)`은 테스트에서 그림을 저장합니다.

입력 스크립트:

- 런타임의 `--input-script <file>`은 텍스트 파일에서 클라이언트 실행에 창 입력을 줍니다. 한 줄에 한 단계입니다: `wait N`, `pause MS`, `key NAME [shift+ctrl+alt]`, `keydown`, `keyup`, `keyrepeat`, `type TEXT`, `move X,Y`, `click X,Y [left|right|middle]`, `press`, `release`, `scroll N`, `shot FILE`, `exit`. `--hidden`을 주면 창도 소리도 없습니다.
- 점은 프레임버퍼의 비율이며, `#`은 주석을 시작합니다.
- `key`는 키에 문자가 있고 `control`이나 `alt`를 지정하지 않으면 그 문자도 입력합니다. 보조 키는 `shift`, `control`(또는 `ctrl`), `alt`, `super`, `caps_lock`, `num_lock`이며 대문자와 소문자를 모두 쓸 수 있습니다.
- `wait N`은 클라이언트가 프레임을 `N`장 더 그릴 때까지 뒤 단계를 멈춥니다. `skipFrame`으로 건너뛴 프레임은 세지 않습니다.
- `shot FILE`은 다음에 그린 프레임을 저장하고, 뒤 단계는 파일을 쓴 뒤에 돕니다.
- 이벤트는 창 입력의 경로를 거치고, 스크립트가 누른 키는 `SceneClient.isKeyDown`에서 눌린 것으로 세며, 잘못된 스크립트는 종료 코드 2로 실행을 끝냅니다.
- 테스트에서는 `SceneClient.runInputScript(InputScript.parse(lines))`가 오프스크린 클라이언트에서 스크립트를 돌립니다.
- 실행 중인 게임의 상태에 따라 입력을 정하려면 `--control`을 씁니다([2.13.1절](#2131-외부-프로그램으로-클라이언트-제어하기)).

테스트 프로세스 밖에서:

- 임시 설치본에 jar를 설치하고, `--task simulate`를 두 번(한 번은 `--record`와 함께) 돌리고, 리플레이에 `--task play-replay`를 돌린 뒤 틱 해시를 비교합니다.
- `--task network-test`는 한 프로세스 안에서 네트워크 게임을 검사하고, `--task network-game`은 런타임마다 네트워크 게임의 기계 하나를 합니다.
- [`tools/determinism-check`](../tools/determinism-check/)는 이 모두를 따로 된 JVM에서 합니다.

공개된 테스트 픽스처는 [API 정책](api-policy.ko.md#1-api란)에 나열되어 있습니다.

#### 2.13.1 외부 프로그램으로 클라이언트 제어하기

목표: 테스트 도구 같은 외부 프로그램이 모드의 클라이언트를 시작하고, 게임을 틱 단위로 진행하고, 입력을 보내고, 스크린샷을 받고, 스크립트 코드를 실행합니다.

런타임 옵션 `--control <port>`가 프로그램이 쓸 포트를 엽니다. 프로그램을 작성하는 데 필요한 내용(시작, 메서드, 이벤트, 오류, 스크립트 코드, 예제)은 [클라이언트 제어](client-control.ko.md)에 있습니다. 이 절에는 모드에서 할 일이 있습니다.

1. 게임을 `ShownSession`으로 보여 줍니다. 엔진의 게임과 리플레이 씬은 `ShownSession`을 씁니다. 쓰지 않는 씬은 `GameStage`를 직접 호출합니다([2.5.10절](#2510-게임-보여-주기)).
2. 선택 사항: `addConsoleApi`로 프로그램이 쓸 스크립트 함수를 정의하고, `addDomain`으로 프로토콜에 메서드를 추가합니다.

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

결과: `--control`로 시작하면 모드의 각 게임이 첫 틱 전에 정지하고, 프로그램이 모드의 함수와 메서드를 호출할 수 있습니다.

- `SceneClient.findControl()`은 제어 포트가 있는 클라이언트의 `ClientControl`을 반환하고, 포트가 없으면 `null`을 반환합니다.
- `addConsoleApi(api)`는 [`ScriptConsoleApi`](#277-스크립트-콘솔)의 함수를 스크립트 코드에 추가합니다. `ClientFactory`가 첫 씬을 만드는 동안에만 호출할 수 있습니다.
  - 모든 API와 엔진의 객체 `control`은 스크립트 머신 하나에 있습니다. 전역 객체의 이름과 프렐류드의 파일 이름은 서로 달라야 하고, `control`과 `control.js`는 엔진이 쓰며, 한 API가 정한 제한은 모두에 적용됩니다.
  - 이름이 겹치거나 프렐류드가 실패하면 클라이언트가 시작되지 않습니다. 스크립트 런타임을 쓸 수 없으면 클라이언트는 스크립트 함수 없이 시작되고, 도메인은 동작합니다.
  - 모드의 확장 같은 다른 코드가 함수를 추가하게 하려면, 첫 씬을 만들기 전에 그 `ScriptConsoleApi` 객체를 모아 각각 `addConsoleApi`를 호출하세요. 프렐류드는 이 호출의 순서대로 실행되며, `host`([2.7.6절](#276-스크립트-api))를 통해 앞선 API의 객체에 함수를 추가할 수 있습니다.
- `sendScriptEvent(event, values...)`는 스크립트 코드가 `control.on(event, listener)`로 추가한 리스너를 호출합니다. 모든 이벤트는 이름을 함께 쓰며, `tick`, `ended`, `desynced`, `departed`는 엔진이 쓰는 이름입니다. 값은 숫자, 텍스트, 불리언, `null` 등 `ScriptMachine`의 일반 값입니다. 스크립트 코드의 함수 안에서는 이 메서드를 호출할 수 없습니다.
- `addDomain(domain)`은 `ScriptInspectorDomain`([2.7.5절](#275-디버깅과-devtools))의 메서드를 추가하고, `sendEvent(domain, event, parameters)`는 그 도메인을 켠 연결에 이벤트를 보냅니다. `Game`, `Page`, `Input`, `Runtime`, `Debugger`는 엔진이 쓰는 이름입니다. 도메인은 모드의 확장을 포함해 언제든 추가할 수 있고 클라이언트가 종료될 때까지 유지됩니다. 이미 쓰는 이름이면 `IllegalArgumentException`이 발생합니다.
- `ClientControl`의 메서드는 클라이언트 스레드에서 호출하세요. 도메인의 요청과 스크립트 코드도 그 스레드에서 프레임이 시작될 때 실행되고, 스크립트 코드의 리스너와 조건은 틱 뒤에도 실행됩니다. 요청의 응답만 다른 스레드에서 보낼 수 있습니다.
- `getSimulationControl()`은 표시된 게임을 정지하고 진행하는 `SimulationControl`을 반환합니다. `SimulationControl`의 `getState()`는 표시된 게임이 없는지, 게임이 정지했는지, 진행 중인지, 실행 중인지, 끝났는지를 반환합니다.
- `SessionScene.endGame(end)`이나 `ShownSession.end(end)`는 엔진이 알아낼 수 없는 끝을 알립니다. `SimulationEnd.ofFailure(exception)`은 오류로 생긴 끝을 만들며, 예외가 `StalledTickException`이거나 그것 때문에 생겼으면 이유는 `stalled`입니다. `SimulationEnd.Builder`는 모드가 정한 이유와 세부 값을 가진 끝을 만들고, `end.toBuilder()`는 이미 있는 끝에 세부 값을 추가합니다.
- `SimulationControl.setMaximumFrameTime(millis)`는 진행의 한 프레임이 더하는 클라이언트 시간을 제한합니다. 더 긴 틱의 길이는 여러 프레임에 나누어 더합니다. 기본값은 제한 없음입니다.
- 제어는 시간 제한(기본 10초)을 넘은 틱을 게임이 허용한 곳에서만 중단합니다. 맵 데이터에 따라 길이가 달라지는 반복문은 반복마다 `game.getTickRunner().isStopRequested()`를 검사하고, 결과가 `true`이면 `StalledTickException`(`StalledTickException.create(tickRunner)`)을 던집니다. 하위 클래스에 반복문을 설명하는 값을 담을 수 있습니다. 그러면 게임이 `SimulationEnd.STALLED_REASON`으로 끝납니다. 이 예외는 씬의 업데이트 밖으로 전달되며, 씬이 잡지 않으면 클라이언트가 종료됩니다. 게임의 상태를 계속 읽을 수 있게 하려면 씬이 `game.getTickRunner().findFailure()`가 반환하는 예외를 잡고 다른 예외는 다시 던집니다. 설정 틱은 중단되지 않습니다.
- `TickRunner.refuseStop()`은 실행 중인 틱을 제한과 `TickWatch`의 보고에서 제외합니다. 디버거의 일시 정지 시간도 틱의 시간에 포함되므로, 자체 `ScriptInspector`가 있는 모드는 `ScriptInspectorTarget.onPaused()`에서 이 메서드를 호출합니다.
- 시간이 걸리지 않는 틱(`SimulationPacer.setUntimedTicks`)이 있는 게임은 `UntimedTicks.getClientMicroseconds()`를 구현해 진행이 그 틱마다 더하는 클라이언트 시간을 정합니다. 기본값은 0입니다.
- 클라이언트가 보여 주는 모든 것에는 컴퓨터의 시계가 아니라 클라이언트 시간(`SceneClient.getTime()`)을 쓰세요. 클라이언트 시간은 게임이 정지한 동안 변하지 않습니다. `SceneClient.isTimeHeld()`는 클라이언트 시간이 정지했는지 반환하며, 제어가 없으면 항상 `false`입니다.
- 모드의 함수, 메서드, 이벤트는 프로그램을 작성하는 사람을 위해 문서로 남기세요.

### 2.14 태스크와 도구

목표: 클라이언트와 별도로, 명령줄에서 시작하는 모드의 작업.

| | 태스크 | 도구 |
|---|---|---|
| 무엇 | 불러온 게임으로 하는 작업 | 게임을 불러오지 않는 프로그램 |
| 클래스 | `ModTask` | `ModTool` |
| 선언 | `load`에서 `registerTask`로 | 매니페스트의 `tools`에 |
| 시작 | `sc4j-runtime --mod <jar> --task <name>` | `SC4J.bat tool <mod id> <tool id>` |
| 받는 것 | `ModRun`, `LaunchRequest` | `ModContext` |
| 필수 설정이 없을 때 | 시작하지 않음 | 시작함 |

#### 2.14.1 태스크

목표: 시뮬레이션처럼 모드의 게임, 콘텐츠, 형식을 쓰는 작업.

1. 이름을 가진 `ModTask`를 구현합니다.
2. `load`에서 `registerTask`로 등록합니다.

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

결과: `sc4j-runtime --mod <jar> --task list-maps`는 모드를 불러와 태스크를 돌리고 모드를 닫습니다.

예제: [`NetworkGameTask`](../sc4j-engine/src/main/java/org/fogofwarlabs/sc4j/engine/mod/task/NetworkGameTask.java) 같은 엔진 기본 태스크([4.3절](#43-기본-태스크)). 예제 모드는 자기 태스크를 등록하지 않습니다.

- 태스크에는 창, 오디오, 입력이 없습니다.
- 태스크의 인자는 `--` 뒤의 모드 인자이며, `run.getContext().getArguments()`로 읽습니다([2.14.3절](#2143-인자)).
- `registerGames`는 모든 모드에 엔진 기본 태스크를 줍니다([4.3절](#43-기본-태스크)).
  - 게임을 등록한 모드(`registerGames(definition -> new MyGames(...))`, `ModGames`: 맵, 컴퓨터 플레이어 게임의 설정, 설정의 게임, 게임의 끝과 결과, 설정 코덱, 커맨드, 로비 맵)는 엔진 기본 태스크(`engine.mod.task`)를 가지며, 같은 이름의 자체 태스크가 기본 태스크를 대신합니다.
  - 맵, 로비, 네트워크 게임이 자기 것인 모드는 재생에 필요한 것만 등록하고(`registerPlaybackGames(definition -> setup -> ...)`, `ModPlaybackGames`: 설정의 게임) `play-replay`만 가집니다.

#### 2.14.2 도구

목표: 검사, 변환, 내보내기처럼 모드의 파일이나 데이터를 다루는 프로그램.

1. 매니페스트의 `tools`에 도구와 그 클래스를 선언합니다([4.1절](#41-매니페스트-필드)).
2. 클래스를 씁니다. 모드 jar 안의 public 클래스로, 인자 없는 public 생성자를 가지고 `ModTool`을 구현합니다.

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

결과: `SC4J.bat tool my-mod check`는 도구를 돌리고 그 반환값으로 끝납니다.

예제: 예제 모드의 `maps` 도구 [`MapsTool`](../mods/example/src/main/java/org/fogofwarlabs/sc4j/example/tool/MapsTool.java).

명령:

- `SC4J.bat tool <mod id> <tool id> [arguments]`(Linux와 macOS는 `SC4J`, Windows 콘솔은 `SC4J-cli.exe`)는 호출자의 현재 폴더에서 `--tool <tool id> -- <arguments>`로 런타임을 시작합니다.
- `tool`은 설치된 모드의 도구를 설명과 함께 나열하고, `tool <mod id>`는 한 모드의 도구를 나열합니다.

실행:

- 런타임은 도구의 클래스를 만들고 `run(ModContext)`를 부릅니다. 모드의 진입 클래스는 만들지 않습니다. `Mod.load`를 부르지 않고 `ModRun`도 없으므로 게임, 형식, 옵션, 정체성이 없습니다. 이것이 필요한 일은 태스크입니다([2.14.1절](#2141-태스크)).
- `ModContext`는 `load`에 주는 것을 도구에도 줍니다([3.2절](#32-모드-생명주기)): 인자, 설정, 파일과 맵 폴더, 네트워크, 권한, 로거, 로캘, 번역기, 작업 범위. 새 실행의 시작기도 줍니다.
- 모드 jar와 그 모드가 요구하는 모드의 클래스와 리소스는 게임 실행에서와 같이 있습니다.
- 도구는 필요한 것을 직접 열고, 돌아오기 전에 닫습니다. `load`와 도구가 함께 쓰는 코드는 각자 여는 클래스에 둡니다.
- 도구는 필수 설정에 값이 없어도 시작합니다. 이때 `getSettings().hasValue(key)`는 `false`입니다. 값이 필요한 도구는 이를 검사하고 `ModException`을 던집니다.
- 도구가 바꾼 설정은 저장되지 않습니다.
- 반환값은 종료 상태이며, 성공은 `0`입니다.

권한:

- 모드 검사와 권한은 게임 실행과 같습니다([2.17절](#217-파일-네트워크-권한)).
- 도구는 런처의 창 없이 돕니다. 저장 폴더와 인자에 있는 경로 밖의 권한은 사용자가 그 모드에 항상 허용한 것과 `tool` 바로 뒤의 `--allow`에서 옵니다(`SC4J.bat tool --allow network my-mod upload`, [2.17.7절](#2177-런처-없이-실행)).

게임을 시작하는 도구:

```java
StartedRuntime game = context.getRuntimeStarter().start(List.of("--map", "maps/built.json"));

return game.waitFor();
```

- `RuntimeStarter.start(modArguments)`는 `--` 뒤에 둘 인자와 함께 모드의 클라이언트를 따로 된 프로세스에서 시작합니다. 예를 들어 도구가 만든 맵을 보여 줍니다. `StartedRuntime`으로 끝나기를 기다리거나(`waitFor()`, `waitFor(duration)`) 멈춥니다(`stop()`).
- 새 실행은 도구 실행의 저장 폴더, 콘솔, 권한을 가집니다. 거기서 인자의 경로는 글일 뿐이므로, 저장 폴더의 파일이나 도구가 이미 쓸 수 있는 곳을 넘깁니다.
- 새 실행은 게임 실행이므로 필수 설정이 없으면 시작하지 않습니다.
- 도구의 실행만 다른 실행을 시작할 수 있습니다. 다른 곳에서 `start`는 `UnsupportedOperationException`을 던집니다.

#### 2.14.3 인자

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

- `ModContext.getArguments()`는 도구든 게임이든 실행의 인자를 `ProgramArguments`로 줍니다. `getTexts()`로 그대로 읽거나, `parseOptions(name, valueOptions, flags)`로 순서와 상관없이 `--option value`와 플래그로 읽습니다. 모르거나 반복되거나 값이 빠진 옵션은 `ModException`입니다.
- 사용자가 입력한 경로는 그 실행 동안의 권한입니다. 읽기는 `getFile`, `getFolder`, `findFile`, `findFolder`, 쓰기는 `getSaveFile`, `getSaveFolder`, `findSaveFile`, `findSaveFolder`입니다. 상대 경로는 프로그램을 시작한 폴더에서 시작합니다.
- `getFile(text)` 같은 메서드는 인자 하나나 `--key=value` 인자의 값만 받습니다. 다른 글은 `IllegalArgumentException`입니다. 다른 경로는 `ModContext.getFiles()`를 씁니다.

### 2.15 이 저장소 안의 모드

목표: 예제 모드처럼 이 저장소의 엔진 프로젝트에 대해 빌드하는 모드.

1. 모드를 `mods/` 아래에 두고, [`mods/example/build.gradle`](../mods/example/build.gradle)처럼 모드 플러그인을 적용하는 `build.gradle`을 둡니다.
2. `.\gradlew.bat devInstall`로 개발용 설치본을 빌드합니다.

결과: 엔진 의존성은 엔진 프로젝트이고, 설치본은 `build/dev-install/`입니다.

- 예제 모드는 자기 저장소의 모드와 같은 플러그인을 씁니다.
- 검사: `mods/` 아래 모든 모드의 `checkOtherGameNames`(다른 게임의 이름을 쓰지 않음)와 예제에 대한 루트 `determinismCheck`([`tools/determinism-check`](../tools/determinism-check/): 따로 된 JVM의 로컬, 네트워크, Beacon.Link, 롤백, 리플레이 실행이 같은 틱 해시를 줌, [3.1절](#31-결정성-공유-상태와-로컬-상태)). `checkMod`는 자기 저장소의 모드에서처럼 모드 jar를 검사합니다([2.17.1절](#2171-모드가-쓸-수-있는-것)).
- 테스트는 `TestModHost`로 jar를 돌리고(`ExampleModTest`) 자체 클라이언트를 오프스크린으로 돌립니다(`ExampleClientScenario`).
- `checkSimulationDeterminism`은 엔진의 시뮬레이션 패키지를 [3.1.1절](#311-시뮬레이션-코드의-규칙)의 규칙으로 검사합니다.

### 2.16 릴리즈와 카탈로그 등록

목표: 플레이어가 런처에서 모드를 설치합니다.

1. 모드 저장소의 GitHub 릴리즈를 jar와 그 체크섬과 함께 냅니다. jar는 `checkMod`를 통과해야 합니다([2.17.1절](#2171-모드가-쓸-수-있는-것)). 통과하지 못한 jar는 런처가 거부합니다.
2. 카탈로그 [`fogofwarlabs/sc4j-mods`](https://github.com/fogofwarlabs/sc4j-mods)에 모드를 더합니다.

| 릴리즈 에셋 | 내용 |
|---|---|
| `<id>.jar` | 모드 jar |
| `<id>.jar.sha256` | jar의 SHA-256 체크섬 |

카탈로그의 `mods.json`(`"format": 1`)은 모드마다 항목 하나를 가집니다.

| 필드 | 필수 | 값 |
|---|---|---|
| `name` | 예 | 매니페스트의 `name`처럼 언어별: `{"en": "My Mod", "ko": "내 모드"}` |
| `repository` | 예 | GitHub 저장소, `owner/name` |
| `description` | 아니요 | `name`처럼 언어별 |

```json
{"format": 1, "mods": [{"name": {"en": "My Mod"}, "repository": "owner/my-mod", "description": {"en": "A small game."}}]}
```

결과: 런처가 사용자의 언어로 모드를 나열하고 최신 릴리즈를 설치합니다.

모드는 더 새 SC4J 릴리즈를 `ModServices.findReleaseStatus()`로 묻습니다([3.2절](#32-모드-생명주기)). 카탈로그 읽기 모듈 자체는 모드에 닫혀 있습니다.

### 2.17 파일, 네트워크, 권한

목표: 모드에서 파일을 읽고 쓰고, 소켓과 웹사이트를 엽니다.

1. 모드 자신의 파일은 `context.getFiles()`로 저장 폴더에 둡니다. 아무에게도 묻지 않습니다.
2. 다른 곳은 사용자가 파일 창에서 고르게 하거나 경로로 가리킵니다. 사용자에게 한 번 묻습니다.
3. 거부는 없는 파일처럼 다룹니다. `PermissionDeniedException`은 `IOException`입니다.
4. `.\gradlew.bat checkMod`를 돌립니다. 모드가 쓸 수 없는 것을 찾아 줍니다.

```java
LocalFile notes = context.getFiles().getStorageFolder().getFile("notes/latest.txt");

notes.writeText("Second mission done");

String text = notes.exists() ? notes.readText() : "";
```

결과: 파일 `userdata/mods/<id>/notes/latest.txt`가 묻지 않고 쓰입니다.

모드는 엔진을 통해서만 파일, 폴더, 네트워크를 씁니다. 모드가 자기 폴더 밖의 무엇을 얻기 전에 엔진이 런처의 창으로 사용자에게 묻습니다.

#### 2.17.1 모드가 쓸 수 있는 것

모드 검사는 모드 jar와 그 모드가 요구하는 모드의 클래스 파일을 읽고, 모드에 열려 있지 않은 클래스, 메서드, 필드를 모두 거부합니다. 빌드할 때 `checkMod`에서, 런처에서, 그리고 런타임이 모드의 클래스를 읽기 전에 돕니다. 끄는 설정은 없습니다.

- 열림: 엔진 모듈 `sc4j-base`, `sc4j-mod-manifest`, `sc4j-engine-core`, `sc4j-engine-asset`, `sc4j-engine-sim`, `sc4j-engine-net`, `sc4j-engine-client`, `sc4j-engine-script`, `sc4j-engine`, `sc4j-net`, `sc4j-beaconlink-api`, `sc4j-beaconlink-chat`, `sc4j-translate`. 패키지 `engine.mod.host`와 `engine.script.wasmtime`은 빠집니다.
- JDK에서 열림: `java.lang`, `java.math`, `java.text`, `java.time`, 동시성, 스트림, 정규식, zip 스트림을 포함한 `java.util`, 스트림과 버퍼(`java.io`, `java.nio`), `java.lang.foreign`의 `Arena` 메모리, 다이제스트, 서명, 암호, `java.awt`로 `BufferedImage`에 그리기, 스트림 위의 `javax.imageio`.
- 닫힘: SC4J의 다른 모듈과 런타임의 라이브러리(LWJGL, FFmpeg 등).
- 열린 클래스의 멤버 하나만 닫혀 있을 수도 있습니다. 예를 들어 `java.nio.file.Path`를 받는 멤버입니다. 그런 멤버는 엔진, 도구, 테스트의 것입니다.
- 모드 jar에 든 라이브러리는 모드 자신의 클래스처럼 검사합니다.

| 거부 | 대신 쓸 것 |
|---|---|
| `java.nio.file`, `java.io.File`, `FileInputStream`, `FileOutputStream`, `FileReader`, `FileWriter`, `RandomAccessFile`, 파일 채널 | `LocalFile`과 `LocalFolder`([2.17.2절](#2172-파일)) |
| 파일 이름을 받는 `PrintStream`, `PrintWriter`, `Formatter` | `LocalFile.openOutput()` 위의 같은 클래스 |
| `ZipFile`, `JarFile` | `LocalFile.openInput()` 위의 `ZipInputStream`, `JarInputStream` |
| `java.net`의 소켓과 연결, `InetAddress`, `java.net.http`, 네트워크 채널 | 방([2.9절](#29-네트워크-게임과-beaconlink-방)), `NetworkAccess`([2.17.5절](#2175-모드-자신의-소켓)) |
| `ProcessBuilder`, `Process`, `ProcessHandle`, `Runtime.exec` | 도구에서 `RuntimeStarter`([2.14.2절](#2142-도구)) |
| `System.load`, `System.loadLibrary`, `Linker`, `SymbolLookup`, `MemorySegment.reinterpret` | 없음: 모드는 네이티브 코드를 쓰지 않습니다 |
| `Class.forName`, `java.lang.reflect`, 이름으로 찾는 메서드 핸들, 모드 자신의 클래스 로더 | 인터페이스, 생성자 참조, `ServiceLoader` |
| `System.getenv`, `System.getProperties`, `System.setProperty` | 설정과 실행 옵션([2.11절](#211-설정-노출)), `System.getProperty` |
| `ObjectInputStream`, `Properties.loadFromXML` | `DataInputStream`, `Properties.load` |
| `java.util.logging`의 파일 핸들러와 소켓 핸들러 | `ModContext.getLogger()` |
| `java.awt`의 창, 클립보드, `Desktop`, `Robot` | 클라이언트 플랫폼([2.5.12절](#2512-플랫폼과-그리기)), `ModContext.openWebsite` |

`checkMod`는 거부한 이름마다 그것을 쓰는 클래스와 대신 쓸 것을 알려 줍니다:

```text
code.refused (java.nio.file.Files): Use LocalFile and LocalFolder. In: com.example.mymod.SaveFile
```

- 전체 목록은 `build/reports/sc4j/mod-check.txt`에 쓰입니다. `check`, `run`, `installMod`는 이 검사를 먼저 돌립니다.
- `code.missing`은 그 엔진 버전에 없는 것, `code.unreadable`은 검사가 읽지 못하는 클래스 파일, `archive.entry`는 받지 않는 jar 항목입니다.
- 런처에서 그런 모드는 상태가 `ERROR`이고 "모드에 허용되지 않은 코드가 있습니다."나 "이 엔진 버전에 맞지 않는 모드입니다."라고 표시됩니다.

#### 2.17.2 파일

`ModContext.getFiles()`(`ModFiles`)가 모드의 파일을 줍니다:

- `getStorageFolder()`는 모드 자신의 폴더 `userdata/mods/<id>/`이고, `getMapsFolder()`, `getReplaysFolder()`, `getSavesFolder()`, `getCacheFolder()`는 그 안의 폴더입니다. 권한이 필요 없습니다.
- `getFile(path)`와 `getFolder(path)`는 저장 폴더 기준의 상대 경로나 아무 곳의 절대 경로를 받습니다. 상대 경로는 저장 폴더를 벗어나지 못하고, 절대 경로는 쓸 때 권한이 필요합니다.

`LocalFile`과 `LocalFolder`(패키지 `base.file`):

- 장소의 이름입니다. 만들 때는 디스크를 건드리지 않고 아무것도 묻지 않습니다.
- `LocalFile`은 읽고(`readAllBytes`, `readText`, `openInput`, `openChannel`) 씁니다(`write`, `writeText`, `writeNew`, `openOutput`, `openAppend`). `write`와 `writeText`는 파일을 통째로 바꾸거나 그대로 두며, 없는 폴더를 만듭니다. `writeNew`는 아직 없는 파일만 쓰고 썼는지를 돌려줍니다.
- `copyTo`, `moveTo`, `delete`에는 스트림이 필요 없습니다. `getLocation()`은 절대 경로 글이며, 저장할 설정이나 메시지에 씁니다.
- `LocalFolder`는 안에 있는 것을 줍니다: `getFile(path)`, `getFolder(path)`, `getFiles()`, `getFolders()`, 하위 폴더까지 담는 `getAllFiles()`, 이미 있는 이름에 `-2`, `-3`을 차례로 붙이는 `getFreeFile(name)`.
- 폴더의 `getFile(path)`는 폴더 밖으로 나가는 글에 `IllegalArgumentException`을 던집니다. 저장 파일, 네트워크 메시지, 사용자에게서 온 글에는 `findFile(path)`와 `findFolder(path)`를 씁니다. 밖으로 나가거나 아무것도 없으면 `null`을 돌려줍니다.
- 읽을 권한이 없는 파일의 `exists()`는 `false`입니다.
- 폴더에서 얻은 파일은 그 폴더의 권한을 쓰므로, 대답 하나가 그 안의 모든 파일에 통합니다.

큰 파일은 프레임 스레드가 아니라 `ModContext.getWork().getBlocking()`에서 읽고 씁니다.

#### 2.17.3 파일 창

런처의 파일 창에서 사용자가 장소를 고릅니다. 고른 것이 실행 동안의 권한이며, 따로 묻지 않습니다.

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

- `chooseFile(choice)`, `chooseFiles(choice)`, `chooseFolder(choice)`는 읽을 파일이나 폴더를, `chooseSaveFile(choice)`는 쓸 파일을 고릅니다.
- 사용자가 취소했거나 실행에 창이 없으면 퓨처는 `null`(`chooseFiles`는 빈 목록)을 줍니다. 작업 스레드에서 완료되므로, 화면에 보이는 일은 `SceneClient.getFrameLane()`과 함께 `thenAcceptAsync`로 합니다.
- `FileChoice.Builder`는 점 없는 확장자(없으면 모든 파일), 창이 열릴 폴더(`setStartFolder`), 저장할 파일의 이름(`setFileName`, 최대 120자)을 정합니다. 창의 제목과 파일 종류의 이름은 런처가 씁니다.
- `chooseSaveFile`에는 확장자가 적어도 하나 필요합니다. 창은 확장자가 없는 이름에 첫 확장자를 붙이고, 있는 파일을 바꾸기 전에 묻습니다.
- 사용자가 창에 끌어다 놓은 파일과 폴더도 같은 방식으로 읽을 수 있습니다([2.5.5절](#255-텍스트-입력과-파일-놓기)).

#### 2.17.4 권한

`Permission`(패키지 `base.permission`)은 사용자가 허용할 수 있는 것을 가리킵니다:

| 권한 | 허용하는 것 |
|---|---|
| `Permission.ofReadFolder(path)` | 폴더와 그 안의 모든 것 읽기 |
| `Permission.ofWriteFolder(path)` | 폴더와 그 안의 모든 것 읽기, 쓰기, 지우기 |
| `Permission.ofReadFile(path)` | 파일 하나 읽기 |
| `Permission.ofWriteFile(path)` | 파일 하나 읽기, 쓰기, 지우기 |
| `Permission.ofNetwork()` | 모드 자신의 소켓([2.17.5절](#2175-모드-자신의-소켓)) |

모드가 따로 부를 것은 없습니다. 파일, 폴더, 소켓은 처음 쓰일 때 스스로 묻고, 부른 스레드는 대답을 기다립니다. 메뉴에서처럼 플레이어에게 더 알맞은 때가 있으면 미리 묻습니다:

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

- `request(permissions...)`는 정해지지 않은 것을 모두 창 하나에서 묻고, 기다리지 않습니다. 모두 허용되면 `GRANTED`, 아니면 `DENIED`입니다. `getStatus(permission)`은 묻지 않고 하나씩 알려 줍니다(`GRANTED`, `DENIED`, `UNDECIDED`).
- 프레임 스레드와 틱은 대답을 기다리지 않습니다. 거기서 정해지지 않은 장소를 쓰면 바로 `PermissionDeniedException`이 나므로, 미리 묻거나 작업 스레드에서 파일을 씁니다.

권한 창:

- 창은 모드가 아니라 런처의 것입니다. 제목은 모드의 이름이고 id와 저장소가 함께 보이며, 장소마다 또는 네트워크를 적습니다. 모드는 창에 글을 넣을 수 없습니다.
- "항상 허용"은 대답을 모드의 다음 실행에도 남깁니다. 런처의 모드 페이지에서 "권한"을 누르면 그런 권한을 보고 제거할 수 있습니다. 체크하지 않으면 대답은 실행이 끝날 때까지입니다.
- Enter와 Esc, 창 닫기는 "거부"이고, 거부는 실행이 끝날 때까지입니다. 모드는 다시 물을 수 없습니다. 사용자가 그 뒤에 파일 창에서 고른 장소는 허용됩니다.
- 모드를 업데이트해도 권한은 남습니다. 모드를 제거하거나 다른 저장소의 것으로 설치하면 없어집니다.
- SC4J 자신의 파일(프로그램, 모드 jar, 계정)과 그것을 담은 폴더는 언제나 거부됩니다. 다른 모드의 저장 폴더는 다른 장소처럼 묻습니다.
- 다른 모드가 `requires`로 읽은 모드는 실행 중인 모드의 권한을 씁니다.

거부 다루기:

- `PermissionDeniedException`은 `IOException`이므로, 없는 파일을 다루는 코드가 거부도 다룹니다. `getPermission()`이 없는 권한을 알려 줍니다.
- 파일이나 네트워크 없이도 되는 만큼 기능을 제공하고, 되지 않는 것은 모드의 화면에서 알립니다.
- 정해지지 않은 것을 모두 거부하는 `.\gradlew.bat run '-Psc4j.allowAll=false'`로 시험합니다([2.17.7절](#2177-런처-없이-실행)).

#### 2.17.5 모드 자신의 소켓

로컬 네트워크와 Beacon.Link의 방, 그 채팅, `PeerMessages`에는 권한이 필요 없습니다([2.9절](#29-네트워크-게임과-beaconlink-방)). 엔진이 모르는 프로토콜에는 `ModContext.getNetwork()`(`NetworkAccess`, 패키지 `net.access`)가 `Permission.ofNetwork()`로 UDP 소켓을 엽니다:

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

- `findAddresses(host, port)`는 이름을 찾고 `waitForDatagram(timeout)`은 기다리므로, `ModContext.getWork().getBlocking()`에서 돌립니다. `receive(buffer)`는 기다리지 않으며, 도착한 것이 없으면 `null`을 돌려줍니다.
- `EndpointSettings.Builder`는 로컬 주소, 가장 긴 데이터그램(`setMaximumDatagramLength`, 기본 1200, 최대 65507), 다른 프로그램과 함께 쓰는 포트(`setPortShared`), 멀티캐스트가 닿는 범위(`setMulticastHops`, `setMulticastLoopback`)를 정합니다.
- `join(group, interface)`와 `leave(group, interface)`는 `getInterfaces()` 중 하나에서 멀티캐스트 그룹을 받습니다. `getComputerName()`은 네트워크에서 이 기계의 이름입니다.
- `NetworkAddress`는 포트가 있는 IP 주소입니다: `parse(ip, port)`, `ofLoopback(port)`, `ofEveryInterface(port)`. 이름을 찾지 않습니다.
- 엔드포인트는 모드가 닫습니다. 늦어도 `Mod.close()`에서 닫습니다.
- TCP 연결과 HTTP는 모드에 열려 있지 않습니다.

#### 2.17.6 웹사이트

`ModContext.openWebsite(address)`는 `http`나 `https` 주소를 사용자의 브라우저에서 엽니다. 런처가 주소 전체를 보여 주고 매번 묻습니다. 퓨처는 열었는지를 알려 주며, 창 없는 실행에서는 `false`입니다. 모드는 웹사이트에서 아무것도 돌려받지 않습니다.

#### 2.17.7 런처 없이 실행

창은 런처의 것입니다. 런처 없는 실행에서도 사용자가 항상 허용한 것은 그대로 통하고, 정해지지 않은 것은 모두 거부되어 로그에 남습니다. `--` 앞의 `--allow`가 권한마다 한 번씩 더 허용합니다:

```powershell
sc4j-runtime --mod my-mod.jar --allow network --allow read-folder=C:\Data
SC4J.bat tool --allow write-folder=C:\Export my-mod export
```

| 옵션 | 허용하는 것 |
|---|---|
| `--allow network` | 모드 자신의 소켓 |
| `--allow read-file=<file>`, `--allow write-file=<file>` | 파일 하나 |
| `--allow read-folder=<folder>`, `--allow write-folder=<folder>` | 폴더와 그 안의 모든 것 |
| `--allow all` | 모드가 묻는 모든 것. 로그에 하나씩 적힙니다(`ALLOWED without asking: ...`) |

- `--allow all`도 SC4J 자신의 파일은 거부하며, 모드 검사도 그대로 돕니다. 파일 창과 웹사이트는 취소로 칩니다.
- Gradle 태스크 `run`은 `--allow all`을 넘기므로, 모드를 개발하는 동안에는 거부되는 것이 없습니다. 플레이어에게 무엇을 물을지는 로그에서 봅니다.
- `.\gradlew.bat run '-Psc4j.allowAll=false'`나 `build.gradle`의 `sc4jMod { allowAll = false }`는 이것 없이 모드를 돌려 거부를 시험합니다. `--args='--allow read-folder=C:\Data'`는 적은 것만 허용합니다.
- 모드나 도구의 인자에 있는 경로는 그 자체로 권한입니다([2.14.3절](#2143-인자)).

## 3. 개념

### 3.1 결정성: 공유 상태와 로컬 상태

같은 커맨드는 모든 기계에서 같은 시뮬레이션 결과를 내야 합니다. 네트워크 게임, 리플레이, 저장 게임이 여기에 기댑니다.

#### 3.1.1 시뮬레이션 코드의 규칙

모드의 시뮬레이션 코드(시스템, 행동, 컨트롤러)는 이 규칙을 따릅니다.

- `Math.random`, 시계(`System.currentTimeMillis`, `System.nanoTime`, `java.time`), `java.util`의 난수 생성기(`Random`, `SecureRandom`, `SplittableRandom`, `ThreadLocalRandom`)를 쓰지 않습니다. 게임의 시드가 있는 난수 생성기를 씁니다.
- 시뮬레이션이 순서를 보는 해시 순서 컬렉션(`HashMap`, `HashSet`, `Hashtable`, `IdentityHashMap`, `WeakHashMap`, `ConcurrentHashMap`)과 동일성 해시 코드를 쓰지 않습니다. 목록, 배열, `LinkedHashMap`, 개체 풀을 씁니다.
- `float`와 `double`을 쓰지 않습니다: 정수나 엔진 고정소수점 값을 씁니다.
- 게임은 커맨드와 틱 단계로만 바뀌며, 씬, 입력 처리기, 다른 스레드에서 바뀌지 않습니다.
- 순서를 고정합니다: 시스템과 단계는 등록 순서, 컨트롤러는 목록 순서, 커맨드는 제출 순서.
- 틱 리스너는 상태 해시나 스냅샷이 다루는 것을 쓰지 않습니다: 게임을 읽고, 틱의 소리처럼 시스템이 리스너를 위해 가진 틱의 출력만 가져갑니다.

클라이언트는 무엇이든 써도 됩니다.

루트 `determinismCheck`([`tools/determinism-check`](../tools/determinism-check/))처럼 검사합니다: `simulate` 실행 둘과 그 리플레이의 `play-replay`가 모든 틱 뒤에 같은 `Game.computeSharedStateHash`를 줍니다(`--tick-hashes`, [2.13절](#213-테스트-작성)).

#### 3.1.2 상태 범위

틱이 실행되는 기계의 상태를 읽거나 쓰지 않는 게임에는 이 절이 필요 없습니다.

이 기계가 자기 플레이어에게 보여 주는 것처럼 기계별 상태를 읽거나 쓰는 틱 코드를 위해 엔진은 다음 종류를 가집니다.

- 머신 부분은 기계마다 다를 수 있고, 복원이 되돌립니다.
- 로컬 부분은 이 기계 자신의 것이며 게임의 상태 밖에 있습니다.

| 종류 | 선언 | 공유 상태 해시 | 전체 상태 해시 | 스냅샷 |
| --- | --- | --- | --- | --- |
| 공유 풀, 열, 시스템 | 기본값(`StateScope.SHARED`) | 들어감 | 들어감 | 공유 부분 |
| 머신 풀 | `setPoolScope(kind, StateScope.MACHINE)` | 빠짐 | 들어감 | 공유 부분 |
| 머신 열 | `ColumnKey.withScope(StateScope.MACHINE)` | 빠짐 | 들어감 | 공유 부분 |
| 시스템의 머신 부분 | `Game.addStateContributor(name, part, StateScope.MACHINE)` | 빠짐 | 들어감 | 공유 부분 |
| 로컬 풀 | `setPoolScope(kind, StateScope.LOCAL)` | 빠짐 | 빠짐 | 빠짐, 복원 뒤 다시 만듦(`LocalStateRebuilder`) |
| 로컬 열 | `ColumnKey.withScope(StateScope.LOCAL)` | 빠짐 | 빠짐 | 빠짐, 복원 뒤 다시 만듦(`LocalStateRebuilder`) |
| 시스템의 로컬 값 | `LocalSnapshotContributor` | 빠짐 | 빠짐 | 로컬 구역 |
| 시스템의 다른 로컬 값 | `LocalStateRebuilder` | 빠짐 | 빠짐 | 빠짐, 복원 뒤 다시 만듦 |
| 틱의 머신 입력 | `MachineInputSource`, `Game.getMachineInputs()` | 빠짐 | 빠짐 | 빠짐, 틱마다 기록하고 다시 돌 때마다 적용 |
| 틱 사이의 클라이언트 쓰기 | `Game.getLocalActions().run(action)`, `LocalAction` | 빠짐 | 빠짐 | 로컬 구역의 저널 위치 |

로컬 풀:

- 로컬 표시의 효과처럼 개체가 이 기계 자신의 것인 종류는 로컬 풀을 가집니다(`setPoolScope(kind, StateScope.LOCAL)`, `GameDefinition.getPoolScope`, `Game.getPoolScope`).
- 로컬 풀이 다른 기계들도 동기를 유지합니다.
- 일부는 공유이고 일부는 로컬인 한 클래스의 개체는 공유 종류 하나와 로컬 종류 하나, 두 종류입니다.

열의 범위:

- 풀의 열은 풀의 범위와 키의 범위 중 뒤의 것을 `SHARED`, `MACHINE`, `LOCAL` 순서로 가집니다.
- 링크 열(`EntityLinkColumn`: 참조 열, 또는 `int` 값이 대상 풀의 슬롯을 가리키는 개체 인덱스 열 `EntityIndexColumn.key(name, targetKind, none, reset)`)은 자기와 같거나 앞선 범위의 풀만 가리킬 수 있습니다. `Game.create`가 정의를 `IllegalArgumentException`으로 거부합니다.
- 시뮬레이션이 공유 개체마다 실행 기계에 따라 쓰고 이 기계의 복원이 되돌리는 값(공유 유닛 위 이 기계 인터페이스의 표시, 머신 풀 개체의 인덱스 등)은 공유 풀의 머신 열입니다.
  - 그 키는 머신 범위를 가집니다(`ColumnKey.ofInt(name, 0, reset).withScope(StateScope.MACHINE)`, `ColumnKey.getScope`).
- 공유 개체마다 이 기계 자신의 값으로 복원이 되돌리지 않는 것(공유 유닛 위 로컬 뷰의 표시 등)은 공유 풀의 로컬 열입니다(`withScope(StateScope.LOCAL)`).

시스템의 로컬 값:

- 시스템은 `LocalSnapshotContributor`(`writeLocalSnapshot`, `readLocalSnapshot`)를 구현하고 등록해(`Game.addStateContributor`) 자기 로컬 값을 로컬 구역에 둡니다. 부분은 등록 순서로 쓰입니다.
- 화면의 부분처럼 게임이 도는 동안만 있는 부분은 이름과 함께 `Game.getLocalParts()`에 더하며(`add(name, part)`, `remove(part)`), 등록된 부분 뒤에 이름과 길이와 함께 쓰입니다. 복원은 같은 이름의 더한 부분에 읽어 넣고, 더 이상 없는 부분은 건너뛰며, 캡처 뒤에 더한 부분은 그대로 둡니다.
- 그러면 `LocalStateRebuilder`는 로컬 구역 밖의 로컬 상태만 다시 만듭니다.

#### 3.1.3 롤백에서 머신별 상태

로컬 상태 다시 만들기:

- 로컬 개체는 공유 개체를 가리킬 수 있지만, 복원은 공유 풀을 세대와 함께 되돌리므로 틱이 다시 돌면 그 참조가 새 실행이 같은 슬롯에 둔 다른 개체를 가리킬 수 있습니다.
- 로컬 상태를 가진 시스템은 `LocalStateRebuilder`를 구현해 등록하고(`Game.addStateContributor`), `rebuildLocalState()`에서 자기 로컬 개체와 로컬 열을 비우거나 다시 만듭니다.
- 게임은 스냅샷을 복원할 때마다(타임라인 복원, 저장 게임, 리플레이 시작) 값을 읽은 뒤, 틱 리스너의 `TickListener.onRestore` 전에 이를 부릅니다.
- 다시 만들기는 로컬 상태만 씁니다: 상태 해시를 검사하는 복원(저장 게임, 리플레이 시작, `ReplayPlayer`의 뒤로 탐색, 복원을 검사하는 타임라인)은 상태 해시가 담은 것과 달라지면 `IllegalStateException`으로 실패합니다.

스냅샷의 로컬 구역:

- 스냅샷은 공유 값 뒤에 로컬 구역을 가집니다: 등록된 `LocalSnapshotContributor`, 로컬 행동 저널의 위치, 더한 로컬 부분(`Game.writeLocalSnapshot`). 어느 상태 해시도 이를 다루지 않습니다.
- `StateSnapshotBuffer.capture(game, hashed)`는 두 부분을 담고, `restore(game, checked)`는 둘을 읽습니다.
- `restoreShared(game, checked)`는 공유 부분만 읽고, 이 기계의 로컬 상태는 그대로 두며, 나머지를 다시 만듭니다(`LocalStateRebuilder`).
- 다른 기계로 가는 스냅샷은 로컬 구역을 빼고(`StateSnapshot.withoutLocalSection()`) `StateSnapshot.restoreShared(game)`로 복원합니다.
- 이어 한 게임의 엔진 리플레이 시작 스냅샷이 그런 것이며, 저장 게임은 로컬 구역을 가집니다.
- 전송 형태(`StateSnapshot.write`)는 틱, 상태 해시, 공유 부분의 길이와 값, 그다음 로컬 구역의 길이와 값을 가집니다(`getSize`, `getLocalSize`).

머신 입력과 로컬 행동:

- 카메라, 포인터, 키 상태처럼 클라이언트가 틱마다 앞서 주고 틱 코드가 읽는 값은 `MachineInputSource`(`writeMachineInputs`, `readMachineInputs`)를 구현한 시스템에서 옵니다.
  - 시스템이 아닌 부분은 첫 일반 틱 전에 `Game.getMachineInputs().addSource`로 더합니다.
- 게임의 `MachineInputRecord`는 틱마다 처음 돌 때 값을 기록하고 다시 돌 때마다 적용합니다(`Simulation.isRerun()`, 경계 `Simulation.getFrontierTick()` 아래의 틱). 복원 때의 실시간 값은 다음 첫 실행에 들어갑니다.
- 복원하는 드라이버의 모든 호출, `Timeline.resimulate`(예산에서 멈추는 것도)와 `Timeline.rewind`는 `Simulation.applyLiveInputs()`로 끝납니다.
  - 그래서 클라이언트는 호출 사이에 실시간 값을 읽고 쓰며, 다음 복원이나 틱은 클라이언트가 쓴 것을 실시간 값으로 유지합니다.
- 이 기계 뷰의 표시처럼 틱 코드도 쓰는 로컬 상태에 대한 틱 사이의 클라이언트 쓰기는 `Game.getLocalActions().run(action)`(`LocalAction`, `LocalActionJournal`)을 거칩니다.
  - 틱 사이에는 저널이 적용하고 보관하며, 틱 안이나 저널의 재생 중에는 적용만 하고, 복원 뒤에는 보관한 행동을 그 틱 전에 다시 적용합니다.

드라이버와 효과:

- 틱이 돌기 전에 게임을 읽는 드라이버는 먼저 `Simulation.prepareTick()`을 부릅니다(타임라인이 그렇게 함).
- `Simulation.confirm(ticks)`는 어느 복원도 닿지 않는 것을 버리고, `confirmEffects(ticks)`는 효과만 확정하며(뒤로 탐색하는 리플레이 재생기), `Simulation.dropCourse()`는 되감기 뒤의 경로를 버립니다(`Timeline.truncate`가 부름).
- `TickEffects.submitConfirmed(tick, source, kind, effect)`는 결과 화면 같은 효과를 그 틱이 확정될 때까지 붙잡습니다.
- `submit(tick, source, kind, effect, matchWindow)`는 창 안에서 같은 발원과 종류의 뒤 제출이, 경계를 지난 틱에서도, 다시 시뮬레이션하는 동안 사라진 긴 효과(음악 곡 등)를 이어받게 하므로 멈추지도 다시 시작하지도 않습니다(`getTakenOverCount()`).
- 어느 제출도 이어받지 않은 것은 다시 시뮬레이션이 경계와 창을 모두 지나면 취소됩니다.

#### 3.1.4 공유 상태 해시

- `Game.computeSharedStateHash()`와 `Simulation.computeSharedTickHash()`는 머신 부분을 뺍니다([3.1.2절](#312-상태-범위)이 나열). `Game.hasMachineState()`는 게임에 머신 부분이 있는지 돌려줍니다.
- 네트워크 세션은 그 해시를 주고받고 리플레이는 기록하고 검사하므로, 머신 부분이 다른 기계들도 동기를 유지합니다.
- `Game.computeStateHash()`, 주기 해시(`Simulation.setHashListener`), 스냅샷과 그 검사는 전체 해시를 씁니다.

### 3.2 모드 생명주기

모드는 루트에 매니페스트 `sc4j-mod.json`(id, 이름, 버전, 엔진 API 버전, 진입 클래스)이 있는 jar 하나입니다. 엔진과 그 라이브러리는 SC4J 설치본의 런타임이 제공합니다.

실행과 정체성:

- 실행 하나에서 모드 하나가 자체 클래스 로더에서 돕니다.
- 모드 id는 모드의 저장 폴더와 로그 폴더의 이름입니다([4.6절](#46-모드-저장-폴더)).
- 모드 정체성(`ModIdentity`, 모드 실행의 엔진 `SessionIdentity`)은 엔진 API 버전, 모드 id와 버전, jar 내용의 다이제스트, 모드가 더한 정체성 데이터의 다이제스트입니다.
- 정체성이 같아야 함께 플레이하고 리플레이를 재생할 수 있습니다.
- 외부 데이터를 읽는 모드는 `ModRegistration.addIdentityData`로 그 버전이나 다이제스트를 더합니다.

필요한 모드:

- 모드는 다른 모드 위에 만들 수 있습니다: 매니페스트의 `requires`에 적고([4.1절](#41-매니페스트-필드)) 그 jar를 묶지 않고 그것에 대해 컴파일합니다.
- 런타임이 모드를 위해 필요한 jar를 각각 읽습니다. jar는 따로 있고 모드는 그 클래스를 씁니다.
- 필요한 모드는 모드의 실행을 함께 씁니다: 저장 폴더와 권한이 같습니다([2.17.4절](#2174-권한)). 모드 검사는 그 jar도 봅니다.

모드 호스트:

- 엔진의 모드 호스트(`ModHost`)가 진입 클래스를 만들고(인자 없는 public 생성자), `Mod.load(ModContext, ModRegistration)`을 부르고, 등록된 것을 돌린 뒤 `Mod.close()`를 부릅니다.
- 도구를 돌릴 때는 대신 도구의 클래스를 만들고 `ModTool.run(ModContext)`를 부릅니다. 진입 클래스는 만들지 않습니다([2.14.2절](#2142-도구)).
- 런타임은 모드 jar를 이 호스트로 띄우고, 테스트와 도구는 자기 프로세스에서 모드 인스턴스를 이 호스트로 띄웁니다.

`load`와 `close`([`ExampleMod`](../mods/example/src/main/java/org/fogofwarlabs/sc4j/example/ExampleMod.java)):

- `load(ModContext, ModRegistration)`: 모드에 필요한 것을 열고 검사한 뒤 등록합니다. `ModException`은 실행을 거부합니다. 던지기 전에 연 것을 풉니다.
- `ModContext`가 주는 것:
  - 매니페스트(`getManifest()`)와 설정(`getSettings()`, `SettingValues`);
  - 모드의 파일(`getFiles()`, `ModFiles`: 저장 폴더, 맵, 리플레이, 저장 게임, 캐시와 다른 모든 곳, [2.17.2절](#2172-파일))과 맵 폴더(`createMapFolders()`);
  - 모드 자신의 소켓(`getNetwork()`), 권한(`getPermissions()`), 웹사이트(`openWebsite(address)`), 모두 [2.17절](#217-파일-네트워크-권한);
  - 현재 로캘(`getLocale()`: 런처의 언어, 없으면 시스템의 것이며, 모드가 `setLocale`로 바꿀 때까지. 바뀜은 `addLocaleListener`);
  - 모드 인자(`getArguments()`, `ProgramArguments`), 로거(`getLogger()`), 번역기(`getTranslator()`, [2.12절](#212-번역)), 도구가 쓰는 새 실행의 시작기(`getRuntimeStarter()`, [2.14.2절](#2142-도구));
  - 실행의 작업 범위(`getWork()`): 실행의 스레드, 실행기, 루프. `Mod.close()` 뒤에, 도구 실행에서는 도구가 끝난 뒤에 닫히며, 클라이언트와 게임 세션마다의 범위가 그 자식입니다.
- 리소스는 모드의 클래스 로더로 읽습니다.
- 등록은 `load`가 돌아오면 닫힙니다. 실행에 필요한 것은 등록하는 객체에 두며, 실행은 `ModRun.getContext()`로 컨텍스트에 닿습니다.
- `close()`: 역순으로 풉니다. `load`가 돌아왔을 때만 불립니다.

| 등록 | 무엇 | 예제 |
|---|---|---|
| `getGameDefinition()` | 게임 정의([2.2절](#22-규칙과-시스템-추가)) | `ExampleRules.define` |
| `getContent()` | 콘텐츠 레지스트리([3.3절](#33-콘텐츠-팩)) | `ExampleContent.register` |
| `registerResourceProvider` | 클라이언트 리소스 | 팩 |
| `registerReplayFormat`, `registerSaveFormat` | 리플레이와 저장 형식([2.8절](#28-리플레이와-저장-게임)) | 엔진 형식 |
| `registerGames` | 엔진 기본 태스크용 모드의 게임([2.14.1절](#2141-태스크)) | `ExampleGames` |
| `registerPlaybackGames` | `play-replay`용, 모드 리플레이의 게임만([2.14.1절](#2141-태스크)) | - |
| `registerTask` | 자체 `--task`([2.14.1절](#2141-태스크)) | - |
| `registerClient` | 클라이언트의 첫 화면([2.5절](#25-클라이언트-화면)) | `ExampleLookFactory`를 가진 `StandardClientFactory`. 예제 클라이언트: `ExampleClientFactory` |
| `registerOptions` | 게임 내 옵션([2.11.3절](#2113-게임-내-옵션)) | - |
| `registerLaunchOptions` | 클라이언트의 실행 옵션([2.11.5절](#2115-실행-옵션)) | - |
| `addIdentityData` | 정체성 데이터 | - |

실행이 주는 것:

- `ModRun`은 실행이 받는 것입니다: 컨텍스트, 정체성, 게임 정의, 게임(`findGames()`, `requireGames()`, `findPlaybackGames()`, `requirePlaybackGames()`), 리소스 제공자, 리플레이와 저장 게임(`getReplays()`, `getSaves()`, [2.8절](#28-리플레이와-저장-게임)), 옵션, 로컬 네트워크 방(`createLanRooms()`), 서비스(`getServices()`: `findBeaconLink()`, `findReleaseStatus()`).
- `LaunchRequest`는 시작할 것입니다: 태스크(`findTask()`), 요청된 리플레이(`findReplay()`, 파일과 그 파일의 모드 형식을 가진 `ReplayRequest`)나 참가할 게임(`findJoin()`, 주소 `host:port`나 Beacon.Link 방 `beaconlink:<room id>`인 `JoinTarget`), 클라이언트 실행 옵션의 값(`getOptions()`).

릴리즈 상태:

- 런타임은 더 새 SC4J 릴리즈에 대한 엔진 검사의 상태를 모드에 줍니다(`ModRun.getServices().findReleaseStatus()`, `manifest.version`의 `ReleaseStatus`. 테스트에서는 `null`).
- 상태는 `CHECKING`, `UP_TO_DATE`, `UPDATE_AVAILABLE`, 읽기에 실패하면 `UNKNOWN`입니다(`getState()`, `findLatestVersion()`, `getRunningVersion()`). 최신 릴리즈는 모드가 처음 물을 때 자기 스레드에서 한 번만 읽으므로 메뉴는 프레임마다 물어도 됩니다.
- 런처가 시작한 실행은 런처가 확인한 결과를 쓰며, 그 결과가 없을 때만 직접 읽습니다.
- 테스트는 `new ModHostOptions.Builder(install).setReleaseStatus(ReleaseStatus.of(running, state, latest))`로 고정된 상태를 줍니다.

네이티브 라이브러리:

- 네이티브 백엔드가 읽히기 전에 런타임은 그 라이브러리를 읽을 곳을 정합니다(LWJGL, FFmpeg과 CTranslate2용 JavaCPP, llama.cpp, 스크립트용 wasmtime): 런타임 폴더의 `lib/natives`, 캐시는 그 `.cache`.
- 모드 플러그인은 `run`과 모드의 테스트를 위해 스크립트 호스트의 네이티브를 준비합니다([2.7.1절](#271-런타임과-머신)).
- 이미 정해진 속성(시작 스크립트, Gradle 태스크, 명령줄이 정한 것)은 그 값을 유지합니다.
- 모드는 네이티브 라이브러리 속성을 정하지 않고 네이티브 라이브러리를 읽지 않습니다([2.17.1절](#2171-모드가-쓸-수-있는-것)).

### 3.3 콘텐츠 팩

표준 데이터 팩은 jar 폴더 하나 아래에 JSON 정의, PNG 그림, WAV 또는 Ogg Vorbis 소리를 가집니다. [2.1절](#21-유닛과-데이터-추가)이 모드가 팩을 읽는 방법을 보여 줍니다.

#### 3.3.1 팩의 부분과 리소스

- 팩은 네 부분을 가집니다:
  - `PackSource`는 파일을 읽습니다(`LocalFolder`, `LocalFile`인 zip 압축 파일, 클래스 로더 리소스);
  - `PackAssets`는 그 위의 리소스 제공자입니다(`PackAssets.openResources(loader, root)`, `PackAssets.open(folder)`, `PackAssets.open(zipFile)`);
  - `PackContentReader`는 콘텐츠 스키마로 콘텐츠 파일을 읽습니다;
  - `PackAnimationReader`(콘텐츠 읽기 안)는 애니메이션을 읽습니다.
- 리소스 형식(`pack.json`, 스프라이트 시트, 타일셋, 글꼴, 그림, 파일)은 패키지 `org.fogofwarlabs.sc4j.engine.resource.pack`의 Javadoc입니다([package-info](../sc4j-engine-asset/src/main/java/org/fogofwarlabs/sc4j/engine/resource/pack/package-info.java)).
- 콘텐츠와 애니메이션 형식은 패키지 `org.fogofwarlabs.sc4j.engine.pack`의 것입니다([package-info](../sc4j-engine-sim/src/main/java/org/fogofwarlabs/sc4j/engine/pack/package-info.java)).
- 클라이언트는 모든 그림, 소리, 글꼴, 파일을 등록된 `ResourceProvider`로 읽습니다: `provider.load(ResourceTypes.SPRITE_SHEET, ResourceKey.of("soldier"))`.
- `ResourceType<T>`는 리소스의 모델 클래스를 가진 열린 키이며, 엔진 타입(`ResourceTypes`: 스프라이트 시트, 팔레트, 타일 그래픽, 타일셋 범례, 그림, 소리, 문자열 표, 글꼴, 원본 파일)은 `sc4j-engine-asset`의 모델을 읽습니다.
- `pack.json`에서 타입마다 리소스 id에서 팩 경로로의 절 하나(`spriteSheets`, `tilesets`, `pictures`, `sounds`, `fonts`, `files`, ...)를 읽습니다.
- 스프라이트 시트, 타일셋, 글꼴, 그림의 모든 그림은 PNG나 JPEG 파일이며(`PictureCodecs.STANDARD`), 다른 형식은 거절합니다. JPEG 그림에는 투명도가 없습니다.
- 스프라이트 시트 정의는 레이어를 역할로 나열합니다(`"layers": [{"role": "color", "image": "soldier.png"}, {"role": "team_mask", "image": "soldier_team.png"}]`). 스칼라 역할은 채널 하나를 읽고(`"channel"`: `red`, `green`, `blue`, `alpha`. 팔레트 PNG는 팔레트 색과 투명도로 읽습니다), `"trimmed": true`는 모든 프레임을 보이는 픽셀로 자릅니다.
  - `VisualSprites`의 기본값 `TextureSampling.LINEAR`는 셀 가장자리 픽셀을 이웃 셀과 섞습니다. 셀 가장자리에 투명 픽셀 하나를 비우거나, `"trimmed": true`를 쓰거나(이때 모든 프레임은 가장자리 색의 투명 테두리를 가집니다), `TextureSampling.PICTURE`로 그립니다.
  - `"channel"`이 없으면 `shadow`와 mod가 더한 역할을 포함해 모든 스칼라 역할이 빨강을 읽습니다. 검은색과 투명도로 그린 그림자 그림은 `"channel": "alpha"`를 적습니다.
  - 디테일 시트 `<id>-<n>x`는 시트와 같은 레이어와 격자를 가지며 프레임 크기와 앵커가 시트의 `n`배입니다. 그려지는 크기는 시트와 같습니다: `DetailUtils.loadSpriteSheets`가 레이아웃의 픽셀당 단위를 `n`배로 하고, 픽셀당 색 텍셀(`SpriteSheet.getTexelsPerPixel(LayerRoles.COLOR)`)이 시트의 `n`배가 아닌 디테일 시트는 거절합니다.
- 파티클 스타일은 클라이언트의 리소스 타입 `ParticleStyle.RESOURCE_TYPE`입니다. 모드는 팩을 연 직후, 팩을 읽기 전에 더합니다: `pack.addType(ParticleStyle.RESOURCE_TYPE, ParticleStyleLoader.SECTION, new ParticleStyleLoader())`.
  - `pack.json`은 `particles` 절에 스타일을 나열하고(`"particles": {"sparks": "effects/sparks.json"}`), `pack.load(ParticleStyle.RESOURCE_TYPE, ResourceKey.of("sparks"))`가 하나를 읽습니다. 읽을 때마다 새 스타일을 만드므로 읽은 스타일을 보관합니다.
  - 정의는 `ParticleStyle.Builder`의 값을 이름으로 가집니다(`{"burst": 12, "life": [0.2, 0.5], "speed": [40, 120], "colors": [[0, "#FFF0A0"], [100, "#00401000"]], "blendMode": "additive"}`). 없는 필드는 빌더의 값을 그대로 씁니다. 필드는 `ParticleStyleLoader`의 Javadoc에 있습니다.
  - `ParticleStyleLoader` 하위 클래스는 게임의 모양과 힘을 자기 타입 이름으로 읽습니다(`readShape`, `readForce`). 다른 형식의 로더는 그림을 `PackPictureUtils.read`로, 색을 `PackPaletteUtils.parseColor`로 읽습니다.

#### 3.3.2 콘텐츠 파일

- `content.json`은 콘텐츠 종류마다 절 하나(`units`, `weapons`, `motionProfiles`, `upgrades`, `techs`, `orders`, `sounds`, `visuals`, `factions`, `resourceKinds`, ... 와 모드 자신의 종류), 애니메이션 절 `animationKinds`와 `animationSets`, 그리고 `requirements`를 가집니다.
- 절은 타입 이름마다 속성 이름별 속성 값(`"hitPoints": 40`)을 정하거나, 기본값을 가진 타입의 이름 배열입니다.
- `PackContentReader.read(pack, schema)`는 콘텐츠 스키마(보통 모드의 `ContentRegistry`)로 이를 `PackContent`에 읽습니다.
- `PackContent.register`는 그 타입과 애니메이션 라이브러리를 더합니다.

#### 3.3.3 애니메이션

- 애니메이션 세트는 `animationSets`에 선언하고 팩의 스프라이트 시트에서 애니메이션을 가져옵니다(`"guard": {"spriteSheet": "soldier"}`, 기본은 자기 이름의 시트).
  - 애니메이션마다 자기 시트가 있는 세트는 그 시트들을 나열합니다(`"guard": {"spriteSheets": ["guard-walk", "guard-attack"]}`): 각 애니메이션은 자기가 적힌 시트에서 그려지고, 시트의 `rows`가 방향 행이며, 종류 하나는 시트 하나에만 적습니다.
- `idle`, `walk`, `attack`, `construct`, `death`라는 이름의 애니메이션은 같은 이름의 엔진 종류의 애니메이션입니다. `animationKinds`는 팩이 더하는 종류를 나열합니다(`["collapse"]`).
- 시각 타입(`visuals`)은 스프라이트 시트(`spriteSheet`, 기본은 자기 이름), 시트의 방향 행(`facings`, 기본값 `1`), 세트(`"animationSet": "soldier"`)를 정합니다.
- 유닛 타입은 시각을 정하며(`"visual": "soldier"`), 투사체의 이동 프로필도 같습니다.
- 애니메이션은 콘텐츠 id로 소리 타입을 재생하므로(`{"sound": "hit"}`) 소리는 다른 타입처럼 `sounds`에 선언합니다.
- 명령어 하나는 키워드 하나를 가진 객체 하나입니다: `frame`(시트의 열. 클라이언트는 방향에서 방향 행을 고름), `wait`, `waitRandom`, `jump`, `chance`를 가진 `randomJump`, `call`, `return`, `end`, `sound`, `attack`(유닛 무기 마운트의 인덱스), `move`(월드 단위).
- 모드는 `PackContentReader.read(pack, schema, instructionTypes)`로 명령어 키워드를 더합니다.

#### 3.3.4 종류, 속성, 테이블

종류와 속성:

- 콘텐츠 종류는 열린 키 `ContentKind<T>`입니다(엔진 종류는 `UnitType.KIND`, `WeaponType.KIND`, ...).
- 종류의 필드마다 JSON 이름, 기본값, 열과 함께 한 번 선언한 `TypeProperty`입니다: `IntProperty`, `BooleanProperty`, `ReferenceProperty`(다른 종류의 타입), `CostProperty`(자원 종류마다의 양), `AmountsProperty`(다른 종류의 타입마다의 양), `TypeSetProperty`(태그 같은 다른 종류의 타입 집합), `FootprintProperty`, `CollisionShapeProperty`, `ReferenceListProperty`, `ConstantProperty`(열 없는 상수 값).
- 레지스트리는 속성에 그 종류 안의 위치를 인덱스로 주며, 테이블은 이를 통해 찾지 않고 열을 얻습니다. 속성은 한 종류에 속하고 모든 콘텐츠에서 같은 위치를 가집니다.
- 엔진은 자기 속성을 등록합니다(`UnitProperties`, `WeaponProperties`, `MotionProperties`, ..., 플레이어별 값은 `PlayerProperties`).
- 모드도 같은 방법으로 자기 속성을 등록합니다([2.1.3절](#213-자기-종류와-속성)).

테이블:

- 게임마다 종류별로 `TypeTable`과 `PlayerTable`을 가집니다(`game.getContent().getTable(UnitType.KIND)`, `getPlayerTable(UnitType.KIND)`).
- 값 몇 개를 읽는 코드는 속성과 타입을 적습니다(`units.get(UnitProperties.HIT_POINTS, type)`, `players.get(PlayerProperties.UNIT_COUNT, player, type)`).
- 많이 읽는 시스템은 붙을 때 열을 한 번 찾고(`IntColumn hitPoints = units.getColumn(UnitProperties.HIT_POINTS)`) 인덱스로 읽습니다.

#### 3.3.5 콘텐츠 id와 인덱스

콘텐츠 id:

- 모든 콘텐츠 요소(유닛 타입, 무기, 진영, 자원 종류, 명령, 스탯, 소리, 시각, 애니메이션 종류, 프로그램과 세트)는 `ContentId` `namespace:name`을 가지며, 보통 `my-mod:name`입니다(소문자, 숫자, `_`, `-`, `.`, 그리고 이름 안의 `/`).
- 데이터 파일, 맵, 저장 게임, 진단은 이것으로 요소를 가리킵니다.
- `pack.json`이 팩의 `namespace`를 선언하며, 팩의 파일은 그 안에서 맨 이름을 씁니다.
- 정체는 `new UnitType(ContentId.of("my-mod", "worker"))`로 선언합니다. 엔진 자신의 것(엔진 스탯)은 네임스페이스 `sc4j`를 씁니다.

인덱스:

- 정체는 자기 인덱스를 갖지 않습니다. 등록된 레지스트리(`ContentRegistry`, `ContentDefinition`으로 얼려짐)가 등록 위치를 인덱스로 주므로, 같은 정체가 두 정의에서 다른 인덱스에 있을 수 있습니다.
- 게임별 테이블과 시스템은 인덱스를 한 번 찾고(`TypeTable.indexOf`, `ContentDefinition.getTypes(UnitType.KIND).indexOf`) 배열을 씁니다. 커맨드는 이 인덱스를 실으며, 상태 스냅샷도 이를 씁니다.
- 애니메이션 종류, 프로그램, 세트는 콘텐츠의 `AnimationLibrary`의 콘텐츠입니다(`ContentRegistry.setAnimations`. `PackContent.register`가 콘텐츠 파일의 라이브러리로 부름. 엔진 애니메이션 종류가 모든 라이브러리의 앞에 옴).
- 시각 타입은 콘텐츠 id로 세트를 가리킵니다.

### 3.4 게임 모델: 개체와 풀

#### 3.4.1 개체 종류와 풀

- 모든 게임은 등록된 `EntityKind`(열린 키)마다 풀 하나를 가집니다: `Unit.KIND`와 `Projectile.KIND`가 미리 등록되며, 모드는 오버레이 계층의 이미지 같은 자기 종류를 `addEntityKind`로 더합니다.
- 종류마다 다음을 가집니다:
  - 풀 용량(`setPoolCapacity(kind, n)`): 슬롯 수이며, 보급 같은 콘텐츠의 용량 종류가 아닙니다. 설정이 `GameSetup.Builder.setPoolCapacities`로 바꿀 수 있습니다;
  - 슬롯 정책(`setSlotPolicy`);
  - 팩토리: 유닛에 자기 필드가 필요한 모드는 `setEntityFactory(Unit.KIND, MyUnit::new)`를 정하며, 엔진 시스템은 그 유닛을 유닛으로 봅니다.
- 모든 시스템은 풀을 읽습니다(`game.getPool(kind)`). 종류의 소유자만 한 번 얻은 할당기(`game.claimAllocator(kind)`)로 할당하고 풉니다(유닛 생명주기가 유닛을, 투사체 시스템이 투사체를 소유).
- 게임 안의 유닛은 `MovementSystem.place(unit, x, y)`로 다른 곳에 놓이며, 공간 색인 항목과 정확한 위치가 함께 옮겨집니다.
- `Unit`은 정체(슬롯과 세대), 소유자, 타입(콘텐츠 안의 인덱스 `getTypeIndex()`와 함께), 위치, 생명주기 상태(`getLifecycleState()`: `SPAWNED`, `UNDER_CONSTRUCTION`, `COMPLETE`, `DYING`, `REMOVED`)를 가지며, 이들은 유닛 생명주기로만 바뀝니다([2.2.6절](#226-유닛-생명주기)).
- 풀과 열의 범위는 [3.1.2절](#312-상태-범위)에 있습니다.

#### 3.4.2 열과 참조

- 시스템이 개체마다 가지는 것은 모두 그 시스템이 선언한 열입니다(`GameSystem.declareColumns(ColumnRegistrar)`): 이동 시스템의 이동 상태(속도, `Direction`인 방향, `MovementFlags`, 목적지. 엔진 내부), 명령 시스템의 명령(`OrderSystem.findOrderType(unit)`, `findOrderTargetUnit(unit)`), 전투 시스템의 체력(`CombatSystem.getHitPoints(unit)`), 경로, 공간 색인 노드, 생산, 채집.
- 다른 개체에 대한 참조는 `EntityRefColumn`(`EntityRefColumn.key(name, Unit.KIND, reset)`)입니다: 64비트 값 하나로 저장되고(슬롯 인덱스와 세대 각 32비트, `EntityRef.encode`), 풀과 함께 해시와 스냅샷에 들어가며, 개체가 풀리면 `null`로 읽힙니다.
- 모드 자신의 개체별 상태는 자기 시스템에서 같은 방법으로 선언한 열이거나, `GameDefinition.Builder.addColumn(kind, key)`로 더한 열입니다.

#### 3.4.3 풀 배치와 성장

풀 배치:

- 메모리 규칙이 종류의 슬롯 순서를 정하는 게임은 풀 배치를 정합니다(`setPoolLayout(kind, PoolLayout)`).
- 배치는 게임마다 팩토리와 슬롯 정책을 만들므로(`createFactory`, `createPolicy`, 게임의 `SystemContext`를 받음) 그 개체는 자기 게임의 시스템을 가리킬 수 있고, 그 정책은 받은 빈 목록을 가지고 원본 링크를 쓸 수 있습니다. `onPoolCreated`는 할당기를 넘깁니다.
- 종류의 개체는 생명주기, 플레이어 행동, 시각 상태에서 그대로 그 종류의 개체입니다.
- 한 게임의 세 호출은 같은 `SystemContext`를 받으므로, 배치는 게임별 풀 상태(정책, 할당기, 목록)를 컨텍스트에서 얻은 그 게임의 시스템에 넘깁니다.

성장:

- 배치는 풀을 0부터 시작하게(`getIndexBase()`: 개체 인덱스 `0`부터 용량 빼기 1) 하고 성장하게(`createGrowth(context)`, 게임마다. 예를 들어 `PoolGrowth.ofStep(step, maximum)`, `PoolGrowth.ON_REQUEST`, 또는 자기 게임의 시스템을 읽는 성장) 할 수도 있습니다.
- 풀은 할당이 빈 슬롯을 찾지 못하면 자랍니다: 두 단계 할당은 `EntityAllocator.grow()`로 성장 한 번만큼, 또는 게임이 계산한 용량까지 `grow(capacity)`로 한 번에.
- 슬롯 정책이 더해진 슬롯을 잇습니다(`SlotPolicy.append`, 이를 빈 목록의 머리로 만들 수 있음).
- 용량은 해시와 스냅샷에 들어가며, 복원은 스냅샷의 용량을 씁니다.
- 용량으로 자기 배열의 크기를 정하는 게임의 부분은 리스너를 더합니다(`EntityPool.addCapacityListener`). 리스너는 성장과 용량을 바꾼 복원마다 호출됩니다.
- 성장하는 종류의 상태는 열과 개체 필드에 있습니다.

링크와 빈 목록:

- 게임 자신의 메모리가 쓰는 링크 필드(게임 메모리가 가진 침투형 목록의 다음과 이전 개체)는 그 시스템이 선언한 열에 있습니다.
  - 게임별 정책은 `SlotPolicy.onColumnsCreated(columns)`에서 이를 받아 자기 호출에서 읽고 쓰며, 풀이 해시하고, 스냅샷하고, 키웁니다.
  - 게임 밖의 풀(시스템의 개인 풀, 테스트)은 `EntityAllocator`의 열 키로 그런 열을 선언합니다.
- 빈 목록과 그 링크는 정책에 속합니다(`SlotPolicy`의 링크 계약).
  - 풀은 빈 목록에서 첫 인덱스와 호출자가 가리킨 빈 슬롯의 다음 인덱스만 읽고(`findFirstFree`, `findNextFree`), 정책의 호출, `EntityAllocator.clear()`, `restoreFree`로만 씁니다.
  - 확정, 풀기, 은퇴, 해제는 그 슬롯의 빈 목록 링크를 정책에 맡기므로, 정책은 할당된 슬롯의 링크에 자기 목록(활성 목록)을 둘 수 있고, 해시와 스냅샷은 모든 링크를 있는 그대로 담습니다.
- 게임의 메모리가 빈 목록에 링크로 넣은 할당된 슬롯은 첫 빈 슬롯이 되면 거부됩니다(`AllocatedSlotRule.REFUSE`, 기본값).
- `SlotPolicy.getAllocatedSlotRule()`에서 `REUSE`를 돌려주는 정책은 할당이 그 슬롯을 사용 중인 슬롯 사이의 그 자리에서, 세대를 올리고 `ON_ALLOCATE` 열을 초기화해 다시 내주게 합니다.
- 빈 목록 머리의 은퇴한 슬롯은 두 규칙 모두에서 거부됩니다.

#### 3.4.4 대역 개체

- 임시 대역 개체(타입에 대해 묻거나 배치를 미리 보기 위한 유닛)는 게임 상태가 아닙니다.
- 개체가 상태를 열에 두는 종류는 임시 슬롯을 요청합니다(`setScratchSlot(kind, true)`, `GameDefinition.hasScratchSlot`, `EntityPool.hasScratchSlot`. 게임 밖의 풀은 `EntityAllocator`에 `scratchSlot`을 넘김): 1부터 시작하는 풀의 인덱스 `0`에 있는 대역입니다. `Game.create`는 그런 풀을 0부터 시작하게 하는 풀 배치를 거부합니다.
- 게임은 `EntityPool.acquireScratch()`로 이를 받아 열과 필드를 채우고, 질문하고, 보통 `finally`에서 `releaseScratch(entity)`로 돌려줍니다. 돌려주기 전의 두 번째 받기는 `IllegalStateException`으로 실패합니다.
- 풀은 이를 할당하거나, 나열하거나, 참조하거나, 세지 않으며, 상태 해시는 이를 빼고 스냅샷은 아무것도 담지 않습니다. 그 열 항목은 돌려줄 때, 풀을 비울 때, 복원 뒤에 기본값으로 초기화되고, 쥐고 있는 동안의 담기는 `IllegalStateException`으로 실패합니다.
- 그 개체 필드는 앞선 사용이 쓴 것을 복원을 넘어서도 유지합니다. 질문이 읽는 모든 개체 필드를 `acquireScratch()` 뒤에 쓰세요.
- 임시 슬롯이 없는 종류는 대역을 풀 밖에 둡니다: 게임이 종류의 팩토리로 어느 슬롯도 갖지 않을 인덱스에 만들어 보관하며, 열을 쓰지 않습니다.

### 3.5 하나의 애플리케이션 모델

엔진이 프로세스를 소유합니다: 모드는 부분을 등록하며, 루프나 `main`을 두지 않습니다. 파일, 네트워크, 다른 프로그램은 엔진을 통해서만 씁니다([2.17절](#217-파일-네트워크-권한)).

| 실행 | 도는 것 |
|---|---|
| 창(`--task` 없음) | 클라이언트 플랫폼 위의 `ClientShell`: 엔진 설정에서 온 창과 장치, `SceneClient` 위의 모드 `ClientFactory` 씬, 설정의 수직 동기화와 프레임 한도 아래 `ClientHost.run`의 프레임 |
| `--task <name>` | 그 이름의 모드 `ModTask`, 없으면 게임을 가진 모드의 엔진 기본 태스크 |
| `--tool <id>` | 매니페스트가 그 id로 이름을 댄 `ModTool`. 모드는 불러오지 않음 |

- 클라이언트 없는 모드는 태스크와 도구만 돌립니다.
- 게임 없는 모드는 자기 태스크만 가집니다.

## 4. 참조

### 4.1 매니페스트 필드

`sc4j-mod.json`은 jar 루트에 있으며([예제](../mods/example/src/main/resources/sc4j-mod.json)) 클래스를 읽지 않고 읽힙니다(`ModManifestReader`). 문제가 있으면 런처에서 모드가 `ERROR`가 됩니다([4.5절](#45-런처-상태)).

| 필드 | 필수 | 값 |
|---|---|---|
| `format` | 예 | `1` |
| `id` | 예 | 모드 id |
| `name` | 예 | 언어별: `{"en": "My Mod", "ko": "...", "zh": "..."}`. 런처는 `en`, `ko`, `zh`(간체 중국어)를 보여 주며, 표시 언어가 없으면 영어를 보여 줍니다 |
| `version` | 모드 플러그인이 씀 | 모드 버전: Gradle 프로젝트의 `version`. 정체성에 속함 |
| `engine` | 모드 플러그인이 씀 | 플러그인의 SC4J 버전의 엔진 API 버전 `MAJOR.MINOR`. 메이저가 같고, 메이저 0에서는 마이너도 같을 때, 1.0부터는 모드의 마이너가 더 높지 않을 때 돕니다([API 정책 3.1](api-policy.ko.md#31-sc4j-버전과-엔진-api-버전)) |
| `entry` | 예 | 진입 클래스의 전체 이름 |
| `requires` | 아니요 | 이 모드가 기반으로 하는 모드: `[{"id": "base-game", "version": "0.3.0"}]`. 각각 메이저가 같고, 메이저 0에서는 마이너도 같으며, 더 낮지 않은 버전으로 한 번 설치되어야 합니다. 런타임은 필요한 jar를 각각 모드의 클래스 로더 아래 자체 클래스 로더에서 읽으므로 모드는 그 클래스를 묶지 않고 씁니다(필요한 모드의 진입 클래스는 만들지 않음). 필요한 jar는 실행의 정체성에 속합니다 |
| `description`, `authors`, `website`, `license` | 아니요 | 런처의 모드 정보. `website`는 `http` 또는 `https` 주소이고, `license`는 에셋 라이선스가 요구하는 표기를 담습니다 |
| `notices` | 아니요 | `name`처럼 언어별인 짧은 법적 고지: `[{"en": "Example Game is a trademark of Example Company.", "ko": "..."}]`. 정보 상자가 모드 이름 아래에 표시 언어나 영어로 나열합니다 |
| `images` | 아니요 | `icon`, `banner`, `screenshots`: jar 안의 PNG 경로. 아이콘은 정사각형(512 x 512), 배너는 약 7:1(1740 x 256: 런처는 높이 128로 카드를 덮게 키우거나 줄여 잘라 보여 줌), 스크린숏은 16:9([브랜딩](branding/README.ko.md#모드-그림)) |
| `settings` | 아니요 | 실행 전 설정([2.11.1절](#2111-실행-전-설정)) |
| `engineDefaults` | 아니요 | 엔진 설정의 모드 기본값: `{"gameFrameLimit": 300, "menuFrameLimit": 100, "musicVolume": 70}`. 키마다 엔진 설정이고 값마다 그 설정의 검사를 통과하는 값입니다. 플레이어가 값을 저장하지 않은 동안 런처의 폼과 실행이 씁니다(`ModManifest.getEngineSettings()`) |
| `engineSettings` | 아니요 | 런처의 폼이 모드의 설정 뒤에, 엔진 기본 옵션 팝업이 모드의 게임 내 옵션 뒤에 나열한 순서로 보여 주는 엔진 설정: `["musicVolume", "uiScale"]`. 키마다 엔진 설정이고 한 번씩 나열합니다. 기본은 없음. 실행은 모든 엔진 설정을 유지합니다(`ModManifest.getLauncherSettings()`, `getShownEngineSettings()`) |
| `tools` | 아니요 | 명령줄 도구: `[{"id": "check", "entry": "com.example.mymod.CheckTool", "description": {"en": "Checks the data."}}]`. `id`(필수)는 모드 id 같은 형태이며 모드 안에서 유일합니다. `entry`(필수)는 도구 클래스의 전체 이름이며, 인자 없는 public 생성자를 가진 모드 jar 안의 구체 `ModTool`입니다. `description`은 `name`처럼 언어별입니다([2.14.2절](#2142-도구)) |
| `folders` | 아니요 | 모드 페이지가 열기를 제공하는 저장 폴더, 나열한 순서로: `[{"id": "maps", "path": "maps", "label": {"en": "Open maps folder", "ko": "..."}}]`. `id`는 설정 키 같은 형태이며 모드 안에서 유일하고, `path`는 `/`를 쓴 `userdata/mods/<id>/` 기준 상대 경로이며(절대 경로, 드라이브, `..`, 빈 경로는 안 됨), `label`은 `name`처럼 언어별입니다. 없는 폴더는 열 때 만들어집니다 |

### 4.2 모드 플러그인 태스크와 설정

- 모드 플러그인 `org.fogofwarlabs.sc4j.mod`는 엔진과 같은 버전으로 Maven Central에 있습니다([1.3절](#13-모드의-파일)이 `settings.gradle`을 보여 줌).
- 모드 id는 `src/main/resources/sc4j-mod.json`의 `id`이고, 모드 버전은 프로젝트 버전입니다(`gradle.properties`나 `build.gradle`의 `version`).
- 매니페스트, `id`, 프로젝트 버전이 없으면 빌드가 실패합니다.
- 플러그인은 jar의 매니페스트에 `version`과 `engine`을 씁니다. 원본 매니페스트가 둘 중 하나를 가지거나, 플러그인의 엔진이 읽는 `format`이 없으면 빌드가 실패합니다.

| 태스크나 설정 | 효과 |
|---|---|
| 컴파일 | 빌드의 어느 프로젝트가 가지든 모드의 모든 소스 세트를 플러그인 버전의 SC4J 모드 API(런타임이 제공하는 엔진 모듈)에 대해 컴파일합니다. 묶지 않습니다 |
| `processResources` | `sc4j-mod.json`에 `version`과 `engine`을 씁니다 |
| `jar` | `build/libs/<id>.jar`. 재현 가능(타임스탬프 없음, 고정 순서, 중복은 실패), `META-INF/`에 `LICENSE`와 `NOTICE`. `sc4j-mod.json`이 다른 id, 다른 버전, 없는 진입 클래스나 도구 클래스를 가리키거나 라이선스 파일이 없으면 실패합니다 |
| `checkMod` | jar와 그것이 요구하는 모드가 모드에 열린 것만 쓰는지 검사하고, 보고서 `build/reports/sc4j/mod-check.txt`를 씁니다([2.17.1절](#2171-모드가-쓸-수-있는-것)). `check`, `run`, `installMod`가 여기에 기댑니다 |
| `run` | 설치본의 사용자 데이터(또는 `build/sc4j-run`)와 `--allow all`로 플러그인의 엔진 런타임에서 jar를 돌립니다. `sc4jMod.allowAll`이 `false`이거나 `--args`에 `--allow`가 있으면 `--allow all`은 빠집니다([2.17.7절](#2177-런처-없이-실행)). `--args='--task simulate'`는 런타임 옵션을 넘기고, `--debug-jvm`은 디버거를 기다립니다 |
| `installMod` | jar를 `<install>/mods/`에 복사합니다(Gradle 속성 `sc4j.install`, 또는 `sc4jMod.install`) |
| `prepareRun` | `run`용 엔진 런타임의 네이티브 라이브러리를 `build/sc4j-run/natives`에 준비합니다 |
| `prepareScriptNatives` | `run`과 모드의 테스트용 스크립트 호스트 네이티브를 `build/sc4j-run/script-natives`에 준비합니다 |
| `runBeaconLinkNode` | Beacon.Link 방 테스트용으로 플러그인 엔진의 Beacon.Link 노드를 `127.0.0.1:7455`에서 돌리고, 상태는 `build/sc4j-run/beaconlink-node`에 둡니다([2.9.11절](#2911-네트워크-코드-테스트)). `--args`는 노드 옵션을 넘기고, 거기의 `--state`나 `--bind`가 기본값을 대신합니다 |
| `<소스 세트>Javadoc` | `sc4jMod.sourceSets` 중 `main`이 아닌 소스 세트마다의 Javadoc(`mod`는 `modJavadoc`). 그 프로젝트에 같은 태스크가 있으면 만들지 않습니다. `check`가 돌립니다 |
| `sc4jMod` | `id`(선택, 매니페스트의 `id`와 같아야 함. 빌드 태스크가 매니페스트를 쓸 때 필요), `sourceSets`(jar에 넣을 다른 소스 세트), `install`, `allowAll`(`run`에 `--allow all`, 기본값 `true`. Gradle 속성 `sc4j.allowAll`), `licenses`(`META-INF/`의 파일, 기본값은 루트 프로젝트의 `LICENSE`와 `NOTICE`) |

- `jar`, `run`, `runBeaconLinkNode`, `installMod`가 그룹 `sc4j`를 이룹니다.
- `run`과 런타임의 JVM은 LWJGL이 `sun.misc.Unsafe`를 부른다는 경고를 출력합니다. 실행을 멈추지 않습니다.
- `tasks.named('jar') { from(...) }`은 파일을 더합니다.
- 실행 시점 라이브러리는 jar에 들어가고, `checkMod`가 그 클래스도 검사합니다. 런타임의 라이브러리(LWJGL, FFmpeg, ...)는 모드가 쓸 수 없습니다. 라이브러리의 라이선스를 확인합니다([4.8절](#48-에셋의-라이선스)).

### 4.3 기본 태스크

게임을 등록한 모드는 이 태스크를 가지며, 재생 게임만 등록한 모드는 `play-replay`만 가집니다([2.14.1절](#2141-태스크)).

| 태스크 | 인자 | 하는 일 |
|---|---|---|
| `simulate` | `--map`, `--seed`, `--ticks`, `--tick-hashes <file>`, `--outcome <file>`, `--record <file>` | 컴퓨터 플레이어의 게임을 끝나거나 틱 수에 이를 때까지 |
| `play-replay` | 런타임 `--replay`. `--tick-hashes`, `--outcome` | 리플레이가 만드는 앞으로만 가는 재생기(`createPlayer(games, ReplayPlayer.FORWARD_ONLY)`)로 리플레이를 그 형식(`readPlayback`)으로 재생합니다. 검사점이 다르면 실패합니다 |
| `network-test` | `--map`, `--seed`, `--ticks`, `--rollback`, `--tick-hashes` | 한 프로세스 안에서 루프백 로컬 네트워크 둘 위의 `NetworkGame` 둘로 호스트(`LobbyHost`)와 손님(`LobbyGuest`)을 돌립니다(아무 `GameNetwork` 위의 `NetworkTestTask.play`). 해시가 다르면 실패합니다 |
| `network-game` | `--map`, `--seed`, `--ticks`, `--host <file>`이나 런타임의 `--join`, `--beaconlink-host`, `--beaconlink-join`, `--rollback`, `--jitter <ms>`, `--tick-hashes`, `--outcome` | 런타임 둘이 하는 네트워크 게임의 기계 하나(`NetworkGameTask`): 모드 방 규칙(`ModGames.createRoomRules`)의 컴퓨터 플레이어가 게임이 결정되거나 틱 수에 이를 때까지 합니다. 두 기계는 같은 리플레이를 씁니다 |

### 4.4 런타임 명령줄

`sc4j-runtime --mod <jar> [options] [-- <mod arguments>]`(`--help`는 사용법을 출력).

| 옵션 | 값 |
|---|---|
| `--mod <jar>` | 돌릴 모드 jar(필수) |
| `--install <dir>` | SC4J 설치 폴더(기본값: 런타임 위치에서 찾음) |
| `--settings <json>` | 설정 값 파일(기본값: `<install>/userdata/mods/<id>/settings.json`) |
| `--setting <key>=<value>` | 이 실행에만 쓰는 모드 설정 값(반복 가능). 설정 값 파일보다 우선하고 저장되지 않음. 상대 경로는 작업 폴더에서 시작하며, 여기 적은 폴더나 파일은 모드가 권한 요청 없이 읽을 수 있음 |
| `--storage <dir>` | 모드의 저장 폴더(기본값: `<install>/userdata/mods/<id>`) |
| `--log <dir>` | 로그 폴더(기본값: `<install>/userdata/logs/<id>`) |
| `--account <dir>` | Beacon.Link 계정 폴더(기본값: 이 실행만의 손님) |
| `--seeds <file>` | 먼저 연락할 Beacon.Link 노드 목록 |
| `--seed <host:port>` | 먼저 연락할 Beacon.Link 노드(반복 가능) |
| `--peers <file>` | 이 기계의 다른 프로그램과 함께 쓰는 Beacon.Link 피어 파일(기본값: 보관하지 않음) |
| `--no-port-mapping` | 라우터에 Beacon.Link 포트를 열어 달라고 요청하지 않음 |
| `--launcher-link <file>` | 실행을 시작한 런처의 소켓 |
| `--translation-preset <id>` | 런처 없이 쓰는 설치된 번역 프리셋 |
| `--translation-device automatic\|cpu` | 그 프리셋 모델의 장치(기본값: `automatic`) |
| `--language <tag>` | 사용자의 언어, 예를 들어 `en`이나 `ko`(기본값: 시스템의 것) |
| `--allow <permission>` | 이 실행에서 모드에 허용(반복 가능): `network`, `read-file=<file>`, `write-file=<file>`, `read-folder=<dir>`, `write-folder=<dir>`, `all`([2.17.7절](#2177-런처-없이-실행)) |
| `--started-by-mod` | 모드가 시작한 실행(`RuntimeStarter`가 정함). `--` 뒤의 경로는 권한이 아님 |
| `--task <name>` | 모드의 태스크([2.14.1절](#2141-태스크))나 기본 태스크([4.3절](#43-기본-태스크))를 돌림 |
| `--replay <file>` | 리플레이를 재생(클라이언트나 태스크에 넘김) |
| `--join <host:port>\|beaconlink:<room id>` | 게임에 참가(클라이언트나 태스크에 넘김) |
| `--input-script <file>` | 입력 스크립트에서 클라이언트의 입력을 줌([2.13절](#213-테스트-작성)). `--control`, `--task`, `--tool`과 함께 쓸 수 없음 |
| `--control <port>` | 외부 프로그램이 클라이언트를 제어하는 포트를 `127.0.0.1`에 엶. `0`이면 빈 포트를 씀. `--input-script`, `--task`, `--tool`과 함께 쓸 수 없음([클라이언트 제어](client-control.ko.md)) |
| `--hidden` | 창과 소리 없이 클라이언트를 돌림. `--task`, `--tool`과 함께 쓸 수 없음 |
| `--tool <id>` | 모드를 불러오지 않고 `--` 뒤의 인자로 모드의 도구를 돌림([2.14.2절](#2142-도구)). `--replay`, `--join`과도 함께 쓸 수 없음 |
| `-- <arguments>` | 모드 인자(`ModContext.getArguments()`), 또는 도구의 인자. 거기 있는 경로는 권한입니다 |

- Beacon.Link는 `--seeds`, `--seed`, `--peers`가 있을 때만 제공됩니다.
- 런처는 모드의 설정, 저장, 로그 폴더와 자기 표시 언어(`--language`)로 런타임을 시작하고, 실행의 권한 창, 파일 창, 웹사이트 창을 런처 링크로 보여 줍니다.
- 명령줄과 종료 코드는 모듈 `sc4j-runtime-link`의 계약 하나이며(`RuntimeArguments`, `RuntimeExitCode`), 런처가 쓰고 런타임이 읽습니다.
- Windows에서 런타임은 시스템의 ANSI 코드 페이지에 없는 문자를 포함해 인자의 모든 문자를 받습니다. 그런 문자가 있는 인자가 있으면 인자의 `*`와 `?`는 파일 이름으로 확장되지 않습니다. 코드 페이지가 UTF-8이 아닌 JDK에서는 예외가 있습니다. Java 인자 파일(`java @file`)의 인자와 Gradle 명령줄의 `--args`에 적은 텍스트입니다. 태스크 `run`의 이런 인자는 `build.gradle`에 적으세요: `tasks.named('run') { args '--setting', 'title=지도' }`.

| 종료 코드 | 뜻 |
|---|---|
| 0 | 정상 종료 |
| 1 | 실행 실패 |
| 2 | 명령줄이나 설정 오류 |
| 3 | 모드 읽기나 검증 실패 |

끝까지 실행된 도구는 종료 코드를 직접 정합니다.

### 4.5 런처 상태

런처는 설치된 모드마다 상태를 보여 줍니다(`--list`는 이를 명령줄에 출력, [1.6절](#16-런처에서-실행)).

| 상태 | 이유 |
|---|---|
| `READY` | 없음: 모드를 시작할 수 있습니다 |
| `WARNING` | 저장된 실행 전 설정을 고쳐야 합니다: 필수 값이 없거나, 값이 검사를 통과하지 못하거나, 설정 파일을 읽을 수 없습니다 |
| `ERROR` | 깨진 jar나 매니페스트, 모드에 열려 있지 않은 코드([2.17.1절](#2171-모드가-쓸-수-있는-것)), 지원하지 않는 엔진 버전, 없는 그림, 설치된 다른 모드가 가진 id, 또는 `requires` 모드가 없거나, 두 번 이상 설치되었거나, 요구를 만족하지 않는 버전으로 설치되었습니다 |

### 4.6 모드 저장 폴더

설치본은 `launcher/`, `runtime/`, `mods/`와, 한 번 쓴 뒤에는 `userdata/`를 가집니다.

| 경로 | 내용 |
|---|---|
| `mods/<mod>.jar` | 설치된 모드 jar |
| `userdata/mods/<id>/` | 모드의 저장 공간(`ModFiles`, `--storage`) |
| `userdata/mods/<id>/settings.json` | 실행 전 설정 |
| `userdata/mods/<id>/options.json` | 게임 내 옵션 |
| `userdata/mods/<id>/maps/` | 맵. 받은 맵은 `maps/downloads/` |
| `userdata/mods/<id>/replays/` | 리플레이 |
| `userdata/mods/<id>/saves/` | 저장 게임 |
| `userdata/mods/<id>/cache/` | 모드의 캐시 |
| `userdata/logs/<id>/` | 로그 폴더, `sc4j.log` 포함 |
| `userdata/shared-settings.json` | `shared` 설정의 값 |
| `userdata/permissions.json` | 사용자가 모드에 항상 허용한 권한 |

### 4.7 API와 버전

- API는 [API 정책](api-policy.ko.md#1-api란)에 나열된 엔진 모듈의 public, protected 클래스와 멤버이며, `api/*.api`에 기록됩니다. 각 클래스의 Javadoc이 그 계약입니다.
- 모드는 그중 모드에 열린 부분을 씁니다. 나머지는 모드 검사가 거부합니다([2.17.1절](#2171-모드가-쓸-수-있는-것), [API 정책 2.2](api-policy.ko.md#22-모드에-닫힌-요소)).
- `engine.client.lwjgl` 아래 패키지처럼 `@ApiStatus.Internal`로 표시된 요소는 API가 아닙니다([API 정책 2.1](api-policy.ko.md#21-내부-요소)). 대신 쓸 플랫폼 패키지는 [2.5.12절](#2512-플랫폼과-그리기)에 있습니다.
- SC4J 버전은 시맨틱 버전이며, 그 `MAJOR.MINOR`가 엔진 API 버전입니다(`EngineVersion.CURRENT`). 모드 플러그인이 이를 매니페스트의 `engine` 필드에 씁니다.
- 메이저는 모드를 깨뜨릴 수 있고, 마이너는 더하기만 합니다. 0.x에서는 무엇이든 바뀔 수 있으며, `.api` 차이로 보입니다.
- 시뮬레이션 결과가 바뀌면 최소 마이너 버전을 올립니다. 리플레이와 저장 게임은 엔진 버전을 넘지 않습니다([API 정책 4](api-policy.ko.md#4-결정성-리플레이-저장-게임)).

### 4.8 에셋의 라이선스

- 모드에는 자기 작업물이나 재배포가 허락된 자료(CC0, 또는 조건을 지키는 라이선스)를 씁니다.
- 라이선스 파일과 고지를 jar에 넣고, 요구되는 표기를 매니페스트의 `license`와 `description`에 넣습니다.
- 예제: 예제 모드는 제3자 파일을 담지 않습니다. 아이콘과 배너는 [`docs/branding/example-mod/`](branding/example-mod/)와 [`docs/branding/example-client-mod/`](branding/example-client-mod/)에서 그립니다.
- 다른 게임 설치본의 파일을 jar나 저장소에 넣지 않습니다. 실행 시점에 디렉터리 설정으로 읽습니다([2.11.2절](#2112-디렉터리-설정)).

### 4.9 0.4.0에서 0.5.0으로 옮기기

0.4.0용으로 만든 모드는 0.5.0으로 다시 빌드합니다: `sc4jVersion`을 정하고, 컴파일러와 `checkMod`가 알려 주는 것을 고칩니다. 그 모드가 요구하는 모드를 먼저 다시 빌드합니다.

`null`을 돌려줄 수 있는 메서드의 이름은 `find…`이고, 그렇지 않은 메서드는 `get…`입니다. 컴파일러가 찾지 못하는 `get…`이 아래 표에 없으면, 같은 메서드가 `find…`라는 이름으로 있습니다. 모드가 구현하는 메서드도 같습니다(예: `TriggerContext.findCurrentPlayer()`).

파일, 네트워크, 실행:

| 0.4.0 | 0.5.0 |
|---|---|
| 모드 코드와 엔진 호출의 `java.nio.file.Path`, `Files` | `LocalFile`, `LocalFolder` (`base.file`) |
| `Path`를 쓰는 `install.ModFiles` | `LocalFile`과 `LocalFolder`를 쓰는 `engine.mod.ModFiles` |
| `ModFiles.getStorageDirectory()`, `getMapsDirectory()`, `getReplaysDirectory()`, `getSavesDirectory()`, `getCacheDirectory()` | `getStorageFolder()`, `getMapsFolder()`, `getReplaysFolder()`, `getSavesFolder()`, `getCacheFolder()` |
| `ModFiles.resolve(path)`, `resolveFolder(path)` | `getFile(path)`, `getFolder(path)` |
| `ModFiles.getSettingsFile()`, `getOptionsFile()`, `getLogDirectory()` | 이 파일에는 접근하지 않음. `ModContext.getSettings()`와 `getLogger()` |
| 모드 코드의 `Files.createTempDirectory(prefix)` | `ModFiles.getCacheFolder()` 안의 폴더 |
| `AtomicFileUtils.write(path, bytes)`, `TaskOutputUtils.writeFile(path, bytes)` | `LocalFile.write(bytes)` |
| `directory`나 `file` 설정의 `SettingKey.of(key, Path.class)` | `SettingKey.of(key, String.class)`와 `ModFiles.getFolder(path)`나 `getFile(path)` |
| `List<String>`인 `ModContext.getArguments()` | `ProgramArguments` (`getTexts()`) |
| `HeadlessTask`, `ModRegistration.registerHeadlessTask(task)` | `ModTask`, `registerTask(task)` |
| `ModRegistration.registerTool(id, tool)` | 매니페스트 `tools`의 `entry`에 도구의 클래스([4.1절](#41-매니페스트-필드)) |
| `ModTool.run(ModRun, List<String>)` | `ModTool.run(ModContext)`. 인자는 `ModContext.getArguments()`에 있음 |
| `ModRun`이나 `load`가 연 것을 쓰는 도구 | 도구가 필요한 것을 직접 열고 닫음. 불러온 게임으로 하는 일은 `ModTask`([2.14절](#214-태스크와-도구)) |
| 필수 설정이 없으면 거부되던 도구 실행 | 도구가 돌며 `SettingValues.hasValue(key)`로 검사 |
| 저장되던, 도구가 바꾼 설정 | 저장하지 않음 |
| `TaskArguments` | `ProgramArguments.parseOptions`, `ProgramOptions` |
| `TaskArguments.findPath(option)` | 읽을 파일은 `ProgramOptions.findFile(option)`, 쓸 파일은 `findSaveFile(option)` |
| `RuntimeStarter.createCommand(arguments)` | `RuntimeStarter.start(arguments)`, `StartedRuntime` |
| `Path`를 주는 `InputEvent.getFiles()`, `Widget.handleFilesDropped(files)` | `getFiles()`와 `getFolders()`, `handleFilesDropped(files, folders)` |
| `InetSocketAddress` | `NetworkAddress` (`net`) |
| `UdpDatagramEndpoint.open(address)` | `ModContext.getNetwork().openEndpoint(settings)` |
| `SocketAddressCodec` | `NetworkAddressCodec` |
| 모드가 방을 위해 직접 연 `LanNetwork`와 `LanRoomDirectory` | `ModRun.createLanRooms()` (`LanRoomNetwork`) |
| `LanRoomDirectory.findBroadcastTargets(port)`, `getQueryTargets()` | `NetworkAccess.getInterfaces()`, `LocalInterface.getBroadcastAddresses()` |
| `catalog.ReleaseStatus`, `ReleaseState` | `manifest.version.ReleaseStatus`, `ReleaseState` |
| `Path`를 주는 `PlatformFonts.findFont(names)`, `getFolders()` | 글꼴의 내용을 주는 `findFont(names)`, `hasFont(names)` |
| `engine.map.storage.RecentMaps` | `base.file.RecentItems` |
| `load` 전에 디스크에서 검사하던 `directory`나 `file` 설정 | 없는 장소를 모드가 직접 처리 |
| 테스트의 `ModHost.runTool(id, arguments)` | `TestModHost.runTool(manifest, mod, folder, id, arguments...)` |
| 테스트의 `ModHost.readLaunchOptions(arguments)` | `readLaunchOptions()`. 인자는 `TestModHost.open`에 줌 |
| `ModHostOptions.Builder.setFiles(files)` | `setModLayout(layout)` |

게임, 리플레이, 저장 게임:

| 0.4.0 | 0.5.0 |
|---|---|
| `RecordingStart` | `GameFileStart` |
| `NetworkGameStart.createRecordingStart(game)` | `createFileStart(game)` |
| `GameFileFormat.writeSave(game)`, `EngineSaveFormat.createSave(game)` | `GameFileStart`를 받는 같은 메서드 |
| `ModRun.getReplayFormats()`, `writeReplay(...)`, `findRecordingFormat()` | `ModRun.getReplays()` (`GameFileLibrary`): `getFormats()`, `store(contents, name)`, `findWritingFormat()` |
| `ModRun.getSaveFormats()`, `writeSave(...)`, `readSave(file)` | `ModRun.getSaves()` (`GameFileLibrary`) |
| `engine.app.ReplayLibrary`, `GameFileListUtils` | `engine.file.GameFileLibrary`, `AutomaticReplay` |
| `StandardClient.getReplays()`, `storeReplay(recording)` | `ModRun.getReplays()`, `AutomaticReplay` |
| `engine.app.GameFileEntry`, `getPath()` | `engine.file.GameFileEntry`, `getFile()` |
| `StartDataKey`, `MapDataKey` | `engine.content.type.DataKey` |
| 모드가 만들고 그냥 버린 게임 | 다 쓴 뒤 `Game.close()` |
| `SystemRegistry.useDefault(key, factory)` | `SystemKey.of(name, type, factory)` |
| `StandardOrders.getMove()`와 다른 게터 | `getType(StandardOrder.MOVE)`, `findType(order)` |
| `StandardCommands.FIRST_MOD_ID` 9 | 32. 모드의 커맨드 id는 여기서 시작함 |
| `DeclarativeRequirementSystem` | `StandardRequirementSystem` |
| 모드 자신의 `VisibilitySystem` | `isCloaked(unit)`도 구현 |
| 모드 자신의 `ColumnRegistrar` | `getPlayerCount()`도 구현 |
| `JsonTriggerFields` | `JsonTriggerFieldReader` |
| `ScriptErrorType.findType(name)` | `find(name)` |

네트워크 게임과 클라이언트:

| 0.4.0 | 0.5.0 |
|---|---|
| `LobbyChatLine` | `RoomChatLine` |
| 등록 여부를 확인하는 `BeaconLinkSession.getObservedAddress()` | `isRegistered()` |
| `GameChat.createLocalLine(text)`, `String`을 주는 `receive()`, `boolean`을 주는 `sendTo` | `send`, `sendTo`, `receive`가 돌려주는 `RoomChatLine` |
| `getRoundTripMillis(peer)`, `UNKNOWN_ROUND_TRIP`, `ParticipantChannel.getDelayMillis()`, `UNKNOWN_DELAY` | `getLatencyEstimate(peer)`, `getLatencyEstimate()` |
| MP4 같은 다른 형식의 동영상 | WebM이나 Matroska 동영상 |
| 모드 자신의 `HostWindow` | `cancelCloseRequest()`와 `setYielding(yielding)`도 구현 |
| 취소 커맨드를 받는 `StandardCommandCardSource.Builder` | `setCancellation(command)` |
| `LinkScene.getNetwork()` | `findRoomNetwork()` |
| `SessionKind`, `SessionRules.getKind()` | `InputExchange`, `getInputExchange()` |
| `DesyncListener.onDesync`, `PeerDepartureListener.onDeparture` | `onDesynced`, `onDeparted` |
| `NetworkGame.addDesyncListener`, `addDepartureListener`와 각각의 `remove…` | `NetworkGame.getEvents()`(`NetworkEvents`)의 같은 메서드 |
| `LockstepSession`, `RollbackSession`, `NetworkGameStart`, `NetworkGameFactory.createSession`의 `DesyncListener`와 `PeerDepartureListener` | `NetworkEvents` 하나 |
| 게임 자신의 드라이버를 받는 `SessionFactory.createNetwork` | `NetworkEvents`도 받음 |
| 모드 자신의 `NetworkSession` | 받은 `NetworkEvents`를 반환하는 `getEvents()`도 구현 |
| 모드 자신의 `RoomRules` | 방을 열 때 호스트의 참가도 결정 |
| `TransferService.update()` | `poll()` |
| 모드 자신의 `WaitingState` | `clear()`도 구현 |
| `SceneSession`, `SceneSession.getSession()`, `endProfile()` | `ShownSession`, `findSession()`, `leave()` |
| `SimulationWatchdog`, `setStallListener(listener)` | `SceneClient.getTickWatch()`, `addListener(listener)`(`TickWatch.Listener`) |
| `engine.client.world.layer.TerrainLayer` | `GroundLayer` |
| `new CameraCommands(camera, scroll)` | 카메라 명령이 움직이는 `CameraControl`도 받음 |
| `AudioMixer.createMusicChannel(bus)` | `createMusicChannel(bus, decoder)`. `decoder`는 스트리밍하는 곡을 디코딩하는 `Executor`(예: `client.getWork().getBackground()`) |
| `byte[]`를 주는 `VideoStream.readAudio(time)` | `readAudio`가 돌려주는 `SoundClip` |
| `String`을 주는 `Console.getLines()`, `MessageLog.getLines()`, `getLine(index)` | 같은 메서드가 돌려주는 `StyledText`. 일반 텍스트는 `MessageLog.getTexts()` |
| 모드 자신의 `MessageDisplay` | `addMessage(StyledText)`를 구현 |
| `new Console(registry, chat, …)`, `new CommandLine(receiver)` | `TextClipboard`도 받음. `CommandLine`과 `MessageLog`를 받는 `Console`은 줄의 최대 길이도 받음 |
| `CommandLine.getText()`, `getComposition()`, `Console.getComposition()` | `CommandLine.getEditor()`(`TextEditModel`) |

이름:

| 0.4.0 | 0.5.0 |
|---|---|
| `CommandButton`, `ControlDefinition`, `ModHostOptions`, `SpriteLayout`, `StyledText`, `TextColorTable`, `TextStyle`, `Theme`, `UploadSettings`, `WindowSettings`, `WorkSettings`의 static `builder(…)` | 같은 인자를 받는 `Builder`의 생성자(예: `new TextStyle.Builder(style)`) |
| `Milliseconds`나 `MILLISECONDS`가 들어간 이름(예: `TickRate.ofMilliseconds(…)`, `FrameTime.getMilliseconds()`) | `Millis`나 `MILLIS`를 쓴 같은 이름: `ofMillis(…)`, `getMillis()` |
| `Nanoseconds`나 `NANOSECONDS`가 들어간 이름(예: `Profile.getBudgetNanoseconds()`) | `Nanos`나 `NANOS`를 쓴 같은 이름: `getBudgetNanos()` |
| `Widget.onPressCanceled()`, `HudArea.onPressCanceled()`, `HudPressHandler.onPressCanceled(area)` | `onPressCancelled` |
| `Widget.handleCompositionCanceled()`, `TextCompositionListener.onCompositionCanceled()` | `handleCompositionCancelled()`, `onCompositionCancelled()` |
| `InputEvent.Type.COMPOSITION_CANCELED`, `InputEvent.createCompositionCanceled()` | `COMPOSITION_CANCELLED`, `createCompositionCancelled()` |
| `TransferState.CANCELED`, `TransferFailure.CANCELED_BY_PEER` | `CANCELLED`, `CANCELLED_BY_PEER` |
| `DesyncMonitor.getMismatchCount()` | `getDesyncCount()` |
