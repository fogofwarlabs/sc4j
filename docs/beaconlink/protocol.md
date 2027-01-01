# Beacon.Link protocol reference

**English** | [한국어](protocol.ko.md)

Wire formats, receiving rules and files of Beacon.Link, protocol 1. There is no central server: every SC4J runs a peer (the launcher's node, a game's embedded peer, the headless node of the [operator guide](operator.md)).

| Module | Content |
|---|---|
| `sc4j-beaconlink-protocol` | messages, records, identities, node list file |
| `sc4j-beaconlink-peer` | the peer (`MeshPeer`): receiving, routing, self-test, topics, accounts, shared files |
| `sc4j-beaconlink` | the client (`BeaconLinkClient`) and the channels between participants |

The classes named in each section carry the details in their Javadoc.

## Wire conventions

- Integers are big-endian and unsigned unless stated.
- A datagram is at most 1200 bytes.
- A text is a one-byte length and UTF-8 bytes; invalid UTF-8 is refused.
- An address is its family (1 byte, `4` or `6`), 4 or 16 address bytes and the port (2 bytes); no name is looked up while reading.
- Readers refuse truncated fields, out-of-range values and trailing bytes without throwing.

## Identities

### Keys

Keys are Ed25519 (JDK). The 32-byte public key is the identity; a new key is a new identity.

| Key | Where | Use |
|---|---|---|
| player key | `accounts/<id>/identity.key`, created by the launcher with the account | signs rooms, presences, chat lines, sign-outs, whispers and signals; shown as `Name#abcd12` |
| peer key of the launcher's node | `peer.key` | routing only, never shown |
| peer key of a headless node | `<state>/identity.key` | routing only, never shown |
| peer key of a game's embedded peer | memory | routing only, never shown |

- **Tag** (`IdentityKey.getTag`): the first 6 hex digits of SHA-256 of the key, shown after the name.
- **Key file** (`IdentityKeyFileUtils`): magic `BLKF`, version `1`, private key (32 bytes), public key (32 bytes). Created at first use; written atomically through a temporary file in the same folder (on POSIX `rw-------`).

### Peer ID and player stamp

