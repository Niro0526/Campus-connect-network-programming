package com.campusconnect.presence.udp;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

class UdpPresenceIntegrationTest {
    @Test
    void heartbeatAppearsInQueryResponse() throws Exception {
        try (UdpPresenceServer server = new UdpPresenceServer("127.0.0.1", 0)) {
            server.start();
            UdpPresenceClient.announce("127.0.0.1", server.getPort(), "student01");
            List<String> peers = UdpPresenceClient.query("127.0.0.1", server.getPort());
            assertTrue(peers.contains("student01@127.0.0.1"), "presence server should report the announced peer");
        }
    }
}
