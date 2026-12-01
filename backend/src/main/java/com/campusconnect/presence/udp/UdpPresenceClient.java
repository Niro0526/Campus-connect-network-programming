package com.campusconnect.presence.udp;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;

/** Sends small heartbeat/query datagrams to a presence server. */
public final class UdpPresenceClient {
    private static final int MAX_DATAGRAM_BYTES = 512;
    private static final String USERNAME_REGEX = "[a-zA-Z0-9_-]{2,30}";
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

    private static void send(String host, int port, String payload) throws IOException {
        byte[] data = payload.getBytes(StandardCharsets.UTF_8);
        if (data.length > MAX_DATAGRAM_BYTES) throw new IOException("Presence message is too large");
        try (DatagramSocket socket = new DatagramSocket()) {
            socket.send(new DatagramPacket(data, data.length, InetAddress.getByName(host), port));
        }
    }
}
