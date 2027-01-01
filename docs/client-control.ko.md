# 클라이언트 제어

[English](client-control.md) | **한국어**

테스트 도구, 봇, 맵 검사기 같은 외부 프로그램은 WebSocket과 JSON으로 모드의 클라이언트를 제어합니다. 게임을 틱 단위로 진행하고, 입력을 보내고, 스크린샷을 받고, 스크립트 코드를 실행합니다. 모드에서 할 일: [모드 제작 가이드 2.13.1절](mod-guide.ko.md#2131-외부-프로그램으로-클라이언트-제어하기).

제어 포트는 [Chrome DevTools Protocol](https://chromedevtools.github.io/devtools-protocol/)의 메시지 형식과 메서드 일부를 씁니다. 모드는 도메인과 스크립트 함수를 추가할 수 있으며, 그 설명은 모드의 문서에 있습니다.

## 1. 용어

| 용어 | 뜻 |
|---|---|
| 틱 | 게임 시뮬레이션의 한 단계 |
| 진행 | `Game.advance` 요청이나 `control.advance`, `control.press`, `control.click`이 실행하는 틱들 |
| 표시된 게임 | 클라이언트가 보여 주는 게임. 로컬 게임, 리플레이, 네트워크 게임 중 하나 |
| 정지 | 진행이나 `Game.resume`이 있을 때까지 표시된 게임이 틱을 실행하지 않는 상태 |
| 나가기 | 표시된 게임을 닫고 메인 메뉴 등 다른 화면을 표시하는 것 |
| 클라이언트 시간 | 클라이언트가 애니메이션, 메뉴, 틱의 속도에 쓰는 시간(5절) |
| 호스트 시간 | 컴퓨터의 시간 |
| 도메인 | 메서드나 이벤트 이름에서 점 앞의 부분. 예: `Game` |

## 2. 실행 시작

1. SC4J 설치 폴더의 런타임을 모드와 `--control`로 시작합니다:

   ```
   <install>\runtime\bin\sc4j-runtime.bat --mod <install>\mods\my-mod.jar --control 0 --hidden
   ```

   Linux와 macOS의 시작 스크립트는 `<install>/runtime/bin/sc4j-runtime`입니다.
2. 런타임의 표준 출력에서 `SC4J control: ws://127.0.0.1:<port>/<id>` 줄이 나올 때까지 읽습니다.
3. 이 주소에 WebSocket으로 연결합니다.

결과: 클라이언트가 실행되고, 각 게임은 첫 틱 전에 정지합니다.

| 옵션 | 효과 |
|---|---|
| `--control <port>` | `127.0.0.1`에 제어 포트를 엶. `0`이면 빈 포트를 씀. `--input-script`, `--task`, `--tool`과 함께 쓸 수 없음 |
| `--hidden` | 창을 표시하지 않고 소리를 재생하지 않음. 스크린샷과 입력은 창이 있을 때와 같음 |
| `--replay <file>` | 모드가 리플레이를 재생하면 메인 메뉴 대신 리플레이를 엶 |
| `--join <host:port>` | 메인 메뉴 대신 이 주소의 방에 참가함(모드가 지원하는 경우) |
| `--allow <permission>` | 이 실행 동안 모드에 권한을 허용함. 런처 없는 실행에서는 사용자가 항상 허용한 권한 외의 다른 권한이 거부됨 |
| `-- <arguments>` | 모드의 인수 |

모든 옵션: [모드 제작 가이드 4.4절](mod-guide.ko.md#44-런타임-명령줄).

- 주소 줄은 클라이언트가 첫 씬을 열고 스크립트 머신이 준비된 뒤 한 번 출력됩니다. `<id>`는 실행마다 다릅니다.
- 표준 출력에는 주소 줄의 앞뒤로 로그 줄도 나오며, 경고와 오류는 표준 오류로 나옵니다. 파이프가 가득 차면 클라이언트가 멈추므로, 프로그램은 클라이언트가 끝날 때까지 두 스트림을 모두 읽어야 합니다.
- 클라이언트를 직접 시작하지 않았지만 포트를 아는 프로그램은 `http://127.0.0.1:<port>/json/version`의 `webSocketDebuggerUrl` 속성에서 주소를 읽습니다. 포트는 첫 씬보다 먼저 열립니다. 첫 프레임 전에 보낸 요청은 첫 프레임에서 처리됩니다.
- 클라이언트는 `Game.quit`를 받거나, 창이 닫히거나, 모드가 끝낼 때 종료됩니다. 연결이 닫혀도 종료되지 않습니다.
- 프로그램은 시작 스크립트 없이 Java를 직접 시작할 수도 있습니다. `<install>/runtime/bin/sc4j-runtime.launch` 파일에 Java 인수가 UTF-8로 한 줄에 하나씩 있습니다:
  1. `<install>/runtime/.cache/tmp` 폴더가 없으면 만듭니다. Java가 임시 파일에 쓰는 폴더(`java.io.tmpdir`)이며, Java는 이 폴더를 만들지 않습니다. 시작 스크립트는 만듭니다.
  2. 각 줄의 `${APP_HOME}`을 `<install>/runtime`의 절대 경로로 바꿉니다.
  3. `<install>/java/bin/java`를 이 줄들을 인수로 하고 그 뒤에 런타임의 옵션을 붙여 시작합니다. 설치 폴더에 `java` 폴더가 없으면 JDK 25를 씁니다. Java는 `${APP_HOME}`을 바꾸지 않으므로 `java @sc4j-runtime.launch`는 동작하지 않습니다.

  이렇게 시작한 프로세스가 곧 클라이언트입니다. `sc4j-runtime.bat`는 클라이언트를 자식 프로세스로 실행하므로, 스크립트의 프로세스만 끝내면 클라이언트는 계속 실행됩니다.

| 종료 코드 | 뜻 |
|---|---|
| 0 | 정상 종료 |
| 1 | 실행 실패. 예: 포트가 이미 사용 중(`The control port 9222 cannot be opened: ...`) |
| 2 | 명령줄이나 설정의 오류 |
| 3 | 모드를 불러올 수 없음 |

## 3. 요청과 응답

요청은 JSON 객체 하나를 담은 텍스트 메시지입니다. `id`는 프로그램이 정하는 정수이고 `method`는 메서드의 이름입니다. 필수 매개변수가 없으면 `params`를 생략할 수 있습니다.

```json
{"id": 1, "method": "Game.advance", "params": {"ticks": 100}}
```

응답에는 같은 `id`와, `result`나 `error` 중 하나가 있습니다:

```json
{"id": 1, "result": {"ticksRun": 100, "tick": 100, "stoppedBy": "ticks"}}
{"id": 1, "error": {"code": -32602, "message": "'ticks' must be a whole number of 1 or more."}}
```

이벤트에는 `id`가 없습니다:

```json
{"method": "Game.ended", "params": {"reason": "finished", "message": "The replay is finished.", "tick": 5000, "details": {}}}
```

- 요청은 도착한 순서대로 시작됩니다. 응답의 순서는 다를 수 있습니다. 예를 들어 `Game.getState`의 응답이 먼저 보낸 `Game.advance`의 응답보다 먼저 올 수 있습니다. 응답과 요청은 `id`로 짝지으세요.
- 앞 요청의 응답이 오기 전에 다음 요청을 보낼 수 있습니다. 진행 중에 보낸 `Game.hold`는 그 진행을 취소합니다.
- 요청에는 시간 제한이 없습니다. 클라이언트가 종료될 때 완료되지 않은 요청은 오류를 받거나, 응답 없이 연결이 닫힙니다.
- 알 수 없는 매개변수는 무시됩니다. 값이 `null`인 매개변수는 `tickTimeLimit`(6.1절)을 제외하고 없는 것으로 처리됩니다.
- JSON 객체가 아니거나, `id`가 숫자가 아니거나, `method`가 텍스트가 아닌 메시지에는 응답이 없습니다.
- 클라이언트로 보내는 메시지는 최대 16 MiB입니다. 더 긴 메시지나 바이너리 메시지를 보내면 연결이 닫힙니다.

## 4. 프레임 안의 순서

클라이언트는 프레임이 시작될 때만 요청을 처리합니다. 프레임마다 다음 순서로 동작합니다.

1. 요청을 도착한 순서대로 처리하고 응답을 보냅니다. `Game.advance`, `Page.captureScreenshot`, `awaitPromise`가 있는 `Runtime.evaluate`의 응답은 나중에 보냅니다.
2. 클라이언트 시간을 설정합니다.
3. 씬을 갱신합니다. 이때 게임의 틱을 실행하고 이 프레임의 입력을 처리합니다.
4. 프레임을 그립니다.
5. 이 프레임에서 멈춘 `Game.advance` 요청과 `Page.captureScreenshot`의 응답을 보냅니다.

- 진행은 프레임마다 최대 한 틱을 실행합니다. 진행 중의 프레임은 마지막 프레임만 그리며, 대기 중인 스크린샷이 있어도 같습니다. 따라서 마지막 틱의 프레임은 `Game.advance`의 응답 전에 그려집니다. 최소화된 창은 프레임을 그리지 않습니다.
- 진행이 네트워크 게임의 다른 참가자를 기다리는 동안(5.1절)에는 호스트 시간으로 약 100 ms마다 프레임 하나를 그립니다.
- `Game.advance`와 함께 보낸 `Game.getState`는 진행의 첫 틱 전에 처리될 수 있습니다. 틱을 실행한 뒤의 상태를 읽으려면 `Game.advance`의 응답을 기다리세요.
- 게임이 정지한 동안 보낸 입력은 다음 프레임에 전달됩니다. 입력으로 생긴 게임 커맨드는 틱에서 실행되므로, 그 결과를 보려면 게임을 진행하세요.

## 5. 상태와 클라이언트 시간

`Game.getState`는 다음 상태 중 하나를 반환합니다:

| `state` | 뜻 | `Game.advance` |
|---|---|---|
| `loading` | 표시된 게임이 없음. 예: 메뉴, 게임을 불러오는 중, 게임에서 나간 뒤 | 게임이 표시될 때까지 대기한 뒤 틱을 실행 |
| `held` | 표시된 게임이 정지함 | 틱을 실행 |
| `running` | 진행이 실행 중이거나, `Game.resume` 뒤에 게임이 호스트 시간을 따름 | 오류 |
| `ended` | 표시된 게임이 끝났거나, 표시된 게임이 없고 마지막 게임이 `left`가 아닌 이유로 끝남(7절). 예: 게임을 시작할 수 없었음 | `ticksRun` 0과 `stoppedBy` `ended`로 바로 응답 |

- 각 게임은 첫 틱 전에 정지합니다. 표시된 게임이 없을 때 `Game.resume`을 호출했으면 정지하지 않습니다. 게임이 끝난 뒤 다음 게임은 다시 정지합니다.
- `loading` 상태에서 메뉴가 시작하는 게임을 기다리려면 `Game.advance`를 보내세요. 게임이 표시되고 틱이 실행된 뒤에 응답이 옵니다.
- `ended` 상태는 다음 게임이 표시될 때까지 유지됩니다. 끝난 게임에서 나간 뒤의 메뉴에서도 같습니다. 다음 게임을 기다리려면 상태가 `held`가 될 때까지 `Game.getState`를 반복하세요.
- 게임의 끝이 표시된 동안 클라이언트 시간은 변하지 않습니다. `Game.resume` 뒤에는 다시 호스트 시간을 따릅니다. 결과 화면의 애니메이션 등에 필요합니다.

| 상황 | 클라이언트 시간 | 창의 키보드와 마우스 입력 |
|---|---|---|
| 표시된 게임이 없음 | 호스트 시간을 따름 | 받음 |
| 게임이 정지했거나 게임의 끝이 표시됨 | 변하지 않음 | 무시함 |
| 진행이 실행 중 | 틱마다 그 틱의 길이만큼 증가 | 무시함 |
| `Game.resume` 뒤에 게임이 실행 중임 | 호스트 시간을 따름 | 받음 |

- 정지한 게임이 표시될 때 클라이언트 시간은 다음 10분의 배수로 설정됩니다.
- 정지한 게임의 틱은 호스트 시간과 관계없습니다. 시작 조건(맵, 설정, 난수 시드)이 같고 같은 틱에 같은 요청을 보내면 상태 해시가 같습니다. `timeLimit`과 `tickTimeLimit`은 호스트 시간으로 재므로, 진행이 멈추는 틱이 실행마다 다를 수 있습니다. 네트워크 게임에서는 다른 참가자의 커맨드와 그 커맨드가 실행되는 틱도 다를 수 있습니다.

### 5.1 네트워크 게임

네트워크 게임의 참가자는 각각 하나의 클라이언트입니다. 여러 참가자를 제어하는 프로그램은 클라이언트마다 제어 포트를 따로 열어 시작하고 각각에 연결합니다.

- 네트워크 게임도 로컬 게임처럼 정지하고 진행합니다. 각 클라이언트는 자기 자신만 정지합니다.
- 정지한 클라이언트는 다른 참가자의 메시지를 받고 응답하지만 새 틱의 커맨드는 보내지 않습니다. 따라서 다른 참가자는 그 커맨드 없이 실행할 수 있는 틱까지만 실행하고 기다립니다.
- 다음 틱의 커맨드가 아직 도착하지 않았으면 진행은 멈추지 않고 기다립니다. 대기에는 제한이 없으며, 그동안 클라이언트 시간은 변하지 않습니다. 대기를 끝내려면 `timeLimit`을 주세요. 이때 결과의 `stoppedBy`는 `timeLimit`이고 `ticksRun`은 그 전에 실행한 틱 수입니다.
- 이 대기 중에 클라이언트는 대기 창을 표시할 수 있고, `Page.captureScreenshot`에는 다음에 그린 프레임으로 응답합니다.
- 응답하지 않는 참가자를 내보내려면 `Game.advance`를 `timeLimit` 없이 보내거나, 게임이 내보내기를 허용할 때까지의 대기보다 긴 `timeLimit`과 함께 보내세요. 진행이 기다리는 동안 `Input.dispatchMouseEvent`(6.3절)로 대기 창의 버튼을 클릭합니다. 그러면 `Game.departed`가 그 참가자를 `kind` `dropped`로 알리고, 진행은 남은 틱을 실행합니다.
- 참가자를 기다린 시간은 진행이 기다리는 동안이나 `Game.resume` 뒤에 게임이 실행되는 동안에만 잽니다. 게임이 정지한 동안에는 대기가 끝나고, 다음 진행이 0부터 다시 잽니다. 따라서 `timeLimit`이 있는 짧은 진행을 반복해도 내보내기에 필요한 대기 시간이 쌓이지 않습니다.
- 대기 창과 그 시간은 모드가 정합니다. 엔진의 대기 창에는 참가자가 2초 뒤에 나타납니다. 연결된 참가자는 20초 뒤부터, 연결이 끊긴 참가자는 나타난 때부터 내보낼 수 있습니다. 연결이 끊긴 참가자는 60초 뒤에 클릭 없이 내보내집니다.
- 다른 참가자들이 이 클라이언트를 내보내면 게임은 이유 `dropped`(7절)로 끝나고, 실행 중인 진행은 `ended`로 멈춥니다. 정지한 클라이언트는 다음 진행 중에야 이를 알 수도 있습니다.
- 제어하는 모든 클라이언트에 같은 틱 수의 `Game.advance`를 보낸 뒤에 응답을 기다리세요. 한 클라이언트만 진행하면 다른 클라이언트를 기다립니다.
- 플레이어가 패배하는 등으로 클라이언트의 게임이 끝나면 진행은 더 이상 틱을 실행하지 않습니다. 그러면 다른 참가자들이 이 클라이언트를 기다립니다. 이 클라이언트에 `Game.quit`을 보내세요.
- 제어 포트가 없는 참가자는 자기 호스트 시간을 따릅니다. 다른 참가자가 정지한 동안 기다리며, 게임이 허용하면 그 사용자가 정지한 참가자를 내보낼 수 있습니다.
- 모든 커맨드가 도착하기 전에 틱을 실행하는 게임(롤백)에서 마지막 틱들은 예측입니다. 커맨드가 도착하면 정지한 동안에도 클라이언트가 예측을 바로잡으므로, 같은 틱의 상태와 상태 해시가 바뀔 수 있습니다. 진행의 조건과 `control.on("tick", ...)`의 리스너는 예측된 상태를 보고, 바로잡은 틱은 다시 알립니다.

### 5.2 저장한 상태

`Game.saveState`는 정지한 게임의 상태를 클라이언트의 메모리에 둡니다. `Game.loadState`는 같은 게임을 그 상태로 되돌리며, 몇 번이든, 어떤 상태 순서로든 되돌릴 수 있습니다. 저장한 상태는 저장 게임이 아닙니다. 파일에 쓰지 않고, 그 게임에서 나가면 해제됩니다. 상태마다 `Game.freeState`로 해제할 때까지 메모리를 사용합니다.

| `Game.loadState` 뒤 | |
|---|---|
| 저장할 때와 같음 | 틱 수, 두 상태 해시, 다음 틱을 기다리는 커맨드, 선택, 부대 지정, 대상을 기다리는 커맨드, 카메라, 모드가 포함하는 그 밖의 값 |
| 버려짐 | 저장 뒤에 실행한 틱. 기록 중인 리플레이에서도 버려지며, 리플레이에는 저장 전의 틱과 불러온 뒤에 실행한 틱이 들어감. 아직 시작하지 않은 소리와 효과, 끝나지 않은 마우스 드래그 |
| 변하지 않음 | 클라이언트 시간과 그에 따라 움직이는 애니메이션(커서 등), `desyncCount`, 재생 중인 소리, 눌린 키와 버튼, 열린 메뉴, `control.on`의 리스너, 스크립트 코드의 변수 |

- 불러온 뒤에 같은 요청을 보내면 처음과 같은 상태 해시가 나옵니다.
- 상태는 게임이 `held`일 때 저장하고 불러올 수 있습니다. 끝난 게임은 되돌릴 수 없으므로, 게임을 끝낼 수 있는 틱보다 먼저 저장하세요.
- 리플레이, 롤백을 쓰는 네트워크 게임, 스냅샷이 없는 부분이 있는 게임은 상태를 저장하지 않습니다([모드 제작 가이드 2.8.3절](mod-guide.ko.md#283-모드-부분의-상태-스냅샷)).
- 롤백을 쓰지 않는 네트워크 게임에서는 모든 클라이언트에서 저장하고 불러오세요. 저장하려면 모든 클라이언트를 같은 틱에 정지시키고 각각 `Game.saveState`를 호출합니다. 되돌리려면 모든 클라이언트를 다시 같은 틱에 정지시키고(뒤처진 클라이언트를 먼저 진행함) 어느 하나도 진행하기 전에 각각 같은 틱의 상태로 `Game.loadState`를 호출합니다. 저장할 때 전송 중이던 커맨드는 모든 클라이언트에서 다시 실행되고, 저장 뒤에 보낸 커맨드는 어느 클라이언트에서도 실행되지 않습니다.
- 일부 클라이언트만 불러오거나 서로 다른 틱에서 불러오면 게임이 서로 어긋나, 클라이언트가 `Game.desynced`를 알리거나 서로 기다립니다. 저장한 뒤에 참가자가 나갔거나 내보내졌으면 그 상태를 불러올 수 없습니다.

## 6. 메서드

"필수"라고 적지 않은 매개변수는 생략할 수 있습니다. 결과를 적지 않은 메서드는 빈 객체를 반환합니다.

### 6.1 `Game`

| 메서드 | 매개변수 | 결과 |
|---|---|---|
| `Game.getState` | - | `state`(5절). `tick`. `kind`: `local`, `replay`, `network`. 표시된 게임이 없으면 없음. `desyncCount`: 표시된 네트워크 게임의 이벤트 `Game.desynced` 수. 다른 게임에서는 없음. `end`: 이벤트 `Game.ended`와 같은 끝. 끝이 없으면 없음. `engineVersion`, `modId`, `modVersion` |
| `Game.getStateHash` | - | `tick`. `stateHash`와 `sharedStateHash`: 각각 소문자 16진수 16자리. 아래 설명을 보세요. 표시된 게임이 없으면 오류 |
| `Game.advance` | `ticks`(필수), `until`, `timeLimit`, `tickTimeLimit` | `ticksRun`, `tick`, `stoppedBy`, `end`, `exceptionDetails` |
| `Game.hold` | - | `tick`. 게임을 정지하고 모든 연결의 진행을 취소함. 표시된 게임이 없으면 다음 게임이 정지함. 게임이 끝난 뒤에는 효과가 없음 |
| `Game.resume` | - | 게임이 호스트 시간을 따르고, 진행은 취소됨. 표시된 게임이 없으면 다음 게임이 정지하지 않음. 게임이 끝난 뒤에는 클라이언트 시간만 다시 호스트 시간을 따름 |
| `Game.saveState` | - | `id`: 저장한 상태의 번호(5.2절). `tick` |
| `Game.loadState` | `id`(필수) | `tick`. 정지한 게임을 저장한 상태로 되돌림 |
| `Game.freeState` | `id`(필수) | 저장한 상태를 해제함 |
| `Game.quit` | - | 현재 프레임 뒤에 클라이언트가 종료되고, 진행은 취소됨 |

`tick`은 표시된 게임이 실행한 틱 수이며, 표시된 게임이 없으면 마지막 게임의 틱 수입니다. 첫 게임 전에는 `0`입니다. 게임이 자체 규칙으로 일시 정지한 동안 실행한 틱도 셉니다. 모드가 표시하거나 제공하는 게임 시간에는 이런 틱이 빠질 수 있습니다.

`Game.getStateHash`의 두 상태 해시:

| 해시 | 내용 | 용도 |
|---|---|---|
| `stateHash` | 머신 상태를 포함한 게임의 전체 상태. 머신 상태는 모드가 게임에 두는 선택처럼 이 클라이언트에만 속하는 상태 | 같은 클라이언트의 실행을 서로 비교 |
| `sharedStateHash` | 머신 상태를 뺀 게임 상태 | 같은 틱 뒤에 네트워크 게임의 클라이언트를 서로 비교 |

상태가 같으면 해시도 같습니다. 게임에 머신 상태가 없으면 한 클라이언트의 두 해시는 같습니다. 모드가 머신 상태를 선언하는 방법: [모드 제작 가이드 3.1.2절](mod-guide.ko.md#312-상태-범위).

`Game.advance`의 매개변수:

| 매개변수 | 타입과 단위 | 기본값 |
|---|---|---|
| `ticks` | 틱 수. 1 이상 2147483647 이하의 정수 | 필수 |
| `until` | JavaScript 식(텍스트). 틱마다 틱 뒤에 계산하며 값이 참이면 진행이 멈춤. 값이 프로미스이면 안 됨 | 조건 없음 |
| `timeLimit` | 호스트 시간의 밀리초. 0보다 커야 함. 요청 뒤의 첫 프레임부터 재고, 게임이 표시될 때까지의 시간과 네트워크 게임의 대기(5.1절)를 포함하며, 틱과 틱 사이에 검사함 | 제한 없음 |
| `tickTimeLimit` | 틱 하나가 실행될 수 있는 호스트 시간의 밀리초. 0보다 커야 함. `null`이면 제한 없음 | 10000 |

| `stoppedBy` | 이유 |
|---|---|
| `ticks` | 모든 틱을 실행함 |
| `until` | 조건이 참임 |
| `ended` | 게임이 끝남. `end`에 이벤트 `Game.ended`와 같은 끝이 있음 |
| `timeLimit` | 시간 제한이 지남 |
| `error` | 조건이 오류를 던졌거나 값이 프로미스임. `exceptionDetails`에 오류가 있음 |
| `blocked` | 게임이 요청된 틱을 실행하지 않음. 예: 메뉴가 게임을 일시 정지함. 네트워크 게임은 멈추지 않고 기다림(5.1절) |
| `cancelled` | `Game.hold`, `Game.resume`, `Game.quit`가 진행을 멈춤 |

- 한 틱 뒤에 여러 이유가 해당하면 `ended`, `error`, `until`, `ticks` 순서로 정합니다. 조건은 첫 틱 전과 게임을 끝낸 틱 뒤에는 계산하지 않습니다.
- 실행 중이거나 대기 중인 진행은 하나만 있을 수 있습니다. 다른 연결이나 스크립트 코드에서 요청해도 두 번째 진행은 오류입니다.
- `until`의 식을 컴파일할 수 없으면 오류이며 틱을 실행하지 않습니다.

`tickTimeLimit`을 넘은 틱은 중단됩니다:

- 게임은 이유 `stalled`(7절)로 끝나고 더 이상 틱을 실행하지 않습니다. 모드의 씬이 클라이언트를 열어 두면 진행은 `ended`로 멈추고, 끝나지 않은 틱의 상태를 모드의 스크립트 함수 등으로 계속 읽을 수 있습니다. 엔진의 표준 씬은 클라이언트를 열어 두지 않습니다. `Game.ended`를 보낸 뒤 진행이 `The client closed.`로 실패하고 클라이언트가 종료됩니다.
- 제한은 그 진행의 틱에 적용됩니다. `Game.resume` 뒤의 틱과 `control.press`, `control.click`의 틱에는 기본 제한이 적용됩니다.
- 어떤 틱도 넘지 않은 제한은 게임과 상태 해시를 바꾸지 않습니다.
- 틱은 중단 요청을 확인하는 모드의 반복문에서만 중단됩니다. 제한 시간이 한 번 더 지나도 틱이 실행 중이면 클라이언트가 이벤트 `Game.stopIgnored`(7절)를 보냅니다. 클라이언트는 틱이 끝날 때까지 다른 요청을 처리하지 않습니다. 기다리지 않으려면 프로그램이 클라이언트의 프로세스를 종료합니다.
- 디버거가 일시 정지한 틱은 모드가 제한에서 제외할 수 있습니다. 그런 틱에는 `Game.stopIgnored`를 보내지 않습니다.
- 틱 뒤에 실행되는 리스너와 게임을 불러오는 동안의 작업에는 제한이 없습니다.

### 6.2 `Page`

| 메서드 | 매개변수 | 결과 |
|---|---|---|
| `Page.captureScreenshot` | `format`: `png`만 가능하며 기본값도 `png` | `data`: PNG 파일(Base64). `width`, `height`: 픽셀. `tick`: 프레임을 그릴 때까지 게임이 실행한 틱 수 |

- 스크린샷은 다음에 그린 프레임입니다. 진행 중에는 마지막 틱 뒤의 프레임이며, 진행이 네트워크 게임의 다른 참가자를 기다리는 동안(5.1절)에는 그보다 앞의 프레임일 수 있습니다. 틱마다 스크린샷을 받으려면 게임을 한 틱씩 진행하세요.
- Chrome DevTools Protocol의 매개변수 `clip`과 `quality`를 주면 오류입니다.
- 최소화된 창은 스크린샷을 찍을 수 없습니다. `--hidden`으로 시작한 클라이언트는 찍을 수 있습니다.

### 6.3 `Input`

위치의 단위는 프레임버퍼의 픽셀이며, 프레임버퍼의 크기는 스크린샷의 크기와 같습니다. 원점은 왼쪽 위입니다. 화면 밖의 위치도 줄 수 있습니다.

`Input.dispatchMouseEvent`는 포인터를 그 위치로 옮긴 뒤 이벤트를 처리합니다:

| 매개변수 | 값 | 기본값 |
|---|---|---|
| `type` | `mousePressed`, `mouseReleased`, `mouseMoved`, `mouseWheel` | 필수 |
| `x`, `y` | 위치(픽셀) | 필수 |
| `button` | `left`, `middle`, `right`, `back`, `forward`. `mousePressed`와 `mouseReleased`에만 씀 | 이 두 타입에서 필수 |
| `modifiers` | 1(Alt), 2(Control), 4(Windows 키나 Command 키), 8(Shift)의 합. `mousePressed`와 `mouseReleased`에만 씀 | 0 |
| `deltaX`, `deltaY` | 휠의 거리(픽셀). 휠 한 칸은 100이며 오른쪽과 아래쪽이 양수. `mouseWheel`에만 씀 | 0 |

`Input.dispatchKeyEvent`:

| 매개변수 | 값 | 기본값 |
|---|---|---|
| `type` | `keyDown`, `rawKeyDown`, `keyUp`, `char` | 필수 |
| `code`, `key` | 키(6.4절). `code`가 없거나 알 수 없는 이름이면 `key`를 씀 | `char`가 아니면 둘 중 하나가 필수 |
| `text` | 이벤트가 입력하는 텍스트. `keyDown`은 키를 누른 뒤 이 텍스트를 입력하며, `text`가 없으면 문자를 입력하지 않음. `rawKeyDown`과 `keyUp`은 무시함 | `char`에서 필수 |
| `modifiers` | 마우스 이벤트와 같음 | 0 |
| `autoRepeat` | 눌려 있는 키의 반복이면 `true` | `false` |

`Input.insertText`는 키를 누르지 않고 텍스트를 입력합니다. `text`는 필수이며, 줄바꿈 같은 제어 문자는 제외됩니다.

- 키와 버튼은 해제할 때까지, 또는 마지막 연결이 닫힐 때까지 눌린 상태로 유지됩니다. 이미 눌린 키를 다시 누르면 반복으로 처리됩니다.
- `modifiers`는 이벤트가 알리는 보조 키만 정합니다. 보조 키를 누르지는 않습니다.
- 왼쪽, 가운데, 오른쪽 버튼을 두 번 누를 때 클라이언트 시간의 간격과 거리가 클라이언트의 한도 안이면 더블 클릭입니다. 기본 한도는 500 ms와 4픽셀입니다. 게임이 정지한 동안 클라이언트 시간은 변하지 않으므로, 사이에 진행이 없는 두 번의 누름은 더블 클릭입니다.
- `clickCount` 등 Chrome DevTools Protocol의 다른 매개변수는 효과가 없습니다.

### 6.4 키 이름

키의 이름은 웹 브라우저의 `KeyboardEvent.code`입니다. 대소문자를 구분합니다.

| 종류 | 이름 |
|---|---|
| 문자와 숫자 | `KeyA`부터 `KeyZ`, `Digit0`부터 `Digit9` |
| 기능 키 | `F1`부터 `F25` |
| 기호 | `Space`, `Quote`, `Comma`, `Minus`, `Period`, `Slash`, `Semicolon`, `Equal`, `BracketLeft`, `Backslash`, `BracketRight`, `Backquote`, `World1`, `IntlBackslash` |
| 편집과 이동 | `Escape`, `Enter`, `Tab`, `Backspace`, `Insert`, `Delete`, `ArrowLeft`, `ArrowRight`, `ArrowUp`, `ArrowDown`, `PageUp`, `PageDown`, `Home`, `End` |
| 잠금과 시스템 | `CapsLock`, `ScrollLock`, `NumLock`, `PrintScreen`, `Pause`, `ContextMenu` |
| 키패드 | `Numpad0`부터 `Numpad9`, `NumpadDecimal`, `NumpadDivide`, `NumpadMultiply`, `NumpadSubtract`, `NumpadAdd`, `NumpadEnter`, `NumpadEqual` |
| 보조 키 | `ShiftLeft`, `ShiftRight`, `ControlLeft`, `ControlRight`, `AltLeft`, `AltRight`, `MetaLeft`, `MetaRight` |

미국 키보드에서 보조 키 없이 입력되는 문자도 키의 이름으로 쓸 수 있습니다. 예: `q`, `1`, 공백. 영문자는 대문자와 소문자를 모두 쓸 수 있습니다. `Shift`, `Control`, `Alt`, `Meta`는 왼쪽 키입니다.

### 6.5 `Runtime`과 `Debugger`

다음 메서드는 Chrome DevTools Protocol과 같게 동작합니다. 두 도메인의 다른 메서드는 모두 오류(`-32601`)입니다.

| 도메인 | 메서드 |
|---|---|
| `Runtime` | `enable`, `disable`, `evaluate`, `callFunctionOn`, `getProperties`, `releaseObject`, `releaseObjectGroup`, `compileScript`, `getIsolateId` |
| `Debugger` | `enable`, `disable`, `getScriptSource`, `getPossibleBreakpoints`(목록은 항상 비어 있음), `setBreakpointByUrl`, `removeBreakpoint`, `setBreakpointsActive`, `setPauseOnExceptions`, `pause`, `resume`, `stepOver`, `stepInto`, `stepOut`, `evaluateOnCallFrame` |

`Runtime.evaluate`는 스크립트 코드(9절)를 실행합니다:

| 매개변수 | 값 | 기본값 |
|---|---|---|
| `expression` | 코드(텍스트) | 필수 |
| `awaitPromise` | `true`이면 코드가 반환한 프로미스가 완료될 때 그 값으로 응답함 | `false` |
| `returnByValue` | `true`이면 값을 JSON으로 반환함. JSON으로 나타낼 수 없는 값이면 오류 | `false` |

- 결과의 `result`에는 `type`이 있고, 값이 있으면 `value`도 있습니다. 코드가 오류를 던지거나 제한을 넘어도 응답은 `result`이며 `exceptionDetails`가 있습니다. `exceptionDetails.exception.description`에 오류와 스택이 있습니다.
- 중단점에서 스크립트 코드가 일시 정지한 동안에는 다른 스크립트 코드가 실행되지 않고, `Game`, `Page`, `Input`, 모드 도메인의 요청도 처리되지 않습니다.

## 7. 이벤트

`<도메인>.enable`을 호출한 연결은 그 도메인의 이벤트를 받고, `<도메인>.disable`을 호출하면 받지 않습니다. 도메인의 메서드는 `enable` 없이도 쓸 수 있습니다.

| 이벤트 | 필요한 호출 | 매개변수 |
|---|---|---|
| `Game.ended` | `Game.enable` | `reason`, `message`, `tick`, `details` |
| `Game.desynced` | `Game.enable` | `tick`, `player`, `message`, `count` |
| `Game.departed` | `Game.enable` | `tick`, `player`, `kind`, `reason` |
| `Game.stopIgnored` | `Game.enable` | `tick`: 실행 중인 틱 전에 게임이 실행한 틱 수. `millis`: 그 틱이 실행된 시간 |
| `Page.screenshotTaken` | `Page.enable` | `name`, `data`(PNG 파일, Base64), `width`, `height`, `tick`. `control.screenshot`의 스크린샷 |
| `Runtime.consoleAPICalled` | `Runtime.enable` | `console.log` 등 콘솔 함수의 출력. Chrome DevTools Protocol과 같음 |
| `Runtime.exceptionThrown` | `Runtime.enable` | `control.on` 리스너의 오류. Chrome DevTools Protocol과 같음 |
| `Runtime.executionContextCreated`, `Runtime.executionContextsCleared` | `Runtime.enable` | Chrome DevTools Protocol과 같음 |
| `Debugger.scriptParsed`, `Debugger.paused`, `Debugger.resumed` | `Debugger.enable` | Chrome DevTools Protocol과 같음 |

`Game.ended`의 매개변수:

| 매개변수 | 값 |
|---|---|
| `reason` | `outcome`: 게임의 승패가 정해짐. `finished`: 리플레이가 끝까지 재생됨. `error`: 게임이 실패했거나 시작할 수 없었음. `stalled`: 틱이 시간 제한을 넘음(6.1절). `dropped`: 승패가 정해지지 않은 네트워크 게임에서 다른 참가자들이 이 클라이언트를 내보냄. `left`: 다른 끝이 있기 전에 게임에서 나감. 그 밖에 모드가 정한 이유 |
| `message` | 끝에 대한 설명. 비어 있을 수 있음 |
| `tick` | 게임이 실행한 틱 수. 시작할 수 없었던 게임은 `0` |
| `details` | 텍스트, 숫자, 불리언 값을 가진 객체. 로컬 플레이어가 있는 게임의 승패가 정해지면 `result`가 `victory`, `defeat`, `draw` 중 하나임. 이유가 `stalled`이면 `millis`가 시간 제한임. 모드가 값을 추가할 수 있음 |

`Game.ended`는 게임마다 한 번 오고, 끝나기 전으로 돌아간 리플레이가 다시 끝나면 또 옵니다. 이 끝으로 멈춘 진행의 응답보다 먼저 옵니다. 네트워크 게임의 승패는 게임에서 나갈 때나 다른 참가자들이 이 클라이언트를 내보낼 때 옵니다. 승패가 정해질 때 모드가 게임을 끝내면 더 일찍 옵니다.

네트워크 게임의 이벤트 `Game.desynced`와 `Game.departed`의 매개변수:

| 이벤트 | 매개변수 | 값 |
|---|---|---|
| `Game.desynced` | `tick` | 이 클라이언트가 차이를 찾았을 때 게임이 실행한 틱 수 |
| `Game.desynced` | `message` | 상태가 다른 틱과 해시를 포함한 설명 |
| `Game.desynced` | `count` | 이 이벤트를 포함해 이 게임에서 보낸 이벤트 수. `Game.getState`의 `desyncCount`와 같은 값 |
| `Game.departed` | `tick` | 이탈 전에 게임이 실행한 틱 수 |
| `Game.departed` | `kind` | `left`: 참가자가 게임에서 나감. `dropped`: 다른 참가자들이 내보냄 |
| `Game.departed` | `reason` | 숫자. 이유가 없으면 `0`, 게임에서 나갔으면 `1`, 그 밖의 값은 모드가 정함. 나가는 참가자가 이 값을 보내며, 내보낸 참가자의 값은 모드가 따로 정할 수 있음 |
| 둘 다 | `player` | 상태가 다르거나 이탈한 플레이어의 번호. 첫 플레이어는 `0`. 참가자가 플레이어가 아니거나 알 수 없으면 없음 |

- `Game.desynced`는 첫 차이만이 아니라 클라이언트가 찾은 차이마다 오며, 커맨드가 모두 도착한 틱의 차이만 알립니다. 모드가 끝내지 않으면 게임은 계속됩니다.
- `Game.departed`는 참가자마다 한 번 옵니다. 클라이언트 자신의 이탈은 알리지 않습니다.
- 둘 다 그 일이 일어난 진행의 응답보다, 그리고 진행의 조건을 계산하기보다 먼저 옵니다. 클라이언트가 정지한 동안 일어난 일은 다음 진행 중에야 알릴 수도 있습니다.

`Game.stopIgnored`는 틱이 실행되는 동안 틱마다 최대 한 번 옵니다. `control.on`의 리스너는 틱 중에 실행되지 않으므로 이 이벤트를 받을 수 없습니다.

## 8. 오류

| 코드 | 메시지 | 원인 |
|---|---|---|
| -32602 | `'ticks' must be ...` | 매개변수가 없거나, 타입이나 값이 잘못됨 |
| -32601 | `'Game.start' wasn't found` | 알 수 없는 메서드 |
| -32000 | `Another advance is not done yet.` | 진행이 실행 중이거나 대기 중임 |
| -32000 | `The game is not held.` | `Game.resume` 뒤(게임이 표시되기 전 포함)의 `Game.advance`. 게임이 정지하지 않았을 때의 `Game.saveState`나 `Game.loadState` |
| -32000 | `No game is shown.` | 표시된 게임이 없을 때의 `Game.getStateHash`, `Game.saveState`, `Game.loadState` |
| -32000 | `The game ended.` | 게임이 끝난 뒤의 `Game.saveState`나 `Game.loadState` |
| -32000 | `There is no saved state 3.`, `The saved state 3 was freed or its game was left.` | 알 수 없는 `id`나 해제된 상태로 부른 `Game.loadState`나 `Game.freeState` |
| -32000 | `... cannot save a state.`, `The part ... cannot write or read its state in this game.` | 상태를 저장할 수 없는 게임(5.2절)에서의 `Game.saveState` |
| -32000 | `A participant left the game after the state was saved.` | 참가자가 떠난 뒤의 `Game.loadState` |
| -32000 | `The window is minimized.` | 최소화된 창에서의 `Page.captureScreenshot` |
| -32000 | `The picture was not captured: ...` | 프레임을 읽거나 인코딩할 수 없음 |
| -32000 | `No script machine is attached.` | 스크립트 런타임이 없을 때의 `until`(9.3절) |
| -32000 | `The operation failed: ...` | 클라이언트의 예상하지 못한 오류. 자세한 내용은 로그에 있음 |
| -32000 | `The client closed.`, `The inspector stopped.` | 요청이 완료되기 전에 클라이언트가 종료됨 |

- 그 밖의 -32000 메시지는 `until`의 구문 오류 같은 스크립트 코드의 오류, `Runtime`과 `Debugger` 도메인의 오류, 모드 도메인의 오류입니다.
- 오류로 거부된 진행은 틱을 실행하지 않습니다. `The client closed.`로 끝난 진행은 그 전에 틱을 실행했을 수 있습니다.

## 9. 스크립트 코드

`Runtime.evaluate`는 클라이언트 안의 스크립트 머신에서 JavaScript를 실행합니다. 스크립트 코드는 틱마다 요청을 보내지 않아도 각 틱 뒤에 실행될 수 있습니다. 스크립트 코드는 게임과 분리되어 있어 저장 게임, 리플레이, 상태 해시에 들어가지 않습니다. 스크립트 머신에는 타이머(`setTimeout`), 모듈, 파일, 네트워크가 없으며, 클라이언트에는 `control`과 모드의 함수로만 접근합니다.

### 9.1 `control` 객체

다음 함수는 값을 바로 반환합니다:

| 함수 | 결과 |
|---|---|
| `control.getState()` | `Game.getState`의 결과 |
| `control.getTick()` | 틱 수. `getState().tick`과 같음 |
| `control.getStateHash()` | 상태 해시(텍스트, 6.1절). 표시된 게임이 없으면 오류를 던짐 |
| `control.getSharedStateHash()` | 공유 상태 해시(텍스트, 6.1절). 표시된 게임이 없으면 오류를 던짐 |
| `control.on(event, listener)` | 리스너를 추가하고, 그 리스너를 제거하는 함수를 반환함 |

다음 함수는 프로미스를 반환합니다:

| 함수 | 효과와 프로미스의 값 |
|---|---|
| `control.advance(ticks, options)` | `Game.advance`와 같음. `options`는 조건 함수이거나, 함수 `until`을 가진 `{until, timeLimit, tickTimeLimit}`. 값: `Game.advance`의 결과. 조건의 오류는 프로미스를 거부함 |
| `control.hold()`, `control.resume()`, `control.quit()` | `Game`의 메서드와 같음. `hold`의 값은 `{tick}` |
| `control.saveState()` | `Game.saveState`와 같음. 값: 저장한 상태 `{id, tick}` |
| `control.loadState(state)`, `control.freeState(state)` | `Game`의 메서드와 같으며 `saveState`의 값을 받음. `loadState`의 값은 `{tick}` |
| `control.press(key, {modifiers, ticks})` | 키를 누르고 `ticks`틱 뒤에 해제함. 기본값은 2 |
| `control.click(x, y, {button, modifiers, ticks})` | 포인터를 옮기고 버튼(기본값 `"left"`)을 누른 뒤 `ticks`틱 뒤에 해제함. 기본값은 2 |
| `control.pressKey(key, {modifiers})`, `control.releaseKey(key, {modifiers})` | 키 이벤트 하나 |
| `control.pressButton(x, y, {button, modifiers})`, `control.releaseButton(x, y, {button, modifiers})` | 버튼 이벤트 하나 |
| `control.movePointer(x, y)` | 포인터를 옮김 |
| `control.scroll(x, y, deltaX, deltaY)` | 포인터를 옮기고 휠을 돌림. 단위는 6.3절과 같음 |
| `control.typeText(text)` | `Input.insertText`와 같음 |
| `control.screenshot(name)` | 스크린샷을 찍어 이벤트 `Page.screenshotTaken`으로 보냄. 값: 그림이 없는 `{width, height, tick}` |

- `press`와 `click`은 정지한 게임을 지정한 틱만큼 진행하며, 값은 이 진행의 결과입니다. 정지한 게임이 없으면 틱 대신 클라이언트의 프레임을 세고 값은 `undefined`입니다. 진행이 실행 중이거나 대기 중이면(다른 `press`나 `click`의 진행 포함) 프로미스가 거부되고, `hold`, `resume`, `quit`가 작업을 취소하면 `The press was cancelled.`로 거부됩니다.
- `press`와 `pressKey`는 `modifiers`에 `"control"`이나 `"alt"`가 없으면 키의 문자를 입력합니다. `"shift"`가 있으면 영문자는 대문자입니다.
- 키 이름은 6.4절, 버튼 이름은 6.3절과 같습니다. `modifiers`는 `"shift"`, `"control"`, `"alt"`, `"meta"`(Windows 키나 Command 키), `"capsLock"`, `"numLock"`의 배열입니다.
- 작업은 프레임이 시작될 때 호출한 순서대로 시작되며, 스크립트 코드가 실행되는 동안에는 시작되지 않습니다.
- 잘못된 인수는 `TypeError`나 `RangeError`로 프로미스를 거부합니다.

| `control.on`의 이벤트 | 리스너의 인수 | 시점 |
|---|---|---|
| `"tick"` | 틱 수 | 틱마다, 진행의 조건보다 먼저. `resume` 뒤에도 옴. 리플레이가 다시 실행하거나, 네트워크 게임이 바로잡거나, `loadState` 뒤에 다시 실행한 틱은 다시 알림 |
| `"ended"` | `Game.ended`의 매개변수 | `Game.ended`와 같음 |
| `"desynced"` | `Game.desynced`의 매개변수 | 차이마다, 진행의 조건보다 먼저 |
| `"departed"` | `Game.departed`의 매개변수 | 참가자마다 한 번, 진행의 조건보다 먼저 |
| 모드의 이벤트 | 모드가 정함 | 모드가 정함 |

`control`의 TypeScript 선언은 엔진 jar의 `org/fogofwarlabs/sc4j/engine/app/control/control.d.ts` 파일에 있습니다.

### 9.2 스크립트 코드의 규칙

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

- async 함수를 호출하는 코드는 `awaitPromise: true`와 함께 보내고, 값을 JSON으로 받으려면 `returnByValue: true`도 주세요. `awaitPromise`가 없으면 함수의 오류가 보고되지 않습니다.
- 함수 밖에서 `await`를 쓰는 파일은 `(async () => {`, 파일 내용, 줄바꿈, `})()`를 이어 붙인 텍스트 하나로 보냅니다. 파일 앞에 줄바꿈이 없으면 오류의 줄 번호가 파일의 줄 번호와 같습니다.
- `var`와 `function`으로 선언한 이름은 코드가 제한을 넘기 전까지 이후의 평가와 `until`에서 쓸 수 있으며, 다음 게임에서도 같습니다. `let`, `const`, `class`로 선언한 이름은 그 평가 안에서만 쓸 수 있습니다. `globalThis`의 속성은 클라이언트가 종료될 때까지 유지됩니다.
- `console.log`, `console.info`, `console.debug`, `console.warn`, `console.error`, `console.assert`, `console.trace`는 호출마다 최대 10,000자를 `Runtime.enable`을 호출한 연결로 보냅니다. 이 출력은 클라이언트의 로그에 없습니다.

### 9.3 제한

| 제한 | 기본값 | 넘었을 때 |
|---|---|---|
| 호출 하나(평가, 이벤트, 조건)의 스텝 수 | 5,000,000 | 호출이 오류로 끝남 |
| 스크립트 머신의 메모리 | 64 MiB | 호출이 오류로 끝남 |

- 모드가 다른 제한을 정할 수 있습니다.
- 리스너가 제한을 넘으면 그 이벤트의 리스너가 모두 제거되고, 콘솔 출력의 한 줄로 보고됩니다.
- `await` 뒤의 코드가 제한을 넘으면 `awaitPromise`로 대기 중인 모든 요청이 그 오류를 받습니다.
- 스크립트 런타임을 쓸 수 없으면 클라이언트가 경고를 로그에 남깁니다. `Game`, `Page`, `Input`의 메서드는 동작하고, `until`은 오류이며, `Runtime.evaluate`는 `exceptionDetails`를 반환합니다.

## 10. 연결

- 여러 프로그램이 동시에 연결할 수 있습니다. 모두 같은 클라이언트를 제어하고 같은 스크립트 머신을 씁니다. Chrome과 Edge의 DevTools도 `http://127.0.0.1:<port>/json/list`의 `devtoolsFrontendUrl` 속성에 있는 주소로 연결할 수 있습니다.
- 연결이 닫히면 그 연결이 요청한 진행이 멈추고 게임은 정지 상태로 유지됩니다. 완료되지 않은 요청의 응답은 오지 않습니다.
- 마지막 연결이 닫히면 스크립트 코드의 작업도 멈추고, 클라이언트는 포트로 누른 키와 버튼을 모두 해제합니다. 클라이언트는 계속 실행되며, 프로그램은 같은 주소에 다시 연결할 수 있습니다.
- 연결의 메시지를 계속 읽으세요. 프로그램이 너무 느리게 읽어 콘솔 출력이 5,000줄 넘게 쌓이면 오래된 줄부터 삭제되고, 삭제된 줄 수를 적은 줄 하나로 대체됩니다. 그 밖의 메시지가 10,000개 넘게 쌓이면 클라이언트가 연결을 닫습니다.

## 11. 보안

- 포트는 `127.0.0.1`에서만 연결을 받으므로 같은 컴퓨터의 프로그램만 연결할 수 있습니다. 암호는 없습니다. 연결한 모든 프로그램이 클라이언트에서 스크립트 코드를 실행하고 모드의 도메인을 쓸 수 있습니다. 프로그램으로 제어하는 실행에서만 포트를 여세요.
- 다른 호스트의 웹 페이지(`Origin`)와 다른 호스트 이름(`Host`)의 요청은 HTTP 상태 403으로 거부됩니다. `Origin` 헤더를 보내는 프로그램은 `http://127.0.0.1`이나 `http://localhost`를 보내야 합니다. 이 헤더가 없으면 연결할 수 있습니다.

## 12. 제공하지 않는 기능

- 게임을 시작하거나, 게임에서 나가거나, 맵을 불러오거나, 메뉴 항목을 고르는 메서드. 명령줄, 6.3절의 입력, 모드의 도메인과 스크립트 함수를 쓰세요.
- 유닛이나 자원 같은 게임의 내용. 모드가 자기 도메인과 스크립트 함수로 제공할 수 있습니다.
- 소리와 영상 녹화.

## 13. 예제

### 13.1 리플레이 재생

이 프로그램은 창 없이 리플레이를 끝까지 재생하고, 마지막 틱의 상태 해시를 출력하고, 스크린샷을 저장합니다. Node 22 이상이 필요하며 패키지는 필요 없습니다. 모드가 리플레이를 재생할 수 있어야 합니다(`--replay`).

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

- `startClient`는 클라이언트가 끝날 때까지 표준 출력을 읽습니다. 표준 오류는 프로그램의 표준 오류로 나갑니다. Node는 `.bat` 파일을 셸로만 시작하므로 명령줄은 셸에 주는 텍스트 하나입니다.
- `finally`는 오류가 있어도 클라이언트를 종료합니다. 종료하지 않으면 클라이언트는 연결 없이 계속 실행됩니다.
- `timeLimit`은 60초 넘게 실행되거나, 리플레이가 게임을 표시하지 않아 대기 중인 진행을 멈춥니다. 프로그램은 이를 오류로 처리합니다.
- 모드에 권한이 필요하면 명령줄에 `--allow`를 추가하세요(2절).

### 13.2 네트워크 게임의 두 클라이언트

이 프로그램은 클라이언트 두 개를 시작하고, 두 클라이언트의 네트워크 게임을 100틱씩 실행하고, 그때마다 공유 상태 해시를 비교합니다. 13.1절의 `startClient`와 `connect`를 씁니다.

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

- `startNetworkGame`은 첫 클라이언트로 방을 열고, 둘째 클라이언트로 참가하고, 게임을 시작하는 프로그램의 함수입니다. 6.3절의 입력이나 모드의 도메인과 스크립트 함수를 씁니다. 모드가 엔진의 씬을 쓰면 `--join <host:port>`로 시작한 클라이언트가 바로 방에 참가할 수도 있습니다(2절).
- `--storage`는 클라이언트마다 리플레이와 저장 게임의 폴더를 따로 정합니다.
- 롤백 게임의 해시는 마지막 틱들에서 다를 수 있습니다(5.1절).
