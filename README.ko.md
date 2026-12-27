<h1 align="center">
  <img src="docs/branding/sc4j-logo.svg" alt="SC4J 로고" width="160">
  <br>
  SC4J
</h1>

<p align="center">Java로 만든 실시간 전략 게임 엔진. 모드 런타임, 런처, P2P 온라인 플레이를 함께 제공합니다.</p>

<p align="center">
  <a href="https://central.sonatype.com/artifact/org.fogofwarlabs.sc4j/sc4j-engine"><img src="https://img.shields.io/maven-central/v/org.fogofwarlabs.sc4j/sc4j-engine" alt="Maven Central"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-Apache--2.0-blue" alt="License: Apache-2.0"></a>
</p>

<p align="center"><a href="README.md">English</a> | <b>한국어</b></p>

---

SC4J(Simulation Core for Java)는 실시간 전략 게임 엔진입니다. 게임은 **모드**이며, 런타임이 불러오고 런처가 보여 주는 jar 하나입니다.

- 틱마다 상태 해시를 내는 결정적 시뮬레이션. 네트워크에서는 락스텝이나 롤백으로 진행합니다.
- 경로 탐색, 이동, 충돌, 시야, 경제, 채집, 전투, 투사체, 생산, 명령, 트리거, 컴퓨터 플레이어의 기본 시스템. 모드가 어느 것이든 바꿀 수 있습니다.
- 표준 데이터 팩(JSON, PNG, WAV)과 파일 하나짜리 JSON 맵.
- 씬, 입력, OpenGL 렌더러, 정사각형과 아이소메트릭 투영, HUD가 있는 기본 게임 화면, 오디오, 동영상을 갖춘 클라이언트.
- 리플레이와 저장 게임. 기록한 모드 정체성에 묶입니다.
- 로컬 네트워크의 방과 게임. 중앙 서버 없는 Beacon.Link 방, 채팅, 귓속말, 친구, 접속 상태.
- 모드를 보여 주고 설치, 업데이트하며, 모드 설정을 묻고 실행을 시작하는 런처. 런처가 열려 있는 동안 Beacon.Link 노드도 실행합니다.
- 세션마다 모드 하나를 자체 클래스 로더에서 실행하는 모드 런타임.
- 모듈별로 목록을 두고 빌드가 검사하는 엔진 API([API 정책](docs/api-policy.ko.md)).

