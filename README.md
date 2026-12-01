# Campus Connect — Network Programming Demo

A Java 17 desktop messaging app for students, demonstrating the five group contributions: a TCP chat client, a concurrent TCP chat server, UDP presence, Java NIO file transfer, and TLS-secured chat. The UI is a thin Swing client; networking code remains in the backend module.

## Run the UI

Requirements: JDK 17 and Maven. From the repository root:

```powershell
mvn -B -pl frontend -am install
mvn -B -f frontend/pom.xml exec:java
```

The first command builds everything and downloads dependencies, including the FlatLaf look and feel; it needs internet access the first time. The second starts the app. Run the app from the repository root so it can find the development certificates in `certs/`.

**To run a second user on the same computer**, open another terminal in the repository root and run `mvn -B -f frontend/pom.xml exec:java` again. On the join screen, untick **Host the campus server on this computer**, keep the address `127.0.0.1`, and use a different student ID. The second copy receives files on the next free port (for example 5052); the Files panel shows which.

### Using the app

1. **Join.** Enter your student ID and display name. To host, leave **Host the campus server on this computer** ticked; this starts the chat, presence and file services here. To join a classmate, untick it and type their IP address, or press **Find on LAN**. Tick **Secure connection (TLS)** to encrypt chat. Your details are remembered for next time.
2. **Chat.** Rooms are listed on the left. Click a room to switch to it, or press **+** to join or create one. Messages appear as bubbles with names and times.
3. **Private messages.** Everyone online is listed under **Online now**. Click a person to chat with them privately. Unread messages show a badge, and new private messages pop up as a notification.
4. **Files.** Press **Files** (Ctrl+F) or the **+** next to the message box. Drop a file or browse for one, pick who to send it to, then press **Send file** and watch the progress bar. Received files are listed with **Open** and **Show folder**, and are saved in `received-files/`.
5. **Menus.**
   - **Connection:** reconnect or disconnect.
   - **View:** dark theme, Network details.
   - **Server:** start or stop each hosted service, and see the addresses others can use to join.

**Network details** shows a timestamped log of the TCP, TLS, UDP and NIO activity behind each action, which is useful for demonstrations.

To use two computers, connect both to the same Wi-Fi/LAN. Allow TCP 5000, UDP 5051 and TCP 5050 through the host's firewall. The included development certificate is valid for `127.0.0.1`/`localhost`; a remote TLS demo needs a certificate issued for the host's real address.

## Quick demonstration order

1. Start the app, keep **Host the campus server** ticked and join. Start a second copy, untick hosting, and join `127.0.0.1` with a different student ID.
2. Send lobby messages both ways. Create a room with **+**, then send a private message by clicking the other person under **Online now**. This shows the TCP client and the concurrent server.
3. Watch **Online now**: closing one copy removes it within 30 seconds, or immediately on Disconnect. This shows UDP presence with heartbeats and LEAVE. **Find on LAN** shows broadcast discovery.
4. Open **Files** and send a file with the progress bar. It appears under **Received files** on the other copy. This shows NIO file transfer.
5. Reconnect both copies with **Secure connection (TLS)** ticked. The **Secure** badge shows the TLS version and cipher. This shows TLS.

## Modules and networking ownership

```text
backend/src/main/java/com/campusconnect/
  client/tcp/       TCP client connection and chat protocol
  server/tcp/       Thread-pool TCP/TLS server and chat rooms
  presence/udp/     UDP heartbeat, query, peer expiry
  files/nio/        NIO file sender/receiver and binary transfer framing
  security/tls/     TLS contexts, verified client sockets, server sockets
frontend/src/main/java/com/campusconnect/client/ui/
  CampusConnectApp.java  App entry point (FlatLaf theme, join screen, main window)
  MainWindow, Sidebar, ChatView, FilesPanel, JoinDialog  Main UI pieces
  AppSession, LocalServers  Background networking used by the UI
```

All chat messages use newline-delimited JSON over TCP. TLS adds encryption to the same chat protocol. UDP is used only for small presence announcements and queries. File contents are streamed over TCP using NIO channels.

## Build and verify

```powershell
mvn -B verify
```

The build runs 19 integration tests, then compiles both modules:

- TCP chat: room broadcast, private messages, room switching, user list, and chat over TLS.
- UDP presence: heartbeats, expiry, LEAVE, discovery, spoofing protection and invalid packets.
- NIO file transfer: saving a file with progress reporting, and stopping the receiver.
- TLS handshake: trusted certificates accepted, untrusted ones rejected.

The same build runs in GitHub Actions on every push and pull request.

## Troubleshooting

| Problem | Fix |
| --- | --- |
| `mvn` or `java` is not recognised | Install JDK 17 and Maven, and add both to `PATH` (set `JAVA_HOME` to the JDK folder). |
| "Can't reach …:5000" when joining | The host must have joined first with **Host the campus server** ticked. On another computer, allow TCP 5000, UDP 5051 and TCP 5050 through the host's firewall. |
| "Address already in use" when hosting | Another copy is already hosting. Untick hosting and join `127.0.0.1` instead. |
| Secure connection fails | Both copies must use TLS, and you must run from the repository root so `certs/` is found. The development certificate only covers `127.0.0.1`/`localhost`. |
| **Find on LAN** finds nothing | The host must be running, both computers must be on the same network, and UDP broadcast may be blocked (for example on campus Wi-Fi). Type the host's IP instead; the host can see it under **Server → How others can join**. |
