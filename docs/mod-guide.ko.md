# SC4J 모드 제작 가이드

[English](mod-guide.md) | **한국어**

SC4J 엔진용 게임(모드)을 만드는 방법입니다. 각 장은 그 부분을 구현한 데모([`mods/demo/`](../mods/demo/)) 클래스를 알려 줍니다.

## 1. 모드란

모드는 루트에 매니페스트 `sc4j-mod.json`(id, 이름, 버전, 엔진 API 버전, 진입 클래스)이 있는 **jar 하나**입니다. 엔진과 그 라이브러리는 SC4J 설치본의 런타임이 제공합니다.

- 런타임 세션 하나에서 모드 하나가 자체 클래스 로더에서 실행됩니다.
- **모드 id**는 저장 폴더 `userdata/mods/<id>/`(`ModFiles`: 실행 전 설정 `settings.json`, 게임 내 옵션 `options.json`, 리플레이, 저장 게임, 맵), 로그 폴더 `userdata/logs/<id>/`의 이름입니다.
- **모드 정체성**(`ModIdentity`, 모드 실행의 엔진 `SessionIdentity`)은 엔진 API 버전, 모드 id와 버전, jar 내용의 다이제스트, 모드가 추가한 정체성 데이터의 다이제스트입니다. 정체성이 같아야 함께 플레이하고 리플레이를 재생할 수 있습니다.
- 엔진의 모드 호스트(`ModHost`)가 진입 클래스를 만들고(인자 없는 public 생성자), `Mod.load(ModContext, ModRegistration)`을 호출하고, 등록된 것을 실행한 뒤 `Mod.close()`를 호출합니다. 런타임은 모드 jar를 이 호스트로 띄우고, 테스트와 도구는 자기 프로세스에서 모드 인스턴스를 이 호스트로 띄웁니다.
- 모드는 다른 모드 위에 만들 수 있습니다(`requires`, 3장). 그 jar는 따로 두고 모드는 그 클래스를 씁니다.

JDK 25와 이 저장소(Gradle 래퍼와 개발용 설치본)가 필요합니다.

## 2. 첫 모드

