package com.campusconnect.client.ui;

import com.campusconnect.client.tcp.ChatClientListener;
import com.campusconnect.client.tcp.ChatMessage;
import com.campusconnect.client.tcp.TcpChatClient;
import com.campusconnect.files.nio.NioFileTransferClient;
import com.campusconnect.files.nio.TransferMetadata;
import com.campusconnect.presence.udp.PresenceHeartbeat;
import com.campusconnect.presence.udp.UdpPresenceClient;
import com.campusconnect.security.tls.TlsClientSocketFactory;
import com.campusconnect.security.tls.TlsConnectionInfo;
import com.campusconnect.security.tls.TlsException;

import javax.net.ssl.SSLSocket;
import javax.swing.*;
import java.io.IOException;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.LongConsumer;

/**
 * Everything the signed-in user is doing on the network: the chat connection, presence heartbeat,
 * periodic refresh of online users and rooms, and file transfers. All blocking work runs on a
 * background executor; every {@link Listener} callback is delivered on the Swing event thread.
 */
final class AppSession {
    record Profile(String studentId, String name, String host, boolean tls, boolean hostServers) { }
    record Person(String studentId, String name, String ip) { }
    enum State { CONNECTING, CONNECTED, OFFLINE }

    interface Listener {
        void onState(State state, String detail);
        void onRoomMessage(String room, String senderName, String text, LocalTime time);
        void onPrivateMessage(String fromId, String fromName, String text, LocalTime time);
        void onSystem(String room, String text);
        void onRoomJoined(String room);
        void onPeople(List<Person> people);
        void onRooms(List<String> rooms);
        void onFileReceived(TransferMetadata metadata);
        void onProblem(String friendlyMessage);
        void onLog(String line);
    }

    private final LocalServers servers;
    private final Listener listener;
    private final ExecutorService worker = Executors.newCachedThreadPool(runnable -> {
        Thread thread = new Thread(runnable, "campus-connect-session");
        thread.setDaemon(true);
        return thread;
    });
    private final Map<String, String> ipByStudentId = new HashMap<>();
    private volatile Profile profile;
    private volatile TcpChatClient client;
    private volatile PresenceHeartbeat heartbeat;
    private volatile TlsConnectionInfo tlsInfo;
    private volatile int filePort = -1;
    private Timer refreshTimer;

    AppSession(LocalServers servers, Listener listener) {
        this.servers = servers;
        this.listener = listener;
    }

    Profile profile() { return profile; }
    TlsConnectionInfo tlsInfo() { return tlsInfo; }
    LocalServers servers() { return servers; }
    int filePort() { return filePort; }
    boolean isConnected() { TcpChatClient c = client; return c != null && c.isConnected(); }

    // ------------------------------------------------------------------ connect / disconnect

    /** Connects in the background. {@code done} runs on the event thread with {@code null} or an error message. */
    void connect(Profile newProfile, java.util.function.Consumer<String> done) {
        profile = newProfile;
        ui(() -> listener.onState(State.CONNECTING, "Connecting to " + newProfile.host() + "…"));
        worker.execute(() -> {
            try {
                if (newProfile.hostServers()) {
                    servers.startChat(newProfile.tls(), this::log);
                    servers.startPresence(this::log);
                }
                startFileReceiver();
                TcpChatClient chat = new TcpChatClient(newProfile.host(), LocalServers.CHAT_PORT, chatListener());
                if (newProfile.tls()) {
                    SSLSocket socket = TlsClientSocketFactory.connect(newProfile.host(), LocalServers.CHAT_PORT,
                            LocalServers.cert("server.truststore.p12"), "changeit");
                    tlsInfo = TlsClientSocketFactory.getConnectionInfo(socket);
                    log("TLS verified: " + tlsInfo.protocol() + " · " + tlsInfo.cipherSuite());
                    chat.attachSocket(socket);
                } else {
                    tlsInfo = null;
                    chat.connect();
                }
                client = chat;
                chat.identify(newProfile.studentId(), newProfile.name(), "lobby");
                PresenceHeartbeat beat = new PresenceHeartbeat(newProfile.host(), LocalServers.PRESENCE_PORT, newProfile.studentId());
                beat.start();
                heartbeat = beat;
                log("Presence heartbeat started for " + newProfile.studentId());
                ui(() -> {
                    listener.onState(State.CONNECTED, newProfile.tls() ? "Secure connection" : "Connected");
                    startRefreshing();
                    done.accept(null);
                });
            } catch (Exception error) {
                String message = friendly(error, newProfile.host(), LocalServers.CHAT_PORT);
                log("Connection failed: " + error.getMessage());
                closeClientQuietly();
                ui(() -> {
                    listener.onState(State.OFFLINE, "Not connected");
                    done.accept(message);
                });
            }
        });
    }

