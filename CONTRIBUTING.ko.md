# SC4J 기여 안내

[English](CONTRIBUTING.md) | **한국어**

명령은 [README](README.ko.md#빠른-시작)처럼 실행합니다.

## 개발 환경

- JDK 25. Gradle 9.1.0은 래퍼로 실행합니다.
- IntelliJ IDEA: 저장소 루트를 열고 Gradle 빌드를 가져온 뒤, 프로젝트 SDK와 Gradle JVM(Settings, Build Tools, Gradle)을 JDK 25로 설정합니다.

## 저장소 구성

| 경로 | 내용 |
|---|---|
| `sc4j-base` | 예외, 로깅, 작업 서비스, 바이너리·JSON·텍스트 도우미, 파일과 권한, 세션 정체성 |
| `sc4j-install` | 설치 구조, 소유자(모드, 런처, Beacon.Link, 번역)별 파일, 설치 기록 |
| `sc4j-mod-manifest` | 모드 매니페스트 `sc4j-mod.json`, 설정, 버전, 릴리즈 상태 |
| `sc4j-mod-check` | 모드의 클래스 파일을 불러오기 전에 하는 검사: JDK, 엔진, 표시가 모드에 여는 것 |
| `sc4j-engine-core` | 고정소수점 수학, 플레이어 |
| `sc4j-engine-asset` | 리소스 모델, 타입별 리소스 제공자, 표준 데이터 팩 리소스 |
| `sc4j-engine-sim` | 게임, 유닛, 상태 해시와 스냅샷, 지형, 맵 격자, 콘텐츠, 기본 시스템, 명령, 커맨드, 컴퓨터 플레이어, 트리거, 팩 콘텐츠, 맵, 락스텝과 롤백, 리플레이, 저장 게임 |
| `sc4j-net` | 시뮬레이션 없는 네트워크 계층: 데이터그램 링크와 포트, 로컬 네트워크, 방, 모드 자신의 소켓, 방 키 태그, 신뢰 스트림, 페이로드 전송, 방 목록 |
| `sc4j-net-nat` | 포트 매핑(PCP, NAT-PMP, UPnP), 들어오는 연결의 방화벽 규칙 확인과 프로그램 허용 요청 |
| `sc4j-engine-net` | 네트워크 게임 계층: 락스텝 전송, 방과 로비, 헤드리스 네트워크 게임 |
| `sc4j-engine-client` | 플랫폼 계약, 헤드리스 플랫폼, 호스트, 씬, 입력, 렌더 API, 투영, UI 도구, HUD, 콘솔, 카메라, 월드 뷰, 오디오, 동영상 |
| `sc4j-engine-client-lwjgl` | 데스크톱 플랫폼: GLFW, OpenGL, OpenAL, Ogg Vorbis |
| `sc4j-engine-client-ffmpeg` | FFmpeg 동영상 디코더 |
| `sc4j-engine-script` | 스크립트 호스트: WebAssembly로 빌드한 QuickJS를 wasmtime에서 실행 |
| `sc4j-engine` | 모드가 컴파일하는 모드 API와 클라이언트 애플리케이션 |
| `sc4j-runtime` | 모드 jar 하나를 창으로 또는 헤드리스로 실행 |
| `sc4j-launcher` | 런처(JavaFX) |
| `sc4j-runtime-link` | 런타임 프로세스 계약(`RuntimeArguments`, `RuntimeExitCode`)과 런처와 그 런타임 사이의 로컬 채널: 토큰, 프레임, 이름 붙은 서비스 |
| `sc4j-translate` | 모드가 보는 번역 계약: 번역기, 문맥(텍스트 종류, 설명, 용어집)을 담은 요청, 번역, 상태 |
| `sc4j-translate-service` | 채팅 번역: 모델 프리셋과 그 내려받기, Index-Translate-2B 프리셋(llama-java를 거친 llama.cpp, GPU 또는 CPU), NLLB 프리셋(SentencePiece, CTranslate2), fastText 언어 식별기, 서비스와 캐시 |
| `sc4j-translate-link` | 런처 링크 위의 번역 서비스: 런처가 런타임에 주는 서비스, 그 서비스로 보내는 런타임의 번역기 |
| `sc4j-catalog` | 게시된 데이터: GitHub 릴리즈, 새 릴리즈 확인, 모드 카탈로그. 런처와 런타임이 씁니다 |
| `sc4j-beaconlink-protocol`, `-peer`, `-node`, `sc4j-beaconlink` | Beacon.Link 와이어 프로토콜, 피어 라이브러리, 헤드리스 노드, 클라이언트 |
| `sc4j-beaconlink-api`, `sc4j-beaconlink-chat` | Beacon.Link와 커뮤니티 인터페이스. 채널 채팅과 커뮤니티 텍스트(시뮬레이션 없음) |
| [`build-logic/`](build-logic/) | 빌드 규칙과 모드 Gradle 플러그인 |
| [`mods/example/`](mods/example/) | 엔진 기본 클라이언트를 쓰는 예제 모드 |
| [`mods/example-client/`](mods/example-client/) | 자체 클라이언트를 가진 예제 모드 |
| [`tools/`](tools/) | `api-check`(API 목록, 바깥에 닿는 멤버의 표시), `layer-check`(패키지 계층), `determinism-check`(런타임 프로세스 사이에서 모드의 게임 비교), `windows-manifest`(Windows 프로그램의 UTF-8 코드 페이지) |
| [`docs/`](docs/README.ko.md) | 가이드와 참조 문서 |
| [`licenses/`](licenses/) | 서드파티 라이선스 전문 |

## 빌드와 테스트

| 명령 | 실행 내용 |
|---|---|
| `.\gradlew.bat build` | 컴파일, 단위 테스트(`test`), `check`: API 목록, 모드용 표시(`checkOutside`), 패키지 계층(`layerCheck`), 결정성 검사, 런타임 프로세스 사이의 예제 모드 게임 비교(`determinismCheck`), 모드 이름 검사 |
| `.\gradlew.bat :sc4j-engine-sim:test` | 모듈 하나의 테스트 |
| `.\gradlew.bat :mods:example:test --tests org.fogofwarlabs.sc4j.example.ExampleModTest` | 테스트 클래스 하나 |
| `.\gradlew.bat :sc4j-runtime:distributionTest` | 사용자 패키지를 만들어 풀고 그 런타임을 헤드리스로 시작 |
| `.\gradlew.bat :sc4j-beaconlink:simulationTest` | 메모리 안 네트워크의 Beacon.Link 시뮬레이션, 피어 최대 약 천 개(각각 몇 초에서 몇 분) |
| `.\gradlew.bat :sc4j-engine-script:wasmtimeTest :sc4j-engine-script:precompiledTest :sc4j-engine:wasmtimeTest` | wasmtime 위의 스크립트 호스트 테스트와 클라이언트 제어 스크립트 테스트 |

`sc4j-engine-client-lwjgl`의 OpenGL, GLFW 검사는 Gradle 속성 `sc4j.render.smoke`가 `true`(`gradle.properties`의 기본값)인 동안 숨은 창을 엽니다. `-Psc4j.render.smoke=false`로 끄며, macOS에서는 늘 꺼져 있습니다.

스크립트 호스트 테스트에는 이 플랫폼의 wasmtime 50.0.3 C API 릴리즈 압축을 푼 폴더가 필요합니다. Gradle 속성 `sc4j.wasmtime.dir`이나 환경 변수 `SC4J_WASMTIME_DIR`로 그 폴더를 지정합니다. `test`와 `check`는 이 테스트를 실행하지 않으며, 폴더가 없으면 이 테스트는 실패합니다.

wasmtime 폴더가 없으면 이 빌드의 런타임 `lib/natives`에 wasmtime 라이브러리가 들어가지 않고 모드 플러그인도 스크립트 네이티브 파일을 준비하지 않아, 스크립트가 실행되지 않습니다.

QuickJS 빌드 `quickjs.wasm`과 `quickjs-debug.wasm`은 저장소에 들어 있습니다. `:sc4j-engine-script:updateQuickJsWasm`은 `sc4j-engine-script/src/main/c`에서 둘을 다시 빌드하고, `:sc4j-engine-script:checkQuickJsWasm`은 빌드가 같은 바이트를 내는지 검사합니다. 둘 다 wasi-sdk 34가 필요하며, Gradle 속성 `sc4j.wasiSdk.dir`이나 환경 변수 `WASI_SDK_PATH`로 폴더를 지정합니다.

## 코드 스타일

주변 코드와 아래 규칙을 따릅니다.

- 공백 4칸, 탭 없음. 한 줄은 150열 정도까지이며, 긴 인자 목록은 의미 단위로 나눕니다.
- `throws`는 닫는 `)`와 같은 줄에서 시작합니다.
- `if`, `else`, `for`, `while`, `do` 본문에는 항상 중괄호를 씁니다.
- 빈 줄로 필드와 문장의 묶음을 나눕니다. 연속된 단순 대입은 `=`의 열을 맞춥니다.
- 멤버 순서: 상수, static 필드, 중첩 타입, static 초기화 블록, static 메서드, 인스턴스 필드, 생성자, 인스턴스 메서드.
- 파일의 줄 끝 형식을 유지합니다.
- 줄이지 않은 단어를 씁니다(`index`, `packetLength`). ID는 `Id`로 씁니다(`getId`).
- 메서드는 동사로 시작합니다: `get`, `find`, `read` / `set` / `is`, `has`, `can` / `create`, `of`, `from`, `parse`. 반대 동작은 짝을 맞춥니다(`readPacket`, `writePacket`).
- 의미 있는 수치는 `static final` 상수나 enum으로 둡니다. 단순한 `0`, `1`, `-1`은 그대로 둡니다.
- 구현 클래스는 확장할 의도가 없으면 `final`입니다. 도우미는 private 생성자를 가진 `final` `*Utils` 클래스입니다.
- `record`는 쓰지 않습니다. 데이터 클래스에는 명시적 getter를 둡니다.
- 인스턴스 필드는 생성자에서 정하고 `this.`로 읽습니다.
- 지역 변수는 타입을 명시합니다(`var` 없음).
- 참조형 필드, 인자, 반환값은 모두 `@NotNull` 또는 `@Nullable`(JetBrains annotations)입니다.
- 새 예외는 `org.fogofwarlabs.sc4j.base.exception.Exceptions`에서 번호 placeholder로 만듭니다: `throw Exceptions.newIllegalStateException("Invalid frame index: {0}", index);`
- 모든 public 클래스와 모든 public API 메서드, 생성자에는 Javadoc이 있습니다. `javadoc`은 경고 없이 실행됩니다.
- Javadoc과 주석은 영어로 씁니다. 요약은 3인칭 동사(`Creates`, `Returns`)로 시작합니다. Markdown 대신 `{@code}`와 `{@link}`를 씁니다.
- Javadoc 태그는 `@param`, `@return`, `@throws` 순서로 한 줄씩 씁니다. 설명은 소문자로 시작해 마침표 없이 끝나며, `@throws`는 `if ...`로 씁니다.
- 주석은 쉽게 알 수 없는 코드가 하는 일을 적고, 변경의 경과는 적지 않습니다.
- 엔진 모듈은 어떤 모드도 이름으로 쓰지 않습니다. `mods/`의 모드는 다른 게임의 이름을 쓰지 않습니다.
- 시뮬레이션 코드는 결정적입니다(모드 제작 가이드의 [결정성](docs/mod-guide.ko.md#31-결정성-공유-상태와-로컬-상태)).
- 파일, 네트워크, 다른 프로그램, 네이티브 코드에 닿는 공개 멤버에는 `@OpenToMods`나 `@ClosedToMods`를 붙입니다([API 정책](docs/api-policy.ko.md#22-모드에-닫힌-요소)).
- 테스트 클래스는 `<Subject>Test`입니다. 테스트 메서드는 확인하는 내용을 말하는 `snake_case` 이름입니다.

## 커밋과 풀 리퀘스트

- 커밋 하나에 주제 하나.
- 제목은 식별자를 백틱으로 감싼 짧은 영어 명령문입니다(``Fix `ReplayReader` for empty files``). 본문이 필요하면 바뀐 부분을 `* ` 줄로 적습니다.
- 버전 변경 커밋은 ``Bump version to `X.Y.Z` ``입니다.
- 풀 리퀘스트는 `develop`으로 보내며 squash로 병합합니다. 풀 리퀘스트 제목이 커밋 제목이 됩니다.
- 풀 리퀘스트 전에 `.\gradlew.bat build`가 통과해야 합니다. 실행한 테스트를 적습니다.
- API 변경은 다시 생성한 `.api` 파일을 함께 커밋하고 버전 영향을 커밋 메시지에 적습니다([API 정책](docs/api-policy.ko.md#6-목록-갱신)).
- 동작 변경에는 테스트를 함께 넣습니다.
- 빌드 결과물, 로컬 경로, 게임 데이터는 커밋하지 않습니다.
- 새 에셋은 모드에 담아 재배포할 수 있는 라이선스여야 합니다. 라이선스 파일과 고지문을 옆에 두고 [NOTICE](NOTICE)에 항목을 추가합니다.
- CI는 `main`이나 `develop`으로 들어오는 모든 풀 리퀘스트에서 Windows, Linux, macOS의 테스트, 결정성 검사, 모드 이름 검사를 실행하고, Linux에서는 API 검사, 표시와 패키지 계층 검사, Javadoc, 시뮬레이션 결정성 검사, 모드 플러그인 테스트도 실행하며, Windows와 Linux에서 QuickJS 빌드를 검사합니다. 병합 전에 `test` 검사가 통과해야 합니다.

## 릴리즈

- `develop`은 버전 `X.Y.Z-SNAPSHOT`을 가집니다. `develop`에 푸시할 때마다 Central Portal에 스냅샷을 게시합니다.
- 릴리즈는 `develop`에서 `gradle.properties`에 `version=X.Y.Z`를 정하고, `develop`에서 `main`으로 ``Release version `X.Y.Z` `` 제목의 풀 리퀘스트를 열어 merge commit으로 병합합니다.
- `main`에 푸시할 때마다 릴리즈를 Maven Central에 게시하고, 플랫폼별 사용자 패키지와 그 `.sha256` 파일이 붙은 태그와 GitHub 릴리즈 `vX.Y.Z`를 만듭니다.
- 릴리즈 워크플로가 끝나면 `SC4J-X.Y.Z-windows-x64.zip`을 `SC4J-X.Y.Z.zip`이라는 이름으로 GitHub 릴리즈 `vX.Y.Z`에 한 번 더 직접 올립니다. 워크플로는 이 파일을 올리지 않습니다.
- `main`은 태그가 아직 없는 릴리즈 버전만 받습니다.

## 기여물의 라이선스

따로 밝히지 않으면 기여물은 [Apache License 2.0](LICENSE)으로 라이선스됩니다(5절).
