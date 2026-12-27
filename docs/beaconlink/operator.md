# Beacon.Link node operator guide

**English** | [한국어](operator.ko.md)

How to run a node that other players join the network through: the launcher's node on a desktop that stays on, or the headless node `sc4j-beaconlink-node` on a server. Every SC4J is a Beacon.Link peer; there is no central server. Wire details: [protocol reference](protocol.md).

A node is a running SC4J program in the network as the user sees it: the launcher's node, a headless node, an entry of the node list. A peer is a participant as the protocol sees it (a node, or a game's embedded peer), or the other end of a connection: peer key, full peer, learned peers.

## What a full peer does

A full peer is a peer that strangers can reach. It does the following:

- routes lookups (Kademlia);
- runs its own dial-back self-test and helps others with theirs;
- stores the topics closest to its ID and gossips their records: rooms, presences, chat lines, sign-outs;
- is the home node of players behind NATs: registers their connections (at most 8 per player key), reports their observed address (no STUN service needed), publishes and pushes their records, and relays hole-punching signals and sealed whispers;
- refuses connections that were signed out elsewhere (`SIGNED_OUT`);
- answers pings.

A full peer carries no traffic of games it is not part of and relays no channel datagram. It cannot forge signed records or signals; it can only drop or delay them, and players use several nodes.

## Serve players from the launcher

Every open launcher runs the computer's node, signed in or not. The node is a full peer once its self-test passes.

1. Launcher, Settings, Beacon.Link: turn on "Help other players connect", set the UDP port (default 7455), click Apply.
2. Router: with "Open ports on the router (UPnP)" on, nothing to do when the router opens the port (log line `port mapping by ...`). Otherwise forward UDP (not TCP) 7455 to this computer and give it a fixed LAN address (DHCP reservation).
3. Windows Defender Firewall: when a notice says the firewall blocks SC4J, click Allow and approve the Windows prompt.
4. Keep the launcher running; no game needs to be open.

Result: the panel shows "Connected" and "External access OK".

## Run the headless node

The headless node needs Java 25 (headless is enough).

1. Build the distribution: `gradlew :sc4j-beaconlink-node:installDist`. It is written to `sc4j-beaconlink-node/build/install/sc4j-beaconlink-node/`.
2. Start the node with a state folder and the address to listen on, for example `bin/sc4j-beaconlink-node --state /var/lib/sc4j-node --bind 203.0.113.7:7455`. The first node of a network runs without `--peer`; others name one or more seeds with `--peer <host>:<port>`.
3. Open inbound UDP on the port in the server's firewall. Behind a NAT, bind the inside address of a UDP forward.
4. Stop the node with Ctrl+C, SIGTERM or a service stop.

Result: the log shows `Node <key> listens at ...`, then `Network state: CONNECTED` once a peer answers and `Reachable: ...` once the self-test passes.

The distribution holds:

| Path | Content |
|---|---|
| `bin/sc4j-beaconlink-node`, `bin/sc4j-beaconlink-node.bat` | start scripts |
| `lib/` | node, peer library, protocol and base; no engine, mod or graphics |
| `docs/` | `operator.md`, `operator.ko.md`, `protocol.md`, `protocol.ko.md` |
| `LICENSE`, `NOTICE`, `licenses/` | licences |

## Run the headless node as a Linux service

Example: Rocky Linux 9, 1 vCPU, 1 GB, public IP on the interface.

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

- `StateDirectory=` and `CacheDirectory=` create the writable `/var/lib/sc4j-node` and `/var/cache/sc4j-node`. Everything else is read-only under `ProtectSystem=strict`, so `SC4J_BEACONLINK_NODE_CACHE` points outside `/opt`.
- `MemoryMax=` caps the whole process; keep it well above the heap.
- Bind the address of the interface with the public IP (`ip -4 addr`).
- Firewall: inbound UDP only, for example `firewall-cmd --permanent --add-port=7455/udp && firewall-cmd --reload` or `ufw allow 7455/udp`.
- Check from another computer with the launcher's node check (Settings, Beacon.Link, Nodes, Ping): it shows the round trip time, the version (`sc4j-beaconlink-peer 0.11`) and the observed external IP, or "No answer".

