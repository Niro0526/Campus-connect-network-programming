# Campus Connect — Network Programming Demo

A small Java 17 desktop application demonstrating the five group contributions: a TCP chat client, a concurrent TCP chat server, UDP presence, Java NIO file transfer, and TLS-secured chat. The UI is a thin Swing client; networking code remains in the backend module.

## Run the UI

Requirements: JDK 17 and Maven. From the repository root:

```powershell
mvn -B -pl frontend -am install
mvn -B -f frontend/pom.xml exec:java
```

The main window has a five-item task sidebar:

- **Task 1 · TCP Chat Client** — connect to the chat server, identify the user, join a room, and chat.
- **Task 2 · Multithreaded Server** — start the TCP server. Its worker pool accepts multiple clients.
- **Task 3 · UDP Presence** — start a presence server, announce a user, and refresh the peer list. Heartbeats expire after 30 seconds.
- **Task 4 · NIO File Transfer** — start one receiver per port, send a file, and see received files in the UI. Double-click a received file to open it or use **Open received folder**.
- **Task 5 · TLS Security** — start a TLS server or securely connect the chat client with certificate verification enabled.

To try a feature with two computers, connect both to the same Wi-Fi/LAN. On the receiving PC, start the relevant server and use that PC's LAN IPv4 address on the other app. Allow the selected TCP or UDP port through that PC's firewall. For TLS, the included development certificate trusts `127.0.0.1`; remote TLS demos need a certificate/truststore issued for the receiver's actual hostname or IP.

## Quick demonstration order

1. In **Task 2 · Multithreaded Server**, start the TCP server on port `5000`. Open another app instance, set a different student ID, then connect both clients from **Task 1 · TCP Chat Client** and send a lobby message.
2. In UDP Presence, start the service on port `5051`; announce from two clients and refresh the list. Presence is best-effort and carries no chat messages or secrets.
3. In **Task 4 · NIO File Transfer**, start one receiver on port `5050`, choose a small file on the sender, and send it. The received-files table updates in the UI; double-click a row to open the file.
4. For secure chat, make sure no plain server is using port `5000`. Start the TLS chat server from **Task 5 · TLS Security**, then securely connect the client using the included truststore. The status indicates whether certificate verification succeeded.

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
