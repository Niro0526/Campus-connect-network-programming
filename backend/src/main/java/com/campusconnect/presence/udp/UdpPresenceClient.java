package com.campusconnect.presence.udp;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/** Sends small heartbeat/query/discovery datagrams to a presence server. */
public final class UdpPresenceClient {
    private static final int MAX_DATAGRAM_BYTES = 512;
    private static final String USERNAME_REGEX = "[a-zA-Z0-9_-]{2,30}";
    private static final String BROADCAST_HOST = "255.255.255.255";
    private static final String DISCOVER_PAYLOAD = "DISCOVER|campusconnect";
    private UdpPresenceClient() { }

    /** Validates and announces a single public online heartbeat for {@code username}. */
    public static void announce(String host, int port, String username) throws IOException {
        validateUsername(username);
        send(host, port, "PRESENCE|" + username + "|" + Instant.now().toEpochMilli());
    }

    /** Sends an immediate leave notification so the server can remove {@code username}. */
    public static void leave(String host, int port, String username) throws IOException {
        validateUsername(username);
        send(host, port, "LEAVE|" + username);
    }

    static boolean isValidUsername(String username) {
        return username != null && username.matches(USERNAME_REGEX);
    }

    static void validateUsername(String username) {
        if (!isValidUsername(username)) {
            throw new IllegalArgumentException("Username must contain 2-30 letters, digits, _ or -");
        }
    }

    public static List<String> query(String host, int port) throws IOException {
        InetAddress address = InetAddress.getByName(host);
        try (DatagramSocket socket = new DatagramSocket()) {
            socket.setSoTimeout(2_000);
            byte[] query = "QUERY|online".getBytes(StandardCharsets.UTF_8);
            socket.send(new DatagramPacket(query, query.length, address, port));
            byte[] data = new byte[MAX_DATAGRAM_BYTES];
            DatagramPacket response = new DatagramPacket(data, data.length);
            socket.receive(response);
            String payload = new String(response.getData(), response.getOffset(), response.getLength(), StandardCharsets.UTF_8);
            if (!payload.startsWith("PEERS")) throw new IOException("Unexpected UDP presence response");
            return Arrays.stream(payload.split("\\|" )).skip(1).filter(peer -> !peer.isBlank()).toList();
        }
    }

    /** Broadcasts a discovery request on the LAN and returns the first responding server. */
    public static Optional<InetSocketAddress> discover(int port, int timeoutMillis) throws IOException {
        return discover(BROADCAST_HOST, port, timeoutMillis);
    }

    /** Sends a discovery request to {@code targetHost:port} and returns the first valid server reply. */
    public static Optional<InetSocketAddress> discover(String targetHost, int port, int timeoutMillis) throws IOException {
        if (targetHost == null || targetHost.isBlank()) {
            throw new IllegalArgumentException("Discovery target host must not be blank");
        }
        if (port < 1 || port > 65_535) {
            throw new IllegalArgumentException("Invalid UDP port");
        }
        if (timeoutMillis <= 0) {
            throw new IllegalArgumentException("Discovery timeout must be positive");
        }
        InetAddress targetAddress = InetAddress.getByName(targetHost.trim());
        try (DatagramSocket socket = new DatagramSocket()) {
            socket.setBroadcast(true);
            byte[] request = DISCOVER_PAYLOAD.getBytes(StandardCharsets.UTF_8);
            socket.send(new DatagramPacket(request, request.length, targetAddress, port));

            long deadlineNanos = System.nanoTime() + timeoutMillis * 1_000_000L;
            byte[] buffer = new byte[MAX_DATAGRAM_BYTES];
            while (true) {
                long remainingMillis = (deadlineNanos - System.nanoTime()) / 1_000_000L;
                if (remainingMillis <= 0) {
                    return Optional.empty();
                }
                socket.setSoTimeout((int) Math.min(Integer.MAX_VALUE, remainingMillis));
                DatagramPacket response = new DatagramPacket(buffer, buffer.length);
                try {
                    socket.receive(response);
                } catch (SocketTimeoutException timeout) {
                    return Optional.empty();
                }
                String payload = new String(response.getData(), response.getOffset(), response.getLength(), StandardCharsets.UTF_8);
                Optional<InetSocketAddress> parsed = parseServerReply(payload, response.getAddress());
                if (parsed.isPresent()) {
                    return parsed;
                }
            }
        }
    }

    private static Optional<InetSocketAddress> parseServerReply(String payload, InetAddress source) {
        String[] fields = payload.split("\\|", -1);
        if (fields.length != 3 || !"SERVER".equals(fields[0]) || !"campusconnect".equals(fields[1])) {
            return Optional.empty();
        }
        try {
            int serverPort = Integer.parseInt(fields[2].trim());
            if (serverPort < 1 || serverPort > 65_535) {
                return Optional.empty();
            }
            return Optional.of(new InetSocketAddress(source, serverPort));
        } catch (NumberFormatException ignored) {
            return Optional.empty();
        }
    }

    private static void send(String host, int port, String payload) throws IOException {
        byte[] data = payload.getBytes(StandardCharsets.UTF_8);
        if (data.length > MAX_DATAGRAM_BYTES) throw new IOException("Presence message is too large");
        try (DatagramSocket socket = new DatagramSocket()) {
            socket.send(new DatagramPacket(data, data.length, InetAddress.getByName(host), port));
        }
    }
}
