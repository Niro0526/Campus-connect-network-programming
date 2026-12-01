package com.campusconnect.client.tcp;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

/** TCP chat client for the newline-delimited JSON protocol shared with ClientHandler. */
public final class TcpChatClient implements Closeable {
    private static final int CONNECT_TIMEOUT_MILLIS = 10_000;

    private final String host;
    private final int port;
    private final ChatClientListener listener;
    private final Object sendLock = new Object();
    private final AtomicBoolean disconnectedNotified = new AtomicBoolean(true);
    private volatile Socket socket;
    private volatile BufferedWriter writer;
    private volatile boolean connected;
    private String username;
    private String room;

    public TcpChatClient(String host, int port, ChatClientListener listener) {
        this.host = requireText(host, "Host");
        if (port < 1 || port > 65_535) throw new IllegalArgumentException("Port must be between 1 and 65535");
        this.port = port;
        this.listener = Objects.requireNonNull(listener, "listener");
    }

    public TcpChatClient(String host, int port) {
        this(host, port, new ChatClientListener() { });
    }

    public void connect() throws IOException {
        Socket newSocket = new Socket();
        try {
            newSocket.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT_MILLIS);
            newSocket.setTcpNoDelay(true);
            attachSocket(newSocket);
        } catch (IOException | RuntimeException error) {
            closeQuietly(newSocket);
            throw error;
        }
    }

    /** Attaches an already-connected socket, including a verified SSLSocket. */
    public void attachSocket(Socket newSocket) throws IOException {
        Objects.requireNonNull(newSocket, "socket");
        if (!newSocket.isConnected() || newSocket.isClosed()) throw new IOException("Socket must be connected and open");
        synchronized (sendLock) {
            if (connected) throw new IllegalStateException("Client is already connected");
            newSocket.setTcpNoDelay(true);
            socket = newSocket;
            writer = new BufferedWriter(new OutputStreamWriter(newSocket.getOutputStream(), StandardCharsets.UTF_8));
            connected = true;
            disconnectedNotified.set(false);
            Thread reader = new Thread(() -> readMessages(newSocket), "campus-connect-chat-reader");
            reader.setDaemon(true);
            reader.start();
        }
        listener.onConnected();
    }

    public boolean isConnected() { return connected; }

    /** Identifies this client and optionally changes from the server's default lobby. */
    public void identify(String studentId, String username, String room) throws IOException {
        String validId = requireText(studentId, "Student ID");
        String validUsername = requireText(username, "Username");
        String validRoom = room == null || room.isBlank() ? "lobby" : room.trim();
        synchronized (sendLock) {
            requireConnected();
            Map<String, String> identity = fields("type", "IDENTIFY", "studentId", validId,
                    "username", validUsername);
            sendObject(identity);
            this.username = validUsername;
            this.room = "lobby";
            if (!"lobby".equalsIgnoreCase(validRoom)) {
                sendObject(fields("type", "JOIN_ROOM", "room", validRoom));
                this.room = validRoom.toLowerCase();
            }
        }
    }

    /** Compatibility helper for simple demos that use the username as student ID. */
    public void joinRoom(String username, String room) throws IOException {
        identify(username.replaceAll("[^a-zA-Z0-9_-]", "-"), username, room);
    }

    public void sendMessage(String text) throws IOException {
        String validText = Objects.requireNonNull(text, "Message text");
        synchronized (sendLock) {
            requireConnected();
            if (username == null) throw new IllegalStateException("Identify before sending messages");
            sendObject(fields("type", "CHAT", "message", validText));
        }
    }

    /** Sends a direct message to one online student ID. */
    public void sendPrivate(String recipientStudentId, String text) throws IOException {
        String recipient = requireText(recipientStudentId, "Recipient student ID");
        String validText = requireText(text, "Message text");
        synchronized (sendLock) {
            requireConnected();
            if (username == null) throw new IllegalStateException("Identify before sending messages");
            sendObject(fields("type", "PRIVATE_MESSAGE", "recipientId", recipient, "message", validText));
        }
    }

    /** Moves this identified client to another room, keeping the same identity. */
    public void switchRoom(String newRoom) throws IOException {
        String validRoom = requireText(newRoom, "Room");
        synchronized (sendLock) {
            requireConnected();
            if (username == null) throw new IllegalStateException("Identify before joining rooms");
            sendObject(fields("type", "JOIN_ROOM", "room", validRoom));
        }
    }

    public void listUsers() throws IOException {
        synchronized (sendLock) {
            requireConnected();
            sendObject(fields("type", "LIST_USERS"));
        }
    }

    public void listRooms() throws IOException {
        synchronized (sendLock) {
            requireConnected();
            sendObject(fields("type", "LIST_ROOMS"));
        }
    }

    /** The room this client is currently in, or {@code null} before identification. */
    public String currentRoom() { return room; }

    /** Gracefully leaves the server-managed room by closing this client session. */
    public void leaveRoom() throws IOException {
        synchronized (sendLock) {
            if (!connected) return;
            if (username != null) sendObject(fields("type", "LEAVE"));
        }
        disconnect();
    }

    public void disconnect() {
        Socket toClose;
        synchronized (sendLock) {
            if (!connected && socket == null) return;
            if (connected && username != null) {
                try { sendObject(fields("type", "LEAVE")); } catch (IOException ignored) { }
            }
            connected = false;
            username = null;
            room = null;
            toClose = socket;
            socket = null;
            writer = null;
        }
        closeQuietly(toClose);
        notifyDisconnected();
    }

    @Override public void close() { disconnect(); }

    private void readMessages(Socket source) {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(source.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) dispatch(line);
        } catch (IOException error) {
            if (connected) listener.onError("CONNECTION", error.getMessage() == null ? "Connection closed" : error.getMessage());
        } finally {
            synchronized (sendLock) {
                if (socket == source) {
                    connected = false;
                    socket = null;
                    writer = null;
                    username = null;
                    room = null;
                }
            }
            closeQuietly(source);
            notifyDisconnected();
        }
    }

    private void dispatch(String line) {
        try {
            Map<String, String> message = JsonLine.parse(line);
            String type = message.getOrDefault("type", "UNKNOWN");
            String text = message.getOrDefault("message", "");
            String senderId = message.getOrDefault("studentId", "unknown");
            String senderName = message.getOrDefault("username", senderId);
            switch (type) {
                case "CHAT" -> listener.onMessage(new ChatMessage(
                        message.getOrDefault("room", "lobby"), senderName, text));
                case "PRIVATE_MESSAGE" -> listener.onPrivateMessage(senderId, senderName, text);
                case "ROOM_JOINED" -> {
                    String joined = message.getOrDefault("room", "lobby");
                    synchronized (sendLock) { room = joined; }
                    listener.onRoomJoined(joined, text);
                }
                case "USER_LIST" -> listener.onUserList(parseUsers(text), text);
                case "ROOM_LIST" -> listener.onRoomList(parseRooms(text), text);
                case "ERROR" -> listener.onError(message.getOrDefault("code", "SERVER"), text);
                default -> listener.onStatus(type, text.isBlank() ? line : text);
            }
        } catch (IllegalArgumentException error) {
            listener.onError("PROTOCOL", error.getMessage());
        }
    }

    /** Parses the server's "id - name" lines; anything else (e.g. "No users…") yields an empty map. */
    static Map<String, String> parseUsers(String text) {
        Map<String, String> users = new LinkedHashMap<>();
        for (String entry : text.split("\\R")) {
            int dash = entry.indexOf(" - ");
            if (dash > 0) users.put(entry.substring(0, dash).trim(), entry.substring(dash + 3).trim());
        }
        return users;
    }

    /** Parses the server's "room: count, room: count" list. */
    static List<String> parseRooms(String text) {
        List<String> rooms = new ArrayList<>();
        for (String entry : text.split(",")) {
            int colon = entry.indexOf(':');
            if (colon > 0) rooms.add(entry.substring(0, colon).trim());
        }
        return rooms;
    }

    private void sendObject(Map<String, String> fields) throws IOException {
        writer.write(JsonLine.write(fields));
        writer.newLine();
        writer.flush();
    }

    private void requireConnected() {
        if (!connected || writer == null) throw new IllegalStateException("Client is not connected");
    }

    private static Map<String, String> fields(String... pairs) {
        Map<String, String> result = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) result.put(pairs[i], pairs[i + 1]);
        return result;
    }

    private static String requireText(String value, String label) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException(label + " is required");
        return value.trim();
    }

    private void notifyDisconnected() {
        if (disconnectedNotified.compareAndSet(false, true)) listener.onDisconnected();
    }

    private static void closeQuietly(Socket socket) {
        if (socket != null) try { socket.close(); } catch (IOException ignored) { }
    }
}