**Update**:

1. Build: `gradlew :sc4j-beaconlink-node:installDist`, then `tar -cf sc4j-beaconlink-node.tar -C sc4j-beaconlink-node/build/install sc4j-beaconlink-node`. Copy the file to the server (`/tmp`).
2. `systemctl stop sc4j-node`.
3. `rm -rf /opt/sc4j-beaconlink-node && tar -xf /tmp/sc4j-beaconlink-node.tar -C /opt`. The state folder is untouched.
4. `systemctl daemon-reload` if the unit changed, then `systemctl start sc4j-node`.
5. The log shows the same `Peer key`, `listens at`, and `Network state: CONNECTED` once a peer answers.

**Move to another machine**: copy the state folder; the key keeps the identity. Peers drop the old address after three starts without answer.

**Rotate the key**: stop the node, move `identity.key` away, start it. Other peers see a new peer; seeds that pinned the old key report the wrong key until they pin the new one.

## Fix "No external access"

- Check the port mapping log lines, the forward and the firewall rule.
- An external IP in 100.64.0.0/10, or one that differs from the router's WAN address, is behind carrier-grade NAT: this computer cannot be a full peer.
- With a dynamic IP, use a dynamic DNS name as the seed address.
- On a headless node, `Not reachable: the probe of a dial-back to ... did not arrive.` means the same: check the forward, the firewall and the bind address.

## Reference

### Launcher node

- The first launcher of an install runs the node and holds `node.lock`. Another launcher of the install tries every 5 minutes and takes the node after the first closes; its panel shows "Node runs in another launcher" until then.
- The node keeps one key, `peer.key`, and one port.

| Setting (`node.json`) | Launcher text | Default | Meaning |
|---|---|---|---|
| `role` | "Help other players connect" | `automatic` (on) | `automatic`: listens on its UDP port on every IPv4 interface (a free port, logged, when the port is taken) and becomes a full peer once its self-test passes, otherwise stays a leaf. `off`: leaf-only on a free port; it still joins and keeps `peers.json` current. |
| `port` | "UDP port" | 7455 | the port of the automatic role |
| `portMapping` | "Open ports on the router (UPnP)" | `true` (on) | asks the routers to open the node's port (automatic role only) and the port of each game |

**Port mapping**:

- The launcher and its games ask with PCP, NAT-PMP and UPnP-IGD at once. Every router that answers, on every local network, maps the port with the first of these protocols it speaks.
- A lease lasts one hour, is renewed at half and is released at close. The mappings are named `SC4J Beacon.Link` in the router's list.
- Once a node observes the public address, only the mapping whose external address equals it is kept (PCP first, then NAT-PMP, then UPnP); the others are released at once. Their router is behind another NAT or not on the route of the traffic.
- A mapped address that is private or in 100.64.0.0/10 is not used.
- With the setting off, or a router without these protocols, a full peer needs a manual forward.
- The headless node never maps.

**Windows Defender Firewall**:

- The launcher reads the inbound rules for its own executable and for the Java runtime it starts games with; it checks once when both are one program, as in a development install.
- When no rule allows one of them, or a rule blocks one (a cancelled first-run Windows prompt adds block rules), a notice offers Allow.
- Allow asks Windows for approval once for each such program, then adds inbound UDP and TCP rules named `SC4J (<program>)` for every profile and removes the program's block rules.

**Panel**:

| Text | Meaning |
|---|---|
| "Connected", "Connecting...", "No node answers", "No nodes" | network state |
| "External access OK" | a passed self-test or a stranger's hello; the very first seed shows "External access not checked" until another peer connects |
| "External access not checked" | no self-test result yet |
| "No external access (UDP 7455)" | the self-test failed |
| "Local IP ... \| External IP ..." | the local and the observed external address |
| "Nodes ... \| Known ..." | node counts |
| "Node runs in another launcher" | another launcher of the install holds the node |

