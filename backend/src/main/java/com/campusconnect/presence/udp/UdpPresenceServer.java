package com.campusconnect.presence.udp;

import java.io.Closeable;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Best-effort UDP heartbeat directory. No chat text, credentials, or files are accepted. */
public final class UdpPresenceServer implements Closeable {
    public static final long EXPIRY_MILLIS = 30_000;
    private static final int MAX_DATAGRAM_BYTES = 512;
    private final DatagramSocket socket;
    private final long expiryMillis;
    private final Map<String, PresencePeer> peers = new ConcurrentHashMap<>();
    private volatile boolean running;
    private Thread receiver;

    public UdpPresenceServer(String bindHost, int port) throws IOException {
        this(bindHost, port, EXPIRY_MILLIS);
    }

    public UdpPresenceServer(String bindHost, int port, long expiryMillis) throws IOException {
        if (port < 0 || port > 65_535) throw new IllegalArgumentException("Invalid UDP port");
        if (expiryMillis <= 0) throw new IllegalArgumentException("Expiry must be positive");
        this.expiryMillis = expiryMillis;
        InetAddress address = InetAddress.getByName(bindHost);
        socket = new DatagramSocket(new InetSocketAddress(address, port));
        socket.setBroadcast(true);
        socket.setSoTimeout((int) Math.max(1L, Math.min(2_000L, expiryMillis / 2)));
    }

    public synchronized void start() {
        if (running) return;
        running = true;
        receiver = new Thread(this::receiveLoop, "campus-connect-udp-presence");
        receiver.setDaemon(true);
        receiver.start();
    }

    public int getPort() { return socket.getLocalPort(); }

    public List<PresencePeer> getOnlinePeers() {
        expireStalePeers();
        return peers.values().stream().sorted((a, b) -> a.username().compareToIgnoreCase(b.username())).toList();
    }

    private void receiveLoop() {
        byte[] buffer = new byte[MAX_DATAGRAM_BYTES + 1];
        while (running) {
            try {
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                socket.receive(packet);
                if (packet.getLength() > MAX_DATAGRAM_BYTES) {
                    System.err.println("Ignored oversized UDP presence packet (" + packet.getLength() + " bytes)");
                    continue;
                }
                String content = new String(packet.getData(), packet.getOffset(), packet.getLength(), StandardCharsets.UTF_8);
                handle(content, packet.getAddress(), packet.getPort());
            } catch (java.net.SocketTimeoutException ignored) {
                expireStalePeers();
            } catch (SocketException error) {
                if (running) System.err.println("UDP presence socket error: " + error.getMessage());
                break;
            } catch (IOException error) {
                if (running) System.err.println("UDP presence packet rejected: " + error.getMessage());
            }
        }
    }

    void handle(String content, InetAddress source, int sourcePort) throws IOException {
        String[] fields = content.split("\\|", 3);
        if (fields.length < 2) return;
        if ("PRESENCE".equals(fields[0]) && UdpPresenceClient.isValidUsername(fields[1])) {
            long now = Instant.now().toEpochMilli();
            String senderIp = source.getHostAddress();
            peers.compute(fields[1], (username, existing) -> {
                if (existing != null && existing.lastSeenEpochMillis() >= now - expiryMillis
                        && !existing.address().equals(senderIp)) {
                    System.err.println("Rejected presence update for " + username + " from " + senderIp
                            + " (already registered to " + existing.address() + ")");
                    return existing;
                }
                return new PresencePeer(username, senderIp, now);
            });
            return;
        }
        if ("LEAVE".equals(fields[0]) && fields.length == 2 && UdpPresenceClient.isValidUsername(fields[1])) {
            String senderIp = source.getHostAddress();
            peers.computeIfPresent(fields[1], (username, existing) -> {
                if (existing.address().equals(senderIp)) {
                    return null;
                }
                System.err.println("Rejected LEAVE for " + username + " from " + senderIp
                        + " (registered to " + existing.address() + ")");
                return existing;
            });
            return;
        }
        if ("DISCOVER".equals(fields[0]) && fields.length == 2 && "campusconnect".equals(fields[1])) {
            byte[] response = ("SERVER|campusconnect|" + getPort()).getBytes(StandardCharsets.UTF_8);
            if (response.length > MAX_DATAGRAM_BYTES) return;
            socket.send(new DatagramPacket(response, response.length, source, sourcePort));
            return;
        }
        if ("QUERY".equals(fields[0])) {
            byte[] response = buildPeerResponse().getBytes(StandardCharsets.UTF_8);
            if (response.length > MAX_DATAGRAM_BYTES) return;
            socket.send(new DatagramPacket(response, response.length, source, sourcePort));
        }
    }

    private String buildPeerResponse() {
        StringBuilder result = new StringBuilder("PEERS");
        for (PresencePeer peer : getOnlinePeers()) {
            String addition = "|" + peer.username() + "@" + peer.address();
            if (result.length() + addition.length() > MAX_DATAGRAM_BYTES) break;
            result.append(addition);
        }
        return result.toString();
    }

    private void expireStalePeers() {
        long expiry = Instant.now().toEpochMilli() - expiryMillis;
        peers.entrySet().removeIf(entry -> entry.getValue().lastSeenEpochMillis() < expiry);
    }

    @Override public synchronized void close() {
        running = false;
        socket.close();
    }
}
