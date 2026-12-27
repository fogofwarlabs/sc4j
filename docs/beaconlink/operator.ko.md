# Beacon.Link 노드 운영 가이드

[English](operator.md) | **한국어**

다른 플레이어가 네트워크에 들어올 때 거치는 노드를 실행하는 방법입니다. 계속 켜 두는 데스크톱에서는 런처의 노드를, 서버에서는 헤드리스 노드 `sc4j-beaconlink-node`를 씁니다. 모든 SC4J는 Beacon.Link 피어이며 중앙 서버는 없습니다. 와이어 세부 사항: [프로토콜 참조](protocol.ko.md).

노드는 사용자가 보는, 네트워크에서 실행 중인 SC4J 프로그램입니다: 런처의 노드, 헤드리스 노드, 노드 목록의 항목. 피어는 프로토콜이 보는 참가자(노드, 또는 게임에 내장된 피어)이거나 연결의 상대편입니다: 피어 키, 전체 피어, 학습한 피어.

## 전체 피어가 하는 일

전체 피어는 모르는 상대가 닿을 수 있는 피어입니다. 하는 일은 다음과 같습니다.

- 조회를 라우팅합니다(Kademlia).
- 자기 다이얼백 자체 시험을 실행하고, 다른 피어의 시험을 돕습니다.
- 자기 ID에 가장 가까운 토픽을 저장하고 그 레코드(방, 접속 상태, 채팅 줄, 로그아웃)를 가십합니다.
- NAT 뒤 플레이어의 홈 노드가 됩니다: 플레이어의 연결을 등록하고(플레이어 키당 최대 8개), 관찰된 주소를 알려 주고(STUN 서비스 불필요), 레코드를 게시하고 보내 주며, 홀 펀칭 신호와 봉인된 귓속말을 중계합니다.
- 다른 곳에서 로그아웃된 연결을 거부합니다(`SIGNED_OUT`).
- 핑에 답합니다.

전체 피어는 자신이 참여하지 않은 게임의 트래픽을 나르지 않고, 채널 데이터그램을 중계하지 않습니다. 서명된 레코드나 신호를 위조할 수 없으며 버리거나 늦출 수만 있고, 플레이어는 여러 노드를 씁니다.

## 런처로 다른 플레이어 돕기

열려 있는 모든 런처는 로그인 여부와 관계없이 이 컴퓨터의 노드를 실행합니다. 노드는 자체 시험을 통과하면 전체 피어가 됩니다.

1. 런처, 설정, Beacon.Link: "다른 플레이어 연결 돕기"를 켜고, UDP 포트(기본값 7455)를 정하고, "적용"을 누릅니다.
2. 공유기: "공유기 포트 자동 열기(UPnP)"가 켜져 있고 공유기가 포트를 열면(로그 줄 `port mapping by ...`) 할 일이 없습니다. 아니면 UDP(TCP 아님) 7455를 이 컴퓨터로 포워딩하고, 이 컴퓨터에 고정 LAN 주소를 줍니다(DHCP 예약).
3. Windows Defender 방화벽: 방화벽이 SC4J를 막는다는 알림이 나오면 "허용"을 누르고 Windows의 승인 창을 승인합니다.
4. 런처를 켜 둡니다. 게임은 열려 있지 않아도 됩니다.

결과: 패널에 "연결됨"과 "외부 접속 가능"이 나옵니다.

## 헤드리스 노드 실행

헤드리스 노드에는 Java 25가 필요합니다(헤드리스로 충분).

1. 배포판을 빌드합니다: `gradlew :sc4j-beaconlink-node:installDist`. 결과는 `sc4j-beaconlink-node/build/install/sc4j-beaconlink-node/`에 생깁니다.
2. 상태 폴더와 수신 주소를 주고 노드를 시작합니다. 예: `bin/sc4j-beaconlink-node --state /var/lib/sc4j-node --bind 203.0.113.7:7455`. 네트워크의 첫 노드는 `--peer` 없이 실행하고, 다른 노드는 `--peer <host>:<port>`로 시드를 하나 이상 지정합니다.
3. 서버 방화벽에서 그 포트의 들어오는 UDP를 엽니다. NAT 뒤에서는 UDP 포워딩의 내부 주소에 바인딩합니다.
4. Ctrl+C, SIGTERM, 서비스 중지로 노드를 멈춥니다.

