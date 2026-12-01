package com.campusconnect.presence.udp;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UdpPresenceIntegrationTest {
    @Test
    void heartbeatAppearsInQueryResponse() throws Exception {
        try (UdpPresenceServer server = new UdpPresenceServer("127.0.0.1", 0)) {
            server.start();
            UdpPresenceClient.announce("127.0.0.1", server.getPort(), "student01");
            awaitCondition(1_000, () -> queryContains(server.getPort(), "student01@127.0.0.1"));
            List<String> peers = UdpPresenceClient.query("127.0.0.1", server.getPort());
            assertTrue(peers.contains("student01@127.0.0.1"), "presence server should report the announced peer");
        }
    }

    @Test
    void multiplePeersAppearInQuery() throws Exception {
        try (UdpPresenceServer server = new UdpPresenceServer("127.0.0.1", 0)) {
            server.start();
            UdpPresenceClient.announce("127.0.0.1", server.getPort(), "alice_01");
            UdpPresenceClient.announce("127.0.0.1", server.getPort(), "bob-02");
            UdpPresenceClient.announce("127.0.0.1", server.getPort(), "carol03");

            awaitCondition(1_000, () -> {
                List<String> peers = safeQuery(server.getPort());
                return peers.containsAll(List.of("alice_01@127.0.0.1", "bob-02@127.0.0.1", "carol03@127.0.0.1"));
            });
            List<String> peers = UdpPresenceClient.query("127.0.0.1", server.getPort());
            assertEquals(3, peers.size());
        }
    }

    @Test
    void stalePeerExpires() throws Exception {
        try (UdpPresenceServer server = new UdpPresenceServer("127.0.0.1", 0, 300)) {
            server.start();
            UdpPresenceClient.announce("127.0.0.1", server.getPort(), "student01");
            awaitCondition(1_000, () -> queryContains(server.getPort(), "student01@127.0.0.1"));

            Thread.sleep(700);
            awaitCondition(1_000, () -> !queryContains(server.getPort(), "student01@127.0.0.1"));
            assertFalse(UdpPresenceClient.query("127.0.0.1", server.getPort()).contains("student01@127.0.0.1"));
        }
    }

    @Test
    void heartbeatKeepsPeerOnline() throws Exception {
        try (UdpPresenceServer server = new UdpPresenceServer("127.0.0.1", 0, 300);
             PresenceHeartbeat heartbeat = new PresenceHeartbeat("127.0.0.1", server.getPort(), "student01", 100)) {
            server.start();
            heartbeat.start();
            awaitCondition(1_000, () -> queryContains(server.getPort(), "student01@127.0.0.1"));

            Thread.sleep(800);
            assertTrue(UdpPresenceClient.query("127.0.0.1", server.getPort()).contains("student01@127.0.0.1"),
                    "periodic heartbeat should keep peer online past expiry window");

            heartbeat.close();
            awaitCondition(1_000, () -> !queryContains(server.getPort(), "student01@127.0.0.1"));
        }
    }

    @Test
    void leaveRemovesPeerImmediately() throws Exception {
        try (UdpPresenceServer server = new UdpPresenceServer("127.0.0.1", 0)) {
            server.start();
            UdpPresenceClient.announce("127.0.0.1", server.getPort(), "student01");
            awaitCondition(1_000, () -> queryContains(server.getPort(), "student01@127.0.0.1"));

            UdpPresenceClient.leave("127.0.0.1", server.getPort(), "student01");
            awaitCondition(1_000, () -> !queryContains(server.getPort(), "student01@127.0.0.1"));
            assertTrue(UdpPresenceClient.query("127.0.0.1", server.getPort()).isEmpty());
        }
    }

    @Test
    void invalidUsernameIsIgnored() throws Exception {
        try (UdpPresenceServer server = new UdpPresenceServer("127.0.0.1", 0)) {
            server.start();
            sendRaw("127.0.0.1", server.getPort(), "PRESENCE|a|1");
            sendRaw("127.0.0.1", server.getPort(), "PRESENCE|bad name!|1");
            UdpPresenceClient.announce("127.0.0.1", server.getPort(), "valid_user");

            awaitCondition(1_000, () -> queryContains(server.getPort(), "valid_user@127.0.0.1"));
            List<String> peers = UdpPresenceClient.query("127.0.0.1", server.getPort());
            assertEquals(List.of("valid_user@127.0.0.1"), peers);
        }
    }

    @Test
    void oversizedPacketIsIgnored() throws Exception {
        try (UdpPresenceServer server = new UdpPresenceServer("127.0.0.1", 0)) {
            server.start();
            sendRaw("127.0.0.1", server.getPort(), "PRESENCE|oversized|" + "x".repeat(520));
            UdpPresenceClient.announce("127.0.0.1", server.getPort(), "student01");

            awaitCondition(1_000, () -> queryContains(server.getPort(), "student01@127.0.0.1"));
            List<String> peers = UdpPresenceClient.query("127.0.0.1", server.getPort());
            assertEquals(List.of("student01@127.0.0.1"), peers);
        }
    }

    @Test
    void discoveryReturnsServerPort() throws Exception {
        try (UdpPresenceServer server = new UdpPresenceServer("127.0.0.1", 0)) {
            server.start();
            Optional<InetSocketAddress> discovered = UdpPresenceClient.discover("127.0.0.1", server.getPort(), 1_000);
            assertTrue(discovered.isPresent(), "discovery should find the local presence server");
            assertEquals(server.getPort(), discovered.get().getPort());
            assertEquals("127.0.0.1", discovered.get().getAddress().getHostAddress());
        }
    }

    @Test
    void spoofedPresenceAndLeaveFromDifferentIpAreRejected() throws Exception {
        try (UdpPresenceServer server = new UdpPresenceServer("127.0.0.1", 0, 200)) {
            InetAddress ipA = InetAddress.getByName("10.0.0.1");
            InetAddress ipB = InetAddress.getByName("10.0.0.2");

            server.handle("PRESENCE|alice|1", ipA, 40000);
            server.handle("PRESENCE|alice|2", ipB, 40001);
            server.handle("LEAVE|alice", ipB, 40001);

            List<PresencePeer> peers = server.getOnlinePeers();
            assertEquals(1, peers.size());
            assertEquals("10.0.0.1", peers.get(0).address());

            server.handle("LEAVE|alice", ipA, 40000);
            assertTrue(server.getOnlinePeers().isEmpty(), "original IP should be allowed to LEAVE");

            server.handle("PRESENCE|alice|3", ipB, 40001);
            assertEquals("10.0.0.2", server.getOnlinePeers().get(0).address(),
                    "new IP can claim username after original owner leaves");
        }
    }

    private static void sendRaw(String host, int port, String payload) throws IOException {
        byte[] data = payload.getBytes(StandardCharsets.UTF_8);
        try (DatagramSocket socket = new DatagramSocket()) {
            socket.send(new DatagramPacket(data, data.length, InetAddress.getByName(host), port));
        }
    }

    private static boolean queryContains(int port, String expected) {
        return safeQuery(port).contains(expected);
    }

    private static List<String> safeQuery(int port) {
        try {
            return UdpPresenceClient.query("127.0.0.1", port);
        } catch (IOException error) {
            return List.of();
        }
    }

    private static void awaitCondition(long timeoutMillis, BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + timeoutMillis * 1_000_000L;
        while (System.nanoTime() < deadline) {
            if (condition.getAsBoolean()) {
                return;
            }
            Thread.sleep(25);
        }
        assertTrue(condition.getAsBoolean(), "condition was not satisfied within " + timeoutMillis + " ms");
    }
}