    /** Leaves the chat and presence; servers hosted on this computer keep running. */
    void disconnect() {
        stopRefreshing();
        PresenceHeartbeat beat = heartbeat;
        heartbeat = null;
        TcpChatClient chat = client;
        client = null;
        worker.execute(() -> {
            if (beat != null) beat.close();
            if (chat != null) chat.disconnect();
        });
        listener.onState(State.OFFLINE, "Disconnected");
    }

    /** Called when the app closes: sends LEAVE, closes sockets and stops hosted servers. */
    void shutdown() {
        stopRefreshing();
        PresenceHeartbeat beat = heartbeat;
        heartbeat = null;
        if (beat != null) {
            Thread leave = new Thread(beat::close, "campus-connect-leave");
            leave.start();
            try { leave.join(500); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }
        closeClientQuietly();
        servers.stopAll();
        worker.shutdownNow();
    }

    // ------------------------------------------------------------------ chat actions

    void sendRoomMessage(String text) { send(() -> client.sendMessage(text)); }
    void sendPrivate(String recipientId, String text) { send(() -> client.sendPrivate(recipientId, text)); }
    void joinRoom(String room) { send(() -> client.switchRoom(room)); }

    private interface NetworkAction { void run() throws IOException; }

    private void send(NetworkAction action) {
        if (!isConnected()) { listener.onProblem("You're offline. Reconnect from the Connection menu."); return; }
        worker.execute(() -> {
            try { action.run(); }
            catch (IOException | IllegalStateException | IllegalArgumentException error) {
                ui(() -> listener.onProblem("Couldn't send: " + error.getMessage()));
            }
        });
    }

    // ------------------------------------------------------------------ files

    String ipOf(String studentId) { synchronized (ipByStudentId) { return ipByStudentId.get(studentId); } }

    /** Sends a file; progress and completion are reported on the event thread. */
    void sendFile(Path file, String host, int port, LongConsumer progress, java.util.function.Consumer<String> done) {
        worker.execute(() -> {
            try {
                TransferMetadata sent = NioFileTransferClient.send(file, host, port,
                        bytes -> ui(() -> progress.accept(bytes)));
                log("Sent " + sent.fileName() + " (" + sent.fileSize() + " bytes) to " + host + ":" + port);
                ui(() -> done.accept(null));
            } catch (Exception error) {
                log("File transfer failed: " + error.getMessage());
                String message = friendly(error, host, port);
                ui(() -> done.accept(message));
            }
        });
    }

    void startFileReceiver() {
        try {
            filePort = servers.startFiles(
                    metadata -> { log("Received " + metadata.fileName()); ui(() -> listener.onFileReceived(metadata)); },
                    reason -> { log("Transfer rejected: " + reason); ui(() -> listener.onProblem("An incoming file was rejected: " + reason)); },
                    this::log);
        } catch (IOException error) {
            filePort = -1;
            log("File receiver unavailable: " + error.getMessage());
            ui(() -> listener.onProblem("Receiving files is off: no free port near " + LocalServers.FILE_PORT + "."));
        }
    }

    void stopFileReceiver() { servers.stopFiles(); filePort = -1; }

    static List<Path> receivedFiles() {
        try (var stream = Files.list(LocalServers.RECEIVED_FILES)) {
            return stream.filter(Files::isRegularFile)
                    .filter(p -> !p.getFileName().toString().startsWith("."))
                    .sorted((a, b) -> Long.compare(b.toFile().lastModified(), a.toFile().lastModified()))
                    .toList();
        } catch (IOException missing) {
            return List.of();
        }
    }

    // ------------------------------------------------------------------ periodic refresh

    private void startRefreshing() {
        stopRefreshing();
        refreshTimer = new Timer(5_000, event -> refreshNow());
        refreshTimer.setInitialDelay(400);
        refreshTimer.start();
    }

    private void stopRefreshing() {
        if (refreshTimer != null) { refreshTimer.stop(); refreshTimer = null; }
    }

    void refreshNow() {
        Profile current = profile;
        TcpChatClient chat = client;
        if (current == null || chat == null || !chat.isConnected()) return;
        worker.execute(() -> {
            try {
                chat.listUsers();
                chat.listRooms();
            } catch (IOException | IllegalStateException ignored) { }
            try {
                Map<String, String> ips = new HashMap<>();
                for (String peer : UdpPresenceClient.query(current.host(), LocalServers.PRESENCE_PORT)) {
                    int at = peer.lastIndexOf('@');
                    if (at > 0) ips.put(peer.substring(0, at), peer.substring(at + 1));
                }
                synchronized (ipByStudentId) { ipByStudentId.clear(); ipByStudentId.putAll(ips); }
            } catch (IOException noPresence) {
                // Presence is best-effort; the online list still comes from the chat server.
            }
        });
    }

    // ------------------------------------------------------------------ chat events

    private ChatClientListener chatListener() {
        return new ChatClientListener() {
            @Override public void onMessage(ChatMessage message) {
                LocalTime now = LocalTime.now();
                ui(() -> listener.onRoomMessage(message.room(), message.username(), message.text(), now));
            }
            @Override public void onPrivateMessage(String fromId, String fromName, String text) {
                LocalTime now = LocalTime.now();
                ui(() -> listener.onPrivateMessage(fromId, fromName, text, now));
            }
            @Override public void onRoomJoined(String room, String message) {
                log("Joined room " + room);
                ui(() -> listener.onRoomJoined(room));
            }
            @Override public void onUserList(Map<String, String> users, String raw) {
                List<Person> people = new ArrayList<>();
                synchronized (ipByStudentId) {
                    users.forEach((id, name) -> people.add(new Person(id, name, ipByStudentId.get(id))));
                }
                ui(() -> listener.onPeople(people));
            }
            @Override public void onRoomList(List<String> rooms, String raw) { ui(() -> listener.onRooms(rooms)); }
            @Override public void onError(String code, String message) {
                log("Server error [" + code + "]: " + message);
                if (!"CONNECTION".equals(code)) ui(() -> listener.onProblem(message));
            }
            @Override public void onStatus(String type, String message) {
                log(type + ": " + message);
                if ("SYSTEM".equals(type)) {
                    TcpChatClient chat = client;
                    String room = chat == null ? null : chat.currentRoom();
                    ui(() -> listener.onSystem(room, message));
                    refreshNow();
                }
            }
            @Override public void onDisconnected() {
                log("Chat connection closed");
                ui(() -> {
                    if (client != null) {
                        stopRefreshing();
                        client = null;
                        listener.onState(State.OFFLINE, "Connection lost");
                        listener.onProblem("The connection to the chat server was lost.");
                    }
                });
            }
        };
    }

    // ------------------------------------------------------------------ helpers

    /** Turns low-level exceptions into a sentence a student can act on. */
    static String friendly(Throwable error, String host, int port) {
        Throwable cause = error;
        while (cause.getCause() != null && cause.getCause() != cause) {
            if (cause instanceof TlsException) break;
            cause = cause.getCause();
        }
        if (error instanceof TlsException || cause instanceof TlsException) {
            return "The secure connection to " + host + " couldn't be verified. Check that the server uses TLS "
                    + "and that its certificate is trusted.";
        }
        if (cause instanceof UnknownHostException) return "Can't find the address \"" + host + "\". Check it for typos.";
        if (cause instanceof ConnectException) {
            return "Can't reach " + host + ":" + port + ". Is the server running, and is the port allowed through the firewall?";
        }
        if (cause instanceof SocketTimeoutException || cause instanceof NoRouteToHostException) {
            return host + " didn't respond. Make sure both computers are on the same network.";
        }
        String detail = cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage();
        return detail.endsWith(".") ? detail : detail + ".";
    }

    private void closeClientQuietly() {
        TcpChatClient chat = client;
        client = null;
        if (chat != null) chat.disconnect();
    }

    private void log(String line) { ui(() -> listener.onLog(line)); }

    private static void ui(Runnable action) {
        if (SwingUtilities.isEventDispatchThread()) action.run(); else SwingUtilities.invokeLater(action);
    }
}