결과: 로그에 `Node <key> listens at ...`가 나오고, 피어가 답하면 `Network state: CONNECTED`, 자체 시험을 통과하면 `Reachable: ...`가 나옵니다.

배포판의 내용:

| 경로 | 내용 |
|---|---|
| `bin/sc4j-beaconlink-node`, `bin/sc4j-beaconlink-node.bat` | 시작 스크립트 |
| `lib/` | 노드, 피어 라이브러리, 프로토콜, 기반. 엔진, 모드, 그래픽 없음 |
| `docs/` | `operator.md`, `operator.ko.md`, `protocol.md`, `protocol.ko.md` |
| `LICENSE`, `NOTICE`, `licenses/` | 라이선스 |

## Linux 서비스로 헤드리스 노드 실행

예: Rocky Linux 9, vCPU 1개, 1 GB, 인터페이스에 공인 IP.

```sh
dnf install java-25-openjdk-headless tar
useradd --system --no-create-home --shell /sbin/nologin sc4j
tar -xf sc4j-beaconlink-node.tar -C /opt           # the installDist folder, as /opt/sc4j-beaconlink-node
```

`/etc/systemd/system/sc4j-node.service`:

```ini
[Unit]
Description=SC4J Beacon.Link node
After=network-online.target
Wants=network-online.target

[Service]
User=sc4j
Group=sc4j
Environment=JAVA_OPTS=-Xmx256m
Environment=SC4J_BEACONLINK_NODE_CACHE=/var/cache/sc4j-node
ExecStart=/opt/sc4j-beaconlink-node/bin/sc4j-beaconlink-node --state /var/lib/sc4j-node --bind 203.0.113.7:7455
StateDirectory=sc4j-node
CacheDirectory=sc4j-node
Restart=always
RestartSec=10
MemoryMax=512M
NoNewPrivileges=true
ProtectSystem=strict
ProtectHome=true
PrivateTmp=true

[Install]
WantedBy=multi-user.target
```

```sh
systemctl daemon-reload
systemctl enable --now sc4j-node
journalctl -u sc4j-node -f                         # or /var/lib/sc4j-node/logs/
```

- `StateDirectory=`와 `CacheDirectory=`가 쓰기 가능한 `/var/lib/sc4j-node`와 `/var/cache/sc4j-node`를 만듭니다. `ProtectSystem=strict`에서 나머지는 읽기 전용이므로 `SC4J_BEACONLINK_NODE_CACHE`는 `/opt` 밖을 가리킵니다.
- `MemoryMax=`는 프로세스 전체의 상한입니다. 힙보다 넉넉히 크게 둡니다.
- 공인 IP가 있는 인터페이스의 주소에 바인딩합니다(`ip -4 addr`).
- 방화벽: 들어오는 UDP만. 예: `firewall-cmd --permanent --add-port=7455/udp && firewall-cmd --reload` 또는 `ufw allow 7455/udp`.
- 다른 컴퓨터에서 런처의 노드 확인(설정, Beacon.Link, 노드, Ping)으로 확인합니다. 왕복 시간, 버전(`sc4j-beaconlink-peer 0.11`), 관찰된 외부 IP가 나오거나 "응답 없음"이 나옵니다.

**업데이트**:

1. 빌드: `gradlew :sc4j-beaconlink-node:installDist` 다음 `tar -cf sc4j-beaconlink-node.tar -C sc4j-beaconlink-node/build/install sc4j-beaconlink-node`. 파일을 서버(`/tmp`)로 복사합니다.
2. `systemctl stop sc4j-node`.
3. `rm -rf /opt/sc4j-beaconlink-node && tar -xf /tmp/sc4j-beaconlink-node.tar -C /opt`. 상태 폴더는 그대로입니다.
4. 유닛이 바뀌었으면 `systemctl daemon-reload`, 그다음 `systemctl start sc4j-node`.
5. 로그에 같은 `Peer key`, `listens at`, 피어가 답하면 `Network state: CONNECTED`가 나옵니다.

