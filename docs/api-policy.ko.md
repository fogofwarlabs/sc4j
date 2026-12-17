# SC4J 엔진 API 정책

[English](api-policy.md) | **한국어**

엔진 API의 범위, 버전이 바뀌는 방식, 호환되는 것을 정합니다. 모드 제작자용 요약: [모드 제작 가이드 4.7절](mod-guide.ko.md#47-api와-버전).

## 1. API란

API는 1.1절 모듈의 main 클래스에 있는 모든 `public` 또는 `protected` 클래스, 인터페이스, 생성자, 메서드, 필드(상수 값 포함)와 1.2절의 배포되는 테스트 픽스처입니다. 2절의 내부 요소는 빠집니다.

API 요소의 Javadoc은 계약의 일부입니다. 모든 API 요소에 Javadoc이 있고, `javadoc`은 경고 없이 실행됩니다. javadoc 경고가 있으면 빌드가 실패합니다.

### 1.1 모듈

| 모듈 | 내용 | 목록 |
|---|---|---|
| `sc4j-base` | 예외, 로깅, 바이너리, 파일, JSON, 텍스트 도우미, 버전, 세션 정체성, 작업 서비스와 스레드, 레지스트리의 고정 슬롯 테이블 | `sc4j-base/api/sc4j-base.api` |
| `sc4j-install` | 설치 폴더 구조, 모드, 런처, Beacon.Link, 번역의 파일, 개발 설치본, 설치 기록 | `sc4j-install/api/sc4j-install.api` |
| `sc4j-mod-manifest` | 모드 매니페스트 `sc4j-mod.json`, 검증, 타입이 있는 설정(`SettingDefinition<T>`, `SettingKey<T>`, `SettingsSchema`, `SettingValues`)과 엔진 설정, 엔진 API 버전 | `sc4j-mod-manifest/api/sc4j-mod-manifest.api` |
| `sc4j-engine-core` | 고정소수점과 정수 연산, 플레이어와 플레이어 집합 | `sc4j-engine-core/api/sc4j-engine-core.api` |
| `sc4j-engine-asset` | 리소스 모델(그래픽, 오디오, 텍스트), 타입이 있는 리소스 제공자(`ResourceType<T>`, `ResourceLoader<T>`, `ResourceProvider`), 표준 데이터 팩 리소스(`PackSource`, `PackManifest`, `PackAssets`) | `sc4j-engine-asset/api/sc4j-engine-asset.api` |
| `sc4j-engine-sim` | 게임, 유닛과 그 생명주기, 플레이어 관계와 게임 결과, 엔티티 풀과 열, 상태 해시와 스냅샷, 지형, 맵 격자, 기본 시스템, 콘텐츠 식별자와 id와 레지스트리, 콘텐츠 테이블, 애니메이션 프로그램, 명령, 커맨드, 컴퓨터 플레이어, 트리거, 팩 콘텐츠와 애니메이션 리더, 맵, 락스텝, 네트워크 세션, 롤백과 타임라인, 리플레이, 저장 게임 | `sc4j-engine-sim/api/sc4j-engine-sim.api` |
| `sc4j-net` | 시뮬레이션 없는 네트워크 계층: 데이터그램 링크와 포트, 게임 네트워크 계약, 로컬 네트워크, 방 키 태그, 신뢰 스트림, 페이로드 전송, 방 디렉터리 | `sc4j-net/api/sc4j-net.api` |
| `sc4j-net-nat` | 포트 매핑(PCP, NAT-PMP, UPnP)과 들어오는 연결의 방화벽 확인 | `sc4j-net-nat/api/sc4j-net-nat.api` |
| `sc4j-runtime-link` | 런타임 명령줄과 종료 코드, 런처와 그 런타임 사이의 런처 링크 | `sc4j-runtime-link/api/sc4j-runtime-link.api` |
| `sc4j-beaconlink-api` | Beacon.Link 인터페이스(세션, 방, 채널, 오버레이 네트워크와 방 디렉터리)와 커뮤니티 인터페이스 | `sc4j-beaconlink-api/api/sc4j-beaconlink-api.api` |
| `sc4j-beaconlink-chat` | 채널 채팅 프레젠터와 텍스트 키로 된 커뮤니티 텍스트(`CommunityText`), 그 카탈로그 | `sc4j-beaconlink-chat/api/sc4j-beaconlink-chat.api` |
| `sc4j-engine-net` | 네트워크 게임 계층: 락스텝 전송, 방 모델과 로비, 헤드리스 네트워크 게임 | `sc4j-engine-net/api/sc4j-engine-net.api` |
| `sc4j-engine-client` | 클라이언트 플랫폼 계약과 헤드리스 플랫폼, 호스트, 씬, 입력, 렌더 API, 투영, 텍스트, UI 툴킷(위젯, 레이어, 테마, 대화 상자 정의), HUD, 커맨드 카드, 콘솔, 커서, 카메라, 월드 뷰, 오디오, 동영상 | `sc4j-engine-client/api/sc4j-engine-client.api` |
| `sc4j-engine-client-lwjgl` | 데스크톱 클라이언트 플랫폼 `LwjglPlatform`(GLFW, OpenGL, OpenAL, Ogg Vorbis, Windows 부가 기능). 구현은 내부 요소입니다 | `sc4j-engine-client-lwjgl/api/sc4j-engine-client-lwjgl.api` |
| `sc4j-engine-client-ffmpeg` | FFmpeg 동영상 디코더 `FfmpegVideoDecoder` | `sc4j-engine-client-ffmpeg/api/sc4j-engine-client-ffmpeg.api` |
| `sc4j-engine-script` | 스크립트 호스트(WebAssembly로 빌드한 QuickJS)와 그 인스펙터. wasmtime 바인딩은 내부 요소입니다 | `sc4j-engine-script/api/sc4j-engine-script.api` |
| `sc4j-engine` | 모드 API(`engine.mod`), 모드 호스트(`engine.mod.host`), 기본 헤드리스 태스크(`engine.mod.task`), 모드 정체성(`engine.mod.identity`), 클라이언트 셸과 저장된 게임 목록(`engine.app`), 설정 폼(`engine.app.form`), 엔진 기본 클라이언트와 씬(`engine.app.scene`), 위젯 없는 로비 부품(`engine.app.lobby`) | `sc4j-engine/api/sc4j-engine.api` |
| `sc4j-catalog` | GitHub 릴리즈, 릴리즈 버전, 새 릴리즈 확인, 모드 카탈로그 | `sc4j-catalog/api/sc4j-catalog.api` |
| `sc4j-translate` | `ModContext.getTranslator()`의 번역 계약: 번역기, 요청, 맥락과 용어집 항목, 번역, 상태, 우선순위 | `sc4j-translate/api/sc4j-translate.api` |

모드는 이 표에서 `sc4j-net-nat`, `sc4j-runtime-link`, `sc4j-engine-client-lwjgl`, `sc4j-engine-client-ffmpeg`를 뺀 모든 모듈을 대상으로 컴파일됩니다. 모드 플러그인이 `sc4j-engine`과 `sc4j-catalog`를 더하고, 이 둘이 나머지를 노출합니다([모드 제작 가이드 4.2절](mod-guide.ko.md#42-모드-플러그인-태스크와-설정)).

런타임은 이 표의 모든 모듈의 패키지를 자기에게서만 불러오므로, 모드 jar는 그 클래스를 바꾸거나 넓힐 수 없습니다(`ModClassLoader`).

### 1.2 배포되는 테스트 픽스처

모드의 테스트는 `testImplementation testFixtures('org.fogofwarlabs.sc4j:<module>:<version>')`으로 씁니다. 모듈의 테스트 픽스처 목록은 `<module>/api/<module>-test-fixtures.api`입니다.

| 모듈 | 테스트 픽스처 |
|---|---|
| `sc4j-base` | `DirectWorkService`, `ThreadCreationCheck` |
| `sc4j-install` | `FakeInstallationRecords` |
| `sc4j-mod-manifest` | `TestJarUtils` |
| `sc4j-net` | `LossyDatagramEndpoint`, `ManualNetworkClock` |
| `sc4j-net-nat` | `GatewayScenario` |
| `sc4j-beaconlink-api` | `RecordingBeaconLink`, `RecordingCommunitySession` |
| `sc4j-beaconlink-protocol` | `ManualProtocolClock` |
| `sc4j-beaconlink` | `ClientScenario`와 루프백 NAT 에뮬레이터(`LoopbackNat`, `LoopbackHosts`, `NatEndpoint`, `NatType`) |
| `sc4j-engine` | `TestModHost` |

`sc4j-beaconlink-protocol`과 `sc4j-beaconlink`는 테스트 픽스처만 API입니다. 다른 모듈은 테스트 픽스처를 배포하지 않습니다.

### 1.3 목록

목록은 컴파일된 클래스에 대한 `javap -protected -constants` 출력이며, 클래스마다 블록 하나, 클래스와 멤버는 정렬되어 있습니다.

| 성질 | 규칙 |
|---|---|
| 목록에 드는 클래스 | 자신과 감싸는 모든 클래스가 `public` 또는 `protected`이고 내부 요소(2절)가 아닌 클래스 |
| 순서 | 선언 순서는 목록을 바꾸지 않음 |
| 브리지 메서드 | 목록에 보임 |
| 애너테이션 | 보이지 않음. null 여부 변경은 리뷰에서만 잡히는 계약 변경(3.2절) |

## 2. 내부 요소

내부 요소는 엔진 모듈과 런타임을 위해 public이지만 API가 아니며, 어느 버전에서든 바뀌거나 없어질 수 있습니다. JetBrains 애너테이션 `@ApiStatus.Internal`이 붙어 있고, 내부 패키지의 `package-info`에 내부 요소라고 적혀 있습니다.

| 패키지 | 역할 | 모드가 대신 쓰는 것 |
|---|---|---|
| `org.fogofwarlabs.sc4j.engine.client.lwjgl.gl` | OpenGL 그래픽 장치 | `engine.client.render`: `HostWindow.getGraphicsDevice()`가 캔버스, 텍스처, 렌더 타깃, 셰이더 프로그램, 정점 버퍼, 패스를 만듦 |
| `org.fogofwarlabs.sc4j.engine.client.lwjgl.openal` | OpenAL 오디오 장치 | `engine.client.audio`: `ClientPlatform.openAudio()` |
| `org.fogofwarlabs.sc4j.engine.client.lwjgl.glfw` | GLFW 호스트, 창, 입력, 커서, 감마 제어, Windows 입력기 | `engine.client.host` 인터페이스(`ClientPlatform.createHost()`, `HostWindow`, `WindowInput`)와 값 타입 |
| `org.fogofwarlabs.sc4j.engine.client.lwjgl.stb` | Ogg Vorbis 디코더 | `ClientPlatform.getSoundDecoder()` |
| `org.fogofwarlabs.sc4j.engine.client.lwjgl.windows` | Windows 부가 기능 | `PlatformExtras.findTickClock()`, `PlatformExtras.findPointerSpeed()` |
| `org.fogofwarlabs.sc4j.engine.script.wasmtime` | Java FFM API로 만든 wasmtime 바인딩 | `engine.script`의 스크립트 호스트 |

| 애너테이션이 붙은 요소 | 적용 범위 | 목록 |
|---|---|---|
| `package-info` | 그 패키지의 클래스(하위 패키지 제외) | 빠짐 |
| 클래스 | 그 클래스와 중첩 클래스 | 빠짐 |
| 생성자나 메서드 | 그 멤버 | 목록에 남음 |

`apiDump`와 `apiCheck`는 컴파일된 클래스에서 애너테이션을 읽으므로, 붙이거나 떼면 목록이 바뀝니다. 위 표와 그 패키지의 `package-info`는 같은 커밋에서 바꿉니다. 빌드는 모드가 내부 요소를 쓰는 것을 막지 않습니다.

## 3. 버전

### 3.1 SC4J 버전과 엔진 API 버전

SC4J 버전(`gradle.properties`의 `version`, `sc4j-base`의 `Sc4jVersion.CURRENT`)은 유의적 버전 `MAJOR.MINOR.PATCH`입니다. 변경이 어느 부분을 올리는지는 3.2절이 정합니다.

엔진 API 버전(`sc4j-mod-manifest`의 `EngineVersion.CURRENT`)은 SC4J 버전의 `MAJOR.MINOR`입니다: `1.2.3`과 `1.2.0-SNAPSHOT`은 모두 `1.2`입니다. 모드 플러그인이 이 값을 모드 `sc4j-mod.json`의 `engine` 필드에 씁니다.

런처와 모드 호스트는 런타임의 엔진 API 버전이 모드의 `engine`을 지원할 때만 모드를 실행합니다(`EngineVersion.supports`):

| 런타임 | 실행하는 모드의 빌드 대상 |
|---|---|
| `0.N` | `0.N`만 |
| `M.N`, `M`은 1 이상 | `M.0`부터 `M.N`까지 |

### 3.2 무엇이 어느 번호를 바꾸는가

| 변경 | 올릴 SC4J 버전 부분 |
|---|---|
| 목록 줄이 지워지거나 호환되지 않게 바뀜: 클래스, 멤버, 생성자의 제거나 이름 변경, 인자, 반환, 필드 타입 변경, 접근 범위 축소, 모드 코드가 알 수 있는 `final`, `abstract`, `static` 변경, 모드가 구현하거나 확장하는 타입에 추상 메서드 추가, 검사 예외 추가, 상수 값 변경 | major |
| 목록 변경 없이 문서화된 계약이 바뀜: 반환하거나 받는 값, 예외 조건, 스레드나 생명주기 규칙, 입력의 null 허용 축소나 출력의 null 허용 확대 | major |
| 같은 입력의 시뮬레이션 결과가 바뀜(4절) | 적어도 minor |
| 추가만: 클래스, 멤버, 생성자, default 메서드, enum 상수(모드가 그 enum을 빠짐없이 switch하지 않는 경우), 호환되는 계약 확대 | minor |
| 사용 중단(3.3절) | minor |
| 목록과 계약 변경 없음(구현, 성능, 내부 요소) | patch |

바뀐 목록 줄은 지운 줄 하나와 추가한 줄 하나로 보입니다. 차이의 모양이 아니라 이 표로 정합니다.

### 3.3 사용 중단

minor 릴리즈에서 `@Deprecated`와 대체 요소를 밝히는 Javadoc `@deprecated` 태그를 붙입니다. `forRemoval = true`는 나중의 major 릴리즈에서 제거할 요소를 표시합니다. 사용 중단된 요소는 적어도 minor 릴리즈 하나 동안 남고, major 릴리즈에서만 제거됩니다.

### 3.4 1.0 이전

SC4J 버전은 0.x이고 엔진 API 버전은 `0.MINOR`입니다. 0.x에서는 안정성이 없습니다. 호환되지 않는 변경이 버전 변경 없이 일어날 수 있고, `.api` 차이로 드러납니다. 3.1절은 적용되며, 3.2절과 3.3절은 1.0부터 모두 적용됩니다.

## 4. 결정성, 리플레이, 저장 게임

시뮬레이션 결과가 바뀌면 API가 그대로여도 네트워크 게임과 리플레이가 깨지므로 적어도 minor 버전을 올립니다.

세션 정체성(`SessionIdentity`, 모드 실행은 `ModIdentity`)은 엔진 API 버전, 모드 id, 모드 버전, 모드 내용의 다이제스트, 모드가 더한 정체성 데이터의 다이제스트로 이루어집니다. 정체성이 다른 머신은 로비와 Beacon.Link 방에서 서로를 거부합니다.

| 파일 | 확장자 | 매직 | 불러오는 조건 |
|---|---|---|---|
| 엔진 리플레이 | `.sc4r` | `SC4R` | 정체성이 같음 |
| 엔진 저장 게임 | `.sc4s` | `SC4S` | 정체성이 같음 |

리플레이와 저장 게임은 엔진 API 버전 사이에 호환되지 않습니다.

스크립트 호스트(`sc4j-engine-script`)는 시뮬레이션의 일부입니다. 스크립트 머신의 단계, 연료, 메모리, 상태 해시는 다음에 달려 있습니다:

- QuickJS 빌드 `quickjs.wasm`과 `quickjs-debug.wasm`: quickjs-ng 소스, `quickjs-ng.patch`, `sc4j-host.c`(디버그 빌드는 `sc4j-debugger.c`도), wasi-sdk 34, 컴파일러와 링커 옵션
- 50.0.3으로 고정된 wasmtime 버전

둘 중 하나가 바뀌면 적어도 minor 버전을 올립니다.

## 5. 와이어 형식과 파일 형식

형식마다 자기 버전 번호가 있습니다. 1.0 전에는 모든 번호가 1이고, 형식은 번호를 바꾸지 않고 바뀔 수 있으며, 예전 구조는 읽지도 옮기지도 않습니다. 번호가 다른 양 끝은 서로를 거부하고, 읽는 쪽은 번호가 다른 파일을 거부합니다.

| 형식 | 버전 | 위치 |
|---|---|---|
| 데이터그램 위의 락스텝 전송: 턴, 재전송, 이탈, 탈락 합의 | 1 | `DatagramLockstepTransport.PROTOCOL_VERSION`(`sc4j-engine-net`) |
| LAN 방 디렉터리 | 1 | `LanRoomDirectory.PROTOCOL_VERSION`(`sc4j-net`) |
| 페이로드 전송 | 1 | `TransferWire.VERSION`(`sc4j-net`, 패키지 `net.transfer`) |
| 네트워크 로비, 게임 데이터그램의 방 키 | 1 | `JoinCheck.PROTOCOL_VERSION`(`sc4j-engine-net`, 와이어 형식은 `LobbyHost`, 태그는 `AuthenticatedDatagramLink`) |
| 게임 메시지(메시지와 나가기 레코드, 채널)와 시작 장벽 보고(채널 1, 단계 이름) | 1 | `JoinCheck.PROTOCOL_VERSION`을 함께 씀(`sc4j-engine-net`, 와이어 형식은 `PeerMessages`와 `StartBarrier`) |
| Beacon.Link 프로토콜: 엔벨로프, 메시지, 레코드, 채널 신호와 데이터그램 | 1 | `Envelope.PROTOCOL_VERSION`(`sc4j-beaconlink-protocol`, [프로토콜 참조](beaconlink/protocol.ko.md)) |
| Beacon.Link 파일: 노드 목록, 학습한 피어, 키 파일, 계정, 친구와 무시한 플레이어 | 1 | `NodeListFile.FORMAT`, `PeerStore.FORMAT`, `IdentityKeyFileUtils.VERSION`, `AccountStore`, `PlayerListStore.FORMAT`([프로토콜 참조, "파일"](beaconlink/protocol.ko.md#파일)) |
| Beacon.Link 계정 백업(`.sc4jaccount`) | 1 | `AccountBackup.VERSION`(`sc4j-beaconlink-peer`) |
| 모드 매니페스트(`sc4j-mod.json`) | 1 | `ModManifestReader.FORMAT`(`sc4j-mod-manifest`) |
| 설정 값 파일(`settings.json`, `shared-settings.json`) | 1 | `SettingValuesFile.FORMAT`(`sc4j-mod-manifest`) |
| 모드 카탈로그 | 1 | `ModIndex.FORMAT`(`sc4j-catalog`) |
| 엔진 리플레이 | 1 | `EngineReplayFormat`(`sc4j-engine-sim`) |
| 엔진 저장 게임 | 1 | `EngineSaveFormat`(`sc4j-engine-sim`) |
| JSON 맵 | 1 | `JsonMapLoader.VERSION`(`sc4j-engine-sim`) |
| 표준 팩 매니페스트(`pack.json`) | 1 | `PackManifest.FORMAT`(`sc4j-engine-asset`, 패키지 `engine.resource.pack`) |
| 표준 팩 콘텐츠(`content.json`) | 1 | `PackContentReader.FORMAT`(`sc4j-engine-sim`, 패키지 `engine.pack`) |
| 세션 정체성 와이어 형식 | 자기 번호 없음. 이를 담는 형식의 버전을 따름 | `SessionIdentity`(`sc4j-base`) |

## 6. 목록 갱신

| 태스크 | 하는 일 |
|---|---|
| `apiDump` | main 클래스에서 `api/<module>.api`를 씀 |
| `testFixturesApiDump` | 테스트 픽스처 클래스에서 `api/<module>-test-fixtures.api`를 씀 |
| `apiCheck` | main 클래스가 `api/<module>.api`와 다르면 실패하고(파일이 없으면 빈 목록), 클래스마다 지운 줄(`-`)과 추가한 줄(`+`)을 출력 |
| `testFixturesApiCheck` | 테스트 픽스처와 `api/<module>-test-fixtures.api`에 대해 같은 일을 함 |

`check`(따라서 `build`)는 1.1절의 모든 모듈에 `apiCheck`를, 1.2절의 모든 모듈에 `testFixturesApiCheck`와 `testFixturesJavadoc`을 실행합니다.

1. Javadoc과 함께 변경합니다.
2. `gradlew apiDump testFixturesApiDump` 또는 `gradlew :<module>:apiDump`(`:<module>:testFixturesApiDump`)를 실행합니다.
3. `.api` 차이를 3.2절로 검토하고 버전 영향을 커밋 메시지에 적습니다.
4. `.api` 파일을 변경과 함께 커밋합니다. API 변경 둘을 병합한 뒤에는 병합 결과에서 `apiDump`를 다시 실행합니다.

의도하지 않은 `apiCheck` 실패는 변경이 실수로 API를 건드렸다는 뜻이므로, 그 부분을 되돌립니다.