이 저장소에는 엔진, 런타임, 런처, Beacon.Link, 예제 모드 두 개가 있습니다. [`mods/example/`](mods/example/)(id `example`)은 엔진 기본 클라이언트로 만든 작은 게임이고, [`mods/example-client/`](mods/example-client/)(id `example-client`)는 자체 클라이언트를 가진 모드입니다. 예제는 모드 제작자용이며 사용자 패키지에는 들어 있지 않습니다. 스타크래프트: 리마스터 모드와 SC:R Crossover는 각자의 저장소에 있습니다: [sc4j-scr](https://github.com/fogofwarlabs/sc4j-scr), [sc4j-scr-crossover](https://github.com/fogofwarlabs/sc4j-scr-crossover).

## 설치

GitHub 릴리즈마다 플랫폼별 사용자 패키지 `SC4J-<version>-<platform>.zip`이 있습니다. `<platform>`은 `windows-x64`, `linux-x64`, `linux-arm64`, `macos-arm64`(Apple Silicon) 중 하나입니다. 패키지에는 런처, 런타임, 그 플랫폼의 Java 런타임이 들어 있고 모드는 없습니다. 게임 창에는 OpenGL 3.3이 필요합니다.

- **Windows**: zip을 풀고 `SC4J.exe`(또는 `SC4J.bat`)를 실행합니다.
- **Linux**: 프로그램 권한을 유지하는 `unzip`으로 풀고 `./SC4J`를 실행합니다. 런처에는 GTK 3이 필요합니다.
- **macOS**: zip을 풉니다. 패키지에 개발자 서명이 없으므로 먼저 내려받은 파일의 격리 속성을 지웁니다: `xattr -dr com.apple.quarantine <folder>`. 그다음 Finder에서 `SC4J.command`를 열거나 터미널에서 `./SC4J`를 실행합니다.

SC4J는 사용자 파일을 설치 폴더의 `userdata/`에 둡니다. 이 폴더는 처음 시작할 때 만들어집니다.

런처는 자기 플랫폼의 SC4J 릴리즈로 스스로 업데이트합니다. 업데이트는 패키지에 포함된 모드 jar(`launcher/package-mods.txt`에 기록)도 바꾸고, 이전 패키지에는 있었지만 새 패키지에는 없는 jar는 지웁니다. `userdata/`와 `mods/`의 다른 jar는 그대로 남고, 플레이어가 지운 포함 jar는 다시 추가하지 않습니다.

런처는 GitHub 저장소(`owner/name`)의 최신 릴리즈에서 모드를 설치합니다. 저장소는 직접 입력하거나 모드 카탈로그 [`fogofwarlabs/sc4j-mods`](https://github.com/fogofwarlabs/sc4j-mods)에서 고릅니다.

모드는 Maven Central의 `org.fogofwarlabs.sc4j:sc4j-engine`으로 컴파일합니다. 빌드 구성은 [모드 템플릿](https://github.com/fogofwarlabs/sc4j-mod-template)에 있습니다.

## 빠른 시작

소스에서 빌드하려면 JDK 25가 필요하며, Gradle은 Gradle 래퍼가 내려받습니다. 명령은 저장소 루트의 PowerShell에서 실행합니다(Linux와 macOS에서는 `./gradlew`).

| 명령 | 결과 |
|---|---|
| `.\gradlew.bat build` | 컴파일, 단위 테스트, 검사 |
| `.\gradlew.bat devInstall` | 개발용 설치본 `build/dev-install/`(런처, 런타임, `mods/example.jar`, `mods/example-client.jar`) |
| `.\gradlew.bat runDevLauncher` | 개발용 설치본의 런처 열기 |
| `.\gradlew.bat runDevInstall -Psc4j.mod=<id>` | 개발용 설치본의 `mods/<id>.jar` 실행(기본값 `example`) |
| `.\gradlew.bat distribution` | 이 플랫폼의 사용자 패키지 `build/distributions/SC4J-<version>-<platform>.zip` |
| `.\gradlew.bat :sc4j-beaconlink-node:installDist` | 헤드리스 Beacon.Link 노드 `sc4j-beaconlink-node/build/install/sc4j-beaconlink-node/` |

개발용 설치본의 런처는 `build/dev-install/mods/`의 모든 jar를 보여 줍니다. 다른 저장소의 모드는 `installMod -Psc4j.install=<이 저장소>\build\dev-install`로 이곳에 설치하며, `devInstall`은 그 jar를 지우지 않고, 예전 패키지가 함께 넣던 모드 jar는 지웁니다.

## 문서

| 문서 | 주제 |
|---|---|
| [모드 제작 가이드](docs/mod-guide.ko.md) | 모드 만들기 |
| [모드 템플릿](https://github.com/fogofwarlabs/sc4j-mod-template) | 빌드, 실행, 설치가 되는 시작용 모드 |
| [엔진 API 정책](docs/api-policy.ko.md) | API 범위, 버전, 내부 요소 |
| [Beacon.Link 프로토콜](docs/beaconlink/protocol.ko.md) | 와이어 프로토콜과 파일 |
| [Beacon.Link 운영 가이드](docs/beaconlink/operator.ko.md) | 다른 플레이어를 위한 노드 운영 |
| [브랜딩](docs/branding/README.ko.md) | 로고, 배너, PNG 내보내기 |
| [기여 안내](CONTRIBUTING.ko.md) | 개발 환경, 저장소 구성, 테스트, 코드 스타일, 커밋, 릴리즈 |

## 라이선스

[Apache License 2.0](LICENSE). 저장소와 배포본의 서드파티 자료는 [NOTICE](NOTICE)에, 라이선스 전문은 [`licenses/`](licenses/)에 있습니다.

| 자료 | 라이선스 | 자세히 |
|---|---|---|
| 배포본의 라이브러리(LWJGL, JavaCPP, FFmpeg, OpenJFX 등) | 각 라이브러리의 라이선스 | [NOTICE](NOTICE), [`licenses/`](licenses/) |