**다른 컴퓨터로 옮기기**: 상태 폴더를 복사합니다. 키가 정체성을 유지합니다. 피어들은 답 없는 시작 세 번 뒤 옛 주소를 버립니다.

**키 교체**: 노드를 멈추고, `identity.key`를 치우고, 시작합니다. 다른 피어에게는 새 피어이며, 옛 키를 고정한 시드는 새 키를 고정할 때까지 잘못된 키로 보고합니다.

## "외부 접속 안 됨" 해결

- 포트 매핑 로그 줄, 포워딩, 방화벽 규칙을 확인합니다.
- 외부 IP가 100.64.0.0/10 안에 있거나 공유기의 WAN 주소와 다르면 통신사 NAT 뒤입니다. 이 컴퓨터는 전체 피어가 될 수 없습니다.
- 유동 IP라면 동적 DNS 이름을 시드 주소로 씁니다.
- 헤드리스 노드의 `Not reachable: the probe of a dial-back to ... did not arrive.`도 같은 뜻입니다. 포워딩, 방화벽, 바인딩 주소를 확인합니다.

## 참조

### 런처 노드

- 설치본에서 처음 연 런처가 노드를 실행하고 `node.lock`을 잡습니다. 같은 설치본의 다른 런처는 5분마다 다시 시도해 첫 런처가 닫힌 뒤 노드를 넘겨받으며, 그때까지 패널에 "다른 런처에서 실행 중"이 나옵니다.
- 노드는 키 하나(`peer.key`)와 포트 하나를 유지합니다.

| 설정(`node.json`) | 런처 문구 | 기본값 | 의미 |
|---|---|---|---|
| `role` | "다른 플레이어 연결 돕기" | `automatic`(켬) | `automatic`: 모든 IPv4 인터페이스의 UDP 포트에서 수신하고(포트가 사용 중이면 로그에 남긴 빈 포트), 자체 시험을 통과하면 전체 피어, 아니면 리프. `off`: 빈 포트의 리프 전용. 네트워크에 참가하고 `peers.json`을 최신으로 유지합니다. |
| `port` | "UDP 포트" | 7455 | 자동 역할의 포트 |
| `portMapping` | "공유기 포트 자동 열기(UPnP)" | `true`(켬) | 공유기에 노드 포트(자동 역할일 때만)와 각 게임의 포트를 열어 달라고 요청 |

**포트 매핑**:

- 런처와 게임은 PCP, NAT-PMP, UPnP-IGD로 동시에 요청합니다. 모든 로컬 네트워크에서 답한 공유기마다, 그 공유기가 지원하는 첫 프로토콜로 포트를 매핑합니다.
- 임대는 1시간이고 절반이 지나면 갱신하며 닫을 때 해제합니다. 공유기 목록에서 매핑 이름은 `SC4J Beacon.Link`입니다.
- 노드가 공인 주소를 관찰하면 외부 주소가 그 주소와 같은 매핑 하나만 남기고(PCP, NAT-PMP, UPnP 순) 나머지는 바로 해제합니다. 그 공유기는 바깥에 NAT가 또 있거나 트래픽이 나가는 경로가 아닙니다.
- 매핑된 주소가 사설 주소이거나 100.64.0.0/10 안에 있으면 쓰지 않습니다.
- 설정을 끄거나 공유기가 이 프로토콜을 지원하지 않으면, 전체 피어가 되려면 직접 포워딩해야 합니다.
- 헤드리스 노드는 매핑하지 않습니다.

**Windows Defender 방화벽**:

- 런처는 자기 실행 파일과 게임을 실행하는 Java 런타임의 수신 규칙을 읽습니다. 개발용 설치본처럼 둘이 같은 프로그램이면 한 번만 확인합니다.
- 둘 중 하나에 허용 규칙이 없거나 차단 규칙이 있으면(처음 실행할 때 Windows 창에서 취소하면 차단 규칙이 생김) 알림에 "허용"이 나옵니다.
- "허용"을 누르면 그런 프로그램마다 Windows가 승인을 한 번 묻고, 모든 프로필에 `SC4J (<program>)` 이름의 수신 UDP와 TCP 허용 규칙을 넣고 그 프로그램의 차단 규칙을 지웁니다.

