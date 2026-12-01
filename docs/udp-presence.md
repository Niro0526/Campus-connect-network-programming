# Task 3: UDP presence

## Purpose

The UDP presence service (`com.campusconnect.presence.udp`) provides a lightweight, best-effort directory of which Campus Connect users are currently online on the local network. It also supports automatic LAN server discovery so clients do not have to type the server's IP address manually.

## Why UDP?

- **Small, frequent updates:** Online heartbeats and peer queries fit in a single tiny datagram without TCP handshake or connection-state overhead.
- **Loss-tolerant status:** Because clients refresh every 10 seconds (`PresenceHeartbeat.DEFAULT_INTERVAL_MILLIS = 10_000`) and entries expire after 30 seconds (`UdpPresenceServer.EXPIRY_MILLIS = 30_000`), an occasionally dropped heartbeat is harmlessly replaced by the next one.
- **LAN broadcast discovery:** UDP supports IPv4 broadcast (`255.255.255.255`) so a client can locate a running presence server on the same subnet with a single `DISCOVER|campusconnect` packet.

## Packet formats

All packets are UTF-8 pipe-delimited (`|`) strings, at most **512 bytes** per datagram.

| Packet | Direction | Purpose | Example |
| --- | --- | --- | --- |
| `PRESENCE\|<username>\|<epochMillis>` | client → server | Registers or refreshes a peer's online status and source IP. | `PRESENCE\|student01\|1764592200000` |
| `QUERY\|online` | client → server | Requests the sorted list of currently active peers. | `QUERY\|online` |
| `PEERS\|<user>@<ip>\|...` | server → client | Best-effort reply listing active peers (truncated at 512 bytes). | `PEERS\|alice@192.168.1.12\|student01@192.168.1.15` |
| `LEAVE\|<username>` | client → server | Immediately removes the peer when the client stops or closes. | `LEAVE\|student01` |
| `DISCOVER\|campusconnect` | client (broadcast/unicast) → server | Probes for a Campus Connect UDP presence server on the target port. | `DISCOVER\|campusconnect` |
| `SERVER\|campusconnect\|<udpPort>` | server → client | Direct reply advertising the server's UDP port (client reads server IP from packet source). | `SERVER\|campusconnect\|5051` |

When no peers are online, the server replies to `QUERY|online` with `PEERS`.

## Heartbeat and expiry timing

- **Default expiry:** `30 000 ms` (30 s) in `UdpPresenceServer.EXPIRY_MILLIS`, configurable via `UdpPresenceServer(bindHost, port, expiryMillis)` for testing.
- **Default heartbeat interval:** `10 000 ms` (10 s) in `PresenceHeartbeat`. Up to two consecutive heartbeats can be lost before an active client expires.
- **Socket timeout & cleanup:** `UdpPresenceServer` sets its receive timeout to `max(1, min(2000, expiryMillis / 2))` ms so stale peers are purged regularly even when traffic is idle, as well as whenever `getOnlinePeers()` / `QUERY` runs.
- **Graceful departure:** Calling `PresenceHeartbeat.close()` (triggered by unchecking **Stay online** or closing the app window) stops the daemon scheduler and sends `LEAVE|<username>` so the peer disappears immediately instead of waiting 30 s.

## Anti-spoofing rule

- When a username is registered from IP **A**, incoming `PRESENCE` updates for that same username from a different IP **B** are **ignored** (and logged to `System.err`) until **A**'s entry expires or **A** sends `LEAVE`.
- `LEAVE|<username>` only removes the entry if the packet's source IP matches the IP that registered `<username>`; `LEAVE` packets from any other IP are ignored and logged to `System.err`.

## Protocol limits

- **Maximum datagram size:** `512` bytes. Any incoming packet larger than 512 bytes is ignored by `UdpPresenceServer`, and `UdpPresenceClient` refuses to send payloads larger than 512 bytes.
- **Username rule:** `[a-zA-Z0-9_-]{2,30}` (2 to 30 characters: ASCII letters, digits, `_`, or `-`). Invalid usernames are rejected client-side with `IllegalArgumentException` and ignored server-side.

## Security note

UDP presence is unencrypted, unauthenticated, and public on the LAN. **Never send chat text, passwords, tokens, or files over UDP.** Authenticated chat and TLS encryption live in `client/tcp`, `server/tcp`, and `security/tls`; file transfers live in `files/nio`.

## Two-PC LAN demo

1. Connect both computers to the **same Wi-Fi / LAN** (client isolation must be off so UDP broadcast works).
2. On **PC 1** (server):
   - Start Campus Connect (`mvn -B -pl frontend -am install` then `mvn -B -f frontend/pom.xml exec:java`).
   - Open the **UDP Presence** tab, verify the UDP port (default `5051`), and click **Start UDP service on this PC**.
   - Allow inbound **UDP** traffic on port `5051` through PC 1's OS firewall.
   - Enter a user ID (e.g. `student01`) and tick **Stay online**.
3. On **PC 2** (client):
   - Open the **UDP Presence** tab, enter the same UDP port (`5051`), and click **Find server on LAN**.
   - Confirm **Presence server host** fills in automatically with PC 1's LAN IP.
   - Enter a different user ID (e.g. `student02`) and tick **Stay online**.
4. Both users stay listed across the 5-second auto-refresh past 30 seconds. Unticking **Stay online** (or closing the window) sends `LEAVE` and removes that user immediately.