**Files** in `<install>/userdata/beaconlink/` ([formats](protocol.md#files)):

| File | Content |
|---|---|
| `node.json` | role `automatic` or `off`, port, port mapping |
| `peer.key` | the node's key |
| `node.lock` | held by the launcher that runs the node |
| `peers.json` | learned peers |
| `nodes.json` | the user's node list (Nodes button of the panel); until saved, `<install>/launcher/seeds.json` stands in |

### Launcher and game log lines

All lines start with `BEACON.LINK:`; the launcher also logs `LAUNCHER: firewall ...` lines for the Java runtime it starts games with.

| Line | Meaning |
|---|---|
| `port mapping by <protocol> at <router>: <external address> -> :<port>/UDP, lease <time>` | a router mapped the port |
| `port mapping not available (PCP: ..., NAT-PMP: ..., UPnP: ...)` | no router mapped the port |
| `port mapping by <protocol> at <router> kept: <external address> matches observed` | the mapping on the route is kept |
| `port mapping at <router> skipped: mapped address <a> differs from observed <b> (another NAT outside, or not on the route)` | the mapping is released |
| `port mapping at <router> skipped: mapped address <a> is not public (another NAT outside)` | the mapping is released |
| `port mapping by <protocol> at <router> renewed`, `released`, `lost: ...` | lease events |
| `network connectivity DIRECT (observed ...), inbound needs the firewall to allow SC4J` | direct connections are likely to work if the firewall allows them |
| `firewall allows <program>`, `firewall has no inbound rule for <program>`, `firewall blocks <program>` | Windows firewall state of `<program>`: `SC4J.exe` for the launcher, the Java runtime for a game |

### Headless node command line

```text
sc4j-beaconlink-node --state <dir> --bind <ip>:<port> [--peer <host>:<port>]...
```

| Option | Meaning |
|---|---|
| `--state <dir>` | required; the node's folder (key, learned peers, logs), created if absent |
| `--bind <ip>:<port>` | required; IP literal and UDP port, no default, for example `203.0.113.7:7455`; IPv6 in brackets (`[2001:db8::1]:7455`), but the peer layer routes IPv4 only |
| `--peer <host>:<port>` | a seed; repeatable; host names are resolved once at start |
| `--help`, `-h` | prints the usage |

| Exit code | Meaning |
|---|---|
| `0` | normal end, also after `--help` |
| `1` | run failure, such as an address that cannot be bound or a state folder that cannot be written |
| `2` | command line error |

The node runs like the launcher's node, with the default limits, until it is stopped. At stop it merges its learned peers into `peers.json` and logs its counts.

| Environment variable | Meaning |
|---|---|
| `JAVA_OPTS`, `SC4J_BEACONLINK_NODE_OPTS` | JVM options, for example `-Xmx256m` |
| `SC4J_BEACONLINK_NODE_CACHE` | folder for the JVM's temporary files (`<folder>/tmp`, created at every start); default `<install>/.cache`; set it when the install is read-only |

### State folder

| File | Content |
|---|---|
| `identity.key` | the node's peer key (`BLKF` version 1), created at first start; keep it private; a new key is a new peer |
| `peers.json` | learned full peers, at most 256, merged every 5 minutes and at stop; dropped after 3 starts without answer or 30 days without success; greeted at the next start, so a restart needs no seed |
| `logs/` | log files |

The node writes nothing outside this folder and the cache folder.

### Headless node log lines

| Line | Meaning |
|---|---|
| `Node <key> listens at /<ip>:<port>.`, `Peer key: <64 hexadecimal digits>` | at every start; the hex key is for pinned-key seed entries |
| `Joining the network through <n> seeds and learned peers.` | the start greets the seeds and learned peers |
| `Network state: CONNECTED` | a peer answered; a first seed (`0 seeds`) logs it when the first peer arrives |
| `Network state: NO_NODE_REACHABLE` | no node answered within 30 s |
| `Reachable: an unrequested hello arrived from ...`, `Reachable: an unrequested probe arrived from ...` | the node is a full peer |
| `Not reachable: the probe of a dial-back to ... did not arrive.` | check the forward, the firewall and the bind address |
| `Node counts: handled ..., dropped ...` | every hour ([Counters](#counters)) |
| `Peer <key> stops: handled ..., dropped ...` | at stop |
| `Graylisted the peer <key> at <address> for <time> ms.` | a peer reached its penalty limit ([Limits](#limits)) |

### Limits

Every table is bounded; no limit can be changed on the command line.

| Limit | Default |
|---|---|
| datagram length | 1200 bytes |
| rate per source IP address (before any signature work) | burst 256, then 128 per second |
| rate per sender key (after signature and nonce) | burst 32, then 16 per second |
| rate buckets held | 8192 addresses and 8192 keys; a full table evicts only buckets that are full again |
| replay window | 30 s around the node's clock |
| remembered nonces | 65536, at most 2048 per source IP address; a full cache drops new messages |
| routing table | 8 per k-bucket, 4 cached; 2 of one /24 per bucket, 8 of one /24 and 16 of one /16 per table; 256 leaves outside |
| registrations | 4096, at most 300 s each |
| topics | 256; rooms per topic 512 (withdrawals included), 8 per host key, 4 per host connection, at most 600 s ahead; presences per topic 256, 8 connections per player; one sign-out per player; chat backlog 32 lines |
| records of one author | rooms burst 8, then 1 per second; chat lines burst 5, then 1 per second (backlog lines dated more than 5 s ago: 32, then 1 per second); presences and sign-outs burst 16, then 1 per 5 s |
| subscribed clients | 256 per topic, 90 s each |
| stored announcements | 2048 topics, 64 members each, 10 minutes |
| mesh per topic | 6 neighbours (4 to 12), at least 2 of the node's own choice |
| self-test probes | 4 at once, then 1 per second per IP address |
| penalties | 40 points graylist a key at an address for 10 minutes; when the address is proved, also the key alone and the address alone ([points](protocol.md#penalties-and-graylist)) |
| answers to an unproved address | never longer than the request |

A proved address is graylisted as a whole IP address (all ports): players behind one carrier-grade NAT share its rate and graylist entry.

### Counters

The node logs drop counts every hour and at stop; a dropped datagram is never answered. Counters: `OVERSIZE`, `ADDRESS_RATE`, `MALFORMED`, `UNEXPECTED_REPLY`, `OWN_KEY`, `OUTSIDE_WINDOW`, `KEY_RATE`, `FORGED`, `REPLAYED`, `REPLAY_SOURCE_FULL`, `REPLAY_CACHE_FULL`, `UNPADDED`, `NOT_A_PEER`, `INVALID_PROOF`, `INVALID_ENTRY`, `UNREQUESTED_PROBE`, `NOT_IN_TOPIC`, `INVALID_RECORD`, `COORDINATE_OUTLIER`, `GRAYLISTED`, `DEFECT` ([meanings](protocol.md#at-a-peer)).

| Counter | What to do |
|---|---|
| `DEFECT` | a node bug: the datagram is lost, the node runs on; report it with the log lines around `Failed to handle a datagram` |
| `OUTSIDE_WINDOW` in numbers | check the server clock (NTP) |
| `COORDINATE_OUTLIER` | a round trip that did not fit the claimed coordinate; a few are normal |
| `ADDRESS_RATE`, `KEY_RATE`, `GRAYLISTED` | senders over their limits; many mean a flood, which the limits hold |
| `UNREQUESTED_PROBE` | a probe for no waiting test, ignored |

Dial-back probes are normal: the node sends small `PROBE` datagrams for other peers' self-tests (rate-limited as above) and receives probes for its own. A forged request can make the node and a third peer each send one small datagram to an address that did not ask.

### Privacy

- A full peer's IP address is public: it is in routing tables and topic member lists.
- A node sees its registered players' addresses, display names, keys and mod fingerprints, the signed public records of its topics, and the sender, target and size of the whispers it relays, not their text.
- Signals between players are signed, not encrypted, and carry channel offers (ephemeral keys, address candidates).
- Game traffic never passes the node; players who play together see each other's addresses.
- The launcher tells players this in the help of "Help other players connect" and in the "Beacon.Link privacy" part of its About dialog.