**패널**:

| 문구 | 의미 |
|---|---|
| "연결됨", "연결 중...", "응답하는 노드 없음", "노드 없음" | 네트워크 상태 |
| "외부 접속 가능" | 통과한 자체 시험이나 모르는 상대의 hello. 맨 처음 시드는 다른 피어가 연결할 때까지 "외부 접속 확인 안 됨" |
| "외부 접속 확인 안 됨" | 아직 자체 시험 결과가 없음 |
| "외부 접속 안 됨 (UDP 7455)" | 자체 시험 실패 |
| "내부 IP ... \| 외부 IP ..." | 로컬 주소와 관찰된 외부 주소 |
| "노드 ... \| 알려진 노드 ..." | 노드 수 |
| "다른 런처에서 실행 중" | 설치본의 다른 런처가 노드를 가지고 있음 |

**파일**(`<install>/userdata/beaconlink/`, [형식](protocol.ko.md#파일)):

| 파일 | 내용 |
|---|---|
| `node.json` | 역할 `automatic` 또는 `off`, 포트, 포트 매핑 |
| `peer.key` | 노드의 키 |
| `node.lock` | 노드를 실행하는 런처가 잡고 있음 |
| `peers.json` | 학습한 피어 |
| `nodes.json` | 사용자의 노드 목록(패널의 "노드" 버튼). 저장하기 전까지 `<install>/launcher/seeds.json`이 대신함 |

### 런처와 게임 로그 줄

모든 줄은 `BEACON.LINK:`로 시작합니다. 런처는 게임을 실행하는 Java 런타임에 대해 `LAUNCHER: firewall ...` 줄도 남깁니다.

| 줄 | 의미 |
|---|---|
| `port mapping by <protocol> at <router>: <external address> -> :<port>/UDP, lease <time>` | 공유기가 포트를 매핑함 |
| `port mapping not available (PCP: ..., NAT-PMP: ..., UPnP: ...)` | 포트를 매핑한 공유기가 없음 |
| `port mapping by <protocol> at <router> kept: <external address> matches observed` | 경로 위의 매핑을 남김 |
| `port mapping at <router> skipped: mapped address <a> differs from observed <b> (another NAT outside, or not on the route)` | 매핑을 해제함 |
| `port mapping at <router> skipped: mapped address <a> is not public (another NAT outside)` | 매핑을 해제함 |
| `port mapping by <protocol> at <router> renewed`, `released`, `lost: ...` | 임대 갱신, 해제, 잃음 |
| `network connectivity DIRECT (observed ...), inbound needs the firewall to allow SC4J` | 방화벽이 허용하면 직접 연결이 될 만함 |
| `firewall allows <program>`, `firewall has no inbound rule for <program>`, `firewall blocks <program>` | `<program>`의 Windows 방화벽 상태. 런처는 `SC4J.exe`, 게임은 Java 런타임 |

### 헤드리스 노드 명령줄

```text
sc4j-beaconlink-node --state <dir> --bind <ip>:<port> [--peer <host>:<port>]...
```

| 옵션 | 의미 |
|---|---|
| `--state <dir>` | 필수. 노드의 폴더(키, 학습한 피어, 로그). 없으면 만듦 |
| `--bind <ip>:<port>` | 필수. IP 리터럴과 UDP 포트, 기본값 없음. 예: `203.0.113.7:7455`. IPv6는 대괄호(`[2001:db8::1]:7455`)이지만 피어 계층은 IPv4만 라우팅 |
| `--peer <host>:<port>` | 시드. 반복 가능. 호스트 이름은 시작할 때 한 번 조회 |
| `--help`, `-h` | 사용법 출력 |

| 종료 코드 | 의미 |
|---|---|
| `0` | 정상 종료. `--help` 뒤에도 |
| `1` | 실행 실패. 바인딩할 수 없는 주소, 쓸 수 없는 상태 폴더 등 |
| `2` | 명령줄 오류 |

노드는 런처 노드와 똑같이 기본 한계로, 멈출 때까지 실행합니다. 멈출 때 학습한 피어를 `peers.json`에 병합하고 카운트를 로그에 남깁니다.

| 환경 변수 | 의미 |
|---|---|
| `JAVA_OPTS`, `SC4J_BEACONLINK_NODE_OPTS` | JVM 옵션. 예: `-Xmx256m` |
| `SC4J_BEACONLINK_NODE_CACHE` | JVM 임시 파일 폴더(`<폴더>/tmp`, 시작할 때마다 만듦). 기본값 `<install>/.cache`. 설치본이 읽기 전용이면 지정 |

### 상태 폴더

| 파일 | 내용 |
|---|---|
| `identity.key` | 노드의 피어 키(`BLKF` 버전 1). 첫 시작 때 만듦. 비공개로 둠. 새 키는 새 피어 |
| `peers.json` | 학습한 전체 피어, 최대 256개. 5분마다와 멈출 때 병합. 답 없는 시작 3번이나 성공 없는 30일 뒤 버림. 다음 시작 때 인사하므로 재시작에는 시드가 필요 없음 |
| `logs/` | 로그 파일 |

노드는 이 폴더와 캐시 폴더 밖에는 쓰지 않습니다.

### 헤드리스 노드 로그 줄

| 줄 | 의미 |
|---|---|
| `Node <key> listens at /<ip>:<port>.`, `Peer key: <64 hexadecimal digits>` | 시작할 때마다. 16진수 키는 시드의 고정 키 항목에 씀 |
| `Joining the network through <n> seeds and learned peers.` | 시작할 때 시드와 학습한 피어에 인사함 |
| `Network state: CONNECTED` | 피어가 답함. 첫 시드(`0 seeds`)는 첫 피어가 올 때 남김 |
| `Network state: NO_NODE_REACHABLE` | 30초 안에 아무 노드도 답하지 않음 |
| `Reachable: an unrequested hello arrived from ...`, `Reachable: an unrequested probe arrived from ...` | 노드가 전체 피어임 |
| `Not reachable: the probe of a dial-back to ... did not arrive.` | 포워딩, 방화벽, 바인딩 주소를 확인 |
| `Node counts: handled ..., dropped ...` | 한 시간마다([카운터](#카운터)) |
| `Peer <key> stops: handled ..., dropped ...` | 멈출 때 |
| `Graylisted the peer <key> at <address> for <time> ms.` | 피어가 벌점 한계에 이름([한계](#한계)) |

### 한계

모든 테이블에 한계가 있으며, 명령줄로 바꿀 수 있는 한계는 없습니다.

| 한계 | 기본값 |
|---|---|
| 데이터그램 길이 | 1200바이트 |
| 출발지 IP 주소당 속도(서명 처리 전) | 순간 256, 그 뒤 초당 128 |
| 보낸 쪽 키당 속도(서명과 nonce 확인 뒤) | 순간 32, 그 뒤 초당 16 |
| 보관하는 속도 버킷 | 주소 8192개, 키 8192개. 가득 차면 다시 가득 찬 버킷만 내보냄 |
| 재전송 창 | 노드 시계 기준 30초 |
| 기억하는 nonce | 65536개, 출발지 IP 주소당 최대 2048개. 가득 차면 새 메시지를 버림 |
| 라우팅 테이블 | k-버킷당 8개, 캐시 4개. 버킷당 같은 /24 2개, 테이블당 같은 /24 8개, 같은 /16 16개. 테이블 밖 리프 256개 |
| 등록 | 4096개, 각 최대 300초 |
| 토픽 | 256개. 토픽당 방 512개(철회 포함), 호스트 키당 8개, 호스트 연결당 4개, 최대 600초 뒤. 토픽당 접속 상태 256개, 플레이어당 연결 8개. 플레이어당 로그아웃 하나. 채팅 기록 32줄 |
| 작성자 하나의 레코드 | 방 순간 8, 그 뒤 초당 1. 채팅 줄 순간 5, 그 뒤 초당 1(5초보다 오래된 기록 줄: 32, 그 뒤 초당 1). 접속 상태와 로그아웃 순간 16, 그 뒤 5초당 1 |
| 구독한 클라이언트 | 토픽당 256개, 각 90초 |
| 저장된 알림 | 토픽 2048개, 각 멤버 64개, 10분 |
| 토픽당 메시 | 이웃 6개(4~12), 적어도 2개는 노드가 직접 고름 |
| 자체 시험 프로브 | 동시에 4개, 그 뒤 IP 주소당 초당 1 |
| 벌점 | 40점이면 그 주소의 키를 10분 동안 그레이리스트에 올림. 주소가 증명되었으면 키 단독과 주소 단독도([점수](protocol.ko.md#벌점과-그레이리스트)) |
| 증명되지 않은 주소에 대한 응답 | 요청보다 길지 않음 |

증명된 주소는 IP 주소 전체(모든 포트)로 그레이리스트에 오르므로, 통신사 NAT 하나 뒤의 플레이어들은 그 속도와 그레이리스트 항목을 함께 씁니다.

### 카운터

노드는 한 시간마다와 멈출 때 버린 이유별 카운트를 남기며, 버린 데이터그램에는 답하지 않습니다. 카운터: `OVERSIZE`, `ADDRESS_RATE`, `MALFORMED`, `UNEXPECTED_REPLY`, `OWN_KEY`, `OUTSIDE_WINDOW`, `KEY_RATE`, `FORGED`, `REPLAYED`, `REPLAY_SOURCE_FULL`, `REPLAY_CACHE_FULL`, `UNPADDED`, `NOT_A_PEER`, `INVALID_PROOF`, `INVALID_ENTRY`, `UNREQUESTED_PROBE`, `NOT_IN_TOPIC`, `INVALID_RECORD`, `COORDINATE_OUTLIER`, `GRAYLISTED`, `DEFECT`([의미](protocol.ko.md#피어에서)).

| 카운터 | 할 일 |
|---|---|
| `DEFECT` | 노드의 버그. 데이터그램은 잃고 노드는 계속 실행. `Failed to handle a datagram` 주변 로그와 함께 보고 |
| 많은 `OUTSIDE_WINDOW` | 서버 시계(NTP)를 확인 |
| `COORDINATE_OUTLIER` | 주장한 좌표와 맞지 않는 왕복 시간. 몇 개는 정상 |
| `ADDRESS_RATE`, `KEY_RATE`, `GRAYLISTED` | 한계를 넘은 보낸 쪽. 많으면 폭주이며 한계가 막음 |
| `UNREQUESTED_PROBE` | 기다리는 시험이 없는 프로브. 무시함 |

다이얼백 프로브는 정상입니다. 노드는 다른 피어의 자체 시험을 위해 작은 `PROBE`를 보내고(위의 속도 제한), 자기 시험을 위한 프로브를 받습니다. 위조한 요청으로 노드와 제3 피어가 요청하지 않은 주소에 각각 작은 데이터그램 하나를 보내게 할 수 있습니다.

### 개인 정보

- 전체 피어의 IP 주소는 공개됩니다. 라우팅 테이블과 토픽 멤버 목록에 있습니다.
- 노드는 등록한 플레이어의 주소, 표시 이름, 키, 모드 지문, 자기 토픽의 서명된 공개 레코드, 중계하는 귓속말의 보낸 사람, 대상, 크기를 보며 내용은 보지 못합니다.
- 플레이어 사이의 신호는 서명되지만 암호화되지 않으며, 채널 제안(임시 키, 주소 후보)을 담습니다.
- 게임 트래픽은 노드를 거치지 않습니다. 함께 플레이하는 플레이어는 서로의 주소를 봅니다.
- 런처는 이를 "다른 플레이어 연결 돕기"의 도움말과 정보 창의 "Beacon.Link 개인정보"로 플레이어에게 알립니다.