[모드 템플릿](https://github.com/fogofwarlabs/sc4j-mod-template)에 이 장의 파일이 바로 빌드할 수 있게 들어 있습니다. GitHub에서 "Use this template"으로 쓰면 됩니다.

다른 모드 위에 모드를 만들려면 매니페스트의 `requires`(3장)에 그 모드를 적고, 그 jar를 묶지 않고 컴파일에만 씁니다. 런타임이 필요한 jar를 모드에 불러 줍니다.

### 2.1 SC4J 설치본

모드는 설치본의 `mods/`에 들어갑니다. `.\gradlew.bat devInstall`은 개발용 설치본 `build/dev-install/`을 만듭니다. 설치본에는 `launcher/`, `runtime/`, `mods/`가 있고, 한 번 쓰면 `userdata/`가 생깁니다.

### 2.2 모드의 파일

모드는 독립된 Gradle 프로젝트이며, 여기서는 저장소 폴더 옆의 `my-mod`입니다.

| 파일 | 내용 |
|---|---|
| `settings.gradle` | 저장소와 프로젝트 이름(7.1절) |
| `build.gradle` | 모드 플러그인(7.1절) |
| `gradle.properties` | `version=0.1.0`(모드 버전)과 `sc4j.install=<install>`(Windows 경로는 슬래시로) |
| `src/main/resources/sc4j-mod.json` | 매니페스트(3장) |
| `src/main/java/com/example/mymod/` | `MyMod`(진입 클래스)와 `FirstScene`(화면) |

모드 id는 소문자와 숫자 묶음을 하이픈 하나로 이은 고유한 이름(`my-mod`)입니다. 매니페스트:

```json
{
  "format": 1,
  "id": "my-mod",
  "name": {"en": "My Mod"},
  "entry": "com.example.mymod.MyMod"
}
```

`version`과 `engine`은 모드 플러그인이 넣습니다(3장).

진입 클래스는 한 줄을 로그에 쓰는 헤드리스 태스크와, 창 실행이 첫 화면을 여는 클라이언트를 등록합니다.

```java
package com.example.mymod;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.mod.HeadlessTask;
import org.fogofwarlabs.sc4j.engine.mod.LaunchRequest;
import org.fogofwarlabs.sc4j.engine.mod.Mod;
import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.engine.mod.ModRegistration;
import org.fogofwarlabs.sc4j.engine.mod.ModRun;

public final class MyMod implements Mod {
    @Override
    public void load(ModContext context, ModRegistration registration) {
        Logger log = context.getLogger();

        registration.registerHeadlessTask(new HeadlessTask() {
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

화면은 창을 한 가지 색(`0xAARRGGBB`)으로 채우고 Escape로 실행을 끝냅니다.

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

### 2.3 빌드와 설치

```powershell
.\gradlew.bat -p ..\my-mod installMod
```

`..\my-mod\build\libs\my-mod.jar`를 빌드해 `<install>/mods/`에 복사합니다. `jar`는 빌드만 합니다.

### 2.4 헤드리스로 실행

```text
<install>\runtime\bin\sc4j-runtime.bat --mod <install>\mods\my-mod.jar --task hello
```

종료 코드 0으로 끝나며, 마지막 로그 줄은 다음과 같습니다.

```text
... INFO  [main] ModHost - IDENTITY: my-mod 0.1.0 (engine 0.2, content ..., data ...)
... INFO  [main] MyMod - MOD: headless run of my-mod 0.1.0 (engine 0.2, content ..., data ...)
... INFO  [main] RuntimeSession - RUNTIME END: exit code 0 (SUCCESS)
```

시작 스크립트는 설치본의 Java 런타임 `<install>/java`가 있으면 그것을, 없으면 `JAVA_HOME`의 JDK(없으면 `PATH`의 `java`), JDK 25를 씁니다. 모드 인자는 `--` 뒤에 씁니다(`ModContext.getArguments()`).

### 2.5 런처에서 실행

`<install>\launcher\bin\sc4j-launcher.bat --list`는 모드와 상태를 출력합니다.

```text
Mods in <install>\mods
READY   my-mod               my-mod.jar
```

`<install>\launcher\bin\sc4j-launcher.bat`은 런처를 엽니다. "My Mod"를 시작하면 `FirstScene`이 보입니다.

플레이어는 릴리즈된 모드를 런처에서 설치합니다. 모드 저장소의 최신 GitHub 릴리즈에 `<id>.jar`와 `<id>.jar.sha256`이 있어야 합니다. [`fogofwarlabs/sc4j-mods`](https://github.com/fogofwarlabs/sc4j-mods) 목록은 `mods.json`(`"format": 1`)에 모드를 나열합니다. 각 항목에는 `name`, `repository`(`owner/name`), 선택 항목 `description`이 있으며, `name`과 `description`은 매니페스트의 다국어 형식(`{"en": "My Mod", "ko": "내 모드"}`, 3장)입니다. 런처는 플레이어의 언어로 보여 줍니다.

### 2.6 게임으로 만들기

1. **콘텐츠**(5장): `src/main/resources/<id>/pack/`의 표준 데이터 팩(`pack.json`, `content.json`). `load`가 `PackAssets.openResources(MyMod.class.getClassLoader(), "my-mod/pack")`로 팩을 열고 `PackContentReader.read(pack, registration.getContent())`로 콘텐츠를 읽은 뒤, `PackContent.register(registration.getContent())`를 호출하고 팩을 리소스 제공자로 등록합니다.
2. **규칙**(6장): 엔진의 표준 규칙 집합을 한 번 호출하면 `registration.getGameDefinition()`에 완전한 게임이 정의됩니다: `new StandardRuleset(new StandardRulesetSettings.Builder(StandardOrders.find(content, "my-mod")).setRequirements(pack.getRequirements()).setStartResources(ResourceCost.of(gold, 50)).build()).define(builder)`. 모드의 게임은 `ruleset.getCommands().getRegistry()`를 커맨드로 씁니다.
3. **맵**(8장): `src/main/resources/<id>/seed/maps/`의 맵. 첫 실행 때 저장 폴더로 복사되며, `"victory": "annihilation"`(유닛이 없으면 패배) 또는 `"elimination"`(건물이 없으면 패배).
4. **유닛**(`content.json`): 건물에는 `"tags": ["structure"]`, 셀 단위 `footprint`(`{"width": 2, "height": 2}`), 월드 단위 충돌 상자 `collision`(`{"left": 31, "up": 31, "right": 31, "down": 31}`)이 있습니다. 진영의 `townHall`은 그 진영 플레이어마다 시작 위치에, `startUnits`는 그 옆에 놓입니다. 전투 유닛에는 `weapons`(무기 id, 각각 하나의 마운트), `targetAcquisitionRange`, `buildTime`(틱), `"idleOrder": "guard"`를 줍니다. 무기의 `targets` 필터는 맞히는 이동 층을 정합니다(`{"layers": ["ground"]}`). `cost`에는 `resourceKinds`와 시작 자원량(맵의 유닛이 놓이기 전에 정해지는 `StandardRulesetSettings.Builder.setStartResources`)이, `capacityUsed`(`{"supply": 2}`)에는 `capacityKinds` 구역과 `capacityProvided`가 있는 유닛이 필요합니다. `"spearman": [{"actor": "keep"}]` 같은 `requirements`로 건물이 유닛을 훈련합니다. `sightRange`는 월드 단위입니다.
5. **명령**: 표준 명령 타입(`idle`, `guard`, `move`, `stop`, `attack`, `attack-move`, `patrol`, `hold-position`, `gather`, `return-resources`, `build`)은 `content.json`의 `orders` 구역에 `targetKind`(`none`, `point`, `unit`, `point-or-unit`)와 함께 선언하거나, `StandardOrders.create("my-mod").register(content)`로 만들고 등록합니다. 규칙 집합이 엔진 행동을 붙입니다.
6. **훈련**: 표준 커맨드(`StandardCommands`)가 훈련, 건설, 취소, 집결 지점, 연구, 업그레이드, 연구 취소, 항복을 고정 id로 가집니다. `commands.getTrainCommand().create(game, building, type)`을 `CommandSink`로 보냅니다. 규칙 집합의 생산, 건설, 연구, 집결 지점 시스템이 실행합니다.
7. **승리**: 규칙 집합의 트리거 시스템이 설정의 트리거(`addTriggers`) 다음에 게임 맵의 트리거(`StandardMapData`)를 실행해 게임 결과를 정합니다. `game.getOutcome().isGameOver()`와 `game.getOutcome().getOutcome(player)`(`VICTORY`, `DEFEAT`, `DRAW`)로 루프를 끝냅니다.
8. **화면과 헤드리스 태스크**(9장, 10장). `registerGames`를 등록하면 엔진의 기본 태스크를 씁니다.
9. **확인**(12장): `simulate` 실행 두 번과 그 리플레이의 `play-replay`가 틱마다 같은 상태 해시를 냅니다.

## 3. 매니페스트와 정체성

jar 루트의 `sc4j-mod.json`([데모](../mods/demo/src/main/resources/sc4j-mod.json))은 클래스를 불러오지 않고 읽습니다(`ModManifestReader`). 문제가 있으면 런처에서 모드가 `ERROR`가 됩니다.

| 필드 | 필수 | 값 |
|---|---|---|
| `format` | 예 | `1` |
| `id` | 예 | 모드 id |
| `name` | 예 | 언어별: `{"en": "My Mod", "ko": "...", "zh": "..."}`. 런처는 `en`, `ko`, `zh`(간체 중국어) 중 표시 언어로 보여 주고, 없으면 영어로 보여 줍니다 |
| `version` | 모드 플러그인이 씀 | 모드 버전: Gradle 프로젝트의 `version`. 정체성의 일부 |
| `engine` | 모드 플러그인이 씀 | 플러그인 SC4J 버전의 엔진 API 버전 `MAJOR.MINOR`. major가 같고, major 0에서는 minor도 같을 때, 1.0부터는 모드의 minor가 더 높지 않을 때 실행([API 정책 3.1](api-policy.ko.md#31-sc4j-버전과-엔진-api-버전)) |
| `entry` | 예 | 진입 클래스의 전체 이름 |
| `requires` | 아니요 | 이 모드가 바탕으로 삼는 모드: `[{"id": "base-game", "version": "0.3.0"}]`. 각각 한 번만 설치되어 있어야 하며, 버전은 major가 같고 major 0에서는 minor도 같으며 더 낮지 않아야 합니다. 런타임은 필요한 jar마다 모드의 클래스 로더 아래에 자체 클래스 로더를 두므로, 모드는 그 jar를 담지 않고 그 클래스를 씁니다(필요한 모드의 진입 클래스는 만들지 않음). 필요한 jar는 실행의 정체성에 들어갑니다 |
| `description`, `authors`, `website`, `license` | 아니요 | 런처의 모드 상세 정보. `license`에는 에셋 라이선스가 요구하는 표기를 씁니다 |
| `notices` | 아니요 | `name`처럼 언어별인 짧은 법적 고지: `[{"en": "Example Game is a trademark of Example Company.", "ko": "..."}]`. 정보 상자가 모드 이름 아래에 표시 언어나 영어로 보여 줍니다 |
| `images` | 아니요 | `icon`, `banner`, `screenshots`: jar 안의 PNG 경로 |
| `settings` | 아니요 | 실행 전 설정(아래) |
| `engineDefaults` | 아니요 | 모드가 정하는 엔진 설정의 기본값: `{"gameFrameLimit": 300, "menuFrameLimit": 100, "musicVolume": 70}`. 키는 엔진 설정이고 값은 그 설정의 검사를 통과해야 합니다. 플레이어가 저장한 값이 없는 동안 런처의 양식과 실행이 이 값을 씁니다(`ModManifest.getEngineSettings()`) |
| `engineSettings` | 아니요 | 런처 양식이 모드 설정 뒤에 나열한 순서로 보여 주는 엔진 설정: `["musicVolume", "uiScale"]`. 키는 엔진 설정이고 한 번만 나열합니다. 기본은 없음입니다. 실행과 게임 내 양식은 모든 엔진 설정을 유지합니다(`ModManifest.getLauncherSettings()`) |
| `tools` | 아니요 | 명령줄 도구: `[{"id": "check", "description": {"en": "Checks the data."}}]`. `id`는 모드 id와 같은 형식이고 모드 안에서 겹치지 않으며, `description`은 `name`처럼 언어별입니다. 모드는 도구마다 그 id로 코드를 등록합니다(`ModRegistration.registerTool`, 16장) |
| `folders` | 아니요 | 모드 화면에서 열 수 있는 저장 폴더, 나열 순서대로: `[{"id": "maps", "path": "maps", "label": {"en": "Open maps folder", "ko": "맵 폴더 열기"}}]`. `id`는 설정 키와 같은 형식이고 모드 안에서 겹치지 않으며, `path`는 `userdata/mods/<id>/` 기준의 `/` 상대 경로(절대 경로, 드라이브, `..`, 빈 경로 불가), `label`은 `name`처럼 언어별입니다. 없는 폴더는 열 때 만듭니다 |

모드 플러그인이 jar의 매니페스트에 `version`과 `engine`을 씁니다. 소스 매니페스트에 둘 중 하나가 있거나, 플러그인 엔진이 읽는 `format`이 없으면 빌드가 실패합니다.

**실행 전 설정**: `key`, `type`(`directory`, `file`, `choice`, `integer`, `string`, `boolean`), `label`, `description`, `required`, `default`, `message`와 타입별 필드를 가진 항목입니다(`SettingDefinition<T>`의 `SettingsSchema`). 모든 모드에서 엔진 설정이 그 뒤에 붙습니다(`EngineSettings`: `uiScale`, `vsync`, `windowMode`, `windowWidth`, `windowHeight`, `gameFrameLimit`, `menuFrameLimit`, `doublePressInterval`, `soundVolume`, `musicVolume`. `ModManifest.getRunSettings()`). 매니페스트는 이 키를 쓸 수 없습니다. 런처는 모드 설정과 매니페스트가 `engineSettings`에 나열한 엔진 설정을 보여 주고 검사해(`ModManifest.getLauncherSettings()`) `userdata/mods/<id>/settings.json`에 저장하되 기본값과 같은 값은 저장하지 않으므로(공유 설정은 값을 유지하고, 양식이 보여 주지 않는 설정은 저장된 값을 유지: `SettingValueStore.write(schema, values)`) 설정은 기본값을 따르고 모드의 `engineDefaults`도 따릅니다. 실행은 타입이 있는 키로 읽습니다: `ModContext.getSettings().get(SettingKey.of("dataDirectory", Path.class))`, `get(EngineSettings.UI_SCALE)`. `"localeDefault": true`인 `choice`는 선택지가 로캘을 가리키고(`enUS`, `ko-KR`) 기본값은 플레이어 로캘의 선택지(한국의 한국어면 `koKR`), 없으면 `default`입니다: 모드 호스트는 실행의 설정, 게임 내 옵션, 실행 옵션을 실행의 로캘(`ModContext.getLocale()`)로, 런처는 양식과 모드 목록의 설정 검사를 자기 표시 언어로 정합니다(`SettingsSchema.withLocale(locale)`). 그 기본값과 같은 값은 저장하지 않으므로 플레이어가 다른 선택지를 고를 때까지 설정은 플레이어의 로캘을 따르고, 모드는 그것을 위한 선택지를 따로 두지 않습니다. 필수 설정이 비어 있으면 모드는 `WARNING`입니다.

**게임 내 옵션**: 모드의 옵션 화면이 바꾸는 같은 모델의 설정입니다. 코드에서 `registerOptions(SettingsSchema)`로 등록하고(옵션마다 기본값 필요) `userdata/mods/<id>/options.json`에 둡니다(`ModRun.getOptions()`). 화면은 엔진 설정도 바꿀 수 있으며(`SettingValues.set`), 클라이언트가 바로 적용하고 엔진이 바뀐 것(설정 파일, 옵션 파일)을 클라이언트 프레임마다, 그리고 실행이 끝날 때 저장합니다(`ModRun.saveChangedSettings()`, `hasUnsavedSettings()`). 모드는 값만 바꾸면 되고, `ModRun.saveSettings()`는 두 파일을 바로 씁니다. 기본값과 같은 값은 저장하지 않습니다. 코드에서 선언하는 옵션은 매니페스트가 선언할 수 없는 타입도 가질 수 있어, 게임이 클라이언트 설정 파일 전체를 옵션에 둡니다: `EnumSetting`(열거형 상수, 소문자로 저장), `DecimalSetting`(선택적 범위가 있는 수), `KeyBindingSetting`(게임 동작의 `KeyBindings`. 각각 `control+S` 같은 `KeyStroke`이며 키 이름은 엔진 `Key` 상수, 수정 키 마스크는 `KeyModifier`의 비트. 입력한 문자로 바인딩을 정하는 게임은 `'a'`, `shift+'?'` 같은 문자 키를 씁니다(`KeyStroke.ofCharacter`). `sharingStrokes`로 만든 설정은 서로 다른 유닛의 명령 카드처럼 한 키를 여러 동작에 묶습니다), `ListSetting`(원소 설정 값의 목록, 키는 `SettingKey.ofList(name, elementType)`), `PairSetting`(설정의 구분 문자로 이은 한 텍스트의 두 정수. 크기 `640x480`이나 위치 `12,34` 같은 값이며 두 정수에 선택적 범위가 있고, 값은 `IntegerPair`), `DecimalPairSetting`(같은 형식의 두 소수. 배율 `1.5x2.25`나 위치 `3850,3800.5` 같은 값이며, 값은 `DecimalPair`).

**폴더 설정**에는 폴더 선택기와 선택 필드 세 개가 있습니다.

- `check.contains`: 폴더에 모두 있어야 하는 상대 경로. `check.containsAny`: 폴더에 하나 이상 있어야 하는 상대 경로(예: 플랫폼별 빌드의 실행 파일). 없으면 `message`를 보여 줍니다.
- `detect`: 제거 항목 이름(`uninstallEntries`)과 프로그램 폴더 아래 폴더 이름(`programFolders`). 설정이 비어 있는 동안 런처와 런타임이 그곳을 읽기만 하며 찾아보고, `check`를 통과한 첫 폴더를 저장합니다. 프로그램 폴더는 Windows의 프로그램 폴더, macOS의 `/Applications`와 `~/Applications`, 그리고 Linux와 macOS에서 기본 위치의 Wine 접두사(`WINEPREFIX`, `~/.wine`, Steam Proton `steamapps/compatdata/<app>/pfx`, Lutris `~/Games/<game>`, Bottles, CrossOver)의 `drive_c/Program Files (x86)`와 `drive_c/Program Files`입니다. 제거 항목은 Windows에서만 읽습니다.
- `shared`: 여러 모드가 값 하나를 함께 쓰는 이름. `userdata/shared-settings.json`에 저장됩니다.

모드는 `ModContext.getSettings().get(SettingKey.of(key, Path.class))`로 읽습니다.

**정체성 데이터**: 외부 데이터를 읽는 모드는 그 버전이나 다이제스트를 `ModRegistration.addIdentityData`로 추가합니다.

## 4. 진입 클래스: load, close

[`DemoMod`](../mods/demo/src/main/java/org/fogofwarlabs/sc4j/demo/DemoMod.java).

- `load(ModContext, ModRegistration)`: 필요한 것을 열고 확인한 뒤 등록합니다. `ModException`은 실행을 거부합니다(던지기 전에 연 것을 해제합니다). `ModContext`는 매니페스트, 설정(`SettingValues`), 모드의 파일(`ModFiles`: 저장 폴더, 옵션 파일, 맵, 리플레이, 저장 게임, 캐시), 플레이어의 로캘(`getLocale()`: 런처의 언어, 없으면 시스템의 언어), 모드 인자, 로거, 번역기를 줍니다(`getIssuer()`: 사용자가 런처에서 설치한 번역 모델로 플레이어에게 보이는 텍스트를 번역합니다. 모델이 없으면 모든 요청이 `UNAVAILABLE`입니다. 요청은 `TranslationContext`(텍스트 종류, 설명, 대상 언어별 용어집)를 가질 수 있으며 Index-Translate-2B 같은 모델은 이를 쓰고 NLLB는 무시합니다. 한 번 만들어 재사용합니다). 리소스는 모드의 클래스 로더로 읽습니다.
- `load`가 반환하면 등록이 닫힙니다. 실행에 필요한 것은 등록하는 객체에 두며, 실행 중에는 `ModRun.getContext()`로 컨텍스트에 닿습니다.
- `close()`: 역순으로 해제합니다. `load`가 반환했을 때만 호출됩니다.

| 등록 | 내용 | 데모 |
|---|---|---|
| `getGameDefinition()` | 게임 정의(6장) | `DemoRules.define` |
| `getContent()` | 콘텐츠 레지스트리(5장) | `DemoContent.register` |
| `registerResourceProvider` | 클라이언트 리소스 | 팩 |
| `registerReplayFormat`, `registerSaveFormat` | 14장 | 엔진 형식 |
| `registerGames` | 엔진 기본 태스크가 쓰는 모드의 게임(9장) | `DemoModGames` |
| `registerPlaybackGames` | `play-replay`가 쓰는 모드 리플레이의 게임만(9장) | - |
| `registerHeadlessTask` | 모드 자체의 `--task`(9장) | `DemoNetworkTask` |
| `registerClient` | 클라이언트의 첫 화면(10장) | `MainMenuScene` |
| `registerOptions` | 게임 내 옵션(3장) | `DemoOptions.SCHEMA` |
| `registerTool` | 매니페스트 도구의 코드(16장) | `maps` 도구 |
| `addIdentityData` | 정체성 데이터 | - |

## 5. 콘텐츠: 표준 데이터 팩

jar 폴더 하나 아래의 JSON 정의, PNG 그림, WAV 소리입니다. 팩은 네 부분입니다: `PackSource`가 파일을 읽고(폴더, zip 압축 파일, 클래스 로더 리소스), `PackAssets`가 그 위의 리소스 제공자이며(`PackAssets.openResources(loader, root)`), `PackContentReader`가 콘텐츠 스키마를 따라 콘텐츠 파일을, `PackAnimationReader`(콘텐츠 리더 안)가 애니메이션을 읽습니다. 리소스 형식(`pack.json`, 스프라이트 시트, 타일셋, 글꼴, 그림, 파일)은 `org.fogofwarlabs.sc4j.engine.resource.pack` 패키지의 Javadoc([package-info](../sc4j-engine-asset/src/main/java/org/fogofwarlabs/sc4j/engine/resource/pack/package-info.java)), 콘텐츠와 애니메이션 형식은 `org.fogofwarlabs.sc4j.engine.pack` 패키지의 Javadoc입니다([package-info](../sc4j-engine-sim/src/main/java/org/fogofwarlabs/sc4j/engine/pack/package-info.java)).

**리소스**: 클라이언트는 모든 그림, 소리, 글꼴, 파일을 등록된 `ResourceProvider`로 읽습니다: `provider.load(ResourceTypes.SPRITE_SHEET, ResourceKey.of("footman"))`. `ResourceType<T>`는 리소스의 모델 클래스를 가진 열린 키이며, 엔진 타입(`ResourceTypes`: 스프라이트 시트, 텍스처 시트, 팔레트, 타일 그래픽, 타일셋 범례, 그림, 소리, 문자열 표, 글꼴, 원본 파일)은 `sc4j-engine-asset`의 모델을 읽습니다. `pack.json`에서 타입마다 구역 하나(`spriteSheets`, `tilesets`, `pictures`, `sounds`, `fonts`, `files` 등)가 리소스 id를 팩 경로로 잇습니다. 자기 형식이 있는 모드는 타입과 `ResourceLoader`를 선언해 팩에 더하고(`pack.addType(PORTRAIT_ANIMATION, "portraitAnimations", PortraitLoader::read)`) 엔진 타입처럼 읽습니다. 자기 저장소가 있는 모드는 같은 로더로 자기 파일(`ResourceFiles`) 위에 `ResourceProvider`를 구현합니다. 대화 상자 정의처럼 엔진이 직접 읽지 않는 파일은 클라이언트가 스스로 읽는 원본 파일(`ResourceTypes.FILE`)입니다. `RawFile`은 내용을 복사본(`getContents()`)이나 복사 없는 읽기 전용 뷰(`getContentBuffer()`, `openStream()`)로 줍니다. JSON 파일은 엔진의 `JsonDialogFormat`처럼 뷰에서 바로 파싱합니다(`JsonReader.parse(file.getContentBuffer())`, `JsonObjectReader.parse(buffer, location)`). 버퍼의 위치는 그대로 둡니다. 파일을 자기 배열로 읽은 프로바이더는 `RawFile.ofOwnedContents(location, bytes)`로 복사 없이 넘깁니다. 없어도 되는 리소스는 `provider.contains(type, key)`로 확인합니다. 기본 구현은 리소스를 읽어 `ResourceNotFoundException`이면 `false`를 답하고 다른 읽기 실패는 그대로 던집니다. `PackAssets`는 읽지 않고 매니페스트로 답합니다.

`content.json`에는 콘텐츠 종류마다 구역 하나(`units`, `weapons`, `motionProfiles`, `upgrades`, `techs`, `orders`, `sounds`, `visuals`, `factions`, `resourceKinds` 등과 모드 자신의 종류), 애니메이션 구역 `animationKinds`와 `animationSets`, 그리고 `requirements`가 있습니다. 구역은 타입 이름마다 속성 이름별 값(`"hitPoints": 40`)을 주거나, 기본값만 쓰는 타입의 이름 배열입니다. `PackContentReader.read(pack, schema)`가 콘텐츠 스키마(보통 모드의 `ContentRegistry`)를 따라 `PackContent`로 읽고, `PackContent.register`가 타입과 애니메이션 라이브러리를 추가합니다.

**애니메이션**: 애니메이션 세트는 `animationSets`에 선언하고 팩의 스프라이트 시트에서 애니메이션을 가져옵니다(`"guard": {"spriteSheet": "footman"}`, 기본은 같은 이름의 시트). 이름이 `idle`, `walk`, `attack`, `construct`, `death`인 애니메이션은 같은 이름의 엔진 종류의 애니메이션입니다. `animationKinds`는 팩이 더하는 종류입니다(`["collapse"]`). 비주얼 타입(`visuals`)은 스프라이트 시트(`spriteSheet`, 기본은 자기 이름), 시트의 방향 행 수(`facings`, 기본 `1`), 세트(`"animationSet": "footman"`)를 가리킵니다. 유닛 타입은 비주얼을 가리키고(`"visual": "footman"`), 발사체의 이동 프로필도 그렇습니다. 애니메이션은 소리 타입을 콘텐츠 id로 재생하므로(`{"sound": "sword_hit"}`), 소리는 다른 타입처럼 `sounds`에 선언합니다. 명령어 하나는 키워드 하나를 가진 객체 하나입니다: `frame`(시트의 열. 방향 행은 클라이언트가 방향에서 고릅니다), `wait`, `waitRandom`, `jump`, `chance`가 있는 `randomJump`, `call`, `return`, `end`, `sound`, `attack`(유닛의 무기 마운트 인덱스), `move`(월드 단위). 모드는 `PackContentReader.read(pack, schema, instructionTypes)`로 명령어 키워드를 더합니다.

**종류와 속성**: 콘텐츠 종류는 열린 키 `ContentKind<T>`입니다(엔진 종류는 `UnitType.KIND`, `WeaponType.KIND` 등). 종류의 필드마다 JSON 이름, 기본값, 열을 가진 `TypeProperty`를 한 번 선언합니다: `IntProperty`, `BooleanProperty`, `ReferenceProperty`(다른 종류의 타입), `CostProperty`(자원 종류별 양), `AmountsProperty`(다른 종류의 타입별 양), `TypeSetProperty`(태그 같은 다른 종류의 타입 집합), `FootprintProperty`, `CollisionShapeProperty`, `ReferenceListProperty`와 `ConstantProperty`(열이 없는 상수 값). 레지스트리는 속성에 종류 안의 위치를 인덱스로 주고, 테이블은 이 인덱스로 검색 없이 열을 찾습니다. 속성은 한 종류에 속하고 모든 콘텐츠에서 같은 위치에 있습니다. 엔진은 자기 속성(`UnitProperties`, `WeaponProperties`, `MotionProperties` 등, 플레이어별 값은 `PlayerProperties`)을 등록합니다. 모드도 같은 API를 씁니다: `registry.addKind(Portrait.KIND)`, `registry.addProperty(UnitType.KIND, PORTRAIT)`, `registry.addPlayerProperty(UnitType.KIND, RANK)`. 그러면 팩의 구역과 필드도 엔진 것처럼 읽힙니다. 타입의 초기값은 `TypeDefinition`입니다(`new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.HIT_POINTS, 40).build()`, `registry.register(type, definition)`).

**테이블**: 게임마다 종류별 `TypeTable`과 `PlayerTable`이 있습니다(`game.getContent().getTable(UnitType.KIND)`, `getPlayerTable(UnitType.KIND)`). 값 몇 개를 읽는 코드는 속성과 타입을 이름으로 줍니다(`units.get(UnitProperties.HIT_POINTS, type)`, `players.get(PlayerProperties.UNIT_COUNT, player, type)`). 값을 많이 읽는 시스템은 붙을 때 열을 한 번 구해(`IntColumn hitPoints = units.getColumn(UnitProperties.HIT_POINTS)`) 인덱스로 읽습니다.

**일반 필드**: 엔진 콘텐츠는 엔진을 바꾸지 않고 어떤 RTS든 표현합니다.
- `unitTags`(`UnitTag`): 유닛 타입마다 태그를 몇 개든(`tags`) 줍니다. 엔진은 시스템이 읽는 `worker`, `structure`, `resource-depot`, `resource-container`, `detector`를 등록합니다. 충돌이 있는 층의 structure는 장애물입니다: 유닛은 그 주위로 경로를 찾고, 아무도 밀지 않으며, 그 위에 아무것도 놓이지 않습니다.
- `movementLayers`(`MovementLayer`): 유닛 타입마다 한 층에서 움직입니다(`movementLayer`, 기본값 `ground`). 층은 유닛이 지형과 structure를 돌아 경로를 찾는지(`pathing`), 서로 충돌하는지(`collision`)를 정합니다. 엔진은 `ground`와 `air`(경로 찾기와 충돌 없음)를 등록하고, 모드는 해상 층 같은 자기 층을 추가합니다.
- 유닛 타입의 `weapons`: 마운트 목록으로, 무기 id 또는 `{"weapon": "bow", "targets": {...}}`입니다. 마운트마다 재사용 대기시간이 따로 있고, 유닛은 필터가 대상을 고르는 첫 마운트로 공격합니다. 무기의 `targets` 필터(`TargetFilter`)는 `layers`, 필요한 `tags`, 제외할 `excludedTags`를 정하고, `splash`는 고리 목록입니다(`[{"radius": 6, "percent": 100}, ...]`). 필터는 `anyTags`(그중 하나 이상), `relations`(공격자 소유자에 대한 `own`, `ally`, `neutral`, `enemy`. 없으면 적만), `positions`(무기가 지면 위치를 겨눌 수 있음)도 적을 수 있습니다. `weapons`, `targets`, `splash`와 업그레이드 `cost`, `time`은 게임별 값(`ValueCodec`을 가진 `ValueProperty`)입니다. 게임은 자기 테이블에서 바꾸고(`table.set(UnitProperties.WEAPONS, type, mounts)`), 값은 해시와 스냅샷에 들어가며 시스템은 바뀐 값을 봅니다. 모드도 같은 방법으로 자기 값 속성을 선언합니다.
- `capacityKinds`(`CapacityKind`: 보급, 전력, 인구 등), 진영별로 셀 수도 있습니다(`perFaction`). 유닛 타입은 그 양을 제공하고 사용합니다(`capacityProvided`, `capacityUsed`).
- 채취 속도는 자원 종류에 있고(`gatherAmount`, `gatherTime`), 일꾼 타입은 다른 양을 나를 수 있으며(`gatherAmounts`), 자원 반납 건물은 일부 종류만 받을 수 있습니다(`acceptedResources`).
- 업그레이드는 레벨마다 `LevelCurve` 비용이 듭니다: `"cost": {"gold": {"first": 100, "increment": 50}}`, `"time": {"first": 1000, "increment": 300}`. 곡선은 숫자, 선형 `first`/`increment` 객체, 또는 레벨마다 값 하나인 배열입니다. 레벨이 바꾸는 것은 업그레이드의 필드가 아니라 스탯 수정자입니다(6장).
- `idleOrder`: 유닛 타입마다 모든 소유자에게 같은 명령 하나입니다. 유닛을 다르게 쉬게 하는 컨트롤러는 자기 명령을 냅니다.

팩 네임스페이스에 없는 맨 id는 엔진의 것을 가리킵니다(`"structure"`, `"ground"`). 열이 없는 값 객체(무기 마운트, 필터, 스플래시, 레벨 곡선)는 상수 속성(`ConstantProperty`)이며, 콘텐츠의 모든 게임이 같은 값을 씁니다. 엔진에는 에너지나 마나 풀이 없으며, 능력 시스템이 자기 풀을 선언합니다.

**콘텐츠 id**: 모든 콘텐츠 요소(유닛 타입, 무기, 진영, 자원 종류, 명령, 스탯, 소리, 비주얼, 애니메이션 종류, 프로그램, 세트)는 `ContentId`, 곧 `namespace:name`을 가집니다. 보통 `my-mod:name`이며(소문자, 숫자, `_`, `-`, `.`, 이름에는 `/`도), 데이터 파일, 맵, 저장, 진단 출력은 요소를 이 id로 부릅니다. `pack.json`이 팩의 `namespace`를 정하고, 팩의 파일은 그 안의 이름만 씁니다. 식별자는 `new UnitType(ContentId.of("my-mod", "tiller"))`로 선언합니다. 엔진 자신의 요소(엔진 스탯)는 `sc4j` 네임스페이스를 씁니다.

**인덱스**: 식별자는 자기 인덱스를 갖지 않습니다. 등록된 레지스트리(`ContentRegistry`, 고정되면 `ContentDefinition`)가 등록 순서의 위치를 인덱스로 주므로, 같은 식별자가 두 정의에서 다른 인덱스를 가질 수 있습니다. 게임별 테이블과 시스템은 인덱스를 한 번 구해(`TypeTable.indexOf`, `ContentDefinition.getTypes(UnitType.KIND).indexOf`) 배열로 씁니다. 커맨드는 이 인덱스를 싣고, 상태 스냅샷은 이를 기록합니다. 애니메이션 종류, 프로그램, 세트는 콘텐츠의 `AnimationLibrary`의 콘텐츠입니다(`ContentRegistry.setAnimations`, `PackContent.register`가 콘텐츠 파일의 라이브러리로 호출합니다. 엔진 애니메이션 종류가 모든 라이브러리의 맨 앞에 옵니다). 비주얼 타입은 세트를 콘텐츠 id로 가리킵니다.

데모: [팩](../mods/demo/src/main/resources/demo/pack/), [`DemoContent`](../mods/demo/src/main/java/org/fogofwarlabs/sc4j/demo/content/DemoContent.java).

## 6. 규칙: 게임 정의, 시스템, 명령, 커맨드

**표준 규칙 집합**: `StandardRuleset.define(builder)`는 엔진 표준 시스템을 정해진 순서로 등록합니다(공간 인덱스, 경로 탐색, 이동, 충돌, 시야, 경제, 요구 조건, 전투, 투사체, 집결 지점, 생산, 연구, 건설, 채집, 명령, 트리거, 컴퓨터 플레이어, 애니메이션). 채집의 막힘 훅, 틱 단계(컴퓨터 플레이어, 명령, 건설, 생산, 연구, 이동, 충돌, 투사체, 시야, 트리거, 애니메이션), 풀 용량, `StandardOrders`의 엔진 행동, 시작 자원 초기화도 등록합니다. `StandardRulesetSettings`가 여러 부분이 함께 쓰는 값(풀, 이동 모델, 요구 조건, 건설 도달 거리, 도착과 무리 도착, 자원 탐색 범위, 컴퓨터 설정과 결정 간격, 트리거 간격과 타이머, 추가 트리거, 맵 트리거를 찾는 방법, 시작 자원)와 모드 자신의 행동(`addBehaviors`), 커맨드(`StandardCommands.Builder.addCommand`, id는 `StandardCommands.FIRST_MOD_ID`부터)를 줍니다. 모드는 호출 뒤 어느 부분이든 키로 바꿉니다: `useSystem(CombatSystem.KEY, ...)`는 위치를 유지하고, 단계와 훅은 키를 가리킵니다. 데모: [`DemoRules`](../mods/demo/src/main/java/org/fogofwarlabs/sc4j/demo/rules/DemoRules.java).

**게임 정의**: `ModRegistration.getGameDefinition()`은 `GameDefinition.Builder`입니다. 게임이 시작할 때의 틱 하나의 길이(`setTickRate(TickRate.ofTicksPerSecond(...))`, `TickRate.ofMicroseconds(...)`나 `ofMilliseconds(...)`, 정확한 주기라서 초당 60틱이나 30틱도 정확함, 기본값 `TickRate.DEFAULT`. 현재 길이는 게임의 시계가 가지며(`game.getClock().getTickRate()`), 커맨드가 `setTickRate`로 모든 머신에서 그 커맨드가 실행되는 틱에 바꾸고, 상태 해시와 스냅샷에 들어갑니다. 클라이언트는 기준 길이로 게임 시간을 표시합니다), 개체 종류와 풀 용량(`setPoolCapacity(Unit.KIND, 400)`, `setPoolCapacity(StandardOrderSystem.QUEUED_ORDERS, 800)`. 아래 **개체** 참고), `useSystem(KEY, factory)`로 슬롯마다 시스템 하나(엔진의 것은 `Standard*` 클래스: 공간 인덱스, 경로 탐색, 이동, 충돌, 시야, 경제, 채집, 요구 조건, 전투, 투사체, 생산, 연구, 건설, 집결 지점, 명령, 트리거, 컴퓨터 플레이어, 애니메이션. 같은 인터페이스의 클래스로 바꿀 수 있음), 훅(`addHook`), 순서대로 틱 단계(`addTickPhase`), 게임을 하는 맵(`setMaps(MapSource)`, 예: `MapCatalog`), 맵을 새 게임에 넣는 방법(`setMapPopulator`, 기본값 `StandardMapPopulator`), 모든 시스템이 함께 쓰는 유닛 경계(`setUnitBounds`, 기본값 `TableUnitBounds::new`, `game.getUnitBounds()`로 읽음). 팩토리는 게임마다 실행되고 게임의 맵을 봅니다(`SystemContext.findMap()`). 시스템은 `attach`에서 맵을 읽습니다(`game.getMap()`, `game.findMap()`). `MapSource`는 셋업 전체를 받으므로(`require(GameSetup)`) 게임은 셋업의 옵션으로 맵을 만들 수 있습니다. 자기 시스템이 있어야 맵을 만드는 게임은 맵을 정하지 않고 게임이 만들어지는 동안 맵을 붙입니다(시스템의 `attach`에서, 또는 맵에 필요한 지형과 맵 개체를 자기 월드 초기화로 만드는 초기화에서 `game.attachMap(map)`). 그러면 게임은 정의의 계층을 가진 지형, 지형 리스너, 맵 배치기(마지막 초기화 뒤)를 갖고, 먼저 붙은 시스템과 먼저 실행된 초기화는 맵을 보지 못합니다. 시스템은 다른 시스템을 키로 찾습니다(`game.getSystem(MovementSystem.KEY)`). 찾기는 배열 읽기 한 번입니다. 모드가 등록하지 않은 시스템은 정의를 만들 때 모드의 시스템 뒤에 기본값을 받습니다: 요구 조건(선언된 요구 조건이 없는 선언형 시스템), `UnlimitedEconomy`, `ScanningSpatialIndex`, `OmniscientVisibility`, `StraightLinePathfinding`, `NoCollision`, `NoOrders`, `InstantHitProjectiles`, `NoProduction`, `NoResearch`, `NoConstruction`, `NoRallyPoints`. 그래서 모든 시스템은 쓰는 시스템을 `attach`에서 `getSystem`으로 받고 있는지 확인하지 않습니다. 이동, 전투, 채집, 트리거, 컴퓨터 플레이어, 애니메이션은 기본값이 없습니다. 이것이 필요한 시스템은 없으면 `attach`가 실패하고, 있을 때만 쓰는 시스템은 `findSystem`으로 찾습니다. 유닛 경계 팩토리는 게임의 시스템이 만들어진 뒤 게임을 받습니다(`setUnitBounds(game -> ...)`, 기본값은 유닛 테이블의 `TableUnitBounds`). 게임 밖의 자원을 쥐는 시스템(예: 스크립트 머신)은 `AutoCloseable`을 구현합니다. 시스템의 `attach`가 시작된 뒤 `Game.create`가 실패하면, `attach`가 불린 모든 시스템(실패한 시스템과 시스템인 훅 포함)을 `attach`의 역순으로 한 번씩 닫고, 닫다가 난 실패는 던지는 실패에 suppressed로 붙입니다. 만들어진 게임은 자기 시스템을 닫지 않으므로 게임의 소유자가 시스템이 쥔 자원을 풉니다.

기본값은 중립적이므로 모드가 값을 정합니다: 이동과 투사체의 `new MotionModel.Builder(directionCount)`(한 바퀴의 방향 수, 회전 전 감속. 개체는 목적지에서 감속해 멈추고, `MovementControl.INSTANT_STOP`이면 그 자리에서 바로 멈춤. 애니메이션이 정하는 속도 같은 다른 속도 규칙은 게임 자신의 이동 알고리즘에 둠. `MovementFlag.BRAKING`도 그 알고리즘이 표시하고 엔진 모델은 지우기만 함), `new StandardProductionSystem.Builder(capacity)`(비율이 없으면 비용 전액 환불), `new StandardConstructionSystem.Builder()`(비율이 없으면 비용 전액 환불, 건물은 체력이 가득 찬 채 시작), `new StandardComputerPlayerSystem(factory, interval)`(두 결정 사이의 틱 수. 없으면 매 틱), `StandardCombatSystem.Builder`(최소 피해가 없으면 공격이 피해를 주지 못할 수 있음. 유닛 타입의 최대 마운트 수만큼 무기 마운트마다 값이 하나씩 있는 준비 틱 열 하나를 스스로 선언함). 시스템 자신의 수치(최소 피해, 비행 시간, 대기열 크기, 환불, 건설 시작, 채집 도달 거리, 빈 위치 거리)는 `StandardRuleset.define` 뒤에 시스템을 다시 등록해서 정합니다: `builder.useSystem(CombatSystem.KEY, context -> new StandardCombatSystem.Builder().setMinimumDamage(FixedPointUtils.ONE / 2).build())`.

**개체**: 게임마다 등록된 `EntityKind`(열린 키: `Unit.KIND`, `Projectile.KIND`는 미리 등록됨. 모드 자신의 종류는 `addEntityKind`, 예를 들어 오버레이 계층의 이미지)마다 풀이 하나 있습니다. 종류마다 풀 용량(`setPoolCapacity(kind, n)`, 슬롯 수이며 보급 같은 콘텐츠의 용량 종류와는 다름. 셋업이 `GameSetup.Builder.setPoolCapacities`로 바꿀 수 있음), 슬롯 정책(`setSlotPolicy`), 팩토리가 있습니다. 유닛에 자기 필드가 필요한 모드는 `setEntityFactory(Unit.KIND, MyUnit::new)`를 정하고, 엔진 시스템은 그 유닛을 유닛으로 봅니다. 로컬 표현의 효과처럼 개체가 이 기계만의 것인 종류는 로컬 풀을 씁니다(`setPoolScope(kind, PoolScope.LOCAL)`, `GameDefinition.getPoolScope`, `Game.getPoolScope`. 범위 목록은 12장). 두 상태 해시와 상태 스냅샷은 로컬 풀을 빼고, 복원은 로컬 풀을 그대로 두며, 로컬 풀이 다른 기계끼리도 동기화가 유지됩니다. 공유 열은 `SHARED`, `MACHINE`, `LOCAL` 순서에서 자기 풀과 같거나 앞선 범위의 풀만 가리킬 수 있습니다(`Game.create`가 `IllegalArgumentException`으로 정의를 거부함). 로컬 화면이 공유 유닛에 남기는 표시처럼 공유 개체마다 이 기계만 가지는 값은 공유 풀의 로컬 열입니다: 키가 로컬이고(`ColumnKey.ofInt(name, 0, reset).withScope(ColumnScope.LOCAL)`, `ColumnKey.getScope`, `isLocal`), 상태 해시와 상태 스냅샷은 그 열을 빼며, 복원은 그 값을 그대로 두고, 로컬 참조 열은 로컬 풀을 가리킬 수 있습니다. 이 기계의 인터페이스가 공유 유닛에 남기는 표시처럼 시뮬레이션이 틱 안에서 쓰고 이 기계의 복원이 되돌려야 하는 로컬 값은 복원되는 로컬 열입니다(`withScope(ColumnScope.RESTORED_LOCAL)`, `ColumnKey.isRestored`): 상태 해시와 스냅샷의 공유 부분은 그 열을 빼고, 스냅샷의 로컬 구역이 그 값을 담으며, 복원은 공유 상태와 함께 그 값을 다시 읽습니다. 시스템은 `LocalSnapshotContributor`(`writeLocalSnapshot`, `readLocalSnapshot`)를 구현해 자기 로컬 값을 등록 순서대로 로컬 구역에 두며, `LocalStateRebuilder`는 그 뒤 로컬 구역 밖의 로컬 상태만 다시 만듭니다. 로컬 개체는 공유 개체를 가리킬 수 있지만, 복원은 공유 풀을 세대와 함께 되돌리므로 틱이 다시 돌고 나면 그 참조가 새 실행이 같은 슬롯에 둔 다른 개체를 가리킬 수 있습니다. 로컬 상태를 가진 시스템은 `LocalStateRebuilder`를 구현해 `rebuildLocalState()`에서 로컬 개체와 로컬 열을 지우거나 다시 만들고, 게임은 스냅샷을 복원할 때마다(타임라인 복원, 저장된 게임, 리플레이 시작) 값을 읽은 뒤, 틱 리스너가 `TickListener.onRestore`를 듣기 전에 이것을 부릅니다. 다시 만들기는 로컬 상태만 쓰며, 상태 해시를 확인하는 복원(저장된 게임, 리플레이 시작, `ReplayPlayer`의 뒤로 탐색, 복원을 확인하는 타임라인)은 상태 해시가 캡처한 값과 달라지면 `IllegalStateException`으로 실패합니다. 틱 리스너는 상태 해시나 스냅샷에 들어가는 것을 쓰지 않습니다. 게임을 읽고, 시스템이 리스너를 위해 들고 있는 틱의 출력(예: 틱의 소리)만 가져갑니다. 한 클래스의 개체가 일부는 공유되고 일부는 로컬이면 공유 종류와 로컬 종류 두 개로 나눕니다. 모든 시스템은 풀을 읽고(`game.getPool(kind)`), 종류의 소유자만 한 번 가져오는 할당기로 할당하고 해제합니다(`game.claimAllocator(kind)`. 유닛은 유닛 생애 주기, 투사체는 투사체 시스템이 소유). 게임 안의 유닛을 다른 곳에 놓을 때는 `MovementSystem.place(unit, x, y)`를 쓰며, 공간 인덱스 항목과 정밀 위치가 함께 옮겨집니다. `Unit`은 정체(슬롯과 세대), 소유자, 타입(콘텐츠 안의 인덱스 `getTypeIndex()` 포함), 위치, 생애 주기 상태(`getLifecycleState()`: `SPAWNED`, `UNDER_CONSTRUCTION`, `COMPLETE`, `REMOVED`)를 가집니다. 이 값들은 유닛 생애 주기(아래)로만 바뀝니다. 시스템이 개체마다 두는 것은 모두 그 시스템이 선언하는 열입니다(`GameSystem.declareColumns(ColumnRegistrar)`): 이동 시스템의 이동 상태(`MovementSystem.getMotionState()`: 속도, `Direction`인 방향, `MovementFlags`, 목적지), 명령 시스템의 명령(`OrderSystem.getOrderType(unit)`, `getOrderTargetUnit(unit)`), 전투 시스템의 체력(`CombatSystem.getHitPoints(unit)`), 경로, 공간 인덱스 노드, 생산, 채집. 다른 개체에 대한 참조는 `EntityRefColumn`(`EntityRefColumn.key(name, Unit.KIND, reset)`)입니다: 64비트 값 하나(슬롯 인덱스와 세대 각 32비트, `EntityRef.encode`)로 저장되고 풀과 함께 해시와 스냅숏에 들어가며, 개체가 해제되면 `null`로 읽힙니다. 모드 자신의 개체별 상태는 자기 시스템이 같은 방법으로 선언하는 열이거나 `GameDefinition.Builder.addColumn(kind, key)`로 추가하는 열입니다. 메모리 규칙이 슬롯 순서를 정하는 게임은 풀 배치(`setPoolLayout(kind, PoolLayout)`)를 정합니다. 배치는 게임마다 팩토리와 슬롯 정책을 만들고(`createFactory`, `createPolicy`, 게임의 `SystemContext`를 받음), 그래서 개체는 자기 게임의 시스템을 가리킬 수 있고 정책은 받은 빈 목록을 가지고 원시 연결을 쓸 수 있습니다. `onPoolCreated`는 할당기를 넘깁니다. 유닛은 생애 주기, 플레이어 행동, 시각 상태가 보는 `Unit.KIND` 유닛으로 남습니다. 한 게임의 세 호출은 같은 `SystemContext`를 받으므로, 배치는 게임별 풀 상태(정책, 할당기, 목록)를 컨텍스트에서 얻은 자기 게임의 시스템에 넘기고, 게임의 시스템은 그것으로 풀 상태에 닿습니다. 배치는 풀을 0부터 시작하게(`getIndexBase()`: 개체 인덱스 `0`부터 용량 빼기 1까지) 하고 늘어나게(`createGrowth(context)`, 게임마다. 예: `PoolGrowth.ofStep(step, maximum)`, `PoolGrowth.ON_REQUEST`, 자기 게임의 시스템을 읽는 성장) 할 수도 있습니다. 풀은 할당할 빈 슬롯이 없을 때, 두 단계 할당에서 `EntityAllocator.grow()`로 한 번, 또는 게임이 계산한 용량까지 `grow(capacity)`로 한꺼번에 늘어나고, 슬롯 정책이 추가된 슬롯을 잇고(`SlotPolicy.append`, 추가된 슬롯을 빈 목록의 맨 앞에 둘 수도 있음), 용량은 해시와 스냅숏에 들어가며, 복원은 스냅숏의 용량을 따릅니다. 용량으로 자기 배열의 크기를 정하는 게임의 부분은 성장과 용량을 바꾼 복원을 듣습니다(`EntityPool.addCapacityListener`). 표준 공간 인덱스, 경로 탐색, 시야, 전투 범위 피해 목록이 그렇게 따라가고, 클라이언트의 뷰는 읽을 때 자기 크기를 풀 용량과 비교해 그때 늘어납니다. 늘어나는 종류의 상태는 그 풀의 열과 개체 필드에 둡니다. 게임 자신의 메모리 쓰기가 닿는 링크 필드(네이티브 목록의 다음과 이전 개체)는 게임의 시스템이 선언한 열에 둡니다. 게임별 정책은 `SlotPolicy.onColumnsCreated(columns)`에서 그 열을 받아 호출마다 읽고 쓰며, 풀이 그 열을 해시, 스냅숏에 넣고 함께 늘립니다. 게임 밖의 풀(시스템의 전용 풀, 테스트)은 `EntityAllocator`의 열 키로 그런 열을 선언합니다. 빈 목록과 그 연결은 정책의 것입니다(`SlotPolicy`의 연결 계약): 풀은 빈 목록에서 첫 인덱스와 호출자가 지정한 빈 슬롯의 다음 인덱스만 읽고(`getFirstFree`, `getNextFree`), 정책의 호출, `EntityAllocator.clear()`, `restoreFree`로만 씁니다. 커밋, 해제, 은퇴, 반환은 그 슬롯의 빈 목록 연결을 정책에 맡기므로, 정책은 할당된 슬롯의 연결에 자기 목록(활성 목록)을 따로 둘 수 있고, 해시와 스냅숏은 모든 연결을 있는 그대로 담습니다. 게임의 메모리 쓰기가 빈 목록에 이은 할당된 슬롯이 첫 빈 슬롯이 되면 할당은 거부됩니다(`AllocatedSlotRule.REFUSE`, 기본값). `SlotPolicy.getAllocatedSlotRule()`이 `REUSE`를 돌려주는 정책이면 할당이 그 슬롯을 사용 중인 슬롯 사이의 제자리에 둔 채 다시 내주고, 세대를 올리고 `ON_ALLOCATE` 열을 초기화합니다. 은퇴한 슬롯이 첫 빈 슬롯이 되면 어느 규칙에서도 할당은 거부됩니다. 임시 대역 개체(타입을 묻거나 배치를 미리 보려는 유닛)는 게임 상태가 아닙니다. 개체 상태를 열에 두는 종류는 스크래치 슬롯을 요청합니다(`setScratchSlot(kind, true)`, `GameDefinition.hasScratchSlot`, `EntityPool.hasScratchSlot`. 게임 밖의 풀은 `EntityAllocator`에 `scratchSlot`을 넘김): 1부터 시작하는 풀의 인덱스 `0`에 있는 대역입니다(`Game.create`는 그런 풀을 0부터 시작하게 만드는 풀 레이아웃을 거부함). 게임은 `EntityPool.acquireScratch()`로 받아 열과 필드를 채우고 질문한 뒤 보통 `finally`에서 `releaseScratch(entity)`로 돌려줍니다. 돌려주기 전에 다시 받으면 `IllegalStateException`으로 실패합니다. 풀은 이 대역을 할당하지도, 목록에 넣지도, 참조하지도, 세지도 않고(순회, `contains`, `createRef`와 `encodeRef`, 용량, 할당 수 어디에도 보이지 않음), 슬롯 정책도 보지 않으며, 상태 해시는 이를 빼고 스냅샷에는 이 대역의 어떤 값도 들어가지 않습니다. 돌려줄 때, 풀을 비울 때, 복원 뒤에 모든 열 항목이 기본값으로 돌아가고, 쥐고 있는 동안의 캡처는 `IllegalStateException`으로 실패하므로, 스냅샷은 그 항목을 기본값으로 씁니다. 개체 필드는 상태 해시와 스냅샷에 들어가지 않고 이전 사용이 쓴 값을 복원 뒤에도 유지하므로, 질문은 `acquireScratch()` 뒤에 읽는 개체 필드를 모두 직접 씁니다. 스크래치 슬롯이 없는 종류는 대역을 풀 밖에 둡니다: 게임이 종류의 팩토리로 어떤 슬롯도 갖지 않고 갖게 되지도 않는 인덱스로 만들어 직접 가지며, 순회, 참조, 해시, 스냅숏 어디에도 보이지 않고 열을 쓰지 않습니다.

배치되고, 보고, 경로를 찾고, 움직이는 유닛에는 공간 인덱스, 경로 탐색, 이동, 충돌, 시야와 틱 단계 명령, 이동, 충돌, 시야가 필요합니다. 이 시스템들은 게임 맵의 토폴로지와 지형, 게임의 유닛 경계를 읽으며, 지형이나 격자를 따로 받지 않습니다.

```java
registration.getGameDefinition()
        .useSystem(MovementSystem.KEY, context -> new StandardMovementSystem(new MotionModel.Builder(64).build()))
        .addTickPhase(MovementSystem.KEY);
