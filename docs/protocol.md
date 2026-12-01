# Campus Connect network protocol

## TCP chat (plain TCP or TLS-wrapped TCP)

Every application message is one UTF-8 JSON object followed by a newline. The same protocol runs inside a verified TLS connection; TLS does not change message fields.

| Type | Direction | Fields | Behavior |
| --- | --- | --- | --- |
| `IDENTIFY` | client → server | `studentId`, `username` | First message; both values are validated and duplicate IDs are rejected. |
| `CONNECTED` | server → client | `message` | Sent immediately after TCP/TLS accept. |
| `IDENTIFIED` | server → client | `studentId`, `username`, `message` | Identity accepted. |
| `JOIN_ROOM` | client → server | `room` | Moves an identified user to a valid room. Users enter `lobby` after identification. |
| `ROOM_JOINED` | server → client | `studentId`, `username`, `room`, `message` | Confirms room membership. |
| `CHAT` | client → server | `message` | Sends a message to the sender's current room. |
| `CHAT` | server → clients | `studentId`, `username`, `room`, `message` | Broadcast to other members of that room. |
| `PRIVATE_MESSAGE` | client/server | `recipientId`, `message` and sender identity | Sends a direct message to an online student ID. |
| `LIST_USERS` | client → server | — | Requests connected users. |
| `USER_LIST` | server → client | `message` | Newline-separated student IDs and names. |
| `LEAVE` | client → server | — | Closes the chat connection and removes room membership. |
| `ERROR`, `INFO`, `SYSTEM` | server → client | `message` | Describes a rejection, status, or room event. |

The server owns room membership, validation, and broadcast. A disconnect removes the client from its room and releases its student ID. The concurrent server uses a bounded-size worker pool.

## UDP presence

Presence uses small UTF-8 datagrams (max 512 bytes) on the configured UDP port; see [`udp-presence.md`](udp-presence.md) for the full specification and LAN demo steps:

- `PRESENCE|<username>|<epoch-milliseconds>` registers or refreshes a public online heartbeat.
- `LEAVE|<username>` removes the peer immediately (accepted only from the IP that registered it).
- `QUERY|online` requests the current online list.
- `PEERS|<username>@<ip>|...` is the best-effort response.
- `DISCOVER|campusconnect` broadcasts a LAN server lookup.
- `SERVER|campusconnect|<udpPort>` replies directly with the server's UDP port.

Usernames must match `[a-zA-Z0-9_-]{2,30}`. Entries expire after 30 seconds without a heartbeat, and updates or `LEAVE` packets for an active username from a different IP are rejected. UDP must not carry chat text, credentials, or files.

## NIO file transfer

File transfer uses one TCP connection per file and NIO channels, not UDP. The sender writes the binary `CCFT` v1 header (transfer UUID, safe basename, byte length) documented in [`nio-file-transfer.md`](nio-file-transfer.md), followed by file bytes. The receiver rejects path traversal, existing-file overwrites, incomplete transfers, and files above the protocol limit.

## TLS

TLS uses TLS 1.2 or 1.3 with server-certificate validation enabled. The TLS socket wraps the regular TCP chat server/client, so chat identities, rooms, and messages behave the same. A client rejects an untrusted certificate or a hostname mismatch instead of silently falling back to plain TCP. The committed development certificates are only for the class demo; see [`tls-setup.md`](tls-setup.md) before using a different hostname or network.

## Ownership boundaries

- `client/tcp`: connection lifecycle, identity, and chat protocol.
- `server/tcp`: accept loop, worker pool, identity registry, rooms, broadcast, and cleanup.
- `presence/udp`: public heartbeat/query packets and stale-peer expiry.
- `files/nio`: metadata validation and non-blocking-channel transfer framing/streaming.
- `security/tls`: TLS context and verified socket configuration.
- `frontend`: Swing controls and status display; networking stays in backend APIs.
