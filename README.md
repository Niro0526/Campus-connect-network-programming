# Campus Connect — Network Programming Demo

A small Java 17 desktop application demonstrating the five group contributions: a TCP chat client, a concurrent TCP chat server, UDP presence, Java NIO file transfer, and TLS-secured chat. The UI is a thin Swing client; networking code remains in the backend module.

## Run the UI

Requirements: JDK 17 and Maven. From the repository root:

```powershell
mvn -B -pl frontend -am install
mvn -B -f frontend/pom.xml exec:java
```

The main window has three tabs:

- **TCP Chat + TLS** — start a local TCP or TLS chat server, connect a client, identify it, join the lobby or another room, and chat. A second client can connect from another running app.
- **UDP Presence** — start a presence server on the selected UDP port, then announce a user and query the online peer list. Heartbeats expire after 30 seconds.
- **NIO File Transfer** — start the receiver and choose/send a file. Files arrive in `received-files/`.

To try a feature with two computers, connect both to the same Wi-Fi/LAN. On the receiving PC, start the relevant server and use that PC's LAN IPv4 address on the other app. Allow the selected TCP or UDP port through that PC's firewall. For TLS, the included development certificate trusts `127.0.0.1`; remote TLS demos need a certificate/truststore issued for the receiver's actual hostname or IP.

## Quick demonstration order

1. Open the app and start a local TCP chat server on port `5000`. Connect two clients (two app instances or two computers), give each a unique student ID, then send a lobby message.
2. In UDP Presence, start the service on port `5051`; on a second client use **Find server on LAN** to locate the server, tick **Stay online** on both clients to keep heartbeats active past 30 seconds, and untick one to send `LEAVE` and remove it immediately. Presence is best-effort and carries no chat messages or secrets.
3. In NIO File Transfer, start a receiver on port `5050`, choose a small file on the sender, and send it. Check `received-files/` on the receiver.
4. For the secure chat demonstration, stop the plain server, select **Connect using TLS**, start the local server with TLS selected, then connect using the trusted development truststore. The status/log indicates whether the verified TLS connection succeeded.

## Modules and networking ownership

```text
backend/src/main/java/com/campusconnect/
  client/tcp/       TCP client connection and chat protocol
  server/tcp/       Thread-pool TCP/TLS server and chat rooms
  presence/udp/     UDP heartbeat, query, peer expiry
  files/nio/        NIO file sender/receiver and binary transfer framing
  security/tls/     TLS contexts, verified client sockets, server sockets
frontend/src/main/java/com/campusconnect/client/ui/
  CampusConnectApp.java  Swing UI for the networking demonstrations
```

All chat messages use newline-delimited JSON over TCP. TLS adds encryption to the same chat protocol. UDP is used only for small presence announcements and queries. File contents are streamed over TCP using NIO channels.

## Build and verify

```powershell
mvn -B verify
```

The build runs TCP chat, UDP presence, and TLS handshake integration tests, then compiles both backend and UI modules.