- **Peer ID** (`PeerId`): SHA-256 of `BLNK peer id 1`, the peer key and its proof nonce (8 bytes).
- **Proof nonce**: valid when SHA-256 of `BLNK peer proof 1`, the key and the nonce starts with 20 zero bits (the network's difficulty). A peer finds its smallest valid nonce at each start; receivers check the proof before they use an ID. IDs are compared by XOR distance (Kademlia).
- **Player stamp** (`PlayerStamp`): a nonce for which SHA-256 of `BLNK player stamp 1`, the player key, the name's UTF-8 length (1 byte), the name and the nonce (8 bytes) starts with 24 zero bits. Found once when the launcher creates the account and kept in `account.json`. Registrations, presences and chat lines carry name and nonce; a name the stamp does not bind is refused.
- **Player name** (`PlayerNameUtils`): Unicode NFC, no white space at either end, inner white space runs made one space, 1 to 32 UTF-8 bytes; no `#`, control, format, private-use, surrogate or unassigned character. A valid name is its own normalized form. The stamp binds the name to the key, so another name is another account.

### Connections

- Each Beacon.Link session draws a random connection number (8 bytes) for its life; the epoch millisecond of its start is its connection start.
- A participant (`LinkParticipant`; wire form: key 32 + number 8) is a player key and a connection number.
- Registrations, rooms, signals, channels, the overlay, the lobby and the lockstep transport address participants, so connections of one account work side by side, also with each other.
- Friends, presences, chat lines, whispers and the ignore list are per player (`LinkPlayer`).
- Registering any connection needs the player key and its stamp.

### Accounts

- **Account** (`AccountStore`, `Account`): one folder per account, named by its id (the first 16 hex digits of SHA-256 of the key), with key, name, player stamp, friends and ignored players.
- The user creates an account (name, random key, stamp) or imports one, and chooses the account a game runs with (`--account <dir>`). There is no rename.
- Every process that uses an account holds a shared lock of its lock file (`AccountLock`); deleting takes the exclusive lock.
- A run without an account uses the guest account `Guest`, with key and stamp in memory.

**Account backup** (`AccountBackup`, `.sc4jaccount`):

| Field | Bytes | Meaning |
|---|---|---|
| magic | 4 | `BLKA` |
| version | 1 | `1` |
| flags | 1 | bit 0: protected by a password |
| salt | 16 | protected backup only |
| iteration count | 4 | PBKDF2-HMAC-SHA256; protected backup only |
| nonce | 12 | AES-GCM; protected backup only |
| body | n | name (text), stamp difficulty (1), stamp nonce (8), key file (two-byte length and bytes), count of other files (1) and per file its name (text) and bytes (four-byte length, at most 16 KiB): friends and ignored players |

A protected body is encrypted with AES-256-GCM under the key PBKDF2 derives from the password, with the header as associated data and the 16-byte tag at the end. A backup whose stamp does not bind its name to its key, and any other file, is refused.

### Game command line

| Option | Meaning |
|---|---|
| `--account <dir>` | the account folder; absent: the guest account |
| `--seeds <file>` | a node list file |
| `--seed <host:port>` | one seed; repeatable |
| `--peers <file>` | the shared peers file; absent: learned peers are neither read nor kept |
| `--no-port-mapping` | the run's Beacon.Link sessions ask no router to open their port |

- A run offers Beacon.Link only with `--seeds`, `--seed` or `--peers`.
- The launcher passes the account folder, the seeds by the seed rule (the user's `nodes.json` once saved, otherwise the shipped `seeds.json`), the install's `peers.json`, and `--no-port-mapping` when its port mapping setting is off.

## Roles

A node is a running SC4J program in the network as the user sees it: the launcher's node, a headless node, an entry of the node list. A peer is a participant as the protocol sees it (a node, or a game's embedded peer), or the other end of a connection: peer key, full peer, learned peers.

| Role | Definition |
|---|---|
| full peer | Its self-test proved that strangers reach its socket. Only full peers enter routing tables, `PEERS` answers, the storing peers of topics and `peers.json`; they store topic announcements and form the topic meshes. |
| leaf | Self-test `NOT_VERIFIED` or `NOT_REACHABLE`. Looks up, greets and answers like any peer, is known outside routing tables, and becomes a full peer when a later test proves it. |
| leaf-only | Never a full peer (`PeerConfiguration.isLeafOnly`): its cards always say not reachable and it never asks for a dial-back, but it serves others' self-tests as helper and third peer. The launcher's node in the off role. |
| home node | A peer where a client connection registered (`REGISTER`; up to 3, the client's first registered nodes). Reports the observed address, takes part in the client's topics, pushes their records, and relays signals and whispers to its registered connections. |
| participant | One connection of a player in a room. Game traffic flows only on channels between participants. |

| Process | Runs |
|---|---|
| game | Its Beacon.Link session is a client of its seeds and learned peers, with an embedded leaf on the same socket. |
| launcher | The computer's node on its own socket: one launcher of an install at a time holds `node.lock` and runs the node with `peer.key`. On another socket, the Beacon.Link session of the signed-in account (presence, chat, whispers), without an embedded peer. |
| headless node | A node on its own socket (`PeerSocket`, `PeerBootstrap.run`). |

## Envelope

Classes: `Envelope`, `MessageEncoder`.

| Field | Bytes | Meaning |
|---|---|---|
| magic | 4 | `BLNK` |
| version | 1 | `1` |
| kind | 1 | message kind code ([Message kinds](#message-kinds)) |
| flags | 1 | bit 0: reply (a reply is never answered); other bits zero |
| request number | 4 | chosen by the requester; a reply repeats it |
| timestamp | 8 | sender wall clock, epoch milliseconds (signed 64-bit) |
| nonce | 8 | random per message and per resend |
| sender key | 32 | Ed25519 public key of the sender |
| body length | 2 | |
| body | n | kind-specific |
| padding length | 2 | |
| padding | p | zero bytes |
| signature | 64 | Ed25519 signature of the sender over every byte before it |

- The header is 61 bytes, the trailer `2 + p + 64`.
- An envelope does not name its receiver, so a signed datagram is valid at any peer. The nonce check therefore comes before the key rate, and penalties graylist a key or an address alone only for a proved address ([Receiving](#receiving)).
- **Request numbers**: random in the peer layer (never one still waiting); counted up from a random start by the topic layer, the self-test and clients. A reply is accepted only with a waiting number, from the asked address and, when known, with the expected key.

**Padding**: a peer never answers an unproved address with more bytes than the request had. A longer answer is not sent and is counted (`UNPADDED`); this holds for refusals too (`NOT_REGISTERED` to `PUBLISH_ROOM`, `LIST_ROOMS`, `SIGNAL`, `PUBLISH_RECORD`, `RECENT`; `INVALID` to `ANNOUNCE`, `GRAFT`).

| Request | Padded to |
|---|---|
| `PING`, `REGISTER`, `HELLO`, `DIAL_BACK` to an unproved address | 256 bytes |
| `FIND_PEERS` | 617 bytes (the longest `PEERS`) |
| `GET_TOPIC` | 1155 bytes (the longest `TOPIC_PEERS`) |

## Receiving

### At a peer

Class: `MeshPeer.receive`. The checks run in this order; a failure is dropped, counted and never answered.

| Step | Check | Counter |
|---|---|---|
| 1 | length at most 1200 bytes | `OVERSIZE` |
| 2 | source IP rate: burst 256, then 128 per second | `ADDRESS_RATE` |
| 3 | address graylist | `GRAYLISTED` |
| 4 | envelope and body structure; client-only replies `OBSERVED_ADDRESS`, `ROOM_LIST`; own key | `MALFORMED`, `UNEXPECTED_REPLY`, `OWN_KEY` |
| 5 | timestamp within 30 s of the receiver's clock | `OUTSIDE_WINDOW` |
| 6 | signature | `FORGED` |
| 7 | graylist of keys and of keys at addresses | `GRAYLISTED` |
| 8 | nonce: (sender key, nonce) remembered for twice the window, 65536 in all, at most 2048 per source IP; a full cache refuses new messages | `REPLAYED`, `REPLAY_SOURCE_FULL`, `REPLAY_CACHE_FULL` |
| 9 | sender key rate: burst 32, then 16 per second; charged only for fresh, validly signed messages | `KEY_RATE` |

Handlers count what they do not use:

| Counter | Meaning |
|---|---|
| `UNPADDED` | the answer to an unproved address would be longer than the request |
| `NOT_A_PEER` | a peer message not from a peer known at its address, or a reply to no waiting request |
| `INVALID_PROOF` | a card whose proof nonce is not valid for its key |
| `INVALID_ENTRY` | an unused `PEERS` or `TOPIC_PEERS` entry (per entry) |
| `UNREQUESTED_PROBE` | a probe that answers no waiting dial-back |
| `NOT_IN_TOPIC` | a topic message for a topic the peer is not in, or from a peer outside its mesh |
| `INVALID_RECORD` | an unused record (per record) |
| `COORDINATE_OUTLIER` | a round trip sample the settled coordinate rejects (per sample) |
| `DEFECT` | a handler threw: the datagram is lost and the exception logged |

The counts are logged at stop, and every hour by the headless node.

### Penalties and graylist

Class: `Graylist`.

| Penalty | Points |
|---|---|
| an invalid record: another topic or a kind that does not belong there, a bad signature or stamp, a too long lifetime | 10 |
| a card with a forged proof | 10 |
| a record over its author's rate | 2 |
| an expired record; a topic message from a peer outside the topic's mesh; a reply to no request; an unpadded request; a coordinate sample the settled coordinate rejects | 1 |

- Points count per key and source address and are forgotten 60 s after the last penalty.
- At 40 points that key at that address is graylisted for 10 minutes.
- When the address is proved for the key (a mesh neighbour grafted with its token, a routing contact that answered there, a registered client), the key alone and the address alone are graylisted too. The address is the IP address with all ports; on loopback the socket address.
- Datagrams of a graylisted address are dropped before the signature check, those of a graylisted key right after it. The peer leaves every mesh, member list and stored announcement.
- Penalties and the graylist are local to each peer.

### At a client

Class: `BeaconLinkClient`.

The session socket carries channel datagrams (magic `BLCH`) and envelopes. With an embedded peer, the session keeps an envelope only if it is a reply to a waiting session request (from that node) or to one of its whispers, a signal or whisper for the session's key from one of its nodes, or a node's push for a topic the peer does not take part in; the peer gets the rest.

| Envelope | Accepted when |
|---|---|
| reply | waiting number, from the asked node, inside the window, validly signed, with the node's key, fresh nonce. The node's key is the pinned one, or that of the node's first answer in the session; another key marks the node as answering with the wrong key. |
| signal | from a node the session is registered at, for its own key and connection, not from its own participant, inside the window, validly signed. Only signals of channels it has or waits for and joins of rooms it holds are acted on and remembered against replay (per sender key). |
| push (`GOSSIP`, `IHAVE`, `SEALED`) | from a node the session is registered at, with the node's key (a whisper: its sender's key), inside the window, validly signed. Records are checked ([Home nodes in topics](#home-nodes-in-topics)); a whisper's nonce is remembered under its sender. |

Failures are dropped and counted per source; a defect is logged and the poll goes on.

## Message kinds

Class: `MessageKind`. Code `11` is not used.

| Code | Kind | Direction | Body |
|---|---|---|---|
| 1 | `REGISTER` | client -> home node | token (length byte, at most 32 bytes), lifetime seconds (2; `0` removes the registration of the connection), display name (text, at most 32 bytes), stamp nonce (8), mod fingerprint, connection number (8), connection start (epoch ms, 8), flags (1, all zero) |
| 2 | `OBSERVED_ADDRESS` | reply to `REGISTER` | status (1), observed address, granted lifetime seconds (2), token (length byte and bytes; with `TOKEN_REQUIRED`), the node's coordinate report (17) |
| 3 | `PUBLISH_ROOM` | client -> home node | a room advertisement without the withdrawn flag |
| 4 | `LIST_ROOMS` | client -> home node | mod topic key (33), page offset (2) |
| 5 | `ROOM_LIST` | reply to `LIST_ROOMS` | total rooms of the topic (2), page offset (2), count (1) and advertisements |
| 6 | `WITHDRAW_ROOM` | client -> home node | a room advertisement with the withdrawn flag |
| 7 | `SIGNAL` | client -> home node -> client | target key (32), target connection (8), payload (two-byte length, at most 512 bytes); the home node forwards the whole datagram unchanged to the registration of that connection only |
| 8 | `PING` | anyone -> peer; padded | empty |
| 9 | `HELLO` | peer <-> peer, request and reply; requests padded | card (proof nonce 8, flags 1: bit 0 reachable, coordinate report 17), capabilities (2, bit set: `1` answers `FIND_PEERS`, `2` takes part in topics; unknown bits ignored), software version (text, at most 32 bytes) |
| 10 | `FIND_PEERS` | peer -> peer, client -> peer; padded to 617 bytes | target ID (32), card flag (1: `0` none, from a client; `1` a card follows) and the sender's card |
| 12 | `RESULT` | reply to `PUBLISH_ROOM`, `WITHDRAW_ROOM`, `LIST_ROOMS` (refusal), `SIGNAL`, `ANNOUNCE`, `GRAFT`, `PUBLISH_RECORD`, `RECENT`, `SEALED` | status (1), value (8: the lifetime in seconds of an accepted announcement or subscription, else `0`) |
| 13 | `PONG` | reply to `PING` | observed address, peer software version (text, at most 32 bytes) |
| 14 | `DIAL_BACK` | peer -> known peer -> third known peer, request and reply; the requester's request padded | the sender's card, nonce (8), address flag (1) and address: none in the requester's request and in a refusing reply; the requester's observed address in the forwarded request and in an accepting reply |
| 15 | `PROBE` | third peer -> requester's observed address | nonce (8); never answered |
| 16 | `PEERS` | reply to `FIND_PEERS` | the answering peer's coordinate report (17), count (1, at most 8) and entries: key (32), proof nonce (8), address; the full peers of the answering peer's routing table closest to the target, the asker left out |
| 17 | `GET_TOPIC` | peer -> storing peer or member; padded to 1155 bytes | topic key (33) |
| 18 | `TOPIC_PEERS` | reply to `GET_TOPIC` | topic key (33), address token (length byte, at most 32 bytes), member flag (1: the answering peer is in the topic), count (1, at most 16) and entries: key (32), proof nonce (8), address, reachable flag (1) |
| 19 | `ANNOUNCE` | member -> storing peer | topic key (33), the sender's card, the storing peer's token for the sender |
| 20 | `GRAFT` | member -> member | topic key (33), the sender's card, the other member's token for the sender |
| 21 | `PRUNE` | member -> mesh neighbour | topic key (33); never answered |
| 22 | `GOSSIP` | member -> mesh neighbour, answer to `IWANT`, or home node -> subscribed client | topic key (33), count (1) and records, each its record kind (1: `1` room, `2` presence, `3` chat line, `4` sign-out) and its wire form; never answered |
| 23 | `IHAVE` | member -> mesh neighbour or member, home node -> subscribed client | topic key (33), count (1, 0 to 32) and record IDs (16 each); also an empty one keeps a mesh link alive; never answered |
| 24 | `IWANT` | member -> sender of an `IHAVE`, subscribed client -> home node | topic key (33), count (1, 1 to 32) and record IDs (16 each); answered with `GOSSIP` |
| 25 | `PUBLISH_RECORD` | client -> home node | one record with its kind code: the client's own presence, chat line or sign-out |
| 26 | `RECENT` | client -> home node | topic key (33), flags (1: bit 0 backlog); subscribes the registered client to the topic or renews the subscription |
| 27 | `SEALED` | player -> target connection's home node -> target connection | target key (32), target connection (8), the sender's ephemeral X25519 key (32), sealed text (two-byte length, at most 512 bytes); the home node forwards the whole datagram unchanged to the registration of that connection only |

`OBSERVED_ADDRESS` status (`ObservedAddressStatus`; code `1` is not used):

| Code | Status | Meaning |
|---|---|---|
| 2 | `TOKEN_REQUIRED` | register again with the token of this answer |
| 3 | `REGISTERED` | the connection is registered |
| 4 | `UNREGISTERED` | the registration is removed |
| 5 | `FULL` | the node holds the most registrations |
| 6 | `TOO_MANY_CONNECTIONS` | the key has the most live connections |
| 7 | `INVALID_NAME` | the display name is not a valid player name, or the stamp does not bind it to the key |
| 8 | `SIGNED_OUT` | the player signed out everywhere else, naming another connection, after this connection started |

`RESULT` status (`ResultStatus`):

| Code | Status | Meaning |
|---|---|---|
| 1 | `ACCEPTED` | carried out: a room or record stored or withdrawn, an announcement or subscription taken, a graft taken |
| 2 | `STALE` | the node holds the same record with an equal or higher sequence |
| 3 | `INVALID` | a bad record signature or stamp, an expired record or an expiry beyond the allowed lifetime, a record of another topic, a room of another host, a record of another author, an invalid token or proof, a graft for a topic the peer is not in |
| 4 | `NOT_REGISTERED` | the sender has no registration at its source address |
| 5 | `LIMIT_REACHED` | a store is full, the host has the most rooms, the author is over its record rate, the node is in the most topics, or the topic's mesh or subscribers are full |
| 6 | `DELIVERED` | the signal or whisper was relayed to its target |
| 7 | `UNKNOWN_TARGET` | the target of the signal or whisper has no registration at the node |

## Registration and observed address

- The first `REGISTER` from an address carries no token. The answer is `TOKEN_REQUIRED` with a 16-byte token: HMAC-SHA256 of address, port and key under a per-run secret, valid for two 60 s buckets.
- The `REGISTER` with the token registers the connection at its observed address (at most 4096 registrations, at most 300 s). A refresh from the registered address needs no token.
- A proved `REGISTER` or refresh whose display name and stamp nonce are not a valid stamp of the key at the node's difficulty is refused with `INVALID_NAME`.
- Only registered connections publish, list, subscribe and signal. `FIND_PEERS` and `SEALED` are answered to anybody within the length rule; large answers go only to the registered address.
- Clients refresh at half the granted lifetime. A NAT remap shows as `TOKEN_REQUIRED`, and the client registers again.
- **Connections** (`RegistrationStore`): one registration per (key, connection number), at most 8 live per key. A further connection gets `TOO_MANY_CONNECTIONS` (an expired one yields first), so a crashed session's place frees within 300 s. The same connection at a new address moves; a connection that registers at the address of another connection of its key replaces it (one address is one socket). Lifetime `0` from the registered address removes only that connection.
- A request that needs a registration is taken from the address of any registered connection of its sender key and acts for that connection: a published room must name it (`INVALID` otherwise), subscriptions are per connection, and a signal or whisper names its target connection, which alone gets it.
- `REGISTER` carries the connection start. A node that holds a sign-out of the key ([Community](#community)) refuses with `SIGNED_OUT` every connection that started before the sign-out's timestamp, except the kept one; it removes such registrations, and drops them all when it takes the sign-out in. The client then registers nowhere again.
- **More peers**: a client asks its nodes for more peers with a padded `FIND_PEERS` of a random target (no card) and records them in the shared peers file ([Files](#files)). It asks every node once after its first registration, and a listed node again while it knows fewer than 8 learned peers: 30 s after the last answer, the interval doubling, at most 8 times per session.
- **Connectivity** (`LinkConnectivity`, `BeaconLinkSession.getConnectivity()`): the client compares the public addresses its registered nodes observed; local network and loopback addresses are not compared.

| Value | When |
|---|---|
| `OPEN` | a port mapping is kept whose external address equals a public observed address |
| `DIRECT` | two or more public observed addresses share one port |
| `RESTRICTED` | two or more public observed addresses have different ports: a NAT that gives each destination a port of its own, where direct channels likely fail |
| `UNKNOWN` | before that, and while the port mapping is still being asked for or waits for a public observed address |

A settled value stays while fewer nodes are registered. The client logs the first settled value and every change; a `DIRECT` line notes that inbound connections need the firewall to allow SC4J.

## Peer layer

Classes: `PeerRouting`, `RoutingTable`, `PeerLookup`, `PeerBootstrap`, `KnownNodes`.

**Proof of address and key**:

- A peer greets with padded `HELLO` requests. Every 5 s round it greets each seed at whose address it knows no peer, and up to two others: candidates (senders of hello or lookup requests at unproved addresses), remembered peers and quiet known peers.
- An answer at the greeted address proves address and key; so does an answer to `FIND_PEERS`.
- A seed without a key trusts the first validly signed answer from its address that carries the waiting random request number. A seed with a pinned key is greeted as a known peer.
- Every card and `PEERS` entry proof is checked. An entry is used only with an IPv4 address of the same kind as the answering peer's (public, or local network and loopback).

**Routing table**:

- Kademlia k-buckets by common ID prefix: 8 peers per bucket and a replacement cache of 4 proved peers per bucket. Only peers whose card says reachable enter.
- Network limits: 2 of one IPv4 /24 (IPv6 /48) per bucket, 8 of one /24 per table, 16 of one IPv4 /16 (IPv6 /32) per table; loopback unlimited.
- A full bucket keeps its peers. A peer leaves after 2 unanswered requests in a row (lookups, or hellos after 10 minutes of silence); the newest cached peer within the limits replaces it.
- Proved leaves are known outside the table (at most 256, dropped after 60 s of silence). The self-test uses them, and the topic layer while the table is empty; they are never answered to `FIND_PEERS` and never remembered. A full peer without room waits only in the replacement cache.

**Lookups**:

- Iterative, 3 requests in flight per path, until the path's 8 closest peers answered or failed: 2 s per request with one resend, 30 s per lookup, at most 8 lookups at once.
- An owner lookup (`MeshPeer.findPeers`) uses 3 disjoint paths: start peers are dealt in turn, a named peer joins only the asking path unless another path knows it, and a path takes at most 2 peers of one /16.
- A peer looks up its own ID once its table holds a peer and its first self-test settled; again when the self-test proves it reachable (the reachable flag of its requests makes the asked peers take it in); every 30 s while its table holds fewer than 8 peers. Otherwise it refreshes a random bucket every 10 minutes.

**Bootstrap**:

- The seeds and the 32 best learned peers are greeted together; the first answer connects.
- Seeds: the seed rule of an install, a headless node's `--peer` options, a game's `--seeds` and `--seed`.
- Best learned peers (`peers.json`): most recent success first, then longest known, at most 2 per /24 before the others.
- The routing table's full peers are merged into `peers.json` every 5 minutes and at stop. A game's Beacon.Link session records the nodes that register it, its embedded peer's full peers and the peers its listed nodes report.
- A learned peer is dropped after 3 starts in a row tried without answer, when another key answers at its address, or 30 days after its last success.

## Reachability self-test

Class: `ReachabilityCheck`.

- A peer asks up to two random known peers (helpers) for a `DIAL_BACK`, padded like a ping.
- A helper serves only a requester with a valid card proof. It forwards the request with the requester's observed address to a random third known peer and answers with that address, or answers without one when it knows no third peer.
- The third peer serves only a helper known at its proved address and sends a `PROBE` to the named address: at most 4 at once, then 1 per second per IP address.
- The requester is reachable (a full peer) when a probe of its waiting dial-back, or any padded `HELLO` request, arrives from an address its socket never sent to. Addresses compare by IP, on loopback by port; up to 4096 addresses are remembered for 10 minutes.
- An accepted dial-back without a probe within 10 s makes the requester a leaf until a later test or an unrequested hello.
- Reachable is kept. Other results are retested 5 minutes after an accepted test, and 30 s after no helper accepted or the probe came from an address the peer had sent to. A leaf-only peer never asks.
- With a spoofed source, one request makes two hosts send to a victim, about 1.1 times the request's bytes.

## Topics

Classes: `TopicKey`, `TopicSwarms`, `TopicDirectory`, `Swarm`.

**Topic key**: kind (1 byte) and SHA-256 of `BLNK topic 1\0`, the kind code and the UTF-8 name.

| Kind | Code | Name |
|---|---|---|
| `MOD` | 1 | the mod id; all versions of a mod share it |
| `CHANNEL` | 2 | the channel name with white space cleaned, lower case, at most 32 bytes; shared by every mod |
| `PLAYER` | 3 | the player key in hex |

- The full peers closest to the hash are the storing peers.
- A peer takes part in a topic while its owner or a registered client uses it: a room or record published through it, a listing, a subscription. A `LIST_ROOMS` for a new topic waits up to 2 s for the first joining.
- A peer leaves a topic 10 minutes after the last use, unless it holds an unexpired record published through it or a subscribed client. A peer takes part in at most 256 topics.

**Joining**:

- Look up the storing peers over 3 disjoint paths (with an empty table, ask known peers), send each a `GET_TOPIC`, and `ANNOUNCE` with the answer's token.
- A storing peer keeps an announcement for 10 minutes, at most 64 members per topic (a new member replaces the older of two random ones) and 2048 topics.
- Members announce again every 4 minutes. A member with an empty mesh that found no storing peer looks again every 30 s.
- Storing peers answer `GET_TOPIC` from announcements, members from the members they know: at most 16, reachable first. The token (16 bytes, as for `REGISTER`) proves the asker's address.

**Mesh**:

- A member keeps 4 to 12 mesh neighbours: below 4 it grafts up to 6 (reachable first; first a `GET_TOPIC` to a member it has no token of), above 12 it prunes to 6, neighbours that grafted it first.
- At least 2 neighbours are its own grafts: it accepts others' grafts up to 10 and grafts while it has fewer than 2 own. Refused grafts go to other members.
- A neighbour silent for 60 s is dropped. A link idle for 30 s gets an empty `IHAVE`, which keeps a leaf's NAT mappings open.

**Gossip**:

- A new record goes at once to every mesh neighbour and subscribed client (`GOSSIP`).
- Every 5 s round, the IDs taken in since the last round go to the neighbours and 6 other reachable members, and the IDs of the last two rounds to subscribed clients (`IHAVE`), who ask with `IWANT`. A new neighbour gets every ID.
- A record ID is the first 16 bytes of SHA-256 of `BLNK record 1\0` and the record's wire form.

**Record checks**, in order. A failure is counted and penalized ([points](#penalties-and-graylist)); a record seen before, a stale one and one for which its store has no room are dropped without either:

1. only from mesh neighbours or an asked member;
2. record ID not seen before;
3. topic and kind: rooms in mod topics, chat lines in channel topics, a presence in a player topic only from that player, a sign-out only in its player's own topic;
4. sequence not stale;
5. signature;
6. author rate per kind: rooms burst 8, then 1/s; chat lines burst 5, then 1/s, and lines dated more than 5 s ago (a backlog) from a history allowance of 32, then 1/s; presences and sign-outs together burst 16, then 1 per 5 s;
7. the author's stamp of the display name (presences, chat lines);
8. expiry and store limits:

| Store | Limits |
|---|---|
| rooms | 512 per topic, 8 per host key, 4 per host connection; expiry at most 600 s ahead |
| presences | the newest per connection, at most 8 connections per player and 256 presences per topic; past a limit a new one takes the place of the presence of the player or the topic that expires first, if that one expires earlier; expiry at most 300 s ahead |
| chat lines | the 32 newest, dated at most 30 s ahead, kept 5 minutes |
| sign-outs | the newest per player; expiry at most 300 s ahead, dated at most 30 s ahead |

## Rooms

Classes: `RoomAdvertisement`, `RoomDescription`, `RoomKey`.

**Advertisement** (record kind 1, in its mod topic, signed by the host); at most 594 bytes plus home nodes and coordinate (765 with three IPv6 entries):

| Field | Bytes | Meaning |
|---|---|---|
| flags | 1 | bit 0 withdrawn |
| topic key | 33 | the mod topic |
| host key | 32 | |
| host connection | 8 | |
| room number | 4 | |
| sequence | 4 | |
| expiry | 8 | epoch ms |
| description | n | below |
| home nodes | n | count (1, at most 3) and entries: key (32) and address |
| coordinate | 1 or 17 | flag (1); with `1`, the settled network coordinate (16); none on a withdrawal |
| signature | 64 | the host's Ed25519 signature over `Beacon.Link room advertisement 1\0` and every byte before it |

**Description**:

| Field | Bytes | Meaning |
|---|---|---|
| mod fingerprint | 1 + 1 to 192 | length byte and the wire form of the host's identity (below) |
| room name | text | at most 48 bytes, not empty |
| host name | text | at most 48 bytes, empty for none |
| map name | text | at most 48 bytes |
| players | 1 | at most the capacity |
| capacity | 1 | at least 1 |
| room flags | 1 | bit 0 private, bit 1 started; other bits zero |
| join key | 32 | private rooms only |
| mod data | 1 + n | length byte and at most 64 bytes |

- **Mod fingerprint** (`ModFingerprint`): the session identity (`SessionIdentity`): engine API version, mod id and mod version, each a two-byte length and modified UTF-8, then the digests of the mod's content and of its identity data, each a length byte and the digest. The launcher registers with its id and version only.
- **Mod data** (`RoomDescription.getModData`, package `net.discovery` of `sc4j-net`): defined and documented by the mod, carried unread by peers and clients. The engine default room rules of a mod publish one byte, the turn rate (`ModGames.createRoomRules` with `NetworkGameSettings.createTurnRateData`).
- **Room key** (`RoomKey`): host key, host connection and room number. A higher sequence replaces a lower one; a withdrawal stays until its expiry.
- Hosts refresh every 40 s with a 120 s expiry. Peers check topic, signature, expiry and host rate, and list a topic's rooms.
- A client lists the rooms of its own fingerprint apart from the mod's other versions (with the refusal their hosts would give) and shows each room's mod id and version.
- A room is joinable with the client's mod identity, players below capacity and the game not started; other rooms are closed.
- A room guest that shares no node with the host registers at the host's home nodes; they are neither learned nor remembered.

**Private rooms**:

- The advertisement carries the public half of an X25519 join key pair; the password is never sent.
- The room guest's offer ([Signals](#signals)) carries proof = HMAC-SHA256(key = X25519 secret of the offer's ephemeral key and the join key, `SC4J Beacon.Link room password 1` || host key || room number (4) || guest key || password UTF-8).
- The host agrees the secret with the private half and refuses a wrong proof (`WRONG_PASSWORD`).
- Relaying nodes know neither secret nor password; a proof fits its own offer only.

## Community

Classes: `PresenceRecord`, `ChatLineRecord`, `SignOutRecord`, `SealedMessage`.

### Presence

Record kind 2, signed over `Beacon.Link presence 1\0` and every byte before it.

| Field | Bytes | Meaning |
|---|---|---|
| flags | 1 | zero |
| topic key | 33 | |
| player key | 32 | |
| connection number | 8 | |
| stamp nonce | 8 | |
| sequence | 4 | |
| expiry | 8 | epoch ms |
| display name | text | at most 32 bytes; bound by the stamp |
| mod id | text | at most 48 bytes; the launcher's is `sc4j-launcher` (`ParticipantIdentity.ofLauncher`) |
| mod version | text | at most 24 bytes |
| identity digest | 8 | the first 8 bytes of SHA-256 of the mod fingerprint; equal for players who can play together |
| status | 1 | `1` available, `2` away, `3` in a room, `4` in a game |
| away text | text | at most 32 bytes; empty unless away |
| channels | 1 + n | count (at most 4), then each channel name as text (1 to 32 bytes) |
| whisper key | 32 | X25519, per session |
| home nodes | n | as in a room |
| coordinate | 1 or 17 | as in a room; renewed only with the 50 s refresh |
| signature | 64 | |

- Every connection publishes its own presence into its mod topic, every joined channel and the player's own topic. It refreshes every 50 s with a 120 s lifetime, signs again at once on a change, and sends a presence that expires in 5 s when it leaves a channel or closes.
- An appear-offline connection publishes none; there is no account-wide setting.
- Stores and clients keep the newest presence per connection (key and connection number).
- **Merged presence** (`ClientCommunity`): a player is online while any connection has a live presence in a topic the viewer follows. The highest-ranked connection gives state, mod and away text, in this order: in a game, in a room, online in a mod (available, not the launcher), in the launcher (available with mod id `sc4j-launcher`), away. The live connection count is the device count. User lists show each player once.
- **Own player topic**: every connection subscribes to it and so sees the account's other connections and sign-outs.

### Chat line

Record kind 3, channel topics only, signed over `Beacon.Link chat line 1\0` and every byte before it. A line expires 5 minutes after its timestamp.

| Field | Bytes | Meaning |
|---|---|---|
| flags | 1 | bit 0 emote |
| topic key | 33 | the channel topic |
| author key | 32 | |
| stamp nonce | 8 | |
| author sequence | 4 | |
| timestamp | 8 | epoch ms |
| display name | text | at most 32 bytes |
| text | text | 1 to 255 bytes |
| signature | 64 | |

### Home nodes in topics

A client's first registered nodes (at most 3) take part in its topics.

- `PUBLISH_RECORD` puts a registered client's own record into its topic.
- `RECENT` subscribes for 90 s (the `RESULT` value; at most 256 subscribers per topic) and is renewed at a third of that. With the backlog flag the node first pushes the presences, chat backlog and sign-outs it holds.
- The node pushes new records (`GOSSIP`) and every round the IDs of the last two rounds (`IHAVE`); the subscriber fetches missed ones with `IWANT`. Clients hold no links to other clients for chat.
- A line refused with `NOT_REGISTERED` is held (at most 8 per topic and home node, the oldest gives way) and published again in order once the node registered the client anew.
- Nothing on a line's path waits for a round or a poll interval.
- A client checks pushed records as a relay does (topic, kind, expiry, stamp, signature), drops seen record IDs and trusts its home nodes for author rates.

### Whisper

Message `SEALED`.

- The sender seals one copy per live connection of the target, with that connection's newest presence: X25519 agreement of a fresh key pair with the whisper key; a one-time key by HKDF-SHA256 with the salt SHA-256 of `SC4J Beacon.Link whisper 1`, sender and target key, ephemeral and whisper key, and the info `whisper key`; ChaCha20-Poly1305 over timestamp (8) and text (at most 255 bytes), with a zero nonce and the two player keys as associated data.
- Each signed copy names its target connection and goes to each home node of that connection. It is sent every second, at most 4 times, until delivered or refused by all.
- A home node that holds that registration forwards the copy unchanged to it alone and answers `DELIVERED`, otherwise `UNKNOWN_TARGET`.
- The whisper is delivered when one copy is (the others are still sent), and the target is not online when every copy was refused or ran out of attempts.
- Anyone may send a whisper; address and key rates bound it, and the answer is never longer than the request.
- Home nodes see sender, target and size only. Nothing is stored for an offline target.

### Sign out everywhere else

Record kind 4 (`SignOutRecord`, `BeaconLinkSession.signOutOtherDevices`), signed over `Beacon.Link sign out 1\0` and every byte before it; no stamp.

| Field | Bytes | Meaning |
|---|---|---|
| flags | 1 | zero |
| topic key | 33 | the player's own topic |
| player key | 32 | |
| kept connection | 8 | the signer |
| sequence | 4 | |
| timestamp | 8 | epoch ms |
| expiry | 8 | 240 s after the timestamp; peers take at most 300 s ahead |
| signature | 64 | |

- The signer publishes it in the player's own topic through its home nodes (`PUBLISH_RECORD`); a home node that registers the signer later gets it too.
- A connection that gets a valid sign-out of its player that names another connection, timestamped after its own connection start, ends with `LinkFailure.SIGNED_OUT`: it closes its channels, withdraws its rooms, sends its leaving presences, unregisters and registers nowhere again.
- Nodes that hold the sign-out refuse such connections at their next refresh (within 150 s) while it lives. Connections started after the timestamp are not affected.
- Every client that follows that player topic drops at once the presences of the ended connections (all but the kept one whose presence sequence, a second, is at most the timestamp's second), and their later presences while the sign-out lives.
- A sign-out ends sessions; it does not revoke a stolen key, which needs a new account.

### Ignore list

`CommunitySession.ignore`, `getIgnored`: the account's `blocked.json` ([Files](#files)); a guest account's list is in memory. Lines and whispers of ignored players are not handed out, and mods hide their rooms. Nothing goes on the network.

## Network coordinates

Classes: `NetworkCoordinate`, `CoordinateReport`, `CoordinateEstimator`.

Vivaldi with 3 dimensions and a height: the estimated round trip time of two hosts is the distance of their points plus both heights.

| Term | Definition |
|---|---|
| coordinate | 16 bytes: three components and the height, each a signed 32-bit count of whole milliseconds. Components within 10,000 ms of the origin, height 0 to 10,000 ms; anything else is refused, the smallest int included. |
| report | coordinate and error (1 byte, hundredths, at most 150; 1.5 for a host that knows nothing). Cards (`HELLO`, `FIND_PEERS`, `DIAL_BACK`, `ANNOUNCE`, `GRAFT`), `PEERS` and `OBSERVED_ADDRESS` carry the sender's report; no message is sent for coordinates alone. |
| sample | A peer times its `HELLO` requests (to candidates and quiet peers) and lookup requests, with the answer's report. A client times each answered node request that was not resent, with the node's report from its last `OBSERVED_ADDRESS` or `PEERS`. A game's Beacon.Link session and its embedded peer share one estimator. |
| update | A sample moves the coordinate by 0.25 times the own error's share of both errors times the difference of measured and estimated time; the error follows the sample's relative error with the same weight. Height at least 0.1 ms; samples over 5 s ignored; a weak pull toward the origin. At most one sample per remote host every 5 minutes; the last 64 hosts are remembered. |
| settled | After samples of 6 different hosts with an error of at most 0.6. Only settled coordinates go into rooms and presences. The `LatencyClass` of a `LatencyEstimate` (good up to 100 ms, fair up to 200 ms, poor above) is unknown while either side has none. |
| outlier | A settled coordinate rejects samples whose measured and estimated times differ by more than a factor of 4 (a peer counts `COORDINATE_OUTLIER` and 1 penalty point), and takes every 8th of a run of them. This raises the error of a host that moved until it is no longer settled. |

A coordinate tells a whole millisecond of latency space and no address. Appear-offline players publish none; a room's coordinate is the host's.

## Channels between participants

Module `sc4j-beaconlink`, package `channel`.

### Signals

Class: `ChannelSignal`.

The `SIGNAL` payload is the kind (1), the sender's connection number (8) and the kind's fields. The signed sender key with that connection is the sending participant; the `SIGNAL` names the target key and connection, so a join names the room by the host connection it goes to and the room number of its offer.

Address candidates are a count (1, at most 8) and addresses: the client's port mapping on its router first, when it holds one, then the addresses its nodes observed, then its local addresses.

| Code | Kind | Fields after the sender's connection |
|---|---|---|
| 1 | `OFFER` | initiator's receive number (8), X25519 ephemeral public key (32), join flag (1); with the flag `1`: room number (4), the room guest's mod identity (length byte and bytes) and the password proof of a private room (length byte `0` or `32`, and the bytes; [Rooms](#rooms)); then the candidates |
| 2 | `ANSWER` | initiator's receive number (8), responder's receive number (8), ephemeral public key (32), candidates |
| 3 | `REFUSAL` | initiator's receive number (8), reason (1): `0` the host does not hold the room, otherwise the code of the engine's `JoinRefusal` (below) |

| `JoinRefusal` code | Reason |
|---|---|
| 1 | `PROTOCOL_VERSION` |
| 2 | `ENGINE_VERSION` |
| 3 | `MOD_ID` |
| 4 | `MOD_VERSION` |
| 5 | `MOD_CONTENT` |
| 6 | `IDENTITY_DATA` |
| 7 | `ROOM_FULL` |
| 8 | `GAME_STARTED` |
| 9 | `WRONG_PASSWORD` |

- Both ephemeral keys and receive numbers are authenticated by both identities.
- The participant with the lower key offers; of two connections of one account, the one with the lower connection number (both compared unsigned). A room guest always offers.
- A host keeps at most 16 unconnected joins, the newest replacing the oldest.

### Key schedule

Class: `ChannelKeys`.

- transcript = SHA-256(`SC4J Beacon.Link channel 1` || initiator identity || initiator connection || responder identity || responder connection || initiator ephemeral || responder ephemeral || initiator receive number || responder receive number)
- PRK = HMAC-SHA256(key = transcript, X25519 secret)
- key(initiator -> responder) = HMAC-SHA256(PRK, `initiator to responder` || 0x01)
- key(responder -> initiator) = HMAC-SHA256(PRK, `responder to initiator` || 0x01)

An all-zero secret is refused; secrets are zeroed after use.

### Datagrams

Classes: `ChannelDatagramUtils`, `ChannelCipher`, `ChannelFrame`.

| Field | Bytes | Meaning |
|---|---|---|
| magic | 4 | `BLCH` |
| receive number | 8 | the receiver's receive number of the channel |
| counter | 8 | per direction, from 0 |
| ciphertext | n | ChaCha20-Poly1305 of the frame |
| tag | 16 | |

- A channel datagram is at most 1200 bytes.
- Associated data: the 20 header bytes. Nonce: 4 zero bytes and the counter.
- A 256-counter replay window is checked before decryption and recorded after authentication.
- Channel datagrams share the client's UDP socket with envelopes and are told apart by the magic.

**Frame types** (`ChannelFrameType`):

| Code | Type | Use |
|---|---|---|
| 1 | `PROBE` | hole punching |
| 2 | `PROBE_ACK` | hole punching |
| 3 | `DATA` | payload, at most 1024 bytes |
| 4 | `PING` | keepalive every 2.5 s, delay |
| 5 | `PONG` | keepalive answer, delay |
| 6 | `CLOSE` | closes the channel; a room host's refusal of an open join channel adds the `JoinRefusal` code (1 byte) |
| 7 | `RELAY_QUERY` | relay search |
| 8 | `RELAY_STATUS` | relay search answer |
| 9 | `RELAY_FORWARD` | to the relay |
| 10 | `RELAY_DELIVER` | from the relay |

- A relay frame names the other participant in wire form (40 bytes).
- A pair without a direct path relays through the participant with direct channels to both and the lowest measured delay: A sends RELAY_FORWARD(B, sealed A->B datagram) to C, and C sends RELAY_DELIVER(A, same bytes) to B.
- The relay cannot read or change the datagram. It passes at most 4096 datagrams at once and 2048 per second for a pair and direction, and drops the rest.
- Peers never relay channel datagrams of games they are not part of.

### Overlay

Classes: `LinkOverlay`, `ChannelOverlay`.

An overlay datagram is a port byte and at most 1023 bytes, addressed by participant (`DatagramPorts` over the channels).

| Port | Use |
|---|---|
| 1 | engine lobby: reliable stream segments; its participant lists name each member's participant in wire form |
| 2 | engine lockstep transport |
| 3 | engine transfer of payloads |
| 4 | engine room discovery of a network that finds rooms itself |
| 5 | engine reliable messages of a running game |
| 6 to 15 | reserved for the engine (`GameNetwork`) |
| 16 to 255 | a mod's own protocols, documented by the mod (`GameNetwork.FIRST_MOD_PORT`) |

## Files

**Shared files** (`SharedFile`) are used by several processes at once: the launcher's node, games, a headless node in its own folder.

- A writer opens the file read-write, locks it exclusively, reads it, merges its changes, writes the result in place, truncates the rest, forces it to disk and unlocks. A reader takes a shared lock.
- There is no rename, temporary or backup file.
- A missing or empty file holds nothing. A damaged one holds nothing (one warning) and is rewritten by the next merge.
- Each process takes the merged result as its view.

| File | Content |
|---|---|
| `<install>/launcher/seeds.json` | the shipped seed list, replaced with each release; same format as `nodes.json` |
| `<install>/userdata/beaconlink/nodes.json` | the user's node list (`NodeListFile`), written when the user saves it and passed as `--seeds`; until it exists, `seeds.json` stands in |
| `<install>/userdata/beaconlink/node.json` | the launcher's node settings |
| `<install>/userdata/beaconlink/peers.json`, a node's `<state>/peers.json` | learned peers (`PeerStore`, shared) |
| `<install>/userdata/beaconlink/peer.key`, a node's `<state>/identity.key` | key files; the proof nonce is found again at each start |
| `<install>/userdata/beaconlink/node.lock` | empty; locked by the launcher that runs the node |
| `<install>/userdata/beaconlink/accounts/<id>/` | an account ([Identities](#identities)) |

**`nodes.json`**: `{"format": 1, "nodes": [...]}`. An entry is `"host:port"` (any key) or `{"address": "host:port", "key": "<64 hex digits>"}` (pinned key; `key` may be left out). At most 64 KiB, nesting at most 8, IPv6 hosts in brackets.

**`node.json`**: `{"format": 1, "role": "automatic", "port": 7455, "portMapping": true}`.

| Field | Meaning |
|---|---|
| `role` | `automatic`: listens on the port, full peer once its self-test passes; `off`: leaf-only on a free port |
| `port` | the UDP port of the automatic role |
| `portMapping` | optional, default `true`: the router is asked to open the ports of the node and the games |

A missing file means the automatic role on port 7455 with port mapping.

**`peers.json`**: `{"format": 1, "peers": [{"key": "<hex>", "address": "<IP literal>", "port": <port>, "firstSeen": <ms>, "lastSuccess": <ms>, "failures": <n>}, ...]}`, at most 256 peers and 256 KiB. `lastSuccess` `0` is a reported peer that never answered.

| Merge rule | Result |
|---|---|
| entries | union by key |
| one key | the newer `lastSuccess` gives address, port and failures (equal: the larger `failures`); `firstSeen` is the minimum |
| two keys at one address | the newer `lastSuccess` stays |
| dropped | 3 failures, or older than 30 days (`lastSuccess`, or `firstSeen` if it never answered) |
| cut at 256 | by `lastSuccess` descending, `firstSeen` ascending, key ascending |

A process merges only the entries it changed since its last merge, every 5 minutes and at stop. Leaves are never written.

**Account folder**:

| File | Content |
|---|---|
| `identity.key` | the player key |
| `account.json` | `{"format": 1, "name": "<name>", "difficulty": 24, "stamp": <nonce>, "lastUsed": <epoch ms>}`; a folder whose stamp does not bind its name holds no account |
| `friends.json` | `PlayerListStore`, shared: `{"format": 1, "players": [{"key": "<hex>", "time": <ms>, "removed": false}, ...]}`; per key the newest `time` wins, a removal on equal time; removals stay 30 days; at most 16 players, the oldest additions give way; merged on each own change, reread every 10 s |
| `blocked.json` | ignored players; same format and rules, at most 256 |
| `account.lock` | empty; shared-locked by every process that uses the account |

Topics, announcements, meshes, records, registrations, subscriptions, whisper keys, penalties and the graylist live in memory only.

## Versioning

- Protocol 1 is the only protocol. Receivers drop envelopes of another version byte and drop or ignore unknown kinds and capability bits.
- Before 1.0 the protocol number, the record and file versions and the numbers in hash and signature domains are all `1`, and layouts may change in place.
- Peers send their software version in `HELLO` and `PONG` (`MeshPeer.SOFTWARE`, `sc4j-beaconlink-peer 0.11`); no rule depends on it.
- The peer layer routes IPv4 only: a game's session socket (`UdpDatagramEndpoint`) is IPv4, and a process uses one socket, since the observed address must be the hole-punching address. IPv6 `PEERS` entries are dropped and IPv6 seeds are unreachable; the address encoding and the /48 and /32 limits cover IPv6.