```

**시스템, 역할, 단계**: 엔진의 한 부분이 다른 부분에 묻는 것은 모두 시스템 인터페이스에 있으므로, 모드의 시스템도 엔진의 행동, 커맨드, 컴퓨터 플레이어, 클라이언트에 그대로 쓰입니다. 전투에는 표적 역할(`Targeting`: `canAttack`, `isInRange`, `getTargetMount`, `findTarget`)과 무기 역할(`WeaponFire`: 마운트, `getRemainingCooldown`, `fireWeapon(unit, target)`, 마운트를 지정하는 애니메이션용 `fireWeapon(unit, mountIndex, target)`)이 있고, 투사체는 무기를 알려 주며(`ProjectileSystem.getWeapon`) 끝날 때(명중 또는 소멸) `ProjectileSystem.PROJECTILE_ENDED` 훅을 부릅니다. 채집은 읽기 전용 뷰(자원 종류와 양, `findResourceContainer`, `findDropOff`, `isInReach`, `getGatherTarget`. 탐색이 유닛을 도는 순서는 구현마다 밝힘)와 맵이 채우는 `setResources`, 그리고 일꾼 행동의 선택적 채집 단계(`findTrips()`, `setGatherTarget`, `gather`, `deliver`를 가진 `HarvestTrips`. 자기 명령으로 채집하는 게임은 `null`을 돌려주고, 그러면 표준 규칙 집합은 채집과 반납 행동을 등록하지 않음)로 나뉩니다. 건설은 검사와 명령을 가진 뷰(`isNearSite`, `checkConstruction`, 대상이 건물 타입을 피연산자로 가지고 요청이 바라는 명령을 주는 `orderConstruction(request, worker, type, x, y, orderType)`(커맨드마다 다른 명령으로 짓는 게임은 커맨드의 명령을 `PlayerActions.build(request, worker, type, x, y, orderType)`로 넘기고, `null`이나 명령 없는 형태는 시스템이 고른 명령을 씀. 표준 시스템은 설정의 건설 명령(`setBuildOrder`, `addBuildOrder`)을 주고 그 밖의 명령은 거절함), 명령 때 자리를 검사하는지 알리는 `isSiteCheckedOnOrder()`, `StandardConstructionSystem.Builder.setSiteCheckedOnOrder`), `BuildBehavior`의 선택적 단계(`findSteps()`, `placeBuilding`, `setConstructedBuilding`, `clearConstruction`을 가진 `ConstructionSteps`. `null`이면 건설 행동을 등록하지 않음)와 `PlacementRules`(점유 면적, `PlacementVerdict`를 주는 `checkSite`, 배치를 막는 유닛, 탐색의 자리 간격)가 있습니다. 자리 검사는 짓는 유닛을 받습니다(`checkSite(builder, type, x, y, viewer)`, `checkCell(builder, ...)`). 일꾼처럼 자리로 가거나 건물이 되는 짓는 유닛은 자기 자리를 막지 않고, 건물처럼 제자리에 남는 짓는 유닛은 막습니다. 규칙은 애드온처럼 자리에 딸린 점유 면적을 줄 수 있습니다(`findAttachedFootprint(builder, type)`, 타입과 오프셋을 가진 `AttachedFootprint`, 클라이언트 배치 레이어가 자리와 함께 그림). 표준 건설 시스템은 게임이 주는 규칙으로 검사합니다(`StandardConstructionSystem.Builder.setPlacementRulesFactory(game -> ...)`, 기본은 `StandardPlacementRules`). 게임 자신의 거부는 `PlacementVerdict.ofRefusal(name)` 상수이고 `ActionVerdict.Reason.INVALID_SITE`와 `getPlacement()`로 알립니다. 클라이언트는 게임의 `ContentNames.findSiteRefusalText(refusal)`가 주는 글을 보여 줍니다. 집결 지점은 점이나 유닛입니다(`RallyPoints.setRallyTarget(producer, target)`, `findRallyTarget(producer)`, `PlayerActions.setRallyTarget`, `SetRallyPointCommandType.create(game, producer, target)`). 만든 유닛은 대상 유닛에 집결 명령을 받고, 대상이 게임을 떠나면 마지막으로 정한 점에 남습니다. 클라이언트는 유닛 위의 집결 지점을 생산 유닛의 소유자가 그 유닛을 볼 때만 보여 주고, 그렇지 않으면 소유자가 마지막으로 본 곳에 보여 줍니다. 인터페이스에는 클라이언트와 컴퓨터 플레이어가 읽는 조회(대기열 길이와 용량, 대기열 항목, 연구, 건설의 남은 시간과 전체 시간, 수용량 대기, 비용, 재사용 대기시간, 처치 수, 최대 체력)와 시스템과 함께 쓰는 검사가 있습니다: `checkTraining`, `checkWaiting`, `checkResearch`, `checkUpgrade`, `checkConstruction`, `checkRallyPoint`는 `ActionVerdict`(허용, 또는 소유자, 완성, 요구 조건, 자원, 수용량, 가득 찬 대기열, 진행 중, 대상, 자리 중 무엇이 막는지)를 돌려주고, 행동도 같은 검사를 씁니다. 표준 시스템은 요구 조건, 비용, 수용량 규칙을 `ProductionRules`로 함께 씁니다.

**플레이어 행동**: `game.getPlayerActions()`(`PlayerActions`)는 플레이어가 하는 일입니다: `issueOrder`, `issueGroupOrder`, `assignOrder`, `train`, `research`, `upgrade`, `build`, `cancel`, `cancelResearch`, `setRallyPoint`, `surrender`. 각각 한 일의 `ActionVerdict`를 돌려주고, 행동 없이 검사만 하는 `check*`도 있습니다. 모두 `ActionRequest`를 받습니다: 플레이어, 행동을 싣는 커맨드 타입(엔진 커맨드 타입이 넘기는 `ActionRequest.ofCommand(player, commandType)`) 또는 커맨드 없음(컴퓨터 플레이어와 게임 자신의 규칙용, 플레이어마다 하나인 `actions.getRequest(player)`), 그리고 미리 보기인지(`request.getPreview()`). 검사는 미리 보기로 돌고, 미리 보기 요청의 행동은 검사만 합니다. 클라이언트는 커맨드를 보내기 전에 엔진 클라이언트 액션처럼 그 커맨드 요청의 미리 보기(`ActionRequest.ofCommand(player, commandType).getPreview()`)로 검사하므로, 검사는 커맨드가 실행될 때 받을 판정을 받습니다. 플레이어가 행동하는 유닛의 소유자인지 확인하고 나머지는 시스템이 검사하므로, 엔진 커맨드와 컴퓨터 플레이어는 같은 규칙으로 한 번 검증됩니다. 명령 검사기도 요청을 받으므로 게임은 커맨드, 컴퓨터 플레이어, 미리 보기를 구별합니다. `train`, `research`, `upgrade`, `cancel`, `cancelResearch`는 `build`처럼 요청을 생산, 연구, 건설 시스템에 넘기고(`ProductionSystem.enqueueUnit(request, producer, type)`, `cancel(request, producer, slot)`, `ResearchSystem.startResearch(request, producer, tech)`, `startUpgrade(request, producer, upgrade)`, `cancelResearch(request, producer)`, `ConstructionSystem.cancelConstruction(request, building)`), `checkTraining`, `checkResearch`, `checkUpgrade`는 요청의 미리 보기를 넘깁니다. 자기 커맨드 검사나 기술 취소와 업그레이드 취소를 다른 커맨드로 두는 것처럼 생산 규칙이 커맨드에 따라 다른 게임은 이 형태를 재정의하므로, 플레이어 행동 옆에 자기 경로를 따로 두지 않아도 됩니다. 기본 구현은 미리 보기를 시스템의 검사(`checkTraining`, `checkResearch`, `checkUpgrade`. 취소는 취소할 것이 있는지)로 답하고, 실행 요청에는 요청 없는 형태를 부릅니다. 묶음 명령(`issueGroupOrder(request, units, type, target, queued, resolver, state, verdicts)`)은 유닛마다 따로 명령합니다: `OrderResolver`가 유닛마다 받을 명령을 고르고(`null`이면 뺌), 명령 시스템이 그 명령을 주며(`OrderSystem.issue(group, unit, type)`), 다시 쓰는 `GroupVerdicts`가 유닛마다 명령과 판정을 가집니다. 유닛에 명령을 주는 동안 `GroupOrder`가 요청, 유닛들, 요청한 명령 타입(리졸버가 유닛마다 명령을 고르기 전의 것), 대상, 대기열 여부, 호출자가 묶음마다 두는 상태(자기 객체 아무것이나, 또는 `null`; `findState(MyGroupState.class)`, `requireState`)를 가집니다. 리졸버와 명령 시스템은 유닛마다 이것을 받고, 호출이 끝나면 비워집니다. 다시 쓰이므로 참조를 남겨 두지 않습니다. 게임 자신의 명령 시스템은 `issue(group, unit, type)`를 재정의해 각 유닛에게 묶음의 형태로 명령을 줍니다. 예를 들어 상태에 한 번 계산해 둔 묶음 대형 안의 목적지, 붙은 유닛의 명령, 생산 건물의 집결 지점, 명령받은 유닛마다의 표시입니다. 기본 구현은 `issue(request, unit, type, target, queued)`처럼 명령을 줍니다. `assignOrder(request, unit, type, target)`는 컴퓨터 플레이어처럼 게임 자신의 규칙이 고른 명령의 신뢰 경로입니다: 소유자를 확인하고, 검사기를 거치지 않으며, 커맨드가 실은 요청은 거절합니다. `queued`를 주면(`assignOrder(request, unit, type, target, queued)`) 명령 시스템의 대기열 규칙으로 유닛의 명령 뒤에 붙이고, 남은 예약 명령이 없으면 `QUEUE_FULL`을 돌려줍니다. 고른 명령을 예약하는 컴퓨터 플레이어가 씁니다. 미리 보기는 명령 시스템의 검사(`OrderSystem.checkAssignment(unit, type, target, queued)`)를 받습니다.

**단계**: 틱마다 도는 시스템 인터페이스는 `TickPhase`입니다(명령, 생산, 연구, 건설, 이동, 충돌, 투사체, 시야, 트리거, 컴퓨터 플레이어). 그래서 `addTickPhase(KEY)`는 구현과 상관없이 시스템을 나열합니다. 틱의 여러 지점에서 도는 시스템은 지점마다 인터페이스에 단계를 두고, 선택자가 고릅니다(`addTickPhase(KEY, selector)`). `PhaseSchedule`은 틱 종류(진행, 일시정지, 준비)와 주기를 정합니다: `PhaseSchedule.RUNNING.withPeriod(8, 0)`은 게임 시간이 8의 배수인 틱에 돌고, 컴퓨터 플레이어의 결정 간격과 트리거 간격이 이렇게 동작합니다. 다만 인터페이스는 단계를 강제하지 않습니다. 표준 구현이 `TickPhase`이고, `addTickPhase(KEY)`는 인스턴스가 `TickPhase`인 시스템을 나열하며(게임을 만들 때 확인), 이 단계들을 자기 순서 안에서 돌리는 게임은 인터페이스만 구현합니다. 준비 틱(`Simulation.setupTick()`, 첫 틱 전)은 일정에 준비 틱이 든 단계(`PhaseSchedule.RUNNING_AND_SETUP` 등)를 돌리고, 시뮬레이션의 틱 리스너는 준비 틱마다 `TickListener.onSetupTick(game)`을 듣습니다(기본 구현은 아무것도 하지 않음). 준비 틱 전에 추가된 리스너는 준비 틱이 낸 효과를 틱 `TickEffects.SETUP_TICK`으로 제출하고, 기록은 이 효과를 롤백용으로 남기지 않고 다른 틱의 효과처럼 다음 재생 단계에서 재생합니다(`SoundEffectListener`와 `ProductionWaitListener`가 이렇게 합니다). `MovementSystem.getMotionState()`는 자기 이동 모델을 가진 시스템에서 `null`이고, 표준 동작은 `requireMotionState()`를 씁니다. `ProjectileSystem.getMotionState()`도 자기 이동 모델을 가진 투사체 시스템에서 같은 방식으로 `null`입니다(투사체를 날리지 않는 `InstantHitProjectiles`도 그렇습니다). 이때 투사체 비주얼 바인딩은 그 투사체에 비주얼을 주지 않고, `StandardMovementEffects`는 그 투사체를 움직이지 않으며, `StandardGameView`는 그 투사체를 보여 주지 않으므로 게임이 직접 그리고 움직입니다. `StandardProjectileSystem`은 운동 상태가 없는 이동 시스템과도 함께 돕니다: 그런 소스에서 목표 위에서 출발하는 투사체는 새 운동 상태의 처음 방향인 위쪽을 봅니다.

**훅**: 시스템 인터페이스에 선언한 훅 지점은 모든 구현이 호출합니다. 한 구현만 호출하는 지점(`StandardCombatSystem.DAMAGE_SCALE`, `MISS`, `StandardTriggerSystem.MESSAGE`)은 그 구현에 선언합니다. 훅 인터페이스를 구현한 시스템은 키로 등록합니다: `addHook(CollisionSystem.BLOCKING, HarvestSystem.KEY)`.

데모: [`DemoRules`](../mods/demo/src/main/java/org/fogofwarlabs/sc4j/demo/rules/DemoRules.java).

**유닛 생애 주기**: 유닛이 게임에 들어오고 나가는 길은 `game.getUnitLifecycle()` 하나입니다: `spawn(owner, type, x, y)`(또는 충돌 시스템 같은 `UnitPlacement`를 넘겨 지점에서 가장 가까운 빈 위치에), `complete(unit)`, `beginConstruction(unit)`, `restartConstruction(unit)`(완성된 유닛이 다시 건설 중이 됨. 예: 건물로 변태하는 유닛. 다시 완성될 때까지 완성 유닛 수와 제공 용량에서 빠지며, 표준 건설 시스템은 타입의 건설 시간 동안 다시 짓습니다), `remove(unit, RemovalCause)`(`DEATH`, `CANCELLED`, `DEPLETED`, `REMOVED` 또는 모드 자신의 원인), `transfer(unit, newOwner)`(게임에 플레이어가 없는 소유자, 예: 중립이나 원시 소유자 슬롯이면 `null`. 그 유닛은 어느 플레이어에게도 세지지 않음), `setType(unit, type)`(`null`이면 타입 없음. 유닛의 자기 타입 값이 콘텐츠를 벗어나는 게임용이며, 리스너는 이전 타입이 `null`일 수 있는 `onTypeChanged`로 듣습니다). 죽은 유닛은 타입의 `dyingTime`(또는 `remove(unit, cause, ticks)`의 시간) 동안 `DYING`으로 남아 죽음을 보여 줍니다. 모든 리스너는 제거를 이미 들었고 슬롯은 은퇴(`EntityAllocator.retire`)하므로 게임 규칙의 순회와 참조는 이 유닛을 보지 못합니다. 애니메이션 시스템은 `AnimationKind.DEATH`를 재생하고 클라이언트는 이 유닛을 그립니다(`GameView.getDyingUnits()`). 슬롯은 해제 시각에 이른 틱이 끝날 때, 또는 `release(unit)`로 비워집니다. `removeUntilReleased(unit, cause)`로 제거한 유닛은 해제 시각이 없고, 게임이 `release(unit)`를 부를 때까지(예: 게임이 돌리는 죽음 애니메이션이 끝날 때) 죽는 중으로 남습니다. 자기 순서로 유닛을 두 단계로 할당하는 게임(풀 배치가 받은 할당기로)은 할당한 유닛마다 `announceSpawn(unit, owner, type)`(게임에 플레이어가 없는 소유자는 `null`)으로 알리고 완성하거나 건설을 시작합니다. 리스너와 플레이어 행동은 이 유닛을 생성된 유닛처럼 봅니다. `UnitLifecycleListener`(`onSpawned`, `onCompleted`, `onConstructionRestarted`, `onRemoved`, 이전 소유자가 `null`일 수 있는 `onOwnerChanged`, `onTypeChanged`)를 구현한 시스템은 등록 순서대로 각 단계를 듣고 자기 유닛별 상태를 직접 관리합니다: 경제는 유닛이 쓰고 제공하는 용량, 공간 인덱스는 유닛의 추가와 제거, 명령은 대기 명령, 생산은 대기열. 플레이어의 유닛 수(`PlayerProperties.UNIT_COUNT`, `COMPLETED_UNIT_COUNT`)는 생애 주기가 직접 셉니다. 자기 규칙으로 수를 세는 게임은 이를 끄고(`GameDefinition.Builder.setCountingUnits(false)`) 두 열을 직접 씁니다. 트리거, 맵 배치, 생산이 모두 이것으로 유닛을 만들므로, 기본 시스템을 바꾼 모드도 생성, 제거, 유닛 수, 승리를 잃지 않으며 모드의 시스템도 같은 방법으로 듣습니다.

**플레이어**: `game.getRelations()`(`PlayerRelations`)는 플레이어끼리의 관계입니다: `isAlly`, `isEnemy`, `sharesVision`, `PlayerSet`인 `getAllies`/`getEnemies`/`getVisionRecipients`. 게임이 셋업으로 정하며(같은 팀: 시야를 나누는 동맹, 다른 팀: 적, 중립 슬롯: 중립), 트리거나 모드의 규칙이 `setRelation`, `setSharedVision`으로 바꿉니다. 전투, 시야, 트리거, 컴퓨터 플레이어가 이것을 읽으며 복사해 두는 시스템은 없습니다. `game.getOutcome()`(`GameOutcome`)은 플레이어마다의 `PlayerOutcome`, `decide(player, outcome)`, `isGameOver()`를 가지며, `GameOutcome.PLAYER_DECIDED` 훅이 각 결정을 듣습니다.

**애니메이션**: 애니메이션되는 종류의 개체는 모두 비주얼 컴포넌트(`VisualState`, 애니메이션 시스템이 선언하는 열)를 가집니다: 보여 주는 비주얼 타입, 프레임, 실행 중인 애니메이션이며, 풀과 함께 해시와 스냅숏에 들어갑니다. 엔진 기본 `StandardAnimationSystem`은 `new StandardAnimationSystem.Builder().addBinding(new UnitVisualBinding()).addBinding(new ProjectileVisualBinding()).setServices(services).build()`로 만들고, 자기 틱 단계로 실행합니다(`addTickPhase(AnimationSystem.KEY)`, 보통 마지막). `VisualBinding`은 종류를 하나 가리키고, 개체가 어떤 비주얼을 보여 주고 어떤 애니메이션을 재생하는지 시스템에 알려 줍니다: 유닛은 타입의 `visual`을 보여 주고 죽는 중에는 `death`, 건설 중에는 `construct`, 명령 대상이 사거리 안이면 `attack`, 움직이면 `walk`, 그 밖에는 `idle`을 재생합니다. 발사체는 이동 프로필의 `visual`을 보여 줍니다. 클라이언트는 개체를 `UnitView.getVisualType()`/`getVisualFrame()`으로 그리고(`VisualSprites.load(resources, definition)` 위의 `UnitSpriteLayer`), 방향 행만 고릅니다. 스프라이트의 기준점은 개체의 월드 위치를 투영한 곳에 놓이고, 기준점과 프레임 오프셋은 그림의 픽셀입니다. 프로그램은 시스템의 인터프리터(`AnimationInterpreter`)가 실행하며, `StandardAnimationSystem.Builder.setInterpreter(factory)`로 게임 자신의 것을 주지 않으면 엔진의 `AnimationRunner`입니다. `VisualState`는 인터프리터가 실행되는 계약입니다: 모든 애니메이션 값(프로그램, 세트, 종류, 위치, 대기, 호출 깊이와 항목, 실행 여부)의 공개 읽기와 쓰기, 게임 자신의 프로그램 식별값과 바이트 오프셋을 담는 원시 값(`getRawProgram`/`setRawProgram`, 세트와 종류도 같음), 호출 스택을 유지하는 시작(`startKeepingCallStack`), 원시 값을 그대로 쓰고 플래그에 따라 호출 스택을 유지하거나 비우는 시작(`startRaw(entity, set, kind, program, position, keepCallStack)`), 애니메이션을 유지하는 비주얼 타입 변경(`setVisualTypeKeepingAnimation`). 게임 자신의 인터프리터는 엔진 실행기에서 프로그램에 매이지 않는 부분을 다시 씁니다: 갱신의 대기 카운트다운(`VisualState.countDown(entity)`)과 중첩 갱신의 컨텍스트(`ContextStack`). 게임 밖의 풀(시스템의 전용 풀)도 비주얼 컴포넌트를 가집니다: 풀을 열 키(`VisualColumns.getKeys()`)로 만들고, `new VisualState(pool, content, columns)`는 게임 콘텐츠의 비주얼 타입과 애니메이션을 함께 쓰며, `new VisualState(pool, TypeRegistry.of("visual type", types), AnimationLibrary.EMPTY, columns)`는 콘텐츠에 없는 비주얼 타입을 씁니다. 바인딩은 종류마다 비주얼 열을 슬롯 할당 때 초기화할지, 게임이 슬롯을 초기화할 때까지 값을 유지할지(`VisualBinding.getColumnReset()`), 비주얼 타입 변경이 애니메이션을 유지할지(`isAnimationKeptOnVisualChange()`) 고릅니다.

명령어는 컨텍스트로 애니메이션되는 개체에 작용하고(`context.getAnimated()`, `Animated`: 개체, 비주얼 타입, 프레임, `showFrame`. `context.getCallStack()`), 게임의 나머지에는 인터페이스로 찾는 효과 서비스로 닿습니다(`context.require(SoundEffects.class)`). 엔진 서비스는 `SoundEffects`, `MovementEffects`, `WeaponEffects`(`FireWeapon`은 유닛의 무기 마운트 인덱스를 받음)이고, 기본 구현은 `StandardSoundEffects`(클라이언트에서 `simulation.addTickListener(new SoundEffectListener(simulation.getEffects(), player))`로 틱 효과 기록을 거쳐 재생. 리스너는 게임이 시스템으로 등록한 `SoundEffects`(게임마다 하나, `useSystem(SoundEffects.KEY, context -> new StandardSoundEffects(valueTaker))`)를 쓰고, 없으면 애니메이션 시스템의 소리 서비스를 쓰므로, 자기 애니메이션 해석기로 소리를 내는 게임은 소리를 그렇게 등록해 `game.getSystem(SoundEffects.KEY)`로 꺼내 쓰고 같은 리스너를 씁니다. 두 방식으로 모두 등록하는 게임은 같은 객체를 등록하고(애니메이션 시스템의 팩토리가 `context.require(SoundEffects.KEY)`를 서비스에 넘김), 리스너는 둘이 다른 게임을 거부합니다. 준비 틱이 돈 뒤에 리스너를 붙이는 클라이언트는 `onSetupTick(game)`을 한 번 불러 그 틱이 남긴 소리를 제출합니다. 틱을 보여 주지 않고 돌리는 클라이언트(소리 없는 탐색, 빨리 감기)는 그동안 기록을 끕니다(`simulation.getEffects().setPresenting(false)`). 그 틱의 효과는 큐에 들지도 재생되지도 않으므로 다시 보여 줄 때 한꺼번에 재생되지 않고, 롤백으로 그 틱이 다시 돌면 중복으로 건너뜁니다. `dropQueued()`는 큐에 있고 아직 재생되지 않은 효과를 버립니다. 기록은 틱이 제출한 효과를 모아 두었다가 드라이버의 틱이 끝난 뒤 재생 단계 `simulation.getEffects().play()`에서 재생하며, `GameScreen.update`가 프레임마다 부르고 게임 화면이 없는 클라이언트는 세션 갱신 뒤에 부릅니다. 재생 단계 전에 틱이 다시 돌면 그 효과는 재생되지 않고 버려집니다(`TickEffects.getDroppedCount()`). 재생 단계는 뒤의 틱이 돈 다음에 올 수 있으므로 효과는 보여 줄 값을 제출할 때 잡아 두며, 그때는 소리를 낸 소스 개체가 해제되어 그 슬롯을 다른 개체가 차지했을 수 있습니다. 리스너는 각 소리를 틱, 소스, 소리 타입, 그 틱에 그 소스가 낸 같은 타입 소리 가운데 몇 번째인지로 구분하므로, 한 소스가 한 틱에 같은 소리를 두 번 내면 둘 다 재생되고 다시 도는 틱은 어느 것도 두 번 재생하지 않습니다. 소스가 없는 소리(`getSource(index)`가 `null`, 게임이 맵 위치에 내는 소리 등)는 하나의 소스로 셉니다. `SoundPlayer`는 각 소리를 `SoundEffect`로 받으며(`play(effect)`), 여기에는 소리를 낸 개체(소스가 없는 소리는 `null`), 소리 타입, 위치, 게임이 소리를 낼 때 잡아 둔 값(`effect.findValues(Voice.class)`, `requireValues`)이 들어 있으므로 소스별 제한이나 소리를 낸 때의 상태로 고른 목소리 같은 게임의 재생 규칙이 거기서 돕니다. `play`는 멈출 수 있는 소리면 그 `SoundPlayback`을(엔진 클라이언트의 `PlayingSound`, `SoundChannels.play`가 돌려줌), 아니면 `null`을 돌려줍니다. 틱을 다시 돌린 결과에 이미 재생된 소리가 없으면 리스너는 남은 길이가 리스너의 최소 길이(따로 정하지 않으면 0.25초, `SoundEffectListener.DEFAULT_MINIMUM_STOPPED_REMAINDER_NANOS`, `new SoundEffectListener(journal, player, minimumStoppedRemainderNanos)`) 이상일 때만 그 재생을 멈추므로(`SoundPlayback.stop()`) 짧은 소리와 긴 소리의 끝부분은 끝까지 재생됩니다. `new StandardSoundEffects(valueTaker)`는 애니메이션이 소리를 낼 때 `SoundValueTaker`로 그 값을 잡아 두고(`takeValues(game, animated, sound)`, 그 틱의 게임을 시스템까지 읽습니다), 게임 자신의 `SoundEffects`는 `getValues(index)`로 값을 줍니다(기본값은 `null`)), `StandardMovementEffects(motionModel)`, `StandardWeaponEffects`(전투 시스템의 `fireWeapon(unit, mountIndex, target)`으로 지정한 마운트를 발사하며, 재사용 대기시간과 사거리를 확인함)입니다. 오버레이 같은 자식 비주얼은 게임 자신의 종류의 개체이며, 게임 자신의 명령어와 서비스를 가집니다. 게임은 자기 `AnimationService` 인터페이스를 선언하고, 구현을 `new AnimationServices.Builder().add(TorchEffects.class, torches)`에 등록하고, 자기 명령어에서 부르는 것으로 효과를 더합니다. 엔진 인터페이스는 바뀌지 않습니다. 게임 동작은 명령어 한도를 받지 않습니다: 갱신의 예산은 실행기가 가지며(`StandardAnimationSystem.Builder.setInstructionLimit`, `AnimationSystem.getInstructionLimit()`), 명령어가 시작한 중첩 갱신이 그 예산을 함께 씁니다.

**새 게임**: `GameSetup`(맵 `MapReference`, 슬롯, 컨트롤러 종류, 팀, 색, 진영을 가진 `PlayerSlot`, 시드. 플레이어별 테이블의 크기인 플레이어 수는 가장 큰 슬롯에 1을 더한 값이거나, 슬롯이 고정된 규칙이면 `setPlayerCount`로 정한 값), `Game.create(definition, setup)`. 게임은 맵을 찾고, 시스템을 만들어 붙이고, 초기화기(시작 자원, 사용 가능한 유닛)를 실행한 뒤 맵 배치기를 실행합니다: 맵의 콘텐츠 설정, 미리 놓인 유닛(자원을 담은 자원 컨테이너), 시작 위치마다 진영의 본진과 시작 유닛. 모두 유닛 수명 주기를 거칩니다. 데모: [`DemoGames`](../mods/demo/src/main/java/org/fogofwarlabs/sc4j/demo/game/DemoGames.java).

**명령**: `OrderType`은 `interruptible`, `queueable`(둘 다 기본값 `true`)과 `targetKind`(`OrderTargetKind`: `NONE`, `POINT`, `UNIT`, 기본값 `POINT_OR_UNIT`)를 가진 콘텐츠이고, 그 `OrderBehavior`(`MoveBehavior`, `AttackBehavior`, `GatherBehavior`, `BuildBehavior` 등)는 게임마다 등록합니다: `new StandardOrderSystem((game, behaviors) -> behaviors.register(move, new MoveBehavior(16)))`(도착 거리 16 월드 단위), 또는 규칙 집합이 등록합니다. 명령은 `OrderTarget`(`NONE`, `ofPoint`, `ofUnit`, `of(x, y, unit)`. 자주 쓰는 경로에는 재사용하는 `MutableOrderTarget`, 행동 안에서는 `OrderContext.getScratchTarget()`)을 겨눕니다. 대상은 건설 명령의 건물 타입 같은 콘텐츠 피연산자를 가질 수 있습니다(`of(x, y, unit, operand)`, `ofOperand`, `MutableOrderTarget.setOperand`, 읽기는 `getOperand()`나 `findOperand(UnitType.KIND)`. `IssueOrderCommandType`이 실어 나름). 표준 명령 시스템은 피연산자를 현재 명령과 예약된 명령마다 함께 보관하고, 행동은 `OrderSystem.findOrderOperand(unit)`로 읽습니다(보관하지 않는 시스템은 `null`). `OrderSystem.issue(request, unit, type, target, queued)`는 시스템의 `OrderValidator`(기본값 `StandardOrderValidator`: 대상 종류, 예약 가능, 중단 가능, `ISSUE_ORDER` 요구 조건)를 거쳐 `ActionVerdict`를 돌려주고, 남은 예약 명령이 없으면 예약 명령에는 미리 보기도 `QUEUE_FULL`을 돌려줍니다. 커맨드와 컴퓨터 플레이어는 먼저 소유자를 확인하는 `PlayerActions.issueOrder`로 이것을 씁니다. 행동이나 시스템은 유닛을 다음 명령으로 옮길 때 검사 없이 `assignOrder(unit, type, target)`를 쓰고, 검사 없이 명령을 예약할 때는 `assignOrder(unit, type, target, true)`를 씁니다. `checkAssignment(unit, type, target, queued)`는 명령을 주지 않고 같은 답을 줍니다(표준 시스템은 남은 예약 명령이 없으면 예약 명령에 `QUEUE_FULL`). 게임 자신의 명령 시스템은 `queued`가 있는 형태를 구현하고, 없는 형태는 그것을 부릅니다(없는 형태를 재정의하면 같은 결과를 줌). 검사 없이 준 명령을 거절하는 시스템은 `checkAssignment`도 재정의합니다. 게임은 `StandardRulesetSettings.Builder.addBehaviors`로 명령 타입과 행동을 더하고, `new StandardOrderSystem(registration, MyValidator::new)`로 자기 규칙을 검사합니다. 데모: [`DemoOrders`](../mods/demo/src/main/java/org/fogofwarlabs/sc4j/demo/order/DemoOrders.java).

**트리거**: `Trigger`는 플레이어, 자기 필드를 가진 `TriggerCondition`과 `TriggerAction` 객체, 반복 여부를 가집니다. 엔진 조건(`engine.trigger.condition`): `ConstantCondition`, `ElapsedTimeCondition`, `UnitCountCondition`(플레이어, 유닛 타입, 태그, `WorldRegion`의 `TriggerUnitFilter`. 영역을 주면 그 안에 유닛이 있는지 봅니다), `OpponentsDefeatedCondition`, `TimerCondition`, `ResourceAmountCondition`. 엔진 동작(`engine.trigger.action`): `OutcomeAction`(`GameOutcome`의 승리, 패배, 무승부. JSON `victory`, `defeat`, `draw`), `DisplayTextAction`, `SetTimerAction`, `WaitAction`, `RepeatTriggerAction`, `CreateUnitsAction`, `RemoveUnitsAction`, `GiveUnitsAction`(모두 `UnitLifecycle`로), `MoveRegionAction`, `SetRelationAction`(`PlayerRelations`). 조건은 `TriggerContext`를 읽습니다: 게임과 현재 플레이어, 그리고 기본값으로 `null`을 돌려주는 선택 서비스 `findTimers`(`TriggerTimers`), `findMessages`(`TriggerMessages`), `findRegions`(`TriggerRegions`, 아래)입니다. 게임 자신의 트리거 시스템은 `getGame`과 `getCurrentPlayer`만 구현하고, 엔진의 타이머와 메시지 조건과 동작(`requireTimers`, `requireMessages`)은 그 서비스가 없는 컨텍스트에서 실패합니다. 표준 트리거 시스템은 `setTimerCount`개의 표준 타이머(`StandardTriggerTimers`, 틱 단위)나 게임 자신의 `TriggerTimers`(`setTimers`, 예: 게임 자신의 메모리에 있고 그 메모리와 함께 해시와 스냅숏에 들어가는 타이머)를 쓰며, 간격은 `setInterval`입니다. 타이머는 게임 초 같은 자기 시간 단위로 셉니다: `countDown(ticks)`의 틱을 그 단위로 바꾸고, 그 단위의 경과 시간(`getElapsedTime(game)`, 기본은 게임 틱)을 주며 `ElapsedTimeCondition`이 그것을 비교합니다. `TimerCondition`과 `SetTimerAction`도 같은 단위를 씁니다. 대기는 게임의 대기 단위로 셉니다(`setWaitUnit`, 간격의 틱을 바꾸는 `TriggerWaitUnit`, 기본은 틱): 시스템은 갱신마다 모든 대기를 `TriggerContext.getWaitCountdown()`만큼 한 번 줄이고, `WaitAction`은 그 단위로 기다립니다. `TriggerWait.WITHOUT_EXPIRY` 대기는 게임이 끝낼 때까지 이어집니다. 트리거의 조건과 동작은 실행할 때마다 읽는 `TriggerRecords`입니다: 고정 목록(`addCondition`, `addAction`)이거나 게임이 실행 중에 바꾸는 기록(`Trigger.Builder.setRecords`)입니다. 플레이어별 트리거의 실행 상태(동작 실행 여부, 동작 인덱스, 대기, 반복, 완료)는 인터페이스인 `RunningTrigger`입니다. 표준 시스템은 동작이 실행 중이 아닐 때만 조건을 검사하므로(`isRunningActions()`), 동작이 끝나지 않은 트리거는 첫 동작에서도 조건 없이 그 동작에서 이어집니다: 표준 시스템은 해시와 스냅숏에 들어가는 `StandardRunningTrigger`를 만들거나, 게임 자신의 메모리에 있는 그 상태 위의 것을 만들고(`StandardTriggerSystem.Builder.setRunningTriggerFactory((trigger, triggerIndex, player) -> ...)`), 실행할 때마다 읽고 쓰므로 메모리 쓰기가 바로 반영됩니다. 트리거를 직접 순회하는 게임은 자기 실행 상태를 엔진 동작에 넘깁니다. 실행 상태의 대기는 `TriggerWait`(`getWait()`)입니다: `StandardRunningTrigger`에서는 자기 것이고, 게임 자신의 실행 상태에서는 플레이어의 모든 트리거처럼 트리거보다 넓은 소유자가 함께 쓰는 것일 수 있습니다. `canStartWait()`는 대기 동작이 지금 대기를 시작할 수 있는지 알려 주므로, 소유자의 대기는 다른 트리거의 대기 동작을 막고, 시스템은 함께 쓰는 대기를 한 번만 줄입니다(붙을 때 대기마다 동일성으로 한 번 받음). 게임 자신의 조건이나 동작은 인터페이스를 구현한 클래스이고, 맵 형식이 이름으로 만듭니다(`JsonTriggerTypes.createStandardBuilder().addCondition("switch", fields -> new SwitchCondition(fields.getInt("switch", 0)))`, `new JsonMapLoader(schema, types)`). 영역은 `WorldRegion`(기본값 `RectangleRegion`, 월드 단위)입니다. 영역은 맵의 일부이고 맵의 모든 게임이 함께 쓰므로 바뀌지 않습니다. 게임은 영역을 자기 상태에서 옮깁니다: 컨텍스트의 선택 서비스 `findRegions`(`TriggerRegions`: `resolve(region)`은 게임의 현재 경계를 가진 영역을 주고, `move(region, centerX, centerY)`는 중심을 한 점으로 옮기며, `addChangeListener`는 옮길 때마다, 그리고 영역을 옮긴 복원마다 `RegionChangeListener`로 알립니다). 표준 트리거 시스템은 `setMovableRegions`의 영역을 옮기거나(`StandardTriggerRegions`: 오프셋만큼 옮긴 영역의 모양, 해시와 스냅샷에 듦. 표준 규칙 집합은 맵의 위치를 넘기고, 모드 자신의 맵 형식은 `StandardRulesetSettings.Builder.setMapRegions`) 게임 자신의 `TriggerRegions`(`setRegions`)를 씁니다. `MoveRegionAction`은 `TriggerUnitFilter`가 고른 첫 유닛에 영역의 중심을 맞추고(JSON `move-location`), 엔진 조건과 동작은 실행마다 모든 영역을 `TriggerContext.resolveRegion`으로 읽으므로 옮긴 영역은 새 자리에서 유닛을 고르고 만듭니다.

**커맨드**: 플레이어의 모든 행동은 고정 id를 가진 `CommandType`들의 `CommandRegistry`에 속한 커맨드입니다(`StandardCommands`가 엔진의 것을 id 0부터 8에 둡니다: `IssueOrderCommandType`, `TrainUnitCommandType`, `ConstructBuildingCommandType`, `CancelProductionCommandType`, `SetRallyPointCommandType`, `ResearchTechCommandType`, `ResearchUpgradeCommandType`, `CancelResearchCommandType`, `SurrenderCommandType`, 자기 타입. 엔진의 것은 플레이어 행동으로 동작합니다). `CommandSink`로 보내고, 게임의 `Simulation`이 `TickInputs`에서 받아 틱 단계 전에 적용합니다. 커맨드는 유닛을 `EntityRef`로 가리키고(`EntityPool.createRef`, `resolve`: 해제되거나 다시 쓰인 슬롯의 참조는 아무것도 가리키지 않음. 커맨드, 열, 해시, 스냅숏은 이를 64비트 값 하나로 담음), 콘텐츠는 정의 안의 인덱스로 가리킵니다. 리플레이와 네트워크 턴이 이를 담으므로 id나 인코딩은 새 모드 버전에서만 바꿉니다. 받거나 기록된 커맨드는 어떤 틱보다 먼저 디코딩됩니다(`CommandRegistry.readCommand`). `read`는 잘못된 페이로드를 `IOException`으로 거부하고 세션은 그 턴을 거부하므로 실행되지 않습니다. `execute`는 형식은 맞지만 게임에 더 없는 것을 가리키는 커맨드를 무시하며, `execute`에서 예외를 던지는 커맨드는 게임을 실패시킵니다.

**자기만의 메커니즘**의 연결 지점:

- 업그레이드나 효과로 바뀌는 값: 엔진 스탯 다음에 등록한 대상 종류의 `Stat<S>`(`ContentRegistry.register(new Stat<>(ContentId.of("my-mod", "..."), UnitType.KIND))`)과 `StatModifier`(`ContentRegistry.addModifier`, 예: `new UpgradeLevelModifier<>(armorUpgrade, 1, soldier)`). 수정자는 `StatQuery`(플레이어, 대상, 유닛 타입, 유닛)를 읽습니다. 콘텐츠의 `ContentRules`(`ContentDefinition.getRules()`)이 수정자와 피해 층을 가지며, 시스템이 이를 적용합니다(`rules.apply(stat, query, value)`). `StatQuery`는 게임도 가집니다(`query.getGame()`으로 시스템 같은 게임 상태를 읽음). 무기와 상관없는 유닛 타입의 무기 계수처럼 대상이 없는 질의도 있습니다(`set(player, null, unitType, unit)`). 모든 대상의 수정자는 적용되고, 대상을 나열한 수정자는 적용되지 않습니다. 모드의 수정자는 대상을 `findSubject()`로 읽고 대상 없는 질의에 적용할지 정합니다. 그런 질의에서 `getSubject()`는 예외를 던집니다.
- 요구 조건: `RequirementAction<T>`는 타입의 콘텐츠 종류와 선택적 기본 조건을 가진 열린 키입니다(엔진은 `BUILD_UNIT`, `RESEARCH_UPGRADE`, `RESEARCH_TECH`, `USE_TECH`, `ISSUE_ORDER`를 선언). `RequirementCondition`은 `RequirementContext`(플레이어, 행동 유닛, 타입, 콘텐츠)를 검사합니다. `DeclarativeRequirements.Builder.require(action, type, Requirement.allOf(...))`.
- 타입별, 플레이어별 값: 종류에 추가한 `TypeProperty`(`ContentRegistry.addProperty`, `addPlayerProperty`), 또는 모드 자신의 종류 전체(`addKind`). 유닛별 값: 모드 시스템이 `Unit.KIND`에 선언하는 열(`engine.column` 패키지, 참조는 `EntityRefColumn`), 또는 `setEntityFactory`로 정한 자기 `Unit` 하위 클래스의 필드. 열과 시스템을 갖춘 모드 자신의 개체 종류 전체(`addEntityKind`). 시스템은 사용 중인 슬롯을 할당 순서로 `EntityPool.getFirstUsed`/`getNextUsed`로 읽습니다.
- 체력보다 먼저 피해를 받는 층(보호막, 장갑판): `ContentRegistry.addDamageLayer`로 유닛 타입마다 추가하는 `DamageLayer`. 모든 게임이 공유하며 호출마다 게임을 받습니다. 표준 전투 시스템은 체인 순서대로 층에 묻고, HUD는 층마다 막대를 보여 줍니다.
- 지형 종류: 모드의 `MovementLayer`(`content.register(naval)`, `MovementLayerProperties.PATHING`, `COLLISION`). 그 유닛은 맵이 범례에서 정한 보행 셀을 지납니다(`"passable": ["my-mod:naval"]`). 경로 탐색은 경로가 있는 층마다 여유 거리를 따로 두므로 해상 유닛은 물 위로만 갑니다.
- 이동: `MotionModel`과 `MotionState`(종류의 이동 열, `MotionState.declareColumns`) 위의 자기 코드, 예정된 `MotionStep`을 옮길 수 있는 같은 상태 위의 자기 알고리즘, 또는 자기 이동 시스템.

## 7. 빌드와 jar

### 7.1 모드 자체의 빌드

모드 플러그인 `org.fogofwarlabs.sc4j.mod`는 엔진과 같은 버전으로 Maven Central에 있습니다. `settings.gradle`:

```groovy
pluginManagement {
    repositories {
        mavenCentral()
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
    id 'org.fogofwarlabs.sc4j.mod' version '<sc4j version>'
}
```

모드 id는 `src/main/resources/sc4j-mod.json`의 `id`이고, 모드 버전은 프로젝트 버전(`gradle.properties`나 `build.gradle`의 `version`)입니다. 매니페스트나 `id`가 없으면 빌드가 실패합니다.

| 태스크나 설정 | 효과 |
|---|---|
| 컴파일 | 모드의 모든 소스 세트(빌드의 어느 프로젝트에 있든)를 플러그인 버전의 SC4J 모드 API, 곧 런타임이 제공하는 엔진 모듈 대상으로 컴파일. jar에는 넣지 않음 |
| `processResources` | `sc4j-mod.json`에 `version`과 `engine`을 씀(3장) |
| `jar` | `build/libs/<id>.jar`, 재현 가능(시간 기록 없음, 고정 순서, 중복이면 실패), `META-INF/`에 `LICENSE`와 `NOTICE`. `sc4j-mod.json`이 다른 id, 다른 버전, 없는 진입 클래스를 가리키면 실패 |
| `run` | 플러그인 버전의 엔진 런타임에서 설치본의 사용자 데이터(없으면 `build/sc4j-run`)로 실행. `--args='--task simulate'`, `--debug-jvm` |
| `installMod` | jar를 `<install>/mods/`에 복사(Gradle 속성 `sc4j.install`) |
| `sc4jMod` | `id`(선택, 매니페스트 `id`와 같아야 함. 빌드 태스크가 매니페스트를 쓰면 필요), `sourceSets`(jar에 더 넣을 소스 세트), `install`, `licenses`(`META-INF/`의 파일) |

목록 리더 `sc4j-catalog`는 공개된 정보를 읽습니다. SC4J 릴리즈(`ReleaseCheck`, `catalog.github`, 태그는 `sc4j-base`의 `SemanticVersion`으로 읽음)와 모드 목록(`catalog.mods`)입니다. `ReleaseCheck.read(new ReleaseClient(ReleaseClient.GITHUB_API), ReleaseCheck.DEFAULT_REPOSITORY, Sc4jVersion.CURRENT)`은 네트워크로 최신 SC4J 릴리즈를 읽으므로 프레임 스레드 밖에서 호출합니다.

태스크는 그룹 `sc4j`에 있고, `tasks.named('jar') { from(...) }`로 파일을 더 넣습니다. 실행에 필요한 라이브러리는 런타임의 `lib/`에 없으면(LWJGL, FFmpeg 등은 있음) jar에 넣으며, 먼저 라이선스를 확인합니다(18장).

### 7.2 이 저장소 안의 모드

데모는 같은 플러그인을 씁니다([`mods/demo/build.gradle`](../mods/demo/build.gradle)). 저장소 안에서는 엔진 의존성이 엔진 프로젝트이고 설치본은 `build/dev-install/`입니다. 검사: `checkDemoNames`(다른 게임 이름 없음), `determinismCheck`(12장). 테스트는 jar를 실행하고(`DemoModTest`) 클라이언트를 화면 밖에서 실행합니다(`DemoClientScenario`).

## 8. 맵과 첫 실행 콘텐츠

**맵 모델**: `MapModel`은 맵 이름, 격자 토폴로지(`getTopology()`, 지형의 타일 격자), 지형, 시작 위치, 미리 놓인 유닛, 콘텐츠 설정, 형식이 있는 확장(`MapDataKey<T>`: `map.get(StandardMapData.KEY)`. 모드는 자기 맵 데이터를 자기 키로 둠)을 가집니다. 미리 놓인 자원 보관 유닛은 종류와 양을 가지며, 바닥난 것은 양이 `0`입니다(`new PreplacedUnit(type, slot, x, y, kind, 0)`). 종류가 없는 것은 게임의 채집 시스템이 그 타입에 주는 것을 가집니다. 읽은 맵은 그 맵의 모든 게임이 함께 쓰며 바뀌지 않습니다.

**격자**: `GridTopology`는 월드 평면 위에 셀을 놓습니다: `SquareGridTopology`(정사각형 셀) 또는 `IsometricGridTopology`(마름모 셀, 예: 64 x 32 월드 단위). 월드 위치의 셀, 셀 중심과 꼭짓점, 이웃, 셀의 고리(`getRingColumn`, `getRingCount(worldDistance)`)를 줍니다. `CellRange`는 월드 사각형 아래의 셀을 찾습니다. 시뮬레이션의 위치는 모두 월드 단위이고 셀 변환은 모두 토폴로지를 거치므로, 정사각형 맵과 아이소메트릭 맵이 같은 시스템으로 돌아갑니다.

**지형**: `TerrainGrid`는 타일 격자와 같은 월드 평면의 더 촘촘한 보행 격자(`subdivide(walkDivisions)`), 그 위의 층(`TerrainLayer`)을 가집니다: 타일마다 건설 가능 여부, 보행 셀마다 고도(높은 층은 낮은 층에서 보이지 않음), 맵이 정한 `MovementLayer`마다 보행 셀의 통과 가능 여부(지상은 땅, 해상은 물). 경로가 없는 층(공중)은 지형을 무시합니다. 맵 모델을 만들면 지형이 봉인되고, 게임은 실행 중에 자기 사본을 바꿉니다(`Game.getTerrain()`, `GameTerrain.setBuildable`/`setPassable`/`setElevation`, 해시와 스냅샷에 포함). 모든 시스템은 그 사본을 읽습니다. 맵은 중립 슬롯을 정하고(`MapModel.Builder.addNeutralSlot`, `getNeutralSlots()`), 설정은 그 슬롯에 중립 플레이어를 둡니다. 층에는 키(`TerrainLayerKey`: 격자와 최댓값)가 있습니다. 엔진 층은 `BUILDABILITY`, `ELEVATION`, `TILE`(셀이 보여 주는 타일. 게임이 지도의 모습을 바꿈. 엔진 맵 형식은 행의 타일 코드로 채움)과 이동 층마다의 통행 가능 여부이고, 모드는 자기 층을 더합니다(`GameDefinition.Builder.addTerrainLayer`, 예: 점막). 게임은 셀 하나, 사각형, 셀 집합, 층 전체를 바꿉니다(`set`, `fill`, `setCells`, `fillLayer`). `TerrainChangeListener`(게임의 시스템, 또는 표현 쪽의 `addListener`)는 바뀐 층과 셀 사각형을 듣습니다. 표준 경로 탐색(보행 여유 거리)과 시야는 들은 사각형만 다시 계산합니다. 해시와 스냅샷은 바뀐 256셀 청크만 다루므로 복원 비용은 바뀐 만큼입니다. 층은 게임이 주는 저장소에 있을 수 있습니다(`GameDefinition.Builder.setTerrainStorage(key, (context, grid) -> storage)`, `read(cell)`/`write(cell, value)`를 가진 `TerrainStorage`, 예: 게임 자신의 코드도 쓰는 게임 메모리). 층은 그 저장소를 읽고 쓰므로 낡지 않습니다. 엔진 층은 모든 맵에서 키가 같으므로 게임이 자기 저장소에 둘 수 있습니다: `TerrainLayerKey.ELEVATION`과 이동 층의 통행 가능성 `TerrainLayerKey.ofPassability(layer)`(이동 층 콘텐츠 id마다 키 하나, 그 이동 층이 있는 모든 맵에 적용). 게임은 자기 코드의 쓰기를 알리고(`GameTerrain.reportChange(key, firstColumn, firstRow, lastColumn, lastRow)`) 리스너, 해시, 스냅샷이 그것을 다룹니다. 게임 자신의 상태인 저장소(`isGameState()`)는 지형의 해시와 스냅샷에서 빠집니다. 클라이언트는 게임의 지형(`GameView.getTerrain()`)을 그립니다: `TilesetLayer`는 `TILE` 코드의 그림을, `TerrainLayer`는 고도와 지상 통행 가능 여부의 색(`TerrainColors.getColorLayers`)을 그리며, 둘 다 첫 읽기부터 지형을 듣고 들은 사각형의 타일을 다시 계산하는 `TerrainTileCache`를 거칩니다(보행 셀 사각형은 그 셀을 담은 타일을 표시함). 그래서 게임 중의 변경이 다음 프레임에 보입니다.

**맵 형식**: JSON 파일 하나(`"format": "sc4j-map"`, 버전 1): 이름, 타일셋, `grid`(`shape` `square` 또는 `isometric`, `cellWidth`, `cellHeight`, `columns`, `rows`, `walkDivisions`), 범례(`passable` 이동 층, `buildable`, `elevation`)가 있는 한 글자 코드 행의 지형, 중립 슬롯, 시작 위치, 유닛, 자원 컨테이너, 로케이션, 승리 규칙, 트리거(조건과 동작 종류는 이름으로). 필드: [`JsonMapLoader`](../sc4j-engine-sim/src/main/java/org/fogofwarlabs/sc4j/engine/map/format/json/JsonMapLoader.java)의 Javadoc. 맵은 유닛 타입과 자원 종류를 콘텐츠 id로 부릅니다(`"type": "my-mod:gold-mine"`). 맵은 테이블 초기값도 바꿀 수 있습니다: `content`(종류, 타입 id, 속성 이름, 값)와 `playerContent`(슬롯별). `new JsonMapLoader(schema)`(만든 `ContentDefinition`, 또는 타입을 등록한 뒤의 모드 `ContentRegistry`)로 읽어 `MapCatalog`에 두고(맵마다 `MapReference`: 이름과 다이제스트) 정의의 맵으로 정합니다(`setMaps(catalog)`). 승리 규칙과 트리거는 표준 규칙 집합의 트리거 시스템에서 실행됩니다(또는 맵의 `StandardMapData`로 `new StandardTriggerSystem.Builder().addTriggers(data.getTriggers()).build()`, 팩토리에서 `context.findMap()`). 승리 규칙이 처음입니다. 맵은 로더의 `JsonTriggerTypes`에서 종류 이름으로 트리거 객체를 만듭니다(`JsonTriggerTypes.STANDARD`에 종류와 필드가 있습니다). `create-units` 동작은 `unitType`과 `location`을, `move-location` 동작은 `destination`과 중심을 맞출 유닛의 유닛 필터를, `set-relation` 동작은 `otherPlayer`와 `relation`(`ally`, `neutral`, `enemy`)을 씁니다.

**투영**: 클라이언트는 월드 평면을 `SquareProjection`(그대로. 아이소메트릭 맵의 마름모는 마름모로 보임)이나 `IsometricProjection`(정사각형 맵을 마름모로 돌림. 셀 크기는 맵 토폴로지의 셀 너비)으로 보이고, 셀 윤곽은 토폴로지의 꼭짓점으로 그립니다(데모: [`DemoWorldUtils`](../mods/demo/src/main/java/org/fogofwarlabs/sc4j/demo/client/DemoWorldUtils.java)).

**첫 실행 콘텐츠**: 새 설치본의 저장 폴더는 비어 있습니다. 맵을 저장 폴더에 두는 모드는 `<id>/seed/` 아래에 맵을 담고, `load`에서 목록의 파일을 **같은 경로의 파일이 없을 때만** 복사합니다.

```java
for (String file : List.of("maps/first-field.json")) {
    Path target = context.getFiles().resolve(file);

    if (Files.exists(target)) {
        continue;
    }

    try (InputStream input = MyMod.class.getClassLoader().getResourceAsStream("my-mod/seed/" + file)) {
        if (input == null) {
            throw new IOException("The mod jar has no seed file " + file);
        }

        Files.createDirectories(target.getParent());
        Files.copy(input, target);
    }
}
```

바꾼 맵은 덮어쓰지 않고, 지운 맵은 다시 생깁니다. 그 뒤 `maps/`의 모든 `*.json`을 파일 이름 순서로 읽고, 올바르지 않은 맵은 경고와 함께 뺍니다. 새 맵은 고유한 `name`으로 `src/main/resources/<id>/seed/maps/`에 두고 목록에 넣습니다(`"maps/second-field.json"`). 시드를 바꿔도 이미 있는 복사본은 바뀌지 않으므로, 지우거나 다른 `--storage`로 실행합니다. 데모는 맵을 jar에서 읽고([`DemoMaps`](../mods/demo/src/main/java/org/fogofwarlabs/sc4j/demo/map/DemoMaps.java)) 받은 맵을 그 옆에 둡니다.

## 9. 헤드리스 태스크

런타임의 `--task <name>`은 `HeadlessTask`를 실행합니다(창, 오디오, 입력 없음): `getName()`, `run(ModRun, LaunchRequest)`. 태스크의 인자는 `--` 뒤의 모드 인자입니다(`TaskArguments`가 읽고 모르는 인자는 거부합니다). `ModRun`은 실행이 받는 것으로 컨텍스트, 정체성, 게임 정의, 게임(`findGames()`, `findPlaybackGames()`), 리소스 제공자, 형식, 옵션, 서비스(`getServices().findBeaconLink()`)를 줍니다. `LaunchRequest`는 시작할 것으로 태스크(`getTask()`), 요청된 리플레이(`getReplay()`: 파일과 그 파일의 모드 형식을 가진 `ReplayRequest`)나 참가할 게임(`getJoin()`: 주소 `host:port`나 Beacon.Link 방 `beaconlink:<room id>`인 `JoinTarget`), 클라이언트의 실행 옵션 값(`getOptions()`)을 줍니다. 모드는 `ModRegistration.registerLaunchOptions(SettingsSchema)`로 클라이언트의 실행 옵션을 선언합니다(스크린샷 파일이나 프레임 수 같은 타입이 있는 설정). 클라이언트 실행은 `--` 뒤의 모드 인자를 그 옵션으로 읽고(`--<key> <value>`, `boolean` 옵션은 플래그, 목록 옵션은 원소마다 한 번, `PairSetting`과 `DecimalPairSetting`은 `--window 640x480` 같은 텍스트. `SettingArgumentsUtils.parse`, `toArguments`. 위치 인자는 없습니다). `registerLaunchOptions(schema, aliases)`는 `-`로 시작해 옵션을 대신하는 짧은 이름이나 다른 이름인 별칭을 더합니다(`Map.of("-h", "help")`, `SettingArgumentsUtils.checkAliases`로 검사). 런타임은 `ModHost.readLaunchOptions`로 인자를 검사하고(모르는 옵션이나 잘못된 값이면 종료 코드 2로 끝납니다) 실행 요청이 값을 가집니다. 실행 옵션이 없는 모드는 `ModContext.getArguments()`를 직접 읽습니다.

게임을 등록한 모드(`registerGames(definition -> new MyGames(...))`, `ModGames`: 맵, 컴퓨터 플레이어 게임의 설정, 설정의 게임, 게임의 끝과 결과, 설정 코덱, 커맨드, 로비 맵)는 엔진 기본 태스크(`engine.mod.task`)를 가집니다. 같은 이름의 자체 태스크는 기본 태스크를 대신합니다. 맵, 로비, 네트워크 게임이 자기 것인 모드는 재생에 필요한 것만 등록하고(`registerPlaybackGames(definition -> setup -> ...)`, `ModPlaybackGames`: 설정의 게임) `play-replay`만 가집니다.

| 태스크 | 인자 | 하는 일 |
|---|---|---|
| `simulate` | `--map`, `--seed`, `--ticks`, `--tick-hashes <file>`, `--outcome <file>`, `--record <file>` | 끝나거나 틱 수에 이를 때까지 컴퓨터 플레이어 게임 |
| `play-replay` | 런타임 `--replay`, `--tick-hashes`, `--outcome` | 리플레이를 그 형식으로 읽어(`readPlayback`) 리플레이가 만든 앞으로만 가는 재생기(`createPlayer(games, ReplayPlayer.FORWARD_ONLY)`)로 재생하고 체크포인트가 다르면 실패 |
| `network-test` | `--map`, `--seed`, `--ticks`, `--rollback`, `--tick-hashes` | 한 프로세스에서 루프백 LAN 네트워크 둘로 호스트(`LobbyHost`)와 손님(`LobbyGuest`)을 `NetworkGame` 둘로 실행(`NetworkTestTask.play`는 어떤 `GameNetwork`든), 해시가 다르면 실패 |

데모: [`DemoNetworkTask`](../mods/demo/src/main/java/org/fogofwarlabs/sc4j/demo/DemoNetworkTask.java)(`network-game`). `--host`와 런타임의 `--join`, 그리고 `--seed <host:port>`와 함께 `--beaconlink-host`, `--beaconlink-join`은 런타임 둘의 데모 네트워크 게임을 진행합니다.

## 10. 클라이언트 화면

엔진의 `ClientShell`은 엔진 설정의 크기와 디스플레이 모드로 클라이언트 플랫폼에서 창, 오디오, 입력을 열고, 모드의 `ClientFactory`로 첫 씬을 만들어 `SceneClient`(`getRun()`, `getLaunchRequest()`, `getPlatform()`, `getDisplay()`, `Canvas`, `AudioMixer`, 커서 표면) 위에서 프레임을 실행합니다. 믹서의 마스터 게인은 사운드 볼륨에 씬이 정하는 페이드를 곱한 값이므로(`setAudioFade(fade)`, `0`부터 `1`, 기본 `1`, 씬이 바뀌어도 유지) 씬은 설정을 바꾸지 않고 소리를 줄였다 키웁니다(예: 창이 뒤에 있는 동안 `MasterFade`의 계수). 모드 자신의 버스는 모드가 선언한 볼륨 설정(퍼센트의 `integer`)을 따르며(`client.bindVolume(bus, SettingKey.of("voiceVolume", Integer.class))`, `unbindVolume(bus)`) 즉시, 그리고 설정이 바뀔 때마다 적용됩니다. 버스는 실행의 게임 내 옵션 같은 다른 값 집합의 볼륨도 따르며, 꺼져 있는 동안 버스를 무음으로 만드는 켜기/끄기 스위치 설정을 함께 둘 수 있습니다(`client.bindVolume(bus, new SettingVolume(run.getOptions(), volumeKey, enabledKey))`. 어떤 `VolumeSource`든 됩니다. `SettingVolume`은 스위치가 꺼져 있으면 `0`, 아니면 볼륨의 퍼센트를, 값이 없으면 최대를 줍니다). 클라이언트는 닫힐 때 볼륨 따르기를 멈춥니다. `ClientDisplay`는 창(`getWindow()`)을 주고 디스플레이 모드, 창 모드 크기, 수직 동기화, 메뉴와 게임의 프레임 제한을 바꿉니다(`setDisplayMode`, `setWindowSize`, `setVsync`, `setFrameLimit(FrameContext, limit)`). 이것들과 인터페이스 크기, 볼륨, 더블 클릭 간격은 엔진 설정이며 바뀌는 즉시 적용됩니다. 적용되는 프레임 제한은 현재 씬의 `getFrameContext()`(기본 `MENU`, 게임과 리플레이 씬은 `GAME`)의 것입니다. 씬은 저장된 설정을 바꾸지 않고 한동안 수직 동기화와 프레임 제한을 덮어씁니다(`setVsyncOverride`, `setFrameLimitOverride`. `null`이면 해제. `getAppliedVsync`, `getAppliedFrameLimit`). 자기 렌더 패스로 그리는 씬은 `findFrameRenderer()`에서 `FrameRenderer`를 반환합니다. 렌더러는 캔버스 그리기 전에 창의 대상(`client.getGraphicsDevice()`)에 그리고, 클라이언트는 그 아래에 배경을 그리지 않습니다. 한 프레임보다 오래 읽는 씬은 단계 사이에 `client.presentFrame()`을 호출해 진행을 보입니다. 자기 그리기 조절이 있는 씬은 업데이트에서 `client.skipFrame()`을 호출합니다. 그 프레임은 그리지도 표시하지도 기다리지도 않고, 다음 프레임이 창 이벤트를 처리하고 바로 실행됩니다(마지막 프레임은 항상 그립니다). 창 입력은 `client.getDoublePresses()`로 누름을 짝짓고 `client.readInputTime()`으로 시각을 찍습니다(`setInputClock`으로 플랫폼의 틱 시계 같은 다른 시계를 정합니다). 클라이언트 전역 입력 처리기(`client.addInputHandler(handler)`, `removeInputHandler`, `InputHandler`)는 모든 입력 이벤트를 레이어와 장면보다 먼저, 추가된 순서대로, 포인터는 논리 단위로 봅니다: `true`를 돌려주는 처리기는 이벤트를 가져가 그 경로를 끝내고(뒤의 처리기, 레이어, 레이어의 드래그, 장면 모두 보지 못함), `false`를 돌려주는 처리기는 포인터와 버튼 상태, 클라이언트 전역 단축키, 게임이 기록하는 키 상태처럼 입력을 따르기만 합니다. 처리기는 제거될 때까지 장면이 바뀌어도 남습니다. 화면은 `ClientScene`(`open`, `update`, `draw`, `handleInput`, `close`)이며, `client.getScenes().replace(...)`(`SceneSwitcher`)로 바꾸고, 팝업, 대화상자, 오버레이는 `client.getLayers()`(`UiLayerStack`)에 올리고, `client.requestQuit()`로 끝냅니다. 씬은 `client.getScenes().cover(scene)`로 현재 씬을 잠시 덮고(예: 로딩 화면) `uncover()`로 걷어냅니다: 덮는 씬이 현재 씬이 되어 갱신되고 그려지고 입력을 받으며 프레임 컨텍스트, 렌더러, 텍스트 입력 질의에 답하고, 덮인 씬은 실행 중인 포인터 드래그와 함께 열린 채 남으며(`getCoveredScene()`), 그동안의 전환(`switchTo`, `replace`, `clearPendingScene`)은 덮인 씬을 바꾸고, 그 씬은 `uncover()` 뒤 다시 현재 씬이 됩니다. 입력을 넘기는 덮는 씬은 이벤트를 `getCoveredScene().handleInput(event)`로 넘깁니다. 게임은 있고 클라이언트가 없는 모드는 엔진 기본 클라이언트(`StandardClientFactory`, `engine.app.scene`)를 받습니다: `ClientLook`의 모양으로 그리는 메인 메뉴, 스커미시 설정, 게임, 리플레이, 옵션 씬과 세션 명령 `/speed`, `/pause`, `/resume`, `/leave`(`SessionCommands`). 리플레이는 첫 리플레이 형식으로 기록하고, 재생할 수 있는 리플레이 형식이면 무엇이든 재생합니다.

**인터페이스(UI 툴킷)**:

- 툴킷은 먼저 코드로 만듭니다. 위젯 기반은 하나입니다: `Widget`(id, 이름, 경계, 표시, 사용 가능, 호버, 누름, 포커스, 텍스트, 정렬, 단축키, 기본과 취소 표시)과 `Layout`(`GridLayout`, `LinearLayout`, 또는 자체 경계)을 가진 `Container`. 컨트롤: `Panel`, `Label`, `Button`(누를 때 실행, 선택, 고정, 사용 불가 표시, 아이콘), `CheckBox`, `ListBox`, `ComboBox`, `TextInput`, `ScrollBar`. `ui.model`의 모델 위에서 동작합니다. 위젯에는 이 코드 API만 있으며 대화상자 파일을 모릅니다.
- `UiLayer`는 위젯 트리의 뿌리입니다(대화상자, 팝업, HUD): 포인터, 포커스, Tab, Enter, Escape, 단축키. 배치는 `FIXED`, `CENTERED`, `FILL`. `UiLayerStack`은 겹침과 모달의 유일한 자리이고 드래그의 `PointerCapture`를 가집니다. 모달 레이어는 모든 입력을 받고, 클라이언트는 레이어를 씬 위에 그리고 입력을 먼저 레이어에 보냅니다. 레이어는 자기 좌표 공간에 있을 수 있습니다(`layer.setSpace(space)`. 씬의 렌더러가 창에 늘려 그리는 고정 크기 합성 대상의 `ScaledUiSpace` 같은 `UiSpace`, `setPlacement(left, top, scaleX, scaleY)`). 스택은 그 레이어를 공간 크기에 배치하고 포인터를 공간 좌표로 바꾸며 순서와 모달을 유지하고, 씬의 렌더러는 `client.getLayers().draw(canvas, space)`로 자기 대상에 그립니다. 레이어 입력을 자기 절차로 돌리는 게임은 `UiLayer`를 확장해 `handleInput(event)`(와 아래의 `handleHeldMove(event)`)를 재정의합니다. 스택은 라우팅이 그 레이어에 주는 이벤트를 레이어 공간의 포인터로 넘기고, 레이어는 protected `pressAt(x, y)`, `press(widget, x, y)`, `drag(x, y)`, `release(x, y)`로 자기 위젯을 직접 누르고 끌고 뗍니다. `cancelPress()`는 어디서든 누르기를 끝냅니다. 왼쪽 누르기는 포인터 아래에 보이는 위젯 가운데 단단하거나(`isSolid()`) 활성 상태로 누르기를 받는 맨 위의 위젯에, 그 위젯이 활성 상태이고 누르기를 받을 때 갑니다(`findWidgetAt(x, y)`. 열린 목록이 먼저). 그래서 단단한 위젯은 비활성이거나 누르기를 받지 않아도 그 아래 위젯에 누르기가 가지 않게 합니다. 쥔 누르기는 언제나 그 위젯에서 끝납니다: 떼기는 어디에 있든 그 위젯에 닿고(`onReleased(x, y, inside)`. `inside`는 그 자리의 누르기가 그 위젯에 갈 때이며, 위젯이 아직 누르기를 쥔 동안 판정함), 위젯 위의 떼기만 위젯을 활성화합니다. 레이어가 떼기 없이 누르기를 놓으면(`cancelPress()`, 떼기를 놓친 뒤 그 레이어의 새 누르기나 스택의 다른 곳에 온 왼쪽 누르기, 위젯을 숨기거나 빼기, 레이어가 스택을 떠나기, HUD 닫기) 위젯은 취소를 듣습니다(`onPressCanceled()`). 레이어는 `findHoverAt(x, y)`가 찾는 위젯을 호버하고(기본은 누르기가 갈 위젯, 게임의 레이어는 비활성 위젯도 호버할 수 있음), `setHoveringWhilePressed(true)`이면 누른 채로 있는 동안에도 호버가 포인터를 따라갑니다. 레이어가 누르기를 쥐고 있는 동안 포인터 이동이 갈 곳은 그 레이어의 이동 규칙이 정합니다(`setMoveRouting`): `PRESS_HOLDER`(기본)는 누르기를 쥔 레이어에 이동을 주고, `HOVER_UNDER_POINTER`는 누르기와 드래그, 떼기를 쥔 레이어에 두면서 호버는 포인터 아래 레이어로 이어 갑니다. 쥔 레이어는 이 이동을 `handleHeldMove(event)`로 받고, 자기 입력 절차를 가진 레이어는 이를 재정의합니다.
- 텍스트 입력과 파일 놓기는 `SceneClient`를 거쳐 씬에 닿으므로 게임은 호스트 창을 건드리지 않습니다. 클라이언트는 창의 입력기(IME) 조합을 받아 키처럼 보냅니다: 텍스트를 받는 맨 위 레이어(`UiLayer.isTakingText()`: 포커스된 위젯이 텍스트 입력, `Widget.isTextInput()`)로, 없으면 텍스트를 받는 씬(`ClientScene.isTakingText()`)으로 보냅니다. 입력기는 그중 하나가 텍스트를 받는 동안만 켜고, 아무도 보여 주지 않는 조합은 취소합니다. 이벤트는 `COMPOSITION_CHANGED`(`getComposition()`: 조합 중인 텍스트와 그 커서), `COMPOSITION_COMMITTED`(`getText()`), `COMPOSITION_CANCELED`이며, 위젯은 `handleCompositionChanged`, `handleCompositionCommitted`, `handleCompositionCanceled`에서 받습니다. `TextInput`과 `Console`은 조합을 커서 위치에 보여 주고 확정된 텍스트를 넣습니다. 파일 놓기(`FILES_DROPPED`, `getFiles()`, 포인터 위치)는 누르기가 가는 곳으로 갑니다: 포인터 아래 위젯(`handleFilesDropped(files)`), 없으면 씬. 키 이벤트는 플레이어의 키보드 배열에서 그 키가 치는 문자를 가집니다(`getKeyCharacter()`). 테스트는 헤드리스 창의 `HeadlessTextInputMethod`(`compose`, `commit`, `cancel`)로 조합을 만듭니다.
- 동작: 레이어마다 `LayerController`(`layer.getController()`)가 있고, 코드로 만든 레이어와 파일로 만든 레이어에서 같습니다. `bind(widget)`, `bind(id)`, `bind(name)`(타입 지정: `bind(id, ComboBox.class)`), `bindAll()`은 `onActivated`, `onChanged`(사용자가 바꾼 값: 체크 상자, 목록, 콤보 상자, 스크롤 막대, 텍스트 입력), `onHovered` 처리기를 가진 바인딩을 돌려줍니다. `onCancelled`는 취소 위젯이 없을 때의 Escape를 받습니다. `get(id, Button.class)`와 `get(name, Button.class)`가 타입이 정해진 위젯을 줍니다. 위젯 바인딩은 위젯이 레이어를 떠나면 끝납니다. `replaceWidget`은 바뀌는 트리가 떠나고 대체 위젯의 트리가 들어오는 것입니다. 바뀌는 트리의 위젯 바인딩은 끝나고, id와 이름 바인딩은 대체 위젯에 유지됩니다. 위젯은 레이어에 들어가고 떠날 때 이를 듣습니다(`onAttached(layer)`는 부모 먼저, `onDetached(layer)`는 자식 먼저). 자기 처리기를 묶는 위젯은 `onAttached`에서 묶으므로 다시 올려질 때마다 전처럼 동작합니다.
- 옵션 폼: `SettingsForm`(`manifest.settings.form`)은 런처의 실행 전 폼과 게임 내 옵션이 함께 쓰는 설정 스키마의 헤드리스 폼 모델입니다. 설정마다 검증된 `FormField` 하나를 두며, 저장된 값이나 타입이 있는 값으로 만들고(`SettingsForm.create(values)`, 일부 설정만이면 `create(values, keys)`), `applyTo(values)`로 바뀐 설정만 되돌려 넣습니다. `SettingsFormPanel`(`engine.app.form`)은 이를 툴킷으로 보여 줍니다. 설정마다 라벨과 `FieldViewRegistry`의 뷰가 있는 행(`createStandard()`: 텍스트 타입 설정은 텍스트 입력, 체크 박스, 옵션 콤보 박스, 입력이 있는 목록, 키 바인딩마다 한 행. 게임 자신의 뷰는 `register(type 또는 key, factory)`, `findView(key)`)과 문제 행입니다. 뷰는 패널이 레이어에 들어갈 때 묶이고 편집마다 필드에 넘기며, `readValue()`는 위젯이 보여 주는 값을 읽습니다. `ChoiceFieldView.ofValues`는 제시한 값을 대화상자 파일의 콤보 박스에 보여 줍니다. 자기 위젯을 가진 대화상자는 폼을 `SettingsFormBinding`에 둡니다. `attachChoice(controller, box, key, values, names)`는 필드를 대화상자의 콤보 박스에 보여 주고, `apply(values)`는 모든 뷰를 읽고 폼을 적용합니다. 데모와 기본 옵션 팝업이 이를 씁니다.
- 코드로 만들기: `UiLayer layer = new UiLayer("menu", theme, false)`, 위젯을 `setBounds`, `setId`/`setName`, `setText`, `setDefault`/`setCancel`/`setHotkey`로 정해 더한 뒤 처리기를 바인딩합니다(엔진: `GameFileListScene`, `WaitingDialog`. 데모 메뉴는 대화상자 파일의 위젯에 처리기를 바인딩합니다).
- 대화상자 파일은 같은 위젯 위의 선택 사항입니다. 팩이 원본 파일로 목록을 가집니다(`files`, 예를 들어 `dialogs/<id>`). `DialogFormatRegistry`(`createStandard()`: 엔진의 `JsonDialogFormat`, `.json`)가 파일 이름 접미사로 고른 형식(가장 긴 접미사 우선)이나 형식 이름으로 하나를 읽고, 컨트롤 종류는 `ControlKindRegistry`(`createStandard()`: `ControlKinds.PANEL`, `LABEL`, `BUTTON`, `CHECK_BOX`, `OPTION_BUTTON`, `LIST_BOX`, `COMBO_BOX`, `TEXT_INPUT`, `SCROLL_BAR`)로 찾습니다. `new DialogBuilder([pictures])` 또는 `new DialogBuilder(context, factories, pictures)`의 `.build(definition, theme, modal)` 또는 `fill(layer, definition)`이 위젯의 코드 API로 위젯을 정합니다. JSON 컨트롤은 `kind`, 경계, 선택 항목 `id`, `name`, `text`, `align`, `properties`, `children`을 가집니다. `properties`는 타입이 있습니다(`ControlProperties`: 모든 종류의 `hotkey` "s", `default`, `cancel`, `hidden`, `disabled`, 버튼의 `selected`, 옵션 버튼의 `group`, 텍스트 입력의 `maximumLength`, 패널의 `image`). 종류가 선언하지 않은 속성은 오류입니다.
- 게임의 컨트롤 종류: 속성을 `ControlProperty` 상수(`ofBoolean`, `ofInt`, `ofText`, `ofCharacter`, 또는 `of(name, type, codec)`)로 선언하고 `new ControlKind("animation", List.of(SEQUENCE), (definition, builder) -> new AnimationWidget(definition.get(SEQUENCE, "")))`를 `kinds.register(kind)`로 등록합니다. 팩토리는 종류 자신의 속성을 읽고, 나머지는 빌더가 적용합니다.
- `TextWidget`도 `Container`도 아니면서 텍스트와 자식을 가진 컨트롤(예를 들어 부분 레코드를 가진 게임의 네이티브 컨트롤)은 그것들을 직접 받는 팩토리 클래스를 씁니다: `appliesText()`(텍스트, 정렬, 단축키, 기본/취소 플래그), `buildsChildren()`(예를 들어 `builder.buildWidget(child)`로 자식을 직접 만듭니다). 위젯이 자기 표시/활성 플래그를 따르는 팩토리는 `appliesState()`에서 `true`를 반환하고, 빌더는 `hidden`, `disabled` 속성을 그 팩토리에 맡깁니다.
- 위젯 없는 컨트롤 종류(대화상자 파일을 읽는 데이터 모듈용): 이름과 속성만으로 상수를 선언합니다(`new ControlKind("animation", List.of(SEQUENCE))`). 클라이언트가 시작할 때 `WidgetFactoryRegistry`에 팩토리를 연결하고(`factories.bind(kind, factory)`, 엔진 종류의 팩토리도 대체합니다) 자기 컨텍스트와 함께 `new DialogBuilder(context, factories, pictures)`에 넘깁니다. 팩토리는 `builder.requireContext(GameClient.class)`로 컨텍스트를 읽습니다(선택 사항이면 `findContext`). 팩토리가 없는 종류의 컨트롤을 만들면 `IllegalStateException`으로 실패합니다.
- 게임의 대화상자 형식: `DialogFormat`(`getName`, `getFileSuffix`, `read(file, name, kinds)`)을 구현해 `ControlDefinition.builder(kind)`(`setId`, `setName`, `setBounds`, `setText`, `set(property, value)`, `addChild`, 덧씌우기에는 `toBuilder()`)로 `ControlDefinition`을 만들고 `formats.register(format)`으로 등록합니다.
- 모양은 데이터입니다: `Theme`은 `StyleKey`별 값(글꼴, 색, 크기, 상자, `ButtonStyle`, 위젯 클래스별 `WidgetSkin`)을 가집니다. 테마가 정하지 않은 키는 엔진의 기본 모양을 줍니다. 게임 고유의 모양은 테마와 스킨이며 위젯 하위 클래스가 아닙니다. `ThemeTable`이 진영별 테마를 고릅니다. 콘텐츠 그림은 `IconCatalog`(`IconKind`, `HudIcons`)에 있으며, 진영의 테마가 그 진영의 아이콘(예를 들어 수용량 아이콘)을 가집니다.
- HUD에는 역할이 있고 각 역할은 계약입니다(`getWidget()`을 가진 `HudPart`): `ResourceDisplay`, `MinimapDisplay`(지도의 대상 선택기이기도 함), `SelectionDisplay`, `CommandDisplay`, `QueueDisplay`, `ReplayControls`, `MessageDisplay`(메시지 줄과 상태 줄), 그리고 콘솔 판. 기본으로 엔진 위젯이 채웁니다(`ResourceBar`, `Minimap`, `SelectionPanel`, `CommandCard`, `ProductionQueuePanel`, `ReplayPanel`, `Console` 위의 `MessagePanel`, `ConsolePlate`). 게임은 역할에 자기 위젯을 넣거나(`hud.setMinimapDisplay(part)`, `setResourceDisplay`, `setSelectionDisplay`, `setCommandDisplay`, `setQueueDisplay`, `setReplayControls`, `setMessageDisplay`, `setConsolePlate`. 역할은 비어 있을 수 있음) 자기 HUD를 위해 `HudLayer`를 확장합니다. `HudLayout`은 역할을 채운 것을 무엇이든 배치합니다(기본 `StandardHudLayout`). HUD는 역할을 정해진 순서로 그리고, 바꾼 부분과 닫을 때 모든 부분을 닫습니다. 화면은 그때 역할을 채운 부분을 다루므로, 나중에 넣은 부분도 명령 버튼과 보는 플레이어를 받습니다. 게임 자신의 렌더러가 그리는 부분은 위젯으로 `HudArea`를 둡니다: HUD는 그것을 다른 위젯처럼 배치하고 찾고 입력을 보내며 그 위의 누름이 월드로 가지 않게 하지만, 그곳에 아무것도 그리지 않습니다. 게임의 렌더러는 화면의 배치 단계(`screen.layOut(width, height)`) 뒤에 영역의 경계(`getLeft`, `getTop`, `getWidth`, `getHeight`, `isShown`)에 부분을 그리고, 그 위의 포인터 이벤트는 자기 입력 경로에서 받습니다. 영역은 히트 모양이 받는 곳에서만 포인터를 받습니다(`HudHitShape`를 받는 `new HudArea(shape)`. `contains(area, x, y)`는 영역 기준 점을 판정하며, 그 점은 영역 경계 밖일 수도 있음. 기본은 `HudHitShape.RECTANGLE`). HUD 레이어, 화면의 HUD 단계, 커서 판정기, 대상 선택기는 그곳에서만 포인터가 HUD 위에 있다고 보므로, 투명한 부분이 있는 그림이나 띠 위로 솟은 그림도 모양대로 맞습니다. 누르기에 반응하는 부분은 영역에 `HudPressHandler`를 줍니다(`new HudArea(shape, handler)`): HUD 단계는 영역 위의 왼쪽 누르기를 다른 위젯의 누르기처럼 그것으로 돌리므로(`onPressed`, `onDragged`, 영역 위나 다른 곳의 `onReleased(area, x, y, inside)`, `onPressCanceled`. `true`를 돌려주면 HUD의 `LayerController`에 활성화를 알림), 그 부분은 자기 위젯이 필요 없습니다. `new HudArea(shape, handler, false)`는 단단하지 않습니다: HUD 단계는 처리기가 돌리는 왼쪽 누르기만 받고 다른 버튼은 입력 경로의 나머지 단계에 넘깁니다. 화면의 커서 판정기와 대상 선택기는 그 영역의 점을 여전히 HUD 위로 보므로 엔진 경로는 그곳에서 월드에 명령을 내리지 않고, 다른 버튼이 영역 아래의 월드에 닿아야 하는 게임은 자기 대상 선택기로 고릅니다. 그 위의 단단한 영역(예: 게임 팝업이 열린 동안의 덮개)은 누르기가 그 영역에 가지 않게 합니다. 화면 위에 모달 레이어를 여는 게임은 떼기가 모달 레이어로 가므로 먼저 HUD의 누르기를 취소합니다(`hud.cancelPress()`). 화면의 대기 대화상자와 세션 씬의 게임 메뉴가 그렇게 합니다.
- HUD 위젯(`ResourceBar`, `Minimap`, `SelectionPanel`, `CommandCard`, `ProductionQueuePanel`, `ReplayPanel`, `WaitingDialog`)은 `HudStyles` 키를 읽고, 버튼은 툴킷 버튼이며, 버튼을 다시 만드는 패널은 레이어의 `LayerController`로 버튼을 묶습니다. `SelectionPanel`, `ResourceBar`, `Minimap`의 내용 그리기는 각 `SKIN` 키의 `WidgetSkin`이므로, 게임은 테마에서 자신의 초상화나 미니맵 지형을 그립니다. 커맨드 카드 단축키는 `CommandHotkeys`(유닛 종류, 기술, 업그레이드에 `setHotkey(type, hotkey)`, `setRallyHotkey`, `setCancelHotkey`, 게임의 키 바인딩)에서 오고, 미니맵 핑 개수와 프레임 간격은 생성자 값입니다. 핑은 종류로(`MinimapDisplay.addPing(x, y, kind)`. 엔진의 `MinimapPingKind.ALERT` 또는 게임 자신의 `MinimapPingKind.of(name, color)` 상수, 동일성으로 비교) 또는 플레이어 색으로(`addPing(x, y, player)`) 찍습니다. 엔진 `Minimap`은 종류를 그 색으로 그리고, 게임 자신의 미니맵 표시는 종류마다 자기 방식으로 보여 줍니다.
- 커맨드 버튼: `CommandButton.builder(label, action)`에 `setHotkey(hotkey)`, `setIcon(lookup)`, `setCell(column, row)`, `setEnabled(false)`를 정하고 `build()`합니다. `CommandDisplay`는 버튼을 격자(`setGrid(columns, rows)`)에 보여 줍니다: 칸을 정한 버튼은 그 칸에 보이므로 카드에 빈 칸이 생길 수 있고, 나머지는 빈 칸을 행 순서로 채웁니다. `setButtons`는 맞지 않는 버튼(한 칸에 둘, 격자 밖의 칸, 칸보다 많은 버튼)을 거부하며, 버튼이 더는 맞지 않는 격자는 버튼을 모두 내립니다. `CommandDisplay.findCells(buttons, columns, rows)`는 이 규칙으로 각 버튼의 칸(행 곱하기 열 수 더하기 열)을 주고, 맞지 않으면 `null`을 주므로, 게임 자신의 `CommandDisplay`도 엔진 카드와 같이 버튼을 배치하고 검사합니다. 꺼진 버튼은 사용할 수 없게 보이고, 단축키를 묶지 않으며, 실행되지 않습니다.
- 단축키: `Hotkey`는 물리 키(`Hotkey.of(Key.Q, modifiers)`, 어느 배열에서나 같은 키)이거나 문자(`Hotkey.ofCharacter('q', modifiers)`, 플레이어의 배열에서 그 문자를 치는 키, 대소문자 무관)입니다. `isKeyOf(event)`가 키 이벤트와 맞추고 `KeyBindingTable.bind(hotkey, action, repeatable)`이 묶습니다. 모드의 키 바인딩 설정은 `KeyStrokeUtils`(`engine.app`)로 단축키에 대응합니다: `toHotkey(stroke)`는 이름 있는 키를 그 `Key`로, 문자 키 입력을 문자 단축키로 바꾸고, `toKeyStroke(hotkey)`는 반대로 바꾸며, `findHotkey(bindings, action)`은 동작의 단축키를 읽습니다. 게임 화면의 명령 키는 Control, Alt, Super만 비교하므로(`StandardCommandIssuer.COMPARED_MODIFIERS`) Shift는 단축키의 명령을 예약합니다. 엔진 카드 소스는 카드의 앞 버튼이 그 키 비교로 같은 키를 이미 묶었으면 버튼을 단축키 없이 보여 줍니다(문자는 US 배열에서 그 문자를 치는 키로 비교).
- 엔진 HUD 문구는 번역 키(`HudText`, 카탈로그 `hud.properties`와 `hud_ko.properties`)이고 로캘마다 한 번 `TextCatalog`(`base.text`)로 `HudTexts`에 읽습니다. `GameScreen`이 실행의 로캘로 만들어 위젯에 넘깁니다. 콘텐츠 이름은 게임의 `ContentNames`에서 옵니다. 목록의 행 높이는 테마의 `Widget.ROW_HEIGHT`(없으면 글꼴의 줄 높이), 대기열 영역 너비는 테마의 `HudStyles.QUEUE_PANEL_WIDTH`입니다.

**게임 보여 주기**:

- `SessionFactory.createLocal`, `createReplay`, `createNetwork`(헤드리스 `GameSession`, 게임 자신의 `SimulationDriver`로도 만듦. 각각 게임이나 드라이버 다음에 게임의 커맨드 레지스트리(`GameSource.getCommands()`)를 받고, 세션은 그것을 간직하므로 클라이언트는 보여 주는 게임의 커맨드 타입에 닿음(`GameSession.getCommands()`). 속도는 `SimulationPacer`. `setGameClock(game.getClock())` 뒤에는 게임 시계의 현재 틱 속도를 따르고(엔진의 게임 장면과 리플레이 장면이 그렇게 함), 아니면 `setTickRate`의 속도로 실행함. 틱마다 틱 속도 주기에서 제 몫을 마이크로초 단위로 써서 초당 60틱도 정확히 맞음. 게임 자신의 일정은 `OwedTimePolicy`(기본 `ONE_TICK`, `withinLagLimit`는 밀린 시간을 유지), `setUnpaced`, `setMaximumTicksPerUpdate`, `reset`으로 정함). 게임의 `GameView`에서 그리고 세션의 `CommandSink`로 커맨드를 보냅니다.
- `camera`: `Camera`는 뷰를 하나의 `ViewTransform`(`getTransform()`, 월드에서 화면으로, 화면에서 월드로)에 둡니다. `CameraScroll`이 스크롤합니다(`ContinuousScrollRate`, 단계식과 스크립트 이동은 `camera.scripted`), `ViewJumps`, `CameraCommands`. 단계식 속도(`ScrollRate.isStepped()`)는 인터페이스 틱마다 한 단계 움직입니다: 게임 화면은 그 틱을 프레임의 실제 시간으로 인터페이스 페이서인 `SimulationPacer`(`screen.getInterfacePacer()`, 게임의 명목 틱 속도, 갱신마다 많아야 `GameScreen.INTERFACE_MAXIMUM_TICKS_PER_UPDATE`틱, 게임 자신의 속도는 `setTickRate`)로 세고, 틱마다 한 번 카메라 드라이버의 `updateTick`을 `update(milliseconds, ...)` 앞에 부릅니다. 인터페이스 틱을 스스로 세는 게임은 `screen.update(milliseconds, interfaceTicks)`를 부릅니다. 화면 일부를 가리는 HUD는 카메라에 뷰 여백을 줍니다(`setViewInsets(left, top, right, bottom)`): 화면의 가리지 않은 부분이 맵 경계 안에 머물고 `centerOn`이 그 부분을 가운데에 맞추며, `getViewWidth`와 `getViewHeight`는 화면 전체로 남습니다. `getShownX`, `getShownY`, `getShownWidth`, `getShownHeight`는 가리지 않은 부분을 투영 단위로 줍니다(정사각형 투영에서는 월드 단위, 미니맵이 그 테두리를 그림). 맵이 가리지 않은 부분보다 짧은 축에서는 그 부분이 맵 가운데에 놓이거나(`MapAlignment.CENTER`, 기본값) 맵의 왼쪽이나 위쪽 가장자리에서 시작합니다(`camera.setMapAlignment(MapAlignment.START)`). 게임 화면은 프레임마다 HUD가 가리는 가장자리(`HudLayer.setViewInsets(left, top, right, bottom)`, `HudLayout`이 정함, 기본은 없음)로 여백을 정하므로, `GameScreen` 위의 게임은 그곳에서 정합니다. `Camera.setViewInsets`만으로는 게임 화면 없는 카메라에 씁니다. `screen.layOut(width, height)`는 그 배치를 그리지 않고 실행하며(화면 크기, HUD 배치, 뷰 여백, 대기 대화상자, 포인터 위치의 배치 발자국), 자기 렌더러가 월드와 HUD를 그리는 게임이 씁니다. `drawContent`는 그리기 전에 이것을 실행합니다.
- `world.layer`: 카메라의 변환으로 그리는 `WorldLayer`들의 `WorldView`: 그림 없이 `TerrainLayer`와 `UnitLayer`, 팩의 그림으로 `TilesetLayer`와 `UnitSpriteLayer`(배율 있는 화면에서는 고해상도 판 `<id>-2x`부터 `<id>-4x`까지, `DetailUtils`). 지형 층은 처음 그릴 때부터 닫힐 때까지 게임의 지형을 듣습니다(`TerrainTileCache`. 모드 자신의 지형 층도 같은 방법으로 씀). 게임 화면은 지형 층이 없는 자기 월드 뷰에서만 색 지형 층을 만듭니다. 시간에 따른 표시가 있는 층, 예를 들어 인터페이스 틱마다 한 칸씩 도는 색 순환이나 프레임 시간으로 사라지는 표시는 `update(milliseconds, interfaceTicks)`를 재정의합니다(기본은 아무것도 갱신하지 않음). `WorldView.update`가 층을 순서대로 갱신하고 게임 화면이 부분 갱신 단계에서 그것을 부르므로 층은 자기 반복문이 필요 없습니다.
- `world.sprite`(`VisualSprite`, `VisualSprites`, `ImpactSprite`)와 `world.pick`(`WorldPicker`, `SelectionBox`). 팀 색은 모든 그리기에서 `TeamColorTextures` 한 규칙을 따릅니다: 마스크를 그리는 캔버스(`Canvas.supportsTeamColorMask()`, `drawTexture(texture, mask, teamColor, ...)`)에서는 마스크로, 그 밖에는 색마다 한 번 합성합니다.
- `GameView`는 시스템 인터페이스와 공간 색인으로 게임을 읽습니다(`StandardGameView.Builder(game)`: 로컬 플레이어, 자원 종류, 팀 색, 패싯). `getPlayerView(player)`는 진영, 팀, 색, 조종 주체를, `getRelations()`는 동맹과 적을, `findPlacementRules()`는 건설 규칙이나 `null`을 줍니다. 배치 규칙과 패싯은 선택 사항입니다: 건설과 유닛 상태가 자기 것인 게임은 `GameView`와 `UnitView`를 직접 구현하고 자기 `PlacementRules`나 없음, 자기 패싯이나 없음을 줍니다(`UnitView.find`의 기본은 없음). 규칙이 없으면 클라이언트는 발자국을 보이지 않고 건설 명령은 고른 대상을 받습니다. `UnitView`에는 모든 유닛의 핵심(종류, 소유자, 위치, 경계, 명령, 시뮬레이션의 `Direction`인 방향, 이동, 비주얼)이 있고, 유닛이 가진 동안 `find(UnitFacets.COMBAT)`, `PRODUCTION`, `RESEARCH`, `CONSTRUCTION`, `RALLY_POINT`, `RESOURCES`로 패싯을 찾습니다. 게임은 `setFacet(facet, factory)`로 자신의 `ViewFacet`을 더하거나 엔진 패싯의 팩토리를 바꿉니다. `getUnits()`는 게임 안의 유닛을, `getDyingUnits()`는 죽는 중인 유닛을 줍니다. 유닛 레이어는 둘을 한 깊이 순서(`UnitDrawOrder`)로 그리고, 죽는 유닛은 죽음 애니메이션의 프레임으로 그립니다. 선택, 집기, 대상 지정은 죽는 유닛을 보지 않습니다.
- 규칙은 시뮬레이션에 있습니다. 액션(`OrderAction`, `TrainAction`, `ConstructAction`, `ResearchAction`, `RallyAction`, `CancelAction`)은 `PlayerActions.check*`의 `ActionVerdict`로 거절합니다. `OrderAction`은 유닛마다 명령을 대상과 함께 액션 커맨드의 미리 보기로 검사하고(`checkOrder(request, unit, type, target, queued)`), 대상을 모를 때(커맨드 카드, 거절)는 모든 대상 종류가 받는 대상인 유닛 자신과 그 위치로 검사합니다. `StandardCommandCardSource`(`Builder`)는 선택한 유닛의 타입이 나열하고(`PlayerActions.getConstructionOffers`, `getTrainingOffers`, `getResearchOffers`, `getUpgradeOffers`. `UnitProperties.BUILDS`, `TRAINS`, `RESEARCHES`, `UPGRADES`에서) 게임의 요구 조건이 그 유닛에게 이룰 수 있게 하는 것(`RequirementResult.isAttainable`, `ProductionOffers`)을 내놓습니다. `ConstructAction`은 가리킨 자리를 커맨드가 실행할 건설 행동의 미리 보기(`PlayerActions.build`)로 검사하므로, 건설 시스템이 명령 때 자리를 검사하면 규칙이 거절하는 자리처럼 명령이 거절될 자리를 거절합니다. `CancelAction`은 커맨드 요청의 미리 보기가 허락할 때만(`PlayerActions.cancel`, `cancelResearch`) 취소를 보여 주고 제출하므로, 게임 시스템의 취소 규칙이 취소 버튼도 정합니다. 배치 발자국은 부지 격자의 칸마다(정사각형 또는 아이소메트릭 마름모) `PlacementRules.checkSite`와 `checkCell`을 로컬 플레이어가 아는 대로 보여 줍니다. `HudTexts.describe(verdict, names)`가 거절 문구를 줍니다.
- `GameScreen`: 부분들을 조립하는 기본 게임 화면이며 `new GameScreen.Builder(session, view, canvas, layers, font, projection, names, locale)`로 만듭니다(`setTerrainColors`, `setTerrainLayer`, `setUnitLayer`, 게임이 세션과 함께 만든 카메라를 위한 `setCamera(camera)`. 화면은 그 카메라를 움직이고 배치하지만 소유하지 않으며 닫힐 때 그대로 둠, 가장자리 스크롤과 엔진 커서 판별기와 배치 발자국이 따르는 위치를 주는 게임 자신의 `ScreenPointer`(포인터가 없으면 음수 열)를 위한 `setPointer(pointer)`. 예를 들어 게임 자신의 포커스와 창 규칙으로 읽는 시스템 커서나 고정 포인터이며 기본은 입력 경로가 마지막으로 받은 이동 위치(`screen.getPointer()`), 그다음 `build()`). 각 부분은 엔진 기본값이 있는 계약이고, 게임은 `GameScreen.PartContext`(화면의 문맥, 대상 선택기와 입력 단계, 그리고 먼저 만든 부분. 순서는 카메라 드라이버, 선택, 명령 발행기, 배치 레이어, 월드 뷰, HUD, 알림, 입력 경로이며 나중 부분을 물으면 예외)를 받는 팩토리로 바꿉니다: `setCameraDriver`(`CameraDriver`, 기본 `StandardCameraDriver`: 화면의 `Camera` 위의 키와 가장자리), `setSelection`(`ScreenSelection`, 기본 `StandardScreenSelection`. 엔진 선택 패널이 보여 주고 플레이어의 변경을 요청하는 `EditableSelection`, 엔진 선택 레이어가 테두리를 그리는 `SelectionDrag`, 커서가 묻는 `TargetPicker`(`getPicker()`)를 줌. `screen.setSelectionCapacity(n)`은 엔진 선택의 수를 제한. 선택과 컨트롤 그룹의 목록은 어떤 `Collection<? extends Unit>`도 받으므로 게임은 자기 유닛 클래스의 목록을 넘김), `setIssuer`(`CommandIssuer`, 기본 `StandardCommandIssuer`이며 그 `TargetPicker`는 화면. 엔진 명령 카드와 행동은 계약으로 동작. 화면이 도는 동안 명령하는 플레이어가 바뀌는 게임은 발행기에 플레이어 공급자를 주고(`StandardCommandIssuer.ofPlayerSupplier(() -> player, sink, selection, bindings, picker, targeting)`) 발행기는 쓸 때마다 그것에 물음), `setWorldView`(`WorldView`. 넣을 수 있도록 문맥의 `getPlacement()`가 있음. 월드 레이어와 배치 레이어는 `WorldLayer.setTheme`으로 테마를 받고, 월드 레이어는 부분 갱신 단계가 부르는 `WorldLayer.update(milliseconds, interfaceTicks)`에서 시간에 따른 표시를 진행함), `setHud`(게임 자신의 `HudLayer`), `setNotices`(`ScreenNotices`, 기본 `StandardScreenNotices`, `HudListener`의 출처. 대기를 시작한 생산 유닛은 시뮬레이션의 `ProductionWaitListener`에서 오며, 화면은 갱신 때 기록의 재생 단계 `TickEffects.play()`로 받되 생산 유닛이 대기를 시작한 그 유닛으로 남아 있을 때만 받음), `setInput`(`ScreenInput`. 문맥의 `getIssuerStep()`과 `getHudStep()`은 게임 자신의 경로를 위한 화면의 단계). 화면은 매 갱신, 프레임, 입력 이벤트마다 모든 부분을 계약으로 다룹니다. 화면의 갱신은 게임이 자기 순서로 직접 부르거나 대신할 수 있는 단계로 나뉩니다: `playEffects()`(기록의 재생 단계), `updateParts(milliseconds)` 또는 `updateParts(milliseconds, interfaceTicks)`(선택, 카메라 드라이버, 월드 레이어, 미니맵, 보는 플레이어, 명령 카드, 알림, 메시지, 테마), `updatePlacement()`(부지를 기다리는 건물의 발자국), `updateCursor()`(`CursorResolver`의 커서 문맥과 기다리는 행동의 명령 종류를 `screen.setCursor(presenter)`로 둔 `CursorPresenter`에 알림. 엔진의 `CursorController`는 `CursorSet`의 정지 그림을 창의 포인터에 보여 줌. 커서가 정지 그림이 아닌 게임, 예를 들어 프레임에 그리는 애니메이션 시트는 `show(context, orderType)`를 구현해 받은 값을 두고 자기 장면 시간에 커서를 그림). `update(milliseconds)`와 `update(milliseconds, interfaceTicks)`는 이 순서로 실행합니다. 게임은 화면을 상속하지 않고 HUD 배치, 부분의 모양, 유닛 패싯도 바꿉니다. 대기 대화상자는 클라이언트의 레이어 스택에 올라갑니다. 팩 글꼴이 필요합니다.
- 슬래시 명령과 키 바인딩: `ConsoleCommandRegistry`, `KeyBindingTable`.

데모: [클라이언트 패키지](../mods/demo/src/main/java/org/fogofwarlabs/sc4j/demo/client/)(`MainMenuScene`, `GameSetupScene`, `DemoGameScene`, `DemoGameScreen`, `GameFileListScene` 위의 `ReplayViewerScene`, `NetworkScene`, `BeaconLinkScene` 등).

**플랫폼과 그리기**:

- `ClientPlatform`이 모든 장치를 고릅니다: `createHost()`(입력, 커서, 입력기, `getGraphicsDevice()`를 가진 창), `openAudio()`, `getSoundDecoder()`, `getVideoDecoder()`, 선택적인 `getExtras()`(`PlatformExtras.findPointerSpeed()`, `findTickClock()`, `findGammaControl(window)`). 애플리케이션이 고릅니다: 데스크톱은 `LwjglPlatform`(OpenGL 컨텍스트 버전은 생성자 옵션, 기본 3.3)과 `FfmpegVideoDecoder`(런타임이 `ModHostOptions.setClientPlatform`으로 설정. 플랫폼 없는 창 실행은 실패), 테스트와 도구는 `HeadlessPlatform`.
- `Canvas`는 인터페이스를 그립니다: 텍스처, `GlyphAtlas`의 `drawDistanceField` 글리프, 도형. 창이나 `RenderTarget`(`begin(target, width, height)`)에 그립니다.
- 렌더러가 직접 그릴 때는 `GraphicsDevice`를 씁니다: `createTexture`(`TextureFormat`, `TextureSampling`), `createTextureArray`, `createTextureBuffer`, `createRenderTarget`(번호별 색 타깃), `createShaderProgram`(`GraphicsCapabilities.getShaderLanguages()`의 언어로 쓴 `ShaderSource`, 예: `ShaderLanguage.GLSL_330`. 타입이 있는 유니폼 `getIntUniform`, `getFloatUniform`, `getVector2Uniform`, `getVector4Uniform`), `createVertexBuffer`(`VertexLayout`), 그다음 `beginPass(target)`: 뷰포트, 시저, `BlendMode`, `ColorMask`, `clear`, `setProgram`, `setTexture`, `draw`, `copyToTexture`, `end`. 로더 스레드는 `createSharedContext()`로 올립니다. OpenGL 호출은 필요 없습니다.
- `HostWindow.setVsync(VsyncMode)`, `setWindowedSize`, `present()`(셸은 `ClientDisplay`로 호출). 오디오 스트림은 `StreamVoice`에서 재생되고, `MusicPlayer.fadeOut`은 `update`로 진행됩니다. `MusicPlayer.setVolumeSource(volume)`는 플레이어가 `VolumeSource`(예: 실행 옵션의 `SettingVolume`)를 따르게 하며, 더킹과 페이드는 곱해지고 무음 볼륨은 트랙을 멈춥니다(모드는 플레이어 뒤에 추가한 리스너로 볼륨이 올라가는 것을 듣고 트랙을 다시 시작합니다).

**화면 밖 테스트**: `TestModHost`로 모드를 띄우고(19장), `host.getRun()`으로 무음 오디오 장치와 `ImageCanvas` 위의 `SceneClient`(헤드리스 플랫폼)를 만들어 `host.findClient()`로 시작하고, `client.handleInput`으로 입력을 보내고 `client.runFrame`을 실행합니다(데모: `DemoClientScenario`). `ImageIO.write(canvas.getImage(), "png", file)`로 그림을 저장합니다.

## 11. 컴퓨터 플레이어

자기 시스템의 틱 단계에서 행동하고 커맨드를 보내지 않는 `ComputerController`입니다. 플레이어의 요청(`ComputerContext.getRequest()`)으로 `game.getPlayerActions()`를 거쳐 행동하며 플레이어의 커맨드와 같이 검증됩니다. 커맨드의 규칙 밖에서 고른 명령은 `PlayerActions.assignOrder`를 쓰고, `queued`를 주면 유닛의 명령 뒤에 예약합니다. 기본값: `StandardComputerController`를 쓰는 `StandardComputerPlayerSystem`(`ComputerSettings`). 시스템의 결정 간격(`new StandardComputerPlayerSystem(factory, 8)`)이 단계의 주기입니다. `ControllerKind.COMPUTER` 슬롯은 네트워크 게임의 모든 컴퓨터에서 실행됩니다.

기본 컨트롤러는 `ComputerContext`(플레이어의 유닛 수, 본진, 아는 것: `VisibilitySystem.isUnitVisible`로 보는 `isKnown`, `ComputerSettings.Builder.setOmniscient(true)`면 전부)를 갱신한 뒤 전략 넷을 순서대로 실행합니다: `EconomyStrategy`(노는 일꾼 채집, 일꾼 훈련), `BuildStrategy`(용량 제공 건물과 생산 건물), `ResearchStrategy`(연구할 수 있는 첫 기술이나 업그레이드 단계), `ArmyStrategy`(전투 유닛 훈련, 공격 물결은 가장 가까운 아는 적 건물이나 유닛으로, 없으면 보이지 않는 적 시작 위치로, 그다음 가장 가까운 탐험하지 않은 셀로 공격 이동 명령). 게임은 어느 전략이든 바꿉니다: `ComputerStrategyFactory`를 넘기는 `StandardComputerController.createFactory(settings, economy, build, research, army)`. 결정 사이에 상태가 있는 전략은 `StateHashContributor`와 `SnapshotContributor`를 구현합니다.

## 12. 결정성

같은 커맨드는 모든 컴퓨터에서 같은 시뮬레이션 결과를 내야 합니다. `checkSimulationDeterminism`이 엔진의 시뮬레이션 패키지를 검사하며, 모드의 시뮬레이션 코드(시스템, 동작, 컨트롤러)도 같은 규칙을 지킵니다.

- `Math.random`, 시계(`System.currentTimeMillis`, `System.nanoTime`, `java.time`), `java.util` 난수 생성기(`Random`, `SecureRandom`, `SplittableRandom`, `ThreadLocalRandom`) 없음. 시드가 정해진 게임의 난수 생성기를 씁니다.
- 시뮬레이션이 순서를 보는 해시 순서 컬렉션(`HashMap`, `HashSet`, `Hashtable`, `IdentityHashMap`, `WeakHashMap`, `ConcurrentHashMap`)과 identity hash code 없음. 리스트, 배열, `LinkedHashMap`, 개체 풀을 씁니다.
- `float`, `double` 없음. 정수나 엔진 고정소수점 값을 씁니다.
- 게임은 커맨드와 틱 단계로만 바뀌며, 씬, 입력 처리기, 다른 스레드에서 바꾸지 않습니다.
- 순서 고정: 시스템과 단계는 등록 순서, 컨트롤러는 목록 순서, 커맨드는 제출 순서.

클라이언트는 무엇이든 쓸 수 있습니다. `determinismCheck`처럼 두 번의 실행과 리플레이가 틱마다 같은 `Game.computeSharedStateHash`를 내는지 확인합니다(`--tick-hashes`).

기계별 상태: 틱이 실행되는 기계의 상태를 읽지도 쓰지도 않는 게임에는 아래의 어느 것도 필요 없습니다. 이 기계가 자기 플레이어에게 보여 주는 것처럼 기계별 상태를 읽거나 쓰는 틱 코드를 위해 엔진에는 다음 종류가 있습니다. 기계 부분은 기계마다 다르고 복원이 되돌리며, 로컬 부분은 이 기계만의 것이고 게임 상태 밖에 있습니다.

| 종류 | 선언 | 공유 상태 해시 | 전체 상태 해시 | 스냅샷 |
| --- | --- | --- | --- | --- |
| 공유 풀, 열, 시스템 | 기본값(`PoolScope.SHARED`, `ColumnScope.SHARED`, `SystemScope.SHARED`) | 포함 | 포함 | 공유 부분 |
| 기계 풀 | `setPoolScope(kind, PoolScope.MACHINE)` | 제외 | 포함 | 공유 부분 |
| 기계 시스템 | `StateHashContributor`에 `setSystemScope(key, SystemScope.MACHINE)` | 제외 | 포함 | 공유 부분 |
| 로컬 풀 | `setPoolScope(kind, PoolScope.LOCAL)` | 제외 | 제외 | 제외, 복원 뒤 다시 만듦(`LocalStateRebuilder`) |
| 로컬 열 | `ColumnKey.withScope(ColumnScope.LOCAL)` | 제외 | 제외 | 제외, 복원 뒤 다시 만듦(`LocalStateRebuilder`) |
| 복원되는 로컬 열 | `ColumnKey.withScope(ColumnScope.RESTORED_LOCAL)` | 제외 | 제외 | 로컬 구역 |
| 시스템의 로컬 값 | `LocalSnapshotContributor` | 제외 | 제외 | 로컬 구역 |
| 시스템의 다른 로컬 값 | `LocalStateRebuilder` | 제외 | 제외 | 제외, 복원 뒤 다시 만듦 |
| 틱의 기계 입력 | `MachineInputSource`, `Game.getMachineInputs()` | 제외 | 제외 | 제외, 틱마다 기록해 다시 실행할 때마다 적용 |
| 틱 사이의 클라이언트 쓰기 | `Game.getLocalActions().run(action)`, `LocalAction` | 제외 | 제외 | 로컬 구역의 기록 위치 |

## 13. 스크립트

`sc4j-engine-script`는 게임 안에서 JavaScript를 실행합니다. WebAssembly로 빌드한 QuickJS를 wasmtime이 실행합니다. `sc4j-engine`을 통해 모드 API에 들어 있습니다. 스크립트 머신은 게임을 모르며, 모드가 스크립트에 호스트 함수와 호스트 객체를 줍니다.

- **런타임**: `ScriptRuntime.open()`은 시스템 속성 `org.fogofwarlabs.sc4j.wasmtime.librarypath`가 가리키는 폴더에서 wasmtime 라이브러리와 미리 컴파일한 QuickJS 빌드를 로드합니다. 설치본에서는 시작 스크립트가 정하는 `lib/natives`이고, 모드 플러그인이 `run`과 모드 테스트용으로 준비하고 정하는 `build/sc4j-run/script-natives`입니다. 열 때 라이브러리와 빌드를 로드하므로, 모드는 `load`에서 런타임 하나를 열어 실행 내내 두고, 만든 머신을 모두 닫은 뒤 `close`에서 닫습니다. 도구와 테스트도 작업 앞뒤로 같게 합니다. 한 런타임의 머신은 컴파일한 코드를 함께 쓰며, 런타임은 스레드에 안전합니다.
- **머신**: `runtime.createMachine(new ScriptMachineSettings.Builder(seed).build())`가 `ScriptMachine`을 만듭니다. 머신은 무겁습니다. 스택 304 MiB의 스레드(Windows는 시작할 때 확정)와, 스크립트 힙과 함께 메모리가 커지는 store 두 개를 가집니다. 머신은 게임 하나나 격리된 모드 하나마다 만들고, 유닛이나 플레이어마다 만들지 않습니다. 설정: 메모리 한도(`setMemoryLimit`, 기본 64 MiB, 최대 192 MiB), `Date`의 시계(`setClock`, 게임의 틱처럼 게임에서 얻은 `ScriptClock`. 컴퓨터 시계는 쓰지 않음), `Math.random()`의 난수 생성기(`setRandom`), 호출마다의 복구 지점(`setRecoveryPointPerCall`), 디버그 빌드(`setDebuggable`). 한 게임의 피어처럼 결과가 같아야 하는 머신은 같은 설정을 씁니다.
- **호출**: `evaluate(fileName, source)`는 전역 코드를 실행하고 완료 값을 돌려주며, `run(fileName, source)`는 실행하고 그 값을 버립니다(함수로 끝나는 스크립트 파일). `call(name, arguments...)`는 전역 함수를 실행합니다. `defineFunction(name, argumentCount, call -> ...)`는 스크립트에 호스트 함수를 주며, 호스트 함수는 `ScriptCall`에서 인수를 읽습니다(`getInt`, `getDouble`, `getBoolean`, `getString`, `getPlainValue`, `getObject`). 모든 호출은 머신의 스레드에서 실행되고 호출한 쪽은 기다립니다. 호스트 함수는 머신을 다시 호출할 수 있으며, 호출 중에는 다른 무엇도 머신을 호출하지 않습니다. 스크립트 오류는 오류 이름과 스크립트 스택을 가진 `ScriptException`입니다. `checkSyntax(fileName, source)`는 코드를 실행하지 않고 컴파일해 `ScriptSyntaxProblem`(파일 이름, 오류 이름, 메시지, 줄, 열)을 돌려주며, 컴파일되면 `null`입니다.
- **값**: 양방향으로, 배열과 객체 안에서도 규칙 하나를 따릅니다. Java `null`은 `undefined`(값 전체일 때만, 리스트나 맵 안에서는 안 됨), `ScriptNull.INSTANCE`는 `null`, `Boolean`은 불리언, `String`은 문자열, `List`는 배열, `String` 키의 `Map`은 항목 순서대로의 일반 객체입니다. 숫자는 `int` 범위의 정수이고 `-0`이 아니면 `Integer`로, 아니면 `Double`로 호스트에 옵니다. 호스트는 `Long`(2^53까지 정확), `Short`, `Byte`, `Float`, `int[]`, `double[]`도 넘길 수 있습니다. `evaluate`나 `call`의 결과가 함수, `Map` 객체, getter가 있는 객체처럼 일반 값이 아니면 코드가 실행된 뒤 `TypeError`로 호출이 실패합니다.
- **핸들**: 스크립트는 Java 참조를 갖지 않습니다. `machine.createHandles(codec)`가 `ScriptHandles<T>` 풀을 만듭니다. 호스트 함수는 스크립트에 `pool.addObject(object)`(양수)를 주고, `call.getObject(index, pool)`로 객체를 다시 찾습니다. 핸들은 슬롯과 그 세대를 가리키므로, 지운 객체의 핸들은 슬롯이 다시 쓰인 뒤 아무것도 찾지 못합니다. 풀은 머신에 속합니다. 머신의 스냅샷과 상태 해시가 슬롯을 담고, 풀의 `ScriptHandleCodec`이 객체를 쓰고 읽습니다.
- **예산**: `machine.setBudget(ScriptBudget.of(stepLimit, softFuelLimit, hardFuelLimit))`는 바깥에서 온 모든 호출을, 그 안의 호스트 호출과 대기 작업까지 포함해 제한합니다(기본 `ScriptBudget.UNLIMITED`. `withStepLimit`, `withFuelLimits`). 단계 한도에 닿거나 소프트 연료 한도를 다 쓴 호출은 깨끗하게 끝납니다(`ScriptBudgetException`). 하드 연료 한도를 다 쓴 호출은 트랩되며(`ScriptTrapException`), 머신은 복구 지점(`markRecoveryPoint`, 또는 호출마다)으로 돌아가거나, 복원할 때까지 쓸 수 없게 됩니다. 메모리가 모자란 호출은 `ScriptMemoryException`으로 끝납니다. 단계는 QuickJS의 인터럽트 폴링 수로 실행된 코드에만 달려 있고, 연료는 Wasm 명령 수로 힙의 이력에도 달려 있습니다. `getLastCallUsage()`와 `getRunningCallUsage()`가 둘을 호출의 예산과 함께 줍니다(`computeStepShare`, `computeFuelShare`).
- **상태**: 같은 호출은 같은 설정의 모든 머신에서, 모든 플랫폼에서 같은 결과, 메모리, 연료를 냅니다. 머신은 `SnapshotContributor`이자 `StateHashContributor`입니다. 게임이 머신을 상태에 넣으면 저장, 리플레이 탐색, 롤백이 게임과 함께 머신을 복원합니다. 머신에는 게임의 난수 생성기를 줍니다(`setRandom(random)`). `Math.random()`은 한 번에 두 번 뽑으며, 틱 밖처럼 생성기가 거부하는 뽑기는 호출을 트랩합니다. 생성기가 없으면 머신은 설정의 시드로 시작하는 자기 엔진 `PcgRandom`에서 뽑고, 그 상태를 머신의 상태에 담습니다. 게임 밖에 둔 머신은 `ScriptSnapshot`(`capture(machine)`, `restore(machine)`)으로 상태를 메모리에 담고 복원합니다. QuickJS 빌드나 wasmtime 버전이 바뀌면 시뮬레이션이 바뀝니다([API 정책 4절](api-policy.ko.md#4-결정성-리플레이-저장-게임)).
- **디버깅**: `setDebuggable(true)` 머신은 QuickJS의 디버그 빌드를 실행하며, 메모리, 연료, 상태 해시가 릴리즈 빌드와 다릅니다. `machine.findDebugger()`가 그 `ScriptDebugger`를 줍니다: 중단점, 단계 실행, 프레임과 스코프와 값(`ScriptDebugValue`)이 있는 일시 정지. 자세한 내용은 그 Javadoc에 있습니다.
- **DevTools 인스펙터** (`org.fogofwarlabs.sc4j.engine.script.inspector`): `ScriptInspector(name)`은 디버그 가능한 머신(`ScriptMachineSettings.Builder.setDebuggable(true)`)에 Chrome DevTools Protocol의 `Runtime`·`Debugger` 도메인으로 Chrome과 Edge DevTools의 콘솔과 디버거를 붙입니다. `start(port)`는 `127.0.0.1`에서만 듣고(`0`은 빈 포트, `getFrontendUrl()`은 `devtools://` 주소), 루프백 호스트와 오리진 없음, `devtools://`, 올바른 포트의 `http://127.0.0.1`/`http://localhost`만 받으며, `stop()`이 닫습니다. 모드는 한 번에 대상 하나를 붙입니다(`attach(ScriptInspectorTarget)`, `detach(target)`): 이름, 디버거, 스크립트 파일의 소스(DevTools가 목록에 보이고 중단점을 겁니다), 그리고 필요하면 실행 컨텍스트(`ScriptInspectorContext`: 콘솔 코드의 스코프와 규칙이며, 콘솔 입력 미리보기 같은 검사를 다른 코드와 구분합니다. 기본은 전역 컨텍스트 하나)와 모드 자체 코드의 파일(`isHostFile`)입니다. 이 파일은 오류 스택에서 빠지고, 그 파일의 `toString`과 `get`/`is`/`has` 메서드가 호스트 객체를 설명합니다. 콘솔 요청은 모드가 머신 호출 사이에 자기 스레드에서 `runRequests()`를 부를 때까지 기다리거나 디버거의 일시 정지 안에서 실행됩니다. `sendConsoleMessage`와 `sendException`은 머신의 로그 줄과 잡히지 않은 오류를 보냅니다. 콘솔 코드가 피어를 서로 다르게 만들 수 없는 곳(싱글 플레이 게임, 리플레이)에서만 머신을 노출하고, 인스펙터가 붙을 수 있을 때만 디버그 빌드를 씁니다.

## 14. 리플레이와 저장 게임

`EngineReplayFormat`(`.sc4r`, 매직 `SC4R`)은 설정, 저장에서 이어 한 게임의 시작 스냅샷, 모든 커맨드를 기록하고 n 틱마다 상태 해시 체크포인트를 남깁니다(`createRecorder(game, interval)`, 게임의 `Simulation`에 설정). `read`, `restoreStart`, `createInputs`가 재생하며 불일치를 셉니다. `ReplayPlayer`는 클라이언트 없이 재생, 일시정지, 속도 변경, 탐색을 합니다. 스냅샷 간격이 뒤로 탐색할 수 있는지를 정합니다. 앞으로만 가는 재생기(`ReplayPlayer.FORWARD_ONLY`)는 게임이 무엇을 할 수 있든 시뮬레이션을 직접 돌리며 돌린 틱을 모두 기록하고(`Simulation`의 기록기가 모든 틱을 받으므로 라이브 게임도 리플레이를 기록할 수 있음) 앞으로만 탐색하며, 시뮬레이션 하나 위에 만든 스냅샷을 못 만드는 게임(`Game.canSnapshot`)의 재생기도 그렇습니다. 시작 팩토리로 만든 그런 재생기는 재시작으로 뒤로 탐색합니다. 라이브 게임, 헤드리스 실행처럼 앞으로만 재생하는 쪽은 이것을 쓰고, 1 이상의 간격은 스냅샷을 만드는 게임을 `Timeline`으로 재생합니다. 타임라인은 틱을 기록하지 않고 돌리며 간격마다 스냅샷을 만듭니다(`new ReplayPlayer(game, inputs, endTick)`은 `DEFAULT_SNAPSHOT_INTERVAL`로 뒤로 탐색). 끝은 입력이 정할 수 있으며(`ReplayEnd`), 일시정지는 틱을 멈추거나 일시정지된 틱을 계속 돌립니다(`ReplayPlayer.PauseMode`). `EngineSaveFormat`(매직 `SC4S`)은 게임 상태를 저장합니다. 둘 다 같은 정체성에서만 불러옵니다. 자기 형식은 `GameFileFormat`(`engine.file`)을 구현하며, 실행의 `GameFileContext`로 만들어집니다(`registerReplayFormat(context -> ...)`: 정체성, 게임 정의, 모드의 리소스 제공자). 리플레이 형식은 기록(`createRecording(start, checkpointInterval)`, 시뮬레이션의 기록기로 두거나 네트워크 게임에서는 `NetworkGameFactory.createRecorder(start)`가 돌려주는 `GameRecording`. `RecordingStart`는 파일 헤더에 쓸 게임, 세션 멤버의 순서와 이름과 플레이어, 네트워크 세션의 규칙, `StartDataKey`별 게임 자신의 시작 데이터를 담음. 세션 없는 게임은 `RecordingStart.of(game)`, 네트워크 게임은 `NetworkGameStart.createRecordingStart(game)`, 모드 데이터는 `with(key, value)`로 더함. 기록기는 채팅 줄처럼 게임이 실행하지 않는 세션 커맨드도 `Simulation.recordSessionCommand`와 `TickRecorder.recordSessionCommand`로 받고, 네트워크 세션은 멤버가 떠날 때마다 그 효력이 나는 틱에 기록기에 넘김(`DepartureCommandType`, 종류와 이유를 가진 `DepartureCommand`, 멤버의 플레이어와 함께, 관전자는 플레이어 없음). 모드는 첫 리플레이 형식 `ModRun.findRecordingFormat()`으로 기록하고, `ModRun.writeReplay(recording, baseName)`이 기본 이름에 형식의 `getFileExtension()`을 붙여 리플레이 폴더에 씀)과 재생(`readPlayback(contents)`, 설정과 `restoreStart`, `createInputs`, 모드의 재생용 게임 같은 `GameFactory`를 받아 요청받은 간격을 재생기에 넘기는 `createPlayer(games, snapshotInterval)`(`play-replay`는 `ReplayPlayer.FORWARD_ONLY`를 요청)을 가진 `GamePlayback`)도 구현합니다. 기본으로 게임마다 자기 설정(`createSetup()`)에서 만들어 리플레이의 시작으로 가져간 뒤 리플레이의 입력으로 끝 틱까지 재생합니다. 재생을 스스로 이끄는 게임은 `createStart(games)`를 재정의해 시뮬레이션에 자기 틱 리스너를 추가한 뒤 준비 틱을 돌리고(그래서 리스너가 준비 틱도 들음, `TickListener.onSetupTick`. 돌려준 시뮬레이션에 추가한 리스너는 준비 틱을 듣지 못함), 그 시뮬레이션과 끝도 정하는 입력으로 `ReplayStart`를 돌려주며 `restoreStart`도 `createInputs`도 필요 없습니다. 재생 하나가 게임 여럿을 재생합니다. 스냅샷을 못 만드는 게임의 뒤로 탐색은 설정에서 새 게임으로 재생을 다시 시작해 목표까지 앞으로 돌립니다. `ReplayPlayer.Listener`가 재시작(`onRestarted`, 화면을 새 게임으로 옮기고 팩토리가 새 시작으로 만든 호스트 자신의 런타임으로 바꿈)과 탐색의 모든 틱(`onSeekProgress`)을 듣고, 스냅샷을 만드는 게임은 계속 스냅샷으로 탐색합니다. 입력을 읽는 열린 스트림처럼 게임이 시뮬레이션 밖의 자원을 쥐는 시작은 그것을 놓는 동작을 가집니다(`new ReplayStart(simulation, inputs, end, closeAction)`): 재생기는 리스너가 재시작을 들은 뒤 재시작이 바꾼 시작을 닫고, 소유자가 재생기를 닫을 때 마지막 시작을 닫습니다(`ReplayPlayer.close()`, 엔진의 리플레이 작업과 리플레이 씬이 그렇게 함). 재생기의 타임라인은 스냅샷을 최대 `ReplayPlayer.DEFAULT_SNAPSHOT_BYTE_LIMIT`(256MiB)까지 둡니다(`Timeline.setSnapshotByteLimit`, `TimelineCosts.getSnapshotBytes`). 이를 넘으면 오래된 스냅샷을 솎아 내되 시작 스냅샷과 가장 새 스냅샷은 남기므로, 먼 과거로 뒤로 탐색하면 그 이전의 가장 가까운 남은 스냅샷을 복원해 거기서부터 앞으로 돌립니다. 실패한 틱이나 그 이전으로 탐색하면 실패가 풀리고(`Simulation.isFailed`, 실패한 틱이나 그 이전으로의 복원 또는 재시작) 거기서부터 재생을 이어 가며, 같은 입력은 같은 틱에서 다시 실패합니다. 뒤로 탐색 방식(`setSeekBackMode`, `ReplayPlayer.SeekBackMode`)이 일시정지된 채로 돈 틱을 정합니다: `REPEAT_HELD_TICKS`(기본값)는 그 틱을 다시 일시정지된 채로 돌리고, `DROP_HELD_TICKS`는 그 틱을 버려 새 진행이 리플레이에 기록된 틱만 돌게 합니다. 재시작은 새 진행을 시작하고, 스냅샷을 만드는 게임은 목표와 첫 일시정지 틱 중 앞선 것 이전에서 복원해 그 뒤의 진행을 버립니다. `ReplayPlayer.seek`은 탐색을 바로 끝내고, `requestSeek`은 복원(목표 이전의 가장 가까운 스냅샷, `Timeline.findSnapshotTick`)이나 재시작만 바로 한 뒤 다음 업데이트들에서 업데이트마다 탐색 예산(`setSeekBudget`, `DEFAULT_SEEK_BUDGET` 50ms, 최소 한 틱)만큼 틱을 돌리므로 클라이언트가 멈추지 않습니다(`isSeeking`, `getSeekTarget`, `cancelSeek`). 탐색은 자기가 돌리는 틱을 보여 주지 않습니다: 그 틱 동안 시뮬레이션의 효과 기록을 끄고(`TickEffects.setPresenting`) 끝나면 전 상태로 되돌리므로, 클라이언트에 탐색의 소리가 한꺼번에 나지 않고 목표 뒤의 틱은 효과를 다시 재생합니다. 재시작도 아무것도 보여 주지 않습니다: 새 시뮬레이션의 기록은 이전 기록의 상태를 이어받고, 리스너가 재시작을 들을 때까지 큐에 든 효과는 새 게임의 준비 틱 효과를 포함해 재생되지 않고 버려집니다(`TickEffects.dropQueued()`). `ReplayPlayer.update(elapsed, tickGate)`는 요청된 탐색의 틱을 포함해 틱마다 먼저 게이트(`BooleanSupplier`)에 묻고 거절한 첫 틱에서 멈추므로, 호스트는 자기 예산 안에서 일시정지된 틱을 갱신으로 돌립니다. 일시정지와 탐색은 틱 사이마다 다시 확인하므로 재개하면 그 갱신의 일시정지된 틱이 멈춥니다. 파일은 저장 폴더(`replays/`, `saves/`)에 두며, `GameFileListScene`이 목록을 보여 줍니다.

저장 게임, 리플레이 탐색, 타임라인 복원은 상태 스냅샷(`StateSnapshot`)에서 게임을 다시 읽습니다. 모드 게임에서 틱 사이에 상태를 가진 부분은 모두 `StateHashContributor`와 함께 `SnapshotContributor`를 구현합니다. 값을 정해진 순서로 `StateSnapshotWriter`로 쓰고(`writeInt`, `writeLong`, `writeBoolean`, 배열 `writeInts`, `writeLongs`, `writeShorts`, `writeBooleans`, `writeBytes`, 참조 `writeType`, `writePlayer`) 같은 순서로 `StateSnapshotReader`로 다시 읽습니다. 어떤 게임에서 스냅샷 형식 없이 상태를 가지는 부분은 그 게임에서 `canSnapshot()`이 `false`를 돌려줍니다. `Game.canSnapshot()`은 모든 시스템에 묻고, 여러 부분으로 된 부분은 `SnapshotContributor.isSnapshotReady(part)`로 자기 부분들에 묻습니다(`SnapshotContributor`가 아니면서 상태를 해시에 섞는 부분도 못 함). 스냅샷을 못 만드는 게임은 모든 캡처와 복원이 거부하므로 앞으로만 돌아갑니다. 배열은 같은 길이인 그 부분의 배열로 읽거나(`readInts`, `readLongs`, `readShorts`, `readBooleans`, `readBytes`) 스냅샷이 길이를 정하는 새 배열로 읽습니다(`readIntArray`, `readByteArray`). 읽기는 그 길이를 아직 읽지 않은 바이트 수와 비교하므로, 깨진 길이는 배열을 만들기 전에 `IOException`으로 실패합니다. 스냅샷이 크기를 정하는 다른 타입의 목록이나 배열은 그 크기를 `readCount(minimumItemSize)`(항목 하나가 차지하는 가장 적은 바이트 수)로 읽은 뒤에 그 크기의 무언가를 만듭니다(엔진 값 코덱 `SplashProfile.CODEC`, `LevelCost.CODEC`, `WeaponMount.LIST_CODEC`, `TargetFilter.CODEC`이 그렇게 함). 게임에 없을 수도 있는 부분(맵이나 설정에 따라 있는 부분)은 값 앞에 있는지를 쓰고(`if (writer.writePresence(part)) { part.writeSnapshot(writer); }`) `if (reader.readPresence(part, "part name")) { part.readSnapshot(reader); }`로 읽습니다. 게임에 없는 부분을 스냅샷이 가졌거나 그 반대이면 읽기는 그 부분의 이름을 담은 `IOException`으로 거부합니다. 스냅샷이 있는지를 정하는 값(값의 선택 필드 등)도 `writePresence`로 쓰고 `readBoolean()`으로 읽습니다. 스냅샷은 공유 값 뒤에 로컬 구역을 가집니다: 로컬이 아닌 풀의 복원되는 로컬 열, `LocalSnapshotContributor`인 시스템, 로컬 동작 기록의 위치이며(`Game.writeLocalSnapshot`), 어떤 상태 해시도 로컬 구역을 덮지 않습니다. `StateSnapshotBuffer.capture(game, hashed)`는 두 부분을 모두 캡처하고 `restore(game, checked)`는 두 부분을 모두 읽으며, `restoreShared(game, checked)`는 공유 부분만 읽어 이 기계의 로컬 상태를 그대로 두고 나머지를 다시 만듭니다(`LocalStateRebuilder`). 다른 기계로 가는 스냅샷은 로컬 구역을 빼고(`StateSnapshot.withoutLocalSection()`) `StateSnapshot.restoreShared(game)`로 복원합니다. 이어서 한 게임의 엔진 리플레이 시작 스냅샷이 그렇고, 저장 게임은 로컬 구역을 유지합니다. 전송 형식(`StateSnapshot.write`)은 틱, 상태 해시, 공유 부분의 길이와 값, 그다음 로컬 구역의 길이와 값입니다(`getSize`, `getLocalSize`).

## 15. 네트워크 플레이

`sc4j-engine-net`은 락스텝 게임을 실행합니다. 모든 컴퓨터가 시뮬레이션을 실행하고 턴마다 커맨드를 주고받습니다.

모듈: `sc4j-net`은 시뮬레이션 없는 네트워크 계층입니다(패키지 `org.fogofwarlabs.sc4j.net`: 링크, 포트, `udp`, `reliable`, `transfer`, `discovery`). `sc4j-engine-net`은 그 위의 게임 계층입니다(`engine.net.transport`, `engine.net.lobby`, `engine.net.game`). `sc4j-beaconlink-api`에는 Beacon.Link와 커뮤니티 인터페이스(`beaconlink.api`, `beaconlink.api.community`)가, `sc4j-beaconlink-chat`에는 채널 채팅(`beaconlink.chat`)이 있습니다. `sc4j-net-nat`은 Beacon.Link 클라이언트와 런처를 위해 포트를 매핑하고 방화벽을 확인합니다. 모드는 이 모두를 `sc4j-engine`을 통해 받습니다.

- `GameNetwork<A>`: 포트로 나눠 쓰는 데이터그램 링크 하나(`DatagramPorts`), 주소의 와이어 형식(`AddressCodec`), 피어 도달 가능 여부(`PeerReachability`). `LanNetwork`는 UDP 소켓 하나입니다(호스트는 포트 6120, `LanNetwork.DEFAULT_PORT`). `LinkNetwork`는 Beacon.Link 세션입니다. 포트: 1 로비, 2 게임, 3 전송, 4 방 탐색, 5 게임 메시지. 16부터 255(`GameNetwork.FIRST_MOD_PORT`)는 모드의 것입니다.
- LAN의 게임 데이터그램: `GameNetwork.isAuthenticated()`는 `LanNetwork`에서 `false`, `LinkNetwork`에서 `true`입니다(채널이 암호화됨). 자체 인증이 없는 네트워크에서는 호스트가 시작할 때 32바이트 방 키를 뽑아 시작 메시지와 함께 보냅니다. 그 뒤 모든 게임 데이터그램 끝에 16바이트 태그(포트의 키로 만든 HMAC-SHA256의 앞부분. 포트의 키는 방 키로 만든 포트 번호의 HMAC-SHA256, `AuthenticatedDatagramLink(link, key, port)`)가 붙고, 올바른 태그가 없거나 다른 포트의 태그가 붙은 데이터그램은 버려집니다. 게임 포트의 태그는 `NetworkGameStart.createTransport`가 붙이고, 메시지 링크 같은 게임의 다른 링크에는 `createAuthenticatedLink(link, port)`가 그 포트의 태그를 붙이며, `isAuthenticatedByRoomKey()`로 확인합니다. 태그는 로비에 참여하지 않은 컴퓨터를 막을 뿐이며, 로비 자체는 암호화되지 않습니다.
- `ReliableStream`, `ReliablePort`, `MessageFraming`: 어떤 링크 위에서든 순서와 확인 응답이 있는 메시지(로비가 사용). `RoundTripEstimator`가 재전송 시간을 정합니다. 스트림은 상대에게서 10초 동안 데이터그램을 받지 못하면 실패합니다(`ReliableStream.TIMEOUT_MILLIS`). `ReliableStream.NO_TIMEOUT`으로 만든 스트림(`new ReliableStream(link, remote, clock, timeoutMillis)`, `new ReliablePort(link, clock, accepting, timeoutMillis)`)은 실패하지 않으며, 상대가 사라졌는지는 소유자가 정합니다. 스트림을 받아들이지 않는 포트는 자기가 닫은 스트림의 상대가 그 뒤에 보내는 데이터그램마다 닫기로 답하므로, 닫기를 놓친 상대도 그것을 알게 됩니다.
- `RoomDirectory<A>`(패키지 `discovery`): `publish(RoomDescription, password)`는 `PublishedRoom`을, `search()`는 `RoomSearch<A>`를(`getRooms()` 자기 정체성, `getOtherRooms()` 다른 버전과 `FoundRoom.getJoinRefusal()`, `isComplete()`), `join(room, password)`는 `RoomJoin<A>`를 반환합니다. 소유자가 `poll()`을 호출합니다. `LanRoomDirectory(network, clock, identity)`는 루프백과 모든 브로드캐스트 주소의 포트 6120(또는 주어진 대상)에 스스로 질의합니다. `LinkRoomDirectory(linkNetwork)`는 Beacon.Link 위의 같은 것입니다. 입력한 주소에는 `RoomJoin.direct(address, password)`로 참가합니다. `RoomList<A>(directory, clock, searchIntervalMillis)`는 방 화면의 목록을 유지합니다. `update()`는 검색이 끝나는 즉시 그 방들을 받고, 마지막 검색 시작부터 간격(기본 없음)이 지나면 다음 검색을 시작합니다. `refresh()`는 바로 검색을 시작합니다. `RoomDescription`: 방, 호스트, 맵 이름, 멤버 수, 정원, 시작 여부, 비공개 여부, 최대 64바이트의 모드 데이터.
- `RoomState`(패키지 `lobby`): `GameSetup`의 초안이며 모든 멤버에게 같습니다: 맵, `RoomSlot`(`SlotState` `OPEN`, `CLOSED`, `HUMAN`, `COMPUTER`. 팀, 색, 진영), `RoomMember`(슬롯이 없는 멤버는 관전), 정원, `GameOptions`, `SessionRules`. `RoomChange.takeSlot`, `observe`, `ready`, `faction`, `team`, `color`. 호스트만: `slotState`, `swapSlots(first, second)`(두 슬롯이 차지한 것을 맞바꾸고 각 슬롯은 팀, 색, 진영을 유지. 옮겨진 멤버는 준비 해제), `map`, `option`, `options`, `rules`. `RoomRules`(기본 `StandardRoomRules`, 모드가 확장)가 `allows`, `resolve`(허용한 변경 대신 호스트가 적용할 변경. 예: 팀 요청을 호스트가 고른 슬롯에 배치하거나 맞바꾸기로 바꿈. 기본은 변경 그대로, `null`이면 적용 안 함), `isReadyToStart`, `createSetup(room, seed)`, 게시할 맵 이름(`describeMap`. 기본은 방의 `MapReference` 이름이며 방 목록에 보임), 게시할 모드 데이터(`describe`)를 정합니다. 모드의 옵션(턴 속도, 게임 속도)은 방으로 전하며 네트워크의 방 데이터로 전하지 않습니다. `RoomMember.getMapProgress()`(0부터 100)는 멤버가 방의 맵을 받은 정도입니다. 게스트가 내려받는 동안 보고하며(`MapExchange.getProgress()`) 모든 멤버가 방에서 봅니다.
- `LobbyHost(network, clock, identity, setupCodec, maps, rules, room, name, password)`와 `LobbyGuest(network, join, clock, identity, setupCodec, maps, name)`: 네트워크 로비 포트 위의 `GameLobby<A>`이며 엔진 표준 `GameStartSource<A>`. `request(RoomChange)`, `sendChat(text)`, `getChat()`, 호스트의 `kick(peer)`, `publish(directory, roomName)`(설명을 최신으로 유지하고 시작 때 철회), `isReadyToStart()`, `start(seed)`(`NetworkGameStart`). `JoinCheck`는 다른 프로토콜, 다른 정체성, 시작했거나 가득 찬 방, 틀린 비밀번호를 거부합니다(`JoinRefusal`). `getFailure()`(`LobbyFailure`: `REFUSED`, `HOST_UNREACHABLE`, `MEMBER_UNREACHABLE`, `CONNECTION_LOST`, `KICKED`)는 참가가 끝난 이유를 줍니다. `MapExchange`는 없는 맵을 전송 포트로 보냅니다(`LobbyMaps`. 기본 `FolderLobbyMaps`는 `context.createMapFolders()` 위에서 `maps/`의 맵을 다이제스트로 찾고 받은 맵을 `maps/downloads/`에 저장). `MeshCheck`(멤버끼리 연결하고 닿는 멤버를 보고하며, 호스트는 모든 쌍이 닿으면 시작)는 모드 자체 로비에서도 쓸 수 있도록 공개입니다. `setPeers(named)`는 피어마다 따로 연결하고, 네트워크가 연결을 거부한 피어는 피어 집합에서 빼며(`getRefusedPeers()`, 이후 호출이 연결할 때까지 닿지 않음으로 봄), 연결이 실패했거나 닫힌 이름 있는 피어를 다시 연결합니다.
- `NetworkGame<A>(source, clock, GameSource)`와 `NetworkGame<A>(source, clock, GameSource, NetworkGameFactory)`(패키지 `game`): `GameStartSource<A>`(`getStartSource()`, 기본은 로비) 위의 헤드리스 구동기. `poll()`은 네트워크, 시작 소스, 전송, 메시지, 시작 장벽을 순서대로 실행합니다. 시작 때 전송, 메시지, 시작 장벽을 만들고, 팩터리가 게임을 주는 첫 poll에서 게임, 시뮬레이션, 세션을 만듭니다(`NetworkGameFactory.createGame(start, games)`, 기본은 셋업에서 바로 만듦. 불러오기 전에 단계를 거치거나 poll 스레드 밖에서 불러오는 게임은 그때까지 `null`을 돌려주고, `isStarted()`, `runTick()`, `update()`는 그것을 기다립니다). 호스트 로비의 `start(seed)`, `runTick()`, `update()`, `leave()`(`DepartureReason.LEAVE`), `leave(reason)`(다른 머신은 이탈과 함께 이유를 받습니다. 게임이 생기기 전에는 전송으로 나가므로 다른 머신은 탈락이 아닌 이탈을 받고, 게임은 만들어지지 않습니다), `isFinished()`, `finish()`(이탈이 확인될 때까지 최대 2초 응답). `GameSource`는 `createGame(setup)`과 `getCommands()`를 주고, 팩터리는 선택적으로 게임을 만드는 시점, 게임 링크와 메시지 링크, 시간 제한, 세션의 확장 지점, 기록기, 자체 전송, 시뮬레이션, 입력 래퍼, 세션, 대기 정책을 줍니다. 시작 뒤에는 `getMessages()`와 `getStartBarrier()`가 게임의 `PeerMessages`와 `StartBarrier`를 줍니다. 세션이 탈락시킨 참가자는 메시지에서 빠지고, 나간 참가자는 마지막 메시지 뒤에 오는 자기 나가기로 메시지에서 이탈하며, 그렇지 않으면 세션이 이탈을 받고 2초 뒤에 빠집니다. `leave()`는 메시지에서도 나갑니다. 이 기계가 나갈 때까지 `poll()`은 게임 시계로 `STATISTICS_INTERVAL_MILLIS`(1초)마다 한 번 세션 통계(`NetworkSession.getStatistics()`)를 INFO로 기록합니다: `NETWORK GAME`과 로컬 참가자, 틱, 확정 틱, 입력 방식과 지연, 롤백, 다시 실행한 틱, 예측 실패, 멈춘 틱.
- `PeerMessages<A>`(패키지 `game`): 진행 중인 게임의 참가자 사이에 오가는 신뢰성 있는 바이트 메시지. 메시지 포트(`GameNetwork.MESSAGE_PORT`)에서 시작의 경로에 있는 다른 참가자마다 시간 제한 없는 `ReliableStream` 하나로 보냅니다. `PeerMessages.open(network, clock, start)`는 방 키 태그와 함께 포트를 열고, `new PeerMessages(link, clock, routes, localPeer)`는 호출자가 감싼 링크 위에서 동작합니다. `send(channel, bytes, recipients)`, `sendToAll(channel, bytes)`, `receive(channel)`(보낸 참가자, 채널, 바이트를 담은 `PeerMessage`. 가져갈 때까지 보관), `poll()`, `leave()`, `isDeparted(peer)`, `removePeer(peer)`, `close()`. 16 미만의 채널(`PeerMessages.FIRST_GAME_CHANNEL`)은 엔진의 것이고, 메시지는 최대 65535바이트이며, 메시지는 참가자를 스스로 탈락시키지 않습니다.
- `StartBarrier(messages, clock)`(패키지 `game`): 참가자들이 첫 틱 전에 함께 통과하는 이름 있는 단계. 예: 준비 단계. `report(stage)`, 메시지의 poll 뒤에 `poll()`, 이탈하지 않은 모든 참가자가 보고하면 `isPassed(stage)`, `getAwaitedPeers(stage)`, `getWaitingMillis(stage)`(이 머신이 보고한 뒤 지난 시간). 참가자를 탈락시키지 않습니다. 시간 제한이 있는 게임은 늦은 참가자를 직접 뺍니다(`PeerMessages.removePeer`. 데모는 연결이 끊긴 참가자에 대한 전송의 탈락 시간이 지나면 뺌).
- `DatagramLockstepTransport`(턴 방식 `ResendDelivery`, 틱 스탬프 방식 `RedundantDelivery`), `NetworkSession`(`LockstepSession`, `RollbackSession`): 입력. `SessionFactory.createNetwork`가 게임을 실행합니다. `RollbackSession`은 게임의 현재 틱 속도를 따릅니다: 지연 정책이 틱마다 그것을 봅니다(`DelayContext.getTickRate()`, `isTickRateChanged()`). 각 머신은 타임라인이 스냅샷을 찍는 간격을 스스로 정합니다(`NetworkGameFactory.getSnapshotInterval()`, `RollbackSession.setSnapshotInterval`, 기본은 매 틱 전): 롤백은 가장 가까운 이전 스냅샷을 복원해 롤백 깊이에 간격보다 한 틱 적은 수를 더한 만큼까지 실행하며, 지연 정책은 `TimelineCosts`에서 간격을 봅니다. 머신은 롤백마다 캡처한 상태 해시를 확인하게 할 수도 있습니다(`RollbackSession.setRestoreChecked`, `Timeline.setRestoreChecked`, 기본은 꺼짐). 이때 캡처와 복원마다 상태 해시를 한 번씩 더 계산합니다. 이탈, 대기, 탈락은 락스텝 코어의 `TurnBarrier`가 정하며 `InMemoryLockstepNetwork`에서도 같습니다. 전송의 대기 상태(`LockstepTransport.getWaitingState()`, `WaitingState`. 엔진 표준은 `WaitingPeers`)는 기다리는 참가자와 늦은 참가자, 카운트다운, 참가자마다의 `ConnectionState`(네트워크의 도달 가능 여부에서 옴), 늦은 참가자마다 사람이 탈락시킬 수 있을 때까지와 저절로 탈락할 때까지의 시간(`getDropRequestCountdownMillis`, `getDropCountdownMillis`. 없으면 `WaitingState.NO_COUNTDOWN`. `canRequestDrop`), 사람의 요청에 따른 탈락(`requestDrop`, `dropWaitingPeers()`)을 줍니다. 그 `WaitPolicy`는 늦은 참가자가 있는 동안 카운트다운을 멈출 수 있습니다(기본 `WaitPolicy.NEVER_HOLDS`). `WaitingPeers`는 `WaitingTimes`에 따라 기다립니다. 시간은 참가자를 처음 기다린 때부터 세고 참가자의 현재 연결 상태를 따릅니다: 언제 늦은 참가자가 되는지, 언제부터 사람이 탈락시킬 수 있는지, 언제 저절로 탈락하는지(`WaitingTimes.NEVER`는 저절로 탈락하지 않음). 엔진 표준(`WaitingTimes.STANDARD`, `TransportTimeouts.DEFAULTS`에 들어 있음): 2초 뒤 늦은 참가자. 연결되어 있지만 말이 없는 참가자는 20초 뒤부터 탈락시킬 수 있고 저절로 탈락하지 않습니다. 다시 연결 중인 참가자(`CONNECTING`)는 바로 탈락시킬 수 있고 최대 90초까지 기다립니다. 연결이 끊긴 참가자는 바로 탈락시킬 수 있고 60초 뒤 탈락합니다. 카운트다운(`getCountdownMillis`)은 늦은 참가자들의 다음 시간 중 가장 짧은 시간입니다: 탈락 요청 카운트다운이 도는 동안은 그 시간, 아니면 탈락 카운트다운, 둘 다 없으면 0. 엔진 `WaitingDialog`는 늦은 참가자마다 초를 보이는 행을 보이고, 사람이 누군가를 탈락시킬 수 있을 때만 탈락 버튼을 켭니다. 자체 규칙이 있는 게임은 `NetworkGameFactory.getTimeouts()`로 시간을 정합니다(`new TransportTimeouts(resendMillis, waitingTimes)`. 모든 상태에 같은 규칙은 `new WaitingTimes(overdue, dropRequest, drop)`, 상태마다는 `withDropTimes(state, dropRequest, drop)`). 멈춤 정책은 그 위에서 동작합니다. `leave(DepartureReason)`는 이탈과 함께 이유 코드를 보냅니다(`DepartureReason.NONE`, `LEAVE` 또는 게임 자신의 `DepartureReason.of(code)`).
- `SessionInputsWrapper`, `LockstepSession(simulation, wrapper, ...)`, `RollbackSession(simulation, wrapper, ...)`: 세션보다 먼저 시뮬레이션이 있는 게임(셋업 틱, 틱 리스너, 기록기)이나 명령 지점 앞뒤로 자체 단계가 있는 틱을 가진 게임은 입력 없이 만든 그 시뮬레이션(`new Simulation(game)`) 위에 세션을 만듭니다. 세션은 래퍼로 자기 입력을 한 번 감싸고(`SessionInputsWrapper.wrap`; `SessionInputsWrapper.NONE`은 그대로 실행) 모든 틱을 감싼 입력으로 실행합니다: 틱을 실행할 때마다 감싼 입력은 세션의 `prepare`를 가장 먼저, `submitInputs`를 명령 지점이 끝나기 전에 아무 싱크로 한 번 호출합니다. 세션은 틱을 준비할 때 그 틱의 상태 해시를 구하고 확정된 틱마다 자기 명령으로 기록하므로, 명령을 다른 틱에 실행하는 래퍼는 자기 기록을 따로 둡니다. 입력을 넘기지 않은 틱은 거부합니다. 스냅샷을 찍을 수 없는 게임(`Game.canSnapshot()`)은 `InputMode.DELAY`로만 실행됩니다: 지연 정책의 선택은 모두 DELAY로 제한되고, DELAY를 허용하지 않는 규칙은 세션이 거부합니다.
- 계층 교체: 계층마다 엔진 표준과 교체 지점이 있습니다. 시작: 로비 대신 `NetworkGameStart`(공개 생성자)를 만드는 `GameStartSource<A>`. 전송: `NetworkGameFactory.createTransport(start, network, clock)`(기본은 팩터리의 대기 정책을 단 시작의 `DatagramLockstepTransport`). 자체 대기 규칙이 있는 전송은 `WaitingState`를 구현합니다. 게임: `createGame(start, games)`(이 머신의 게임을 만드는 시점). 시뮬레이션과 입력: `createSimulation(game)`, `getInputsWrapper()`. 세션: `createSession(simulation, start, transport, commands)`(기본은 팩터리의 규칙, 정책, 예측, 스냅샷 간격으로 만든 `NetworkGameStart.createNetworkSession`). 게임 자신의 세션은 `NetworkSession`을 구현합니다. 클라이언트: 자체 네트워크를 돌리는 게임은 `SessionFactory.createNetwork(driver, commands, localPlayer, outgoing, status)`에 `SessionStatus`를 넘기므로 `GameScreen`과 `WaitingDialog`가 그 대기를 보여 줍니다.
- 공유 상태 해시: 기계가 자기 플레이어에게 보여 주는 것처럼 틱 코드가 실행되는 기계에 따라 쓰는 상태는 기계 범위의 부분에 둡니다(풀은 `GameDefinition.Builder.setPoolScope(kind, PoolScope.MACHINE)`, `StateHashContributor`인 등록된 시스템은 `setSystemScope(systemKey, SystemScope.MACHINE)`; `GameDefinition.getPoolScope`, `getSystemScope`, `Game.hasMachineState()`. 모든 종류는 12장에 있음). `Game.computeSharedStateHash()`와 `Simulation.computeSharedTickHash()`는 기계 부분을 뺍니다. 네트워크 세션은 이 해시를 교환하고 리플레이는 이 해시를 기록하고 확인하므로, 기계 부분이 다른 기계끼리도 동기화를 유지합니다. `Game.computeStateHash()`, 주기 해시(`Simulation.setHashListener`), 스냅샷과 그 확인은 전체 해시를 씁니다. 기계 부분이 없으면 두 해시는 같으며, 공유 풀의 공유 열은 기계 풀을 가리키지 않습니다(`Game.create`가 거부함).
- 세션 로그: `RollbackSession`은 시작할 때의 지연과 모드, 그것이 바뀔 때마다, 스냅샷을 찍을 수 없는 게임의 DELAY 제한을 기록하고, 두 세션 모두 이탈을 INFO로 기록합니다. 예측 실패와 롤백은 DEBUG로 남고 `SessionStatistics`(`NetworkSession.getStatistics()`)에 집계되며, 게임이 자기 주기로 그것을 기록합니다.
- 롤백 아래의 기계별 상태: 카메라, 포인터, 키 상태처럼 클라이언트가 틱마다 앞서 넣고 틱 코드가 읽는 값은 `MachineInputSource`(`writeMachineInputs`, `readMachineInputs`)를 구현한 시스템에서 옵니다(시스템이 아닌 부분은 첫 정규 틱 전에 `Game.getMachineInputs().addSource`로 더함). 게임의 `MachineInputRecord`는 틱마다 첫 실행에서 그 값을 기록하고 다시 실행할 때마다 적용하며(`Simulation.isRerun()`, 프론티어 `Simulation.getFrontierTick()` 아래의 틱), 복원 때의 현재 값은 다음 첫 실행에 들어갑니다. 이 기계의 화면 표시처럼 틱 코드도 쓰는 로컬 상태에 클라이언트가 틱 사이에 쓰는 것은 `Game.getLocalActions().run(action)`(`LocalAction`, `LocalActionJournal`)을 거칩니다: 틱 사이에는 기록이 적용하고 보관하며, 틱 안이나 기록을 다시 적용하는 중에는 적용만 하고, 복원 뒤에는 보관한 동작을 그 틱 전에 다시 적용합니다. 틱 실행 전에 게임을 읽는 드라이버는 먼저 `Simulation.prepareTick()`을 부릅니다(타임라인이 그렇게 함). `Simulation.confirm(ticks)`는 어떤 복원도 닿지 않는 것을 버리고, `confirmEffects(ticks)`는 효과만 확정하며(뒤로 탐색하는 리플레이 플레이어), `Simulation.dropCourse()`는 되감은 뒤의 진행을 버립니다(`Timeline.truncate`가 부름). `TickEffects.submitConfirmed(tick, source, kind, effect)`는 결과 화면 같은 효과를 그 틱이 확정될 때까지 들고 있고, `submit(tick, source, kind, effect, matchWindow)`는 재시뮬레이션 중에 같은 출처와 종류의 더 늦은 제출이 프론티어 뒤의 틱에서도 창 안에서 사라진 긴 효과(예: 음악)를 이어받게 해 멈추지도 다시 시작하지도 않게 합니다(`getTakenOverCount()`). 아무 제출도 이어받지 않은 효과는 재시뮬레이션이 프론티어와 창을 모두 지나면 취소됩니다.
- `TransferService.open(network, clock)`: 이어받기와 다이제스트 확인이 있는 페이로드(맵, 리플레이) 전송.
- Beacon.Link(`ModRun.getServices().findBeaconLink()`): 인터넷 방과 커뮤니티. 실패 값(`JoinRefusal`, `ChannelFailure`, `LinkFailure`)에는 번역 키(`getTranslationKey()`)가 있습니다.
- `LockstepTransport.receiveTurns()`는 다음 수신까지 목록과 턴을 다시 쓸 수 있습니다. `sendTurn`은 바이트를 복사합니다. `TurnExchange.exchange(turnsInTransit)`는 턴 단계 하나를 돌리고, `sendMissingTurns(turnsInTransit)`는 수신 없이 전송 중인 로컬 턴을 채웁니다(기다리는 단계나 턴 단계가 없는 프레임용).

데모: [`DemoLobby`](../mods/demo/src/main/java/org/fogofwarlabs/sc4j/demo/net/DemoLobby.java), [`DemoRoomRules`](../mods/demo/src/main/java/org/fogofwarlabs/sc4j/demo/net/DemoRoomRules.java), [`DemoChat`](../mods/demo/src/main/java/org/fogofwarlabs/sc4j/demo/net/DemoChat.java), [`DemoNetworkTask`](../mods/demo/src/main/java/org/fogofwarlabs/sc4j/demo/DemoNetworkTask.java), [`DemoNetworkSettings`](../mods/demo/src/main/java/org/fogofwarlabs/sc4j/demo/net/DemoNetworkSettings.java). 네트워크 코드는 127.0.0.1에서만 테스트합니다.

### 14.1 Beacon.Link 방

명령줄에 시드 출처(`--seeds <file>`, `--seed <host:port>`, `--peers <file>`)가 없으면 `ModServices.findBeaconLink()`는 `null`입니다. `--account <dir>`는 계정을 정하며, 없으면 게스트 `Guest`(`BeaconLink.GUEST_NAME`)입니다. 런처는 이 모두를 넘깁니다. `BeaconLink.open()`은 계정의 연결 하나인 `BeaconLinkSession`을 반환합니다(`getParticipant()`: `LinkParticipant`, 플레이어와 연결 번호). 호출은 작업을 시작하기만 하며, 세션의 스레드가 루프에서 `poll()`을, 끝에 `close()`를 호출합니다. `getFailure()`(`LinkFailure`)는 노드에 닿지 못한 이유를, `getNodes()`는 노드마다의 상태를 줍니다. `getConnectivity()`(`LinkConnectivity`)는 다른 플레이어와의 직접 연결이 될 만한지 알려 주며, 노드가 세션을 서로 다른 포트로 관찰하면 `RESTRICTED`입니다([프로토콜](beaconlink/protocol.ko.md#등록과-관찰된-주소)).

- **호스트**: `publishRoom(description, password)`(빈 비밀번호는 공개 방)는 `HostedRoom`(`PublishedRoom`)을 반환합니다: `getState()`(`PUBLISHING`, `PUBLISHED`, `WITHDRAWN`, `FAILED`), `update(description)`, 확인을 통과한 참가자마다 `acceptChannel()`, `withdraw()`. 방 이름과 맵 이름은 각각 UTF-8 최대 48바이트이며, 광고에는 호스트 이름이 없습니다.
- **검색**: `searchRooms()`는 `LinkRoomSearch`(`getFailure()`가 있는 `RoomSearch<LinkParticipant>`)를 반환합니다. `FoundRoom`은 호스트, 설명, `isJoinable()`, `isPrivate()`, `getIdentity()`(모드 id와 버전), `getLatencyEstimate()`(`LatencyEstimate.getLatencyClass()`: 100 ms까지 `GOOD`, 200 ms까지 `FAIR`, `POOR`, `UNKNOWN`)를 줍니다.
- **참가**: `joinRoom(room, password)`는 `ParticipantChannel`을 엽니다: `CONNECTING` 다음 `OPEN`, 또는 `ChannelFailure`와 함께 `CLOSED`. `JOIN_REFUSED`에는 `JoinRefusal`이 따릅니다.
- **플레이**: `new LinkNetwork(session)`은 세션의 `GameNetwork`입니다(`LinkOverlay` 위의 참가자 단위 데이터그램, 포트당 최대 1023바이트, 신뢰성 없음). 포트는 LAN과 같습니다. `LinkRoomDirectory`는 확인을 통과한 참가자를 `LinkAdmission`에 넘기고(`new LinkRoomDirectory(network, admission)`: 멤버 수 제한, 게임이 멤버마다 정하는 데이터. 받아들인 참가자는 오버레이에 들어가고 거절한 참가자의 채널은 닫힙니다. 받아들였지만 오버레이가 받지 못한 참가자의 채널도 닫히며, 폴은 예외를 던지지 않고 기록한 뒤 `LinkAdmission.onAdmissionFailed`에 알립니다) 채널의 거부를 참가의 거부로 바꿉니다. 참가는 채널의 상태와 실패를 가진 `LinkRoomJoin`입니다(`getState()`, `getFailure()`). `LinkNetwork`는 포트를 열거나 피어에 닿을 때만 세션의 오버레이를 읽습니다. `LobbyHost`, `LobbyGuest`, `NetworkGame`은 LAN에서와 같이 동작합니다.

데모: `DemoLobby`, [`BeaconLinkScene`](../mods/demo/src/main/java/org/fogofwarlabs/sc4j/demo/client/BeaconLinkScene.java), `DemoNetworkTask`.

### 14.2 Beacon.Link 커뮤니티

`BeaconLinkSession.getCommunity()`는 `CommunitySession`을 반환합니다.

- **접속 상태**: `getSelf()`, `setStatus(PlayerStatus)`(`AVAILABLE`, `AWAY`, `IN_ROOM`, `IN_GAME`), `setAwayText`(UTF-8 최대 32바이트), `setAppearOffline`. `getPresence(player)`는 플레이어의 연결들을 합친 `PlayerPresence`를 줍니다: 이름과 태그, 상태, 모드 id와 버전, `canPlayTogether()`, 채널, 자리 비움 문구, 지연 추정, 장치 수.
- **채팅**: `joinChannel(name)`(동시에 최대 4개, 모든 모드가 공유)은 `ChatChannel`을 반환합니다: `say`, `emote`(UTF-8 최대 255바이트. 다섯 줄 연속 뒤에는 초당 한 줄), `getLines()`, `getMembers()`, `leave()`. `listChannels()`.
- **귓속말**: `whisper(player, text)`. 결과(`DELIVERED`, `NOT_ONLINE`)는 리스너로 옵니다.
- **친구와 무시한 플레이어**: `addFriend`, `removeFriend`(친구 최대 16명), `ignore`, `unignore`, `isIgnored`. 목록은 계정에 속하며, 무시한 플레이어의 줄과 귓속말은 버리고 그 방은 모드가 숨깁니다.
- **리스너**: `addListener(CommunityListener)`: `onChatLine`, `onMembersChanged`, `onWhisper`, `onWhisperResult`. `poll()` 안에서 호출됩니다.

`BeaconLinkSession.signOutOtherDevices()`는 계정의 다른 연결을 끝냅니다. `ChannelChat`(`beaconlink.chat`, `sc4j-beaconlink-chat`)이 채널 채팅을 실행합니다. `CommunityText`는 커뮤니티 텍스트를 번역 키(`community.*`, `getTranslationKey()`)로 가리키고 카탈로그(`community.properties`, `_ko`, `_zh`. 다른 언어는 영어)에서 읽습니다. 커뮤니티 화면은 방 목록 필터 `RoomFilter`(`engine.app.lobby`, `sc4j-engine`), 위젯 `ChatLogBox`와 `TableBox`(`engine.client.ui`, `sc4j-engine-client`), 호스트한 맵 목록 `RecentMaps`(`engine.map.storage`, `sc4j-engine-sim`)를 씁니다. 와이어: [프로토콜 참조](beaconlink/protocol.ko.md). 공개 피어: [운영 가이드](beaconlink/operator.ko.md).

## 16. 빌드, 설치, 실행

- **설치**: jar를 `<install>/mods/`에 넣습니다. 런처는 `READY`, `WARNING`(고칠 설정), `ERROR`(망가진 jar나 매니페스트, 지원하지 않는 엔진 버전, 없는 그림, 중복 id, `requires`의 모드가 없거나 낮은 버전)로 보여 줍니다.
- **런타임**: `sc4j-runtime --mod <jar> [--install <dir>] [--settings <json>] [--storage <dir>] [--log <dir>] [--account <dir>] [--seeds <file>] [--seed <host:port>]... [--peers <file>] [--no-port-mapping] [--launcher-link <file>] [--translation-preset <id>] [--translation-device automatic|cpu] [--language <tag>] [--task <name>] [--replay <file>] [--join <host:port>|beaconlink:<room id>] [--input-script <file>] [--tool <id>] [-- <mod or tool arguments>]`(`--help`). 종료 코드: 0 정상, 1 실행 실패, 2 명령줄이나 설정 오류, 3 모드 로드나 검증 실패이며, 끝까지 실행된 도구는 자기 종료 코드를 줍니다. 명령줄과 종료 코드는 `sc4j-runtime-link` 모듈의 한 계약(`RuntimeArguments`, `RuntimeExitCode`)이며 런처가 쓰고 런타임이 읽습니다. 로그: `<install>/userdata/logs/<id>/sc4j.log`.
- **런처**: 모드의 설정, 저장 폴더, 로그 폴더와 런처의 표시 언어(`--language`)로 런타임을 시작합니다.
- **릴리즈 상태**: 런타임은 모드에 엔진의 새 SC4J 릴리즈 확인 상태를 줍니다(`ModRun.getServices().findReleaseStatus()`, `sc4j-catalog`의 `ReleaseStatus`, 테스트와 도구에서는 `null`). 상태는 모드가 처음 물을 때 자기 스레드에서 최신 릴리즈를 한 번 읽으므로(`getState()`: `CHECKING`, `UP_TO_DATE`, `UPDATE_AVAILABLE`, 읽기에 실패하면 `UNKNOWN`. `getLatestVersion()`, `getRunningVersion()`), 메뉴는 프레임마다 묻고 자기 확인을 돌리지 않습니다. 런처가 시작한 실행은 런처 링크로 런처 자신의 확인 결과를 받고(`ReleaseStatus.ofReader`의 `ReleaseReader`, 릴리즈 서비스 `ReleaseCodecUtils.SERVICE_NAME`) 런처가 확인하지 않았을 때만 릴리즈를 직접 읽습니다. 테스트는 `ModHostOptions.builder(install).setReleaseStatus(ReleaseStatus.of(running, state, latest))`로 고정된 상태를 줍니다.
- **네이티브 라이브러리**: 런타임은 네이티브 백엔드가 로드되기 전에 라이브러리를 읽을 곳을 정합니다(LWJGL, FFmpeg와 CTranslate2의 JavaCPP, llama.cpp, 스크립트의 wasmtime): 런타임 폴더의 `lib/natives`, 캐시는 그 `.cache`. 모드 플러그인은 `run`과 모드 테스트용으로 스크립트 호스트의 네이티브 파일을 준비합니다(13장). 이미 정해진 속성(시작 스크립트, Gradle 작업, 명령줄)은 그 값을 지킵니다. 모드는 네이티브 라이브러리 속성을 정하지 않습니다.
- **모드 도구**: `SC4J.bat tool <mod id> <tool id> [arguments]`(Linux와 macOS는 `SC4J`, Windows 콘솔은 `SC4J-cli.exe`)는 호출한 곳의 현재 폴더에서 `--tool <tool id> -- <arguments>`로 런타임을 시작합니다. 런타임은 게임처럼 모드를 로드하고 클라이언트 대신 모드가 등록한 `ModTool`(`int run(ModRun, List<String>)`)을 실행합니다. 도구의 인수는 모드의 인수가 아니며(`ModContext.getArguments()`는 빈 목록), 반환값이 종료 코드입니다. `tool`은 설치된 모드의 도구를 설명과 함께, `tool <mod id>`는 한 모드의 도구를 보여 줍니다.

## 17. API와 버전

자세히: [엔진 API 정책](api-policy.ko.md).

- API는 `sc4j-base`, `sc4j-install`, `sc4j-mod-manifest`, `sc4j-engine-core`, `sc4j-engine-asset`, `sc4j-engine-sim`, `sc4j-net`, `sc4j-beaconlink-api`, `sc4j-beaconlink-chat`, `sc4j-engine-net`, `sc4j-engine-client`, `-client-lwjgl`, `-client-ffmpeg`, `sc4j-engine-script`, `sc4j-engine`, `sc4j-catalog`, `sc4j-translate`의 public, protected 클래스와 멤버이며 `api/*.api`에 나열됩니다. 각 클래스의 Javadoc이 계약입니다.
- API가 아닌 내부 요소(`@ApiStatus.Internal`): `engine.client.lwjgl` 아래 패키지(`gl`, `glfw`, `openal`, `stb`, `windows`). 대신 `engine.client.platform`(`ClientPlatform`, `PlatformExtras`), `engine.client.render`(`HostWindow.getGraphicsDevice()`), `engine.client.audio`(`ClientPlatform.openAudio()`), `engine.client.host` 인터페이스(`ClientPlatform.createHost()`. `HostWindow`: `createInput`, `isKeyDown`, `setPointerMode`, `createCursorSurface`, 포커스, 클립보드, 끌어다 놓은 파일, `getTextInputMethod`. `SystemPointerSpeed`, `HostTickClock`)를 씁니다.
- SC4J 버전은 유의적 버전이며, 그 `MAJOR.MINOR`가 엔진 API 버전(`EngineVersion.CURRENT`)입니다. 모드 플러그인이 이 값을 매니페스트의 `engine` 필드에 씁니다. major는 모드를 깨뜨릴 수 있고 minor는 추가만 합니다. 0.x에서는 무엇이든 바뀔 수 있으며 `.api` 차이로 드러납니다.
- 시뮬레이션 결과가 바뀌면 적어도 minor 버전을 올립니다. 리플레이와 저장 게임은 엔진 버전 사이에 호환되지 않습니다.

## 18. 에셋의 라이선스

- 자기 작업물이나 모드에 담아 재배포할 수 있는 라이선스의 자료(CC0, 또는 조건을 지킬 수 있는 라이선스)를 씁니다. 라이선스 파일과 고지문을 jar에 넣고, 요구되는 표기를 매니페스트의 `license`와 `description`에 넣습니다. 데모: [`mods/demo/THIRD-PARTY.md`](../mods/demo/THIRD-PARTY.md), `demo.jar`에 들어 있음.
- 다른 게임 설치본의 파일은 jar나 저장소에 넣지 않습니다. 실행할 때 폴더 설정(3장)으로 읽습니다.

## 19. 모드 테스트

- 테스트 프로세스 안: `testImplementation testFixtures('org.fogofwarlabs.sc4j:sc4j-engine:<version>')`이 `TestModHost`를 줍니다. `TestModHost.open(TestModHost.readManifest(MyMod.class), new MyMod(), folder, arguments...)`는 임시 폴더를 설치본으로 삼아 엔진의 `ModHost`로 모드를 띄웁니다(jar도 가짜 구현도 없음). 그다음 `host.launch(...)`, `host.runTool(...)`이나 화면 밖 클라이언트(10장)를 씁니다. `ModHost.open(JarModSource.read(jar), TestModHost.createOptions(folder).build())`는 빌드한 jar를 런타임처럼 자체 클래스 로더에서 띄웁니다.
- 입력 스크립트: 런타임의 `--input-script <file>`은 텍스트 파일의 창 입력을 클라이언트 실행에 넣습니다. 한 줄에 한 단계입니다(`wait N`, `pause MS`, `key NAME [shift+ctrl+alt]`, `keydown`, `keyup`, `keyrepeat`, `type TEXT`, `move X,Y`, `click X,Y [left|right|middle]`, `press`, `release`, `scroll N`, `shot FILE`, `exit`. 좌표는 프레임버퍼에 대한 비율이고 `#`은 주석입니다). 이벤트는 창 입력과 같은 경로로 가고, 스크립트가 누르고 있는 키는 `SceneClient.isKeyDown`에서 눌린 키로 셉니다. 형식이 잘못된 스크립트는 종료 코드 2로 실행을 끝냅니다. 테스트에서는 `SceneClient.runInputScript(InputScript.parse(lines))`로 화면 밖 클라이언트에 스크립트를 실행합니다.
- 테스트 프로세스 밖: jar를 임시 설치본에 설치하고 `--task simulate`를 두 번(`--record` 한 번), 그 리플레이로 `--task play-replay`를 실행해 틱 해시를 비교합니다. `--task network-test`는 한 프로세스에서 네트워크 게임을 확인합니다.
- 배포되는 테스트 픽스처([API 정책](api-policy.ko.md#1-api란)): `TestModHost`(`sc4j-engine`), `ManualNetworkClock`(`sc4j-net`), `RecordingCommunitySession`, `RecordingBeaconLink`(`sc4j-beaconlink-api`), 127.0.0.1에서 NAT를 에뮬레이션하는 `ClientScenario`(`sc4j-beaconlink`), `FakeInstallationRecords`(`sc4j-install`).
- 이 저장소 안: `TestModHost`로 띄운 데모와 그 jar(`DemoModTest`), 화면 밖 클라이언트(`DemoClientScenario`), 런타임 JVM 둘(`determinismCheck`).

## 20. 하나의 애플리케이션 모델

프로세스는 엔진이 가집니다. 모드는 부품을 등록하며 루프나 `main`을 두지 않습니다.

| 실행 | 실행되는 것 |
|---|---|
| 창(`--task` 없음) | 클라이언트 플랫폼 위의 `ClientShell`: 엔진 설정으로 연 창과 장치, `SceneClient` 위의 모드 `ClientFactory` 씬, 설정의 수직 동기화와 프레임 제한 아래 `ClientHost.run`의 프레임 |
| `--task <name>` | 그 이름의 모드 `HeadlessTask`, 없으면 게임을 등록한 모드의 엔진 기본 태스크 |
| `--tool <id>` | 모드의 `ModTool` |

클라이언트가 없는 모드는 헤드리스 태스크만 실행하고, 게임이 없는 모드는 자체 태스크만 가집니다.
